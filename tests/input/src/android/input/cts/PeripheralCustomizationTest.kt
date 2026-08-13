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
import android.hardware.input.InputManager
import android.hardware.input.KeyCustomizationTrigger
import android.hardware.input.SimpleCustomizationAction
import android.os.SystemClock
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.view.KeyEvent
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.AppOpsUtils
import com.android.compatibility.common.util.PollingCheck
import com.android.compatibility.common.util.UserHelper
import com.android.compatibility.common.util.WindowUtil
import com.android.cts.input.BlockingQueueEventVerifier
import com.android.cts.input.CaptureEventActivity
import com.android.cts.input.EvdevInputEventCodes.Companion.KEY_F13
import com.android.cts.input.EvdevInputEventCodes.Companion.KEY_F14
import com.android.cts.input.UinputKeyboard
import com.android.cts.input.inputeventmatchers.withKeyAction
import com.android.cts.input.inputeventmatchers.withKeyCode
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_API_V2
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_IMPL_V2
import com.android.hardware.input.Flags.FLAG_SUPPORT_POEM_INPUT_CUSTOMIZATION
import org.hamcrest.Matchers.allOf
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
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
@RequiresFlagsEnabled(
  FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION,
  FLAG_SUPPORT_POEM_INPUT_CUSTOMIZATION,
)
class PeripheralCustomizationTest {
    @get:Rule
    val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val rule = ActivityScenarioRule(CaptureEventActivity::class.java)

    private lateinit var activity: CaptureEventActivity
    private lateinit var verifier: BlockingQueueEventVerifier

