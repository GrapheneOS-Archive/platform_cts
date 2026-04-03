/*
 * Copyright (C) 2023 The Android Open Source Project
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

package android.content.pm.cts;

import static android.provider.DeviceConfig.NAMESPACE_PACKAGE_MANAGER_SERVICE;

import static com.google.common.truth.Truth.assertThat;

import android.app.Instrumentation;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.PackageManager.ApplicationInfoFlags;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.DeviceConfig;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

@AppModeFull
@RunWith(AndroidJUnit4.class)
public class InstallDontKillTest {
    private static final String TMP_PATH = "/data/local/tmp/cts/content/";
    private static final String SPLIT_APK_1 = TMP_PATH + "CtsPackageManagerTestCases_hdpi-v4.apk";
    private static final String SPLIT_APK_2 = TMP_PATH + "CtsPackageManagerTestCases_mdpi-v4.apk";
    private static final String BASE_SPLIT_NAME = "base.apk";
    private static final String SPLIT_NAME_1 = "split_config.hdpi.apk";
    private static final String SPLIT_NAME_2 = "split_config.mdpi.apk";
    private static final String PROPERTY_DEFERRED_NO_KILL_POST_DELETE_DELAY_MS_EXTENDED =
            "deferred_no_kill_post_delete_delay_ms_extended";
    private static final int WAIT_MILLIS = 5000;
    private static final int ADJUSTED_DELETE_DELAY_MILLIS = 9 * 1000;

    private static final String STUB_PACKAGE_APK = TMP_PATH + "CtsSyncAccountAccessStubs.apk";
    private static final String STUB_PACKAGE_SPLIT =
            TMP_PATH + "CtsSyncAccountAccessStubs_mdpi-v4.apk";
    private static final String STUB_PACKAGE_NAME = "com.android.cts.stub";

    private Context mContext;
    private String mPackageName;
    private String mOldPath;
    private String mPathAfterFirstSplitInstall;
    private String mPathAfterSecondSplitInstall;
    private String mDeleteDelayInDeviceConfig;
    private PackageManager mPackageManager;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setup() throws Exception {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        mContext = instrumentation.getContext();
        mPackageName = mContext.getPackageName();
        mDeleteDelayInDeviceConfig = getDeleteDelayInDeviceConfig();
        mPackageManager = mContext.getPackageManager();
        // Make sure we only fetch the latest ApplicationInfo
        PackageManager.disableApplicationInfoCache();

        mOldPath = mPackageManager.getApplicationInfo(
                mPackageName,  ApplicationInfoFlags.of(0)).getCodePath();
    }

    @After
    public void destroy() {
        // reset delete delay to the previous value
        setDeleteDelayInDeviceConfig(mDeleteDelayInDeviceConfig);
        assertThat(getDeleteDelayInDeviceConfig()).isEqualTo(mDeleteDelayInDeviceConfig);
    }

    @Test
    public void testDontKill_pathsNotDeletedAfterAdjustedDelay() throws Exception {
        setDeleteDelayInDeviceConfig(String.valueOf(ADJUSTED_DELETE_DELAY_MILLIS));
        installSplitsWithDontKill();
        // Wait a bit and check that the old paths are still there after some time
        Thread.sleep(WAIT_MILLIS);
        // Test that the old code paths are still accessible and new splits are linked back to them
        assertThat(new File(mOldPath, BASE_SPLIT_NAME).exists()).isTrue();
        assertThat(new File(mOldPath, SPLIT_NAME_1).exists()).isTrue();
        assertThat(new File(mOldPath, SPLIT_NAME_2).exists()).isTrue();
        assertThat(new File(mPathAfterFirstSplitInstall, BASE_SPLIT_NAME).exists()).isTrue();
        assertThat(new File(mPathAfterFirstSplitInstall, SPLIT_NAME_1).exists()).isTrue();
        assertThat(new File(mPathAfterFirstSplitInstall, SPLIT_NAME_2).exists()).isTrue();
        // Wait a bit longer and check that the old paths are deleted
        Thread.sleep(WAIT_MILLIS);
        assertThat(new File(mOldPath).exists()).isFalse();
        assertThat(new File(mPathAfterFirstSplitInstall).exists()).isFalse();
    }

    @Test
    public void testDontKill_oldPathsDeletedAfterFullUpdate() throws Exception {
        // For this test we must use a different package than the test package itself because it
        // involves the killing of the app.
        String oldPath = installBase(STUB_PACKAGE_NAME, STUB_PACKAGE_APK);
        String pathAfterSplitInstall =
                installSplitWithDontKill(STUB_PACKAGE_NAME, STUB_PACKAGE_SPLIT);
        // Test that the old code paths are still accessible and new splits are linked back to them
        assertThat(new File(oldPath).exists()).isTrue();
        assertThat(new File(pathAfterSplitInstall).exists()).isTrue();
        // Now update the app normally without DontKill
        String pathAfterFullUpdate = installBase(STUB_PACKAGE_NAME, STUB_PACKAGE_APK);
        assertThat(new File(pathAfterFullUpdate).exists()).isTrue();
        // Assert that old paths are deleted
        assertThat(new File(oldPath).exists()).isFalse();
        assertThat(new File(pathAfterSplitInstall).exists()).isFalse();
    }

    private void installSplitsWithDontKill() throws Exception {
        // Install a split for this test itself and check that the code path has changed
        mPathAfterFirstSplitInstall = installSplitWithDontKill(mPackageName, SPLIT_APK_1);
        assertThat(mPathAfterFirstSplitInstall).isNotEqualTo(mOldPath);
        // Do it again with another split
        mPathAfterSecondSplitInstall = installSplitWithDontKill(mPackageName, SPLIT_APK_2);
        assertThat(mPathAfterSecondSplitInstall).isNotEqualTo(mPathAfterFirstSplitInstall);
        // Test that the files in the new code path are accessible
        assertThat(new File(mPathAfterSecondSplitInstall, BASE_SPLIT_NAME).exists()).isTrue();
        assertThat(new File(mPathAfterSecondSplitInstall, SPLIT_NAME_1).exists()).isTrue();
        assertThat(new File(mPathAfterSecondSplitInstall, SPLIT_NAME_2).exists()).isTrue();
    }

    private String installBase(String packageName, String basePath)
            throws PackageManager.NameNotFoundException {
        assertThat(SystemUtil.runShellCommand(String.format("pm install %s", basePath)))
                .isEqualTo("Success\n");
        return mPackageManager
                .getApplicationInfo(packageName, ApplicationInfoFlags.of(0))
                .getCodePath();
    }

    private String installSplitWithDontKill(String packageName, String splitPath)
            throws PackageManager.NameNotFoundException {
        assertThat(
                        SystemUtil.runShellCommand(
                                String.format(
                                        "pm install -p %s --dont-kill %s", packageName, splitPath)))
                .isEqualTo("Success\n");
        return mPackageManager
                .getApplicationInfo(packageName, ApplicationInfoFlags.of(0))
                .getCodePath();
    }

    private String getDeleteDelayInDeviceConfig() {
        return SystemUtil.runWithShellPermissionIdentity(
                () -> DeviceConfig.getProperty(NAMESPACE_PACKAGE_MANAGER_SERVICE,
                        PROPERTY_DEFERRED_NO_KILL_POST_DELETE_DELAY_MS_EXTENDED));
    }
    private void setDeleteDelayInDeviceConfig(String delayMillisStr) {
        // reset default delay to the previous value
        SystemUtil.runWithShellPermissionIdentity(
                () -> DeviceConfig.setProperty(NAMESPACE_PACKAGE_MANAGER_SERVICE,
                        PROPERTY_DEFERRED_NO_KILL_POST_DELETE_DELAY_MS_EXTENDED,
                        delayMillisStr, /* makeDefault */ false));
    }
}
