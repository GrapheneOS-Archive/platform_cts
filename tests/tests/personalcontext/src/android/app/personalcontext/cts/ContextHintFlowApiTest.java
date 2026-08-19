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
import android.app.Person;
import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.hint.AttributionHint;
import android.app.personalcontext.hint.CallHint;
import android.app.personalcontext.hint.ChatMessageData;
import android.app.personalcontext.hint.ContextHint;
import android.app.personalcontext.hint.ConversationEvent;
import android.app.personalcontext.hint.ConversationHint;
import android.app.personalcontext.hint.MessagesHint;
import android.app.personalcontext.hint.RecentViewHint;
import android.app.personalcontext.hint.TextClassificationHint;
import android.app.personalcontext.hint.UserInputHint;
import android.app.personalcontext.hint.UserInputText;
import android.app.personalcontext.insight.DisplayInsight;
import android.app.personalcontext.insight.InsightDisplayDetails;
import android.content.ComponentName;
import android.graphics.Rect;
import android.view.textclassifier.TextClassification;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.SystemUtil;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.Set;

/**
 * Verifies that each constructible {@link android.app.personalcontext.hint.ContextHint} subtype can
 * be constructed, published via {@link PersonalContextManager#publishTriggeringHint(List)}, and
 * received by a registered {@code AgentUnderstanderService}.
 */
@RunWith(BedsteadJUnit4.class)
public class ContextHintFlowApiTest extends ContextHintFlowTestBase {

