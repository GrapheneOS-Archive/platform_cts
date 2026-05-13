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

//! Restore original package from chunked zip file.

use anyhow::{Context, Result};
use clap::Parser;
use cts_chunker::chunk_util::{self, IndexEntry};
use cts_chunker::zip_util::ZipUtil;
use std::fs;
use std::os::unix::fs::PermissionsExt;
use std::path::PathBuf;
use std::time::Instant;

#[derive(Parser, Debug)]
struct Args {
    #[arg(long, help = "Path to a chunked zip file")]
    chunked_zip_path: PathBuf,

    #[arg(long, help = "Path to output directory. If unset, derived from ZIP name.")]
    output_dir: Option<PathBuf>,
}

fn main() -> Result<()> {
    let total_start_time = Instant::now();
    let args = Args::parse();
    let chunked_zip_path = args.chunked_zip_path;

    let restored_dir = match args.output_dir {
        Some(dir) => dir,
        None => {
            let path_str = chunked_zip_path.to_string_lossy();
            if let Some(stripped) = path_str.strip_suffix("-chunked.zip") {
                PathBuf::from(stripped)
            } else {
                let mut base = chunked_zip_path.clone();
                base.set_extension("");
                let base_str = base.to_string_lossy();
                PathBuf::from(format!("{}_restored", base_str))
            }
        }
    };

    let temp_dir =
        tempfile::tempdir().with_context(|| "Failed to create a healthy temporary directory")?;
    let temp_dir_path = temp_dir.path();

    // 1. Extract chunked archive
    println!("Unzipping {:?}...", chunked_zip_path);
    let start_time = Instant::now();
    let chunked_extract_dir = temp_dir_path.join("chunked");
    ZipUtil::unzip_file(&chunked_zip_path, &chunked_extract_dir)
        .with_context(|| "Extraction of chunked zip package failed")?;
    let unzip_duration = start_time.elapsed();

    // 2. Parse index JSON file
    let index_path = chunked_extract_dir.join(chunk_util::CHUNKS_INDEX_FILENAME);
    let index_file = fs::File::open(&index_path)
        .with_context(|| format!("Unable to locate required index catalog at: {:?}", index_path))?;
    let index: Vec<IndexEntry> =
        serde_json::from_reader(index_file).with_context(|| "Index catalog parsing failed")?;

    // 3. Restore filesystem items
    println!("Restoring files...");
    let start_time = Instant::now();
    fs::create_dir_all(&restored_dir).with_context(|| {
        format!("Failed creating restored destination folder: {:?}", restored_dir)
    })?;
    let chunks_dir = chunked_extract_dir.join(chunk_util::CHUNKS_DIR_NAME);

    let mut symlinks = Vec::new();

    for entry in &index {
        let rel_path = &entry.path;
        let target_path = restored_dir.join(rel_path);

        if entry.symlink_target.is_some() {
            symlinks.push(entry.clone());
            continue;
        }

        println!("Restoring {}...", rel_path);
        let chunks = entry.chunks.clone();
        chunk_util::restore_file(&target_path, &chunks_dir, &chunks)
            .with_context(|| format!("Restoration failed for item: {:?}", target_path))?;

        // Restore exact permission modes
        fs::set_permissions(&target_path, fs::Permissions::from_mode(entry.mode)).with_context(
            || format!("Failed applying permissions configuration on: {:?}", target_path),
        )?;
    }

    // Second pass: restore symlinks once parent folders are fully populated
    for entry in &symlinks {
        let rel_path = &entry.path;
        let target_path = restored_dir.join(rel_path);
        let link_target = entry.symlink_target.as_ref().unwrap();

        println!("Restoring {}...", rel_path);

        // Clean up any stale/existing items
        if target_path.exists() || target_path.is_symlink() {
            fs::remove_file(&target_path).with_context(|| {
                format!("Failed removing existing path element: {:?}", target_path)
            })?;
        }

        if let Some(parent) = target_path.parent() {
            if !parent.exists() {
                fs::create_dir_all(parent)?;
            }
        }

        // Recreate symlink
        std::os::unix::fs::symlink(link_target, &target_path).with_context(|| {
            format!("Symlink mapping failed from {:?} to {:?}", link_target, target_path)
        })?;
    }
    let restore_duration = start_time.elapsed();

    println!("Extracting the chunked zip file took {:.2}s", unzip_duration.as_secs_f64());
    println!("Restoring files took {:.2}s", restore_duration.as_secs_f64());
    println!("Total time: {:.2}s", total_start_time.elapsed().as_secs_f64());

    Ok(())
}
