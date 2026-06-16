/*
 * Copyright (C) 2025 The Android Open Source Project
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

package android.display.cts;

import static android.hardware.devicestate.DeviceState.PROPERTY_FEATURE_DUAL_DISPLAY_INTERNAL_DEFAULT;
import static android.hardware.devicestate.DeviceState.PROPERTY_FEATURE_REAR_DISPLAY_OUTER_DEFAULT;

import static com.android.server.display.feature.flags.Flags.FLAG_ENABLE_DISPLAY_CONTENT_MODE_MANAGEMENT;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.hardware.devicestate.DeviceState;
import android.hardware.devicestate.DeviceStateManager;
import android.hardware.display.DisplayTopology;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.compatibility.common.util.PollingCheck;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import platform.test.desktop.DesktopModeTestUtil;
import platform.test.desktop.DisplayDevice;
import platform.test.desktop.DisplayPeripheral;
import platform.test.desktop.DisplaySize;
import platform.test.desktop.PeripheralDevice;
import platform.test.desktop.PeripheralDeviceTestRule;
import platform.test.desktop.PeripheralType;
import platform.test.desktop.PeripheralsResponse;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/** Tests that applications can receive topology updates correctly. */
public class TopologyUpdateDeliveryTest extends EventDeliveryTestBase {
    private static final String TAG = TopologyUpdateDeliveryTest.class.getSimpleName();

    @Rule
    public final PeripheralDeviceTestRule mPeripheralDeviceRule = new PeripheralDeviceTestRule();

    private static final String TEST_PACKAGE = "com.android.servicestests.apps.topologytestapp";
    private static final String TEST_ACTIVITY = TEST_PACKAGE + ".TopologyUpdateActivity";

    // Topology updates we expect to receive before timeout
    private final LinkedBlockingQueue<DisplayTopology> mExpectations = new LinkedBlockingQueue<>();

    @Nullable private DeviceState mDeviceState = null;

    /**
     * Add the received topology update from the test activity to the queue
     *
     * @param topology The corresponding topology update
     */
    private void addTopologyUpdate(DisplayTopology topology) {
        Log.d(TAG, "Received " + topology);
        mExpectations.offer(topology);
    }