    private PersonalContextManager mPersonalContextManager;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        mPersonalContextManager = mContext.getSystemService(PersonalContextManager.class);
    }

    private void publishHint(ContextHint hint) {
        SystemUtil.runWithShellPermissionIdentity(
                () -> mPersonalContextManager.publishTriggeringHint(List.of(hint)),
                Manifest.permission.PERSONAL_CONTEXT_PUBLISH_HINTS);
    }

    @Test
    public void testRecentViewHint_agentUnderstanderReceivesMatchingHint() throws Exception {
        final String activityName = "TestRecentViewActivity";
        final ComponentName component = new ComponentName(mContext.getPackageName(), activityName);
        final RecentViewHint publishedHint =
                new RecentViewHint.Builder().setSourceAppActivityComponentName(component).build();

        try (HintWaiter<RecentViewHint> waiter = listenForHint(RecentViewHint.class)) {
            publishHint(publishedHint);
            final RecentViewHint receivedHint = waiter.await();

            assertThat(receivedHint).isNotNull();
            assertThat(receivedHint.getSourceAppActivityComponentName()).isEqualTo(component);
        }
    }

    @Test
    public void testUserInputHint_agentUnderstanderReceivesMatchingHint() throws Exception {
        final String activityName = "TestUserInputActivity";
        final ComponentName component = new ComponentName(mContext.getPackageName(), activityName);
        final String text = "Sample User Search Input";
        final Rect boundingBox = new Rect(0, 0, 100, 100);
        final UserInputText userInputText =
                new UserInputText.Builder()
                        .setText(text)
                        .setViewNodeBoundingBox(boundingBox)
                        .build();
        final UserInputHint publishedHint =
                new UserInputHint.Builder(userInputText)
                        .setSourceAppActivityComponentName(component)
                        .build();

        try (HintWaiter<UserInputHint> waiter = listenForHint(UserInputHint.class)) {
            publishHint(publishedHint);
            final UserInputHint receivedHint = waiter.await();

            assertThat(receivedHint).isNotNull();
            assertThat(receivedHint.getSourceAppActivityComponentName()).isEqualTo(component);
            assertThat(receivedHint.getUserInputText()).isNotNull();
            assertThat(receivedHint.getUserInputText().getText()).isEqualTo(text);
        }
    }

    @Test
    public void testMessagesHint_agentUnderstanderReceivesMatchingHint() throws Exception {
        final String packageName = "com.example.messenger";
        final String text = "Test Chat Message Content";
        final String author = "Alice";
        final long referenceTimeMillis = 2000L;
        final boolean isOutgoing = true;

        final ChatMessageData messageData =
                new ChatMessageData.Builder()
                        .setText(text)
                        .setAuthor(author)
                        .setReferenceTimeMillis(referenceTimeMillis)
                        .setOutgoingMessage(isOutgoing)
                        .build();
        final MessagesHint publishedHint =
                new MessagesHint.Builder(packageName).setChatMessages(List.of(messageData)).build();

        try (HintWaiter<MessagesHint> waiter = listenForHint(MessagesHint.class)) {
            publishHint(publishedHint);
            final MessagesHint receivedHint = waiter.await();

            assertThat(receivedHint).isNotNull();
            assertThat(receivedHint.getPackageName()).isEqualTo(packageName);
            assertThat(receivedHint.getChatMessages()).hasSize(1);
            assertThat(receivedHint.getChatMessages().get(0).getText()).isEqualTo(text);
            assertThat(receivedHint.getChatMessages().get(0).getAuthor()).isEqualTo(author);
            assertThat(receivedHint.getChatMessages().get(0).isOutgoingMessage())
                    .isEqualTo(isOutgoing);
        }
    }

    @Test
    public void testConversationHint_agentUnderstanderReceivesMatchingHint() throws Exception {
        final String sessionId = "conv_session_test_id";
        final long startTimeMillis = 1000L;
        final long endTimeMillis = 1000L;
        final ConversationEvent.ConversationEnterEvent enterEvent =
                new ConversationEvent.ConversationEnterEvent(
                        sessionId, startTimeMillis, endTimeMillis);
        final ConversationHint publishedHint = new ConversationHint(enterEvent);

        try (HintWaiter<ConversationHint> waiter = listenForHint(ConversationHint.class)) {
            publishHint(publishedHint);
            final ConversationHint receivedHint = waiter.await();

            assertThat(receivedHint).isNotNull();
            assertThat(receivedHint.getConversationEvent()).isNotNull();
            assertThat(receivedHint.getConversationEvent().getConversationSessionId())
                    .isEqualTo(sessionId);
        }
    }

    @Test
    public void testCallHint_agentUnderstanderReceivesMatchingHint() throws Exception {
        final String participantName = "Bob";
        final Person participant = new Person.Builder().setName(participantName).build();
        final int modality = CallHint.MODALITY_AUDIO;
        final CallHint publishedHint = new CallHint(modality, Set.of(participant));

        try (HintWaiter<CallHint> waiter = listenForHint(CallHint.class)) {
            publishHint(publishedHint);
            final CallHint receivedHint = waiter.await();

            assertThat(receivedHint).isNotNull();
            assertThat(receivedHint.getModality()).isEqualTo(modality);
            assertThat(receivedHint.getParticipants()).hasSize(1);
            assertThat(receivedHint.getParticipants().iterator().next().getName())
                    .isEqualTo(participantName);
        }
    }

    @Test
    public void testAttributionHint_agentUnderstanderReceivesMatchingHint() throws Exception {
        final String title = "Insight Title";
        final InsightDisplayDetails displayDetails =
                new InsightDisplayDetails.Builder(title).build();
        final DisplayInsight insight = new DisplayInsight(displayDetails, null);
        final AttributionHint publishedHint = new AttributionHint(insight);

        try (HintWaiter<AttributionHint> waiter = listenForHint(AttributionHint.class)) {
            publishHint(publishedHint);
            final AttributionHint receivedHint = waiter.await();

            assertThat(receivedHint).isNotNull();
            assertThat(receivedHint.getInsight()).isNotNull();
            assertThat(receivedHint.getInsight().getInsightId()).isEqualTo(insight.getInsightId());
        }
    }

    @Test
    public void testTextClassificationHint_agentUnderstanderReceivesMatchingHint()
            throws Exception {
        final String text = "Sample text to classify";
        final int startIndex = 0;
        final int endIndex = 11;
        final String sessionId = "test_tc_session_123";
        final TextClassification.Request request =
                new TextClassification.Request.Builder(text, startIndex, endIndex).build();
        final TextClassificationHint publishedHint = new TextClassificationHint(request, sessionId);

        try (HintWaiter<TextClassificationHint> waiter =
                listenForHint(TextClassificationHint.class)) {
            publishHint(publishedHint);
            final TextClassificationHint receivedHint = waiter.await();

            assertThat(receivedHint).isNotNull();
            assertThat(receivedHint.getSessionId()).isEqualTo(sessionId);
            assertThat(receivedHint.getTextClassificationRequest().getText().toString())
                    .isEqualTo(text);
        }
    }
}
