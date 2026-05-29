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
import android.content.pm.PackageManager
import android.hardware.hid.HidDevice
import android.hardware.hid.HidManager
import android.hardware.hid.Report
import android.os.OutcomeReceiver
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiSelector
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.SystemUtil
import com.android.cts.input.InputJsonParser
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeFalse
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
        val packageManager = mContext.packageManager
        // TODO: b/516106219 - Do not run on watch till wear sysui changes land.
        assumeFalse(packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))
        mHidManager = mContext.getSystemService(HidManager::class.java)
        mFakeButtonpad = FakeButtonpad(mInstrumentation, null)
    }

    @After
    fun tearDown() {
        mFakeButtonpad?.close()
    }

    @ApiTest(apis = ["android.hardware.hid.HidManager#canEnumerateDevices"])
    @Test
    fun test_canEnumerateDevices_true() {
        // AppOpsManager.MODE_ALLOWED is already granted at the package level via
        // RunCommandTargetPreparer in AndroidTest.xml.
        assertThat(mHidManager!!.canEnumerateDevices()).isTrue()
    }

    @ApiTest(apis = ["android.hardware.hid.HidManager#canEnumerateDevices"])
    @Test
    fun test_canEnumerateDevices_false() {
        SystemUtil.runWithShellPermissionIdentity {
            val appOpsManager = mContext.getSystemService(android.app.AppOpsManager::class.java)!!
            val uid = mContext.packageManager.getPackageUid(mContext.packageName, 0)
            try {
                appOpsManager.setUidMode(
                    OPSTR_ACCESS_HID,
                    uid,
                    android.app.AppOpsManager.MODE_IGNORED
                )
                assertThat(mHidManager!!.canEnumerateDevices()).isFalse()
            } finally {
                appOpsManager.setUidMode(
                    OPSTR_ACCESS_HID,
                    uid,
                    android.app.AppOpsManager.MODE_ALLOWED
                )
            }
        }
    }

    @ApiTest(
        apis = [
            "android.hardware.hid.HidManager#getDevices",
            "android.hardware.hid.HidDevice#getVendorId",
            "android.hardware.hid.HidDevice#getProductId",
            "android.hardware.hid.HidDevice#getTransport",
            "android.hardware.hid.HidDevice#getReportDescriptor",
            "android.hardware.hid.HidDevice#getUniqueId",
            "android.hardware.hid.HidDevice#getPhysicalAddress",
        ]
    )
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
        val expectedUniqueId = json.getString("uniq")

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

        assertWithMessage("Unique ID must match")
            .that(targetDevice.uniqueId)
            .isEqualTo(expectedUniqueId)

        // Physical address is an empty string for virtual uhid automated devices
        // because the driver does not bind to physical bus port hierarchy topology.
        assertWithMessage("Physical address must not be null")
            .that(targetDevice.physicalAddress)
            .isNotNull()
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
        acceptPermissionDialog()

        latch.await(5, TimeUnit.SECONDS)
        // We only expect one permission dialog because the service queues the open requests.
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
        acceptPermissionDialog()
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
        acceptPermissionDialog()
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

        assertThrows(IllegalStateException::class.java) {
            device.getFeatureReport(
                1,
                executor,
                object : OutcomeReceiver<Report, Exception> {
                    override fun onResult(result: Report) {}
                    override fun onError(error: Exception) {}
                },
            )
        }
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
            assertTrue(
                "Error should be IllegalArgumentException",
                error is IllegalArgumentException
            )
        }
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#sendFeatureReport"])
    @Test
    fun test_sendFeatureReport() {
        val device = waitForHidDevice()
        runWithOpenDevice(device) { openedDevice ->
            val latch = CountDownLatch(1)
            val errorRef = AtomicReference<Exception?>()

            val expectedRawData = byteArrayOf(0x01, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66)
            val payload = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66)
            val report = Report(1, ByteBuffer.wrap(payload))

            val setReportLatch = CountDownLatch(1)
            val setReportReceived = AtomicBoolean(false)
            Thread {
                for (i in 0 until MAX_POLL_ITERATIONS) {
                    if (mFakeButtonpad!!.getReceivedSetReport().isNotEmpty()) {
                        setReportReceived.set(true)
                        break
                    }
                    Thread.sleep(POLL_INTERVAL_MS)
                }
                if (setReportReceived.get()) {
                    mFakeButtonpad!!.sendSetReportReply(true)
                }
                setReportLatch.countDown()
            }.start()

            openedDevice.sendFeatureReport(
                report,
                executor,
                object : OutcomeReceiver<Void?, Exception> {
                    override fun onResult(result: Void?) {
                        latch.countDown()
                    }

                    override fun onError(error: Exception) {
                        errorRef.set(error)
                        latch.countDown()
                    }
                }
            )

            assertTrue(
                "Expected SET_REPORT event not received by device",
                setReportLatch.await(5, TimeUnit.SECONDS)
            )
            assertTrue("Expected SET_REPORT event not received by device", setReportReceived.get())
            assertThat(mFakeButtonpad!!.getReceivedSetReport().last().reportData)
                .isEqualTo(expectedRawData)

            assertTrue("sendFeatureReport timed out", latch.await(5, TimeUnit.SECONDS))
            assertNull("sendFeatureReport failed unexpectedly", errorRef.get())
        }
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#sendFeatureReport"])
    @Test
    fun test_sendFeatureReport_DeviceNotOpen() {
        val device = waitForHidDevice()
        assertFalse(device.isOpen)

        val report = Report(1, ByteBuffer.wrap(byteArrayOf(0x01)))

        assertThrows(IllegalStateException::class.java) {
            device.sendFeatureReport(
                report,
                executor,
                object : OutcomeReceiver<Void?, Exception> {
                    override fun onResult(result: Void?) {}
                    override fun onError(error: Exception) {}
                }
            )
        }
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#sendOutputReport"])
    @Test
    fun test_sendOutputReport() {
        val device = waitForHidDevice()
        runWithOpenDevice(device) { openedDevice ->
            val latch = CountDownLatch(1)
            val errorRef = AtomicReference<Exception?>()

            val expectedRawData = byteArrayOf(0x01, 0x10, 0x20, 0x30, 0x40, 0x50, 0x60)
            val payload = byteArrayOf(0x10, 0x20, 0x30, 0x40, 0x50, 0x60)
            val report = Report(1, ByteBuffer.wrap(payload))

            val outputReportLatch = CountDownLatch(1)
            val outputReportReceived = AtomicBoolean(false)
            Thread {
                for (i in 0 until MAX_POLL_ITERATIONS) {
                    if (mFakeButtonpad!!.getReceivedOutput().isNotEmpty()) {
                        outputReportReceived.set(true)
                        break
                    }
                    Thread.sleep(POLL_INTERVAL_MS)
                }
                outputReportLatch.countDown()
            }.start()

            openedDevice.sendOutputReport(
                report,
                executor,
                object : OutcomeReceiver<Void?, Exception> {
                    override fun onResult(result: Void?) {
                        latch.countDown()
                    }

                    override fun onError(error: Exception) {
                        errorRef.set(error)
                        latch.countDown()
                    }
                }
            )

            assertTrue(
                "Expected OUTPUT event not received by device",
                outputReportLatch.await(5, TimeUnit.SECONDS)
            )
            assertTrue("Expected OUTPUT event not received by device", outputReportReceived.get())
            assertThat(mFakeButtonpad!!.getReceivedOutput().last().reportData)
                .isEqualTo(expectedRawData)

            assertTrue("sendOutputReport timed out", latch.await(5, TimeUnit.SECONDS))
            assertNull("sendOutputReport failed unexpectedly", errorRef.get())
        }
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#sendOutputReport"])
    @Test
    fun test_sendOutputReport_DeviceNotOpen() {
        val device = waitForHidDevice()
        assertFalse(device.isOpen)

        val report = Report(1, ByteBuffer.wrap(byteArrayOf(0x01)))

        assertThrows(IllegalStateException::class.java) {
            device.sendOutputReport(
                report,
                executor,
                object : OutcomeReceiver<Void?, Exception> {
                    override fun onResult(result: Void?) {}
                    override fun onError(error: Exception) {}
                }
            )
        }
    }

    /**
     * Helper to open a device, execute a block, and ensure it's closed.
     */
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
        acceptPermissionDialog()

        if (openLatch.await(5, TimeUnit.SECONDS) && openError.get() == null) {
            try {
                block(openedDevice.get()!!)
            } finally {
                device.close()
            }
        } else {
            val error = openError.get()
            if (error != null) {
                fail("Failed to open device ${device.name} for testing: $error")
            } else {
                fail("Failed to open device ${device.name} for testing: Timeout")
            }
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

    private fun acceptPermissionDialog() {
        val uiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val allowButton = uiDevice.findObject(
            UiSelector()
                .packageName("com.android.systemui")
                .resourceId("com.android.systemui:id/hid_device_dialog_allow_only_this_time_button")
        )
        assertTrue(
            "Permission dialog allow button not found in time",
            allowButton.waitForExists(DIALOG_WAIT_MS)
        )
        allowButton.click()
    }
    companion object {
      // Redefined here because AppOpsManager.OPSTR_ACCESS_HID is annotated with @hide
      // and is unavailable when compiling against test_current SDK stubs.
      private const val OPSTR_ACCESS_HID = "android:access_hid"
      private const val MAX_POLL_ITERATIONS = 50
      private const val POLL_INTERVAL_MS = 100L
      private const val DIALOG_WAIT_MS = 5000L
    }
}
