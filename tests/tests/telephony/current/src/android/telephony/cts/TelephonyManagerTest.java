/*
 * Copyright (C) 2009 The Android Open Source Project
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

import static android.app.AppOpsManager.OPSTR_USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER;
import static android.telephony.DataSpecificRegistrationInfo.LTE_ATTACH_EXTRA_INFO_CSFB_NOT_PREFERRED;
import static android.telephony.DataSpecificRegistrationInfo.LTE_ATTACH_EXTRA_INFO_NONE;
import static android.telephony.DataSpecificRegistrationInfo.LTE_ATTACH_EXTRA_INFO_SMS_ONLY;
import static android.telephony.DataSpecificRegistrationInfo.LTE_ATTACH_TYPE_COMBINED;
import static android.telephony.DataSpecificRegistrationInfo.LTE_ATTACH_TYPE_EPS_ONLY;
import static android.telephony.DataSpecificRegistrationInfo.LTE_ATTACH_TYPE_UNKNOWN;
import static android.telephony.PhoneCapability.DEVICE_NR_CAPABILITY_NSA;
import static android.telephony.PhoneCapability.DEVICE_NR_CAPABILITY_SA;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.Manifest.permission;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.AppOpsManager;
import android.app.UiAutomation;
import android.app.role.RoleManager;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.DropBoxManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.OutcomeReceiver;
import android.os.Parcel;
import android.os.PersistableBundle;
import android.os.Process;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserManager;
import android.platform.test.annotations.AsbSecurityTest;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.carrier.CarrierIdentifier;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telephony.AccessNetworkConstants;
import android.telephony.AvailableNetworkInfo;
import android.telephony.CallAttributes;
import android.telephony.CallForwardingInfo;
import android.telephony.CallQuality;
import android.telephony.CarrierConfigManager;
import android.telephony.CarrierPrivilegeAccessRule;
import android.telephony.CellBroadcastIdRange;
import android.telephony.CellIdentity;
import android.telephony.CellIdentityGsm;
import android.telephony.CellIdentityLte;
import android.telephony.CellIdentityNr;
import android.telephony.CellIdentityTdscdma;
import android.telephony.CellIdentityWcdma;
import android.telephony.CellInfo;
import android.telephony.CellLocation;
import android.telephony.DataSpecificRegistrationInfo;
import android.telephony.DataThrottlingRequest;
import android.telephony.ImsiEncryptionInfo;
import android.telephony.ModemActivityInfo;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.PhoneCapability;
import android.telephony.PhoneStateListener;
import android.telephony.PinResult;
import android.telephony.PreciseCallState;
import android.telephony.RadioAccessFamily;
import android.telephony.RadioAccessSpecifier;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.SignalStrengthUpdateRequest;
import android.telephony.SignalThresholdInfo;
import android.telephony.SmsCbMessage;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.telephony.TelephonyManager.ModemActivityInfoException;
import android.telephony.ThermalMitigationRequest;
import android.telephony.UiccCardInfo;
import android.telephony.UiccPortInfo;
import android.telephony.UiccSlotInfo;
import android.telephony.UiccSlotMapping;
import android.telephony.cts.util.LocationHelper;
import android.telephony.cts.util.TelephonyUtils;
import android.telephony.data.ApnSetting;
import android.telephony.data.NetworkSlicingConfig;
import android.telephony.emergency.EmergencyNumber;
import android.text.TextUtils;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Log;
import android.util.Pair;

import androidx.annotation.RequiresApi;
import androidx.test.InstrumentationRegistry;

import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.PermissionContext;
import com.android.compatibility.common.util.AmUtils;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.CarrierPrivilegeUtils;
import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.ShellIdentityUtils;
import com.android.compatibility.common.util.TestThread;
import com.android.compatibility.common.util.ThrowingRunnable;
import com.android.internal.telephony.flags.Flags;
import com.android.internal.telephony.uicc.IccUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Build, install and run the tests by running the commands below:
 *  make cts -j64
 *  cts-tradefed run cts -m CtsTelephonyTestCases --test android.telephony.cts.TelephonyManagerTest
 */
