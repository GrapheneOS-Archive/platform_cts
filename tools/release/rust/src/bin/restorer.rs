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

//! Restore original package from a chunked directory.

use anyhow::{Context, Result};
use clap::Parser;
use cts_chunker::chunk_util::{self, IndexEntry};
use std::fs;
use std::os::unix::fs::PermissionsExt;
use std::path::PathBuf;
use std::time::Instant;

#[derive(Parser, Debug)]
struct Args {
    #[arg(long, help = "Path to the chunked directory")]
    chunked_dir_path: PathBuf,

    #[arg(long, help = "Path to output directory where files will be restored")]
    output_dir_path: PathBuf,
}

fn main() -> Result<()> {
    let args = Args::parse();
    let chunked_dir_path = args.chunked_dir_path;
    let restored_dir = args.output_dir_path;

    // 1. Parse index JSON file directly from the chunked directory
    println!("Loading the index file _chunks_index.json from {:?}", chunked_dir_path);
    let index_path = chunked_dir_path.join(chunk_util::CHUNKS_INDEX_FILENAME);
    let index_file = fs::File::open(&index_path)
        .with_context(|| format!("Unable to locate required index catalog at: {:?}", index_path))?;
    let reader = std::io::BufReader::new(index_file);
    let index: Vec<IndexEntry> =
        serde_json::from_reader(reader).with_context(|| "Index catalog parsing failed")?;

    // 2. Restore filesystem items
    println!("Restoring modules to {:?}", restored_dir);
    let restore_start_time = Instant::now();
    fs::create_dir_all(&restored_dir).with_context(|| {
        format!("Failed creating restored destination folder: {:?}", restored_dir)
    })?;
    let chunks_dir = chunked_dir_path.join(chunk_util::CHUNKS_DIR_NAME);

    let mut symlinks = Vec::new();

    for entry in &index {
        let rel_path = &entry.path;
        let target_path = restored_dir.join(rel_path);

        if entry.symlink_target.is_some() {
            symlinks.push(entry.clone());
            continue;
        }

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
    println!("Restoring modules took {:.2}s", restore_start_time.elapsed().as_secs_f64());

    // 3. Clean up the chunked directory after successful restoration
    println!("Cleaning up the chunked directory: {:?}", chunked_dir_path);
    let clean_up_start_time = Instant::now();
    fs::remove_dir_all(&chunked_dir_path)
        .with_context(|| format!("Failed to clean up chunked directory: {:?}", chunked_dir_path))?;
    println!(
        "Cleaning up the chunked directory took {:.2}s",
        clean_up_start_time.elapsed().as_secs_f64()
    );

    Ok(())
}
