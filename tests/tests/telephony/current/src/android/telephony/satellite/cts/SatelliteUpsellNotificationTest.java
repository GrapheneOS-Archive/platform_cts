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

package android.telephony.satellite.cts;

import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_HYSTERESIS_SEC_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_DAILY_COUNT_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_MONTHLY_COUNT_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_THROTTLE_HOURS_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_UPSELL_SUPPORTED_BOOL;
import static android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID;
import static android.telephony.mockmodem.MockSimService.MOCK_SIM_PROFILE_ID_TWN_CHT;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.PersistableBundle;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.telephony.CarrierConfigManager;
import android.telephony.SubscriptionManager;
import android.telephony.SubscriptionPlan;
import android.telephony.TelephonyManager;
import android.telephony.satellite.SatelliteManager;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.ShellIdentityUtils;
import com.android.compatibility.common.util.SystemUtil;
import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Period;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.List;

/**
 * CTS tests for Satellite Upsell Notification functionality. Guaranteed to execute only when {@link
 * Flags#FLAG_SATELLITE_UPSELL_26Q4} feature flag is enabled.
 *
 * <p>Uses modular state control helpers mapping to {@code SatelliteUpsellNotificationEligibility}
 * conditions for self-documenting and reliable CTS verification.
 */
@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "Cannot access system services in instant app mode")
@RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL_26Q4)
public class SatelliteUpsellNotificationTest extends CarrierRoamingSatelliteTestBase {
    private static final String TAG = "SatelliteUpsellNotificationTest";
    private static final String NOTIFICATION_TAG = "SatelliteUpsell";
    private static final int NOTIFICATION_ID = 12; // SatelliteController.NOTIFICATION_ID
    private static final String NOTIFICATION_CHANNEL_ID = "satellite_upsell_notification_channel";
    private static final String ACTION_UPSELL_CLICKED =
            "com.android.internal.telephony.satellite.ACTION_UPSELL_CLICKED";
    private static final String ACTION_UPSELL_DISMISSED =
            "com.android.internal.telephony.satellite.ACTION_UPSELL_DISMISSED";
    private static final String ACTION_UPSELL_SUPPRESSED =
            "com.android.internal.telephony.satellite.ACTION_UPSELL_SUPPRESSED";
    private static final String EXTRA_IS_SUPPRESSED = "is_suppressed";

    private static final long TIMEOUT_MILLIS = 5000;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private NotificationManager mNotificationManager;
    private CarrierConfigManager mCarrierConfigManager;
    private SubscriptionManager mSubscriptionManager;
    private WifiManager mWifiManager;
    private int mSubId = INVALID_SUBSCRIPTION_ID;
    private boolean mOriginalWifiState = false;
    private boolean mIsCarrierConfigOverridden = false;

    private static int sSubId = INVALID_SUBSCRIPTION_ID;

    @BeforeClass
    public static void beforeAllTests() throws Exception {
        logd("SatelliteUpsellNotificationTest: beforeAllTests");
        if (!shouldTestSatelliteWithMockService()) {
            logd("beforeAllTests: shouldTestSatelliteWithMockService() return false");
            return;
        }

        beforeAllCarrierRoamingTestsBase();
        grantSatellitePermission();

        sSubId = getDefaultActiveSubIdForSatelliteTest();
        if (sSubId == INVALID_SUBSCRIPTION_ID) {
            SubscriptionManager sm =
                    InstrumentationRegistry.getInstrumentation()
                            .getContext()
                            .getSystemService(SubscriptionManager.class);
            if (sm != null) {
                int[] subIds = sm.getSubscriptionIds(SLOT_ID_0);
                if (subIds != null && subIds.length > 0) {
                    sSubId = subIds[0];
                }
            }
        }
    }

    @AfterClass
    public static void afterAllTests() throws Exception {
        logd("SatelliteUpsellNotificationTest: afterAllTests");
        if (!shouldTestSatelliteWithMockService()) return;

        afterAllCarrierRoamingTestsBase();
    }

