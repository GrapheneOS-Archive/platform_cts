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

package android.hid.cts

import android.app.Instrumentation
import android.view.Display
import com.android.cts.input.HidDevice
import org.json.JSONArray
import org.json.JSONObject

class FakeInputReportGamepad(instrumentation: Instrumentation, display: Display?) : AutoCloseable {
    private val hidDevice: HidDevice

    init {
        val json = JSONObject()
        json.put("id", 2)
        json.put("command", "register")
        json.put("name", "Test Report Device")
        json.put("vid", VID)
        json.put("pid", PID)
        json.put("bus", "usb")
        json.put("source", "GAMEPAD")

        val descArray = JSONArray()
        for (b in DESCRIPTOR) {
            descArray.put(b)
        }
        json.put("descriptor", descArray)

        hidDevice = HidDevice(
            instrumentation,
            2,
            VID,
            PID,
            android.view.InputDevice.SOURCE_GAMEPAD,
            json.toString(),
            display
        )
    }

    fun sendInputReport(report: ByteArray) {
        val hexList = report.map { "0x%02x".format(it.toInt() and 0xFF) }
        val jsonReport = hexList.joinToString(prefix = "[", postfix = "]")
        hidDevice.sendHidReport(jsonReport)
    }

    override fun close() {
        hidDevice.close()
    }

    val deviceId: Int
        get() = hidDevice.deviceId

    val registerCommandDeviceId: Int
        get() = hidDevice.registerCommandDeviceId

    val vendorId: Int
        get() = VID

    val productId: Int
        get() = PID

    companion object {
        const val VID = 0x18d1
        const val PID = 0xabe0

        /*
         * HID Report Descriptor declaring 4 distinct Input Report IDs to verify IPC buffer boundaries,
         * AidlMessageQueue (FMQ) allocation thresholds, and multi-packet payload slicing in testReportSizes():
         *
         * - Report ID 1 (62 bytes total): Standard sub-64B USB packet size. Used for general focus gating tests.
         * - Report ID 2 (128 bytes total): Exact power-of-two memory boundary threshold.
         * - Report ID 3 (129 bytes total): Crosses the 128B threshold, requiring a 16-bit descriptor item count (0x96).
         * - Report ID 4 (258 bytes total): Crosses the 256B byte limit, stress-testing multi-packet FMQ buffer slicing.
         */
        private val DESCRIPTOR = intArrayOf(
            0x05, 0x01, 0x09, 0x05, 0xa1, 0x01, // Gamepad Collection

            // Report ID 1: 1 byte ID, 1 byte button, 60 bytes axes = 62 bytes total
            0x85, 0x01, // Report ID 1
            0x05, 0x09, // Usage Page (Button)
            0x19, 0x01, 0x29, 0x01, // Usage Min (1), Max (1)
            0x15, 0x00, 0x25, 0x01, // Logical Min (0), Max (1)
            0x75, 0x01, 0x95, 0x01, // Size 1, Count 1
            0x81, 0x02, // Input (Data, Var, Abs) -> Button 1
            0x95, 0x07, // Count 7
            0x81, 0x03, // Input (Const, Var, Abs) -> Pad 7 bits
            0x05, 0x01, // Usage Page (Generic Desktop)
            0x09, 0x30, // Usage (X)
            0x15, 0x00, 0x26, 0xff, 0x00, // Logical Min (0), Max (255)
            0x75, 0x08, 0x95, 0x3c, // Size 8, Count 60
            0x81, 0x02, // Input (Data, Var, Abs) -> 60 bytes axes

            // Report ID 2: 128 bytes total (1 byte ID + 127 bytes axes)
            0x85, 0x02,
            0x09, 0x31, // Usage (Y)
            0x95, 0x7f, // Count 127
            0x81, 0x02,

            // Report ID 3: 129 bytes total (1 byte ID + 128 bytes axes)
            0x85, 0x03,
            0x09, 0x32, // Usage (Z)
            0x96, 0x80, 0x00, // Count 128 (using 2 bytes for count)
            0x81, 0x02,

            // Report ID 4: 258 bytes total (1 byte ID + 257 bytes axes)
            0x85, 0x04,
            0x09, 0x33, // Usage (Rx)
            0x96, 0x01, 0x01, // Count 257 (0x0101)
            0x81, 0x02,

            0xc0 // End Collection
        )
    }
}
