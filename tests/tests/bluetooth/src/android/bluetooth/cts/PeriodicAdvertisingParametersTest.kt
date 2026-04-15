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

import android.bluetooth.le.PeriodicAdvertisingParameters
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Parcel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PeriodicAdvertisingParametersTest {

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().context
        Assume.assumeTrue(context.isBleSupported())
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createFromParcel() {
        val parcel = Parcel.obtain()
        try {
            val params = PeriodicAdvertisingParameters.Builder().build()
            params.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val paramsFromParcel = PeriodicAdvertisingParameters.CREATOR.createFromParcel(parcel)
            assertParamsEquals(params, paramsFromParcel)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun defaultParameters() {
        val params = PeriodicAdvertisingParameters.Builder().build()
        assertThat(params.includeTxPower).isFalse()
        assertThat(params.interval).isEqualTo(INTERVAL_MAX)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun includeTxPower() {
        val params = PeriodicAdvertisingParameters.Builder().setIncludeTxPower(true).build()
        assertThat(params.includeTxPower).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun intervalWithInvalidValues() {
        assertThrows(IllegalArgumentException::class.java) {
            PeriodicAdvertisingParameters.Builder().setInterval(INTERVAL_MIN - 1).build()
        }
        assertThrows(IllegalArgumentException::class.java) {
            PeriodicAdvertisingParameters.Builder().setInterval(INTERVAL_MAX + 1).build()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun interval() {
        val params = PeriodicAdvertisingParameters.Builder().setInterval(INTERVAL_MIN).build()
        assertThat(params.interval).isEqualTo(INTERVAL_MIN)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun describeContents() {
        val params = PeriodicAdvertisingParameters.Builder().build()
        assertThat(params.describeContents()).isEqualTo(0)
    }

    private fun assertParamsEquals(
        params: PeriodicAdvertisingParameters,
        other: PeriodicAdvertisingParameters,
    ) {
        assertThat(params).isNotNull()
        assertThat(other).isNotNull()

        assertThat(other.includeTxPower).isEqualTo(params.includeTxPower)
        assertThat(other.interval).isEqualTo(params.interval)
    }

    companion object {
        // Values copied over from PeriodicAdvertisingParameters class.
        private const val INTERVAL_MIN = 80
        private const val INTERVAL_MAX = 65519
    }
}
