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
import android.content.ComponentName;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager.NameNotFoundException;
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
public class ManifestActivityEmbeddingCertsLimitTest extends StsExtraBusinessLogicTestCase {

    private static final String APK_PATH = "/data/local/tmp/cts/security/";
    private static final String WITHIN_LIMIT_APK =
            "ManifestActivityEmbeddingCertsWithinLimitTestApp.apk";
    private static final String OVER_LIMIT_APK =
            "ManifestActivityEmbeddingCertsOverLimitTestApp.apk";
    private static final String PKG_NAME = "android.security.cts.activityembeddingcertslimit";
    private static final String ACTIVITY_NAME = PKG_NAME + ".MainActivity";

    @Test
    @AsbSecurityTest(cveBugId = 429417238)
    public void installAppWithActivityEmbeddingCerts_overLimit_fail() throws NameNotFoundException {
        assertThat(install(OVER_LIMIT_APK)).contains("exceeds the maximum allowed limit of");
    }

    @Test
    @AsbSecurityTest(cveBugId = 429417238)
    public void installAppWithActivityEmbeddingCerts_filterInvalidCerts()
            throws NameNotFoundException {
        assertThat(install(WITHIN_LIMIT_APK)).contains("Success");
        ActivityInfo activityInfo =
                InstrumentationRegistry.getInstrumentation()
                        .getContext()
                        .getPackageManager()
                        .getActivityInfo(new ComponentName(PKG_NAME, ACTIVITY_NAME), 0);
        assertThat(activityInfo.getKnownActivityEmbeddingCerts()).hasSize(50);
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
