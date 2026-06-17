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

package android.security.cts.BUG_466089378_test;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.sts.common.SystemUtil.DEFAULT_MAX_POLL_TIME_MS;

import static com.google.common.truth.Truth.assertWithMessage;
import static com.google.common.truth.TruthJUnit.assume;

import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {

    @Test
    public void testPocBUG_466089378() {
        try {
            // Enforce that the test only runs on an Android XR compatible device.
            final Instrumentation instrumentation = getInstrumentation();
            final Context context = instrumentation.getContext();
            assume().withMessage("This test is only applicable to Android XR devices!!")
                    .that(
                            context.getPackageManager()
                                    .hasSystemFeature("android.software.xr.api.openxr"))
                    .isTrue();

            // Register a receiver to receive broadcasts from 'PocActivity' and 'PocService'.
            final Semaphore waitOnPocService = new Semaphore(0);
            final Semaphore waitOnPocActivityToStop = new Semaphore(0);
            context.registerReceiver(
                    new BroadcastReceiver() {

                        @Override
                        public void onReceive(Context context, Intent intent) {
                            if (intent.hasExtra("isPocServiceActive")) {
                                waitOnPocService.release();
                            } else if (intent.hasExtra("postDelayExecuted")) {
                                waitOnPocActivityToStop.release();
                            }
                        }
                    },
                    new IntentFilter("bug_466089378_broadcast_action"),
                    Context.RECEIVER_EXPORTED);

            // Launch 'PocActivity' of 'helper-app'.
            final String helperPackageName = "android.security.cts.BUG_466089378_helper";
            context.startActivity(
                    new Intent()
                            .setComponent(
                                    ComponentName.createRelative(helperPackageName, ".PocActivity"))
                            .addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK
                                            | Intent.FLAG_ACTIVITY_CLEAR_TASK));

            // Wait till the 'PocActivity' is backgrounded and launch of 'PocService' is attempted.
            assume().withMessage("Could not attempt to launch 'PocService'!!")
                    .that(
                            waitOnPocActivityToStop.tryAcquire(
                                    DEFAULT_MAX_POLL_TIME_MS, TimeUnit.MILLISECONDS))
                    .isTrue();

            // Check if 'PocActivity' of 'helper-app' was able to start 'PocService' as a
            // foreground service from background.
            final boolean isDeviceVulnerable =
                    waitOnPocService.tryAcquire(DEFAULT_MAX_POLL_TIME_MS, TimeUnit.MILLISECONDS);

            // Without fix, due to a missing permission check, a normal app is able to start a
            // foreground service from background leading to sensitive data leaks.
            // With fix, a check is added due to which an app from background cannot start a
            // foreground service.
            assertWithMessage(
                            "Device is vulnerable to b/466089378!! App started a foreground service"
                                    + " from background!!")
                    .that(isDeviceVulnerable)
                    .isFalse();
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }
}
