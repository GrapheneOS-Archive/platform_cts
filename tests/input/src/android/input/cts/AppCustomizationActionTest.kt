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

import android.content.ComponentName
import android.content.Intent
import android.hardware.input.AppCustomizationAction
import android.net.Uri
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.compatibility.common.util.ApiTest
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION
import com.android.hardware.input.Flags.FLAG_SUPPORT_POEM_INPUT_CUSTOMIZATION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class AppCustomizationActionTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val testComponent = ComponentName("com.example.app", "com.example.app.MainActivity")
    private val testComponent2 =
        ComponentName("com.example.other", "com.example.other.TargetActivity")
    private val testUri = Uri.parse("https://www.google.com")
    private val testUri2 = Uri.parse("https://www.android.com")

    @Test
    @ApiTest(
      apis = [
        "android.hardware.input.AppCustomizationAction#getComponent",
        "android.hardware.input.AppCustomizationAction#getData",
        "android.hardware.input.AppCustomizationAction#getIntentAction",
        "android.hardware.input.AppCustomizationAction.Builder#setData",
        "android.hardware.input.AppCustomizationAction.Builder#build",
      ]
    )
    fun testAppCustomizationAction_validCreationAndFields() {
        val action =
            AppCustomizationAction.Builder(testComponent, Intent.ACTION_VIEW)
                .setData(testUri)
                .build()

        // Verify properties
        assertEquals(testComponent, action.component)
        assertEquals(Intent.ACTION_VIEW, action.intentAction)
        assertEquals(testUri, action.data)
    }

    @Test
    @ApiTest(
      apis = [
        "android.hardware.input.AppCustomizationAction#getComponent",
        "android.hardware.input.AppCustomizationAction#getData",
        "android.hardware.input.AppCustomizationAction#getIntentAction",
        "android.hardware.input.AppCustomizationAction.Builder#build",
      ]
    )
    fun testAppCustomizationAction_optionalParametersDefaultToNull() {
        val action = AppCustomizationAction.Builder(testComponent, Intent.ACTION_MAIN).build()

        assertEquals(testComponent, action.component)
        assertEquals(Intent.ACTION_MAIN, action.intentAction)
        assertNull(action.data)
    }

    @Test
    fun testAppCustomizationAction_actionStringValidation() {
        // Verify builder throws IllegalArgumentException for unsupported action strings
        assertThrows(IllegalArgumentException::class.java) {
            AppCustomizationAction.Builder(testComponent, "android.intent.action.UNSUPPORTED")
        }
    }

    @Test
    @ApiTest(
      apis = [
        "android.hardware.input.AppCustomizationAction.Builder#build",
        "android.hardware.input.AppCustomizationAction.Builder#setData",
      ]
    )
    fun testAppCustomizationAction_equalsAndHashCode() {
        val action1 =
            AppCustomizationAction.Builder(testComponent, Intent.ACTION_VIEW)
                .setData(testUri)
                .build()

        val action2 =
            AppCustomizationAction.Builder(testComponent, Intent.ACTION_VIEW)
                .setData(testUri)
                .build()

        // Single-field difference variations
        val actionDiffComponent =
            AppCustomizationAction.Builder(testComponent2, Intent.ACTION_VIEW)
                .setData(testUri)
                .build()

        val actionDiffAction =
            AppCustomizationAction.Builder(testComponent, Intent.ACTION_MAIN)
                .setData(testUri)
                .build()

        val actionDiffData =
            AppCustomizationAction.Builder(testComponent, Intent.ACTION_VIEW)
                .setData(testUri2)
                .build()

        // Verify equality
        assertEquals(action1, action2)
        assertFalse(action1.equals(actionDiffComponent))
        assertFalse(action1.equals(actionDiffAction))
        assertFalse(action1.equals(actionDiffData))
        assertFalse(action1.equals(null))
        assertNotNull(action1)

        // Verify hashCode
        assertEquals(action1.hashCode(), action2.hashCode())
        assertNotEquals(action1.hashCode(), actionDiffComponent.hashCode())
        assertNotEquals(action1.hashCode(), actionDiffAction.hashCode())
        assertNotEquals(action1.hashCode(), actionDiffData.hashCode())
    }
}
