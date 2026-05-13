/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

use anyhow::{Context, Result};
use std::fs;
use std::io::{self, Read, Write};
use std::os::unix::fs::PermissionsExt;
use std::path::Path;
use walkdir::WalkDir;
use zip::{ZipArchive, ZipWriter, write::FileOptions};

/// Static compression and decompression helper utilities with symbolic link support.
pub struct ZipUtil;

impl ZipUtil {
    /// Zips the entire contents of a directory.
    pub fn zip_directory(source_dir: &Path, output_zip_path: &Path) -> Result<()> {
        let output_file = fs::File::create(output_zip_path)
            .with_context(|| format!("Failed to create output zip file: {:?}", output_zip_path))?;
        let mut zip_writer = ZipWriter::new(output_file);

        for entry in WalkDir::new(source_dir).follow_links(false) {
            let entry = entry.with_context(|| "Failed to read directory entry during walk")?;
            let path = entry.path();
            let rel_path = path.strip_prefix(source_dir)?;

            if rel_path.as_os_str().is_empty() {
                continue;
            }

            // Standard ZIP format enforces forward slashes inside arch paths
            let name = rel_path.to_string_lossy().replace('\\', "/");
            let metadata = fs::symlink_metadata(path)
                .with_context(|| format!("Failed to get symlink metadata for: {:?}", path))?;

            if metadata.is_dir() {
                let mode = metadata.permissions().mode();
                let options = FileOptions::default().unix_permissions(mode);
                // Standard zip directories must end with trailing slash
                zip_writer.add_directory(format!("{}/", name), options)?;
            } else if metadata.file_type().is_symlink() {
                let link_target = fs::read_link(path)
                    .with_context(|| format!("Failed to read link for: {:?}", path))?;
                let target_str = link_target.to_string_lossy();

                // Symbolic links: S_IFLNK (0o120000) plus user permissions
                let options = FileOptions::default().unix_permissions(0o120777);
                zip_writer.start_file(name, options)?;
                zip_writer.write_all(target_str.as_bytes())?;
            } else {
                let mode = metadata.permissions().mode();
                let options = FileOptions::default()
                    .unix_permissions(mode)
                    .compression_method(zip::CompressionMethod::Deflated);

                zip_writer.start_file(name, options)?;
                let mut file = fs::File::open(path)
                    .with_context(|| format!("Failed to open file: {:?}", path))?;
                io::copy(&mut file, &mut zip_writer)?;
            }
        }

        zip_writer.finish().with_context(|| "Failed to finalize writing zip archive")?;
        Ok(())
    }

    /// Unzips a ZIP archive to the target extraction directory.
    pub fn unzip_file(zip_path: &Path, extract_to: &Path) -> Result<()> {
        let zip_file = fs::File::open(zip_path)
            .with_context(|| format!("Failed to open zip file: {:?}", zip_path))?;
        let mut archive = ZipArchive::new(zip_file)
            .with_context(|| format!("Failed to read zip archive from: {:?}", zip_path))?;

        for i in 0..archive.len() {
            let mut file = archive
                .by_index(i)
                .with_context(|| format!("Failed to extract file index {} from zip", i))?;
            let rel_path = file
                .enclosed_name()
                .ok_or_else(|| {
                    anyhow::anyhow!("Corrupted path inside zip file entry: {}", file.name())
                })?
                .to_owned();
            let target_path = extract_to.join(&rel_path);

            if file.is_dir() {
                fs::create_dir_all(&target_path)
                    .with_context(|| format!("Failed to create directory: {:?}", target_path))?;
            } else {
                if let Some(parent) = target_path.parent() {
                    if !parent.exists() {
                        fs::create_dir_all(parent).with_context(|| {
                            format!("Failed to create parent dir: {:?}", parent)
                        })?;
                    }
                }

                let mut is_symlink = false;
                if let Some(mode) = file.unix_mode() {
                    is_symlink = (mode & 0o120000) == 0o120000;
                }

                if is_symlink {
                    let mut link_target_bytes = Vec::new();
                    file.read_to_end(&mut link_target_bytes).with_context(|| {
                        format!("Failed to read symlink contents for: {:?}", rel_path)
                    })?;
                    let target_str = String::from_utf8_lossy(&link_target_bytes).into_owned();

                    if target_path.exists() || target_path.is_symlink() {
                        fs::remove_file(&target_path).with_context(|| {
                            format!("Failed to cleanup existing link: {:?}", target_path)
                        })?;
                    }
                    std::os::unix::fs::symlink(&target_str, &target_path).with_context(|| {
                        format!("Failed to create symlink at: {:?}", target_path)
                    })?;
                } else {
                    let mut outfile = fs::File::create(&target_path).with_context(|| {
                        format!("Failed to create target file: {:?}", target_path)
                    })?;
                    io::copy(&mut file, &mut outfile)?;

                    if let Some(mode) = file.unix_mode() {
                        fs::set_permissions(&target_path, fs::Permissions::from_mode(mode))
                            .with_context(|| {
                                format!("Failed to set permissions for: {:?}", target_path)
                            })?;
                    }
                }
            }
        }

        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use tempfile::TempDir;

    #[test]
    fn test_zip_unzip_identity() {
        let temp_dir = TempDir::new().unwrap();
        let src_dir = temp_dir.path().join("src");
        fs::create_dir_all(&src_dir).unwrap();

        // Create standard test files
        let file1 = src_dir.join("f1.txt");
        fs::write(&file1, "First text string.").unwrap();

        let file2 = src_dir.join("f2.txt");
        fs::write(&file2, "Second text string.").unwrap();

        // Create a subdirectory
        let sub_dir = src_dir.join("sub");
        fs::create_dir_all(&sub_dir).unwrap();
        let file3 = sub_dir.join("f3.txt");
        fs::write(&file3, "Nested text string.").unwrap();

        // Create a UNIX symbolic link
        let symlink_path = src_dir.join("link_f1");
        std::os::unix::fs::symlink("f1.txt", &symlink_path).unwrap();

        // Compress
        let archive_zip = temp_dir.path().join("archive.zip");
        ZipUtil::zip_directory(&src_dir, &archive_zip).unwrap();
        assert!(archive_zip.exists());

        // Decompress
        let ext_dir = temp_dir.path().join("extracted");
        ZipUtil::unzip_file(&archive_zip, &ext_dir).unwrap();

        // Assert identity
        assert_eq!(fs::read_to_string(ext_dir.join("f1.txt")).unwrap(), "First text string.");
        assert_eq!(fs::read_to_string(ext_dir.join("f2.txt")).unwrap(), "Second text string.");
        assert_eq!(fs::read_to_string(ext_dir.join("sub/f3.txt")).unwrap(), "Nested text string.");

        // Symlink check
        let extracted_symlink = ext_dir.join("link_f1");
        assert!(extracted_symlink.is_symlink());
        let link_target = fs::read_link(&extracted_symlink).unwrap();
        assert_eq!(link_target.to_str().unwrap(), "f1.txt");
    }
}
