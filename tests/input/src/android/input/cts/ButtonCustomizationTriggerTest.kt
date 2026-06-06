/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package android.input.cts

import android.hardware.input.ButtonCustomizationTrigger
import android.hardware.input.ButtonCustomizationTrigger.CUSTOMIZABLE_BUTTON_FORWARD
import android.hardware.input.ButtonCustomizationTrigger.CUSTOMIZABLE_BUTTON_TERTIARY
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.hardware.input.Flags
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests for the [ButtonCustomizationTrigger] API.
 *
 * Build/Install/Run: atest CtsInputTestCases:ButtonCustomizationTriggerTest
 */
@SmallTest
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(
  Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION,
  Flags.FLAG_SUPPORT_POEM_INPUT_CUSTOMIZATION,
)
class ButtonCustomizationTriggerTest {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    fun testConstructorAndGetters() {
        val trigger = ButtonCustomizationTrigger(CUSTOMIZABLE_BUTTON_TERTIARY)
        assertEquals(CUSTOMIZABLE_BUTTON_TERTIARY, trigger.getButtonCode())
    }

    @Test
    fun testEqualsAndHashCode() {
        val trigger1 = ButtonCustomizationTrigger(CUSTOMIZABLE_BUTTON_TERTIARY)
        val trigger2 = ButtonCustomizationTrigger(CUSTOMIZABLE_BUTTON_TERTIARY)
        val trigger3 = ButtonCustomizationTrigger(CUSTOMIZABLE_BUTTON_FORWARD)

        assertThat(trigger1).isEqualTo(trigger2)
        assertThat(trigger1.hashCode()).isEqualTo(trigger2.hashCode())

        assertThat(trigger1).isNotEqualTo(trigger3)
        assertThat(trigger1.hashCode()).isNotEqualTo(trigger3.hashCode())

        assertThat(trigger1).isNotEqualTo(null)
    }

    @Test
    fun testConstructor_unsupportedButton_throwsException() {
        // The primary button is intentionally excluded from customization
        assertThrows(IllegalArgumentException::class.java) {
            ButtonCustomizationTrigger(MotionEvent.BUTTON_PRIMARY)
        }
    }
}
