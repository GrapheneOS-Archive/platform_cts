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

package com.android.cts.input

import android.app.Instrumentation
import android.util.Log
import android.view.Display
import java.util.Collections
import org.junit.rules.ExternalResource

/**
 * A test rule that tracks uinput devices created during a test and ensures they are properly
 * closed during teardown, even if test assertions fail.
 *
 * Example usage:
 *
 * ```
 * @get:Rule
 * val uinputDeviceRule = UinputDeviceRule()
 *
 * @Test
 * fun testUinputKeyboard() {
 *     val keyboard = uinputDeviceRule.createKeyboard(instrumentation)
 *     // ... use the keyboard ...
 *     // No need to manually close the device. The rule handles that automatically.
 * }
 * ```
 */
class UinputDeviceRule : ExternalResource() {

    private val devices: MutableList<AutoCloseable> = Collections.synchronizedList(mutableListOf())

    fun createKeyboard(instrumentation: Instrumentation): UinputKeyboard =
        createDevice { UinputKeyboard(instrumentation) }

    fun createKeyboard(
        instrumentation: Instrumentation,
        keys: List<String>
    ): UinputKeyboard = createDevice { UinputKeyboard(instrumentation, keys) }

    fun createMouse(instrumentation: Instrumentation): UinputMouse =
        createDevice { UinputMouse(instrumentation) }

    fun createAbsoluteMouse(
        instrumentation: Instrumentation,
        display: Display
    ): UinputAbsoluteMouse = createDevice { UinputAbsoluteMouse(instrumentation, display) }

    fun createGamepad(instrumentation: Instrumentation): UinputGamepad =
        createDevice { UinputGamepad(instrumentation) }

    fun createTouchScreen(
        instrumentation: Instrumentation,
        display: Display
    ): UinputTouchScreen = createDevice { UinputTouchScreen(instrumentation, display) }

    fun createTouchPad(
        instrumentation: Instrumentation,
        display: Display
    ): UinputTouchPad = createDevice { UinputTouchPad(instrumentation, display) }

    fun createDrawingTablet(
        instrumentation: Instrumentation,
        display: Display
    ): UinputDrawingTablet = createDevice { UinputDrawingTablet(instrumentation, display) }

    fun createStylus(
        instrumentation: Instrumentation,
        display: Display
    ): UinputStylus = createDevice { UinputStylus(instrumentation, display) }

    fun createBluetoothStylusButtons(
        instrumentation: Instrumentation
    ): UinputBluetoothStylus = createDevice { UinputBluetoothStylus(instrumentation) }

    /**
     * Registers an existing [AutoCloseable] uinput device for automatic cleanup on test completion.
     */
    fun <T : AutoCloseable> register(device: T): T {
        devices.add(device)
        return device
    }

    /**
     * Creates and registers a device using the provided block.
     */
    private fun <T : AutoCloseable> createDevice(factory: () -> T): T {
        val device = factory()
        devices.add(device)
        return device
    }

    override fun after() {
        // Close devices in reverse order of creation. This ensures that if a newly created
        // device depends on a previously created one, they are torn down safely.
        val devicesToClose = ArrayList(devices).reversed()
        devices.clear()

        for (device in devicesToClose) {
            try {
                device.close()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to close uinput device during test teardown: $device", e)
            }
        }
        super.after()
    }

    companion object {
        private const val TAG = "UinputDeviceRule"
    }
}