public class TelephonyManagerTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private TelephonyManager mTelephonyManager;
    private SubscriptionManager mSubscriptionManager;
    private PackageManager mPackageManager;
    private LocationHelper mLocationHelper;
    private boolean mOnCellInfoChanged = false;
    private boolean mOnSignalStrengthsChanged = false;
    private ServiceState mServiceState;
    private final Object mLock = new Object();

    private CarrierConfigManager mCarrierConfigManager;
    private String mSelfPackageName;
    private String mSelfCertHash;

    private static final int WAIT_FOR_CONDITION = 3000;
    private static final int TOLERANCE = 1000;
    private static final int TIMEOUT_FOR_NETWORK_OPS = TOLERANCE * 180;
    private static final int LOCATION_SETTING_CHANGE_WAIT_MS = 1000;

    private static final long TIMEOUT = TimeUnit.SECONDS.toMillis(5);
    private PhoneStateListener mListener;
    private static ConnectivityManager mCm;
    private static final String TAG = "TelephonyManagerTest";
    private static final List<Integer> ROAMING_TYPES = Arrays.asList(
            ServiceState.ROAMING_TYPE_DOMESTIC,
            ServiceState.ROAMING_TYPE_INTERNATIONAL,
            ServiceState.ROAMING_TYPE_NOT_ROAMING,
            ServiceState.ROAMING_TYPE_UNKNOWN);
    private static final List<Integer> NETWORK_TYPES = Arrays.asList(
            TelephonyManager.NETWORK_TYPE_UNKNOWN,
            TelephonyManager.NETWORK_TYPE_GPRS,
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_UMTS,
            TelephonyManager.NETWORK_TYPE_CDMA,
            TelephonyManager.NETWORK_TYPE_EVDO_0,
            TelephonyManager.NETWORK_TYPE_EVDO_A,
            TelephonyManager.NETWORK_TYPE_1xRTT,
            TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_IDEN,
            TelephonyManager.NETWORK_TYPE_EVDO_B,
            TelephonyManager.NETWORK_TYPE_LTE,
            TelephonyManager.NETWORK_TYPE_EHRPD,
            TelephonyManager.NETWORK_TYPE_HSPAP,
            TelephonyManager.NETWORK_TYPE_GSM,
            TelephonyManager.NETWORK_TYPE_TD_SCDMA,
            TelephonyManager.NETWORK_TYPE_IWLAN,
            TelephonyManager.NETWORK_TYPE_LTE_CA,
            TelephonyManager.NETWORK_TYPE_NR);

    private static final int EMERGENCY_NUMBER_SOURCE_RIL_ECCLIST = 0;
    private static final Set<Integer> EMERGENCY_NUMBER_SOURCE_SET;
    private static final String THERMAL_MITIGATION_COMMAND_BASE = "cmd phone thermal-mitigation ";
    private static final String ALLOW_PACKAGE_SUBCOMMAND = "allow-package ";
    private static final String DISALLOW_PACKAGE_SUBCOMMAND = "disallow-package ";
    private static final String TELEPHONY_CTS_PACKAGE = "android.telephony.cts";

    private static final String STATUS_CHANNEL_NOT_SUPPORTED = "6881";

    private static final String TEST_FORWARD_NUMBER = "54321";
    private static final String TESTING_PLMN = "12345"; // 5-digit
    private static final String TESTING_PLMN_2 = "456789"; // 6-digit

    private static final String BAD_IMSI_CERT_URL = "https:badurl.badurl:8080";
    private static final String IMSI_CERT_STRING_EPDG = "-----BEGIN CERTIFICATE-----"
            + "\nMIIDkzCCAnugAwIBAgIEJ4MVZDANBgkqhkiG9w0BAQsFADB6MQswCQYDVQQGEwJV"
            + "\nUzEOMAwGA1UECBMFVGV4YXMxDzANBgNVBAcTBklydmluZzEiMCAGA1UEChMZVmVy"
            + "\naXpvbiBEYXRhIFNlcnZpY2VzIExMQzEMMAoGA1UECxMDTk5PMRgwFgYDVQQDEw9F"
            + "\nQVAtSURFLlZaVy5DT00wHhcNMTcxMTEzMTkxMTA1WhcNMjcxMTExMTkxMTA1WjB6"
            + "\nMQswCQYDVQQGEwJVUzEOMAwGA1UECBMFVGV4YXMxDzANBgNVBAcTBklydmluZzEi"
            + "\nMCAGA1UEChMZVmVyaXpvbiBEYXRhIFNlcnZpY2VzIExMQzEMMAoGA1UECxMDTk5P"
            + "\nMRgwFgYDVQQDEw9FQVAtSURFLlZaVy5DT00wggEiMA0GCSqGSIb3DQEBAQUAA4IB"
            + "\nDwAwggEKAoIBAQCrQ28TvN0uUV/vK4YUS7+zcYMKAe5IYtDa3Wa0r64iyBSz6Eau"
            + "\nT+YHNNzCV4xMqURM5mIY6796LnmWR5jViUgrHyw0d06mLE54uUET/drn2pwhaobK"
            + "\nNVvbYzpm5W3dvext+klEgIhpRW4fR/uNUmD0O9n/5ofpg++wbvMNWEIjeTVUGPRT"
            + "\nCeVblH3tK8bKdCKjp48HtuciY7gE8LMoHhMHA1cob9VktSYTy2ABa+rKAPAaqVz4"
            + "\nL0Arlbi9INHSDNFlLvy1xE5dyYIqhRMicM2i4LCMwJnwf0tz8m7DmDxfdmC4HY2Q"
            + "\nz4VpbQOu10oRhXXrhZFkZEmqp6RYQmDRDDDtAgMBAAGjITAfMB0GA1UdDgQWBBSg"
            + "\nFA6liox07smzfITrvjSlgWkMMTANBgkqhkiG9w0BAQsFAAOCAQEAIoFKLgLfS9f1"
            + "\n0UG85rb+noaeXY0YofSY0dxFIW3rA5zjRD0kus9iyw9CfADDD305hefJ4Kq/NLAF"
            + "\n0odR4MOTan5KhXTlD9/8mZjSSeEktgCX3BbmMqKoKcaV6Oo9C0RfwGccDms6D+Dw"
            + "\n3GkgsvKJEB8LjApzQSmDwCV9BVJsC60041cndqBxMr3RMxCkO6/sQRKyAuzx5f91"
            + "\nWn5cpYxvl4//TatSc9oeU+ootlxfXszdRPM5xqCodm6gWmxRkK6DePlhpaZ1sKdw"
            + "\nCQg/mA35Eh5ZgOpZT2YG+a8BbDRCF5gj/pu1tPt8VfApPHq6lAoitlrx1cEdJWx6"
            + "\n5JXaFrs0UA=="
            + "\n-----END CERTIFICATE-----";
    private static final String IMSI_CERT_STRING_WLAN = "-----BEGIN CERTIFICATE-----"
            + "\nMIIFbzCCBFegAwIBAgIUAz8I/cK3fILeJ9PSbi7MkN8yZBkwDQYJKoZIhvcNAQEL"
            + "\nBQAwgY0xCzAJBgNVBAYTAk5MMRIwEAYDVQQHEwlBbXN0ZXJkYW0xJTAjBgNVBAoT"
            + "\nHFZlcml6b24gRW50ZXJwcmlzZSBTb2x1dGlvbnMxEzARBgNVBAsTCkN5YmVydHJ1"
            + "\nc3QxLjAsBgNVBAMTJVZlcml6b24gUHVibGljIFN1cmVTZXJ2ZXIgQ0EgRzE0LVNI"
            + "\nQTIwHhcNMTcxMTE2MTU1NjMzWhcNMTkxMTE2MTU1NjMzWjB6MQswCQYDVQQGEwJV"
            + "\nUzEOMAwGA1UECBMFVGV4YXMxDzANBgNVBAcTBklydmluZzEiMCAGA1UEChMZVmVy"
            + "\naXpvbiBEYXRhIFNlcnZpY2VzIExMQzEMMAoGA1UECxMDTk5PMRgwFgYDVQQDEw9F"
            + "\nQVAtSURFLlZaVy5DT00wggEiMA0GCSqGSIb3DQEBAQUAA4IBDwAwggEKAoIBAQCr"
            + "\nQ28TvN0uUV/vK4YUS7+zcYMKAe5IYtDa3Wa0r64iyBSz6EauT+YHNNzCV4xMqURM"
            + "\n5mIY6796LnmWR5jViUgrHyw0d06mLE54uUET/drn2pwhaobKNVvbYzpm5W3dvext"
            + "\n+klEgIhpRW4fR/uNUmD0O9n/5ofpg++wbvMNWEIjeTVUGPRTCeVblH3tK8bKdCKj"
            + "\np48HtuciY7gE8LMoHhMHA1cob9VktSYTy2ABa+rKAPAaqVz4L0Arlbi9INHSDNFl"
            + "\nLvy1xE5dyYIqhRMicM2i4LCMwJnwf0tz8m7DmDxfdmC4HY2Qz4VpbQOu10oRhXXr"
            + "\nhZFkZEmqp6RYQmDRDDDtAgMBAAGjggHXMIIB0zAMBgNVHRMBAf8EAjAAMEwGA1Ud"
            + "\nIARFMEMwQQYJKwYBBAGxPgEyMDQwMgYIKwYBBQUHAgEWJmh0dHBzOi8vc2VjdXJl"
            + "\nLm9tbmlyb290LmNvbS9yZXBvc2l0b3J5MIGpBggrBgEFBQcBAQSBnDCBmTAtBggr"
            + "\nBgEFBQcwAYYhaHR0cDovL3Zwc3NnMTQyLm9jc3Aub21uaXJvb3QuY29tMDMGCCsG"
            + "\nAQUFBzAChidodHRwOi8vY2FjZXJ0Lm9tbmlyb290LmNvbS92cHNzZzE0Mi5jcnQw"
            + "\nMwYIKwYBBQUHMAKGJ2h0dHA6Ly9jYWNlcnQub21uaXJvb3QuY29tL3Zwc3NnMTQy"
            + "\nLmRlcjAaBgNVHREEEzARgg9FQVAtSURFLlZaVy5DT00wDgYDVR0PAQH/BAQDAgWg"
            + "\nMB0GA1UdJQQWMBQGCCsGAQUFBwMBBggrBgEFBQcDAjAfBgNVHSMEGDAWgBTkLbuR"
            + "\nAWUmH7R6P6MVJaTOjEQzOzA+BgNVHR8ENzA1MDOgMaAvhi1odHRwOi8vdnBzc2cx"
            + "\nNDIuY3JsLm9tbmlyb290LmNvbS92cHNzZzE0Mi5jcmwwHQYDVR0OBBYEFKAUDqWK"
            + "\njHTuybN8hOu+NKWBaQwxMA0GCSqGSIb3DQEBCwUAA4IBAQAbSrvVrdxRPLnVu6vc"
            + "\n4BiFT2gWDhZ63EyV4f877sC1iMJRFlfwWQQfHVyhGTFa8JnhbEhhTxCP+L00Q8rX"
            + "\nKbOw9ei5g2yp7OjStwhHz5T20UejjKkl7hKtMduZXxFToqhVwIpqG58Tzl/35FX4"
            + "\nu+YDPgwTX5gbpbJxpbncn9voxWGWu3AbHVvzaskfBgZfWAuJnbgq0WTEt7bGOfiI"
            + "\nelIIQe7XL6beFcdAM9C7DlgOLqpR/31LncrMC46cPA5HmfV4mnpeK/9uq0mMbUJK"
            + "\nx2vNRWONSm2UGwdb00tLsTloxeqCOMpbkBiqi/RhOlIKIOWMPojukA5+xryh2FVs"
            + "\n7bdw"
            + "\n-----END CERTIFICATE-----";
    private static final Pattern HEXADECIMAL_PATTERN = Pattern.compile("\\p{XDigit}+");

    private static final int RADIO_HAL_VERSION_1_5 = makeRadioVersion(1, 5);
    private static final int RADIO_HAL_VERSION_1_6 = makeRadioVersion(1, 6);
    private static final int RADIO_HAL_VERSION_2_0 = makeRadioVersion(2, 0);
    private static final int RADIO_HAL_VERSION_2_1 = makeRadioVersion(2, 1);
    private static final int RADIO_HAL_VERSION_2_2 = makeRadioVersion(2, 2);
    private static final int RADIO_HAL_VERSION_2_3 = makeRadioVersion(2, 3);
    private static final int RADIO_HAL_VERSION_2_4 = makeRadioVersion(2, 4);

    static {
        EMERGENCY_NUMBER_SOURCE_SET = new HashSet<Integer>();
        EMERGENCY_NUMBER_SOURCE_SET.add(EmergencyNumber.EMERGENCY_NUMBER_SOURCE_NETWORK_SIGNALING);
        EMERGENCY_NUMBER_SOURCE_SET.add(EmergencyNumber.EMERGENCY_NUMBER_SOURCE_SIM);
        EMERGENCY_NUMBER_SOURCE_SET.add(EmergencyNumber.EMERGENCY_NUMBER_SOURCE_DATABASE);
        EMERGENCY_NUMBER_SOURCE_SET.add(EmergencyNumber.EMERGENCY_NUMBER_SOURCE_MODEM_CONFIG);
        EMERGENCY_NUMBER_SOURCE_SET.add(EmergencyNumber.EMERGENCY_NUMBER_SOURCE_DEFAULT);
    }

    private static final Set<Integer> EMERGENCY_SERVICE_CATEGORY_SET;
    static {
        EMERGENCY_SERVICE_CATEGORY_SET = new HashSet<Integer>();
        EMERGENCY_SERVICE_CATEGORY_SET.add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_POLICE);
        EMERGENCY_SERVICE_CATEGORY_SET.add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_AMBULANCE);
        EMERGENCY_SERVICE_CATEGORY_SET.add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_FIRE_BRIGADE);
        EMERGENCY_SERVICE_CATEGORY_SET.add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_MARINE_GUARD);
        EMERGENCY_SERVICE_CATEGORY_SET.add(
                EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_MOUNTAIN_RESCUE);
        EMERGENCY_SERVICE_CATEGORY_SET.add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_MIEC);
        EMERGENCY_SERVICE_CATEGORY_SET.add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_AIEC);
    }

    private static final Map<Class<? extends CellIdentity>, List<Integer>> sNetworkTypes;
    static {
        sNetworkTypes = new ArrayMap<>();
        sNetworkTypes.put(CellIdentityGsm.class,
                Arrays.asList(new Integer[]{
                    TelephonyManager.NETWORK_TYPE_GSM,
                    TelephonyManager.NETWORK_TYPE_GPRS,
                    TelephonyManager.NETWORK_TYPE_EDGE}));
        sNetworkTypes.put(CellIdentityWcdma.class,
                Arrays.asList(TelephonyManager.NETWORK_TYPE_UMTS,
                        TelephonyManager.NETWORK_TYPE_HSDPA,
                        TelephonyManager.NETWORK_TYPE_HSUPA,
                        TelephonyManager.NETWORK_TYPE_HSPA,
                        TelephonyManager.NETWORK_TYPE_HSPAP));
        sNetworkTypes.put(CellIdentityLte.class,
                Arrays.asList(TelephonyManager.NETWORK_TYPE_LTE));
        sNetworkTypes.put(CellIdentityNr.class,
                Arrays.asList(TelephonyManager.NETWORK_TYPE_NR));
        sNetworkTypes.put(CellIdentityTdscdma.class,
                Arrays.asList(TelephonyManager.NETWORK_TYPE_TD_SCDMA));
    }

    /**
     * Emergency call diagnostic data configs
     */
    private static final String DROPBOX_TAG = "ecall_diagnostic_data";
    private static final int MAX_READ_BYTES_PER_DROP_BOX_ENTRY = 5000;
    private static final int DROP_BOX_LATCH_TIMEOUT = 3000;
    private CountDownLatch mLatchForDropBox;
    private volatile long mDropBoxEntryTime = 0L;
    private IntentFilter mDropBoxIntentFilter;

    private int mTestSub;
    private int mNetworkHalVersion;
    private int mModemHalVersion;
    private int mConfigHalVersion;
    private boolean mIsAllowedNetworkTypeChanged;
    private Map<Integer, Long> mAllowedNetworkTypesList = new HashMap<>();

    private static final String CARRIER_RESTRICTION_OPERATOR_DETAILS =
            buildCarrierRestrictionOperatorDetails();

    private static String buildCarrierRestrictionOperatorDetails() {
        StringBuilder cr = new StringBuilder();
        cr.append('{');
        cr.append(
                "\"com.vzw.hss.myverizon\":{\"carrierIds\":[1839], \"callerSHA256Ids\":"
                    + "[\"AE23A03436DF07B0CD70FE881CDA2EC1D21215D7B7B0CC68E67B67F5DF89526A\"]},");
        cr.append(
                "\"com.verizon.mips.services\":{\"carrierIds\":[1839],\"callerSHA256Ids\":"
                    + "[\"FF82050BF6BED1F152AC1A12DC83CACBAD401775161882872C6665FC5E15C8F2\"]},");
        cr.append(
                "\"com.google.android.apps.tycho\":{\"carrierIds\":[1989],\"callerSHA256Ids\":"
                    + "[\"B9CFCE1C47A6AC713442718F15EF55B00B3A6D1A6D48CB46249FA8EB51465350\","
                    + "\"4C36AF4A5BDAD97C1F3D8B283416D244496C2AC5EAFE8226079EF6F676FD1859\"]},");
        cr.append(
                "\"com.comcast.mobile.mxs\":{\"carrierIds\":[2032,2532,2556],\"callerSHA256Ids\":"
                    + "[\"914C26403B57D2D482359FC235CC825AD00D52B0121C18EF2B2B9D4DDA4B8996\"]},");
        cr.append(
                "\"com.xfinity.digitalhome\":{\"carrierIds\":[2032,2532,2556],\"callerSHA256Ids\""
                    + ":[\"31B4C17315C2269040D535F7B6A79CF4D11517C664D9DE8F1DDF4F8A785AAD47\"]},");
        cr.append(
                "\"com.xfinity.digitalhome.debug\":{\"carrierIds\":[2032,2532,2556],"
                    + "\"callerSHA256Ids\":"
                    + "[\"C9133E8168F97573C8C567F46777DFF74ADE0C015ECF2C5E91BE3E4E76DDCAE2\"]},");
        cr.append(
                "\"com.xfinity.dh.xm.app\":{\"carrierIds\":[2032,2532,2556],\"callerSHA256Ids\":"
                    + "[\"C9133E8168F97573C8C567F46777DFF74ADE0C015ECF2C5E91BE3E4E76DDCAE2\"]},");
        cr.append(
                "\"com.tmobile.tmte\": {\"carrierIds\": [1],\"callerSHA256Ids\":"
                    + "[\"8D286D2E50C50EDD4D8426F73558EC5B023CF8B0D3401A8D2569EB380CDF79BC\","
                    + "\"3D1A4BEF6EE7AF7D34D120E7B1AAC0DD245585DE6237CF100F68333AFACFF562\","
                    + "\"92B5F8117FBD9BD5738FF168A4FA12CBE284BE834EDE1A7BB44DD8455BA15920\"]},");
        cr.append(
                "\"com.tmobile.tuesdays\": {\"carrierIds\": [1],\"callerSHA256Ids\":"
                    + "[\"3D1A4BEF6EE7AF7D34D120E7B1AAC0DD245585DE6237CF100F68333AFACFF562\","
                    + "\"92B5F8117FBD9BD5738FF168A4FA12CBE284BE834EDE1A7BB44DD8455BA15920\"]},");
        cr.append(
                "\"com.tmobile.pr.mytmobile\": {\"carrierIds\": [1],\"callerSHA256Ids\":"
                    + "[\"92B5F8117FBD9BD5738FF168A4FA12CBE284BE834EDE1A7BB44DD8455BA15920\"]},");
        cr.append(
                "\"com.dish.wireless.carrierapp\": {\"carrierIds\": [2518,2519,2525],"
                    + "\"callerSHA256Ids\":"
                    + "[\"2035BAE39454DC27713A7A7B16C233A1A81A64A7434272234EA583939F48F6AC\"]},");
        cr.append(
                "\"com.dish.wireless.boostone\": {\"carrierIds\": [2518,2519,2525],"
                    + "\"callerSHA256Ids\":"
                    + "[\"2035BAE39454DC27713A7A7B16C233A1A81A64A7434272234EA583939F48F6AC\"]}");
        cr.append('}');
        return cr.toString();
    }

    private class CarrierPrivilegeChangeMonitor implements AutoCloseable {
        // CarrierPrivilegesCallback will be triggered upon registration. Filter the first callback
        // here since we really care of the *change* of carrier privileges instead of the content
        private boolean mHasSentPrivilegeChangeCallback = false;
        private CountDownLatch mLatch = new CountDownLatch(1);
        private final TelephonyManager.CarrierPrivilegesCallback mCarrierPrivilegesCallback;

        CarrierPrivilegeChangeMonitor() {
            mCarrierPrivilegesCallback = (privilegedPackageNames, privilegedUids) -> {
                // Ignore the first callback which is triggered upon registration
                if (!mHasSentPrivilegeChangeCallback) {
                    mHasSentPrivilegeChangeCallback = true;
                    return;
                }
                mLatch.countDown();
            };

            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.registerCarrierPrivilegesCallback(
                            SubscriptionManager.getSlotIndex(mTestSub),
                            getContext().getMainExecutor(),
                            mCarrierPrivilegesCallback));
        }

        public void waitForCarrierPrivilegeChanged() throws Exception {
            if (!mLatch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Failed to update carrier privileges");
            }
        }

        @Override
        public void close() throws Exception {
            if(mTelephonyManager != null) {
                ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                        (tm) -> tm.unregisterCarrierPrivilegesCallback(
                                mCarrierPrivilegesCallback));
            }
        }
    }

    private static class CountryChangedReceiver extends BroadcastReceiver {
        private CountDownLatch mLatch = new CountDownLatch(1);

        @Nullable
        private Bundle mBundle;

        @Nullable
        public Bundle getExtras() {
            return mBundle;
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            if (TelephonyManager.ACTION_NETWORK_COUNTRY_CHANGED.equals(intent.getAction())) {
                Log.d(TAG, "testLastKnownCountryIso received ACTION_NETWORK_COUNTRY_CHANGED");
                mBundle = intent.getExtras();
                mLatch.countDown();
            }
        }

        void clearQueue() {
            mLatch = new CountDownLatch(1);
        }

        void waitForIntent() throws Exception {
            // Extend to wait up to 10 seconds to receive CountryChanged Intent.
            mLatch.await(10000, TimeUnit.MILLISECONDS);
        }
    }

    private static class DataEnabledListenerTest extends TelephonyCallback implements
            TelephonyCallback.DataEnabledListener {

        private final Semaphore mThermalDataOnSemaphore = new Semaphore(0);
        private final Semaphore mThermalDataOffSemaphore = new Semaphore(0);
        private boolean mEnabled = false;
        @TelephonyManager.DataEnabledChangedReason
        private int mReason = TelephonyManager.DATA_ENABLED_REASON_UNKNOWN;

        @Override
        public void onDataEnabledChanged(boolean enabled,
                @TelephonyManager.DataEnabledChangedReason int reason) {
            Log.d(TAG, "onDataEnabledChanged: enabled=" + enabled + " reason=" + reason);
            mEnabled = enabled;
            mReason = reason;

            if (mReason == TelephonyManager.DATA_ENABLED_REASON_THERMAL) {
                releaseThermalDataSemaphores();
            }
        }

        public void releaseThermalDataSemaphores() {
            if (mEnabled) {
                try {
                    mThermalDataOnSemaphore.release();
                } catch (Exception e) {
                    Log.e(TAG, "releaseThermalDataSemaphores: Got Exception", e);
                }
            } else {
                try {
                    mThermalDataOffSemaphore.release();
                } catch (Exception e) {
                    Log.e(TAG, "releaseThermalDataSemaphores: Got Exception", e);
                }
            }
        }

        public boolean waitForThermalDataOn() {
            Log.d(TAG, "waitForThermalDataOn()");
            if (mReason == TelephonyManager.DATA_ENABLED_REASON_THERMAL && mEnabled) {
                return true;
            }

            try {
                if (!mThermalDataOnSemaphore.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)) {
                    Log.e(TAG, "Timeout to receive onDataEnabledChanged() callback");
                    return false;
                }
            } catch (Exception ex) {
                Log.e(TAG, "DataEnabledListenerTest waitForThermalDataOn: "
                        + "Got exception", ex);
                return false;
            }
            return true;
        }

        public boolean waitForThermalDataOff() {
            Log.d(TAG, "waitForThermalDataOff()");
            if (mReason == TelephonyManager.DATA_ENABLED_REASON_THERMAL && !mEnabled) {
                return true;
            }

            try {
                if (!mThermalDataOffSemaphore.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)) {
                    Log.e(TAG, "Timeout to receive onDataEnabledChanged() callback");
                    return false;
                }
            } catch (Exception ex) {
                Log.e(TAG, "DataEnabledListenerTest waitForThermalDataOff: "
                        + "Got exception", ex);
                return false;
            }
            return true;
        }

        public void clearDataEnableChanges() {
            Log.d(TAG, "clearDataEnableChanges()");
            mThermalDataOnSemaphore.drainPermits();
            mThermalDataOffSemaphore.drainPermits();
        }
    }

    @Before
    public void setUp() throws Exception {
        mCm = getContext().getSystemService(ConnectivityManager.class);
        mPackageManager = getContext().getPackageManager();
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY));

        mSubscriptionManager = getContext().getSystemService(SubscriptionManager.class);
        mLocationHelper = new LocationHelper(getContext());
        mCarrierConfigManager = getContext().getSystemService(CarrierConfigManager.class);
        mSelfPackageName = getContext().getPackageName();
        mSelfCertHash = getCertHash(mSelfPackageName);
        mTestSub = SubscriptionManager.getDefaultSubscriptionId();
        // If the test subscription is invalid, TelephonyManager APIs may return null
        assumeTrue("Skipping tests because default subscription ID is invalid",
                mTestSub != SubscriptionManager.INVALID_SUBSCRIPTION_ID);
        mTelephonyManager = getContext().getSystemService(TelephonyManager.class)
                .createForSubscriptionId(mTestSub);
        try {
            mTelephonyManager.getHalVersion(TelephonyManager.HAL_SERVICE_RADIO);
        } catch (IllegalStateException e) {
            assumeNoException("Skipping tests because Telephony service is null", e);
        }
        Pair<Integer, Integer> networkHalVersion =
                mTelephonyManager.getHalVersion(TelephonyManager.HAL_SERVICE_NETWORK);
        mNetworkHalVersion = makeRadioVersion(networkHalVersion.first, networkHalVersion.second);
        Pair<Integer, Integer> modemHalVersion =
                mTelephonyManager.getHalVersion(TelephonyManager.HAL_SERVICE_MODEM);
        mModemHalVersion = makeRadioVersion(modemHalVersion.first, modemHalVersion.second);
        Pair<Integer, Integer> simHalVersion =
                mTelephonyManager.getHalVersion(TelephonyManager.HAL_SERVICE_RADIO);
        mConfigHalVersion = makeRadioVersion(simHalVersion.first, simHalVersion.second);
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity(android.Manifest.permission.READ_PHONE_STATE);
        saveAllowedNetworkTypesForAllReasons();
        mLatchForDropBox = new CountDownLatch(1);
        mDropBoxIntentFilter = new IntentFilter();
        mDropBoxIntentFilter.addAction(DropBoxManager.ACTION_DROPBOX_ENTRY_ADDED);
        // Wait previously queued broadcasts to complete before starting the test
        AmUtils.waitForBroadcastBarrier();
    }

    @After
    public void tearDown() throws Exception {
        if (mLocationHelper != null) {
            mLocationHelper.tearDown();
        }
        if (mListener != null) {
            // unregister the listener
            mTelephonyManager.listen(mListener, PhoneStateListener.LISTEN_NONE);
        }
        if (mIsAllowedNetworkTypeChanged) {
            recoverAllowedNetworkType();
        }

        StringBuilder cmdBuilder = new StringBuilder();
        cmdBuilder.append(THERMAL_MITIGATION_COMMAND_BASE).append(DISALLOW_PACKAGE_SUBCOMMAND)
                .append(TELEPHONY_CTS_PACKAGE);
        TelephonyUtils.executeShellCommand(InstrumentationRegistry.getInstrumentation(),
                cmdBuilder.toString());
    }

    private void saveAllowedNetworkTypesForAllReasons() {
        mIsAllowedNetworkTypeChanged = false;
        if (mAllowedNetworkTypesList == null) {
            mAllowedNetworkTypesList = new HashMap<>();
        }
        long allowedNetworkTypesUser = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.getAllowedNetworkTypesForReason(
                        TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER)
        );
        long allowedNetworkTypesPower = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.getAllowedNetworkTypesForReason(
                        TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_POWER)
        );
        long allowedNetworkTypesCarrier = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.getAllowedNetworkTypesForReason(
                        TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_CARRIER)
        );
        long allowedNetworkTypesEnable2g = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.getAllowedNetworkTypesForReason(
                        TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G)
        );
        mAllowedNetworkTypesList.put(TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER,
                allowedNetworkTypesUser);
        mAllowedNetworkTypesList.put(TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_POWER,
                allowedNetworkTypesPower);
        mAllowedNetworkTypesList.put(TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_CARRIER,
                allowedNetworkTypesCarrier);
        mAllowedNetworkTypesList.put(TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G,
                allowedNetworkTypesEnable2g);
    }

    private void recoverAllowedNetworkType() {
        if (mAllowedNetworkTypesList == null) {
            return;
        }
        for (Integer key : mAllowedNetworkTypesList.keySet()) {
            synchronized (mLock) {
                ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                        mTelephonyManager,
                        (tm) -> tm.setAllowedNetworkTypesForReason(
                                key, mAllowedNetworkTypesList.get(key)));
            }
        }
    }

    private String getCertHash(String pkgName) throws Exception {
        try {
            PackageInfo pInfo = mPackageManager.getPackageInfo(pkgName,
                    PackageManager.GET_SIGNATURES
                            | PackageManager.GET_DISABLED_UNTIL_USED_COMPONENTS);
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            return IccUtils.bytesToHexString(md.digest(pInfo.signatures[0].toByteArray()));
        } catch (PackageManager.NameNotFoundException ex) {
            Log.e(TAG, pkgName + " not found", ex);
            throw ex;
        } catch (NoSuchAlgorithmException ex) {
            Log.e(TAG, "Algorithm SHA1 is not found.");
            throw ex;
        }
    }

    /** Checks whether the telephony feature is supported. */
    private boolean hasFeature(String feature) {
        return mPackageManager.hasSystemFeature(feature);
    }

    /** Checks whether the telephony feature is supported. */
    private boolean hasFeatureWithLegacySetting(String feature, int legacySetting) {
        if (mPackageManager.hasSystemFeature(feature)) return true;

        // Check SDK version of the vendor partition.
        final int vendorApiLevel = SystemProperties.getInt(
                "ro.vendor.api_level", Build.VERSION.DEVICE_INITIAL_SDK_INT);
        // Devices shipped with 2024Q2 or later are required to declare FEATURE_TELEPHONY_*
        // for individual sub-features (calling, messaging, data), so there's no need to check
        // the legacy setting.
        if (vendorApiLevel < Build.VENDOR_API_2024_Q2) {
            return getContext().getResources().getBoolean(legacySetting);
        }
        return false;
    }

    private boolean isTestOrInternationalOperator(String operatorNumeric) {
        // Check for test operators (001) and international operators (901).
        return operatorNumeric != null
                && (operatorNumeric.startsWith("001") || operatorNumeric.startsWith("901"));
    }

    @Test
    public void testGetCurrentTtyMode() {
        assumeTrue("Test requires Telephony feature",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        try {
            int currentTtyMode = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, tm -> tm.getCurrentTtyMode(),
                    permission.READ_PRIVILEGED_PHONE_STATE);

            // We are primarily testing that the API can be called without crashing
            // and returns a valid value so the TTY mode can be any of the valid modes:
            assertTrue("Returned TTY mode is invalid: " + currentTtyMode,
                    currentTtyMode == TelephonyManager.TTY_MODE_OFF ||
                            currentTtyMode == TelephonyManager.TTY_MODE_FULL ||
                            currentTtyMode == TelephonyManager.TTY_MODE_HCO ||
                            currentTtyMode == TelephonyManager.TTY_MODE_VCO);

        } catch (Exception e) {
            fail("Calling getCurrentTtyMode failed with exception: " + e.getMessage());
        }
    }

    @Test
    public void testDeviceDataCapable() {
        boolean isDataCapable = mTelephonyManager.isDataCapable();
        // Note: there's no mTelephonyManager.isDeviceDataCapable()
        boolean hasDataFeature = hasFeatureWithLegacySetting(
                PackageManager.FEATURE_TELEPHONY_DATA,
                com.android.internal.R.bool.config_mobile_data_capable);

        assertEquals("isDataCapable is not aligned with FEATURE_TELEPHONY_DATA",
                hasDataFeature, isDataCapable);
    }

    @Test
    public void testDeviceSmsCapable() {
        boolean isSmsCapable = mTelephonyManager.isSmsCapable();
        boolean isDeviceSmsCapable = mTelephonyManager.isDeviceSmsCapable();
        boolean hasMessagingFeature = hasFeatureWithLegacySetting(
                PackageManager.FEATURE_TELEPHONY_MESSAGING,
                com.android.internal.R.bool.config_sms_capable);

        assertEquals("isSmsCapable should return the same as isDeviceSmsCapable",
                isDeviceSmsCapable, isSmsCapable);
        assertEquals("isDeviceSmsCapable is not aligned with FEATURE_TELEPHONY_MESSAGING",
                hasMessagingFeature, isDeviceSmsCapable);
    }

    @Test
    public void testDeviceVoiceCapable() {
        boolean isDeviceVoiceCapable = mTelephonyManager.isDeviceVoiceCapable();
        boolean hasCallingFeature = hasFeatureWithLegacySetting(
                PackageManager.FEATURE_TELEPHONY_CALLING,
                com.android.internal.R.bool.config_voice_capable);

        assertEquals("isDeviceVoiceCapable is not aligned with FEATURE_TELEPHONY_CALLING",
                hasCallingFeature, isDeviceVoiceCapable);
    }

    @Test
    public void testHasCarrierPrivilegesViaCarrierConfigs() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        PersistableBundle carrierConfig = new PersistableBundle();
        try {
            // purge the certs in carrierConfigs first
            carrierConfig.putStringArray(
                    CarrierConfigManager.KEY_CARRIER_CERTIFICATE_STRING_ARRAY, new String[]{});
            changeCarrierPrivileges(false, carrierConfig);
            // verify we don't have privilege through carrierConfigs or Uicc
            assertFalse(
                    "Incorrectly has carrier privileges", mTelephonyManager.hasCarrierPrivileges());

            carrierConfig.putStringArray(
                    CarrierConfigManager.KEY_CARRIER_CERTIFICATE_STRING_ARRAY,
                    new String[]{mSelfCertHash});

            // verify we now have privilege after adding certificate to carrierConfigs
            changeCarrierPrivileges(true, carrierConfig);
            assertTrue("Not have carrier privileges", mTelephonyManager.hasCarrierPrivileges());
        } finally {
            // purge the newly added certificate
            carrierConfig.putStringArray(
                    CarrierConfigManager.KEY_CARRIER_CERTIFICATE_STRING_ARRAY, new String[]{});
            changeCarrierPrivileges(false, carrierConfig);
            // verify we no longer have privilege after removing certificate
            assertFalse(mTelephonyManager.hasCarrierPrivileges());
        }
    }

    @Test
    @RequiresFlagsEnabled(com.android.internal.telephony.flags.Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    public void testHasCarrierPrivilegesWithSegment() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        PersistableBundle carrierConfig = new PersistableBundle();
        try {
            carrierConfig.putStringArray(
                    CarrierConfigManager.KEY_CARRIER_CERTIFICATE_STRING_ARRAY, new String[]{});
            changeCarrierPrivileges(false, carrierConfig);
            assertFalse(
                    "Incorrectly has carrier privileges for segment",
                    mTelephonyManager.hasCarrierPrivilegesForSegment(
                            CarrierPrivilegeAccessRule.SEGMENT_CARRIER_SERVICE));

            carrierConfig.putStringArray(
                    CarrierConfigManager.KEY_CARRIER_CERTIFICATE_STRING_ARRAY,
                    new String[]{mSelfCertHash});

            changeCarrierPrivileges(true, carrierConfig);
            assertTrue(
                    "Does not have carrier privileges for segment",
                    mTelephonyManager.hasCarrierPrivilegesForSegment(
                            CarrierPrivilegeAccessRule.SEGMENT_CARRIER_SERVICE));
            assertFalse(
                    "Should not have carrier privileges for invalid segment -1",
                    mTelephonyManager.hasCarrierPrivilegesForSegment(-1));
            assertFalse(
                    "Should not have carrier privileges for out of bound segment 9999",
                    mTelephonyManager.hasCarrierPrivilegesForSegment(9999));

            carrierConfig.putStringArray(
                    CarrierConfigManager.KEY_CARRIER_CERTIFICATE_STRING_ARRAY, new String[]{});
            changeCarrierPrivileges(false, carrierConfig);
            assertFalse(
                    mTelephonyManager.hasCarrierPrivilegesForSegment(
                            CarrierPrivilegeAccessRule.SEGMENT_CARRIER_SERVICE));
        } finally {
            carrierConfig.putStringArray(
                    CarrierConfigManager.KEY_CARRIER_CERTIFICATE_STRING_ARRAY, new String[]{});
            changeCarrierPrivileges(false, carrierConfig);
        }
    }

    @Test
    @RequiresFlagsEnabled(
            com.android.internal.telephony.flags.Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#hasCarrierPrivilegesForSegment",
            "android.telephony.TelephonyManager#checkCarrierPrivilegesForPackage"
    })
    public void testHasCarrierPrivilegesForSegment_isolatedGranularAccess() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        int slotId = SubscriptionManager.getSlotIndex(mTestSub);
        try {
            // 1. Grant ONLY SEGMENT_READ_DEVICE_IDENTIFIERS (Segment 1) via shell command
            TelephonyUtils.executeShellCommand(
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation(),
                    "cmd phone set-carrier-privilege-segments-override -s "
                            + slotId
                            + " "
                            + mSelfPackageName
                            + " "
                            + CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS);

            // 2. Monolithic privilege remains false (app does not have full carrier privilege)
            assertFalse(
                    "App must not have unsegmented carrier privileges",
                    mTelephonyManager.hasCarrierPrivileges());

            // 3. Positive: the granted segment returns true
            assertTrue(
                    "App must have privilege for the granted segment",
                    mTelephonyManager.hasCarrierPrivilegesForSegment(
                            CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS));

            // 4. Negative / Isolation: non-granted segments return false
            assertFalse(
                    "App must not have privilege for ungranted IMS state segment",
                    mTelephonyManager.hasCarrierPrivilegesForSegment(
                            CarrierPrivilegeAccessRule.SEGMENT_READ_IMS_STATE));

            // 5. Verify checkCarrierPrivilegesForPackage reflects segment isolation
            try (PermissionContext p = TestApis.permissions().withPermission(
                    android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE)) {
                assertEquals(
                        TelephonyManager.CARRIER_PRIVILEGE_STATUS_HAS_ACCESS,
                        mTelephonyManager.checkCarrierPrivilegesForPackage(
                                mSelfPackageName,
                                CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS));

                assertEquals(
                        TelephonyManager.CARRIER_PRIVILEGE_STATUS_NO_ACCESS,
                        mTelephonyManager.checkCarrierPrivilegesForPackage(
                                mSelfPackageName,
                                CarrierPrivilegeAccessRule.SEGMENT_READ_IMS_STATE));
            }
        } finally {
            TelephonyUtils.executeShellCommand(
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation(),
                    "cmd phone clear-carrier-privilege-segments-override -s " + slotId);
        }
    }

    @Test
    @RequiresFlagsEnabled(
            com.android.internal.telephony.flags.Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#hasCarrierPrivilegesForSegment",
            "android.telephony.TelephonyManager#checkCarrierPrivilegesForPackage"
    })
    public void testHasCarrierPrivilegesForSegment_multipleSegmentsAccess() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        int slotId = SubscriptionManager.getSlotIndex(mTestSub);
        try {
            // Grant both SEGMENT_READ_DEVICE_IDENTIFIERS and SEGMENT_READ_IMS_STATE
            TelephonyUtils.executeShellCommand(
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation(),
                    "cmd phone set-carrier-privilege-segments-override -s "
                            + slotId
                            + " "
                            + mSelfPackageName
                            + " "
                            + CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS
                            + ","
                            + CarrierPrivilegeAccessRule.SEGMENT_READ_IMS_STATE);

            // Both granted segments return true
            assertTrue(
                    mTelephonyManager.hasCarrierPrivilegesForSegment(
                            CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS));
            assertTrue(
                    mTelephonyManager.hasCarrierPrivilegesForSegment(
                            CarrierPrivilegeAccessRule.SEGMENT_READ_IMS_STATE));

            // Ungranted segment returns false
            assertFalse(
                    mTelephonyManager.hasCarrierPrivilegesForSegment(
                            CarrierPrivilegeAccessRule.SEGMENT_MANAGE_SUBSCRIPTION_PLANS));
        } finally {
            TelephonyUtils.executeShellCommand(
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation(),
                    "cmd phone clear-carrier-privilege-segments-override -s " + slotId);
        }
    }

    private void changeCarrierPrivileges(boolean gain, PersistableBundle carrierConfig)
            throws Exception {
        if (mTelephonyManager.hasCarrierPrivileges() == gain) {
            Log.w(TAG, "Carrier privileges already " + (gain ? "granted" : "revoked"));
            return;
        }

        try(CarrierPrivilegeChangeMonitor monitor = new CarrierPrivilegeChangeMonitor()) {
            overrideCarrierConfig(carrierConfig);
            monitor.waitForCarrierPrivilegeChanged();
        }
    }

    private void overrideCarrierConfig(PersistableBundle bundle) throws Exception {
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mCarrierConfigManager,
                (cm) -> cm.overrideConfig(mTestSub, bundle));
    }

    private void overrideCarrierConfigWaitChangedEvent(PersistableBundle bundle) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        CarrierConfigManager.CarrierConfigChangeListener listener =
                (logicalSlotIndex, subscriptionId, carrierId, specificCarrierId) ->
                        latch.countDown();

        mCarrierConfigManager.registerCarrierConfigChangeListener(
                getContext().getMainExecutor(), listener);

        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mCarrierConfigManager, (cm) -> cm.overrideConfig(mTestSub, bundle));
            if (!latch.await(5, TimeUnit.SECONDS)) {
                fail("Timeout waiting for carrier config changed");
            }
        } finally {
            mCarrierConfigManager.unregisterCarrierConfigChangeListener(listener);
        }
    }

    @Test
    public void testDevicePolicyApn() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        // These methods aren't accessible to anything except system and phone by design, so we just
        // look for security exceptions here.
        try {
            List<ApnSetting> apns = mTelephonyManager.getDevicePolicyOverrideApns(getContext());
            fail("SecurityException expected");
        } catch (SecurityException e) {
            // expected
        }

        try {
            ApnSetting.Builder builder = new ApnSetting.Builder();

            ApnSetting setting = builder
                    .setEntryName("asdf")
                    .setApnName("asdf")
                    .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                    .build();
            int id = mTelephonyManager.addDevicePolicyOverrideApn(getContext(), setting);
            fail("SecurityException expected");
        } catch (SecurityException e) {
            // expected
        }

        try {
            ApnSetting.Builder builder = new ApnSetting.Builder();

            ApnSetting setting = builder
                    .setEntryName("asdf")
                    .setApnName("asdf")
                    .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                    .build();
            boolean success = mTelephonyManager.modifyDevicePolicyOverrideApn(
                    getContext(), 0, setting);
            fail("SecurityException expected");
        } catch (SecurityException e) {
            // expected
        }
    }

    /**
     * The getter methods here are all related to the information about the telephony.
     * These getters are related to concrete location, phone, service provider company, so
     * it's no need to get details of these information, just make sure they are in right
     * condition(>0 or not null).
     */
    @Test
    public void testTelephonyManagerWithFeatureMapping() {

        // Telephony feature not required.
        assertTrue(
                "Expected network type not unknown",
                mTelephonyManager.getNetworkType() >= TelephonyManager.NETWORK_TYPE_UNKNOWN);
        assertTrue(
                "Phone type should not be none",
                mTelephonyManager.getPhoneType() >= TelephonyManager.PHONE_TYPE_NONE);
        assertTrue(
                "Call state should be idle",
                mTelephonyManager.getCallState() >= TelephonyManager.CALL_STATE_IDLE);

        // The following methods may return any value depending on the state of the device. Simply
        // call them to make sure they do not throw any exceptions.
        mTelephonyManager.getCellLocation();
        mTelephonyManager.getLine1Number();
        mTelephonyManager.getPhoneCount();
        mTelephonyManager.isVoiceCapable();
        mTelephonyManager.isDeviceVoiceCapable();
        mTelephonyManager.isSmsCapable();
        mTelephonyManager.getDeviceSoftwareVersion();

        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getDeviceId());
        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getDeviceId(mTelephonyManager.getSlotIndex()));
        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getDeviceSoftwareVersion(mTelephonyManager.getSlotIndex()));

        // FEATURE_TELEPHONY_DATA required.
        if (hasFeature(PackageManager.FEATURE_TELEPHONY_DATA)) {
            assertTrue(
                    "Data activity should not be none",
                    mTelephonyManager.getDataActivity() >= TelephonyManager.DATA_ACTIVITY_NONE);
            assertTrue(
                    "Data state should not be disconnected",
                    mTelephonyManager.getDataState() >= TelephonyManager.DATA_DISCONNECTED);
            mTelephonyManager.isDataRoamingEnabled();
            mTelephonyManager.getDataEnabled();
            mTelephonyManager.getNetworkSpecifier();
            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.isDataConnectionAllowed());
        }

        //FEATURE_TELEPHONY_RADIO_ACCESS required.
        if (hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS)) {
            mTelephonyManager.getNetworkCountryIso();
            mTelephonyManager.getSignalStrength();
            mTelephonyManager.getNetworkOperatorName();
            mTelephonyManager.getNetworkOperator();
            mTelephonyManager.isNetworkRoaming();
            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.isManualNetworkSelectionAllowed());
            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.getManualNetworkSelectionPlmn());
            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.isAnyRadioPoweredOn());
        }

        //FEATURE_TELEPHONY_MESSAGING
        if (hasFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING)) {
            // Make sure devices without MMS service won't fail on this
            if (mTelephonyManager.getPhoneType() != TelephonyManager.PHONE_TYPE_NONE) {
                assertFalse(
                        "MMS user agent should not be empty",
                        mTelephonyManager.getMmsUserAgent().isEmpty());
                assertFalse(
                        "getMmsUAProfUrl should not be empty",
                        mTelephonyManager.getMmsUAProfUrl().isEmpty());
            }
            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    TelephonyManager::getDefaultRespondViaMessageApplication);
            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    TelephonyManager::getAndUpdateDefaultRespondViaMessageApplication);
        }

        //FEATURE_TELEPHONY_CALLING required
        if (hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING)) {
            mTelephonyManager.getVoiceMailNumber();
            mTelephonyManager.getVoiceMailAlphaTag();
            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.getPhoneAccountHandle());
        }

        //FEATURE_TELEPHONY_IMS required
        if (hasFeature(PackageManager.FEATURE_TELEPHONY_IMS)) {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.resetIms(tm.getSlotIndex()));
        }

        ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.getImei());
        if (mModemHalVersion >= RADIO_HAL_VERSION_2_1) {
            ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.getPrimaryImei());
        }
        ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.getImei(mTelephonyManager.getSlotIndex()));

        TelecomManager telecomManager = getContext().getSystemService(TelecomManager.class);
        PhoneAccountHandle defaultAccount = telecomManager
                .getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL);
        if (hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING)) {
            mTelephonyManager.getVoicemailRingtoneUri(defaultAccount);
            mTelephonyManager.isVoicemailVibrationEnabled(defaultAccount);
        }
        if (hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION)) {
            mTelephonyManager.getSubscriptionId(defaultAccount);
        }

        // FEATURE_TELEPHONY_SUBSCRIPTION required.
        if (hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION)) {
            assertTrue(
                    "SIM state should not be unknown",
                    mTelephonyManager.getSimState() >= TelephonyManager.SIM_STATE_UNKNOWN);

            for (int i = 0; i < mTelephonyManager.getPhoneCount(); ++i) {
                assertTrue(
                        "SIM" + i + " state should not be unknown",
                        mTelephonyManager.getSimState(i) >= TelephonyManager.SIM_STATE_UNKNOWN);
            }

            mTelephonyManager.getSimOperatorName();
            mTelephonyManager.getSimCarrierId();
            mTelephonyManager.getSimCarrierIdName();
            mTelephonyManager.getSimSpecificCarrierId();
            mTelephonyManager.getSimSpecificCarrierIdName();
            mTelephonyManager.getCarrierIdFromSimMccMnc();
            mTelephonyManager.getSimCountryIso();
            mTelephonyManager.getCarrierConfig();
            mTelephonyManager.getSimOperator();

            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.getSimSerialNumber());
            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.getSubscriberId());
            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.getNai());

            // Verify TelephonyManager.getCarrierPrivilegeStatus
            List<Integer> validCarrierPrivilegeStatus = new ArrayList<>();
            validCarrierPrivilegeStatus.add(TelephonyManager.CARRIER_PRIVILEGE_STATUS_HAS_ACCESS);
            validCarrierPrivilegeStatus.add(TelephonyManager.CARRIER_PRIVILEGE_STATUS_NO_ACCESS);
            validCarrierPrivilegeStatus.add(
                    TelephonyManager.CARRIER_PRIVILEGE_STATUS_RULES_NOT_LOADED);
            validCarrierPrivilegeStatus.add(
                    TelephonyManager.CARRIER_PRIVILEGE_STATUS_ERROR_LOADING_RULES);
            int carrierPrivilegeStatusResult = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.getCarrierPrivilegeStatus(Process.myUid()));
            assertTrue(
                    "carrierPrivilegeStatusResult "
                            + carrierPrivilegeStatusResult
                            + " is not valid",
                    validCarrierPrivilegeStatus.contains(carrierPrivilegeStatusResult));

            // Verify TelephonyManager.getCarrierPrivilegedPackagesForAllActiveSubscriptions
            List<String> resultForGetCarrierPrivilegedApis =
                    ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                            (tm) -> tm.getCarrierPrivilegedPackagesForAllActiveSubscriptions());
            assertNotNull(
                    "resultForGetCarrierPrivilegedApis should not be null",
                    resultForGetCarrierPrivilegedApis);
            for (String result : resultForGetCarrierPrivilegedApis) {
                assertFalse(
                        "resultForGetCarrierPrivilegedApis should not be empty",
                        TextUtils.isEmpty(result));
            }

            // Verify getImei/getSubscriberId/getIccAuthentication:
            // With app ops permission USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER, should not throw
            // SecurityException.
            try {
                setAppOpsPermissionAllowed(true, OPSTR_USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER);

                mTelephonyManager.getImei();
                if (mModemHalVersion >= RADIO_HAL_VERSION_2_1) {
                    mTelephonyManager.getPrimaryImei();
                }

                mTelephonyManager.getSubscriberId();
                mTelephonyManager.getIccAuthentication(
                        TelephonyManager.APPTYPE_USIM, TelephonyManager.AUTHTYPE_EAP_AKA, "");
            } catch (UnsupportedOperationException ex) {
                // EAP-AKA not supported on this device
            } finally {
                setAppOpsPermissionAllowed(false, OPSTR_USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER);
            }

            // Verify getIccAuthentication:
            // With app ops permission USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER, should not throw
            // SecurityException.
            try {
                setAppOpsPermissionAllowed(true, OPSTR_USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER);

                mTelephonyManager.getIccAuthentication(
                        TelephonyManager.APPTYPE_USIM, TelephonyManager.AUTHTYPE_GBA_BOOTSTRAP, "");
            } catch (UnsupportedOperationException ex) {
                // GBA not supported on this device
            } finally {
                setAppOpsPermissionAllowed(false, OPSTR_USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER);
            }

            // Verify getIccAuthentication:
            // With app ops permission USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER, should not throw
            // SecurityException.
            try {
                setAppOpsPermissionAllowed(true, OPSTR_USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER);

                mTelephonyManager.getIccAuthentication(
                        TelephonyManager.APPTYPE_USIM,
                        TelephonyManager.AUTHTYPE_GBA_NAF_KEY_EXTERNAL,
                        "");
            } catch (UnsupportedOperationException ex) {
                // GBA not supported on this device
            } finally {
                setAppOpsPermissionAllowed(false, OPSTR_USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER);
            }
        }
    }

    @Test
    public void testGetCallForwarding() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        List<Integer> callForwardingReasons = new ArrayList<>();
        callForwardingReasons.add(CallForwardingInfo.REASON_UNCONDITIONAL);
        callForwardingReasons.add(CallForwardingInfo.REASON_BUSY);
        callForwardingReasons.add(CallForwardingInfo.REASON_NO_REPLY);
        callForwardingReasons.add(CallForwardingInfo.REASON_NOT_REACHABLE);
        callForwardingReasons.add(CallForwardingInfo.REASON_ALL);
        callForwardingReasons.add(CallForwardingInfo.REASON_ALL_CONDITIONAL);

        Set<Integer> callForwardingErrors = new HashSet<Integer>();
        callForwardingErrors.add(TelephonyManager.CallForwardingInfoCallback
                .RESULT_ERROR_FDN_CHECK_FAILURE);
        callForwardingErrors.add(TelephonyManager.CallForwardingInfoCallback.RESULT_ERROR_UNKNOWN);
        callForwardingErrors.add(TelephonyManager.CallForwardingInfoCallback
                .RESULT_ERROR_NOT_SUPPORTED);

        for (int callForwardingReasonToGet : callForwardingReasons) {
            Log.d(TAG, "[testGetCallForwarding] callForwardingReasonToGet: "
                    + callForwardingReasonToGet);
            AtomicReference<CallForwardingInfo> receivedForwardingInfo = new AtomicReference<>();
            AtomicReference<Integer> receivedErrorCode = new AtomicReference<>();
            CountDownLatch latch = new CountDownLatch(1);
            TelephonyManager.CallForwardingInfoCallback callback =
                    new TelephonyManager.CallForwardingInfoCallback() {
                        @Override
                        public void onCallForwardingInfoAvailable(CallForwardingInfo info) {
                            receivedForwardingInfo.set(info);
                            latch.countDown();
                        }

                        @Override
                        public void onError(int error) {
                            receivedErrorCode.set(error);
                            latch.countDown();
                        }
            };
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.getCallForwarding(callForwardingReasonToGet,
                            getContext().getMainExecutor(), callback));

            assertTrue(
                    "get call forwarding timeout",
                    latch.await(TIMEOUT_FOR_NETWORK_OPS, TimeUnit.MILLISECONDS));
            // Make sure only one of the callbacks gets invoked
            assertTrue(
                    "Only one of the callbacks should get invoked",
                    (receivedForwardingInfo.get() != null) ^ (receivedErrorCode.get() != null));
            if (receivedForwardingInfo.get() != null) {
                CallForwardingInfo info = receivedForwardingInfo.get();
                assertTrue("Got reason not in expected set:" + info.getReason(),
                        callForwardingReasons.contains(info.getReason()));
                if (info.isEnabled()) {
                    assertNotNull("Phone number is null", info.getNumber());
                    assertTrue("Got negative timeoutSeconds=" + info.getTimeoutSeconds(),
                            info.getTimeoutSeconds() >= 0);
                }
            }

            if (receivedErrorCode.get() != null) {
                assertTrue("Got code not in expected set:" + receivedErrorCode.get(),
                        callForwardingErrors.contains(receivedErrorCode.get()));
            }
        }
    }

    @Test
    public void testSetCallForwarding() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        List<Integer> callForwardingReasons = new ArrayList<>();
        callForwardingReasons.add(CallForwardingInfo.REASON_UNCONDITIONAL);
        callForwardingReasons.add(CallForwardingInfo.REASON_BUSY);
        callForwardingReasons.add(CallForwardingInfo.REASON_NO_REPLY);
        callForwardingReasons.add(CallForwardingInfo.REASON_NOT_REACHABLE);
        callForwardingReasons.add(CallForwardingInfo.REASON_ALL);
        callForwardingReasons.add(CallForwardingInfo.REASON_ALL_CONDITIONAL);

        // Enable Call Forwarding
        for (int callForwardingReasonToEnable : callForwardingReasons) {
            CountDownLatch latch = new CountDownLatch(1);
            // Disregard success or failure; just make sure it reports back.
            Consumer<Integer> ignoringResultListener = (x) -> latch.countDown();

            final CallForwardingInfo callForwardingInfoToEnable = new CallForwardingInfo(
                    true,
                    callForwardingReasonToEnable,
                    TEST_FORWARD_NUMBER,
                    // time seconds
                    1);
            Log.d(TAG, "[testSetCallForwarding] Enable Call Forwarding. Reason: "
                    + callForwardingReasonToEnable + " Number: " + TEST_FORWARD_NUMBER
                    + " Time Seconds: 1");
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setCallForwarding(callForwardingInfoToEnable,
                            getContext().getMainExecutor(), ignoringResultListener));
            // TODO: this takes way too long on a real network (upwards of 40s).
            // assertTrue("No response for forwarding for reason " + callForwardingReasonToEnable,
            //        latch.await(TIMEOUT_FOR_NETWORK_OPS * 3, TimeUnit.MILLISECONDS));
        }

        // Disable Call Forwarding
        for (int callForwardingReasonToDisable : callForwardingReasons) {
            CountDownLatch latch = new CountDownLatch(1);
            // Disregard success or failure; just make sure it reports back.
            Consumer<Integer> ignoringResultListener = (x) -> latch.countDown();

            final CallForwardingInfo callForwardingInfoToDisable = new CallForwardingInfo(
                    false,
                    callForwardingReasonToDisable,
                    TEST_FORWARD_NUMBER,
                    // time seconds
                    1);
            Log.d(TAG, "[testSetCallForwarding] Disable Call Forwarding. Reason: "
                    + callForwardingReasonToDisable + " Number: " + TEST_FORWARD_NUMBER
                    + " Time Seconds: 1");
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setCallForwarding(callForwardingInfoToDisable,
                            getContext().getMainExecutor(), ignoringResultListener));
            // TODO: this takes way too long on a real network (upwards of 40s).
            //assertTrue("No response for forwarding for reason " + callForwardingReasonToDisable,
            //        latch.await(TIMEOUT_FOR_NETWORK_OPS * 3, TimeUnit.MILLISECONDS));
        }
    }

    @Test
    public void testGetCallWaitingStatus() throws Exception {
        if (!mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING)) {
            Log.d(TAG, "skipping test on device without FEATURE_TELEPHONY_CALLING present");
            return;
        }

        Set<Integer> validCallWaitingStatuses = new HashSet<Integer>();
        validCallWaitingStatuses.add(TelephonyManager.CALL_WAITING_STATUS_ENABLED);
        validCallWaitingStatuses.add(TelephonyManager.CALL_WAITING_STATUS_DISABLED);
        validCallWaitingStatuses.add(TelephonyManager.CALL_WAITING_STATUS_UNKNOWN_ERROR);
        validCallWaitingStatuses.add(TelephonyManager.CALL_WAITING_STATUS_NOT_SUPPORTED);
        validCallWaitingStatuses.add(TelephonyManager.CALL_WAITING_STATUS_FDN_CHECK_FAILURE);

        LinkedBlockingQueue<Integer> callWaitingStatusResult = new LinkedBlockingQueue<>(1);
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager, (tm) -> tm.getCallWaitingStatus(getContext().getMainExecutor(),
                        callWaitingStatusResult::offer));
        assertTrue(
                "callWaitingStatusResult is not expected",
                validCallWaitingStatuses.contains(
                        callWaitingStatusResult.poll(
                                TIMEOUT_FOR_NETWORK_OPS, TimeUnit.MILLISECONDS)));
    }

    @Test
    public void testSetCallWaitingStatus() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        Set<Integer> validCallWaitingErrors = new HashSet<Integer>();
        validCallWaitingErrors.add(TelephonyManager.CALL_WAITING_STATUS_UNKNOWN_ERROR);
        validCallWaitingErrors.add(TelephonyManager.CALL_WAITING_STATUS_NOT_SUPPORTED);
        validCallWaitingErrors.add(TelephonyManager.CALL_WAITING_STATUS_FDN_CHECK_FAILURE);
        Executor executor = getContext().getMainExecutor();
        {
            LinkedBlockingQueue<Integer> callWaitingResult = new LinkedBlockingQueue<>(1);

            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setCallWaitingEnabled(true, executor, callWaitingResult::offer));
            Integer result = callWaitingResult.poll(TIMEOUT_FOR_NETWORK_OPS, TimeUnit.MILLISECONDS);
            assertNotNull("Never got callback from set call waiting", result);
            if (result != TelephonyManager.CALL_WAITING_STATUS_ENABLED) {
                assertTrue("Call waiting callback got an invalid value: " + result,
                        validCallWaitingErrors.contains(result));
            }
        }

        {
            LinkedBlockingQueue<Integer> callWaitingResult = new LinkedBlockingQueue<>(1);

            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setCallWaitingEnabled(false, executor, callWaitingResult::offer));
            Integer result = callWaitingResult.poll(TIMEOUT_FOR_NETWORK_OPS, TimeUnit.MILLISECONDS);
            assertNotNull("Never got callback from set call waiting", result);
            if (result != TelephonyManager.CALL_WAITING_STATUS_DISABLED) {
                assertTrue("Call waiting callback got an invalid value: " + result,
                        validCallWaitingErrors.contains(result));
            }
        }
    }

    @Test
    public void testGetHalVersion() {
        Pair<Integer, Integer> halversion;
        for (int i = TelephonyManager.HAL_SERVICE_DATA;
                i <= TelephonyManager.HAL_SERVICE_IMS; i++) {
            halversion = mTelephonyManager.getHalVersion(i);

            if (halversion.equals(TelephonyManager.HAL_VERSION_UNSUPPORTED)) continue;

            // The version must be valid, and the versions start with 1.0
            assertFalse("Invalid HAL Version (" + halversion + ") of service (" + i + ")",
                    halversion.first < 1 || halversion.second < 0);
        }
    }

    @Test
    public void testCreateForPhoneAccountHandle() {
        if (!mTelephonyManager.isDeviceVoiceCapable()) {
            Log.d(TAG, "Skipping test that requires device to be voice capable");
            return;
        }
        int subId = SubscriptionManager.getDefaultDataSubscriptionId();
        if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            Log.d(TAG, "Skipping test that requires DefaultDataSubscriptionId setting");
            return;
        }

        TelecomManager telecomManager = getContext().getSystemService(TelecomManager.class);
        PhoneAccountHandle handle =
                telecomManager.getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL);
        TelephonyManager telephonyManager = mTelephonyManager.createForPhoneAccountHandle(handle);
        assertNotNull("telephonyManager is null", telephonyManager);
        String globalSubscriberId = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.getSubscriberId());
        String localSubscriberId = ShellIdentityUtils.invokeMethodWithShellPermissions(
                telephonyManager, (tm) -> tm.getSubscriberId());
        assertEquals(
                "globalSubscriberId is not equal to localSubscriberId",
                globalSubscriberId,
                localSubscriberId);
    }

    @Test
    public void testCreateForPhoneAccountHandle_InvalidHandle(){
        PhoneAccountHandle handle =
                new PhoneAccountHandle(new ComponentName("com.example.foo", "bar"), "baz");
        assertNull(
                "Phone account handle is not null",
                mTelephonyManager.createForPhoneAccountHandle(handle));
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#getPhoneAccountHandle"})
    public void testGetPhoneAccountHandle() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        TelecomManager telecomManager = getContext().getSystemService(TelecomManager.class);
        List<PhoneAccountHandle> callCapableAccounts = telecomManager
                .getCallCapablePhoneAccounts();
        try {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .adoptShellPermissionIdentity(
                        android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            PhoneAccountHandle phoneAccountHandle = mTelephonyManager.getPhoneAccountHandle();
            assertTrue(
                    "phoneAccountHandle is not in capable phone accounts",
                    callCapableAccounts.contains(phoneAccountHandle));
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    /**
     * Tests that the phone count returned is valid.
     */
    @Test
    public void testGetPhoneCount() {
        int phoneCount = mTelephonyManager.getPhoneCount();
        int phoneType = mTelephonyManager.getPhoneType();
        switch (phoneType) {
            case TelephonyManager.PHONE_TYPE_GSM:
                assertTrue("Phone count should be > 0", phoneCount > 0);
                break;
            case TelephonyManager.PHONE_TYPE_NONE:
                assertTrue("Phone count should be >= 0", phoneCount >= 0);
                break;
            default:
                throw new IllegalArgumentException("Did you add a new phone type? " + phoneType);
        }
    }

    /**
     * Tests that the device properly reports either a valid IMEI, or a valid MAC address if only a
     * WiFi device. At least one of them must be valid.
     */
    @Test
    public void testGetDeviceId() {
        String deviceId = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getDeviceId());
        verifyDeviceId(deviceId);
    }

    /**
     * Tests the max number of active SIMs method
     */
    @Test
    public void testGetMaxNumberOfSimultaneouslyActiveSims() {
        int maxNum = mTelephonyManager.getMaxNumberOfSimultaneouslyActiveSims();
        assertTrue("Max simultaneously active sim is " + maxNum, maxNum >= 1);
    }

    /**
     * Tests that the device properly reports either a valid IMEI or a valid MAC address if only a
     * WiFi device. At least one of them must be valid.
     */
    @Test
    public void testGetDeviceIdForSlot() {
        String deviceId = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getDeviceId(mTelephonyManager.getSlotIndex()));
        verifyDeviceId(deviceId);
        // Also verify that no exception is thrown for any slot index (including invalid ones)
        for (int i = -1; i <= mTelephonyManager.getPhoneCount(); i++) {
            // The compiler error 'local variables referenced from a lambda expression must be final
            // or effectively final' is reported when using i, so assign it to a final variable.
            final int currI = i;
            ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.getDeviceId(currI));
        }
    }

    private void verifyDeviceId(String deviceId) {
        if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            assertImei(deviceId);
        } else if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)) {
            assertSerialNumber();
            assertMacAddress(getWifiMacAddress());
        } else if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)) {
            assertSerialNumber();
            assertMacAddress(getBluetoothMacAddress());
        } else if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_ETHERNET)) {
            assertTrue(
                    "getNetworkInfo is null",
                    mCm.getNetworkInfo(ConnectivityManager.TYPE_ETHERNET) != null);
        }
    }

    private static void assertImei(String id) {
        assertFalse("Imei should not be empty or null", TextUtils.isEmpty(id));
        // IMEI must have 15 digits.
        String imeiPattern = "[0-9]{15}";
        String invalidPattern = "[0]{15}";
        assertTrue("IMEI " + id + " does not match pattern " + imeiPattern,
                Pattern.matches(imeiPattern, id));
        assertFalse("IMEI " + id + " must not be a zero sequence" + invalidPattern,
                Pattern.matches(invalidPattern, id));
        // 15th digit must be a check digit.
        assertImeiCheckDigit(id);
    }

    private static void assertImeiCheckDigit(String deviceId) {
        int expectedCheckDigit = getLuhnCheckDigit(deviceId.substring(0, 14));
        int actualCheckDigit = Character.digit(deviceId.charAt(14), 10);
        assertEquals("Incorrect check digit for " + deviceId, expectedCheckDigit, actualCheckDigit);
    }

    /**
     * Use decimal value (0-9) to index into array to get sum of its digits
     * needed by Lunh check.
     *
     * Example: DOUBLE_DIGIT_SUM[6] = 3 because 6 * 2 = 12 => 1 + 2 = 3
     */
    private static final int[] DOUBLE_DIGIT_SUM = {0, 2, 4, 6, 8, 1, 3, 5, 7, 9};

    /**
     * Calculate the check digit by starting from the right, doubling every
     * each digit, summing all the digits including the doubled ones, and
     * finding a number to make the sum divisible by 10.
     *
     * @param deviceId not including the check digit
     * @return the check digit
     */
    private static int getLuhnCheckDigit(String deviceId) {
        int sum = 0;
        int dontDoubleModulus = deviceId.length() % 2;
        for (int i = deviceId.length() - 1; i >= 0; --i) {
            int digit = Character.digit(deviceId.charAt(i), 10);
            if (i % 2 == dontDoubleModulus) {
                sum += digit;
            } else {
                sum += DOUBLE_DIGIT_SUM[digit];
            }
        }
        sum %= 10;
        return sum == 0 ? 0 : 10 - sum;
    }

    private void assertSerialNumber() {
        String serial = ShellIdentityUtils.invokeStaticMethodWithShellPermissions(
                Build::getSerial);
        assertNotNull("Non-telephony devices must have a Build.getSerial() number.",
                serial);
        assertTrue("Hardware id must be alphanumeric.",
                Pattern.matches("[0-9A-Za-z.,_-]+", serial));
    }

    private void assertMacAddress(String macAddress) {
        String macPattern = "([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}";
        assertTrue("MAC Address " + macAddress + " does not match pattern " + macPattern,
                Pattern.matches(macPattern, macAddress));
    }

    /** @return mac address which requires the WiFi system to be enabled */
    private String getWifiMacAddress() {
        WifiManager wifiManager = getContext().getSystemService(WifiManager.class);

        if (wifiManager.isWifiEnabled()) {
            return wifiManager.getConnectionInfo().getMacAddress();
        } else {
            try {
                runWithShellPermissionIdentity(() -> wifiManager.setWifiEnabled(true));

                return wifiManager.getConnectionInfo().getMacAddress();

            } finally {
                runWithShellPermissionIdentity(() -> wifiManager.setWifiEnabled(false));
            }
        }
    }

    private String getBluetoothMacAddress() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            return "";
        }

        return adapter.getAddress();
    }

    private static final String ISO_COUNTRY_CODE_PATTERN = "[a-z]{2}";

    @Test
    @ApiTest(apis = "android.telephony.TelephonyManager#getNetworkCountryIso")
    public void testGetNetworkCountryIso() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        String operatorNumeric = mTelephonyManager.getNetworkOperator();
        if (!isTestOrInternationalOperator(operatorNumeric)) {
            String countryCode = mTelephonyManager.getNetworkCountryIso();
            ServiceState serviceState = mTelephonyManager.getServiceState();
            if (serviceState != null
                    && (serviceState.getState() == ServiceState.STATE_IN_SERVICE
                            || serviceState.getState() == ServiceState.STATE_EMERGENCY_ONLY)) {
                assertTrue(
                        "Country code '"
                                + countryCode
                                + "' did not match "
                                + ISO_COUNTRY_CODE_PATTERN,
                        Pattern.matches(ISO_COUNTRY_CODE_PATTERN, countryCode));
            } else {
                assertTrue(
                        "Country code could be empty when out of service",
                        Pattern.matches(ISO_COUNTRY_CODE_PATTERN, countryCode)
                                || TextUtils.isEmpty(countryCode));
            }
        }

        Set<Integer> checkedSlots = new HashSet<>();
        int[] allSubs = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mSubscriptionManager, (sm) -> sm.getActiveSubscriptionIdList());
        for (int subId : allSubs) {
            TelephonyManager tm = mTelephonyManager.createForSubscriptionId(subId);
            int slot = SubscriptionManager.getSlotIndex(subId);
            checkedSlots.add(slot);

            operatorNumeric = tm.getNetworkOperator();
            if (isTestOrInternationalOperator(operatorNumeric)) continue;

            String countryCode = mTelephonyManager.getNetworkCountryIso(slot);
            ServiceState serviceState = tm.getServiceState();
            if (serviceState != null && (serviceState.getState()
                    == ServiceState.STATE_IN_SERVICE || serviceState.getState()
                    == ServiceState.STATE_EMERGENCY_ONLY)) {
                assertTrue(
                        "Country code '"
                                + countryCode
                                + "' did not match "
                                + ISO_COUNTRY_CODE_PATTERN
                                + " for slot "
                                + slot,
                        Pattern.matches(ISO_COUNTRY_CODE_PATTERN, countryCode));
            } else {
                assertTrue("Country code could be empty when out of service",
                        Pattern.matches(ISO_COUNTRY_CODE_PATTERN, countryCode)
                        || TextUtils.isEmpty(countryCode));
            }
        }

        // Iterate over the remaining slots without active subscriptions.
        for (int slot = 0; slot < mTelephonyManager.getPhoneCount(); slot++) {
            if (checkedSlots.contains(slot)) continue;
            String countryCode = mTelephonyManager.getNetworkCountryIso(slot);
            assertTrue(
                    "Country code must match " + ISO_COUNTRY_CODE_PATTERN + " or empty",
                    Pattern.matches(ISO_COUNTRY_CODE_PATTERN, countryCode)
                            || TextUtils.isEmpty(countryCode));
        }
    }

    @Test
    public void testSetSystemSelectionChannels() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assumeFalse(hasFeature(PackageManager.FEATURE_WATCH));

        // Get initial list of system selection channels if the API is available
        List<RadioAccessSpecifier> initialSpecifiers = tryGetSystemSelectionChannels();
        // TODO (b/189255895): Don't allow empty or null channels once API is enforced in U.
        boolean getAvailable = initialSpecifiers != null && !initialSpecifiers.isEmpty();
        Log.d(TAG, "getSystemSelectionChannels is " + (getAvailable ? "" : "not ") + "available.");

        try {
            List<RadioAccessSpecifier> validSpecifiers = new ArrayList<>();
            List<RadioAccessSpecifier> specifiers;
            for (int accessNetworkType : TelephonyUtils.ALL_BANDS.keySet()) {
                List<Integer> validBands = new ArrayList<>();
                for (int band : TelephonyUtils.ALL_BANDS.get(accessNetworkType)) {
                    // Set each band to see which ones are supported by the modem
                    RadioAccessSpecifier specifier = new RadioAccessSpecifier(
                            accessNetworkType, new int[]{band}, new int[]{});
                    boolean success = trySetSystemSelectionChannels(
                            Collections.singletonList(specifier), true);
                    if (success) {
                        validBands.add(band);

                        // Try calling the API that doesn't provide feedback.
                        // We have no way of knowing if it succeeds; just make sure nothing crashes.
                        trySetSystemSelectionChannels(Collections.singletonList(specifier), false);

                        if (getAvailable) {
                            // Assert that we get back the value we set.
                            specifiers = tryGetSystemSelectionChannels();
                            assertNotNull("specifiers is null", specifiers);
                            assertEquals(
                                    "unexpected size " + specifiers.size(), 1, specifiers.size());
                            assertEquals("specifier is not same", specifier, specifiers.get(0));
                        }
                    }
                }
                if (!validBands.isEmpty()) {
                    validSpecifiers.add(new RadioAccessSpecifier(accessNetworkType,
                            validBands.stream().mapToInt(i -> i).toArray(), new int[]{}));
                }
            }

            // Call setSystemSelectionChannels with an empty list and verify no error
            if (!trySetSystemSelectionChannels(Collections.emptyList(), true)) {
                // TODO (b/189255895): Reset initial system selection channels on failure
                fail("Failed to call setSystemSelectionChannels with an empty list.");
            }

            // Verify that getSystemSelectionChannels returns all valid specifiers
            specifiers = tryGetSystemSelectionChannels();
            // TODO (b/189255895): Uncomment in U after getSystemSelectionChannels is enforced
            //assertNotNull(specifiers);
            //assertEquals(specifiers.size(), validSpecifiers.size());
            //assertTrue(specifiers.containsAll(validSpecifiers));

            // Call setSystemSelectionChannels with all valid specifiers to test batch operations
            if (!trySetSystemSelectionChannels(validSpecifiers, true)) {
                // TODO (b/189255895): Reset initial system selection channels on failure
                // TODO (b/189255895): Fail once setSystemSelectionChannels is enforced properly
                Log.e(TAG, "Failed to call setSystemSelectionChannels with all valid specifiers.");
            }
        } finally {
            // Reset the values back to the original.
            if (getAvailable) {
                trySetSystemSelectionChannels(initialSpecifiers, true);
            }
        }
    }

    @Test
    public void testGetSystemSelectionChannels_noPermission_shouldThrowException() {
        assumeTrue(hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assumeFalse(hasFeature(PackageManager.FEATURE_WATCH));

        assertThrows(SecurityException.class, () -> mTelephonyManager.getSystemSelectionChannels());
    }

    @Test
    public void testSetSystemSelectionChannels_noPermission_shouldThrowException() {
        assumeTrue(hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assumeFalse(hasFeature(PackageManager.FEATURE_WATCH));

        assertThrows(SecurityException.class, () -> mTelephonyManager.setSystemSelectionChannels(
                Collections.singletonList(
                        new RadioAccessSpecifier(TelephonyManager.NETWORK_TYPE_LTE,
                                new int[] {1}, new int[] {}))));
    }

    private List<RadioAccessSpecifier> tryGetSystemSelectionChannels() {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity();
        List<RadioAccessSpecifier> channels = null;
        try {
            channels = mTelephonyManager.getSystemSelectionChannels();
        } catch (IllegalStateException ignored) {
            // TODO (b/189255895): Reset and fail in U after getSystemSelectionChannels is enforced
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
        return channels;
    }

    private boolean trySetSystemSelectionChannels(List<RadioAccessSpecifier> specifiers,
            boolean useCallback) {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity();
        boolean success = false;
        try {
            if (useCallback) {
                LinkedBlockingQueue<Boolean> queue = new LinkedBlockingQueue<>(1);
                // This is a oneway binder call, meaning we may return before the permission check
                // happens. Hold shell permissions until we get a response.
                mTelephonyManager.setSystemSelectionChannels(
                        specifiers, getContext().getMainExecutor(), queue::offer);
                Boolean result = queue.poll(2000, TimeUnit.MILLISECONDS);

                // Ensure we get a result
                assertNotNull("result is null", result);
                success = result;
            } else {
                mTelephonyManager.setSystemSelectionChannels(specifiers);
                success = true;
            }
        } catch (InterruptedException e) {
            // TODO (b/189255895): Reset initial system selection channels on failure
            fail("setSystemSelectionChannels interrupted.");
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
        return success;
    }

    @Test
    public void testGetSimCountryIso() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        String countryCode = mTelephonyManager.getSimCountryIso();
        if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) &&
                !countryCode.isEmpty()) {
            assertTrue("Country code '" + countryCode + "' did not match "
                            + ISO_COUNTRY_CODE_PATTERN,
                    Pattern.matches(ISO_COUNTRY_CODE_PATTERN, countryCode));
        } else {
            // Non-telephony may still have the property defined if it has a SIM.
        }
    }

    @Test
    public void testResetSettings() throws Exception {
        UserManager userManager = getContext().getSystemService(UserManager.class);

        boolean canChangeMobileNetworkSettings = userManager != null
                && !userManager.hasUserRestriction(UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS);
        assertTrue("Primary user must be able to configure mobile networks to pass this test",
                canChangeMobileNetworkSettings);
        boolean initialDataSetting = isDataEnabled();

        //First check permissions are correct
        try {
            mTelephonyManager.resetSettings();
            fail("TelephonyManager#resetSettings requires the"
                    + " android.Manifest.permission.NETWORK_SETTINGS permission");
        } catch (SecurityException e) {
            //expected
        }
        // and then do a reset to move data to default.
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                TelephonyManager::resetSettings,
                android.Manifest.permission.NETWORK_SETTINGS,
                android.Manifest.permission.MODIFY_PHONE_STATE);
        // This may timeout because the default is equal to the initial data setting, but there is
        // no way to definitively check what the default should be, so assume the default will be
        // set within TOLERANCE time.
        TelephonyUtils.pollUntilTrue(() -> initialDataSetting != isDataEnabled(), 5 /*times*/,
                TOLERANCE/5 /*timeout per poll*/);

        boolean defaultDataSetting = isDataEnabled();

        // set data to not the default!
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.setDataEnabled(!defaultDataSetting));
        assertTrue("Data enable change didn't work",
                TelephonyUtils.pollUntilTrue(() -> defaultDataSetting != isDataEnabled(),
                        5 /*times*/, TOLERANCE/5 /*timeout per poll*/));

        // and then do a reset to move data to default again.
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                TelephonyManager::resetSettings,
                android.Manifest.permission.NETWORK_SETTINGS,
                android.Manifest.permission.MODIFY_PHONE_STATE);

        assertTrue("resetSettings did not reset default data",
                TelephonyUtils.pollUntilTrue(() -> defaultDataSetting == isDataEnabled(),
                        5 /*times*/, TOLERANCE/5 /*timeout per poll*/));
    }

    @Test
    public void testNetworkTypeMatchesDataNetworkType() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertEquals(
                "Network type is not same as data network type",
                mTelephonyManager.getDataNetworkType(),
                mTelephonyManager.getNetworkType());
    }

    @Test
    public void testNetworkTypeMatchesCellIdentity() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        mLocationHelper.enable();

        ServiceState ss = mTelephonyManager.getServiceState();
        assertNotNull("service state is null", ss);
        for (NetworkRegistrationInfo nri : ss.getNetworkRegistrationInfoList()) {
            final int networkType = nri.getAccessNetworkTechnology();
            final CellIdentity cid = nri.getCellIdentity();
            if (nri.getTransportType() == AccessNetworkConstants.TRANSPORT_TYPE_WLAN) {
                assertTrue("NetworkType for WLAN transport must be IWLAN if registered or"
                        + " UNKNOWN if unregistered",
                    networkType == TelephonyManager.NETWORK_TYPE_UNKNOWN
                            || networkType == TelephonyManager.NETWORK_TYPE_IWLAN);
                assertNull("There is no valid cell type for WLAN", cid);
                continue;
            }
            if (!nri.isRegistered() && !nri.isEmergencyEnabled()) {
                assertEquals(
                        "Network type cannot be known unless it is providing some service",
                        TelephonyManager.NETWORK_TYPE_UNKNOWN, networkType);
                assertNull("cid is null", cid);
                continue;
            }

            assertEquals(
                    "transport type not WWAN",
                    AccessNetworkConstants.TRANSPORT_TYPE_WWAN,
                    nri.getTransportType());
            if (nri.isRegistered() || (nri.isEmergencyEnabled() && !nri.isSearching())) {
                assertNotEquals("Network type must be known if it is providing some service",
                        TelephonyManager.NETWORK_TYPE_UNKNOWN, networkType);
                assertNotNull("The cid must be known for a cell providing service", cid);
                // The network type must roughly match the CellIdentity type
                assertTrue("The network type must be valid for the current cell",
                        sNetworkTypes.get(cid.getClass()).contains(networkType));
            }
        }
    }

    @Test
    public void testGetServiceState() throws InterruptedException {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        if (mCm.getNetworkInfo(ConnectivityManager.TYPE_MOBILE) == null) {
            Log.d(TAG, "Skipping test that requires ConnectivityManager.TYPE_MOBILE");
            return;
        }

        TestThread t = new TestThread(() -> {
            Looper.prepare();

            mListener = new PhoneStateListener() {
                @Override
                public void onServiceStateChanged(ServiceState serviceState) {
                    synchronized (mLock) {
                        mServiceState = serviceState;
                        mLock.notify();
                    }
                }
            };
            mTelephonyManager.listen(mListener, PhoneStateListener.LISTEN_SERVICE_STATE);
            Looper.loop();
        });

        synchronized (mLock) {
            t.start();
            mLock.wait(TOLERANCE);
        }

        // Service state changes frequently and there can be a mismatch between the current service
        // state from TelephonyManager and the slightly delayed one from the listener.
        // Retry all assertions multiple times to prevent flaky test failures.
        int retries = 5;
        for (int i = 0; i < retries; i++) {
            try {
                assertEquals(
                        "Service state not same",
                        mServiceState,
                        mTelephonyManager.getServiceState());
                // Exit if the assertion passes without an exception
                break;
            } catch (AssertionError e) {
                if (i == retries - 1) {
                    throw(e);
                }
            }
            waitForMs(100);
        }
        for (int i = 0; i < retries; i++) {
            try {
                assertSanitizedServiceStateMatches(
                        mServiceState,
                        mTelephonyManager.getServiceState(
                                TelephonyManager.INCLUDE_LOCATION_DATA_NONE));
                // Exit if the assertion passes without an exception
                break;
            } catch (AssertionError e) {
                if (i == retries - 1) {
                    throw(e);
                }
            }
            waitForMs(100);
        }
        for (int i = 0; i < retries; i++) {
            try {
                assertSanitizedServiceStateMatches(
                        mServiceState,
                        mTelephonyManager.getServiceState(
                                TelephonyManager.INCLUDE_LOCATION_DATA_COARSE));
                // Exit if the assertion passes without an exception
                break;
            } catch (AssertionError e) {
                if (i == retries - 1) {
                    throw(e);
                }
            }
            waitForMs(100);
        }
        for (int i = 0; i < retries; i++) {
            try {
                assertEquals(
                        "ServiceState not same",
                        mServiceState,
                        mTelephonyManager.getServiceState(
                                TelephonyManager.INCLUDE_LOCATION_DATA_FINE));
                // Exit if the assertion passes without an exception
                break;
            } catch (AssertionError e) {
                if (i == retries - 1) {
                    throw(e);
                }
            }
            waitForMs(100);
        }

        NetworkRegistrationInfo regInfo = mServiceState.getNetworkRegistrationInfo(
                NetworkRegistrationInfo.DOMAIN_PS, AccessNetworkConstants.TRANSPORT_TYPE_WWAN);
        if (regInfo != null) {
            DataSpecificRegistrationInfo dsri = regInfo.getDataSpecificInfo();
            if (dsri != null) {
                int lteAttachType = dsri.getLteAttachResultType();
                assertTrue(
                        "lteAttachType=" + lteAttachType,
                        lteAttachType == LTE_ATTACH_TYPE_UNKNOWN
                                || lteAttachType == LTE_ATTACH_TYPE_EPS_ONLY
                                || lteAttachType == LTE_ATTACH_TYPE_COMBINED);

                int lteAttachExtraInfo = dsri.getLteAttachExtraInfo();
                assertTrue(
                        "lteAttachExtraInfo=" + lteAttachExtraInfo,
                        lteAttachExtraInfo == LTE_ATTACH_EXTRA_INFO_NONE
                                || lteAttachExtraInfo == LTE_ATTACH_EXTRA_INFO_SMS_ONLY
                                || lteAttachExtraInfo == LTE_ATTACH_EXTRA_INFO_CSFB_NOT_PREFERRED
                                || lteAttachExtraInfo
                                        == (LTE_ATTACH_EXTRA_INFO_SMS_ONLY
                                                | LTE_ATTACH_EXTRA_INFO_CSFB_NOT_PREFERRED));
            }
        }
    }

    private void assertSanitizedServiceStateMatches(
            ServiceState expectedServiceState, ServiceState receivedServiceState) {
        assertNotEquals(null, receivedServiceState);

        assertEquals(
                "Voice reg not expected",
                expectedServiceState.getVoiceRegState(),
                receivedServiceState.getVoiceRegState());
        assertEquals(
                "Data reg not expected",
                expectedServiceState.getDataRegState(),
                receivedServiceState.getDataRegState());
        assertEquals(
                "Data network type not expected",
                expectedServiceState.getDataNetworkType(),
                receivedServiceState.getDataNetworkType());
        assertEquals(
                "Data roaming not expected",
                expectedServiceState.getDataRoaming(),
                receivedServiceState.getDataRoaming());
        assertEquals(
                "RAT not expected",
                expectedServiceState.getRilVoiceRadioTechnology(),
                receivedServiceState.getRilVoiceRadioTechnology());

        if (receivedServiceState.getNetworkRegistrationInfoList() != null) {
            for (NetworkRegistrationInfo nri :
                    receivedServiceState.getNetworkRegistrationInfoList()) {
                switch (nri.getCellIdentity()) {
                    case CellIdentity ci ->
                            assertEquals(
                                    "Network registration info has unsanitized cell identity. nri="
                                            + nri,
                                    ci,
                                    ci.sanitizeLocationInfo());
                    case null -> {}
                }
            }
        }
    }

    @Test
    public void testGetServiceStateForInactiveSub() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        if (mCm.getNetworkInfo(ConnectivityManager.TYPE_MOBILE) == null) {
            Log.d(TAG, "Skipping test that requires ConnectivityManager.TYPE_MOBILE");
            return;
        }

        int[] allSubs  = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mSubscriptionManager, (sm) ->sm.getActiveSubscriptionIdList());
        // generate a subscription that is valid (>0) but inactive (not part of active subId list)
        // A simple way to do this is sum the active subIds and add 1
        int inactiveValidSub = 1;
        for (int sub : allSubs) {
            inactiveValidSub += sub;
        }

        assertNull(
                "Inactive sub should have null service state. subId=" + inactiveValidSub,
                mTelephonyManager.createForSubscriptionId(inactiveValidSub).getServiceState());
    }

    // This test is to ensure the RAT IWLAN is not reported on WWAN transport if the device is
    // operated in AP-assisted mode.
    @Test
    @CddTest(requirement = "7.4.1/C-4-1")
    public void testIWlanServiceState() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        if (mCm.getNetworkInfo(ConnectivityManager.TYPE_MOBILE) == null) {
            Log.d(TAG, "Skipping test that requires ConnectivityManager.TYPE_MOBILE");
            return;
        }
        String mode = SystemProperties.get("ro.telephony.iwlan_operation_mode");
        if (!mode.equals("legacy")) {
            ServiceState ss = mTelephonyManager.getServiceState();
            if (ss != null) {
                for (NetworkRegistrationInfo nri : ss.getNetworkRegistrationInfoList()) {
                    if (nri.getTransportType() == AccessNetworkConstants.TRANSPORT_TYPE_WWAN) {
                        assertNotEquals(
                                "WWAN transport should not have IWLAN RAT",
                                TelephonyManager.NETWORK_TYPE_IWLAN,
                                nri.getAccessNetworkTechnology());
                    }
                }
            }
        }
    }

    @Test
    public void testGetPhoneCapabilityAndVerify() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY",
                hasFeature(PackageManager.FEATURE_TELEPHONY));

        boolean is5gStandalone = getContext().getResources().getBoolean(
                Resources.getSystem().getIdentifier("config_telephony5gStandalone", "bool",
                        "android"));
        boolean is5gNonStandalone = getContext().getResources().getBoolean(
                Resources.getSystem().getIdentifier("config_telephony5gNonStandalone", "bool",
                        "android"));
        int[] deviceNrCapabilities = new int[0];
        if (is5gStandalone || is5gNonStandalone) {
            List<Integer> list = new ArrayList<>();
            if (is5gNonStandalone) {
                list.add(DEVICE_NR_CAPABILITY_NSA);
            }
            if (is5gStandalone) {
                list.add(DEVICE_NR_CAPABILITY_SA);
            }
            deviceNrCapabilities = list.stream().mapToInt(Integer::valueOf).toArray();
        }

        PhoneCapability phoneCapability = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.getPhoneCapability());

        assertArrayEquals(
                "NR capabilities not the same",
                deviceNrCapabilities,
                phoneCapability.getDeviceNrCapabilities());
    }

    @Test
    public void testGetSimLocale() throws InterruptedException {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        if (SubscriptionManager.getDefaultSubscriptionId()
                == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            fail("Expected SIM inserted");
        }

        // Skip test on test or international SIM cards, that may not have explicit
        // locale information.
        String operatorNumeric = mTelephonyManager.getSimOperator();
        assumeFalse(
                "Test skipped for test or international SIM card",
                isTestOrInternationalOperator(operatorNumeric));

        Locale locale = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getSimLocale());
        Log.d(TAG, "testGetSimLocale: " + locale);
        assertNotNull("SIM locale is null", locale);
    }

    /**
     * Tests that a GSM device properly reports either the correct TAC (type allocation code) or
     * null.
     * The TAC should match the first 8 digits of the IMEI.
     */
    @Test
    public void testGetTac() {
        String tac = mTelephonyManager.getTypeAllocationCode();
        String imei = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getImei());

        if (tac == null || imei == null) {
            return;
        }

        if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            if (mTelephonyManager.getPhoneType() == TelephonyManager.PHONE_TYPE_GSM) {
                assertEquals(
                        "TAC should be the first 8 digits of imei " + imei,
                        imei.substring(0, 8),
                        tac);
            }
        }
    }

    /**
     * Tests that the device properly reports either a valid IMEI or null.
     */
    @Test
    public void testGetImei() {
        String imei = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getImei());

        if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            if (mTelephonyManager.getPhoneType() == TelephonyManager.PHONE_TYPE_GSM) {
                assertImei(imei);
            }
        }
    }

    /**
     * Tests that the device properly reports either a valid Primary Imei.
     */
    @Test
    public void testGetPrimaryImei() {
        // make sure the modem supports primaryImei feature
        assumeTrue("Modem HAL version is less than 2.1", mModemHalVersion >= RADIO_HAL_VERSION_2_1);
        String primaryImei = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getPrimaryImei());

        if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            if (mTelephonyManager.getPhoneType() == TelephonyManager.PHONE_TYPE_GSM) {
                assertImei(primaryImei);
            }
        }
    }

    /**
     * Tests that the device properly reports either a valid IMEI or null.
     */
    @Test
    public void testGetImeiForSlot() {
        for (int i = 0; i < mTelephonyManager.getPhoneCount(); i++) {
            // The compiler error 'local variables referenced from a lambda expression must be final
            // or effectively final' is reported when using i, so assign it to a final variable.
            final int currI = i;
            String imei = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.getImei(currI));
            if (!TextUtils.isEmpty(imei)) {
                assertImei(imei);
            }
        }

        // Also verify that no exception is thrown for any slot index (including invalid ones)
        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getImei(-1));
        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getImei(mTelephonyManager.getPhoneCount()));
    }

    /**
     * Verifies that {@link TelephonyManager#getRadioPowerState()} does not throw any exception
     * and returns radio on.
     */
    @Test
    public void testGetRadioPowerState() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // Also verify that no exception is thrown.
        assertWithMessage("Unexpected power state")
                .that(mTelephonyManager.getRadioPowerState())
                .isEqualTo(TelephonyManager.RADIO_POWER_ON);
    }

    /**
     * Verifies that {@link TelephonyManager#setCarrierDataEnabled(boolean)} does not throw any
     * exception. TODO enhance later if we have an API to get data enabled state.
     */
    @Test
    public void testSetCarrierDataEnabled() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        // Also verify that no exception is thrown.
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.setCarrierDataEnabled(false));
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.setCarrierDataEnabled(true));
    }

    void waitUntilTrue(BooleanSupplier test, Object lock, long waitMillis, String failureMessage) {
        synchronized (lock) {
            if (test.getAsBoolean()) return;
            long timeout = System.currentTimeMillis() + waitMillis;
            for (; waitMillis > 0; waitMillis = timeout - System.currentTimeMillis()) {
                try {
                    lock.wait(waitMillis);
                    if (test.getAsBoolean()) return;
                } catch (InterruptedException ie) {
                    // ignored
                }
            }
            assertTrue(failureMessage, test.getAsBoolean());
        }
    }

    static class RadioCallback extends TelephonyCallback
            implements TelephonyCallback.RadioPowerStateListener,
                    TelephonyCallback.ServiceStateListener {

        public final Object powerStateLock = new Object();
        public int powerState;

        public final Object serviceStateLock = new Object();
        public ServiceState serviceState;

        @Override
        public void onRadioPowerStateChanged(int state) {
            synchronized (powerStateLock) {
                powerState = state;
                powerStateLock.notifyAll();
            }
        }

        @Override
        public void onServiceStateChanged(ServiceState state) {
            synchronized (serviceStateLock) {
                serviceState = state;
                serviceStateLock.notifyAll();
            }
        }
    }

    /**
     * Verifies that {@link TelephonyManager#rebootModem()} does not throw any exception and final
     * radio state is radio power on.
     */
    @Test
    public void testRebootModem() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assumeTrue(
                "Skipping test since rebootModem is not supported/enforced up to IRadio 2.4.",
                mModemHalVersion > RADIO_HAL_VERSION_2_4);

        tryRebootModem();
    }

    /**
     * Verify that if rebootModem() does not work on devices where it is optional that it properly
     * indicates that it does not work.
     */
    @Test
    public void testRebootModemOptional() throws Throwable {
        // Make this test mutually exclusive with testRebootModem() in order to avoid increasing
        // test time for newer devices.
        assumeTrue(
                "Device supports mandatory rebootModem (Radio Access enabled and HAL > 2.4).",
                !hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS)
                        || mModemHalVersion <= RADIO_HAL_VERSION_2_4);

        try {
            tryRebootModem();
        } catch (UnsupportedOperationException allowed) {
            // Allowed for devices with vendor partitions locked prior to enforcement of
            // FEATURE_TELEPHONY_RADIO_ACCESS and which return UNSUPPORTED from the modem
            // instead, because the HAL has been present and optional since 1.0 through an
            // NV Write command.
            // Note: this is the only allowable exception if the method is unsupported.
        }
    }

    private void tryRebootModem() throws Throwable {
        RadioCallback rc = new RadioCallback();

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager, (tm) -> tm.registerTelephonyCallback(Runnable::run, rc));
        try {
            waitUntilTrue(
                    () -> rc.powerState == TelephonyManager.RADIO_POWER_ON,
                    rc.powerStateLock,
                    10000,
                    "Never received power on");
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager, (tm) -> tm.rebootModem());
            waitUntilTrue(
                    () ->
                            rc.powerState == TelephonyManager.RADIO_POWER_UNAVAILABLE
                                    || rc.powerState == TelephonyManager.RADIO_POWER_OFF,
                    rc.powerStateLock,
                    10000,
                    "Reboot never started");
            waitUntilTrue(
                    () -> rc.powerState == TelephonyManager.RADIO_POWER_ON,
                    rc.powerStateLock,
                    20000,
                    "Never received power on after reboot");
            waitUntilTrue(
                    () ->
                            rc.serviceState != null
                                    && (rc.serviceState.getState() == ServiceState.STATE_IN_SERVICE
                                            || rc.serviceState.getDataRegState()
                                                    == ServiceState.STATE_IN_SERVICE),
                    rc.serviceStateLock,
                    60000,
                    "Service state not in service");
        } finally {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager, (tm) -> tm.unregisterTelephonyCallback(rc));
        }
    }

    /**
     * Verifies that {@link TelephonyManager#getAidForAppType(int)} does not throw any exception
     * for all supported subscription app type.
     */
    @Test
    public void testGetAidForAppType() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getAidForAppType(TelephonyManager.APPTYPE_SIM));
        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getAidForAppType(TelephonyManager.APPTYPE_CSIM));
        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getAidForAppType(TelephonyManager.APPTYPE_RUIM));
        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getAidForAppType(TelephonyManager.APPTYPE_ISIM));
        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getAidForAppType(TelephonyManager.APPTYPE_USIM));
    }

    /**
     * Verifies that {@link TelephonyManager#getIsimDomain()} does not throw any exception
     */
    @Test
    public void testGetIsimDomain() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getIsimDomain());
    }

    /**
     * Verifies that {@link TelephonyManager#getIsimImpu()} does not throw any exception when called
     * and has the correct permissions.
     */
    @Ignore("API moved back to @hide for Android R.")
    @Test
    public void testGetIsimImpu() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                TelephonyManager::getIsimImpu);
        // Try without the correct permissions and ensure it fails.
        try {
            mTelephonyManager.getIsimImpu();
            fail();
        } catch (SecurityException e) {
            // expected
        }
    }

    /**
     * Basic test to ensure {@link NetworkRegistrationInfo#getRegisteredPlmn()} provides valid
     * information.
     */
    @Test
    public void testNetworkRegistrationInfoRegisteredPlmn() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // get NetworkRegistration object
        ServiceState ss = mTelephonyManager.getServiceState();
        assertNotNull("Service state is null", ss);

        boolean hasRegistered = false;
        for (NetworkRegistrationInfo nwReg : ss.getNetworkRegistrationInfoList()) {
            if (nwReg.isRegistered()
                        && nwReg.getTransportType() == AccessNetworkConstants.TRANSPORT_TYPE_WWAN) {
                hasRegistered = true;
                String plmnId = nwReg.getRegisteredPlmn();
                assertFalse("plmnId is null", TextUtils.isEmpty(plmnId));
                assertTrue(
                        "PlmnId() out of range [00000 - 999999], PLMN ID=" + plmnId,
                        plmnId.matches("^[0-9]{5,6}$"));
            }
        }
        assertTrue("Not registered", hasRegistered);
    }

    /**
     * Basic test to ensure {@link NetworkRegistrationInfo#isRoaming()} does not throw any
     * exception.
     */
    @Test
    public void testNetworkRegistrationInfoIsRoaming() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // get NetworkRegistration object
        NetworkRegistrationInfo nwReg = mTelephonyManager.getServiceState()
                .getNetworkRegistrationInfo(NetworkRegistrationInfo.DOMAIN_CS,
                        AccessNetworkConstants.TRANSPORT_TYPE_WWAN);
        assertWithMessage("Network registration is null").that(nwReg).isNotNull();
        nwReg.isRoaming();
    }

    /**
     * Basic test to ensure {@link NetworkRegistrationInfo#getRoamingType()} does not throw any
     * exception and returns valid result
     * @see ServiceState.RoamingType
     */
    @Test
    public void testNetworkRegistrationInfoGetRoamingType() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // get NetworkRegistration object for voice
        NetworkRegistrationInfo nwReg = mTelephonyManager.getServiceState()
                .getNetworkRegistrationInfo(NetworkRegistrationInfo.DOMAIN_CS,
                        AccessNetworkConstants.TRANSPORT_TYPE_WWAN);
        assertNotNull("CS Network registration is null", nwReg);
        assertWithMessage("CS unexpected roaming types")
                .that(nwReg.getRoamingType())
                .isIn(ROAMING_TYPES);

        // getNetworkRegistration object for data
        // get NetworkRegistration object for voice
        nwReg = mTelephonyManager.getServiceState()
                .getNetworkRegistrationInfo(NetworkRegistrationInfo.DOMAIN_PS,
                        AccessNetworkConstants.TRANSPORT_TYPE_WWAN);
        assertWithMessage("PS Network Registration is null").that(nwReg).isNotNull();
        assertWithMessage("PS Roaming type unexpected")
                .that(nwReg.getRoamingType())
                .isIn(ROAMING_TYPES);
    }

    /**
     * Basic test to ensure {@link NetworkRegistrationInfo#getAccessNetworkTechnology()} not throw
     * any exception and returns valid result
     *
     * @see android.telephony.Annotation.NetworkType
     */
    @Test
    public void testNetworkRegistrationStateGetAccessNetworkTechnology() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // get NetworkRegistration object for voice
        NetworkRegistrationInfo nwReg = mTelephonyManager.getServiceState()
                .getNetworkRegistrationInfo(NetworkRegistrationInfo.DOMAIN_CS,
                        AccessNetworkConstants.TRANSPORT_TYPE_WWAN);
        assertWithMessage("CS Network Registration is null").that(nwReg).isNotNull();
        assertWithMessage("CS Roaming type unexpected")
                .that(nwReg.getRoamingType())
                .isIn(ROAMING_TYPES);

        // get NetworkRegistration object for data
        nwReg =
                mTelephonyManager
                        .getServiceState()
                        .getNetworkRegistrationInfo(
                                NetworkRegistrationInfo.DOMAIN_PS,
                                AccessNetworkConstants.TRANSPORT_TYPE_WWAN);
        assertWithMessage("PS Network Registration is null").that(nwReg).isNotNull();
        assertWithMessage("PS Roaming type unexpected")
                .that(nwReg.getRoamingType())
                .isIn(ROAMING_TYPES);
    }

    /**
     * Tests sendDialerSpecialCode API.
     * Expects a security exception since the caller does not have carrier privileges or is not the
     * current default dialer app.
     */
    @Test
    public void testSendDialerSpecialCode() {
        try {
            mTelephonyManager.sendDialerSpecialCode("4636");
            fail("Expected SecurityException. App does not have carrier privileges or is not the "
                    + "default dialer app");
        } catch (SecurityException expected) {
        }
    }

    /**
     * Tests that the device properly reports the contents of EF_FPLMN or null
     */
    @Test
    public void testGetForbiddenPlmns() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        String[] plmns = mTelephonyManager.getForbiddenPlmns();

        int phoneType = mTelephonyManager.getPhoneType();
        switch (phoneType) {
            case TelephonyManager.PHONE_TYPE_GSM:
                assertNotNull("Forbidden PLMNs must be valid or an empty list!", plmns);
            case TelephonyManager.PHONE_TYPE_NONE:
                if (plmns == null) {
                    return;
                }
        }

        for(String plmn : plmns) {
            assertTrue(
                    "Invalid Length for PLMN-ID, must be 5 or 6! plmn=" + plmn,
                    plmn.length() >= 5 && plmn.length() <= 6);
            assertTrue(
                    "PLMNs must be strings of digits 0-9! plmn=" + plmn,
                    android.text.TextUtils.isDigitsOnly(plmn));
        }
    }

    @Test
    public void testGetEquivalentHomePlmns() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        List<String> plmns = mTelephonyManager.getEquivalentHomePlmns();

        for (String plmn : plmns) {
            assertTrue(
                    "Invalid Length for PLMN-ID, must be 5 or 6! plmn=" + plmn,
                    plmn.length() >= 5 && plmn.length() <= 6);
            assertTrue(
                    "PLMNs must be strings of digits 0-9! plmn=" + plmn,
                    android.text.TextUtils.isDigitsOnly(plmn));
        }
    }

    /**
     * Verify that TelephonyManager.getCardIdForDefaultEuicc returns a positive value or either
     * UNINITIALIZED_CARD_ID or UNSUPPORTED_CARD_ID.
     */
    @Test
    public void testGetCardIdForDefaultEuicc() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_EUICC",
                hasFeature(PackageManager.FEATURE_TELEPHONY_EUICC));

        int cardId = mTelephonyManager.getCardIdForDefaultEuicc();
        assertTrue("Card ID for default EUICC is not a valid value",
                cardId == TelephonyManager.UNSUPPORTED_CARD_ID
                        || cardId == TelephonyManager.UNINITIALIZED_CARD_ID
                        || cardId >= 0);
    }

    @Test
    public void testSetLine1NumberUpdatesSubscriptionInfo() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // get a random 10 digit number
        final String randomLine1Number = String.format(
                "%010d",
                (long) (10_000_000_000L * Math.random()));

        ThrowingRunnable r =
                () -> {
                    String originalLine1Number = mTelephonyManager.getLine1Number();
                    String originalAlpha = mTelephonyManager.getLine1AlphaTag();

                    try {
                        // Check to see whether the original Line1Number was overridden
                        mTelephonyManager.setLine1NumberForDisplay(null, null);
                        if (Objects.equals(
                                originalLine1Number, mTelephonyManager.getLine1Number())) {
                            // Number wasn't overridden
                            originalLine1Number = null;
                        }
                        if (Objects.equals(originalAlpha, mTelephonyManager.getLine1AlphaTag())) {
                            // Alpha tag wasn't overridden
                            originalAlpha = null;
                        }

                        mTelephonyManager.setLine1NumberForDisplay(
                                originalAlpha, randomLine1Number);
                        final SubscriptionInfo subInfo =
                                mSubscriptionManager.getActiveSubscriptionInfo(mTestSub);
                        assertEquals(
                                "phone number not matched", randomLine1Number, subInfo.getNumber());
                    } finally {
                        mTelephonyManager.setLine1NumberForDisplay(
                                originalAlpha, originalLine1Number);
                    }
                };

        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                SubscriptionManager.getDefaultSubscriptionId(),
                r);
    }

    /**
     * Tests that UiccCardsInfo methods don't crash.
     */
    @Test
    public void testGetUiccCardsInfo() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // With READ_PRIVILEGED_PHONE_STATE only, it should work
        List<UiccCardInfo> infos =
                ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getUiccCardsInfo());
        // test that these methods don't crash
        if (infos.size() > 0) {
            UiccCardInfo info = infos.get(0);
            info.getEid();
            info.isRemovable();
            info.isEuicc();
            info.getCardId();
            info.getPorts();
            info.getPhysicalSlotIndex();
            info.isRemovable();
        }

        // With carrier privileges only, it should also work
        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                SubscriptionManager.getDefaultSubscriptionId(),
                () -> mTelephonyManager.getUiccCardsInfo());
    }

    /**
     * Verify that, with READ_BASIC_PHONE_STATE permission, caller can retrieve UiccCardInfo with
     * all info as what it gets with READ_PRIVILEGED_PHONE_STATE, but with sensitive info redacted.
     */
    @RequiresFlagsEnabled(Flags.FLAG_MACRO_BASED_OPPORTUNISTIC_NETWORKS)
    @Test
    public void testGetUiccCardsInfoWithReadBasicPhoneStatePermission() {
        // With READ_PRIVILEGED_PHONE_STATE, get unredacted list first
        final List<UiccCardInfo> originalCardInfos =
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, (tm) -> tm.getUiccCardsInfo());
        // Redact sensitive info
        final Set<UiccCardInfo> expectedCardInfos =
                originalCardInfos.stream()
                        .map(cardInfo -> cardInfo.createSensitiveInfoSanitizedCopy(false))
                        .collect(Collectors.toSet());

        final List<UiccCardInfo> redatedCardInfos;
        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity(
                            android.Manifest.permission.READ_BASIC_PHONE_STATE);

            redatedCardInfos = mTelephonyManager.getUiccCardsInfo();

            assertEquals(expectedCardInfos, new HashSet<>(redatedCardInfos));
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    private static Context getContext() {
        return InstrumentationRegistry.getContext();
    }

    /**
     * Tests that the device properly sets the VoNr
     */
    @Test
    public void testIsVoNrEnabled() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        try {
            int result = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.setVoNrEnabled(true));
            if (result ==  TelephonyManager.ENABLE_VONR_REQUEST_NOT_SUPPORTED) {
                return;
            }
        } catch (Exception e) {
        }

        assertTrue(
                "isVoNrEnabled is false",
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, (tm) -> tm.isVoNrEnabled()));
    }

    /**
     * Tests that a SecurityException is thrown when trying to set VoNR
     */
    @Test
    public void testSetVoNrEnabledException() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));
        try {
            mTelephonyManager.setVoNrEnabled(true);
            fail("Expected SecurityException. App does not have carrier privileges.");
        } catch (SecurityException expected) {
        }
    }

    /**
     * Construct a CallAttributes object and test getters.
     */
    @Test
    public void testCallAttributes() {
        CallQuality cq = new CallQuality();
        PreciseCallState pcs = new PreciseCallState();
        CallAttributes ca = new CallAttributes(pcs, TelephonyManager.NETWORK_TYPE_UNKNOWN, cq);
        assertEquals("pcs not matched", pcs, ca.getPreciseCallState());
        assertEquals(
                "network type not unknown",
                TelephonyManager.NETWORK_TYPE_UNKNOWN,
                ca.getNetworkType());
        assertEquals("Call quality not matched", cq, ca.getCallQuality());
    }

    /**
     * Checks that a zeroed-out default CallQuality object can be created
     */
    @Test
    public void testCallQuality() {
        CallQuality cq = new CallQuality();
        assertEquals("getDownlinkCallQualityLevel", 0, cq.getDownlinkCallQualityLevel());
        assertEquals("getUplinkCallQualityLevel", 0, cq.getUplinkCallQualityLevel());
        assertEquals("getCallDuration", 0, cq.getCallDuration());
        assertEquals("getNumRtpPacketsTransmitted", 0, cq.getNumRtpPacketsTransmitted());
        assertEquals("getNumRtpPacketsReceived", 0, cq.getNumRtpPacketsReceived());
        assertEquals("getNumRtpPacketsTransmittedLost", 0, cq.getNumRtpPacketsTransmittedLost());
        assertEquals("getNumRtpPacketsNotReceived", 0, cq.getNumRtpPacketsNotReceived());
        assertEquals("getAverageRelativeJitter", 0, cq.getAverageRelativeJitter());
        assertEquals("getMaxRelativeJitter", 0, cq.getMaxRelativeJitter());
        assertEquals("getAverageRoundTripTime", 0, cq.getAverageRoundTripTime());
        assertEquals("getCodecType", 0, cq.getCodecType());
        assertFalse("isRtpInactivityDetected", cq.isRtpInactivityDetected());
        assertFalse(
                "isIncomingSilenceDetectedAtCallSetup", cq.isIncomingSilenceDetectedAtCallSetup());
        assertFalse(
                "isOutgoingSilenceDetectedAtCallSetup", cq.isOutgoingSilenceDetectedAtCallSetup());
        assertEquals("getNumVoiceFrames", 0, cq.getNumVoiceFrames());
        assertEquals("getNumNoDataFrames", 0, cq.getNumNoDataFrames());
        assertEquals("getNumDroppedRtpPackets", 0, cq.getNumDroppedRtpPackets());
        assertEquals("getMinPlayoutDelayMillis", 0, cq.getMinPlayoutDelayMillis());
        assertEquals("getMaxPlayoutDelayMillis", 0, cq.getMaxPlayoutDelayMillis());
        assertEquals("getNumRtpSidPacketsReceived", 0, cq.getNumRtpSidPacketsReceived());
        assertEquals("getNumRtpDuplicatePackets", 0, cq.getNumRtpDuplicatePackets());
    }

    /**
     * Validate CallQuality Parcel
     */
    @Test
    public void testCallQualityParcel() {
        CallQuality cq = new CallQuality.Builder()
                .setDownlinkCallQualityLevel(CallQuality.CALL_QUALITY_NOT_AVAILABLE)
                .setUplinkCallQualityLevel(CallQuality.CALL_QUALITY_NOT_AVAILABLE)
                .setCallDurationMillis(20000)
                .setNumRtpPacketsTransmitted(550)
                .setNumRtpPacketsReceived(450)
                .setNumRtpPacketsTransmittedLost(4)
                .setNumRtpPacketsNotReceived(6)
                .setAverageRelativeJitter(20)
                .setMaxRelativeJitter(30)
                .setAverageRoundTripTimeMillis(150)
                .setCodecType(0)
                .setRtpInactivityDetected(false)
                .setIncomingSilenceDetectedAtCallSetup(false)
                .setOutgoingSilenceDetectedAtCallSetup(false)
                .setNumVoiceFrames(300)
                .setNumNoDataFrames(300)
                .setNumDroppedRtpPackets(5)
                .setMinPlayoutDelayMillis(500)
                .setMaxPlayoutDelayMillis(1000)
                .setNumRtpSidPacketsReceived(300)
                .setNumRtpDuplicatePackets(0)
                .build();

        Parcel stateParcel = Parcel.obtain();
        cq.writeToParcel(stateParcel, 0);
        stateParcel.setDataPosition(0);

        CallQuality parcelCq = CallQuality.CREATOR.createFromParcel(stateParcel);
        assertWithMessage("Call quality not matched").that(cq).isEqualTo(parcelCq);
    }

    // Reference: packages/services/Telephony/ecc/input/eccdata.txt
    private static final Map<String, String> EMERGENCY_NUMBERS_FOR_COUNTRIES = Map.of(
            "au", "000",
            "ca", "911",
            "de", "112",
            "gb", "999",
            "in", "112",
            "jp", "110",
            "sg", "999",
            "tw", "110",
            "us", "911");

    /**
     * Tests TelephonyManager.getEmergencyNumberList.
     *
     * Also enforce country-specific emergency number in CTS.
     */
    @Test
    public void testGetEmergencyNumberList() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        Map<Integer, List<EmergencyNumber>> emergencyNumberList =
                mTelephonyManager.getEmergencyNumberList();

        assertNotNull("Emergency number list is null", emergencyNumberList);

        checkEmergencyNumberFormat(emergencyNumberList);

        int defaultSubId = mSubscriptionManager.getDefaultSubscriptionId();
        for (Map.Entry<String, String> entry : EMERGENCY_NUMBERS_FOR_COUNTRIES.entrySet()) {
            if (mTelephonyManager.getNetworkCountryIso().equals(entry.getKey())) {
                assertTrue(
                        "checkIfEmergencyNumberListHasSpecificAddress failed",
                        checkIfEmergencyNumberListHasSpecificAddress(
                                emergencyNumberList.get(defaultSubId), entry.getValue()));
            }
        }
    }

    /**
     * Tests TelephonyManager.getEmergencyNumberList(@EmergencyServiceCategories int categories).
     *
     */
    @Test
    public void testGetEmergencyNumberListForCategories() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        Map<Integer, List<EmergencyNumber>> emergencyNumberList =
                mTelephonyManager.getEmergencyNumberList(
                        EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_POLICE);

        assertNotNull("Emergency number list is null", emergencyNumberList);

        checkEmergencyNumberFormat(emergencyNumberList);

        int defaultSubId = mSubscriptionManager.getDefaultSubscriptionId();
        final String country_us = "us";
        final String country_us_police_number = "911";
        if (mTelephonyManager.getNetworkCountryIso().equals(country_us)) {
            assertTrue(
                    "checkIfEmergencyNumberListHasSpecificAddress failed",
                    checkIfEmergencyNumberListHasSpecificAddress(
                            emergencyNumberList.get(defaultSubId), country_us_police_number));
        }
        for (EmergencyNumber num : emergencyNumberList.get(defaultSubId)) {
            assertTrue(
                    "Not in the category. num=" + num,
                    num.isInEmergencyServiceCategories(
                            EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_POLICE));
        }
    }

    /**
     * Tests TelephonyManager.isEmergencyNumber.
     *
     * Also enforce country-specific emergency number in CTS.
     */
    @Test
    public void testIsEmergencyNumber() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        for (Map.Entry<String, String> entry : EMERGENCY_NUMBERS_FOR_COUNTRIES.entrySet()) {
            if (mTelephonyManager.getNetworkCountryIso().equals(entry.getKey())) {
                assertTrue(
                        "Not emergency number. " + entry.getValue(),
                        mTelephonyManager.isEmergencyNumber(entry.getValue()));
            }
        }
    }

    /**
     * Tests TelephonyManager.isPotentialEmergencyNumber.
     */
    @Test
    public void testIsPotentialEmergencyNumber() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));
        //NOTE: TelephonyManager#isPotentialEmergencyNumber is a hidden
        //and now deprecated API (from Android-U). This test is updated to make sure we never
        //do a "potential" match, but always use "exact" matching since it can cause issues
        //in countries where regular numbers can end up being treated as emergency numbers.
        String countryIso = mTelephonyManager.getNetworkCountryIso();
        String potentialEmergencyAddress = "91112345";
        assertFalse(
                "Not potential emergency number " + potentialEmergencyAddress,
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager,
                        (tm) -> tm.isPotentialEmergencyNumber(potentialEmergencyAddress)));
    }

    /**
     * Tests TelephonyManager.setCallComposerStatus and TelephonyManager.getCallComposerStatus.
     */
    @Test
    public void testSetGetCallComposerStatus() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        if (hasFeature(PackageManager.FEATURE_TELEPHONY_IMS)) {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    tm -> tm.setCallComposerStatus(TelephonyManager.CALL_COMPOSER_STATUS_OFF));
            int status = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    tm -> tm.getCallComposerStatus());
            assertWithMessage("status is not off")
                    .that(status)
                    .isEqualTo(TelephonyManager.CALL_COMPOSER_STATUS_OFF);

            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    tm -> tm.setCallComposerStatus(TelephonyManager.CALL_COMPOSER_STATUS_ON));
            status = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    tm -> tm.getCallComposerStatus());
            assertWithMessage("status is not on")
                    .that(status)
                    .isEqualTo(TelephonyManager.CALL_COMPOSER_STATUS_ON);
        } else {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    tm -> tm.setCallComposerStatus(TelephonyManager.CALL_COMPOSER_STATUS_OFF));
            int status = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    tm -> tm.getCallComposerStatus());
            assertWithMessage("Status is not off")
                    .that(status)
                    .isEqualTo(TelephonyManager.CALL_COMPOSER_STATUS_OFF);

            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    tm -> tm.setCallComposerStatus(TelephonyManager.CALL_COMPOSER_STATUS_ON));
            status = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    tm -> tm.getCallComposerStatus());
            assertWithMessage("Status should be off")
                    .that(status)
                    .isEqualTo(TelephonyManager.CALL_COMPOSER_STATUS_OFF);
        }
    }

    /**
     * Tests TelephonyManager.setCallComposerStatus and TelephonyManager.getCallComposerStatus with
     * the TelephonyManager.CALL_COMPOSER_STATUS_BUSINESS_ONLY value.
     */
    @RequiresFlagsEnabled(com.android.server.telecom.flags.Flags.FLAG_BUSINESS_CALL_COMPOSER)
    @Test
    public void testBusinessOnlyCallComposerStatus() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));
        if (hasFeature(PackageManager.FEATURE_TELEPHONY_IMS)) {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    tm -> tm.setCallComposerStatus(
                            TelephonyManager.CALL_COMPOSER_STATUS_BUSINESS_ONLY));
            int status = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    tm -> tm.getCallComposerStatus());
            assertWithMessage("status should be business only")
                    .that(status)
                    .isEqualTo(TelephonyManager.CALL_COMPOSER_STATUS_BUSINESS_ONLY);
        }
    }

    /**
     * Tests {@link TelephonyManager#getSupportedRadioAccessFamily()}
     */
    @Test
    public void testGetRadioAccessFamily() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        long raf = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getSupportedRadioAccessFamily());
        assertWithMessage("supported RAF should not be unknown")
                .that(raf)
                .isNotEqualTo(TelephonyManager.NETWORK_TYPE_BITMASK_UNKNOWN);
    }

    private static void assertSetOpportunisticSubSuccess(int value) {
        assertWithMessage("not success")
                .that(value)
                .isEqualTo(TelephonyManager.SET_OPPORTUNISTIC_SUB_SUCCESS);
    }

    private static void assertSetOpportunisticNoOpportunisticSub(int value) {
        assertWithMessage("Not NO_OPPORTUNISTIC_SUB_AVAILABLE")
                .that(value)
                .isEqualTo(TelephonyManager.SET_OPPORTUNISTIC_SUB_NO_OPPORTUNISTIC_SUB_AVAILABLE);
    }

    /**
     * Tests {@link TelephonyManager#setPreferredOpportunisticDataSubscription} and
     * {@link TelephonyManager#getPreferredOpportunisticDataSubscription}
     */
    @Test
    public void testPreferredOpportunisticDataSubscription() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        int randomSubId = 1;
        int activeSubscriptionInfoCount = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mSubscriptionManager, (tm) -> tm.getActiveSubscriptionInfoCount());
        if (!mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return;
        }
        if (mTelephonyManager.getPhoneCount() == 1) {
            return;
        }
        if (mTelephonyManager.getPhoneCount() == 2 && activeSubscriptionInfoCount != 2) {
            return;
        }
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.setPreferredOpportunisticDataSubscription(
                        SubscriptionManager.DEFAULT_SUBSCRIPTION_ID, false,
                        null, null));
        // wait for the data change to take effect
        waitForMs(500);
        int subId =
                ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                        (tm) -> tm.getPreferredOpportunisticDataSubscription());
        assertWithMessage("sub id is not default")
                .that(subId)
                .isEqualTo(SubscriptionManager.DEFAULT_SUBSCRIPTION_ID);
        List<SubscriptionInfo> subscriptionInfoList =
                ShellIdentityUtils.invokeMethodWithShellPermissions(mSubscriptionManager,
                        (tm) -> tm.getOpportunisticSubscriptions());
        Consumer<Integer> callbackSuccess = TelephonyManagerTest::assertSetOpportunisticSubSuccess;
        Consumer<Integer> callbackNoOpSub =
                TelephonyManagerTest::assertSetOpportunisticNoOpportunisticSub;
        if (subscriptionInfoList == null || subscriptionInfoList.size() == 0) {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setPreferredOpportunisticDataSubscription(randomSubId, false,
                            AsyncTask.SERIAL_EXECUTOR, callbackNoOpSub));
            // wait for the data change to take effect
            waitForMs(500);
            subId = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.getPreferredOpportunisticDataSubscription());
            assertWithMessage("sub id is not default")
                    .that(subId)
                    .isEqualTo(SubscriptionManager.DEFAULT_SUBSCRIPTION_ID);
        } else {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setPreferredOpportunisticDataSubscription(
                            subscriptionInfoList.get(0).getSubscriptionId(), false,
                            AsyncTask.SERIAL_EXECUTOR, callbackSuccess));
            // wait for the data change to take effect
            waitForMs(500);
            subId = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.getPreferredOpportunisticDataSubscription());
            assertWithMessage("sub id not same")
                    .that(subId)
                    .isEqualTo(subscriptionInfoList.get(0).getSubscriptionId());
        }

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.setPreferredOpportunisticDataSubscription(
                        SubscriptionManager.DEFAULT_SUBSCRIPTION_ID, false,
                        AsyncTask.SERIAL_EXECUTOR, callbackSuccess));
        // wait for the data change to take effect
        waitForMs(500);
        subId = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getPreferredOpportunisticDataSubscription());
        assertWithMessage("Sub id is not default")
                .that(subId)
                .isEqualTo(SubscriptionManager.DEFAULT_SUBSCRIPTION_ID);
    }

    private static void assertUpdateAvailableNetworkSuccess(int value) {
        assertWithMessage("Not success")
                .that(value)
                .isEqualTo(TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS);
    }

    private static void assertUpdateAvailableNetworkNoOpportunisticSub(int value) {
        assertWithMessage("Not NO_OPPORTUNISTIC_SUB_AVAILABLE")
                .that(value)
                .isEqualTo(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE);
    }

    private static boolean checkIfEmergencyNumberListHasSpecificAddress(
            List<EmergencyNumber> emergencyNumberList, String address) {
        for (EmergencyNumber emergencyNumber : emergencyNumberList) {
            if (address.equals(emergencyNumber.getNumber())) {
                return true;
            }
        }
        return false;
    }

    private static void checkEmergencyNumberFormat(
            Map<Integer, List<EmergencyNumber>> emergencyNumberLists) {
        for (List<EmergencyNumber> emergencyNumberList : emergencyNumberLists.values()) {
            for (EmergencyNumber emergencyNumber : emergencyNumberList) {

                // Validate Emergency number address
                assertTrue(
                        "Validate emergency number failed. " + emergencyNumber.getNumber(),
                        validateEmergencyNumberAddress(emergencyNumber.getNumber()));

                // Validate Emergency number country Iso
                assertTrue(
                        "Validate country failed. " + emergencyNumber.getCountryIso(),
                        validateEmergencyNumberCountryIso(emergencyNumber.getCountryIso()));

                // Validate Emergency number mnc
                assertTrue(
                        "Validate emergency number mnc failed. " + emergencyNumber.getMnc(),
                        validateEmergencyNumberMnc(emergencyNumber.getMnc()));

                // Validate Emergency service category list
                assertTrue(
                        "Validate emergency service category list failed. "
                                + emergencyNumber.getEmergencyServiceCategories(),
                        validateEmergencyServiceCategoryList(
                                emergencyNumber.getEmergencyServiceCategories()));

                // Validate Emergency number source list
                assertTrue(
                        "Validate emergency number source list failed. "
                                + emergencyNumber.getEmergencyNumberSources(),
                        validateEmergencyNumberSourceList(
                                emergencyNumber.getEmergencyNumberSources()));

                // Validate Emergency URN list
                // (just verify it is not null, because the support of this field is optional)
                assertNotNull("Emergency Urns is null", emergencyNumber.getEmergencyUrns());

                // Validate Emergency call routing
                assertTrue(
                        "Validate emergency call routing failed. "
                                + emergencyNumber.getEmergencyCallRouting(),
                        validateEmergencyCallRouting(emergencyNumber.getEmergencyCallRouting()));

                // Valid the emergency number should be at least in a valid source.
                assertTrue(
                        "Validate emergency number source failed. " + emergencyNumber.getNumber(),
                        validateEmergencyNumberFromAnySource(emergencyNumber));

                // Valid the emergency number should be at least in a valid category.
                assertTrue(
                        "Validate emergency number category failed. " + emergencyNumber.getNumber(),
                        validateEmergencyNumberInAnyCategory(emergencyNumber));
            }

            // Validate compareTo
            assertTrue(
                    "Validate emergency number compare to failed. " + emergencyNumberList,
                    validateEmergencyNumberCompareTo(emergencyNumberList));
        }
    }

    /**
     * Tests {@link TelephonyManager#updateAvailableNetworks}
     */
    @Test
    public void testUpdateAvailableNetworks() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        int randomSubId = 1;
        int activeSubscriptionInfoCount = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mSubscriptionManager, (tm) -> tm.getActiveSubscriptionInfoCount());
        boolean isOpportunisticNetworkEnabled = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isOpportunisticNetworkEnabled());

        if (!isOpportunisticNetworkEnabled) {
            return;
        }
        if (mTelephonyManager.getPhoneCount() == 1) {
            return;
        }
        if (mTelephonyManager.getPhoneCount() == 2 && activeSubscriptionInfoCount != 2) {
            return;
        }

        List<SubscriptionInfo> subscriptionInfoList =
                ShellIdentityUtils.invokeMethodWithShellPermissions(mSubscriptionManager,
                        (tm) -> tm.getOpportunisticSubscriptions());
        List<String> mccMncs = new ArrayList<String>();
        List<Integer> bands = new ArrayList<Integer>();
        List<AvailableNetworkInfo> availableNetworkInfos = new ArrayList<AvailableNetworkInfo>();
        Consumer<Integer> callbackSuccess =
                TelephonyManagerTest::assertUpdateAvailableNetworkSuccess;
        Consumer<Integer> callbackNoOpSub =
                TelephonyManagerTest::assertUpdateAvailableNetworkNoOpportunisticSub;
        if (subscriptionInfoList == null || subscriptionInfoList.size() == 0
                || !mSubscriptionManager.isActiveSubscriptionId(
                subscriptionInfoList.get(0).getSubscriptionId())) {
            AvailableNetworkInfo availableNetworkInfo = new AvailableNetworkInfo(randomSubId,
                    AvailableNetworkInfo.PRIORITY_HIGH, mccMncs, bands);
            availableNetworkInfos.add(availableNetworkInfo);
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.updateAvailableNetworks(availableNetworkInfos,
                            AsyncTask.SERIAL_EXECUTOR, callbackNoOpSub));
            // wait for the data change to take effect
            waitForMs(500);
            // clear all the operations at the end of test.
            availableNetworkInfos.clear();
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.updateAvailableNetworks(availableNetworkInfos,
                            AsyncTask.SERIAL_EXECUTOR, callbackNoOpSub));
        } else {
            AvailableNetworkInfo availableNetworkInfo = new AvailableNetworkInfo(
                    subscriptionInfoList.get(0).getSubscriptionId(),
                    AvailableNetworkInfo.PRIORITY_HIGH, mccMncs, bands);
            availableNetworkInfos.add(availableNetworkInfo);
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.updateAvailableNetworks(availableNetworkInfos,
                            AsyncTask.SERIAL_EXECUTOR, callbackSuccess));
            // wait for the data change to take effect
            waitForMs(500);
            // clear all the operations at the end of test.
            availableNetworkInfos.clear();
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.updateAvailableNetworks(availableNetworkInfos,
                            AsyncTask.SERIAL_EXECUTOR, callbackSuccess));
        }
    }

    @Test
    @RequiresFlagsEnabled(com.android.telephony.flags.Flags.FLAG_ENABLE_ONS_MAINLINE_API)
    @ApiTest(apis = "android.telephony.TelephonyManager#UPDATE_AVAILABLE_NETWORKS_SIM_PORT_NOT_AVAILABLE")
    public void testUpdateAvailableNetworksSimPortNotAvailableConstant() {
        assertEquals(TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SIM_PORT_NOT_AVAILABLE, 11);
    }

    @Test
    public void testSwitchMultiSimConfig() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try {
            mTelephonyManager.switchMultiSimConfig(mTelephonyManager.getActiveModemCount());
            fail("TelephonyManager#switchMultiSimConfig should require the MODIFY_PHONE_STATE"
                    + " permission to access.");
        } catch (SecurityException e) {
            // expected
        }
        // This should result in no-op.
        ShellIdentityUtils.invokeThrowableMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.switchMultiSimConfig(mTelephonyManager.getActiveModemCount()),
                SecurityException.class, android.Manifest.permission.MODIFY_PHONE_STATE);
    }

    @Test
    public void testIccOpenLogicalChannelBySlot() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // just verify no crash
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.iccOpenLogicalChannelBySlot(0, null, 0));
        } catch (IllegalArgumentException e) {
            // IllegalArgumentException is okay, just not SecurityException
        }
    }

    @Test
    public void testIccOpenLogicalChannelBySlotAndPort() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        var slotAndPort = getValidSlotIndexAndPort();
        int slotIndex = slotAndPort.getKey();
        int portIndex = slotAndPort.getValue();
        // just verify no crash
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager,
                    (tm) -> tm.iccOpenLogicalChannelByPort(slotIndex, portIndex, null, 0));
        } catch (IllegalArgumentException | IllegalStateException e) {
            // IllegalArgumentException and IllegalStateException is okay, just not
            // SecurityException
        } catch (SecurityException e) {
            throw new AssertionError(
                    "iccOpenLogicalChannelByPort: SecurityException not expected", e);
        }
    }

    @Test
    public void testIccCloseLogicalChannelBySlot() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // just verify no crash
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.iccCloseLogicalChannelBySlot(0, 0));
        } catch (IllegalArgumentException e) {
            // IllegalArgumentException is okay, just not SecurityException
        }
    }
    @Test
    public void testIccCloseLogicalChannelBySlotAndPort() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        var slotAndPort = getValidSlotIndexAndPort();
        int slotIndex = slotAndPort.getKey();
        int portIndex = slotAndPort.getValue();
        // just verify no crash
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager, (tm) -> tm.iccCloseLogicalChannelByPort(
                            slotIndex, portIndex, 0));
        } catch (IllegalArgumentException | IllegalStateException e) {
            // IllegalArgumentException and IllegalStateException is okay, just not
            // SecurityException
        }
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager, (tm) -> tm.iccCloseLogicalChannelByPort(slotIndex, -1, 0));
            fail("Expected IllegalArgumentException, invalid PortIndex");
        } catch (IllegalArgumentException e) {
            // IllegalArgumentException is expected
        }
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager, (tm) -> tm.iccCloseLogicalChannelByPort(
                            slotIndex, portIndex, -1));
            fail("Expected IllegalArgumentException, invalid channel");
        } catch (IllegalArgumentException e) {
            // IllegalArgumentException is expected
        }
    }

    @Test
    public void testIccTransmitApduLogicalChannelBySlot() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        int slotIndex = getValidSlotIndexAndPort().getKey();
        // just verify no crash
        String result = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.iccTransmitApduLogicalChannelBySlot(
                        slotIndex,
                        0 /* channel */,
                        0 /* cla */,
                        0 /* instruction */,
                        0 /* p1 */,
                        0 /* p2 */,
                        0 /* p3 */,
                        null /* data */));

        if (!result.isEmpty()) {  // allow old behavior
            // Channel 0 is not supported for IccTransmitApduLogicalChannel (note: we might have
            // tested this with some actually opened channel instead).
            assertEquals("Should be not supported", STATUS_CHANNEL_NOT_SUPPORTED, result);
        }
    }

    @Test
    public void testIccTransmitApduLogicalChannelBySlotAndPort() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        var slotAndPort = getValidSlotIndexAndPort();
        int slotIndex = slotAndPort.getKey();
        int portIndex = slotAndPort.getValue();
        // just verify no crash
        String result = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.iccTransmitApduLogicalChannelByPort(
                        slotIndex,
                        portIndex /* portIndex */,
                        0 /* channel */,
                        0 /* cla */,
                        0 /* instruction */,
                        0 /* p1 */,
                        0 /* p2 */,
                        0 /* p3 */,
                        null /* data */));

        if (!result.isEmpty()) {  // allow old behavior
            // Channel 0 is not supported for IccTransmitApduLogicalChannel (note: we might have
            // tested this with some actually opened channel instead).
            assertEquals("Should be not supported", STATUS_CHANNEL_NOT_SUPPORTED, result);
        }
    }

    @Test
    public void testIccTransmitApduBasicChannelBySlot() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // just verify no crash
        int slotIndex = getValidSlotIndexAndPort().getKey();
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.iccTransmitApduBasicChannelBySlot(
                            slotIndex,
                            0 /* cla */,
                            0 /* instruction */,
                            0 /* p1 */,
                            0 /* p2 */,
                            0 /* p3 */,
                            null /* data */));
        } catch (IllegalArgumentException e ) {
            // IllegalArgumentException is okay, just not SecurityException
        }
    }

    @Test
    public void testIccTransmitApduBasicChannelBySlotAndPort() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // just verify no crash
        var slotAndPort = getValidSlotIndexAndPort();
        int slotIndex = slotAndPort.getKey();
        int portIndex = slotAndPort.getValue();
        ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.iccTransmitApduBasicChannelByPort(
                        slotIndex,
                        portIndex /*portIndex */,
                        0 /* cla */,
                        0 /* instruction */,
                        0 /* p1 */,
                        0 /* p2 */,
                        0 /* p3 */,
                        null /* data */));
    }

    @Test
    public void testIsIccLockEnabled() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // verify SecurityException
        try {
            mTelephonyManager.isIccLockEnabled();
            fail("testIsIccLockEnabled: Expected SecurityException on isIccLockEnabled");
        } catch (SecurityException se) {
            // expected
        }

        // test with permission
        ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isIccLockEnabled());
    }

    @Test
    public void testIsDataEnabledForApn() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        // verify SecurityException
        try {
            mTelephonyManager.isDataEnabledForApn(ApnSetting.TYPE_MMS);
            fail("testIsDataEnabledForApn: Expected SecurityException on isDataEnabledForApn");
        } catch (SecurityException se) {
            // expected
        }

        // test with permission
        ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isDataEnabledForApn(ApnSetting.TYPE_MMS));
    }

    @Test
    public void testIsTetheringApnRequired() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        // verify SecurityException
        try {
            mTelephonyManager.isTetheringApnRequired();
            fail("testIsTetheringApnRequired: Expected SecurityException on "
                    + "isTetheringApnRequired");
        } catch (SecurityException se) {
            // expected
        }

        // test with permission
        ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isTetheringApnRequired());
    }

    @Test
    public void testGetCarrierInfoForImsiEncryption() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // test without permission: verify SecurityException
        try {
            mTelephonyManager.getCarrierInfoForImsiEncryption(TelephonyManager.KEY_TYPE_EPDG);
            fail("testGetCarrierInfoForImsiEncryption: "
                    + "SecurityException expected on getCarrierInfoForImsiEncryption");
        } catch (SecurityException se) {
            // expected
        }
        try {
            mTelephonyManager.getCarrierInfoForImsiEncryption(TelephonyManager.KEY_TYPE_WLAN);
            fail("testGetCarrierInfoForImsiEncryption: "
                    + "SecurityException expected on getCarrierInfoForImsiEncryption");
        } catch (SecurityException se) {
            // expected
        }
        // test with permission
        PublicKey epdgKey = null;
        PublicKey wlanKey = null;
        PersistableBundle carrierConfig = new PersistableBundle();
        // purge the certs in carrierConfigs first
        carrierConfig.putInt(
                CarrierConfigManager.IMSI_KEY_AVAILABILITY_INT, 3);
        carrierConfig.putString(
                CarrierConfigManager.IMSI_KEY_DOWNLOAD_URL_STRING, BAD_IMSI_CERT_URL);
        carrierConfig.putString(
                CarrierConfigManager.IMSI_CARRIER_PUBLIC_KEY_EPDG_STRING,
                IMSI_CERT_STRING_EPDG);
        carrierConfig.putString(
                CarrierConfigManager.IMSI_CARRIER_PUBLIC_KEY_WLAN_STRING,
                IMSI_CERT_STRING_WLAN);
        overrideCarrierConfig(carrierConfig);

        // Clear downloaded carrier keys just after override above.
        // Otherwise, downloaded key would be used instead of the override value above.
        Log.i(TAG, "forceDeleteImsiEncryptionKey");
        TelephonyUtils.forceDeleteImsiEncryptionKey(
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation());
        // It appears that the two certs actually have the same public key. Ideally we would
        // want these to be different for testing, but it's challenging to create a valid
        // certificate string for testing and these are the only two examples available
        InputStream inStream = new ByteArrayInputStream(IMSI_CERT_STRING_WLAN.getBytes());
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        X509Certificate cert = (X509Certificate) cf.generateCertificate(inStream);
        wlanKey = cert.getPublicKey();

        inStream = new ByteArrayInputStream(IMSI_CERT_STRING_EPDG.getBytes());
        cert = (X509Certificate) cf.generateCertificate(inStream);
        epdgKey = cert.getPublicKey();

        try {
            ImsiEncryptionInfo info = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager,
                    (tm) -> {
                        return tm.getCarrierInfoForImsiEncryption(TelephonyManager.KEY_TYPE_EPDG);
                    });
            assertNotNull("Encryption info returned null", info);
            assertEquals("EPDG key not same", epdgKey, info.getPublicKey());
            assertEquals("KEY type not EPDG", TelephonyManager.KEY_TYPE_EPDG, info.getKeyType());
        } catch (IllegalArgumentException iae) {
            // IllegalArgumentException is okay, just not SecurityException
        }
        try {
            ImsiEncryptionInfo info = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager,
                    (tm) -> {
                        return tm.getCarrierInfoForImsiEncryption(TelephonyManager.KEY_TYPE_WLAN);
                    });
            assertNotNull("Encryption info returned null", info);
            assertEquals("WLAN key not same", wlanKey, info.getPublicKey());
            assertEquals("Key type not IWLAN", TelephonyManager.KEY_TYPE_WLAN, info.getKeyType());
        } catch (IllegalArgumentException iae) {
            // IllegalArgumentException is okay, just not SecurityException
        }
    }

    @Test
    public void testResetCarrierKeysForImsiEncryption() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // test without permission: verify SecurityException
        try {
            mTelephonyManager.resetCarrierKeysForImsiEncryption();
            fail("testResetCarrierKeysForImsiEncryption: SecurityException expected");
        } catch (SecurityException se) {
            // expected
        }
        // test with permission
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.resetCarrierKeysForImsiEncryption());
    }

    @Test
    public void testIsInEmergencySmsMode() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_MESSAGING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING));

        // test without permission: verify SecurityException
        try {
            mTelephonyManager.isInEmergencySmsMode();
            fail("testIsInEmergencySmsMode: SecurityException expected");
        } catch (SecurityException se) {
            // expected
        }
        // test with permission
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.isInEmergencySmsMode());
    }

    @Test
    public void testGetSubscriptionId() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        TelephonyManager tm = mTelephonyManager.createForSubscriptionId(1);
        int subId = tm.getSubscriptionId();
        assertEquals("SubscriptionId should be 1", 1, subId);
    }

    @Test
    public void testSetAllowedNetworkTypes() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // test without permission: verify SecurityException
        long allowedNetworkTypes = TelephonyManager.NETWORK_TYPE_BITMASK_LTE;
        try {
            mTelephonyManager.setAllowedNetworkTypes(allowedNetworkTypes);
            fail("testSetAllowedNetworkTypes: SecurityException expected");
        } catch (SecurityException se) {
            // expected
        }

        // test with permission
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.setAllowedNetworkTypes(allowedNetworkTypes));

        long deviceAllowedNetworkTypes = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> {
                    return tm.getAllowedNetworkTypes();
                }
        );
        assertEquals(
                "AllowedNetworkTypes should be same",
                allowedNetworkTypes,
                deviceAllowedNetworkTypes);
    }

    @Test
    public void testDisAllowedNetworkTypes() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        long allowedNetworkTypes = ~TelephonyManager.NETWORK_TYPE_BITMASK_NR;
        long networkTypeBitmask = TelephonyManager.NETWORK_TYPE_BITMASK_LTE
                | TelephonyManager.NETWORK_TYPE_BITMASK_LTE_CA;

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.setAllowedNetworkTypesForReason(
                        TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_CARRIER,
                        allowedNetworkTypes));

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.setAllowedNetworkTypesForReason(
                        TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER,
                        networkTypeBitmask));

        long modemNetworkTypeBitmask = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> {
                    return tm.getAllowedNetworkTypesBitmask();
                }
        );
        long radioAccessFamily = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> {
                    return tm.getSupportedRadioAccessFamily();
                }
        );

        // RadioAccessFamily won't include all bits of RAFs group, so transfer to preferred
        // network type instead of using bitmask directly
        int modemPreferredNetworkType = RadioAccessFamily.getNetworkTypeFromRaf(
                (int) modemNetworkTypeBitmask);
        int preferredNetworkType = RadioAccessFamily.getNetworkTypeFromRaf(
                (int) (networkTypeBitmask & allowedNetworkTypes & radioAccessFamily));
        assertEquals(
                "PreferredNetworkType should be same",
                preferredNetworkType,
                modemPreferredNetworkType);
    }

    @Test
    public void testSetAllowedNetworkTypesForReason() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // test without permission: verify SecurityException
        long allowedNetworkTypes = TelephonyManager.NETWORK_TYPE_BITMASK_LTE;
        try {
            mIsAllowedNetworkTypeChanged = true;
            mTelephonyManager.setAllowedNetworkTypesForReason(
                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_POWER, allowedNetworkTypes);
            fail("testSetAllowedNetworkTypesForReason: SecurityException expected");
        } catch (SecurityException se) {
            // expected
        }

        // test with permission
        // Register telephony callback for AllowedNetworkTypesListener
        AllowedNetworkTypesListener listener = new AllowedNetworkTypesListener();
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.registerTelephonyCallback(mSimpleExecutor, listener));
        verifySetAndGetAllowedNetworkTypesForReason(listener,
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_POWER, allowedNetworkTypes);
    }

    @Test
    public void testSetAllowedNetworkTypesForReason_carrierPrivileges() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        CarrierPrivilegeUtils.withCarrierPrivileges(getContext(),
                SubscriptionManager.getDefaultSubscriptionId(),
                () -> {
                    mTelephonyManager.setAllowedNetworkTypesForReason(
                            TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_CARRIER,
                            TelephonyManager.NETWORK_TYPE_BITMASK_LTE);
                }
        );

        assertThrows(SecurityException.class, () -> {
            CarrierPrivilegeUtils.withCarrierPrivileges(getContext(),
                    SubscriptionManager.getDefaultSubscriptionId(),
                    () -> {
                        mTelephonyManager.setAllowedNetworkTypesForReason(
                                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G,
                                TelephonyManager.NETWORK_TYPE_BITMASK_LTE);
                    }
            );
        });
    }

    private class AllowedNetworkTypesListener extends TelephonyCallback
            implements TelephonyCallback.AllowedNetworkTypesListener {
        @Override
        public void onAllowedNetworkTypesChanged(int reason, long allowedNetworkType) {
            Log.d(
                    TAG,
                    "onAllowedNetworkTypesChanged mExpectedReason="
                            + mExpectedReason
                            + ", reason="
                            + reason
                            + ", mExpectedAllowedNetworkType="
                            + mExpectedAllowedNetworkType
                            + ", allowedNetworkType="
                            + allowedNetworkType);
            if (mExpectedReason == reason && mExpectedAllowedNetworkType == allowedNetworkType) {
                mLatch.countDown();
            }
        }

        private CountDownLatch mLatch;
        private int mExpectedReason;
        private long mExpectedAllowedNetworkType;
        public void setExpectedAllowedNetworkType(
                int expectedReason, long expectedAllowedNetworkType, int expectedLatchcount) {
            mExpectedReason = expectedReason;
            mExpectedAllowedNetworkType = expectedAllowedNetworkType;
            mLatch = new CountDownLatch(expectedLatchcount);
        }
    }

    private void verifySetAndGetAllowedNetworkTypesForReason(
            AllowedNetworkTypesListener listener, int reason, long targetNetworkTypes)
            throws Exception {

        // Try the test three times, and stop test when get success once during the test.
        int retries = 3;
        listener.setExpectedAllowedNetworkType(reason, targetNetworkTypes, 1);
        for (int count = 0; count < retries; count++) {
            synchronized (mLock) {
                // setAllowedNetworkTypesForReason
                long allowedNetworkType =
                        ShellIdentityUtils.invokeMethodWithShellPermissions(
                                mTelephonyManager,
                                (tm) -> {
                                    tm.setAllowedNetworkTypesForReason(reason, targetNetworkTypes);
                                    // test getAllowedNetworkTypesForReason with same permission
                                    // thread to avoid adopt/drop race.
                                    // Since this is testing the getAllowedNetworkTypesForReason it
                                    // helps to speed up the test by doing the get here first rather
                                    // than waiting for the event change.
                                    return tm.getAllowedNetworkTypesForReason(reason);
                                },
                                "android.permission.MODIFY_PHONE_STATE",
                                "android.permission.READ_PRIVILEGED_PHONE_STATE");
                Log.d(TAG,"verifySetAndGetAllowedNetworkTypesForReason reason="
                                + reason
                                + " allowedNetworkType="
                                + allowedNetworkType
                                + " targetNetworkTypes="
                                + targetNetworkTypes);
                if (targetNetworkTypes == allowedNetworkType) {
                    listener.mLatch.countDown();
                }
            }

            // if getAllowedNetworkTypesForReason return not-expected value, then wait for a while
            // by listening onAllowedNetworkTypesChanged
            if (listener.mLatch.await(TOLERANCE, TimeUnit.MILLISECONDS)) {
                break;
            }
        }

        // Check to see if the result is expected at least once.
        assertEquals("cound should be 0", 0, listener.mLatch.getCount());
    }

    @Test
    public void testSetAllowedNetworkTypesForReason_moreReason() throws Exception {

        // Register telephony callback for AllowedNetworkTypesListener
        AllowedNetworkTypesListener listener = new AllowedNetworkTypesListener();
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.registerTelephonyCallback(mSimpleExecutor, listener));

        // test without permission: verify SecurityException
        long allowedNetworkTypes1 = TelephonyManager.NETWORK_TYPE_BITMASK_LTE
                | TelephonyManager.NETWORK_TYPE_BITMASK_UMTS;
        long allowedNetworkTypes2 = TelephonyManager.NETWORK_TYPE_BITMASK_LTE;
        long allowedNetworkTypes3 = TelephonyManager.NETWORK_TYPE_BITMASK_LTE
                | TelephonyManager.NETWORK_TYPE_BITMASK_HSPA
                | TelephonyManager.NETWORK_TYPE_BITMASK_UMTS;
        long allowedNetworkTypes4 = TelephonyManager.NETWORK_TYPE_BITMASK_LTE
                | TelephonyManager.NETWORK_TYPE_BITMASK_HSPA;

        // test all allowedNetworkTypes
        verifySetAndGetAllowedNetworkTypesForReason(listener,
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_POWER, allowedNetworkTypes1);
        verifySetAndGetAllowedNetworkTypesForReason(listener,
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER, allowedNetworkTypes2);
        verifySetAndGetAllowedNetworkTypesForReason(listener,
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_CARRIER, allowedNetworkTypes3);
        verifySetAndGetAllowedNetworkTypesForReason(listener,
                TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G, allowedNetworkTypes4);

        // Unregister telephony callback
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.unregisterTelephonyCallback(listener));
    }

    @Test
    public void testIsApplicationOnUicc() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // Expect a security exception without permission.
        try {
            mTelephonyManager.isApplicationOnUicc(TelephonyManager.APPTYPE_SIM);
            fail("Expected security exception");
        } catch (SecurityException se1) {
            // Expected
        }

        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
        try {
            mTelephonyManager.isApplicationOnUicc(TelephonyManager.APPTYPE_SIM);
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    private ModemActivityInfo getModemActivityInfo() throws Exception {
        CompletableFuture<ModemActivityInfo> future = new CompletableFuture<>();
        mTelephonyManager.requestModemActivityInfo(
                getContext().getMainExecutor(),
                new OutcomeReceiver<ModemActivityInfo, ModemActivityInfoException>() {
                    @Override
                    public void onResult(ModemActivityInfo result) {
                        future.complete(result);
                    }

                    @Override
                    public void onError(ModemActivityInfoException e) {
                        future.completeExceptionally(e);
                    }
                });
        return future.get(TOLERANCE, TimeUnit.MILLISECONDS);
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#requestModemActivityInfo"})
    public void testRequestModemActivityInfo() throws Exception {
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity(android.Manifest.permission.MODIFY_PHONE_STATE);
        try {
            // Get one instance of activity info and make sure it's valid
            ModemActivityInfo activityInfo1;
            try {
                activityInfo1 = getModemActivityInfo();
            } catch (ExecutionException e) {
                if (e.getCause() instanceof ModemActivityInfoException ex
                        && ex.getErrorCode() == ModemActivityInfoException.ERROR_NOT_SUPPORTED) {
                    Log.i(TAG, "RIL reports ERROR_NOT_SUPPORTED, skipping test.");
                    return;
                }
                throw e;
            }
            assertNotNull("activityInfo1 should not be null", activityInfo1);
            assertTrue("first activity info is " + activityInfo1, activityInfo1.isValid());

            // Wait a bit, then get another instance to make sure that some info has accumulated
            waitForMs(5000);
            ModemActivityInfo activityInfo2;
            try {
                activityInfo2 = getModemActivityInfo();
            } catch (ExecutionException e) {
                if (e.getCause() instanceof ModemActivityInfoException ex
                        && ex.getErrorCode() == ModemActivityInfoException.ERROR_NOT_SUPPORTED) {
                    Log.w(TAG, "RIL unexpectedly reports ERROR_NOT_SUPPORTED on the second call.");
                }
                throw e;
            }
            assertNotNull("activityInfo2 should not be null", activityInfo2);
            assertTrue("second activity info is " + activityInfo2, activityInfo2.isValid());

            ModemActivityInfo diff = activityInfo1.getDelta(activityInfo2);
            assertNotNull("diff should not be null", diff);
            assertTrue("two activityInfo are identical", !activityInfo1.equals(activityInfo2));
            assertTrue("diff is" + diff, diff.isValid() || diff.isEmpty());
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    public void testModemActivityInfoException() {
        TelephonyManager.ModemActivityInfoException exception =
                new TelephonyManager.ModemActivityInfoException(
                        TelephonyManager.ModemActivityInfoException.ERROR_PHONE_NOT_AVAILABLE);
        assertEquals(
                "error code should be not available",
                TelephonyManager.ModemActivityInfoException.ERROR_PHONE_NOT_AVAILABLE,
                exception.getErrorCode());
    }

    @Test
    public void testGetSupportedModemCount() {
        int supportedModemCount = mTelephonyManager.getSupportedModemCount();
        int activeModemCount = mTelephonyManager.getActiveModemCount();
        assertTrue("Modem count is 0", activeModemCount >= 0);
        assertTrue(
                "Supported modem count is not greater than active modem count. Supported="
                        + supportedModemCount
                        + ", active="
                        + activeModemCount,
                supportedModemCount >= activeModemCount);
    }

    @Test
    public void testGetAllNetworkTypes() {
        Set<Integer> expectedNetworkTypes = new HashSet<>(Arrays.asList(
                TelephonyManager.NETWORK_TYPE_GPRS,
                TelephonyManager.NETWORK_TYPE_EDGE,
                TelephonyManager.NETWORK_TYPE_UMTS,
                TelephonyManager.NETWORK_TYPE_CDMA,
                TelephonyManager.NETWORK_TYPE_EVDO_0,
                TelephonyManager.NETWORK_TYPE_EVDO_A,
                TelephonyManager.NETWORK_TYPE_1xRTT,
                TelephonyManager.NETWORK_TYPE_HSDPA,
                TelephonyManager.NETWORK_TYPE_HSUPA,
                TelephonyManager.NETWORK_TYPE_HSPA,
                TelephonyManager.NETWORK_TYPE_IDEN,
                TelephonyManager.NETWORK_TYPE_EVDO_B,
                TelephonyManager.NETWORK_TYPE_LTE,
                TelephonyManager.NETWORK_TYPE_EHRPD,
                TelephonyManager.NETWORK_TYPE_HSPAP,
                TelephonyManager.NETWORK_TYPE_GSM,
                TelephonyManager.NETWORK_TYPE_TD_SCDMA,
                TelephonyManager.NETWORK_TYPE_IWLAN,
                TelephonyManager.NETWORK_TYPE_LTE_CA,
                TelephonyManager.NETWORK_TYPE_NR
        ));

        Set<Integer> actualNetworkTypes = IntStream.of(TelephonyManager.getAllNetworkTypes())
                .boxed().collect(Collectors.toSet());
        assertTrue(
                "actualNetworkTypes=" + actualNetworkTypes,
                expectedNetworkTypes.containsAll(actualNetworkTypes));
        assertTrue(
                "actualNetworkTypes=" + actualNetworkTypes,
                actualNetworkTypes.containsAll(expectedNetworkTypes));
    }

    @Test
    public void testIsModemEnabledForSlot() {
        int activeModemCount = mTelephonyManager.getActiveModemCount();
        for (int i = 0; i < activeModemCount; i++) {
            // Call isModemEnabledForSlot for each slot and verify no crash.
            mTelephonyManager.isModemEnabledForSlot(i);
        }
    }

    @Test
    public void testOpportunisticNetworkState() {
        assumeTrue(
                "Skip Test: Only test on devices with FEATURE_TELEPHONY_RADIO_ACCESS and not"
                        + " FEATURE_WATCH",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS)
                        && !mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH));

        boolean isEnabled = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                tm -> tm.isOpportunisticNetworkEnabled());
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.setOpportunisticNetworkState(true));
        assertTrue(
                "isOpportunisticNetworkEnabled should be true",
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, tm -> tm.isOpportunisticNetworkEnabled()));
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.setOpportunisticNetworkState(false));
        assertFalse(
                "isOpportunisticNetworkEnabled should be false",
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, tm -> tm.isOpportunisticNetworkEnabled()));
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.setOpportunisticNetworkState(isEnabled));
    }

    @Test
    public void testGetSimApplicationState() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        int simApplicationState = mTelephonyManager.getSimApplicationState();
        assertTrue(
                "simApplicationState=" + simApplicationState,
                Arrays.asList(
                                TelephonyManager.SIM_STATE_UNKNOWN,
                                TelephonyManager.SIM_STATE_PIN_REQUIRED,
                                TelephonyManager.SIM_STATE_PUK_REQUIRED,
                                TelephonyManager.SIM_STATE_NETWORK_LOCKED,
                                TelephonyManager.SIM_STATE_NOT_READY,
                                TelephonyManager.SIM_STATE_PERM_DISABLED,
                                TelephonyManager.SIM_STATE_LOADED)
                        .contains(simApplicationState));

        for (int i = 0; i <= mTelephonyManager.getPhoneCount(); i++) {
            final int slotId = i;
            simApplicationState = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.getSimApplicationState(slotId));
            assertTrue(
                    "SimApplicationState=" + simApplicationState,
                    Arrays.asList(
                                    TelephonyManager.SIM_STATE_UNKNOWN,
                                    TelephonyManager.SIM_STATE_PIN_REQUIRED,
                                    TelephonyManager.SIM_STATE_PUK_REQUIRED,
                                    TelephonyManager.SIM_STATE_NETWORK_LOCKED,
                                    TelephonyManager.SIM_STATE_NOT_READY,
                                    TelephonyManager.SIM_STATE_PERM_DISABLED,
                                    TelephonyManager.SIM_STATE_LOADED)
                            .contains(simApplicationState));
        }
    }

    @Test
    public void testGetSimApplicationStateWithPhysicalSlotIndexAndPortIndex() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        List<UiccCardInfo> cardInfoList =
                ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                        (tm) -> tm.getUiccCardsInfo());
        for (UiccCardInfo cardInfo : cardInfoList) {
            int physicalSlotIndex = cardInfo.getPhysicalSlotIndex();
            List<UiccPortInfo> portInfoList = (List<UiccPortInfo>) cardInfo.getPorts();
            for (UiccPortInfo uiccPortInfo : portInfoList) {
                int portIndex = uiccPortInfo.getPortIndex();
                int simApplicationState =
                        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                                (tm) -> tm.getSimApplicationState(physicalSlotIndex,
                                        portIndex));
                assertTrue(
                        "simApplicationState=" + simApplicationState,
                        Arrays.asList(
                                        TelephonyManager.SIM_STATE_UNKNOWN,
                                        TelephonyManager.SIM_STATE_PIN_REQUIRED,
                                        TelephonyManager.SIM_STATE_PUK_REQUIRED,
                                        TelephonyManager.SIM_STATE_NETWORK_LOCKED,
                                        TelephonyManager.SIM_STATE_NOT_READY,
                                        TelephonyManager.SIM_STATE_PERM_DISABLED,
                                        TelephonyManager.SIM_STATE_LOADED)
                                .contains(simApplicationState));
            }
        }
    }

    @Test
    public void testGetSimCardState() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        int simCardState = mTelephonyManager.getSimCardState();
        assertTrue(
                "simCardState=" + simCardState,
                Arrays.asList(
                                TelephonyManager.SIM_STATE_UNKNOWN,
                                TelephonyManager.SIM_STATE_ABSENT,
                                TelephonyManager.SIM_STATE_CARD_IO_ERROR,
                                TelephonyManager.SIM_STATE_CARD_RESTRICTED,
                                TelephonyManager.SIM_STATE_PRESENT)
                        .contains(simCardState));
    }
    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#getUiccCardsInfo",
            "android.telephony.TelephonyManager#getSimCardState"})
    public void getSimCardStateTest() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
        List<UiccCardInfo> cardsInfo = mTelephonyManager.getUiccCardsInfo();
        for (UiccCardInfo cardInfo : cardsInfo) {
            for (UiccPortInfo portInfo : cardInfo.getPorts()) {
                int simCardState = mTelephonyManager.getSimCardState(cardInfo
                        .getPhysicalSlotIndex(), portInfo.getPortIndex());
                assertTrue(
                        "simCardState=" + simCardState,
                        Arrays.asList(
                                        TelephonyManager.SIM_STATE_UNKNOWN,
                                        TelephonyManager.SIM_STATE_ABSENT,
                                        TelephonyManager.SIM_STATE_CARD_IO_ERROR,
                                        TelephonyManager.SIM_STATE_CARD_RESTRICTED,
                                        TelephonyManager.SIM_STATE_PRESENT)
                                .contains(simCardState));
            }
        }
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .dropShellPermissionIdentity();
    }

    @Test
    public void testMultipleEnabledProfiles() {
        if (hasFeature(PackageManager.FEATURE_TELEPHONY_EUICC_MEP)) {
            List<UiccCardInfo> cardInfos =
                    ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                            (tm) -> tm.getUiccCardsInfo());
            for (UiccCardInfo cardInfo : cardInfos) {
                // This test suppose there is no use case that OEMs will have multiple esim
                // chipset with different MEP capabilities.
                if (cardInfo.isEuicc()) {
                    assertTrue(
                            "isMultipleEnabledProfilesSupported",
                            cardInfo.isMultipleEnabledProfilesSupported());
                    List<UiccPortInfo> uiccPortInfos = (List<UiccPortInfo>)
                            ShellIdentityUtils.invokeMethodWithShellPermissions(cardInfo,
                                    (card) -> card.getPorts());
                    assertTrue("uiccPortInfos=" + uiccPortInfos, uiccPortInfos.size() > 1);
                }
            }
        }
    }

    private boolean isDataEnabled() {
        return ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                TelephonyManager::isDataEnabled);
    }

    @Test
    public void testThermalDataEnable() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        // Perform this test on default data subscription.
        mTelephonyManager = getContext().getSystemService(TelephonyManager.class)
                .createForSubscriptionId(SubscriptionManager.getDefaultDataSubscriptionId());
        // Ensure Mobile Data is Enabled so callbacks will fire
        if (!ShellIdentityUtils.invokeMethodWithShellPermissions(
            mTelephonyManager, TelephonyManager::isDataEnabled)) {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.setDataEnabled(true));
            waitForMs(1000);
        }
        // Register data enabled listener
        DataEnabledListenerTest dataEnabledListener = new DataEnabledListenerTest();
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.registerTelephonyCallback(Runnable::run, dataEnabledListener));

        dataEnabledListener.clearDataEnableChanges();
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_THERMAL,
                        false));

        assertTrue("waitForThermalDataOff", dataEnabledListener.waitForThermalDataOff());
        boolean isDataEnabledForReason = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isDataEnabledForReason(
                        TelephonyManager.DATA_ENABLED_REASON_THERMAL));
        assertFalse("isDataEnabledForReason", isDataEnabledForReason);

        boolean isDataConnectionAvailable = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, TelephonyManager::isDataConnectionAllowed);
        assertFalse("isDataConnectionAvailable", isDataConnectionAvailable);

        dataEnabledListener.clearDataEnableChanges();
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_THERMAL,
                        true));

        assertTrue("waitForThermalDataOn", dataEnabledListener.waitForThermalDataOn());
        isDataEnabledForReason = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isDataEnabledForReason(
                        TelephonyManager.DATA_ENABLED_REASON_THERMAL));
        assertTrue("isDataEnabledForReason", isDataEnabledForReason);

        isDataConnectionAvailable = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, TelephonyManager::isDataConnectionAllowed);
        assertTrue("isDataConnectionAvailable", isDataConnectionAvailable);

        // Unregister data enabled listener
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.unregisterTelephonyCallback(dataEnabledListener));
    }

    @Test
    public void testPolicyDataEnable() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        // Perform this test on default data subscription.
        mTelephonyManager = getContext().getSystemService(TelephonyManager.class)
                .createForSubscriptionId(SubscriptionManager.getDefaultDataSubscriptionId());

        int retry = 0;
        boolean isDataEnabledForReason = true;
        boolean isDataConnectionAvailable = true;
        // NPMS will set policy data to true after tests set it to false,
        // so retry disabling policy data to prevent flaky test failures.
        // TODO: Set empty policies once we can suppress default policies.
        while ((isDataEnabledForReason || isDataConnectionAvailable) && retry < 30) {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) -> tm.setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_POLICY,
                            false));
            isDataEnabledForReason = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.isDataEnabledForReason(
                            TelephonyManager.DATA_ENABLED_REASON_POLICY));
            isDataConnectionAvailable = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, TelephonyManager::isDataConnectionAllowed);
            retry++;
            waitForMs(500);
        }
        assertFalse("isDataEnabledForReason", isDataEnabledForReason);
        assertFalse("isDataConnectionAvailable", isDataConnectionAvailable);

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_POLICY,
                        true));

        waitForMs(1000);
        isDataEnabledForReason = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isDataEnabledForReason(
                        TelephonyManager.DATA_ENABLED_REASON_POLICY));
        assertTrue("isDataEnabledForReason", isDataEnabledForReason);

        isDataConnectionAvailable = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, TelephonyManager::isDataConnectionAllowed);
        assertTrue("isDataConnectionAvailable", isDataConnectionAvailable);
    }

    @Test
    public void testCarrierDataEnable() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        // Perform this test on default data subscription.
        mTelephonyManager = getContext().getSystemService(TelephonyManager.class)
                .createForSubscriptionId(SubscriptionManager.getDefaultDataSubscriptionId());

        boolean isUserDataEnabled =
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager,
                        (tm) ->
                                tm.isDataEnabledForReason(
                                        TelephonyManager.DATA_ENABLED_REASON_USER));
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) ->
                            tm.setDataEnabledForReason(
                                    TelephonyManager.DATA_ENABLED_REASON_USER, true));

            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) ->
                            tm.setDataEnabledForReason(
                                    TelephonyManager.DATA_ENABLED_REASON_CARRIER, false));

            waitForMs(1000);
            boolean isDataEnabledForReason =
                    ShellIdentityUtils.invokeMethodWithShellPermissions(
                            mTelephonyManager,
                            (tm) ->
                                    tm.isDataEnabledForReason(
                                            TelephonyManager.DATA_ENABLED_REASON_CARRIER));
            assertFalse("isDataEnabledForReason", isDataEnabledForReason);

            boolean isDataConnectionAvailable =
                    ShellIdentityUtils.invokeMethodWithShellPermissions(
                            mTelephonyManager, TelephonyManager::isDataConnectionAllowed);
            assertFalse("isDataConnectionAvailable", isDataConnectionAvailable);

            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) ->
                            tm.setDataEnabledForReason(
                                    TelephonyManager.DATA_ENABLED_REASON_CARRIER, true));

            waitForMs(1000);
            isDataEnabledForReason =
                    ShellIdentityUtils.invokeMethodWithShellPermissions(
                            mTelephonyManager,
                            (tm) ->
                                    tm.isDataEnabledForReason(
                                            TelephonyManager.DATA_ENABLED_REASON_CARRIER));
            assertTrue("isDataEnabledForReason", isDataEnabledForReason);
            isDataConnectionAvailable =
                    ShellIdentityUtils.invokeMethodWithShellPermissions(
                            mTelephonyManager, TelephonyManager::isDataConnectionAllowed);
            assertTrue("isDataConnectionAvailable", isDataConnectionAvailable);
        } finally {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) ->
                            tm.setDataEnabledForReason(
                                    TelephonyManager.DATA_ENABLED_REASON_USER, isUserDataEnabled));
        }
    }

    @Test
    public void testUserDataEnable() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER,
                        false));

        waitForMs(1000);
        boolean isDataEnabledForReason = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isDataEnabledForReason(
                        TelephonyManager.DATA_ENABLED_REASON_USER));
        assertFalse("isDataEnabledForReason", isDataEnabledForReason);

        boolean isDataConnectionAvailable = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, TelephonyManager::isDataConnectionAllowed);
        assertFalse("isDataConnectionAvailable", isDataConnectionAvailable);

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER,
                        true));

        waitForMs(1000);
        isDataEnabledForReason = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isDataEnabledForReason(
                        TelephonyManager.DATA_ENABLED_REASON_USER));
        assertTrue("isDataEnabledForReason", isDataEnabledForReason);
        isDataConnectionAvailable = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, TelephonyManager::isDataConnectionAllowed);
        assertTrue("isDataConnectionAvailable", isDataConnectionAvailable);
    }

    @Test
    public void testDataDuringVoiceCallPolicy() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        ShellIdentityUtils.ShellPermissionMethodHelper<Boolean, TelephonyManager> getPolicyHelper =
                (tm) -> tm.isMobileDataPolicyEnabled(
                        TelephonyManager.MOBILE_DATA_POLICY_DATA_ON_NON_DEFAULT_DURING_VOICE_CALL);

        boolean allowDataDuringVoiceCall = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, getPolicyHelper);

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager, (tm) -> tm.setMobileDataPolicyEnabled(
                        TelephonyManager.MOBILE_DATA_POLICY_DATA_ON_NON_DEFAULT_DURING_VOICE_CALL,
                        !allowDataDuringVoiceCall));

        waitForMs(500);
        assertNotEquals(
                "allowDataDuringVoiceCall",
                allowDataDuringVoiceCall,
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, getPolicyHelper));

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager, (tm) -> tm.setMobileDataPolicyEnabled(
                        TelephonyManager.MOBILE_DATA_POLICY_DATA_ON_NON_DEFAULT_DURING_VOICE_CALL,
                        allowDataDuringVoiceCall));

        waitForMs(500);
        assertEquals(
                "allowDataDuringVoiceCall",
                allowDataDuringVoiceCall,
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, getPolicyHelper));
    }

    private interface Condition {
        Object expected();
        Object actual();
    }

    private void waitUntilConditionIsTrueOrTimeout(
            Condition condition, long timeout, String description) {
        final long start = System.currentTimeMillis();
        while (!Objects.equals(condition.expected(), condition.actual())
                && System.currentTimeMillis() - start < timeout) {
            waitForMs(50);
        }
        assertEquals(description, condition.expected(), condition.actual());
    }

    private void waitForDataPolicySetting(ShellIdentityUtils.ShellPermissionMethodHelper<Boolean,
            TelephonyManager> getPolicyHelper, boolean mmsAlwaysAllowed) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return mmsAlwaysAllowed;
                    }

                    @Override
                    public Object actual() {
                        Log.d(TAG, "invokeMethodWithShellPermissions : " + mmsAlwaysAllowed);
                        return ShellIdentityUtils.invokeMethodWithShellPermissions(
                          mTelephonyManager, getPolicyHelper);
                    }
                }, WAIT_FOR_CONDITION, "Policy returned");
    }

    @Test
    public void testAlwaysAllowMmsDataPolicy() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        ShellIdentityUtils.ShellPermissionMethodHelper<Boolean, TelephonyManager> getPolicyHelper =
                (tm) -> tm.isMobileDataPolicyEnabled(
                        TelephonyManager.MOBILE_DATA_POLICY_MMS_ALWAYS_ALLOWED);

        boolean mmsAlwaysAllowed = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, getPolicyHelper);

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager, (tm) -> tm.setMobileDataPolicyEnabled(
                        TelephonyManager.MOBILE_DATA_POLICY_MMS_ALWAYS_ALLOWED,
                        !mmsAlwaysAllowed));

        waitForDataPolicySetting(getPolicyHelper, !mmsAlwaysAllowed);
        assertNotEquals(
                "Not expected mms always allowed after first set",
                mmsAlwaysAllowed,
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, getPolicyHelper));

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager, (tm) -> tm.setMobileDataPolicyEnabled(
                        TelephonyManager.MOBILE_DATA_POLICY_MMS_ALWAYS_ALLOWED,
                        mmsAlwaysAllowed));

        waitForDataPolicySetting(getPolicyHelper, mmsAlwaysAllowed);
        assertEquals(
                "Not expected mms always allowed after second set",
                mmsAlwaysAllowed,
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, getPolicyHelper));
    }

    @Test
    public void testAutoDataSwitchPolicy() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                hasFeature(PackageManager.FEATURE_TELEPHONY_DATA));

        ShellIdentityUtils.ShellPermissionMethodHelper<Boolean, TelephonyManager> getPolicyHelper =
                (tm) -> tm.isMobileDataPolicyEnabled(
                        TelephonyManager.MOBILE_DATA_POLICY_AUTO_DATA_SWITCH);

        boolean autoDatSwitchAllowed = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, getPolicyHelper);

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager, (tm) -> tm.setMobileDataPolicyEnabled(
                        TelephonyManager.MOBILE_DATA_POLICY_AUTO_DATA_SWITCH,
                        !autoDatSwitchAllowed));

        waitForMs(1000);
        assertNotEquals(
                "Not expected auto data switched allowed after first set",
                autoDatSwitchAllowed,
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, getPolicyHelper));

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager, (tm) -> tm.setMobileDataPolicyEnabled(
                        TelephonyManager.MOBILE_DATA_POLICY_AUTO_DATA_SWITCH,
                        autoDatSwitchAllowed));

        waitForMs(1000);
        assertEquals(
                "Not expected auto data switched allowed after second set",
                autoDatSwitchAllowed,
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, getPolicyHelper));
    }

    private int disableNrDualConnectivity() {
        if (!ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isRadioInterfaceCapabilitySupported(
                        TelephonyManager
                                .CAPABILITY_NR_DUAL_CONNECTIVITY_CONFIGURATION_AVAILABLE))) {
            return TelephonyManager.ENABLE_NR_DUAL_CONNECTIVITY_NOT_SUPPORTED;
        }

        int result = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager,
                (tm) -> tm.setNrDualConnectivityState(
                        TelephonyManager.NR_DUAL_CONNECTIVITY_DISABLE));

        boolean isNrDualConnectivityEnabled =
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, (tm) -> tm.isNrDualConnectivityEnabled());
        // Only verify the result for supported devices on IRadio 1.6+
        if (mNetworkHalVersion >= RADIO_HAL_VERSION_1_6
                && result != TelephonyManager.ENABLE_NR_DUAL_CONNECTIVITY_NOT_SUPPORTED) {
            assertFalse("isNrDualConnectivityEnabled", isNrDualConnectivityEnabled);
        }

        return result;
    }

    @Test
    public void testNrDualConnectivityEnable() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        if (!ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isRadioInterfaceCapabilitySupported(
                        TelephonyManager
                                .CAPABILITY_NR_DUAL_CONNECTIVITY_CONFIGURATION_AVAILABLE))) {
            return;
        }

        boolean isInitiallyEnabled = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isNrDualConnectivityEnabled());
        boolean isNrDualConnectivityEnabled;
        int result;
        if (isInitiallyEnabled) {
            result = disableNrDualConnectivity();
            if (result == TelephonyManager.ENABLE_NR_DUAL_CONNECTIVITY_NOT_SUPPORTED) {
                return;
            }
        }


        result = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager,
                (tm) -> tm.setNrDualConnectivityState(
                        TelephonyManager.NR_DUAL_CONNECTIVITY_ENABLE));

        if (result == TelephonyManager.ENABLE_NR_DUAL_CONNECTIVITY_NOT_SUPPORTED) {
            return;
        }

        isNrDualConnectivityEnabled = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isNrDualConnectivityEnabled());
        // Only verify the result for supported devices on IRadio 1.6+
        if (mNetworkHalVersion >= RADIO_HAL_VERSION_1_6) {
            assertTrue("isNrDualConnectivityEnabled", isNrDualConnectivityEnabled);
        }

        if (!isInitiallyEnabled) {
            disableNrDualConnectivity();
        }
    }

    @Test
    public void testPinResult() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        final String empty_pin = ""; // For getting current remaining pin attempt.
        final String pin = "fake_pin";
        final String puk = "fake_puk";
        final String newPin = "fake_new_pin";

        //Refer GSM 02.17 5.6 PIN Management
        //To avoid that sim may enter PUK state,
        //TC should be allowed when current Pin attempt count is reset with 3.
        boolean isEnabled = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, TelephonyManager::isIccLockEnabled);
        PinResult result = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.supplyIccLockPin(empty_pin));
        if (result.getAttemptsRemaining() < 3) {
            Log.d(TAG, "Skipping test and requires that reboot device and unlock pin successfully");
            return;
        }

        result = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.setIccLockEnabled(!isEnabled, pin));
        assertTrue(
                "First result " + result,
                result.getResult() == PinResult.PIN_RESULT_TYPE_INCORRECT
                        || result.getResult() == PinResult.PIN_RESULT_TYPE_FAILURE);
        assertTrue("Result remaining unexpected " + result, result.getAttemptsRemaining() >= -1);
        assertEquals(
                "Unexpected isEnabled",
                isEnabled,
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, TelephonyManager::isIccLockEnabled));

        result = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.changeIccLockPin(pin, newPin));
        assertTrue(
                "Second result " + result,
                result.getResult() == PinResult.PIN_RESULT_TYPE_INCORRECT
                        || result.getResult() == PinResult.PIN_RESULT_TYPE_FAILURE);
        assertTrue(
                "Unexpected 2nd attempt remaining " + result, result.getAttemptsRemaining() >= -1);

        result = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.supplyIccLockPin(pin));
        assertTrue(
                "Third result " + result,
                result.getResult() == PinResult.PIN_RESULT_TYPE_INCORRECT
                        || result.getResult() == PinResult.PIN_RESULT_TYPE_FAILURE);
        assertTrue(
                "Unexpected 3rd attempt remaining " + result, result.getAttemptsRemaining() >= -1);

        result = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.supplyIccLockPuk(puk, pin));
        assertTrue(
                "Fourth result " + result,
                result.getResult() == PinResult.PIN_RESULT_TYPE_INCORRECT
                        || result.getResult() == PinResult.PIN_RESULT_TYPE_FAILURE);
        assertTrue(
                "Unexpected 4th attempt remaining " + result, result.getAttemptsRemaining() >= -1);
    }

    @Test
    public void testSetSignalStrengthUpdateRequest_nullRequest() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // Verify NPE throws if set request with null object
        try {
            mTelephonyManager.setSignalStrengthUpdateRequest(null);
            fail("NullPointerException expected when setSignalStrengthUpdateRequest with null");
        } catch (NullPointerException expected) {
        }
    }

    @Test
    public void testSetSignalStrengthUpdateRequest_noPermission() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        final SignalStrengthUpdateRequest normalRequest =
                new SignalStrengthUpdateRequest.Builder()
                        .setSignalThresholdInfos(List.of(
                                new SignalThresholdInfo.Builder()
                                        .setRadioAccessNetworkType(
                                                AccessNetworkConstants.AccessNetworkType.GERAN)
                                        .setSignalMeasurementType(
                                                SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSI)
                                        .setThresholds(new int[]{-113, -103, -97, -51})
                                        .build()))
                        .setReportingRequestedWhileIdle(true)
                        .build();

        // Verify SE throws for apps without carrier privilege or MODIFY_PHONE_STATE permission
        try {
            mTelephonyManager.setSignalStrengthUpdateRequest(normalRequest);
            fail("SecurityException expected when setSignalStrengthUpdateRequest without "
                    + "carrier privilege or MODIFY_PHONE_STATE permission");
        } catch (SecurityException expected) {
        } finally {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.clearSignalStrengthUpdateRequest(normalRequest));
        }
    }

    @Test
    public void testSetSignalStrengthUpdateRequest_systemThresholdReportingRequestedWhileIdle() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // Verify system privileged app with permission LISTEN_ALWAYS_REPORTED_SIGNAL_STRENGTH can
        // set systemThresholdReportingRequestedWhileIdle to true with empty thresholdInfos
        SignalStrengthUpdateRequest request = new SignalStrengthUpdateRequest.Builder()
                .setSignalThresholdInfos(Collections.EMPTY_LIST)
                .setSystemThresholdReportingRequestedWhileIdle(true)
                .build();

        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager, (tm) -> tm.setSignalStrengthUpdateRequest(request));
        } finally {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.clearSignalStrengthUpdateRequest(request));
        }
    }

    @Test
    public void testSetSignalStrengthUpdateRequest_hysteresisDbSet() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // Verify SE throws for app when set hysteresisDb in the SignalThresholdInfo
        SignalStrengthUpdateRequest requestWithHysteresisDbSet =
                new SignalStrengthUpdateRequest.Builder()
                        .setSignalThresholdInfos(List.of(
                                new SignalThresholdInfo.Builder()
                                        .setRadioAccessNetworkType(
                                                AccessNetworkConstants.AccessNetworkType.GERAN)
                                        .setSignalMeasurementType(
                                                SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSI)
                                        .setThresholds(new int[]{-113, -103, -97, -51})
                                        .setHysteresisDb(10)
                                        .build()))
                        .setReportingRequestedWhileIdle(true)
                        .build();

        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) -> tm.setSignalStrengthUpdateRequest(requestWithHysteresisDbSet));
        } finally {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) -> tm.clearSignalStrengthUpdateRequest(requestWithHysteresisDbSet));
        }
    }


    @Test
    public void testSetSignalStrengthUpdateRequest_hysteresisMsSet() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // Verify SE throws for app when set hysteresisMs in the SignalThresholdInfo
        SignalStrengthUpdateRequest requestWithHysteresisMsSet =
                new SignalStrengthUpdateRequest.Builder()
                        .setSignalThresholdInfos(List.of(
                                new SignalThresholdInfo.Builder()
                                        .setRadioAccessNetworkType(
                                                AccessNetworkConstants.AccessNetworkType.GERAN)
                                        .setSignalMeasurementType(
                                                SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSI)
                                        .setThresholds(new int[]{-113, -103, -97, -51})
                                        .setHysteresisMs(1000) //allowed for system caller only
                                        .build()))
                        .setReportingRequestedWhileIdle(true)
                        .build();
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setSignalStrengthUpdateRequest(requestWithHysteresisMsSet));
            fail("IllegalArgumentException expected when set hysteresisMs in SignalThresholdInfo "
                    + "to true");
        } catch (IllegalArgumentException expected) {
        } finally {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) -> tm.clearSignalStrengthUpdateRequest(requestWithHysteresisMsSet));
        }
    }

    @Test
    public void testSetSignalStrengthUpdateRequest_isEnabledSet() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // Verify SE throws for app when set isEnabled in the SignalThresholdInfo
        SignalStrengthUpdateRequest requestWithThresholdIsEnabledSet =
                new SignalStrengthUpdateRequest.Builder()
                        .setSignalThresholdInfos(List.of(
                                new SignalThresholdInfo.Builder()
                                        .setRadioAccessNetworkType(
                                                AccessNetworkConstants.AccessNetworkType.GERAN)
                                        .setSignalMeasurementType(
                                                SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSI)
                                        .setThresholds(new int[]{-113, -103, -97})
                                        .setIsEnabled(true) //allowed for system caller only
                                        .build()))
                        .setReportingRequestedWhileIdle(true)
                        .build();
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setSignalStrengthUpdateRequest(requestWithThresholdIsEnabledSet));
            fail("IllegalArgumentException expected when set isEnabled in SignalThresholdInfo "
                    + "with true");
        } catch (IllegalArgumentException expected) {
        } finally {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.clearSignalStrengthUpdateRequest(requestWithThresholdIsEnabledSet));
        }
    }

    @Test
    public void testSetSignalStrengthUpdateRequest_tooShortThresholds() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // verify SE throws if app set too short thresholds
        SignalStrengthUpdateRequest requestWithTooShortThresholds =
                new SignalStrengthUpdateRequest.Builder()
                        .setSignalThresholdInfos(List.of(
                                new SignalThresholdInfo.Builder()
                                        .setRadioAccessNetworkType(
                                                AccessNetworkConstants.AccessNetworkType.GERAN)
                                        .setSignalMeasurementType(
                                                SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSI)
                                        .setThresholds(new int[]{}, true /*isSystem*/)
                                        .build()))
                        .setReportingRequestedWhileIdle(true)
                        .build();
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setSignalStrengthUpdateRequest(requestWithTooShortThresholds));
            fail("IllegalArgumentException expected when set thresholds that is too short");
        } catch (IllegalArgumentException expected) {
        } finally {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.clearSignalStrengthUpdateRequest(requestWithTooShortThresholds));
        }
    }

    @Test
    public void testSetSignalStrengthUpdateRequest_tooLongThresholds() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // verify SE throws if app set too long thresholds
        SignalStrengthUpdateRequest requestWithTooLongThresholds =
                new SignalStrengthUpdateRequest.Builder()
                        .setSignalThresholdInfos(List.of(
                                new SignalThresholdInfo.Builder()
                                        .setRadioAccessNetworkType(
                                                AccessNetworkConstants.AccessNetworkType.GERAN)
                                        .setSignalMeasurementType(
                                                SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSI)
                                        .setThresholds(new int[]{-113, -103, -97, -61, -51},
                                            true /*isSystem*/)
                                        .build()))
                        .setReportingRequestedWhileIdle(true)
                        .build();
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setSignalStrengthUpdateRequest(requestWithTooLongThresholds));
            fail("IllegalArgumentException expected when set thresholds that is too long");
        } catch (IllegalArgumentException expected) {
        } finally {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.clearSignalStrengthUpdateRequest(requestWithTooLongThresholds));
        }
    }

    @Test
    public void testSetSignalStrengthUpdateRequest_duplicatedRequest() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        final SignalStrengthUpdateRequest normalRequest =
                new SignalStrengthUpdateRequest.Builder()
                        .setSignalThresholdInfos(List.of(
                                new SignalThresholdInfo.Builder()
                                        .setRadioAccessNetworkType(
                                                AccessNetworkConstants.AccessNetworkType.GERAN)
                                        .setSignalMeasurementType(
                                                SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSI)
                                        .setThresholds(new int[]{-113, -103, -97, -51})
                                        .build()))
                        .setReportingRequestedWhileIdle(true)
                        .build();

        // Verify IllegalStateException should throw when set the same request twice
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.setSignalStrengthUpdateRequest(normalRequest));
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setSignalStrengthUpdateRequest(normalRequest));
            fail("IllegalStateException expected when setSignalStrengthUpdateRequest twice with "
                    + "same request object");
        } catch (IllegalStateException expected) {
        } finally {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.clearSignalStrengthUpdateRequest(normalRequest));
        }
    }

    @Test
    public void testClearSignalStrengthUpdateRequest_nullRequest() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // Verify NPE should throw if clear request with null object
        try {
            mTelephonyManager.clearSignalStrengthUpdateRequest(null);
            fail("NullPointerException expected when clearSignalStrengthUpdateRequest with null");
        } catch (NullPointerException expected) {
        }
    }

    @Test
    public void testClearSignalStrengthUpdateRequest_noPermission() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        final SignalStrengthUpdateRequest normalRequest =
                new SignalStrengthUpdateRequest.Builder()
                        .setSignalThresholdInfos(List.of(
                                new SignalThresholdInfo.Builder()
                                        .setRadioAccessNetworkType(
                                                AccessNetworkConstants.AccessNetworkType.GERAN)
                                        .setSignalMeasurementType(
                                                SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSI)
                                        .setThresholds(new int[]{-113, -103, -97, -51})
                                        .build()))
                        .setReportingRequestedWhileIdle(true)
                        .build();

        // Verify SE throws for apps without carrier privilege or MODIFY_PHONE_STATE permission
        try {
            mTelephonyManager.clearSignalStrengthUpdateRequest(normalRequest);
            fail("SecurityException expected when clearSignalStrengthUpdateRequest without "
                    + "carrier privilege or MODIFY_PHONE_STATE permission");
        } catch (SecurityException expected) {
        }
    }

    @Test
    public void testClearSignalStrengthUpdateRequest_clearWithNoSet() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        SignalStrengthUpdateRequest requestNeverSetBefore = new SignalStrengthUpdateRequest
                .Builder()
                .setSignalThresholdInfos(List.of(new SignalThresholdInfo.Builder()
                        .setRadioAccessNetworkType(AccessNetworkConstants.AccessNetworkType.GERAN)
                        .setSignalMeasurementType(SignalThresholdInfo.SIGNAL_MEASUREMENT_TYPE_RSSI)
                        .setThresholds(new int[]{-113, -103, -97, -51})
                        .build()))
                .setReportingRequestedWhileIdle(true)
                .build();

        // Verify clearSignalStrengthUpdateRequest is no-op when clear request that was not set
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.clearSignalStrengthUpdateRequest(requestNeverSetBefore));
    }

    @Test
    public void testSendThermalMitigationRequest() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        StringBuilder cmdBuilder = new StringBuilder();
        cmdBuilder.append(THERMAL_MITIGATION_COMMAND_BASE).append(ALLOW_PACKAGE_SUBCOMMAND)
                .append(TELEPHONY_CTS_PACKAGE);
        TelephonyUtils.executeShellCommand(InstrumentationRegistry.getInstrumentation(),
                cmdBuilder.toString());

        long arbitraryCompletionWindowMillis = 60000L;

        boolean isDataThrottlingSupported = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.isRadioInterfaceCapabilitySupported(
                        TelephonyManager.CAPABILITY_THERMAL_MITIGATION_DATA_THROTTLING));

        int thermalMitigationResult = -1;
        if (isDataThrottlingSupported) {
            // Test a proper data throttling thermal mitigation request.
            thermalMitigationResult = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.sendThermalMitigationRequest(
                        new ThermalMitigationRequest.Builder()
                                .setThermalMitigationAction(ThermalMitigationRequest
                                        .THERMAL_MITIGATION_ACTION_DATA_THROTTLING)
                                .setDataThrottlingRequest(new DataThrottlingRequest.Builder()
                                        .setDataThrottlingAction(DataThrottlingRequest
                                                .DATA_THROTTLING_ACTION_THROTTLE_SECONDARY_CARRIER)
                                        .setCompletionDurationMillis(arbitraryCompletionWindowMillis)
                                        .build())
                                .build()));

            assertEquals(
                    "thermalMitigationResult",
                    TelephonyManager.THERMAL_MITIGATION_RESULT_SUCCESS,
                    thermalMitigationResult);
        }
        // Test negative completionDurationSecs is an invalid parameter.
        try {
            thermalMitigationResult = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.sendThermalMitigationRequest(
                            new ThermalMitigationRequest.Builder()
                                    .setThermalMitigationAction(ThermalMitigationRequest
                                            .THERMAL_MITIGATION_ACTION_DATA_THROTTLING)
                                    .setDataThrottlingRequest(new DataThrottlingRequest.Builder()
                                            .setDataThrottlingAction(DataThrottlingRequest
                                                    .DATA_THROTTLING_ACTION_THROTTLE_PRIMARY_CARRIER
                                            )
                                            .setCompletionDurationMillis(-1)
                                            .build())
                                    .build()));
        } catch (IllegalArgumentException e) {
        }

        // Test non-zero completionDurationSecs is an invalid parameter for data throttling hold.
        try {
            thermalMitigationResult = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.sendThermalMitigationRequest(
                            new ThermalMitigationRequest.Builder()
                                    .setThermalMitigationAction(ThermalMitigationRequest
                                            .THERMAL_MITIGATION_ACTION_DATA_THROTTLING)
                                    .setDataThrottlingRequest(new DataThrottlingRequest.Builder()
                                            .setDataThrottlingAction(
                                                    DataThrottlingRequest
                                                            .DATA_THROTTLING_ACTION_HOLD)
                                            .setCompletionDurationMillis(
                                                    arbitraryCompletionWindowMillis)
                                            .build())
                                    .build()));
        } catch (IllegalArgumentException e) {
        }

        // Test null DataThrottlingParams is an invalid parameter for data throttling request.
        try {
            thermalMitigationResult = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.sendThermalMitigationRequest(
                            new ThermalMitigationRequest.Builder()
                                    .setThermalMitigationAction(ThermalMitigationRequest
                                            .THERMAL_MITIGATION_ACTION_DATA_THROTTLING)
                                    .build()));
        } catch (IllegalArgumentException e) {
        }

        // Test non-null DataThrottlingParams is an invalid parameter for voice only request.
        try {
            thermalMitigationResult = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.sendThermalMitigationRequest(
                            new ThermalMitigationRequest.Builder()
                                    .setThermalMitigationAction(
                                            ThermalMitigationRequest
                                                    .THERMAL_MITIGATION_ACTION_VOICE_ONLY)
                                    .setDataThrottlingRequest(new DataThrottlingRequest.Builder()
                                            .setDataThrottlingAction(
                                                    DataThrottlingRequest
                                                    .DATA_THROTTLING_ACTION_THROTTLE_PRIMARY_CARRIER
                                            )
                                            .setCompletionDurationMillis(-1)
                                            .build())
                            .build()));
        } catch (IllegalArgumentException e) {
        }

        // Test non-null DataThrottlingParams is an invalid parameter for radio off request.
        try {
            thermalMitigationResult = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.sendThermalMitigationRequest(
                            new ThermalMitigationRequest.Builder()
                                    .setThermalMitigationAction(
                                            ThermalMitigationRequest
                                                    .THERMAL_MITIGATION_ACTION_RADIO_OFF)
                                    .setDataThrottlingRequest(new DataThrottlingRequest.Builder()
                                            .setDataThrottlingAction(DataThrottlingRequest
                                                    .DATA_THROTTLING_ACTION_THROTTLE_PRIMARY_CARRIER
                                            )
                                            .setCompletionDurationMillis(-1)
                                            .build())
                            .build()));
        } catch (IllegalArgumentException e) {
        }
    }

    @Test
    public void testIsRadioInterfaceCapabilitySupported() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        assertFalse("empty", mTelephonyManager.isRadioInterfaceCapabilitySupported("empty"));
        assertFalse("null", mTelephonyManager.isRadioInterfaceCapabilitySupported(null));
        assertFalse("empty empty", mTelephonyManager.isRadioInterfaceCapabilitySupported(""));
    }

    private Set<CellIdentity> getRegisteredCellIdentities() {
        ServiceState ss = mTelephonyManager.getServiceState();
        Set<CellIdentity> cidSet = new ArraySet<>(2);
        for (NetworkRegistrationInfo nri : ss.getNetworkRegistrationInfoListForTransportType(
                AccessNetworkConstants.TRANSPORT_TYPE_WWAN)) {
            if (nri.isRegistered()) cidSet.add(nri.getCellIdentity());
        }
        return cidSet;
    }

    private boolean hasMultipleRegisteredSubscriptions() {
        final int[] activeSubIds = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mSubscriptionManager, (sm) ->sm.getActiveSubscriptionIdList());
        int registeredSubscriptions = 0;
        for (int subId : activeSubIds) {
            ServiceState ss = mTelephonyManager.createForSubscriptionId(subId).getServiceState();
            for (NetworkRegistrationInfo nri : ss.getNetworkRegistrationInfoListForTransportType(
                    AccessNetworkConstants.TRANSPORT_TYPE_WWAN)) {
                if (nri.isRegistered()) {
                    registeredSubscriptions++;
                    break;
                }
            }
        }
        return registeredSubscriptions > 1;
    }

    @Test
    public void testGetAllCellInfo() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        mLocationHelper.enable();

        // For INetworkRadio <1.5, just verify that calling the method doesn't throw an error.
        if (mNetworkHalVersion < RADIO_HAL_VERSION_1_5) {
            mTelephonyManager.getAllCellInfo();
            return;
        }

        // Partial fix for a race condition in the event that devices do not proactively
        // update Android about a change in the available CellInfo. This bit of code tries
        // to force the update to happen if it didn't happen organically. Note: it is still
        // possible that a device which is reselecting between cells during CTS testing
        // (which is unlikely but possible) will have stale cellInfo during this test due to
        // power optimizations.
        final CountDownLatch latch = new CountDownLatch(1);
        mTelephonyManager.requestCellInfoUpdate(
                Runnable::run,
                new TelephonyManager.CellInfoCallback() {
                    @Override
                    public void onCellInfo(List<CellInfo> unused) {
                        latch.countDown();
                    }

                    @Override
                    public void onError(int unusedErrorCode, Throwable unusedThrowable) {
                        latch.countDown();
                    }
                });
        assertTrue(latch.await(500, TimeUnit.MILLISECONDS));

        boolean isVoiceCapable = mTelephonyManager.isDeviceVoiceCapable();
        boolean isDataCapable = mTelephonyManager.isDataCapable();

        List<CellInfo> allCellInfo = mTelephonyManager.getAllCellInfo();
        assertFalse("Empty cell list", allCellInfo.isEmpty());
        for (CellInfo cellInfo : allCellInfo) {
            CellIdentity cellIdentity = cellInfo.getCellIdentity();
            int[] bands;
            if (cellIdentity instanceof CellIdentityLte) {
                bands = ((CellIdentityLte) cellIdentity).getBands();
                if (cellInfo.isRegistered()) assertTrue(bands.length > 0);
                for (int band : bands) {
                    assertTrue(
                            "CellIdentityLte has invalid bands. " + cellIdentity,
                            band >= AccessNetworkConstants.EutranBand.BAND_1
                                    && band <= AccessNetworkConstants.EutranBand.BAND_88);
                }
            } else if (cellIdentity instanceof CellIdentityNr) {
                bands = ((CellIdentityNr) cellIdentity).getBands();
                if (cellInfo.isRegistered()) assertTrue(bands.length > 0);
                for (int band : bands) {
                    assertTrue(
                            "CellIdentityNr has invalid bands. " + cellIdentity,
                            (band >= AccessNetworkConstants.NgranBands.BAND_1
                                            && band <= AccessNetworkConstants.NgranBands.BAND_95)
                                    || (band >= AccessNetworkConstants.NgranBands.BAND_257
                                            && band <= AccessNetworkConstants.NgranBands.BAND_261));
                }
            }

            // TODO(229311863): This can theoretically break on a DSDS device where both SIMs are
            // registered because CellInfo returns data for both modems and this code only cross
            // checks against the default subscription.
            if (hasMultipleRegisteredSubscriptions()) continue;

            boolean isSameCell = false;
            if (cellInfo.isRegistered()) {
                for (CellIdentity cid : getRegisteredCellIdentities()) {
                    if (cellIdentity.isSameCell(cid)) isSameCell = true;
                }

                boolean isDataNetworkTypeMatched = false;
                boolean isVoiceNetworkTypeMatched = false;
                int voiceNetworkType = TelephonyManager.NETWORK_TYPE_UNKNOWN;
                int dataNetworkType = TelephonyManager.NETWORK_TYPE_UNKNOWN;
                if (isVoiceCapable) {
                    voiceNetworkType = mTelephonyManager.getVoiceNetworkType();
                    isVoiceNetworkTypeMatched =
                            sNetworkTypes.get(cellIdentity.getClass()).contains(voiceNetworkType);
                }
                if (isDataCapable) {
                    dataNetworkType = mTelephonyManager.getDataNetworkType();
                    isDataNetworkTypeMatched =
                            sNetworkTypes.get(cellIdentity.getClass()).contains(dataNetworkType);
                }

                assertTrue(
                        "cell identity's network type does not match either voice network "
                                + "type "
                                + TelephonyManager.getNetworkTypeName(voiceNetworkType)
                                + " or data network type "
                                + TelephonyManager.getNetworkTypeName(dataNetworkType)
                                + cellIdentity,
                        (isVoiceNetworkTypeMatched || isDataNetworkTypeMatched));
                assertTrue(
                        "Registered CellInfo#CellIdentity not found in ServiceState",
                        isSameCell);
            }
        }
    }

    @Test
    @ApiTest(apis = {"android.telephony.CarrierConfigManager#KEY_CARRIER_METERED_APN_TYPES_STRINGS",
            "android.telephony.CarrierConfigManager#KEY_CARRIER_METERED_ROAMING_APN_TYPES_STRINGS",
            "android.telephony.TelephonyManager#isApnMetered"})
    public void testIsApnMetered() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        PersistableBundle carrierConfig = new PersistableBundle();
        carrierConfig.putStringArray(
                CarrierConfigManager.KEY_CARRIER_METERED_APN_TYPES_STRINGS,
                new String[] {ApnSetting.TYPE_MMS_STRING});
        carrierConfig.putStringArray(
                CarrierConfigManager.KEY_CARRIER_METERED_ROAMING_APN_TYPES_STRINGS,
                new String[] {ApnSetting.TYPE_MMS_STRING});
        overrideCarrierConfig(carrierConfig);

        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity(
                            android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            PollingCheck.waitFor(
                    5000,
                    () -> !mTelephonyManager.isApnMetered(ApnSetting.TYPE_DUN),
                    "Timeout when waiting for DUN APN to become unmetered");
            PollingCheck.waitFor(
                    5000,
                    () -> mTelephonyManager.isApnMetered(ApnSetting.TYPE_MMS),
                    "Timeout when waiting for MMS APN to become metered");

            assertTrue("mms", mTelephonyManager.isApnMetered(ApnSetting.TYPE_MMS));
            assertFalse("dun", mTelephonyManager.isApnMetered(ApnSetting.TYPE_DUN));
        } finally {
            // Restore the original carrier config
            overrideCarrierConfig(null);
            // Revoke the permission READ_PRIVILEGED_PHONE_STATE
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }

        carrierConfig.putStringArray(
                CarrierConfigManager.KEY_CARRIER_METERED_APN_TYPES_STRINGS,
                new String[] {ApnSetting.TYPE_DUN_STRING});
        carrierConfig.putStringArray(
                CarrierConfigManager.KEY_CARRIER_METERED_ROAMING_APN_TYPES_STRINGS,
                new String[] {ApnSetting.TYPE_DUN_STRING});
        overrideCarrierConfig(carrierConfig);
        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity(
                            android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            PollingCheck.waitFor(5000, () -> mTelephonyManager.isApnMetered(ApnSetting.TYPE_DUN),
                    "Timeout when waiting for DUN APN to become metered");
            PollingCheck.waitFor(5000, () -> !mTelephonyManager.isApnMetered(ApnSetting.TYPE_MMS),
                    "Timeout when waiting for MMS APN to become unmetered");

            assertFalse("2nd mms", mTelephonyManager.isApnMetered(ApnSetting.TYPE_MMS));
            assertTrue("2nd dun", mTelephonyManager.isApnMetered(ApnSetting.TYPE_DUN));
        } finally {
            overrideCarrierConfig(null);
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    /**
     * Validate Emergency Number address that only contains the dialable character.
     *
     * @param address Emergency number address to validate
     * @return {@code true} if the address is valid; {@code false} otherwise.
     */
    private static boolean validateEmergencyNumberAddress(String address) {
        if (address == null) {
            return false;
        }
        for (char c : address.toCharArray()) {
            if (!isDialable(c)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Validate Emergency Number country Iso
     *
     * @param countryIso Emergency number country iso to validate
     * @return {@code true} if the country iso is valid; {@code false} otherwise.
     */
    private static boolean validateEmergencyNumberCountryIso(String countryIso) {
        if (countryIso == null) {
            return false;
        }
        int length = countryIso.length();
        return length >= 0 && length <= 2;
    }

    /**
     * Validate Emergency Number MNC
     *
     * @param mnc Emergency number MNC to validate
     * @return {@code true} if the MNC is valid; {@code false} otherwise.
     */
    private static boolean validateEmergencyNumberMnc(String mnc) {
        if (mnc == null) {
            return false;
        }
        int length = mnc.length();
        return length >= 0 && length <= 3;
    }

    /**
     * Validate Emergency service category list
     *
     * @param categories Emergency service category list to validate
     * @return {@code true} if the category list is valid; {@code false} otherwise.
     */
    private static boolean validateEmergencyServiceCategoryList(List<Integer> categories) {
        if (categories == null) {
            return false;
        }
        if (categories.contains(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_UNSPECIFIED)) {
            return categories.size() == 1;
        }
        for (int category : categories) {
            if (!EMERGENCY_SERVICE_CATEGORY_SET.contains(category)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Validate Emergency number source list
     *
     * @param categories Emergency number source list to validate
     * @return {@code true} if the source list is valid; {@code false} otherwise.
     */
    private static boolean validateEmergencyNumberSourceList(List<Integer> sources) {
        if (sources == null) {
            return false;
        }
        for (int source : sources) {
            if (!EMERGENCY_NUMBER_SOURCE_SET.contains(source)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Validate Emergency call routing.
     *
     * @param routing Emergency call routing to validate
     * @return {@code true} if the emergency call routing is valid; {@code false} otherwise.
     */
    private static boolean validateEmergencyCallRouting(int routing) {
        return routing >= EmergencyNumber.EMERGENCY_CALL_ROUTING_UNKNOWN
                && routing <= (EmergencyNumber.EMERGENCY_CALL_ROUTING_EMERGENCY
                | EmergencyNumber.EMERGENCY_CALL_ROUTING_NORMAL);
    }

    /**
     * Valid the emergency number should be at least from a valid source.
     *
     * @param emergencyNumber Emergency number to verify
     * @return {@code true} if the emergency number is from any source; {@code false} otherwise.
     */
    private static boolean validateEmergencyNumberFromAnySource(EmergencyNumber emergencyNumber) {
        boolean isFromAnySource = false;
        for (int possibleSourceValue = EMERGENCY_NUMBER_SOURCE_RIL_ECCLIST;
                possibleSourceValue <= (EmergencyNumber.EMERGENCY_NUMBER_SOURCE_NETWORK_SIGNALING
                        | EmergencyNumber.EMERGENCY_NUMBER_SOURCE_SIM
                        | EmergencyNumber.EMERGENCY_NUMBER_SOURCE_DATABASE
                        | EmergencyNumber.EMERGENCY_NUMBER_SOURCE_MODEM_CONFIG
                        | EmergencyNumber.EMERGENCY_NUMBER_SOURCE_DEFAULT);
                possibleSourceValue++) {
            if (emergencyNumber.isFromSources(possibleSourceValue)) {
                isFromAnySource = true;
                break;
            }
        }
        return isFromAnySource;
    }

    /**
     * Valid the emergency number should be at least in a valid category.
     *
     * @param emergencyNumber Emergency number to verify
     * @return {@code true} if it is in any category; {@code false} otherwise.
     */
    private static boolean validateEmergencyNumberInAnyCategory(EmergencyNumber emergencyNumber) {
        boolean isInAnyCategory = false;
        for (int possibleCategoryValue = EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_UNSPECIFIED;
                possibleCategoryValue <= (EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_POLICE
                        | EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_AMBULANCE
                        | EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_FIRE_BRIGADE
                        | EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_MARINE_GUARD
                        | EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_MOUNTAIN_RESCUE
                        | EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_MIEC
                        | EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_AIEC);
                possibleCategoryValue++) {
            if (emergencyNumber.isInEmergencyServiceCategories(possibleCategoryValue)) {
                isInAnyCategory = true;
                break;
            }
        }
        return isInAnyCategory;
    }

    @SuppressWarnings("SelfComparison") // TODO: Fix me
    private static boolean validateEmergencyNumberCompareTo(
            List<EmergencyNumber> emergencyNumberList) {
        if (emergencyNumberList == null) {
            return false;
        }
        if (emergencyNumberList.size() > 0) {
            EmergencyNumber emergencyNumber = emergencyNumberList.get(0);
            if (emergencyNumber.compareTo(emergencyNumber) != 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean isDialable(char c) {
        return (c >= '0' && c <= '9') || c == '*' || c == '#' || c == '+' || c == 'N';
    }

    private Map.Entry<Integer, Integer> getValidSlotIndexAndPort() {
        return ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> {

                    List<UiccCardInfo> cardInfos = mTelephonyManager.getUiccCardsInfo();
                    Set<String> presentCards = Arrays.stream(mTelephonyManager.getUiccSlotsInfo())
                            .filter(Objects::nonNull)
                            .filter(port -> port.getPorts().stream().anyMatch(portInfo ->
                                    portInfo.isActive()))
                            .map(UiccSlotInfo::getCardId)
                            .filter(Objects::nonNull)
                            // hack around getUiccSlotsInfo not stripping trailing F
                            .map(s -> s.endsWith("F") ? s.substring(0, s.length() - 1) : s)
                            .collect(Collectors.toSet());
                    int slotIndex = -1;
                    int portIndex = -1;
                    for (UiccCardInfo cardInfo : cardInfos) {
                        for (UiccPortInfo portInfo : cardInfo.getPorts()) {
                            if (presentCards.contains(portInfo.getIccId())
                                    || presentCards.contains(cardInfo.getEid())) {
                                slotIndex = cardInfo.getPhysicalSlotIndex();
                                portIndex = portInfo.getPortIndex();
                                Log.d(TAG, "SlotIndex : " + slotIndex + " and portIndex :"
                                        + portIndex);
                                break;
                            }
                        }
                    }
                    if (slotIndex < 0) {
                        fail("Test must be run with SIM card inserted, presentCards = "
                                + presentCards + "cardinfos = " + cardInfos);
                    }
                    return Map.entry(slotIndex, portIndex);
                });
    }

    public static void waitForMs(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Log.d(TAG, "InterruptedException while waiting", e);
        }
    }

    /**
     * Verify that the phone is supporting the action of setForbiddenPlmn.
     *
     * @return whether to proceed the test
     */
    private boolean test() {
        if (!mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return false;
        }
        return mTelephonyManager.getPhoneType() == TelephonyManager.PHONE_TYPE_GSM;
    }

    private static int makeRadioVersion(int major, int minor) {
        if (major < 0 || minor < 0) return 0;
        return major * 100 + minor;
    }

    private Executor mSimpleExecutor = Runnable::run;

    private static MockSignalStrengthsTelephonyCallback mMockSignalStrengthsTelephonyCallback;

    private class MockSignalStrengthsTelephonyCallback extends TelephonyCallback
            implements TelephonyCallback.SignalStrengthsListener {
        @Override
        public void onSignalStrengthsChanged(SignalStrength signalStrength) {
            if (!mOnSignalStrengthsChanged) {
                synchronized (mLock) {
                    mOnSignalStrengthsChanged = true;
                    mLock.notify();
                }
            }
        }
    }

    @Test
    public void testRegisterTelephonyCallbackWithNonLooper() throws Throwable {
        mMockSignalStrengthsTelephonyCallback = new MockSignalStrengthsTelephonyCallback();

        // Test register, generates an mOnSignalStrengthsChanged event
        mTelephonyManager.registerTelephonyCallback(mSimpleExecutor,
                mMockSignalStrengthsTelephonyCallback);

        synchronized (mLock) {
            if (!mOnSignalStrengthsChanged) {
                mLock.wait(TOLERANCE);
            }
        }
        assertTrue("Test register, mOnSignalStrengthsChanged should be true.",
                mOnSignalStrengthsChanged);

        // Test unregister
        mOnSignalStrengthsChanged = false;
        // unregister again, to make sure doing so does not call the listener
        mTelephonyManager.unregisterTelephonyCallback(mMockSignalStrengthsTelephonyCallback);

        assertFalse("Test unregister, mOnSignalStrengthsChanged should be false.",
                mOnSignalStrengthsChanged);
    }

    private static MockCellInfoListener mMockCellInfoListener;

    private class MockCellInfoListener extends TelephonyCallback
            implements TelephonyCallback.CellInfoListener {
        @Override
        public void onCellInfoChanged(@NonNull List<CellInfo> cellInfo) {
            if (!mOnCellInfoChanged) {
                synchronized (mLock) {
                    mOnCellInfoChanged = true;
                    mLock.notify();
                }
            }
        }
    }

    @Test
    public void testRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        mLocationHelper.enable();

        TestThread t = new TestThread(() -> {
            Looper.prepare();
            mMockCellInfoListener = new MockCellInfoListener();
            synchronized (mLock) {
                mLock.notify(); // listener is ready
            }

            Looper.loop();
        });

        synchronized (mLock) {
            t.start();
            mLock.wait(TOLERANCE); // wait for listener
        }

        // Test register
        synchronized (mLock) {
            // .registerTelephonyCallback generates an onCellLocationChanged event
            mTelephonyManager.registerTelephonyCallback(mSimpleExecutor, mMockCellInfoListener);
            mLock.wait(TOLERANCE);

            assertTrue("Test register, mOnCellInfoChanged should be true.", mOnCellInfoChanged);
        }

        synchronized (mLock) {
            mOnCellInfoChanged = false;

            CellInfoResultsCallback resultsCallback = new CellInfoResultsCallback();
            mTelephonyManager.requestCellInfoUpdate(mSimpleExecutor, resultsCallback);
            mLock.wait(TOLERANCE);

            assertTrue("Test register, mOnCellInfoChanged should be true.", mOnCellInfoChanged);
        }

        // unregister the listener
        mTelephonyManager.unregisterTelephonyCallback(mMockCellInfoListener);
        Thread.sleep(TOLERANCE);

        // Test unregister
        synchronized (mLock) {
            mOnCellInfoChanged = false;
            // unregister again, to make sure doing so does not call the listener
            mTelephonyManager.unregisterTelephonyCallback(mMockCellInfoListener);
            CellLocation.requestLocationUpdate();
            mLock.wait(TOLERANCE);

            assertFalse("Test unregister, mOnCellInfoChanged should be false.", mOnCellInfoChanged);
        }
    }

    private class CellInfoResultsCallback extends TelephonyManager.CellInfoCallback {
        public List<CellInfo> cellInfo;

        @Override
        public synchronized void onCellInfo(List<CellInfo> cellInfo) {
            this.cellInfo = cellInfo;
            notifyAll();
        }

        public synchronized void wait(int millis) throws InterruptedException {
            if (cellInfo == null) {
                super.wait(millis);
            }
        }
    }

    private void setAppOpsPermissionAllowed(boolean allowed, String op) {
        AppOpsManager appOpsManager = getContext().getSystemService(AppOpsManager.class);
        int mode = allowed ? AppOpsManager.MODE_ALLOWED : AppOpsManager.opToDefaultMode(op);
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                appOpsManager, (appOps) -> appOps.setUidMode(op, Process.myUid(), mode));
    }

    /**
     * Verifies that {@link TelephonyManager#getNetworkSlicingConfiguration()} does not throw any
     * exception
     */
    @Test
    public void testGetNetworkSlicingConfiguration() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        CompletableFuture<NetworkSlicingConfig> resultFuture = new CompletableFuture<>();
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.getNetworkSlicingConfiguration(mSimpleExecutor, resultFuture::complete));
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#checkCarrierPrivilegesForPackage"})
    public void testCheckCarrierPrivilegesForPackageEnforcesReadPrivilege() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity(
                            android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            mTelephonyManager.checkCarrierPrivilegesForPackage(mSelfPackageName);
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .dropShellPermissionIdentity();
        }
    }

    @Test
    public void testCheckCarrierPrivilegesForPackageThrowsExceptionWithoutReadPrivilege() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try {
            mTelephonyManager.checkCarrierPrivilegesForPackage(mSelfPackageName);
            fail("TelephonyManager#checkCarrierPrivilegesForPackage must be protected "
                    + "with READ_PRIVILEGED_PHONE_STATE");
        } catch (SecurityException e) {
            // expected
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    @ApiTest(apis = {"android.telephony.TelephonyManager#checkCarrierPrivilegesForPackage"})
    public void testCheckCarrierPrivilegesForPackageWithSegmentEnforcesReadPrivilege() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try (PermissionContext p = TestApis.permissions().withPermission(
                android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE)) {
            int result = mTelephonyManager.checkCarrierPrivilegesForPackage(
                    mSelfPackageName, CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS);
            assertEquals(TelephonyManager.CARRIER_PRIVILEGE_STATUS_NO_ACCESS, result);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    @ApiTest(apis = {"android.telephony.TelephonyManager#checkCarrierPrivilegesForPackage"})
    public void
            testCheckCarrierPrivilegesForPackageWithSegmentThrowsExceptionWithoutReadPrivilege() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try (PermissionContext p = TestApis.permissions().withoutPermission(
                android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE)) {
            assertThrows(SecurityException.class, () ->
                    mTelephonyManager.checkCarrierPrivilegesForPackage(
                            mSelfPackageName,
                            CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS));
        }
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#checkCarrierPrivilegesForPackageAnyPhone"})
    public void testCheckCarrierPrivilegesForPackageAnyPhone() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try {
            mTelephonyManager.checkCarrierPrivilegesForPackageAnyPhone(mSelfPackageName);
            fail("TelephonyManager#checkCarrierPrivilegesForPackageAnyPhone must be protected "
                    + "with READ_PRIVILEGED_PHONE_STATE");
        } catch (SecurityException expected) {
        }

        try {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .adoptShellPermissionIdentity(
                        android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            mTelephonyManager.checkCarrierPrivilegesForPackageAnyPhone(mSelfPackageName);
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#getCarrierPackageNamesForIntentAndPhone"})
    public void testGetCarrierPackageNamesForIntentAndPhoneEnforcesReadPrivilege() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity(
                            android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            Intent intent = new Intent();
            int phoneId = 1;
            mTelephonyManager.getCarrierPackageNamesForIntentAndPhone(intent, phoneId);
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .dropShellPermissionIdentity();
        }
    }

    @Test
    public void testGetCarrierPackageNamesForIntentAndPhoneThrowsExceptionWithoutReadPrivilege() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try {
            Intent intent = new Intent();
            int phoneId = 1;
            mTelephonyManager.getCarrierPackageNamesForIntentAndPhone(intent, phoneId);
            fail("TelephonyManager#getCarrierPackageNamesForIntentAndPhone must be protected "
                    + "with READ_PRIVILEGED_PHONE_STATE");
        } catch (SecurityException e) {
            // expected
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .dropShellPermissionIdentity();
        }
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#getPackagesWithCarrierPrivileges"})
    @RequiresFlagsEnabled(android.os.Flags.FLAG_MAINLINE_VCN_PLATFORM_API)
    public void testGetPackagesWithCarrierPrivilegesEnforcesReadPrivilege() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity(
                            android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            mTelephonyManager.getPackagesWithCarrierPrivileges();
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .dropShellPermissionIdentity();
        }
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#getPackagesWithCarrierPrivileges"})
    @RequiresFlagsEnabled(android.os.Flags.FLAG_MAINLINE_VCN_PLATFORM_API)
    public void testGetPackagesWithCarrierPrivilegesThrowsExceptionWithoutReadPrivilege() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try {
            mTelephonyManager.getPackagesWithCarrierPrivileges();
            fail("TelephonyManager#getPackagesWithCarrierPrivileges must be protected "
                    + "with READ_PRIVILEGED_PHONE_STATE");
        } catch (SecurityException e) {
            // expected
        }
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#getSimSlotMapping",
            "android.telephony.TelephonyManager#setSimSlotMapping"})
    public void testSimSlotMapping() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
        Collection<UiccSlotMapping> simSlotMapping = mTelephonyManager.getSimSlotMapping();
        // passing slotMapping combination
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity(android.Manifest.permission.MODIFY_PHONE_STATE);
        try {
            mTelephonyManager.setSimSlotMapping(simSlotMapping);
        } catch (IllegalArgumentException | IllegalStateException e) {
            // if HAL version is less than 2.0, vendors may not have implemented API,
            // skipping the failure.
            if (mConfigHalVersion >= RADIO_HAL_VERSION_2_0) {
                throw new AssertionError(
                        "Not Expected Fail, Error in setSimSlotMapping", e);
            }
        }

        List<UiccSlotMapping> slotMappingList = new ArrayList<>();
        // invalid logicalSlotIndex - Fail
        UiccSlotMapping slotMapping1 = new UiccSlotMapping(
                TelephonyManager.DEFAULT_PORT_INDEX, /*portIndex*/
                1, /*physicalSlotIndex*/
                SubscriptionManager.INVALID_PHONE_INDEX /*logicalSlotIndex*/);
        UiccSlotMapping slotMapping2 = new UiccSlotMapping(
                TelephonyManager.DEFAULT_PORT_INDEX, /*portIndex*/
                0, /*physicalSlotIndex*/
                0 /*logicalSlotIndex*/);
        slotMappingList.add(slotMapping1);
        slotMappingList.add(slotMapping2);
        try {
            mTelephonyManager.setSimSlotMapping(slotMappingList);
            fail("Expected IllegalStateException, invalid UiccSlotMapping data found");
        } catch (IllegalStateException e) {
            //expected
        }
        slotMappingList.clear();

        // Duplicate logicalSlotIndex - Fail
        UiccSlotMapping slotMapping3 = new UiccSlotMapping(
                TelephonyManager.DEFAULT_PORT_INDEX, /*portIndex*/
                1, /*physicalSlotIndex*/
                0 /*logicalSlotIndex*/);
        UiccSlotMapping slotMapping4 = new UiccSlotMapping(
                TelephonyManager.DEFAULT_PORT_INDEX, /*portIndex*/
                0, /*physicalSlotIndex*/
                0 /*logicalSlotIndex*/);
        slotMappingList.add(slotMapping3);
        slotMappingList.add(slotMapping4);
        try {
            mTelephonyManager.setSimSlotMapping(slotMappingList);
            fail("Expected IllegalArgumentException, Duplicate UiccSlotMapping data found");
        } catch (IllegalArgumentException e) {
            //expected
        }
        slotMappingList.clear();

        // Duplicate {portIndex+physicalSlotIndex} - Fail
        UiccSlotMapping slotMapping5 = new UiccSlotMapping(
                TelephonyManager.DEFAULT_PORT_INDEX, /*portIndex*/
                1, /*physicalSlotIndex*/
                0 /*logicalSlotIndex*/);
        UiccSlotMapping slotMapping6 = new UiccSlotMapping(
                TelephonyManager.DEFAULT_PORT_INDEX, /*portIndex*/
                1, /*physicalSlotIndex*/
                1 /*logicalSlotIndex*/);
        slotMappingList.add(slotMapping5);
        slotMappingList.add(slotMapping6);
        try {
            mTelephonyManager.setSimSlotMapping(slotMappingList);
            fail("Expected IllegalArgumentException, Duplicate UiccSlotMapping data found");
        } catch (IllegalArgumentException e) {
            //expected
        }
        slotMappingList.clear();

        // Duplicate {portIndex+physicalSlotIndex+logicalSlotIndex} - Fail
        UiccSlotMapping slotMapping7 = new UiccSlotMapping(
                TelephonyManager.DEFAULT_PORT_INDEX, /*portIndex*/
                1, /*physicalSlotIndex*/
                0 /*logicalSlotIndex*/);
        UiccSlotMapping slotMapping8 = new UiccSlotMapping(
                TelephonyManager.DEFAULT_PORT_INDEX, /*portIndex*/
                1, /*physicalSlotIndex*/
                0 /*logicalSlotIndex*/);
        slotMappingList.add(slotMapping7);
        slotMappingList.add(slotMapping8);
        try {
            mTelephonyManager.setSimSlotMapping(slotMappingList);
            fail("Expected IllegalArgumentException, Duplicate UiccSlotMapping data found");
        } catch (IllegalArgumentException e) {
            //expected
        }
        slotMappingList.clear();

        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();

    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#getUiccSlotsInfo"})
    public void getUiccSlotInfoTest() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
        UiccSlotInfo[] slotInfos = mTelephonyManager.getUiccSlotsInfo();

        if (slotInfos == null) {
            return;
        }

        // Call below methods to make sure it doesn't crash.
        for (UiccSlotInfo slotInfo : slotInfos) {
            slotInfo.getIsEuicc();
            slotInfo.getCardId();
            slotInfo.getCardStateInfo();
            slotInfo.getIsExtendedApduSupported();
            slotInfo.isRemovable();
            for (UiccPortInfo portInfo :slotInfo.getPorts()) {
                portInfo.isActive();
                portInfo.getIccId();
                portInfo.getLogicalSlotIndex();
                portInfo.getPortIndex();
            }
        }

        for (UiccSlotInfo slotInfo : slotInfos) {
            // Make sure portIndex value is less than the number of ports available.
            int count = slotInfo.getPorts().stream().filter(portInfo
                    -> portInfo.getPortIndex() >= slotInfo.getPorts().size()).toList().size();
            if (count > 0) {
                fail("port index should be less than the total number of ports available");
            }
            // Make sure both port indexes are unique.
            for (int index = 0; index < slotInfo.getPorts().size(); index++) {
                final int portIndex = index;
                assertEquals(
                        "Unexpected size",
                        1,
                        slotInfo.getPorts().stream()
                                .filter(portInfo -> portInfo.getPortIndex() == portIndex)
                                .toList()
                                .size());
            }
        }

        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .dropShellPermissionIdentity();
    }

    @Test
    public void testGetUiccSlotInfosFailsWithoutReadPhoneStatePrivilege() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        try {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
            mTelephonyManager.getUiccSlotsInfo();
            fail("TelephonyManager#getUiccSlotsInfo must be protected "
                    + "with READ_PRIVILEGED_PHONE_STATE");
        } catch (SecurityException e) {
            // expected
        }
    }

    @Test
    public void getSimSlotMappingTestReadPermission() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        try {
            Collection<UiccSlotMapping> simSlotMapping = mTelephonyManager.getSimSlotMapping();
            fail("Expected SecurityException, no READ_PRIVILEGED_PHONE_STATE permission");
        } catch (SecurityException e) {
            // expected
        }
    }

    @Test
    public void testSetAllowedNetworkTypesForReason_ignoreInvalidNetworkType() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        // NETWORK_TYPE_BITMASK_LTE_CA is invalid, should be converted into NETWORK_TYPE_BITMASK_LTE
        long invalidAllowedNetworkTypes = TelephonyManager.NETWORK_TYPE_BITMASK_LTE
                | TelephonyManager.NETWORK_TYPE_BITMASK_LTE_CA;
        long expectedAllowedNetworkTypes = TelephonyManager.NETWORK_TYPE_BITMASK_LTE;
        mIsAllowedNetworkTypeChanged = true;
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager,
                (tm) -> tm.setAllowedNetworkTypesForReason(
                        TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_POWER,
                        invalidAllowedNetworkTypes));

        long deviceAllowedNetworkTypes = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> {
                    return tm.getAllowedNetworkTypesForReason(
                            TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_POWER);
                }
        );
        assertEquals(
                "deviceAllowedNetworkTypes",
                expectedAllowedNetworkTypes,
                deviceAllowedNetworkTypes);
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#getSimSlotMapping"})
    public void getSimSlotMappingTest() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
        try {
            Collection<UiccSlotMapping> simSlotMapping = mTelephonyManager.getSimSlotMapping();
            assertTrue("simSlotMapping=" + simSlotMapping, isSlotMappingValid(simSlotMapping));
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }
    private static boolean isSlotMappingValid(@NonNull Collection<UiccSlotMapping> slotMapping) {
        // Grouping the collection by logicalSlotIndex, finding different entries mapping to the
        // same logical slot
        Map<Integer, List<UiccSlotMapping>> slotMappingInfo = slotMapping.stream().collect(
                Collectors.groupingBy(UiccSlotMapping::getLogicalSlotIndex));
        for (Map.Entry<Integer, List<UiccSlotMapping>> entry : slotMappingInfo.entrySet()) {
            List<UiccSlotMapping> logicalSlotMap = entry.getValue();
            if (logicalSlotMap.size() > 1) {
                // duplicate logicalSlotIndex found
                return false;
            }
        }
        return true;
    }

    public static class ServiceStateRadioStateListener extends TelephonyCallback
            implements TelephonyCallback.ServiceStateListener,
            TelephonyCallback.RadioPowerStateListener {
        private static final long TIMEOUT_TO_WAIT_FOR_DESIRED_STATE =
                TimeUnit.SECONDS.toMillis(20);
        private final Object mPowerStateLock = new Object();
        private final Object mServiceStateLock = new Object();
        ServiceState mServiceState;
        int mDesireServiceState;

        int mRadioPowerState;
        int mDesireRadioPowerState;

        public ServiceStateRadioStateListener(ServiceState serviceState, int radioPowerState) {
            mServiceState = serviceState;
            mRadioPowerState = radioPowerState;
            mDesireRadioPowerState = radioPowerState;
        }

        @Override
        public void onServiceStateChanged(ServiceState ss) {
            Log.d(TAG, "onServiceStateChanged to " + ss);
            synchronized (mServiceStateLock) {
                mServiceState = ss;
                if (ss.getState() == mDesireServiceState) {
                    mServiceStateLock.notify();
                }
            }
        }

        @Override
        public void onRadioPowerStateChanged(int radioState) {
            Log.d(TAG, "onRadioPowerStateChanged to " + radioState);
            synchronized (mPowerStateLock) {
                mRadioPowerState = radioState;
                if (radioState == mDesireRadioPowerState) {
                    mPowerStateLock.notify();
                }
            }
        }

        public void waitForRadioStateIntent(int desiredRadioState) {
            Log.d(TAG, "waitForRadioStateIntent: desiredRadioState=" + desiredRadioState);
            synchronized (mPowerStateLock) {
                mDesireRadioPowerState = desiredRadioState;
                /**
                 * Since SST sets waiting time up to 10 seconds for the power off radio, the
                 * RadioStateIntent timer extends the wait time up to 20 seconds here as well.
                 */
                waitForDesiredState(mPowerStateLock, desiredRadioState,
                        () -> mRadioPowerState, true);
            }
        }

        public void waitForServiceStateIntent(int desiredServiceState, boolean failOnTimeOut) {
            Log.d(TAG, "waitForServiceStateIntent: desiredServiceState=" + desiredServiceState);
            synchronized (mServiceStateLock) {
                mDesireServiceState = desiredServiceState;
                waitForDesiredState(mServiceStateLock, desiredServiceState,
                        () -> mServiceState.getState(), failOnTimeOut);
            }
        }

        private void waitForDesiredState(@NonNull Object lock, int desiredState,
                @NonNull IntSupplier currentStateSupplier, boolean failOnTimeOut) {
            synchronized (lock) {
                long now = SystemClock.elapsedRealtime();
                long deadline = now + TIMEOUT_TO_WAIT_FOR_DESIRED_STATE;
                while (currentStateSupplier.getAsInt() != desiredState && now < deadline) {
                    try {
                        lock.wait(TIMEOUT_TO_WAIT_FOR_DESIRED_STATE);
                    } catch (Exception e) {
                        if (failOnTimeOut) {
                            throw new AssertionError("failOnTimeOut", e);
                        } else {
                            Log.w(TAG, "waitForDesiredState", e);
                        }
                    }
                    now = SystemClock.elapsedRealtime();
                }
            }
        }
    }

    @Test
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#setVoiceServiceStateOverride"})
    @RequiresFlagsEnabled(
            com.android.server.telecom.flags.Flags.FLAG_TELECOM_RESOLVE_HIDDEN_DEPENDENCIES)
    public void testSetVoiceServiceStateOverride() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_CALLING));
        ServiceStateRadioStateListener callback = new ServiceStateRadioStateListener(
                mTelephonyManager.getServiceState(), mTelephonyManager.getRadioPowerState());
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.registerTelephonyCallback(Runnable::run, callback));

        boolean turnedRadioOff = false;
        boolean setServiceStateOverride = false;
        try {
            if (mTelephonyManager.getServiceState().getState() == ServiceState.STATE_IN_SERVICE) {
                Log.i(TAG, "testSetVoiceServiceStateOverride: turning radio off to force OOS");
                ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                        tm -> tm.setRadioPower(false), permission.MODIFY_PHONE_STATE);
                callback.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_OFF);
                callback.waitForServiceStateIntent(ServiceState.STATE_POWER_OFF, true);
                assertEquals(
                        "power state", TelephonyManager.RADIO_POWER_OFF, callback.mRadioPowerState);
                assertEquals(
                        "state", ServiceState.STATE_POWER_OFF, callback.mServiceState.getState());
                turnedRadioOff = true;
            }
            // This could be OUT_OF_SERVICE or POWER_OFF, it doesn't really matter for this test as
            // long as it's not IN_SERVICE
            ServiceState serviceState = mTelephonyManager.getServiceState();
            int retry = 0;
            while ((serviceState == null
                    || serviceState.getState() == ServiceState.STATE_IN_SERVICE) && retry < 3) {
                serviceState = mTelephonyManager.getServiceState();
                retry++;
                // wait up to 3s for radio power off/out of service
                waitForMs(1000);
            }
            int originalServiceState = serviceState != null ? serviceState.getState()
                    : callback.mServiceState.getState();
            Log.i(TAG, "testSetVoiceServiceStateOverride: originalSS = " + originalServiceState);
            assertNotEquals(ServiceState.STATE_IN_SERVICE, originalServiceState);

            // Telecom will sometimes remove the override after radio reboots.
            // Retry setting the override to prevent flaky test failures.
            int listenerState = callback.mServiceState.getState();
            int telephonyManagerState = originalServiceState;
            retry = 0;
            while ((listenerState != ServiceState.STATE_IN_SERVICE
                    || telephonyManagerState != ServiceState.STATE_IN_SERVICE) && retry < 3) {
                // We should see the override in both ServiceStateListener and getServiceState
                ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                        tm -> tm.setVoiceServiceStateOverride(true),
                        permission.BIND_TELECOM_CONNECTION_SERVICE);
                callback.waitForServiceStateIntent(ServiceState.STATE_IN_SERVICE, false);
                setServiceStateOverride = true;

                serviceState = mTelephonyManager.getServiceState();
                if (serviceState != null) {
                    telephonyManagerState = serviceState.getState();
                }
                listenerState = callback.mServiceState.getState();
                retry++;
            }
            assertEquals("listenerState", ServiceState.STATE_IN_SERVICE, listenerState);
            assertEquals(
                    "telephonyManagerState", ServiceState.STATE_IN_SERVICE, telephonyManagerState);

            // When we take away the override, things flip back to the original state since there
            // were no other material changes made to the device that would impact ServiceState
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    tm -> tm.setVoiceServiceStateOverride(false),
                    permission.BIND_TELECOM_CONNECTION_SERVICE);
            callback.waitForServiceStateIntent(originalServiceState, true);
            assertEquals(
                    "callback service state",
                    originalServiceState,
                    callback.mServiceState.getState());
            assertEquals(
                    "ser state",
                    originalServiceState,
                    mTelephonyManager.getServiceState().getState());
        } finally {
            if (setServiceStateOverride) {
                // No harm in calling this again if we already did, but call just in case we failed
                // an assertion related to setOverride(true)
                ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                        tm -> tm.setVoiceServiceStateOverride(false),
                        permission.BIND_TELECOM_CONNECTION_SERVICE);
            }
            if (turnedRadioOff) {
                // Turn the radio back on and wait for ServiceState to become stable again, so we
                // don't cause flakes in other tests
                Log.i(TAG, "testSetVoiceServiceStateOverride: turning radio back on");
                ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                        tm -> tm.setRadioPower(true), permission.MODIFY_PHONE_STATE);
                callback.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_ON);
                callback.waitForServiceStateIntent(ServiceState.STATE_IN_SERVICE, true);
                assertEquals(
                        "power state", TelephonyManager.RADIO_POWER_ON, callback.mRadioPowerState);
                assertEquals(
                        "get state",
                        ServiceState.STATE_IN_SERVICE,
                        callback.mServiceState.getState());
            }
        }
    }

    @Test
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#requestRadioPowerOffForReason",
            "android.telephony.TelephonyManager#clearRadioPowerOffForReason",
            "android.telephony.TelephonyManager#getRadioPowerOffReasons"})
    public void testSetRadioPowerForReasonNearbyDevice() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        ServiceStateRadioStateListener callback = new ServiceStateRadioStateListener(
                mTelephonyManager.getServiceState(), mTelephonyManager.getRadioPowerState());
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.registerTelephonyCallback(Runnable::run, callback));

        boolean radioOffUserOnExit = false;
        boolean radioOnNearbyDeviceOnExit = false;
        try {
            if (mTelephonyManager.getRadioPowerState() == TelephonyManager.RADIO_POWER_OFF) {
                Log.i(
                        TAG,
                        "testSetRadioPowerForReasonNearbyDevice:"
                                + "turning on radio since it is off");
                radioOffUserOnExit = true;
                turnRadioOn(callback, TelephonyManager.RADIO_POWER_REASON_USER);
                assertEquals(
                        "radio state", TelephonyManager.RADIO_POWER_ON, callback.mRadioPowerState);
            }

            Log.i(
                    TAG,
                    "testSetRadioPowerForReasonNearbyDevice:"
                            + "turning radio off due to nearby device ...");
            radioOnNearbyDeviceOnExit = true;
            turnRadioOff(callback, TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);
            assertRadioOffWithReason(callback, TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);

            Log.i(TAG, "testSetRadioPowerForReasonNearbyDevice: turning on airplane mode ...");
            turnRadioOff(callback, TelephonyManager.RADIO_POWER_REASON_USER);
            assertRadioOffWithReason(callback, TelephonyManager.RADIO_POWER_REASON_USER);

            Log.i(TAG, "testSetRadioPowerForReasonNearbyDevice: turning off airplane mode ...");
            turnRadioOn(callback, TelephonyManager.RADIO_POWER_REASON_USER);
            assertRadioOffWithReason(callback, TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);

            Log.i(
                    TAG,
                    "testSetRadioPowerForReasonNearbyDevice:"
                            + " turning on radio due to nearby device...");
            turnRadioOn(callback, TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);
            assertEquals(TelephonyManager.RADIO_POWER_ON, callback.mRadioPowerState);
            radioOnNearbyDeviceOnExit = false;

            if (radioOffUserOnExit) {
                Log.i(TAG, "testSetRadioPowerForReasonNearbyDevice: turning radio back off");
                turnRadioOff(callback, TelephonyManager.RADIO_POWER_REASON_USER);
                assertRadioOffWithReason(callback, TelephonyManager.RADIO_POWER_REASON_USER);
                radioOffUserOnExit = false;
            }
        } finally {
            try {
                if (radioOnNearbyDeviceOnExit) {
                    Log.i(
                            TAG,
                            "testSetRadioPowerForReasonNearbyDevice: ensure no nearby device"
                                    + " reason");
                    turnRadioOn(callback, TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);
                }
                if (radioOffUserOnExit) {
                    Log.i(TAG, "testSetRadioPowerForReasonNearbyDevice: turning radio back off");
                    turnRadioOff(callback, TelephonyManager.RADIO_POWER_REASON_USER);
                }
            } catch (Exception e) {
                Log.e(
                        TAG,
                        "testSetRadioPowerForReasonNearbyDevice: Failed to clean up radio state",
                        e);
            }
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager, tm -> tm.unregisterTelephonyCallback(callback));
        }
    }

    @Test
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#requestRadioPowerOffForReason",
            "android.telephony.TelephonyManager#clearRadioPowerOffForReason",
            "android.telephony.TelephonyManager#getRadioPowerOffReasons",
            "android.telephony.TelephonyManager#setRadioEnabled"})
    public void testSetRadioPowerForReasonCarrier() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        ServiceStateRadioStateListener callback = new ServiceStateRadioStateListener(
                mTelephonyManager.getServiceState(), mTelephonyManager.getRadioPowerState());
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.registerTelephonyCallback(Runnable::run, callback));

        boolean radioOffUserOnExit = false;
        boolean radioOnCarrierOnExit = false;
        try {
            if (mTelephonyManager.getRadioPowerState() == TelephonyManager.RADIO_POWER_OFF) {
                Log.i(TAG, "testSetRadioPowerForReasonCarrier: turning on radio since it is off");
                radioOffUserOnExit = true;
                turnRadioOn(callback, TelephonyManager.RADIO_POWER_REASON_USER);
                assertEquals(
                        "callback power state",
                        TelephonyManager.RADIO_POWER_ON,
                        callback.mRadioPowerState);
            }

            Log.i(TAG, "testSetRadioPowerForReasonCarrier: turning radio off due to carrier ...");
            radioOnCarrierOnExit = true;
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    tm -> tm.setRadioEnabled(false),
                    permission.MODIFY_PHONE_STATE);
            callback.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_OFF);
            assertRadioOffWithReason(callback, TelephonyManager.RADIO_POWER_REASON_CARRIER);

            Log.i(TAG, "testSetRadioPowerForReasonCarrier: turning on airplane mode ...");
            turnRadioOff(callback, TelephonyManager.RADIO_POWER_REASON_USER);
            assertRadioOffWithReason(callback, TelephonyManager.RADIO_POWER_REASON_CARRIER);

            Log.i(TAG, "testSetRadioPowerForReasonCarrier: turning off airplane mode ...");
            turnRadioOn(callback, TelephonyManager.RADIO_POWER_REASON_USER);
            assertRadioOffWithReason(callback, TelephonyManager.RADIO_POWER_REASON_CARRIER);

            Log.i(TAG, "testSetRadioPowerForReasonCarrier: turning on radio due to carrier...");
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    tm -> tm.setRadioEnabled(true),
                    permission.MODIFY_PHONE_STATE);
            callback.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_ON);
            assertEquals(
                    "radio power state",
                    TelephonyManager.RADIO_POWER_ON,
                    callback.mRadioPowerState);
            radioOnCarrierOnExit = false;

            if (radioOffUserOnExit) {
                Log.i(TAG, "testSetRadioPowerForReasonCarrier: turning radio back off");
                turnRadioOff(callback, TelephonyManager.RADIO_POWER_REASON_USER);
                assertRadioOffWithReason(callback, TelephonyManager.RADIO_POWER_REASON_USER);
                radioOffUserOnExit = false;
            }

        } finally {
            try {
                if (radioOnCarrierOnExit) {
                    Log.i(TAG, "testSetRadioPowerForReasonCarrier: ensure no carrier reason");
                    ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                            mTelephonyManager,
                            tm -> tm.setRadioEnabled(true),
                            permission.MODIFY_PHONE_STATE);
                    callback.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_ON);
                }
                if (radioOffUserOnExit) {
                    Log.i(TAG, "testSetRadioPowerForReasonCarrier: turning radio back off");
                    turnRadioOff(callback, TelephonyManager.RADIO_POWER_REASON_USER);
                }
            } catch (Exception e) {
                Log.e(TAG, "testSetRadioPowerForReasonCarrier: Failed to clean up radio state", e);
            }
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager, tm -> tm.unregisterTelephonyCallback(callback));
        }
    }

    @Test
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#getCellBroadcastIdRanges",
            "android.telephony.TelephonyManager#setCellBroadcastIdRanges"})
    public void testSetCellBroadcastIdRanges() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_MESSAGING",
                hasFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING));

        final List<CellBroadcastIdRange> ranges = new ArrayList<>();
        ranges.add(new CellBroadcastIdRange(0, 999, SmsCbMessage.MESSAGE_FORMAT_3GPP, true));

        // Permission check
        assertThrows(
                "getCellBroadcastIdRanges",
                SecurityException.class,
                () -> mTelephonyManager.getCellBroadcastIdRanges());

        assertThrows(
                "setCellBroadcastIdRanges",
                SecurityException.class,
                () ->
                        mTelephonyManager.setCellBroadcastIdRanges(
                                ranges, AsyncTask.SERIAL_EXECUTOR, (result) -> {}));

        final List<Integer> resultsExpected = new ArrayList<>();
        resultsExpected.add(TelephonyManager.CELL_BROADCAST_RESULT_UNKNOWN);
        resultsExpected.add(TelephonyManager.CELL_BROADCAST_RESULT_SUCCESS);
        resultsExpected.add(TelephonyManager.CELL_BROADCAST_RESULT_UNSUPPORTED);
        resultsExpected.add(TelephonyManager.CELL_BROADCAST_RESULT_FAIL_CONFIG);
        resultsExpected.add(TelephonyManager.CELL_BROADCAST_RESULT_FAIL_ACTIVATION);

        final List<CellBroadcastIdRange> rangesExpected = ShellIdentityUtils
                .invokeMethodWithShellPermissions(
                        mTelephonyManager, (tm) -> tm.getCellBroadcastIdRanges());
        CountDownLatch latch = new CountDownLatch(1);

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.setCellBroadcastIdRanges(ranges, AsyncTask.SERIAL_EXECUTOR,
                        (result) -> {
                            latch.countDown();
                            // The result must be a valid value
                            assertTrue("Got " + result + " not in expected set",
                                    resultsExpected.contains(result));
                            // The range will be updated when result is success
                            if (result == TelephonyManager.CELL_BROADCAST_RESULT_SUCCESS) {
                                rangesExpected.clear();
                                rangesExpected.addAll(ranges);
                            }
                        }));
        assertTrue("setCellBroadcastIdRanges", latch.await(500, TimeUnit.MILLISECONDS));
        List<CellBroadcastIdRange> ranges2 = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager, (tm) -> tm.getCellBroadcastIdRanges());

        assertEquals("ranges2", rangesExpected, ranges2);

        ranges.add(new CellBroadcastIdRange(999, 999, SmsCbMessage.MESSAGE_FORMAT_3GPP, false));
        assertThrows(
                "setCellBroadcastIdRanges",
                IllegalArgumentException.class,
                () ->
                        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                                mTelephonyManager,
                                (tm) -> tm.setCellBroadcastIdRanges(ranges, null, null)));
    }

    private void turnRadioOn(ServiceStateRadioStateListener callback, int reason) {
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.clearRadioPowerOffForReason(reason), permission.MODIFY_PHONE_STATE);
        callback.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_ON);
    }

    private void turnRadioOff(ServiceStateRadioStateListener callback, int reason) {
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.requestRadioPowerOffForReason(reason), permission.MODIFY_PHONE_STATE);
        callback.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_OFF);
    }

    private void assertRadioOffWithReason(ServiceStateRadioStateListener callback, int reason) {
        assertEquals(
                "mRadioPowerState", TelephonyManager.RADIO_POWER_OFF, callback.mRadioPowerState);

        Set<Integer> radioPowerOffReasons = ShellIdentityUtils.invokeMethodWithShellPermissions(
                mTelephonyManager,
                tm -> tm.getRadioPowerOffReasons(), permission.READ_PRIVILEGED_PHONE_STATE);
        assertTrue(
                "radioPowerOffReasons " + radioPowerOffReasons + " not contained " + reason,
                radioPowerOffReasons.contains(reason));
    }

    private void assertRadioOffWithReason(TelephonyManager telephonyManager,
            ServiceStateRadioStateListener callback, int reason) {
        assertEquals(
                "radio power state", TelephonyManager.RADIO_POWER_OFF, callback.mRadioPowerState);

        Set<Integer> radioPowerOffReasons = ShellIdentityUtils.invokeMethodWithShellPermissions(
                telephonyManager,
                tm -> tm.getRadioPowerOffReasons(), permission.READ_PRIVILEGED_PHONE_STATE);
        assertTrue(
                "radioPowerOffReasons " + radioPowerOffReasons + " not contain " + reason,
                radioPowerOffReasons.contains(reason));
    }

    /**
     * Verifies that {@link TelephonyManager#getImsPrivateUserIdentity()} does not throw any
     * exception when called and has the correct permissions.
     */
    @Test
    public void getImsPrivateUserIdentity() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        // make sure not to face any permission problem while calling the API
        try {
            setAppOpsPermissionAllowed(true, OPSTR_USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER);
            mTelephonyManager.getImsPrivateUserIdentity();
        } catch (IllegalStateException e) {
            // expected in case SIM do not support ISIM
        } finally {
            setAppOpsPermissionAllowed(false, OPSTR_USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER);
        }
    }

    /**
     * Verifies that {@link TelephonyManager#getImsPrivateUserIdentity()} does throw
     * SecurityException when required permissions are not granted.
     */
    @Test
    public void getImsPrivateUserIdentity_NoPermissionGranted() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        try {
            mTelephonyManager.getImsPrivateUserIdentity();
            fail(); // if no SecurityException then it fails()
        } catch (IllegalStateException e) {
            // expected in case SIM do not support ISIM
        } catch (SecurityException secExp) {
            // expected as API has no permission to fetch ISIM
        }
    }

    /**
     * Verifies that {@link TelephonyManager#getImsPublicUserIdentities()} does not throw any
     * exception when granted with READ_PRIVILEGED_PHONE_STATE permission.
     */
    @Test
    public void getImsPublicUserIdentities_ReadPrivilegedPermission() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        // make sure not to face any permission problem while calling the API
        try {
            List<Uri> impuList = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, tm -> tm.getImsPublicUserIdentities(),
                    Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            Log.i(TAG, "getImsPublicUserIdentities_ReadPrivilegedPermission: impuList " + impuList);
            assertNotNull("impuList", impuList);
            for (Uri impu : impuList) {
                Log.i(TAG, "getImsPublicUserIdentities_ReadPrivilegedPermission: impu " + impu);
                assertTrue(
                        "Invalid impu " + impu,
                        impu.getScheme().equalsIgnoreCase("sip")
                                || impu.getScheme().equalsIgnoreCase("tel"));
            }
        } catch (IllegalStateException e) {
            assumeNoException("Skipping test in case SIM do not support ISIM", e);
        }
    }

    /**
     * Verifies that {@link TelephonyManager#getImsPublicUserIdentities()} does throw
     * SecurityException when called with out any permissions granted.
     */
    @Test
    public void getImsPublicUserIdentities_NoPermissionGranted() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        try {
            mTelephonyManager.getImsPublicUserIdentities();
            fail(); // if no SecurityException then it fails()
        } catch (IllegalStateException e) {
            // expected in case SIM do not support ISIM
        } catch (SecurityException secExp) {
            // expected as caller is not granted with required permissions
        }
    }

    /**
     * Verifies that {@link TelephonyManager#getImsPcscfAddresses()} does not cause
     * SecurityException when granted with READ_PRIVILEGED_PHONE_STATE permission.
     */
    @Test
    public void getImsPcscfAddresses_WithReadPrivilegedPermission() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        // make sure not to face any permission problem while calling the API
        try {
            List<String> pcscfList = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, tm -> tm.getImsPcscfAddresses(),
                    Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            assertNotNull("pcscfList", pcscfList);
        } catch (IllegalStateException e) {
            assumeNoException("Skipping test in case SIM do not support ISIM", e);
        }
    }

    /**
     * Verifies that {@link TelephonyManager#getImsPcscfAddresses()} cause SecurityException
     * when called without any permissions granted.
     */
    @Test
    public void getImsPcscfAddresses_NoPermissionGranted() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        try {
            mTelephonyManager.getImsPcscfAddresses();
            fail(); // if no SecurityException then it fails()
        } catch (IllegalStateException e) {
            assumeNoException("Skipping test in case SIM do not support ISIM", e);
        } catch (SecurityException secExp) {
            // expected as caller is not granted with required permissions
        }
    }

    /**
     * Verifies that {@link TelephonyManager#getSimServiceTable()} does not cause
     * SecurityException when granted with READ_PRIVILEGED_PHONE_STATE permission.
     */
    @Test
    public void getSimServiceTable_WithReadPrivilegedPermission() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        // make sure not to face any permission problem while calling the API
        OutcomeReceiver<byte[], Exception> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(byte[] serviceTable) { }

                    @Override
                    public void onError(Exception ex) {
                        if (ex instanceof SecurityException) {
                            fail();
                        } else if (ex instanceof IllegalStateException) {
                            assumeNoException("Skipping test in case SIM do not support ISIM", ex);
                        } else {
                            Log.i(TAG, "Skipping test", ex);
                        }
                    }
                };
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                mTelephonyManager, tm -> tm.getSimServiceTable(
                        TelephonyManager.APPTYPE_ISIM, getContext().getMainExecutor(), callback),
                Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
    }

    /**
     * Verifies that {@link TelephonyManager#getSimServiceTable()} cause SecurityException
     * when called without any permissions granted.
     */
    @Test
    public void getSimServiceTable_NoPermissionGranted() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        OutcomeReceiver<byte[], Exception> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(byte[] serviceTable) {
                        fail(); // if no SecurityException then it fails()
                    }
                    @Override
                    public void onError(Exception ex) {
                        if (ex instanceof SecurityException) {
                            // SecurityException is expected
                        } else if (ex instanceof IllegalStateException) {
                            assumeNoException("Skipping test in case SIM do not support ISIM", ex);
                        } else {
                            Log.i(TAG, "Skipping test", ex);
                        }
                    }
                };
        mTelephonyManager.getSimServiceTable(
                TelephonyManager.APPTYPE_ISIM, getContext().getMainExecutor(), callback);
    }

    /**
     * Verifies that {@link TelephonyManager#requestUiccIari} does not cause SecurityException when
     * granted with READ_PRIVILEGED_PHONE_STATE permission.
     */
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SUPPORT_IMS_REGISTRATION_EVENT_DOWNLOAD)
    public void requestIari_WithReadPrivilegedPermission() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        // make sure not to face any permission problem while calling the API
        CompletableFuture<Pair<Set<String>, Exception>> pendingResult = new CompletableFuture<>();
        OutcomeReceiver<Set<String>, Exception> callback = createOutcomeReceiver(pendingResult);
        Pair<Set<String>, Exception> result;
        try (PermissionContext p =
                TestApis.permissions()
                        .withPermission(Manifest.permission.READ_PRIVILEGED_PHONE_STATE)) {
            mTelephonyManager.requestUiccIari(getContext().getMainExecutor(), callback);
            result = getResultOrFail("requestUiccIari", pendingResult);
        }

        Set<String> iari = result.first;
        Exception ex = result.second;

        if (ex != null) {
            if (ex instanceof SecurityException) {
                fail("requestUiccIari should not throw SecurityException with permission");
            } else if (ex instanceof IllegalStateException) {
                assumeNoException("Skipping test because ISIM is not supported", ex);
            } else {
                // Other exceptions might be valid device states, so we log and pass.
                Log.i(TAG, "requestUiccIari returned exception, passing without verification", ex);
            }
            return;
        }

        assertNotNull("On success, the IARI set should not be null", iari);
    }

    /**
     * Verifies that {@link TelephonyManager#requestUiccIari} cause SecurityException when called
     * without any permissions granted.
     */
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SUPPORT_IMS_REGISTRATION_EVENT_DOWNLOAD)
    public void requestIari_NoPermissionGranted() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        CompletableFuture<Pair<Set<String>, Exception>> pendingResult = new CompletableFuture<>();
        OutcomeReceiver<Set<String>, Exception> callback = createOutcomeReceiver(pendingResult);

        mTelephonyManager.requestUiccIari(getContext().getMainExecutor(), callback);
        Pair<Set<String>, Exception> result = getResultOrFail("requestUiccIari", pendingResult);

        Exception ex = result.second;

        if (ex instanceof SecurityException) {
            // This is the expected outcome.
            return;
        }

        if (ex instanceof IllegalStateException) {
            assumeNoException("Skipping test because ISIM is not supported", ex);
        }

        // If we get here, we either received a success response (ex == null)
        // or an unexpected exception. Both are test failures.
        fail("Expected SecurityException, but got " + (ex != null ? ex : "a success response"));
    }

    /**
     * Creates an OutcomeReceiver that completes a CompletableFuture.
     *
     * @param pendingResult The CompletableFuture to complete.
     * @return A pair where the left hand side is non-null if there was a successful result or the
     *     right hand side is non-null if there was a RuntimeException thrown.
     * @param <U> The successful result type
     * @param <V> The RuntimeException thrown when there was a failure.
     */
    private <U, V extends Exception> OutcomeReceiver<U, V> createOutcomeReceiver(
            CompletableFuture<Pair<U, V>> pendingResult) {
        return new OutcomeReceiver<>() {
            @Override
            public void onResult(U result) {
                pendingResult.complete(Pair.create(result, null));
            }

            @Override
            public void onError(@NonNull V ex) {
                pendingResult.complete(Pair.create(null, ex));
            }
        };
    }

    /**
     * Waits {@link #TIMEOUT} time for a result from the given CompletableFuture and calls fail() if
     * the timeout is hit.
     *
     * @param apiName API name used in the failure message if the timeout or error is hit.
     * @param pendingResult Pending CompletableFuture.
     * @return The successful result of the pending operation.
     * @param <T> The Type of the result
     */
    private <T> T getResultOrFail(String apiName, CompletableFuture<T> pendingResult) {
        try {
            return pendingResult.get(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            fail("Failed getting result of " + apiName + ", ex=" + e);
        }
        // We should never hit this part, but java wants a return statement, so throwing an IAE.
        throw new IllegalStateException("getResultOrFail: unexpected path hit");
    }

    @Test
    public void testLastKnownCountryIso() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        CountryChangedReceiver countryChangedReceiver = new CountryChangedReceiver();

        getContext().registerReceiver(countryChangedReceiver,
                new IntentFilter(TelephonyManager.ACTION_NETWORK_COUNTRY_CHANGED),
                Context.RECEIVER_EXPORTED);

        ServiceStateRadioStateListener callback = new ServiceStateRadioStateListener(
                mTelephonyManager.getServiceState(), mTelephonyManager.getRadioPowerState());
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.registerTelephonyCallback(Runnable::run, callback));

        int initialRadioState = mTelephonyManager.getRadioPowerState();
        try {
            if (initialRadioState == TelephonyManager.RADIO_POWER_OFF) {
                Log.i(TAG, "testLastKnownCountryIso:"
                        + "turning on radio since it is off");
                turnRadioOn(callback, TelephonyManager.RADIO_POWER_REASON_USER);
                assertEquals(
                        "mRadioPowerState",
                        TelephonyManager.RADIO_POWER_ON,
                        callback.mRadioPowerState);
            }

            String countryCode = mTelephonyManager.getNetworkCountryIso();
            if (TextUtils.isEmpty(countryCode)) {
                Log.i(TAG, "testLastKnownCountryIso: country iso is already known. Not testable.");
                // Not testable.
                return;
            }

            Log.i(TAG, "testLastKnownCountryIso:"
                    + "turning radio off due to testing last known country ...");
            turnRadioOff(callback, TelephonyManager.RADIO_POWER_REASON_USER);
            countryChangedReceiver.waitForIntent();
            assertWithMessage("country extra " + countryChangedReceiver.getExtras())
                    .that(
                            countryChangedReceiver
                                    .getExtras()
                                    .getString(TelephonyManager.EXTRA_NETWORK_COUNTRY))
                    .isEmpty();
            assertWithMessage("last known country extras " + countryChangedReceiver.getExtras())
                    .that(
                            countryChangedReceiver
                                    .getExtras()
                                    .getString(TelephonyManager.EXTRA_LAST_KNOWN_NETWORK_COUNTRY))
                    .isEqualTo(countryCode);
            Log.i(TAG, "testLastKnownCountryIso: country code \"" + countryCode
                    + "\" matched.");
        } finally {
            if (initialRadioState == TelephonyManager.RADIO_POWER_OFF
                    && mTelephonyManager.getRadioPowerState() != TelephonyManager.RADIO_POWER_OFF) {
                Log.i(TAG, "testLastKnownCountryIso: turning radio back off");
                turnRadioOff(callback, TelephonyManager.RADIO_POWER_REASON_USER);
            } else if (initialRadioState == TelephonyManager.RADIO_POWER_ON
                    && mTelephonyManager.getRadioPowerState() != TelephonyManager.RADIO_POWER_ON) {
                Log.i(TAG, "testLastKnownCountryIso: turning radio back on");
                turnRadioOn(callback, TelephonyManager.RADIO_POWER_REASON_USER);
            }
            getContext().unregisterReceiver(countryChangedReceiver);
        }
    }

    private static class CarrierInfo {
        final private Set<Integer> mCallerCarrierIdList;
        final private List<String> mSHAIdList;

        public CarrierInfo(Set<Integer> carrierIds, List<String> SHAIds) {
            mCallerCarrierIdList = carrierIds;
            mSHAIdList = SHAIds;
        }

        public Set<Integer> getCallerCarrierIds() {
            return mCallerCarrierIdList;
        }

        public List<String> getSHAIdList() {
            return mSHAIdList;
        }
    }

    private static final String CALLER_SHA256_ID = "callerSHA256Ids";
    private static final String CALLER_CARRIER_ID = "carrierIds";
    private CarrierInfo parseJsonForCallerInfo(String callerPackage, JSONObject dataJson) {
        try {
            if (dataJson != null && callerPackage != null) {
                JSONObject callerJSON = dataJson.getJSONObject(callerPackage.trim());
                JSONArray callerJSONArray = callerJSON.getJSONArray(CALLER_SHA256_ID);
                JSONArray carrierIdArray = callerJSON.getJSONArray(CALLER_CARRIER_ID);

                Set<Integer> carrierIds = new HashSet<>();
                for (int index = 0; index < carrierIdArray.length(); index++) {
                    carrierIds.add(carrierIdArray.getInt(index));
                }

                List<String> appSignatures = new ArrayList<>();
                for (int index = 0; index < callerJSONArray.length(); index++) {
                    appSignatures.add((String) callerJSONArray.get(index));
                }
                return new CarrierInfo(carrierIds, appSignatures);
            }
        } catch (JSONException ex) {
            Log.e(TAG, "getCallerSignatureInfo error", ex);
        }
        return null;
    }

    @Test
    public void testCarrierRestrictionStatusAllowList() throws JSONException {
        JSONObject testJson = new JSONObject(CARRIER_RESTRICTION_OPERATOR_DETAILS);
        Set<String> testPkgSet = testJson.keySet();
        testPkgSet.remove("_comment");
        for (String srcPkg : testPkgSet) {
            final CarrierInfo testCarrierInfo = parseJsonForCallerInfo(srcPkg, testJson);
            for (int cid : testCarrierInfo.getCallerCarrierIds()) {
                List<String> shaIdList = ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager, (tm) -> tm.getShaIdFromAllowList(srcPkg, cid));

                if (shaIdList == null || shaIdList.isEmpty()) {
                    fail("shaIdList is empty");
                }
                List<String> expectedList =
                        testCarrierInfo.getSHAIdList().stream()
                                .map(String::toUpperCase)
                                .collect(Collectors.toList());
                List<String> actualList =
                        shaIdList.stream().map(String::toUpperCase).collect(Collectors.toList());
                assertEquals("getSHAIdList cid=" + cid, expectedList, actualList);
            }
        }
    }

    @Test
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#requestRadioPowerOffForReason",
            "android.telephony.TelephonyManager#clearRadioPowerOffForReason",
            "android.telephony.TelephonyManager#getRadioPowerOffReasons"})
    public void testSetRadioPowerForMultiSimDevice() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        if (mTelephonyManager.isMultiSimSupported() != TelephonyManager.MULTISIM_ALLOWED) {
            Log.d(TAG, "testSetRadioPowerForMultiSimDevice: Multi SIM is not supported");
            return;
        }
        Integer secondTestSubId = getSecondTestSubId();
        if (secondTestSubId == null) {
            Log.d(TAG, "Need at least 2 active subscriptions to run this test");
            return;
        }
        Log.d(TAG, "testSetRadioPowerForMultiSimDevice: secondTestSubId=" + secondTestSubId);

        TelephonyManager secondTelephonyManager = getContext().getSystemService(
                TelephonyManager.class).createForSubscriptionId(secondTestSubId);
        ServiceStateRadioStateListener callbackForFirstSub = new ServiceStateRadioStateListener(
                mTelephonyManager.getServiceState(), mTelephonyManager.getRadioPowerState());
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                tm -> tm.registerTelephonyCallback(Runnable::run, callbackForFirstSub));
        ServiceStateRadioStateListener callbackForSecondSub =
                new ServiceStateRadioStateListener(secondTelephonyManager.getServiceState(),
                        secondTelephonyManager.getRadioPowerState());
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(secondTelephonyManager,
                tm -> tm.registerTelephonyCallback(Runnable::run, callbackForSecondSub));

        boolean radioOffUserOnExit = false;
        boolean radioOnNearbyDeviceOnExit = false;
        try {
            if (mTelephonyManager.getRadioPowerState() == TelephonyManager.RADIO_POWER_OFF) {
                Log.i(
                        TAG,
                        "testSetRadioPowerForMultiSimDevice:" + "turning on radio since it is off");
                radioOffUserOnExit = true;
                turnRadioOn(callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_USER);
                assertEquals(
                        "radio power state",
                        TelephonyManager.RADIO_POWER_ON,
                        callbackForFirstSub.mRadioPowerState);
                callbackForSecondSub.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_ON);
                assertEquals(
                        "callback power state",
                        TelephonyManager.RADIO_POWER_ON,
                        callbackForSecondSub.mRadioPowerState);
            }

            Log.i(
                    TAG,
                    "testSetRadioPowerForMultiSimDevice:"
                            + "turning radio off due to nearby device ...");
            radioOnNearbyDeviceOnExit = true;
            turnRadioOff(callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);
            assertRadioOffWithReason(
                    callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);
            callbackForSecondSub.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_OFF);
            assertRadioOffWithReason(
                    secondTelephonyManager,
                    callbackForSecondSub,
                    TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);

            Log.i(TAG, "testSetRadioPowerForMultiSimDevice: turning on airplane mode ...");
            turnRadioOff(callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_USER);
            assertRadioOffWithReason(callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_USER);
            callbackForSecondSub.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_OFF);
            assertRadioOffWithReason(
                    secondTelephonyManager,
                    callbackForSecondSub,
                    TelephonyManager.RADIO_POWER_REASON_USER);

            Log.i(TAG, "testSetRadioPowerForMultiSimDevice: turning off airplane mode ...");
            turnRadioOn(callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_USER);
            assertRadioOffWithReason(
                    callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);
            assertRadioOffWithReason(
                    secondTelephonyManager,
                    callbackForSecondSub,
                    TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);

            Log.i(
                    TAG,
                    "testSetRadioPowerForMultiSimDevice:"
                            + " turning on radio due to nearby device...");
            turnRadioOn(callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);
            assertEquals(
                    "callback first power state",
                    TelephonyManager.RADIO_POWER_ON,
                    callbackForFirstSub.mRadioPowerState);
            callbackForSecondSub.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_ON);
            assertEquals(
                    "callback second power state",
                    TelephonyManager.RADIO_POWER_ON,
                    callbackForSecondSub.mRadioPowerState);
            radioOnNearbyDeviceOnExit = false;

            if (radioOffUserOnExit) {
                Log.i(TAG, "testSetRadioPowerForMultiSimDevice: turning radio back off");
                turnRadioOff(callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_USER);
                callbackForSecondSub.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_OFF);
                radioOffUserOnExit = false;
            }
        } finally {
            try {
                if (radioOnNearbyDeviceOnExit) {
                    Log.i(
                            TAG,
                            "testSetRadioPowerForMultiSimDevice: ensure no nearby device reason");
                    turnRadioOn(
                            callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_NEARBY_DEVICE);
                }
                if (radioOffUserOnExit) {
                    Log.i(TAG, "testSetRadioPowerForMultiSimDevice: turning radio back off");
                    turnRadioOff(callbackForFirstSub, TelephonyManager.RADIO_POWER_REASON_USER);
                }
            } catch (Exception e) {
                Log.e(TAG, "testSetRadioPowerForMultiSimDevice: Failed to clean up radio state", e);
            }
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager, tm -> tm.unregisterTelephonyCallback(callbackForFirstSub));
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    secondTelephonyManager,
                    tm -> tm.unregisterTelephonyCallback(callbackForSecondSub));
        }
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager"
                        + "#isCellularIdentifierDisclosureNotificationsEnabled",
                "android.telephony.TelephonyManager"
                        + "#setEnableCellularIdentifierDisclosureNotifications"
            })
    public void testSetEnableCellularIdentifierDisclosureNotifications() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        if (mNetworkHalVersion < RADIO_HAL_VERSION_2_2) {
            Log.d(TAG,
                    "Skipping test since modem does not support IRadioNetwork HAL v2.2");
            return;
        }

        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setEnableCellularIdentifierDisclosureNotifications(true));
            boolean enabled = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.isCellularIdentifierDisclosureNotificationsEnabled());
            assertTrue("enabled", enabled);

            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) -> tm.setEnableCellularIdentifierDisclosureNotifications(false));
            enabled =
                    ShellIdentityUtils.invokeMethodWithShellPermissions(
                            mTelephonyManager,
                            (tm) -> tm.isCellularIdentifierDisclosureNotificationsEnabled());
            assertFalse("2nd enabled", enabled);
        } catch (UnsupportedOperationException e) {
            Log.d(TAG,
                    "Skipping test since modem does not support optional IRadioNetwork APIs");
            return;
        }
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager"
                        + "#isCellularIdentifierDisclosureNotificationsEnabled",
                "android.telephony.TelephonyManager"
                        + "#setEnableCellularIdentifierDisclosureNotifications"
            })
    public void testCellularIdentifierDisclosureNotificationsPermissions() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        if (mNetworkHalVersion < RADIO_HAL_VERSION_2_2) {
            Log.d(TAG, "Skipping test since modem does not support IRadioNetwork HAL v2.2");
            return;
        }

        try {
            assertThrows(
                    "setEnableCellularIdentifierDisclosureNotifications",
                    SecurityException.class,
                    () ->
                            mTelephonyManager.setEnableCellularIdentifierDisclosureNotifications(
                                    true));

            assertThrows(
                    "isCellularIdentifierDisclosureNotificationsEnabled",
                    SecurityException.class,
                    () -> mTelephonyManager.isCellularIdentifierDisclosureNotificationsEnabled());
        } catch (UnsupportedOperationException e) {
            Log.d(TAG, "Skipping test since modem does not support optional IRadioNetwork APIs");
        }
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager"
                        + "#getSupportedNetworkAlertCategories",
            })
    @RequiresFlagsEnabled(Flags.FLAG_NETWORK_SECURITY_EVENT_INDICATIONS)
    public void testGetSupportedNetworkAlertCategoriesPermissions() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        if (mNetworkHalVersion < RADIO_HAL_VERSION_2_4) {
            Log.d(TAG,
                    "Skipping test since modem does not support IRadioNetwork HAL v2.4");
            return;
        }

        assertThrows(
                "getSupportedNetworkAlertCategories",
                SecurityException.class,
                () -> mTelephonyManager.getSupportedNetworkAlertCategories());
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager"
                        + "#getSupportedNetworkAlertCategories",
            })
    @RequiresFlagsEnabled(Flags.FLAG_NETWORK_SECURITY_EVENT_INDICATIONS)
    public void testGetSupportedNetworkAlertCategories() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        if (mNetworkHalVersion < RADIO_HAL_VERSION_2_4) {
            Log.d(TAG,
                    "Skipping test since modem does not support IRadioNetwork HAL v2.4");
            return;
        }

        int[] supportedCategories =
        ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getSupportedNetworkAlertCategories());
        assertNotNull("Supported categories is null", supportedCategories);
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#getLastKnownCellIdentity"})
    @RequiresFlagsEnabled(android.telecom.flags.Flags.FLAG_GET_LAST_KNOWN_CELL_IDENTITY)
    public void testGetLastKnownCellIdentity() {
        mLocationHelper.enable();

        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        // Revoking ACCESS_FINE_LOCATION will cause test to crash. Verify that security exception
        // is still thrown if com.android.phone.permission.ACCESS_LAST_KNOWN_CELL_ID is
        // not granted.
        try {
            mTelephonyManager.getLastKnownCellIdentity();
            fail(
                    "TelephonyManager#getLastKnownCellIdentity requires the"
                            + " permission.ACCESS_LAST_KNOWN_CELL_ID.");
        } catch (SecurityException e) {
            //expected
        }

        // Obtain the primary cell identity from the NetworkRegistration info list.
        ServiceState ss = mTelephonyManager.getServiceState();
        assertNotNull("ServiceState is null", ss);

        boolean isInService =
                ss.getNetworkRegistrationInfoList().stream()
                        .anyMatch(
                                nri ->
                                        nri.getTransportType()
                                                        == AccessNetworkConstants
                                                                .TRANSPORT_TYPE_WWAN
                                                && nri.isNetworkRegistered());
        assertTrue("Device must be In-Service (WWAN) to run this test.", isInService);

        List<NetworkRegistrationInfo> regInfos = ss.getNetworkRegistrationInfoList();

        Optional<CellIdentity> primaryCellIdentity =
                regInfos.stream()
                        .filter(nri -> nri.getCellIdentity() != null)
                        .filter(NetworkRegistrationInfo::isNetworkRegistered)
                        .filter(
                                nri ->
                                        nri.getTransportType()
                                                == AccessNetworkConstants.TRANSPORT_TYPE_WWAN)
                        .sorted(
                                Comparator.comparing(
                                                (NetworkRegistrationInfo nri) ->
                                                        nri.getDomain()
                                                                & NetworkRegistrationInfo.DOMAIN_CS)
                                        .reversed())
                        .map(nri -> nri.getCellIdentity())
                        .distinct()
                        .findFirst();
        assumeTrue("Primary cell identity is not present", primaryCellIdentity.isPresent());

        CellIdentity cellIdentity =
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager,
                        (tm) -> tm.getLastKnownCellIdentity(),
                        permission.ACCESS_LAST_KNOWN_CELL_ID,
                        permission.ACCESS_FINE_LOCATION);
        assertEquals("primaryCellIdentity", cellIdentity, primaryCellIdentity.get());
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#isNullCipherNotificationsEnabled",
                "android.telephony.TelephonyManager#setNullCipherNotificationsEnabled"
            })
    public void testsetNullCipherNotificationsEnabled() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        if (mNetworkHalVersion < RADIO_HAL_VERSION_2_2) {
            Log.d(TAG, "Skipping test since modem does not support IRadioNetwork HAL v2.2");
            return;
        }
        try {
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                    (tm) -> tm.setNullCipherNotificationsEnabled(true));
            boolean enabled = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                    (tm) -> tm.isNullCipherNotificationsEnabled());
            assertTrue("enabled", enabled);

            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager, (tm) -> tm.setNullCipherNotificationsEnabled(false));
            enabled =
                    ShellIdentityUtils.invokeMethodWithShellPermissions(
                            mTelephonyManager, (tm) -> tm.isNullCipherNotificationsEnabled());
            assertFalse("2nd enabled", enabled);
        } catch (UnsupportedOperationException e) {
            Log.d(TAG, "Skipping test since modem does not support optional IRadioNetwork APIs");
            return;
        }
    }

    @Test
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#isNullCipherNotificationsEnabled",
            "android.telephony.TelephonyManager#setNullCipherNotificationsEnabled"})
    public void testNullCipherNotificationsPermissions() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        if (mNetworkHalVersion < RADIO_HAL_VERSION_2_2) {
            Log.d(TAG, "Skipping test since modem does not support IRadioNetwork HAL v2.2");
            return;
        }

        try {
            assertThrows(
                    "setNullCipherNotificationsEnabled",
                    SecurityException.class,
                    () -> mTelephonyManager.setNullCipherNotificationsEnabled(true));
            assertThrows(
                    "isNullCipherNotificationsEnabled",
                    SecurityException.class,
                    () -> mTelephonyManager.isNullCipherNotificationsEnabled());
        } catch (UnsupportedOperationException e) {
            Log.d(TAG,
                    "Skipping test since modem does not support optional IRadioNetwork APIs");
        }
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#EmergencyCallDiagnosticData"})
    @RequiresFlagsEnabled(
            com.android.server.telecom.flags.Flags.FLAG_TELECOM_RESOLVE_HIDDEN_DEPENDENCIES)
    public void testEmergencyCallDiagnosticData() {
        long startTime = SystemClock.elapsedRealtime();
        TelephonyManager.EmergencyCallDiagnosticData.Builder callDiagnosticBuilder =
                new TelephonyManager.EmergencyCallDiagnosticData.Builder();
        TelephonyManager.EmergencyCallDiagnosticData data =
                callDiagnosticBuilder
                        .setTelecomDumpsysCollectionEnabled(true)
                        .setTelephonyDumpsysCollectionEnabled(true)
                        .setLogcatCollectionStartTimeMillis(startTime)
                        .build();
        assertTrue("isTelecomDumpsysCollectionEnabled", data.isTelecomDumpsysCollectionEnabled());
        assertTrue(
                "isTelephonyDumpsysCollectionEnabled", data.isTelephonyDumpsysCollectionEnabled());
        assertTrue("isLogcatCollectionEnabled", data.isLogcatCollectionEnabled());
        assertEquals(
                "getLogcatCollectionStartTimeMillis",
                startTime,
                data.getLogcatCollectionStartTimeMillis());

        data = callDiagnosticBuilder
                .setTelecomDumpsysCollectionEnabled(false)
                .setTelephonyDumpsysCollectionEnabled(false)
                .setLogcatCollectionStartTimeMillis(-1L)
                .build();
        assertFalse("isTelecomDumpsysCollectionEnabled", data.isTelecomDumpsysCollectionEnabled());
        assertFalse(
                "isTelephonyDumpsysCollectionEnabled", data.isTelephonyDumpsysCollectionEnabled());
        assertFalse("isLogcatCollectionEnabled", data.isLogcatCollectionEnabled());
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#persistEmergencyCallDiagnosticData"})
    @RequiresFlagsEnabled(
            com.android.server.telecom.flags.Flags.FLAG_TELECOM_RESOLVE_HIDDEN_DEPENDENCIES)
    public void testPersistEmergencyCallDiagnosticData() throws Exception {
        getContext()
                .registerReceiver(
                        new BroadcastReceiver() {
                            @Override
                            public void onReceive(Context context, Intent intent) {
                                String tag = intent.getStringExtra(DropBoxManager.EXTRA_TAG);
                                if (tag.equals(DROPBOX_TAG)) {
                                    Log.d(TAG, "entry added to dropbox");
                                    mDropBoxEntryTime =
                                            intent.getLongExtra(DropBoxManager.EXTRA_TIME, 0L);
                                    mLatchForDropBox.countDown();
                                }
                            }
                        },
                        mDropBoxIntentFilter);

        TelephonyManager.EmergencyCallDiagnosticData.Builder callDiagnosticBuilder =
                new TelephonyManager.EmergencyCallDiagnosticData.Builder();
        persistCallDiagnostics(callDiagnosticBuilder, true /* setTelecomDump */,
                false /* setTelephonyDump */, false /* setLogcatDump */);
        long nextEntryTime =
                verifyEmergencyDropBoxEntriesCreatedAndDumped(mDropBoxEntryTime - 1, false);

        persistCallDiagnostics(callDiagnosticBuilder, false /* setTelecomDump */,
                true /* setTelephonyDump */, false /* setLogcatDump */);
        nextEntryTime = verifyEmergencyDropBoxEntriesCreatedAndDumped(
                nextEntryTime, false);

        persistCallDiagnostics(callDiagnosticBuilder, false /* setTelecomDump */,
                false /* setTelephonyDump */, true /* setLogcatDump */);
        verifyEmergencyDropBoxEntriesCreatedAndDumped(nextEntryTime, true);
    }

    private void persistCallDiagnostics(
            TelephonyManager.EmergencyCallDiagnosticData.Builder callDiagnosticBuilder,
            boolean setTelecomDump, boolean setTelephonyDump, boolean setLogcatDump)
            throws InterruptedException {
        TelephonyManager.EmergencyCallDiagnosticData data = callDiagnosticBuilder
                .setTelecomDumpsysCollectionEnabled(setTelecomDump)
                .setTelephonyDumpsysCollectionEnabled(setTelephonyDump)
                .setLogcatCollectionStartTimeMillis(
                        setLogcatDump ? SystemClock.elapsedRealtime() : -1L)
                .build();

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.persistEmergencyCallDiagnosticData(DROPBOX_TAG, data),
                permission.DUMP);
        assertTrue(
                "mLatchForDropBox",
                mLatchForDropBox.await(DROP_BOX_LATCH_TIMEOUT, TimeUnit.MILLISECONDS));
        mLatchForDropBox = new CountDownLatch(1);
    }

    private long verifyEmergencyDropBoxEntriesCreatedAndDumped(
            long entriesAfterTime, boolean allowSkipDumpsysVerification
    ) {
        DropBoxManager dm = getContext().getSystemService(DropBoxManager.class);
        DropBoxManager.Entry entry;

        entry = dm.getNextEntry(DROPBOX_TAG, entriesAfterTime);
        if (allowSkipDumpsysVerification && entry == null) {
            return -1L;
        }

        assertNotNull("No emergency diagnostic dropbox entries found", entry);
        long entryTime = entry.getTimeMillis();
        String [] content = entry.getText(MAX_READ_BYTES_PER_DROP_BOX_ENTRY).split(
                System.lineSeparator());
        assertNotNull("Dropbox entry content is null", content);
        entry.close();
        return entryTime;
    }

    @Test
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#isDeviceSmsCapable",
            "android.telephony.TelephonyManager#isSmsCapable"})
    public void testIsDeviceSmsCapable_isIdenticalToIsSmsCapable() {
        assertEquals(
                "sms capable",
                mTelephonyManager.isDeviceSmsCapable(),
                mTelephonyManager.isSmsCapable());
    }

    @Test
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#ACTION_RESET_MOBILE_NETWORK_SETTINGS"})
    public void testActionResetMobileNetworkSettings_shouldBeSupported() {
        // Exclude products from Auto/TV/Wearable which don't support the feature yet
        final PackageManager packageManager = getContext().getPackageManager();
        assumeFalse(packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)); // Auto
        assumeFalse(packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)); // TVs
        assumeFalse(packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)); // Wearable

        Intent intent = new Intent(TelephonyManager.ACTION_RESET_MOBILE_NETWORK_SETTINGS);

        List<ResolveInfo> resolvedActivities = packageManager.queryIntentActivities(intent,
                PackageManager.MATCH_DEFAULT_ONLY);
        final String errorMessage =
                "TelephonyManager.ACTION_RESET_MOBILE_NETWORK_SETTINGS should be supported to "
                        + "launch setting to reset mobile networks!";
        assertFalse(errorMessage, resolvedActivities.isEmpty());
    }

    @Test
    @ApiTest(apis = {
            "android.telephony.TelephonyManager#ACTION_RESET_MOBILE_NETWORK_SETTINGS"})
    public void testActionResetMobileNetworkSettings_requiresNoPermission() {
        // Exclude products from Auto/TV/Wearable which don't support the feature yet
        final PackageManager packageManager = getContext().getPackageManager();
        assumeFalse(packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)); // Auto
        assumeFalse(packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)); // TVs
        assumeFalse(packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)); // Wearable

        // Try to startActivity with the action and make sure no exceptions are thrown.
        // Exceptions may include:
        // 1. SecurityException if additional permission are required for the action
        // 2. ActivityNotFoundException if the action is not supported
        Intent intent = new Intent(TelephonyManager.ACTION_RESET_MOBILE_NETWORK_SETTINGS);
        intent.addCategory(Intent.CATEGORY_DEFAULT);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);
    }

    @Test
    @RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_GET_EMERGENCY_ROLE_HOLDER_API_ENABLED)
    @ApiTest(apis = {"android.telephony.TelephonyManager#getEmergencyAssistancePackageName"})
    public void testGetEmergencyAssistancePackageName() {
        List<String> emergencyRoleHolders = ShellIdentityUtils.invokeMethodWithShellPermissions(
                getContext().getSystemService(RoleManager.class),
                (rm) -> rm.getRoleHolders(RoleManager.ROLE_EMERGENCY));
        if (mTelephonyManager.isVoiceCapable()
            && ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.isEmergencyAssistanceEnabled())) {
            String emergencyAssistancePackageName =
                    ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                            (tm) -> tm.getEmergencyAssistancePackageName());
            if (emergencyRoleHolders.isEmpty()) {
                assertNull("emergencyAssistancePackageName", emergencyAssistancePackageName);
            } else {
                assertEquals(
                        "emergencyAssistancePackageName",
                        emergencyRoleHolders.get(0),
                        emergencyAssistancePackageName);
            }
        } else {
            assertThrows(
                    "getEmergencyAssistancePackageName",
                    IllegalStateException.class,
                    () ->
                            ShellIdentityUtils.invokeMethodWithShellPermissions(
                                    mTelephonyManager,
                                    TelephonyManager::getEmergencyAssistancePackageName));
        }
    }

    @Test
    public void testGetServiceStateForSlot() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                hasFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
        try {
            for (int i = 0; i < mTelephonyManager.getActiveModemCount(); i++) {
                ServiceState serviceState = mTelephonyManager.getServiceStateForSlot(i);
                assertNotNull("serviceState", serviceState);
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    private Integer getSecondTestSubId() {
        try {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .adoptShellPermissionIdentity(
                            android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            for (int subId : mSubscriptionManager.getActiveSubscriptionIdList()) {
                if (subId != mTestSub) {
                    return subId;
                }
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
        return null;
    }

    /**
     * Tests that getCarrierIdFromCarrierIdentifier methods don't crash.
     */
    @Test
    public void testGetCarrierIdFromCarrierIdentifier() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        CarrierIdentifier carrier =
                new CarrierIdentifier("", "", null, null, null, null);

        // The API requires READ_PRIVILEGED_PHONE_STATE privilege
        try {
            mTelephonyManager.getCarrierIdFromCarrierIdentifier(carrier);
            fail("Telephony#getCarrierIdFromCarrierIdentifie should throw SecurityException without"
                    + " READ_PRIVILEGED_PHONE_STATE");
        } catch (SecurityException expected) {
        }

        // With READ_PRIVILEGED_PHONE_STATE, it should work
        int carrierId =
                ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                        (tm) -> tm.getCarrierIdFromCarrierIdentifier(carrier));
        assertEquals("carrierId", TelephonyManager.UNKNOWN_CARRIER_ID, carrierId);
    }

    @Test
    public void testUserAgentWithReplacePattern() throws Exception {
        if (!mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING)) {
            Log.d(TAG, "skipping test on device without FEATURE_TELEPHONY_MESSAGING present");
            return;
        }
        final String userAgentWithReplacePattern = "Brand%s";
        final String userAgentReplaced = "Brand" + Build.MODEL;

        PersistableBundle carrierConfig = new PersistableBundle();
        carrierConfig.putString(
                CarrierConfigManager.KEY_MMS_USER_AGENT_STRING, userAgentWithReplacePattern);
        overrideCarrierConfig(carrierConfig);
        PollingCheck.waitFor(
                10000,
                () -> mTelephonyManager.getMmsUserAgent().equals(userAgentReplaced),
                "Timeout when waiting for MmsUserAgent config override");
        assertEquals("getMmsUserAgent", userAgentReplaced, mTelephonyManager.getMmsUserAgent());
        overrideCarrierConfig(null);
    }

    @Test
    public void testUserAgentWithoutReplacePattern() throws Exception {
        if (!mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING)) {
            Log.d(TAG, "skipping test on device without FEATURE_TELEPHONY_MESSAGING present");
            return;
        }
        final String userAgentWithoutReplacePattern = new String("Brand");

        PersistableBundle carrierConfig = new PersistableBundle();
        carrierConfig.putString(
                CarrierConfigManager.KEY_MMS_USER_AGENT_STRING, userAgentWithoutReplacePattern);
        overrideCarrierConfigWaitChangedEvent(carrierConfig);
        assertEquals(
                "getMmsUserAgent",
                userAgentWithoutReplacePattern,
                mTelephonyManager.getMmsUserAgent());
        overrideCarrierConfig(null);
    }

    @Test
    public void testMmsUAProfUrlWithReplacePattern() throws Exception {
        if (!mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING)) {
            Log.d(TAG, "skipping test on device without FEATURE_TELEPHONY_MESSAGING present");
            return;
        }
        final String uaprofWithReplacePattern = "http://uaprof.oemmobile.com/%sV1.xml";
        final String uaprofReplaced = "http://uaprof.oemmobile.com/" + Build.MODEL + "V1.xml";

        PersistableBundle carrierConfig = new PersistableBundle();
        carrierConfig.putString(
                CarrierConfigManager.KEY_MMS_UA_PROF_URL_STRING, uaprofWithReplacePattern);
        overrideCarrierConfig(carrierConfig);
        PollingCheck.waitFor(
                10000,
                () -> mTelephonyManager.getMmsUAProfUrl().equals(uaprofReplaced),
                "Timeout when waiting for MmsUAProfUrl config override");
        assertEquals("getMmsUAProfUrl", uaprofReplaced, mTelephonyManager.getMmsUAProfUrl());
        overrideCarrierConfig(null);
    }

    @Test
    public void testMmsUAProfUrlWithoutReplacePattern() throws Exception {
        if (!mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING)) {
            Log.d(TAG, "skipping test on device without FEATURE_TELEPHONY_MESSAGING present");
            return;
        }
        final String uaprofWithoutReplacePattern = "http://uaprof.oemmobile.com/V1.xml";

        PersistableBundle carrierConfig = new PersistableBundle();
        carrierConfig.putString(
                CarrierConfigManager.KEY_MMS_UA_PROF_URL_STRING, uaprofWithoutReplacePattern);
        overrideCarrierConfigWaitChangedEvent(carrierConfig);
        assertEquals(
                "getMmsUAProfUrl",
                uaprofWithoutReplacePattern,
                mTelephonyManager.getMmsUAProfUrl());
        overrideCarrierConfig(null);
    }

    /**
     * Tests that getGroupIdLevel2 methods return null or hexadecimal
     */
    @Test
    public void testGetGroupIdLevel2() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        // The API requires READ_PRIVILEGED_PHONE_STATE privilege
        try {
            mTelephonyManager.getGroupIdLevel2();
            fail("Telephony#getGroupIdLevel2 should throw SecurityException without"
                    + " READ_PRIVILEGED_PHONE_STATE");
        } catch (SecurityException expected) {
        }

        // With READ_PRIVILEGED_PHONE_STATE, it should work
        String groupIdLevel2 =
                ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                        (tm) -> tm.getGroupIdLevel2());
        assertTrue(
                "groupIdLevel2=" + groupIdLevel2,
                (groupIdLevel2 == null || isHexadecimal(groupIdLevel2)));
    }

    private boolean isHexadecimal(String input) {
        if (input == null) {
            return false;
        }
        final Matcher matcher = HEXADECIMAL_PATTERN.matcher(input);
        return matcher.matches();
    }

    @Test
    public void testSimTypeInfo() {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                hasFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        if (mConfigHalVersion < RADIO_HAL_VERSION_2_3) {
            Log.d(TAG, "Skipping test since SimTypeInfo is not supported until IRadioConfig 2.3.");
            return;
        }
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
        UiccSlotInfo[] slotInfos = mTelephonyManager.getUiccSlotsInfo();
        // Validate supported sim types and active sim type
        for (UiccSlotInfo slotInfo : slotInfos) {
            // Active sim type should be present in the supported sim types.
            int[] supportedSimTypes = slotInfo.getSupportedSimTypes();
            assertTrue(
                    Arrays.stream(supportedSimTypes)
                            .anyMatch(type -> type == slotInfo.getSimType()));
        }

        Collection<UiccSlotMapping> simSlotMapping = mTelephonyManager.getSimSlotMapping();
        // Validate sim type, should be same between TelephonyManager#getSimSlotMapping
        // and TelephonyManager#getUiccSlotsInfo
        for (UiccSlotMapping slotMapping : simSlotMapping) {
            assertTrue(slotMapping.getPhysicalSlotIndex() < slotInfos.length);
            assertEquals(
                    slotMapping.getSimType(),
                    slotInfos[slotMapping.getPhysicalSlotIndex()].getSimType());
        }

        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(android.Manifest.permission.MODIFY_PHONE_STATE);
        try {
            mTelephonyManager.setSimSlotMapping(simSlotMapping);
        } catch (IllegalArgumentException | IllegalStateException e) {
            fail("Exception is not expected");
        }

        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();
    }

    @Test
    public void testGetSimAutoPinManagementEnrollmentStatus() {
        TelephonyManager tm = mTelephonyManager.createForSubscriptionId(mTestSub);
        assertEquals(
                TelephonyManager.SIM_PIN_ENROLLMENT_STATUS_MANUALLY_MANAGED,
                tm.getSimAutoPinManagementEnrollmentStatus());
    }

    @Test
    public void testEnrollSimInAutoPinManagement_noPermission() {
        TelephonyManager tm = mTelephonyManager.createForSubscriptionId(mTestSub);

        OutcomeReceiver<String, TelephonyManager.SimAutoPinManagementException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(String result) {
                        fail("Should not get a positive result.");
                    }

                    @Override
                    public void onError(TelephonyManager.SimAutoPinManagementException error) {
                        fail("Should not get an error.");
                    }
                };

        assertThrows(
                SecurityException.class,
                () ->
                        tm.enrollSimInAutoPinManagement(
                                "0000", getContext().getMainExecutor(), callback));
    }

    @Test
    public void testUnenrollSimInAutoPinManagement_noPermission() {
        TelephonyManager tm = mTelephonyManager.createForSubscriptionId(mTestSub);

        OutcomeReceiver<Void, TelephonyManager.SimAutoPinManagementException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Void result) {
                        fail("Should not get a positive result.");
                    }

                    @Override
                    public void onError(TelephonyManager.SimAutoPinManagementException error) {
                        fail("Should not get an error.");
                    }
                };

        assertThrows(
                SecurityException.class,
                () ->
                        tm.unenrollSimFromAutoPinManagement(
                                getContext().getMainExecutor(), callback));
    }

    @Test
    @RequiresFlagsEnabled(android.security.Flags.FLAG_SIM_PIN_AUTO_MANAGEMENT_ADDITIONS)
    public void testUnenrollSimInAutoPinManagementWithNewPin_noPermission() {
        TelephonyManager tm = mTelephonyManager.createForSubscriptionId(mTestSub);

        OutcomeReceiver<Void, TelephonyManager.SimAutoPinManagementException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Void result) {
                        fail("Should not get a positive result.");
                    }

                    @Override
                    public void onError(TelephonyManager.SimAutoPinManagementException error) {
                        fail("Should not get an error.");
                    }
                };

        assertThrows(
                SecurityException.class,
                () ->
                        tm.unenrollSimFromAutoPinManagement(
                                "1234", getContext().getMainExecutor(), callback));
    }

    @Test
    public void testGetAutoManagedPinForSim_noPermission() {
        TelephonyManager tm = mTelephonyManager.createForSubscriptionId(mTestSub);

        OutcomeReceiver<String, TelephonyManager.SimAutoPinManagementException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(String result) {
                        fail("Should not get a positive result.");
                    }

                    @Override
                    public void onError(TelephonyManager.SimAutoPinManagementException error) {
                        fail("Should not get an error.");
                    }
                };

        assertThrows(
                SecurityException.class,
                () -> tm.getAutoManagedPinForSim(getContext().getMainExecutor(), callback));
    }

    @Test
    public void testSimAutoPinManagementException() {
        TelephonyManager.SimAutoPinManagementException exception =
                new TelephonyManager.SimAutoPinManagementException(
                        TelephonyManager.SIM_PIN_ENROLLMENT_RESULT_FAILED_WRONG_PIN);
        assertEquals(TelephonyManager.SIM_PIN_ENROLLMENT_RESULT_FAILED_WRONG_PIN,
                exception.getErrorCode());
    }

    @Test
    @RequiresFlagsEnabled({
        android.security.Flags.FLAG_SIM_PIN_AUTO_MANAGEMENT_ADDITIONS
    })
    public void testSimAutoPinManagementException_defaultAttemptsRemaining() {
        TelephonyManager.SimAutoPinManagementException exception =
                new TelephonyManager.SimAutoPinManagementException(
                        TelephonyManager.SIM_PIN_ENROLLMENT_RESULT_FAILED_WRONG_PIN);

        assertEquals(
                TelephonyManager.SIM_PIN_ENROLLMENT_RESULT_FAILED_WRONG_PIN,
                exception.getErrorCode());
        assertEquals(
                TelephonyManager.SimAutoPinManagementException.NOT_APPLICABLE,
                exception.getAttemptsRemaining());
    }

    @Test
    @RequiresFlagsEnabled({
        android.security.Flags.FLAG_SIM_PIN_AUTO_MANAGEMENT_ADDITIONS
    })
    public void testSimAutoPinManagementException_withGivenAttemptsRemaining() {
        TelephonyManager.SimAutoPinManagementException exceptionWithAttempts =
                new TelephonyManager.SimAutoPinManagementException(
                        TelephonyManager.SIM_PIN_ENROLLMENT_RESULT_FAILED_WRONG_PIN, 3);

        assertEquals(
                TelephonyManager.SIM_PIN_ENROLLMENT_RESULT_FAILED_WRONG_PIN,
                exceptionWithAttempts.getErrorCode());
        assertEquals(3, exceptionWithAttempts.getAttemptsRemaining());
    }

    @Test
    public void testSetOperatorBrandOverride_withModifyPhoneStatePermission() {
        if (!mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return;
        }

        // 1. Ensure we have a valid subId (API likely requires a subscription)
        int subId = SubscriptionManager.getDefaultSubscriptionId();
        if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            // Need a SIM to test this API
            return;
        }

        try (PermissionContext p = TestApis.permissions().withPermission(
                android.Manifest.permission.MODIFY_PHONE_STATE)) {
            // 3. Call the API.
            boolean result = mTelephonyManager.setOperatorBrandOverride(null);

            // 4. Verify the result
            assertTrue("setOperatorBrandOverride should return true with permission", result);
        } catch (SecurityException e) {
            fail("Should not throw SecurityException when holding MODIFY_PHONE_STATE");
        }
    }

    @Test
    public void testSetOperatorBrandOverride_withoutPermission_throwsSecurityException() {
        if (!mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return;
        }

        try (PermissionContext p = TestApis.permissions().withoutPermission(
                android.Manifest.permission.MODIFY_PHONE_STATE)) {
            // Attempt to call the API
            mTelephonyManager.setOperatorBrandOverride(null);
            fail("SecurityException expected when caller lacks MODIFY_PHONE_STATE "
                    + "or Carrier Privileges");
        } catch (SecurityException expected) {
            // Expected behavior
        }
    }

    @Test
    public void testOverrideCarrierRoamingNtnEligibilityChanged_enforcesShell() {
        if (!mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return;
        }

        assertThrows(
                SecurityException.class,
                () -> {
                    try {
                        // Get ITelephony binder
                        Class<?> serviceManagerClass = Class.forName("android.os.ServiceManager");
                        Method getServiceMethod =
                                serviceManagerClass.getMethod("getService", String.class);
                        IBinder binder =
                                (IBinder) getServiceMethod.invoke(null, Context.TELEPHONY_SERVICE);

                        // Get ITelephony interface
                        Class<?> iTelephonyClass =
                                Class.forName("com.android.internal.telephony.ITelephony");
                        Class<?> iTelephonyStubClass =
                                Class.forName("com.android.internal.telephony.ITelephony$Stub");
                        Method asInterfaceMethod =
                                iTelephonyStubClass.getMethod("asInterface", IBinder.class);
                        Object iTelephony = asInterfaceMethod.invoke(null, binder);

                        // Get target method
                        Method overrideMethod =
                                iTelephonyClass.getMethod(
                                        "overrideCarrierRoamingNtnEligibilityChanged",
                                        boolean.class,
                                        boolean.class);

                        // Invoke method
                        overrideMethod.invoke(iTelephony, true, false);
                    } catch (InvocationTargetException e) {
                        throw e.getCause(); // Unwrap the exception thrown by the reflected method
                    } catch (Exception e) {
                        fail("Reflection failed: " + e);
                    }
                });
    }

    /**
     * Verify getCarrierRestrictionStatus throws SecurityException when called with a spoofed
     * package name (a package name not owned by the calling UID).
     */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void getCarrierRestrictionStatus_spoofedPackageName_throwsSecurityException()
            throws Exception {
        Context spoofedContext =
                new android.content.ContextWrapper(getContext()) {
                    @Override
                    public String getOpPackageName() {
                        return "com.google.android.apps.tycho"; // Spoofed carrier app
                    }

                    @Override
                    public String getPackageName() {
                        return "com.google.android.apps.tycho";
                    }
                };
        TelephonyManager spoofedTelephonyManager =
                spoofedContext.getSystemService(TelephonyManager.class);
        assertThrows(
                SecurityException.class,
                () -> {
                    spoofedTelephonyManager.getCarrierRestrictionStatus(
                            getContext().getMainExecutor(), Value -> {});
                });
    }

    private static final String CALL_FORWARDING_ACTIVATION_USSD = "*21*1234567890#";
    private static final String CALL_FORWARDING_INTERROGATION_USSD = "*#21#";

    private static class TestUssdCallback extends TelephonyManager.UssdResponseCallback {
        private final CompletableFuture<String> mResponseFuture = new CompletableFuture<>();
        private final CompletableFuture<Integer> mFailureCodeFuture = new CompletableFuture<>();

        @Override
        public void onReceiveUssdResponse(
                TelephonyManager tm, String request, CharSequence response) {
            mResponseFuture.complete(response != null ? response.toString() : "");
        }

        @Override
        public void onReceiveUssdResponseFailed(
                TelephonyManager tm, String request, int failureCode) {
            mFailureCodeFuture.complete(failureCode);
        }

        /**
         * Asserts that the USSD request was blocked by the platform security check with
         * {@link TelephonyManager#USSD_ERROR_NOT_ALLOWED}.
         *
         * <p>Using {@link CompletableFuture#anyOf} ensures that if a response is unexpectedly
         * received, the test fails immediately without waiting for a 5-second timeout.
         */
        void assertNotAllowed() throws Exception {
            CompletableFuture.anyOf(mResponseFuture, mFailureCodeFuture)
                    .get(TIMEOUT, TimeUnit.MILLISECONDS);
            assertTrue(
                    "Expected USSD request to be restricted, but received response: "
                            + mResponseFuture.getNow(null),
                    mFailureCodeFuture.isDone());
            assertEquals(TelephonyManager.USSD_ERROR_NOT_ALLOWED, (int) mFailureCodeFuture.get());
        }

        /**
         * Asserts that the USSD request bypassed the platform security check.
         *
         * <p>If the request were restricted by the framework, {@link #mFailureCodeFuture} would
         * complete almost immediately (< 100ms) with {@link TelephonyManager#USSD_ERROR_NOT_ALLOWED}.
         *
         * <p>When unrestricted, the request is passed down to the radio/modem layer. In test
         * environments (e.g. without a live carrier network, or where over-the-air supplementary
         * services take longer than {@link #TIMEOUT}), the callback may complete with a valid
         * response, fail downstream with a non-security failure like {@link
         * TelephonyManager#USSD_ERROR_SERVICE_UNAVAIL}, or time out. All of these non-restriction
         * outcomes represent a pass.
         */
        void assertNotRestricted() throws Exception {
            try {
                CompletableFuture.anyOf(mResponseFuture, mFailureCodeFuture)
                        .get(TIMEOUT, TimeUnit.MILLISECONDS);
                if (mFailureCodeFuture.isDone()) {
                    assertNotEquals(
                            "USSD request should bypass the restriction",
                            TelephonyManager.USSD_ERROR_NOT_ALLOWED,
                            (int) mFailureCodeFuture.get());
                }
            } catch (TimeoutException ignored) {
                // Request successfully bypassed framework restriction and was handed off to radio.
            }
        }
    }

    private TestUssdCallback sendUssdRequestAsync(String request) {
        TestUssdCallback callback = new TestUssdCallback();
        mTelephonyManager.sendUssdRequest(request, callback, new Handler(Looper.getMainLooper()));
        return callback;
    }

    @Test
    @AsbSecurityTest(cveBugId = 511197409L)
    @ApiTest(apis = "android.telephony.TelephonyManager#sendUssdRequest")
    @RequiresFlagsEnabled(Flags.FLAG_RESTRICT_SEND_USSD_REQUEST)
    public void sendUssdRequest_callForwarding_unprivileged_shouldBeRestricted() throws Exception {
        sendUssdRequestAsync(CALL_FORWARDING_ACTIVATION_USSD).assertNotAllowed();
    }

    @Test
    @AsbSecurityTest(cveBugId = 511197409L)
    @ApiTest(apis = "android.telephony.TelephonyManager#sendUssdRequest")
    @RequiresFlagsEnabled(Flags.FLAG_RESTRICT_SEND_USSD_REQUEST)
    public void sendUssdRequest_callForwarding_interrogation_unprivileged_shouldNotBeRestricted()
            throws Exception {
        sendUssdRequestAsync(CALL_FORWARDING_INTERROGATION_USSD).assertNotRestricted();
    }

    @Test
    @AsbSecurityTest(cveBugId = 511197409L)
    @ApiTest(apis = "android.telephony.TelephonyManager#sendUssdRequest")
    @RequiresFlagsEnabled(Flags.FLAG_RESTRICT_SEND_USSD_REQUEST)
    public void sendUssdRequest_callForwarding_withCarrierPrivileges_shouldNotBeRestricted()
            throws Exception {
        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                mTelephonyManager.getSubscriptionId(),
                () -> sendUssdRequestAsync(CALL_FORWARDING_ACTIVATION_USSD).assertNotRestricted());
    }

    private void setBypassingRoleQualification(boolean bypass) {
        RoleManager roleManager = getContext().getSystemService(RoleManager.class);
        runWithShellPermissionIdentity(
                () -> roleManager.setBypassingRoleQualification(bypass),
                Manifest.permission.BYPASS_ROLE_QUALIFICATION);
    }

    private void addRoleHolder(String roleName, String packageName) throws Exception {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        RoleManager roleManager = getContext().getSystemService(RoleManager.class);
        runWithShellPermissionIdentity(
                () -> roleManager.addRoleHolderAsUser(
                        roleName,
                        packageName,
                        RoleManager.MANAGE_HOLDERS_FLAG_DONT_KILL_APP,
                        Process.myUserHandle(),
                        getContext().getMainExecutor(),
                        future::complete),
                Manifest.permission.MANAGE_ROLE_HOLDERS);
        assertTrue("Failed to add role holder: " + roleName,
                future.get(TIMEOUT, TimeUnit.MILLISECONDS));
    }

    private void removeRoleHolder(String roleName, String packageName) throws Exception {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        RoleManager roleManager = getContext().getSystemService(RoleManager.class);
        runWithShellPermissionIdentity(
                () -> roleManager.removeRoleHolderAsUser(
                        roleName,
                        packageName,
                        RoleManager.MANAGE_HOLDERS_FLAG_DONT_KILL_APP,
                        Process.myUserHandle(),
                        getContext().getMainExecutor(),
                        future::complete),
                Manifest.permission.MANAGE_ROLE_HOLDERS);
        assertTrue("Failed to remove role holder: " + roleName,
                future.get(TIMEOUT, TimeUnit.MILLISECONDS));
    }

    @Test
    @AsbSecurityTest(cveBugId = 511197409L)
    @ApiTest(apis = "android.telephony.TelephonyManager#sendUssdRequest")
    @RequiresFlagsEnabled(Flags.FLAG_RESTRICT_SEND_USSD_REQUEST)
    public void sendUssdRequest_callForwarding_withCallScreeningRole_shouldNotBeRestricted()
            throws Exception {
        String packageName = getContext().getPackageName();
        try {
            addRoleHolder(RoleManager.ROLE_CALL_SCREENING, packageName);
            sendUssdRequestAsync(CALL_FORWARDING_ACTIVATION_USSD).assertNotRestricted();
        } finally {
            removeRoleHolder(RoleManager.ROLE_CALL_SCREENING, packageName);
        }
    }

    @Test
    @AsbSecurityTest(cveBugId = 511197409L)
    @ApiTest(apis = "android.telephony.TelephonyManager#sendUssdRequest")
    @RequiresFlagsEnabled(Flags.FLAG_RESTRICT_SEND_USSD_REQUEST)
    public void sendUssdRequest_callForwarding_withDevicePolicyManagementRole_shouldNotBeRestricted()
            throws Exception {
        String packageName = getContext().getPackageName();
        try {
            setBypassingRoleQualification(true);
            try {
                addRoleHolder(RoleManager.ROLE_DEVICE_POLICY_MANAGEMENT, packageName);
                sendUssdRequestAsync(CALL_FORWARDING_ACTIVATION_USSD).assertNotRestricted();
            } finally {
                removeRoleHolder(RoleManager.ROLE_DEVICE_POLICY_MANAGEMENT, packageName);
            }
        } finally {
            setBypassingRoleQualification(false);
        }
    }
}
