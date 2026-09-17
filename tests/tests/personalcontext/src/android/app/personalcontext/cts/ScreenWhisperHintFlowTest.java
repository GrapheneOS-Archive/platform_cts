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

import android.Manifest;
import android.app.ActivityOptions;
import android.app.Instrumentation;
import android.app.PendingIntent;
import android.app.Person;
import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.hint.CallHint;
import android.app.personalcontext.hint.ContextHintWrapper;
import android.app.personalcontext.insight.InsightDisplayDetails;
import android.app.personalcontext.insight.PromptInsight;
import android.app.personalcontext.insight.ScreenWhisperInsight;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.personalcontext.cts.testapp.TestAppEvents;
import android.personalcontext.cts.testapp.UnderstanderTestServiceClient;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.service.personalcontext.Flags;
import android.service.personalcontext.insight.interaction.InsightEvent;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.SystemUtil;
import com.android.eventlib.events.activities.ActivityResumedEvent;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Build/Install/Run: atest CtsPersonalContextTestCases:ScreenWhisperHintFlowTest */
@RequiresFlagsEnabled({
    Flags.FLAG_ALLOW_UNDERSTANDER_REGISTRATION,
    Flags.FLAG_SURFACE_BASED_WORKFLOWS,
    Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE,
    Flags.FLAG_PUBLIC_APIS,
    android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON,
})
@RunWith(BedsteadJUnit4.class)
public class ScreenWhisperHintFlowTest extends ContextHintFlowTestBase {

    private static final String ACTION_CHOSEN =
            "android.app.personalcontext.cts.action.CHOSEN_ACTION";

    public ScreenWhisperHintFlowTest() {
        super(PersonalContextManager.UNDERSTANDER_TYPE_AGENT);
    }

