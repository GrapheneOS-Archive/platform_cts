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

package android.settings.cts;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.net.Uri;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.server.Flags;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.bedstead.nene.TestApis;
import com.android.compatibility.common.util.SystemUtil;
import com.android.compatibility.common.util.UiAutomatorUtils2;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tests for freezing background data and data saver toggles via sysconfig exemption. */
@RunWith(AndroidJUnit4.class)
public final class ImmutableBackgroundDataSaverTest {
    private static final String TAG = "ImmutableBackgroundDataSaverTest";
    private static final String SETTINGS_PACKAGE = "com.android.settings";
    private static final String METADATA_IMMUTABLE_BACKGROUND_DATA_SAVER_STRING =
            "com.android.settings.datausage.IMMUTABLE_BACKGROUND_DATA_SAVER_STRING";
    private static final long TIMEOUT_MS = 20_000L;

    private static final String[] SYSCONFIG_DIRS = {
        "/system/etc/sysconfig",
        "/system/etc/permissions",
        "/system_ext/etc/sysconfig",
        "/system_ext/etc/permissions",
        "/product/etc/sysconfig",
        "/product/etc/permissions",
        "/vendor/etc/sysconfig",
        "/vendor/etc/permissions",
        "/odm/etc/sysconfig",
        "/odm/etc/permissions",
        "/oem/etc/sysconfig",
        "/oem/etc/permissions"
    };

    private static final Pattern SYSCONFIG_PACKAGE_PATTERN =
            Pattern.compile("<immutable-background-and-data-saver\\s+[^>]*package=\"([^\"]+)\"");

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private UiDevice mDevice;
    private Context mContext;
    private PackageManager mPackageManager;

    @Before
    public void setUp() throws Exception {
        assumeFalse("Skipping test: not supported in Wear OS", SettingsTestUtils.isWatch());
        assumeFalse("Skipping test: not supported in AAOS", SettingsTestUtils.isAutomotive());
        assumeFalse("Skipping test: not supported in TV", SettingsTestUtils.isTelevision());
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mPackageManager = mContext.getPackageManager();
        mDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());

        TelephonyManager telephonyManager = mContext.getSystemService(TelephonyManager.class);
        assumeTrue(
                "Skipping test: device is not mobile data capable",
                telephonyManager != null && telephonyManager.isDataCapable());

        assumeTrue(
                "Skipping test: Settings application is not installed",
                isPackageInstalled(SETTINGS_PACKAGE));

