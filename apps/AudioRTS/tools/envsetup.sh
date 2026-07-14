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

# Sourced script to set up the Audio RTS Python environment.
# Must be sourced from the root of the AudioRTS directory (cts/apps/AudioRTS).

if [[ "${BASH_SOURCE[0]}" == "${0}" ]]; then
    echo "ERROR: Script must be sourced with 'source tools/envsetup.sh'" >&2
    exit 1
fi

SCRIPT_DIR=$( cd -- "$( dirname -- "${BASH_SOURCE[0]}" )" &> /dev/null && pwd )
export AUDIO_RTS_TOP=$( cd -- "${SCRIPT_DIR}/.." &> /dev/null && pwd )
echo "AUDIO_RTS_TOP=${AUDIO_RTS_TOP}"

export PYTHONPATH="${AUDIO_RTS_TOP}:${AUDIO_RTS_TOP}/runners:${AUDIO_RTS_TOP}/proto:${PYTHONPATH}"

# When inside an AOSP tree, inject intermediate protobuf output paths
if [[ -n "${ANDROID_BUILD_TOP}" ]]; then
    METRICS_GEN="${ANDROID_BUILD_TOP}/out/soong/.intermediates/platform_testing/libraries/schema-test-metrics/ctsv_audio_test_metrics_protos_full_py_gen/gen"
    RTS_API_GEN="${ANDROID_BUILD_TOP}/out/soong/.intermediates/cts/apps/AudioRTS/proto/audio_rts_api_proto_py_gen/gen"
    export PYTHONPATH="${METRICS_GEN}:${RTS_API_GEN}:${PYTHONPATH}"
fi

echo "PYTHONPATH configured: $PYTHONPATH"

# Prevent Python from writing bytecode (.pyc) files to the source tree
export PYTHONDONTWRITEBYTECODE=1
echo "PYTHONDONTWRITEBYTECODE=1 (Bytecode generation disabled)"

python3 -c "import mobly" >/dev/null 2>&1 || \
    echo "WARNING: Mobly Python package not found in current environment." >&2

echo "Audio RTS environment setup complete."
