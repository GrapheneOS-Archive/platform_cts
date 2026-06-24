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

package android.tv.cts.watchdog;

import static org.junit.Assert.assertThrows;

import android.content.Context;
import android.os.IBinder;
import android.os.Process;
import android.os.UserHandle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.tv.tvservices.client.watchdog.ITvWatchdogService;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class TvWatchdogServicePermissionTest {
    private static final int FLAG_RESOURCE_OVERUSE_IO = 1;

    private Context mContext;
    private String mPackageName;
    private UserHandle mUserHandle;
    private ITvWatchdogService mTvWatchdogService;

    @Before
    public void setUp() throws Exception {
        // Do NOT adopt shell permissions. We want to test that these calls are rejected.
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mPackageName = mContext.getPackageName();
        mUserHandle = UserHandle.getUserHandleForUid(Process.myUid());

        IBinder binder =
                (IBinder)
                        Class.forName("android.os.ServiceManager")
                                .getMethod("getService", String.class)
                                .invoke(null, "tv_watchdog");
        mTvWatchdogService = ITvWatchdogService.Stub.asInterface(binder);
        org.junit.Assume.assumeNotNull(mTvWatchdogService);
    }

    @Test
    public void testSetKillablePackageAsUserThrowsSecurityException() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mTvWatchdogService.setKillablePackageAsUser(mPackageName, mUserHandle, true);
                });
    }

    @Test
    public void testGetPackageKillableStatesAsUserThrowsSecurityException() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mTvWatchdogService.getPackageKillableStatesAsUser(mUserHandle);
                });
    }

    @Test
    public void testGetResourceOveruseConfigurationsThrowsSecurityException() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mTvWatchdogService.getResourceOveruseConfigurations(FLAG_RESOURCE_OVERUSE_IO);
                });
    }

    @Test
    public void testGetAllResourceOveruseStatsThrowsSecurityException() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mTvWatchdogService.getAllResourceOveruseStats(FLAG_RESOURCE_OVERUSE_IO, 0, 2);
                });
    }

    @Test
    public void testGetResourceOveruseStatsForUserPackageThrowsSecurityException() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mTvWatchdogService.getResourceOveruseStatsForUserPackage(
                            mPackageName, mUserHandle, FLAG_RESOURCE_OVERUSE_IO, 2);
                });
    }

    @Test
    public void testAddResourceOveruseListenerForSystemThrowsSecurityException() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mTvWatchdogService.addResourceOveruseListenerForSystem(
                            FLAG_RESOURCE_OVERUSE_IO, null);
                });
    }

    @Test
    public void testRemoveResourceOveruseListenerForSystemThrowsSecurityException() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mTvWatchdogService.removeResourceOveruseListenerForSystem(null);
                });
    }

    @Test
    public void testSetResourceOveruseConfigurationsThrowsSecurityException() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mTvWatchdogService.setResourceOveruseConfigurations(
                            null, FLAG_RESOURCE_OVERUSE_IO);
                });
    }

    @Test
    public void testOnShellCommandThrowsSecurityException() throws Exception {
        android.os.Parcel data = android.os.Parcel.obtain();
        android.os.Parcel reply = android.os.Parcel.obtain();
        try {
            data.writeFileDescriptor(java.io.FileDescriptor.in);
            data.writeFileDescriptor(java.io.FileDescriptor.out);
            data.writeFileDescriptor(java.io.FileDescriptor.err);
            data.writeStringArray(new String[] {"help"});
            data.writeStrongBinder(null); // ShellCallback
            new android.os.ResultReceiver(null).writeToParcel(data, 0);

            // SHELL_COMMAND_TRANSACTION = ('_'<<24)|('C'<<16)|('M'<<8)|'D' = 1598246212
            assertThrows(
                    SecurityException.class,
                    () -> {
                        mTvWatchdogService.asBinder().transact(1598246212, data, reply, 0);
                        reply.readException();
                    });
        } finally {
            data.recycle();
            reply.recycle();
        }
    }
}
