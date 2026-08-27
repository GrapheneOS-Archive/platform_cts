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

package android.service.personalcontext.cts.embedded;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.annotation.ColorInt;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.app.personalcontext.cts.ContextHintFlowTestBase;
import android.app.personalcontext.hint.ContextHintWrapper;
import android.app.personalcontext.insight.NotificationInsight;
import android.app.personalcontext.understander.FeedbackRequest;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.RemoteException;
import android.personalcontext.cts.testapp.UnderstanderTestServiceClient.EventListener;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.service.personalcontext.Flags;
import android.service.personalcontext.PersonalContextManager;
import android.service.personalcontext.embedded.ClientUpdateException;
import android.service.personalcontext.embedded.InsightSurfaceClient;
import android.service.personalcontext.embedded.InsightSurfaceClientUpdate;
import android.service.personalcontext.embedded.InsightSurfaceSession;
import android.service.personalcontext.embedded.InsightSurfaceSessionException;
import android.service.personalcontext.embedded.InsightVisualizerSession;
import android.service.personalcontext.embedded.VisualizerViewAction;
import android.service.personalcontext.hint.ChatMessageData;
import android.service.personalcontext.hint.MessagesHint;
import android.service.personalcontext.insight.ContextInsight;
import android.service.personalcontext.insight.DisplayInsight;
import android.service.personalcontext.insight.InsightDisplayDetails;
import android.service.personalcontext.insight.interaction.InsightEvent;
import android.text.TextUtils;
import android.util.Log;
import android.view.Display;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.annotations.EnsureUnlocked;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.PollingCheck;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

@RequiresFlagsEnabled({
    Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE,
    Flags.FLAG_ALLOW_UNDERSTANDER_REGISTRATION,
    Flags.FLAG_PUBLIC_APIS,
    Flags.FLAG_SURFACE_BASED_WORKFLOWS
})
@EnsureUnlocked
public class EmbeddedVisualizerWorkflowTest extends ContextHintFlowTestBase {
    private static final String TAG = "EmbeddedVisualizerWorkflowTest";
    private static final String TEST_VISUALIZER_TEXT = "CTS Visualizer Content";
    private static final String DEFAULT_HINT_MESSAGE_TEXT = "cts_embedded_hint";
    private static final long TIMEOUT_MS = 5000;

    private static final int MEASURE_SPEC_WIDTH_PX_1 = 150;
    private static final int MEASURE_SPEC_HEIGHT_PX_1 = 250;
    private static final int MEASURE_SPEC_WIDTH_PX_2 = 300;
    private static final int MEASURE_SPEC_HEIGHT_PX_2 = 100;

    private final Instrumentation mInstrumentation = InstrumentationRegistry.getInstrumentation();

