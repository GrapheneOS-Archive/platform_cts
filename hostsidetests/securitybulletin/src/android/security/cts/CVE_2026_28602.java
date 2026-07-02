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

import static com.android.sts.common.SystemUtil.Namespace.SECURE;

import static com.google.common.truth.TruthJUnit.assume;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.SystemUtil;
import com.android.sts.common.UserUtils;
import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_28602 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 466379087)
    @Test
    public void testPocCVE_2026_28602() {
        try {
            // Create secondary user.
            final ITestDevice device = getDevice();
            try (AutoCloseable withUser =
                    new UserUtils.SecondaryUser(device).doSwitch().withUser()) {
                // Configure settings to trigger the vulnerability.
                final int secondaryUserId = device.getCurrentUser();
                try (AutoCloseable withSettingPrimary =
                                SystemUtil.withSetting(
                                        device,
                                        /* namespace= */ SECURE,
                                        /* key= */ "clipboard_show_access_notifications",
                                        /* value= */ "1",
                                        device.getPrimaryUserId());
                        AutoCloseable withSettingSecondary =
                                SystemUtil.withSetting(
                                        device,
                                        /* namespace= */ SECURE,
                                        /* key= */ "clipboard_show_access_notifications",
                                        /* value= */ "0",
                                        secondaryUserId)) {
                    // Install 'helper-app' and 'test-app' on secondary user.
                    installPackageAsUser(
                            "CVE-2026-28602-helper.apk",
                            /* grantPermissions= */ false,
                            secondaryUserId);
                    installPackageAsUser(
                            "CVE-2026-28602-test.apk",
                            /* grantPermissions= */ false,
                            secondaryUserId);

                    // Run the test.
                    runDeviceTests(
                            new DeviceTestRunOptions("android.security.cts.CVE_2026_28602_test")
                                    .setUserId(secondaryUserId));
                }
            }
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }
}
