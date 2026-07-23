/*
 * Copyright (C) 2020 The Android Open Source Project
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

package com.android.cts.verifier.audio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;

import com.android.compatibility.common.util.CddTest;
import com.android.cts.verifier.audio.base.AudioTestBaseActivity;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.SkipReason;
import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.audiolib.AudioDeviceUtils;
import com.android.cts.verifier.audio.audiolib.AudioSystemFlags;
import com.android.cts.verifier.audio.audiolib.DisplayUtils;

@CddTest(requirement = "7.8.2.1/C-1-1,C-1-2,C-1-3,C-1-4,C-2-1")
public class AnalogHeadsetAudioActivity
        extends AudioTestBaseActivity {
    private static final String TAG = AnalogHeadsetAudioActivity.class.getSimpleName();
    private static final boolean DEBUG = false;

    private static final String ACTION_VOLUME_CHANGED =
            "android.media.VOLUME_CHANGED_ACTION";
    private static final String EXTRA_VOLUME_STREAM_TYPE =
            "android.media.EXTRA_VOLUME_STREAM_TYPE";
    private static final String EXTRA_VOLUME_STREAM_VALUE =
            "android.media.EXTRA_VOLUME_STREAM_VALUE";
    private static final String EXTRA_PREV_VOLUME_STREAM_VALUE =
            "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE";

    private AudioManager    mAudioManager;
    private ConnectListener mConnectListener;
    private boolean mIsTVOrFixedVolume;

    // UI
    private TextView mHeadsetStatusTxt;

    private TextView mButtonsPromptTxt;
    private TextView mHeadsetHookText;
    private TextView mHeadsetVolUpText;
    private TextView mHeadsetVolDownText;

    // Devices
    int mHeadsetSupport;

    private AudioDeviceInfo mHeadsetDeviceInfo;

    // Buttons
    private boolean mHasHeadsetHook;
    private boolean mHasPlayPause;
    private boolean mHasVolUp;
    private boolean mHasVolDown;

    private TextView mResultsTxt;

    // ReportLog Schema
    private static final String SECTION_ANALOG_HEADSET = "analog_headset_activity";
    private static final String KEY_HAS_HEADSET_PORT = "has_headset_port";
    private static final String KEY_CLAIMS_HEADSET_PORT = "claims_headset_port";
    private static final String KEY_HEADSET_CONNECTED = "headset_connected";
    private static final String KEY_KEYCODE_HEADSETHOOK = "keycode_headset_hook";
    private static final String KEY_KEYCODE_PLAY_PAUSE = "keycode_play_pause";
    private static final String KEY_KEYCODE_VOLUME_UP = "keycode_volume_up";
    private static final String KEY_KEYCODE_VOLUME_DOWN = "keycode_volume_down";

    public AnalogHeadsetAudioActivity() {
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.audio_headset_audio_activity);

        mAudioManager = getSystemService(AudioManager.class);
        mConnectListener = new ConnectListener();
        mIsTVOrFixedVolume = AudioSystemFlags.isTV(this) || mAudioManager.isVolumeFixed();

        mHeadsetStatusTxt = findViewById(R.id.headset_analog_jackstatus);

        // Keycodes
        mButtonsPromptTxt = findViewById(R.id.analog_headset_keycodes_prompt);
        mHeadsetHookText = findViewById(R.id.headset_keycode_headsethook);
        mHeadsetVolUpText = findViewById(R.id.headset_keycode_volume_up);
        mHeadsetVolDownText = findViewById(R.id.headset_keycode_volume_down);

        if (mIsTVOrFixedVolume) {
            mButtonsPromptTxt.setVisibility(View.GONE);
            mHeadsetHookText.setVisibility(View.GONE);
            mHeadsetVolUpText.setVisibility(View.GONE);
            mHeadsetVolDownText.setVisibility(View.GONE);
            findViewById(R.id.headset_keycodes).setVisibility(View.GONE);
        }

        mResultsTxt = findViewById(R.id.headset_results);

        showKeyMessagesState();

        setInfoResources(R.string.analog_headset_test, mIsTVOrFixedVolume
                ? R.string.analog_headset_test_info_tv : R.string.analog_headset_test_info, -1);

        mHeadsetSupport = AudioDeviceUtils.supportsAnalogHeadset(this);
        displayHeadsetSupport();

        setPassFailButtonClickListeners();
        updateTestState();
        if (mHeadsetSupport != AudioDeviceUtils.SUPPORTSDEVICE_YES) {
            showSkipDialog(R.string.skip_reason_lacks_support_template, "analog headset");
        }

        DisplayUtils.setKeepScreenOn(this, true);
    }

    private int mOriginalVolume = -1;
    private boolean mVolumeChanged = false;
    private boolean mExpectInitialVolumeChange = false;

    // Listens to system broadcasts for volume changes when PhoneWindowManager
    // intercepts volume keys (e.g. when config_handleVolumeKeysInWindowManager is true).
    // It compares the new and previous volume levels sent by AudioService to infer whether
    // Volume Up or Volume Down was pressed, updating mHasVolUp and mHasVolDown accordingly.
    // It is safe to use alongside the current onKeyDown() method because it only sets values to
    // true.
    //
    // See onKeyDown() for the alternative, non-intercepted input path.
    private BroadcastReceiver mVolumeReceiver;

    @Override
    public void onStart() {
        super.onStart();
        mAudioManager.registerAudioDeviceCallback(mConnectListener, null);
        if (!mIsTVOrFixedVolume) {
            mVolumeReceiver =
                    new BroadcastReceiver() {
                        @Override
                        public void onReceive(Context context, Intent intent) {
                            if (ACTION_VOLUME_CHANGED.equals(intent.getAction())) {
                                int streamType =
                                        intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1);
                                if (streamType == AudioManager.STREAM_MUSIC) {
                                    int newVol =
                                            intent.getIntExtra(EXTRA_VOLUME_STREAM_VALUE, -1);
                                    int prevVol =
                                            intent.getIntExtra(
                                                    EXTRA_PREV_VOLUME_STREAM_VALUE, -1);

                                    // Ignore initial VOLUME_CHANGED_ACTION broadcast generated
                                    // by setup setStreamVolume calls.
                                    if (mExpectInitialVolumeChange) {
                                        mExpectInitialVolumeChange = false;
                                        return;
                                    }

                                    if (mHeadsetDeviceInfo != null) {
                                        // If volume level increased, Volume UP key was pressed
                                        if (newVol > prevVol) {
                                            mHasVolUp = true;
                                        // If volume level decreased, Volume DOWN key was pressed
                                        } else if (newVol < prevVol) {
                                            mHasVolDown = true;
                                        }
                                        showKeyMessagesState();
                                        updateTestState();
                                    }
                                }
                            }
                        }
                    };
            IntentFilter filter = new IntentFilter(ACTION_VOLUME_CHANGED);
            registerReceiver(mVolumeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);

            scanPeripheralList(mAudioManager.getDevices(AudioManager.GET_DEVICES_ALL));
            resetButtonMessages();
        }
    }

    @Override
    public void onStop() {
        mAudioManager.unregisterAudioDeviceCallback(mConnectListener);
        if (!mIsTVOrFixedVolume && mVolumeChanged && mHeadsetDeviceInfo != null) {
            mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, mOriginalVolume, 0);
            mOriginalVolume = -1;
            mVolumeChanged = false;
        }
        if (mVolumeReceiver != null) {
            try {
                unregisterReceiver(mVolumeReceiver);
            } catch (IllegalArgumentException e) {
                Log.w(TAG, "Error unregistering mVolumeReceiver", e);
            }
            mVolumeReceiver = null;
        }
        super.onStop();
    }

    private void displayHeadsetSupport() {
        switch (mHeadsetSupport) {
            case AudioDeviceUtils.SUPPORTSDEVICE_NO:
                mHeadsetStatusTxt.setText(
                        getString(R.string.analog_headset_dutdoesntsupportheadset));
                break;

            case AudioDeviceUtils.SUPPORTSDEVICE_YES:
                mHeadsetStatusTxt.setText(getString(R.string.analog_headset_supportsheadset));
                break;

            case AudioDeviceUtils.SUPPORTSDEVICE_UNDETERMINED:
                mHeadsetStatusTxt.setText(getString(R.string.analog_headset_supportundertermined));
                break;
        }
    }

    private String generateStateString() {
        StringBuilder sb = new StringBuilder();

        if (mHeadsetSupport == AudioDeviceUtils.SUPPORTSDEVICE_UNDETERMINED) {
            sb.append(getString(R.string.analog_headset_heasdsetunknown));
        } else if (mHeadsetSupport == AudioDeviceUtils.SUPPORTSDEVICE_NO) {
            sb.append(getString(R.string.analog_headset_reportnojack));
        } else if (mHeadsetDeviceInfo == null) {
            sb.append(getString(R.string.analog_headset_connect_headset));
        } else if (!mIsTVOrFixedVolume
                && mHeadsetDeviceInfo != null
                && (!(mHasHeadsetHook || mHasPlayPause)
                        || !mHasVolUp || !mHasVolDown)) {
            sb.append(getString(R.string.analog_headset_test_buttons));
        } else {
            sb.append(getString(R.string.analog_headset_pass));
        }
        return sb.toString();
    }

    private void updateTestState() {
        if (mHeadsetSupport != AudioDeviceUtils.SUPPORTSDEVICE_YES) {
            mResultsTxt.setText(getString(R.string.analog_headset_nosupportpass));
            markAsSkipped(SkipReason.ANALOG_HEADSET_UNSUPPORTED);
        } else if (mHeadsetDeviceInfo == null) {
            mResultsTxt.setText(generateStateString());
            resetTestStatus();
        } else {
            boolean pass = mIsTVOrFixedVolume
                    || ((mHasHeadsetHook || mHasPlayPause) && mHasVolUp && mHasVolDown);
            mResultsTxt.setText(generateStateString());
            if (!hasRun()) {
                resetTestStatus();
            } else if (pass) {
                markAsPassed(null);
            } else {
                markAsFailed(null);
            }
        }
    }

    @Override
    public AudioMetricsRecord.MetricsRecordCase getMetricRecordType() {
        return AudioMetricsRecord.MetricsRecordCase.ANALOG_HEADSET_ACTIVITY;
    }

    @Override
    public boolean hasRun() {
        return mHeadsetDeviceInfo != null
                && (mIsTVOrFixedVolume
                        || mHasHeadsetHook
                        || mHasPlayPause
                        || mHasVolUp
                        || mHasVolDown);
    }

    @Override
    public void recordAudioMetrics(AudioMetricsRecord.Builder recordBuilder) {
        var builder =
                CtsVerifierAudioTestCases.AnalogHeadsetAudioActivity.newBuilder()
                        .setHasHeadsetPort(mHeadsetDeviceInfo != null ? 1 : 0)
                        .setHeadsetConnected(mHeadsetDeviceInfo != null ? 1 : 0)
                        .setKeycodeHeadsetHook(mHasHeadsetHook ? 1 : 0)
                        .setKeycodePlayPause(mHasPlayPause ? 1 : 0)
                        .setKeycodeVolumeUp(mHasVolUp ? 1 : 0)
                        .setKeycodeVolumeDown(mHasVolDown ? 1 : 0);

        recordBuilder.setAnalogHeadsetActivity(builder.build());
    }

    //
    // UI
    //
    private void resetButtonMessages() {
        mHasHeadsetHook = false;
        mHasPlayPause = false;
        mHasVolUp = false;
        mHasVolDown = false;
        if (!mIsTVOrFixedVolume && mHeadsetDeviceInfo != null && !mVolumeChanged) {
            mOriginalVolume = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            int minVol = mAudioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC);
            int targetVol = minVol + 1;
            if (mOriginalVolume != targetVol) {
                mExpectInitialVolumeChange = true;
                mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0);
                mVolumeChanged = true;
            }
        }
        showKeyMessagesState();
        updateTestState();
    }

    private void showKeyMessagesState() {
        mHeadsetHookText.setTextColor((mHasHeadsetHook || mHasPlayPause)
                ? Color.WHITE : Color.GRAY);
        mHeadsetVolUpText.setTextColor(mHasVolUp ? Color.WHITE : Color.GRAY);
        mHeadsetVolDownText.setTextColor(mHasVolDown ? Color.WHITE : Color.GRAY);
    }

    //
    // Devices
    //
    private void scanPeripheralList(AudioDeviceInfo[] devices) {
        mHeadsetDeviceInfo = null;
        for (AudioDeviceInfo devInfo : devices) {
            if (devInfo.getType() == AudioDeviceInfo.TYPE_WIRED_HEADSET) {
                mHeadsetDeviceInfo = devInfo;
                break;
            }
        }

        mResultsTxt.setText(generateStateString());
    }

    private class ConnectListener extends AudioDeviceCallback {
        /*package*/ ConnectListener() {}

        //
        // AudioDevicesManager.OnDeviceConnectionListener
        //
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            scanPeripheralList(mAudioManager.getDevices(AudioManager.GET_DEVICES_ALL));
            resetButtonMessages();
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            scanPeripheralList(mAudioManager.getDevices(AudioManager.GET_DEVICES_ALL));
            resetButtonMessages();
        }
    }

    //
    // Keycodes
    //
    // Note: Volume key events may not reach onKeyDown() if they are
    // intercepted by PhoneWindowManager (e.g., on devices where
    // config_handleVolumeKeysInWindowManager is true). In such cases,
    // volume changes are instead detected via mVolumeReceiver's
    // VOLUME_CHANGED_ACTION broadcast listener.
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (mHeadsetDeviceInfo != null) {
            // we have an analog headset plugged in
            switch (keyCode) {
                case KeyEvent.KEYCODE_HEADSETHOOK:
                    mHasHeadsetHook = true;
                    showKeyMessagesState();
                    updateTestState();
                    break;

                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    mHasPlayPause = true;
                    showKeyMessagesState();
                    updateTestState();
                    break;

                case KeyEvent.KEYCODE_VOLUME_UP:
                    mHasVolUp = true;
                    showKeyMessagesState();
                    updateTestState();
                    break;

                case KeyEvent.KEYCODE_VOLUME_DOWN:
                    mHasVolDown = true;
                    showKeyMessagesState();
                    updateTestState();
                    break;
            }
        }
        return super.onKeyDown(keyCode, event);
    }
}
