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
import android.hardware.hid.HidDeviceListener
import android.hardware.hid.HidManager
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiTest
import com.android.cts.input.InputJsonParser
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(com.android.hardware.input.Flags.FLAG_HID_API)
class HidDeviceListenerTest {
    @get:Rule val createCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()!!

    private val mInstrumentation = InstrumentationRegistry.getInstrumentation()
    private val mContext: Context = ApplicationProvider.getApplicationContext()
    private var mHidManager: HidManager? = null
    private val executor = Executors.newSingleThreadExecutor()
    private var mFakeButtonpad: FakeButtonpad? = null

    @Before
    fun setUp() {
        mHidManager = mContext.getSystemService(HidManager::class.java)
    }

    private fun waitForLingeringVirtualDevicesToDisconnect() {
        val parser = InputJsonParser(mContext)

        // TODO(b/514276881): load expected vid/pid during setUp()
        val json = JSONObject(parser.readRegisterCommand(FakeButtonpad.RESOURCE_ID))
        val expectedVid = json.getInt("vid")
        val expectedPid = json.getInt("pid")
        val retries = 50
        for (i in 0 until retries) {
            if (!mHidManager!!.getDevices().any { it.vendorId == expectedVid &&
                                                  it.productId == expectedPid }) {
                return
            }
            Thread.sleep(100)
        }
        fail("Virtual device did not disconnect within the expected time")
    }

    @After
    fun tearDown() {
        mFakeButtonpad?.close()
        mFakeButtonpad = null
        waitForLingeringVirtualDevicesToDisconnect()
    }

    @ApiTest(apis = ["android.hardware.hid.HidManager#unregisterListener"])
    @Test
    fun test_unregisterListener_stopsCallbacks() {
        val latch = CountDownLatch(1)
        val parser = InputJsonParser(mContext)
        val json = JSONObject(parser.readRegisterCommand(FakeButtonpad.RESOURCE_ID))
        val expectedVid = json.getInt("vid")
        val expectedPid = json.getInt("pid")

        val listener = object : HidDeviceListener {
            override fun onHidDeviceAdded(device: HidDevice) {
                if (device.vendorId == expectedVid && device.productId == expectedPid) {
                    latch.countDown()
                }
            }
            override fun onHidDeviceRemoved(device: HidDevice) {}
        }

        mHidManager!!.registerListener(listener, executor)
        mHidManager!!.unregisterListener(listener)

        mFakeButtonpad = FakeButtonpad(mInstrumentation, null)

        // Verify no callback is received.
        val received = latch.await(2, TimeUnit.SECONDS)
        assertWithMessage("Listener received callback after being unregistered")
                .that(received)
                .isFalse()
    }

    @ApiTest(apis = ["android.hardware.hid.HidManager#registerListener"])
    @Test
    fun test_multipleListeners_receiveEvents() {
        val latch1 = CountDownLatch(1)
        val latch2 = CountDownLatch(1)

        // Get expected IDs from JSON to filter events correctly.
        val parser = InputJsonParser(mContext)
        val json = JSONObject(parser.readRegisterCommand(FakeButtonpad.RESOURCE_ID))
        val expectedVid = json.getInt("vid")
        val expectedPid = json.getInt("pid")

        val listener1 = object : HidDeviceListener {
            override fun onHidDeviceAdded(device: HidDevice) {
                if (device.vendorId == expectedVid && device.productId == expectedPid) {
                    latch1.countDown()
                }
            }
            override fun onHidDeviceRemoved(device: HidDevice) {}
        }
        val listener2 = object : HidDeviceListener {
            override fun onHidDeviceAdded(device: HidDevice) {
                if (device.vendorId == expectedVid && device.productId == expectedPid) {
                    latch2.countDown()
                }
            }
            override fun onHidDeviceRemoved(device: HidDevice) {}
        }

        mHidManager!!.registerListener(listener1, executor)
        mHidManager!!.registerListener(listener2, executor)

        try {
            mFakeButtonpad = FakeButtonpad(mInstrumentation, null)

            assertTrue("Listener 1 did not receive event", latch1.await(5, TimeUnit.SECONDS))
            assertTrue("Listener 2 did not receive event", latch2.await(5, TimeUnit.SECONDS))
        } finally {
            mHidManager!!.unregisterListener(listener1)
            mHidManager!!.unregisterListener(listener2)
        }
    }

    @ApiTest(apis = ["android.hardware.hid.HidManager#registerListener"])
    @Test
    fun test_registerDuplicateListener_isDeduplicated() {
        val callbackCount = AtomicInteger(0)
        val latch = CountDownLatch(1)

        val parser = InputJsonParser(mContext)
        val json = JSONObject(parser.readRegisterCommand(FakeButtonpad.RESOURCE_ID))
        val expectedVid = json.getInt("vid")
        val expectedPid = json.getInt("pid")

        val listener = object : HidDeviceListener {
            override fun onHidDeviceAdded(device: HidDevice) {
                if (device.vendorId == expectedVid && device.productId == expectedPid) {
                    callbackCount.incrementAndGet()
                    latch.countDown()
                }
            }
            override fun onHidDeviceRemoved(device: HidDevice) {}
        }

        mHidManager!!.registerListener(listener, executor)
        mHidManager!!.registerListener(listener, executor)

        try {
            mFakeButtonpad = FakeButtonpad(mInstrumentation, null)
            assertTrue("Listener did not receive event", latch.await(5, TimeUnit.SECONDS))
            // Wait to ensure no second callback arrives.
            Thread.sleep(500)
            assertWithMessage("Duplicate registration should only result in one callback")
                .that(callbackCount.get()).isEqualTo(1)
        } finally {
            mHidManager!!.unregisterListener(listener)
        }
    }

