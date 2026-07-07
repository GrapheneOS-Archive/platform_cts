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

package android.security.net.config.cts;

import static android.security.net.config.cts.CertificateTransparencyTestUtils.SCT_PROVIDED_DOMAIN;
import static android.security.net.config.cts.CertificateTransparencyTestUtils.SCT_PROVIDED_DOMAIN_2;
import static android.security.net.config.cts.CertificateTransparencyTestUtils.deleteLogList;
import static android.security.net.config.cts.CertificateTransparencyTestUtils.mockLogList;
import static android.security.net.config.cts.TestUtils.assertTlsConnectionFails;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Build;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * CT tests when the log list is mocked and empty (that is, there are no valid log entries in the
 * log list).
 */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
public class LogListNotCompliantVerificationTest extends BaseTestCase {

    public static final Instrumentation sInstrumentation =
            InstrumentationRegistry.getInstrumentation();

    private static final Context sContext = sInstrumentation.getContext();
    private static InstallCompleteReceiver sInstallCompleteReceiver = new InstallCompleteReceiver();

    @BeforeClass
    public static void setUpClass() {
        sInstallCompleteReceiver.register(sContext);
        mockLogList();
    }

    @AfterClass
    public static void tearDownClass() {
        deleteLogList();
        sInstallCompleteReceiver.unregister(sContext);
    }

    @Test
    public void testCTVerification_sctDomain_exceptionsThrown() throws Exception {
        sInstallCompleteReceiver.assumeLogListPresent();

        assertTlsConnectionFails(SCT_PROVIDED_DOMAIN);
    }

    @Test
    public void testCTVerification_sctDomain_2_exceptionsThrown() throws Exception {
        sInstallCompleteReceiver.assumeLogListPresent();

        assertTlsConnectionFails(SCT_PROVIDED_DOMAIN_2); // NOT_ENOUGH_SCTS
    }
}
