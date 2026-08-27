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

import android.app.PendingIntent;
import android.app.RemoteAction;
import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.hint.TextClassificationHint;
import android.app.personalcontext.insight.InsightActionDetails;
import android.app.personalcontext.insight.InsightDisplayDetails;
import android.app.personalcontext.insight.TextClassificationInsight;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.service.personalcontext.Flags;
import android.view.textclassifier.TextClassification;
import android.view.textclassifier.TextClassificationContext;
import android.view.textclassifier.TextClassificationManager;
import android.view.textclassifier.TextClassifier;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.RequiredServiceRule;

import org.junit.After;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Build/Install/Run: atest CtsPersonalContextTestCases:TextClassificationHintFlowTest */
@RequiresFlagsEnabled({Flags.FLAG_ENABLE_TEXT_CLASSIFIER, Flags.FLAG_PUBLIC_APIS})
@RunWith(BedsteadJUnit4.class)
public class TextClassificationHintFlowTest extends ContextHintFlowTestBase {
    private static final String SAMPLE_TEXT = "Contact us at test@example.com";
    private static final int START_INDEX = 14;
    private static final int END_INDEX = 30;
    private static final String ACTION_TITLE = "Test Suggestion";
    private static final String ACTION_DESCRIPTION = "Test Description";
    private static final Uri ACTION_URI = Uri.parse("https://www.example.com");

    @Rule
    public final RequiredServiceRule mRequiredTextClassificationServiceRule =
            new RequiredServiceRule(Context.TEXT_CLASSIFICATION_SERVICE);

    private TextClassifier mTextClassifierSession;

    @After
    public void tearDown() throws Exception {
        if (mTextClassifierSession != null && !mTextClassifierSession.isDestroyed()) {
            mTextClassifierSession.destroy();
        }
        super.tearDown();
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.hint.TextClassificationHint"
                        + "#getTextClassificationRequest",
                "android.app.personalcontext.hint.TextClassificationHint" + "#getSessionId"
            })
    @Test
    public void testClassifyText_agentUnderstanderReceivesTextClassificationHint()
            throws Exception {
        final TextClassificationContext classificationContext =
                new TextClassificationContext.Builder(
                                mContext.getPackageName(), TextClassifier.WIDGET_TYPE_TEXTVIEW)
                        .build();
        final TextClassificationManager tcm =
                mContext.getSystemService(TextClassificationManager.class);
        mTextClassifierSession = tcm.createTextClassificationSession(classificationContext);

        final TextClassification.Request request =
                new TextClassification.Request.Builder(SAMPLE_TEXT, START_INDEX, END_INDEX).build();

        final TextClassificationHint receivedHint =
                waitForHint(
                        TextClassificationHint.class,
                        () -> mTextClassifierSession.classifyText(request));

        assertThat(receivedHint).isNotNull();
        assertThat(receivedHint.getTextClassificationRequest()).isNotNull();
        assertThat(receivedHint.getTextClassificationRequest().getText().toString())
                .isEqualTo(SAMPLE_TEXT);
        assertThat(receivedHint.getTextClassificationRequest().getStartIndex())
                .isEqualTo(START_INDEX);
        assertThat(receivedHint.getTextClassificationRequest().getEndIndex()).isEqualTo(END_INDEX);
        assertThat(receivedHint.getSessionId()).isNotEmpty();
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.insight.InsightActionDetails.Builder#Builder",
                "android.app.personalcontext.insight.InsightActionDetails.Builder#setRemoteAction",
                "android.app.personalcontext.insight.InsightActionDetails.Builder#build",
                "android.app.personalcontext.insight.InsightDisplayDetails.Builder#Builder",
                "android.app.personalcontext.insight.InsightDisplayDetails.Builder#build",
                "android.app.personalcontext.insight.TextClassificationInsight"
                        + "#TextClassificationInsight",
                "android.service.personalcontext.understander.UnderstandResult.Builder"
                        + "#setResponseForDestination",
                "android.view.textclassifier.TextClassifier#classifyText"
            })
    @Test
    @Ignore("b/545254895")
    public void testTextClassificationInsight_suggestionRendered() throws Exception {
        final TextClassificationContext classificationContext =
                new TextClassificationContext.Builder(
                                mContext.getPackageName(), TextClassifier.WIDGET_TYPE_TEXTVIEW)
                        .build();
        final TextClassificationManager tcm =
                mContext.getSystemService(TextClassificationManager.class);
        mTextClassifierSession = tcm.createTextClassificationSession(classificationContext);

        final Intent intent = new Intent(Intent.ACTION_VIEW, ACTION_URI);
        final PendingIntent pendingIntent =
                PendingIntent.getActivity(
                        mContext, /* requestCode= */ 0, intent, PendingIntent.FLAG_IMMUTABLE);
        final Icon icon = Icon.createWithData(new byte[0], 0, 0);
        final RemoteAction remoteAction =
                new RemoteAction(icon, ACTION_TITLE, ACTION_DESCRIPTION, pendingIntent);
        final InsightActionDetails actionDetails =
                new InsightActionDetails.Builder().setRemoteAction(remoteAction).build();
        final InsightDisplayDetails displayDetails =
                new InsightDisplayDetails.Builder(ACTION_TITLE, icon).build();
        final TextClassificationInsight insight =
                new TextClassificationInsight(actionDetails, displayDetails);

        mTestServiceClient.setResponseInsight(
                PersonalContextManager.DESTINATION_UNIVERSAL, insight);

        final TextClassification.Request request =
                new TextClassification.Request.Builder(SAMPLE_TEXT, START_INDEX, END_INDEX).build();

        final TextClassification classification = mTextClassifierSession.classifyText(request);

        assertThat(classification.getActions()).isNotEmpty();
        final RemoteAction renderedAction =
                classification.getActions().stream()
                        .filter(action -> ACTION_TITLE.equals(action.getTitle().toString()))
                        .findFirst()
                        .orElse(null);
        assertThat(renderedAction).isNotNull();
        assertThat(renderedAction.getTitle().toString()).isEqualTo(ACTION_TITLE);
        assertThat(renderedAction.getContentDescription().toString()).isEqualTo(ACTION_DESCRIPTION);
        assertThat(renderedAction.getActionIntent()).isEqualTo(pendingIntent);
        assertThat(renderedAction.getIcon()).isNotNull();
    }
}