    @ApiTest(apis = ["android.hardware.hid.HidManager#registerListener"])
    @Test
    fun test_listener_receivesExistingDevicesOnRegistration() {
        // Setup device before listener.
        mFakeButtonpad = FakeButtonpad(mInstrumentation, null)
        val expectedVid = mFakeButtonpad!!.vendorId
        val expectedPid = mFakeButtonpad!!.productId
        val latch = CountDownLatch(1)

        val listener = object : HidDeviceListener {
            override fun onHidDeviceAdded(device: HidDevice) {
                if (device.vendorId == expectedVid && device.productId == expectedPid) {
                    latch.countDown()
                }
            }
            override fun onHidDeviceRemoved(device: HidDevice) {}
        }

        // Registering should trigger callback for existing device.
        mHidManager!!.registerListener(listener, executor)
        try {
            assertWithMessage("Existing device not reported on registration")
                .that(latch.await(5, TimeUnit.SECONDS)).isTrue()
        } finally {
            mHidManager!!.unregisterListener(listener)
        }
    }

    @ApiTest(apis = ["android.hardware.hid.HidDeviceListener#onHidDeviceAdded"])
    @Test
    fun test_listener_onHidDeviceAdded_NewDevice() {
        val latch = CountDownLatch(1)
        val addedDeviceRef = AtomicReference<HidDevice?>()

        // Get expected IDs from JSON before creating the device.
        val parser = InputJsonParser(mContext)
        val json = JSONObject(parser.readRegisterCommand(FakeButtonpad.RESOURCE_ID))
        val expectedVid = json.getInt("vid")
        val expectedPid = json.getInt("pid")

        val listener = object : HidDeviceListener {
            override fun onHidDeviceAdded(device: HidDevice) {
                if (device.vendorId == expectedVid && device.productId == expectedPid) {
                    addedDeviceRef.set(device)
                    latch.countDown()
                }
            }
            override fun onHidDeviceRemoved(device: HidDevice) {}
        }

        mHidManager!!.registerListener(listener, executor)
        try {
            mFakeButtonpad = FakeButtonpad(mInstrumentation, null)

            assertWithMessage("onHidDeviceAdded not called for new device")
                .that(latch.await(5, TimeUnit.SECONDS)).isTrue()

            val addedDevice = addedDeviceRef.get()
            assertNotNull("Device in onHidDeviceAdded should not be null", addedDevice)
            assertThat(addedDevice!!.vendorId).isEqualTo(expectedVid)
            assertThat(addedDevice.productId).isEqualTo(expectedPid)
        } finally {
            mHidManager!!.unregisterListener(listener)
        }
    }

    @ApiTest(apis = ["android.hardware.hid.HidDeviceListener#onHidDeviceRemoved"])
    @Test
    fun test_listener_onHidDeviceRemoved() {
        val addedLatch = CountDownLatch(1)
        val removedLatch = CountDownLatch(1)
        val deviceRef = AtomicReference<HidDevice?>()

        // Creating the virtual device before the listener registration.
        mFakeButtonpad = FakeButtonpad(mInstrumentation, null)
        val expectedVid = mFakeButtonpad!!.vendorId
        val expectedPid = mFakeButtonpad!!.productId

        val listener = object : HidDeviceListener {
            override fun onHidDeviceAdded(device: HidDevice) {
                if (device.vendorId == expectedVid && device.productId == expectedPid) {
                    deviceRef.set(device)
                    addedLatch.countDown()
                }
            }

            override fun onHidDeviceRemoved(device: HidDevice) {
                val addedDevice = deviceRef.get()
                if (addedDevice != null &&
                    device.vendorId == addedDevice.vendorId &&
                    device.productId == addedDevice.productId) {
                    // TODO(b/513171067): Assert same instance once HidManager demultiplexing is
                    // implemented. We should have assertThat(device).isSameInstanceAs(addedDevice)
                    // This currently fails because onHidDeviceRemoved might create a new HidDevice
                    // instance if other listeners are present due to cache removal issues.
                    removedLatch.countDown()
                }
            }
        }

        mHidManager!!.registerListener(listener, executor)
        try {
            assertTrue(
                "Existing device not replayed on registration",
                addedLatch.await(5, TimeUnit.SECONDS)
            )

            // Close the FakeButtonpad to trigger onHidDeviceRemoved.
            mFakeButtonpad!!.close()
            mFakeButtonpad = null

            assertWithMessage("onHidDeviceRemoved not called after closing device")
                .that(removedLatch.await(5, TimeUnit.SECONDS)).isTrue()
        } finally {
            mHidManager!!.unregisterListener(listener)
        }
    }
}
