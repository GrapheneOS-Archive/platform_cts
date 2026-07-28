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

import android.app.AlertDialog;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.widget.TextView;

import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.audiolib.AudioDeviceUtils;
import com.android.cts.verifier.audio.base.AudioTestBaseActivity;
import com.android.cts.verifier.audio.peripheralprofile.PeripheralProfile;
import com.android.cts.verifier.audio.peripheralprofile.ProfileManager;

import java.util.LinkedHashMap;
import java.util.Map;

public abstract class USBAudioPeripheralActivity extends AudioTestBaseActivity {
    private static final String TAG = "USBAudioPeripheralActivity";
    private static final boolean DEBUG = false;

    // Host Mode Support
    protected boolean mHasHostMode;

    // Profile
    protected ProfileManager mProfileManager = new ProfileManager();
    protected PeripheralProfile mSelectedProfile;

    // Peripheral
    private AudioManager mAudioManager;
    private ConnectListener mConnectionListener;

    protected boolean mIsPeripheralAttached;
    protected AudioDeviceInfo mOutputDevInfo;
    protected AudioDeviceInfo mInputDevInfo;

    protected final boolean mIsMandatedRequired;

    // Widgets
    private TextView mProfileNameTx;
    private TextView mProfileDescriptionTx;

    private TextView mPeripheralNameTx;

    public String getConnectedAudioPeripheralName() {
        String deviceName = "NO_DEVICE";
        if (mIsPeripheralAttached) {
            if (mOutputDevInfo != null) {
                deviceName = mOutputDevInfo.getProductName().toString();
            } else if (mInputDevInfo != null) {
                deviceName = mInputDevInfo.getProductName().toString();
            }
        }
        return deviceName;
    }

    public AudioManager getAudioManager() {
        return mAudioManager;
    }

    public USBAudioPeripheralActivity(boolean mandatedRequired) {
        // determine if to show "UNSUPPORTED" if the mandated peripheral is required.
        mIsMandatedRequired = mandatedRequired;

        mProfileManager.loadProfiles();
    }

