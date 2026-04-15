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

package android.security.cts.BUG_469077650;

import static android.multiuser.Flags.FLAG_CHECK_PERMISSION_CMD_IS_USER_VISIBLE;

import static org.junit.Assert.assertThrows;

import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.os.ResultReceiver;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;

import org.junit.Rule;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Arrays;

public final class Bug_469077650 {

    private static final String TAG = Bug_469077650.class.getSimpleName();

    @Rule
    public final CheckFlagsRule checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    // Doesn't need to exist, but cannot be current user
    private final String mUserId = "666";

    @Test
    public void testIsUserVisible() throws Throwable {
        assertThrows(
                "cmd user is-user-visible " + mUserId + " is vulnerable",
                SecurityException.class,
                () -> cmdUser("is-user-visible", mUserId));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_CHECK_PERMISSION_CMD_IS_USER_VISIBLE)
    public void testIsUserVisibleByDisplay() throws Throwable {
        assertThrows(
                "cmd user is-user-visible --display 0 " + mUserId + " is vulnerable",
                SecurityException.class,
                () -> cmdUser("is-user-visible", "--display", "0", mUserId));
    }

    private String cmdUser(String... args) throws Throwable {
        Method getServiceMethod =
                Class.forName("android.os.ServiceManager")
                        .getDeclaredMethod("getService", String.class);
        IBinder binder = (IBinder) getServiceMethod.invoke(null, "user");

        if (binder == null) {
            throw new IllegalStateException("Could not get user service binder");
        }

        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        try (ParcelFileDescriptor inPfd =
                ParcelFileDescriptor.open(
                        new File("/dev/null"), ParcelFileDescriptor.MODE_READ_ONLY)) {
            Method shellCommandMethod =
                    binder.getClass()
                            .getMethod(
                                    "shellCommand",
                                    FileDescriptor.class,
                                    FileDescriptor.class,
                                    FileDescriptor.class,
                                    String[].class,
                                    Class.forName("android.os.ShellCallback"),
                                    ResultReceiver.class);

            shellCommandMethod.invoke(
                    binder,
                    inPfd.getFileDescriptor(),
                    pipe[1].getFileDescriptor(),
                    pipe[1].getFileDescriptor(),
                    args,
                    null,
                    new ResultReceiver(null));
        } finally {
            pipe[1].close();
        }

        String output;
        try (InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(pipe[0]);
                ByteArrayOutputStream os = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int len;
            while ((len = is.read(buffer)) != -1) {
                os.write(buffer, 0, len);
            }
            output = os.toString().trim();
        }

        Log.d(TAG, "Output of " + Arrays.toString(args) + ": " + output);

        if (output.contains("SecurityException")) {
            throw new SecurityException(output);
        }
        return output;
    }
}
