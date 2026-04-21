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

import android.hardware.hid.Report
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import java.nio.ByteBuffer
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A simple compatibility test for Hid API.
 *
 * atest CtsHidTestCases
 */
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(com.android.hardware.input.Flags.FLAG_HID_API)
class ReportTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()!!

    @ApiTest(
        apis = ["android.hardware.hid.Report#getReportId", "android.hardware.hid.Report#getData"]
    )
    @Test
    fun test_constructorAndGetters() {
        val data = byteArrayOf(0x0A, 0x0B, 0x0C)
        val buffer = ByteBuffer.wrap(data)
        val reportId = 5

        // Test primary constructor
        val report = Report(reportId, buffer)
        assertThat(report.reportId).isEqualTo(reportId)

        val retrievedBuffer = report.data
        assertThat(retrievedBuffer.isReadOnly).isTrue()

        val retrievedBytes = ByteArray(retrievedBuffer.remaining())
        retrievedBuffer.get(retrievedBytes)
        assertThat(retrievedBytes).isEqualTo(data)

        // Test constructor defaulting reportId to zero
        val defaultReport = Report(buffer)
        assertThat(defaultReport.reportId).isEqualTo(0)

        val defaultRetrievedBuffer = defaultReport.data
        val defaultRetrievedBytes = ByteArray(defaultRetrievedBuffer.remaining())
        defaultRetrievedBuffer.get(defaultRetrievedBytes)
        assertThat(defaultRetrievedBytes).isEqualTo(data)
    }

    @ApiTest(apis = ["android.hardware.hid.Report#getData"])
    @Test
    fun test_constructor_nullDataValidation() {
        // Verify NullPointerException is thrown if the data buffer is null
        assertThrows(NullPointerException::class.java) { Report(1, null!!) }

        assertThrows(NullPointerException::class.java) { Report(null!!) }
    }

    @ApiTest(apis = ["android.hardware.hid.Report#getData"])
    @Test
    fun test_immutability() {
        val data = byteArrayOf(0x01, 0x02, 0x03)
        val buffer = ByteBuffer.wrap(data)

        val report = Report(1, buffer)

        // 1. Modify the original buffer's position/limit
        buffer.position(1)
        buffer.limit(2)

        // Verify the report's data is unaffected (keeps the contents at snapshot time)
        val retrievedBuffer = report.data
        assertThat(retrievedBuffer.remaining()).isEqualTo(3)
        assertThat(retrievedBuffer.get(0)).isEqualTo(0x01)
        assertThat(retrievedBuffer.get(1)).isEqualTo(0x02)
        assertThat(retrievedBuffer.get(2)).isEqualTo(0x03)

        // 2. Verify that the retrieved data buffer is read-only
        assertThat(retrievedBuffer.isReadOnly).isTrue()

        // 3. Verify that mutating the retrieved buffer's indices doesn't affect new data retrievals
        retrievedBuffer.position(2)
        val newRetrievedBuffer = report.data
        assertThat(newRetrievedBuffer.position()).isEqualTo(0)
        assertThat(newRetrievedBuffer.remaining()).isEqualTo(3)
    }

    @ApiTest(apis = ["android.hardware.hid.Report#equals", "android.hardware.hid.Report#hashCode"])
    @Test
    fun test_equalsAndHashCode() {
        val buffer1 = ByteBuffer.wrap(byteArrayOf(0x11, 0x22))
        val buffer2 = ByteBuffer.wrap(byteArrayOf(0x11, 0x22))
        val buffer3 = ByteBuffer.wrap(byteArrayOf(0x33, 0x44))

        val reportA = Report(1, buffer1)
        val reportB = Report(1, buffer2)
        val reportC = Report(1, buffer3)
        val reportD = Report(2, buffer1)

        // Test equals reflexivity, symmetry, transitivity
        assertThat(reportA).isEqualTo(reportA)
        assertThat(reportA).isEqualTo(reportB)
        assertThat(reportB).isEqualTo(reportA)
        assertThat(reportA).isNotEqualTo(reportC)
        assertThat(reportA).isNotEqualTo(reportD)
        assertThat(reportA).isNotEqualTo(null)
        assertThat(reportA).isNotEqualTo("not a report")

        // Test hashCode consistency
        assertThat(reportA.hashCode()).isEqualTo(reportA.hashCode())
        assertThat(reportA.hashCode()).isEqualTo(reportB.hashCode())
        assertThat(reportA.hashCode()).isNotEqualTo(reportC.hashCode())
    }
}