    private final InsightSurfaceClient.ClientCallback mClientCallback =
            spy(new LoggingClientCallback());
    private final EventListener mEventListener = spy(new EventListener());

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        // Use adoptShellPermissionIdentity for these privileged permissions so we don't need to
        // pre-grant these permissions to the shell. Note that EnsureHasPermission does not work the
        // same way and will not work without pre-grants.
        mInstrumentation
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        Manifest.permission.PERSONAL_CONTEXT_HOST_INSIGHT_SURFACE,
                        Manifest.permission.PERSONAL_CONTEXT_PUBLISH_HINTS,
                        Manifest.permission.PERSONAL_CONTEXT_RECEIVE_INSIGHTS);

        final DisplayManager displayManager = mContext.getSystemService(DisplayManager.class);
        final Display defaultDisplay = displayManager.getDisplay(Display.DEFAULT_DISPLAY);
        mContext = mContext.createDisplayContext(defaultDisplay);

        final UiAutomation uiAutomation = mInstrumentation.getUiAutomation();
        final AccessibilityServiceInfo info = uiAutomation.getServiceInfo();
        if (info != null) {
            info.flags |=
                    AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
                            | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            uiAutomation.setServiceInfo(info);
        }
    }

    @After
    @Override
    public void tearDown() throws Exception {
        mTestServiceClient.clearVisualizerRemoteViews();
        mInstrumentation.getUiAutomation().dropShellPermissionIdentity();
        super.tearDown();
    }

    @ApiTest(
            apis = {
                "android.service.personalcontext.embedded.VisualizerViewAction.Builder"
                        + "#setEgressInsight",
                "android.service.personalcontext.embedded.VisualizerViewAction.Builder"
                        + "#setAttributionInsight",
                "android.service.personalcontext.embedded.VisualizerViewAction.Builder"
                        + "#setFeedbackRequest",
                "android.service.personalcontext.embedded.VisualizerViewAction.Builder"
                        + "#setShouldCloseSessionOnTriggered",
                "android.service.personalcontext.embedded.VisualizerViewAction.Builder#build",
                "android.service.personalcontext.embedded.VisualizerViewAction#getEgressInsight",
                "android.service.personalcontext.embedded.VisualizerViewAction"
                        + "#getAttributionInsight",
                "android.service.personalcontext.embedded.VisualizerViewAction#getFeedbackRequest",
                "android.service.personalcontext.embedded.VisualizerViewAction"
                        + "#shouldCloseSessionOnTriggered",
                "android.service.personalcontext.embedded.VisualizerViewAction#attach",
            })
    @Test
    public void testVisualizerViewAction_builderAndParcel() {
        final DisplayInsight egressInsight =
                new DisplayInsight(new InsightDisplayDetails.Builder("Egress Title").build(), null);
        final DisplayInsight attributionInsight =
                new DisplayInsight(new InsightDisplayDetails.Builder("Attr Title").build(), null);
        final NotificationInsight feedbackInsight = new NotificationInsight.Builder().build();
        final FeedbackRequest feedbackRequest =
                new FeedbackRequest(feedbackInsight, FeedbackRequest.FEEDBACK_PROPERTY_POSITIVE);

        final VisualizerViewAction egressAction =
                new VisualizerViewAction.Builder()
                        .setEgressInsight(egressInsight)
                        .setShouldCloseSessionOnTriggered(true)
                        .build();

        final VisualizerViewAction attributionAction =
                new VisualizerViewAction.Builder()
                        .setAttributionInsight(attributionInsight)
                        .setShouldCloseSessionOnTriggered(false)
                        .build();

        final VisualizerViewAction feedbackAction =
                new VisualizerViewAction.Builder()
                        .setFeedbackRequest(feedbackRequest)
                        .setShouldCloseSessionOnTriggered(true)
                        .build();

        // Attach the actions to the RemoteViews object.
        final RemoteViews remoteViews =
                new RemoteViews(mContext.getPackageName(), android.R.layout.simple_list_item_1);
        VisualizerViewAction.attach(
                mContext, remoteViews, android.R.id.text1, egressAction, attributionAction);

        // Parcel then unparcel the RemoteViews
        final RemoteViews unparceledRemoteViews =
                parcelAndUnparcel(remoteViews, RemoteViews.CREATOR);

        // Construct a real view from the RemoteViews
        final View root = unparceledRemoteViews.apply(mContext, new FrameLayout(mContext));
        // View has click actions attached, though we can't pull out our VisualizerViewAction and
        // inspect directly, as that's an internal implementation detail of RemoteViews.
        assertThat(root.findViewById(android.R.id.text1).hasOnClickListeners()).isTrue();

        // Classes maintain equality after parceling & unparceling.
        final VisualizerViewAction unparceledEgress =
                parcelAndUnparcel(egressAction, VisualizerViewAction.CREATOR);
        assertThat(unparceledEgress).isEqualTo(egressAction);

        final VisualizerViewAction unparceledAttr =
                parcelAndUnparcel(attributionAction, VisualizerViewAction.CREATOR);
        assertThat(unparceledAttr).isEqualTo(attributionAction);

        final VisualizerViewAction unparceledFeedback =
                parcelAndUnparcel(feedbackAction, VisualizerViewAction.CREATOR);
        assertThat(unparceledFeedback).isEqualTo(feedbackAction);
    }

    @ApiTest(
            apis = {
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder"
                        + "#setMeasureSpecs",
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder"
                        + "#setBackgroundColor",
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder"
                        + "#setNestedScrollAxes",
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder"
                        + "#setNestedScrollAxisLocked",
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder"
                        + "#setShouldBlur",
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder"
                        + "#setThemeResourceId",
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder#setExtras",
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder#addReceiver",
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder#build",
                "android.service.personalcontext.embedded.InsightSurfaceClient#register",
                "android.service.personalcontext.embedded.InsightSurfaceClient#publishHints",
                "android.service.personalcontext.embedded.InsightSurfaceClient#close",
                "android.service.personalcontext.embedded.InsightSurfaceClient.ClientCallback"
                        + "#onSessionCreated",
                "android.service.personalcontext.embedded.InsightSurfaceSession#getSurfacePackage",
                "android.service.personalcontext.embedded.InsightSurfaceSession#getClient",
                "android.service.personalcontext.embedded.InsightVisualizerSession"
                        + "#createRemoteViewsForHints",
                "android.service.personalcontext.embedded.InsightVisualizerSession#close",
            })
    @Test
    public void testVisualizationLifecycle() throws Exception {
        // Set up InsightSurfaceClient
        final int widthSpec =
                View.MeasureSpec.makeMeasureSpec(MEASURE_SPEC_WIDTH_PX_1, View.MeasureSpec.EXACTLY);
        final int heightSpec =
                View.MeasureSpec.makeMeasureSpec(
                        MEASURE_SPEC_HEIGHT_PX_1, View.MeasureSpec.EXACTLY);
        @ColorInt final int bgColor = Color.BLUE;
        final Bundle clientExtras = new Bundle();
        final String clientExtraKey = "key";
        final String clientExtraValue = "test_val";
        clientExtras.putString(clientExtraKey, clientExtraValue);

        final InsightSurfaceClient.InsightReceiver mockReceiver =
                mock(InsightSurfaceClient.InsightReceiver.class);

        final RemoteViews visualizerRemoteViews =
                new RemoteViews(mContext.getPackageName(), android.R.layout.simple_list_item_1);
        visualizerRemoteViews.setTextViewText(android.R.id.text1, TEST_VISUALIZER_TEXT);
        visualizerRemoteViews.setTextColor(android.R.id.text1, Color.BLACK);
        mTestServiceClient.setVisualizerRemoteViews(visualizerRemoteViews);
        mTestServiceClient.registerEventListener(mEventListener);

        try (InsightSurfaceClient client =
                new InsightSurfaceClient.Builder(mContext)
                        .setMeasureSpecs(widthSpec, heightSpec)
                        .setBackgroundColor(Color.valueOf(bgColor))
                        .setExtras(clientExtras)
                        .addReceiver(mockReceiver)
                        .build()) {
            final InsightSurfaceSession surfaceSession = registerAndAwaitSession(client);
            assertThat(surfaceSession.getSurfacePackage()).isNotNull();
            assertThat(surfaceSession.getClient()).isEqualTo(client);

            // Verify understander received onUnderstand with matching destinations and hint
            final ArgumentCaptor<List<ContextHintWrapper>> hintsCaptor =
                    ArgumentCaptor.forClass(List.class);
            verify(mEventListener, timeout(TIMEOUT_MS))
                    .onUnderstand(
                            hintsCaptor.capture(),
                            intThat(
                                    destinations ->
                                            (destinations
                                                            & PersonalContextManager
                                                                    .DESTINATION_EMBEDDED)
                                                    != 0));
            assertThat(hintsCaptor.getValue()).isNotEmpty();
            final android.app.personalcontext.hint.ContextHint receivedHint =
                    hintsCaptor.getValue().get(0).getContextHint();
            assertThat(receivedHint.getPublishingPackage()).isEqualTo(mContext.getPackageName());
            final android.app.personalcontext.hint.MessagesHint receivedMessagesHint =
                    (android.app.personalcontext.hint.MessagesHint) receivedHint;
            assertThat(receivedMessagesHint.getChatMessages()).hasSize(1);
            assertThat(receivedMessagesHint.getChatMessages().get(0).getText())
                    .isEqualTo(DEFAULT_HINT_MESSAGE_TEXT);

            // Verify visualizer receives onVisualizerCreateRemoteViews with matching extras
            // values from client
            final ArgumentCaptor<Bundle> extrasCaptor = ArgumentCaptor.forClass(Bundle.class);
            verify(mEventListener, timeout(TIMEOUT_MS))
                    .onVisualizerCreateRemoteViews(
                            eq(MEASURE_SPEC_WIDTH_PX_1),
                            eq(MEASURE_SPEC_HEIGHT_PX_1),
                            eq(bgColor),
                            extrasCaptor.capture());
            assertThat(extrasCaptor.getValue().getString(clientExtraKey))
                    .isEqualTo(clientExtraValue);

            // Test InsightSurfaceSession.update()
            final OutcomeReceiver<InsightSurfaceClientUpdate, ClientUpdateException>
                    mockOutcomeReceiver = mock(OutcomeReceiver.class);
            final int expectedColor = Color.GREEN;
            final InsightSurfaceClientUpdate update =
                    new InsightSurfaceClientUpdate.Builder()
                            .setMeasureSpecWidth(
                                    View.MeasureSpec.makeMeasureSpec(
                                            MEASURE_SPEC_WIDTH_PX_2, View.MeasureSpec.EXACTLY))
                            .setMeasureSpecHeight(
                                    View.MeasureSpec.makeMeasureSpec(
                                            MEASURE_SPEC_HEIGHT_PX_2, View.MeasureSpec.EXACTLY))
                            .setBackgroundColor(Color.valueOf(expectedColor))
                            .build();

            surfaceSession.update(update, mockOutcomeReceiver);

            verify(mockOutcomeReceiver, timeout(TIMEOUT_MS)).onResult(eq(update));
            verify(mEventListener, timeout(TIMEOUT_MS))
                    .onVisualizerCreateRemoteViews(
                            eq(MEASURE_SPEC_WIDTH_PX_2),
                            eq(MEASURE_SPEC_HEIGHT_PX_2),
                            eq(expectedColor),
                            any());
        }
        // Verify close is received by visualizer
        verify(mEventListener, timeout(TIMEOUT_MS))
                .onVisualizerClose(eq(InsightVisualizerSession.CLOSE_REASON_CLIENT_DISCONNECTED));
    }

    @ApiTest(
            apis = {
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder"
                        + "#setMeasureSpecs",
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder"
                        + "#setBackgroundColor",
                "android.service.personalcontext.embedded.InsightSurfaceClient.Builder"
                        + "#setNestedScrollAxes",
                "android.service.personalcontext.embedded.InsightSurfaceClient#register",
                "android.service.personalcontext.embedded.InsightSurfaceClient#publishHints",
                "android.service.personalcontext.embedded.InsightSurfaceClient#close",
                "android.service.personalcontext.embedded.InsightSurfaceSession#update",
                "android.service.personalcontext.embedded.InsightSurfaceClientUpdate.Builder"
                        + "#setBackgroundColor",
                "android.service.personalcontext.embedded.InsightSurfaceClientUpdate.Builder"
                        + "#setNestedScrollAxes",
                "android.service.personalcontext.embedded.InsightSurfaceClientUpdate.Builder#build",
            })
    @Test
    public void testVisualization_inPlaceClientUpdate() throws Exception {
        final int widthSpec =
                View.MeasureSpec.makeMeasureSpec(MEASURE_SPEC_WIDTH_PX_1, View.MeasureSpec.EXACTLY);
        final int heightSpec =
                View.MeasureSpec.makeMeasureSpec(
                        MEASURE_SPEC_HEIGHT_PX_1, View.MeasureSpec.EXACTLY);
        @ColorInt final int initialBgColor = Color.BLUE;
        @ColorInt final int updatedBgColor = Color.RED;

        final RemoteViews visualizerRemoteViews =
                new RemoteViews(mContext.getPackageName(), android.R.layout.simple_list_item_1);
        visualizerRemoteViews.setTextViewText(android.R.id.text1, TEST_VISUALIZER_TEXT);
        visualizerRemoteViews.setTextColor(android.R.id.text1, Color.BLACK);
        mTestServiceClient.setVisualizerRemoteViews(visualizerRemoteViews);
        mTestServiceClient.registerEventListener(mEventListener);

        try (InsightSurfaceClient client =
                new InsightSurfaceClient.Builder(mContext)
                        .setMeasureSpecs(widthSpec, heightSpec)
                        .setBackgroundColor(Color.valueOf(initialBgColor))
                        .setNestedScrollAxes(View.SCROLL_AXIS_NONE)
                        .build()) {
            final InsightSurfaceSession surfaceSession = registerAndAwaitSession(client);
            assertThat(surfaceSession).isNotNull();
            assertThat(surfaceSession.getSurfacePackage()).isNotNull();

            // Verify visualizer receives initial onVisualizerCreateRemoteViews
            verify(mEventListener, timeout(TIMEOUT_MS))
                    .onVisualizerCreateRemoteViews(
                            eq(MEASURE_SPEC_WIDTH_PX_1),
                            eq(MEASURE_SPEC_HEIGHT_PX_1),
                            eq(initialBgColor),
                            any());

            // Perform in-place update (background color and nested scroll axes only)
            final OutcomeReceiver<InsightSurfaceClientUpdate, ClientUpdateException>
                    mockOutcomeReceiver = mock(OutcomeReceiver.class);
            final InsightSurfaceClientUpdate update =
                    new InsightSurfaceClientUpdate.Builder()
                            .setBackgroundColor(Color.valueOf(updatedBgColor))
                            .setNestedScrollAxes(View.SCROLL_AXIS_VERTICAL)
                            .build();

            surfaceSession.update(update, mockOutcomeReceiver);

            // Verify onResult is received immediately
            verify(mockOutcomeReceiver, timeout(TIMEOUT_MS)).onResult(eq(update));

            // Verify visualizer did NOT receive a second createRemoteViews call
            verify(mEventListener, times(1))
                    .onVisualizerCreateRemoteViews(anyInt(), anyInt(), anyInt(), any());
        }

        // Verify close is received by visualizer
        verify(mEventListener, timeout(TIMEOUT_MS))
                .onVisualizerClose(eq(InsightVisualizerSession.CLOSE_REASON_CLIENT_DISCONNECTED));
    }

    @ApiTest(
            apis = {
                "android.service.personalcontext.embedded.InsightSurfaceClient#register",
                "android.service.personalcontext.embedded.InsightSurfaceClient#publishHints",
                "android.service.personalcontext.embedded.InsightSurfaceClient.ClientCallback"
                        + "#onSessionCreated",
                "android.service.personalcontext.embedded.InsightSurfaceClient.ClientCallback"
                        + "#onSessionDestroyed",
                "android.service.personalcontext.embedded.InsightSurfaceClient.InsightReceiver"
                        + "#onReceive",
                "android.service.personalcontext.embedded.InsightSurfaceSession#getSurfacePackage",
                "android.service.personalcontext.embedded.InsightVisualizerSession"
                        + "#createRemoteViewsForHints",
            })
    @Test
    public void testVisualization_uiRenderingAndEgress() throws Exception {
        final InsightSurfaceClient.InsightReceiver mockReceiver =
                mock(InsightSurfaceClient.InsightReceiver.class);

        final RemoteViews visualizerRemoteViews =
                new RemoteViews(mContext.getPackageName(), android.R.layout.simple_list_item_1);
        visualizerRemoteViews.setTextViewText(android.R.id.text1, TEST_VISUALIZER_TEXT);
        visualizerRemoteViews.setTextColor(android.R.id.text1, Color.BLACK);

        final DisplayInsight egressInsight =
                new DisplayInsight(new InsightDisplayDetails.Builder("Egress Title").build(), null);
        createRemoteViewsWithEgress(egressInsight);
        mTestServiceClient.registerEventListener(mEventListener);

        try (InsightSurfaceClient client =
                new InsightSurfaceClient.Builder(mContext)
                        .setMeasureSpecs(
                                View.MeasureSpec.makeMeasureSpec(
                                        MEASURE_SPEC_WIDTH_PX_2, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(
                                        MEASURE_SPEC_HEIGHT_PX_2, View.MeasureSpec.EXACTLY))
                        .setBackgroundColor(Color.valueOf(Color.LTGRAY))
                        .addReceiver(mockReceiver)
                        .build()) {
            final InsightSurfaceSession surfaceSession = registerAndAwaitSession(client);

            // Launch activity and attach SurfacePackage to SurfaceView
            try (ActivityScenario<CtsSurfaceViewActivity> scenario =
                    ActivityScenario.launch(CtsSurfaceViewActivity.class)) {
                scenario.onActivity(
                        act -> act.setChildSurfacePackage(surfaceSession.getSurfacePackage()));

                // Verify embedded a11y node is found
                final AccessibilityNodeInfo visualizerTextNode =
                        waitForNodeWithText(TEST_VISUALIZER_TEXT, TIMEOUT_MS);
                assertThat(visualizerTextNode).isNotNull();

                // Click text to trigger attached VisualizerViewAction egress
                visualizerTextNode.performAction(AccessibilityNodeInfo.ACTION_CLICK);

                // Verify Understander receives onInsightEvent with EVENT_USER_EGRESS_REQUESTED
                assertInsightEventReported(InsightEvent.EVENT_USER_EGRESS_REQUESTED, egressInsight);

                // Verify client received the egressed insight
                verify(mockReceiver, timeout(TIMEOUT_MS)).onReceive(egressInsight);

                // Verify client received onSessionDestroyed from the dismiss action
                verify(mClientCallback, timeout(TIMEOUT_MS)).onSessionDestroyed(eq(surfaceSession));
            }
        }
    }

    @ApiTest(
            apis = {
                "android.service.personalcontext.embedded.InsightSurfaceClient#register",
                "android.service.personalcontext.embedded.InsightSurfaceClient#publishHints",
                "android.service.personalcontext.embedded.InsightSurfaceClient.ClientCallback"
                        + "#onSessionCreated",
                "android.service.personalcontext.embedded.InsightSurfaceClient.ClientCallback"
                        + "#onSessionDestroyed",
                "android.service.personalcontext.embedded.InsightSurfaceClient.InsightReceiver"
                        + "#onReceive",
                "android.service.personalcontext.embedded.InsightSurfaceSession#getSurfacePackage",
                "android.service.personalcontext.embedded.InsightVisualizerSession"
                        + "#createRemoteViewsForHints",
                "android.service.personalcontext.embedded.VisualizerViewAction#attach",
                "android.service.personalcontext.embedded.VisualizerViewAction.Builder"
                        + "#setEgressInsight",
                "android.service.personalcontext.embedded.VisualizerViewAction.Builder"
                        + "#setAttributionInsight",
                "android.service.personalcontext.embedded.VisualizerViewAction.Builder"
                        + "#setShouldCloseSessionOnTriggered",
            })
    @Test
    public void testVisualization_uiRenderingAndLongClick() throws Exception {
        final InsightSurfaceClient.InsightReceiver mockReceiver =
                mock(InsightSurfaceClient.InsightReceiver.class);

        final RemoteViews visualizerRemoteViews =
                new RemoteViews(mContext.getPackageName(), android.R.layout.simple_list_item_1);
        visualizerRemoteViews.setTextViewText(android.R.id.text1, TEST_VISUALIZER_TEXT);
        visualizerRemoteViews.setTextColor(android.R.id.text1, Color.BLACK);

        final DisplayInsight clickEgressInsight =
                new DisplayInsight(
                        new InsightDisplayDetails.Builder("Click Egress Title").build(), null);
        final DisplayInsight longClickAttributionInsight =
                new DisplayInsight(
                        new InsightDisplayDetails.Builder("Long Click Attr Title").build(), null);

        final VisualizerViewAction clickAction =
                new VisualizerViewAction.Builder()
                        .setEgressInsight(clickEgressInsight)
                        .setShouldCloseSessionOnTriggered(false)
                        .build();

        final VisualizerViewAction longClickAction =
                new VisualizerViewAction.Builder()
                        .setAttributionInsight(longClickAttributionInsight)
                        .setShouldCloseSessionOnTriggered(true)
                        .build();

        VisualizerViewAction.attach(
                mContext, visualizerRemoteViews, android.R.id.text1, clickAction, longClickAction);
        mTestServiceClient.setVisualizerRemoteViews(visualizerRemoteViews);
        mTestServiceClient.registerEventListener(mEventListener);

        try (InsightSurfaceClient client =
                new InsightSurfaceClient.Builder(mContext)
                        .setMeasureSpecs(
                                View.MeasureSpec.makeMeasureSpec(
                                        MEASURE_SPEC_WIDTH_PX_2, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(
                                        MEASURE_SPEC_HEIGHT_PX_2, View.MeasureSpec.EXACTLY))
                        .setBackgroundColor(Color.valueOf(Color.LTGRAY))
                        .addReceiver(mockReceiver)
                        .build()) {
            final InsightSurfaceSession surfaceSession = registerAndAwaitSession(client);

            // Launch activity and attach SurfacePackage to SurfaceView
            try (ActivityScenario<CtsSurfaceViewActivity> scenario =
                    ActivityScenario.launch(CtsSurfaceViewActivity.class)) {
                scenario.onActivity(
                        act -> act.setChildSurfacePackage(surfaceSession.getSurfacePackage()));

                // Verify embedded a11y node is found
                final AccessibilityNodeInfo visualizerTextNode =
                        waitForNodeWithText(TEST_VISUALIZER_TEXT, TIMEOUT_MS);
                assertThat(visualizerTextNode).isNotNull();

                // Trigger short click action
                visualizerTextNode.performAction(AccessibilityNodeInfo.ACTION_CLICK);

                // Verify understander receives onInsightEvent with EVENT_USER_EGRESS_REQUESTED
                assertInsightEventReported(
                        InsightEvent.EVENT_USER_EGRESS_REQUESTED, clickEgressInsight);

                // Verify client received the egressed insight
                verify(mockReceiver, timeout(TIMEOUT_MS)).onReceive(clickEgressInsight);

                // Next trigger long click action
                visualizerTextNode.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK);

                // Verify understander receives onInsightEvent with EVENT_USER_ATTRIBUTION_REQUESTED
                assertInsightEventReported(
                        InsightEvent.EVENT_USER_ATTRIBUTION_REQUESTED, longClickAttributionInsight);

                // Verify client received onSessionDestroyed from the long-click dismiss action
                verify(mClientCallback, timeout(TIMEOUT_MS)).onSessionDestroyed(eq(surfaceSession));
            }
        }
    }

    @ApiTest(
            apis = {
                "android.service.personalcontext.embedded.InsightSurfaceClient#register",
                "android.service.personalcontext.embedded.InsightSurfaceClient#publishHints",
                "android.service.personalcontext.embedded.InsightSurfaceClient.ClientCallback"
                        + "#onSessionCreated",
                "android.service.personalcontext.embedded.InsightSurfaceClient.ClientCallback"
                        + "#onSessionDestroyed",
                "android.service.personalcontext.embedded.InsightVisualizerSession"
                        + "#createRemoteViewsForHints",
                "android.service.personalcontext.embedded.InsightVisualizerSession#close",
            })
    @Test
    public void testVisualization_nullRemoteViewsEndsSession() throws Exception {
        // Set visualizer to return null from createRemoteViewsForHints
        mTestServiceClient.setVisualizerRemoteViews(null);
        mTestServiceClient.registerEventListener(mEventListener);

        try (InsightSurfaceClient client =
                new InsightSurfaceClient.Builder(mContext)
                        .setMeasureSpecs(
                                View.MeasureSpec.makeMeasureSpec(
                                        MEASURE_SPEC_WIDTH_PX_1, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(
                                        MEASURE_SPEC_HEIGHT_PX_1, View.MeasureSpec.EXACTLY))
                        .setBackgroundColor(Color.valueOf(Color.BLUE))
                        .build()) {
            final InsightSurfaceSession surfaceSession = registerAndAwaitSession(client);

            // Verify visualizer received onVisualizerCreateRemoteViews
            verify(mEventListener, timeout(TIMEOUT_MS))
                    .onVisualizerCreateRemoteViews(
                            eq(MEASURE_SPEC_WIDTH_PX_1),
                            eq(MEASURE_SPEC_HEIGHT_PX_1),
                            eq(Color.BLUE),
                            any(Bundle.class));

            // Verify visualizer received close callback with CLOSE_REASON_VISUALIZER_DECISION
            verify(mEventListener, timeout(TIMEOUT_MS))
                    .onVisualizerClose(
                            eq(InsightVisualizerSession.CLOSE_REASON_VISUALIZER_DECISION));

            // Verify client callback received onSessionDestroyed because returning null ends the
            // session
            verify(mClientCallback, timeout(TIMEOUT_MS)).onSessionDestroyed(eq(surfaceSession));
        }
    }

    private InsightSurfaceSession registerAndAwaitSession(InsightSurfaceClient client) {
        client.register(mContext.getMainExecutor(), mClientCallback);
        client.publishHints(
                Set.of(
                        new MessagesHint.Builder(mContext.getPackageName())
                                .setChatMessages(
                                        List.of(
                                                new ChatMessageData.Builder()
                                                        .setText(DEFAULT_HINT_MESSAGE_TEXT)
                                                        .setAuthor("user")
                                                        .setReferenceTime(Instant.now())
                                                        .setOutgoingMessage(true)
                                                        .build()))
                                .build()));

        final ArgumentCaptor<InsightSurfaceSession> sessionCaptor =
                ArgumentCaptor.forClass(InsightSurfaceSession.class);
        verify(mClientCallback, timeout(TIMEOUT_MS)).onSessionCreated(sessionCaptor.capture());
        return sessionCaptor.getValue();
    }

    private void assertInsightEventReported(int expectedEventType, DisplayInsight expectedInsight) {
        final ArgumentCaptor<InsightEvent> eventCaptor =
                ArgumentCaptor.forClass(InsightEvent.class);
        verify(mEventListener, timeout(TIMEOUT_MS)).onInsightEvent(any(), eventCaptor.capture());
        clearInvocations(mEventListener);
        final InsightEvent event = eventCaptor.getValue();
        assertThat(event.getEventType()).isEqualTo(expectedEventType);
        final android.app.personalcontext.insight.ContextInsight eventInsight =
                event.getEventInsight();
        assertThat(eventInsight)
                .isInstanceOf(android.app.personalcontext.insight.DisplayInsight.class);
        final android.app.personalcontext.insight.DisplayInsight appDisplayInsight =
                (android.app.personalcontext.insight.DisplayInsight) eventInsight;
        assertThat(appDisplayInsight.getInsightId()).isEqualTo(expectedInsight.getInsightId());
        assertThat(appDisplayInsight.getDetails().getTitle().toString())
                .isEqualTo(expectedInsight.getDetails().getTitle().toString());
    }

    private void createRemoteViewsWithEgress(ContextInsight egressInsight) throws RemoteException {
        // Configure visualizer RemoteViews with egress action to be returned by understander
        final RemoteViews visualizerRemoteViews =
                new RemoteViews(mContext.getPackageName(), android.R.layout.simple_list_item_1);
        visualizerRemoteViews.setTextViewText(android.R.id.text1, TEST_VISUALIZER_TEXT);
        visualizerRemoteViews.setTextColor(android.R.id.text1, Color.BLACK);

        final VisualizerViewAction action =
                new VisualizerViewAction.Builder()
                        .setEgressInsight(egressInsight)
                        .setShouldCloseSessionOnTriggered(true)
                        .build();
        VisualizerViewAction.attach(
                mContext, visualizerRemoteViews, android.R.id.text1, action, null);
        mTestServiceClient.setVisualizerRemoteViews(visualizerRemoteViews);
    }

    private void dumpNodeHierarchy(AccessibilityNodeInfo node, int depth) {
        if (node == null) return;
        StringBuilder sb = new StringBuilder();
        sb.repeat("  ", Math.max(0, depth));
        sb.append(
                String.format(
                        "- [%s] text='%s' viewId=%s",
                        node.getClassName(), node.getText(), node.getViewIdResourceName()));
        Log.i(TAG, String.format("AccessibilityHierarchy: %s", sb));
        for (int i = 0; i < node.getChildCount(); i++) {
            dumpNodeHierarchy(node.getChild(i), depth + 1);
        }
    }

    private AccessibilityNodeInfo waitForNodeWithText(String text, long timeoutMs) {
        final AtomicReference<AccessibilityNodeInfo> nodeRef = new AtomicReference<>();
        try {
            PollingCheck.waitFor(
                    timeoutMs,
                    () -> {
                        final AccessibilityNodeInfo root =
                                mInstrumentation.getUiAutomation().getRootInActiveWindow();
                        final AccessibilityNodeInfo node = findNodeByText(root, text);
                        if (node != null) {
                            nodeRef.set(node);
                            return true;
                        }
                        return false;
                    });
            return nodeRef.get();
        } catch (AssertionError e) {
            final AccessibilityNodeInfo root =
                    mInstrumentation.getUiAutomation().getRootInActiveWindow();
            Log.w(TAG, "waitForNodeWithText timed out. Full a11y hierarchy:");
            dumpNodeHierarchy(root, 0);
            return null;
        }
    }

    private AccessibilityNodeInfo findNodeByText(AccessibilityNodeInfo root, String text) {
        if (TextUtils.equals(text, root.getText())) {
            return root;
        }
        final int childCount = root.getChildCount();
        for (int i = 0; i < childCount; i++) {
            final AccessibilityNodeInfo child = root.getChild(i);
            if (child == null) {
                continue;
            }
            final AccessibilityNodeInfo result = findNodeByText(child, text);
            if (result != null) {
                return result;
            }
        }
        return null;
    }

    private static <T extends Parcelable> T parcelAndUnparcel(
            T object, Parcelable.Creator<T> creator) {
        final Parcel parcel = Parcel.obtain();
        try {
            object.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            return creator.createFromParcel(parcel);
        } finally {
            parcel.recycle();
        }
    }

    public static class LoggingClientCallback implements InsightSurfaceClient.ClientCallback {
        @Override
        public void onSessionCreated(@NonNull InsightSurfaceSession session) {
            Log.i(
                    TAG,
                    String.format(
                            "onSessionCreated: session=%s, package=%s",
                            session, session.getSurfacePackage()));
        }

        @Override
        public void onSessionUpdated(@NonNull InsightSurfaceSession session) {
            Log.i(TAG, String.format("onSessionUpdated: %s", session));
        }

        @Override
        public void onSessionDestroyed(@NonNull InsightSurfaceSession session) {
            Log.i(TAG, String.format("onSessionDestroyed: session=%s", session));
        }

        @Override
        public void onError(@NonNull InsightSurfaceSessionException exception) {
            Log.e(
                    TAG,
                    String.format(
                            "onError: code=%d, msg=%s",
                            exception.getErrorCode(), exception.getMessage()),
                    exception);
        }

        @Override
        public void onScrollStart(int axes) {
            Log.i(TAG, String.format("onScrollStart: axes=%d", axes));
        }

        @Override
        public void onScrollDelta(float x, float y) {
            Log.i(TAG, String.format("onScrollDelta: x=%f, y=%f", x, y));
        }

        @Override
        public void onScrollStop(int axes, float velocityX, float velocityY) {
            Log.i(
                    TAG,
                    String.format(
                            "onScrollStop: axes=%d, vx=%f, vy=%f", axes, velocityX, velocityY));
        }

        @Override
        public void onSizeChanged(int width, int height) {
            Log.i(TAG, String.format("onSizeChanged: w=%d, h=%d", width, height));
        }
    }
}
