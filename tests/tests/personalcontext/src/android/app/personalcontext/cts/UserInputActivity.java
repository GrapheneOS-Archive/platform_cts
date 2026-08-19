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

package android.app.personalcontext.cts;

import android.app.Activity;
import android.os.Bundle;
import android.personalcontext.cts.R;
import android.widget.EditText;

/** Test activity displaying an EditText to verify UserInputHint generation. */
public class UserInputActivity extends Activity {
    public static final String UPDATED_TEXT = "Updated Search Query";

    private EditText mEditText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.user_input_activity);
        mEditText = findViewById(R.id.search_input);
    }

    public EditText getEditText() {
        return mEditText;
    }
}
