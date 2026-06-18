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
package com.android.cts.pcc.service.nonpccclient;

import static android.app.privatecompute.flags.Flags.FLAG_ENABLE_PCC_FRAMEWORK_SUPPORT_V2;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.cts.pcc.service.common.IBlobStoreTestController;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled(FLAG_ENABLE_PCC_FRAMEWORK_SUPPORT_V2)
public class BlobStoreCommunicationTest {
    private static final int TIMEOUT_MS = 5000;

    public static final ComponentName APP_A_PCC_SERVICE_COMPONENT =
            new ComponentName(
                    "com.android.cts.pcc.service.nonpccclient",
                    "com.android.cts.pcc.service.common.BlobStorePccService");

    public static final ComponentName APP_A_NON_PCC_SERVICE_COMPONENT =
            new ComponentName(
                    "com.android.cts.pcc.service.nonpccclient",
                    "com.android.cts.pcc.service.nonpccclient.BlobStoreNonPccControlService");

    public static final ComponentName APP_B_PCC_SERVICE_COMPONENT =
            new ComponentName(
                    "com.android.cts.pcc.service.pccclient",
                    "com.android.cts.pcc.service.common.BlobStorePccService");

    private Context mContext;
    private final BlockingQueue<IBinder> mAppAPccBinderQueue = new LinkedBlockingQueue<>();
    private final BlockingQueue<IBinder> mAppANonPccBinderQueue = new LinkedBlockingQueue<>();
    private final BlockingQueue<IBinder> mAppBPccBinderQueue = new LinkedBlockingQueue<>();

