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

import android.content.Context
import android.hardware.hid.HidDevice
import android.hardware.hid.HidManager
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A simple compatibility test for Hid API.
 *
 *
 * atest CtsHidTestCases
 */
@RunWith(AndroidJUnit4::class)
class HidApiTest {
    @get:Rule val createCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()!!

    private var mContext: Context? = null
    private var mHidManager: HidManager? = null

    @Before
    fun setUp() {
        mContext = ApplicationProvider.getApplicationContext()
        mHidManager = mContext!!.getSystemService(HidManager::class.java)
    }

    @ApiTest(apis = ["android.hardware.hid.HidManager#getDevices"])
    @Test
    @RequiresFlagsEnabled(com.android.hardware.input.Flags.FLAG_HID_API)
    fun test_getDevices() {
        val hidDevices = mHidManager!!.getDevices()

        // TODO(b/502269054): Use uinput to create a fake HID device and validate the API with that.
        for (hidDevice in hidDevices) {
            // Test that transport is known.
            val validTransports = listOf(
                HidDevice.TRANSPORT_USB,
                HidDevice.TRANSPORT_BLUETOOTH,
                HidDevice.TRANSPORT_SPI,
                HidDevice.TRANSPORT_I2C,
                HidDevice.TRANSPORT_VIRTUAL,
            )
            assertWithMessage("Transport must be one of the known types")
                .that(hidDevice.transport)
                .isIn(validTransports)

            // Test that VID is within range.
            assertWithMessage("Vendor ID must be in range 0x0000..0xFFFF")
                .that(hidDevice.vendorId)
                .isIn(0x0000..0xFFFF)

            // Test that PID is within range.
            assertWithMessage("Product ID must be in range 0x0000..0xFFFF")
                .that(hidDevice.productId)
                .isIn(0..0xFFFF)

            // Test that descriptor is non-null.
            assertWithMessage("Descriptor must not be null")
                .that(hidDevice.reportDescriptor)
                .isNotNull()
        }
    }
}
