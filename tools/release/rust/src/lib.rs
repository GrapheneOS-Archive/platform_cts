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

//! FastCDC-based zip chunker and restorer library for Android release test suites.

/// Chunking logic using the FastCDC algorithm and SHA-256 digest index mapping.
pub mod chunk_util;

/// Compress and decompress folders, preserving modification time, permissions, and symlinks.
pub mod zip_util;
