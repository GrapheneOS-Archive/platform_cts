/*
 * Copyright (C) 2017 The Android Open Source Project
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

import static com.android.cts.verifier.TestListActivity.getDisplayMode;
import static com.android.cts.verifier.TestListAdapter.setTestNameSuffix;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Resources;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;

import com.android.cts.verifier.R; // needed to access resource in CTSVerifier project namespace.
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.SkipReason;

public class USBAudioPeripheralButtonsActivity extends USBAudioPeripheralActivity {
    private static final String TAG = "USBAudioPeripheralButtonsActivity";

    private static final String ACTION_VOLUME_CHANGED =
            "android.media.VOLUME_CHANGED_ACTION";
    private static final String EXTRA_VOLUME_STREAM_TYPE =
            "android.media.EXTRA_VOLUME_STREAM_TYPE";
    private static final String EXTRA_VOLUME_STREAM_VALUE =
            "android.media.EXTRA_VOLUME_STREAM_VALUE";
    private static final String EXTRA_PREV_VOLUME_STREAM_VALUE =
            "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE";

    // State
    private boolean mHasBtnA;
    private boolean mHasBtnB;
    private boolean mHasBtnC;
    private boolean mIsVolumeFixed;

    private int mOriginalVolume = -1;
    private boolean mVolumeChanged = false;
    private boolean mExpectInitialVolumeChange = false;
    private BroadcastReceiver mVolumeReceiver;

    // Widgets
    private TextView mBtnALabelTxt;
    private TextView mBtnBLabelTxt;
    private TextView mBtnCLabelTxt;

    private TextView mBtnAStatusTxt;
    private TextView mBtnBStatusTxt;
    private TextView mBtnCStatusTxt;

    public USBAudioPeripheralButtonsActivity() {
        super(false); // Mandated peripheral is NOT required
    }

    private void showDisableAssistantDialog() {
        AlertDialog.Builder builder =
                new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
        builder.setTitle(getResources().getString(R.string.uapButtonsDisableAssistantTitle));
        builder.setMessage(getResources().getString(R.string.uapButtonsDisableAssistant));
        builder.setPositiveButton(android.R.string.ok,
            new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {}
         });
        builder.setIcon(android.R.drawable.ic_dialog_alert);
        builder.show();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.uap_buttons_panel);

        mRequireReportLogToPass = true;

        mIsVolumeFixed = getAudioManager().isVolumeFixed();

        connectPeripheralStatusWidgets();

        mBtnALabelTxt = (TextView)findViewById(R.id.uap_buttonsBtnALabelTx);
        mBtnBLabelTxt = (TextView)findViewById(R.id.uap_buttonsBtnBLabelTx);
        mBtnCLabelTxt = (TextView)findViewById(R.id.uap_buttonsBtnCLabelTx);

        mBtnAStatusTxt = (TextView)findViewById(R.id.uap_buttonsBtnAStatusTx);
        mBtnBStatusTxt = (TextView)findViewById(R.id.uap_buttonsBtnBStatusTx);
        mBtnCStatusTxt = (TextView)findViewById(R.id.uap_buttonsBtnCStatusTx);

        if (mIsVolumeFixed) {
            mBtnALabelTxt.setVisibility(View.GONE);
            mBtnAStatusTxt.setVisibility(View.GONE);
            mBtnBLabelTxt.setVisibility(View.GONE);
            mBtnBStatusTxt.setVisibility(View.GONE);
            mBtnCLabelTxt.setVisibility(View.GONE);
            mBtnCStatusTxt.setVisibility(View.GONE);
        }

        setPassFailButtonClickListeners();
        setInfoResources(R.string.usbaudio_buttons_test, R.string.usbaudio_buttons_info, -1);

        showDisableAssistantDialog();

        if (!mHasHostMode) {
            showSkipDialog(R.string.skip_reason_lacks_support_template, "USB Audio");
        }
        updateTestState();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!mIsVolumeFixed) {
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

                                    if (mIsPeripheralAttached) {
                                        // If volume level increased, Volume UP key was pressed
                                        if (newVol > prevVol) {
                                            mHasBtnB = true;
                                        // If volume level decreased, Volume DOWN key was pressed
                                        } else if (newVol < prevVol) {
                                            mHasBtnC = true;
                                        }
                                        showButtonsState();
                                        updateTestState();
                                    }
                                }
                            }
                        }
                    };
            IntentFilter filter = new IntentFilter(ACTION_VOLUME_CHANGED);
            registerReceiver(mVolumeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        }
    }

    @Override
    public void onStop() {
        if (!mIsVolumeFixed && mVolumeChanged && mIsPeripheralAttached) {
            getAudioManager().setStreamVolume(AudioManager.STREAM_MUSIC, mOriginalVolume, 0);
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

    private void showButtonsState() {
        int ctrlColor = mIsPeripheralAttached ? Color.WHITE : Color.GRAY;
        mBtnALabelTxt.setTextColor(ctrlColor);
        mBtnAStatusTxt.setTextColor(ctrlColor);
        mBtnBLabelTxt.setTextColor(ctrlColor);
        mBtnBStatusTxt.setTextColor(ctrlColor);
        mBtnCLabelTxt.setTextColor(ctrlColor);
        mBtnCStatusTxt.setTextColor(ctrlColor);

        mBtnAStatusTxt.setText(getString(
            mHasBtnA ? R.string.uapButtonsRecognized : R.string.uapButtonsNotRecognized));
        mBtnBStatusTxt.setText(getString(
            mHasBtnB ? R.string.uapButtonsRecognized : R.string.uapButtonsNotRecognized));
        mBtnCStatusTxt.setText(getString(
            mHasBtnC ? R.string.uapButtonsRecognized : R.string.uapButtonsNotRecognized));

        updateTestState();
    }

    private void updateTestState() {
        if (!mHasHostMode) {
            markAsSkipped(SkipReason.USB_HOST_MODE_UNSUPPORTED);
            return;
        }
        if (hasRun()) {
            boolean hasPassedTest = mIsVolumeFixed || (mHasBtnA && mHasBtnB && mHasBtnC);
            Log.i(TAG, "match:" + hasPassedTest + " isVolumeFixed:" + mIsVolumeFixed);
            if (hasPassedTest) {
                markAsPassed(null);
            } else {
                markAsFailed(null);
            }
        } else {
            resetTestStatus();
        }
    }

    // Note: Volume key events may not reach onKeyDown() if they are
    // intercepted by PhoneWindowManager (e.g., on devices where
    // config_handleVolumeKeysInWindowManager is true). In such cases,
    // volume changes are instead detected via mVolumeReceiver's
    // VOLUME_CHANGED_ACTION broadcast listener.
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Log.i(TAG, "onKeyDown(" + keyCode + ")");
        switch (keyCode) {
        // Function A control event
        case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            mHasBtnA = true;
            break;

        // Function B control event
        case KeyEvent.KEYCODE_VOLUME_UP:
            mHasBtnB = true;
            break;

        // Function C control event
        case KeyEvent.KEYCODE_VOLUME_DOWN:
            mHasBtnC = true;
            break;
        }

        showButtonsState();
        updateTestState();

        return super.onKeyDown(keyCode, event);
    }

    //
    // USBAudioPeripheralActivity
    //
    @Override
    public void updateConnectStatus() {
        mHasBtnA = mHasBtnB = mHasBtnC = false;
        if (!mIsVolumeFixed && mIsPeripheralAttached && !mVolumeChanged) {
            mOriginalVolume = getAudioManager().getStreamVolume(AudioManager.STREAM_MUSIC);
            int minVol = getAudioManager().getStreamMinVolume(AudioManager.STREAM_MUSIC);
            int targetVol = minVol + 1;
            if (mOriginalVolume != targetVol) {
                mExpectInitialVolumeChange = true;
                getAudioManager().setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0);
                mVolumeChanged = true;
            }
        }
        showButtonsState();
        updateTestState();
    }

    @Override
    public String getTestId() {
        return setTestNameSuffix(getDisplayMode(), getClass().getName());
    }

    @Override
    public AudioMetricsRecord.MetricsRecordCase getMetricRecordType() {
        return AudioMetricsRecord.MetricsRecordCase.USB_AUDIO_PERIPHERAL_BUTTONS;
    }

    @Override
    public boolean hasRun() {
        return mIsPeripheralAttached;
    }

    @Override
    public void recordAudioMetrics(AudioMetricsRecord.Builder recordBuilder) {
        var builder =
                CtsVerifierAudioTestCases.UsbAudioPeripheralButtons.newBuilder()
                        .setClaimsHostMode(mHasHostMode)
                        .setButtonPlayPause(mHasBtnA)
                        .setButtonVolumeUp(mHasBtnB)
                        .setButtonVolumeDown(mHasBtnC)
                        .setDeviceName(getConnectedAudioPeripheralName());

        recordBuilder.setUsbAudioPeripheralButtons(builder.build());
    }
}

