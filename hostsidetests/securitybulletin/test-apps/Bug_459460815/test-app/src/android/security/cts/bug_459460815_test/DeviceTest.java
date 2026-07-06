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

package android.security.cts.bug_459460815_test;

import static android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.truth.Truth.assertWithMessage;

import android.content.Context;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageInstaller.SessionParams;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {

    private static final String HELPER_PACKAGE = "android.security.cts.bug_459460815_helper";
    // PackageManager.INSTALL_FORCE_VOLUME_UUID is hidden, so we use the actual value.
    private static final int INSTALL_FORCE_VOLUME_UUID = 0x00000200;

    @Test
    public void testDeviceAdminOnExternalStorage() throws Exception {
        final Context context = getApplicationContext();

        final PackageInstaller packageInstaller = context.getPackageManager().getPackageInstaller();
        final SessionParams params = new SessionParams(MODE_FULL_INSTALL);
        params.setAppPackageName(HELPER_PACKAGE);

        // Set hidden fields via reflection
        Field volumeUuidField = SessionParams.class.getDeclaredField("volumeUuid");
        volumeUuidField.setAccessible(true);
        volumeUuidField.set(params, "12345678-1234-1234-1234-1234567890ab");
        Field installFlagsField = SessionParams.class.getDeclaredField("installFlags");
        installFlagsField.setAccessible(true);
        int flags = installFlagsField.getInt(params);
        installFlagsField.setInt(params, flags | INSTALL_FORCE_VOLUME_UUID);

        boolean vulnerable = true;
        try {
            runWithShellPermissionIdentity(() -> packageInstaller.createSession(params));
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof IllegalArgumentException
                    && cause.getMessage() != null
                    && cause.getMessage()
                            .contains("Device Admin can only be installed on internal storage.")) {
                vulnerable = false;
            } else {
                throw e;
            }
        }

        assertWithMessage("Device Admin app can be updated/installed on external storage!")
                .that(vulnerable)
                .isFalse();
    }
}
