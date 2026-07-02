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

package android.content.pm.cts;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageInstaller.RegisteredAppStoreInfo;
import android.content.pm.PackageInstaller.SessionInfo;
import android.content.pm.SigningInfo;
import android.net.Uri;
import android.os.Parcel;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
@AppModeFull
public class RegisteredAppStoreTest {

    private static final String PACKAGE_NAME_NON_EXISTENT = "com.example.app";
    private static final String DEVELOPER_NAME = "Dev";
    private static final Uri DEVELOPER_URI = Uri.parse("https://example.com");

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private PackageInstaller mPackageInstaller;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mPackageInstaller = mContext.getPackageManager().getPackageInstaller();
    }

    @Test
    @RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_REGISTERED_APP_STORE)
    public void testGetRegisteredAppStoreInfo_withoutPermission() {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = PACKAGE_NAME_NON_EXISTENT;
        packageInfo.signingInfo = new SigningInfo();
        assertThrows(
                SecurityException.class,
                () -> {
                    mPackageInstaller.getRegisteredAppStoreInfo(packageInfo);
                });
    }

    @Test
    @RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_REGISTERED_APP_STORE)
    public void testIsInstallingRegisteredAppStore_sessionId_withoutPermission() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mPackageInstaller.isInstallingRegisteredAppStore(SessionInfo.INVALID_ID);
                });
    }

    @Test
    @RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_REGISTERED_APP_STORE)
    public void testIsInstallingRegisteredAppStore_installInfo_withoutPermission() {
        assertThrows(
                NullPointerException.class,
                () -> {
                    mPackageInstaller.isInstallingRegisteredAppStore(
                            (PackageInstaller.InstallInfo) null);
                });
    }

    @Test
    @RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_REGISTERED_APP_STORE)
    public void testRegisteredAppStoreInfo_parceling() {
        RegisteredAppStoreInfo original = new RegisteredAppStoreInfo(DEVELOPER_NAME, DEVELOPER_URI);

        Parcel parcel = Parcel.obtain();
        original.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        RegisteredAppStoreInfo parceled = RegisteredAppStoreInfo.CREATOR.createFromParcel(parcel);
        parcel.recycle();

        assertThat(parceled.getDeveloperName()).isEqualTo(DEVELOPER_NAME);
        assertThat(parceled.getDeveloperUri()).isEqualTo(DEVELOPER_URI);
    }

    @Test
    @RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_REGISTERED_APP_STORE)
    public void testIsQualifiedRegisteredAppStore_withoutPermission() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mContext.getPackageManager()
                            .isQualifiedRegisteredAppStore(PACKAGE_NAME_NON_EXISTENT);
                });
    }
}