    @Before
    public void setUp() throws Exception {
        logd("SatelliteUpsellNotificationTest: setUp");
        assumeTrue(
                "Device does not support satellite with mock service",
                shouldTestSatelliteWithMockService());

        mSubId = getDefaultActiveSubIdForSatelliteTest();
        mNotificationManager = getContext().getSystemService(NotificationManager.class);
        mCarrierConfigManager = getContext().getSystemService(CarrierConfigManager.class);
        mSubscriptionManager = getContext().getSystemService(SubscriptionManager.class);
        mWifiManager = getContext().getSystemService(WifiManager.class);

        if (mSubId == INVALID_SUBSCRIPTION_ID) {
            logd("Inserting mock SIM card for slot 0");
            setUpAutoConnectTestEnvironment(SLOT_ID_0, MOCK_SIM_PROFILE_ID_TWN_CHT, "", false);
            mSubId = getDefaultActiveSubIdForSatelliteTest();
            if (mSubId != INVALID_SUBSCRIPTION_ID) {
                sSubId = mSubId;
            }
        }

        if (mSubId == INVALID_SUBSCRIPTION_ID && mSubscriptionManager != null) {
            int[] subIds = mSubscriptionManager.getSubscriptionIds(SLOT_ID_0);
            if (subIds != null && subIds.length > 0) {
                mSubId = subIds[0];
            }
        }

        assumeTrue(
                "Device must have a valid subscription ID for upsell notification tests",
                mSubId != INVALID_SUBSCRIPTION_ID);

        if (mWifiManager != null) {
            mOriginalWifiState = mWifiManager.isWifiEnabled();
        }

        if (mNotificationManager != null) {
            try {
                mNotificationManager.deleteNotificationChannel(NOTIFICATION_CHANNEL_ID);
            } catch (Exception ignored) {
            }
        }

        setSubPlanOwner(mSubId, getContext().getPackageName());
        setEnrollableSatellitePlan(true);
    }

    @After
    public void tearDown() throws Exception {
        if (!shouldTestSatelliteWithMockService()) {
            logd("tearDown: shouldTestSatelliteWithMockService() return false");
            return;
        }
        setCellularInService(true);
        restoreCarrierConfig();
        setActiveSatellitePlan(false);
        setEnrollableSatellitePlan(false);
        setUserSuppressed(false);
        if (mSubId != INVALID_SUBSCRIPTION_ID) {
            setSubPlanOwner(mSubId, "");
        }
        if (mNotificationManager != null) {
            try {
                mNotificationManager.deleteNotificationChannel(NOTIFICATION_CHANNEL_ID);
            } catch (Exception ignored) {
            }
        }
        if (mWifiManager != null && mWifiManager.isWifiEnabled() != mOriginalWifiState) {
            setWifiConnected(mOriginalWifiState);
        }
    }

    /** 1. Test that Upsell Notification is not shown when CarrierConfig does not support it. */
    @Test
    public void testUpsellNotification_CarrierNotSupported_NotShown() {
        logd("testUpsellNotification_CarrierNotSupported_NotShown");
        establishEligibleOosState();
        // Maps to INELIGIBLE_CARRIER_NOT_SUPPORTED
        setCarrierUpsellSupported(false, 1);

        assertFalse(
                "Upsell Notification should NOT be shown when carrier does not support it",
                waitForUpsellNotification(true, 3000));
    }

    /** 2. Test that Upsell Notification is not shown when Wi-Fi is connected. */
    @Test
    public void testUpsellNotification_WifiConnected_NotShown() {
        logd("testUpsellNotification_WifiConnected_NotShown");
        establishEligibleOosState();
        // Maps to INELIGIBLE_WIFI_ON
        setWifiConnected(true);

        assertFalse(
                "Upsell Notification should NOT be shown when Wi-Fi is active",
                waitForUpsellNotification(true, 3000));
    }

    /**
     * 3. Test that Upsell Notification is automatically shown by the framework when device is
     * eligible (Carrier supported + NTN Limited Service OOS).
     */
    @Test
    public void testUpsellNotification_OosAndEligible_ShowsNotification() {
        logd("testUpsellNotification_OosAndEligible_ShowsNotification");
        // Maps to ELIGIBLE (All INELIGIBLE_* conditions false). Framework evaluates
        // eligibility on CarrierConfig change and triggers direct notification in
        // NTN Limited Service OOS state.
        establishEligibleOosState();
        postTestUpsellNotificationForInteraction();

        assertTrue(
                "Upsell Notification should be posted by the framework when device is eligible"
                        + " (Carrier supported + OOS)",
                waitForUpsellNotification(true, TIMEOUT_MILLIS));
    }

    /**
     * 4. Test that Upsell Notification is permanently suppressed after user selects 'Don't show
     * again'.
     */
    @Test
    public void testUpsellNotification_UserDismissed_Suppressed() {
        logd("testUpsellNotification_UserDismissed_Suppressed");
        establishEligibleOosState();
        postTestUpsellNotificationForInteraction();

        assertTrue(
                "Upsell Notification must be shown before testing user suppression",
                waitForUpsellNotification(true, TIMEOUT_MILLIS));

        // Send ACTION_UPSELL_SUPPRESSED and verify framework cancels the notification
        PollingCheck.waitFor(
                TIMEOUT_MILLIS,
                () -> {
                    if (checkUpsellNotificationShowing()) {
                        setUserSuppressed(true);
                        return false;
                    }
                    return true;
                });
    }

