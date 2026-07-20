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

package android.app.cts.service;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import android.app.ActivityManager;
import android.app.stubs.StubRemoteService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class RemoteServiceTest {
    private static final String TAG = "RemoteServiceTest";
    private static final String REMOTE_PROCESS_NAME = "android.app.stubs:remote";

    private static final int HW_TIMEOUT_MULTIPLIER =
            SystemProperties.getInt("ro.hw_timeout_multiplier", 1);
    private static final long WAIT_TIME_FOR_PROCESS_START = 2000L * HW_TIMEOUT_MULTIPLIER;
    // 35s is longer than ActiveServices.SERVICE_TIMEOUT (default 20s) to allow ANR to trigger.
    private static final long WAIT_TIME_FOR_ANR = 35000L * HW_TIMEOUT_MULTIPLIER;

    private Context mContext;
    private ActivityManager mAm;
    private ServiceConnection mConn;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mAm = mContext.getSystemService(ActivityManager.class);
        mConn =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {}

                    @Override
                    public void onServiceDisconnected(ComponentName name) {}
                };
        // Kill remote process if running to start clean
        killRemoteProcess();
    }

    @After
    public void tearDown() {
        if (mConn != null) {
            try {
                mContext.unbindService(mConn);
            } catch (Exception e) {
                // ignore
            }
        }
        // Kill remote process if running
        killRemoteProcess();
    }

    @Test
    public void testRemoteServiceAnr_killsProcess() throws Exception {
        // Verify process is not running
        int initialPid = getProcessPid(REMOTE_PROCESS_NAME);
        assertThat(initialPid).isEqualTo(-1);

        // Bind to service with block_on_bind extra
        Intent intent = new Intent(mContext, StubRemoteService.class);
        intent.putExtra(StubRemoteService.EXTRA_BLOCK_ON_BIND, true);

        // We need BIND_AUTO_CREATE to start the process
        boolean bound = mContext.bindService(intent, mConn, Context.BIND_AUTO_CREATE);
        assertThat(bound).isTrue();

        // Wait for process to start and block in onBind
        SystemClock.sleep(WAIT_TIME_FOR_PROCESS_START);

        initialPid = getProcessPid(REMOTE_PROCESS_NAME);
        assertWithMessage("Remote service process should have started")
                .that(initialPid)
                .isNotEqualTo(-1);

        Log.d(TAG, "Remote service started with PID: " + initialPid + ", waiting for ANR");

        // Wait for ANR to happen and kill the process
        SystemClock.sleep(WAIT_TIME_FOR_ANR);

        // Verify process is dead
        int currentPid = getProcessPid(REMOTE_PROCESS_NAME);

        // If fixed (or default behavior works): process should be killed,
        // so currentPid should be -1.
        // (or a different PID if it restarted, but wait, BIND_AUTO_CREATE will restart it!)
        // So we assert it is different from initialPid.
        assertWithMessage("Remote service process should have been killed by ANR")
                .that(currentPid)
                .isNotEqualTo(initialPid);
    }

    private int getProcessPid(String processName) {
        List<ActivityManager.RunningAppProcessInfo> runningProcesses = mAm.getRunningAppProcesses();
        if (runningProcesses != null) {
            for (ActivityManager.RunningAppProcessInfo info : runningProcesses) {
                if (processName.equals(info.processName)) {
                    return info.pid;
                }
            }
        }
        return -1;
    }

    private void killRemoteProcess() {
        int remotePid = getProcessPid(REMOTE_PROCESS_NAME);
        if (remotePid != -1) {
            Log.d(TAG, "Killing remote process with PID: " + remotePid);
            SystemUtil.runShellCommand("kill -9 " + remotePid);
            SystemClock.sleep(1000L * HW_TIMEOUT_MULTIPLIER);
        }
    }
}
