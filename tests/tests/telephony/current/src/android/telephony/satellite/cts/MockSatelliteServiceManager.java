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

package android.telephony.satellite.cts;


import static android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.ActivityManager;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.os.IBinder;
import android.os.RemoteException;
import android.telephony.cts.externalpointingui.ExternalMockPointingUi;
import android.telephony.cts.externalsatellitegatewayservice.ExternalMockSatelliteGatewayService;
import android.telephony.cts.externalsatellitegatewayservice.IExternalMockSatelliteGatewayService;
import android.telephony.cts.externalsatellitegatewayservice.IExternalSatelliteGatewayListener;
import android.telephony.cts.externalsatelliteservice.ExternalMockSatelliteService;
import android.telephony.cts.externalsatelliteservice.IExternalMockSatelliteService;
import android.telephony.cts.externalsatelliteservice.IExternalSatelliteListener;
import android.telephony.cts.util.TelephonyUtils;
import android.telephony.satellite.EarfcnRange;
import android.telephony.satellite.SatelliteInfo;
import android.telephony.satellite.SatelliteModemEnableRequestAttributes;
import android.telephony.satellite.SatellitePosition;
import android.telephony.satellite.SatelliteSubscriptionInfo;
import android.telephony.satellite.SystemSelectionSpecifier;
import android.telephony.satellite.stub.PointingInfo;
import android.telephony.satellite.stub.SatelliteDatagram;
import android.telephony.satellite.stub.SatelliteNetworkInfo;
import android.telephony.satellite.stub.PrioritizedNetworkScanRequest;
import android.text.TextUtils;
import android.util.Base64;
import android.util.IntArray;
import android.util.Log;

import com.android.internal.telephony.nano.PersistAtomsProto.PersistAtoms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * This class is responsible for connecting Telephony framework and CTS to the MockSatelliteService.
 */
class MockSatelliteServiceManager {
    private static final String TAG = "MockSatelliteServiceManager";
    @NonNull private final String PACKAGE;
    public String getPackageName() {
        return PACKAGE;
    }
    private static final String EXTERNAL_SATELLITE_GATEWAY_PACKAGE =
            ExternalMockSatelliteGatewayService.class.getPackage().getName();
    private static final String EXTERNAL_SATELLITE_PACKAGE =
            ExternalMockSatelliteService.class.getPackage().getName();
    private static final String EXTERNAL_POINTING_UI_PACKAGE =
            ExternalMockPointingUi.class.getPackage().getName();
    private static final String SET_SATELLITE_SERVICE_PACKAGE_NAME_CMD =
            "cmd phone set-satellite-service-package-name -s ";
    private static final String SET_SATELLITE_GATEWAY_SERVICE_PACKAGE_NAME_CMD =
            "cmd phone set-satellite-gateway-service-package-name -s ";
    private static final String SET_SATELLITE_LISTENING_TIMEOUT_DURATION_CMD =
            "cmd phone set-satellite-listening-timeout-duration -t ";
    private static final String SET_SATELLITE_IGNORE_CELLULAR_SERVICE_STATE_CMD =
            "cmd phone set-satellite-ignore-cellular-service-state -d ";
    private static final String SET_SATELLITE_POINTING_UI_CLASS_NAME_CMD =
            "cmd phone set-satellite-pointing-ui-class-name";
    private static final String SET_DATAGRAM_CONTROLLER_TIMEOUT_DURATION_CMD =
            "cmd phone set-datagram-controller-timeout-duration ";

    private static final String SET_DATAGRAM_CONTROLLER_BOOLEAN_CONFIG_CMD =
            "cmd phone set-datagram-controller-boolean-config ";

    private static final String SET_SATELLITE_CONTROLLER_TIMEOUT_DURATION_CMD =
            "cmd phone set-satellite-controller-timeout-duration ";
    private static final String SET_SHOULD_SEND_DATAGRAM_TO_MODEM_IN_DEMO_MODE =
            "cmd phone set-should-send-datagram-to-modem-in-demo-mode ";
    private static final String SET_COUNTRY_CODES = "cmd phone set-country-codes";
    private static final String SET_SATELLITE_ACCESS_CONTROL_OVERLAY_CONFIGS =
            "cmd phone set-satellite-access-control-overlay-configs";
    private static final String SET_IS_SATELLITE_COMMUNICATION_ALLOWED_FOR_CURRENT_LOCATION_CACHE =
            "cmd phone set-is-satellite-communication-allowed-for-current-location-cache ";
    private static final String SET_SATELLITE_SUBSCRIBERID_LIST_CHANGED_INTENT_COMPONENT =
            "cmd phone set-satellite-subscriberid-list-changed-intent-component ";
    private static final String SET_SATELLITE_ACCESS_ALLOWED_FOR_SUBSCRIPTIONS_CMD =
            "cmd phone set-satellite-access-allowed-for-subscriptions";
    private static final String SET_SATELLITE_TN_SCANNING_SUPPORT_CMD =
            "cmd phone set-satellite-tn-scanning-support ";
    private static final String SET_SUPPORT_DISABLE_SATELLITE_WHILE_ENABLE_IN_PROGRESS_CMD =
            "cmd phone set-support-disable-satellite-while-enable-in-progress ";
    private static final String OVERRIDE_CONFIG_DATA_VERSION =
            "cmd phone override-config-data-version";
    private static final String UPDATE_TELEPHONY_CONFIG_INTENT =
            "com.google.android.configupdater.TelephonyConfigUpdate.UPDATE_CONFIG";
    private static final String SET_CTS_MODE_CMD = "cmd phone set-cts-mode";
    private static final String CONFIG_UPDATER_PACKAGE = "com.google.android.configupdater";
    private static final String SET_SATELLITE_IGNORE_PLMN_LIST_FROM_STORAGE =
            "cmd phone set-satellite-ignore-plmn-list-from-storage -d ";
    private static final String OVERRIDE_SATELLITE_ENTITLEMENT_QUERY_CONDITIONS_CMD =
            "cmd phone override-satellite-entitlement-entilement-query-conditions";
    private static final String OVERRIDE_SATELLITE_ENTITLEMENT_STATUS_RESPONSE_FOR_CTS_TEST_CMD =
            "cmd phone override-satellite-entitlement-status-response-for-cts-test";
    private static final String SET_MAX_ALLOWED_SATELLITE_DATA_MODE_FOR_CTS_TEST_CMD =
            "cmd phone set-max-allowed-satellite-data-mode-for-cts-test";

    private static final long TIMEOUT = 5000;
    @NonNull private ActivityManager mActivityManager;
    @NonNull private UidImportanceListener mUidImportanceListener = new UidImportanceListener();

    private MockSatelliteService mSatelliteService;
    private TestSatelliteServiceConnection mSatelliteServiceConn;
    private IExternalMockSatelliteService mExternalSatelliteService;
    private ExternalSatelliteServiceConnection mExternalSatelliteServiceConn;
    private final Semaphore mRemoteServiceConnectedSemaphore = new Semaphore(0);
    private final Semaphore mExternalServiceDisconnectedSemaphore = new Semaphore(0);
    private MockSatelliteGatewayService mSatelliteGatewayService;
    private TestSatelliteGatewayServiceConnection mSatelliteGatewayServiceConn;
    private IExternalMockSatelliteGatewayService mExternalSatelliteGatewayService;
    private ExternalSatelliteGatewayServiceConnection mExternalSatelliteGatewayServiceConn;
    private final Semaphore mRemoteGatewayServiceConnectedSemaphore = new Semaphore(0);
    private final Semaphore mRemoteGatewayServiceDisconnectedSemaphore = new Semaphore(0);
    private final Semaphore mExternalGatewayServiceDisconnectedSemaphore = new Semaphore(0);
    private Instrumentation mInstrumentation;
    private final Semaphore mStartSendingPointingInfoSemaphore = new Semaphore(0);
    private final Semaphore mStopSendingPointingInfoSemaphore = new Semaphore(0);
    private final Semaphore mPollPendingDatagramsSemaphore = new Semaphore(0);
    private final Semaphore mStopPointingUiSemaphore = new Semaphore(0);
    private final Semaphore mSendDatagramsSemaphore = new Semaphore(0);
    private final Semaphore mRequestSatelliteEnabledSemaphore = new Semaphore(0);
    private final Object mRequestSatelliteEnabledLock = new Object();
    private List<SatelliteDatagram> mSentSatelliteDatagrams = new ArrayList<>();
    private List<Boolean> mSentIsEmergencyList = new ArrayList<>();
    private final Object mSendDatagramLock = new Object();
    private final Semaphore mListeningEnabledSemaphore = new Semaphore(0);
    private List<Boolean> mListeningEnabledList = new ArrayList<>();
    private final Object mListeningEnabledLock = new Object();
    private final Semaphore mMockPointingUiActivitySemaphore = new Semaphore(0);
    private final MockPointingUiActivityStatusReceiver mMockPointingUiActivityStatusReceiver =
            new MockPointingUiActivityStatusReceiver(mMockPointingUiActivitySemaphore,
                    MockPointingUiActivity.ACTION_MOCK_POINTING_UI_ACTIVITY_STARTED);