    protected boolean checkIfAttachedPeripheralIsSupported() {
        if (mIsMandatedRequired) {
            return mSelectedProfile != null;
        } else {
            return true;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mAudioManager = getSystemService(AudioManager.class);
        mConnectionListener = new ConnectListener();

        mHasHostMode =
                AudioDeviceUtils.supportsUsbAudio(this) == AudioDeviceUtils.SUPPORTSDEVICE_YES;
    }

    @Override
    public void onStart() {
        super.onStart();
        mAudioManager.registerAudioDeviceCallback(mConnectionListener, null);
    }

    @Override
    public void onStop() {
        mAudioManager.unregisterAudioDeviceCallback(mConnectionListener);
        super.onStop();
    }

    protected void connectPeripheralStatusWidgets() {
        mProfileNameTx = (TextView)findViewById(R.id.uap_profileNameTx);
        mProfileDescriptionTx =
            (TextView)findViewById(R.id.uap_profileDescriptionTx);
        mPeripheralNameTx = (TextView)findViewById(R.id.uap_peripheralNameTx);
    }

    private void showProfileStatus() {
        if (DEBUG) {
            Log.d(TAG, "showProfileStatus()" + (mSelectedProfile != null));
        }
        if (mSelectedProfile != null) {
            mProfileNameTx.setText(mSelectedProfile.getName());
            mProfileDescriptionTx.setText(mSelectedProfile.getDescription());
        } else {
            mProfileNameTx.setText("");
            mProfileDescriptionTx.setText("");
        }
    }

    private void showPeripheralStatus() {
        if (mIsPeripheralAttached) {
            String productName = "";
            if (mOutputDevInfo != null) {
                productName = mOutputDevInfo.getProductName().toString();
            } else if (mInputDevInfo != null) {
                productName = mInputDevInfo.getProductName().toString();
            }
            String ctrlText;
            if (mSelectedProfile == null && mIsMandatedRequired) {
                ctrlText = productName + " - UNSUPPORTED";
            } else {
                ctrlText = productName;
            }
            mPeripheralNameTx.setText(ctrlText);
        } else {
            mPeripheralNameTx.setText("Disconnected");
        }
    }

    /**
     * Helper method to extract ALSA card number from AudioDeviceInfo address.
     * USB audio devices usually have address formatted as "card=X;device=Y"
     */
    private String getUsbCardNumber(AudioDeviceInfo devInfo) {
        if (devInfo == null) {
            return null;
        }
        String address = devInfo.getAddress();
        if (TextUtils.isEmpty(address)) {
            return null;
        }
        int cardIndex = address.indexOf("card=");
        if (cardIndex != -1) {
            int endIndex = address.indexOf(";", cardIndex);
            if (endIndex == -1) {
                endIndex = address.length();
            }
            return address.substring(cardIndex + 5, endIndex); // Extract "X"
        }
        return null;
    }

    /**
     * Helper container to hold a paired output and input on the same ALSA card.
     */
    private static class UsbAudioDevicePair {
        AudioDeviceInfo output;
        AudioDeviceInfo input;
        boolean isCompletePair() {
            return output != null && input != null;
        }
    }

    private void scanPeripheralList(AudioDeviceInfo[] devices) {
        // Can't just use the first record because then we will only get
        // Source OR sink, not both even on devices that are both.
        mOutputDevInfo = null;
        mInputDevInfo = null;

        // Map from ALSA card number (or address as fallback) to its input/output pair.
        // LinkedHashMap preserves the insertion order from the devices array.
        Map<String, UsbAudioDevicePair> devicePairs = new LinkedHashMap<>();
        AudioDeviceInfo fallbackOutput = null;
        AudioDeviceInfo fallbackInput = null;

        // 1. Single pass to group USB devices by ALSA card number and record fallbacks.
        for (AudioDeviceInfo devInfo : devices) {
            if (devInfo.getType() != AudioDeviceInfo.TYPE_USB_DEVICE &&
                devInfo.getType() != AudioDeviceInfo.TYPE_USB_HEADSET) {
                continue;
            }
            if (devInfo.isSink() && fallbackOutput == null) {
                fallbackOutput = devInfo;
            }
            if (devInfo.isSource() && fallbackInput == null) {
                fallbackInput = devInfo;
            }
            String cardId = getUsbCardNumber(devInfo);
            if (cardId == null) {
                Log.w(TAG, "USB device with address " + devInfo.getAddress()
                        + " does not have a parsable card number. Using full address for grouping.");
                cardId = devInfo.getAddress();
            }
            if (TextUtils.isEmpty(cardId)) {
                continue;
            }
            UsbAudioDevicePair pair = devicePairs.get(cardId);
            if (pair == null) {
                pair = new UsbAudioDevicePair();
                devicePairs.put(cardId, pair);
            }
            if (devInfo.isSink() && pair.output == null) {
                pair.output = devInfo;
            }
            if (devInfo.isSource() && pair.input == null) {
                pair.input = devInfo;
            }
        }

        // 2. Look for a complete pair (both output and input on the same physical ALSA card).
        for (UsbAudioDevicePair pair : devicePairs.values()) {
            if (pair.isCompletePair()) {
                mOutputDevInfo = pair.output;
                mInputDevInfo = pair.input;
                break;
            }
        }

        // 3. Fallback to the first available sink and source if no complete pair exists.
        if (mOutputDevInfo == null || mInputDevInfo == null) {
            mOutputDevInfo = fallbackOutput;
            mInputDevInfo = fallbackInput;
        }

        mIsPeripheralAttached = mOutputDevInfo != null || mInputDevInfo != null;
        if (DEBUG) {
            Log.d(TAG, "mIsPeripheralAttached: " + mIsPeripheralAttached);
        }

        // any associated profiles?
        if (mIsPeripheralAttached) {
            if (mOutputDevInfo != null) {
                mSelectedProfile =
                    mProfileManager.getProfile(mOutputDevInfo.getProductName().toString());
            } else if (mInputDevInfo != null) {
                mSelectedProfile =
                    mProfileManager.getProfile(mInputDevInfo.getProductName().toString());
            }
        } else {
            mSelectedProfile = null;
        }
    }

    private AlertDialog mAlertDialog;
    void showAlertForUnvalidatedPeripheral() {
        if (mAlertDialog != null && mAlertDialog.isShowing()) {
            return;
        }

        AlertDialog.Builder builder =
                new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
        builder.setTitle(R.string.usb_midi_unvalidated_peripheral_title);
        builder.setMessage(R.string.usb_midi_unvalidated_peripheral_message);
        builder.setPositiveButton(android.R.string.ok, null);

        AlertDialog dialog = builder.show();
        mAlertDialog = dialog;

        TextView messageView = (TextView) dialog.findViewById(android.R.id.message);
        if (messageView != null) {
            messageView.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        }
    }

    private class ConnectListener extends AudioDeviceCallback {
        /*package*/ ConnectListener() {}

        //
        // AudioDevicesManager.OnDeviceConnectionListener
        //
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            // Log.i(TAG, "onAudioDevicesAdded() num:" + addedDevices.length);

            scanPeripheralList(mAudioManager.getDevices(AudioManager.GET_DEVICES_ALL));

            showProfileStatus();
            showPeripheralStatus();
            updateConnectStatus();

            if (mIsPeripheralAttached && mSelectedProfile == null) {
                showAlertForUnvalidatedPeripheral();
            }
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            // Log.i(TAG, "onAudioDevicesRemoved() num:" + removedDevices.length);

            scanPeripheralList(mAudioManager.getDevices(AudioManager.GET_DEVICES_ALL));

            showProfileStatus();
            showPeripheralStatus();
            updateConnectStatus();
        }
    }

    abstract public void updateConnectStatus();
}

