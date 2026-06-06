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
import com.android.cts.input.HidResultData
import com.android.cts.input.InputJsonParser

class FakeButtonpad(instrumentation: Instrumentation, display: Display?) : AutoCloseable {
    private val hidDevice: HidDevice

    init {
        val parser = InputJsonParser(instrumentation.targetContext)
        hidDevice = HidDevice(
            instrumentation,
            parser.readDeviceId(RESOURCE_ID),
            parser.readVendorId(RESOURCE_ID),
            parser.readProductId(RESOURCE_ID),
            parser.readSources(RESOURCE_ID),
            parser.readRegisterCommand(RESOURCE_ID),
            display
        )
    }

    fun sendHidReport(report: String) {
        hidDevice.sendHidReport(report)
    }

    fun sendSetReportReply(success: Boolean) {
        hidDevice.sendSetReportReply(success)
    }

    fun getReceivedSetReport(): List<HidResultData> {
        return hidDevice.getResults(hidDevice.registerCommandDeviceId, HidDevice.UHID_SET_REPORT)
    }

    fun getReceivedOutput(): List<HidResultData> {
        return hidDevice.getResults(hidDevice.registerCommandDeviceId, HidDevice.UHID_OUTPUT)
    }

    override fun close() {
        hidDevice.close()
    }

    val deviceId: Int
        get() = hidDevice.deviceId

    val registerCommandDeviceId: Int
        get() = hidDevice.registerCommandDeviceId

    val vendorId: Int
        get() = hidDevice.vendorId

    val productId: Int
        get() = hidDevice.productId

    companion object {
        val RESOURCE_ID = R.raw.fake_buttonpad
    }
}