    /** Assert that there isn't any unexpected display event from the test activity */
    private void assertNoTopologyUpdates() {
        try {
            assertNull(mExpectations.poll(EVENT_TIMEOUT_MSEC, TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Wait for the expected topology update from the test activity
     *
     * @param predicate The predicate that the new topology needs to satisfy
     */
    private void waitTopologyUpdate(Predicate<DisplayTopology> predicate) {
        while (true) {
            try {
                DisplayTopology update =
                        mExpectations.poll(TEST_FAILURE_TIMEOUT_MSEC, TimeUnit.MILLISECONDS);
                assertNotNull(update);
                if (predicate.test(update)) {
                    Log.d(TAG, "Found topology that satisfies the predicate: " + update);
                    return;
                } else {
                    Log.d(
                            TAG,
                            "Found topology that does not satisfy the predicate, waiting for"
                                    + " another one: "
                                    + update);
                }
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }
    }

    private class TestHandler extends Handler {
        TestHandler(Looper looper) {
            super(looper);
        }

        @Override
        public void handleMessage(@NonNull Message msg) {
            switch (msg.what) {
                case MESSAGE_LAUNCHED:
                    mPid = msg.arg1;
                    mUid = msg.arg2;
                    Log.d(TAG, "Launched " + mPid + " " + mUid);
                    mLatchActivityLaunch.countDown();
                    break;
                case MESSAGE_CALLBACK:
                    DisplayTopology topology = (DisplayTopology) msg.obj;
                    Log.d(TAG, "Callback " + topology);
                    addTopologyUpdate(topology);
                    break;
                default:
                    fail("Unexpected value: " + msg.what);
                    break;
            }
        }
    }

    @Before
    public void setUp() {
        super.setUp();
        mContext.getSystemService(DeviceStateManager.class)
                .registerCallback(Runnable::run, state -> mDeviceState = state);
    }

    @After
    public void tearDown() throws Exception {
        super.tearDown();
    }

    @Override
    protected String getTag() {
        return TAG;
    }

    @Override
    protected Handler getHandler(Looper looper) {
        return new TestHandler(looper);
    }

    @Override
    protected String getTestPackage() {
        return TEST_PACKAGE;
    }

    @Override
    protected String getTestActivity() {
        return TEST_ACTIVITY;
    }

    private void testTopologyUpdateInternal(boolean cached) {
        Log.d(TAG, "Start test testTopologyUpdate " + cached);
        assumeDeviceStateSupportsSecondaryDisplays();
        assumeDesktopModeSupported();

        // Launch activity and start listening to topology updates
        int pid = launchTestActivity(intent -> {});

        // The test activity in cached or frozen mode won't receive the pending topology updates.
        if (cached) {
            makeTestActivityCached();
        }

        // Create a new display that will be added to the topology
        PeripheralsResponse response =
                mPeripheralDeviceRule.requestPeripherals(
                        new DisplayPeripheral(
                                PeripheralType.PHYSICAL_OR_SIMULATED, DisplaySize.SIZE_1080P));
        int connectedDevices = 0;
        for (PeripheralDevice device : response.getDevices()) {
            if (device.getConnected()) {
                connectedDevices++;
            }
            if (device instanceof DisplayDevice d) {
                assertTrue(d.getDisplayId() > 0);
            } else {
                fail("Unexpected peripheral device: " + device);
            }
        }
        assertEquals(1, connectedDevices);

        // Topology should contain the newly created display
        Predicate<DisplayTopology> predicate =
                topology ->
                        topology.getAbsoluteBounds()
                                .contains(
                                        ((DisplayDevice) response.getDevices().getFirst())
                                                .getDisplayId());

        if (cached) {
            assertNoTopologyUpdates();
        } else {
            waitTopologyUpdate(predicate);
        }

        if (cached) {
            // Always ensure the test activity is not cached.
            bringTestActivityTop();

            // The test activity becomes non-cached and should receive the pending topology
            // updates
            waitTopologyUpdate(predicate);
        }
    }

    private void assumeDesktopModeSupported() {
        boolean isDesktopModeSupported =
                new DesktopModeTestUtil(mContext.getResources()).canEnterDesktopMode();
        assumeTrue("Device does not support desktop mode", isDesktopModeSupported);
    }

    /**
     * Certain device states that use both internal displays on a foldable may not support the usage
     * of secondary displays. Creating a secondary display will cause the device to cancel the state
     * request that was made, changing the device state. This causes the cts infra to throw errors
     * due to the device state changing during a test. TODO(b/449222961): Update with specific
     * property that describes this limitation.
     */
    private void assumeDeviceStateSupportsSecondaryDisplays() {
        PollingCheck.waitFor(2000, () -> mDeviceState != null);
        boolean stateSupportsSecondaryDisplays =
                !(mDeviceState.hasProperty(PROPERTY_FEATURE_DUAL_DISPLAY_INTERNAL_DEFAULT)
                        || mDeviceState.hasProperty(PROPERTY_FEATURE_REAR_DISPLAY_OUTER_DEFAULT));
        assumeTrue(stateSupportsSecondaryDisplays);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_DISPLAY_CONTENT_MODE_MANAGEMENT)
    public void testTopologyUpdate() {
        testTopologyUpdateInternal(false);
    }

    /**
     * The app is moved to cached and the test verifies that no updates are delivered to the cached
     * app.
     */
    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_DISPLAY_CONTENT_MODE_MANAGEMENT)
    public void testTopologyUpdateCached() {
        testTopologyUpdateInternal(true);
    }
}
