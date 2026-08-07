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

package android.app.notification.current.cts;

import static android.os.IBinder.FrozenStateChangeCallback.STATE_FROZEN;
import static android.os.IBinder.FrozenStateChangeCallback.STATE_UNFROZEN;

import static com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_INTERRUPTION_FILTER_CHANGED;
import static com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_LISTENER_CONNECTED;
import static com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_LISTENER_DISCONNECTED;
import static com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_LISTENER_HINTS_CHANGED;
import static com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_NOTIFICATION_POSTED;
import static com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_NOTIFICATION_RANKING_UPDATE;
import static com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_NOTIFICATION_REMOVED;
import static com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_SILENT_STATUS_BAR_ICONS_VISIBILITY_CHANGED;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeTrue;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.stubs.R;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.ConditionVariable;
import android.os.IBinder;
import android.os.IBinder.FrozenStateChangeCallback;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.DeviceConfig;
import android.service.notification.NotificationListenerService;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.DeviceConfigStateHelper;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;
import com.android.compatibility.common.util.ThrowingRunnable;
import com.android.server.notification.Flags;
import com.android.test.notificationlistener.IFreezableNotificationListenerCallback;
import com.android.test.notificationlistener.IFreezableNotificationListenerControl;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * CTS test to verify the frozen NotificationListenerService lifecycle and ensure that the grace
 * period / time-to-freeze remains consistent across device implementations.
 */
@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled(Flags.FLAG_ALLOW_FREEZING_IDLE_NLS)
public class FreezableNotificationListenerTest extends BaseNotificationManagerTest {
    private static final String TAG = "FreezableNotificationListenerTest";
    private static final String HELPER_PKG = "com.android.test.notificationlistener";
    private static final ComponentName LISTENER_COMPONENT =
            new ComponentName(HELPER_PKG, HELPER_PKG + ".FreezableNotificationListener");
    private static final ComponentName CONTROL_COMPONENT =
            new ComponentName(
                    HELPER_PKG, HELPER_PKG + ".FreezableNotificationListenerControlService");

    private static final String FREEZE_DEBOUNCE_TIMEOUT_KEY = "freeze_debounce_timeout";
    private static final String NLS_COMPLETION_DURATION_MS_KEY = "nls_completion_duration_ms";
    private static final long TEST_NLS_COMPLETION_DURATION_MS = 5_000L;
    private static final long FREEZE_TIME_BUFFER_MS = 5_000L;

    private static final long CALLBACK_TIMEOUT_MS = 2_000L;
    private static final long INITIALIZATION_TIMEOUT_MS = 30_000L;
    private static final long MAX_FREEZE_WAIT_TIMEOUT_MS = 60_000L;
    private static final long UNFREEZE_TIMEOUT_MS = 5_000L;

    private record FreezeEvent(int state, long timestamp) {}

    private record CallbackEvent(String eventType, long timestamp) {}

    private volatile IBinder mRemoteBinder;
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final BlockingQueue<FreezeEvent> mFrozenStateQueue = new LinkedBlockingQueue<>();
    private final AtomicInteger mCurrentFrozenState = new AtomicInteger(-1);
    private final FrozenStateChangeCallback mFreezeCallback =
            (binder, state) -> {
                final long now = SystemClock.elapsedRealtime();
                mCurrentFrozenState.set(state);
                Log.d(TAG, "onFrozenStateChanged: state=" + state + " at " + now);
                mFrozenStateQueue.offer(new FreezeEvent(state, now));
            };
    private final BlockingQueue<CallbackEvent> mReceivedEvents = new LinkedBlockingQueue<>();
    private final DeviceConfigStateHelper mSystemUiDeviceConfig =
            new DeviceConfigStateHelper(DeviceConfig.NAMESPACE_SYSTEMUI);
    private final DeviceConfigStateHelper mAmsNativeDeviceConfig =
            new DeviceConfigStateHelper(DeviceConfig.NAMESPACE_ACTIVITY_MANAGER_NATIVE_BOOT);

    private final IFreezableNotificationListenerCallback mEventCallback =
            new IFreezableNotificationListenerCallback.Stub() {
                @Override
                public void onEventReceived(String eventType, long elapsedRealtimeMs) {
                    mReceivedEvents.offer(new CallbackEvent(eventType, elapsedRealtimeMs));
                    Log.d(
                            TAG,
                            "Received event on test runner: "
                                    + eventType
                                    + " at "
                                    + elapsedRealtimeMs);
                }
            };

