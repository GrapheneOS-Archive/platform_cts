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

import static com.android.cts.mockime.ImeEventStreamTestUtils.expectEvent;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.hint.AutofillInlineRequestHint;
import android.app.personalcontext.insight.AugmentedAutofillInsight;
import android.app.personalcontext.insight.AugmentedAutofillOptionInsight;
import android.app.personalcontext.insight.InsightDisplayDetails;
import android.content.ComponentName;
import android.graphics.drawable.Icon;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.service.personalcontext.Flags;
import android.service.personalcontext.cts.TestAugmentedAutofillService;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.autofill.AutofillId;
import android.view.inputmethod.InlineSuggestionsResponse;
import android.view.inputmethod.InputMethodManager;

import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.SystemUtil;
import com.android.cts.mockime.ImeEvent;
import com.android.cts.mockime.ImeEventStream;
import com.android.cts.mockime.ImeSettings;
import com.android.cts.mockime.MockImeSession;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Build/Install/Run: atest CtsPersonalContextTestCases:AutofillInlineRequestHintFlowTest */
@RequiresFlagsEnabled({
    Flags.FLAG_ALLOW_UNDERSTANDER_REGISTRATION,
    Flags.FLAG_SURFACE_BASED_WORKFLOWS,
    Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE,
    Flags.FLAG_ENABLE_AUGMENTED_AUTOFILL_DESTINATION,
    Flags.FLAG_ALLOW_NULL_AUTOFILL_VALUE_IN_HINT,
    Flags.FLAG_SERVICE_CLIENT_CLEANUP
})
@RunWith(BedsteadJUnit4.class)
public class AutofillInlineRequestHintFlowTest extends ContextHintFlowTestBase {
    private static final long DEFAULT_TIMEOUT_MS =
            TimeUnit.SECONDS.toMillis(DEFAULT_TIMEOUT_SECONDS);
    private static final long TEMPORARY_AUGMENTED_SERVICE_DURATION_MS = 120_000;
    private static final String SUGGESTION_TITLE = "Test Suggestion";
    private static final String SUGGESTION_SUBTITLE = "Test Subtitle";
    private static final String SUGGESTION_DESCRIPTION = "Test Description";
    private static final String SUGGESTION_HINT = "test_hint";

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

    @ApiTest(
            apis = {
                "android.app.personalcontext.insight.AugmentedAutofillInsight"
                        + "#AugmentedAutofillInsight",
                "android.app.personalcontext.insight.AugmentedAutofillOptionInsight.Builder"
                        + "#Builder",
                "android.app.personalcontext.insight.AugmentedAutofillOptionInsight.Builder"
                        + "#addInlineSuggestionHint",
                "android.app.personalcontext.insight.AugmentedAutofillOptionInsight.Builder#build",
                "android.app.personalcontext.insight.InsightDisplayDetails.Builder#Builder",
                "android.app.personalcontext.insight.InsightDisplayDetails.Builder#setSubtitle",
                "android.app.personalcontext.insight.InsightDisplayDetails.Builder"
                        + "#setContentDescription",
                "android.app.personalcontext.insight.InsightDisplayDetails.Builder#build",
                "android.service.personalcontext.understander.UnderstandResult.Builder"
                        + "#setResponseForDestination"
            })
    @Test
    public void testAugmentedAutofillInsight_inlineSuggestionRendered() throws Exception {
        final Icon icon = Icon.createWithResource("android", android.R.drawable.ic_menu_add);
        final InsightDisplayDetails displayDetails =
                new InsightDisplayDetails.Builder(SUGGESTION_TITLE, icon)
                        .setSubtitle(SUGGESTION_SUBTITLE)
                        .setContentDescription(SUGGESTION_DESCRIPTION)
                        .build();
        final AugmentedAutofillOptionInsight optionInsight =
                new AugmentedAutofillOptionInsight.Builder(displayDetails)
                        .addInlineSuggestionHint(SUGGESTION_HINT)
                        .build();
        final AugmentedAutofillInsight insight =
                new AugmentedAutofillInsight(List.of(optionInsight));

        mTestServiceClient.setResponseInsight(
                PersonalContextManager.DESTINATION_AUGMENTED_AUTOFILL, insight);

        final ImeEventStream stream = mMockImeSession.openEventStream();
        final Consumer<String> textChangeListener = mock(Consumer.class);
        final UiDevice uiDevice =
                UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());

        try (HintWaiter<AutofillInlineRequestHint> waiter =
                        listenForHint(AutofillInlineRequestHint.class);
                ActivityScenario<AutofillInlineActivity> scenario =
                        ActivityScenario.launch(AutofillInlineActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        activity.getEditText()
                                .addTextChangedListener(
                                        new TextWatcher() {
                                            @Override
                                            public void beforeTextChanged(
                                                    CharSequence s,
                                                    int start,
                                                    int count,
                                                    int after) {}

                                            @Override
                                            public void onTextChanged(
                                                    CharSequence s,
                                                    int start,
                                                    int before,
                                                    int count) {}

                                            @Override
                                            public void afterTextChanged(Editable s) {
                                                textChangeListener.accept(s.toString());
                                            }
                                        });
                        activity.getEditText().requestFocus();
                        final InputMethodManager imm =
                                activity.getSystemService(InputMethodManager.class);
                        if (imm != null) {
                            imm.showSoftInput(activity.getEditText(), 0);
                        }
                    });

            final AutofillInlineRequestHint receivedHint = waiter.await();
            assertThat(receivedHint).isNotNull();

            final ImeEvent event =
                    expectEvent(
                            stream,
                            e -> {
                                if (!"onInlineSuggestionsResponse".equals(e.getEventName())) {
                                    return false;
                                }
                                final InlineSuggestionsResponse res =
                                        e.getArguments()
                                                .getParcelable(
                                                        "response",
                                                        InlineSuggestionsResponse.class);
                                return res != null && !res.getInlineSuggestions().isEmpty();
                            },
                            DEFAULT_TIMEOUT_MS);
            final InlineSuggestionsResponse response =
                    event.getArguments().getParcelable("response", InlineSuggestionsResponse.class);
            assertThat(response).isNotNull();
            assertThat(response.getInlineSuggestions()).isNotEmpty();

            final UiObject2 suggestion =
                    uiDevice.wait(Until.findObject(By.text(SUGGESTION_TITLE)), DEFAULT_TIMEOUT_MS);
            assertThat(suggestion).isNotNull();

            suggestion.click();

            verify(textChangeListener, timeout(DEFAULT_TIMEOUT_MS)).accept(SUGGESTION_TITLE);
        }
    }
}
