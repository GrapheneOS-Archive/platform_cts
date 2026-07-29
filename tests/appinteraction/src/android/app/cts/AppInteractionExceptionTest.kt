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

package android.app.cts

import android.app.AppInteractionDeniedException
import android.app.AppInteractionException
import android.os.Bundle
import android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.google.common.truth.Truth.assertThat
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppInteractionExceptionTest {

    @Test
    fun testAppInteractionDeniedException_defaultConstructor_hasEmptyExtras() {
        val exception = AppInteractionDeniedException("message", AppInteractionDeniedException.REASON_USER_DENIED)
        assertThat(exception.message).isEqualTo("message")
        assertThat(exception.reason).isEqualTo(AppInteractionDeniedException.REASON_USER_DENIED)

        val parentException: AppInteractionException = exception
        assertThat(parentException.extras.isEmpty).isTrue()
    }

    @Test
    fun testAppInteractionDeniedException_customExtras() {
        val extras = Bundle().apply { putString("key", "value") }
        val exception = AppInteractionDeniedException("message", AppInteractionDeniedException.REASON_USER_DENIED, extras)
        assertThat(exception.message).isEqualTo("message")
        assertThat(exception.reason).isEqualTo(AppInteractionDeniedException.REASON_USER_DENIED)

        val parentException: AppInteractionException = exception
        assertThat(parentException.extras.getString("key")).isEqualTo("value")
    }

    companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()
    }
}
