/*
 * Copyright (C) 2020 The Android Open Source Project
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

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;
import static com.android.sts.common.DumpsysUtils.isActivityVisible;
import static com.android.sts.common.SystemUtil.DEFAULT_MAX_POLL_TIME_MS;
import static com.android.sts.common.SystemUtil.poll;

import static com.google.common.truth.Truth.assertWithMessage;
import static com.google.common.truth.TruthJUnit.assume;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.accounts.GrantCredentialsPermissionActivity;
import android.app.Instrumentation;
import android.content.Intent;
import android.platform.test.annotations.AsbSecurityTest;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.UiDevice;

import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class CVE_2021_0309 extends StsExtraBusinessLogicTestCase {

    /** b/158480899 */
    @Test
    @AsbSecurityTest(cveBugId = 158480899)
    public void testPocCVE_2021_0309() {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        final UiDevice device = UiDevice.getInstance(instrumentation);
        try {
            // Output of adb shell pm list packages --user 0 -U com.android.providers.media
            // package:com.android.providers.media uid:10008
            final String androidPackage = "android";
            final Intent intent = new Intent();
            intent.setClassName(androidPackage, GrantCredentialsPermissionActivity.class.getName());
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.putExtra(
                    GrantCredentialsPermissionActivity.EXTRAS_ACCOUNT,
                    new Account("cve_2021_0309@test.org", "com.my.auth"));
            intent.putExtra(
                    GrantCredentialsPermissionActivity.EXTRAS_AUTH_TOKEN_TYPE,
                    AccountManager.ACCOUNT_ACCESS_TOKEN_TYPE);
            intent.putExtra(
                    GrantCredentialsPermissionActivity.EXTRAS_REQUESTING_UID,
                    /* requestedUid= */ 10008);

            // Start the 'GrantCredentialsPermissionActivity'.
            runWithShellPermissionIdentity(
                    () -> instrumentation.getContext().startActivity(intent));

            // Verify if 'GrantCredentialsPermissionActivity' is visible on screen.
            final boolean isActivityVisible =
                    poll(
                            () -> {
                                try {
                                    return isActivityVisible(
                                            GrantCredentialsPermissionActivity.class.getName());
                                } catch (Exception e) {
                                    return false;
                                }
                            });

            // Without fix, the activity is visible on screen. Check if it persists on screen.
            boolean isActivityClosed = true;
            if (isActivityVisible) {
                isActivityClosed =
                        poll(
                                () -> {
                                    try {
                                        return !isActivityVisible(
                                                GrantCredentialsPermissionActivity.class.getName());
                                    } catch (Exception e) {
                                        return false;
                                    }
                                },
                                5_000L /* pollingTime */,
                                DEFAULT_MAX_POLL_TIME_MS);
            }

            // Without the fix, 'GrantCredentialsPermissionActivity' successfully launches despite
            // the calling 'UID' not matching the requested 'UID' in the intent extras. The
            // malicious 'GrantCredentialsPermissionActivity' remains active on the screen, which is
            // detected and fails.
            // With the fix, the activity detects the 'UID' mismatch, rejects the request, and
            // finishes immediately. It disappears from the screen, and the test passes.
            assertWithMessage(
                            "Device is vulnerable to b/158480899!!!"
                                + " 'GrantCredentialsPermissionActivity' remains visible on screen"
                                + " despite requested 'UID' mismatch.")
                    .that(isActivityClosed)
                    .isTrue();
        } catch (Exception e) {
            assume().that(e).isNull();
        } finally {
            try {
                if (device != null) {
                    device.pressBack();
                    device.pressHome();
                }
            } catch (Exception e) {
                // Ignore exceptions during cleanup.
            }
        }
    }
}
