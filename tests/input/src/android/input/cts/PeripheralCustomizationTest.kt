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

import android.Manifest.permission.HARDWARE_TEST
import android.app.AppOpsManager.MODE_ALLOWED
import android.app.AppOpsManager.MODE_DEFAULT
import android.content.pm.PackageManager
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
import com.android.compatibility.common.util.UserHelper
import com.android.compatibility.common.util.WindowUtil
import com.android.cts.input.BlockingQueueEventVerifier
import com.android.cts.input.CaptureEventActivity
import com.android.cts.input.EvdevInputEventCodes.Companion.KEY_COPY
import com.android.cts.input.EvdevInputEventCodes.Companion.KEY_CUT
import com.android.cts.input.EvdevInputEventCodes.Companion.KEY_F1
import com.android.cts.input.EvdevInputEventCodes.Companion.KEY_F2
import com.android.cts.input.EvdevInputEventCodes.Companion.KEY_LANGUAGE
import com.android.cts.input.EvdevInputEventCodes.Companion.KEY_PASTE
import com.android.cts.input.UinputKeyboard
import com.android.cts.input.inputeventmatchers.withKeyAction
import com.android.cts.input.inputeventmatchers.withKeyCode
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_API_V2
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION_IMPL_V2
import com.android.hardware.input.Flags.FLAG_SUPPORT_POEM_INPUT_CUSTOMIZATION
import java.security.MessageDigest
import org.hamcrest.Matchers.allOf
import org.junit.After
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
        private val instrumentation = InstrumentationRegistry.getInstrumentation()
        private val context = instrumentation.targetContext
        private val packageName = context.packageName
        private val inputManager = context.getSystemService(InputManager::class.java)

        private fun getOwnSignatureDigest(): ByteArray {
            val pm = context.packageManager
            val packageInfo = pm.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
            val signingInfo =
              packageInfo.signingInfo ?: throw IllegalStateException("No signing info")
            val apkContentsSigners =
              signingInfo.apkContentsSigners ?: throw IllegalStateException("No signers")
            val cert = apkContentsSigners[0].toByteArray()
            val md = MessageDigest.getInstance("SHA-256")
            return md.digest(cert)
        }

        @JvmStatic
        @BeforeClass
        fun setUpClass() {
            AppOpsUtils.setOpMode(packageName, OPSTR_MANAGE_PERIPHERAL, MODE_ALLOWED)
            instrumentation.uiAutomation.adoptShellPermissionIdentity(HARDWARE_TEST)
        }

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
            AppOpsUtils.setOpMode(packageName, OPSTR_MANAGE_PERIPHERAL, MODE_DEFAULT)
        }
    }

    @Before
    fun setUp() {
        inputManager.addAllowedPeripheralApp(
            0x18d1,
            packageName,
            getOwnSignatureDigest()
        )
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

    @After
    fun tearDown() {
        inputManager.removeAllowedPeripheralApp(0x18d1, packageName)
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

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_BACK)

            inputManager.addPeripheralCustomization(vendorId, productId, trigger, action)

            verifyKeyPress(keyboard, KEY_F1, KeyEvent.KEYCODE_BACK)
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
            listOf("KEY_F1", "KEY_BACK")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_BACK)

            inputManager.addPeripheralCustomization(vendorId, productId, trigger, action)
            verifyKeyPress(keyboard, KEY_F1, KeyEvent.KEYCODE_BACK)

            // TODO(b/494450385): Make removePeripheralCustomization synchronous
            inputManager.removePeripheralCustomization(vendorId, productId, trigger)
            verifyKeyPressWithPolling(keyboard, KEY_F1, KeyEvent.KEYCODE_F1)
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
            listOf("KEY_F1", "KEY_BACK", "KEY_F2", "KEY_PLAYPAUSE")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger1 = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
            )
            val action1 = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_BACK)
            val trigger2 = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F2
            )
            val action2 = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_MEDIA_PLAY_PAUSE)

            inputManager.addPeripheralCustomization(vendorId, productId, trigger1, action1)
            inputManager.addPeripheralCustomization(vendorId, productId, trigger2, action2)

            verifyKeyPress(keyboard, KEY_F1, KeyEvent.KEYCODE_BACK)
            verifyKeyPress(keyboard, KEY_F2, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)

            // TODO(b/494450385): Make removeAllPeripheralCustomizations synchronous
            inputManager.removeAllPeripheralCustomizations(vendorId, productId)

            verifyKeyPressWithPolling(keyboard, KEY_F1, KeyEvent.KEYCODE_F1)
            verifyKeyPress(keyboard, KEY_F2, KeyEvent.KEYCODE_F2)
        }
    }

    @Test
    @ApiTest(
        apis = ["android.hardware.input.InputManager#getPeripheralCustomization"]
    )
    fun testGetPeripheralCustomization_returnsCorrectAction() {
        UinputKeyboard(
            instrumentation,
            listOf("KEY_F1")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId
            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_BACK)

            inputManager.addPeripheralCustomization(vendorId, productId, trigger, action)

            val result = inputManager.getPeripheralCustomization(vendorId, productId, trigger)

            // Use type-casting and field comparison to ensure values match
            assertNotNull(result)
            assertTrue(result is SimpleCustomizationAction)
            assertEquals(
                "Simple customization action type should match",
                action.type,
                (result as SimpleCustomizationAction).type
            )

            inputManager.removeAllPeripheralCustomizations(vendorId, productId)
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
            listOf("KEY_F1", "KEY_F2")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId
            val trigger1 = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
            )
            val action1 = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_BACK)
            val trigger2 = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F2
            )
            val action2 = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_BRIGHTNESS_UP)

            inputManager.addPeripheralCustomization(vendorId, productId, trigger1, action1)
            inputManager.addPeripheralCustomization(vendorId, productId, trigger2, action2)
            val allCustomizations = inputManager.getAllPeripheralCustomizations(vendorId, productId)

            assertEquals(2, allCustomizations.size)

            val resultAction1 = allCustomizations[trigger1] as? SimpleCustomizationAction
            assertNotNull("Trigger 1 should exist in map", resultAction1)
            assertEquals(action1.type, resultAction1?.type)

            val resultAction2 = allCustomizations[trigger2] as? SimpleCustomizationAction
            assertNotNull("Trigger 2 should exist in map", resultAction2)
            assertEquals(action2.type, resultAction2?.type)

            inputManager.removeAllPeripheralCustomizations(vendorId, productId)
            val emptyResults = inputManager.getAllPeripheralCustomizations(vendorId, productId)
            assertTrue(emptyResults.isEmpty())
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
            listOf("KEY_F1"),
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
            listOf("KEY_F1", "KEY_COPY")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_COPY)

            inputManager.addPeripheralCustomization(vendorId, productId, trigger, action)

            verifyKeyPress(keyboard, KEY_F1, KeyEvent.KEYCODE_COPY)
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
            listOf("KEY_F1", "KEY_PASTE")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_PASTE)

            inputManager.addPeripheralCustomization(vendorId, productId, trigger, action)

            verifyKeyPress(keyboard, KEY_F1, KeyEvent.KEYCODE_PASTE)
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
            listOf("KEY_F1", "KEY_CUT")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_CUT)

            inputManager.addPeripheralCustomization(vendorId, productId, trigger, action)

            verifyKeyPress(keyboard, KEY_F1, KeyEvent.KEYCODE_CUT)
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
            listOf("KEY_F1", "KEY_LANGUAGE")
        ).use { keyboard ->
            val device = requireNotNull(inputManager.getInputDevice(keyboard.deviceId))
            val vendorId = device.vendorId
            val productId = device.productId

            val trigger = KeyCustomizationTrigger(
                KeyCustomizationTrigger.CUSTOMIZABLE_KEYCODE_F1
            )
            val action = SimpleCustomizationAction(SimpleCustomizationAction.TYPE_SWITCH_INPUT_LANGUAGE)

            inputManager.addPeripheralCustomization(vendorId, productId, trigger, action)

            val result = inputManager.getPeripheralCustomization(vendorId, productId, trigger)
            assertNotNull(result)
            assertTrue(result is SimpleCustomizationAction)
            assertEquals(action.type, (result as SimpleCustomizationAction).type)
        }
    }
}
