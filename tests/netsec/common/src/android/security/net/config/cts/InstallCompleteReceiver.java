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

package android.security.net.config.cts;

import static android.security.net.config.cts.CertificateTransparencyTestUtils.INSTALL_COMPLETE_ACTION;

import static org.junit.Assume.assumeTrue;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** BroadcastReceiver to wait for Certificate Transparency log list installation completion. */
public class InstallCompleteReceiver extends BroadcastReceiver {

    private final CountDownLatch mLatch = new CountDownLatch(1);

    @Override
    public void onReceive(Context context, Intent intent) {
        if (INSTALL_COMPLETE_ACTION.equals(intent.getAction())) {
            mLatch.countDown();
        }
    }

    /** Registers this receiver for the install complete action broadcast. */
    public void register(Context context) {
        context.registerReceiver(
                this, new IntentFilter(INSTALL_COMPLETE_ACTION), Context.RECEIVER_NOT_EXPORTED);
    }

    /** Unregisters this receiver from the given context. */
    public void unregister(Context context) {
        context.unregisterReceiver(this);
    }

    /** Assumes that the log list installation has completed within the timeout. */
    public void assumeLogListPresent() throws InterruptedException {
        assumeTrue(
                "The test timed out while waiting for the log list download.",
                mLatch.await(30, TimeUnit.SECONDS));
    }
}
