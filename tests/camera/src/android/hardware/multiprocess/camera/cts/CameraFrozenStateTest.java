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

package android.hardware.multiprocess.camera.cts;

import static com.android.compatibility.common.util.ShellUtils.runShellCommand;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;

import androidx.test.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.ex.camera2.blocking.BlockingStateCallback;
import com.android.internal.camera.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.TimeoutException;

@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled(Flags.FLAG_CAMERA_FREEZE_AWARE)
public class CameraFrozenStateTest {
    private static final String TAG = "CameraFrozenStateTest";
    private static final String HELPER_PROCESS_NAME = "camera2FrozenStateProcess";
    private static final int WAIT_TIME_MS = 3000;
    private static final int TIMEOUT_MS = 15000;
    private static final int POLL_INTERVAL_MS = 100;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private ActivityManager mActivityManager;
    private ErrorLoggingService.ErrorServiceConnection mErrorServiceConnection;
    private CameraFrozenStateNativeTestService.CameraFrozenStateNativeServiceConnection
            mNativeServiceConnection;
    private int mHelperPid = -1;
    private CameraDevice mCameraDevice;
    private BlockingStateCallback mCameraListener;

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getTargetContext();
        mActivityManager = mContext.getSystemService(ActivityManager.class);
        mErrorServiceConnection = new ErrorLoggingService.ErrorServiceConnection(mContext);
        mErrorServiceConnection.start();
        mHelperPid = -1;
        mContext.startService(new Intent(mContext, CameraFrozenStateNativeTestService.class));
        mNativeServiceConnection =
                new CameraFrozenStateNativeTestService.CameraFrozenStateNativeServiceConnection(
                        mContext);
        mNativeServiceConnection.start();
    }

    @After
    public void tearDown() throws Exception {
        if (mHelperPid != -1) {
            android.os.Process.killProcess(mHelperPid);
        }
        if (mCameraDevice != null) {
            mCameraDevice.close();
        }
        if (mErrorServiceConnection != null) {
            mErrorServiceConnection.stop();
        }
        if (mNativeServiceConnection != null) {
            mNativeServiceConnection.stop();
        }
        mContext.stopService(new Intent(mContext, CameraFrozenStateNativeTestService.class));
        runShellCommand("am unfreeze " + mContext.getPackageName());
    }

    @Test
    public void testFrozenListenerExcludeAndUpdate() throws Exception {
        CameraManager manager = mContext.getSystemService(CameraManager.class);
        String[] cameraIds = manager.getCameraIdListNoLazy();
        if (cameraIds.length == 0) {
            Log.i(TAG, "Skipping test, no cameras present.");
            return;
        }
        String cameraId = cameraIds[0];

        Intent intent = new Intent(mContext, CameraFrozenStateTestService.class);
        mContext.startService(intent);
        String fullProcessName = mContext.getPackageName() + ":" + HELPER_PROCESS_NAME;
        mHelperPid = waitForProcessStart(fullProcessName);

        List<ErrorLoggingService.LogEvent> events =
                mErrorServiceConnection.getLog(TIMEOUT_MS, TestConstants.EVENT_CAMERA_AVAILABLE);
        assertNotNull("Helper did not receive initial available callback", events);

        runShellCommand("am freeze " + mContext.getPackageName() + ":" + HELPER_PROCESS_NAME);
        waitForProcessFrozenState(fullProcessName, true);
        openCamera(manager, cameraId);

        try {
            mErrorServiceConnection.getLog(WAIT_TIME_MS, TestConstants.EVENT_CAMERA_UNAVAILABLE);
            fail("Helper received callback while frozen!");
        } catch (TimeoutException e) {
            // Expected timeout, means no callback was received.
            Log.i(
                    TAG,
                    "Confirmed: Helper did not receive callback while frozen (timeout as"
                            + " expected).");
        }

        runShellCommand("am unfreeze " + mContext.getPackageName() + ":" + HELPER_PROCESS_NAME);
        waitForProcessFrozenState(fullProcessName, false);
        List<ErrorLoggingService.LogEvent> postUnfreezeEvents = null;

        try {
            // 1. Try to block and wait specifically for EVENT_CAMERA_UNAVAILABLE
            postUnfreezeEvents =
                    mErrorServiceConnection.getLog(
                            TIMEOUT_MS, TestConstants.EVENT_CAMERA_UNAVAILABLE);
        } catch (TimeoutException e) {
            Log.i(TAG, "get unavailable event timeout");
            // 2. On timeout, perform an immediate fallback check specifically for
            // EVENT_CAMERA_ERROR
            try {
                List<ErrorLoggingService.LogEvent> errorEvents =
                        mErrorServiceConnection.getLog(0, TestConstants.EVENT_CAMERA_ERROR);
                if (errorEvents != null && !errorEvents.isEmpty()) {
                    fail("Helper encountered error: " + errorEvents.get(0).getLogText());
                }
            } catch (TimeoutException ex) {
                // Ignore TimeoutException (expected if no error occurred)
            }
        }
        assertNotNull(
                "Helper did not receive unavailable callbacks after unfreezing",
                postUnfreezeEvents);
        closeCamera();
    }

    @Test
    public void testNativeFrozenStateExcludeAndUpdate() throws Exception {
        CameraManager manager = mContext.getSystemService(CameraManager.class);
        String[] cameraIds = manager.getCameraIdListNoLazy();
        if (cameraIds.length == 0) {
            Log.i(TAG, "Skipping test, no cameras present.");
            return;
        }
        String cameraId = cameraIds[0];

        String fullProcessName = mContext.getPackageName() + ":camera2FrozenStateNativeProcess";
        mHelperPid = waitForProcessStart(fullProcessName);

        CameraFrozenStateNativeTestService.Counts initialCounts =
                mNativeServiceConnection.getCounts(TIMEOUT_MS);
        assertNotNull("Failed to get initial counts from native service", initialCounts);
        // we should receive at least 1 available count after initialize.
        assertTrue(
                "Helper did not receive initial available callback",
                initialCounts.availableCount > 0);

        runShellCommand("am freeze " + fullProcessName);
        waitForProcessFrozenState(fullProcessName, true);

        // Open and close camera multiple times
        int cycleCount = 3;
        for (int i = 0; i < cycleCount; i++) {
            openCamera(manager, cameraId);
            closeCamera();
        }
        // Make an extra open to set the status different to initial.
        openCamera(manager, cameraId);

        runShellCommand("am unfreeze " + fullProcessName);
        waitForProcessFrozenState(fullProcessName, false);

        CameraFrozenStateNativeTestService.Counts postUnfreezeCounts =
                mNativeServiceConnection.getCounts(TIMEOUT_MS);
        assertNotNull("Failed to get post-unfreeze counts from native service", postUnfreezeCounts);

        int unavailableIncrement =
                postUnfreezeCounts.unavailableCount - initialCounts.unavailableCount;
        assertTrue(
                "Helper Received "
                        + unavailableIncrement
                        + " unavailable callbacks for "
                        + cycleCount
                        + " cycles",
                unavailableIncrement == 1);
        int availableIncrement = postUnfreezeCounts.availableCount - initialCounts.availableCount;
        assertTrue(
                "Helper Received "
                        + availableIncrement
                        + " available callbacks for "
                        + cycleCount
                        + " cycles",
                availableIncrement == 0);
    }

    private void openCamera(CameraManager manager, String cameraId) throws Exception {
        final CameraDevice.StateCallback callback =
                new CameraDevice.StateCallback() {
                    @Override
                    public void onOpened(CameraDevice camera) {
                        mCameraDevice = camera;
                    }

                    @Override
                    public void onDisconnected(CameraDevice camera) {
                        mCameraDevice = null;
                    }

                    @Override
                    public void onError(CameraDevice camera, int error) {
                        mCameraDevice = null;
                    }
                };

        mCameraListener = new BlockingStateCallback(callback);
        manager.openCamera(cameraId, mCameraListener, new Handler(Looper.getMainLooper()));
        mCameraListener.waitForState(BlockingStateCallback.STATE_OPENED, TIMEOUT_MS);
        assertNotNull("Failed to open camera", mCameraDevice);
    }

    private void closeCamera() {
        if (mCameraDevice != null) {
            mCameraDevice.close();
            mCameraDevice = null;
            if (mCameraListener != null) {
                mCameraListener.waitForState(BlockingStateCallback.STATE_CLOSED, TIMEOUT_MS);
                mCameraListener = null;
            }
        }
    }

    private int waitForProcessStart(String processName) throws Exception {
        long start = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - start < TIMEOUT_MS) {
            List<ActivityManager.RunningAppProcessInfo> list =
                    mActivityManager.getRunningAppProcesses();
            int pid = TestUtils.getPid(processName, list);
            if (pid != -1) {
                Log.i(TAG, "Process " + processName + " started with PID " + pid);
                return pid;
            }
            SystemClock.sleep(POLL_INTERVAL_MS);
        }
        fail("Timed out waiting for process " + processName + " to start");
        return -1;
    }

    private void waitForProcessFrozenState(String processName, boolean expectedFrozen)
            throws Exception {
        long start = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - start < TIMEOUT_MS) {
            String result = runShellCommand("am isfrozen " + processName);
            if (result != null && result.trim().equals(String.valueOf(expectedFrozen))) {
                Log.i(
                        TAG,
                        "Process "
                                + processName
                                + " frozen state transitioned to "
                                + expectedFrozen);
                return;
            }
            SystemClock.sleep(POLL_INTERVAL_MS);
        }
        fail(
                "Timed out waiting for process "
                        + processName
                        + " frozen state to be "
                        + expectedFrozen);
    }
}
