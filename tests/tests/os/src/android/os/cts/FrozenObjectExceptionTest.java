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

package android.os.cts;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.ConditionVariable;
import android.os.Flags;
import android.os.FrozenObjectException;
import android.os.IBinder;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.UiDevice;

import com.android.compatibility.common.util.PollingCheck;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;

@RunWith(AndroidJUnit4.class)
public class FrozenObjectExceptionTest {
    private static final String TAG = FrozenObjectExceptionTest.class.getSimpleName();
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration FREEZE_TIMEOUT = Duration.ofSeconds(10);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private IEmptyService mService;
    private ServiceConnection mConnection;
    private ConditionVariable mConnected;

    @Before
    public void setUp() throws Exception {

        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mConnected = new ConditionVariable();
        mConnection =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        mService = IEmptyService.Stub.asInterface(service);
                        mConnected.open();
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {
                        mService = null;
                    }
                };

        Intent intent = new Intent(IEmptyService.class.getName());
        intent.setComponent(new ComponentName(mContext, FrozenExceptionService.class));
        // Use BIND_ALLOW_FREEZE to allow the remote process to be frozen
        mContext.bindService(
                intent,
                mConnection,
                Context.BindServiceFlags.of(Context.BIND_AUTO_CREATE | Context.BIND_ALLOW_FREEZE));

        if (!mConnected.block(CONNECT_TIMEOUT.toMillis())) {
            fail("Couldn't connect to EmptyService");
        }
    }

    @After
    public void tearDown() throws Exception {
        try {
            unfreezeProcess();
        } catch (Exception e) {
            Log.e(TAG, "Failed to unfreeze process in tearDown", e);
        }
        if (mConnection != null) {
            mContext.unbindService(mConnection);
        }
    }

    private String executeShellCommand(String cmd) throws Exception {
        return UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                .executeShellCommand(cmd);
    }

    private void freezeProcess() throws Exception {
        executeShellCommand("am freeze android.os.cts:frozen_exception");
    }

    private void unfreezeProcess() throws Exception {
        executeShellCommand("am unfreeze android.os.cts:frozen_exception");
    }

    private boolean isProcessFrozen() {
        try {
            final String rsp = executeShellCommand("am isfrozen android.os.cts:frozen_exception");
            return rsp.contains("true");
        } catch (Exception e) {
            Log.e(TAG, "isFrozen check failed: " + e);
            return false;
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_FROZEN_OBJECT_EXCEPTION)
    public void testFrozenObjectException() throws Exception {
        freezeProcess();

        // Poll until the process is frozen, up to 10 seconds.
        PollingCheck.waitFor(
                FREEZE_TIMEOUT.toMillis(),
                this::isProcessFrozen,
                "Timed out waiting for process to be frozen");

        assertThrows(
                FrozenObjectException.class,
                () -> {
                    mService.getToken();
                });
    }
}
