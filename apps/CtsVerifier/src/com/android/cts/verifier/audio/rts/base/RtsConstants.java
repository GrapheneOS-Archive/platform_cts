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

package com.android.cts.verifier.audio.rts.base;

import android.mediapc.cts.common.RequirementConstants;

/** Shared host-safe constants for RTS automated tests. */
public final class RtsConstants {
    private RtsConstants() {}

    // Intent Actions
    public static final String ACTION_START_RTS_TEST =
            "com.android.cts.verifier.action.START_RTS_TEST";
    public static final String ACTION_LIST_TESTS = "com.android.cts.verifier.action.LIST_TESTS";
    public static final String ACTION_RTS_TEST_FINISHED =
            "com.android.cts.verifier.action.RTS_TEST_FINISHED";
    public static final String ACTION_SET_TEST_RESULTS =
            "com.android.cts.verifier.action.SET_TEST_RESULTS";

    // Intent Extras
    public static final String EXTRA_TEST_FQCN = "test_fqcn";
    public static final String EXTRA_PORT = "port";
    public static final String EXTRA_AUDIO_API = "audio_api";
    public static final String EXTRA_TEST_STATUS = "test_status";
    public static final String EXTRA_TEST_MESSAGE = "test_message";
    public static final String EXTRA_START_TIME_MS = "start_time_ms";
    public static final String EXTRA_END_TIME_MS = "end_time_ms";
    public static final String EXTRA_DISPLAY_MODE = "display_mode";
    public static final String EXTRA_RIG_NAME = "rig_name";
    public static final String EXTRA_EXECUTION_TIMEOUT_SEC = "execution_timeout_sec";

    public static final int DEFAULT_EXECUTION_TIMEOUT_SEC = 300;

    // Display Mode values, mirrored from TestListActivity.DisplayMode.
    public static final String DISPLAY_MODE_UNFOLDED = "unfolded";
    public static final String DISPLAY_MODE_FOLDED = "folded";

    public static final String REPORT_LOG_DIR = "ReportLogFiles";

    // Media Performance Class Report Log path relative to external storage
    public static final String MPC_REPORT_LOG_RELATIVE_PATH =
            REPORT_LOG_DIR + "/" + RequirementConstants.REPORT_LOG_NAME + ".reportlog.json";
}
