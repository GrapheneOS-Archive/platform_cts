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

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import android.telephony.IBooleanConsumer;
import android.telephony.IIntegerConsumer;
import android.telephony.satellite.AntennaDirection;
import android.telephony.satellite.AntennaPosition;
import android.telephony.satellite.SatelliteManager;
import android.telephony.satellite.stub.INtnSignalStrengthConsumer;
import android.telephony.satellite.stub.ISatelliteCapabilitiesConsumer;
import android.telephony.satellite.stub.ISatelliteListener;
import android.telephony.satellite.stub.NTRadioTechnology;
import android.telephony.satellite.stub.NtnSignalStrength;
import android.telephony.satellite.stub.PointingInfo;
import android.telephony.satellite.stub.SatelliteCapabilities;
import android.telephony.satellite.stub.SatelliteDatagram;
import android.telephony.satellite.stub.SatelliteImplBase;
import android.telephony.satellite.stub.SatelliteModemEnableRequestAttributes;
import android.telephony.satellite.stub.SatelliteModemState;
import android.telephony.satellite.stub.SatelliteResult;
import android.telephony.satellite.stub.SatelliteService;
import android.telephony.satellite.stub.SystemSelectionSpecifier;
import android.telephony.satellite.stub.SatelliteNetworkInfo;
import android.telephony.satellite.stub.PrioritizedNetworkScanRequest;
import android.util.Log;

import com.android.internal.util.FunctionalUtils;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

public class MockSatelliteService extends SatelliteImplBase {
    public static final int NOT_UPDATED_SATELLITE_MODEM_STATE = -1;
    private static final String TAG = "MockSatelliteService";

    // Hardcoded values below
    private static final int SATELLITE_ALWAYS_VISIBLE = 0;
    /** SatelliteCapabilities constant indicating that the radio technology is NB_IOT_NTN. */
    private static final int[] SUPPORTED_RADIO_TECHNOLOGIES =
            new int[]{NTRadioTechnology.NB_IOT_NTN};
    /** SatelliteCapabilities constant indicating that pointing to satellite is required. */
    private static final boolean POINTING_TO_SATELLITE_REQUIRED = true;
    /** SatelliteCapabilities constant indicating the maximum number of characters per datagram. */
    private static final int MAX_BYTES_PER_DATAGRAM = 339;
    /** SatelliteCapabilities constant keys which are used to fill mAntennaPositionMap. */
    private static final int[] ANTENNA_POSITION_KEYS = new int[]{
            SatelliteManager.DISPLAY_MODE_OPENED, SatelliteManager.DISPLAY_MODE_CLOSED};
    /** SatelliteCapabilities constant values which are used to fill mAntennaPositionMap. */
    private static final AntennaPosition[] ANTENNA_POSITION_VALUES = new AntennaPosition[] {
            new AntennaPosition(new AntennaDirection(1,1,1),
                    SatelliteManager.DEVICE_HOLD_POSITION_PORTRAIT),
            new AntennaPosition(new AntennaDirection(2,2,2),
                    SatelliteManager.DEVICE_HOLD_POSITION_LANDSCAPE_LEFT)
    };

    @NonNull
    private final RemoteCallbackList<ISatelliteListener> mSatelliteListenerCallbacks =
            new RemoteCallbackList<>();
    @Nullable private ILocalSatelliteListener mLocalListener;
    private final LocalBinder mBinder = new LocalBinder();
    @SatelliteResult
    private int mErrorCode = SatelliteResult.SATELLITE_RESULT_SUCCESS;

    @SatelliteResult
    private int mEnableCellularScanningErrorCode = SatelliteResult.SATELLITE_RESULT_SUCCESS;
    // For local access of this Service.
    class LocalBinder extends Binder {
        MockSatelliteService getService() {
            return MockSatelliteService.this;
        }
    }

    private boolean mIsEnabled;
    private boolean mIsSupported;
    private int mModemState;
    private final AtomicBoolean mWaitToSend = new AtomicBoolean(false);
    private SatelliteDatagram mDatagramToBeSent;
    private boolean mIsEmergencyDatagram;
    private IIntegerConsumer mSendDatagramErrorCallback;
    private Object mSendDatagramWithDelayLock = new Object();
    private static final long TIMEOUT = 1000;
    private final AtomicBoolean mShouldRespondTelephony = new AtomicBoolean(true);
    private final AtomicBoolean mShouldRespondEnableRequest = new AtomicBoolean(true);
    private final AtomicBoolean mShouldNotifyRemoteServiceConnected =
            new AtomicBoolean(false);
    @Nullable private List<String> mCarrierPlmnList;
    @Nullable private List<String> mAllSatellitePlmnList;
    private boolean mIsSatelliteEnabledForCarrier;
    private android.telephony.satellite.stub.NtnSignalStrength mNtnSignalStrength;

