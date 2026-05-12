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
import android.hardware.hid.Report
import android.os.OutcomeReceiver
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiTest
import com.android.cts.input.InputJsonParser
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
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
class HidApiTest {
    @get:Rule val createCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()!!

    private val mInstrumentation = InstrumentationRegistry.getInstrumentation()
    private val mContext: Context = ApplicationProvider.getApplicationContext()
    private var mHidManager: HidManager? = null
    private val executor = Executors.newSingleThreadExecutor()
    private var mFakeButtonpad: FakeButtonpad? = null

    @Before
    fun setUp() {
        mHidManager = mContext.getSystemService(HidManager::class.java)
        mFakeButtonpad = FakeButtonpad(mInstrumentation, null)
    }

    @After
    fun tearDown() {
        mFakeButtonpad?.close()
    }

    @ApiTest(apis = ["android.hardware.hid.HidManager#getDevices"])
    @Test
    fun test_getDevices() {
        val parser = InputJsonParser(mContext)
        val jsonStr = parser.readRegisterCommand(FakeButtonpad.RESOURCE_ID)
        val json = JSONObject(jsonStr)
        val expectedVid = json.getInt("vid")
        val expectedPid = json.getInt("pid")
        val descriptorArray = json.getJSONArray("descriptor")
        val expectedDescriptor = ByteArray(descriptorArray.length()) { i ->
            descriptorArray.getInt(i).toByte()
        }

        var targetDevice: HidDevice? = null
        for (i in 0 until MAX_POLL_ITERATIONS) {
            val devices = mHidManager!!.getDevices()
            targetDevice = devices.find {
              it.vendorId == expectedVid && it.productId == expectedPid
            }
            if (targetDevice != null) {
                break
            }
            Thread.sleep(POLL_INTERVAL_MS)
        }

        assertWithMessage("Expected HID device not found in time")
            .that(targetDevice)
            .isNotNull()

        assertWithMessage("Transport must be USB")
            .that(targetDevice!!.transport)
            .isEqualTo(HidDevice.TRANSPORT_USB)

        assertWithMessage("Report descriptor must match")
            .that(targetDevice.reportDescriptor)
            .isEqualTo(expectedDescriptor)
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#open"])
    @Test
    fun test_open() {
        val device = waitForHidDevice()
        assertWithMessage("Device ${device.name} failed to open")
            .that(openDeviceBlocking(device)).isTrue()
        device.close()
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#close"])
    @Test
    fun test_close() {
        val device = waitForHidDevice()
        assumeTrue("Setup failed: could not open device", openDeviceBlocking(device))
        device.close()
        assertWithMessage("Device should report as closed after close()")
            .that(device.isOpen).isFalse()
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#open"])
    @Test
    fun test_stateTransition_ConcurrentOpen() {
        val device = waitForHidDevice()
        val latch = CountDownLatch(2)
        val successCount = AtomicInteger(0)

        val receiver = object : OutcomeReceiver<HidDevice, Exception> {
            override fun onResult(res: HidDevice) {
                successCount.incrementAndGet()
                latch.countDown()
            }
            override fun onError(e: Exception) = latch.countDown()
        }

        // Trigger two opens: verifies State.OPENING queues callbacks
        device.open(executor, receiver)
        device.open(executor, receiver)

        latch.await(5, TimeUnit.SECONDS)
        assertWithMessage("Both concurrent callbacks should have succeeded")
            .that(successCount.get()).isEqualTo(2)

        device.close()
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#open", "android.hardware.hid.HidDevice#close"])
    @Test
    fun test_stateTransition_SequentialOpenClose() {
        val device = waitForHidDevice()
        val latch = CountDownLatch(1)
        device.open(executor, object : OutcomeReceiver<HidDevice, Exception> {
            override fun onResult(res: HidDevice) = latch.countDown()
            override fun onError(e: Exception) = latch.countDown()
        })
        assertTrue("Device failed to open in time", latch.await(5, TimeUnit.SECONDS))
        device.close()
        assertFalse(device.isOpen)
    }

    private fun waitForHidDevice(): HidDevice {
        val buttonpad = mFakeButtonpad
        assumeTrue("Fake buttonpad is not initialized", buttonpad != null)
        val expectedVid = buttonpad!!.vendorId
        val expectedPid = buttonpad.productId

        for (i in 0 until MAX_POLL_ITERATIONS) {
            val devices = mHidManager!!.getDevices()
            val match = devices.find { it.vendorId == expectedVid && it.productId == expectedPid }
            if (match != null) {
                return match
            }
            Thread.sleep(POLL_INTERVAL_MS)
        }
        assumeTrue("Setup failed: fake HID device not registered in time", false)
        throw IllegalStateException("Unreachable")
    }

    private fun openDeviceBlocking(device: HidDevice): Boolean {
        val latch = CountDownLatch(1)
        device.open(executor, object : OutcomeReceiver<HidDevice, Exception> {
            override fun onResult(result: HidDevice) = latch.countDown()
            override fun onError(e: Exception) = latch.countDown()
        })
        return latch.await(5, TimeUnit.SECONDS) && device.isOpen
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#getFeatureReport"])
    @Test
    fun test_getFeatureReport() {
        val expectedReports = getExpectedFeatureReports()
        assertTrue("Feature reports must be defined in JSON", expectedReports.isNotEmpty())

        val device = waitForHidDevice()
        for ((expectedReportId, expectedData) in expectedReports) {
            runWithOpenDevice(device) { openedDevice ->
                val latch = CountDownLatch(1)
                val errorRef = AtomicReference<Exception?>()
                val resultRef = AtomicReference<Report?>()

                openedDevice.getFeatureReport(
                    expectedReportId,
                    executor,
                    object : OutcomeReceiver<Report, Exception> {
                        override fun onResult(result: Report) {
                            resultRef.set(result)
                            latch.countDown()
                        }

                        override fun onError(error: Exception) {
                            errorRef.set(error)
                            latch.countDown()
                        }
                    },
                )

                assertTrue("getFeatureReport timed out", latch.await(5, TimeUnit.SECONDS))
                errorRef.get()?.let {
                    fail("getFeatureReport failed for Report ID $expectedReportId: ${it.message}")
                }
                val report = resultRef.get()!!
                assertThat(report.reportId).isEqualTo(expectedReportId)
                val buffer = report.data
                val receivedBytes = ByteArray(buffer.remaining())
                buffer.get(receivedBytes)
                assertThat(receivedBytes).isEqualTo(expectedData)
            }
        }
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#getFeatureReport"])
    @Test
    fun test_getFeatureReport_DeviceNotOpen() {
        val device = waitForHidDevice()
        assertFalse(device.isOpen)

        val latch = CountDownLatch(1)
        val errorRef = AtomicReference<Exception?>()
        var unexpectedSuccess = false

        device.getFeatureReport(
            1,
            executor,
            object : OutcomeReceiver<Report, Exception> {
                override fun onResult(result: Report) {
                    unexpectedSuccess = true
                    latch.countDown()
                }

                override fun onError(error: Exception) {
                    errorRef.set(error)
                    latch.countDown()
                }
            },
        )

        assertTrue("getFeatureReport timed out", latch.await(5, TimeUnit.SECONDS))
        assertFalse("getFeatureReport should have failed when device is closed", unexpectedSuccess)
        val error = errorRef.get()
        assertNotNull("Callback should have received an error", error)
        assertTrue("Error should be IllegalStateException", error is IllegalStateException)
        assertWithMessage("Error message should match closed device error")
            .that(error!!.message).isEqualTo("Device is not open")
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#getFeatureReport"])
    @Test
    fun test_getFeatureReport_InvalidReportId() {
        val device = waitForHidDevice()
        runWithOpenDevice(device) { openedDevice ->
            val latch = CountDownLatch(1)
            val errorRef = AtomicReference<Exception?>()
            var unexpectedSuccess = false

            // Report ID 999 is highly likely invalid for typical HID devices
            openedDevice.getFeatureReport(
                999,
                executor,
                object : OutcomeReceiver<Report, Exception> {
                    override fun onResult(result: Report) {
                        unexpectedSuccess = true
                        latch.countDown()
                    }

                    override fun onError(error: Exception) {
                        errorRef.set(error)
                        latch.countDown()
                    }
                },
            )

            assertTrue("getFeatureReport timed out", latch.await(5, TimeUnit.SECONDS))
            assertFalse(
                "getFeatureReport should have failed for invalid report ID",
                unexpectedSuccess
            )
            val error = errorRef.get()
            assertNotNull("Callback should have received an error", error)
            assertTrue("Error should be IOException", error is IOException)
        }
    }

    /** Helper to open a device, execute a block, and ensure it's closed. */
    private fun runWithOpenDevice(device: HidDevice, block: (HidDevice) -> Unit) {
        val openLatch = CountDownLatch(1)
        val openError = AtomicReference<Exception?>()
        val openedDevice = AtomicReference<HidDevice?>()

        device.open(
            executor,
            object : OutcomeReceiver<HidDevice, Exception> {
                override fun onResult(result: HidDevice) {
                    openedDevice.set(result)
                    openLatch.countDown()
                }

                override fun onError(e: Exception) {
                    openError.set(e)
                    openLatch.countDown()
                }
            },
        )

        if (openLatch.await(5, TimeUnit.SECONDS) && openError.get() == null) {
            try {
                block(openedDevice.get()!!)
            } finally {
                device.close()
            }
        } else {
            fail("Failed to open device ${device.name} for testing: ${openError.get()?.message}")
        }
    }

    private fun getExpectedFeatureReports(): List<Pair<Int, ByteArray>> {
      val parser = InputJsonParser(mContext)
      val jsonStr = parser.readRegisterCommand(FakeButtonpad.RESOURCE_ID)
      val json = JSONObject(jsonStr)
      val featureReportsArray = json.optJSONArray("feature_reports") ?: return emptyList()

      val expectedReports = mutableListOf<Pair<Int, ByteArray>>()
      for (i in 0 until featureReportsArray.length()) {
        val reportObj = featureReportsArray.getJSONObject(i)
        val reportId = reportObj.getInt("id")
        val dataArray = reportObj.getJSONArray("data")
        // dataArray[0] is the Report ID byte, remaining bytes are the payload (e.g., button colors)
        val expectedData = ByteArray(dataArray.length() - 1) { index ->
          dataArray.getInt(index + 1).toByte()
        }
        expectedReports.add(Pair(reportId, expectedData))
      }
      return expectedReports
    }

    companion object {
      private const val MAX_POLL_ITERATIONS = 50
      private const val POLL_INTERVAL_MS = 100L
    }
}
