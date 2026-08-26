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

package android.accessibilityservice.cts;

import static android.accessibilityservice.cts.utils.AsyncUtils.DEFAULT_TIMEOUT_MS;
import static android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH;
import static android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX;
import static android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY;

import static com.google.common.truth.Truth.assertWithMessage;

import android.accessibility.cts.common.AccessibilityDumpOnFailureRule;
import android.accessibility.cts.common.WaitForActiveFocusedWindowRule;
import android.accessibilityservice.cts.activities.AccessibilityTextViewActivity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.Message;
import android.os.SystemClock;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityRequestPreparer;
import android.view.accessibility.Flags;
import android.widget.TextView;

import androidx.lifecycle.Lifecycle;
import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.CddTest;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.RuleChain;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Test cases for Extra Data request procedures. */
@RunWith(AndroidJUnit4.class)
@CddTest(requirements = {"3.10/C-1-1,C-1-2"})
@Presubmit
public class AccessibilityExtraDataTest {
    private static final long REQUEST_PREPARER_TIMEOUT_MS = getRequestPreparerTimeout();

    private static long getRequestPreparerTimeout() {
        try {
            Field field =
                    Class.forName("android.view.AccessibilityInteractionController")
                            .getDeclaredField("REQUEST_PREPARER_TIMEOUT_MS");
            field.setAccessible(true);
            return field.getLong(null);
        } catch (Exception e) {
            return 500; // Fallback default
        }
    }

    private static final boolean EXPECTING_TIMEOUT = true;
    private static final boolean EXPECTING_NO_TIMEOUT = false;

    private static Instrumentation sInstrumentation;
    private static UiAutomation sUiAutomation;

    private AccessibilityTextViewActivity mActivity;
    private AccessibilityManager mA11yManager;
    private final List<AccessibilityRequestPreparer> mRegisteredPreparers = new ArrayList<>();

    private ActivityScenarioRule<AccessibilityTextViewActivity> mActivityRule =
            new ActivityScenarioRule<>(AccessibilityTextViewActivity.class);

    private AccessibilityDumpOnFailureRule mDumpOnFailureRule =
            new AccessibilityDumpOnFailureRule();

    private final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public final RuleChain mRuleChain =
            RuleChain.outerRule(mCheckFlagsRule)
                    .around(mActivityRule)
                    .around(new WaitForActiveFocusedWindowRule(sUiAutomation))
                    .around(mDumpOnFailureRule);

    @BeforeClass
    public static void oneTimeSetup() throws Exception {
        sInstrumentation = InstrumentationRegistry.getInstrumentation();
        sUiAutomation = sInstrumentation.getUiAutomation();
    }

    @AfterClass
    public static void postTestTearDown() {
        sUiAutomation.destroy();
    }

    @Before
    public void setUp() throws Exception {
        mActivityRule
                .getScenario()
                .moveToState(Lifecycle.State.RESUMED)
                .onActivity(activity -> mActivity = activity);
        mA11yManager = mActivity.getSystemService(AccessibilityManager.class);
        mRegisteredPreparers.clear();
    }

    @After
    public void tearDown() {
        for (AccessibilityRequestPreparer preparer : mRegisteredPreparers) {
            mA11yManager.removeAccessibilityRequestPreparer(preparer);
        }
        mRegisteredPreparers.clear();
    }

    private void addAccessibilityRequestPreparer(AccessibilityRequestPreparer preparer) {
        mA11yManager.addAccessibilityRequestPreparer(preparer);
        mRegisteredPreparers.add(preparer);
    }

    @Test
    public void testRequestPreparer_responsive_noTimeout() throws Exception {
        final TextView textView = mActivity.findViewById(R.id.text);
        final AccessibilityNodeInfo text =
                showTextViewAndGetInfo(textView, mActivity.getString(R.string.a_b));

        TestRequestPreparer responsivePreparer = new TestRequestPreparer(textView, true);
        addAccessibilityRequestPreparer(responsivePreparer);

        requestExtraTextData(text, Set.of(responsivePreparer), EXPECTING_NO_TIMEOUT);
    }

