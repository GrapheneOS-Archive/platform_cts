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

package android.personalcontext.cts.testapp.components;

import android.app.PendingIntent;
import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.insight.ActionableInsight;
import android.app.personalcontext.insight.ContextInsight;
import android.app.personalcontext.insight.DisplayInsight;
import android.app.personalcontext.insight.InsightActionDetails;
import android.app.personalcontext.insight.InsightDisplayDetails;
import android.app.personalcontext.insight.PromptRequest;
import android.app.personalcontext.insight.PromptResponse;
import android.content.Intent;
import android.os.Bundle;
import android.personalcontext.cts.testapp.TestAppEvents;

import com.android.eventlib.premade.EventLibActivity;

/** Activity used by tests to verify prompt disambiguation activity launch and response flow. */
public class PromptDisambiguationActivity extends EventLibActivity {
    private static final String TAG = "PromptDisambiguationActivity";

    public PromptDisambiguationActivity() {
        setOverrideActivityClassName(PromptDisambiguationActivity.class.getName());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        final PromptRequest promptRequest =
                intent.getParcelableExtra(
                        PersonalContextManager.EXTRA_PROMPT_REQUEST, PromptRequest.class);
        if (promptRequest != null) {
            final PendingIntent chosenActionIntent =
                    intent.getParcelableExtra(
                            TestAppEvents.EXTRA_CHOSEN_ACTION_INTENT, PendingIntent.class);
            final ContextInsight chosenInsight;
            if (chosenActionIntent != null) {
                final InsightActionDetails actionDetails =
                        new InsightActionDetails.Builder()
                                .setPendingIntent(chosenActionIntent)
                                .build();
                final InsightDisplayDetails displayDetails =
                        new InsightDisplayDetails.Builder("Chosen Insight")
                                .setContentDescription("Chosen Insight Description")
                                .build();
                chosenInsight =
                        new ActionableInsight(actionDetails, displayDetails, /* branding= */ null);
            } else {
                final InsightDisplayDetails displayDetails =
                        new InsightDisplayDetails.Builder("Chosen Insight")
                                .setContentDescription("Chosen Insight Description")
                                .build();
                chosenInsight = new DisplayInsight(displayDetails, /* branding= */ null);
            }
            final PromptResponse promptResponse = new PromptResponse(promptRequest, chosenInsight);

            final PersonalContextManager manager = getSystemService(PersonalContextManager.class);
            if (manager != null) {
                manager.respondToPrompt(promptResponse);
            }
        }
    }
}
