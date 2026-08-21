/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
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

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class BUG_472701802 extends NonRootSecurityTestCase {

    private static final String TEST_PKG = "android.security.cts.bug_472701802_helper";
    private static final String TEST_APP = "BUG-472701802.apk";

    @Before
    public void setUp() throws Exception {
        uninstallPackage(getDevice(), TEST_PKG);
        installPackage(TEST_APP);
    }

    @After
    public void tearDown() throws Exception {
        uninstallPackage(getDevice(), TEST_PKG);
    }

    // ========================================================================
    // 1. PackageManager APIs
    // ========================================================================

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testIconIsCapped_getApplicationIcon() throws Exception {
        runDeviceTest("testIconIsCapped_getApplicationIcon");
    }

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testBannerIsCapped_getApplicationBanner() throws Exception {
        runDeviceTest("testBannerIsCapped_getApplicationBanner");
    }

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testLogoIsCapped_getApplicationLogo() throws Exception {
        runDeviceTest("testLogoIsCapped_getApplicationLogo");
    }

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testIconIsCapped_getActivityIcon() throws Exception {
        runDeviceTest("testIconIsCapped_getActivityIcon");
    }

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testBannerIsCapped_getActivityBanner() throws Exception {
        runDeviceTest("testBannerIsCapped_getActivityBanner");
    }

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testLogoIsCapped_getActivityLogo() throws Exception {
        runDeviceTest("testLogoIsCapped_getActivityLogo");
    }

    // ========================================================================
    // 2. PackageItemInfo (ApplicationInfo / ActivityInfo) APIs
    // ========================================================================

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testIconIsCapped_loadIcon() throws Exception {
        runDeviceTest("testIconIsCapped_loadIcon");
    }

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testIconIsCapped_loadUnbadgedIcon() throws Exception {
        runDeviceTest("testIconIsCapped_loadUnbadgedIcon");
    }

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testBannerIsCapped_loadBanner() throws Exception {
        runDeviceTest("testBannerIsCapped_loadBanner");
    }

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testLogoIsCapped_loadLogo() throws Exception {
        runDeviceTest("testLogoIsCapped_loadLogo");
    }

    // ========================================================================
    // 3. ResolveInfo APIs
    // ========================================================================

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testIconIsCapped_resolveInfoLoadIcon() throws Exception {
        runDeviceTest("testIconIsCapped_resolveInfoLoadIcon");
    }

    // ========================================================================
    // 4. LabeledIntent APIs
    // ========================================================================

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testIconIsCapped_labeledIntentLoadIcon() throws Exception {
        runDeviceTest("testIconIsCapped_labeledIntentLoadIcon");
    }

    // ========================================================================
    // 5. LauncherActivityInfo APIs
    // ========================================================================

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testIconIsCapped_launcherActivityInfoGetIcon() throws Exception {
        runDeviceTest("testIconIsCapped_launcherActivityInfoGetIcon");
    }

    // ========================================================================
    // 6. LauncherApps APIs
    // ========================================================================

    @AsbSecurityTest(cveBugId = 472701802)
    @Test
    public void testIconIsCapped_launcherAppsGetShortcutIcon() throws Exception {
        runDeviceTest("testIconIsCapped_launcherAppsGetShortcutIcon");
    }

    private void runDeviceTest(String methodName) throws Exception {
        runDeviceTests(TEST_PKG, TEST_PKG + ".IconCappingDeviceTest", methodName);
    }
}
