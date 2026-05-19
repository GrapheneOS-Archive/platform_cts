/*
 * Copyright (C) 2019 The Android Open Source Project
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

package android.location.cts.fine;

import java.util.List;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.net.wifi.WifiManager;
import android.platform.test.annotations.AppModeFull;
import android.provider.Settings;
import android.test.AndroidTestCase;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.StaleObjectException;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.FeatureUtil;
import com.android.compatibility.common.util.PollingCheck;

import java.util.function.BooleanSupplier;

/** Tests if system settings app provides scanning settings. */
@AppModeFull(reason = "Test cases don't apply for Instant apps")
public class ScanningSettingsTest extends AndroidTestCase {
    private static final String TAG = "ScanningSettingsTest";

    private static final int TIMEOUT = 300_000; // 5 minutes
    private static final int POLLING_INTERVAL_MILLIS = 1000; // 1 seconds.
    private static final String SETTINGS_PACKAGE = "com.android.settings";

    private static final String LOCATION_SERVICES_PREFERENCE_TITLE_RES =
            "location_services_preference_title";
    private static final String WIFI_SCANNING_TITLE_RES =
            "location_scanning_wifi_always_scanning_title";
    private static final String BLUETOOTH_SCANNING_TITLE_RES =
            "location_scanning_bluetooth_always_scanning_title";