    private int[] mSupportedRadioTechnologies;
    private LinkedList<IIntegerConsumer> mRequestSatelliteEnabledErrorCallbackQueue =
            new LinkedList<>();
    private LinkedList<IIntegerConsumer> mRequestSatelliteDisabledErrorCallbackQueue =
            new LinkedList<>();
    private final Object mRequestSatelliteEnabledLock = new Object();
    private boolean mIsEmergency;
    private List<SystemSelectionSpecifier> mSystemSelectionSpecifierList = new ArrayList<>();
    private SatelliteNetworkInfo mSatelliteNetworkInfo;
    private PrioritizedNetworkScanRequest mPrioritizedNetworkScanRequest;
    private boolean mIsPrioritizedNetworkScanDisabled;
    private final Object mBroadcastLock = new Object();

    private interface ListenerAction {
        void accept(ISatelliteListener listener) throws Exception;
    }

    private void broadcastToListeners(ListenerAction action) {
        List<ISatelliteListener> listeners = new ArrayList<>();
        synchronized (mBroadcastLock) {
            int count = mSatelliteListenerCallbacks.beginBroadcast();
            try {
                for (int i = 0; i < count; i++) {
                    listeners.add(mSatelliteListenerCallbacks.getBroadcastItem(i));
                }
            } finally {
                mSatelliteListenerCallbacks.finishBroadcast();
            }
        }
        for (ISatelliteListener listener : listeners) {
            runWithExecutor(
                    () -> {
                        try {
                            action.accept(listener);
                        } catch (Exception e) {
                            Log.e(
                                    TAG,
                                    "Failed to send to listener. This is likely a"
                                        + " DeadObjectException caused by the Telephony client"
                                        + " process crashing or restarting between tests."
                                        + " RemoteCallbackList will automatically remove this stale"
                                        + " Binder proxy.",
                                    e);
                        }
                    });
        }
    }

    /**
     * Create MockSatelliteService using the Executor specified for methods being called from
     * the framework.
     *
     * @param executor The executor for the framework to use when executing satellite methods.
     */
    public MockSatelliteService(@NonNull Executor executor) {
        super(executor);
        mIsEnabled = false;
        mIsSupported = true;
        mModemState = SatelliteModemState.SATELLITE_MODEM_STATE_OFF;
        mSupportedRadioTechnologies = SUPPORTED_RADIO_TECHNOLOGIES;
        mIsEmergency = false;
    }

    /**
     * Zero-argument constructor to prevent service binding exception.
     */
    public MockSatelliteService() {
        this(Runnable::run);
    }

    @Override
    public IBinder onBind(Intent intent) {
        if (SatelliteService.SERVICE_INTERFACE.equals(intent.getAction())) {
            logd("Remote service bound");
            return getBinder();
        }
        logd("Local service bound");
        return mBinder;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        logd("onCreate");
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        logd("onDestroy");
    }

    @Override
    public void setSatelliteListener(@NonNull ISatelliteListener listener) {
        logd("setSatelliteListener");
        if (listener != null) {
            mSatelliteListenerCallbacks.register(listener);
        }
        notifyRemoteServiceConnected();
    }

