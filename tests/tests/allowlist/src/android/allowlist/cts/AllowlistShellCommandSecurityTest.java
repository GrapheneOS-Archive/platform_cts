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

package android.allowlist.cts;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.os.IBinder;
import android.os.ResultReceiver;
import android.platform.test.annotations.AppModeFull;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.lang.reflect.Method;

@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "AllowlistManager cannot be accessed by instant apps")
public class AllowlistShellCommandSecurityTest {

    @Test
    public void testAllowlistServiceDeniesShellCommandsFromApps() throws Exception {
        final Context context = getApplicationContext();
        final String[] command = {"list-shell-allowlist", "1"}; // Just some command
        final FileDescriptor fd = new FileInputStream("/dev/null").getFD();

        Class<?> serviceManagerClass = Class.forName("android.os.ServiceManager");
        Method getServiceMethod = serviceManagerClass.getMethod("getService", String.class);
        IBinder service = (IBinder) getServiceMethod.invoke(null, "allowlist");

        assumeTrue(service != null);

        assertThrows(
                SecurityException.class,
                () -> {
                    android.os.Parcel data = android.os.Parcel.obtain();
                    android.os.Parcel reply = android.os.Parcel.obtain();
                    try {
                        data.writeFileDescriptor(fd);
                        data.writeFileDescriptor(fd);
                        data.writeFileDescriptor(fd);
                        data.writeStringArray(command);
                        data.writeStrongBinder(null); // for ShellCallback
                        new ResultReceiver(null).writeToParcel(data, 0); // for ResultReceiver

                        int shellCommandTransaction = ('_' << 24) | ('C' << 16) | ('M' << 8) | 'D';
                        service.transact(shellCommandTransaction, data, reply, 0);
                        reply.readException();
                    } finally {
                        data.recycle();
                        reply.recycle();
                    }
                });
    }
}
