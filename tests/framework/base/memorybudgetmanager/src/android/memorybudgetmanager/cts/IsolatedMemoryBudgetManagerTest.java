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

package android.memorybudgetmanager.cts;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.pm.PackageManager.NameNotFoundException;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Test class to verify AMemoryBudgetManager NDK APIs in an isolated app process.
 *
 * <p>Why necessary: Isolated app processes run in a heavily sandboxed environment with strict
 * SELinux and filesystem access controls. It is critical to ensure that memory budget monitoring
 * and reporting APIs function correctly without crashing or throwing permission errors when
 * accessed within this sandbox.
 *
 * <p>How it works:
 * <ol>
 *   <li>The host test runner binds to {@link IsolatedTestService}, which is declared with
 *       {@code android:isolatedProcess="true"} in the manifest.
 *   <li>The host sends an IPC message via {@link Messenger} instructing the isolated process
 *       to run the native GTest suite.
 *   <li>Inside the isolated process, {@link IsolatedTestService} calls a JNI hook that runs the
 *       C++ test suite defined in {@code NativeMemoryBudgetManagerTest.cpp}.
 *   <li>Test results and failure logs are captured and reported back to this runner via IPC.
 * </ol>
 */
@RunWith(AndroidJUnit4.class)
public class IsolatedMemoryBudgetManagerTest {
    private static final long TIMEOUT_MS = 300000;

    @Test
    public void testIsolatedProcess() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        CountDownLatch latch = new CountDownLatch(1);
        final String[] errorResult = new String[1];
        final boolean[] successResult = new boolean[1];

        ServiceConnection connection =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        Messenger messenger = new Messenger(service);
                        Messenger replyMessenger =
                                new Messenger(
                                        new Handler(
                                                Looper.getMainLooper(),
                                                msg -> {
                                                    if (msg.what
                                                            == IsolatedTestService
                                                                    .MSG_TEST_RESULTS) {
                                                        Bundle data = msg.getData();
                                                        successResult[0] =
                                                                data.getBoolean(
                                                                        IsolatedTestService
                                                                                .KEY_SUCCESS);
                                                        errorResult[0] =
                                                                data.getString(
                                                                        IsolatedTestService
                                                                                .KEY_ERROR);
                                                        latch.countDown();
                                                        return true;
                                                    } else if (msg.what
                                                            == IsolatedTestService
                                                                    .MSG_EXECUTE_SHELL_COMMAND) {
                                                        String cmd =
                                                                msg.getData()
                                                                        .getString(
                                                                                IsolatedTestService
                                                                                    .KEY_COMMAND);
                                                        String res = executeShellCommandOnHost(cmd);
                                                        Messenger replyTo = msg.replyTo;
                                                        if (replyTo != null) {
                                                            Message reply =
                                                                    Message.obtain(
                                                                        null,
                                                                        IsolatedTestService
                                                                        .MSG_SHELL_COMMAND_RESULT);
                                                            Bundle data = new Bundle();
                                                            data.putString(
                                                                    IsolatedTestService.KEY_RESULT,
                                                                    res);
                                                            reply.setData(data);
                                                            try {
                                                                replyTo.send(reply);
                                                            } catch (RemoteException e) {
                                                                // Ignore
                                                            }
                                                        }
                                                        return true;
                                                    }
                                                    return false;
                                                }));

                        Message msg = Message.obtain(null, IsolatedTestService.MSG_RUN_TESTS);
                        msg.replyTo = replyMessenger;
                        try {
                            PackageManager pm =
                                    ApplicationProvider.getApplicationContext().getPackageManager();
                            String app = context.getPackageName();
                            msg.arg1 = pm.getApplicationInfo(app, 0).uid;
                        } catch (NameNotFoundException e) {
                            fail("Failed to get package name: " + e.getMessage());
                        }
                        try {
                            messenger.send(msg);
                        } catch (RemoteException e) {
                            fail("Failed to send message: " + e.getMessage());
                        }
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {
                        errorResult[0] = "Service disconnected";
                        latch.countDown();
                    }
                };

        Intent intent = new Intent(context, IsolatedTestService.class);
        boolean bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE);
        try {
            assertTrue("Failed to bind service", bound);

            if (!latch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                fail("Timed out waiting for test results");
            }

            assertTrue("GTest failed in isolated process: " + errorResult[0], successResult[0]);
            assertNull("Expected no error, but got: " + errorResult[0], errorResult[0]);
        } finally {
            if (bound) {
                context.unbindService(connection);
            }
        }
    }

    private static String executeShellCommandOnHost(String cmd) {
        try {
            android.app.UiAutomation uiAutomation =
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                            .getUiAutomation();
            android.os.ParcelFileDescriptor pfd = uiAutomation.executeShellCommand(cmd);
            if (pfd == null) {
                return "";
            }
            try (java.io.InputStream is =
                            new android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd);
                    java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int len;
                while ((len = is.read(buf)) != -1) {
                    baos.write(buf, 0, len);
                }
                return baos.toString(java.nio.charset.StandardCharsets.UTF_8.name());
            }
        } catch (Exception e) {
            return "Host shell command execution failed: " + e.getMessage();
        }
    }
}
