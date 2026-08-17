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

import android.app.personalcontext.hint.CapturedText;
import android.app.personalcontext.hint.RecentViewHint;
import android.content.ComponentName;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.service.personalcontext.cts.EnableContentCaptureProcessingRule;
import android.view.View;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Build/Install/Run: atest CtsPersonalContextTestCases:RecentViewHintFlowTest */
@RequiresFlagsEnabled(
        android.view.contentcapture.flags.Flags.FLAG_ENABLE_CONTENT_CAPTURE_PROCESSING_SERVICE)
@RunWith(BedsteadJUnit4.class)
public class RecentViewHintFlowTest extends ContextHintFlowTestBase {

    @Rule
    public final EnableContentCaptureProcessingRule mEnableContentCaptureProcessingRule =
            new EnableContentCaptureProcessingRule();

    @ApiTest(
            apis = {
                "android.app.personalcontext.hint.RecentViewHint#getCapturedTexts",
                "android.app.personalcontext.hint.RecentViewHint#getSourceAppActivityComponentName",
                "android.app.personalcontext.hint.CapturedText#getViewNodeText"
            })
    @Test
    public void testRecentViewActivityLaunched_agentUnderstanderReceivesRecentViewHint()
            throws Exception {
        try (HintWaiter<RecentViewHint> waiter = listenForHint(RecentViewHint.class);
                ActivityScenario<RecentViewActivity> scenario =
                        ActivityScenario.launch(RecentViewActivity.class)) {
            // Ensure view hierarchy is laid out and flushed
            scenario.onActivity(
                    activity -> {
                        View decorView = activity.getWindow().getDecorView();
                        if (decorView != null && decorView.getContentCaptureSession() != null) {
                            decorView.getContentCaptureSession().flush();
                        }
                    });

            // Allow the session to process and store visual hierarchy in history
            android.os.SystemClock.sleep(500);

            // Move activity to PAUSED/STOPPED state to trigger RecentViewHint generation
            scenario.moveToState(Lifecycle.State.CREATED);

            final RecentViewHint receivedHint = waiter.await();
            assertThat(receivedHint).isNotNull();
            assertThat(receivedHint.getSourceAppActivityComponentName())
                    .isEqualTo(
                            new ComponentName(
                                    mContext.getPackageName(), RecentViewActivity.class.getName()));
            assertThat(receivedHint.getCapturedTexts()).isNotEmpty();

            boolean foundCapturedText = false;
            for (CapturedText text : receivedHint.getCapturedTexts()) {
                if (text.getViewNodeText() != null
                        && text.getViewNodeText().contains(RecentViewActivity.TEST_VIEW_TEXT)) {
                    foundCapturedText = true;
                    break;
                }
            }
            assertThat(foundCapturedText).isTrue();
        }
    }
}