    private UiDevice mDevice;
    private Context mContext;
    private String mLauncherPackage;
    private PackageManager mPackageManager;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        // Can't use assumeTrue / assumeFalse because this is not a junit test, and so doesn't
        // support using these keywords to trigger assumption failure and skip test.
        if (FeatureUtil.isTV() || FeatureUtil.isAutomotive() || FeatureUtil.isWatch()) {
            // TV, auto, and watch do not support the setting options of WIFI scanning and Bluetooth
            // scanning
            return;
        }
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        mDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());

        mPackageManager = mContext.getPackageManager();
        final Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
        launcherIntent.addCategory(Intent.CATEGORY_HOME);
        mLauncherPackage =
                mPackageManager.resolveActivity(launcherIntent, PackageManager.MATCH_DEFAULT_ONLY)
                        .activityInfo
                        .packageName;
    }

    @CddTest(requirement = "7.4.2/C-2-1")
    public void testWifiScanningSettings() throws Exception {
        testScanningSettings(WIFI_SCANNING_TITLE_RES, () -> isWifiScanAlwaysAvailable());
    }

    @CddTest(requirement = "7.4.3/C-4-1")
    public void testBleScanningSettings() throws Exception {
        testScanningSettings(BLUETOOTH_SCANNING_TITLE_RES, () -> isBleScanAlwaysAvailable());
    }

    private void testScanningSettings(String prefTitleRes, BooleanSupplier condition)
            throws Exception {
        if (FeatureUtil.isTV()
                || FeatureUtil.isAutomotive()
                || FeatureUtil.isWatch()
                || FeatureUtil.isArc()) {
            return;
        }
        launchLocationServicesSettings();
        launchScanningSettingsFragment(prefTitleRes);

        final Resources res = mPackageManager.getResourcesForApplication(SETTINGS_PACKAGE);
        final int resId = res.getIdentifier(prefTitleRes, "string", SETTINGS_PACKAGE);
        final UiObject2 pref = mDevice.findObject(By.text(res.getString(resId)));

        final boolean checked = condition.getAsBoolean();

        // Click the preference to toggle the setting.
        pref.click();
        PollingCheck.check(
                "Scan Always Available wasn't toggled from " + checked + " to " + !checked,
                TIMEOUT,
                () -> !checked == condition.getAsBoolean());

        // Click the preference again to toggle the setting back.
        pref.click();
        PollingCheck.check(
                "Scan Always Available wasn't toggled from " + !checked + " to " + checked,
                TIMEOUT,
                () -> checked == condition.getAsBoolean());
    }

    private boolean isWifiScanAlwaysAvailable() {
        return mContext.getSystemService(WifiManager.class).isScanAlwaysAvailable();
    }

    private boolean isBleScanAlwaysAvailable() {
        return Settings.Global.getInt(
                        mContext.getContentResolver(), Settings.Global.BLE_SCAN_ALWAYS_AVAILABLE, 0)
                == 1;
    }

    private void launchLocationServicesSettings() {
        final Intent intent = new Intent(Settings.ACTION_LOCATION_SCANNING_SETTINGS);
        // Clear out any previous instances
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        mContext.startActivity(intent);

        // Wait for the app to appear
        mDevice.wait(Until.hasObject(By.pkg(SETTINGS_PACKAGE).depth(0)), TIMEOUT);
    }

    private void launchScanningSettingsFragment(String name)
            throws PackageManager.NameNotFoundException {
        final Resources res = mPackageManager.getResourcesForApplication(SETTINGS_PACKAGE);
        int resIdMenu = res.getIdentifier(name, "string", SETTINGS_PACKAGE);
        int resIdTitle =
                res.getIdentifier(
                        LOCATION_SERVICES_PREFERENCE_TITLE_RES, "string", SETTINGS_PACKAGE);
        UiObject2 pref = mDevice.findObject(By.text(res.getString(resIdMenu)));

        if (pref == null) {
            // Wait for the scrollable view to be fully attached and rendered
            UiObject2 targetScrollable =
                    mDevice.wait(
                            Until.findObject(
                                    By.scrollable(true)
                                            .hasDescendant(By.desc(res.getString(resIdTitle)))),
                            TIMEOUT);

            if (targetScrollable != null) {
                pref = attemptScroll(targetScrollable, res, resIdMenu);
            } else {
                // Fallback for multipane layouts: find all scrollable lists and try each
                List<UiObject2> scrollables =
                        mDevice.findObjects(By.scrollable(true).pkg(SETTINGS_PACKAGE));
                for (UiObject2 scrollable : scrollables) {
                    pref = attemptScroll(scrollable, res, resIdMenu);
                    if (pref != null) {
                        break;
                    }
                }
            }

            if (pref == null) {
                pref = mDevice.findObject(By.text(res.getString(resIdMenu)));
            }
        }

        if (pref == null) {
            fail("Could not find the scanning settings preference: " + name);
        }

        // Click the preference to show the Scanning fragment. The preference could be unclickable
        // initially. So keep retrying until it's finally clicked.
        //
        // The following code:
        // ```
        //   pref.wait(Until.clickable(true), TIMEOUT);
        // ```
        // couldn't detect the clickable state of the object unfortunately. We still need to do the
        // check-and-retry hack.
        int clickRetries = 5;
        do {
            try {
                if (pref != null) {
                    pref.click();
                }
            } catch (StaleObjectException exception) {
                pref = mDevice.findObject(By.text(res.getString(resIdMenu)));
            }
            clickRetries--;
        } while (clickRetries > 0
                && !mDevice.wait(
                        Until.hasObject(By.res("android:id/switch_widget")),
                        POLLING_INTERVAL_MILLIS));

        if (clickRetries == 0) {
            fail("Scanning fragment did not load after clicking preference.");
        }
    }

    private UiObject2 attemptScroll(UiObject2 scrollable, Resources res, int resIdMenu) {
        try {
            UiObject2 pref =
                    scrollable.scrollUntil(
                            Direction.DOWN, Until.findObject(By.text(res.getString(resIdMenu))));
            // Mitigate edge-to-edge mis-taps by pulling the element fully into view
            if (pref != null) {
                scrollable.scroll(Direction.DOWN, 0.2f);
                pref = mDevice.findObject(By.text(res.getString(resIdMenu)));
            }
            return pref;
        } catch (StaleObjectException exception) {
            return null;
        }
    }
}
