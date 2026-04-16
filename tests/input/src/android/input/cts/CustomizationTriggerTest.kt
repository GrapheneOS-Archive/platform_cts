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

import android.hardware.input.CustomizationTrigger
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests for the CustomizationTrigger APIs.
 */
@SmallTest
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION)
class CustomizationTriggerTest {
    @get:Rule
    val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    // TODO(b/509392172): Add test for invalid keycode.
    @Test
    fun testCreateTriggerForKey() {
        val trigger = CustomizationTrigger.createTriggerForKey(
            CustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
        )
        assertThat(trigger.type).isEqualTo(CustomizationTrigger.TRIGGER_TYPE_KEY)
        assertThat(trigger.keyCode).isEqualTo(CustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1)
    }

    @Test
    fun testEqualsAndHashCode() {
        val trigger1 = CustomizationTrigger.createTriggerForKey(
            CustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
        )
        val trigger2 = CustomizationTrigger.createTriggerForKey(
            CustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
        )
        val trigger3 = CustomizationTrigger.createTriggerForKey(
            CustomizationTrigger.CUSTOMIZABLE_KEYCODE_F2
        )

        assertThat(trigger1).isEqualTo(trigger2)
        assertThat(trigger1.hashCode()).isEqualTo(trigger2.hashCode())

        assertThat(trigger1).isNotEqualTo(trigger3)
        assertThat(trigger1.hashCode()).isNotEqualTo(trigger3.hashCode())

        assertThat(trigger1).isNotEqualTo(null)
    }
}
