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

package android.devicepolicy.cts;

import static com.google.common.truth.Truth.assertThat;

import android.app.admin.UnsupportedHardwareException;
import android.app.admin.flags.Flags;

import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.ApiTest;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(BedsteadJUnit4.class)
@RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING_MEMORY_TAGGING_EXTENSION)
public final class UnsupportedHardwareExceptionTest {

    private static final String MESSAGE = "Unsupported hardware feature";

    @ApiTest(
            apis = {
                "android.app.admin.UnsupportedHardwareException#UnsupportedHardwareException(String)",
                "android.app.admin.UnsupportedHardwareException#UnsupportedHardwareException"
            })
    @Test
    public void constructor_setsMessage() {
        UnsupportedHardwareException exception = new UnsupportedHardwareException(MESSAGE);

        assertThat(exception.getMessage()).isEqualTo(MESSAGE);
    }

    @ApiTest(
            apis = {
                "android.app.admin.UnsupportedHardwareException#UnsupportedHardwareException(String)",
                "android.app.admin.UnsupportedHardwareException#UnsupportedHardwareException"
            })
    @Test
    public void isInstanceOfIllegalStateException() {
        UnsupportedHardwareException exception = new UnsupportedHardwareException(MESSAGE);

        assertThat(exception).isInstanceOf(IllegalStateException.class);
    }
}
