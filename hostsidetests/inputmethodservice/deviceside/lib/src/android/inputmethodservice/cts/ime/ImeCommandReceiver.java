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

package android.inputmethodservice.cts.ime;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.inputmethodservice.InputMethodService;
import android.inputmethodservice.cts.common.ImeCommandConstants;
import android.inputmethodservice.cts.ime.ImeCommandReceiver.ImeCommandCallbacks;
import android.util.Log;

/**
 * {@link ImeCommandConstants#ACTION_IME_COMMAND} intent receiver.
 */
final class ImeCommandReceiver<T extends InputMethodService & ImeCommandCallbacks>
        extends BroadcastReceiver {

    private static final boolean DEBUG = false;

    interface ImeCommandCallbacks {
        /**
         * Callback method for {@link ImeCommandConstants#COMMAND_SWITCH_INPUT_METHOD} intent.
         *
         * @param imeId IME id to switch.
         */
        void commandSwitchInputMethod(String imeId);
    }

    private T mIme;

    void register(T ime) {
        mIme = ime;
        ime.registerReceiver(this, new IntentFilter(ImeCommandConstants.ACTION_IME_COMMAND),
                Context.RECEIVER_EXPORTED);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        final String command = intent.getStringExtra(ImeCommandConstants.EXTRA_COMMAND);
        if (DEBUG) {
            Log.d(mIme.getClass().getSimpleName(), "onReceive: command=" + command);
        }

        switch (command) {
            case ImeCommandConstants.COMMAND_SWITCH_INPUT_METHOD: {
                final String imeId = getString1(intent);
                mIme.commandSwitchInputMethod(imeId);
                return;
            }
            case ImeCommandConstants.COMMAND_SWITCH_TO_NEXT_INPUT: {
                mIme.switchToNextInputMethod(false);
                return;
            }
            case ImeCommandConstants.COMMAND_SWITCH_TO_PREVIOUS_INPUT: {
                mIme.switchToPreviousInputMethod();
                return;
            }
            default: {
                throw new UnsupportedOperationException("Unknown IME command: " + command);
            }
        }
    }

    private static String getString1(Intent intent) {
        return intent.getStringExtra(ImeCommandConstants.EXTRA_ARG_STRING1);
    }
}
