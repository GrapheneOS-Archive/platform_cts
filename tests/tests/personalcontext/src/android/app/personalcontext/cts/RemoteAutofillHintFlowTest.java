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

import android.app.assist.ActivityId;
import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.hint.UserInputHint;
import android.app.personalcontext.hint.UserInputText;
import android.content.ComponentName;
import android.graphics.Rect;
import android.os.Binder;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.service.personalcontext.Flags;
import android.view.autofill.AutofillId;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.compatibility.common.util.ApiTest;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Build/Install/Run: atest CtsPersonalContextTestCases:RemoteAutofillHintFlowTest */
@RequiresFlagsEnabled({
    Flags.FLAG_SURFACE_BASED_WORKFLOWS,
    android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON,
})
@RunWith(BedsteadJUnit4.class)
@EnsureHasPermission(android.Manifest.permission.PERSONAL_CONTEXT_PUBLISH_HINTS)
public class RemoteAutofillHintFlowTest extends ContextHintFlowTestBase {

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager#publishRemoteAutofillHint",
            })
    @Test
    public void testPublishRemoteAutofillHint_agentUnderstanderReceivesHint() throws Exception {
        final UserInputText userInputText =
                new UserInputText.Builder()
                        .setText("test")
                        .setViewNodeBoundingBox(new Rect(0, 0, 10, 10))
                        .build();
        final UserInputHint hint =
                new UserInputHint.Builder(userInputText)
                        .setSourceAppActivityComponentName(
                                new ComponentName(mContext.getPackageName(), "cls"))
                        .build();
        final AutofillId autofillId = new AutofillId(1);
        final ActivityId activityId = new ActivityId(1, new Binder());

        final PersonalContextManager personalContextManager =
                mContext.getSystemService(PersonalContextManager.class);
        final UserInputHint receivedHint =
                waitForHint(
                        UserInputHint.class,
                        () ->
                                personalContextManager.publishRemoteAutofillHint(
                                        hint, autofillId, activityId));

        assertThat(receivedHint).isNotNull();
    }
}
