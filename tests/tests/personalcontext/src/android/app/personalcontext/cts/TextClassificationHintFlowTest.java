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

import android.app.personalcontext.hint.TextClassificationHint;
import android.content.Context;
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
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Build/Install/Run: atest CtsPersonalContextTestCases:TextClassificationHintFlowTest */
@RequiresFlagsEnabled({Flags.FLAG_ENABLE_TEXT_CLASSIFIER, Flags.FLAG_PUBLIC_APIS})
@RunWith(BedsteadJUnit4.class)
public class TextClassificationHintFlowTest extends ContextHintFlowTestBase {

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
        assertThat(tcm).isNotNull();

        mTextClassifierSession = tcm.createTextClassificationSession(classificationContext);
        assertThat(mTextClassifierSession).isNotNull();

        final String sampleText = "Contact us at test@example.com";
        final int startIndex = 14;
        final int endIndex = 30;
        final TextClassification.Request request =
                new TextClassification.Request.Builder(sampleText, startIndex, endIndex).build();

        final TextClassificationHint receivedHint =
                waitForHint(
                        TextClassificationHint.class,
                        () -> mTextClassifierSession.classifyText(request));

        assertThat(receivedHint).isNotNull();
        assertThat(receivedHint.getTextClassificationRequest()).isNotNull();
        assertThat(receivedHint.getTextClassificationRequest().getText().toString())
                .isEqualTo(sampleText);
        assertThat(receivedHint.getTextClassificationRequest().getStartIndex())
                .isEqualTo(startIndex);
        assertThat(receivedHint.getTextClassificationRequest().getEndIndex()).isEqualTo(endIndex);
        assertThat(receivedHint.getSessionId()).isNotEmpty();
    }
}
