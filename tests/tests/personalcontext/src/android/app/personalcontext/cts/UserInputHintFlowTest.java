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

import static com.google.common.truth.Truth.assertThat;

import android.app.personalcontext.hint.UserInputHint;
import android.content.ComponentName;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.service.personalcontext.cts.EnableContentCaptureProcessingRule;
import android.view.contentcapture.ContentCaptureSession;
import android.widget.EditText;

import androidx.test.core.app.ActivityScenario;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Build/Install/Run: atest CtsPersonalContextTestCases:UserInputHintFlowTest */
@RequiresFlagsEnabled(
        android.view.contentcapture.flags.Flags.FLAG_ENABLE_CONTENT_CAPTURE_PROCESSING_SERVICE)
@RunWith(BedsteadJUnit4.class)
public class UserInputHintFlowTest extends ContextHintFlowTestBase {

    @Rule
    public final EnableContentCaptureProcessingRule mEnableContentCaptureProcessingRule =
            new EnableContentCaptureProcessingRule();

    @ApiTest(
            apis = {
                "android.app.personalcontext.hint.UserInputHint#getUserInputText",
                "android.app.personalcontext.hint.UserInputHint#getSourceAppActivityComponentName",
                "android.app.personalcontext.hint.UserInputText#getText",
                "android.app.personalcontext.hint.UserInputText#getFieldType",
                "android.app.personalcontext.hint.UserInputText#getUserInputTextSource"
            })
    @Test
    public void testUserInput_agentUnderstanderReceivesUserInputHint() throws Exception {
        try (HintWaiter<UserInputHint> waiter = listenForHint(UserInputHint.class);
                ActivityScenario<UserInputActivity> scenario =
                        ActivityScenario.launch(UserInputActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        // Trigger user input change
                        EditText searchInput = activity.getEditText();
                        searchInput.requestFocus();
                        searchInput.setText(UserInputActivity.UPDATED_TEXT);
                        ContentCaptureSession session = searchInput.getContentCaptureSession();
                        if (session != null) {
                            session.notifyViewTextChanged(
                                    searchInput.getAutofillId(), UserInputActivity.UPDATED_TEXT);
                            session.flush();
                        }
                    });

            final UserInputHint receivedHint = waiter.await();
            assertThat(receivedHint).isNotNull();
            assertThat(receivedHint.getSourceAppActivityComponentName())
                    .isEqualTo(
                            new ComponentName(
                                    mContext.getPackageName(), UserInputActivity.class.getName()));
            assertThat(receivedHint.getUserInputText()).isNotNull();
            assertThat(receivedHint.getUserInputText().getText())
                    .isEqualTo(UserInputActivity.UPDATED_TEXT);
        }
    }
}
