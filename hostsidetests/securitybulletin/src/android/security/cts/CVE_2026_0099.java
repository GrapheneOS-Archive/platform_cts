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

import static com.google.common.truth.TruthJUnit.assume;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.SystemUtil;
import com.android.sts.common.SystemUtil.Namespace;
import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.log.LogUtil.CLog;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_0099 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 385917501)
    @Test
    public void testPocCVE_2026_0099() {
        try {
            // Check if the device has an AOSP image. In case of AOSP images, the
            // 'nfc_payment_default_component' has to be set before installing the test application.
            final String testPackageName = "android.security.cts.CVE_2026_0099";
            final String pocServiceName = testPackageName + "/.PocService";
            try (AutoCloseable nfcSetting =
                    isAospImage()
                            ? SystemUtil.withSetting(
                                    getDevice() /* ITestDevice */,
                                    Namespace.SECURE /* namespace */,
                                    "nfc_payment_default_component" /* key */,
                                    pocServiceName /* value */)
                            : null) {
                installPackage("CVE-2026-0099.apk");
                runDeviceTests(new DeviceTestRunOptions(testPackageName));
            }
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }

    // Helper method to check the type of device's flashed image (Google/AOSP).
    private boolean isAospImage() throws Exception {
        // Fetch the brand and fingerprint of the device. Brand maps to 'ro.product.brand' and
        // fingerprint maps to 'ro.build.fingerprint'.
        final ITestDevice device = getDevice();
        final String brand = device.getProperty("ro.product.brand");
        final String fingerprint = device.getProperty("ro.build.fingerprint");
        CLog.i("Found BRAND: " + brand);
        assume().withMessage("Could not detect the type of image flashed on device!!")
                .that(brand == null || fingerprint == null)
                .isFalse();
        return ("android".equalsIgnoreCase(brand) || !fingerprint.startsWith("google/"));
    }
}
