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

import android.hardware.input.CustomizationAction
import android.hardware.input.SystemAction
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION)
class CustomizationActionTest {
    @get:Rule
    val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    fun testSystemAction_validCreationAndFields() {
        val actionType = SystemAction.SYSTEM_ACTION_TYPE_SCREEN_CAPTURE
        val action = SystemAction(actionType)

        // Verify the base customization type
        assertEquals(CustomizationAction.CUSTOMIZATION_TYPE_SYSTEM, action.customizationType)

        // Verify the specific system action type
        assertEquals(actionType, action.systemActionType)
    }

    @Test
    fun testSystemAction_equalsAndHashCode() {
        val typeA = SystemAction.SYSTEM_ACTION_TYPE_BACK
        val typeB = SystemAction.SYSTEM_ACTION_TYPE_VOLUME_UP

        val action1 = SystemAction(typeA)
        val action2 = SystemAction(typeA)
        val action3 = SystemAction(typeB)

        // Verify equality
        assertEquals(action1, action2)
        assertNotEquals(action1, action3)
        assertNotEquals(null, action1)

        // Verify hashCode
        assertEquals(action1.hashCode(), action2.hashCode())
        assertNotEquals(action1.hashCode(), action3.hashCode())
    }

    @Test
    fun testSystemAction_validation() {
        // Test lower bound
        assertThrows(IllegalArgumentException::class.java) {
            SystemAction(0)
        }

        // Test negative value
        assertThrows(IllegalArgumentException::class.java) {
            SystemAction(-1)
        }
    }

    @Test
    fun testSystemAction_allValidTypesCovered() {
        // Ensure common types don't throw during creation
        val typesToVerify = intArrayOf(
            SystemAction.SYSTEM_ACTION_TYPE_BACK,
            SystemAction.SYSTEM_ACTION_TYPE_BRIGHTNESS_DOWN,
            SystemAction.SYSTEM_ACTION_TYPE_BRIGHTNESS_UP,
            SystemAction.SYSTEM_ACTION_TYPE_MEDIA_PLAY_PAUSE,
            SystemAction.SYSTEM_ACTION_TYPE_VOLUME_UP,
            SystemAction.SYSTEM_ACTION_TYPE_VOLUME_MUTE
        )

        for (type in typesToVerify) {
            val action = SystemAction(type)
            assertEquals(type, action.systemActionType)
        }
    }
}
