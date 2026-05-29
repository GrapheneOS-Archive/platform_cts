/*
 * Copyright (C) 2026 The Android Open Source Project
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

package android.security.cts.bug_465446148_testapp;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.view.autofill.AutofillManager;
import android.widget.Button;
import android.widget.EditText;

public class MainActivity extends Activity {
    private static final String TAG = "Bug_465446148";

    @Override
    public void startIntentSender(
            android.content.IntentSender intent,
            android.content.Intent fillInIntent,
            int flagsMask,
            int flagsValues,
            int extraFlags,
            android.os.Bundle options)
            throws android.content.IntentSender.SendIntentException {
        Log.d(TAG, "startIntentSender triggered, attempting to inject extras");
        android.content.Intent fillIntent = new android.content.Intent();
        fillIntent.putExtra("cmd", "exploit_triggered");
        super.startIntentSender(intent, fillIntent, flagsMask, flagsValues, extraFlags, options);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Create a simple layout programmatically to avoid needing XML resources.
        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setGravity(android.view.Gravity.CENTER);

        EditText editText = new EditText(this);
        editText.setId(R.id.edit_text_id);
        editText.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        editText.setAutofillHints(android.view.View.AUTOFILL_HINT_PASSWORD);
        editText.setMinimumHeight(200);
        layout.addView(
                editText,
                new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));

        editText.requestFocus();

        Button saveButton = new Button(this);
        saveButton.setId(R.id.save_button);
        saveButton.setText("Save");
        saveButton.setOnClickListener(
                v -> {
                    AutofillManager afm = getSystemService(AutofillManager.class);
                    if (afm != null) {
                        Log.d(TAG, "Calling afm.commit()");
                        afm.commit();
                    }
                });
        layout.addView(saveButton);

        setContentView(layout);
    }
}
