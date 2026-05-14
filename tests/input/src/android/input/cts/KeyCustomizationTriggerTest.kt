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

import android.hardware.input.CustomizationTrigger.TRIGGER_TYPE_KEY
import android.hardware.input.KeyCustomizationTrigger
import android.hardware.input.KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
import android.hardware.input.KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F2
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.view.KeyEvent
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
 * Tests for the [KeyCustomizationTrigger] API.
 */
@SmallTest
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION)
class KeyCustomizationTriggerTest {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    fun testConstructorAndGetters() {
        val trigger = KeyCustomizationTrigger(CUSTOMIZABLE_KEYCODE_F1)

        assertEquals(TRIGGER_TYPE_KEY, trigger.getTriggerType())
        assertEquals(CUSTOMIZABLE_KEYCODE_F1, trigger.getKeyCode())
    }

    @Test
    fun testEqualsAndHashCode() {
        val trigger1 = KeyCustomizationTrigger(CUSTOMIZABLE_KEYCODE_F1)
        val trigger2 = KeyCustomizationTrigger(CUSTOMIZABLE_KEYCODE_F1)
        val trigger3 = KeyCustomizationTrigger(CUSTOMIZABLE_KEYCODE_F2)

        assertThat(trigger1).isEqualTo(trigger2)
        assertThat(trigger1.hashCode()).isEqualTo(trigger2.hashCode())

        assertThat(trigger1).isNotEqualTo(trigger3)
        assertThat(trigger1.hashCode()).isNotEqualTo(trigger3.hashCode())

        assertThat(trigger1).isNotEqualTo(null)
    }

    @Test
    fun testConstructor_unsupportedKey_throwsException() {
        // Standard keys like 'A' are not in the CustomizableKeyCode set
        assertThrows(IllegalArgumentException::class.java) {
            KeyCustomizationTrigger(KeyEvent.KEYCODE_A)
        }
    }

    @Test
    fun testToString() {
        val trigger = KeyCustomizationTrigger(CUSTOMIZABLE_KEYCODE_F1)
        val toString = trigger.toString()

        assertThat(toString).contains("TRIGGER_TYPE_KEY")
        assertThat(toString).contains("KEYCODE_F1")
    }
}
