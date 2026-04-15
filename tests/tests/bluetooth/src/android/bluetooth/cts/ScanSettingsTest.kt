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

import android.bluetooth.le.ScanSettings
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Parcel
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Test for Bluetooth LE {@link ScanSettings}. */
@RunWith(AndroidJUnit4::class)
class ScanSettingsTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().context
        Assume.assumeTrue(context.isBleSupported())
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun defaultSettings() {
        val settings = ScanSettings.Builder().build()
        assertThat(settings.callbackType).isEqualTo(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
        assertThat(settings.scanMode).isEqualTo(ScanSettings.SCAN_MODE_LOW_POWER)
        assertThat(settings.scanResultType).isEqualTo(ScanSettings.SCAN_RESULT_TYPE_FULL)
        assertThat(settings.reportDelayMillis).isEqualTo(0)
        assertThat(settings.legacy).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun builderSettings() {
        val builder = ScanSettings.Builder()

        // setScanMode boundary check
        assertFailsWith<IllegalArgumentException> {
            builder.setScanMode(ScanSettings.SCAN_MODE_OPPORTUNISTIC - 1)
        }
        assertFailsWith<IllegalArgumentException> {
            builder.setScanMode(6) // 6 = ScanSettings.SCAN_MODE_SCREEN_OFF_BALANCED + 1
        }

        // setCallbackType boundary check
        assertFailsWith<IllegalArgumentException> {
            builder.setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES - 1)
        }
        assertFailsWith<IllegalArgumentException> {
            builder.setCallbackType(ScanSettings.CALLBACK_TYPE_MATCH_LOST + 1)
        }

        // setScanResultType boundary check
        assertFailsWith<IllegalArgumentException> {
            builder.setScanResultType(ScanSettings.SCAN_RESULT_TYPE_FULL - 1)
        }
        assertFailsWith<IllegalArgumentException> {
            builder.setScanResultType(ScanSettings.SCAN_RESULT_TYPE_ABBREVIATED + 1)
        }

        assertFailsWith<IllegalArgumentException> { builder.setReportDelay(-1) }

        // setNumOfMatches boundary check
        assertFailsWith<IllegalArgumentException> {
            builder.setNumOfMatches(ScanSettings.MATCH_NUM_ONE_ADVERTISEMENT - 1)
        }
        assertFailsWith<IllegalArgumentException> {
            builder.setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT + 1)
        }

        // setMatchMode boundary check
        assertFailsWith<IllegalArgumentException> {
            builder.setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE - 1)
        }
        assertFailsWith<IllegalArgumentException> {
            builder.setMatchMode(ScanSettings.MATCH_MODE_STICKY + 1)
        }

        val cbType = ScanSettings.CALLBACK_TYPE_MATCH_LOST or ScanSettings.CALLBACK_TYPE_FIRST_MATCH

        val settings =
            builder
                .apply {
                    setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                    setCallbackType(cbType)
                    setScanResultType(ScanSettings.SCAN_RESULT_TYPE_ABBREVIATED)
                    setReportDelay(0xDEAD)
                    setNumOfMatches(ScanSettings.MATCH_NUM_FEW_ADVERTISEMENT)
                    setMatchMode(ScanSettings.MATCH_MODE_STICKY)
                    setLegacy(false)
                    setPhy(0xCAFE)
                }
                .build()

        assertThat(settings.scanMode).isEqualTo(ScanSettings.SCAN_MODE_BALANCED)
        assertThat(settings.callbackType).isEqualTo(cbType)
        assertThat(settings.scanResultType).isEqualTo(ScanSettings.SCAN_RESULT_TYPE_ABBREVIATED)
        assertThat(settings.reportDelayMillis).isEqualTo(0xDEAD)
        assertThat(settings.legacy).isFalse()
        assertThat(settings.phy).isEqualTo(0xCAFE)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun describeContents() {
        val settings = ScanSettings.Builder().build()
        assertThat(settings.describeContents()).isEqualTo(0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun readWriteParcel() {
        val reportDelayMillis = 60 * 1000L
        val parcel = Parcel.obtain()
        val settings =
            ScanSettings.Builder()
                .setReportDelay(reportDelayMillis)
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
                .build()
        settings.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val settingsFromParcel = ScanSettings.CREATOR.createFromParcel(parcel)
        assertThat(settingsFromParcel.reportDelayMillis).isEqualTo(reportDelayMillis)
        assertThat(settings.scanMode).isEqualTo(ScanSettings.SCAN_MODE_LOW_LATENCY)
    }

    @Test
    fun rssiThreshold() {
        val rssiThreshold = -50
        val settingsRssi = ScanSettings.Builder().setRssiThreshold(rssiThreshold).build()
        assertThat(settingsRssi.rssiThreshold).isEqualTo(rssiThreshold)
    }

    @Test
    fun scanType_isActiveByDefault() {
        val settings = ScanSettings.Builder().build()
        assertThat(settings.scanType).isEqualTo(ScanSettings.SCAN_TYPE_ACTIVE)
    }

    @Test
    fun scanType() {
        val settings = ScanSettings.Builder().setScanType(ScanSettings.SCAN_TYPE_PASSIVE).build()
        assertThat(settings.scanType).isEqualTo(ScanSettings.SCAN_TYPE_PASSIVE)
    }
}
