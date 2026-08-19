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

import android.app.personalcontext.hint.AutofillInlineRequestHint;
import android.content.ComponentName;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.service.personalcontext.Flags;
import android.service.personalcontext.cts.TestAugmentedAutofillService;
import android.view.autofill.AutofillId;

import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.SystemUtil;
import com.android.cts.mockime.ImeSettings;
import com.android.cts.mockime.MockImeSession;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Build/Install/Run: atest CtsPersonalContextTestCases:AutofillInlineRequestHintFlowTest */
@RequiresFlagsEnabled({
    Flags.FLAG_ALLOW_UNDERSTANDER_REGISTRATION,
    Flags.FLAG_SURFACE_BASED_WORKFLOWS,
    Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE,
    Flags.FLAG_ENABLE_AUGMENTED_AUTOFILL_DESTINATION
})
@RunWith(BedsteadJUnit4.class)
public class AutofillInlineRequestHintFlowTest extends ContextHintFlowTestBase {
    private static final long TEMPORARY_AUGMENTED_SERVICE_DURATION_MS = 120_000;

    private MockImeSession mMockImeSession;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();

        // Configure temporary augmented autofill service
        final String serviceName =
                mContext.getPackageName() + "/" + TestAugmentedAutofillService.class.getName();
        SystemUtil.runShellCommand(
                "cmd autofill set temporary-augmented-service "
                        + mContext.getUserId()
                        + " "
                        + serviceName
                        + " "
                        + String.valueOf(TEMPORARY_AUGMENTED_SERVICE_DURATION_MS));

        // Initialize MockIME with inline suggestions enabled
        final ImeSettings.Builder imeSettings =
                new ImeSettings.Builder().setInlineSuggestionsEnabled(true);
        mMockImeSession =
                MockImeSession.create(
                        mContext,
                        InstrumentationRegistry.getInstrumentation().getUiAutomation(),
                        imeSettings);
    }

    @After
    @Override
    public void tearDown() throws Exception {
        if (mMockImeSession != null) {
            mMockImeSession.close();
        }
        SystemUtil.runShellCommand(
                "cmd autofill set temporary-augmented-service " + mContext.getUserId());
        super.tearDown();
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.hint.AutofillInlineRequestHint#getActivityComponent",
                "android.app.personalcontext.hint.AutofillInlineRequestHint#getFocusedId",
                "android.app.personalcontext.hint.AutofillInlineRequestHint"
                        + "#getInlineSuggestionsRequest",
                "android.app.personalcontext.hint.AutofillInlineRequestHint#getSessionId"
            })
    @Test
    public void
            testAutofillInlineActivityFocused_agentUnderstanderReceivesAutofillInlineRequestHint()
                    throws Exception {
        final AutofillId[] targetAutofillId = new AutofillId[1];
        try (HintWaiter<AutofillInlineRequestHint> waiter =
                        listenForHint(AutofillInlineRequestHint.class);
                ActivityScenario<AutofillInlineActivity> scenario =
                        ActivityScenario.launch(AutofillInlineActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        targetAutofillId[0] = activity.getEditText().getAutofillId();
                        activity.getEditText().requestFocus();
                    });

            final AutofillInlineRequestHint receivedHint = waiter.await();
            assertThat(receivedHint).isNotNull();
            assertThat(receivedHint.getActivityComponent())
                    .isEqualTo(
                            new ComponentName(
                                    mContext.getPackageName(),
                                    AutofillInlineActivity.class.getName()));
            assertThat(receivedHint.getFocusedId()).isEqualTo(targetAutofillId[0]);
            assertThat(receivedHint.getInlineSuggestionsRequest()).isNotNull();
        }
    }
}
