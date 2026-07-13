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

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.BLUETOOTH_PRIVILEGED
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGattDatabase
import android.bluetooth.BluetoothGattDatabaseCallback
import android.bluetooth.BluetoothGattDbElement
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil.hasBluetooth
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
import com.google.common.truth.Truth.assertThat
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@MediumTest
class BluetoothGattDatabaseTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context = InstrumentationRegistry.getInstrumentation().context
    private lateinit var adapter: BluetoothAdapter

    @Before
    fun setUp() {
        assumeTrue(context.hasBluetooth())
        adapter = BlockingBluetoothAdapter.adapter
        assertThat(adapter).isNotNull()
        assumeTrue(BlockingBluetoothAdapter.enable())
    }

    private fun createTestDatabase(): BluetoothGattDatabase {
        // Replicate database from spec: V5.2, Vol 3, Part G, APPENDIX B
        return BluetoothGattDatabase.Builder()
            // 1. Generic Access Service (0x1800), handles 0x0001-0x0005
            .addPrimaryService(
                UUID.fromString("00001800-0000-1000-8000-00805f9b34fb"),
                0x0001,
                0x0005,
            )
            .addCharacteristic(
                UUID.fromString("00002a00-0000-1000-8000-00805f9b34fb"),
                0x0002,
                0x0003,
                0x0A,
            )
            .addCharacteristic(
                UUID.fromString("00002a01-0000-1000-8000-00805f9b34fb"),
                0x0004,
                0x0005,
                0x02,
            )
            // 2. Generic Attribute Service (0x1801), handles 0x0006-0x000D
            .addPrimaryService(
                UUID.fromString("00001801-0000-1000-8000-00805f9b34fb"),
                0x0006,
                0x000D,
            )
            .addCharacteristic(
                UUID.fromString("00002a05-0000-1000-8000-00805f9b34fb"),
                0x0007,
                0x0008,
                0x20,
            )
            .addDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"), 0x0009)
            .addCharacteristic(
                UUID.fromString("00002b29-0000-1000-8000-00805f9b34fb"),
                0x000A,
                0x000B,
                0x0A,
            )
            .addCharacteristic(
                UUID.fromString("00002b2a-0000-1000-8000-00805f9b34fb"),
                0x000C,
                0x000D,
                0x02,
            )
            // 3. Link Loss Service (0x1803) - Note: Using 0x1808 (Glucose) as per spec appendix
            .addPrimaryService(
                UUID.fromString("00001808-0000-1000-8000-00805f9b34fb"),
                0x000E,
                0x0013,
            )
            .addIncludedService(
                UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb"),
                0x000F,
                0x0014,
                0x0016,
            )
            .addCharacteristic(
                UUID.fromString("00002a18-0000-1000-8000-00805f9b34fb"),
                0x0010,
                0x0011,
                0xA2,
            )
            .addDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"), 0x0012)
            .addDescriptor(UUID.fromString("00002900-0000-1000-8000-00805f9b34fb"), 0x0013)
            // 4. Battery Service (0x180F) - secondary service
            .addSecondaryService(
                UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb"),
                0x0014,
                0x0016,
            )
            .addCharacteristic(
                UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb"),
                0x0015,
                0x0016,
                0x02,
            )
            .build()
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_PRELOAD_GATT_DATABASE)
    fun preloadGattDatabase_withoutPermission_throwsSecurityException() {
        val db = createTestDatabase()
        val callback = object : BluetoothGattDatabaseCallback {
            override fun onGattDatabasePreloaded(hash: ByteArray) {}
            override fun onError(status: Int) {}
        }

        try {
            adapter.preloadGattDatabase(db, context.mainExecutor, callback)
            throw AssertionError("SecurityException was expected")
        } catch (e: SecurityException) {
            // Expected
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_PRELOAD_GATT_DATABASE)
    fun preloadGattDatabase_success() {
        val db = createTestDatabase()
        val expectedHash = byteArrayOf(
            0xF1.toByte(), 0xCA.toByte(), 0x2D.toByte(), 0x48.toByte(),
            0xEC.toByte(), 0xF5.toByte(), 0x8B.toByte(), 0xAC.toByte(),
            0x8A.toByte(), 0x88.toByte(), 0x30.toByte(), 0xBB.toByte(),
            0xB9.toByte(), 0xFB.toByte(), 0xA9.toByte(), 0x90.toByte()
        )

        val latch = CountDownLatch(1)
        var callbackHash: ByteArray? = null

        val callback = object : BluetoothGattDatabaseCallback {
            override fun onGattDatabasePreloaded(hash: ByteArray) {
                callbackHash = hash
                latch.countDown()
            }
            override fun onError(status: Int) {
                latch.countDown()
            }
        }

        Permissions.with(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            adapter.preloadGattDatabase(db, context.mainExecutor, callback)
        }

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue()
        callbackHash?.let {
            assertThat(it).isEqualTo(expectedHash)
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_PRELOAD_GATT_DATABASE)
    fun getElements_returnsCorrectValues() {
        val db = createTestDatabase()

        val elements = db.getElements()
        assertThat(elements).hasSize(15)

        val serviceElement = elements[0]
        assertThat(serviceElement.getType()).isEqualTo(BluetoothGattDbElement.TYPE_PRIMARY_SERVICE)
        assertThat(
            serviceElement.getUuid()
        ).isEqualTo(UUID.fromString("00001800-0000-1000-8000-00805f9b34fb"))
        assertThat(serviceElement.getAttributeHandle()).isEqualTo(0x0001)
        assertThat(serviceElement.getStartHandle()).isEqualTo(0x0001)
        assertThat(serviceElement.getEndHandle()).isEqualTo(0x0005)

        val charElement = elements[1]
        assertThat(charElement.getType()).isEqualTo(BluetoothGattDbElement.TYPE_CHARACTERISTIC)
        assertThat(
            charElement.getUuid()
        ).isEqualTo(UUID.fromString("00002a00-0000-1000-8000-00805f9b34fb"))
        assertThat(charElement.getAttributeHandle()).isEqualTo(0x0003)
        assertThat(charElement.getStartHandle()).isEqualTo(0x0002)
        assertThat(charElement.getEndHandle()).isEqualTo(0)
        assertThat(charElement.getProperties()).isEqualTo(0x0A)

        val descElement = elements[5]
        assertThat(descElement.getType()).isEqualTo(BluetoothGattDbElement.TYPE_DESCRIPTOR)
        assertThat(
            descElement.getUuid()
        ).isEqualTo(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
        assertThat(descElement.getAttributeHandle()).isEqualTo(0x0009)
        assertThat(descElement.getStartHandle()).isEqualTo(0)
        assertThat(descElement.getEndHandle()).isEqualTo(0)
        assertThat(
            descElement.getExtendedProperties()
        ).isEqualTo(0) // Default extended properties when not provided is 0
    }
}
