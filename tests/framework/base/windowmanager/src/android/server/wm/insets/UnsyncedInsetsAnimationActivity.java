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

package android.server.wm.insets;

import static android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE;
import static android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
import static android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;

import android.os.Bundle;
import android.os.SystemClock;
import android.server.wm.WindowManagerTestBase.FocusableActivity;
import android.view.View;
import android.view.WindowInsetsAnimation;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class UnsyncedInsetsAnimationActivity extends FocusableActivity {

    private final String mEditTextMarker =
            "android.server.wm.insets.UnsyncedInsetsAnimationActivity"
                    + SystemClock.elapsedRealtimeNanos();

    public final List<WindowInsetsAnimation.Bounds> mStartBounds = new ArrayList<>();

    public LinearLayout mView;
    public View mChild;
    public EditText mEditor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mView = new LinearLayout(this);
        mChild = new TextView(this);
        mEditor = new EditText(this);
        mEditor.setPrivateImeOptions(mEditTextMarker);
        mView.addView(mChild);
        mView.addView(mEditor);

        setContentView(mView);

        getWindow().setDecorFitsSystemWindows(false);
        getWindow().getAttributes().layoutInDisplayCutoutMode =
                LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setSoftInputMode(SOFT_INPUT_STATE_HIDDEN);
        getWindow()
                .getDecorView()
                .getWindowInsetsController()
                .setSystemBarsBehavior(BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        mEditor.requestFocus();
    }
}
