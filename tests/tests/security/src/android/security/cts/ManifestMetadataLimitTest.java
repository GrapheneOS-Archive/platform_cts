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

package android.security.cts;

import static com.google.common.truth.Truth.assertThat;

import android.app.UiAutomation;
import android.os.ParcelFileDescriptor;
import android.platform.test.annotations.AsbSecurityTest;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.StreamUtil;
import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.io.IOException;

@RunWith(AndroidJUnit4.class)
public class ManifestMetadataLimitTest extends StsExtraBusinessLogicTestCase {

    private static final String APK_PATH = "/data/local/tmp/cts/security/";
    private static final String WITHIN_LIMIT_APK = "ManifestMetadataWithinLimitTestApp.apk";
    private static final String OVER_LIMIT_APK = "ManifestMetadataOverLimitTestApp.apk";
    private static final String PKG_NAME = "android.security.cts.manifestmetadata";

    @Test
    @AsbSecurityTest(cveBugId = 489953340)
    public void testInstallMetadataLimitBypass() {
        assertThat(install(WITHIN_LIMIT_APK)).contains("Success");
        assertThat(install(OVER_LIMIT_APK)).contains("Max total meta data size limit exceeded");
        assertThat(uninstall()).contains("Success");
    }

    private String install(String apkName) {
        return executeShellCommand("pm install -r " + APK_PATH + apkName);
    }

    private String uninstall() {
        return executeShellCommand("pm uninstall " + PKG_NAME);
    }

    private String executeShellCommand(String cmd) {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        // Return stderr if shell command fails so that we can test a package install correctly
        // fails for the expected reason, otherwise, return stdout.
        ParcelFileDescriptor[] fds = uiAutomation.executeShellCommandRwe(cmd);
        try (ParcelFileDescriptor out = fds[0];
                ParcelFileDescriptor in = fds[1];
                ParcelFileDescriptor err = fds[2]) {
            in.close();
            try (FileInputStream is = new ParcelFileDescriptor.AutoCloseInputStream(err)) {
                String stderr = StreamUtil.readInputStream(is);
                if (!stderr.isEmpty()) {
                    return stderr;
                }
            }
            try (FileInputStream is = new ParcelFileDescriptor.AutoCloseInputStream(out)) {
                return StreamUtil.readInputStream(is);
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