        mDevice.wakeUp();
        mDevice.executeShellCommand("wm dismiss-keyguard");
        mDevice.executeShellCommand("am force-stop " + SETTINGS_PACKAGE);
        mDevice.pressHome();
        mDevice.waitForIdle();
    }

    @After
    public void tearDown() throws Exception {
        if (mDevice != null) {
            mDevice.executeShellCommand("am force-stop " + SETTINGS_PACKAGE);
            mDevice.pressHome();
            mDevice.waitForIdle();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMMUTABLE_BACKGROUND_DATA_AND_DATA_SAVER_TOGGLES)
    public void testImmutableBackgroundAndDataSaver_appDataUsageScreen() throws Exception {
        List<String> installedImmutablePackages = getInstalledImmutablePackages();
        assumeFalse(
                "Skipping test: no immutable background data packages installed on device",
                installedImmutablePackages.isEmpty());

        String backgroundDataTitle =
                getSettingsString("data_usage_app_restrict_background", "Background data");
        String unrestrictedDataTitle =
                getSettingsString("unrestricted_app_title", "Unrestricted mobile data usage");
        String unrestrictedDataFallbackTitle =
                getSettingsString("unrestricted_data_saver", "Unrestricted mobile data");
        String unrestrictedDataWifiOnlyTitle =
                getSettingsString(
                        "unrestricted_data_saver_wifi_only", "Unrestricted metered Wi-Fi data");

        for (String pkg : installedImmutablePackages) {
            Intent intent =
                    new Intent(
                            Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS,
                            Uri.parse("package:" + pkg));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            TestApis.activities().startActivity(intent);
            mDevice.waitForIdle();

            // Verify "Background data" switch is ON and DISABLED
            UiObject2 backgroundDataSwitch = findSwitchForPreference(backgroundDataTitle);
            assertNotNull(
                    "Background data switch not found for package: " + pkg, backgroundDataSwitch);
            assertTrue(
                    "Background data switch should be checked (ON) for package: " + pkg,
                    backgroundDataSwitch.isChecked());
            assertFalse(
                    "Background data switch should be disabled for package: " + pkg,
                    backgroundDataSwitch.isEnabled());

            // Verify "Unrestricted mobile data usage" switch is ON and DISABLED
            UiObject2 unrestrictedDataSwitch = findSwitchForPreference(unrestrictedDataTitle);
            if (unrestrictedDataSwitch == null) {
                unrestrictedDataSwitch = findSwitchForPreference(unrestrictedDataFallbackTitle);
            }
            if (unrestrictedDataSwitch == null) {
                unrestrictedDataSwitch = findSwitchForPreference(unrestrictedDataWifiOnlyTitle);
            }
            assertNotNull(
                    "Unrestricted data switch not found for package: " + pkg,
                    unrestrictedDataSwitch);
            assertTrue(
                    "Unrestricted data switch should be checked (ON) for package: " + pkg,
                    unrestrictedDataSwitch.isChecked());
            assertFalse(
                    "Unrestricted data switch should be disabled for package: " + pkg,
                    unrestrictedDataSwitch.isEnabled());

            // Verify App-Provided Footer if metadata is present in the app's manifest
            String expectedFooter = getAppProvidedFooterString(pkg);
            if (expectedFooter != null) {
                UiObject2 footerObj = findTextWithScrolling(expectedFooter);
                assertNotNull(
                        "Expected app-provided footer not displayed for package: "
                                + pkg
                                + " [Expected: "
                                + expectedFooter
                                + "]",
                        footerObj);
            }

            mDevice.executeShellCommand("am force-stop " + SETTINGS_PACKAGE);
            mDevice.pressHome();
            mDevice.waitForIdle();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMMUTABLE_BACKGROUND_DATA_AND_DATA_SAVER_TOGGLES)
    public void testImmutableBackgroundAndDataSaver_specialAppAccessScreen() throws Exception {
        List<String> installedImmutablePackages = getInstalledImmutablePackages();
        assumeFalse(
                "Skipping test: no immutable background data packages installed on device",
                installedImmutablePackages.isEmpty());

        Intent specialAccessIntent = new Intent("android.settings.SPECIAL_ACCESS_SETTINGS");
        specialAccessIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        List<ResolveInfo> resolveInfos =
                mPackageManager.queryIntentActivities(
                        specialAccessIntent, PackageManager.MATCH_DEFAULT_ONLY);
        assumeFalse(
                "Skipping test: SPECIAL_ACCESS_SETTINGS intent cannot be resolved",
                resolveInfos.isEmpty());

        TestApis.activities().startActivity(specialAccessIntent);

        String unrestrictedDataMenuTitle =
                getSettingsString("unrestricted_data_saver", "Unrestricted mobile data");
        UiObject2 unrestrictedDataPref = findTextWithScrolling(unrestrictedDataMenuTitle);
        if (unrestrictedDataPref == null) {
            String unrestrictedDataFallback =
                    getSettingsString("unrestricted_app_title", "Unrestricted mobile data usage");
            unrestrictedDataPref = findTextWithScrolling(unrestrictedDataFallback);
        }
        if (unrestrictedDataPref == null) {
            String unrestrictedDataWifiFallback =
                    getSettingsString(
                            "unrestricted_data_saver_wifi_only", "Unrestricted metered Wi-Fi data");
            unrestrictedDataPref = findTextWithScrolling(unrestrictedDataWifiFallback);
        }
        assumeFalse(
                "Skipping test: Unrestricted data item not found under Special App Access",
                unrestrictedDataPref == null);

        unrestrictedDataPref.click();
        mDevice.waitForIdle();
        SystemClock.sleep(1000);

        // Reveal system apps from overflow menu if available
        showSystemAppsIfOptionPresent();

        for (String pkg : installedImmutablePackages) {
            ApplicationInfo appInfo = mPackageManager.getApplicationInfo(pkg, 0);
            String appLabel = mPackageManager.getApplicationLabel(appInfo).toString();

            UiObject2 switchObj = findSwitchForPreference(appLabel);
            assertNotNull(
                    "Special access switch not found for package: " + pkg + " (" + appLabel + ")",
                    switchObj);
            assertTrue(
                    "Special access switch should be checked (ON) for package: " + pkg,
                    switchObj.isChecked());
            assertFalse(
                    "Special access switch should be disabled for package: " + pkg,
                    switchObj.isEnabled());
        }
    }

    private List<String> getInstalledImmutablePackages() {
        Set<String> immutablePackages = new LinkedHashSet<>();

        // First attempt to query sysconfig entries across partitions via shell
        for (String dirPath : SYSCONFIG_DIRS) {
            try {
                String output =
                        SystemUtil.runShellCommand(
                                "sh -c 'if [ -d \""
                                        + dirPath
                                        + "\" ]; then grep -rh"
                                        + " \"<immutable-background-and-data-saver\" \""
                                        + dirPath
                                        + "\" 2>/dev/null; fi'");
                if (!TextUtils.isEmpty(output)) {
                    Matcher matcher = SYSCONFIG_PACKAGE_PATTERN.matcher(output);
                    while (matcher.find()) {
                        immutablePackages.add(matcher.group(1));
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Error querying sysconfig via shell for dir: " + dirPath, e);
            }
        }

        // Fallback to direct XML file inspection if shell returned empty
        if (immutablePackages.isEmpty()) {
            for (String dirPath : SYSCONFIG_DIRS) {
                File dir = new File(dirPath);
                if (!dir.exists() || !dir.isDirectory()) {
                    continue;
                }
                File[] files = dir.listFiles((d, name) -> name.endsWith(".xml"));
                if (files == null) {
                    continue;
                }
                for (File file : files) {
                    try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            Matcher matcher = SYSCONFIG_PACKAGE_PATTERN.matcher(line);
                            if (matcher.find()) {
                                immutablePackages.add(matcher.group(1));
                            }
                        }
                    } catch (Exception e) {
                        Log.d(TAG, "Failed to read sysconfig XML file: " + file.getPath(), e);
                    }
                }
            }
        }

        Log.i(TAG, "Discovered immutable packages from sysconfig: " + immutablePackages);
        List<String> installedList = new ArrayList<>();
        for (String pkg : immutablePackages) {
            if (isPackageInstalled(pkg)) {
                installedList.add(pkg);
            }
        }
        Log.i(TAG, "Final installed immutable packages: " + installedList);
        return installedList;
    }

    private boolean isPackageInstalled(String packageName) {
        try {
            mPackageManager.getPackageInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            Log.w(TAG, "Package not found on device: " + packageName);
            return false;
        }
    }

    private String getSettingsString(String resName, String defaultValue) {
        try {
            Resources res = mPackageManager.getResourcesForApplication(SETTINGS_PACKAGE);
            int resId = res.getIdentifier(resName, "string", SETTINGS_PACKAGE);
            if (resId != 0) {
                return res.getString(resId);
            }
        } catch (Exception e) {
            Log.d(TAG, "Failed to get settings string for: " + resName, e);
        }
        return defaultValue;
    }

    private String getSystemString(String resName, String defaultValue) {
        try {
            Resources res = Resources.getSystem();
            int resId = res.getIdentifier(resName, "string", "android");
            if (resId != 0) {
                return res.getString(resId);
            }
        } catch (Exception e) {
            Log.d(TAG, "Failed to get system string for: " + resName, e);
        }
        return defaultValue;
    }

    private String getAppProvidedFooterString(String packageName) {
        try {
            ApplicationInfo appInfo =
                    mPackageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA);
            if (appInfo != null && appInfo.metaData != null) {
                int resId =
                        appInfo.metaData.getInt(METADATA_IMMUTABLE_BACKGROUND_DATA_SAVER_STRING, 0);
                if (resId != 0) {
                    Resources res = mPackageManager.getResourcesForApplication(packageName);
                    return res.getString(resId);
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "Failed to load exempt string for: " + packageName, e);
        }
        return null;
    }

    private UiObject2 findSwitchForPreference(String preferenceTitle) {
        UiObject2 titleObj = findTextWithScrolling(preferenceTitle);
        if (titleObj == null) {
            return null;
        }

        // Search the parent hierarchy for the corresponding switch widget,
        // but stop before traversing past the individual preference item into the list container.
        UiObject2 current = titleObj.getParent();
        for (int i = 0; i < 5 && current != null; i++) {
            String className = current.getClassName();
            if (className != null
                    && (className.contains("RecyclerView") || className.contains("ListView"))) {
                break;
            }
            UiObject2 switchWidget = current.findObject(By.checkable(true));
            if (switchWidget != null) {
                return switchWidget;
            }
            switchWidget = current.findObject(By.clazz("android.widget.Switch"));
            if (switchWidget != null) {
                return switchWidget;
            }
            switchWidget = current.findObject(By.clazz("android.widget.CompoundButton"));
            if (switchWidget != null) {
                return switchWidget;
            }
            switchWidget = current.findObject(By.clazz("androidx.appcompat.widget.SwitchCompat"));
            if (switchWidget != null) {
                return switchWidget;
            }
            switchWidget = current.findObject(By.res("android", "switch_widget"));
            if (switchWidget != null) {
                return switchWidget;
            }
            switchWidget = current.findObject(By.res(SETTINGS_PACKAGE, "switch_widget"));
            if (switchWidget != null) {
                return switchWidget;
            }
            switchWidget = current.findObject(By.res(SETTINGS_PACKAGE, "switchWidget"));
            if (switchWidget != null) {
                return switchWidget;
            }
            current = current.getParent();
        }
        return null;
    }

    private UiObject2 findTextWithScrolling(String targetText) {
        // Check if already visible on screen without scrolling
        try {
            UiObject2 obj = mDevice.wait(Until.findObject(By.text(targetText)), 1000L);
            if (obj != null) {
                return obj;
            }
        } catch (Exception e) {
            Log.d(TAG, "Initial check failed for: " + targetText, e);
        }

        // Primary scrolling mechanism via standard CTS UiAutomatorUtils2
        try {
            UiObject2 obj = UiAutomatorUtils2.waitFindObjectOrNull(By.text(targetText), TIMEOUT_MS);
            if (obj != null) {
                return obj;
            }
            obj = UiAutomatorUtils2.waitFindObjectOrNull(By.textContains(targetText), 2000L);
            if (obj != null) {
                return obj;
            }
        } catch (Exception e) {
            Log.d(TAG, "UiAutomatorUtils2 scrolling failed for: " + targetText, e);
        }

        // Fallback: direct scroll on scrollable containers
        try {
            List<UiObject2> scrollables = mDevice.findObjects(By.scrollable(true));
            for (UiObject2 scrollable : scrollables) {
                try {
                    scrollable.setGestureMarginPercentage(0.1f);
                    scrollable.scrollUntil(Direction.DOWN, Until.findObject(By.text(targetText)));
                    UiObject2 obj = mDevice.findObject(By.text(targetText));
                    if (obj != null) {
                        return obj;
                    }
                } catch (Exception e) {
                    Log.d(TAG, "Individual scrollable swipe failed for: " + targetText, e);
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "Container scrolling failed for: " + targetText, e);
        }

        return null;
    }

    private void showSystemAppsIfOptionPresent() {
        try {
            String overflowDesc =
                    getSystemString("action_menu_overflow_description", "More options");
            UiObject2 moreOptions = mDevice.wait(Until.findObject(By.desc(overflowDesc)), 3000L);
            if (moreOptions == null) {
                moreOptions = mDevice.wait(Until.findObject(By.desc("More options")), 2000L);
            }
            if (moreOptions != null) {
                moreOptions.click();
                mDevice.waitForIdle();
                String showSystemText = getSettingsString("menu_show_system", "Show system");
                UiObject2 showSystemItem =
                        mDevice.wait(Until.findObject(By.text(showSystemText)), 3000L);
                if (showSystemItem == null) {
                    showSystemItem = mDevice.wait(Until.findObject(By.text("Show system")), 2000L);
                }
                if (showSystemItem != null) {
                    showSystemItem.click();
                    mDevice.waitForIdle();
                    SystemClock.sleep(3000);
                    mDevice.waitForIdle();
                } else {
                    mDevice.pressBack();
                    mDevice.waitForIdle();
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "Optional show system menu operation failed or not present", e);
        }
    }
}
