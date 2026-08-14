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

package android.app.notification.current.cts;

import static com.google.common.truth.Truth.assertThat;

import android.provider.DeviceConfig;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.Test;
import org.junit.runner.RunWith;

/** CTS test to verify that the default nls_completion_duration_ms key is as expected. */
@RunWith(AndroidJUnit4.class)
public class NlsCompletionDurationConfigTest {
    private static final String NLS_COMPLETION_DURATION_MS_KEY = "nls_completion_duration_ms";
    private static final long EXPECTED_NLS_COMPLETION_DURATION_MS = 10_000L;

    @Test
    public void defaultNlsCompletionDuration() {
        assertThat(
                        SystemUtil.runWithShellPermissionIdentity(
                                () ->
                                        DeviceConfig.getLong(
                                                DeviceConfig.NAMESPACE_SYSTEMUI,
                                                NLS_COMPLETION_DURATION_MS_KEY,
                                                EXPECTED_NLS_COMPLETION_DURATION_MS)))
                .isEqualTo(EXPECTED_NLS_COMPLETION_DURATION_MS);
    }
}