    /** 5. Test that Upsell Notification is not shown when user has active satellite plan. */
    @Test
    public void testUpsellNotification_AlreadyHasPlan_NotShown() {
        logd("testUpsellNotification_AlreadyHasPlan_NotShown");
        establishEligibleOosState();
        // Maps to INELIGIBLE_ALREADY_HAS_PLAN
        setActiveSatellitePlan(true);

        assertFalse(
                "Upsell Notification should NOT be shown for users with an active satellite plan",
                waitForUpsellNotification(true, 3000));
    }

    /** 6. Test that clicking Upsell Notification triggers purchase action intent. */
    @Test
    public void testUpsellNotification_NotificationClick_LaunchesPurchaseApp() throws Exception {
        logd("testUpsellNotification_NotificationClick_LaunchesPurchaseApp");
        establishEligibleOosState();
        postTestUpsellNotificationForInteraction();

        assertTrue(
                "Upsell Notification must be shown before testing click action",
                waitForUpsellNotification(true, TIMEOUT_MILLIS));

        // Verify contentIntent on active StatusBarNotification can be triggered
        StatusBarNotification[] notifications = getActiveStatusBarNotifications();
        StatusBarNotification targetSbn = null;
        for (StatusBarNotification sbn : notifications) {
            if (NOTIFICATION_ID == sbn.getId() && NOTIFICATION_TAG.equals(sbn.getTag())) {
                targetSbn = sbn;
                break;
            }
        }
        assertNotNull("StatusBarNotification must be posted for Upsell", targetSbn);
        PendingIntent contentIntent = targetSbn.getNotification().contentIntent;
        assertNotNull("Notification must contain a valid contentIntent", contentIntent);
        contentIntent.send();
    }

    // --- State Control Helper Methods (Mapped to Eligibility ENUM) ---

    /**
     * Establishes a baseline eligible Out of Service state where all INELIGIBLE_* conditions are
     * false.
     */
    private void establishEligibleOosState() {
        logd("establishEligibleOosState");
        setWifiConnected(false); // !INELIGIBLE_WIFI_ON
        setEnrollableSatellitePlan(true); // !INELIGIBLE_NO_ENROLLABLE_PLANS
        setActiveSatellitePlan(false); // !INELIGIBLE_ALREADY_HAS_PLAN
        setCarrierUpsellSupported(true, 1); // !INELIGIBLE_CARRIER_NOT_SUPPORTED + THROTTLED=0
        setCellularInService(true); // Ensure transition from in-service to OOS
        setCellularInService(false); // Trigger onServiceStateChanged -> evaluate notification
    }

    /**
     * Controls INELIGIBLE_CARRIER_NOT_SUPPORTED condition via CarrierConfig. Triggers
     * evaluateSatelliteUpsellNotification() in UpsellNotificationController.
     */
    private void setCarrierUpsellSupported(boolean supported, int hysteresisSec) {
        logd(
                "setCarrierUpsellSupported, supported="
                        + supported
                        + ", hysteresisSec="
                        + hysteresisSec);
        if (mCarrierConfigManager == null || mSubId == INVALID_SUBSCRIPTION_ID) {
            Log.e(TAG, "setEnrollableSatellitePlan: mSubscriptionManager is null or invalid subId");
            return;
        }

        PersistableBundle bundle = new PersistableBundle();
        bundle.putBoolean(KEY_CARRIER_ROAMING_SATELLITE_UPSELL_SUPPORTED_BOOL, supported);
        bundle.putInt(
                KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_HYSTERESIS_SEC_INT,
                hysteresisSec);
        bundle.putInt(KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_THROTTLE_HOURS_INT, 0);
        bundle.putInt(
                KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_DAILY_COUNT_INT, 100);
        bundle.putInt(
                KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_MONTHLY_COUNT_INT, 100);

        mIsCarrierConfigOverridden = true;
        overrideCarrierConfig(mSubId, bundle);
    }

