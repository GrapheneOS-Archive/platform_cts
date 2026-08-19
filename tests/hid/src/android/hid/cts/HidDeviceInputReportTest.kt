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
import android.hardware.hid.HidEventListener
import android.hardware.hid.HidManager
import android.hardware.hid.Report
import android.os.OutcomeReceiver
import android.os.SystemClock
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.PollingCheck
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@MediumTest
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(com.android.hardware.input.Flags.FLAG_ENABLE_HID_API_INPUT_REPORTS)
class HidDeviceInputReportTest {
    @get:Rule val createCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()!!

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var hidManager: HidManager
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var fakeDevice: FakeInputReportGamepad
    private lateinit var device: HidDevice
    private lateinit var listener: TestEventListener

    private var focusScenario: ActivityScenario<HidFocusActivity>? = null

    @Before
    fun setUp() {
        val packageManager = context.packageManager
        // TODO(b/539418093): Do not run on watch till wear sysui changes land.
        assumeFalse(packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))

        hidManager = context.getSystemService(HidManager::class.java)
        requireNotNull(hidManager)

        // Give the CTS test application focus so it can receive HID input reports
        focusScenario = ActivityScenario.launch(HidFocusActivity::class.java)

        fakeDevice = FakeInputReportGamepad(instrumentation, null)
        device = openDevice(FakeInputReportGamepad.VID, FakeInputReportGamepad.PID)