    private static CallHint createTestCallHint() {
        final Person person = new Person.Builder().setName("Test Person").build();
        return new CallHint(CallHint.MODALITY_AUDIO, Set.of(person));
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager#publishTriggeringHint",
                "android.app.personalcontext.PersonalContextManager#DESTINATION_SCREEN_WHISPER",
            })
    @Test
    public void testPublishTriggeringHint_agentUnderstanderReceivesScreenWhisperDestination()
            throws Exception {
        final CompletableFuture<Integer> destinationsFuture = new CompletableFuture<>();
        try (AutoCloseable reg =
                mTestServiceClient.registerEventListener(
                        new UnderstanderTestServiceClient.EventListener() {
                            @Override
                            public void onUnderstand(
                                    List<ContextHintWrapper> hints, int destinations) {
                                destinationsFuture.complete(destinations);
                            }
                        })) {
            final CallHint hint = createTestCallHint();
            final PersonalContextManager personalContextManager =
                    mContext.getSystemService(PersonalContextManager.class);
            SystemUtil.runWithShellPermissionIdentity(
                    () -> personalContextManager.publishTriggeringHint(List.of(hint)),
                    Manifest.permission.PERSONAL_CONTEXT_PUBLISH_HINTS);

            final int destinations =
                    destinationsFuture.get(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(destinations & PersonalContextManager.DESTINATION_SCREEN_WHISPER)
                    .isNotEqualTo(0);
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.insight.ScreenWhisperInsight.Builder#Builder",
                "android.app.personalcontext.insight.ScreenWhisperInsight.Builder#build",
                "android.app.personalcontext.insight.PromptInsight.Builder#Builder",
                "android.app.personalcontext.insight.PromptInsight.Builder#setCount",
                "android.app.personalcontext.insight.PromptInsight.Builder#setPromptIntent",
                "android.app.personalcontext.insight.PromptInsight.Builder#build",
                "android.app.personalcontext.insight.PromptRequest#getPromptInsight",
                "android.app.personalcontext.insight.PromptResponse#PromptResponse",
                "android.app.personalcontext.insight.ActionableInsight#ActionableInsight",
                "android.app.personalcontext.insight.InsightActionDetails.Builder#Builder",
                "android.app.personalcontext.insight.InsightActionDetails.Builder#setPendingIntent",
                "android.app.personalcontext.insight.InsightActionDetails.Builder#build",
                "android.app.personalcontext.PersonalContextManager#respondToPrompt",
            })
    @Test
    public void testScreenWhisperPromptDisambiguation_rendersAndDispatchesToUnderstander()
            throws Exception {
        final CompletableFuture<Intent> chosenActionFuture = new CompletableFuture<>();
        final BroadcastReceiver chosenActionReceiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        chosenActionFuture.complete(intent);
                    }
                };

        mContext.registerReceiver(
                chosenActionReceiver, new IntentFilter(ACTION_CHOSEN), Context.RECEIVER_EXPORTED);

        final Intent chosenIntent = new Intent(ACTION_CHOSEN).setPackage(mContext.getPackageName());
        final PendingIntent actionPendingIntent =
                PendingIntent.getBroadcast(
                        mContext,
                        0,
                        chosenIntent,
                        PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        final ComponentName disambiguationActivityComponent =
                new ComponentName(
                        TEST_APP_PACKAGE_NAME,
                        "android.personalcontext.cts.testapp.components"
                                + ".PromptDisambiguationActivity");
        final Intent promptIntent =
                new Intent()
                        .setComponent(disambiguationActivityComponent)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(TestAppEvents.EXTRA_CHOSEN_ACTION_INTENT, actionPendingIntent);

        // Deny BAL privileges from the PendingIntent creator so the activity launch
        // requires system_server to grant MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS.
        final ActivityOptions creatorOptions =
                ActivityOptions.makeBasic()
                        .setPendingIntentCreatorBackgroundActivityStartMode(
                                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_DENIED);

        final PendingIntent promptPendingIntent =
                PendingIntent.getActivity(
                        mContext,
                        0,
                        promptIntent,
                        PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT,
                        creatorOptions.toBundle());

        final InsightDisplayDetails displayDetails =
                new InsightDisplayDetails.Builder("Disambiguation Prompt")
                        .setContentDescription("Disambiguation Prompt Description")
                        .build();

        final PromptInsight promptInsight =
                new PromptInsight.Builder(displayDetails)
                        .setCount(3)
                        .setPromptIntent(promptPendingIntent)
                        .build();

        final ScreenWhisperInsight whisperInsight =
                new ScreenWhisperInsight.Builder(promptInsight).build();

        mTestServiceClient.setResponseInsight(
                PersonalContextManager.DESTINATION_SCREEN_WHISPER, whisperInsight);

        final CompletableFuture<InsightEvent> showEventFuture = new CompletableFuture<>();

        try (AutoCloseable reg =
                mTestServiceClient.registerEventListener(
                        new UnderstanderTestServiceClient.EventListener() {
                            @Override
                            public void onInsightEvent(String packageName, InsightEvent event) {
                                if (event.getEventType() == InsightEvent.EVENT_SHOW) {
                                    showEventFuture.complete(event);
                                }
                            }
                        })) {
            final CallHint hint = createTestCallHint();
            final PersonalContextManager personalContextManager =
                    mContext.getSystemService(PersonalContextManager.class);
            SystemUtil.runWithShellPermissionIdentity(
                    () -> personalContextManager.publishTriggeringHint(List.of(hint)),
                    Manifest.permission.PERSONAL_CONTEXT_PUBLISH_HINTS);

            // Verify the whisper was processed and dispatched to SystemUI for rendering
            final InsightEvent showEvent =
                    showEventFuture.get(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(showEvent).isNotNull();
            assertThat(showEvent.getEventType()).isEqualTo(InsightEvent.EVENT_SHOW);

            // Interact with on-screen whisper in SystemUI
            final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
            final UiDevice uiDevice = UiDevice.getInstance(instrumentation);
            final UiObject2 whisperObj =
                    uiDevice.wait(Until.findObject(By.text("Disambiguation Prompt")), 5000);
            assertThat(whisperObj).isNotNull();
            whisperObj.click();

            // 1. Verify PromptDisambiguationActivity launched and resumed using Bedstead EventLib
            assertThat(
                            ActivityResumedEvent.queryPackage(TEST_APP_PACKAGE_NAME)
                                    .whereActivity()
                                    .activityClass()
                                    .className()
                                    .isEqualTo(
                                            "android.personalcontext.cts.testapp.components"
                                                    + ".PromptDisambiguationActivity")
                                    .poll())
                    .isNotNull();

            // 2. Verify PromptDisambiguationActivity's prompt response was processed by
            // system server and the chosen insight's action PendingIntent was executed
            final Intent executedIntent =
                    chosenActionFuture.get(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(executedIntent).isNotNull();
        } finally {
            mContext.unregisterReceiver(chosenActionReceiver);
            mTestServiceClient.clearResponseInsights();
        }
    }
}
