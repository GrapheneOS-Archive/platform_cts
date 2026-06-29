/*
 * Copyright (C) 2016 The Android Open Source Project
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

package android.text.method.cts;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;

/**
 * An EditText that returns null for onCreateInputConnection.
 */
public class EditTextNoIme extends EditText {

    public EditTextNoIme(Context context) {
        super(context);
    }

    public EditTextNoIme(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public EditTextNoIme(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public EditTextNoIme(Context context, AttributeSet attrs, int defStyleAttr,
                         int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    private boolean mSimulatePhysicalKeyboard;

    public void setSimulatePhysicalKeyboard(boolean physical) {
        mSimulatePhysicalKeyboard = physical;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (mSimulatePhysicalKeyboard && event.getDeviceId() < 0) {
            KeyEvent physicalEvent = new KeyEvent(
                    event.getDownTime(), event.getEventTime(), event.getAction(),
                    event.getKeyCode(), event.getRepeatCount(), event.getMetaState(),
                    1, event.getScanCode(), event.getFlags(), event.getSource());
            return super.dispatchKeyEvent(physicalEvent);
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        return null;
    }
}