    @Test
    public void testRequestPreparer_unresponsive_requestTimesOut() throws Exception {
        final TextView textView = mActivity.findViewById(R.id.text);
        final AccessibilityNodeInfo text =
                showTextViewAndGetInfo(textView, mActivity.getString(R.string.a_b));

        TestRequestPreparer unresponsivePreparer = new TestRequestPreparer(textView, false);
        addAccessibilityRequestPreparer(unresponsivePreparer);

        requestExtraTextData(text, Set.of(unresponsivePreparer), EXPECTING_TIMEOUT);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MULTIPLE_REQUEST_PREPARER_FIX)
    public void testRequestPreparer_lateCallbackDiscarded() throws Exception {
        final TextView textView = mActivity.findViewById(R.id.text);
        final AccessibilityNodeInfo text =
                showTextViewAndGetInfo(textView, mActivity.getString(R.string.a_b));

        TestRequestPreparer firstPreparer = new TestRequestPreparer(textView, false);
        addAccessibilityRequestPreparer(firstPreparer);

        requestExtraTextData(text, Set.of(firstPreparer), EXPECTING_TIMEOUT);
        Message firstCallback = firstPreparer.getCallbackMessage();
        assertWithMessage("Callback message should not be null").that(firstCallback).isNotNull();

        // Remove preparer so it doesn't get rerun.
        mA11yManager.removeAccessibilityRequestPreparer(firstPreparer);

        TestRequestPreparer secondPreparer = new TestRequestPreparer(textView, false);
        addAccessibilityRequestPreparer(secondPreparer);

        // Perform second request on another thread.
        CountDownLatch requestCompletionLatch = new CountDownLatch(1);
        final Bundle getTextArgs = getTextLocationArguments(text.getText().length());
        new Thread(
                        () -> {
                            text.refreshWithExtraData(
                                    EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, getTextArgs);
                            requestCompletionLatch.countDown();
                        })
                .start();

        secondPreparer.waitForCall();

        // While second request is in-progress on other thread, send the first preparer's message.
        sInstrumentation.runOnMainSync(firstCallback::sendToTarget);
        sInstrumentation.waitForIdleSync();

        assertWithMessage("Second request should not complete prematurely")
                .that(requestCompletionLatch.getCount())
                .isEqualTo(1);

        Message secondCallback = secondPreparer.getCallbackMessage();
        assertWithMessage("Callback message should not be null").that(secondCallback).isNotNull();
        sInstrumentation.runOnMainSync(secondCallback::sendToTarget);
        assertWithMessage("Second request should complete")
                .that(requestCompletionLatch.await(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS))
                .isTrue();
    }

    @Test
    public void testRequestPreparer_multipleQueuedRequests_handledSequentially() throws Exception {
        final TextView textView = mActivity.findViewById(R.id.text);
        final AccessibilityNodeInfo text =
                showTextViewAndGetInfo(textView, mActivity.getString(R.string.a_b));

        final TextView secondTextView = new TextView(mActivity);
        sInstrumentation.runOnMainSync(
                () -> {
                    ViewGroup viewGroup = mActivity.findViewById(R.id.viewGroup);
                    viewGroup.addView(secondTextView);
                });
        final AccessibilityNodeInfo secondText =
                showTextViewAndGetInfo(secondTextView, mActivity.getString(R.string.foo_bar_baz));

        TestRequestPreparer firstPreparer = new TestRequestPreparer(textView, false);
        addAccessibilityRequestPreparer(firstPreparer);

        TestRequestPreparer secondPreparer = new TestRequestPreparer(secondTextView, false);
        addAccessibilityRequestPreparer(secondPreparer);

        // Perform first extra data request on another thread.
        CountDownLatch firstCompletionLatch = new CountDownLatch(1);
        final Bundle getFirstArgs = getTextLocationArguments(text.getText().length());
        new Thread(
                        () -> {
                            text.refreshWithExtraData(
                                    EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, getFirstArgs);
                            firstCompletionLatch.countDown();
                        })
                .start();

        firstPreparer.waitForCall();
        Message firstCallback = firstPreparer.getCallbackMessage();
        assertWithMessage("Callback message should not be null").that(firstCallback).isNotNull();

        // Now place request for second TextView, also on another thread.
        CountDownLatch secondCompletionLatch = new CountDownLatch(1);
        final Bundle getSecondArgs = getTextLocationArguments(secondText.getText().length());
        new Thread(
                        () -> {
                            secondText.refreshWithExtraData(
                                    EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, getSecondArgs);
                            secondCompletionLatch.countDown();
                        })
                .start();

        sInstrumentation.waitForIdleSync();
        secondPreparer.assertNotCalled();
        assertWithMessage("Second request should not complete prematurely")
                .that(secondCompletionLatch.getCount())
                .isEqualTo(1);

        sInstrumentation.runOnMainSync(firstCallback::sendToTarget);
        assertWithMessage("First request should complete")
                .that(firstCompletionLatch.await(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS))
                .isTrue();

        secondPreparer.waitForCall();
        Message secondCallback = secondPreparer.getCallbackMessage();
        assertWithMessage("Callback message should not be null").that(secondCallback).isNotNull();
        assertWithMessage("Second request should not complete before its callback")
                .that(secondCompletionLatch.getCount())
                .isEqualTo(1);

        // Complete the extra data request for second TextView.
        sInstrumentation.runOnMainSync(secondCallback::sendToTarget);
        assertWithMessage("Second request should complete")
                .that(secondCompletionLatch.await(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS))
                .isTrue();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MULTIPLE_REQUEST_PREPARER_FIX)
    public void testRequestPreparer_multiplePreparers_bothResponsive_noTimeout() throws Exception {
        final TextView textView = mActivity.findViewById(R.id.text);
        final AccessibilityNodeInfo text =
                showTextViewAndGetInfo(textView, mActivity.getString(R.string.a_b));

        TestRequestPreparer responsivePreparer = new TestRequestPreparer(textView, true);
        TestRequestPreparer responsivePreparer2 = new TestRequestPreparer(textView, true);

        addAccessibilityRequestPreparer(responsivePreparer);
        addAccessibilityRequestPreparer(responsivePreparer2);

        requestExtraTextData(
                text, Set.of(responsivePreparer, responsivePreparer2), EXPECTING_NO_TIMEOUT);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MULTIPLE_REQUEST_PREPARER_FIX)
    public void testRequestPreparer_multiplePreparers_oneUnresponsive_requestTimesOut()
            throws Exception {
        final TextView textView = mActivity.findViewById(R.id.text);
        final AccessibilityNodeInfo text =
                showTextViewAndGetInfo(textView, mActivity.getString(R.string.a_b));

        TestRequestPreparer responsivePreparer = new TestRequestPreparer(textView, true);
        TestRequestPreparer unresponsivePreparer = new TestRequestPreparer(textView, false);

        addAccessibilityRequestPreparer(responsivePreparer);
        addAccessibilityRequestPreparer(unresponsivePreparer);

        requestExtraTextData(
                text, Set.of(responsivePreparer, unresponsivePreparer), EXPECTING_TIMEOUT);
    }