    @Before
    public void setUp() throws Exception {
        assumeTrue("App freezer is not enabled", isAppFreezerEnabled());
        mAmsNativeDeviceConfig.set(FREEZE_DEBOUNCE_TIMEOUT_KEY, "100");
        mSystemUiDeviceConfig.set(
                NLS_COMPLETION_DURATION_MS_KEY, String.valueOf(TEST_NLS_COMPLETION_DURATION_MS));

        toggleExternalListenerAccess(LISTENER_COMPONENT, true);
        bindAndRegisterCallback();
        ensureRemoteProcessFrozen();
        clearQueues();
    }

    @After
    public void tearDown() throws Exception {
        if (mRemoteBinder != null) {
            try {
                mRemoteBinder.removeFrozenStateChangeCallback(mFreezeCallback);
            } catch (Exception ignored) {
            }
        }
        mExecutor.shutdownNow();
        mAmsNativeDeviceConfig.restoreOriginalValues();
        mSystemUiDeviceConfig.restoreOriginalValues();
        mNotificationManager.cancelAll();
        toggleExternalListenerAccess(LISTENER_COMPONENT, false);
    }

    private void ensureRemoteProcessFrozen() {
        PollingCheck.waitFor(
                MAX_FREEZE_WAIT_TIMEOUT_MS,
                () -> mCurrentFrozenState.get() == STATE_FROZEN,
                () -> "Remote NLS process did not settle into a frozen state");
    }

    private void clearQueues() {
        mFrozenStateQueue.clear();
        mReceivedEvents.clear();
    }

    private void bindAndRegisterCallback() throws Exception {
        final ConditionVariable cv = new ConditionVariable();
        final Intent intent = new Intent().setComponent(CONTROL_COMPONENT);
        ServiceConnection connection =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        mRemoteBinder = service;
                        IFreezableNotificationListenerControl control =
                                IFreezableNotificationListenerControl.Stub.asInterface(service);
                        try {
                            control.registerCallback(mEventCallback);
                            cv.open();
                        } catch (RemoteException e) {
                            Log.e(TAG, "FATAL! Failed to register callback", e);
                        }
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {
                        Log.e(TAG, "Remote service " + name + " disconnected unexpectedly!");
                        cv.close();
                        mRemoteBinder = null;
                    }
                };

        mContext.bindService(
                intent,
                Context.BindServiceFlags.of(Context.BIND_AUTO_CREATE),
                mExecutor,
                connection);
        assertWithMessage("Failed to connect to FreezableNotificationListenerControlService")
                .that(cv.block(INITIALIZATION_TIMEOUT_MS))
                .isTrue();

