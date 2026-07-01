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

import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import android.platform.test.annotations.AsbSecurityTest;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.sts.common.util.TombstoneUtils;
import com.android.sts.common.util.TombstoneUtils.Config.BacktraceFilterPattern;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class BUG_503553199 extends NonRootSecurityTestCase {

    @Test
    @AsbSecurityTest(cveBugId = 503553199)
    public void testPocBUG_503553199() throws Exception {
        try {
            TombstoneUtils.Config crashConfig = new TombstoneUtils.Config()
                    .setBacktraceIncludes(new BacktraceFilterPattern("libmediadrm", "CryptoHalAidl::decrypt"))
                    .setBacktraceIncludes(new BacktraceFilterPattern("libmediadrm", "CryptoHalHidl::decrypt"))
                    .setBacktraceIncludes(new BacktraceFilterPattern("libmediadrm", "android::hardware::drm::V1_0::ICryptoPlugin"))
                    .setBacktraceIncludes(new BacktraceFilterPattern("libmediadrm", "aidl::android::hardware::drm::ICryptoPlugin"));

            try (AutoCloseable a = TombstoneUtils.withAssertNoSecurityCrashes(getDevice(), crashConfig)) {
                runDeviceTests("android.security.cts",
                        "android.security.cts.BUG_503553199.DeviceTest",
                        "testPocBUG_503553199");
            }
        } catch (Exception e) {
            assumeNoException(e);
        }
    }
}
