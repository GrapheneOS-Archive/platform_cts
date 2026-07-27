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
package com.android.cts.pcc.service.restrictedpcc;

import static android.app.privatecompute.flags.Flags.FLAG_ENABLE_PCC_ASSISTANT_EGRESS;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.Process;
import android.os.UserHandle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.PollingCheck;
import com.android.cts.pcc.service.common.AssistantRoleSetter;
import com.android.cts.pcc.service.common.ITestBinder;
import com.android.cts.pcc.service.common.TestBroadcastReceiver;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled(FLAG_ENABLE_PCC_ASSISTANT_EGRESS)
public class RestrictedPccTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    public static final ComponentName REGULAR_PCC_SERVICE_COMPONENT =
            new ComponentName(
                    "com.android.cts.pcc.service.pccclient",
                    "com.android.cts.pcc.service.common.TestPccRegularService");

    public static final ComponentName SAME_PACKAGE_RESTRICTED_PCC_SERVICE_COMPONENT =
            new ComponentName(
                    "com.android.cts.pcc.service.restrictedpcc",
                    "com.android.cts.pcc.service.common.TestPccRegularService");

    private Context mContext;
    private final BlockingQueue<IBinder> mBinderQueue = new LinkedBlockingQueue<>();
    private ServiceConnection mConnection;

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        int userId = UserHandle.getUserId(Process.myUid());
        PollingCheck.check(
                "Failed to wait for assistant role",
                5000,
                () ->
                        mContext.getPackageName()
                                .equals(
                                        AssistantRoleSetter.getRoleHolder(
                                                RoleManager.ROLE_ASSISTANT, userId)));
        mConnection =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        mBinderQueue.offer(service);
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {}
                };
    }

    @Test
    public void bind_regularPccService_disallowed() {
        Intent intent = new Intent();
        intent.setComponent(REGULAR_PCC_SERVICE_COMPONENT);
        assertThrows(
                SecurityException.class,
                () -> {
                    mContext.bindService(intent, mConnection, Context.BIND_AUTO_CREATE);
                });
    }

    @Test
    public void bind_samePackageService_allowed() throws Exception {
        Intent intent = new Intent();
        intent.setComponent(SAME_PACKAGE_RESTRICTED_PCC_SERVICE_COMPONENT);
        boolean bound = mContext.bindService(intent, mConnection, Context.BIND_AUTO_CREATE);
        assertTrue("Restricted PCC should be allowed to bind to service in same package", bound);
        IBinder binder = mBinderQueue.poll(5000, TimeUnit.MILLISECONDS);
        assertNotNull("Binder from same package service should not be null", binder);
    }

    @Test
    public void query_regularPccProvider_disallowed() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mContext.getContentResolver()
                            .query(
                                    Uri.parse(
                                            "content://com.android.cts.pcc.service"
                                                    + ".pccclient.provider.pcc"),
                                    null,
                                    null,
                                    null,
                                    null);
                });
    }

    @Test
    public void query_samePackageProvider_allowed() {
        try (android.database.Cursor cursor =
                mContext.getContentResolver()
                        .query(
                                Uri.parse(
                                        "content://com.android.cts.pcc.service"
                                                + ".restrictedpcc.provider.pcc"),
                                null,
                                null,
                                null,
                                null)) {
            assertNotNull("Restricted PCC to same package provider access should succeed", cursor);
        }
    }

    @Test
    public void sendBroadcast_samePackageReceiver_allowed() throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        ITestBinder testBinder =
                new ITestBinder.Stub() {
                    @Override
                    public void onCallback() {
                        latch.countDown();
                    }
                };

        Intent intent = new Intent();
        intent.setComponent(
                new ComponentName(
                        mContext.getPackageName(),
                        "com.android.cts.pcc.service.common.TestBroadcastReceiver"));
        Bundle extras = new Bundle();
        extras.putBinder(TestBroadcastReceiver.EXTRA_REPLY_BINDER, testBinder.asBinder());
        intent.putExtras(extras);

        mContext.sendBroadcast(intent);
        assertTrue(
                "Broadcast to same package receiver should succeed",
                latch.await(5000, TimeUnit.MILLISECONDS));
    }

    @Test
    public void sendBroadcast_regularPccReceiver_allowed() throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        ITestBinder testBinder =
                new ITestBinder.Stub() {
                    @Override
                    public void onCallback() {
                        latch.countDown();
                    }
                };

        Intent intent = new Intent();
        intent.setComponent(
                new ComponentName(
                        "com.android.cts.pcc.service.pccclient",
                        "com.android.cts.pcc.service.common.TestBroadcastReceiver"));
        Bundle extras = new Bundle();
        extras.putBinder(TestBroadcastReceiver.EXTRA_REPLY_BINDER, testBinder.asBinder());
        intent.putExtras(extras);

        mContext.sendBroadcast(intent);
        assertTrue(
                "Restricted PCC broadcast to regular PCC receiver should succeed",
                latch.await(5000, TimeUnit.MILLISECONDS));
    }

    @Test
    public void query_trustedProvider_allowed() {
        try (android.database.Cursor cursor =
                mContext.getContentResolver()
                        .query(
                                android.provider.Settings.Global.CONTENT_URI,
                                null,
                                null,
                                null,
                                null)) {
            assertNotNull("Restricted PCC to Trusted provider access should succeed", cursor);
        }
    }

    @Test
    public void acquireWakeLock_restrictedPcc_doesNotCrash() {
        PowerManager powerManager = mContext.getSystemService(PowerManager.class);
        assertNotNull(powerManager);

        PowerManager.WakeLock wakeLock =
                powerManager.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK, "RestrictedPccTestWakelock");

        try {
            wakeLock.acquire(1000); // 1-second timeout
            wakeLock.release();
        } catch (SecurityException e) {
            throw new AssertionError(
                    "Wakelock acquisition for restricted PCC UIDs should be silently ignored "
                            + "for app compatibility, but it threw SecurityException.",
                    e);
        }
    }

    @Test
    public void updateWakeLockCallback_restrictedPcc_doesNotCrash() {
        PowerManager powerManager = mContext.getSystemService(PowerManager.class);
        assertNotNull(powerManager);

        PowerManager.WakeLock wakeLock =
                powerManager.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK, "RestrictedPccTestWakelockCallback");

        try {
            wakeLock.acquire(1000); // 1-second timeout
            wakeLock.setStateListener(Runnable::run, (enabled) -> {});
            wakeLock.release();
        } catch (SecurityException | IllegalArgumentException e) {
            throw new AssertionError(
                    "Wakelock callback updates for restricted PCC UIDs should be silently ignored "
                            + "for app compatibility, but it threw "
                            + e.getClass().getSimpleName()
                            + ".",
                    e);
        }
    }

    @After
    public void tearDown() {
        if (mConnection != null) {
            try {
                mContext.unbindService(mConnection);
            } catch (IllegalArgumentException e) {
                // Ignore if not bound
            }
        }
    }
}
