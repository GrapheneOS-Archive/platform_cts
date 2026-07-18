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

import android.app.AppInteractionAccessInfo
import android.os.Parcel
import android.permission.flags.Flags
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppInteractionAccessInfoTest {
    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @ApiTest(
        apis =
            [
                "android.app.AppInteractionAccessInfo#getInteractorPackageName",
                "android.app.AppInteractionAccessInfo#getTargetPackageName",
                "android.app.AppInteractionAccessInfo#isAppFunctionSupported",
                "android.app.AppInteractionAccessInfo#isComputerControlSupported",
                "android.app.AppInteractionAccessInfo#getAccessFlags",
            ]
    )
    @Test
    fun create() {
        val appInteractionAccessInfo = AppInteractionAccessInfo("a", "b", true, false, 2)

        assertThat(appInteractionAccessInfo.interactorPackageName).isEqualTo("a")
        assertThat(appInteractionAccessInfo.targetPackageName).isEqualTo("b")
        assertThat(appInteractionAccessInfo.isAppFunctionSupported).isTrue()
        assertThat(appInteractionAccessInfo.isComputerControlSupported).isFalse()
        assertThat(appInteractionAccessInfo.accessFlags).isEqualTo(2)
    }

    @Test
    fun createFromParcel() {
        val appInteractionAccessInfo = AppInteractionAccessInfo("a", "b", true, false, 2)
        val restored = parcelAndUnparcel(appInteractionAccessInfo)

        assertThat(restored.interactorPackageName).isEqualTo("a")
        assertThat(restored.targetPackageName).isEqualTo("b")
        assertThat(restored.isAppFunctionSupported).isTrue()
        assertThat(restored.isComputerControlSupported).isFalse()
        assertThat(restored.accessFlags).isEqualTo(2)
    }

    @Test
    fun createFromInvalidParcel_shouldFail() {
        assertThrows(NullPointerException::class.java) {
            AppInteractionAccessInfo.CREATOR.createFromParcel(Parcel.obtain())
        }
    }

    private fun parcelAndUnparcel(original: AppInteractionAccessInfo): AppInteractionAccessInfo {
        val parcel = Parcel.obtain()
        try {
            original.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            return AppInteractionAccessInfo.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }
}
