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
package com.android.cts.multiuser.singletonapp;

import static com.google.common.truth.Truth.assertThat;

import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.IBinder;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class ContextAPISingletonProcessTests {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TAG = "ContextAPISingletonProcessTests";
    private static final int TIMEOUT_SECONDS = 5;

    private IContextApiTestService mDefaultService;
    private IContextApiTestService mSingletonService;
    private ServiceConnection mDefaultConn;
    private ServiceConnection mSingletonConn;
    private int mUserIdToTest;
    private Instrumentation mInstrumentation;

    @Before
    public void setUp() throws Exception {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        Context context = mInstrumentation.getContext();
        Bundle args = InstrumentationRegistry.getArguments();
        String userIdStr = args.getString("test_user_id");

        if (userIdStr != null) {
            try {
                mUserIdToTest = Integer.parseInt(userIdStr);
            } catch (NumberFormatException e) {
                Log.e(TAG, "Invalid test_user_id argument: " + userIdStr, e);
                throw e;
            }
        } else {
            Log.w(TAG, "test_user_id argument not provided, defaulting to 0");
        }
        Log.i(TAG, "Will test APIs for user ID: " + mUserIdToTest);

        CountDownLatch defaultLatch = new CountDownLatch(1);
        mDefaultConn =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        mDefaultService = IContextApiTestService.Stub.asInterface(service);
                        defaultLatch.countDown();
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {
                        mDefaultService = null;
                    }
                };
        context.bindService(
                new Intent(context, ContextApiTestService.class),
                mDefaultConn,
                Context.BIND_AUTO_CREATE);
        assertThat(defaultLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

        CountDownLatch singletonLatch = new CountDownLatch(1);
        mSingletonConn =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        mSingletonService = IContextApiTestService.Stub.asInterface(service);
                        singletonLatch.countDown();
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {
                        mSingletonService = null;
                    }
                };
        context.bindService(
                new Intent(context, ContextApiTestSingletonService.class),
                mSingletonConn,
                Context.BIND_AUTO_CREATE);
        assertThat(singletonLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        assertRunningProcesses();
    }

    @After
    public void tearDown() {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        if (mDefaultConn != null) context.unbindService(mDefaultConn);
        if (mSingletonConn != null) context.unbindService(mSingletonConn);
    }


    // Use Case: Direct permission check by directly passing process PID and UID.
    // Verifies that direct calls to `checkSelfPermission` correctly validate against the specific
    // target process, confirming that singleton process has been granted the permission while
    // default process was denied.
    @Test
    @RequiresFlagsEnabled(android.multiuser.Flags.FLAG_SINGLETON_PROCESS_PERMISSION_FEATURE)
    public void testSelfPermission() throws Exception {
        mInstrumentation
                .getUiAutomation()
                .adoptShellPermissionIdentity("android.permission.INTERACT_ACROSS_USERS_SINGLETON");
        try {
            assertThat(mSingletonService.checkSelfPermission())
                    .isEqualTo(PackageManager.PERMISSION_GRANTED);
            assertThat(mDefaultService.checkSelfPermission())
                    .isEqualTo(PackageManager.PERMISSION_DENIED);
        } finally {
            mInstrumentation.getUiAutomation().dropShellPermissionIdentity();
        }
    }


    // This confirms that we have two independent processes for the same application/package.
    // This is the foundation for testing permission isolation: ensuring that process separation
    // is maintained even when sharing a UID.
    public void assertRunningProcesses() throws Exception {
        Log.i( TAG, "Assert that the singleton and the default processes are separate,"
                + "but running within the same uid"
                + "\nsingleton: " + mSingletonService.getDebugInfo()
                + "\ndefault: " + mDefaultService.getDebugInfo());
        assertDefaultUidAndSingletonUidAreEquals();
        assertDefaultUidAndSingletonPidAreDifferent();
        assertThat(mSingletonService.getProcessName())
                .isEqualTo("com.android.cts.multiuser.singletonapp:singleton");
        assertThat(mDefaultService.getProcessName())
                .isEqualTo("com.android.cts.multiuser.singletonapp");
    }

    // Precondition Helper: Verifies UID equality.
    // This is critical to confirm we are testing processes within the same application/sandbox.
    // If UIDs were different, isolation would be trivial; testing same UID confirms process-level
    // isolation.
    private void assertDefaultUidAndSingletonUidAreEquals() throws Exception {
        assertThat(mDefaultService.getUid()).isEqualTo(mSingletonService.getUid());
    }

    // Precondition Helper: Verifies PID difference.
    // Confirms actual process separation. This is required to test per-process caching,
    // ensuring one process doesn't restore or bleed permissions from another process's cache.
    private void assertDefaultUidAndSingletonPidAreDifferent() throws Exception {
        assertThat(mDefaultService.getPid()).isNotEqualTo(mSingletonService.getPid());
    }
}