    private final Semaphore mMockExternalPointingUiActivitySemaphore = new Semaphore(0);
    private final MockPointingUiActivityStatusReceiver mMockExternalPointingUiActivityStatusReceiver =
            new MockPointingUiActivityStatusReceiver(mMockExternalPointingUiActivitySemaphore,
                    ExternalMockPointingUi.ACTION_MOCK_POINTING_UI_ACTIVITY_STARTED);
    private final boolean mIsSatelliteServicePackageConfigured;
    boolean mIsPointingUiOverridden = false;
    private final Semaphore mSetSatellitePlmnSemaphore = new Semaphore(0);
    private final Semaphore mSetSatelliteEnabledForCarrierSemaphore = new Semaphore(0);
    private final Semaphore mSatelliteEnabledForCarrierStateChangedSemaphore = new Semaphore(0);
    private final Semaphore mSetSatelliteNetworkInfoSemaphore = new Semaphore(0);
    private final Semaphore mEnablePrioritizedNetworkScanSemaphore = new Semaphore(0);
    private final Semaphore mDisablePrioritizedNetworkScanSemaphore = new Semaphore(0);
    @Nullable
    private SatelliteModemEnableRequestAttributes mRequestSatelliteEnabledAttributes = null;

    @NonNull
    private final ILocalSatelliteListener mSatelliteListener =
            new ILocalSatelliteListener.Stub() {
                @Override
                public void onRemoteServiceConnected() {
                    logd("onRemoteServiceConnected");
                    mRemoteServiceConnectedSemaphore.release();
                }

                @Override
                public void onStartSendingSatellitePointingInfo() {
                    logd("onStartSendingSatellitePointingInfo");
                    try {
                        mStartSendingPointingInfoSemaphore.release();
                    } catch (Exception ex) {
                        logd("onStartSendingSatellitePointingInfo: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onStopSendingSatellitePointingInfo() {
                    logd("onStopSendingSatellitePointingInfo");
                    try {
                        mStopSendingPointingInfoSemaphore.release();
                    } catch (Exception ex) {
                        logd("onStopSendingSatellitePointingInfo: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onPollPendingSatelliteDatagrams() {
                    logd("onPollPendingSatelliteDatagrams");
                    try {
                        mPollPendingDatagramsSemaphore.release();
                    } catch (Exception ex) {
                        logd("onPollPendingSatelliteDatagrams: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onSendSatelliteDatagram(
                        SatelliteDatagram datagram, boolean isEmergency) {
                    logd("onSendSatelliteDatagram");
                    synchronized (mSendDatagramLock) {
                        mSentSatelliteDatagrams.add(datagram);
                        mSentIsEmergencyList.add(isEmergency);
                    }
                    try {
                        mSendDatagramsSemaphore.release();
                    } catch (Exception ex) {
                        logd("onSendSatelliteDatagram: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onSatelliteListeningEnabled(boolean enabled) {
                    logd("onSatelliteListeningEnabled: enabled=" + enabled);
                    synchronized (mListeningEnabledLock) {
                        mListeningEnabledList.add(enabled);
                    }
                    try {
                        mListeningEnabledSemaphore.release();
                    } catch (Exception ex) {
                        logd("onSatelliteListeningEnabled: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onSetSatellitePlmn() {
                    logd("onSetSatellitePlmn()");
                    try {
                        mSetSatellitePlmnSemaphore.release();
                    } catch (Exception ex) {
                        logd("onSetSatellitePlmn: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onSetSatelliteEnabledForCarrier() {
                    logd("onSetSatelliteEnabledForCarrier()");
                    try {
                        mSetSatelliteEnabledForCarrierSemaphore.release();
                    } catch (Exception ex) {
                        logd("onSetSatelliteEnabledForCarrier: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onSatelliteEnabledForCarrierStateChanged() {
                    logd("onSatelliteEnabledForCarrierStateChanged()");
                    try {
                        mSatelliteEnabledForCarrierStateChangedSemaphore.release();
                    } catch (Exception ex) {
                        logd("onSatelliteEnabledForCarrierStateChanged: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onRequestSatelliteEnabled(
                        android.telephony.satellite.stub.SatelliteModemEnableRequestAttributes
                                enableAttributes) {
                    mRequestSatelliteEnabledAttributes =
                            fromHalEnableRequestAttributes(enableAttributes);
                    logd(
                            "onRequestSatelliteEnabled: mRequestSatelliteEnabledAttributes="
                                    + mRequestSatelliteEnabledAttributes);
                    try {
                        mRequestSatelliteEnabledSemaphore.release();
                    } catch (Exception ex) {
                        logd("onRequestSatelliteEnabled: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onSetSatelliteNetworkInfo() {
                    logd("onSetSatelliteNetworkInfo()");
                    try {
                        mSetSatelliteNetworkInfoSemaphore.release();
                    } catch (Exception ex) {
                        logd("onSetSatelliteNetworkInfo: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onEnablePrioritizedNetworkScan() {
                    logd("onEnablePrioritizedNetworkScan()");
                    try {
                        mEnablePrioritizedNetworkScanSemaphore.release();
                    } catch (Exception ex) {
                        logd("onEnablePrioritizedNetworkScan: Got exception, ex=" + ex);
                    }
                }

                @Override
                public void onDisablePrioritizedNetworkScan() {
                    logd("onDisablePrioritizedNetworkScan()");
                    try {
                        mDisablePrioritizedNetworkScanSemaphore.release();
                    } catch (Exception ex) {
                        logd("onDisablePrioritizedNetworkScan: Got exception, ex=" + ex);
                    }
                }
            };

    @NonNull
    private final ILocalSatelliteGatewayListener mSatelliteGatewayListener =
            new ILocalSatelliteGatewayListener.Stub() {
                @Override
                public void onRemoteServiceConnected() {
                    logd("ILocalSatelliteGatewayListener: onRemoteServiceConnected");
                    mRemoteGatewayServiceConnectedSemaphore.release();
                }

                @Override
                public void onRemoteServiceDisconnected() {
                    logd("ILocalSatelliteGatewayListener: onRemoteServiceDisconnected");
                    mRemoteGatewayServiceDisconnectedSemaphore.release();
                }
            };

    private class TestSatelliteServiceConnection implements ServiceConnection {
        private final CountDownLatch mLatch;

        TestSatelliteServiceConnection(CountDownLatch latch) {
            mLatch = latch;
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            logd("onServiceConnected");
            mSatelliteService = ((MockSatelliteService.LocalBinder) service).getService();
            mSatelliteService.setLocalSatelliteListener(mSatelliteListener);
            mLatch.countDown();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            logd("onServiceDisconnected");
            mSatelliteService = null;
        }
    }

    private class ExternalSatelliteServiceConnection implements ServiceConnection {
        private final CountDownLatch mLatch;

        ExternalSatelliteServiceConnection(CountDownLatch latch) {
            mLatch = latch;
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            logd("ExternalSatelliteService: onServiceConnected");
            mExternalSatelliteService =
                    IExternalMockSatelliteService.Stub.asInterface(service);
            try {
                mExternalSatelliteService.setExternalSatelliteListener(
                        mExternalSatelliteListener);
                mLatch.countDown();
            } catch (RemoteException ex) {
                loge("ExternalSatelliteService: setExternalSatelliteListener ex=" + ex);
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            logd("ExternalSatelliteService: onServiceDisconnected");
            mExternalSatelliteService = null;
            try {
                mExternalServiceDisconnectedSemaphore.release();
            } catch (Exception ex) {
                loge("ExternalSatelliteService: ex=" + ex);
            }
        }
    }

    private class UidImportanceListener implements ActivityManager.OnUidImportanceListener {
        @Override
        public void onUidImportance(int uid, int importance) {
            if (importance != IMPORTANCE_GONE) return;
            final PackageManager pm = mInstrumentation.getContext().getPackageManager();
            final String[] callerPackages = pm.getPackagesForUid(uid);
            if (callerPackages != null) {
                if (Arrays.stream(callerPackages)
                        .anyMatch(EXTERNAL_POINTING_UI_PACKAGE::contains)) {
                    mStopPointingUiSemaphore.release();
                }
            }
        }
    }

    @NonNull
    private final IExternalSatelliteListener mExternalSatelliteListener =
            new IExternalSatelliteListener.Stub() {
                @Override
                public void onRemoteServiceConnected() {
                    logd("IExternalSatelliteListener: onRemoteServiceConnected");
                    mRemoteServiceConnectedSemaphore.release();
                }
            };

    private class TestSatelliteGatewayServiceConnection implements ServiceConnection {
        private final CountDownLatch mLatch;

        TestSatelliteGatewayServiceConnection(CountDownLatch latch) {
            mLatch = latch;
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            logd("GatewayService: onServiceConnected");
            mSatelliteGatewayService =
                    ((MockSatelliteGatewayService.LocalBinder) service).getService();
            mSatelliteGatewayService.setLocalSatelliteListener(mSatelliteGatewayListener);
            mLatch.countDown();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            logd("GatewayService: onServiceDisconnected");
            mSatelliteGatewayService = null;
        }
    }

    @NonNull
    private final IExternalSatelliteGatewayListener mExternalSatelliteGatewayListener =
            new IExternalSatelliteGatewayListener.Stub() {
                @Override
                public void onRemoteServiceConnected() {
                    logd("IExternalSatelliteGatewayListener: onRemoteServiceConnected");
                    mRemoteGatewayServiceConnectedSemaphore.release();
                }
            };

    private class ExternalSatelliteGatewayServiceConnection implements ServiceConnection {
        private final CountDownLatch mLatch;

        ExternalSatelliteGatewayServiceConnection(CountDownLatch latch) {
            mLatch = latch;
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            logd("ExternalGatewayService: onServiceConnected");
            mExternalSatelliteGatewayService =
                    IExternalMockSatelliteGatewayService.Stub.asInterface(service);
            try {
                mExternalSatelliteGatewayService.setExternalSatelliteGatewayListener(
                        mExternalSatelliteGatewayListener);
                mLatch.countDown();
            } catch (RemoteException ex) {
                loge("ExternalGatewayService: setExternalSatelliteGatewayListener ex=" + ex);
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            logd("ExternalGatewayService: onServiceDisconnected");
            mExternalSatelliteGatewayService = null;
            try {
                mExternalGatewayServiceDisconnectedSemaphore.release();
            } catch (Exception ex) {
                loge("ExternalGatewayService: ex=" + ex);
            }
        }
    }

    MockSatelliteServiceManager(Instrumentation instrumentation) {
        mInstrumentation = instrumentation;
        PACKAGE = mInstrumentation.getContext().getPackageName();
        mIsSatelliteServicePackageConfigured = !TextUtils.isEmpty(getSatelliteServicePackageName());
    }

    boolean connectSatelliteService() {
        logd("connectSatelliteService starting ...");
        if (!setupLocalSatelliteService()) {
            loge("Failed to set up local satellite service");
            return false;
        }

        try {
            if (!setSatelliteServicePackageName(PACKAGE, true)) {
                loge("Failed to set satellite service package name");
                return false;
            }
        } catch (Exception ex) {
            loge("connectSatelliteService: Got exception with setSatelliteServicePackageName "
                    + "ex=" + ex);
            return false;
        }

        // Wait for SatelliteModemInterface connecting to MockSatelliteService.
        return waitForRemoteSatelliteServiceConnected(1);
    }

    boolean connectExternalSatelliteService() {
        logd("connectExternalSatelliteService starting ...");
        if (!setupExternalSatelliteService()) {
            loge("Failed to set up external satellite service");
            return false;
        }

        try {
            if (!setSatelliteServicePackageName(EXTERNAL_SATELLITE_PACKAGE, null)) {
                loge("Failed to set satellite service package name");
                return false;
            }
        } catch (Exception ex) {
            loge("connectExternalSatelliteService: Got exception with "
                    + "setSatelliteServicePackageName, ex=" + ex);
            return false;
        }
        return true;
    }

    boolean setupExternalSatelliteService() {
        logd("setupExternalSatelliteService start");
        if (mExternalSatelliteService != null) {
            logd("setupExternalSatelliteService: external service is already set up");
            return true;
        }
        CountDownLatch latch = new CountDownLatch(1);
        mExternalSatelliteServiceConn = new ExternalSatelliteServiceConnection(latch);
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(EXTERNAL_SATELLITE_PACKAGE,
                ExternalMockSatelliteService.class.getName()));
        mInstrumentation.getContext().bindService(intent, mExternalSatelliteServiceConn,
                Context.BIND_AUTO_CREATE);
        try {
            return latch.await(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            loge("setupExternalSatelliteService: Got InterruptedException e=" + e);
            return false;
        }
    }

    boolean connectSatelliteGatewayService() {
        logd("connectSatelliteGatewayService starting ...");
        if (!setupLocalSatelliteGatewayService()) {
            loge("Failed to set up local satellite gateway service");
            return false;
        }

        try {
            if (!setSatelliteGatewayServicePackageName(PACKAGE)) {
                loge("Failed to set satellite gateway service package name");
                return false;
            }
        } catch (Exception ex) {
            loge("connectSatelliteGatewayService: Got exception with "
                    + "setSatelliteGatewayServicePackageName, ex=" + ex);
            return false;
        }
        return true;
    }

    boolean connectExternalSatelliteGatewayService() {
        logd("connectExternalSatelliteGatewayService starting ...");
        if (!setupExternalSatelliteGatewayService()) {
            loge("Failed to set up external satellite gateway service");
            return false;
        }

        try {
            if (!setSatelliteGatewayServicePackageName(EXTERNAL_SATELLITE_GATEWAY_PACKAGE)) {
                loge("Failed to set satellite gateway service package name");
                return false;
            }
        } catch (Exception ex) {
            loge("connectExternalSatelliteGatewayService: Got exception with "
                    + "setSatelliteGatewayServicePackageName, ex=" + ex);
            return false;
        }
        return true;
    }

    boolean setupExternalSatelliteGatewayService() {
        logd("setupExternalSatelliteGatewayService start");
        if (mExternalSatelliteGatewayService != null) {
            logd("setupExternalSatelliteGatewayService: external service is already set up");
            return true;
        }
        CountDownLatch latch = new CountDownLatch(1);
        mExternalSatelliteGatewayServiceConn = new ExternalSatelliteGatewayServiceConnection(latch);
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(EXTERNAL_SATELLITE_GATEWAY_PACKAGE,
                ExternalMockSatelliteGatewayService.class.getName()));
        mInstrumentation.getContext().bindService(intent, mExternalSatelliteGatewayServiceConn,
                Context.BIND_AUTO_CREATE);
        try {
            return latch.await(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            loge("setupExternalSatelliteGatewayService: Got InterruptedException e=" + e);
            return false;
        }
    }

    boolean restoreSatelliteServicePackageName() {
        logd("restoreSatelliteServicePackageName");
        if (mSatelliteServiceConn != null) {
            mInstrumentation.getContext().unbindService(mSatelliteServiceConn);
        }
        mSatelliteServiceConn = null;
        mSatelliteService = null;
        try {
            if (!setSatelliteServicePackageName(null, null)) {
                loge("Failed to restore satellite service package name");
                return false;
            }
        } catch (Exception ex) {
            loge("restoreSatelliteServicePackageName: Got exception with "
                    + "setSatelliteServicePackageName ex=" + ex);
            return false;
        }
        return true;
    }

    boolean restoreSatelliteGatewayServicePackageName() {
        logd("restoreSatelliteGatewayServicePackageName");
        if (mSatelliteGatewayServiceConn != null) {
            mInstrumentation.getContext().unbindService(mSatelliteGatewayServiceConn);
        }
        mSatelliteGatewayServiceConn = null;
        mSatelliteGatewayService = null;
        try {
            if (!setSatelliteGatewayServicePackageName(null)) {
                loge("Failed to restore satellite gateway service package name");
                return false;
            }
        } catch (Exception ex) {
            loge("restoreSatelliteGatewayServicePackageName: Got exception with "
                    + "setSatelliteGatewayServicePackageName ex=" + ex);
            return false;
        }
        return true;
    }

    boolean overrideSatellitePointingUiClassName() {
        logd("overrideSatellitePointingUiClassName");
        try {
            if (!setSatellitePointingUiClassName(
                    PACKAGE, MockPointingUiActivity.class.getName())) {
                loge("Failed to override satellite pointing UI package and class names");
                return false;
            }
        } catch (Exception ex) {
            loge("overrideSatellitePointingUiClassName: Got exception with "
                    + "setSatellitePointingUiClassName ex=" + ex);
            return false;
        }
        registerForMockPointingUiActivityStatus();
        mIsPointingUiOverridden = true;
        return true;
    }

    boolean overrideExternalSatellitePointingUiClassName() {
        logd("overrideExternalSatellitePointingUiClassName");
        try {
            mActivityManager = mInstrumentation.getContext()
                    .getSystemService(ActivityManager.class);
            mActivityManager.addOnUidImportanceListener(mUidImportanceListener, IMPORTANCE_GONE);
            if (!setSatellitePointingUiClassName(
                    EXTERNAL_POINTING_UI_PACKAGE, ExternalMockPointingUi.class.getName())) {
                loge("Failed to override external satellite pointing UI package and class names");
                return false;
            }
        } catch (Exception ex) {
            loge("overrideExternalSatellitePointingUiClassName: Got exception with "
                    + "setSatellitePointingUiClassName ex=" + ex);
            return false;
        }
        registerForExternalMockPointingUiActivityStatus();
        mIsPointingUiOverridden = true;
        return true;
    }

    boolean restoreSatellitePointingUiClassName() {
        logd("restoreSatellitePointingUiClassName");
        if (!mIsPointingUiOverridden) {
            return true;
        }
        try {
            if (!setSatellitePointingUiClassName(null, null)) {
                loge("Failed to restore satellite pointing UI package and class names");
                return false;
            }
        } catch (Exception ex) {
            loge("restoreSatellitePointingUiClassName: Got exception with "
                    + "setSatellitePointingUiClassName ex=" + ex);
            return false;
        }
        unregisterForExternalMockPointingUiActivityStatus();
        unregisterForMockPointingUiActivityStatus();
        mIsPointingUiOverridden = false;
        return true;
    }

    boolean isSatelliteServicePackageConfigured() {
        return mIsSatelliteServicePackageConfigured;
    }

    Boolean getSentIsEmergency(int index) {
        synchronized (mSendDatagramLock) {
            if (index >= mSentIsEmergencyList.size()) return null;
            return mSentIsEmergencyList.get(index);
        }
    }

    SatelliteDatagram getSentSatelliteDatagram(int index) {
        synchronized (mSendDatagramLock) {
            if (index >= mSentSatelliteDatagrams.size()) return null;
            return mSentSatelliteDatagrams.get(index);
        }
    }

    void clearSentSatelliteDatagramInfo() {
        synchronized (mSendDatagramLock) {
            mSentSatelliteDatagrams.clear();
            mSentIsEmergencyList.clear();
            mSendDatagramsSemaphore.drainPermits();
        }
    }

    void clearRequestSatelliteEnabledPermits() {
        synchronized (mRequestSatelliteEnabledLock) {
            mRequestSatelliteEnabledSemaphore.drainPermits();
        }
    }

    int getTotalCountOfSentSatelliteDatagrams() {
        synchronized (mSendDatagramLock) {
            return mSentSatelliteDatagrams.size();
        }
    }

    Boolean getListeningEnabled(int index) {
        synchronized (mListeningEnabledLock) {
            if (index >= mListeningEnabledList.size()) return null;
            return mListeningEnabledList.get(index);
        }
    }

    int getTotalCountOfListeningEnabledList() {
        synchronized (mListeningEnabledLock) {
            return mListeningEnabledList.size();
        }
    }

    void clearListeningEnabledList() {
        synchronized (mListeningEnabledLock) {
            mListeningEnabledList.clear();
            mListeningEnabledSemaphore.drainPermits();
        }
    }

    void clearMockPointingUiActivityStatusChanges() {
        mMockPointingUiActivitySemaphore.drainPermits();
    }

    void clearExternalMockPointingUiActivityStatusChanges() {
        mMockExternalPointingUiActivitySemaphore.drainPermits();
    }

    void clearRemoteGatewayServiceConnectedStatusChanges() {
        mRemoteGatewayServiceConnectedSemaphore.drainPermits();
    }

    void clearRemoteGatewayServiceDisconnectedStatusChanges() {
        mRemoteGatewayServiceDisconnectedSemaphore.drainPermits();
    }

    void clearStopPointingUiActivity() {
        mStopPointingUiSemaphore.drainPermits();
    }

    boolean waitForEventOnStartSendingSatellitePointingInfo(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mStartSendingPointingInfoSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onStartSendingSatellitePointingInfo");
                    return false;
                }
            } catch (Exception ex) {
                loge("onStartSendingSatellitePointingInfo: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForEventOnStopSendingSatellitePointingInfo(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mStopSendingPointingInfoSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onStopSendingSatellitePointingInfo");
                    return false;
                }
            } catch (Exception ex) {
                loge("onStopSendingSatellitePointingInfo: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForEventOnPollPendingSatelliteDatagrams(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mPollPendingDatagramsSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onPollPendingSatelliteDatagrams");
                    return false;
                }
            } catch (Exception ex) {
                loge("onPollPendingSatelliteDatagrams: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    void clearPollPendingDatagramPermits() {
        mPollPendingDatagramsSemaphore.drainPermits();
    }

    boolean waitForEventOnSendSatelliteDatagram(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mSendDatagramsSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onSendSatelliteDatagram");
                    return false;
                }
            } catch (Exception ex) {
                loge("onSendSatelliteDatagram: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForEventOnRequestSatelliteEnabled(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mRequestSatelliteEnabledSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive OnRequestSatelliteEnabled");
                    return false;
                }
            } catch (Exception ex) {
                loge("OnRequestSatelliteEnabled: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForEventOnSetSatelliteNetworkInfo(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mSetSatelliteNetworkInfoSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onSetSatelliteNetworkInfo");
                    return false;
                }
            } catch (Exception ex) {
                loge("onSetSatelliteNetworkInfo: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForEventOnEnablePrioritizedNetworkScan(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mEnablePrioritizedNetworkScanSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onEnablePrioritizedNetworkScan");
                    return false;
                }
            } catch (Exception ex) {
                loge("onEnablePrioritizedNetworkScan: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForEventOnDisablePrioritizedNetworkScan(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mDisablePrioritizedNetworkScanSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onDisablePrioritizedNetworkScan");
                    return false;
                }
            } catch (Exception ex) {
                loge("onDisablePrioritizedNetworkScan: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    SatelliteModemEnableRequestAttributes getRequestSatelliteEnabledAttributes() {
        return mRequestSatelliteEnabledAttributes;
    }

    boolean waitForEventOnSatelliteListeningEnabled(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mListeningEnabledSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onSatelliteListeningEnabled");
                    return false;
                }
            } catch (Exception ex) {
                loge("onSatelliteListeningEnabled: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForRemoteSatelliteServiceConnected(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mRemoteServiceConnectedSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive RemoteSatelliteServiceConnected");
                    return false;
                }
            } catch (Exception ex) {
                loge("RemoteSatelliteServiceConnected: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForRemoteSatelliteGatewayServiceConnected(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mRemoteGatewayServiceConnectedSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive RemoteSatelliteGatewayServiceConnected");
                    return false;
                }
            } catch (Exception ex) {
                loge("RemoteSatelliteGatewayServiceConnected: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForRemoteSatelliteGatewayServiceDisconnected(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mRemoteGatewayServiceDisconnectedSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive RemoteGatewayServiceDisconnected");
                    return false;
                }
            } catch (Exception ex) {
                loge("RemoteGatewayServiceDisconnected: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForExternalSatelliteServiceDisconnected(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mExternalServiceDisconnectedSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive ExternalServiceDisconnected");
                    return false;
                }
            } catch (Exception ex) {
                loge("ExternalServiceDisconnected: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForExternalSatelliteGatewayServiceDisconnected(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mExternalGatewayServiceDisconnectedSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive ExternalGatewayServiceDisconnected");
                    return false;
                }
            } catch (Exception ex) {
                loge("ExternalGatewayServiceDisconnected: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForEventMockPointingUiActivityStarted(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mMockPointingUiActivitySemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive MockPointingUiActivityStarted");
                    return false;
                }
            } catch (Exception ex) {
                loge("MockPointingUiActivityStarted: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForEventMockExternalPointingUiActivityStarted(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mMockExternalPointingUiActivitySemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive MockExternalPointingUiActivityStarted");
                    return false;
                }
            } catch (Exception ex) {
                loge("MockExternalPointingUiActivityStarted: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForEventMockPointingUiActivityStopped(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mStopPointingUiSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive StopPointingUiSemaphore");
                    return false;
                }
            } catch (Exception ex) {
                loge("StopPointingUiSemaphore: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    boolean waitForEventOnSetSatellitePlmn(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mSetSatellitePlmnSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onSetSatellitePlmn");
                    return false;
                }
            } catch (Exception ex) {
                loge("onSetSatellitePlmn: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    void clearEventOnSetSatellitePlmn() {
        mSetSatellitePlmnSemaphore.drainPermits();
    }

    boolean waitForEventOnSetSatelliteEnabledForCarrier(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mSetSatelliteEnabledForCarrierSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onSetSatelliteEnabledForCarrier");
                    return false;
                }
            } catch (Exception ex) {
                loge("onSetSatelliteEnabledForCarrier: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    void clearEventOnSetSatelliteEnabledForCarrier() {
        mSetSatelliteEnabledForCarrierSemaphore.drainPermits();
    }

    boolean waitForEventOnSatelliteEnabledForCarrierStateChanged(int expectedNumberOfEvents) {
        for (int i = 0; i < expectedNumberOfEvents; i++) {
            try {
                if (!mSatelliteEnabledForCarrierStateChangedSemaphore.tryAcquire(
                        TIMEOUT, TimeUnit.MILLISECONDS)) {
                    loge("Timeout to receive onSatelliteEnabledForCarrierStateChanged");
                    return false;
                }
            } catch (Exception ex) {
                loge("onSatelliteEnabledForCarrierStateChanged: Got exception=" + ex);
                return false;
            }
        }
        return true;
    }

    void clearEventOnSatelliteEnabledForCarrierStateChanged() {
        mSatelliteEnabledForCarrierStateChangedSemaphore.drainPermits();
    }

    void setErrorCode(int errorCode) {
        logd("setErrorCode: errorCode=" + errorCode);
        if (mSatelliteService == null) {
            loge("setErrorCode: mSatelliteService is null");
            return;
        }
        mSatelliteService.setErrorCode(errorCode);
    }

    void setEnableCellularScanningErrorCode(int errorCode) {
        logd("setEnableCellularScanningErrorCode: errorCode=" + errorCode);
        if (mSatelliteService == null) {
            loge("setEnableCellularScanningErrorCode: mSatelliteService is null");
            return;
        }
        mSatelliteService.setEnableCellularScanningErrorCode(errorCode);
    }

    void setSupportedRadioTechnologies(@NonNull int[] supportedRadioTechnologies) {
        logd("setSupportedRadioTechnologies: " + supportedRadioTechnologies[0]);
        if (mSatelliteService == null) {
            loge("setSupportedRadioTechnologies: mSatelliteService is null");
            return;
        }
        mSatelliteService.setSupportedRadioTechnologies(supportedRadioTechnologies);
    }

    void setSatelliteSupport(boolean supported) {
        logd("setSatelliteSupport: supported=" + supported);
        if (mSatelliteService == null) {
            loge("setErrorCode: mSatelliteService is null");
            return;
        }
        mSatelliteService.setSatelliteSupport(supported);
    }

    public void setShouldRespondTelephony(boolean shouldRespondTelephony) {
        logd("setShouldRespondTelephony: shouldRespondTelephony=" + shouldRespondTelephony);
        if (mSatelliteService == null) {
            loge("setShouldRespondTelephony: mSatelliteService is null");
            return;
        }
        mSatelliteService.setShouldRespondTelephony(shouldRespondTelephony);
    }

    public void setShouldRespondEnableRequest(boolean shouldRespond) {
        logd("setShouldRespondEnableRequest: shouldRespond=" + shouldRespond);
        if (mSatelliteService == null) {
            loge("setShouldRespondEnableRequest: mSatelliteService is null");
            return;
        }
        mSatelliteService.setShouldRespondEnableRequest(shouldRespond);
    }

    void setNtnSignalStrength(
            android.telephony.satellite.stub.NtnSignalStrength ntnSignalStrength) {
        if (mSatelliteService == null) {
            loge("setNtnSignalStrength: mSatelliteService is null");
            return;
        }
        mSatelliteService.setNtnSignalStrength(ntnSignalStrength);
    }

    void sendOnSatelliteDatagramReceived(SatelliteDatagram datagram, int pendingCount) {
        logd("sendOnSatelliteDatagramReceived");
        if (mSatelliteService == null) {
            loge("setErrorCode: mSatelliteService is null");
            return;
        }
        mSatelliteService.sendOnSatelliteDatagramReceived(datagram, pendingCount);
    }

    void sendOnPendingDatagrams() {
        logd("sendOnPendingDatagrams");
        if (mSatelliteService == null) {
            loge("setErrorCode: mSatelliteService is null");
            return;
        }
        mSatelliteService.sendOnPendingDatagrams();
    }

    void sendOnSatellitePositionChanged(PointingInfo pointingInfo) {
        logd("sendOnSatellitePositionChanged");
        mSatelliteService.sendOnSatellitePositionChanged(pointingInfo);
    }

    void sendOnSatelliteModemStateChanged(int modemState) {
        logd("sendOnSatelliteModemStateChanged: " + modemState);
        if (mSatelliteService == null) {
            loge("sendOnSatelliteModemStateChanged: mSatelliteService is null");
            return;
        }
        mSatelliteService.sendOnSatelliteModemStateChanged(modemState);
    }

    void sendOnNtnSignalStrengthChanged(
            android.telephony.satellite.stub.NtnSignalStrength ntnSignalStrength) {
        logd("sendOnNtnSignalStrengthChanged: " + ntnSignalStrength.signalStrengthLevel);
        if (mSatelliteService == null) {
            loge("sendOnNtnSignalStrengthChanged: mSatelliteService is null");
            return;
        }
        mSatelliteService.sendOnNtnSignalStrengthChanged(ntnSignalStrength);
    }

    void sendOnSatelliteCapabilitiesChanged(
            android.telephony.satellite.stub.SatelliteCapabilities satelliteCapabilities) {
        logd("sendOnSatelliteCapabilitiesChanged: " + satelliteCapabilities);
        if (mSatelliteService == null) {
            loge("sendOnSatelliteCapabilitiesChanged: mSatelliteService is null");
            return;
        }
        mSatelliteService.sendOnSatelliteCapabilitiesChanged(satelliteCapabilities);
    }

    void sendOnSatelliteSupportedStateChanged(boolean supported) {
        logd("sendOnSatelliteSupportedStateChanged: " + supported);
        if (mSatelliteService == null) {
            loge("sendOnSatelliteSupportedStateChanged: mSatelliteService is null");
            return;
        }
        mSatelliteService.sendOnSatelliteSupportedStateChanged(supported);
    }

    boolean setSatelliteListeningTimeoutDuration(long timeoutMillis) {
        try {
            String result =
                    TelephonyUtils.executeShellCommand(mInstrumentation,
                            SET_SATELLITE_LISTENING_TIMEOUT_DURATION_CMD + timeoutMillis);
            logd("setSatelliteListeningTimeoutDuration: result = " + result);
            return "true".equals(result);
        } catch (Exception e) {
            loge("setSatelliteListeningTimeoutDuration: e=" + e);
            return false;
        }
    }

    boolean setSatelliteIgnoreCellularServiceState(boolean enabled) {
        try {
            String result =
                    TelephonyUtils.executeShellCommand(mInstrumentation,
                            SET_SATELLITE_IGNORE_CELLULAR_SERVICE_STATE_CMD + enabled);
            logd("setSatelliteIgnoreCellularServiceState: result = " + result);
            return "true".equals(result);
        } catch (Exception e) {
            loge("setSatelliteIgnoreCellularServiceState: e=" + e);
            return false;
        }
    }

    boolean setDatagramControllerTimeoutDuration(
            boolean reset, int timeoutType, long timeoutMillis) {
        StringBuilder command = new StringBuilder();
        command.append(SET_DATAGRAM_CONTROLLER_TIMEOUT_DURATION_CMD);
        if (reset) {
            command.append("-r");
        }
        command.append(" -t " + timeoutType);
        command.append(" -d " + timeoutMillis);

        try {
            String result =
                    TelephonyUtils.executeShellCommand(mInstrumentation, command.toString());
            logd("setDatagramControllerTimeoutDuration: result = " + result);
            return "true".equals(result);
        } catch (Exception e) {
            loge("setDatagramControllerTimeoutDuration: e=" + e);
            return false;
        }
    }

    boolean setDatagramControllerBooleanConfig(
            boolean reset, int booleanType, boolean enable) {
        StringBuilder command = new StringBuilder();
        command.append(SET_DATAGRAM_CONTROLLER_BOOLEAN_CONFIG_CMD);
        if (reset) {
            command.append("-r");
        }
        command.append(" -t " + booleanType);
        command.append(" -d " + enable);

        try {
            String result =
                    TelephonyUtils.executeShellCommand(mInstrumentation, command.toString());
            logd("setDatagramControllerBooleanConfig: result = " + result);
            return "true".equals(result);
        } catch (Exception e) {
            loge("setDatagramControllerBooleanConfig: e=" + e);
            return false;
        }
    }

    boolean setSatelliteControllerTimeoutDuration(
            boolean reset, int timeoutType, long timeoutMillis) {
        StringBuilder command = new StringBuilder();
        command.append(SET_SATELLITE_CONTROLLER_TIMEOUT_DURATION_CMD);
        if (reset) {
            command.append("-r");
        }
        command.append(" -t " + timeoutType);
        command.append(" -d " + timeoutMillis);

        try {
            String result =
                    TelephonyUtils.executeShellCommand(mInstrumentation, command.toString());
            logd("setSatelliteControllerTimeoutDuration: result = " + result);
            return "true".equals(result);
        } catch (Exception e) {
            loge("setSatelliteControllerTimeoutDuration: e=" + e);
            return false;
        }
    }

    boolean setShouldSendDatagramToModemInDemoMode(boolean shouldSendToDemoMode) {
        try {
            String result = TelephonyUtils.executeShellCommand(mInstrumentation,
                    SET_SHOULD_SEND_DATAGRAM_TO_MODEM_IN_DEMO_MODE
                            + (shouldSendToDemoMode ? "true" : "false"));
            logd("setShouldSendDatagramToModemInDemoMode(" + shouldSendToDemoMode + "): result = "
                    + result);
            return true;
        } catch (Exception e) {
            loge("setShouldSendDatagramToModemInDemoMode: e=" + e);
            return false;
        }
    }

    void setWaitToSend(boolean wait) {
        logd("setWaitToSend: wait= " + wait);
        if (mSatelliteService == null) {
            loge("setWaitToSend: mSatelliteService is null");
            return;
        }
        mSatelliteService.setWaitToSend(wait);
    }

    boolean sendSavedDatagram() {
        logd("sendSavedDatagram");
        if (mSatelliteService == null) {
            loge("sendSavedDatagram: mSatelliteService is null");
            return false;
        }
        return mSatelliteService.sendSavedDatagram();
    }

    boolean respondToRequestSatelliteEnabled(boolean isEnabled, int modemState) {
        logd("respondToRequestSatelliteEnabled, isEnabled=" + isEnabled
                + ", modemState=" + modemState);
        if (mSatelliteService == null) {
            loge("respondToRequestSatelliteEnabled: mSatelliteService is null");
            return false;
        }
        return mSatelliteService.respondToRequestSatelliteEnabled(isEnabled, modemState);
    }

    void clearSatelliteEnableRequestQueues() {
        logd("clearSatelliteEnableRequestQueues");
        if (mSatelliteService == null) {
            loge("clearSatelliteEnableRequestQueues: mSatelliteService is null");
            return;
        }
        mSatelliteService.clearSatelliteEnableRequestQueues();
    }

    boolean stopExternalSatelliteService() {
        logd("stopExternalSatelliteService");
        try {
            TelephonyUtils.executeShellCommand(mInstrumentation,
                    "am crash " + EXTERNAL_SATELLITE_PACKAGE);
            return true;
        } catch (Exception ex) {
            loge("stopExternalSatelliteService: ex=" + ex);
            return false;
        }
    }

    boolean stopExternalSatelliteGatewayService() {
        logd("stopExternalSatelliteGatewayService");
        try {
            TelephonyUtils.executeShellCommand(mInstrumentation,
                    "am crash " + EXTERNAL_SATELLITE_GATEWAY_PACKAGE);
            return true;
        } catch (Exception ex) {
            loge("stopExternalSatelliteGatewayService: ex=" + ex);
            return false;
        }
    }

    void resetSatelliteService() {
        mSatelliteService = null;
    }

    boolean stopExternalMockPointingUi() {
        logd("stopExternalMockPointingUi");
        try {
            TelephonyUtils.executeShellCommand(mInstrumentation,
                    "am crash " + EXTERNAL_POINTING_UI_PACKAGE);
            return true;
        } catch (Exception ex) {
            loge("stopExternalMockPointingUi: ex=" + ex);
            return false;
        }
    }

    @Nullable
    List<String> getCarrierPlmnList() {
        if (mSatelliteService == null) {
            loge("getCarrierPlmnList: mSatelliteService is null");
            return null;
        }
        return mSatelliteService.getCarrierPlmnList();
    }

    @Nullable
    List<String> getAllSatellitePlmnList() {
        if (mSatelliteService == null) {
            loge("getAllSatellitePlmnList: mSatelliteService is null");
            return null;
        }
        return mSatelliteService.getAllSatellitePlmnList();
    }

    @Nullable
    Boolean getIsSatelliteEnabledForCarrier() {
        if (mSatelliteService == null) {
            loge("getIsSatelliteEnabledForCarrier: mSatelliteService is null");
            return null;
        }
        return mSatelliteService.getIsSatelliteEnabledForCarrier();
    }

    void clearSatelliteEnabledForCarrier() {
        if (mSatelliteService == null) {
            loge("clearSatelliteEnabledForCarrier: mSatelliteService is null");
            return;
        }
        mSatelliteService.clearSatelliteEnabledForCarrier();
    }

    @NonNull
    List<String> getPlmnListFromOverlayConfig() {
        String[] plmnArr = readStringArrayFromOverlayConfig("config_satellite_providers");
        return Arrays.stream(plmnArr).toList();
    }

    @Nullable
    Boolean getIsEmergency() {
        if (mSatelliteService == null) {
            loge("getIsEmergency: mSatelliteService is null");
            return null;
        }
        return mSatelliteService.getIsEmergency();
    }

    @Nullable
    public List<SystemSelectionSpecifier> getSystemSelectionChannels() {
        if (mSatelliteService == null) {
            loge("getSystemSelectionChannels: mSatelliteService is null");
            return null;
        }
        List<SystemSelectionSpecifier> converted = new ArrayList<>();
        List<android.telephony.satellite.stub.SystemSelectionSpecifier>
                halSystemSelectionSpecifierList = mSatelliteService.getSystemSelectionChannels();

        if (!halSystemSelectionSpecifierList.isEmpty()) {
            for (android.telephony.satellite.stub.SystemSelectionSpecifier
                    systemSelectionSpecifier : halSystemSelectionSpecifierList) {
                converted.add(
                        covertSystemSelectionSpecifierFromHALFormat(systemSelectionSpecifier));
            }
        }

        return converted;
    }

    private SystemSelectionSpecifier covertSystemSelectionSpecifierFromHALFormat(
            android.telephony.satellite.stub.SystemSelectionSpecifier systemSelectionSpecifier) {
        String mccmnc = systemSelectionSpecifier.mMccMnc;

        IntArray bands = new IntArray(systemSelectionSpecifier.mBands.length);
        bands.addAll(systemSelectionSpecifier.mBands);

        IntArray earfcns = new IntArray(systemSelectionSpecifier.mEarfcs.length);
        earfcns.addAll(systemSelectionSpecifier.mEarfcs);

        SatelliteInfo[] satelliteInfoArray =
                new SatelliteInfo[systemSelectionSpecifier.satelliteInfos.length];
        android.telephony.satellite.stub.SatelliteInfo[] halSatelliteInfos =
                systemSelectionSpecifier.satelliteInfos;
        for (int i = 0; i < halSatelliteInfos.length; i++) {
            android.telephony.satellite.stub.SatelliteInfo halSatelliteInfo = halSatelliteInfos[i];

            long mostSigBits = halSatelliteInfo.id.mostSigBits;
            long leastSigBits = halSatelliteInfo.id.leastSigBits;
            UUID uuid = new UUID(mostSigBits, leastSigBits);

            SatellitePosition satellitePosition;
            double longitudeDegree = halSatelliteInfo.position.longitudeDegree;
            double altitudeDegree = halSatelliteInfo.position.altitudeKm;
            if (longitudeDegree == 0 && altitudeDegree == 0) {
                satellitePosition = null;
            } else {
                satellitePosition = new SatellitePosition(longitudeDegree, altitudeDegree);
            }

            List<Integer> bandList = Arrays.stream(halSatelliteInfo.bands).boxed().collect(
                    Collectors.toList());

            List<EarfcnRange> earfcnRangeList = new ArrayList<>();
            for (int j = 0; j < halSatelliteInfo.earfcnRanges.length; j++) {
                int startEarfcn = halSatelliteInfo.earfcnRanges[j].startEarfcn;
                int endEarfcn = halSatelliteInfo.earfcnRanges[j].endEarfcn;
                earfcnRangeList.add(new EarfcnRange(startEarfcn, endEarfcn));
            }

            satelliteInfoArray[i] = new SatelliteInfo(uuid, satellitePosition, bandList,
                    earfcnRangeList);
        }

        IntArray tagIds = new IntArray(systemSelectionSpecifier.tagIds.length);
        tagIds.addAll(systemSelectionSpecifier.tagIds);

        String iccId = systemSelectionSpecifier.mIccId;
        String[] mccMncs = new String[0];
        if (systemSelectionSpecifier.mMccMncs != null) {
            mccMncs = new String[systemSelectionSpecifier.mMccMncs.length];
            for (int i = 0; i < systemSelectionSpecifier.mMccMncs.length; i++) {
                mccMncs[i] = systemSelectionSpecifier.mMccMncs[i];
            }
        }

        return new SystemSelectionSpecifier(
                mccmnc, bands, earfcns, satelliteInfoArray, tagIds, iccId, mccMncs);
    }

    /** Set telephony country codes */
    boolean setCountryCodes(boolean reset, @Nullable String currentNetworkCountryCodes,
            @Nullable String cachedNetworkCountryCodes, @Nullable String locationCountryCode,
            long locationCountryCodeTimestampNanos) {
        logd("setCountryCodes: reset= " + reset + ", currentNetworkCountryCodes="
                + currentNetworkCountryCodes + ", cachedNetworkCountryCodes="
                + cachedNetworkCountryCodes + ", locationCountryCode=" + locationCountryCode
                + ", locationCountryCodeTimestampNanos=" + locationCountryCodeTimestampNanos);
        try {
            StringBuilder command = new StringBuilder();
            command.append(SET_COUNTRY_CODES);
            if (reset) {
                command.append(" -r");
            }
            if (!TextUtils.isEmpty(currentNetworkCountryCodes)) {
                command.append(" -n ");
                command.append(currentNetworkCountryCodes);
            }
            if (!TextUtils.isEmpty(cachedNetworkCountryCodes)) {
                command.append(" -c ");
                command.append(cachedNetworkCountryCodes);
            }
            if (!TextUtils.isEmpty(locationCountryCode)) {
                command.append(" -l ");
                command.append(locationCountryCode);
                command.append(" -t ");
                command.append(locationCountryCodeTimestampNanos);
            }
            TelephonyUtils.executeShellCommand(mInstrumentation, command.toString());
            return true;
        } catch (Exception ex) {
            loge("setCountryCodes: ex= " + ex);
            return false;
        }
    }

    /** Set overlay configs for satellite access controller */
    boolean setSatelliteAccessControlOverlayConfigs(boolean reset, boolean isAllowed,
            @Nullable String s2CellFile, long locationFreshDurationNanos,
            @Nullable String satelliteCountryCodes,
            @Nullable String satelliteAccessConfigurationFile) {
        logd("setSatelliteAccessControlOverlayConfigs");
        try {
            StringBuilder command = new StringBuilder();
            command.append(SET_SATELLITE_ACCESS_CONTROL_OVERLAY_CONFIGS);
            if (reset) {
                command.append(" -r");
            } else {
                if (isAllowed) {
                    command.append(" -a");
                }
                if (!TextUtils.isEmpty(s2CellFile)) {
                    command.append(" -f ");
                    command.append(s2CellFile);
                }
                command.append(" -d ");
                command.append(locationFreshDurationNanos);
                if (!TextUtils.isEmpty(satelliteCountryCodes)) {
                    command.append(" -c ");
                    command.append(satelliteCountryCodes);
                }
                if (!TextUtils.isEmpty(satelliteAccessConfigurationFile)) {
                    command.append(" -g ");
                    command.append(satelliteAccessConfigurationFile);
                }
            }
            logd("command=" + command);
            TelephonyUtils.executeShellCommand(mInstrumentation, command.toString());
            return true;
        } catch (Exception ex) {
            loge("setSatelliteAccessControlOverlayConfigs: ex= " + ex);
            return false;
        }
    }

    boolean overrideConfigDataVersion(boolean reset, int version) {
        logd("overrideConfigDataVersion: reset=" + reset + ", version=" + version);
        try {
            StringBuilder command = new StringBuilder();
            command.append(OVERRIDE_CONFIG_DATA_VERSION);
            if (reset) {
                command.append(" -r");
            } else {
                command.append(" -v ");
                command.append(version);
            }
            logd("command=" + command);
            TelephonyUtils.executeShellCommand(mInstrumentation, command.toString());
            return true;
        } catch (Exception ex) {
            loge("overrideConfigDataVersion: ex= " + ex);
            return false;
        }
    }

    boolean updateTelephonyConfig(@NonNull String contentUrl, @NonNull String metaDataUrl) {
        logd("updateTelephonyConfig");
        try {
            StringBuilder commandStringBuilder = new StringBuilder();
            commandStringBuilder.append("am broadcast -a ");
            commandStringBuilder.append(UPDATE_TELEPHONY_CONFIG_INTENT);
            commandStringBuilder.append(" --es CONTENT_URL ");
            commandStringBuilder.append(contentUrl);
            commandStringBuilder.append(" --es METADATA_URL ");
            commandStringBuilder.append(metaDataUrl);
            commandStringBuilder.append(" -p ");
            commandStringBuilder.append(CONFIG_UPDATER_PACKAGE);
            TelephonyUtils.executeShellCommand(mInstrumentation, commandStringBuilder.toString());
            logd("updateTelephonyConfig: " + commandStringBuilder.toString());
            return true;
        } catch (Exception ex) {
            loge("updateTelephonyConfig: ex=" + ex);
            return false;
        }
    }

    @NonNull
    public String[] readStringArrayFromOverlayConfig(@NonNull String resourceName) {
        String[] strArray = null;
        try {
            strArray = mInstrumentation.getContext().getResources().getStringArray(
                    Resources.getSystem().getIdentifier(resourceName, "array", "android"));
        } catch (Resources.NotFoundException ex) {
            loge("readStringArrayFromOverlayConfig: resourceName = "
                    + resourceName + ", ex = " + ex);
        }
        if (strArray == null) {
            strArray = new String[0];
        }
        return strArray;
    }

    @Nullable
    public String readStringFromOverlayConfig(@NonNull String resourceName) {
        String str = null;
        try {
            str = mInstrumentation.getContext().getResources().getString(
                    Resources.getSystem().getIdentifier(resourceName, "string", "android"));
        } catch (Resources.NotFoundException ex) {
            loge("readStringFromOverlayConfig: resourceName = "
                    + resourceName + ", ex = " + ex);
        }
        return str;
    }

    private boolean setupLocalSatelliteService() {
        if (mSatelliteService != null) {
            logd("setupLocalSatelliteService: local service is already set up");
            return true;
        }
        CountDownLatch latch = new CountDownLatch(1);
        mSatelliteServiceConn = new TestSatelliteServiceConnection(latch);
        mInstrumentation.getContext().bindService(new Intent(mInstrumentation.getContext(),
                MockSatelliteService.class), mSatelliteServiceConn, Context.BIND_AUTO_CREATE);
        try {
            return latch.await(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            loge("setupLocalSatelliteService: Got InterruptedException e=" + e);
            return false;
        }
    }

    private boolean setupLocalSatelliteGatewayService() {
        if (mSatelliteGatewayService != null) {
            logd("setupLocalSatelliteGatewayService: local service is already set up");
            return true;
        }
        CountDownLatch latch = new CountDownLatch(1);
        mSatelliteGatewayServiceConn = new TestSatelliteGatewayServiceConnection(latch);
        mInstrumentation
                .getContext()
                .bindService(
                        new Intent(
                                mInstrumentation.getContext(), MockSatelliteGatewayService.class),
                        mSatelliteGatewayServiceConn,
                        Context.BIND_AUTO_CREATE);
        try {
            return latch.await(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            loge("setupLocalSatelliteGatewayService: Got InterruptedException e=" + e);
            return false;
        }
    }

    private boolean setSatelliteServicePackageName(@Nullable String packageName,
            @Nullable Boolean provisioned) {
        String option = packageName;

        if (provisioned != null) {
            option = option + " -p " + (provisioned ? "true" : "false");
        }

        try {
            TelephonyUtils.executeShellCommand(mInstrumentation,
                    SET_SATELLITE_SERVICE_PACKAGE_NAME_CMD + option);
            return true;
        } catch (Exception ex) {
            loge("setSatelliteServicePackageName: ex= " + ex);
            return false;
        }
    }

    private boolean setSatelliteGatewayServicePackageName(
            @Nullable String packageName) throws Exception {
        try {
            TelephonyUtils.executeShellCommand(mInstrumentation,
                    SET_SATELLITE_GATEWAY_SERVICE_PACKAGE_NAME_CMD + packageName);
            return true;
        } catch (Exception ex) {
            loge("setSatelliteGatewayServicePackageName: ex=" + ex);
            return false;
        }
    }

    private boolean setSatellitePointingUiClassName(
            @Nullable String packageName, @Nullable String className) {
        try {
            TelephonyUtils.executeShellCommand(mInstrumentation,
                    SET_SATELLITE_POINTING_UI_CLASS_NAME_CMD + " -p " + packageName
                            + " -c " + className);
            return true;
        } catch (Exception ex) {
            loge("setSatellitePointingUiClassName: ex = " + ex);
            return false;
        }
    }

    boolean setIsSatelliteCommunicationAllowedForCurrentLocationCache(String state) {
        try {
            String result = TelephonyUtils.executeShellCommand(mInstrumentation,
                    SET_IS_SATELLITE_COMMUNICATION_ALLOWED_FOR_CURRENT_LOCATION_CACHE
                            + state);
            logd("setIsSatelliteCommunicationAllowedForCurrentLocationCache(" + state
                    + "): result = " + result);
            return true;
        } catch (Exception e) {
            loge("setIsSatelliteCommunicationAllowedForCurrentLocationCache: e=" + e);
            return false;
        }
    }

    boolean setSatelliteAccessAllowedForSubscriptions(
            boolean reset, @Nullable String subIdListStr) {
        StringBuilder args = new StringBuilder();
        if (reset) {
            args.append(" -r");
        } else if (!TextUtils.isEmpty(subIdListStr)) {
            args.append(" -s " + subIdListStr);
        }

        try {
            String result = TelephonyUtils.executeShellCommand(mInstrumentation,
                    SET_SATELLITE_ACCESS_ALLOWED_FOR_SUBSCRIPTIONS_CMD + args.toString());
            logd("setSatelliteAccessAllowedForSubscriptions(" + args.toString()
                    + "): result = " + result);
            return true;
        } catch (Exception e) {
            loge("setSatelliteAccessAllowedForSubscriptions: e=" + e);
            return false;
        }
    }

    boolean setSatelliteTnScanningSupport(
            boolean reset,
            boolean concurrentTnScanningSupported,
            boolean tnScanningDuringSatelliteSessionAllowed) {
        StringBuilder command = new StringBuilder();
        command.append(SET_SATELLITE_TN_SCANNING_SUPPORT_CMD);
        if (reset) {
            command.append(" -r");
        } else {
            command.append(" -s ");
            command.append(concurrentTnScanningSupported);
            command.append(" -a ");
            command.append(tnScanningDuringSatelliteSessionAllowed);
        }

        try {
            String result = TelephonyUtils.executeShellCommand(mInstrumentation,
                    command.toString());
            logd("setSatelliteTnScanningSupport(" + command.toString()
                    + "): result = " + result);
            return true;
        } catch (Exception e) {
            loge("setSatelliteTnScanningSupport: e=" + e);
            return false;
        }
    }

    boolean setCtsMode(boolean ctsMode) {
        StringBuilder command = new StringBuilder();
        command.append(SET_CTS_MODE_CMD);
        if (ctsMode) {
            command.append(" -e");
        }

        try {
            String result = TelephonyUtils.executeShellCommand(mInstrumentation,
                    command.toString());
            logd("setCtsMode(" + command.toString() + "): result = " + result);
            return true;
        } catch (Exception e) {
            loge("setCtsMode: e=" + e);
            return false;
        }
    }

    boolean setSupportDisableSatelliteWhileEnableInProgress(boolean reset, boolean supported) {
        StringBuilder command = new StringBuilder();
        command.append(SET_SUPPORT_DISABLE_SATELLITE_WHILE_ENABLE_IN_PROGRESS_CMD);
        if (reset) {
            command.append(" -r");
        } else {
            command.append(" -s ");
            command.append(supported);
        }

        try {
            String result = TelephonyUtils.executeShellCommand(mInstrumentation,
                    command.toString());
            logd("setSupportDisableSatelliteWhileEnableInProgress(" + command.toString()
                    + "): result = " + result);
            return true;
        } catch (Exception e) {
            loge("setSupportDisableSatelliteWhileEnableInProgress: e=" + e);
            return false;
        }
    }

    boolean setSatelliteSubscriberIdListChangedIntentComponent(String name) {
        String option;
        String value = "";
        if ("package".equalsIgnoreCase(name)) {
            option = "-p";
            value = " " + mInstrumentation.getContext().getPackageName();
        } else if ("class".equalsIgnoreCase(name)) {
            option = "-c";
            value = " " + SatelliteReceiver.class.getName();
        } else if ("reset".equalsIgnoreCase(name)) {
            option = "-r";
        } else {
            return false;
        }

        try {
            String result = TelephonyUtils.executeShellCommand(mInstrumentation,
                    SET_SATELLITE_SUBSCRIBERID_LIST_CHANGED_INTENT_COMPONENT + option + value);
            logd("setSatelliteSubscriberIdListChangedIntentComponent(" + option + value
                    + "): result = " + result);
            return true;
        } catch (Exception e) {
            loge("setSatelliteSubscriberIdListChangedIntentComponent: e=" + e);
            return false;
        }
    }

    boolean setSatelliteIgnorePlmnListFromStorage(boolean enabled) {
        try {
            String result =
                    TelephonyUtils.executeShellCommand(
                            mInstrumentation,
                            SET_SATELLITE_IGNORE_PLMN_LIST_FROM_STORAGE + enabled);
            logd("setSatelliteIgnorePlmnListFromStorage: result = " + result);
            return true;
        } catch (Exception e) {
            loge("setSatelliteIgnorePlmnListFromStorage: e=" + e);
            return false;
        }
    }

    boolean overrideSatelliteEntilementStatusResponseForCtsTest(
            @Nullable String overriddenEntilementStatusResponse, boolean throwException) {
        logd(
                "overrideSatelliteEntilementStatusResponseForCtsTest: "
                        + "overriddenEntilementStatusResponse = "
                        + overriddenEntilementStatusResponse);
        StringBuilder command = new StringBuilder();
        command.append(OVERRIDE_SATELLITE_ENTITLEMENT_STATUS_RESPONSE_FOR_CTS_TEST_CMD);
        if (!TextUtils.isEmpty(overriddenEntilementStatusResponse)) {
            command.append(" -r ");
            command.append(overriddenEntilementStatusResponse);
        }
        if (throwException) {
            command.append(" -t");
        }
        try {
            String result =
                    TelephonyUtils.executeShellCommand(
                            mInstrumentation, command.toString());
            logd("overrideSatelliteEntilementStatusResponseForCtsTest: result = " + result);
            return true;
        } catch (Exception e) {
            loge("overrideSatelliteEntilementStatusResponseForCtsTest: e=" + e);
            return false;
        }
    }

    boolean overrideSatelliteEntilementQueryConditions(
            boolean ignoreInternetConnection, boolean ignoreRefreshCondition) {
        logd(
                "overrideSatelliteEntilementQueryConditions: "
                        + "ignoreInternetConnection = "
                        + ignoreInternetConnection);
        StringBuilder command = new StringBuilder();
        command.append(OVERRIDE_SATELLITE_ENTITLEMENT_QUERY_CONDITIONS_CMD);
        if (ignoreInternetConnection) {
            command.append(" -i");
        }
        if (ignoreRefreshCondition) {
            command.append(" -r");
        }
        try {
            String result =
                    TelephonyUtils.executeShellCommand(
                            mInstrumentation, command.toString());
            logd("overrideSatelliteEntilementQueryConditions: result = " + result);
            return "true".equals(result);
        } catch (Exception e) {
            loge("overrideSatelliteEntilementQueryConditions: e=" + e);
            return false;
        }
    }

    boolean setMaxAllowedDataModeForCtsTest(int maxAllowedDataMode) {
        logd("setMaxAllowedDataModeForCtsTest: " + "maxAllowedDataMode = " + maxAllowedDataMode);
        StringBuilder command = new StringBuilder();
        command.append(SET_MAX_ALLOWED_SATELLITE_DATA_MODE_FOR_CTS_TEST_CMD);
        command.append(" -m ");
        command.append(maxAllowedDataMode);
        try {
            String result =
                    TelephonyUtils.executeShellCommand(mInstrumentation, command.toString());
            logd("setMaxAllowedDataModeForCtsTest: result = " + result);
            return true;
        } catch (Exception e) {
            loge("setMaxAllowedDataModeForCtsTest: e=" + e);
            return false;
        }
    }

    /**
     * Fetches and parses the metrics atom data from a dumpsys command.
     *
     * <p>This method executes a dumpsys command to TelephonyDebugService with the {@code
     * --getAtomsBase64} subcommand. It receives the raw output, extracts the Base64 encoded string
     * from it, and decodes the string into a byte array. Finally, it parses the byte array into a
     * {@link com.android.internal.telephony.nano.PersistAtomsProto.PersistAtoms} protobuf object.
     *
     * @return The parsed {@link com.android.internal.telephony.nano.PersistAtomsProto.PersistAtoms}
     *     object, or {@code null} if the data could not be fetched or parsed.
     */
    @Nullable
    public PersistAtoms pullMetricsAtomsViaDumpsys(boolean clearAtomsAfterPull) {
        try {
            // This helper executes the shell command and gets the string output.
            String rawData =
                    executeTelephonyDebugServiceDumpsys(
                            "--pullAtomsBase64", clearAtomsAfterPull ? "--clearAtoms" : null);

            if (rawData == null || rawData.trim().isEmpty()) {
                loge("pullMetricsAtomsViaDumpsys: Received empty data.");
                return null;
            }

            // filter our basic dump info
            int colonIndex = rawData.lastIndexOf(":");
            String base64String;
            if (colonIndex != -1) {
                base64String = rawData.substring(colonIndex + 1).trim();
            } else {
                base64String = rawData.trim();
            }

            // Decode the Base64 string back to a byte array.
            byte[] decodedBytes = Base64.decode(base64String.trim(), Base64.DEFAULT);

            // Parse the byte array back into the AtomCollection protobuf object.
            PersistAtoms atoms = PersistAtoms.parseFrom(decodedBytes);
            logd("Successfully parsed AtomCollection data from dumpsys.");
            return atoms;
        } catch (Exception ex) {
            loge("Failed to execute dumpsys command: --pullAtomsBase64, " + ex);
        }
        return null;
    }

    /**
     * Executes a specific dumpsys subcommand for TelephonyDebugService. This method constructs the
     * full dumpsys command and uses TelephonyUtils.executeShellCommand.
     *
     * @param subCommand The specific subcommand for TelephonyDebugService (e.g., "--saveatoms").
     * @param arg An optional first argument for the subCommand (e.g., a filename suffix). Can be
     *     null.
     * @return The standard output from the command execution, or null if an exception occurs.
     */
    String executeTelephonyDebugServiceDumpsys(String subCommand, @Nullable String arg) {
        String baseCommand = "dumpsys activity service TelephonyDebugService ";
        StringBuilder commandBuilder = new StringBuilder(baseCommand);
        commandBuilder.append(subCommand);
        if (arg != null && !arg.isEmpty()) {
            commandBuilder.append(" ").append(arg);
        }
        String command = commandBuilder.toString();

        logd("Executing TelephonyDebugService dumpsys command: " + command);
        try {
            String result = TelephonyUtils.executeShellCommand(mInstrumentation, command);
            logd("Command '" + command + "' output: " + result);
            return result;
        } catch (Exception ex) {
            loge("Failed to execute TelephonyDebugService dumpsys command: '" + command + "'" + ex);
            return null;
        }
    }

    private void registerForMockPointingUiActivityStatus() {
        IntentFilter intentFilter =
                new IntentFilter(MockPointingUiActivity.ACTION_MOCK_POINTING_UI_ACTIVITY_STARTED);
        mInstrumentation
                .getContext()
                .registerReceiver(
                        mMockPointingUiActivityStatusReceiver,
                        intentFilter,
                        Context.RECEIVER_EXPORTED);
    }

    private void registerForExternalMockPointingUiActivityStatus() {
        logd("registerForExternalMockPointingUiActivityStatus");
        IntentFilter intentFilter = new IntentFilter(
                ExternalMockPointingUi.ACTION_MOCK_POINTING_UI_ACTIVITY_STARTED);
        mInstrumentation.getContext().registerReceiver(
                mMockExternalPointingUiActivityStatusReceiver, intentFilter, Context.RECEIVER_EXPORTED);
    }

    private void unregisterForMockPointingUiActivityStatus() {
        try {
            mInstrumentation.getContext().unregisterReceiver(mMockPointingUiActivityStatusReceiver);
        } catch (IllegalArgumentException e) {
            logd("Receiver not registered: mMockPointingUiActivityStatusReceiver");
        }
    }

    private void unregisterForExternalMockPointingUiActivityStatus() {
        try {
            mInstrumentation.getContext().unregisterReceiver(mMockExternalPointingUiActivityStatusReceiver);
        } catch (IllegalArgumentException e) {
            logd("Receiver not registered: mMockExternalPointingUiActivityStatusReceiver");
        }
    }

    private static void logd(@NonNull String log) {
        Log.d(TAG, log);
    }

    private static void loge(@NonNull String log) {
        Log.e(TAG, log);
    }

    private static class MockPointingUiActivityStatusReceiver extends BroadcastReceiver {
        private Semaphore mSemaphore;
        private String mAction;
        static final String EXTRA_IS_EMERGENCY = "isEmergency";
        private boolean mIsEmergency = false;

        MockPointingUiActivityStatusReceiver(Semaphore semaphore, String action) {
            mSemaphore = semaphore;
            mAction = action;
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            logd("MockPointingUiActivityStatusReceiver: onReceive " + intent.getAction());
            if (mAction.equals(intent.getAction())) {
                logd("MockPointingUiActivityStatusReceiver: onReceive matches " + mAction);
                mIsEmergency = intent.getBooleanExtra(EXTRA_IS_EMERGENCY, false);
                try {
                    mSemaphore.release();
                } catch (Exception ex) {
                    loge("MockPointingUiActivityStatusReceiver: Got exception, ex=" + ex);
                }
            }
        }

        public boolean getEmergencyMode() {
            return mIsEmergency;
        }
    }

    public boolean getPuiEmergencyMode() {
        return mMockPointingUiActivityStatusReceiver.getEmergencyMode();
    }

    private String getSatelliteServicePackageName() {
        Context context = mInstrumentation.getContext();
        int resId =
                context.getResources()
                        .getIdentifier("config_satellite_service_package", "string", "android");
        if (resId == 0) {
            return "";
        }
        return TextUtils.emptyIfNull(context.getResources().getString(resId));
    }

    @NonNull
    List<String> getSupportedCountryCodesFromDeviceConfig() {
        logd("getSupportedCountryCodesFromDeviceConfig");
        String[] countryCodes =
                readStringArrayFromOverlayConfig("config_oem_enabled_satellite_country_codes");
        logd("getSupportedCountryCodesFromDeviceConfig: " + Arrays.toString(countryCodes));
        return Arrays.stream(countryCodes).toList();
    }

    private static SatelliteModemEnableRequestAttributes fromHalEnableRequestAttributes(
            android.telephony.satellite.stub.SatelliteModemEnableRequestAttributes
                    halEnableRequestAttributes) {
        if (halEnableRequestAttributes == null) {
            return null;
        }
        return new SatelliteModemEnableRequestAttributes(
                halEnableRequestAttributes.isEnabled,
                halEnableRequestAttributes.isDemoMode,
                halEnableRequestAttributes.isEmergencyMode,
                fromHalSatelliteSubscriptionInfo(
                        halEnableRequestAttributes.satelliteSubscriptionInfo));
    }

    private static SatelliteSubscriptionInfo fromHalSatelliteSubscriptionInfo(
            android.telephony.satellite.stub.SatelliteSubscriptionInfo halSatelliteSubscriptionInfo) {
        if (halSatelliteSubscriptionInfo == null) {
            return null;
        }
        return new SatelliteSubscriptionInfo(
                halSatelliteSubscriptionInfo.iccId,
                halSatelliteSubscriptionInfo.niddApn);
    }

    @Nullable
    public SatelliteNetworkInfo getSatelliteNetworkInfo() {
        if (mSatelliteService == null) {
            loge("getSatelliteNetworkInfo: mSatelliteService is null");
            return null;
        }
        return mSatelliteService.getSatelliteNetworkInfo();
    }

    @Nullable
    public PrioritizedNetworkScanRequest getPrioritizedNetworkScanRequest() {
        if (mSatelliteService == null) {
            loge("getPrioritizedNetworkScanRequest: mSatelliteService is null");
            return null;
        }
        return mSatelliteService.getPrioritizedNetworkScanRequest();
    }

    public boolean isPrioritizedNetworkScanDisabled() {
        if (mSatelliteService == null) {
            loge("isPrioritizedNetworkScanDisabled: mSatelliteService is null");
            return false;
        }
        return mSatelliteService.isPrioritizedNetworkScanDisabled();
    }
}
