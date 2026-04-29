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

package android.bluetooth.cts

import android.bluetooth.OobData
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OobDataTest {

    private val context = InstrumentationRegistry.getInstrumentation().context

    @Before
    fun setUp() {
        Assume.assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH))
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun classicBuilder() {
        val defaultRandomizerHash = ByteArray(OobData.RANDOMIZER_OCTETS)
        val defaultClassOfDevice = ByteArray(OobData.CLASS_OF_DEVICE_OCTETS)
        // Default device name: "Bluetooth Device"
        val defaultDeviceName =
            byteArrayOf(
                // Bluetooth
                0x42,
                0x6c,
                0x75,
                0x65,
                0x74,
                0x6f,
                0x6f,
                0x74,
                0x68,
                // <space>Device
                0x20,
                0x44,
                0x65,
                0x76,
                0x69,
                0x63,
                0x65,
            )
        val defaultLeTemporaryKey = ByteArray(OobData.LE_TK_OCTETS)
        val defaultLeAppearance = ByteArray(OobData.LE_APPEARANCE_OCTETS)

        val confirmationHash =
            byteArrayOf(
                0x52,
                0x70,
                0x49,
                0x41,
                0x1A,
                0xB3.toByte(),
                0x3F,
                0x5C,
                0xE0.toByte(),
                0x99.toByte(),
                0x37,
                0x29,
                0x21,
                0x52,
                0x65,
                0x49,
            )
        val length = byteArrayOf(0x00, 0x08)
        val address = byteArrayOf(0x12, 0x34, 0x56, 0x78, 0x8A.toByte(), 0xBC.toByte(), 0x0)

        // Create a classic OobData with the required fields and verify all values set properly
        val classicBuilder = OobData.ClassicBuilder(confirmationHash, length, address)
        val defaultClassicOobData = classicBuilder.build()

        assertThat(defaultClassicOobData.confirmationHash).isEqualTo(confirmationHash)
        assertThat(defaultClassicOobData.classicLength).isEqualTo(length)
        assertThat(defaultClassicOobData.deviceAddressWithType).isEqualTo(address)
        assertThat(defaultClassicOobData.randomizerHash).isEqualTo(defaultRandomizerHash)
        assertThat(defaultClassicOobData.classOfDevice).isEqualTo(defaultClassOfDevice)
        assertThat(defaultClassicOobData.deviceName).isEqualTo(defaultDeviceName)
        assertThat(defaultClassicOobData.leDeviceRole).isEqualTo(-1)
        assertThat(defaultClassicOobData.leTemporaryKey).isEqualTo(defaultLeTemporaryKey)
        assertThat(defaultClassicOobData.leAppearance).isEqualTo(defaultLeAppearance)
        assertThat(defaultClassicOobData.leFlags).isEqualTo(OobData.LE_FLAG_LIMITED_DISCOVERY_MODE)

        // Test setting optional classic OobData fields and verifying values set properly
        val deviceNameString = "Test Device Name"
        val deviceName = deviceNameString.toByteArray()
        val randomizerHash =
            byteArrayOf(
                0x9E.toByte(),
                0x43,
                0x51,
                0x10,
                0x70,
                0x33,
                0x01,
                0xDE.toByte(),
                0x00,
                0x02,
                0x03,
                0x05,
                0x09,
                0x10,
                0x40,
                0x07,
            )
        val classOfDevice = byteArrayOf(0x72, 0x02, 0x0C)

        classicBuilder
            .setClassOfDevice(classOfDevice)
            .setDeviceName(deviceName)
            .setRandomizerHash(randomizerHash)
        val classicData = classicBuilder.build()

        assertThat(classicData.randomizerHash).isEqualTo(randomizerHash)
        assertThat(classicData.classOfDevice).isEqualTo(classOfDevice)
        assertThat(classicData.deviceName).isEqualTo(deviceName)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun lEBuilder() {
        Assume.assumeTrue(context.isBleSupported())

        val defaultRandomizerHash = ByteArray(OobData.RANDOMIZER_OCTETS)
        val defaultClassOfDevice = ByteArray(OobData.CLASS_OF_DEVICE_OCTETS)
        val defaultClassicLength = ByteArray(OobData.OOB_LENGTH_OCTETS)
        // Default device name: "Bluetooth Device"
        val defaultDeviceName =
            byteArrayOf(
                // Bluetooth
                0x42,
                0x6c,
                0x75,
                0x65,
                0x74,
                0x6f,
                0x6f,
                0x74,
                0x68,
                // <space>Device
                0x20,
                0x44,
                0x65,
                0x76,
                0x69,
                0x63,
                0x65,
            )
        val defaultLeTemporaryKey = ByteArray(OobData.LE_TK_OCTETS)
        val defaultLeAppearance = ByteArray(OobData.LE_APPEARANCE_OCTETS)

        val confirmationHash =
            byteArrayOf(
                0x52,
                0x70,
                0x49,
                0x41,
                0x1A,
                0xB3.toByte(),
                0x3F,
                0x5C,
                0xE0.toByte(),
                0x99.toByte(),
                0x37,
                0x29,
                0x21,
                0x52,
                0x65,
                0x49,
            )
        val address = byteArrayOf(0x12, 0x34, 0x56, 0x78, 0x8A.toByte(), 0xBC.toByte(), 0x0)

        assertFailsWith<IllegalArgumentException> {
            OobData.LeBuilder(confirmationHash, address, -1)
        }

        // Create a classic OobData with the required fields and verify all values set properly
        val leBuilder =
            OobData.LeBuilder(confirmationHash, address, OobData.LE_DEVICE_ROLE_PERIPHERAL_ONLY)
        val defaultLeOobData = leBuilder.build()

        assertThat(defaultLeOobData.confirmationHash).isEqualTo(confirmationHash)
        assertThat(defaultLeOobData.deviceAddressWithType).isEqualTo(address)
        assertThat(defaultLeOobData.leDeviceRole).isEqualTo(OobData.LE_DEVICE_ROLE_PERIPHERAL_ONLY)
        assertThat(defaultLeOobData.classicLength).isEqualTo(defaultClassicLength)
        assertThat(defaultLeOobData.randomizerHash).isEqualTo(defaultRandomizerHash)
        assertThat(defaultLeOobData.classOfDevice).isEqualTo(defaultClassOfDevice)
        assertThat(defaultLeOobData.deviceName).isEqualTo(defaultDeviceName)
        assertThat(defaultLeOobData.leTemporaryKey).isEqualTo(defaultLeTemporaryKey)
        assertThat(defaultLeOobData.leAppearance).isEqualTo(defaultLeAppearance)
        assertThat(defaultLeOobData.leFlags).isEqualTo(OobData.LE_FLAG_GENERAL_DISCOVERY_MODE)

        // Test setting optional classic OobData fields and verifying values set properly
        val deviceNameString = "Test Device Name"
        val deviceName = deviceNameString.toByteArray()
        val randomizerHash =
            byteArrayOf(
                0x9E.toByte(),
                0x43,
                0x51,
                0x10,
                0x70,
                0x33,
                0x01,
                0xDE.toByte(),
                0x00,
                0x02,
                0x03,
                0x05,
                0x09,
                0x10,
                0x40,
                0x07,
            )
        val leTemporaryKey =
            byteArrayOf(
                0x01,
                0x12,
                0x34,
                0x56,
                0x78,
                0x9A.toByte(),
                0xBC.toByte(),
                0xDE.toByte(),
                0xF0.toByte(),
                0x11,
                0x22,
                0x33,
                0x44,
                0x55,
                0x66,
                0x77,
            )

        leBuilder
            .setDeviceName(deviceName)
            .setRandomizerHash(randomizerHash)
            .setLeTemporaryKey(leTemporaryKey)
            .setLeFlags(OobData.LE_FLAG_BREDR_NOT_SUPPORTED)
        val leData = leBuilder.build()

        assertThat(leData.deviceName).isEqualTo(deviceName)
        assertThat(leData.randomizerHash).isEqualTo(randomizerHash)
        assertThat(leData.leTemporaryKey).isEqualTo(leTemporaryKey)
        assertThat(leData.leFlags).isEqualTo(OobData.LE_FLAG_BREDR_NOT_SUPPORTED)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun testToString() {
        Assume.assumeTrue(context.isBleSupported())

        val confirmationHash =
            byteArrayOf(
                0x52,
                0x70,
                0x49,
                0x41,
                0x1A,
                0xB3.toByte(),
                0x3F,
                0x5C,
                0xE0.toByte(),
                0x99.toByte(),
                0x37,
                0x29,
                0x21,
                0x52,
                0x65,
                0x49,
            )
        val address = byteArrayOf(0x12, 0x34, 0x56, 0x78, 0x8A.toByte(), 0xBC.toByte(), 0x0)

        val leBuilder =
            OobData.LeBuilder(confirmationHash, address, OobData.LE_DEVICE_ROLE_PERIPHERAL_ONLY)

        val deviceNameString = "Test Device Name"
        val deviceName = deviceNameString.toByteArray()
        val randomizerHash =
            byteArrayOf(
                0x9E.toByte(),
                0x43,
                0x51,
                0x10,
                0x70,
                0x33,
                0x01,
                0xDE.toByte(),
                0x00,
                0x02,
                0x03,
                0x05,
                0x09,
                0x10,
                0x40,
                0x07,
            )
        val leTemporaryKey =
            byteArrayOf(
                0x01,
                0x12,
                0x34,
                0x56,
                0x78,
                0x9A.toByte(),
                0xBC.toByte(),
                0xDE.toByte(),
                0xF0.toByte(),
                0x11,
                0x22,
                0x33,
                0x44,
                0x55,
                0x66,
                0x77,
            )

        leBuilder
            .setDeviceName(deviceName)
            .setRandomizerHash(randomizerHash)
            .setLeTemporaryKey(leTemporaryKey)
            .setLeFlags(OobData.LE_FLAG_BREDR_NOT_SUPPORTED)
        val leData = leBuilder.build()

        val expected =
            "OobData: \n\t" +
                "Device Address With Type: " +
                toHexString(leData.deviceAddressWithType) +
                "\n\t" +
                "Confirmation: " +
                toHexString(leData.confirmationHash) +
                "\n\t" +
                "Randomizer: " +
                toHexString(leData.randomizerHash) +
                "\n\t" +
                "Device Name: " +
                toHexString(leData.deviceName) +
                "\n\t" +
                "OobData Length: " +
                toHexString(leData.classicLength) +
                "\n\t" +
                "Class of Device: " +
                toHexString(leData.classOfDevice) +
                "\n\t" +
                "LE Device Role: " +
                toHexString(leData.leDeviceRole) +
                "\n\t" +
                "LE Temporary Key: " +
                toHexString(leData.leTemporaryKey) +
                "\n\t" +
                "LE Appearance: " +
                toHexString(leData.leAppearance) +
                "\n\t" +
                "LE Flags: " +
                toHexString(leData.leFlags) +
                "\n\t"
        val toString = leData.toString()

        assertThat(toString).isEqualTo(expected)

        val describeContents = 0
        assertThat(leData.describeContents()).isEqualTo(describeContents)
    }

    private fun toHexString(b: Int): String = toHexString(byteArrayOf(b.toByte()))

    private fun toHexString(array: ByteArray?): String {
        if (array == null) return "null"
        val builder = StringBuilder(array.size * 2)
        for (b in array) {
            builder.append(String.format("%02x", b))
        }
        return builder.toString()
    }
}
