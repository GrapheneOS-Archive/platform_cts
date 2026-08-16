/*
 * Copyright (C) 2020 The Android Open Source Project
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

package android.autofillservice.cts.inline;

import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;
import static android.autofillservice.cts.activities.WebViewActivity.HTML_NAME_PASSWORD;
import static android.autofillservice.cts.activities.WebViewActivity.HTML_NAME_USERNAME;
import static android.autofillservice.cts.testcore.CannedAugmentedFillResponse.NO_AUGMENTED_RESPONSE;
import static android.autofillservice.cts.testcore.CannedFillResponse.NO_RESPONSE;

import android.app.ActivityOptions;
import android.app.assist.AssistStructure.ViewNode;
import android.autofillservice.cts.activities.MyWebView;
import android.autofillservice.cts.activities.WebViewActivity;
import android.autofillservice.cts.commontests.AugmentedAutofillManualActivityLaunchTestCase;
import android.autofillservice.cts.testcore.AugmentedHelper;
import android.autofillservice.cts.testcore.CannedAugmentedFillResponse;
import android.autofillservice.cts.testcore.CannedFillResponse;
import android.autofillservice.cts.testcore.CtsAugmentedAutofillService.AugmentedFillRequest;
import android.autofillservice.cts.testcore.Helper;
import android.autofillservice.cts.testcore.InlineUiBot;
import android.autofillservice.cts.testcore.InstrumentedAutoFillService.FillRequest;
import android.autofillservice.cts.testcore.Timeouts;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillValue;

import androidx.test.core.app.ActivityScenario;
import androidx.test.filters.FlakyTest;

import org.junit.After;
import org.junit.Test;
import org.junit.rules.TestRule;

@FlakyTest(bugId = 162372863)
public class InlineAugmentedWebViewActivityTest
        extends AugmentedAutofillManualActivityLaunchTestCase {

    private static final String TAG = "InlineAugmentedWebViewActivityTest";
    private WebViewActivity mActivity;
    private ActivityScenario<WebViewActivity> mScenario;

    public InlineAugmentedWebViewActivityTest() {
        super(new InlineUiBot(Helper.getContext()));
    }

    private void launchActivity(boolean fullscreen) throws Exception {
        Log.i(TAG, "Setting service before launching the activity");
        enableService();

        Bundle options = null;
        if (fullscreen) {
            final ActivityOptions activityOptions = ActivityOptions.makeBasic();
            activityOptions.setLaunchWindowingMode(WINDOWING_MODE_FULLSCREEN);
            options = activityOptions.toBundle();
            Log.i(TAG, "Launching WebViewActivity in fullscreen mode");
        }

        final Intent intent = new Intent(sContext, WebViewActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        mScenario = ActivityScenario.launch(intent, options);
        mScenario.onActivity(activity -> mActivity = activity);
    }

    @After
    public void closeScenario() throws Exception {
        // WebViewActivity runs in its own task (FLAG_ACTIVITY_NEW_TASK, fullscreen on desktop),
        // and ActivityScenario.close() only finish()es the activity -- leaking the task/desk onto
        // display 0 for the next class. Remove the whole task instead.
        final WebViewActivity activity = mActivity;
        mActivity = null;
        final ActivityScenario<WebViewActivity> scenario = mScenario;
        mScenario = null;
        try {
            if (activity != null) {
                activity.finishAndRemoveTask();
                // finishAndRemoveTask() is async; block until destroyed so the next test doesn't
                // start mid-teardown.
                activity.waitUntilDestroyed(Timeouts.ACTIVITY_RESURRECTION);
            }
        } finally {
            // Always run, even if the teardown above threw, so nothing leaks into the next test.
            if (scenario != null) {
                scenario.close();
            }
            // Let WM settle the removed task before the next test.
            mUiBot.waitForIdleSync();
        }
    }

    @Override
    public TestRule getMainTestRule() {
        return InlineUiBot.annotateRule(super.getMainTestRule());
    }

    @Test
    public void testAugmentedAutoFillNoDatasets() throws Exception {
        // Set service.
        enableAutofillServices();
        launchActivity(false);

        // Load WebView
        mActivity.loadWebView(mUiBot);
        mUiBot.waitForIdleSync();

        // Set expectations.
        sReplier.addResponse(CannedFillResponse.NO_RESPONSE);
        sAugmentedReplier.addResponse(NO_AUGMENTED_RESPONSE);

        // Trigger autofill.
        mActivity.getUsernameInput().click();

        final FillRequest autofillRequest = sReplier.getNextFillRequest();
        AutofillId usernameId = getAutofillIdByWebViewTag(autofillRequest, HTML_NAME_USERNAME);
        final AugmentedFillRequest request = sAugmentedReplier.getNextFillRequest();

        // Assert request
        AugmentedHelper.assertBasicRequestInfo(request, mActivity, usernameId,
                (AutofillValue) null);

        // Assert not shown.
        mUiBot.assertNoDatasetsEver();
    }

    @Test
    public void testAugmentedAutoFillOneDataset() throws Exception {
        // Set service.
        enableAutofillServices();
        launchActivity(false);

        MyWebView myWebView = prepareBasicAugmentedAutofill();

        // Now Autofill it.
        myWebView.expectAutofill("dude", "sweet");
        mUiBot.selectDataset("dude");
        myWebView.assertAutofilled();
        mUiBot.assertNoDatasets();
    }

    @Test
    public void testAugmentedAutoFill_startTypingHideInline() throws Exception {
        // Set service.
        enableAutofillServices();

        // b/481903378: Only launch in fullscreen mode for PC devices to avoid task bounds shifting
        // when showing IME in freeform mode, which triggers unexpected view lifecycle events.
        final boolean isPcDevice =
                sContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_PC);
        launchActivity(isPcDevice);

        prepareBasicAugmentedAutofill();

        // Now pretend user typing something by updating the value in the input field.
        mActivity.dispatchKeyPress(KeyEvent.KEYCODE_U);

        // Expect the inline suggestion to disappear.
        mUiBot.assertNoDatasets();
    }

    private void enableAutofillServices() throws Exception {
        sReplier.setIgnoreAccessibilityFocusChanges(true);
        sAugmentedReplier.setIgnoreAccessibilityFocusChanges(true);
        enableService();
        enableAugmentedService();
    }

    private MyWebView prepareBasicAugmentedAutofill() throws Exception {
        // Load WebView
        MyWebView myWebView = mActivity.loadWebView(mUiBot);
        mUiBot.waitForIdleSync();

        // Set expectations
        sReplier.addResponse(NO_RESPONSE);

        // Trigger autofill.
        mActivity.getUsernameInput().click();
        mUiBot.waitForIdleSync();

        // We cannot get webview field's AutofillId from AugmentedService FillRequest, we only can
        // get these AutofillIds from AutofillService's AssistStructure by using html tag.
        FillRequest autofillRequest = sReplier.getNextFillRequest();

        // Set expectations for AugmentedService
        AutofillId usernameId = getAutofillIdByWebViewTag(autofillRequest, HTML_NAME_USERNAME);
        AutofillId passwordId = getAutofillIdByWebViewTag(autofillRequest, HTML_NAME_PASSWORD);
        sAugmentedReplier.addResponse(new CannedAugmentedFillResponse.Builder()
                .addInlineSuggestion(new CannedAugmentedFillResponse.Dataset.Builder("Augment Me")
                        .setField(usernameId, "dude", createInlinePresentation("dude"))
                        .setField(passwordId, "sweet", createInlinePresentation("sweet"))
                        .build())
                .setOnlyDataset(new CannedAugmentedFillResponse.Dataset.Builder("req1")
                        .setOnlyField("dude")
                        .build())
                .build());

        final AugmentedFillRequest request = sAugmentedReplier.getNextFillRequest();

        // Assert request
        AugmentedHelper.assertBasicRequestInfo(request, mActivity, usernameId,
                (AutofillValue) null);

        mUiBot.assertDatasets("dude");

        return myWebView;
    }


    private AutofillId getAutofillIdByWebViewTag(FillRequest autofillRequest, String tag) {
        ViewNode viewNode = Helper.findNodeByHtmlName(autofillRequest.structure, tag);
        return AutofillId.withoutSession(viewNode.getAutofillId());
    }
}
