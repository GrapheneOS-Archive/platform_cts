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

package android.companion.cts.core

import android.companion.Flags
import android.companion.OutOfBandPairingRequest
import android.os.Parcel
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Test [android.companion.OutOfBandPairingRequest] and [android.companion.OutOfBandPairingRequest.Builder].
 *
 * Run: atest CtsCompanionDeviceManagerCoreTestCases:OutOfBandPairingRequestTest
 */
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_TRUST_PAIRING)
class OutOfBandPairingRequestTest {

    @get:Rule
    val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    fun test_builder_defaultValues() {
        val request = OutOfBandPairingRequest.Builder().build()
        assertFalse(request.isBluetoothLe())
    }

    @Test
    fun test_builder_setBluetoothLe() {
        val requestTrue = OutOfBandPairingRequest.Builder()
            .setBluetoothLe(true)
            .build()
        assertTrue(requestTrue.isBluetoothLe())

        val requestFalse = OutOfBandPairingRequest.Builder()
            .setBluetoothLe(false)
            .build()
        assertFalse(requestFalse.isBluetoothLe())
    }

    @Test
    fun test_equalsAndHashCode() {
        val request1 = OutOfBandPairingRequest.Builder().setBluetoothLe(true).build()
        val request2 = OutOfBandPairingRequest.Builder().setBluetoothLe(true).build()
        val request3 = OutOfBandPairingRequest.Builder().setBluetoothLe(false).build()

        assertEquals(request1, request2)
        assertEquals(request1.hashCode(), request2.hashCode())

        assertNotEquals(request1, request3)
    }

    @Test
    fun test_parcelable() {
        val request = OutOfBandPairingRequest.Builder().setBluetoothLe(true).build()

        val parcel = Parcel.obtain()
        request.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val restored = OutOfBandPairingRequest.CREATOR.createFromParcel(parcel)
        parcel.recycle()

        assertEquals(request, restored)
        assertTrue(restored.isBluetoothLe())
    }
}