    private ServiceConnection mAppAPccConnection;
    private ServiceConnection mAppANonPccConnection;
    private ServiceConnection mAppBPccConnection;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        runShellCommand(
                "cmd pcc_sandbox enable-trust-instrumented-clients " + mContext.getPackageName());
        mAppAPccConnection = createConnection(mAppAPccBinderQueue);
        mAppANonPccConnection = createConnection(mAppANonPccBinderQueue);
        mAppBPccConnection = createConnection(mAppBPccBinderQueue);
    }

    private ServiceConnection createConnection(BlockingQueue<IBinder> queue) {
        return new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                queue.offer(service);
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {}
        };
    }

    @After
    public void tearDown() {
        unbindSilently(mAppAPccConnection);
        unbindSilently(mAppANonPccConnection);
        unbindSilently(mAppBPccConnection);
        runShellCommand(
                "cmd pcc_sandbox disable-trust-instrumented-clients " + mContext.getPackageName());
    }

    private void unbindSilently(ServiceConnection conn) {
        if (conn != null) {
            try {
                mContext.unbindService(conn);
            } catch (Exception e) {
                // ignore
            }
        }
    }

    @Test
    public void testNonPccAppCannotReadPccBlob() throws Exception {
        // 1. Bind to App A's PCC service (committer)
        Intent pccIntent = new Intent();
        pccIntent.setComponent(APP_A_PCC_SERVICE_COMPONENT);
        mContext.bindService(pccIntent, mAppAPccConnection, Context.BIND_AUTO_CREATE);

        IBinder pccBinder = mAppAPccBinderQueue.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        if (pccBinder == null) {
            fail("Failed to bind to App A's BlobStorePccService");
        }
        IBlobStoreTestController pccController =
                IBlobStoreTestController.Stub.asInterface(pccBinder);

        // 2. Bind to App A's Non-PCC service (untrusted reader)
        Intent nonPccIntent = new Intent();
        nonPccIntent.setComponent(APP_A_NON_PCC_SERVICE_COMPONENT);
        mContext.bindService(nonPccIntent, mAppANonPccConnection, Context.BIND_AUTO_CREATE);

        IBinder nonPccBinder = mAppANonPccBinderQueue.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        if (nonPccBinder == null) {
            fail("Failed to bind to App A's BlobStoreNonPccControlService");
        }
        IBlobStoreTestController nonPccController =
                IBlobStoreTestController.Stub.asInterface(nonPccBinder);

        // 3. Trigger PCC commit synchronously
        pccController.commitBlob("egress_blocked");

        // Disable trust temporarily to test egress blocking for instrumented UID
        runShellCommand(
                "cmd pcc_sandbox disable-trust-instrumented-clients " + mContext.getPackageName());

        // 4. Trigger Non-PCC read synchronously and assert it is BLOCKED
        boolean readSucceeded = nonPccController.tryReadBlob("egress_blocked");
        assertFalse("Non-PCC app should NOT be able to read the PCC-committed blob", readSucceeded);
    }

    @Test
    public void testCrossAppPccToPccAccessAllowed() throws Exception {
        // 1. Bind to App A's PCC service (committer)
        Intent appAPccIntent = new Intent();
        appAPccIntent.setComponent(APP_A_PCC_SERVICE_COMPONENT);
        mContext.bindService(appAPccIntent, mAppAPccConnection, Context.BIND_AUTO_CREATE);

        IBinder appAPccBinder = mAppAPccBinderQueue.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        if (appAPccBinder == null) {
            fail("Failed to bind to App A's BlobStorePccService");
        }
        IBlobStoreTestController appAPccController =
                IBlobStoreTestController.Stub.asInterface(appAPccBinder);

        // 2. Bind to App B's PCC service (cross-app sandboxed reader)
        Intent appBPccIntent = new Intent();
        appBPccIntent.setComponent(APP_B_PCC_SERVICE_COMPONENT);
        mContext.bindService(appBPccIntent, mAppBPccConnection, Context.BIND_AUTO_CREATE);

        IBinder appBPccBinder = mAppBPccBinderQueue.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        if (appBPccBinder == null) {
            fail("Failed to bind to App B's BlobStorePccService");
        }
        IBlobStoreTestController appBPccController =
                IBlobStoreTestController.Stub.asInterface(appBPccBinder);

        // 3. Trigger App A's commit synchronously
        appAPccController.commitBlob("cross_app_pcc");

        // 4. Trigger App B's read synchronously and assert it is ALLOWED
        boolean readSucceeded = appBPccController.tryReadBlob("cross_app_pcc");
        assertTrue(
                "PCC sandboxed app should be able to read another PCC app's public blob",
                readSucceeded);
    }

    @Test
    public void testPccAppCanReadNonPccBlob() throws Exception {
        // 1. Bind to App A's Non-PCC service (committer)
        Intent nonPccIntent = new Intent();
        nonPccIntent.setComponent(APP_A_NON_PCC_SERVICE_COMPONENT);
        mContext.bindService(nonPccIntent, mAppANonPccConnection, Context.BIND_AUTO_CREATE);

        IBinder nonPccBinder = mAppANonPccBinderQueue.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        if (nonPccBinder == null) {
            fail("Failed to bind to App A's BlobStoreNonPccControlService");
        }
        IBlobStoreTestController nonPccController =
                IBlobStoreTestController.Stub.asInterface(nonPccBinder);

        // 2. Bind to App A's PCC service (reader)
        Intent pccIntent = new Intent();
        pccIntent.setComponent(APP_A_PCC_SERVICE_COMPONENT);
        mContext.bindService(pccIntent, mAppAPccConnection, Context.BIND_AUTO_CREATE);

        IBinder pccBinder = mAppAPccBinderQueue.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        if (pccBinder == null) {
            fail("Failed to bind to App A's BlobStorePccService");
        }
        IBlobStoreTestController pccController =
                IBlobStoreTestController.Stub.asInterface(pccBinder);

        // 3. Trigger Non-PCC commit synchronously
        nonPccController.commitBlob("ingress_allowed");

        // 4. Trigger PCC read synchronously and assert it is ALLOWED
        boolean readSucceeded = pccController.tryReadBlob("ingress_allowed");
        assertTrue("PCC app should be able to read the Non-PCC committed blob", readSucceeded);
    }

    private static void runShellCommand(String cmd) {
        android.os.ParcelFileDescriptor pfd =
                InstrumentationRegistry.getInstrumentation()
                        .getUiAutomation()
                        .executeShellCommand(cmd);
        try (java.io.InputStream in =
                new android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            byte[] buffer = new byte[1024];
            while (in.read(buffer) != -1) {
                // Read to completion
            }
        } catch (java.io.IOException e) {
            throw new RuntimeException("Failed to run shell command: " + cmd, e);
        }
    }
}
