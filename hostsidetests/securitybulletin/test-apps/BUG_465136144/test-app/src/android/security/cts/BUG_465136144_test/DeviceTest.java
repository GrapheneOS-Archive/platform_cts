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

package android.security.cts.BUG_465136144_test;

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
import android.graphics.Point;
import android.os.IBinder;
import android.os.ServiceManager;

import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {

    @Test
    public void testPocBUG_465136144() {
        try {
            final Instrumentation instrumentation = getInstrumentation();
            final Context context = instrumentation.getContext();

            // Enforce that the test only runs on an Android XR compatible device.
            assume().withMessage("This test is only applicable to Android XR devices!!")
                    .that(
                            context.getPackageManager()
                                    .hasSystemFeature("android.software.xr.api.openxr"))
                    .isTrue();

            final Semaphore waitOnPocActivity = new Semaphore(0);
            final Semaphore waitOnClipData = new Semaphore(0);
            context.registerReceiver(
                    new BroadcastReceiver() {
                        @Override
                        public void onReceive(Context context, Intent intent) {
                            if (intent.hasExtra("clipDataReceived")) {
                                waitOnClipData.release();
                            }
                            if (intent.hasExtra("pocActivityLaunched")) {
                                waitOnPocActivity.release();
                            }
                        }
                    },
                    new IntentFilter("bug_465136144_broadcast_action"),
                    Context.RECEIVER_EXPORTED);

            // Get live instance of 'WindowManager' service.
            final IBinder windowManagerBinder = ServiceManager.getService(Context.WINDOW_SERVICE);
            assume().withMessage("WindowManager service not found!!")
                    .that(windowManagerBinder)
                    .isNotNull();

            // Invoke 'IWindowManager.Stub.asInterface()'.
            final Object windowManagerInterface =
                    getMethod(Class.forName("android.view.IWindowManager$Stub"), "asInterface")
                            .invoke(null, windowManagerBinder);

            // Fetch 'addDragDropListener' method.
            final Method addDragDropListenerMethod =
                    getMethod(Class.forName("android.view.IWindowManager"), "addDragDropListener");

            // Attempt to register the custom 'PocDragDropListener' listener.
            final PocDragDropListener pocDragDropListener = new PocDragDropListener(context);
            try {
                addDragDropListenerMethod.invoke(windowManagerInterface, pocDragDropListener);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof SecurityException) {
                    // With fix, the missing permission check is enforced leading to a
                    // 'SecurityException' and the data is avoided from leaking.
                    return;
                }

                // Re-throw if it's not a 'SecurityException'.
                throw e;
            }

            // Try to trigger the vulnerability by launching helper-app's 'PocActivity'.
            final String helperPackageName = "android.security.cts.BUG_465136144_helper";
            context.startActivity(
                    new Intent()
                            .setComponent(
                                    ComponentName.createRelative(helperPackageName, ".PocActivity"))
                            .addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK
                                            | Intent.FLAG_ACTIVITY_CLEAR_TASK));

            // Fetch the draggable button in 'PocActivity'.
            final UiDevice device = UiDevice.getInstance(instrumentation);
            final String draggableButtonText = "bug_465136144_draggable_button";
            final UiObject2 draggableButton =
                    device.wait(
                            Until.findObject(
                                    By.text(
                                            Pattern.compile(
                                                    draggableButtonText,
                                                    Pattern.CASE_INSENSITIVE))),
                            /* timeout= */ DEFAULT_MAX_POLL_TIME_MS);
            assume().withMessage("Draggable button not found in helper app!!")
                    .that(draggableButton)
                    .isNotNull();

            // Wait for the draggable UI to render completely.
            final Long pocTimeout = 5_000L;
            waitOnPocActivity.tryAcquire(pocTimeout, TimeUnit.MILLISECONDS);

            // Drag to a different location to ensure a drop event is triggered.
            final Point center = draggableButton.getVisibleCenter();
            draggableButton.drag(new Point(center.x + 500, center.y + 500));

            // Check if the 'ClipData' from 'helper-app' was intercepted successfully.
            final boolean isDeviceVulnerable =
                    waitOnClipData.tryAcquire(pocTimeout, TimeUnit.MILLISECONDS);

            // Without fix, due to a missing security permission check, 'ClipData' is leaked on
            // performing a drag-drop event.
            // With fix, the missing permission check is enforced, leading to a 'SecurityException'
            // and the data is avoided from leaking.
            assertWithMessage(
                            "Device is vulnerable to b/465136144!! Clip Data was leaked by"
                                    + " a drag-drop event!!")
                    .that(isDeviceVulnerable)
                    .isFalse();
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }

    // Helper method to fetch a method from a class using reflection.
    private Method getMethod(Class clazz, String methodName) throws Exception {
        for (Method method : clazz.getDeclaredMethods()) {
            if (methodName.equals(method.getName())) {
                method.setAccessible(true);
                return method;
            }
        }

        // Throw an exception if the method was not found.
        throw new Exception(
                String.format(
                        "Unable to get method '%s' in class '%s'.", methodName, clazz.getName()));
    }
}
