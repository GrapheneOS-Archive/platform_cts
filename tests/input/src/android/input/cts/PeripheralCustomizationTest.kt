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

import android.app.AppOpsManager.MODE_ALLOWED
import android.app.AppOpsManager.MODE_DEFAULT
import android.hardware.input.CustomizationTrigger
import android.hardware.input.InputManager
import android.hardware.input.SystemAction
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.view.KeyEvent
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.AppOpsUtils
import com.android.compatibility.common.util.WindowUtil
import com.android.cts.input.BlockingQueueEventVerifier
import com.android.cts.input.CaptureEventActivity
import com.android.cts.input.UinputKeyboard
import com.android.cts.input.inputeventmatchers.withKeyAction
import com.android.cts.input.inputeventmatchers.withKeyCode
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION
import org.hamcrest.Matchers.allOf
import org.junit.AfterClass
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests for the PeripheralCustomization APIs.
 */
@MediumTest
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION)
class PeripheralCustomizationTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule val rule = ActivityScenarioRule(CaptureEventActivity::class.java)

    private lateinit var activity: CaptureEventActivity
    private lateinit var verifier: BlockingQueueEventVerifier
    private lateinit var inputManager: InputManager

    companion object {
        private const val EV_KEY = 1
        private const val EV_SYN = 0
        private const val SYN_REPORT = 0
        private const val VALUE_UP = 0
        private const val VALUE_DOWN = 1

        private const val KEY_F1 = 59

        private const val OPSTR_MANAGE_PERIPHERAL = "android:manage_peripheral_customization"
        private val context = InstrumentationRegistry.getInstrumentation().targetContext
        private val PACKAGE_NAME = context.packageName

        @JvmStatic
        @BeforeClass
        fun setUpClass() {
            AppOpsUtils.setOpMode(PACKAGE_NAME, OPSTR_MANAGE_PERIPHERAL, MODE_ALLOWED)
        }

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            AppOpsUtils.setOpMode(PACKAGE_NAME, OPSTR_MANAGE_PERIPHERAL, MODE_DEFAULT)
        }
    }

    @Before
    fun setUp() {
        rule.scenario.onActivity {
            inputManager = requireNotNull(it.getSystemService(InputManager::class.java))
            activity = it
            verifier = activity.verifier
        }
        WindowUtil.waitForFocus(activity)
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#isKeyAllowedForCustomization"
        ]
    )
    fun testIsKeyAllowedForCustomization_allowedKeys() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F1", "KEY_VOLUMEUP")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            assertTrue(
                inputManager.isKeyAllowedForCustomization(
                    vendorId,
                    productId,
                    KeyEvent.KEYCODE_F1
                )
            )
            assertTrue(
                inputManager.isKeyAllowedForCustomization(
                    vendorId,
                    productId,
                    KeyEvent.KEYCODE_VOLUME_UP
                )
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#isKeyAllowedForCustomization"
        ]
    )
    fun testIsKeyAllowedForCustomization_disallowedAlphanumericKeys() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_A", "KEY_1")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            assertFalse(
                inputManager.isKeyAllowedForCustomization(
                    vendorId,
                    productId,
                    KeyEvent.KEYCODE_A
                )
            )
            assertFalse(
                inputManager.isKeyAllowedForCustomization(
                    vendorId,
                    productId,
                    KeyEvent.KEYCODE_1
                )
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#isKeyAllowedForCustomization"
        ]
    )
    fun testIsKeyAllowedForCustomization_disallowedSymbolKeys() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_SEMICOLON", "KEY_APOSTROPHE")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            assertFalse(
                inputManager.isKeyAllowedForCustomization(
                    vendorId,
                    productId,
                    KeyEvent.KEYCODE_SEMICOLON
                )
            )
            assertFalse(
                inputManager.isKeyAllowedForCustomization(
                    vendorId,
                    productId,
                    KeyEvent.KEYCODE_APOSTROPHE
                )
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#isKeyAllowedForCustomization"
        ]
    )
    fun testIsKeyAllowedForCustomization_disallowedUnknownKey() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_UNKNOWN")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            assertFalse(
                inputManager.isKeyAllowedForCustomization(
                    vendorId,
                    productId,
                    KeyEvent.KEYCODE_UNKNOWN
                )
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#isKeyAllowedForCustomization"
        ]
    )
    fun testIsKeyAllowedForCustomization_disallowedModifierKeys() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_LEFTSHIFT", "KEY_LEFTCTRL")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            assertFalse(
                inputManager.isKeyAllowedForCustomization(
                    vendorId,
                    productId,
                    KeyEvent.KEYCODE_SHIFT_LEFT
                )
            )
            assertFalse(
                inputManager.isKeyAllowedForCustomization(
                    vendorId,
                    productId,
                    KeyEvent.KEYCODE_CTRL_LEFT
                )
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#addPeripheralCustomization"
        ]
    )
    fun testAddPeripheralCustomization_keyToKey() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F1", "KEY_BACK")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = CustomizationTrigger.createTriggerForKey(KeyEvent.KEYCODE_F1)
            val action = SystemAction(SystemAction.SYSTEM_ACTION_TYPE_BACK)

            inputManager.addPeripheralCustomization(vendorId, productId, trigger, action)

            verifyKeyPress(keyboard, KEY_F1, KeyEvent.KEYCODE_BACK)
        }
    }

    private fun injectKeyDown(keyboard: UinputKeyboard, linuxKeyCode: Int) {
        val events = intArrayOf(EV_KEY, linuxKeyCode, VALUE_DOWN, EV_SYN, SYN_REPORT, 0)
        keyboard.injectEvents(*events)
    }

    private fun injectKeyUp(keyboard: UinputKeyboard, linuxKeyCode: Int) {
        val events = intArrayOf(EV_KEY, linuxKeyCode, VALUE_UP, EV_SYN, SYN_REPORT, 0)
        keyboard.injectEvents(*events)
    }

    private fun verifyKeyPress(
        keyboard: UinputKeyboard,
        linuxKeyCode: Int,
        expectedAndroidKeyCode: Int
    ) {
        injectKeyDown(keyboard, linuxKeyCode)
        verifier.assertReceivedKey(
            allOf(
                withKeyCode(expectedAndroidKeyCode),
                withKeyAction(KeyEvent.ACTION_DOWN),
            )
        )

        injectKeyUp(keyboard, linuxKeyCode)
        verifier.assertReceivedKey(
            allOf(
                withKeyCode(expectedAndroidKeyCode),
                withKeyAction(KeyEvent.ACTION_UP),
            )
        )
    }
}
