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

import static android.app.NotificationManager.IMPORTANCE_DEFAULT;

import static com.google.common.truth.Truth.assertThat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteAction;
import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.hint.NotificationEvent;
import android.app.personalcontext.hint.NotificationHint;
import android.app.personalcontext.insight.ActionableInsight;
import android.app.personalcontext.insight.InsightActionDetails;
import android.app.personalcontext.insight.InsightDisplayDetails;
import android.app.personalcontext.insight.NotificationInsight;
import android.app.stubs.R;
import android.app.stubs.shared.NotificationHelper;
import android.app.stubs.shared.TestNotificationAssistant;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.service.notification.Adjustment;
import android.service.personalcontext.cts.EnableNotificationAssistantRule;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.ApiTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Build/Install/Run: atest CtsPersonalContextTestCases:NotificationHintFlowTest */
@RunWith(BedsteadJUnit4.class)
public class NotificationHintFlowTest extends ContextHintFlowTestBase {
    private static final String STUB_PACKAGE_NAME = "android.personalcontext.cts";
    private static final String NOTIFICATION_CHANNEL_ID = "ContextHintTest";
    private static final NotificationChannel NOTIFICATION_CHANNEL =
            new NotificationChannel(
                    NOTIFICATION_CHANNEL_ID, "ContextHintTest channel", IMPORTANCE_DEFAULT);
    private static final String ACTION_TITLE = "Test Notification Action";
    private static final String ACTION_DESCRIPTION = "Test Notification Description";
    private static final Uri ACTION_URI = Uri.parse("https://www.example.com");

    @Rule
    public final EnableNotificationAssistantRule mEnableAssistantRule =
            new EnableNotificationAssistantRule(STUB_PACKAGE_NAME);

    private NotificationManager mNotificationManager;
    private NotificationHelper mNotificationHelper;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        mNotificationManager = mContext.getSystemService(NotificationManager.class);
        mNotificationHelper = new NotificationHelper(mContext);
        // clear the deck so that our getActiveNotifications results are predictable
        mNotificationManager.cancelAll();

        // Ensure listener access isn't allowed before test runs (other tests could put
        // TestListener in an unexpected state)
        mNotificationHelper.disableListener(STUB_PACKAGE_NAME);
        mNotificationManager.createNotificationChannel(NOTIFICATION_CHANNEL);

