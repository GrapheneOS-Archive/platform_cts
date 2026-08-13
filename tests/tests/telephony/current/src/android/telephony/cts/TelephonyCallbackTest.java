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

import static android.Manifest.permission.MODIFY_PHONE_STATE;
import static android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE;

import static androidx.test.InstrumentationRegistry.getContext;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import android.annotation.NonNull;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.AccessNetworkConstants;
import android.telephony.Annotation.RadioPowerState;
import android.telephony.Annotation.SimActivationState;
import android.telephony.BarringInfo;
import android.telephony.CallState;
import android.telephony.CellIdentity;
import android.telephony.CellIdentityGsm;
import android.telephony.CellIdentityLte;
import android.telephony.CellIdentityNr;
import android.telephony.CellIdentityTdscdma;
import android.telephony.CellIdentityWcdma;
import android.telephony.CellInfo;
import android.telephony.CellLocation;
import android.telephony.LinkCapacityEstimate;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.PhysicalChannelConfig;
import android.telephony.PreciseCallState;
import android.telephony.PreciseDataConnectionState;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.SmsManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyDisplayInfo;
import android.telephony.TelephonyManager;
import android.telephony.TelephonyManager.DataEnabledReason;
import android.telephony.TelephonyManager.EmergencyCallbackModeStopReason;
import android.telephony.TelephonyManager.EmergencyCallbackModeType;
import android.telephony.cts.util.LocationHelper;
import android.telephony.cts.util.TelephonyUtils;
import android.telephony.emergency.EmergencyNumber;
import android.telephony.ims.ImsReasonInfo;
import android.telephony.satellite.NtnSignalStrength;
import android.telephony.satellite.SatelliteEntitlementStatus;
import android.util.ArraySet;
import android.util.Log;
import android.util.Pair;

import androidx.test.InstrumentationRegistry;

import com.android.compatibility.common.util.ShellIdentityUtils;
import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

