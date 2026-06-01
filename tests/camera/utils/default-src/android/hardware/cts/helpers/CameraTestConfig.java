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

package android.hardware.cts.helpers;

/**
 * Configuration constants for Camera CTS tests.
 *
 * This class is separated from the main test helpers to allow for different configurations
 * between internal development and the Android Open Source Project (AOSP) releases. For example,
 * certain features or test arguments might be supported in internal testing but not exposed
 * or relevant in the public version.
 */
public final class CameraTestConfig {
    /**
     * Whether the test infrastructure supports passing arguments to individual tests.
     * When true, tests can receive and process command-line arguments.
     */
    public static final boolean SUPPORT_ARGS = false;

    private CameraTestConfig() {}
}
