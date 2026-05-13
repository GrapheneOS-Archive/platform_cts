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

//! Chunk android-xts.zip using FastCDC.

use anyhow::{Context, Result};
use clap::Parser;
use cts_chunker::chunk_util::{self, IndexEntry};
use cts_chunker::zip_util::ZipUtil;
use std::fs;
use std::os::unix::fs::MetadataExt;
use std::path::PathBuf;
use std::time::Instant;
use walkdir::WalkDir;

#[derive(Parser, Debug)]
struct Args {
    #[arg(long, help = "Path to a zip file to chunk")]
    source_zip_path: PathBuf,

    #[arg(
        long,
        help = "Path to chunked zip file. If unset, it will be saved as [source_zip_path]-chunked.zip."
    )]
    output_zip_path: Option<PathBuf>,

    #[arg(long, default_value_t = 32, help = "Average chunk size in KB")]
    avg_chunk_size_kb: usize,
}

fn main() -> Result<()> {
    let total_start_time = Instant::now();
    let args = Args::parse();
    let source_zip_path = args.source_zip_path;

    let output_zip_path = match args.output_zip_path {
        Some(path) => path,
        None => {
            let base = source_zip_path
                .file_stem()
                .ok_or_else(|| anyhow::anyhow!("Invalid source zip path"))?
                .to_string_lossy();
            source_zip_path.with_file_name(format!("{}-chunked.zip", base))
        }
    };

    let temp_dir =
        tempfile::tempdir().with_context(|| "Failed to create a healthy temporary directory")?;
    let temp_dir_path = temp_dir.path();

    // 1. Unzip original archive
    println!("Unzipping {:?}...", source_zip_path);
    let start_time = Instant::now();
    let extract_dir = temp_dir_path.join("extracted");
    ZipUtil::unzip_file(&source_zip_path, &extract_dir)
        .with_context(|| format!("Failed to unzip source archive: {:?}", source_zip_path))?;
    let unzip_duration = start_time.elapsed();

    // 2. Chunk all files recursively
    println!("Chunking all files...");
    let start_time = Instant::now();
    let chunked_dir = temp_dir_path.join("chunked");
    let chunks_dir = chunked_dir.join(chunk_util::CHUNKS_DIR_NAME);
    fs::create_dir_all(&chunks_dir)
        .with_context(|| format!("Failed to create directory: {:?}", chunks_dir))?;

    let mut index = Vec::new();

    for entry in WalkDir::new(&extract_dir).follow_links(false) {
        let entry = entry.with_context(|| "Walkdir failed accessing directory layout")?;
        let file_path = entry.path();
        let st_metadata = fs::symlink_metadata(file_path)
            .with_context(|| format!("Failed to query file metadata: {:?}", file_path))?;

        // Skip directories
        if st_metadata.is_dir() {
            continue;
        }

        let rel_path = file_path.strip_prefix(&extract_dir)?;
        let rel_path_str = rel_path.to_string_lossy().replace('\\', "/");

        println!("Chunking {}...", rel_path_str);

        let mut symlink_target = None;
        let mut chunks = Vec::new();

        if st_metadata.file_type().is_symlink() {
            let link = fs::read_link(file_path)
                .with_context(|| format!("Failed to read link for: {:?}", file_path))?;
            symlink_target = Some(link.to_string_lossy().into_owned());
        } else if st_metadata.is_file() {
            chunks = chunk_util::chunk_file(file_path, &chunks_dir, args.avg_chunk_size_kb)
                .with_context(|| format!("Failed chunking logic on: {:?}", file_path))?;
        }

        index.push(IndexEntry {
            path: rel_path_str,
            mode: st_metadata.mode(),
            symlink_target,
            chunks,
        });
    }
    let chunk_duration = start_time.elapsed();

    // 3. Save global chunks index catalog
    let index_path = chunked_dir.join(chunk_util::CHUNKS_INDEX_FILENAME);
    let index_file = fs::File::create(&index_path)
        .with_context(|| format!("Failed to construct index file: {:?}", index_path))?;
    serde_json::to_writer_pretty(index_file, &index)
        .with_context(|| "Failed to serialize metadata schema layout JSON")?;

    // 4. Package directory into output archive
    println!("Zipping the chunked directory to {:?}...", output_zip_path);
    let start_time = Instant::now();
    ZipUtil::zip_directory(&chunked_dir, &output_zip_path)
        .with_context(|| format!("Compression assembly failed onto: {:?}", output_zip_path))?;
    let zip_duration = start_time.elapsed();

    println!("Extracting the zip file took {:.2}s", unzip_duration.as_secs_f64());
    println!("Chunking the package took {:.2}s", chunk_duration.as_secs_f64());
    println!(
        "Compressing the chunked package into a new zip file took {:.2}s",
        zip_duration.as_secs_f64()
    );
    println!("Total time: {:.2}s", total_start_time.elapsed().as_secs_f64());

    Ok(())
}
