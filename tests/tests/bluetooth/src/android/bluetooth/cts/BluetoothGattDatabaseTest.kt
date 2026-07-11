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

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_PRELOAD_GATT_DATABASE)
    fun preloadGattDatabase_withoutPermission_throwsSecurityException() {
        val db = BluetoothGattDatabase.Builder().addPrimaryService(
            UUID.randomUUID(),
            0x0001,
            0x0001
        ).build()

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
        val serviceUuid = UUID.randomUUID()
        val db = BluetoothGattDatabase.Builder().addPrimaryService(
            serviceUuid,
            0x0001,
            0x0001
        ).build()

        val latch = CountDownLatch(1)
        var callbackStatus = -1
        var callbackHash: ByteArray? = null

        val callback = object : BluetoothGattDatabaseCallback {
            override fun onGattDatabasePreloaded(hash: ByteArray) {
                callbackHash = hash
                latch.countDown()
            }
            override fun onError(status: Int) {
                callbackStatus = status
                latch.countDown()
            }
        }

        Permissions.with(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            adapter.preloadGattDatabase(db, context.mainExecutor, callback)
        }

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue()
        assertThat(callbackHash).isNotNull()
        assertThat(callbackHash!!.size).isEqualTo(16)
        assertThat(callbackStatus).isEqualTo(-1)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_PRELOAD_GATT_DATABASE)
    fun getElements_returnsCorrectValues() {
        val serviceUuid = UUID.randomUUID()
        val charUuid = UUID.randomUUID()
        val descUuid = UUID.randomUUID()

        val serviceHandle = 1
        val serviceEndHandle = 10
        val charDeclHandle = 2
        val charValueHandle = 3
        val charProps = 0x02
        val descHandle = 4
        val descExtProps = 0x01

        val db = BluetoothGattDatabase.Builder()
            .addPrimaryService(serviceUuid, serviceHandle, serviceEndHandle)
            .addCharacteristic(charUuid, charDeclHandle, charValueHandle, charProps)
            .addDescriptor(descUuid, descHandle, descExtProps)
            .build()

        val elements = db.getElements()
        assertThat(elements).hasSize(3)

        val serviceElement = elements[0]
        assertThat(serviceElement.getType()).isEqualTo(BluetoothGattDbElement.TYPE_PRIMARY_SERVICE)
        assertThat(serviceElement.getUuid()).isEqualTo(serviceUuid)
        assertThat(serviceElement.getAttributeHandle()).isEqualTo(serviceHandle)
        assertThat(serviceElement.getStartHandle()).isEqualTo(serviceHandle)
        assertThat(serviceElement.getEndHandle()).isEqualTo(serviceEndHandle)

        val charElement = elements[1]
        assertThat(charElement.getType()).isEqualTo(BluetoothGattDbElement.TYPE_CHARACTERISTIC)
        assertThat(charElement.getUuid()).isEqualTo(charUuid)
        assertThat(charElement.getAttributeHandle()).isEqualTo(charValueHandle)
        assertThat(charElement.getStartHandle()).isEqualTo(charDeclHandle)
        assertThat(charElement.getEndHandle()).isEqualTo(0)
        assertThat(charElement.getProperties()).isEqualTo(charProps)

        val descElement = elements[2]
        assertThat(descElement.getType()).isEqualTo(BluetoothGattDbElement.TYPE_DESCRIPTOR)
        assertThat(descElement.getUuid()).isEqualTo(descUuid)
        assertThat(descElement.getAttributeHandle()).isEqualTo(descHandle)
        assertThat(descElement.getStartHandle()).isEqualTo(0)
        assertThat(descElement.getEndHandle()).isEqualTo(0)
        assertThat(descElement.getExtendedProperties()).isEqualTo(descExtProps)
    }
}
