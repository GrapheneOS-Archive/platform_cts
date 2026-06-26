/*
 * Copyright (C) 2015 The Android Open Source Project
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
import android.widget.TextView;

import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.audiolib.AudioDeviceUtils;
import com.android.cts.verifier.audio.base.AudioTestBaseActivity;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.SkipReason;

abstract class AudioWiredDeviceBaseActivity extends AudioTestBaseActivity {
    private static final String TAG = AudioWiredDeviceBaseActivity.class.getSimpleName();

    protected boolean mSupportsWiredPeripheral = false;
    protected String mConnectedPeripheralName;
    protected boolean mPlugIntentReceived = false;

    protected void enableTestButtons(boolean enabled) {}

    protected abstract boolean calculatePass();

    private BroadcastReceiver mPluginReceiver = new PluginBroadcastReceiver();

    @Override
    public void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(Intent.ACTION_HEADSET_PLUG);
        registerReceiver(mPluginReceiver, filter);
    }

    @Override
    public void onPause() {
        unregisterReceiver(mPluginReceiver);
        super.onPause();
    }

    //
    // UI Helpers
    //
    protected void setup() {
        mSupportsWiredPeripheral =
                AudioDeviceUtils.supportsAnalogHeadset(this) == AudioDeviceUtils.SUPPORTSDEVICE_YES
                        || AudioDeviceUtils.supportsUsbAudio(this)
                                == AudioDeviceUtils.SUPPORTSDEVICE_YES;

        TextView tv = (TextView) findViewById(R.id.audio_wired_port_support_status);
        if (!mSupportsWiredPeripheral) {
            showSkipDialog(R.string.skip_reason_lacks_support_template, "Wired Peripheral");
            if (tv != null) {
                tv.setText(getResources().getString(R.string.audio_wired_support_not_detected));
            }
        } else {
            if (tv != null) {
                tv.setText(getResources().getString(R.string.audio_wired_support_detected));
            }
        }
        enableTestButtons(mSupportsWiredPeripheral);
    }

    public class PluginBroadcastReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            mPlugIntentReceived = true;
            updateTestState();
        }
    }

    protected void updateTestState() {
        if (!mSupportsWiredPeripheral) {
            markAsSkipped(SkipReason.WIRED_PERIPHERAL_UNSUPPORTED);
            return;
        }

        if (hasRun()) {
            if (calculatePass()) {
                markAsPassed(null);
            } else {
                markAsFailed(null);
            }
        } else {
            resetTestStatus();
        }
    }
}