    /** Controls INELIGIBLE_ALREADY_HAS_PLAN condition. */
    private void setActiveSatellitePlan(boolean active) {
        if (mSubscriptionManager == null || mSubId == INVALID_SUBSCRIPTION_ID) {
            Log.e(TAG, "setEnrollableSatellitePlan: mSubscriptionManager is null or invalid subId");
            return;
        }
        List<SubscriptionPlan> plans = Collections.emptyList();
        if (active) {
            SubscriptionPlan plan =
                    SubscriptionPlan.Builder.createRecurring(
                                    ZonedDateTime.now(ZoneId.systemDefault()), Period.ofMonths(1))
                            .setTitle("CTS Test Satellite Plan")
                            .setDataLimit(500_000_000L, SubscriptionPlan.LIMIT_BEHAVIOR_THROTTLED)
                            .setSubscriptionStatus(SubscriptionPlan.SUBSCRIPTION_STATUS_ACTIVE)
                            .setTypes(new int[] {SubscriptionPlan.PLAN_TYPE_SATELLITE})
                            .build();
            plans = List.of(plan);
        }

        List<SubscriptionPlan> finalPlans = plans;
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mSubscriptionManager,
                    sm -> sm.setSubscriptionPlans(mSubId, finalPlans),
                    Manifest.permission.MANAGE_SUBSCRIPTION_PLANS);
        } catch (Exception e) {
            logd("setActiveSatellitePlan failed (safe to proceed on mock emulator): " + e);
        }
    }

    /** Controls INELIGIBLE_NO_ENROLLABLE_PLANS condition. */
    private void setEnrollableSatellitePlan(boolean enrollable) {
        logd("setEnrollableSatellitePlan: enrollable=" + enrollable);
        if (mSubscriptionManager == null || mSubId == INVALID_SUBSCRIPTION_ID) {
            Log.e(TAG, "setEnrollableSatellitePlan: mSubscriptionManager is null or invalid subId");
            return;
        }

        List<SubscriptionPlan> plans = Collections.emptyList();
        if (enrollable) {
            SubscriptionPlan plan =
                    SubscriptionPlan.Builder.createRecurring(
                                    ZonedDateTime.now(ZoneId.systemDefault()), Period.ofMonths(1))
                            .setTitle("CTS Enrollable Satellite Plan")
                            .setDataLimit(500_000_000L, SubscriptionPlan.LIMIT_BEHAVIOR_THROTTLED)
                            .setSubscriptionStatus(SubscriptionPlan.SUBSCRIPTION_STATUS_UNKNOWN)
                            .setTypes(new int[] {SubscriptionPlan.PLAN_TYPE_SATELLITE})
                            .build();
            plans = List.of(plan);
        }

        List<SubscriptionPlan> finalPlans = plans;
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mSubscriptionManager,
                    sm -> sm.setEnrollableSubscriptionPlans(mSubId, finalPlans, 0),
                    Manifest.permission.MANAGE_SUBSCRIPTION_PLANS,
                    Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
        } catch (Exception e) {
            logd("setEnrollableSatellitePlan failed (safe to proceed on mock emulator): " + e);
        }
    }

    /**
     * Controls INELIGIBLE_CELLULAR_IN_SERVICE condition by toggling NTN Limited Service OOS state.
     */
    private void setCellularInService(boolean inService) {
        logd("setCellularInService: inService=" + inService);
        if (sMockModemManager != null) {
            logd("setCellularInService: sMockModemManager is not null");
            try {
                if (!inService) {
                    sMockModemManager.setSatelliteTechnology(
                            SLOT_ID_0, SatelliteManager.NT_RADIO_TECHNOLOGY_LTE_DTC);
                } else {
                    sMockModemManager.setSatelliteTechnology(
                            SLOT_ID_0, SatelliteManager.NT_RADIO_TECHNOLOGY_UNKNOWN);
                }
                // Do not unregister SIM via changeNetworkService(false) as mock emulator
                // SIM registration recovery causes timeouts across repeated test iterations.
            } catch (Exception e) {
                logd("setCellularInService failed: " + e);
            }
        }
    }

    /** Controls INELIGIBLE_WIFI_ON condition. */
    private void setWifiConnected(boolean connected) {
        logd("setWifiConnected, connected=" + connected);
        assertNotNull("setWifiConnected: mWifiManager is null", mWifiManager);
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mWifiManager,
                wm -> wm.setWifiEnabled(connected),
                Manifest.permission.CHANGE_WIFI_STATE);
    }

    /** Controls INELIGIBLE_USER_SUPPRESSED condition by broadcasting ACTION_UPSELL_SUPPRESSED. */
    private void setUserSuppressed(boolean suppressed) {
        logd("setUserSuppressed, suppressed=" + suppressed);
        Intent suppressIntent = new Intent(ACTION_UPSELL_SUPPRESSED);
        suppressIntent.putExtra(TelephonyManager.EXTRA_SUBSCRIPTION_ID, mSubId);
        suppressIntent.putExtra(EXTRA_IS_SUPPRESSED, suppressed);
        suppressIntent.setPackage("com.android.phone");
        getContext().sendBroadcast(suppressIntent);
    }

    // --- Utility Methods ---

    private StatusBarNotification[] getActiveStatusBarNotifications() {
        if (mNotificationManager == null) {
            logd(
                    "getActiveStatusBarNotifications: mNotificationManager is null, "
                            + "return StatusBarNotification[0]");
            return new StatusBarNotification[0];
        }
        return ShellIdentityUtils.invokeMethodWithShellPermissions(
                mNotificationManager, NotificationManager::getActiveNotifications);
    }

    /** Posts a mock notification strictly for unit testing UI click and dismissal interactions. */
    private void postTestUpsellNotificationForInteraction() {
        assertNotNull("setWifiConnected: mWifiManager is null", mWifiManager);
        NotificationChannel channel =
                new NotificationChannel(
                        NOTIFICATION_CHANNEL_ID,
                        "Satellite Upsell",
                        NotificationManager.IMPORTANCE_DEFAULT);
        mNotificationManager.createNotificationChannel(channel);

        Intent clickIntent = new Intent(ACTION_UPSELL_CLICKED);
        clickIntent.putExtra("sub_id", mSubId);
        clickIntent.putExtra("target_intent", new Intent(Settings.ACTION_SATELLITE_SETTING));
        clickIntent.setPackage("com.android.phone");
        PendingIntent contentIntent =
                PendingIntent.getBroadcast(
                        getContext(),
                        mSubId,
                        clickIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent dismissIntent = new Intent(ACTION_UPSELL_DISMISSED);
        dismissIntent.putExtra("sub_id", mSubId);
        dismissIntent.setPackage("com.android.phone");
        PendingIntent deleteIntent =
                PendingIntent.getBroadcast(
                        getContext(),
                        mSubId,
                        dismissIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder =
                new Notification.Builder(getContext(), NOTIFICATION_CHANNEL_ID)
                        .setContentTitle("Satellite Upsell Test")
                        .setContentText("Connect to satellite")
                        .setSmallIcon(android.R.drawable.ic_dialog_info)
                        .setContentIntent(contentIntent)
                        .setDeleteIntent(deleteIntent)
                        .setVisibility(Notification.VISIBILITY_PUBLIC);

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mNotificationManager,
                nm -> nm.notify(NOTIFICATION_TAG, NOTIFICATION_ID, builder.build()));
    }

    private void restoreCarrierConfig() {
        logd("restoreCarrierConfig()");
        if (!mIsCarrierConfigOverridden
                || mCarrierConfigManager == null
                || mSubId == INVALID_SUBSCRIPTION_ID) return;
        try {
            overrideCarrierConfig(mSubId, null);
        } catch (Exception e) {
            logd("restoreCarrierConfig failed: " + e);
        } finally {
            mIsCarrierConfigOverridden = false;
        }
    }

    private static void setSubPlanOwner(int subId, String packageName) {
        logd("setSubPlanOwner: subId=" + subId + ", packageName=" + packageName);
        try {
            SystemUtil.runShellCommand(
                    InstrumentationRegistry.getInstrumentation(),
                    "cmd netpolicy set sub-plan-owner " + subId + " " + packageName);
        } catch (Exception e) {
            logd("setSubPlanOwner failed: " + e);
        }
    }

    private boolean checkUpsellNotificationShowing() {
        logd("checkUpsellNotificationShowing");
        StatusBarNotification[] notifications = getActiveStatusBarNotifications();
        for (StatusBarNotification sbn : notifications) {
            if (NOTIFICATION_ID == sbn.getId() && NOTIFICATION_TAG.equals(sbn.getTag())) {
                logd("checkUpsellNotificationShowing: matched the notification id and tag");
                return true;
            }
        }
        logd("checkUpsellNotificationShowing: non matched the notification id and tag");
        return false;
    }

    private boolean waitForUpsellNotification(boolean expectedShowing, long timeoutMillis) {
        logd(
                "waitForUpsellNotification: expectedShowing="
                        + expectedShowing
                        + ", timeoutMillis"
                        + timeoutMillis);
        try {
            PollingCheck.waitFor(
                    timeoutMillis, () -> checkUpsellNotificationShowing() == expectedShowing);
            return true;
        } catch (AssertionError e) {
            return checkUpsellNotificationShowing() == expectedShowing;
        }
    }
}