    companion object {
        private const val OPSTR_MANAGE_PERIPHERAL = "android:manage_peripheral_customization"
        private const val CLEANUP_TIMEOUT_MILLIS = 5000L
        private const val POLLING_RETRIES = 50
        private const val POLLING_DELAY_MILLIS = 100L
        private val instrumentation = InstrumentationRegistry.getInstrumentation()
        private val context = instrumentation.targetContext
        private val packageName = context.packageName
        private val inputManager = context.getSystemService(InputManager::class.java)

        @JvmStatic
        @BeforeClass
        fun setUpClass() {
            AppOpsUtils.setOpMode(packageName, OPSTR_MANAGE_PERIPHERAL, MODE_ALLOWED)
        }

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            AppOpsUtils.setOpMode(packageName, OPSTR_MANAGE_PERIPHERAL, MODE_DEFAULT)
        }
    }

    /**
     * AutoCloseable session to ensure peripheral customizations are always cleaned up
     * after testing, regardless of success or failure.
     */
    private class CustomizationSession(
        private val vendorId: Int,
        private val productId: Int
    ) : AutoCloseable {

        fun addCustomization(
            trigger: KeyCustomizationTrigger,
            action: SimpleCustomizationAction
        ) {
            inputManager.addPeripheralCustomization(vendorId, productId, trigger, action)
        }

        override fun close() {
            inputManager.removeAllPeripheralCustomizations(vendorId, productId)

            // Poll until customizations are actually cleared to prevent cross-test pollution
            PollingCheck.waitFor(
                CLEANUP_TIMEOUT_MILLIS,
                { inputManager.getAllPeripheralCustomizations(vendorId, productId).isEmpty() },
                "Failed to clear customizations for device $vendorId:$productId"
            )
        }
    }

    @Before
    fun setUp() {
        // TODO(b/454344508): Consider making InputManagerService multi-user aware.
        assumeFalse(
            "InputManagerService only tracks the current user. " +
                "Settings changes for non-current users are not applied, causing tests " +
                "to fail for visible background users.",
            UserHelper().isVisibleBackgroundUser()
        )
        rule.scenario.onActivity {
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
            listOf("KEY_F13", "KEY_VOLUMEUP")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            assertTrue(
                inputManager.isKeyAllowedForCustomization(
                    vendorId,
                    productId,
                    KeyEvent.KEYCODE_F13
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
            listOf("KEY_F13", "KEY_FORWARD")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F13
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_FORWARD)

            CustomizationSession(vendorId, productId).use { session ->
                session.addCustomization(trigger, action)
                verifyKeyPress(keyboard, KEY_F13, KeyEvent.KEYCODE_FORWARD)
            }
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#addPeripheralCustomization",
            "android.hardware.input.InputManager#removePeripheralCustomization"
        ]
    )
    fun testRemovePeripheralCustomization() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F13", "KEY_FORWARD")
        ).use { keyboard ->
            // Verify that the system does not intercept the base key before applying customization.
            verifyKeyPress(keyboard, KEY_F13, KeyEvent.KEYCODE_F13)

            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F13
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_FORWARD)

            CustomizationSession(vendorId, productId).use { session ->
                session.addCustomization(trigger, action)
                verifyKeyPressWithPolling(keyboard, KEY_F13, KeyEvent.KEYCODE_FORWARD)

                // TODO(b/494450385): Make removePeripheralCustomization synchronous
                inputManager.removePeripheralCustomization(vendorId, productId, trigger)
                verifyKeyPressWithPolling(keyboard, KEY_F13, KeyEvent.KEYCODE_F13)
            }
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#addPeripheralCustomization",
            "android.hardware.input.InputManager#removeAllPeripheralCustomizations"
        ]
    )
    fun testRemoveAllPeripheralCustomizations() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F13", "KEY_FORWARD", "KEY_F14", "KEY_PLAYPAUSE")
        ).use { keyboard ->
            // Verify that the system does not intercept the base keys before applying
            // customizations.
            verifyKeyPress(keyboard, KEY_F13, KeyEvent.KEYCODE_F13)
            verifyKeyPress(keyboard, KEY_F14, KeyEvent.KEYCODE_F14)

            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger1 = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F13
            )
            val action1 = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_FORWARD)
            val trigger2 = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F14
            )
            val action2 = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_MEDIA_PLAY_PAUSE)

            CustomizationSession(vendorId, productId).use { session ->
                session.addCustomization(trigger1, action1)
                session.addCustomization(trigger2, action2)

                verifyKeyPressWithPolling(keyboard, KEY_F13, KeyEvent.KEYCODE_FORWARD)
                verifyKeyPressWithPolling(keyboard, KEY_F14, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            }

            // Customizations are automatically removed when the session closes.
            verifyKeyPressWithPolling(keyboard, KEY_F13, KeyEvent.KEYCODE_F13)
            verifyKeyPressWithPolling(keyboard, KEY_F14, KeyEvent.KEYCODE_F14)
        }
    }

    @Test
    @ApiTest(
        apis = ["android.hardware.input.InputManager#getPeripheralCustomization"]
    )
    fun testGetPeripheralCustomization_returnsCorrectAction() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F13")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId
            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F13
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_FORWARD)

            CustomizationSession(vendorId, productId).use { session ->
                session.addCustomization(trigger, action)

                val result = inputManager.getPeripheralCustomization(vendorId, productId, trigger)

                // Use type-casting and field comparison to ensure values match
                assertNotNull(result)
                assertTrue(result is SimpleCustomizationAction)
                assertEquals(
                    "Simple customization action type should match",
                    action.type,
                    (result as SimpleCustomizationAction).type
                )
            }

            // Customizations are automatically cleared and polled in session.close()
            assertNull(inputManager.getPeripheralCustomization(vendorId, productId, trigger))
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#getPeripheralCustomization"
        ]
    )
    fun testGetPeripheralCustomization_unmappedKeyReturnsNull() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F7")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F7
            )
            assertNull(inputManager.getPeripheralCustomization(vendorId, productId, trigger))
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#getAllPeripheralCustomizations"
        ]
    )
    fun testGetAllPeripheralCustomizations_returnsAllAddedActions() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F13", "KEY_F14")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId
            val trigger1 = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F13
            )
            val action1 = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_FORWARD)
            val trigger2 = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F14
            )
            val action2 = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_BRIGHTNESS_UP)

            CustomizationSession(vendorId, productId).use { session ->
                session.addCustomization(trigger1, action1)
                session.addCustomization(trigger2, action2)
                val allCustomizations =
                    inputManager.getAllPeripheralCustomizations(vendorId, productId)

                assertEquals(2, allCustomizations.size)

                val resultAction1 = allCustomizations[trigger1] as? SimpleCustomizationAction
                assertNotNull("Trigger 1 should exist in map", resultAction1)
                assertEquals(action1.type, resultAction1?.type)

                val resultAction2 = allCustomizations[trigger2] as? SimpleCustomizationAction
                assertNotNull("Trigger 2 should exist in map", resultAction2)
                assertEquals(action2.type, resultAction2?.type)
            }
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#getAllPeripheralCustomizations"
        ]
    )
    fun testGetAllPeripheralCustomizations_noCustomizationsAdded_returnsEmptyMap() {
        val uniquePid = 0xabce
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F13"),
            productId = uniquePid,
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))

            val results = inputManager.getAllPeripheralCustomizations(
                device.vendorId,
                device.productId
            )

            assertNotNull(results)
            assertTrue(results.isEmpty())
        }
    }

    private fun verifyKeyPress(
        keyboard: UinputKeyboard,
        linuxKeyCode: Int,
        expectedAndroidKeyCode: Int
    ) {
        keyboard.injectKeyDown(linuxKeyCode)
        keyboard.injectKeyUp(linuxKeyCode)

        verifier.assertReceivedKey(
            allOf(
                withKeyCode(expectedAndroidKeyCode),
                withKeyAction(KeyEvent.ACTION_DOWN),
            )
        )

        verifier.assertReceivedKey(
            allOf(
                withKeyCode(expectedAndroidKeyCode),
                withKeyAction(KeyEvent.ACTION_UP),
            )
        )
    }

    private fun verifyKeyPressWithPolling(
        keyboard: UinputKeyboard,
        linuxKeyCode: Int,
        expectedAndroidKeyCode: Int,
        numRetries: Long = 50, // Default to polling for 5 seconds.
        delayMillis: Long = 100
    ) {
        var lastError: Throwable? = null
        for (i in 0 until numRetries) {
            try {
                verifyKeyPress(keyboard, linuxKeyCode, expectedAndroidKeyCode)
                return
            } catch (e: Throwable) {
                lastError = e
                SystemClock.sleep(delayMillis)
            }
        }

        throw AssertionError(
            "Timed out waiting for key mapping to update. Expected: $expectedAndroidKeyCode",
            lastError
        )
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#addPeripheralCustomization"
        ]
    )
    @RequiresFlagsEnabled(
        FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_API_V2,
        FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_IMPL_V2
    )
    fun testAddPeripheralCustomization_keyToCopy() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F13", "KEY_COPY")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F13
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_COPY)

            CustomizationSession(vendorId, productId).use { session ->
                session.addCustomization(trigger, action)
                verifyKeyPress(keyboard, KEY_F13, KeyEvent.KEYCODE_COPY)
            }
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#addPeripheralCustomization"
        ]
    )
    @RequiresFlagsEnabled(
        FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_API_V2,
        FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_IMPL_V2
    )
    fun testAddPeripheralCustomization_keyToPaste() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F13", "KEY_PASTE")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F13
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_PASTE)

            CustomizationSession(vendorId, productId).use { session ->
                session.addCustomization(trigger, action)
                verifyKeyPress(keyboard, KEY_F13, KeyEvent.KEYCODE_PASTE)
            }
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#addPeripheralCustomization"
        ]
    )
    @RequiresFlagsEnabled(
        FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_API_V2,
        FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_IMPL_V2
    )
    fun testAddPeripheralCustomization_keyToCut() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F13", "KEY_CUT")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F13
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_CUT)

            CustomizationSession(vendorId, productId).use { session ->
                session.addCustomization(trigger, action)
                verifyKeyPress(keyboard, KEY_F13, KeyEvent.KEYCODE_CUT)
            }
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#addPeripheralCustomization",
            "android.hardware.input.InputManager#getPeripheralCustomization"
        ]
    )
    @RequiresFlagsEnabled(
        FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_API_V2,
        FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_IMPL_V2
    )
    fun testAddPeripheralCustomization_keyToSwitchInputLanguage() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F13", "KEY_LANGUAGE")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F13
            )
            val action =
                    SimpleCustomizationAction(SimpleCustomizationAction.TYPE_SWITCH_INPUT_LANGUAGE)

            CustomizationSession(vendorId, productId).use { session ->
                session.addCustomization(trigger, action)

                val result = inputManager.getPeripheralCustomization(vendorId, productId, trigger)
                assertNotNull(result)
                assertTrue(result is SimpleCustomizationAction)
                assertEquals(action.type, (result as SimpleCustomizationAction).type)
            }
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.InputManager#addPeripheralCustomization",
            "android.hardware.input.InputManager#removePeripheralCustomization"
        ]
    )
    fun testRemoveDoNothingCustomization_restoresDefaultKeyEvents() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F13")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            verifyKeyPressWithPolling(keyboard, KEY_F13, KeyEvent.KEYCODE_F13)

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F13
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_DO_NOTHING)

            CustomizationSession(vendorId, productId).use { session ->
                session.addCustomization(trigger, action)

                // Since DO_NOTHING is handled by the system, the app should receive NO events.
                // TODO(b/545085079): Implement a callback or asynchronous API to avoid polling for
                // configuration changes.
                var interceptedBySystem = false
                for (i in 0 until POLLING_RETRIES) {
                    keyboard.injectKeyDown(KEY_F13)
                    keyboard.injectKeyUp(KEY_F13)
                    try {
                        verifier.assertNoEvents()
                        interceptedBySystem = true
                        break
                    } catch (e: AssertionError) {
                        // Clear any events triggered by previous interactions.
                        verifier.queue.clear()

                        // Wait before retrying to allow InputManagerService to process the update.
                        SystemClock.sleep(POLLING_DELAY_MILLIS)
                    }
                }
                assertTrue(
                    "Timed out waiting for system to intercept F13 for DO_NOTHING",
                    interceptedBySystem
                )

                inputManager.removePeripheralCustomization(vendorId, productId, trigger)

                // Verify the default behavior is restored.
                verifyKeyPressWithPolling(keyboard, KEY_F13, KeyEvent.KEYCODE_F13)
            }
        }
    }
}
