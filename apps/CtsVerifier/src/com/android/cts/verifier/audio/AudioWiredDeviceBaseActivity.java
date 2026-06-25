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

import android.widget.Button;
import android.widget.TextView;

import com.android.compatibility.common.util.ResultType;
import com.android.compatibility.common.util.ResultUnit;
import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.PassFailButtons;
import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.audiolib.AudioDeviceUtils;

abstract class AudioWiredDeviceBaseActivity extends PassFailButtons.Activity {
    private static final String TAG = AudioWiredDeviceBaseActivity.class.getSimpleName();

    protected boolean mSupportsWiredPeripheral = false;
    protected String mConnectedPeripheralName;

    protected void enableTestButtons(boolean enabled) {}

    protected abstract void calculatePass();

    // ReportLog schema
    private static final String KEY_WIRED_PORT_SUPPORTED = "wired_port_supported";
    protected static final String KEY_SUPPORTS_PERIPHERALS = "supports_wired_peripherals";
    protected static final String KEY_CONNECTED_PERIPHERAL = "connected_peripheral";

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

    //
    // PassFailButtons Overrides
    //
    @Override
    public boolean requiresReportLog() {
        return true;
    }

    @Override
    public String getReportFileName() {
        return PassFailButtons.AUDIO_TESTS_REPORT_LOG_NAME;
    }

    @Override
    public void recordTestResults() {
        super.recordTestResults();

        // Subclasses should submit after adding their data
        CtsVerifierReportLog reportLog = getReportLog();
        reportLog.addValue(
                KEY_WIRED_PORT_SUPPORTED,
                mSupportsWiredPeripheral,
                ResultType.NEUTRAL,
                ResultUnit.NONE);

        reportLog.addValue(
                KEY_CONNECTED_PERIPHERAL,
                mConnectedPeripheralName,
                ResultType.NEUTRAL,
                ResultUnit.NONE);
    }
}
