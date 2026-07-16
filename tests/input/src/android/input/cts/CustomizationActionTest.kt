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
package android.input.cts

import android.hardware.input.SimpleCustomizationAction
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_API_V2
import com.android.hardware.input.Flags.FLAG_SUPPORT_POEM_INPUT_CUSTOMIZATION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(
  FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION,
  FLAG_SUPPORT_POEM_INPUT_CUSTOMIZATION,
)
class CustomizationActionTest {
    @get:Rule
    val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    fun testSimpleCustomizationAction_validCreationAndFields() {
        val actionType = SimpleCustomizationAction.TYPE_SCREEN_CAPTURE
        val action = SimpleCustomizationAction(actionType)

        // Verify the specific simple action type.
        assertEquals(actionType, action.type)
    }

    @Test
    fun testSimpleCustomizationAction_equalsAndHashCode() {
        val typeA = SimpleCustomizationAction.TYPE_BACK
        val typeB = SimpleCustomizationAction.TYPE_VOLUME_UP

        val action1 = SimpleCustomizationAction(typeA)
        val action2 = SimpleCustomizationAction(typeA)
        val action3 = SimpleCustomizationAction(typeB)

        // Verify equality
        assertEquals(action1, action2)
        assertNotEquals(action1, action3)
        assertNotEquals(null, action1)

        // Verify hashCode
        assertEquals(action1.hashCode(), action2.hashCode())
        assertNotEquals(action1.hashCode(), action3.hashCode())
    }

    @Test
    fun testSimpleCustomizationAction_validation() {
        // Test lower bound
        assertThrows(IllegalArgumentException::class.java) {
            SimpleCustomizationAction(0)
        }

        // Test negative value
        assertThrows(IllegalArgumentException::class.java) {
            SimpleCustomizationAction(-1)
        }
    }

    @Test
    fun testSimpleCustomizationAction_allValidTypesCovered() {
        // Ensure common types don't throw during creation
        val typesToVerify = intArrayOf(
            SimpleCustomizationAction.TYPE_BACK,
            SimpleCustomizationAction.TYPE_BRIGHTNESS_DOWN,
            SimpleCustomizationAction.TYPE_BRIGHTNESS_UP,
            SimpleCustomizationAction.TYPE_MEDIA_PLAY_PAUSE,
            SimpleCustomizationAction.TYPE_VOLUME_UP,
            SimpleCustomizationAction.TYPE_VOLUME_MUTE
        )

        for (type in typesToVerify) {
            val action = SimpleCustomizationAction(type)
            assertEquals(type, action.type)
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_API_V2)
    fun testSimpleCustomizationAction_apiV2TypesCovered() {
        val typesToVerify = intArrayOf(
            SimpleCustomizationAction.TYPE_COPY,
            SimpleCustomizationAction.TYPE_PASTE,
            SimpleCustomizationAction.TYPE_CUT,
            SimpleCustomizationAction.TYPE_SWITCH_INPUT_LANGUAGE
        )

        for (type in typesToVerify) {
            val action = SimpleCustomizationAction(type)
            assertEquals(type, action.type)
        }
    }
}