        // Main test event listener registered early for all tests. This listener, and
        // any other listener registered afterwards are automatically unregistered during
        // device.close() in teardDown().
        listener = TestEventListener()
        device.registerEventListener(executor, listener)
        waitForFocusPropagation(listener)
    }

    @After
    fun tearDown() {
        focusScenario?.close()
        if (::device.isInitialized) {
            try {
                device.close()
            } catch (e: SecurityException) {
                // Session invalidated on server side if peripheral disconnected first
            }
        }
        if (::fakeDevice.isInitialized) {
            fakeDevice.close()
        }
        executor.shutdownNow()
        if (::hidManager.isInitialized) {
            waitForLingeringVirtualDevicesToDisconnect()
        }
    }

    private fun waitForFocusPropagation(listener: TestEventListener) {
        val testReport = createReport1()
        for (i in 0 until 10) {
            fakeDevice.sendInputReport(testReport)
            val received = listener.waitForReport(500, TimeUnit.MILLISECONDS)
            if (received != null) {
                listener.clear()
                return
            }
        }
        org.junit.Assert.fail("Focus did not propagate to HID service within 5 seconds")
    }

    private fun waitForLingeringVirtualDevicesToDisconnect() {
        PollingCheck.waitFor(5000) {
            !hidManager.getDevices().any {
                it.vendorId == FakeInputReportGamepad.VID &&
                        it.productId == FakeInputReportGamepad.PID
            }
        }
    }

    private fun openDevice(vid: Int, pid: Int): HidDevice {
        var targetDevice: HidDevice? = null
        for (i in 0 until 20) {
            val devices = hidManager.getDevices()
            targetDevice = devices.find { it.vendorId == vid && it.productId == pid }
            if (targetDevice != null) {
                break
            }
            SystemClock.sleep(500)
        }
        val target = requireNotNull(targetDevice) { "Device not found in HidManager" }

        val latch = CountDownLatch(1)
        val deviceRef = AtomicReference<HidDevice>()
        val errorRef = AtomicReference<Exception>()

        target.open(executor, object : OutcomeReceiver<HidDevice, Exception> {
            override fun onResult(result: HidDevice) {
                deviceRef.set(result)
                latch.countDown()
            }

            override fun onError(error: Exception) {
                errorRef.set(error)
                latch.countDown()
            }
        })

        SystemUiPermissionDialogFinder.allowOnlyThisTime(instrumentation)

        assertTrue("Timeout opening device", latch.await(5, TimeUnit.SECONDS))
        if (errorRef.get() != null) {
            throw errorRef.get()
        }
        return deviceRef.get()
    }

    private fun verifyReport(expectedReport: ByteArray, receivedReport: Report?) {
        val target = requireNotNull(receivedReport) { "Received report should not be null" }
        assertEquals(expectedReport[0].toInt() and 0xFF, target.reportId)

        val expectedData = expectedReport.copyOfRange(1, expectedReport.size)
        val buffer = receivedReport.data
        val receivedBytes = ByteArray(buffer.remaining())
        buffer.get(receivedBytes)
        assertArrayEquals(expectedData, receivedBytes)
    }

    private fun createReport1(): ByteArray {
        val report62 = ByteArray(62)
        report62[0] = 1 // ID 1
        report62[1] = 0 // Button state
        for (i in 2 until 62) {
            report62[i] = i.toByte()
        }
        return report62
    }

    @ApiTest(apis = ["android.hardware.hid.HidEventListener#onInputReport"])
    @Test
    @RequiresFlagsEnabled(com.android.hardware.input.Flags.FLAG_ENABLE_HID_SERVICE_FOCUS_MONITORING)
    fun testReceiveInputReport_WithoutFocus() {
        // Drop focus by pressing Home key (transferring focus to Launcher UID)
        val uiDevice = UiDevice.getInstance(instrumentation)
        uiDevice.pressHome()
        uiDevice.waitForIdle()

        val report62 = createReport1()

        // The HID service takes time to learn about focus loss.
        // Probe continuously until a report is dropped, indicating focus loss notification processed
        var focusLossPropagated = false
        for (i in 0 until 50) {
            fakeDevice.sendInputReport(report62)
            val received = listener.waitForReport(500, TimeUnit.MILLISECONDS)
            if (received == null) {
                focusLossPropagated = true
                break
            }
        }
        assertTrue("HID service did not drop reports after focus loss timeout", focusLossPropagated)
    }

    @ApiTest(apis = ["android.hardware.hid.HidEventListener#onInputReport"])
    @Test
    fun testReportSizes() {
        // 1. Short report (62 bytes total: ID 1 + 1 byte button + 60 bytes data)
        val report62 = createReport1()
        fakeDevice.sendInputReport(report62)
        var received = listener.waitForReport(2, TimeUnit.SECONDS)
        verifyReport(report62, received)

        // 2. Exactly 128 byte transaction threshold
        val report128 = ByteArray(128)
        report128[0] = 2
        for (i in 1 until 128) {
            report128[i] = i.toByte()
        }
        fakeDevice.sendInputReport(report128)
        received = listener.waitForReport(2, TimeUnit.SECONDS)
        verifyReport(report128, received)

        // 3. Beyond threshold (129 bytes total)
        val report129 = ByteArray(129)
        report129[0] = 3
        for (i in 1 until 129) {
            report129[i] = i.toByte()
        }
        fakeDevice.sendInputReport(report129)
        received = listener.waitForReport(2, TimeUnit.SECONDS)
        verifyReport(report129, received)

        // 4. Maximum packet size (258 bytes total)
        val report258 = ByteArray(258)
        report258[0] = 4
        for (i in 1 until 258) {
            report258[i] = i.toByte()
        }
        fakeDevice.sendInputReport(report258)
        received = listener.waitForReport(2, TimeUnit.SECONDS)
        verifyReport(report258, received)
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#close"])
    @Test
    fun testListenerRemovedOnClose() {
        val report62 = createReport1()
        fakeDevice.sendInputReport(report62)
        assertNotNull(listener.waitForReport(2, TimeUnit.SECONDS))

        device.close()
        assertTrue(listener.disconnectLatch.await(5, TimeUnit.SECONDS))

        listener.clear()
        fakeDevice.sendInputReport(report62)
        assertNull(
            "Should not receive report after close",
            listener.waitForReport(2, TimeUnit.SECONDS)
        )
    }

    @ApiTest(apis = ["android.hardware.hid.HidEventListener#onDisconnected"])
    @Test
    fun testListenerOnDisconnected() {
        val report62 = createReport1()
        fakeDevice.sendInputReport(report62)
        assertNotNull(listener.waitForReport(2, TimeUnit.SECONDS))

        device.close()

        assertTrue(
            "onDisconnected must be invoked when close is called",
            listener.disconnectLatch.await(5, TimeUnit.SECONDS)
        )
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#unregisterEventListener"])
    @Test
    fun testManualListenerRemoval() {
        val report62 = createReport1()
        fakeDevice.sendInputReport(report62)
        assertNotNull(listener.waitForReport(2, TimeUnit.SECONDS))

        device.unregisterEventListener(listener)

        listener.clear()
        fakeDevice.sendInputReport(report62)
        assertNull(
            "Should not receive report after unregister",
            listener.waitForReport(2, TimeUnit.SECONDS)
        )

        // Re-register should work
        val listener2 = TestEventListener()
        device.registerEventListener(executor, listener2)
        waitForFocusPropagation(listener2)
        fakeDevice.sendInputReport(report62)
        assertNotNull(
            "Device should still be functional",
            listener2.waitForReport(2, TimeUnit.SECONDS)
        )
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#registerEventListener"])
    @Test
    fun testMultipleListeners() {
        val listener2 = TestEventListener()
        device.registerEventListener(executor, listener2)

        val report62 = createReport1()
        fakeDevice.sendInputReport(report62)

        val received1 = listener.waitForReport(2, TimeUnit.SECONDS)
        val received2 = listener2.waitForReport(2, TimeUnit.SECONDS)

        verifyReport(report62, received1)
        verifyReport(report62, received2)
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#registerEventListener"])
    @Test
    fun testRegisterSameListenerTwice() {
        device.registerEventListener(executor, listener) // Should be no-op

        val report62 = createReport1()
        fakeDevice.sendInputReport(report62)

        assertNotNull(listener.waitForReport(2, TimeUnit.SECONDS))
        assertNull(
            "Should not receive second callback",
            listener.waitForReport(500, TimeUnit.MILLISECONDS)
        )
    }

    @ApiTest(apis = ["android.hardware.hid.HidDevice#registerEventListener"])
    @Test
    fun testRegisterDeviceNotOpen() {
        device.close()
        assertFalse(device.isOpen)

        assertThrows(IllegalStateException::class.java) {
            device.registerEventListener(executor, TestEventListener())
        }
    }

    private class TestEventListener : HidEventListener {
        private val reports = LinkedBlockingQueue<Report>()
        var disconnectLatch = CountDownLatch(1)
        val errors = LinkedBlockingQueue<Exception>()

        override fun onInputReport(report: Report) {
            reports.add(report)
        }

        override fun onDisconnected() {
            disconnectLatch.countDown()
        }

        override fun onError(cause: Exception) {
            errors.add(cause)
        }

        fun waitForReport(timeout: Long, unit: TimeUnit): Report? {
            return reports.poll(timeout, unit)
        }

        fun clear() {
            reports.clear()
            disconnectLatch = CountDownLatch(1)
            errors.clear()
        }
    }
}