        mRemoteBinder.addFrozenStateChangeCallback(mExecutor, mFreezeCallback);
        mContext.unbindService(connection);
    }

    private FreezeEvent waitForFrozenState(int expectedState, long timeoutMs) {
        return PollingCheck.waitFor(
                timeoutMs,
                () -> mFrozenStateQueue.poll(),
                event -> (event != null && event.state == expectedState));
    }

    private CallbackEvent waitForCallbackEvent(String expectedEvent, long timeoutMs) {
        return PollingCheck.waitFor(
                timeoutMs,
                () -> mReceivedEvents.poll(),
                ce -> (ce != null && Objects.equals(expectedEvent, ce.eventType)));
    }

    private void setupAndSettle(ThrowingRunnable setupAction, String... expectedEvents)
            throws Exception {
        setupAction.run();
        int eventIdx = 0;
        while (eventIdx < expectedEvents.length) {
            final String expectedEventType = expectedEvents[eventIdx];
            final CallbackEvent event =
                    waitForCallbackEvent(expectedEventType, CALLBACK_TIMEOUT_MS);
            Log.d(TAG, "setupAndSettle: waitForCallbackEvent returned " + event);
            assertThat(event).isNotNull();
            assertThat(event.eventType).isEqualTo(expectedEventType);
            eventIdx++;
        }
        ensureRemoteProcessFrozen();
    }

    private void verifyEventUnfreezesAndMeasuresTimeToFreeze(
            String expectedEvent, ThrowingRunnable triggerAction) throws Exception {
        // When we reach here, any disturbance from setting up should already be settled and the
        // remote should be idle and frozen.
        assertThat(mCurrentFrozenState.get()).isEqualTo(STATE_FROZEN);
        clearQueues();

        triggerAction.run();

        // Verify remote NLS process unfreezes to respond to the action.
        waitForFrozenState(STATE_UNFROZEN, UNFREEZE_TIMEOUT_MS);

        // Wait for callback notification from the NLS process.
        final CallbackEvent event = waitForCallbackEvent(expectedEvent, CALLBACK_TIMEOUT_MS);
        assertThat(event).isNotNull();
        assertThat(event.eventType).isEqualTo(expectedEvent);

        final long tStart = event.timestamp;
        assertThat(tStart).isGreaterThan(0L);

        // We expect the NLS process to eventually freeze now.
        final FreezeEvent freezeEvent =
                waitForFrozenState(STATE_FROZEN, MAX_FREEZE_WAIT_TIMEOUT_MS);
        assertThat(freezeEvent).isNotNull();
        assertThat(freezeEvent.state).isEqualTo(STATE_FROZEN);

        validateFreezeTime(expectedEvent, freezeEvent.timestamp - tStart);
    }

    private static void validateFreezeTime(String expectedEvent, long timeToFreeze) {
        assertThat(timeToFreeze).isGreaterThan(0);

        final long minAcceptableTime = TEST_NLS_COMPLETION_DURATION_MS - FREEZE_TIME_BUFFER_MS;
        final long maxAcceptableTime = TEST_NLS_COMPLETION_DURATION_MS + FREEZE_TIME_BUFFER_MS;

        Log.d(TAG, "Time to freeze after " + expectedEvent + ": " + timeToFreeze + " ms");
        assertWithMessage(
                        "Time to freeze after "
                                + expectedEvent
                                + " ("
                                + timeToFreeze
                                + "ms) out of acceptable range ["
                                + minAcceptableTime
                                + "ms, "
                                + maxAcceptableTime
                                + "ms]")
                .that(timeToFreeze)
                .isAtLeast(minAcceptableTime);
        assertWithMessage(
                        "Time to freeze after "
                                + expectedEvent
                                + " ("
                                + timeToFreeze
                                + "ms) exceeded acceptable ceiling ["
                                + minAcceptableTime
                                + "ms, "
                                + maxAcceptableTime
                                + "ms]")
                .that(timeToFreeze)
                .isAtMost(maxAcceptableTime);
    }

    @Test
    public void onNotificationPosted() throws Exception {
        try {
            verifyEventUnfreezesAndMeasuresTimeToFreeze(
                    EVENT_ON_NOTIFICATION_POSTED, () -> sendNotification(201, R.drawable.black));
        } finally {
            mNotificationManager.cancel(201);
        }
    }

    @Test
    public void onNotificationRemoved() throws Exception {
        setupAndSettle(() -> sendNotification(202, R.drawable.black), EVENT_ON_NOTIFICATION_POSTED);
        try {
            verifyEventUnfreezesAndMeasuresTimeToFreeze(
                    EVENT_ON_NOTIFICATION_REMOVED, () -> mNotificationManager.cancel(202));
        } finally {
            mNotificationManager.cancel(202);
        }
    }

    @Test
    public void onNotificationRankingUpdate() throws Exception {
        final NotificationChannel channel =
                new NotificationChannel(
                        "ranking_update_channel",
                        "Ranking Channel",
                        NotificationManager.IMPORTANCE_DEFAULT);
        mNotificationManager.createNotificationChannel(channel);
        setupAndSettle(
                () -> {
                    final Notification n =
                            new Notification.Builder(mContext, channel.getId())
                                    .setSmallIcon(R.drawable.black)
                                    .setContentTitle("Ranking Notification")
                                    .build();
                    mNotificationManager.notify(203, n);
                },
                EVENT_ON_NOTIFICATION_POSTED);
        try {
            verifyEventUnfreezesAndMeasuresTimeToFreeze(
                    EVENT_ON_NOTIFICATION_RANKING_UPDATE,
                    () -> {
                        channel.setImportance(NotificationManager.IMPORTANCE_HIGH);
                        SystemUtil.runWithShellPermissionIdentity(
                                () ->
                                        mNotificationManager.updateNotificationChannel(
                                                mContext.getPackageName(),
                                                Process.myUid(),
                                                channel));
                    });
        } finally {
            mNotificationManager.cancel(203);
            mNotificationManager.deleteNotificationChannel(channel.getId());
        }
    }

    @Test
    public void onListenerHintsChanged() throws Exception {
        setUpNotifListener();
        try {
            mListener.requestListenerHints(0);
            ensureRemoteProcessFrozen();
            verifyEventUnfreezesAndMeasuresTimeToFreeze(
                    EVENT_ON_LISTENER_HINTS_CHANGED,
                    () ->
                            mListener.requestListenerHints(
                                    NotificationListenerService.HINT_HOST_DISABLE_CALL_EFFECTS));
        } finally {
            if (mListener != null) {
                mListener.requestListenerHints(0);
            }
        }
    }

    @Test
    public void onInterruptionFilterChanged() throws Exception {
        toggleNotificationPolicyAccess(mContext.getPackageName(), mInstrumentation, true);
        try {
            verifyEventUnfreezesAndMeasuresTimeToFreeze(
                    EVENT_ON_INTERRUPTION_FILTER_CHANGED,
                    () ->
                            runAsSystemUi(
                                    () ->
                                            mNotificationManager.setInterruptionFilter(
                                                    NotificationManager
                                                            .INTERRUPTION_FILTER_PRIORITY)));
        } finally {
            runAsSystemUi(
                    () ->
                            mNotificationManager.setInterruptionFilter(
                                    NotificationManager.INTERRUPTION_FILTER_ALL));
            toggleNotificationPolicyAccess(mContext.getPackageName(), mInstrumentation, false);
        }
    }

    @Test
    public void onSilentStatusBarIconsVisibilityChanged() throws Exception {
        final String originalStatus =
                SystemUtil.runShellCommand("settings get secure notification_icons_status").trim();
        final String newStatus = "1".equals(originalStatus) ? "0" : "1";
        try {
            verifyEventUnfreezesAndMeasuresTimeToFreeze(
                    EVENT_ON_SILENT_STATUS_BAR_ICONS_VISIBILITY_CHANGED,
                    () ->
                            SystemUtil.runShellCommand(
                                    "settings put secure notification_icons_status " + newStatus));
        } finally {
            if ("null".equals(originalStatus) || originalStatus.isEmpty()) {
                SystemUtil.runShellCommand("settings delete secure notification_icons_status");
            } else {
                SystemUtil.runShellCommand(
                        "settings put secure notification_icons_status " + originalStatus);
            }
        }
    }

    @Test
    public void onListenerConnected() throws Exception {
        setupAndSettle(
                () -> toggleExternalListenerAccess(LISTENER_COMPONENT, false),
                EVENT_ON_LISTENER_DISCONNECTED);
        try {
            verifyEventUnfreezesAndMeasuresTimeToFreeze(
                    EVENT_ON_LISTENER_CONNECTED,
                    () -> {
                        try {
                            toggleExternalListenerAccess(LISTENER_COMPONENT, true);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    });
        } finally {
            toggleExternalListenerAccess(LISTENER_COMPONENT, true);
        }
    }

    @Test
    public void burstNotifications() throws Exception {
        final int burstCount = 5;
        for (int i = 0; i < burstCount; i++) {
            sendNotification(300 + i, R.drawable.black);
            if (i == 0) {
                waitForFrozenState(STATE_UNFROZEN, UNFREEZE_TIMEOUT_MS);
            }
            SystemClock.sleep(200);
            // Verify the remote stays unfrozen.
            assertWithMessage("Remote NLS become frozen in the middle of a notification burst")
                    .that(mCurrentFrozenState.get())
                    .isNotEqualTo(STATE_FROZEN);
        }

        // Verify that no unexpected STATE_FROZEN event arrived so far or is about to arrive anytime
        // soon.
        FreezeEvent fEvent;
        while ((fEvent = mFrozenStateQueue.poll(200, TimeUnit.MILLISECONDS)) != null) {
            if (fEvent.state == STATE_FROZEN) {
                assertWithMessage("Unexpected frozen event received in the mFrozenStateQueue")
                        .fail();
            }
        }

        // Collect and count all callback notifications matching EVENT_ON_NOTIFICATION_POSTED.
        CallbackEvent lastPostedEvent = null;
        int receivedEvents = 0;
        while (receivedEvents < burstCount) {
            final CallbackEvent ce =
                    mReceivedEvents.poll(CALLBACK_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            if (ce == null) {
                assertWithMessage(
                                "Timed out while waiting for "
                                        + burstCount
                                        + " events of type "
                                        + EVENT_ON_NOTIFICATION_POSTED
                                        + ". Received: "
                                        + receivedEvents)
                        .fail();
            }
            if (!EVENT_ON_NOTIFICATION_POSTED.equals(ce.eventType)) {
                Log.d(TAG, "Ignoring event " + ce + " received during notification burst");
                continue;
            }
            lastPostedEvent = ce;
            receivedEvents++;
        }
        assertThat(receivedEvents).isEqualTo(burstCount);
        long tLastCallback = lastPostedEvent.timestamp;
        assertThat(tLastCallback).isGreaterThan(0L);

        // Wait for the freeze event to occur.
        final FreezeEvent freezeEvent =
                waitForFrozenState(STATE_FROZEN, MAX_FREEZE_WAIT_TIMEOUT_MS);
        validateFreezeTime(lastPostedEvent.eventType, freezeEvent.timestamp - tLastCallback);
    }

    private boolean isAppFreezerEnabled() {
        String output = SystemUtil.runShellCommand("dumpsys activity");
        return output.contains("use_freezer=true");
    }
}