    private AccessibilityNodeInfo showTextViewAndGetInfo(
            final TextView textView, final String text) {
        sInstrumentation.runOnMainSync(
                () -> {
                    textView.setVisibility(View.VISIBLE);
                    textView.setText(text);
                });
        sInstrumentation.waitForIdleSync();

        return sUiAutomation.getRootInActiveWindow().findAccessibilityNodeInfosByText(text).get(0);
    }

    private Bundle getTextLocationArguments(int locationLength) {
        Bundle args = new Bundle();
        args.putInt(EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, 0);
        args.putInt(EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, locationLength);
        return args;
    }

    /**
     * Verifies that each request preparer is called on exactly once during {@code
     * refreshWithExtraData()}, and never beforehand. Asserts that the expected range of time
     * elapses depending on whether we want the request to time out or not.
     */
    private void requestExtraTextData(
            AccessibilityNodeInfo info,
            Set<TestRequestPreparer> preparers,
            boolean expectingTimeout)
            throws InterruptedException {
        final Bundle getTextArgs = getTextLocationArguments(info.getText().length());

        for (TestRequestPreparer preparer : preparers) {
            preparer.assertNotCalled();
        }

        final long startTime = SystemClock.elapsedRealtime();
        info.refreshWithExtraData(EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, getTextArgs);
        final long duration = SystemClock.elapsedRealtime() - startTime;

        for (TestRequestPreparer preparer : preparers) {
            preparer.waitForCall();
        }

        if (expectingTimeout) {
            assertWithMessage(
                            "Request returned too quickly ("
                                    + duration
                                    + "ms), "
                                    + "expected timeout (~"
                                    + REQUEST_PREPARER_TIMEOUT_MS
                                    + "ms)")
                    .that(duration)
                    .isAtLeast(REQUEST_PREPARER_TIMEOUT_MS);

        } else {
            assertWithMessage(
                            "Request should have completed within "
                                    + REQUEST_PREPARER_TIMEOUT_MS
                                    + "ms, but took "
                                    + duration
                                    + "ms")
                    .that(duration)
                    .isLessThan(REQUEST_PREPARER_TIMEOUT_MS);
        }
    }

    private static class TestRequestPreparer extends AccessibilityRequestPreparer {
        private final boolean mResponsive;
        private final CountDownLatch mInvokedCounter = new CountDownLatch(1);
        private final AtomicReference<Message> mMessage = new AtomicReference<>(null);

        TestRequestPreparer(View view, boolean responsive) {
            super(view, AccessibilityRequestPreparer.REQUEST_TYPE_EXTRA_DATA);
            mResponsive = responsive;
        }

        @Override
        public void onPrepareExtraData(
                int virtualViewId,
                String extraDataKey,
                Bundle args,
                Message preparationFinishedMessage) {
            mMessage.set(preparationFinishedMessage);
            mInvokedCounter.countDown();
            if (mResponsive) {
                preparationFinishedMessage.sendToTarget();
            }
        }

        private void waitForCall() throws InterruptedException {
            assertWithMessage("RequestPreparer was not called")
                    .that(mInvokedCounter.await(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS))
                    .isTrue();
        }

        private void assertNotCalled() {
            assertWithMessage("RequestPreparer should not have been called")
                    .that(mInvokedCounter.getCount())
                    .isEqualTo(1);
        }

        private Message getCallbackMessage() {
            return mMessage.get();
        }
    }
}
