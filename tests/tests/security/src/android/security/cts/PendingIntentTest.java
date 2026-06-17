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

package android.security.cts;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.IBinder;
import android.os.Process;
import android.platform.test.annotations.AsbSecurityTest;

import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.SystemUtil;
import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class PendingIntentTest extends StsExtraBusinessLogicTestCase {
    private static final String TAG = "PendingIntentTest";
    private static final long BIND_TIMEOUT_MS = 5000;
    private static final long BYPASS_TIMEOUT_MS = 10000;

    private Context mContext;
    private IPendingIntentService mService;
    private final CountDownLatch mConnectionLatch = new CountDownLatch(1);
    private boolean mBound = false;
    private int mUserId;

    private final ServiceConnection mConnection =
            new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder service) {
                    mService = IPendingIntentService.Stub.asInterface(service);
                    mConnectionLatch.countDown();
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    mService = null;
                }
            };

    @Before
    public void setUp() throws Exception {
        mContext = getApplicationContext();
        mUserId = Process.myUserHandle().getIdentifier();
        SystemUtil.runShellCommand(
                "pm install -r --user "
                        + mUserId
                        + " /data/local/tmp/cts/security/PendingIntentHelperApp.apk");
        Intent intent = new Intent();
        intent.setClassName(
                "android.security.cts.helperapp",
                "android.security.cts.helperapp.PendingIntentHelperService");
        mBound = mContext.bindService(intent, mConnection, Context.BIND_AUTO_CREATE);
        assertTrue("Failed to bind to PendingIntentHelperService", mBound);
        assertTrue(
                "Timeout waiting for service connection",
                mConnectionLatch.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS));
    }

    @After
    public void tearDown() throws Exception {
        if (mBound) {
            mContext.unbindService(mConnection);
            mBound = false;
        }
        SystemUtil.runShellCommand(
                "pm uninstall --user " + mUserId + " android.security.cts.helperapp");
    }

    @AsbSecurityTest(cveBugId = 512098964)
    @Test
    public void testMutablePendingIntent_cannotUpgradeUriPermissionOfCreator() throws Exception {
        // Verify we are bound
        assumeTrue("Service not bound", mService != null);

        // The private URI we want to protect
        Uri privateUri = SimpleProvider.CONTENT_URI;

        // Create a mutable PendingIntent with READ permission granted by the creator
        Intent baseIntent = new Intent("android.security.cts.ACTION_PENDING_INTENT_TEST");
        baseIntent.setData(privateUri);
        baseIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        PendingIntent pi =
                PendingIntent.getService(
                        mContext,
                        0,
                        baseIntent,
                        PendingIntent.FLAG_MUTABLE
                                | PendingIntent.FLAG_ALLOW_UNSAFE_IMPLICIT_INTENT);

        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] unexpectedAccess = new boolean[1];
        final String[] errorMsg = new String[1];

        IResultCallback callback =
                new IResultCallback.Stub() {
                    @Override
                    public void onResult(boolean success, String message) {
                        unexpectedAccess[0] = success;
                        errorMsg[0] = message;
                        latch.countDown();
                    }
                };

        // Trigger the attack in the helper app
        mService.checkPendingIntentImmutability(pi, privateUri, callback);

        // Wait for result
        assertTrue(
                "Timeout waiting for test result",
                latch.await(BYPASS_TIMEOUT_MS, TimeUnit.MILLISECONDS));

        // If unexpectedAccess[0] is true, it means the helper app successfully wrote to the private
        // URI
        assertFalse("Security violation: " + errorMsg[0], unexpectedAccess[0]);
        assertTrue(
                "Test failed due to unexpected error in helper app: " + errorMsg[0],
                errorMsg[0] != null && errorMsg[0].startsWith("Blocked:"));
    }
}
