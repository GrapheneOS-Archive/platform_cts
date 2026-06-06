#!/bin/bash
# Copyright 2026 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

if [[ -z "${ANDROID_BUILD_TOP}" ]]; then
  echo "ERROR: ANDROID_BUILD_TOP not set. Please run \`source build/envsetup.sh\`"
  exit 1
fi
if [[ -z "${ANDROID_PRODUCT_OUT}" ]]; then
  echo "ERROR: lunch target is not set!"
  exit 1
fi

# --- Get absolute path to the proto directory ---
SCRIPT_DIR=$( cd -- "$( dirname -- "${BASH_SOURCE[0]}" )" &> /dev/null && pwd )
PROTO_DIR=$( cd -- "${SCRIPT_DIR}/../proto" &> /dev/null && pwd )
echo "Proto directory: ${PROTO_DIR}"

# --- Build the correct aprotoc target from Android.bp ---
echo "Building protobuf files..."
if ! m -j audio_rts_api_proto_py_gen; then
    echo "ERROR: Build failed. See errors above."
    exit 1
fi
echo "Build successful."

# --- Find the generated files ---
echo "Searching for generated protobuf directory..."
GEN_DIR=$(find "${ANDROID_BUILD_TOP}/out/soong/.intermediates/cts/apps/AudioRTS/proto" -type d -name "audio_rts_api_proto_py_gen" | head -n 1)

if [[ -z "${GEN_DIR}" ]]; then
    echo "ERROR: Build succeeded, but could not find the intermediate directory for generated files."
    exit 1
fi
echo "Found intermediate directory: ${GEN_DIR}"

PB2_FILE="${GEN_DIR}/gen/audio_rts_api_pb2.py"
PB2_GRPC_FILE="${GEN_DIR}/gen/audio_rts_api_pb2_grpc.py"

# --- Check for generated files ---
if ! [[ -f "${PB2_FILE}" ]]; then
    echo "ERROR: Found intermediate directory, but missing file: ${PB2_FILE}"
    exit 1
fi
if ! [[ -f "${PB2_GRPC_FILE}" ]]; then
    echo "ERROR: Found intermediate directory, but missing file: ${PB2_GRPC_FILE}"
    exit 1
fi
echo "Found pb2 file: ${PB2_FILE}"
echo "Found pb2_grpc file: ${PB2_GRPC_FILE}"

# --- Copy generated files to local directory ---
echo "Copying generated files to ${PROTO_DIR}"
cp "${PB2_FILE}" "${PROTO_DIR}/"
cp "${PB2_GRPC_FILE}" "${PROTO_DIR}/"

echo "Successfully updated protobuf files."