        // Ensure that the tests are exempt from global service-related rate limits
        setEnableServiceNotificationRateLimit(false);
    }

    @After
    @Override
    public void tearDown() throws Exception {
        setEnableServiceNotificationRateLimit(true);

        mNotificationManager.cancelAll();
        mNotificationHelper.disableListener(STUB_PACKAGE_NAME);
        mNotificationManager.deleteNotificationChannel(NOTIFICATION_CHANNEL_ID);
        super.tearDown();
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.hint.NotificationHint#getNotificationEvent",
                "android.app.personalcontext.hint.NotificationEvent.NotificationEnqueuedEvent"
                        + "#getNotificationDetails",
                "android.app.personalcontext.hint.NotificationDetails#getPackageName",
            })
    @Test
    public void testNotificationPublished_agentUnderstanderReceivesNotificationHint()
            throws Exception {
        final NotificationHint receivedHint =
                waitForHint(NotificationHint.class, () -> sendNotification(1, R.drawable.black));

        assertThat(receivedHint).isNotNull();
        assertThat(receivedHint.getNotificationEvent()).isNotNull();
        assertThat(receivedHint.getNotificationEvent())
                .isInstanceOf(NotificationEvent.NotificationEnqueuedEvent.class);

        final NotificationEvent.NotificationEnqueuedEvent enqueuedEvent =
                (NotificationEvent.NotificationEnqueuedEvent) receivedHint.getNotificationEvent();
        assertThat(enqueuedEvent.getNotificationDetails().getPackageName())
                .isEqualTo(mContext.getPackageName());
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.insight.ActionableInsight#ActionableInsight",
                "android.app.personalcontext.insight.InsightActionDetails.Builder#Builder",
                "android.app.personalcontext.insight.InsightActionDetails.Builder#setPendingIntent",
                "android.app.personalcontext.insight.InsightActionDetails.Builder#setRemoteAction",
                "android.app.personalcontext.insight.InsightActionDetails.Builder#build",
                "android.app.personalcontext.insight.InsightDisplayDetails.Builder#Builder",
                "android.app.personalcontext.insight.InsightDisplayDetails.Builder#build",
                "android.app.personalcontext.insight.NotificationInsight.Builder#Builder",
                "android.app.personalcontext.insight.NotificationInsight.Builder#addChildInsight",
                "android.app.personalcontext.insight.NotificationInsight.Builder#build",
                "android.service.personalcontext.understander.UnderstandResult.Builder"
                        + "#setResponseForDestination",
                "android.service.notification.NotificationAssistantService"
                        + "#onSystemAdjustmentsReceived"
            })
    @Test
    public void testNotificationInsight_specifyingNotificationInsight_systemAdjustmentsReceived()
            throws Exception {
        final TestNotificationAssistant assistant = mEnableAssistantRule.getAssistant();
        assertThat(assistant).isNotNull();
        final CountDownLatch systemAdjustmentsLatch = assistant.setSystemAdjustmentsLatch(1);

        final Intent intent = new Intent(Intent.ACTION_VIEW, ACTION_URI);
        final PendingIntent pendingIntent =
                PendingIntent.getActivity(
                        mContext, /* requestCode= */ 0, intent, PendingIntent.FLAG_IMMUTABLE);
        final Icon icon = Icon.createWithResource(mContext, R.drawable.black);
        final RemoteAction remoteAction =
                new RemoteAction(icon, ACTION_TITLE, ACTION_DESCRIPTION, pendingIntent);
        final InsightActionDetails actionDetails =
                new InsightActionDetails.Builder()
                        .setPendingIntent(pendingIntent)
                        .setRemoteAction(remoteAction)
                        .build();
        final InsightDisplayDetails displayDetails =
                new InsightDisplayDetails.Builder(ACTION_TITLE, icon).build();
        final ActionableInsight actionableInsight =
                new ActionableInsight(actionDetails, displayDetails, /* branding= */ null);
        final NotificationInsight insight =
                new NotificationInsight.Builder().addChildInsight(actionableInsight).build();

        mTestServiceClient.setResponseInsight(
                PersonalContextManager.DESTINATION_NOTIFICATION, insight);

        final int notificationId = 2;
        final NotificationHint receivedHint =
                waitForHint(
                        NotificationHint.class,
                        () -> sendNotification(notificationId, R.drawable.black));
        assertThat(receivedHint).isNotNull();

        assertThat(systemAdjustmentsLatch.await(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                .isTrue();
        assertThat(assistant.mSystemAdjustments).isNotEmpty();

        final Adjustment adjustment = assistant.mSystemAdjustments.get(0);
        final List<Notification.Action> systemActions =
                adjustment
                        .getSignals()
                        .getParcelableArrayList(
                                Adjustment.KEY_CONTEXTUAL_ACTIONS, Notification.Action.class);
        assertThat(systemActions).isNotEmpty();

        final Notification.Action matchingSystemAction =
                systemActions.stream()
                        .filter(
                                action ->
                                        action.title != null
                                                && ACTION_TITLE.equals(action.title.toString()))
                        .findFirst()
                        .orElse(null);
        assertThat(matchingSystemAction).isNotNull();
        assertThat(matchingSystemAction.title.toString()).isEqualTo(ACTION_TITLE);
        assertThat(matchingSystemAction.actionIntent).isEqualTo(pendingIntent);
    }

    private void setEnableServiceNotificationRateLimit(boolean enable) throws IOException {
        String command =
                "cmd activity fgs-notification-rate-limit " + (enable ? "enable" : "disable");

        mNotificationHelper.runCommand(command, InstrumentationRegistry.getInstrumentation());
    }

    private void sendNotification(final int id, final int icon) {
        final Notification notification =
                new Notification.Builder(mContext, NOTIFICATION_CHANNEL_ID)
                        .setSmallIcon(icon)
                        .setWhen(System.currentTimeMillis())
                        .setContentTitle("notify#" + id)
                        .setContentText("This is #" + id + "notification  ")
                        .build();

        mNotificationManager.notify(id, notification);

        assertThat(
                        mNotificationHelper.findPostedNotification(
                                null, id, NotificationHelper.SEARCH_TYPE.APP))
                .isNotNull();
    }
}
