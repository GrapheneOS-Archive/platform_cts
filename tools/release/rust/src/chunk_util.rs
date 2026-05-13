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
use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use std::fs;
use std::io::Write;
use std::path::Path;

/// The subdirectory name within the zipped bundle where uniquely chunked file blocks are stored.
pub const CHUNKS_DIR_NAME: &str = "_chunks";

/// The filename of the generated JSON index that maps archive file paths back to their chunks.
pub const CHUNKS_INDEX_FILENAME: &str = "_chunks_index.json";

/// Metadata descriptor for an individual file chunk.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ChunkInfo {
    /// The SHA-256 hex digest identifier of the unique chunk file.
    pub sha256: String,
    /// The offset in bytes where this chunk resides in the original unchunked file.
    pub offset: u64,
}

/// Descriptor mapping a file target to its chunks, mode, and symlink target.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct IndexEntry {
    /// The relative path of the file or symbolic link inside the zipped package.
    pub path: String,
    /// The UNIX file permission mode (e.g. read, write, execute bits).
    pub mode: u32,
    /// The destination link target if this entry represents a UNIX symbolic link.
    pub symlink_target: Option<String>,
    /// The list of constituent chunks making up the target file's content.
    pub chunks: Vec<ChunkInfo>,
}

/// Divides a file into content-defined chunks using FastCDC and saves the unique blocks.
pub fn chunk_file(
    path: &Path,
    chunks_dir: &Path,
    avg_chunk_size_kb: usize,
) -> Result<Vec<ChunkInfo>> {
    let metadata = fs::symlink_metadata(path)
        .with_context(|| format!("Failed to query metadata for file: {:?}", path))?;
    if metadata.len() == 0 {
        return Ok(Vec::new());
    }

    if !chunks_dir.exists() {
        fs::create_dir_all(chunks_dir)
            .with_context(|| format!("Failed to create chunks directory: {:?}", chunks_dir))?;
    }

    let file = fs::File::open(path)?;
    let avg_size = avg_chunk_size_kb * 1024;
    let min_size = avg_size / 4;
    let max_size = avg_size * 4;

    let chunker = fastcdc::v2020::StreamCDC::with_level(
        file,
        min_size,
        avg_size,
        max_size,
        fastcdc::v2020::Normalization::Level2,
    );

    let mut chunk_infos = Vec::new();
    let mut seen_chunks = HashSet::new();

    for result in chunker {
        let chunk = result?;
        let hash = ring::digest::digest(&ring::digest::SHA256, &chunk.data);
        let hash_str = hex::encode(hash);

        if !seen_chunks.contains(&hash_str) {
            seen_chunks.insert(hash_str.clone());
            let chunk_path = chunks_dir.join(&hash_str);
            fs::write(&chunk_path, &chunk.data)?;
        }

        chunk_infos.push(ChunkInfo { sha256: hash_str, offset: chunk.offset });
    }

    Ok(chunk_infos)
}

/// Rebuilds the target file by concatenating its unique chunks in sequence.
pub fn restore_file(path: &Path, chunks_dir: &Path, chunks: &[ChunkInfo]) -> Result<()> {
    if let Some(parent) = path.parent() {
        if !parent.exists() {
            fs::create_dir_all(parent).with_context(|| {
                format!("Failed to create parent folder structure for file: {:?}", path)
            })?;
        }
    }

    let mut output_file = fs::File::create(path)
        .with_context(|| format!("Failed to create target restored file: {:?}", path))?;

    for chunk_info in chunks {
        let chunk_path = chunks_dir.join(&chunk_info.sha256);
        let chunk_data = fs::read(&chunk_path)?;
        output_file.write_all(&chunk_data)?;
    }

    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use tempfile::TempDir;

    #[test]
    fn test_empty_file() {
        let temp_dir = TempDir::new().unwrap();
        let file_path = temp_dir.path().join("empty.txt");
        fs::write(&file_path, "").unwrap();

        let chunks_dir = temp_dir.path().join("chunks");
        let chunks = chunk_file(&file_path, &chunks_dir, 32).unwrap();
        assert!(chunks.is_empty());

        let restored_path = temp_dir.path().join("restored_empty.txt");
        restore_file(&restored_path, &chunks_dir, &chunks).unwrap();
        assert!(restored_path.exists());
        assert_eq!(fs::read_to_string(&restored_path).unwrap(), "");
    }

    #[test]
    fn test_chunk_and_restore_identity() {
        let temp_dir = TempDir::new().unwrap();
        let file_path = temp_dir.path().join("sample.txt");
        let original_content =
            "Content defined chunking (CDC) logic translation in Rust.\n".repeat(200);
        fs::write(&file_path, &original_content).unwrap();

        let chunks_dir = temp_dir.path().join("chunks");
        let chunks = chunk_file(&file_path, &chunks_dir, 32).unwrap();
        assert!(!chunks.is_empty());

        let restored_path = temp_dir.path().join("sample_restored.txt");
        restore_file(&restored_path, &chunks_dir, &chunks).unwrap();
        assert!(restored_path.exists());

        let restored_content = fs::read_to_string(&restored_path).unwrap();
        assert_eq!(original_content, restored_content);
    }
}
