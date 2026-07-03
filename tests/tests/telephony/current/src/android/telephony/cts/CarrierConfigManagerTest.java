/*
 * Copyright (C) 2014 The Android Open Source Project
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

package android.telephony.cts;

import static android.app.AppOpsManager.MODE_ALLOWED;
import static android.app.AppOpsManager.MODE_IGNORED;
import static android.app.AppOpsManager.OPSTR_READ_PHONE_STATE;
import static android.telephony.CarrierConfigManager.KEY_ALLOW_HOLD_IN_RTT_CALL_BOOL;
import static android.telephony.CarrierConfigManager.KEY_CALL_BARRING_REQUIRES_PASSWORD_BOOL;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_NAME_OVERRIDE_BOOL;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_NAME_STRING;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_NTN_EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_T911_TO_ESOS_HANDOVER_SUPPORTED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_NOTIFICATION_HYSTERESIS_SEC_INT;
import static android.telephony.CarrierConfigManager.KEY_CARRIER_VOLTE_PROVISIONED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_CELLULAR_SERVICE_CAPABILITIES_INT_ARRAY;
import static android.telephony.CarrierConfigManager.KEY_EMERGENCY_CALL_TO_SATELLITE_T911_HANDOVER_TIMEOUT_MILLIS_INT;
import static android.telephony.CarrierConfigManager.KEY_EMERGENCY_MESSAGING_SUPPORTED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_FORCE_HOME_NETWORK_BOOL;
import static android.telephony.CarrierConfigManager.KEY_IS_PRIVATE_NETWORK_BOOL;
import static android.telephony.CarrierConfigManager.KEY_LOG_CALLS_ANSWERED_ELSEWHERE_BOOL;
import static android.telephony.CarrierConfigManager.KEY_LOW_BATTERY_ALERT_THRESHOLD_INT;
import static android.telephony.CarrierConfigManager.KEY_NTN_NGRAN_SSRSRP_HYSTERESIS_DB_INT;
import static android.telephony.CarrierConfigManager.KEY_NTN_NGRAN_SSRSRQ_HYSTERESIS_DB_INT;
import static android.telephony.CarrierConfigManager.KEY_NTN_NGRAN_SSSINR_HYSTERESIS_DB_INT;
import static android.telephony.CarrierConfigManager.KEY_NTN_NGRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT;
import static android.telephony.CarrierConfigManager.KEY_NTN_EUTRAN_RSRP_HYSTERESIS_DB_INT;
import static android.telephony.CarrierConfigManager.KEY_NTN_EUTRAN_RSRQ_HYSTERESIS_DB_INT;
import static android.telephony.CarrierConfigManager.KEY_NTN_EUTRAN_RSSNR_HYSTERESIS_DB_INT;
import static android.telephony.CarrierConfigManager.KEY_NTN_EUTRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT;
import static android.telephony.CarrierConfigManager.KEY_OVERRIDE_WFC_ROAMING_MODE_WHILE_USING_NTN_BOOL;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_CONNECTED_NOTIFICATION_THROTTLE_MILLIS_INT;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_DISPLAY_NAME_STRING;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ENTITLEMENT_STATUS_REFRESH_DAYS_INT;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ROAMING_ESOS_INACTIVITY_TIMEOUT_SEC_INT;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ROAMING_P2P_SMS_INACTIVITY_TIMEOUT_SEC_INT;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_ROAMING_SCREEN_OFF_INACTIVITY_TIMEOUT_SEC_INT;
import static android.telephony.CarrierConfigManager.KEY_SATELLITE_SOS_MAX_DATAGRAM_SIZE_BYTES_INT;
import static android.telephony.CarrierConfigManager.KEY_SUPPORT_PHONE_NUMBER_SOURCE_TS43_BOOL;
import static android.telephony.ServiceState.STATE_IN_SERVICE;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.compatibility.common.util.AppOpsUtils.setOpMode;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.app.UiAutomation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Looper;
import android.os.PersistableBundle;
import android.platform.test.annotations.AsbSecurityTest;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.CarrierConfigManager;
import android.telephony.ServiceState;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.SubscriptionManager.OnSubscriptionsChangedListener;
import android.telephony.TelephonyManager;
import android.telephony.TelephonyRegistryManager;
import android.telephony.cts.util.TelephonyUtils;
import android.telephony.satellite.SatelliteManager;
import android.util.Log;

import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.utils.UndoableContext;
import com.android.bedstead.permissions.PermissionContext;
import com.android.bedstead.permissions.Permissions;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.ShellIdentityUtils;
import com.android.compatibility.common.util.TestThread;
import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

// TODO(b/221323753): replace remain junit asserts with Truth assert
public class CarrierConfigManagerTest {

    private static final String TAG = "CarrierConfigManagerTest";
    private static final long TIMEOUT_MILLIS = 5000;

    private static final int TEST_SLOT_INDEX = 0;
    private static final int TEST_SUB_ID = 1;
    private static final int TEST_CARRIER_ID = 99;
    private static final int TEST_PRECISE_CARRIER_ID = 100;

    private static final String CARRIER_NAME_OVERRIDE = "carrier_a";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private CarrierConfigManager mConfigManager;
    private TelephonyManager mTelephonyManager;
    private SubscriptionManager mSubscriptionManager;
    private Context mContext;

    // Use a long timeout to accommodate devices with lower amounts of memory, as it will take
    // longer for these devices to receive the broadcast (b/161963269). It is expected that all
    // devices can receive the broadcast in under 5s (most should receive it well before then).
    private static final int BROADCAST_TIMEOUT_MILLIS = 5000;
    private static final CountDownLatch COUNT_DOWN_LATCH = new CountDownLatch(1);

    private UiAutomation mUiAutomation;

    @Before
    public void setUp() throws Exception {
        mContext = getInstrumentation().getContext();
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                mContext.getPackageManager().hasSystemFeature(
                        PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        mTelephonyManager = (TelephonyManager)
                mContext.getSystemService(Context.TELEPHONY_SERVICE);
        mConfigManager = (CarrierConfigManager)
                mContext.getSystemService(Context.CARRIER_CONFIG_SERVICE);
        mSubscriptionManager =
                (SubscriptionManager)
                        mContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
        mUiAutomation = getInstrumentation().getUiAutomation();
    }

    @After
    public void tearDown() throws Exception {
        try {
            setOpMode("--uid android.telephony.cts", OPSTR_READ_PHONE_STATE, MODE_ALLOWED);
        } catch (IOException e) {
            fail();
        }
    }

    /**
     * Checks whether the telephony stack should be running on this device.
     *
     * Note: "Telephony" means only SMS/MMS and voice calls in some contexts, but we also care if
     * the device supports cellular data.
     */
    private boolean hasTelephony() {
        return mTelephonyManager.isDataCapable();
    }

    private boolean isSimCardPresent() {
        return mTelephonyManager.getPhoneType() != TelephonyManager.PHONE_TYPE_NONE &&
                mTelephonyManager.getSimState() != TelephonyManager.SIM_STATE_UNKNOWN &&
                mTelephonyManager.getSimState() != TelephonyManager.SIM_STATE_ABSENT;
    }

    private boolean isSimCardAbsent() {
        return mTelephonyManager.getSimState() == TelephonyManager.SIM_STATE_ABSENT;
    }

    private void checkConfig(PersistableBundle config) {
        if (config == null) {
            assertFalse(
                    "Config should only be null when telephony is not running.", hasTelephony());
            return;
        }
        assertNotNull("CarrierConfigManager should not return null config", config);
        if (isSimCardAbsent()) {
            // Static default in CarrierConfigManager will be returned when no sim card present.
            assertEquals("Config doesn't match static default.",
                    config.getBoolean(CarrierConfigManager.KEY_ADDITIONAL_CALL_SETTING_BOOL), true);

            assertEquals("KEY_VVM_DESTINATION_NUMBER_STRING doesn't match static default.",
                config.getString(CarrierConfigManager.KEY_VVM_DESTINATION_NUMBER_STRING), "");
            assertEquals("KEY_VVM_PORT_NUMBER_INT doesn't match static default.",
                config.getInt(CarrierConfigManager.KEY_VVM_PORT_NUMBER_INT), 0);
            assertEquals("KEY_VVM_TYPE_STRING doesn't match static default.",
                config.getString(CarrierConfigManager.KEY_VVM_TYPE_STRING), "");
            assertEquals("KEY_VVM_CELLULAR_DATA_REQUIRED_BOOLEAN doesn't match static default.",
                config.getBoolean(CarrierConfigManager.KEY_VVM_CELLULAR_DATA_REQUIRED_BOOL),
                false);
            assertEquals("KEY_VVM_PREFETCH_BOOLEAN doesn't match static default.",
                config.getBoolean(CarrierConfigManager.KEY_VVM_PREFETCH_BOOL), true);
            assertEquals("KEY_CARRIER_VVM_PACKAGE_NAME_STRING doesn't match static default.",
                config.getString(CarrierConfigManager.KEY_CARRIER_VVM_PACKAGE_NAME_STRING), "");
            assertFalse(CarrierConfigManager.isConfigForIdentifiedCarrier(config));

            // Check default value matching
            assertEquals("KEY_DATA_LIMIT_NOTIFICATION_BOOL doesn't match static default.",
                    config.getBoolean(CarrierConfigManager.KEY_DATA_LIMIT_NOTIFICATION_BOOL),
                            true);
            assertEquals("KEY_DATA_RAPID_NOTIFICATION_BOOL doesn't match static default.",
                    config.getBoolean(CarrierConfigManager.KEY_DATA_RAPID_NOTIFICATION_BOOL),
                            true);
            assertEquals("KEY_DATA_WARNING_NOTIFICATION_BOOL doesn't match static default.",
                    config.getBoolean(CarrierConfigManager.KEY_DATA_WARNING_NOTIFICATION_BOOL),
                            true);
            assertEquals("Gps.KEY_PERSIST_LPP_MODE_BOOL doesn't match static default.",
                    config.getBoolean(CarrierConfigManager.Gps.KEY_PERSIST_LPP_MODE_BOOL),
                            true);
            assertEquals("KEY_MONTHLY_DATA_CYCLE_DAY_INT doesn't match static default.",
                    config.getInt(CarrierConfigManager.KEY_MONTHLY_DATA_CYCLE_DAY_INT),
                            CarrierConfigManager.DATA_CYCLE_USE_PLATFORM_DEFAULT);
            assertEquals("KEY_SUPPORT_ADHOC_CONFERENCE_CALLS_BOOL doesn't match static default.",
                    config.getBoolean(CarrierConfigManager.KEY_SUPPORT_ADHOC_CONFERENCE_CALLS_BOOL),
                    false);
            assertEquals("KEY_SUPPORT_MULTI_PARTY_ANCHOR_CONF_BOOL doesn't match static default.",
                    config.getBoolean(CarrierConfigManager.KEY_SUPPORT_MULTI_PARTY_ANCHOR_CONFERENCE_BOOL),
                    false);
            assertEquals("KEY_SUPPORTS_CALL_COMPOSER_BOOL doesn't match static default.",
                    config.getBoolean(CarrierConfigManager.KEY_SUPPORTS_CALL_COMPOSER_BOOL),
                            false);
            assertEquals("KEY_CALL_COMPOSER_PICTURE_SERVER_URL_STRING doesn't match static"
                    + " default.", config.getString(
                            CarrierConfigManager.KEY_CALL_COMPOSER_PICTURE_SERVER_URL_STRING), "");
            assertEquals("KEY_CARRIER_USSD_METHOD_INT doesn't match static default.",
                    config.getInt(CarrierConfigManager.KEY_CARRIER_USSD_METHOD_INT),
                            CarrierConfigManager.USSD_OVER_CS_PREFERRED);
            assertEquals("KEY_USAGE_SETTING_INT doesn't match static default.",
                    config.getInt(CarrierConfigManager.KEY_CELLULAR_USAGE_SETTING_INT),
                            SubscriptionManager.USAGE_SETTING_UNKNOWN);
            assertEquals("KEY_ENABLE_CROSS_SIM_CALLING_ON_OPPORTUNISTIC_DATA_BOOL"
                    + " doesn't match static default.",
                    config.getBoolean(
                      CarrierConfigManager.KEY_ENABLE_CROSS_SIM_CALLING_ON_OPPORTUNISTIC_DATA_BOOL),
                      false);
            PersistableBundle bundle = config.getPersistableBundle(CarrierConfigManager
                    .KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE);
            assertTrue("KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE"
                    + " doesn't match static default.",bundle.isEmpty());
            PersistableBundle satelliteConfigsPerPlmnBundle =
                    config.getPersistableBundle(
                            CarrierConfigManager.KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE);
            assertTrue(
                    "KEY_SATELLITE_CONFIGS_PER_PLMN_BUNDLE" + " doesn't match static default.",
                    satelliteConfigsPerPlmnBundle.isEmpty());
            assertFalse(
                    "KEY_SATELLITE_SUPPORTED_FREQUENCIES_INT_ARRAY shouldn't be at the root",
                    config.containsKey(
                            CarrierConfigManager.KEY_SATELLITE_SUPPORTED_FREQUENCIES_INT_ARRAY));
            assertEquals("KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            KEY_SATELLITE_CONNECTION_HYSTERESIS_SEC_INT),
                    180);
            assertEquals("KEY_NTN_NGRAN_SSRSRP_HYSTERESIS_DB_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            KEY_NTN_NGRAN_SSRSRP_HYSTERESIS_DB_INT),
                    2);
            assertEquals("KEY_NTN_NGRAN_SSRSRQ_HYSTERESIS_DB_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            KEY_NTN_NGRAN_SSRSRQ_HYSTERESIS_DB_INT),
                    2);
            assertEquals("KEY_NTN_NGRAN_SSSINR_HYSTERESIS_DB_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            KEY_NTN_NGRAN_SSSINR_HYSTERESIS_DB_INT),
                    2);
            assertEquals("KEY_NTN_EUTRAN_RSRP_HYSTERESIS_DB_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            KEY_NTN_EUTRAN_RSRP_HYSTERESIS_DB_INT),
                    2);
            assertEquals("KEY_NTN_EUTRAN_RSRQ_HYSTERESIS_DB_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            KEY_NTN_EUTRAN_RSRQ_HYSTERESIS_DB_INT),
                    2);
            assertEquals("KEY_NTN_EUTRAN_RSSNR_HYSTERESIS_DB_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            KEY_NTN_EUTRAN_RSSNR_HYSTERESIS_DB_INT),
                    2);
            assertEquals("KEY_NTN_NGRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            KEY_NTN_NGRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT),
                    5000);
            assertEquals("KEY_NTN_EUTRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            KEY_NTN_EUTRAN_SIGNAL_REPORTING_HYSTERESIS_MS_INT),
                    5000);
            assertEquals(
                    "KEY_SATELLITE_IGNORE_DATA_ROAMING_SETTING_BOOL "
                            + "doesn't match static default.",
                    config.getBoolean(
                            CarrierConfigManager.KEY_SATELLITE_IGNORE_DATA_ROAMING_SETTING_BOOL),
                    true);
            assertTrue("KEY_OVERRIDE_WFC_ROAMING_MODE_WHILE_USING_NTN_BOOL "
                            + "doesn't match static default.",
                    config.getBoolean(KEY_OVERRIDE_WFC_ROAMING_MODE_WHILE_USING_NTN_BOOL));
            assertEquals(
                    "KEY_SATELLITE_ENTITLEMENT_STATUS_REFRESH_DAYS_INT "
                            + "doesn't match static default.",
                    config.getInt(KEY_SATELLITE_ENTITLEMENT_STATUS_REFRESH_DAYS_INT),
                    1);
            assertFalse("KEY_EMERGENCY_MESSAGING_SUPPORTED_BOOL "
                            + "doesn't match static default.",
                    config.getBoolean(KEY_EMERGENCY_MESSAGING_SUPPORTED_BOOL));
            if (Flags.emergencyMessagingRoutingForInternationalRoaming()) {
                PersistableBundle emergencyMessagingProviderBundle =
                        config.getPersistableBundle(
                                CarrierConfigManager
                                        .KEY_CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_PROVIDER_PER_COUNTRY_BUNDLE);
                assertTrue(
                        "KEY_CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_PROVIDER_PER_COUNTRY_BUNDLE"
                            + " doesn't match static default.",
                        emergencyMessagingProviderBundle.isEmpty());

                assertEquals(
                        "KEY_CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_REDIRECTION_DESTINATION_STRINGdoesn't"
                            + " match static default.",
                        config.getString(
                                CarrierConfigManager
                                        .KEY_CARRIER_ROAMING_SATELLITE_EMERGENCY_MESSAGING_REDIRECTION_DESTINATION_STRING),
                        "");
            }
            assertEquals("KEY_EMERGENCY_CALL_TO_SATELLITE_T911_HANDOVER_TIMEOUT_MILLIS_INT "
                            + "doesn't match static default.",
                    config.getInt(KEY_EMERGENCY_CALL_TO_SATELLITE_T911_HANDOVER_TIMEOUT_MILLIS_INT),
                    TimeUnit.SECONDS.toMillis(30));
            if (Flags.satellite26q2Apis()) {
                assertFalse(
                        "KEY_CARRIER_ROAMING_SATELLITE_T911_TO_ESOS_HANDOVER_SUPPORTED_BOOL"
                                + "doesn't match static default.",
                        config.getBoolean(
                                KEY_CARRIER_ROAMING_SATELLITE_T911_TO_ESOS_HANDOVER_SUPPORTED_BOOL)
                );
            }
            assertFalse("KEY_SATELLITE_ESOS_SUPPORTED_BOOL doesn't match static default.",
                    config.getBoolean(KEY_SATELLITE_ESOS_SUPPORTED_BOOL));
            assertFalse("KEY_SATELLITE_P2P_SMS_SUPPORTED_BOOL "
                            + "doesn't match static default.",
                    config.getBoolean(KEY_SATELLITE_ROAMING_P2P_SMS_SUPPORTED_BOOL));
            assertFalse(
                    "KEY_CARRIER_ROAMING_SATELLITE_UPSELL_SUPPORTED_BOOL "
                            + "doesn't match static default.",
                    config.getBoolean(
                            CarrierConfigManager
                                    .KEY_CARRIER_ROAMING_SATELLITE_UPSELL_SUPPORTED_BOOL));
            assertEquals(
                    "KEY_CARRIER_RAOMING_SATELLITE_UPSELL_NOTIFICATION_HYSTERESIS_SEC_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            CarrierConfigManager
                                    .KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_HYSTERESIS_SEC_INT),
                    900);
            assertEquals(
                    "KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_THROTTLE_HOURS_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            CarrierConfigManager
                                    .KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_THROTTLE_HOURS_INT),
                    24);
            assertEquals(
                    "KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_DAILY_COUNT_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            CarrierConfigManager
                                    .KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_DAILY_COUNT_INT),
                    5);
            assertEquals(
                    "KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_MONTHLY_COUNT_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            CarrierConfigManager
                                    .KEY_CARRIER_ROAMING_SATELLITE_UPSELL_NOTIFICATION_MAXIMUM_MONTHLY_COUNT_INT),
                    20);
            assertEquals(
                    "KEY_CARRIER_ROAMING_SATELLITE_PURCHASE_MODE_TIMEOUT_SEC_INT "
                            + "doesn't match static default.",
                    config.getInt(
                            CarrierConfigManager
                                    .KEY_CARRIER_ROAMING_SATELLITE_PURCHASE_MODE_TIMEOUT_SEC_INT),
                    300);
            assertEquals("KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT doesn't match static default.",
                    config.getInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT),
                    CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
            assertNotEquals(
                    "KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT matches "
                            + "incorrect static default.",
                    config.getInt(KEY_CARRIER_ROAMING_NTN_CONNECT_TYPE_INT),
                    CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
            assertEquals("KEY_CARRIER_ROAMING_NTN_EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_INT "
                    + "doesn't match static default.",
                    config.getInt(
                            KEY_CARRIER_ROAMING_NTN_EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_INT),
                    SatelliteManager.EMERGENCY_CALL_TO_SATELLITE_HANDOVER_TYPE_T911);
            if (Flags.satellite26q2Apis()) {
                assertEquals("KEY_SATELLITE_TECHNOLOGY_INT_ARRAY doesn't match static default.",
                        config.getIntArray(CarrierConfigManager.KEY_SATELLITE_TECHNOLOGY_INT_ARRAY)
                        .length, 0);
            }
            assertEquals("KEY_CARRIER_SUPPORTED_SATELLITE_NOTIFICATION_HYSTERESIS_SEC_INT "
                            + "doesn't match static default.",
                    config.getInt(KEY_CARRIER_SUPPORTED_SATELLITE_NOTIFICATION_HYSTERESIS_SEC_INT),
                    180);
            assertEquals("KEY_SATELLITE_ROAMING_SCREEN_OFF_INACTIVITY_TIMEOUT_SEC_INT "
                    + "doesn't match static default.",
                    config.getInt(KEY_SATELLITE_ROAMING_SCREEN_OFF_INACTIVITY_TIMEOUT_SEC_INT), 30);
            assertEquals("KEY_SATELLITE_ROAMING_P2P_SMS_INACTIVITY_TIMEOUT_SEC_INT "
                            + "doesn't match static default.",
                    config.getInt(KEY_SATELLITE_ROAMING_P2P_SMS_INACTIVITY_TIMEOUT_SEC_INT), 180);
            assertEquals("KEY_SATELLITE_ROAMING_ESOS_INACTIVITY_TIMEOUT_SEC_INT "
                            + "doesn't match static default.",
                    config.getInt(KEY_SATELLITE_ROAMING_ESOS_INACTIVITY_TIMEOUT_SEC_INT), 600);
            assertEquals("KEY_SATELLITE_SOS_MAX_DATAGRAM_SIZE_BYTES_INT "
                            + "doesn't match static default.",
                    config.getInt(KEY_SATELLITE_SOS_MAX_DATAGRAM_SIZE_BYTES_INT), 255);
            assertEquals("KEY_SATELLITE_DISPLAY_NAME_STRING doesn't match static default.",
                    config.getString(KEY_SATELLITE_DISPLAY_NAME_STRING), "");
            PersistableBundle earfcnBundle = config.getPersistableBundle(
                    CarrierConfigManager.KEY_REGIONAL_SATELLITE_EARFCN_BUNDLE);
            assertTrue("KEY_REGIONAL_SATELLITE_EARFCN_BUNDLE "
                    + "doesn't match static default.", bundle.isEmpty());
            assertArrayEquals("KEY_SATELLITE_SUPPORTED_MSG_APPS_STRING_ARRAY "
                            + "doesn't match static default.", config.getStringArray(
                                    CarrierConfigManager
                                            .KEY_SATELLITE_SUPPORTED_MSG_APPS_STRING_ARRAY),
                    new String[]{"com.google.android.apps.messaging"});
            assertTrue("KEY_SATELLITE_SUPPORTED_EMERGENCY_PLMN_STRING_ARRAY "
                    + "doesn't match static default.", config.getStringArray(
                    CarrierConfigManager.KEY_SATELLITE_SUPPORTED_EMERGENCY_PLMN_STRING_ARRAY)
                    .length == 0);
            assertTrue("KEY_SATELLITE_SUPPORTED_DISASTER_PLMN_STRING_ARRAY "
                    + "doesn't match static default.", config.getStringArray(
                    CarrierConfigManager.KEY_SATELLITE_SUPPORTED_DISASTER_PLMN_STRING_ARRAY)
                    .length == 0);

            assertArrayEquals("KEY_CAPABILITIES_EXEMPT_FROM_SINGLE_DC_CHECK_INT_ARRAY"
                            + " doesn't match static default.",
                    config.getIntArray(CarrierConfigManager
                            .KEY_CAPABILITIES_EXEMPT_FROM_SINGLE_DC_CHECK_INT_ARRAY),
                    new int[] {NetworkCapabilities.NET_CAPABILITY_IMS});
            assertEquals("KEY_SATELLITE_CONNECTED_NOTIFICATION_THROTTLE_IN_MILLIS "
                            + "doesn't match static default.",
                    config.getLong(KEY_SATELLITE_CONNECTED_NOTIFICATION_THROTTLE_MILLIS_INT),
                    TimeUnit.DAYS.toMillis(7));
            assertTrue("KEY_ALLOW_HOLD_IN_RTT_CALL_BOOL doesn't match static default.",
                    config.getBoolean(KEY_ALLOW_HOLD_IN_RTT_CALL_BOOL));

            if (Flags.logCallsAnsweredElsewhere()) {
                assertTrue(
                        "KEY_LOG_CALLS_ANSWERED_ELSEWHERE_BOOL doesn't match static default.",
                        config.getBoolean(KEY_LOG_CALLS_ANSWERED_ELSEWHERE_BOOL));
            }
            if (Flags.supportLowBatteryAlert()) {
                assertEquals(
                        "KEY_LOW_BATTERY_ALERT_THRESHOLD_INT doesn't match static default.",
                        config.getInt(KEY_LOW_BATTERY_ALERT_THRESHOLD_INT),
                        -1);
                assertEquals(
                        "KEY_LOW_BATTERY_ALERT_THRESHOLD_INT doesn't match static default.",
                        config.getInt(KEY_LOW_BATTERY_ALERT_THRESHOLD_INT),
                        -1);
            }
            if (Flags.getPhoneNumberTs43Api()) {
                assertFalse(
                        "KEY_SUPPORT_PHONE_NUMBER_SOURCE_TS43_BOOL doesn't match static default.",
                        config.getBoolean(KEY_SUPPORT_PHONE_NUMBER_SOURCE_TS43_BOOL));
            }
            if (Flags.allowSkipPasswordValidationForCallBarring()) {
                assertTrue("", config.getBoolean(KEY_CALL_BARRING_REQUIRES_PASSWORD_BOOL));
            }
        }

        // These key should return default values if not customized.
        assertNotNull(config.getIntArray(
                CarrierConfigManager.KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY));
        assertNotNull(config.getIntArray(
                CarrierConfigManager.KEY_5G_NR_SSRSRQ_THRESHOLDS_INT_ARRAY));
        assertNotNull(config.getIntArray(
                CarrierConfigManager.KEY_5G_NR_SSSINR_THRESHOLDS_INT_ARRAY));
        assertNotNull(config.getIntArray(
                CarrierConfigManager.KEY_LTE_RSRQ_THRESHOLDS_INT_ARRAY));
        assertNotNull(config.getIntArray(
                CarrierConfigManager.KEY_LTE_RSSNR_THRESHOLDS_INT_ARRAY));
        assertNotNull(
                config.getIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY));
        assertNotNull(
                config.getIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSRSRQ_THRESHOLDS_INT_ARRAY));
        assertNotNull(
                config.getIntArray(CarrierConfigManager.KEY_NTN_5G_NR_SSSINR_THRESHOLDS_INT_ARRAY));

        // Check the GPS key prefix
        assertTrue("Gps.KEY_PREFIX doesn't match the prefix of the name of "
                + "Gps.KEY_PERSIST_LPP_MODE_BOOL",
                        CarrierConfigManager.Gps.KEY_PERSIST_LPP_MODE_BOOL.startsWith(
                                CarrierConfigManager.Gps.KEY_PREFIX));
    }

    private void checkConfigSubset(PersistableBundle configSubset, PersistableBundle allConfigs,
            String key) {
        assertThat(configSubset).isNotNull();
        assertThat(allConfigs).isNotNull();

        // KEY_CARRIER_CONFIG_VERSION_STRING and KEY_CARRIER_CONFIG_APPLIED_BOOL should always
        // be included
        assertThat(configSubset.containsKey(
                CarrierConfigManager.KEY_CARRIER_CONFIG_VERSION_STRING)).isTrue();
        assertThat(configSubset.containsKey(
                CarrierConfigManager.KEY_CARRIER_CONFIG_APPLIED_BOOL)).isTrue();

        Object value = allConfigs.get(key);
        if (value instanceof PersistableBundle) {
            assertThat(isEqual((PersistableBundle) configSubset.get(key),
                    (PersistableBundle) value)).isTrue();
        } else {
            // value may be array types, compare with value equality instead of object equality
            assertThat(configSubset.get(key)).isEqualTo(value);
        }
    }

    // Checks for PersistableBundle equality
    // Copied from com.android.server.vcn.util.PersistableBundleUtils
    // TODO: move to a CTS common lib if other CTS cases also need PersistableBundle equality check
    private static boolean isEqual(PersistableBundle left, PersistableBundle right) {
        // Check for pointer equality & null equality
        if (Objects.equals(left, right)) {
            return true;
        }

        // If only one of the two is null, but not the other, not equal by definition.
        if (Objects.isNull(left) != Objects.isNull(right)) {
            return false;
        }

        if (!left.keySet().equals(right.keySet())) {
            return false;
        }

        for (String key : left.keySet()) {
            Object leftVal = left.get(key);
            Object rightVal = right.get(key);

            // Check for equality
            if (Objects.equals(leftVal, rightVal)) {
                continue;
            } else if (Objects.isNull(leftVal) != Objects.isNull(rightVal)) {
                // If only one of the two is null, but not the other, not equal by definition.
                return false;
            } else if (!Objects.equals(leftVal.getClass(), rightVal.getClass())) {
                // If classes are different, not equal by definition.
                return false;
            }
            if (leftVal instanceof PersistableBundle) {
                if (!isEqual((PersistableBundle) leftVal, (PersistableBundle) rightVal)) {
                    return false;
                }
            } else if (leftVal.getClass().isArray()) {
                if (leftVal instanceof boolean[]) {
                    if (!Arrays.equals((boolean[]) leftVal, (boolean[]) rightVal)) {
                        return false;
                    }
                } else if (leftVal instanceof double[]) {
                    if (!Arrays.equals((double[]) leftVal, (double[]) rightVal)) {
                        return false;
                    }
                } else if (leftVal instanceof int[]) {
                    if (!Arrays.equals((int[]) leftVal, (int[]) rightVal)) {
                        return false;
                    }
                } else if (leftVal instanceof long[]) {
                    if (!Arrays.equals((long[]) leftVal, (long[]) rightVal)) {
                        return false;
                    }
                } else if (!Arrays.equals((Object[]) leftVal, (Object[]) rightVal)) {
                    return false;
                }
            } else {
                if (!Objects.equals(leftVal, rightVal)) {
                    return false;
                }
            }
        }

        return true;
    }

    @Test
    public void testGetConfig() {
        PersistableBundle config = mConfigManager.getConfig();
        checkConfig(config);
    }

    @Test
    public void testGetConfig_withNullKeys() {
        try {
            mConfigManager.getConfig((String) null);
            fail("getConfig with null keys should throw NullPointerException");
        } catch (NullPointerException expected) {
        }

        try {
            mConfigManager.getConfig(CarrierConfigManager.KEY_CARRIER_CONFIG_VERSION_STRING,
                    (String) null);
            fail("getConfig with null keys should throw NullPointerException");
        } catch (NullPointerException expected) {
        }
    }

    @Test
    public void testGetConfig_withValidKeys() {
        Set<String> allKeys =  mConfigManager.getConfig().keySet();
        assertThat(allKeys).isNotNull();

        for (String key : allKeys) {
            PersistableBundle configSubset = mConfigManager.getConfig(key);
            checkConfigSubset(configSubset, mConfigManager.getConfig(), key);
        }
    }

    @Test
    public void testGetConfig_keyWithoutDefaultValue() {
        String keyWithDefaultValue = CarrierConfigManager.KEY_CARRIER_SUPPORTS_TETHERING_BOOL;
        String keyWithoutDefaultValue = "random_key_for_testing";

        PersistableBundle configSubset = mConfigManager.getConfig(keyWithoutDefaultValue);
        assertThat(configSubset.isEmpty()).isFalse();
        assertThat(configSubset.keySet()).doesNotContain(keyWithoutDefaultValue);

        configSubset = mConfigManager.getConfig(keyWithDefaultValue, keyWithoutDefaultValue);
        assertThat(configSubset.isEmpty()).isFalse();
        assertThat(configSubset.keySet()).contains(keyWithDefaultValue);
        assertThat(configSubset.keySet()).doesNotContain(keyWithoutDefaultValue);
    }

    @Test
    @AsbSecurityTest(cveBugId = 73136824)
    public void testRevokePermission() {
        PersistableBundle config;

        try {
            setOpMode("--uid android.telephony.cts", OPSTR_READ_PHONE_STATE, MODE_IGNORED);
        } catch (IOException e) {
            fail();
        }

        config = mConfigManager.getConfig();
        assertTrue(config.isEmptyParcel());

        try {
            setOpMode("--uid android.telephony.cts", OPSTR_READ_PHONE_STATE, MODE_ALLOWED);
        } catch (IOException e) {
            fail();
        }

        config = mConfigManager.getConfig();
        checkConfig(config);
    }

    @Test
    public void testGetConfigForSubId() {
        PersistableBundle config =
                mConfigManager.getConfigForSubId(SubscriptionManager.getDefaultSubscriptionId());
        checkConfig(config);
    }

    @Test
    public void testGetConfigForSubId_withNullKeys() {
        try {
            mConfigManager.getConfigForSubId(SubscriptionManager.getDefaultSubscriptionId(),
                    (String) null);
            fail("getConfigForSubId with null keys should throw NullPointerException");
        } catch (NullPointerException expected) {
        }

        try {
            mConfigManager.getConfigForSubId(SubscriptionManager.getDefaultSubscriptionId(),
                    CarrierConfigManager.KEY_CARRIER_CONFIG_VERSION_STRING, (String) null);
            fail("getConfigForSubId with null keys should throw NullPointerException");
        } catch (NullPointerException expected) {
        }
    }

    @Test
    public void testGetConfigForSubId_withValidSingleKey() {
        final int defaultSubId = SubscriptionManager.getDefaultSubscriptionId();
        PersistableBundle allConfigs = mConfigManager.getConfigForSubId(defaultSubId);
        Set<String> allKeys = allConfigs.keySet();
        assertThat(allKeys).isNotNull();

        for (String key : allKeys) {
            PersistableBundle configSubset = mConfigManager.getConfigForSubId(defaultSubId, key);
            checkConfigSubset(configSubset, allConfigs, key);
        }
    }

    @Test
    public void testGetConfigForSubId_withValidMultipleKeys() {
        final int defaultSubId = SubscriptionManager.getDefaultSubscriptionId();
        PersistableBundle allConfigs = mConfigManager.getConfigForSubId(defaultSubId);
        Set<String> allKeys = allConfigs.keySet();
        assertThat(allKeys).isNotNull();

        // Just cover size in 2..10 to cover majority of cases while keeping this case quick
        for (int size = 2; size <= 10; size++) {
            Collection<List<String>> subsets = partitionSetWithSize(allKeys, size);
            for (List<String> subset : subsets) {
                String[] keyArray = new String[subset.size()];
                keyArray = subset.toArray(keyArray);

                PersistableBundle configSubset = mConfigManager.getConfigForSubId(defaultSubId,
                        keyArray);
                for (String key : keyArray) {
                    checkConfigSubset(configSubset, allConfigs, key);
                }
            }
        }
    }

    private Collection<List<String>> partitionSetWithSize(Set<String> keySet, int size) {
        final AtomicInteger counter = new AtomicInteger(0);
        return keySet.stream().collect(Collectors.groupingBy(s -> counter.getAndIncrement()))
                .values();
    }

    /**
     * Tests the CarrierConfigManager.notifyConfigChangedForSubId() API. This makes a call to
     * notifyConfigChangedForSubId() API and expects a SecurityException since the test apk is not signed
     * by certificate on the SIM.
     */
    @Test
    public void testNotifyConfigChangedForSubId() {
        try {
            if (isSimCardPresent()) {
                mConfigManager.notifyConfigChangedForSubId(
                        SubscriptionManager.getDefaultSubscriptionId());
                fail("Expected SecurityException. App doesn't have carrier privileges.");
            }
        } catch (SecurityException expected) {
        }
    }

    /**
     * The following methods may return any value depending on the state of the device. Simply
     * call them to make sure they do not throw any exceptions.
     */
    @Test
    public void testCarrierConfigManagerResultDependentApi() {
        assertNotNull(ShellIdentityUtils.invokeMethodWithShellPermissions(mConfigManager,
                (cm) -> cm.getDefaultCarrierServicePackageName()));
    }

    /**
     * This checks that {@link CarrierConfigManager#overrideConfig(int, PersistableBundle)}
     * correctly overrides the Carrier Name (SPN) string.
     */
    @Test
    public void testCarrierConfigNameOverride() throws Exception {
        if (!isSimCardPresent()
                || mTelephonyManager.getServiceState().getState() != STATE_IN_SERVICE) {
            return;
        }

        // Adopt shell permission so the required permission (android.permission.MODIFY_PHONE_STATE)
        // is granted.
        UiAutomation ui = getInstrumentation().getUiAutomation();
        ui.adoptShellPermissionIdentity();

        int subId = SubscriptionManager.getDefaultSubscriptionId();
        TestThread t = new TestThread(new Runnable() {
            @Override
            public void run() {
                Looper.prepare();

                OnSubscriptionsChangedListener listener =
                        new OnSubscriptionsChangedListener() {
                            @Override
                            public void onSubscriptionsChanged() {
                                if (CARRIER_NAME_OVERRIDE.equals(
                                        mTelephonyManager.getSimOperatorName())) {
                                    COUNT_DOWN_LATCH.countDown();
                                }
                            }
                        };
                mSubscriptionManager.addOnSubscriptionsChangedListener(listener);

                PersistableBundle carrierNameOverride = new PersistableBundle(3);
                carrierNameOverride.putBoolean(KEY_CARRIER_NAME_OVERRIDE_BOOL, true);
                carrierNameOverride.putBoolean(KEY_FORCE_HOME_NETWORK_BOOL, true);
                carrierNameOverride.putString(KEY_CARRIER_NAME_STRING, CARRIER_NAME_OVERRIDE);
                mConfigManager.overrideConfig(subId, carrierNameOverride);

                Looper.loop();
            }
        });

        try {
            t.start();
            boolean didCarrierNameUpdate =
                    COUNT_DOWN_LATCH.await(BROADCAST_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            if (// Currently the overridden name is not cleared properly if test is run multiple
                // times because its source is carrier, which is prioritized over the default name
                // whose source is SIM_PNN.
                    !CARRIER_NAME_OVERRIDE.equals(mTelephonyManager.getSimOperatorName())
                            && !didCarrierNameUpdate) {
                fail("CarrierName not overridden in " + BROADCAST_TIMEOUT_MILLIS + " ms");
            }
        } finally {
            mConfigManager.overrideConfig(subId, null);
            ui.dropShellPermissionIdentity();
        }
    }

    @Test
    public void testExtraRebroadcastOnUnlock() throws Throwable {
        if (!hasTelephony()) {
            return;
        }

        BlockingQueue<Boolean> queue = new ArrayBlockingQueue<Boolean>(5);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (CarrierConfigManager.ACTION_CARRIER_CONFIG_CHANGED.equals(intent.getAction())) {
                    queue.add(new Boolean(true));
                    // verify that REBROADCAST_ON_UNLOCK is populated
                    assertFalse(
                            intent.getBooleanExtra(CarrierConfigManager.EXTRA_REBROADCAST_ON_UNLOCK,
                            true));
                }
            }
        };

        try {
            final IntentFilter filter =
                    new IntentFilter(CarrierConfigManager.ACTION_CARRIER_CONFIG_CHANGED);
            mContext.registerReceiver(receiver, filter);

            // verify that carrier config is received
            int subId = SubscriptionManager.getDefaultSubscriptionId();
            getInstrumentation().getUiAutomation().adoptShellPermissionIdentity();
            mConfigManager.notifyConfigChangedForSubId(subId);

            Boolean broadcastReceived = queue.poll(BROADCAST_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            assertNotNull(broadcastReceived);
            assertTrue(broadcastReceived);
        } finally {
            // unregister receiver
            mContext.unregisterReceiver(receiver);
            receiver = null;
        }
    }

    @Test
    public void testGetConfigByComponentForSubId() {
        PersistableBundle config =
                mConfigManager.getConfigByComponentForSubId(
                        CarrierConfigManager.Wifi.KEY_PREFIX,
                        SubscriptionManager.getDefaultSubscriptionId());
        if (config != null) {
            assertTrue(config.containsKey(CarrierConfigManager.Wifi.KEY_HOTSPOT_MAX_CLIENT_COUNT));
            assertFalse(config.containsKey(KEY_CARRIER_VOLTE_PROVISIONED_BOOL));
            assertFalse(config.containsKey(CarrierConfigManager.Gps.KEY_SUPL_ES_STRING));
        }

        config = mConfigManager.getConfigByComponentForSubId(
                CarrierConfigManager.ImsVoice.KEY_PREFIX,
                SubscriptionManager.getDefaultSubscriptionId());
        if (config != null) {
            assertTrue(config.containsKey(
                    CarrierConfigManager.ImsVoice.KEY_AMRWB_PAYLOAD_DESCRIPTION_BUNDLE));
        }
    }

    @Test
    public void testRegisterCarrierConfigChangeListener_withNullExecutor() throws Exception {
        // non-null listener
        CarrierConfigManager.CarrierConfigChangeListener listener = (a, b, c, d) -> {
        };
        try {
            mConfigManager.registerCarrierConfigChangeListener(null, listener);
            fail("NullPointerException expected when register with null executor");
        } catch (NullPointerException expected) {
        }
    }

    @Test
    public void testRegisterCarrierConfigChangeListener_withNullListener() throws Exception {
        // non-null executor
        Executor executor = Runnable::run;
        try {
            mConfigManager.registerCarrierConfigChangeListener(executor, null);
            fail("NullPointerException expected when register with null listener");
        } catch (NullPointerException expected) {
        }
    }

    @Test
    public void testUnregisterCarrierConfigChangeListener_withNullListener() throws Exception {
        try {
            mConfigManager.unregisterCarrierConfigChangeListener(null);
            fail("NullPointerException expected when unregister with null listener");
        } catch (NullPointerException expected) {
        }
    }

    @Test
    public void testCarrierConfigChangeListener() throws Exception {
        LinkedBlockingQueue<CarrierConfigChangeParams> queue = new LinkedBlockingQueue<>(10);

        CarrierConfigManager.CarrierConfigChangeListener listener =
                (slotIndex, subId, carrierId, preciseCarrierId) -> queue.offer(
                        new CarrierConfigChangeParams(slotIndex, subId, carrierId,
                                preciseCarrierId));

        try {
            mConfigManager.registerCarrierConfigChangeListener(Runnable::run, listener);

            TelephonyRegistryManager telephonyRegistryManager = mContext.getSystemService(
                    TelephonyRegistryManager.class);
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(telephonyRegistryManager,
                    (trm) -> trm.notifyCarrierConfigChanged(TEST_SLOT_INDEX, TEST_SUB_ID,
                            TEST_CARRIER_ID, TEST_PRECISE_CARRIER_ID));

            CarrierConfigChangeParams result = null;
            long timeoutTime = System.currentTimeMillis() + TIMEOUT_MILLIS;
            while (System.currentTimeMillis() < timeoutTime) {
                CarrierConfigChangeParams p = queue.poll(
                        timeoutTime - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
                if (p != null && p.mSlotIndex == TEST_SLOT_INDEX
                        && p.mSubId == TEST_SUB_ID
                        && p.mCarrierId == TEST_CARRIER_ID
                        && p.mPreciseCarrierId == TEST_PRECISE_CARRIER_ID) {
                    result = p;
                    break;
                }
            }

            assertNotNull("Did not receive expected carrier config change notification", result);
            assertEquals(TEST_SLOT_INDEX, result.mSlotIndex);
            assertEquals(TEST_SUB_ID, result.mSubId);
            assertEquals(TEST_CARRIER_ID, result.mCarrierId);
            assertEquals(TEST_PRECISE_CARRIER_ID, result.mPreciseCarrierId);
        } finally {
            mConfigManager.unregisterCarrierConfigChangeListener(listener);
        }
    }

    @Test
    @ApiTest(apis = {"android.telephony"
            + ".CarrierConfigManager#KEY_CELLULAR_SERVICE_CAPABILITIES_INT_ARRAY",
            "android.telephony.SubscriptionInfo#getServiceCapabilities"})
    public void testCellularServiceCapabilitiesOverride() throws Exception {
        if (!isSimCardPresent()
                || mTelephonyManager.getServiceState().getState() != STATE_IN_SERVICE) {
            return;
        }

        final int subId = SubscriptionManager.getDefaultSubscriptionId();
        final boolean wasDataOnlyService = isDataOnlyService(subId);
        final OnSubscriptionsChangedListener listener =
                new OnSubscriptionsChangedListener() {
                    @Override
                    public void onSubscriptionsChanged() {
                        boolean isDataOnlyService = isDataOnlyService(subId);
                        if (wasDataOnlyService != isDataOnlyService) {
                            COUNT_DOWN_LATCH.countDown();
                        }
                    }
                };

        try {
            // Adopt shell permission to require android.permission.MODIFY_PHONE_STATE
            mUiAutomation.adoptShellPermissionIdentity();
            mSubscriptionManager.addOnSubscriptionsChangedListener(Runnable::run, listener);

            // Override with full services if it was data only, or data only if it was full
            int[] overriddenCapabilities;
            if (!wasDataOnlyService) {
                overriddenCapabilities = new int[]{SubscriptionManager.SERVICE_CAPABILITY_DATA};
            } else {
                final int numberOfServices =
                        SubscriptionManager.SERVICE_CAPABILITY_MAX
                                - SubscriptionManager.SERVICE_CAPABILITY_VOICE + 1;
                overriddenCapabilities = new int[numberOfServices];
                int service = SubscriptionManager.SERVICE_CAPABILITY_VOICE;
                int i = 0;
                while (i < numberOfServices) {
                    overriddenCapabilities[i++] = service++;
                }
            }
            overrideCellularServiceCapabilities(subId, overriddenCapabilities);

            boolean awaitResult =
                    COUNT_DOWN_LATCH.await(BROADCAST_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            if (!awaitResult) {
                fail("Cellular services was not updated in " + BROADCAST_TIMEOUT_MILLIS + " ms");
            }
        } finally {
            mConfigManager.overrideConfig(subId, null);
            mSubscriptionManager.removeOnSubscriptionsChangedListener(listener);
            mUiAutomation.dropShellPermissionIdentity();
        }
    }

    private boolean isDataOnlyService(int subId) {
        final SubscriptionInfo subInfo =
                mSubscriptionManager.getActiveSubscriptionInfo(subId);
        final Set<Integer> cellularServices = subInfo.getServiceCapabilities();
        return cellularServices.size() == 1
                && cellularServices.contains(SubscriptionManager.SERVICE_CAPABILITY_DATA);
    }

    private void overrideCellularServiceCapabilities(int subId, int[] newCapabilities) {
        PersistableBundle overrideBundle = new PersistableBundle(1);
        overrideBundle.putIntArray(KEY_CELLULAR_SERVICE_CAPABILITIES_INT_ARRAY, newCapabilities);
        mConfigManager.overrideConfig(subId, overrideBundle);
    }

    @Test
    public void testCarrierKeyDownloadTriggered() throws Exception {
        if (!mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return;
        }
        ServiceState serviceState = mTelephonyManager.getServiceState();
        assumeTrue("Test requires a SIM card in service", isSimCardPresent()
                && serviceState != null && serviceState.getState() == STATE_IN_SERVICE);

        final int subId = SubscriptionManager.getDefaultDataSubscriptionId();
        if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            return;
        }

        // 1. Setup ServerSocket on an ephemeral port
        final ServerSocket serverSocket = new ServerSocket(0);
        serverSocket.setSoTimeout(15000); // 15s timeout for accept()
        final int port = serverSocket.getLocalPort();
        final String uniquePath = "/test_path_" + System.currentTimeMillis();
        final AtomicReference<String> receivedPath = new AtomicReference<>();
        final CountDownLatch latch = new CountDownLatch(1);

        // 2. Start a simple background server thread
        Thread serverThread = new Thread(() -> {
            try (Socket socket = serverSocket.accept();
                    BufferedReader in = new BufferedReader(new InputStreamReader(
                            socket.getInputStream()));
                    PrintWriter out = new PrintWriter(socket.getOutputStream())) {

                String requestLine = in.readLine();
                if (requestLine != null) {
                    // Extract path from "GET /path HTTP/1.1"
                    String[] parts = requestLine.split(" ");
                    if (parts.length > 1) {
                        receivedPath.set(parts[1]);
                    }
                    // Consume all remaining headers until an empty line is reached (\r\n\r\n)
                    String headerLine;
                    while ((headerLine = in.readLine()) != null && !headerLine.isEmpty()) {
                        // Ignore the header
                    }
                }

                // Minimal HTTP 200 OK response
                out.print("HTTP/1.1 200 OK\r\n");
                out.print("Content-Type: application/json\r\n");
                out.print("Content-Length: 2\r\n");
                out.print("Connection: close\r\n");
                out.print("\r\n");
                out.print("{}");
                out.flush();
                latch.countDown();
            } catch (SocketException e) {
                // Expected exception when the server socket is intentionally closed during
                // teardown.
                Log.d(TAG, "Server socket closed: " + e.getMessage());
            } catch (Exception e) {
                Log.e(TAG, "Server error: " + e.getMessage());
            } finally {
                try {
                    serverSocket.close();
                } catch (Exception ignored) { /* ignored */ }
            }
        });
        serverThread.start();

        try {
            // 3. Configure URL with 127.0.0.1 and unique path
            String url = "http://127.0.0.1:" + port + uniquePath;

            PersistableBundle config = new PersistableBundle();
            // Enable WLAN key type
            config.putInt(
                    CarrierConfigManager.IMSI_KEY_AVAILABILITY_INT,
                    1 << (TelephonyManager.KEY_TYPE_WLAN - 1));
            config.putString(CarrierConfigManager.IMSI_KEY_DOWNLOAD_URL_STRING, url);
            // Allow download over metered network to not depend on WiFi being present.
            config.putBoolean(
                    CarrierConfigManager.KEY_ALLOW_METERED_NETWORK_FOR_CERT_DOWNLOAD_BOOL, true);

            try (UndoableContext p = Permissions.ignoringPermissions()) {
                ConnectivityManager connectivityManager =
                        mContext.getSystemService(ConnectivityManager.class);
                try {
                    PollingCheck.waitFor(500, () ->
                            connectivityManager.getActiveNetwork() != null);
                } catch (AssertionError e) {
                    assumeTrue("Skipping test: No active default network connection available"
                            + " within 500 ms. CarrierKeyDownloadManager requires an active network"
                            + " to initiate download.", false);
                }

                mConfigManager.overrideConfig(subId, config);

                try {
                    // 4. Trigger download via public API
                    TelephonyUtils.forceDeleteImsiEncryptionKey(getInstrumentation());

                    // 5. Wait for the server thread to process the request
                    assertTrue("Request not received within 10s",
                            latch.await(10, TimeUnit.SECONDS));
                    assertEquals(uniquePath, receivedPath.get());
                } finally {
                    // Restore config (must be done while permissions are still ignored)
                    mConfigManager.overrideConfig(subId, null);
                }
            }
        } finally {
            if (!serverSocket.isClosed()) serverSocket.close();
            serverThread.join(1000);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_IS_PRIVATE_NETWORK_API)
    @ApiTest(
            apis = {
                "android.telephony"
                        + ".CarrierConfigManager#KEY_IS_PRIVATE_NETWORK_BOOL",
                "android.telephony.SubscriptionInfo#isPrivateNetwork"
            })
    public void testIsPrivateNetworkOverride() throws Exception {
        if (!isSimCardPresent()
                || mTelephonyManager.getServiceState().getState() != STATE_IN_SERVICE) {
            return;
        }

        final int subId = SubscriptionManager.getDefaultSubscriptionId();
        final boolean wasPrivateNetwork = isPrivateNetwork(subId);
        final OnSubscriptionsChangedListener listener =
                new OnSubscriptionsChangedListener() {
                    @Override
                    public void onSubscriptionsChanged() {
                        boolean isPrivateNetwork = isPrivateNetwork(subId);
                        if (wasPrivateNetwork != isPrivateNetwork) {
                            COUNT_DOWN_LATCH.countDown();
                        }
                    }
                };

        try {
            // Adopt shell permission to require android.permission.MODIFY_PHONE_STATE
            mUiAutomation.adoptShellPermissionIdentity();
            mSubscriptionManager.addOnSubscriptionsChangedListener(Runnable::run, listener);

            boolean newPrivateNetworkConfig = !wasPrivateNetwork;
            overrideIsPrivateNetwork(subId, newPrivateNetworkConfig);

            boolean awaitResult =
                    COUNT_DOWN_LATCH.await(BROADCAST_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            if (!awaitResult) {
                fail(
                        "Private network field was not updated in "
                                + BROADCAST_TIMEOUT_MILLIS
                                + " ms");
            }
        } finally {
            mConfigManager.overrideConfig(subId, null);
            mSubscriptionManager.removeOnSubscriptionsChangedListener(listener);
            mUiAutomation.dropShellPermissionIdentity();
        }
    }

    private boolean isPrivateNetwork(int subId) {
        final SubscriptionInfo subInfo = mSubscriptionManager.getActiveSubscriptionInfo(subId);
        return subInfo.isPrivateNetwork();
    }

    private void overrideIsPrivateNetwork(int subId, boolean isPrivateNetwork) {
        PersistableBundle overrideBundle = new PersistableBundle(1);
        overrideBundle.putBoolean(KEY_IS_PRIVATE_NETWORK_BOOL, isPrivateNetwork);
        mConfigManager.overrideConfig(subId, overrideBundle);
    }

    /**
     * This checks that {@link CarrierConfigManager#overrideConfig(int, PersistableBundle)}
     * is additive for subsequent calls.
     */
    @ApiTest(apis = "android.telephony.CarrierConfigManager#overrideConfig")
    @Test
    public void testOverrideConfigAdditive() throws Exception {
        if (!hasTelephony()) {
            return;
        }

        try (PermissionContext p = TestApis.permissions().withPermission(
                android.Manifest.permission.MODIFY_PHONE_STATE)) {
            int subId = getTestSubId();

            final String uniqueNameA = "carrier_a_" + System.currentTimeMillis();

            try {
                // Step 1: Apply override {KEY_CARRIER_NAME_STRING = uniqueNameA}
                PersistableBundle overrideA = new PersistableBundle();
                overrideA.putString(CarrierConfigManager.KEY_CARRIER_NAME_STRING, uniqueNameA);
                mConfigManager.overrideConfig(subId, overrideA);

                // Step 2: Apply override {KEY_CARRIER_NAME_OVERRIDE_BOOL = true}
                PersistableBundle overrideB = new PersistableBundle();
                overrideB.putBoolean(CarrierConfigManager.KEY_CARRIER_NAME_OVERRIDE_BOOL, true);
                mConfigManager.overrideConfig(subId, overrideB);

                // Expected Result: The active configuration must hold both overrides.
                PollingCheck.waitFor(TIMEOUT_MILLIS, () -> {
                    PersistableBundle config = mConfigManager.getConfigForSubId(subId);
                    return config != null && uniqueNameA.equals(config.getString(
                            CarrierConfigManager.KEY_CARRIER_NAME_STRING))
                            && config.getBoolean(
                                    CarrierConfigManager.KEY_CARRIER_NAME_OVERRIDE_BOOL);
                });
            } finally {
                mConfigManager.overrideConfig(subId, null);
                // Ensure override is cleared before proceeding to other tests
                PollingCheck.waitFor(TIMEOUT_MILLIS, () -> {
                    PersistableBundle config = mConfigManager.getConfigForSubId(subId);
                    return config != null && !uniqueNameA.equals(config.getString(
                            CarrierConfigManager.KEY_CARRIER_NAME_STRING));
                });
            }
        }
    }

    /**
     * This checks that {@link CarrierConfigManager#overrideConfig(int, PersistableBundle)}
     * is additive and correctly handles overlapping keys and different data types.
     */
    @ApiTest(apis = "android.telephony.CarrierConfigManager#overrideConfig")
    @Test
    public void testOverrideConfigAdditive_Complex() throws Exception {
        if (!hasTelephony()) {
            return;
        }

        try (PermissionContext p = TestApis.permissions().withPermission(
                android.Manifest.permission.MODIFY_PHONE_STATE)) {
            int subId = getTestSubId();
            final String uniqueNameComplex = "carrier_complex_" + System.currentTimeMillis();

            try {
                // Step 1: Apply initial override with various types
                PersistableBundle overrideA = new PersistableBundle();
                overrideA.putString(CarrierConfigManager.KEY_CARRIER_NAME_STRING,
                        uniqueNameComplex);
                overrideA.putBoolean(CarrierConfigManager.KEY_CARRIER_NAME_OVERRIDE_BOOL, false);
                overrideA.putInt(CarrierConfigManager.KEY_CALL_BARRING_DEFAULT_SERVICE_CLASS_INT,
                        1);
                overrideA.putIntArray(
                        CarrierConfigManager.KEY_RADIO_RESTART_FAILURE_CAUSES_INT_ARRAY,
                        new int[]{1, 2});
                overrideA.putStringArray(CarrierConfigManager.KEY_UNLOGGABLE_NUMBERS_STRING_ARRAY,
                        new String[]{"123"});
                mConfigManager.overrideConfig(subId, overrideA);

                // Step 2: Apply second override that overlaps and adds new keys
                PersistableBundle overrideB = new PersistableBundle();
                // Overlap: Update KEY_CARRIER_NAME_OVERRIDE_BOOL to true
                overrideB.putBoolean(CarrierConfigManager.KEY_CARRIER_NAME_OVERRIDE_BOOL, true);
                // New: Add KEY_FORCE_HOME_NETWORK_BOOL
                overrideB.putBoolean(CarrierConfigManager.KEY_FORCE_HOME_NETWORK_BOOL, true);
                mConfigManager.overrideConfig(subId, overrideB);

                // Expected Result:
                // 1. KEY_CARRIER_NAME_STRING = uniqueNameComplex (preserved from A)
                // 2. KEY_CARRIER_NAME_OVERRIDE_BOOL = true (updated by B)
                // 3. KEY_CALL_BARRING_DEFAULT_SERVICE_CLASS_INT = 1 (preserved from A)
                // 4. KEY_RADIO_RESTART_FAILURE_CAUSES_INT_ARRAY = [1, 2] (preserved from A)
                // 5. KEY_UNLOGGABLE_NUMBERS_STRING_ARRAY = ["123"] (preserved from A)
                // 6. KEY_FORCE_HOME_NETWORK_BOOL = true (added by B)
                PollingCheck.waitFor(TIMEOUT_MILLIS, () -> {
                    PersistableBundle config = mConfigManager.getConfigForSubId(subId);
                    return config != null && uniqueNameComplex.equals(config.getString(
                            CarrierConfigManager.KEY_CARRIER_NAME_STRING))
                            && config.getBoolean(
                                    CarrierConfigManager.KEY_CARRIER_NAME_OVERRIDE_BOOL)
                            && config.getInt(
                            CarrierConfigManager.KEY_CALL_BARRING_DEFAULT_SERVICE_CLASS_INT) == 1
                            && Arrays.equals(config.getIntArray(
                            CarrierConfigManager.KEY_RADIO_RESTART_FAILURE_CAUSES_INT_ARRAY),
                                new int[]{1, 2})
                            && Arrays.equals(config.getStringArray(
                            CarrierConfigManager.KEY_UNLOGGABLE_NUMBERS_STRING_ARRAY),
                                new String[]{"123"})
                            && config.getBoolean(CarrierConfigManager.KEY_FORCE_HOME_NETWORK_BOOL);
                });
            } finally {
                mConfigManager.overrideConfig(subId, null);
                // Ensure override is cleared before proceeding to other tests
                PollingCheck.waitFor(TIMEOUT_MILLIS, () -> {
                    PersistableBundle config = mConfigManager.getConfigForSubId(subId);
                    return config != null && !uniqueNameComplex.equals(config.getString(
                            CarrierConfigManager.KEY_CARRIER_NAME_STRING));
                });
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(com.android.telephony.flags.Flags.FLAG_ENABLE_ONS_MAINLINE_API)
    public void testOnsCarrierConfigKeys() {
        assertEquals("enabled_4g_opportunistic_network_scan_bool",
                CarrierConfigManager.KEY_ENABLE_4G_OPPORTUNISTIC_NETWORK_SCAN_BOOL);
        assertEquals("opportunistic.entry_threshold_ss_rsrp_int",
                CarrierConfigManager.OpportunisticNetwork.KEY_ENTRY_THRESHOLD_SS_RSRP_INT);
    }

    private int getTestSubId() {
        int subId = SubscriptionManager.getDefaultSubscriptionId();
        if (!SubscriptionManager.isValidSubscriptionId(subId)) {
            fail("requires a Valid SubId to run test");
        }

        return subId;
    }

    // A data value class to wrap the parameters of carrier config change
    private class CarrierConfigChangeParams {
        final int mSlotIndex;
        final int mSubId;
        final int mCarrierId;
        final int mPreciseCarrierId;

        CarrierConfigChangeParams(int slotIndex, int subId, int carrierId, int preciseCarrierId) {
            mSlotIndex = slotIndex;
            mSubId = subId;
            mCarrierId = carrierId;
            mPreciseCarrierId = preciseCarrierId;
        }
    }
}
