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

package android.security.cts.Bug_459460815;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;

import static com.android.bedstead.nene.packages.CommonPackages.FEATURE_DEVICE_ADMIN;
import static com.android.compatibility.common.util.SystemUtil.runShellCommand;
import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.truth.Truth.assertWithMessage;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.platform.test.annotations.AsbSecurityTest;

import com.android.bedstead.enterprise.annotations.EnsureHasNoDeviceOwner;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.RequireFeature;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.devicepolicy.DeviceOwner;

import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(BedsteadJUnit4.class)
@RequireFeature(FEATURE_DEVICE_ADMIN)
@EnsureHasNoDeviceOwner
public class Bug_459460815 {

    private static final String HELPER_PACKAGE = "android.security.cts.Bug_459460815_Helper";
    private static final String HELPER_RECEIVER = HELPER_PACKAGE + ".PocAdminReceiver";
    private static final String HELPER_APK_PATH =
            "/data/local/tmp/cts/security/Bug_459460815_Helper.apk";

    @ClassRule
    @Rule
    public static final DeviceState sDeviceState = new DeviceState();

    private DeviceOwner mDeviceOwner = null;

    @Before
    public void setup() throws Exception {
        // Install the helper Device Admin APK
        runShellCommand("pm install -t " + HELPER_APK_PATH);

        // Set the helper app receiver as the Device Owner
        mDeviceOwner = TestApis.devicePolicy()
                .setDeviceOwner(new ComponentName(HELPER_PACKAGE, HELPER_RECEIVER));
    }

    @After
    public void tearDown() throws Exception {
        try {
            // Device owner can be removed since it is marked as testOnly
            if (mDeviceOwner != null) {
                mDeviceOwner.remove();
            }
        } finally {
            // Always uninstall the helper app
            runShellCommand("pm uninstall " + HELPER_PACKAGE);
        }
    }

    @AsbSecurityTest(cveBugId = 459460815)
    @Test
    public void testDeviceAdminOnExternalStorage() {
        final Context context = getApplicationContext();

        // Prepare package installer session params targeting external storage for the helper app.
        // Non-null volumeUuid indicates the target volume for installation is external storage.
        final PackageInstaller packageInstaller =
                context.getPackageManager().getPackageInstaller();
        final PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(HELPER_PACKAGE);
        params.volumeUuid = "12345678-1234-1234-1234-1234567890ab";
        params.installFlags |= PackageManager.INSTALL_FORCE_VOLUME_UUID;

        // Attempt to create installer session on external storage for device admin app
        boolean vulnerable = true;
        try {
            int sessionId = runWithShellPermissionIdentity(
                    () -> packageInstaller.createSession(params));
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause.getMessage() != null
                    && cause.getMessage().contains(
                            "Device Admin can only be installed on internal storage.")) {
                vulnerable = false;
            } else {
                throw e;
            }
        }
        // If session creation succeeded, we are vulnerable!
        assertWithMessage("Device Admin app can be updated/installed on external storage!")
                .that(vulnerable).isFalse();
    }
}