    @Override
    public void requestSatelliteListeningEnabled(boolean enabled, int timeout,
            @NonNull IIntegerConsumer errorCallback) {
        logd("requestSatelliteListeningEnabled: mErrorCode=" + mErrorCode);

        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onSatelliteListeningEnabled(enabled));
        } else {
            loge("requestSatelliteListeningEnabled: mLocalListener is null");
        }

        if (!verifySatelliteModemState(errorCallback)) {
            return;
        }
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            }
            return;
        }

        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> errorCallback.accept(SatelliteResult.SATELLITE_RESULT_SUCCESS));
        }
        if (enabled) {
            updateSatelliteModemState(SatelliteModemState.SATELLITE_MODEM_STATE_LISTENING);
        } else {
            updateSatelliteModemState(SatelliteModemState.SATELLITE_MODEM_STATE_IDLE);
        }
    }

    @Override
    public void requestSatelliteEnabled(SatelliteModemEnableRequestAttributes enableAttributes,
            @NonNull IIntegerConsumer errorCallback) {
        logd("requestSatelliteEnabled: mErrorCode=" + mErrorCode
                + ", isEnabled=" + enableAttributes.isEnabled
                + ", isDemoMode=" + enableAttributes.isDemoMode
                + ", isEmergency= " + enableAttributes.isEmergencyMode
                + ", iccId=" + enableAttributes.satelliteSubscriptionInfo.iccId
                + ", niddApn=" + enableAttributes.satelliteSubscriptionInfo.niddApn
                + ", mShouldRespondEnableRequest=" + mShouldRespondEnableRequest.get());
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondEnableRequest.get()) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            }
            return;
        }

        if (enableAttributes.isEnabled) {
            enableSatellite(errorCallback);
        } else {
            disableSatellite(errorCallback);
        }
        mIsEmergency = enableAttributes.isEmergencyMode;

        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onRequestSatelliteEnabled(enableAttributes));
        } else {
            loge("requestSatelliteEnabled: mLocalListener is null");
        }
    }

    private void enableSatellite(@NonNull IIntegerConsumer errorCallback) {
        if (mShouldRespondEnableRequest.get()) {
            mIsEnabled = true;
            runWithExecutor(() -> errorCallback.accept(SatelliteResult.SATELLITE_RESULT_SUCCESS));
            updateSatelliteModemState(SatelliteModemState.SATELLITE_MODEM_STATE_IDLE);
        } else {
            synchronized (mRequestSatelliteEnabledLock) {
                mRequestSatelliteEnabledErrorCallbackQueue.addLast(errorCallback);
            }
        }
    }

    private void disableSatellite(@NonNull IIntegerConsumer errorCallback) {
        if (mShouldRespondEnableRequest.get()) {
            mIsEnabled = false;
            runWithExecutor(() -> errorCallback.accept(SatelliteResult.SATELLITE_RESULT_SUCCESS));
            updateSatelliteModemState(SatelliteModemState.SATELLITE_MODEM_STATE_OFF);
        } else {
            synchronized (mRequestSatelliteEnabledLock) {
                mRequestSatelliteDisabledErrorCallbackQueue.addLast(errorCallback);
            }
        }
    }

    @Override
    public void requestIsSatelliteEnabled(@NonNull IIntegerConsumer errorCallback,
            @NonNull IBooleanConsumer callback) {
        logd("requestIsSatelliteEnabled: mErrorCode=" + mErrorCode);
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            }
            return;
        }
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> callback.accept(mIsEnabled));
        }
    }

    @Override
    public void requestIsSatelliteSupported(@NonNull IIntegerConsumer errorCallback,
            @NonNull IBooleanConsumer callback) {
        logd("requestIsSatelliteSupported");
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            }
            return;
        }
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> callback.accept(mIsSupported));
        }
    }

    @Override
    public void requestSatelliteCapabilities(@NonNull IIntegerConsumer errorCallback,
            @NonNull ISatelliteCapabilitiesConsumer callback) {
        logd("requestSatelliteCapabilities: mErrorCode=" + mErrorCode);
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            }
            return;
        }

        if (mShouldRespondTelephony.get()) {
            SatelliteCapabilities capabilities = new SatelliteCapabilities();
            capabilities.supportedRadioTechnologies = mSupportedRadioTechnologies;
            capabilities.isPointingRequired = POINTING_TO_SATELLITE_REQUIRED;
            capabilities.maxBytesPerOutgoingDatagram = MAX_BYTES_PER_DATAGRAM;
            capabilities.antennaPositionKeys = ANTENNA_POSITION_KEYS;
            capabilities.antennaPositionValues = ANTENNA_POSITION_VALUES;
            runWithExecutor(() -> callback.accept(capabilities));
        }
    }

    @Override
    public void enableTerrestrialNetworkScanWhileSatelliteModeIsOn(
            boolean enabled, @NonNull IIntegerConsumer errorCallback) {
        logd("enableTerrestrialNetworkScanWhileSatelliteModeIsOn: enabled=" + enabled);
        runWithExecutor(() -> errorCallback.accept(mEnableCellularScanningErrorCode));
    }

    @Override
    public void startSendingSatellitePointingInfo(@NonNull IIntegerConsumer errorCallback) {
        logd("startSendingSatellitePointingInfo: mErrorCode=" + mErrorCode);
        if (!verifySatelliteModemState(errorCallback)) {
            if (mLocalListener != null) {
                runWithExecutor(() -> mLocalListener.onStartSendingSatellitePointingInfo());
            } else {
                loge("startSendingSatellitePointingInfo: mLocalListener is null");
            }
            return;
        }

        if (mShouldRespondTelephony.get()) {
            if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            } else {
                runWithExecutor(() -> errorCallback.accept(
                        SatelliteResult.SATELLITE_RESULT_SUCCESS));
            }
        }

        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onStartSendingSatellitePointingInfo());
        } else {
            loge("startSendingSatellitePointingInfo: mLocalListener is null");
        }
    }

    @Override
    public void stopSendingSatellitePointingInfo(@NonNull IIntegerConsumer errorCallback) {
        logd("stopSendingSatellitePointingInfo: mErrorCode=" + mErrorCode);
        if (mShouldRespondTelephony.get()) {
            if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            } else {
                runWithExecutor(() -> errorCallback.accept(
                        SatelliteResult.SATELLITE_RESULT_SUCCESS));
            }
        }

        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onStopSendingSatellitePointingInfo());
        } else {
            loge("stopSendingSatellitePointingInfo: mLocalListener is null");
        }
    }

    @Override
    public void pollPendingSatelliteDatagrams(@NonNull IIntegerConsumer errorCallback) {
        logd("pollPendingSatelliteDatagrams: mErrorCode=" + mErrorCode);
        updateSatelliteModemState(
                SatelliteModemState.SATELLITE_MODEM_STATE_DATAGRAM_TRANSFERRING);
        if (mShouldRespondTelephony.get()) {
            if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            } else {
                runWithExecutor(() -> errorCallback.accept(
                        SatelliteResult.SATELLITE_RESULT_SUCCESS));
            }
        }

        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onPollPendingSatelliteDatagrams());
        } else {
            loge("pollPendingSatelliteDatagrams: mLocalListener is null");
        }
    }

    @Override
    public void sendSatelliteDatagram(@NonNull SatelliteDatagram datagram, boolean isEmergency,
            @NonNull IIntegerConsumer errorCallback) {
        logd("sendDatagram: mErrorCode=" + mErrorCode);

        if (mWaitToSend.get()) {
            synchronized (mSendDatagramWithDelayLock) {
                // Save the datagram
                mDatagramToBeSent = datagram;
                mIsEmergencyDatagram = isEmergency;
                mSendDatagramErrorCallback = errorCallback;
            }

            if (mLocalListener != null) {
                runWithExecutor(() -> mLocalListener.onSendSatelliteDatagram(
                        datagram, isEmergency));
            } else {
                loge("sendDatagram: mLocalListener is null");
            }
        } else {
            updateSatelliteModemState(
                    SatelliteModemState.SATELLITE_MODEM_STATE_DATAGRAM_TRANSFERRING);
            if (mShouldRespondTelephony.get()) {
                if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
                    runWithExecutor(() -> errorCallback.accept(mErrorCode));
                } else {
                    runWithExecutor(() -> errorCallback.accept(
                            SatelliteResult.SATELLITE_RESULT_SUCCESS));
                }
            }

            if (mLocalListener != null) {
                runWithExecutor(() -> mLocalListener.onSendSatelliteDatagram(
                        datagram, isEmergency));
            } else {
                loge("sendDatagram: mLocalListener is null");
            }
            updateSatelliteModemState(SatelliteModemState.SATELLITE_MODEM_STATE_IDLE);
        }
    }

    @Override
    public void requestSatelliteModemState(@NonNull IIntegerConsumer errorCallback,
            @NonNull IIntegerConsumer callback) {
        logd("requestSatelliteModemState: mErrorCode=" + mErrorCode);
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            }
            return;
        }
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> callback.accept(mModemState));
        }
    }

    @Override
    public void requestTimeForNextSatelliteVisibility(@NonNull IIntegerConsumer errorCallback,
            @NonNull IIntegerConsumer callback) {
        logd("requestTimeForNextSatelliteVisibility: mErrorCode=" + mErrorCode);
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            }
            return;
        }
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> callback.accept(SATELLITE_ALWAYS_VISIBLE));
        }
    }

    @Override
    public void setSatellitePlmn(@NonNull int simLogicalSlotIndex,
            @NonNull List<String> carrierPlmnList,
            @NonNull List<String> allSatellitePlmnList,
            @NonNull IIntegerConsumer errorCallback) {
        logd("setSatellitePlmn: mErrorCode=" + mErrorCode
                + ", carrierPlmnList=" + String.join(",", carrierPlmnList)
                + ", allSatellitePlmnList=" + String.join(",", allSatellitePlmnList));
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> errorCallback.accept(mErrorCode));
            }
            return;
        }
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> errorCallback.accept(SatelliteResult.SATELLITE_RESULT_SUCCESS));
        }

        mCarrierPlmnList = carrierPlmnList;
        mAllSatellitePlmnList = allSatellitePlmnList;

        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onSetSatellitePlmn());
        } else {
            loge("setSatellitePlmn: mLocalListener is null");
        }
    }

    @Override
    public void setSatelliteEnabledForCarrier(@NonNull int simLogicalSlotIndex,
            @NonNull boolean satelliteEnabled,
            @NonNull IIntegerConsumer callback) {
        logd("setSatelliteEnabledForCarrier: mErrorCode=" + mErrorCode
                + ", satelliteEnabled=" + satelliteEnabled
                + ", mShouldRespondTelephony=" + mShouldRespondTelephony.get());
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> callback.accept(mErrorCode));
            }
            return;
        }

        boolean isEnabledStateChanged = mIsSatelliteEnabledForCarrier != satelliteEnabled;
        mIsSatelliteEnabledForCarrier = satelliteEnabled;
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> callback.accept(SatelliteResult.SATELLITE_RESULT_SUCCESS));
        }

        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onSetSatelliteEnabledForCarrier());
            if (isEnabledStateChanged) {
                runWithExecutor(() -> mLocalListener.onSatelliteEnabledForCarrierStateChanged());
            }
        } else {
            loge("setSatelliteEnabledForCarrier: mLocalListener is null");
        }
    }

    @Override
    public void requestIsSatelliteEnabledForCarrier(@NonNull int simLogicalSlotIndex,
            @NonNull IIntegerConsumer resultCallback, @NonNull IBooleanConsumer callback) {
        logd("requestIsSatelliteEnabledForCarrier: mErrorCode=" + mErrorCode);
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> resultCallback.accept(mErrorCode));
            }
            return;
        }
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> callback.accept(mIsSatelliteEnabledForCarrier));
        }
    }

    @Override
    public void requestSignalStrength(@NonNull IIntegerConsumer resultCallback,
            INtnSignalStrengthConsumer callback) {
        logd("requestSignalStrength: mErrorCode=" + mErrorCode);
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> resultCallback.accept(mErrorCode));
            }
            return;
        }
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> callback.accept(mNtnSignalStrength));
        }
    }

    @Override
    public void startSendingNtnSignalStrength(@NonNull IIntegerConsumer resultCallback) {
        logd("startSendingNtnSignalStrength: mErrorCode=" + mErrorCode);
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> resultCallback.accept(mErrorCode));
            }
        }
    }

    @Override
    public void stopSendingNtnSignalStrength(@NonNull IIntegerConsumer resultCallback) {
        logd("stopSendingNtnSignalStrength: mErrorCode=" + mErrorCode);
        if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            if (mShouldRespondTelephony.get()) {
                runWithExecutor(() -> resultCallback.accept(mErrorCode));
            }
        }
    }

    @Override
    public void updateSatelliteSubscription(@NonNull String iccId,
            @NonNull IIntegerConsumer resultCallback) {
        logd("updateSatelliteSubscription: iccId=" + iccId + " mErrorCode=" + mErrorCode);

        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> resultCallback.accept(mErrorCode));
        }
    }

    @Override
    public void updateSystemSelectionChannels(
            @NonNull List<SystemSelectionSpecifier> systemSelectionSpecifiers,
            @NonNull IIntegerConsumer resultCallback) {
        logd("updateSystemSelectionChannels: mErrorCode=" + mErrorCode
                 + ", mShouldRespondTelephony=" + mShouldRespondTelephony.get());

        if (mErrorCode == SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            mSystemSelectionSpecifierList = new ArrayList<>(systemSelectionSpecifiers);
        }

        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> resultCallback.accept(mErrorCode));
        }
    }

    @Override
    public void setSatelliteNetworkInfo(int simSlot,
            @NonNull SatelliteNetworkInfo satelliteNetworkInfo,
            @NonNull IIntegerConsumer resultCallback) {
        logd("setSatelliteNetworkInfo: simSlot=" + simSlot + ", mErrorCode=" + mErrorCode);
        if (mErrorCode == SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            mSatelliteNetworkInfo = satelliteNetworkInfo;
        }
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> resultCallback.accept(mErrorCode));
        }
        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onSetSatelliteNetworkInfo());
        } else {
            loge("setSatelliteNetworkInfo: mLocalListener is null");
        }
    }

    @Override
    public void enablePrioritizedNetworkScan(int simSlot,
            @NonNull PrioritizedNetworkScanRequest scanRequest,
            @NonNull IIntegerConsumer resultCallback) {
        logd("enablePrioritizedNetworkScan: simSlot=" + simSlot + ", mErrorCode=" + mErrorCode);
        if (mErrorCode == SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            mPrioritizedNetworkScanRequest = scanRequest;
            mIsPrioritizedNetworkScanDisabled = false;
        }
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> resultCallback.accept(mErrorCode));
        }
        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onEnablePrioritizedNetworkScan());
        } else {
            loge("enablePrioritizedNetworkScan: mLocalListener is null");
        }
    }

    @Override
    public void disablePrioritizedNetworkScan(int simSlot,
            @NonNull IIntegerConsumer resultCallback) {
        logd("disablePrioritizedNetworkScan: simSlot=" + simSlot + ", mErrorCode=" + mErrorCode);
        if (mErrorCode == SatelliteResult.SATELLITE_RESULT_SUCCESS) {
            mIsPrioritizedNetworkScanDisabled = true;
        }
        if (mShouldRespondTelephony.get()) {
            runWithExecutor(() -> resultCallback.accept(mErrorCode));
        }
        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onDisablePrioritizedNetworkScan());
        } else {
            loge("disablePrioritizedNetworkScan: mLocalListener is null");
        }
    }

    /**
     * Returns the configured SatelliteNetworkInfo.
     *
     * @return the configured SatelliteNetworkInfo.
     */
    public SatelliteNetworkInfo getSatelliteNetworkInfo() {
        return mSatelliteNetworkInfo;
    }

    /**
     * Returns the configured PrioritizedNetworkScanRequest.
     *
     * @return the configured PrioritizedNetworkScanRequest.
     */
    public PrioritizedNetworkScanRequest getPrioritizedNetworkScanRequest() {
        return mPrioritizedNetworkScanRequest;
    }

    /**
     * Returns whether the prioritized network scan is disabled.
     *
     * @return {@code true} if the prioritized network scan is disabled, {@code false} otherwise.
     */
    public boolean isPrioritizedNetworkScanDisabled() {
        return mIsPrioritizedNetworkScanDisabled;
    }


    /**
     * Returns the configured list of SystemSelectionSpecifiers.
     *
     * @return the list of configured system selection specifier.
     */
    public List<SystemSelectionSpecifier> getSystemSelectionChannels() {
        logd("getSystemSelectionChannels: mSystemSelectionSpecifierList="
                + mSystemSelectionSpecifierList);
        return mSystemSelectionSpecifierList;
    }

    public void setLocalSatelliteListener(@NonNull ILocalSatelliteListener listener) {
        logd("setLocalSatelliteListener: listener=" + listener);
        mLocalListener = listener;
        if (mShouldNotifyRemoteServiceConnected.get()) {
            notifyRemoteServiceConnected();
        }
    }

    public void setErrorCode(@SatelliteResult int errorCode) {
        logd("setErrorCode: errorCode=" + errorCode);
        mErrorCode = errorCode;
    }

    /**
     * This API is used by CTS test cases to update current NTN signal strength of the mock
     * satellite modem.
     */
    public void setNtnSignalStrength(
            android.telephony.satellite.stub.NtnSignalStrength ntnSignalStrength) {
        logd("setNtnSignalStrength: ntnSignalStrengthLevel="
                + ntnSignalStrength.signalStrengthLevel);
        mNtnSignalStrength = ntnSignalStrength;
    }

    /**
     * This API is used by CTS test cases to set the error code returned when the mock satellite
     * modem receives requests to enable or disable cellular scanning mode.
     */
    public void setEnableCellularScanningErrorCode(@SatelliteResult int errorCode) {
        logd("setEnableCellularScanningErrorCode: errorCode=" + errorCode);
        mEnableCellularScanningErrorCode = errorCode;
    }

    /**
     * This API is used by CTS test cases to update supported NTN radio technologies of the
     * mock satellite modem.
     */
    public void setSupportedRadioTechnologies(@NonNull int[] supportedRadioTechnologies) {
        logd("setSupportedRadioTechnologies: supportedRadioTechnologies="
                + supportedRadioTechnologies[0]);
        mSupportedRadioTechnologies = supportedRadioTechnologies;

        SatelliteCapabilities capabilities = new SatelliteCapabilities();
        capabilities.supportedRadioTechnologies = mSupportedRadioTechnologies;
        capabilities.isPointingRequired = POINTING_TO_SATELLITE_REQUIRED;
        capabilities.maxBytesPerOutgoingDatagram = MAX_BYTES_PER_DATAGRAM;
        capabilities.antennaPositionKeys = ANTENNA_POSITION_KEYS;
        capabilities.antennaPositionValues = ANTENNA_POSITION_VALUES;
        sendOnSatelliteCapabilitiesChanged(capabilities);
    }

    public void setSatelliteSupport(boolean supported) {
        logd("setSatelliteSupport: supported=" + supported);
        if (supported != mIsSupported) {
            mIsSupported = supported;
            sendOnSatelliteSupportedStateChanged(supported);
        }
    }

    public void setShouldRespondTelephony(boolean shouldRespondTelephony) {
        mShouldRespondTelephony.set(shouldRespondTelephony);
        logd("setShouldRespondTelephony: shouldRespondTelephony=" + shouldRespondTelephony);
    }

    public void setShouldRespondEnableRequest(boolean shouldRespond) {
        mShouldRespondEnableRequest.set(shouldRespond);
        logd("setShouldRespondEnableRequest: shouldRespond=" + shouldRespond);
    }

    public void sendOnSatelliteDatagramReceived(SatelliteDatagram datagram, int pendingCount) {
        logd("sendOnSatelliteDatagramReceived");
        broadcastToListeners(listener -> listener.onSatelliteDatagramReceived(datagram, pendingCount));
        updateSatelliteModemState(SatelliteModemState.SATELLITE_MODEM_STATE_IDLE);
    }

    public void sendOnPendingDatagrams() {
        logd("sendOnPendingDatagrams");
        broadcastToListeners(listener -> listener.onPendingDatagrams());
    }

    public void sendOnSatellitePositionChanged(PointingInfo pointingInfo) {
        logd("sendOnSatellitePositionChanged");
        broadcastToListeners(listener -> listener.onSatellitePositionChanged(pointingInfo));
    }

    /**
     * This API is used by CTS test cases to update satellite modem state.
     */
    public void sendOnSatelliteModemStateChanged(int modemState) {
        updateSatelliteModemState(modemState);
    }

    /**
     * Called when NTN signal strength changes.
     * This API is used by CTS test cases to update NTN signal strength.
     * @param ntnSignalStrength The new NTN signal strength.
     */
    public void sendOnNtnSignalStrengthChanged(NtnSignalStrength ntnSignalStrength) {
        logd("sendOnNtnSignalStrengthChanged");
        mNtnSignalStrength = ntnSignalStrength;
        broadcastToListeners(listener -> listener.onNtnSignalStrengthChanged(ntnSignalStrength));
    }

    /**
     * Called when satellite capabilities has changed.
     * This API is used by CTS test cases to update satellite capabilities.
     * @param satelliteCapabilities The new satellite capabilities.
     */
    public void sendOnSatelliteCapabilitiesChanged(SatelliteCapabilities capabilities) {
        logd("sendOnSatelliteCapabilitiesChanged");
        broadcastToListeners(listener -> listener.onSatelliteCapabilitiesChanged(capabilities));
    }

    /**
     * This API is used by CTS test cases to update satellite supported state.
     * @param supported The new satellite supported state.
     */
    public void sendOnSatelliteSupportedStateChanged(boolean supported) {
        logd("sendOnSatelliteSupportedStateChanged: supported=" + supported);
        broadcastToListeners(listener -> listener.onSatelliteSupportedStateChanged(supported));
    }

    public void setWaitToSend(boolean wait) {
        mWaitToSend.set(wait);
    }

    public boolean sendSavedDatagram() {
        synchronized (mSendDatagramWithDelayLock) {
            logd("sendSavedDatagram");
            if (mSendDatagramErrorCallback == null) {
                return false;
            }

            if (mShouldRespondTelephony.get()) {
                if (mErrorCode != SatelliteResult.SATELLITE_RESULT_SUCCESS) {
                    runWithExecutor(() -> mSendDatagramErrorCallback.accept(mErrorCode));
                } else {
                    runWithExecutor(() -> mSendDatagramErrorCallback.accept(
                            SatelliteResult.SATELLITE_RESULT_SUCCESS));
                }
            }
            mSendDatagramErrorCallback = null;
            return true;
        }
    }

    /**
     * Respond to the oldest enable/disable request.
     */
    public boolean respondToRequestSatelliteEnabled(boolean isEnabled, int modemState) {
        synchronized (mRequestSatelliteEnabledLock) {
            if (isEnabled) {
                logd("respondToRequestSatelliteEnabled: isEnabled=true, "
                        + "mRequestSatelliteEnabledErrorCallbackQueue="
                        + mRequestSatelliteEnabledErrorCallbackQueue.size());
                if (mRequestSatelliteEnabledErrorCallbackQueue.isEmpty()) {
                    return false;
                }
                runWithExecutor(() -> mRequestSatelliteEnabledErrorCallbackQueue
                        .removeFirst().accept(mErrorCode));
            } else {
                logd("respondToRequestSatelliteEnabled: isEnabled=false, "
                        + "mRequestSatelliteDisabledErrorCallbackQueue="
                        + mRequestSatelliteDisabledErrorCallbackQueue.size());
                if (mRequestSatelliteDisabledErrorCallbackQueue.isEmpty()) {
                    return false;
                }
                runWithExecutor(() -> mRequestSatelliteDisabledErrorCallbackQueue
                        .removeFirst().accept(mErrorCode));
            }
            if (modemState != NOT_UPDATED_SATELLITE_MODEM_STATE) {
                updateSatelliteModemState(modemState);
            }
            return true;
        }
    }

    /**
     * Clear the enable request queues.
     */
    public void clearSatelliteEnableRequestQueues() {
        synchronized (mRequestSatelliteEnabledLock) {
            logd("clearSatelliteEnableRequestQueues: isEnabled=true, "
                    + "mRequestSatelliteEnabledErrorCallbackQueue="
                    + mRequestSatelliteEnabledErrorCallbackQueue.size()
                    + "mRequestSatelliteDisabledErrorCallbackQueue="
                    + mRequestSatelliteDisabledErrorCallbackQueue.size());
            mRequestSatelliteEnabledErrorCallbackQueue.clear();
            mRequestSatelliteDisabledErrorCallbackQueue.clear();
        }
    }


    /**
     * Get the configured PLMN list supported by carrier.
     */
    public List<String> getCarrierPlmnList() {
        logd("getCarrierPlmnList");
        return mCarrierPlmnList;
    }

    /**
     * Get the configured all satellite PLMN list.
     */
    public List<String> getAllSatellitePlmnList() {
        logd("getAllSatellitePlmnList");
        return mAllSatellitePlmnList;
    }

    public boolean getIsSatelliteEnabledForCarrier() {
        logd("getIsSatelliteEnabledForCarrier");
        return mIsSatelliteEnabledForCarrier;
    }

    public void clearSatelliteEnabledForCarrier() {
        mIsSatelliteEnabledForCarrier = false;
    }

    /**
     * Helper method to verify that the satellite modem is properly configured to receive
     * requests.
     *
     * @param errorCallback The callback to notify of any errors preventing satellite requests.
     * @return {@code true} if the satellite modem is configured to receive requests and
     * {@code false} if it is not.
     */
    private boolean verifySatelliteModemState(@NonNull IIntegerConsumer errorCallback) {
        if (!mIsSupported) {
            runWithExecutor(() -> errorCallback.accept(
                    SatelliteResult.SATELLITE_RESULT_REQUEST_NOT_SUPPORTED));
            return false;
        }
        if (!mIsEnabled) {
            runWithExecutor(() -> errorCallback.accept(
                    SatelliteResult.SATELLITE_RESULT_INVALID_MODEM_STATE));
            return false;
        }
        return true;
    }

    /**
     * Update the satellite modem state and notify listeners if it changed.
     *
     * @param modemState The {@link SatelliteModemState} to update.
     */
    private void updateSatelliteModemState(int modemState) {
        logd("updateSatelliteModemState modemState=" + modemState);
        broadcastToListeners(listener -> listener.onSatelliteModemStateChanged(modemState));
        mModemState = modemState;
    }

    /**
     * Get the emergency mode or not
     */
    public boolean getIsEmergency() {
        logd("getIsEmergency: mIsEmergency=" + mIsEmergency);
        return mIsEmergency;
    }

    /**
     * Execute the given runnable using the executor that this service was created with.
     *
     * @param r A runnable that can throw an exception.
     */
    private void runWithExecutor(@NonNull FunctionalUtils.ThrowingRunnable r) {
        mExecutor.execute(() -> Binder.withCleanCallingIdentity(r));
    }

    private void notifyRemoteServiceConnected() {
        logd("notifyRemoteServiceConnected");
        if (mLocalListener != null) {
            runWithExecutor(() -> mLocalListener.onRemoteServiceConnected());
            mShouldNotifyRemoteServiceConnected.set(false);
        } else {
            mShouldNotifyRemoteServiceConnected.set(true);
        }
    }

    /**
     * Log the message to the radio buffer with {@code DEBUG} priority.
     *
     * @param log The message to log.
     */
    private static void logd(@NonNull String log) {
        Log.d(TAG, log);
    }

    /**
     * Log with error attribute
     *
     * @param s is string log
     */
    protected void loge(@NonNull String s) {
        Log.e(TAG, s);
    }
}