public class TelephonyCallbackTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    public static final long WAIT_TIME = 5000;

    private static final String TEST_EMERGENCY_NUMBER = "998877665544332211";

    private boolean mOnActiveDataSubscriptionIdChanged;
    private boolean mOnCallForwardingIndicatorChangedCalled;
    private boolean mOnCallStateChangedCalled;
    private boolean mOnCellLocationChangedCalled;
    private boolean mOnUserMobileDataStateChanged;
    private boolean mOnDataActivityCalled;
    private boolean mOnDataConnectionStateChangedCalled;
    private boolean mOnDataConnectionStateChangedWithNetworkTypeCalled;
    private boolean mOnMessageWaitingIndicatorChangedCalled;
    private boolean mOnCellInfoChangedCalled;
    private boolean mOnServiceStateChangedCalled;
    private boolean mOnPreciseCallStateChangedCalled;
    private boolean mOnCallStatesChangedCalled;
    private boolean mOnCallDisconnectCauseChangedCalled;
    private boolean mOnImsCallDisconnectCauseChangedCalled;
    private ImsReasonInfo mImsReasonInfo;
    private EmergencyNumber mOnOutgoingSmsEmergencyNumberChanged;
    private boolean mOnPreciseDataConnectionStateChanged;
    private boolean mOnRadioPowerStateChangedCalled;
    private boolean mVoiceActivationStateChangedCalled;
    private boolean mSrvccStateChangedCalled;
    private boolean mOnBarringInfoChangedCalled;
    private boolean mOnRegistrationFailedCalled;
    private boolean mOnTelephonyDisplayInfoChanged;
    private boolean mOnPhysicalChannelConfigCalled;
    private boolean mOnDataEnabledChangedCalled;
    private boolean mOnLinkCapacityEstimateChangedCalled;
    private boolean mOnEmergencyCallbackModeChangedCalled;
    private boolean mOnCarrierRoamingNtnModeChangedCalled;
    private boolean mOnCarrierRoamingNtnEligibleCalled;
    private boolean mOnCarrierRoamingNtnAvailableServiceCalled;
    private boolean mOnCarrierRoamingNtnSignalStrengthCalled;
    private boolean mOnSecurityAlgorithmsChangedCalled;
    private boolean mOnCellularIdentifierDisclosedChangedCalled;
    private boolean mOnDomainSelectionEmergencyModeChangedCalled;
    private boolean mOnSatellitePurchaseModeChangedCalled;
    @RadioPowerState
    private int mRadioPowerState;
    @SimActivationState
    private int mVoiceActivationState;
    private ServiceState mServiceState;
    private boolean mOnAllowedNetworkTypesChangedCalled;
    private BarringInfo mBarringInfo;
    private PreciseDataConnectionState mPreciseDataConnectionState;
    private PreciseCallState mPreciseCallState;
    private List<CallState> mCallStateList;
    private SignalStrength mSignalStrength;
    private TelephonyManager mTelephonyManager;
    private LocationHelper mLocationHelper;
    private final Object mLock = new Object();
    private static final String TAG = "TelephonyCallbackTest";
    private static ConnectivityManager mCm;
    private PackageManager mPackageManager;
    private static final List<Integer> DATA_CONNECTION_STATE = Arrays.asList(
            TelephonyManager.DATA_CONNECTED,
            TelephonyManager.DATA_DISCONNECTED,
            TelephonyManager.DATA_CONNECTING,
            TelephonyManager.DATA_UNKNOWN,
            TelephonyManager.DATA_SUSPENDED
    );
    private static final List<Integer> PRECISE_CALL_STATE = Arrays.asList(
            PreciseCallState.PRECISE_CALL_STATE_ACTIVE,
            PreciseCallState.PRECISE_CALL_STATE_ALERTING,
            PreciseCallState.PRECISE_CALL_STATE_DIALING,
            PreciseCallState.PRECISE_CALL_STATE_DISCONNECTED,
            PreciseCallState.PRECISE_CALL_STATE_DISCONNECTING,
            PreciseCallState.PRECISE_CALL_STATE_HOLDING,
            PreciseCallState.PRECISE_CALL_STATE_IDLE,
            PreciseCallState.PRECISE_CALL_STATE_INCOMING,
            PreciseCallState.PRECISE_CALL_STATE_NOT_VALID,
            PreciseCallState.PRECISE_CALL_STATE_WAITING
    );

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
            TelephonyManager.NETWORK_TYPE_HSPAP,
            TelephonyManager.NETWORK_TYPE_LTE,
            TelephonyManager.NETWORK_TYPE_EHRPD,
            TelephonyManager.NETWORK_TYPE_GSM,
            TelephonyManager.NETWORK_TYPE_IWLAN,
            TelephonyManager.NETWORK_TYPE_NR
    );

    /* From 36.331:
     * uac-BarringFactor-r16 ENUMERATED {p00, p05, p10, p15, p20, q25, p30, p40,
     * p50, p60, p70, p75, p80, p85, p90, p95},
     * ...
     * ac-BarringFactor ENUMERATED {p00, p05, p10, p15, p20, q25, p30, p40,
     * p50, p60, p70, p75, p80, p85, p90, p95},
     */
    private static final Set<Integer> BARRING_PERCENTAGES =
            new ArraySet<Integer>(
                    Arrays.asList(0, 5, 10, 15, 20, 25, 30, 40, 50, 60, 70, 75, 80, 85, 90, 95));

    private final Executor mSimpleExecutor = Runnable::run;

    @Before
    public void setUp() throws Exception {
        mPackageManager = getContext().getPackageManager();
        assumeTrue("Skipping test that requires FEATURE_TELEPHONY",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY));

        mTelephonyManager = getContext().getSystemService(TelephonyManager.class);
        try {
            mTelephonyManager.getHalVersion(TelephonyManager.HAL_SERVICE_RADIO);
        } catch (IllegalStateException e) {
            assumeNoException("Skipping tests because Telephony service is null", e);
        }
        mCm = getContext().getSystemService(ConnectivityManager.class);
        mLocationHelper = new LocationHelper(getContext());
    }

    @After
    public void tearDown() throws Exception {
        if (mLocationHelper != null) {
            mLocationHelper.tearDown();
        }
    }

    @Test
    public void testRegisterTelephonyCallback() {
        new TelephonyCallback();

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        mTelephonyManager.registerTelephonyCallback(
                                mSimpleExecutor, new TelephonyCallback()));

        assertThrows(
                NullPointerException.class,
                () -> mTelephonyManager.registerTelephonyCallback(mSimpleExecutor, null));

        // Arbitrary valid listener
        final ServiceStateListener ssc = new ServiceStateListener();

        assertThrows(
                NullPointerException.class,
                () -> mTelephonyManager.registerTelephonyCallback(null, new TelephonyCallback()));

        // unregistering an unregistered callback is safe
        mTelephonyManager.unregisterTelephonyCallback(ssc);
        mTelephonyManager.registerTelephonyCallback(Runnable::run, ssc);
        mTelephonyManager.unregisterTelephonyCallback(ssc);
        // duplicate calls to unregister are idempotent
        mTelephonyManager.unregisterTelephonyCallback(ssc);

        mTelephonyManager.registerTelephonyCallback(mSimpleExecutor, ssc);
        // reregistering the same callback fails while it is registered
        assertThrows(
                IllegalStateException.class,
                () -> mTelephonyManager.registerTelephonyCallback(mSimpleExecutor, ssc));
        mTelephonyManager.unregisterTelephonyCallback(ssc);

        // Check that registrants don't leak binders
        for (int i = 0; i < 200; i++) {
            mTelephonyManager.registerTelephonyCallback(mSimpleExecutor, ssc);
            mTelephonyManager.unregisterTelephonyCallback(ssc);
        }
    }

    private void registerTelephonyCallbackWithPermission(@NonNull TelephonyCallback callback) {
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(mTelephonyManager,
                (tm) -> tm.registerTelephonyCallback(mSimpleExecutor, callback));
    }

    private void registerTelephonyCallback(@NonNull TelephonyCallback callback) {
        mTelephonyManager.registerTelephonyCallback(mSimpleExecutor, callback);
    }

    private void registerTelephonyCallback(@NonNull TelephonyCallback callback,
            boolean renounceFine, boolean renounceCoarse) {
        int includeLocationData = TelephonyManager.INCLUDE_LOCATION_DATA_FINE;
        if (renounceFine && renounceCoarse) {
            includeLocationData = TelephonyManager.INCLUDE_LOCATION_DATA_NONE;
        } else if (renounceFine) {
            includeLocationData = TelephonyManager.INCLUDE_LOCATION_DATA_COARSE;
        }
        mTelephonyManager.registerTelephonyCallback(includeLocationData, mSimpleExecutor,
                callback);
    }

    private void unRegisterTelephonyCallback(boolean condition,
                                             @NonNull TelephonyCallback callback) throws Exception {
        synchronized (mLock) {
            condition = false;
            mTelephonyManager.unregisterTelephonyCallback(callback);
            mLock.wait(WAIT_TIME);

            assertFalse(condition);
        }
    }

    private ServiceStateListener mServiceStateCallback;

    private class ServiceStateListener extends TelephonyCallback
            implements TelephonyCallback.ServiceStateListener {
        @Override
        public void onServiceStateChanged(ServiceState serviceState) {
            synchronized (mLock) {
                mOnServiceStateChangedCalled = true;
                mServiceState = serviceState;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnServiceStateChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertFalse(mOnServiceStateChangedCalled);

        mServiceStateCallback = new ServiceStateListener();
        registerTelephonyCallback(
                mServiceStateCallback, false /*fine renounce*/, false /*coarse renounce*/);

        try {
            synchronized (mLock) {
                if (!mOnServiceStateChangedCalled) {
                    mLock.wait(WAIT_TIME);
                }
            }

            assertTrue("mOnServiceStateChangedCalled was not called", mOnServiceStateChangedCalled);
        } finally {
            // Test unregister
            unRegisterTelephonyCallback(mOnServiceStateChangedCalled, mServiceStateCallback);
        }
    }

    @Test
    public void testOnServiceStateChangedByRegisterTelephonyCallbackWithLocationRenounce()
            throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertFalse(mOnServiceStateChangedCalled);

        mServiceStateCallback = new ServiceStateListener();
        registerTelephonyCallback(
                mServiceStateCallback, true /*fine renounce*/, true /*coarse renounce*/);
        try {
            synchronized (mLock) {
                if (!mOnServiceStateChangedCalled) {
                    mLock.wait(WAIT_TIME);
                }
            }

            assertTrue("mOnServiceStateChangedCalled was not called", mOnServiceStateChangedCalled);
            assertServiceStateLocationSanitization(mServiceState);
        } finally {
            // Test unregister
            unRegisterTelephonyCallback(mOnServiceStateChangedCalled, mServiceStateCallback);
        }
    }

    @Test
    public void testOnServiceStateChangedByRegisterTelephonyCallbackWithCoarseRenounce()
            throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertFalse(mOnServiceStateChangedCalled);

        mServiceStateCallback = new ServiceStateListener();
        registerTelephonyCallback(
                mServiceStateCallback, false /*fine renounce*/, true /*coarse renounce*/);

        try {
            synchronized (mLock) {
                if (!mOnServiceStateChangedCalled) {
                    mLock.wait(WAIT_TIME);
                }
            }

            assertTrue("mOnServiceStateChangedCalled was not called", mOnServiceStateChangedCalled);
        } finally {
            // Test unregister
            unRegisterTelephonyCallback(mOnServiceStateChangedCalled, mServiceStateCallback);
        }
    }

    @Test
    public void testOnServiceStateChangedByRegisterTelephonyCallbackWithFineOnlyRenounce()
            throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertFalse(mOnServiceStateChangedCalled);

        mServiceStateCallback = new ServiceStateListener();
        registerTelephonyCallback(
                mServiceStateCallback, true /*fine renounce*/, false /*coarse renounce*/);
        try {
            synchronized (mLock) {
                if (!mOnServiceStateChangedCalled) {
                    mLock.wait(WAIT_TIME);
                }
            }
            assertTrue("mOnServiceStateChangedCalled was not called", mOnServiceStateChangedCalled);
            assertServiceStateLocationSanitization(mServiceState);
        } finally {
            // Test unregister
            unRegisterTelephonyCallback(mOnServiceStateChangedCalled, mServiceStateCallback);
        }
    }

    private void assertServiceStateLocationSanitization(ServiceState state) {
        if (state == null || state.getNetworkRegistrationInfoList() == null) return;

        for (NetworkRegistrationInfo nri : state.getNetworkRegistrationInfoList()) {
            // Null is a valid value for some NRIs, but in order to verify that the implementation
            // follows the new behavior and doesn't return null CellIdentity's when it could
            // otherwise return a non-null CellIdentity with location information redacted, the
            // test needs to check whether there is a valid CellIdentity to be returned and if so
            // validate it. There is a valid CellIdentity for the cellular registration, so for
            // the cellular registration, we need to confirm that CellIdentity returned is not
            // null.
            switch (nri.getCellIdentity()) {
                case CellIdentity ci -> assertEquals(ci, ci.sanitizeLocationInfo());
                case null ->
                        assertFalse(
                                nri.isRegistered()
                                        && nri.getTransportType()
                                                == AccessNetworkConstants.TRANSPORT_TYPE_WWAN);
            }
        }
    }

    @Test
    public void testOnUnRegisterFollowedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertFalse(mOnServiceStateChangedCalled);

        mServiceStateCallback = new ServiceStateListener();
        registerTelephonyCallback(mServiceStateCallback);

        synchronized (mLock) {
            if (!mOnServiceStateChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue("mOnServiceStateChangedCalled was not called", mOnServiceStateChangedCalled);

        // un-register
        if (mServiceStateCallback != null) {
            // un-register the listener
            mTelephonyManager.unregisterTelephonyCallback(mServiceStateCallback);
        }
        // reset after un-register
        mOnServiceStateChangedCalled = false;
        synchronized (mLock) {
            if (!mOnServiceStateChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertFalse(mOnServiceStateChangedCalled);

        // re-register the listener
        registerTelephonyCallback(mServiceStateCallback);
        synchronized (mLock) {
            if (!mOnServiceStateChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue("mOnServiceStateChangedCalled was not called", mOnServiceStateChangedCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnServiceStateChangedCalled, mServiceStateCallback);
    }

    private SignalStrengthsListener mSignalStrengthsCallback;

    private class SignalStrengthsListener extends TelephonyCallback
            implements TelephonyCallback.SignalStrengthsListener {
        @Override
        public void onSignalStrengthsChanged(SignalStrength signalStrength) {
            synchronized (mLock) {
                mSignalStrength = signalStrength;
                mLock.notify();
            }
        }
    }

    private void getSignalStrength() {
        mSignalStrength.getGsmBitErrorRate();
        mSignalStrength.getGsmSignalStrength();
        mSignalStrength.isGsm();
        mSignalStrength.getLevel();
    }

    @Test
    public void testOnSignalStrengthsChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertNull("mSignalStrength should be null", mSignalStrength);

        mSignalStrengthsCallback = new SignalStrengthsListener();
        registerTelephonyCallback(mSignalStrengthsCallback);

        synchronized (mLock) {
            if (mSignalStrength == null) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertNotNull("mSignalStrength should not be null", mSignalStrength);
        // Call SignalStrength methods to make sure they do not throw any exceptions
        getSignalStrength();

        // Test unregister
        unRegisterTelephonyCallback(mSignalStrength == null, mSignalStrengthsCallback);
    }

    private MessageWaitingIndicatorListener mMessageWaitingIndicatorCallback;

    private class MessageWaitingIndicatorListener extends TelephonyCallback
            implements TelephonyCallback.MessageWaitingIndicatorListener {
        @Override
        public void onMessageWaitingIndicatorChanged(boolean mwi) {
            synchronized (mLock) {
                mOnMessageWaitingIndicatorChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnMessageWaitingIndicatorChangedByRegisterTelephonyCallback()
            throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_MESSAGING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING));
        assertFalse(mOnMessageWaitingIndicatorChangedCalled);

        mMessageWaitingIndicatorCallback = new MessageWaitingIndicatorListener();
        registerTelephonyCallback(mMessageWaitingIndicatorCallback);

        synchronized (mLock) {
            if (!mOnMessageWaitingIndicatorChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue(
                "mOnMessageWaitingIndicatorChangedCalled was not called",
                mOnMessageWaitingIndicatorChangedCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnMessageWaitingIndicatorChangedCalled,
                mMessageWaitingIndicatorCallback);
    }

    private PreciseCallStateListener mPreciseCallStateCallback;

    private class PreciseCallStateListener extends TelephonyCallback
            implements TelephonyCallback.PreciseCallStateListener {
        @Override
        public void onPreciseCallStateChanged(PreciseCallState preciseCallState) {
            synchronized (mLock) {
                mOnPreciseCallStateChangedCalled = true;
                mPreciseCallState = preciseCallState;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnPreciseCallStateChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING));
        assertThat(mOnPreciseCallStateChangedCalled).isFalse();

        mPreciseCallStateCallback = new PreciseCallStateListener();
        registerTelephonyCallbackWithPermission(mPreciseCallStateCallback);

        synchronized (mLock) {
            if (!mOnPreciseCallStateChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        Log.d(TAG, "testOnPreciseCallStateChangedByRegisterTelephonyCallback: "
                + mOnPreciseCallStateChangedCalled);

        assertThat(mOnPreciseCallStateChangedCalled).isTrue();
        assertThat(mPreciseCallState.getForegroundCallState()).isIn(PRECISE_CALL_STATE);
        assertThat(mPreciseCallState.getBackgroundCallState()).isIn(PRECISE_CALL_STATE);
        assertThat(mPreciseCallState.getRingingCallState()).isIn(PRECISE_CALL_STATE);

        // Test unregister
        unRegisterTelephonyCallback(mOnPreciseCallStateChangedCalled,
                mPreciseCallStateCallback);
    }

    private CallAttributesListener mCallAttributesListener;

    private class CallAttributesListener extends TelephonyCallback
            implements TelephonyCallback.CallAttributesListener {
        @Override
        public void onCallStatesChanged(List<CallState> callStateList) {
            synchronized (mLock) {
                mOnCallStatesChangedCalled = true;
                mCallStateList = callStateList;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnCallStatesChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING));
        assertThat(mOnCallStatesChangedCalled).isFalse();

        mCallAttributesListener = new CallAttributesListener();
        registerTelephonyCallbackWithPermission(mCallAttributesListener);

        synchronized (mLock) {
            if (!mOnCallStatesChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        Log.d(TAG, "testOnCallStatesChangedByRegisterTelephonyCallback: "
                + mOnCallStatesChangedCalled);

        assertThat(mOnCallStatesChangedCalled).isTrue();
        assertNotNull("mCallStateList returned null", mCallStateList);
        if (mCallStateList.size() > 0) {
            assertThat(mCallStateList.get(0).getCallState()).isIn(PRECISE_CALL_STATE);
            assertThat(mCallStateList.get(0).getNetworkType()).isIn(NETWORK_TYPES);
        }

        // Test unregister
        unRegisterTelephonyCallback(mOnCallStatesChangedCalled,
                mCallAttributesListener);
    }

    private CallDisconnectCauseListener mCallDisconnectCauseCallback;

    private class CallDisconnectCauseListener extends TelephonyCallback
            implements TelephonyCallback.CallDisconnectCauseListener {
        @Override
        public void onCallDisconnectCauseChanged(int disconnectCause,
                                                 int preciseDisconnectCause) {
            synchronized (mLock) {
                mOnCallDisconnectCauseChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnCallDisconnectCauseChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING));
        assertThat(mOnCallDisconnectCauseChangedCalled).isFalse();

        mCallDisconnectCauseCallback = new CallDisconnectCauseListener();
        registerTelephonyCallbackWithPermission(mCallDisconnectCauseCallback);

        synchronized (mLock) {
            if (!mOnCallDisconnectCauseChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertThat(mOnCallDisconnectCauseChangedCalled).isTrue();

        // Test unregister
        unRegisterTelephonyCallback(mOnCallDisconnectCauseChangedCalled,
                mCallDisconnectCauseCallback);
    }

    private ImsCallDisconnectCauseListener mImsCallDisconnectCauseCallback;

    private class ImsCallDisconnectCauseListener extends TelephonyCallback
            implements TelephonyCallback.ImsCallDisconnectCauseListener {
        @Override
        public void onImsCallDisconnectCauseChanged(ImsReasonInfo imsReason) {
            synchronized (mLock) {
                mOnImsCallDisconnectCauseChangedCalled = true;
                mImsReasonInfo = imsReason;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnImsCallDisconnectCauseChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        assertThat(mOnImsCallDisconnectCauseChangedCalled).isFalse();

        mImsCallDisconnectCauseCallback = new ImsCallDisconnectCauseListener();
        registerTelephonyCallbackWithPermission(mImsCallDisconnectCauseCallback);

        synchronized (mLock) {
            if (!mOnImsCallDisconnectCauseChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertThat(mOnImsCallDisconnectCauseChangedCalled).isTrue();
        assertNotNull("mImsReasonInfo returned null", mImsReasonInfo);

        // Test unregister
        unRegisterTelephonyCallback(mOnImsCallDisconnectCauseChangedCalled,
                mImsCallDisconnectCauseCallback);
    }

    private SrvccStateListener mSrvccStateCallback;

    private class SrvccStateListener extends TelephonyCallback
            implements TelephonyCallback.SrvccStateListener {
        @Override
        public void onSrvccStateChanged(int state) {
            synchronized (mLock) {
                mSrvccStateChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnSrvccStateChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_IMS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_IMS));
        assertThat(mSrvccStateChangedCalled).isFalse();

        mSrvccStateCallback = new SrvccStateListener();
        registerTelephonyCallbackWithPermission(mSrvccStateCallback);

        synchronized (mLock) {
            if (!mSrvccStateChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        Log.d(TAG, "testOnSrvccStateChangedByRegisterTelephonyCallback");

        assertThat(mSrvccStateChangedCalled).isTrue();

        // Test unregister
        unRegisterTelephonyCallback(mSrvccStateChangedCalled, mSrvccStateCallback);
    }

    private RadioPowerStateListener mRadioPowerStateCallback;

    private class RadioPowerStateListener extends TelephonyCallback
            implements TelephonyCallback.RadioPowerStateListener {
        @Override
        public void onRadioPowerStateChanged(int state) {
            synchronized (mLock) {
                mRadioPowerState = state;
                mOnRadioPowerStateChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnRadioPowerStateChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertThat(mOnRadioPowerStateChangedCalled).isFalse();

        mRadioPowerStateCallback = new RadioPowerStateListener();
        registerTelephonyCallbackWithPermission(mRadioPowerStateCallback);

        synchronized (mLock) {
            if (!mOnRadioPowerStateChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        Log.d(TAG, "testOnRadioPowerStateChangedByRegisterTelephonyCallback: "
                + mRadioPowerState);

        assertThat(mTelephonyManager.getRadioPowerState()).isEqualTo(mRadioPowerState);

        // Test unregister
        unRegisterTelephonyCallback(mOnRadioPowerStateChangedCalled,
                mRadioPowerStateCallback);
    }

    private VoiceActivationStateListener mVoiceActivationStateCallback;

    private class VoiceActivationStateListener extends TelephonyCallback
            implements TelephonyCallback.VoiceActivationStateListener {
        @Override
        public void onVoiceActivationStateChanged(int state) {
            synchronized (mLock) {
                mVoiceActivationState = state;
                mVoiceActivationStateChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnVoiceActivationStateChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING));
        assertThat(mVoiceActivationStateChangedCalled).isFalse();

        mVoiceActivationStateCallback = new VoiceActivationStateListener();
        registerTelephonyCallbackWithPermission(mVoiceActivationStateCallback);

        synchronized (mLock) {
            if (!mVoiceActivationStateChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        Log.d(TAG, "testOnVoiceActivationStateChangedByRegisterTelephonyCallback: "
                + mVoiceActivationState);
        int state = ShellIdentityUtils.invokeMethodWithShellPermissions(mTelephonyManager,
                (tm) -> tm.getVoiceActivationState());

        assertEquals(state, mVoiceActivationState);

        // Test unregister
        unRegisterTelephonyCallback(mVoiceActivationStateChangedCalled,
                mVoiceActivationStateCallback);
    }

    private PreciseDataConnectionStateListener mPreciseDataConnectionStateCallback;

    private class PreciseDataConnectionStateListener extends TelephonyCallback
            implements TelephonyCallback.PreciseDataConnectionStateListener {
        @Override
        public void onPreciseDataConnectionStateChanged(
                PreciseDataConnectionState state) {
            synchronized (mLock) {
                mOnPreciseDataConnectionStateChanged = true;
                mPreciseDataConnectionState = state;
                mLock.notify();
            }
        }
    }

    private void getPreciseDataConnectionState() {
        // Ensure that no exceptions are thrown
        mPreciseDataConnectionState.getNetworkType();
        mPreciseDataConnectionState.getLinkProperties();
        mPreciseDataConnectionState.getLastCauseCode();
        mPreciseDataConnectionState.getLinkProperties();
        mPreciseDataConnectionState.getApnSetting();
        mPreciseDataConnectionState.getTransportType();
        mPreciseDataConnectionState.getId();

        // Deprecated in R
        assertEquals(mPreciseDataConnectionState.getDataConnectionState(),
                mPreciseDataConnectionState.getState());
        assertEquals(mPreciseDataConnectionState.getDataConnectionFailCause(),
                mPreciseDataConnectionState.getLastCauseCode());

        // Superseded in R by getApnSetting()
        mPreciseDataConnectionState.getDataConnectionApnTypeBitMask();
        mPreciseDataConnectionState.getDataConnectionApn();
    }

    @Test
    public void testOnPreciseDataConnectionStateChangedByRegisterTelephonyCallback()
            throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_DATA));
        assertThat(mOnCallDisconnectCauseChangedCalled).isFalse();

        mPreciseDataConnectionStateCallback =
                new PreciseDataConnectionStateListener();
        registerTelephonyCallbackWithPermission(mPreciseDataConnectionStateCallback);

        synchronized (mLock) {
            if (!mOnPreciseDataConnectionStateChanged) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertThat(mOnPreciseDataConnectionStateChanged).isTrue();
        assertThat(mPreciseDataConnectionState.getState())
                .isIn(DATA_CONNECTION_STATE);

        getPreciseDataConnectionState();
        // Test unregister
        unRegisterTelephonyCallback(mOnPreciseDataConnectionStateChanged,
                mPreciseDataConnectionStateCallback);
    }

    private DisplayInfoListener mDisplayInfoCallback;

    private class DisplayInfoListener extends TelephonyCallback
            implements TelephonyCallback.DisplayInfoListener {
        @Override
        public void onDisplayInfoChanged(TelephonyDisplayInfo displayInfo) {
            synchronized (mLock) {
                mOnTelephonyDisplayInfoChanged = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnDisplayInfoChangedByRegisterTelephonyCallback() throws Exception {
        assertThat(mOnTelephonyDisplayInfoChanged).isFalse();

        mDisplayInfoCallback = new DisplayInfoListener();
        registerTelephonyCallback(mDisplayInfoCallback);

        synchronized (mLock) {
            if (!mOnTelephonyDisplayInfoChanged) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue("mOnTelephonyDisplayInfoChanged was not called", mOnTelephonyDisplayInfoChanged);

        // Test unregister
        unRegisterTelephonyCallback(mOnTelephonyDisplayInfoChanged, mDisplayInfoCallback);
    }

    private CallForwardingIndicatorListener mCallForwardingIndicatorCallback;

    private class CallForwardingIndicatorListener extends TelephonyCallback
            implements TelephonyCallback.CallForwardingIndicatorListener {
        @Override
        public void onCallForwardingIndicatorChanged(boolean cfi) {
            synchronized (mLock) {
                mOnCallForwardingIndicatorChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnCallForwardingIndicatorChangedByRegisterTelephonyCallback()
            throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING));
        assertFalse(mOnCallForwardingIndicatorChangedCalled);

        mCallForwardingIndicatorCallback = new CallForwardingIndicatorListener();
        registerTelephonyCallback(mCallForwardingIndicatorCallback);

        synchronized (mLock) {
            if (!mOnCallForwardingIndicatorChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue(
                "mOnCallForwardingIndicatorChangedCalled was not called",
                mOnCallForwardingIndicatorChangedCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnCallForwardingIndicatorChangedCalled,
                mCallForwardingIndicatorCallback);
    }

    private CellLocationListener mCellLocationCallback;

    private class CellLocationListener extends TelephonyCallback
            implements TelephonyCallback.CellLocationListener {
        @Override
        public void onCellLocationChanged(CellLocation location) {
            synchronized (mLock) {
                mOnCellLocationChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnCellLocationChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertFalse(mOnCellLocationChangedCalled);

        mLocationHelper.enable();

        mCellLocationCallback = new CellLocationListener();
        registerTelephonyCallback(mCellLocationCallback);

        synchronized (mLock) {
            if (!mOnCellLocationChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue("mOnCellLocationChangedCalled was not called", mOnCellLocationChangedCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnCellLocationChangedCalled, mCellLocationCallback);
    }

    private CallStateListener mCallStateCallback;

    private class CallStateListener extends TelephonyCallback
            implements TelephonyCallback.CallStateListener {
        @Override
        public void onCallStateChanged(int state) {
            synchronized (mLock) {
                mOnCallStateChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnCallStateChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING));
        assertFalse(mOnCallStateChangedCalled);

        mCallStateCallback = new CallStateListener();
        registerTelephonyCallback(mCallStateCallback);

        synchronized (mLock) {
            if (!mOnCallStateChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue("mOnCallStateChangedCalled was not called", mOnCallStateChangedCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnCallStateChangedCalled, mCallStateCallback);
    }

    private DataConnectionStateListener mDataConnectionStateCallback;

    private class DataConnectionStateListener extends TelephonyCallback
            implements TelephonyCallback.DataConnectionStateListener {
        @Override
        public void onDataConnectionStateChanged(int state, int networkType) {
            synchronized (mLock) {
                mOnDataConnectionStateChangedCalled = true;
                mOnDataConnectionStateChangedWithNetworkTypeCalled = true;
                if (mOnDataConnectionStateChangedCalled
                        && mOnDataConnectionStateChangedWithNetworkTypeCalled) {
                    mLock.notify();
                }
            }
        }
    }

    @Test
    public void testOnDataConnectionStateChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_DATA));
        assertFalse(mOnDataConnectionStateChangedCalled);
        assertFalse(mOnDataConnectionStateChangedWithNetworkTypeCalled);

        mDataConnectionStateCallback = new DataConnectionStateListener();
        registerTelephonyCallback(mDataConnectionStateCallback);

        synchronized (mLock) {
            if (!mOnDataConnectionStateChangedCalled ||
                    !mOnDataConnectionStateChangedWithNetworkTypeCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue(
                "mOnDataConnectionStateChangedCalled was not called",
                mOnDataConnectionStateChangedCalled);
        assertTrue(
                "mOnDataConnectionStateChangedWithNetworkTypeCalled was not called",
                mOnDataConnectionStateChangedWithNetworkTypeCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnDataConnectionStateChangedCalled,
                mDataConnectionStateCallback);
    }

    private DataActivityListener mDataActivityCallback;

    private class DataActivityListener extends TelephonyCallback
            implements TelephonyCallback.DataActivityListener {
        @Override
        public void onDataActivity(int direction) {
            synchronized (mLock) {
                mOnDataActivityCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnDataActivityByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_DATA));
        assertFalse(mOnDataActivityCalled);

        mDataActivityCallback = new DataActivityListener();
        registerTelephonyCallback(mDataActivityCallback);

        synchronized (mLock) {
            if (!mOnDataActivityCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue("mOnDataActivityCalled was not called", mOnDataActivityCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnDataActivityCalled, mDataActivityCallback);
    }

    private CellInfoListener mCellInfoCallback;

    private class CellInfoListener extends TelephonyCallback
            implements TelephonyCallback.CellInfoListener {
        @Override
        public void onCellInfoChanged(List<CellInfo> cellInfo) {
            synchronized (mLock) {
                mOnCellInfoChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnCellInfoChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertFalse(mOnCellInfoChangedCalled);

        mLocationHelper.enable();

        mCellInfoCallback = new CellInfoListener();
        registerTelephonyCallback(mCellInfoCallback);

        synchronized (mLock) {
            if (!mOnCellInfoChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue("mOnCellInfoChangedCalled was not called", mOnCellInfoChangedCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnCellInfoChangedCalled, mCellInfoCallback);
    }

    private UserMobileDataStateListener mUserMobileDataStateCallback;

    private class UserMobileDataStateListener extends TelephonyCallback
            implements TelephonyCallback.UserMobileDataStateListener {
        @Override
        public void onUserMobileDataStateChanged(boolean state) {
            synchronized (mLock) {
                mOnUserMobileDataStateChanged = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnUserMobileDataStateChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_DATA));
        assertFalse(mOnUserMobileDataStateChanged);

        mUserMobileDataStateCallback = new UserMobileDataStateListener();
        registerTelephonyCallback(mUserMobileDataStateCallback);

        synchronized (mLock) {
            if (!mOnUserMobileDataStateChanged) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue("mOnUserMobileDataStateChanged was not called", mOnUserMobileDataStateChanged);

        // Test unregister
        unRegisterTelephonyCallback(mOnUserMobileDataStateChanged, mUserMobileDataStateCallback);
    }

    private OutgoingEmergencySmsListener mOutgoingEmergencySmsCallback;

    private class OutgoingEmergencySmsListener extends TelephonyCallback
            implements TelephonyCallback.OutgoingEmergencySmsListener {
        @Override
        public void onOutgoingEmergencySms(EmergencyNumber emergencyNumber, int subId) {
            synchronized (mLock) {
                Log.i(
                        TAG,
                        "onOutgoingEmergencySms: emergencyNumber="
                                + emergencyNumber
                                + ", subId="
                                + subId);
                mOnOutgoingSmsEmergencyNumberChanged = emergencyNumber;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnOutgoingSmsEmergencyNumberChangedByRegisterTelephonyCallback()
            throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_MESSAGING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING));

        try {
            TelephonyUtils.addTestEmergencyNumberAndWait(
                    InstrumentationRegistry.getInstrumentation(), TEST_EMERGENCY_NUMBER);
            assertNull(
                    "mOnOutgoingSmsEmergencyNumberChanged should be null",
                    mOnOutgoingSmsEmergencyNumberChanged);

            mOutgoingEmergencySmsCallback = new OutgoingEmergencySmsListener();
            registerTelephonyCallbackWithPermission(mOutgoingEmergencySmsCallback);
            SmsManager smsManager = SmsManager.getDefault();
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    smsManager,
                    (sm) ->
                            sm.sendTextMessage(
                                    TEST_EMERGENCY_NUMBER,
                                    null,
                                    "testOutgoingSmsListenerCtsByRegisterTelephonyCallback",
                                    null,
                                    null));
            try {
                synchronized (mLock) {
                    if (mOnOutgoingSmsEmergencyNumberChanged == null) {
                        mLock.wait(WAIT_TIME);
                    }
                }
            } catch (InterruptedException e) {
                Log.e(TAG, "Operation interrupted.");
            }

            assertNotNull(
                    "mOnOutgoingSmsEmergencyNumberChanged was not called",
                    mOnOutgoingSmsEmergencyNumberChanged);
            assertEquals(mOnOutgoingSmsEmergencyNumberChanged.getNumber(), TEST_EMERGENCY_NUMBER);
        } finally {
            TelephonyUtils.removeTestEmergencyNumber(
                    InstrumentationRegistry.getInstrumentation(), TEST_EMERGENCY_NUMBER);
            if (mOutgoingEmergencySmsCallback != null) {
                unRegisterTelephonyCallback(
                        mOnOutgoingSmsEmergencyNumberChanged == null,
                        mOutgoingEmergencySmsCallback);
            }
        }

        // Disable suppressing blocking.
        TelephonyUtils.endBlockSuppression(InstrumentationRegistry.getInstrumentation());
    }

    private ActiveDataSubscriptionIdListener mActiveDataSubscriptionIdCallback;

    private class ActiveDataSubscriptionIdListener extends TelephonyCallback
            implements TelephonyCallback.ActiveDataSubscriptionIdListener {
        @Override
        public void onActiveDataSubscriptionIdChanged(int subId) {
            synchronized (mLock) {
                mOnActiveDataSubscriptionIdChanged = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnActiveDataSubscriptionIdChangedByRegisterTelephonyCallback()
            throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        assertFalse(mOnActiveDataSubscriptionIdChanged);

        mActiveDataSubscriptionIdCallback =
                new ActiveDataSubscriptionIdListener();
        registerTelephonyCallback(mActiveDataSubscriptionIdCallback);

        synchronized (mLock) {
            if (!mOnActiveDataSubscriptionIdChanged) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue(
                "mOnActiveDataSubscriptionIdChanged was not called",
                mOnActiveDataSubscriptionIdChanged);

        // Test unregister
        unRegisterTelephonyCallback(mOnActiveDataSubscriptionIdChanged,
                mActiveDataSubscriptionIdCallback);
    }

    private BarringInfoListener mBarringInfoCallback;

    private class BarringInfoListener extends TelephonyCallback
            implements TelephonyCallback.BarringInfoListener {
        @Override
        public void onBarringInfoChanged(BarringInfo barringInfo) {
            synchronized (mLock) {
                mOnBarringInfoChangedCalled = true;
                mBarringInfo = barringInfo;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnBarringInfoChangedByRegisterTelephonyCallback() throws Throwable {
        assertFalse(mOnBarringInfoChangedCalled);

        mBarringInfoCallback = new BarringInfoListener();
        registerTelephonyCallbackWithPermission(mBarringInfoCallback);

        synchronized (mLock) {
            if (!mOnBarringInfoChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue("mOnBarringInfoChangedCalled was not called", mOnBarringInfoChangedCalled);

        assertBarringInfoSane(mBarringInfo);

        // Test unregister
        unRegisterTelephonyCallback(mOnBarringInfoChangedCalled, mBarringInfoCallback);
    }

    private static final int[] sBarringServiceInfoTypes = new int[]{
            BarringInfo.BARRING_SERVICE_TYPE_CS_SERVICE,
            BarringInfo.BARRING_SERVICE_TYPE_PS_SERVICE,
            BarringInfo.BARRING_SERVICE_TYPE_CS_VOICE,
            BarringInfo.BARRING_SERVICE_TYPE_MO_SIGNALLING,
            BarringInfo.BARRING_SERVICE_TYPE_MO_DATA,
            BarringInfo.BARRING_SERVICE_TYPE_CS_FALLBACK,
            BarringInfo.BARRING_SERVICE_TYPE_MMTEL_VOICE,
            BarringInfo.BARRING_SERVICE_TYPE_MMTEL_VIDEO,
            BarringInfo.BARRING_SERVICE_TYPE_EMERGENCY,
            BarringInfo.BARRING_SERVICE_TYPE_SMS
    };

    private static void assertBarringInfoSane(BarringInfo barringInfo) {
        assertNotNull("BarringInfo should not be null", barringInfo);

        // Flags to track whether we have had unknown and known barring types reported
        boolean hasBarringTypeUnknown = false;
        boolean hasBarringTypeKnown = false;

        for (int bsiType : sBarringServiceInfoTypes) {
            BarringInfo.BarringServiceInfo bsi = barringInfo.getBarringServiceInfo(bsiType);
            assertNotNull("BarringServiceInfo for type " + bsiType + " is null", bsi);
            switch (bsi.getBarringType()) {
                case BarringInfo.BarringServiceInfo.BARRING_TYPE_UNKNOWN:
                    hasBarringTypeUnknown = true;
                    assertFalse(bsi.isConditionallyBarred());
                    assertEquals(0, bsi.getConditionalBarringFactor());
                    assertEquals(0, bsi.getConditionalBarringTimeSeconds());
                    assertFalse(bsi.isBarred());
                    break;

                case BarringInfo.BarringServiceInfo.BARRING_TYPE_NONE:
                    hasBarringTypeKnown = true;
                    // Unless conditional barring is active, all conditional barring fields
                    // should be "unset".
                    assertFalse(bsi.isConditionallyBarred());
                    assertEquals(0, bsi.getConditionalBarringFactor());
                    assertEquals(0, bsi.getConditionalBarringTimeSeconds());
                    assertFalse(bsi.isBarred());
                    break;

                case BarringInfo.BarringServiceInfo.BARRING_TYPE_UNCONDITIONAL:
                    hasBarringTypeKnown = true;
                    // Unless conditional barring is active, all conditional barring fields
                    // should be "unset".
                    assertFalse(bsi.isConditionallyBarred());
                    assertEquals(0, bsi.getConditionalBarringFactor());
                    assertEquals(0, bsi.getConditionalBarringTimeSeconds());
                    assertTrue(
                            "Service is unexpectedly unbarred for UNCONDITIONAL type",
                            bsi.isBarred());
                    break;

                case BarringInfo.BarringServiceInfo.BARRING_TYPE_CONDITIONAL:
                    hasBarringTypeKnown = true;
                    // If conditional barring is active, then the barring time and factor must
                    // be known (set), but the device may or may not be barred at the moment,
                    // so isConditionallyBarred() can be either true or false (hence not checked).
                    assertTrue(
                            "Invalid conditional barring factor for CONDITIONAL type, got: "
                                    + bsi.getConditionalBarringFactor(),
                            BARRING_PERCENTAGES.contains(bsi.getConditionalBarringFactor()));
                    assertNotEquals(0, bsi.getConditionalBarringTimeSeconds());
                    assertEquals(bsi.isBarred(), bsi.isConditionallyBarred());
                    break;
            }
        }
        // If any barring type is unknown, then barring is not supported so all must be
        // unknown. If any type is known, then all that are not reported are assumed to
        // be not barred.
        assertNotEquals(hasBarringTypeUnknown, hasBarringTypeKnown);
    }

    @Test
    public void testOnBarringInfoChanged_validatesCellIdentity() throws Throwable {
        assertFalse(mOnBarringInfoChangedCalled);

        mBarringInfoCallback = new BarringInfoListener();
        registerTelephonyCallbackWithPermission(mBarringInfoCallback);

        synchronized (mLock) {
            while (!mOnBarringInfoChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue(
                "Timeout waiting for onBarringInfoChanged callback", mOnBarringInfoChangedCalled);

        assertBarringInfoHasValidCellIdentity(mBarringInfo);

        // Test unregister
        unRegisterTelephonyCallback(mOnBarringInfoChangedCalled, mBarringInfoCallback);
    }

    private static void assertBarringInfoHasValidCellIdentity(BarringInfo barringInfo) {
        assertNotNull("BarringInfo object is unexpectedly null", barringInfo);

        CellIdentity ci = barringInfo.getCellIdentity();

        // barringInfo.getCellIdentity() is @Nullable and can return null in valid scenarios.
        // To ensure test stability, we treat a null result as a valid pass case.
        if (ci != null) {
            boolean isKnownCellIdentityType =
                    ci instanceof CellIdentityGsm
                            || ci instanceof CellIdentityWcdma
                            || ci instanceof CellIdentityTdscdma
                            || ci instanceof CellIdentityLte
                            || ci instanceof CellIdentityNr;

            assertTrue(
                    "Unknown or unsupported CellIdentity type received, got: "
                            + ci.getClass().getSimpleName(),
                    isKnownCellIdentityType);
        }
    }

    private RegistrationFailedListener mRegistrationFailedCallback;

    private class RegistrationFailedListener extends TelephonyCallback
            implements TelephonyCallback.RegistrationFailedListener {
        @Override
        public void onRegistrationFailed(
                CellIdentity cid,
                String chosenPlmn,
                int domain,
                int causeCode,
                int additionalCauseCode) {
            synchronized (mLock) {
                mOnRegistrationFailedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnRegistrationFailedByRegisterTelephonyCallback() throws Throwable {

        assertFalse(mOnBarringInfoChangedCalled);

        mRegistrationFailedCallback = new RegistrationFailedListener();
        registerTelephonyCallbackWithPermission(mRegistrationFailedCallback);

        synchronized (mLock) {
            if (!mOnBarringInfoChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        // Assert that in the WAIT_TIME interval, the listener wasn't invoked. While this is
        // **technically** a flaky test, in practice this flake should happen approximately never
        // as it would mean that a registered phone is failing to reselect during CTS at this
        // exact moment.
        //
        // What the test is verifying is that there is no "auto" callback for registration
        // failure because unlike other PSL registrants, this one is not called upon registration.
        assertFalse(mOnRegistrationFailedCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnRegistrationFailedCalled, mRegistrationFailedCallback);
    }

    private PhysicalChannelConfigListener mPhysicalChannelConfigCallback;

    private class PhysicalChannelConfigListener extends TelephonyCallback
            implements TelephonyCallback.PhysicalChannelConfigListener {
        @Override
        public void onPhysicalChannelConfigChanged(@NonNull List<PhysicalChannelConfig> configs) {
            synchronized (mLock) {
                mOnPhysicalChannelConfigCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnPhysicalChannelConfigChanged() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        Pair<Integer, Integer> networkHalVersion =
                mTelephonyManager.getHalVersion(TelephonyManager.HAL_SERVICE_NETWORK);
        // 1.2+ or 1.6 with CAPABILITY_PHYSICAL_CHANNEL_CONFIG_1_6_SUPPORTED or 2.0+
        boolean physicalChannelConfigSupported;
        if (networkHalVersion.first == 1 && networkHalVersion.second == 6) {
            physicalChannelConfigSupported = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    mTelephonyManager, (tm) -> tm.isRadioInterfaceCapabilitySupported(
                            TelephonyManager.CAPABILITY_PHYSICAL_CHANNEL_CONFIG_1_6_SUPPORTED));
        } else {
            physicalChannelConfigSupported =
                    networkHalVersion.first > 1 || networkHalVersion.second >= 2;
        }
        if (!physicalChannelConfigSupported) {
            Log.d(TAG, "Skipping test because physical channel configs are not available.");
            return;
        }

        assertFalse(mOnPhysicalChannelConfigCalled);

        mPhysicalChannelConfigCallback = new PhysicalChannelConfigListener();
        registerTelephonyCallbackWithPermission(mPhysicalChannelConfigCallback);

        synchronized (mLock) {
            while (!mOnPhysicalChannelConfigCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue(
                "Timeout waiting for onPhysicalChannelConfig callback",
                mOnPhysicalChannelConfigCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnPhysicalChannelConfigCalled,
                mPhysicalChannelConfigCallback);
    }

    private DataEnabledListener mDataEnabledCallback;

    private class DataEnabledListener extends TelephonyCallback
            implements TelephonyCallback.DataEnabledListener {
        @Override
        public void onDataEnabledChanged(boolean enabled, @DataEnabledReason int reason) {
            synchronized (mLock) {
                mOnDataEnabledChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnDataEnabledChangedByRegisterTelephonyCallback() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_DATA",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_DATA));
        assertFalse(mOnDataEnabledChangedCalled);

        mDataEnabledCallback = new DataEnabledListener();
        registerTelephonyCallbackWithPermission(mDataEnabledCallback);

        synchronized (mLock) {
            while (!mOnDataEnabledChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue("mOnDataEnabledChangedCalled was not called", mOnDataEnabledChangedCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnDataEnabledChangedCalled, mDataEnabledCallback);
    }

    private AllowedNetworkTypesListener mAllowedNetworkTypesCallback;

    private class AllowedNetworkTypesListener extends TelephonyCallback
            implements TelephonyCallback.AllowedNetworkTypesListener {
        private final Map<Integer, Long> mAllowedNetworkTypesMap = new HashMap<>();

        @Override
        public void onAllowedNetworkTypesChanged(int reason, long allowedNetworkType) {
            synchronized (mLock) {
                Log.d(
                        TAG,
                        "onAllowedNetworkTypesChanged: reason="
                                + reason
                                + ", value="
                                + allowedNetworkType);
                mAllowedNetworkTypesMap.put(reason, allowedNetworkType);
                mOnAllowedNetworkTypesChangedCalled = true;

                mLock.notifyAll();
            }
        }

        public boolean waitForReasonAndValue(int reason, long expectedValue, long timeoutMs)
                throws InterruptedException {
            synchronized (mLock) {
                long deadline = SystemClock.elapsedRealtime() + timeoutMs;
                while (!mAllowedNetworkTypesMap.containsKey(reason)
                        || mAllowedNetworkTypesMap.get(reason) != expectedValue) {
                    long waitTime = deadline - SystemClock.elapsedRealtime();
                    if (waitTime <= 0) {
                        return false;
                    }
                    mLock.wait(waitTime);
                }
                return true;
            }
        }

        public long getValueForReason(int reason) {
            synchronized (mLock) {
                return mAllowedNetworkTypesMap.getOrDefault(reason, -1L);
            }
        }
    }

    @Test
    public void testOnAllowedNetworkTypesChangedByRegisterPhoneStateListener() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_RADIO_ACCESS",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));

        long originalAllowedNetworkTypeUser =
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager,
                        (tm) -> {
                            return tm.getAllowedNetworkTypesForReason(
                                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER);
                        },
                        READ_PRIVILEGED_PHONE_STATE);
        assertFalse(mOnAllowedNetworkTypesChangedCalled);

        long supportedNetworkTypes =
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        mTelephonyManager,
                        (tm) -> {
                            return tm.getSupportedRadioAccessFamily();
                        },
                        READ_PRIVILEGED_PHONE_STATE);

        mAllowedNetworkTypesCallback = new AllowedNetworkTypesListener();
        registerTelephonyCallbackWithPermission(mAllowedNetworkTypesCallback);

        try {
            long sanitizedOriginal =
                    originalAllowedNetworkTypeUser & ~TelephonyManager.NETWORK_TYPE_BITMASK_LTE_CA;
            long sanitizedSupported =
                    supportedNetworkTypes & ~TelephonyManager.NETWORK_TYPE_BITMASK_LTE_CA;

            long targetBit =
                    (sanitizedSupported & TelephonyManager.NETWORK_TYPE_BITMASK_NR) != 0
                            ? TelephonyManager.NETWORK_TYPE_BITMASK_NR
                            : Long.highestOneBit(sanitizedSupported);
            final long networkTypesToBeTested = sanitizedOriginal ^ targetBit;

            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) ->
                            tm.setAllowedNetworkTypesForReason(
                                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER,
                                    networkTypesToBeTested),
                    MODIFY_PHONE_STATE);

            assertTrue(
                    "Callback for REASON_USER with expected value was not received",
                    mAllowedNetworkTypesCallback.waitForReasonAndValue(
                            TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER,
                            networkTypesToBeTested,
                            WAIT_TIME));

            long callbackAllowedNetworkTypesUser =
                    mAllowedNetworkTypesCallback.getValueForReason(
                            TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER);

            long polledAllowedNetworkTypesUser =
                    ShellIdentityUtils.invokeMethodWithShellPermissions(
                            mTelephonyManager,
                            (tm) -> {
                                return tm.getAllowedNetworkTypesForReason(
                                        TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER);
                            },
                            READ_PRIVILEGED_PHONE_STATE);

            assertEquals(networkTypesToBeTested, callbackAllowedNetworkTypesUser);
            assertEquals(polledAllowedNetworkTypesUser, callbackAllowedNetworkTypesUser);
        } finally {
            // Test unregister
            unRegisterTelephonyCallback(
                    mOnAllowedNetworkTypesChangedCalled, mAllowedNetworkTypesCallback);

            // Recover the allowed network type user settings.
            ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                    mTelephonyManager,
                    (tm) ->
                            tm.setAllowedNetworkTypesForReason(
                                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER,
                                    originalAllowedNetworkTypeUser),
                    MODIFY_PHONE_STATE);
        }
    }

    private LinkCapacityEstimateChangedListener mLinkCapacityEstimateChangedListener;

    private class LinkCapacityEstimateChangedListener extends TelephonyCallback
            implements TelephonyCallback.LinkCapacityEstimateChangedListener {
        @Override
        public void onLinkCapacityEstimateChanged(
                List<LinkCapacityEstimate> linkCapacityEstimateList) {
            synchronized (mLock) {
                int lceType = linkCapacityEstimateList.get(0).getType();
                if (lceType == LinkCapacityEstimate.LCE_TYPE_COMBINED
                        || lceType == LinkCapacityEstimate.LCE_TYPE_PRIMARY
                        || lceType == LinkCapacityEstimate.LCE_TYPE_SECONDARY) {
                    mOnLinkCapacityEstimateChangedCalled = true;
                }
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnLinkCapacityEstimateChangedByRegisterPhoneStateListener() throws Throwable {

        assertFalse(mOnLinkCapacityEstimateChangedCalled);

        mLinkCapacityEstimateChangedListener = new LinkCapacityEstimateChangedListener();
        registerTelephonyCallbackWithPermission(mLinkCapacityEstimateChangedListener);

        synchronized (mLock) {
            while (!mOnLinkCapacityEstimateChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue(
                "mOnLinkCapacityEstimateChangedCalled was not called",
                mOnLinkCapacityEstimateChangedCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnLinkCapacityEstimateChangedCalled,
                mLinkCapacityEstimateChangedListener);
    }

    private EmergencyCallbackModeListener mEmergencyCallbackModeListener;

    private class EmergencyCallbackModeListener extends TelephonyCallback
            implements TelephonyCallback.EmergencyCallbackModeListener {
        @Override
        public void onCallbackModeStarted(@EmergencyCallbackModeType int type,
                @NonNull Duration timerDuration, int subId) {
        }
        @Override
        public void onCallbackModeRestarted(@EmergencyCallbackModeType int type,
                @NonNull Duration timerDuration, int subId) {
        }
        @Override
        public void onCallbackModeStopped(@EmergencyCallbackModeType int type,
                @EmergencyCallbackModeStopReason int reason, int subId) {
            synchronized (mLock) {
                mOnEmergencyCallbackModeChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnEmergencyCallbackModeListener() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        if (mCm.getNetworkInfo(ConnectivityManager.TYPE_MOBILE) == null) {
            Log.d(TAG, "Skipping test that requires ConnectivityManager.TYPE_MOBILE");
            return;
        }

        assertFalse(mOnEmergencyCallbackModeChangedCalled);
        mEmergencyCallbackModeListener = new EmergencyCallbackModeListener();
        registerTelephonyCallbackWithPermission(mEmergencyCallbackModeListener);

        synchronized (mLock) {
            while (!mOnEmergencyCallbackModeChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue(
                "mOnEmergencyCallbackModeChangedCalled was not called",
                mOnEmergencyCallbackModeChangedCalled);

        // Test unregister
        unRegisterTelephonyCallback(mOnEmergencyCallbackModeChangedCalled,
                mEmergencyCallbackModeListener);
    }

    private CarrierRoamingNtnListener mCarrierRoamingNtnListener;

    private class CarrierRoamingNtnListener extends TelephonyCallback
            implements TelephonyCallback.CarrierRoamingNtnListener {

        @Override
        public void onCarrierRoamingNtnModeChanged(boolean active) {
            synchronized (mLock) {
                mOnCarrierRoamingNtnModeChangedCalled = true;
                mLock.notify();
            }
        }

        @Override
        public void onCarrierRoamingNtnEligibleStateChanged(boolean eligible) {
            synchronized (mLock) {
                mOnCarrierRoamingNtnEligibleCalled = true;
                mLock.notify();
            }
        }

        @Override
        public void onCarrierRoamingNtnAvailableServicesChanged(
                @NetworkRegistrationInfo.ServiceType int[] availableServices) {
            synchronized (mLock) {
                mOnCarrierRoamingNtnAvailableServiceCalled = true;
                mLock.notify();
            }
        }

        @Override
        public void onCarrierRoamingNtnSignalStrengthChanged(
                @NonNull NtnSignalStrength ntnSignalStrength) {
            synchronized (mLock) {
                mOnCarrierRoamingNtnSignalStrengthCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnCarrierRoamingNtnModeListener() throws Throwable {
        assertFalse(mOnCarrierRoamingNtnModeChangedCalled);
        mCarrierRoamingNtnListener = new CarrierRoamingNtnListener();
        registerTelephonyCallbackWithPermission(mCarrierRoamingNtnListener);

        synchronized (mLock) {
            while (!mOnCarrierRoamingNtnModeChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue(
                "mOnCarrierRoamingNtnModeChangedCalled was not called",
                mOnCarrierRoamingNtnModeChangedCalled);

        unRegisterTelephonyCallback(
                mOnCarrierRoamingNtnModeChangedCalled, mCarrierRoamingNtnListener);
    }

    @Test
    public void testOnCarrierRoamingNtnEligible() throws Throwable {
        assertFalse(mOnCarrierRoamingNtnEligibleCalled);
        mCarrierRoamingNtnListener = new CarrierRoamingNtnListener();
        registerTelephonyCallbackWithPermission(mCarrierRoamingNtnListener);

        synchronized (mLock) {
            while (!mOnCarrierRoamingNtnEligibleCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue(
                "mOnCarrierRoamingNtnEligibleCalled was not called",
                mOnCarrierRoamingNtnEligibleCalled);

        unRegisterTelephonyCallback(mOnCarrierRoamingNtnEligibleCalled, mCarrierRoamingNtnListener);
    }

    @Test
    public void testOnCarrierRoamingNtnAvailableServices() throws Throwable {
        assertFalse(mOnCarrierRoamingNtnAvailableServiceCalled);
        mCarrierRoamingNtnListener = new CarrierRoamingNtnListener();
        registerTelephonyCallbackWithPermission(mCarrierRoamingNtnListener);

        synchronized (mLock) {
            while (!mOnCarrierRoamingNtnAvailableServiceCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue(
                "mOnCarrierRoamingNtnAvailableServiceCalled was not called",
                mOnCarrierRoamingNtnAvailableServiceCalled);

        unRegisterTelephonyCallback(
                mOnCarrierRoamingNtnAvailableServiceCalled, mCarrierRoamingNtnListener);
    }

    @Test
    public void testOnCarrierRoamingNtnSignalStrengthChanged() throws Throwable {
        assertFalse(mOnCarrierRoamingNtnSignalStrengthCalled);
        mCarrierRoamingNtnListener = new CarrierRoamingNtnListener();
        registerTelephonyCallbackWithPermission(mCarrierRoamingNtnListener);

        synchronized (mLock) {
            while (!mOnCarrierRoamingNtnSignalStrengthCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue(
                "mOnCarrierRoamingNtnSignalStrengthCalled was not called",
                mOnCarrierRoamingNtnSignalStrengthCalled);

        unRegisterTelephonyCallback(
                mOnCarrierRoamingNtnSignalStrengthCalled, mCarrierRoamingNtnListener);
    }

    private DomainSelectionEmergencyModeListener mDomainSelectionEmergencyModeListener;

    private class DomainSelectionEmergencyModeListener extends TelephonyCallback
            implements TelephonyCallback.DomainSelectionEmergencyModeListener {
        @Override
        public void onDomainSelectionEmergencyModeEntered(
                @TelephonyManager.DomainSelectionEmergencyType int type,
                int slotIndex,
                int subscriptionId) {}

        @Override
        public void onDomainSelectionEmergencyModeExited(
                @TelephonyManager.DomainSelectionEmergencyType int type,
                int slotIndex,
                int subscriptionId) {
            synchronized (mLock) {
                mOnDomainSelectionEmergencyModeChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    public void testOnDomainSelectionEmergencyModeExited() throws Throwable {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_CALLING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING));

        assertFalse(mOnDomainSelectionEmergencyModeChangedCalled);
        mDomainSelectionEmergencyModeListener = new DomainSelectionEmergencyModeListener();
        registerTelephonyCallback(mDomainSelectionEmergencyModeListener);

        synchronized (mLock) {
            while (!mOnDomainSelectionEmergencyModeChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }

        assertTrue(
                "mOnDomainSelectionEmergencyModeChangedCalled was not called",
                mOnDomainSelectionEmergencyModeChangedCalled);

        unRegisterTelephonyCallback(
                mOnDomainSelectionEmergencyModeChangedCalled,
                mDomainSelectionEmergencyModeListener);
    }

    private SatellitePurchaseModeListener mSatellitePurchaseModeListener;

    private class SatellitePurchaseModeListener extends TelephonyCallback
            implements TelephonyCallback.SatellitePurchaseModeListener {
        @Override
        public void onSatellitePurchaseModeChanged(
                int subId,
                boolean isEnabled,
                @TelephonyManager.SatellitePurchaseModeState int purchaseModeState) {
            synchronized (mLock) {
                mOnSatellitePurchaseModeChangedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL_26Q4)
    public void testOnSatellitePurchaseModeChangedByRegisterTelephonyCallback() throws Throwable {
        assertFalse(mOnSatellitePurchaseModeChangedCalled);

        mSatellitePurchaseModeListener = new SatellitePurchaseModeListener();
        registerTelephonyCallback(mSatellitePurchaseModeListener);

        synchronized (mLock) {
            while (!mOnSatellitePurchaseModeChangedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue(mOnSatellitePurchaseModeChangedCalled);

        unRegisterTelephonyCallback(
                mOnSatellitePurchaseModeChangedCalled, mSatellitePurchaseModeListener);
    }

    private boolean mOnSatelliteEntitlementStatusUpdatedCalled;
    private SatelliteEntitlementStatusListener mSatelliteEntitlementStatusListener;

    private class SatelliteEntitlementStatusListener extends TelephonyCallback
            implements TelephonyCallback.SatelliteEntitlementStatusListener {
        @Override
        public void onSatelliteEntitlementStatusUpdated(
                int subId, @NonNull SatelliteEntitlementStatus status) {
            synchronized (mLock) {
                mOnSatelliteEntitlementStatusUpdatedCalled = true;
                mLock.notify();
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL_26Q4)
    public void testOnSatelliteEntitlementStatusUpdatedByRegisterTelephonyCallback()
            throws Throwable {
        assertFalse(mOnSatelliteEntitlementStatusUpdatedCalled);

        mSatelliteEntitlementStatusListener = new SatelliteEntitlementStatusListener();
        registerTelephonyCallbackWithPermission(mSatelliteEntitlementStatusListener);

        synchronized (mLock) {
            while (!mOnSatelliteEntitlementStatusUpdatedCalled) {
                mLock.wait(WAIT_TIME);
            }
        }
        assertTrue(mOnSatelliteEntitlementStatusUpdatedCalled);

        unRegisterTelephonyCallback(
                mOnSatelliteEntitlementStatusUpdatedCalled, mSatelliteEntitlementStatusListener);
    }
}
