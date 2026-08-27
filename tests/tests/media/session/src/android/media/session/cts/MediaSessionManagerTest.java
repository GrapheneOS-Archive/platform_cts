/*
 * Copyright (C) 2022 The Android Open Source Project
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
package android.media.session.cts;

import static com.android.bedstead.nene.TestApis.permissions;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertThrows;

import android.Manifest;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.media.AudioManager;
import android.media.MediaSession2;
import android.media.Session2CommandGroup;
import android.media.Session2Token;
import android.media.VolumeProvider;
import android.media.cts.ResourceReleaser;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.UserType;
import com.android.bedstead.harrier.annotations.UserTest;
import com.android.bedstead.permissions.PermissionContext;
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.compatibility.common.util.ApiLevelUtil;
import com.android.compatibility.common.util.FrameworkSpecificTest;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;
import com.android.media.mediasession.flags.Flags;

import com.google.common.util.concurrent.ListenableFuture;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

@AppModeFull(reason = "TODO: evaluate and port to instant")
@RunWith(BedsteadJUnit4.class)
public class MediaSessionManagerTest {
    private static final String TAG = "MediaSessionManagerTest";
    private static final int TIMEOUT_MS = 3000;
    private static final int WAIT_MS = 500;
    private static final String ENABLED_NOTIFICATION_LISTENERS = "enabled_notification_listeners";

    @Rule
    public final ResourceReleaser mResourceReleaser = new ResourceReleaser(/* useStack= */ true);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private AudioManager mAudioManager;
    private MediaSessionManager mSessionManager;

    private static boolean sIsAtLeastU = ApiLevelUtil.isAtLeast(
            Build.VERSION_CODES.UPSIDE_DOWN_CAKE);

    private Instrumentation getInstrumentation() {
        return InstrumentationRegistry.getInstrumentation();
    }

    private String getPackageName() {
        return getInstrumentation().getContext().getPackageName();
    }

    @Before
    public void setUp() {
        mContext = getInstrumentation().getContext();
        mAudioManager = (AudioManager) getInstrumentation().getTargetContext()
                .getSystemService(Context.AUDIO_SERVICE);
        mSessionManager = (MediaSessionManager) getInstrumentation().getTargetContext()
                .getSystemService(Context.MEDIA_SESSION_SERVICE);
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureDoesNotHavePermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testGetActiveSessions() throws Exception {
        assertThrows("Expected security exception for unauthorized call to getActiveSessions",
                SecurityException.class,
                () -> mSessionManager.getActiveSessions(null));
        // TODO enable a notification listener, test again, disable, test again
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureDoesNotHavePermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testGetMediaKeyEventSession_throwsSecurityException() {
        assertThrows("Expected security exception for call to getMediaKeyEventSession",
                SecurityException.class,
                () -> mSessionManager.getMediaKeyEventSession());
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureDoesNotHavePermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testGetMediaKeyEventSessionPackageName_throwsSecurityException() {
        assertThrows("Expected security exception for call to getMediaKeyEventSessionPackageName",
                SecurityException.class,
                () -> mSessionManager.getMediaKeyEventSessionPackageName());
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER}) // Requires a full user.
    @EnsureHasPermission({
        Manifest.permission.MEDIA_CONTENT_CONTROL,
        Manifest.permission.MANAGE_EXTERNAL_STORAGE
    })
    @RequiresFlagsEnabled(Flags.FLAG_PUSH_MEDIA_KEY_EVENT_SESSION_FROM_SERVICE_ON_ADD)
    public void testOnMediaKeyEventSessionChangedListener() throws Exception {
        testOnMediaKeyEventSessionChangedListener(/* enforceFirstEvent= */ true);
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER}) // Requires a full user.
    @EnsureHasPermission({
        Manifest.permission.MEDIA_CONTENT_CONTROL,
        Manifest.permission.MANAGE_EXTERNAL_STORAGE
    })
    // TODO(b/389531777): Remove this test when the flag is permanently enabled
    @RequiresFlagsDisabled(Flags.FLAG_PUSH_MEDIA_KEY_EVENT_SESSION_FROM_SERVICE_ON_ADD)
    public void testOnMediaKeyEventSessionChangedListener_flagDisabled() throws Exception {
        testOnMediaKeyEventSessionChangedListener(/* enforceFirstEvent= */ false);
    }

    private void testOnMediaKeyEventSessionChangedListener(boolean enforceFirstEvent)
            throws Exception {
        MediaKeyEventSessionListener keyEventSessionListener =
                new MediaKeyEventSessionListener(/* expectedCallCount= */ 2);
        mSessionManager.addOnMediaKeyEventSessionChangedListener(
                createExecutorWithScheduledShutdown(), keyEventSessionListener);
        mResourceReleaser.add(
                () ->
                        mSessionManager.removeOnMediaKeyEventSessionChangedListener(
                                keyEventSessionListener));

        MediaSession session = createMediaKeySession();
        mResourceReleaser.add(session::release);
        assertThat(keyEventSessionListener.mCountDownLatch
                .await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

        if (enforceFirstEvent) {
            assertThat(keyEventSessionListener.mEvents.get(0).mPackageName).isEmpty();
            assertThat(keyEventSessionListener.mEvents.get(0).mSessionToken).isNull();
        }

        assertThat(keyEventSessionListener.mEvents.get(1).mPackageName)
                .isEqualTo(getInstrumentation().getTargetContext().getPackageName());
        assertThat(keyEventSessionListener.mEvents.get(1).mSessionToken)
                .isEqualTo(session.getSessionToken());
        assertThat(mSessionManager.getMediaKeyEventSession()).isEqualTo(session.getSessionToken());
        assertThat(mSessionManager.getMediaKeyEventSessionPackageName())
                .isEqualTo(getInstrumentation().getTargetContext().getPackageName());

        mSessionManager.removeOnMediaKeyEventSessionChangedListener(keyEventSessionListener);
        keyEventSessionListener.reset(/* expectedCallCount= */ 1);

        // This shouldn't be called because the callback is removed
        assertThat(keyEventSessionListener.mCountDownLatch.await(WAIT_MS, TimeUnit.MILLISECONDS))
                .isFalse();
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER}) // Requires a full user.
    @EnsureHasPermission({
        Manifest.permission.MEDIA_CONTENT_CONTROL,
        Manifest.permission.MANAGE_EXTERNAL_STORAGE
    })
    @RequiresFlagsEnabled(Flags.FLAG_PUSH_MEDIA_KEY_EVENT_SESSION_FROM_SERVICE_ON_ADD)
    public void testOnMediaKeyEventSessionChangedListener_whenSessionIsReleased() throws Exception {
        testOnMediaKeyEventSessionChangedListener_whenSessionIsReleased(
                /* enforceFirstEvent= */ true);
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER}) // Requires a full user.
    @EnsureHasPermission({
        Manifest.permission.MEDIA_CONTENT_CONTROL,
        Manifest.permission.MANAGE_EXTERNAL_STORAGE
    })
    // TODO(b/389531777): Remove this test when the flag is permanently enabled
    @RequiresFlagsDisabled(Flags.FLAG_PUSH_MEDIA_KEY_EVENT_SESSION_FROM_SERVICE_ON_ADD)
    public void testOnMediaKeyEventSessionChangedListener_whenSessionIsReleased_flagDisabled()
            throws Exception {
        testOnMediaKeyEventSessionChangedListener_whenSessionIsReleased(
                /* enforceFirstEvent= */ false);
    }

    private void testOnMediaKeyEventSessionChangedListener_whenSessionIsReleased(
            boolean enforceFirstEvent) throws Exception {
        MediaKeyEventSessionListener keyEventSessionListener =
                new MediaKeyEventSessionListener(/* expectedCallCount= */ 2);
        mSessionManager.addOnMediaKeyEventSessionChangedListener(
                createExecutorWithScheduledShutdown(), keyEventSessionListener);
        mResourceReleaser.add(
                () ->
                        mSessionManager.removeOnMediaKeyEventSessionChangedListener(
                                keyEventSessionListener));

        MediaSession session = createMediaKeySession();
        assertThat(keyEventSessionListener.mCountDownLatch
                .await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

        if (enforceFirstEvent) {
            assertThat(keyEventSessionListener.mEvents.get(0).mPackageName).isEmpty();
            assertThat(keyEventSessionListener.mEvents.get(0).mSessionToken).isNull();
        }

        assertThat(keyEventSessionListener.mEvents.get(1).mPackageName)
                .isEqualTo(getInstrumentation().getTargetContext().getPackageName());
        assertThat(keyEventSessionListener.mEvents.get(1).mSessionToken)
                .isEqualTo(session.getSessionToken());

        // Check that this is called when the session is released.
        keyEventSessionListener.reset(/* expectedCallCount= */ 1);
        session.release();
        assertThat(keyEventSessionListener.mCountDownLatch
                .await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        assertThat(keyEventSessionListener.mEvents.get(0).mSessionToken).isNull();
        assertThat(keyEventSessionListener.mEvents.get(0).mPackageName).isEmpty();

        assertThat(mSessionManager.getMediaKeyEventSession()).isNull();
        assertThat(mSessionManager.getMediaKeyEventSessionPackageName()).isEqualTo("");
    }

    private MediaSession createMediaKeySession() {
        MediaSession session = new MediaSession(getInstrumentation().getTargetContext(), TAG);
        session.setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                        | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        PlaybackState state =
                new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1.0f).build();
        // Fake the media session service so this session can take the media key events.
        session.setPlaybackState(state);
        session.setActive(true);
        SessionUtils.startAudioTrack(mResourceReleaser::add);
        return session;
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER}) // Requires a full user.
    @EnsureDoesNotHavePermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    @EnsureHasPermission(Manifest.permission.MANAGE_EXTERNAL_STORAGE)
    public void testOnMediaKeyEventSessionChangedListener_securityExceptionAndRecovery()
            throws Exception {
        Executor executor = createExecutorWithScheduledShutdown();
        MediaKeyEventSessionListener unauthorizedListener =
                new MediaKeyEventSessionListener(/* expectedCallCount= */ 1);
        assertThrows(
                "Expected security exception for call to"
                        + " addOnMediaKeyEventSessionChangedListener",
                SecurityException.class,
                () ->
                        mSessionManager.addOnMediaKeyEventSessionChangedListener(
                                executor, unauthorizedListener));

        try (PermissionContext p =
                permissions().withPermission(Manifest.permission.MEDIA_CONTENT_CONTROL)) {
            MediaKeyEventSessionListener authorizedListener =
                    new MediaKeyEventSessionListener(/* expectedCallCount= */ 1);
            try {
                mSessionManager.addOnMediaKeyEventSessionChangedListener(
                        executor, authorizedListener);
                MediaSession session = createMediaKeySession();
                mResourceReleaser.add(session::release);

                boolean authorizedListenerCalled =
                        authorizedListener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS);
                boolean unauthorizedListenerCalled =
                        unauthorizedListener.mCountDownLatch.await(WAIT_MS, TimeUnit.MILLISECONDS);
                assertThat(authorizedListenerCalled).isTrue();
                assertThat(unauthorizedListenerCalled).isFalse();
            } finally {
                // We can't use ResourceReleaser for this clean-up because we need the temporary
                // permission from PermissionContext.
                mSessionManager.removeOnMediaKeyEventSessionChangedListener(authorizedListener);
            }
        }
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER}) // Requires a full user.
    @EnsureHasPermission({
        Manifest.permission.MEDIA_CONTENT_CONTROL,
        Manifest.permission.MANAGE_EXTERNAL_STORAGE
    })
    public void testOnMediaKeyEventDispatchedListener() throws Exception {
        MediaKeyEventDispatchedListener keyEventDispatchedListener =
                new MediaKeyEventDispatchedListener();
        mSessionManager.addOnMediaKeyEventDispatchedListener(
                createExecutorWithScheduledShutdown(), keyEventDispatchedListener);
        mResourceReleaser.add(
                () ->
                        mSessionManager.removeOnMediaKeyEventDispatchedListener(
                                keyEventDispatchedListener));

        MediaSession session = new MediaSession(getInstrumentation().getTargetContext(), TAG);
        mResourceReleaser.add(session::release);

        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        PlaybackState state = new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1.0f).build();
        // Fake the media session service so this session can take the media key events.
        session.setPlaybackState(state);
        session.setActive(true);
        ListenableFuture<Void> sessionDetected =
                SessionUtils.waitForMediaButtonSession(mSessionManager, session.getSessionToken());
        SessionUtils.startAudioTrack(mResourceReleaser::add);
        sessionDetected.get(TIMEOUT_MS, TimeUnit.MILLISECONDS);

        final int keyCode = KeyEvent.KEYCODE_MEDIA_PLAY;
        simulateMediaKeyInput(keyCode);
        assertThat(keyEventDispatchedListener.mCountDownLatch
                .await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

        assertThat(keyEventDispatchedListener.mKeyEvent.getKeyCode()).isEqualTo(keyCode);
        assertThat(keyEventDispatchedListener.mPackageName)
                .isEqualTo(getInstrumentation().getTargetContext().getPackageName());
        assertThat(keyEventDispatchedListener.mSessionToken).isEqualTo(session.getSessionToken());

        mSessionManager.removeOnMediaKeyEventDispatchedListener(keyEventDispatchedListener);
        keyEventDispatchedListener.resetCountDownLatch();

        simulateMediaKeyInput(keyCode);
        // This shouldn't be called because the callback is removed
        assertThat(keyEventDispatchedListener.mCountDownLatch
                .await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER}) // Requires a full user.
    @EnsureDoesNotHavePermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    @EnsureHasPermission(Manifest.permission.MANAGE_EXTERNAL_STORAGE)
    public void testOnMediaKeyEventDispatchedListener_securityExceptionAndRecovery()
            throws Exception {
        Executor executor = createExecutorWithScheduledShutdown();
        MediaKeyEventDispatchedListener unauthorizedListener =
                new MediaKeyEventDispatchedListener();

        assertThrows(
                "Expected SecurityException for call to addOnMediaKeyEventDispatchedListener",
                SecurityException.class,
                () ->
                        mSessionManager.addOnMediaKeyEventDispatchedListener(
                                executor, unauthorizedListener));

        try (PermissionContext p =
                permissions()
                        .withPermission(
                                Manifest.permission.MEDIA_CONTENT_CONTROL,
                                Manifest.permission.MANAGE_EXTERNAL_STORAGE)) {
            MediaKeyEventDispatchedListener authorizedListener =
                    new MediaKeyEventDispatchedListener();
            try {
                mSessionManager.addOnMediaKeyEventDispatchedListener(executor, authorizedListener);
                MediaSession session = createMediaKeySession();
                mResourceReleaser.add(session::release);
                // TODO(b/553374362): Use SessionUtils.waitForMediaButtonSession when it doesn't
                //  deadlock.
                PollingCheck.waitFor(
                        () ->
                                session.getSessionToken()
                                        .equals(mSessionManager.getMediaKeyEventSession()));

                simulateMediaKeyInput(KeyEvent.KEYCODE_MEDIA_PLAY);

                boolean authorizedListenerCalled =
                        authorizedListener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS);
                boolean unauthorizedListenerCalled =
                        unauthorizedListener.mCountDownLatch.await(WAIT_MS, TimeUnit.MILLISECONDS);
                assertThat(authorizedListenerCalled).isTrue();
                assertThat(unauthorizedListenerCalled).isFalse();
            } finally {
                // We can't use ResourceReleaser for this clean-up because we need the temporary
                // permission from PermissionContext.
                mSessionManager.removeOnMediaKeyEventDispatchedListener(authorizedListener);
            }
        }
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER})
    @EnsureHasPermission({
        Manifest.permission.STATUS_BAR_SERVICE,
        Manifest.permission.MEDIA_CONTENT_CONTROL
    })
    public void testRegisterAndUnregisterRemoteSessionCallback() throws Exception {
        TestRemoteSessionCallback callback = new TestRemoteSessionCallback();
        mSessionManager.registerRemoteSessionCallback(
                createExecutorWithScheduledShutdown(), callback);
        mResourceReleaser.add(() -> mSessionManager.unregisterRemoteSessionCallback(callback));
        MediaSession session = createRemoteSession();

        // Verify callback receives event while registered
        session.getController().setVolumeTo(60, /* flags= */ 0);
        MediaSession.Token receivedToken =
                callback.volumeChangedEvents.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        assertThat(receivedToken).isEqualTo(session.getSessionToken());

        // Unregister callback
        mSessionManager.unregisterRemoteSessionCallback(callback);

        // Verify no further events arrive after unregistering
        session.getController().setVolumeTo(70, /* flags= */ 0);
        assertThat(callback.volumeChangedEvents.poll(WAIT_MS, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER})
    public void testRegisterRemoteSessionCallback_nullArguments_throwsNpe() {
        MediaSessionManager.RemoteSessionCallback callback =
                new MediaSessionManager.RemoteSessionCallback() {
                    @Override
                    public void onVolumeChanged(@NonNull MediaSession.Token token, int flags) {}

                    @Override
                    public void onDefaultRemoteSessionChanged(@Nullable MediaSession.Token token) {}
                };
        assertThrows(
                "Expected NullPointerException for null executor",
                NullPointerException.class,
                () -> mSessionManager.registerRemoteSessionCallback(null, callback));
        assertThrows(
                "Expected NullPointerException for null callback",
                NullPointerException.class,
                () ->
                        mSessionManager.registerRemoteSessionCallback(
                                createExecutorWithScheduledShutdown(), null));
        assertThrows(
                "Expected NullPointerException for null callback on unregister",
                NullPointerException.class,
                () -> mSessionManager.unregisterRemoteSessionCallback(null));
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureDoesNotHavePermission(Manifest.permission.STATUS_BAR_SERVICE)
    @EnsureHasPermission(Manifest.permission.MANAGE_EXTERNAL_STORAGE)
    public void testRegisterRemoteSessionCallback_securityExceptionAndRecovery() throws Exception {
        Executor executor = createExecutorWithScheduledShutdown();
        TestRemoteSessionCallback unauthorizedCallback = new TestRemoteSessionCallback();
        assertThrows(
                "Expected security exception for call to registerRemoteSessionCallback",
                SecurityException.class,
                () ->
                        mSessionManager.registerRemoteSessionCallback(
                                executor, unauthorizedCallback));

        try (PermissionContext p =
                permissions().withPermission(Manifest.permission.STATUS_BAR_SERVICE)) {
            TestRemoteSessionCallback authorizedCallback = new TestRemoteSessionCallback();
            try {
                mSessionManager.registerRemoteSessionCallback(executor, authorizedCallback);
                MediaSession session = createRemoteSession();
                session.getController().setVolumeTo(60, /* flags= */ 0);
                MediaSession.Token receivedToken =
                        authorizedCallback.volumeChangedEvents.poll(
                                TIMEOUT_MS, TimeUnit.MILLISECONDS);
                assertThat(receivedToken).isEqualTo(session.getSessionToken());
                MediaSession.Token tokenFromUnauthorizedCallback =
                        unauthorizedCallback.volumeChangedEvents.poll(
                                WAIT_MS, TimeUnit.MILLISECONDS);
                assertThat(tokenFromUnauthorizedCallback).isNull();
            } finally {
                // We can't use ResourceReleaser for this clean-up because we need the temporary
                // permission from PermissionContext.
                mSessionManager.unregisterRemoteSessionCallback(authorizedCallback);
            }
        }
    }

    private MediaSession createRemoteSession() {
        MediaSession session = new MediaSession(getInstrumentation().getTargetContext(), TAG);
        mResourceReleaser.add(session::release);
        session.setPlaybackToRemote(
                new VolumeProvider(VolumeProvider.VOLUME_CONTROL_ABSOLUTE, 100, 50) {
                    @Override
                    public void onSetVolumeTo(int volume) {
                        setCurrentVolume(volume);
                    }

                    @Override
                    public void onAdjustVolume(int direction) {
                        setCurrentVolume(getCurrentVolume() + direction);
                    }
                });
        PlaybackState state =
                new PlaybackState.Builder()
                        .setState(
                                PlaybackState.STATE_PLAYING,
                                /* position= */ 0,
                                /* playbackSpeed= */ 1.0f)
                        .build();
        session.setPlaybackState(state);
        session.setCallback(new MediaSession.Callback() {}, new Handler(Looper.getMainLooper()));
        session.setActive(true);
        return session;
    }

    private void assertKeyEventEquals(KeyEvent lhs, int keyCode, int action, int repeatCount) {
        assertThat(lhs.getKeyCode() == keyCode
                && lhs.getAction() == action
                && lhs.getRepeatCount() == repeatCount).isTrue();
    }

    /**
     * Injects a long-press key event via shell command. Prefer {@link #simulateMediaKeyInput(int)}
     * unless long-press testing is explicitly required.
     */
    private void injectLongPressKey(int keyCode) throws IOException {
        // Injecting key with instrumentation requires a window/view, but we don't have it.
        // Inject key event through the adb command to workaround.
        final String command = "input keyevent --longpress " + keyCode;
        SystemUtil.runShellCommand(getInstrumentation(), command);
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER}) // Requires a full user.
    @EnsureHasPermission(Manifest.permission.SET_VOLUME_KEY_LONG_PRESS_LISTENER)
    public void testSetOnVolumeKeyLongPressListener() throws Exception {
        Context context = getInstrumentation().getTargetContext();
        if (context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH)
                || context.getResources()
                        .getBoolean(
                                Resources.getSystem()
                                        .getIdentifier(
                                                "config_handleVolumeKeysInWindowManager",
                                                "bool",
                                                "android"))) {
            // Skip this test, because the PhoneWindowManager dispatches volume key
            // events directly to the audio service to change the system volume.
            return;
        }
        Handler handler = createHandlerWithScheduledLooperQuit();

        // Ensure that the listener is called for long-press.
        VolumeKeyLongPressListener listener = new VolumeKeyLongPressListener(3, handler);
        mSessionManager.setOnVolumeKeyLongPressListener(listener, handler);
        mResourceReleaser.add(() -> mSessionManager.setOnVolumeKeyLongPressListener(null, handler));
        injectLongPressKey(KeyEvent.KEYCODE_VOLUME_DOWN);
        assertThat(listener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        assertThat(listener.mKeyEvents).hasSize(3);
        assertKeyEventEquals(listener.mKeyEvents.get(0),
                KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, 0);
        assertKeyEventEquals(listener.mKeyEvents.get(1),
                KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, 1);
        assertKeyEventEquals(listener.mKeyEvents.get(2),
                KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_UP, 0);

        // Ensure the the listener isn't called for short-press.
        listener = new VolumeKeyLongPressListener(1, handler);
        mSessionManager.setOnVolumeKeyLongPressListener(listener, handler);
        simulateMediaKeyInput(KeyEvent.KEYCODE_VOLUME_DOWN);
        assertThat(listener.mCountDownLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
        assertThat(listener.mKeyEvents).isEmpty();

        // Ensure that the listener isn't called anymore.
        mSessionManager.setOnVolumeKeyLongPressListener(null, handler);
        injectLongPressKey(KeyEvent.KEYCODE_VOLUME_DOWN);
        assertThat(listener.mCountDownLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
        assertThat(listener.mKeyEvents).isEmpty();
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER}) // Requires a full user.
    @EnsureHasPermission(Manifest.permission.SET_MEDIA_KEY_LISTENER)
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MEDIA_KEY_LISTENER_FIFO_QUEUE)
    public void testSetOnMediaKeyListener() throws Exception {
        testSetOnMediaKeyListener(/* delayBetweenKeyDownUpMs= */ 0);
    }

    // TODO(b/535927965): Remove testSetOnMediaKeyListener_flagDisabled when
    // com.android.media.mediasession.flags.enable_media_key_listener_fifo_queue flag is cleaned up.
    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.SECONDARY_USER}) // Requires a full user.
    @EnsureHasPermission(Manifest.permission.SET_MEDIA_KEY_LISTENER)
    @RequiresFlagsDisabled(Flags.FLAG_ENABLE_MEDIA_KEY_LISTENER_FIFO_QUEUE)
    public void testSetOnMediaKeyListener_flagDisabled() throws Exception {
        testSetOnMediaKeyListener(/* delayBetweenKeyDownUpMs= */ 100);
    }

    private void testSetOnMediaKeyListener(long delayBetweenKeyDownUpMs) throws Exception {
        Handler handler = createHandlerWithScheduledLooperQuit();
        MediaSession session = new MediaSession(getInstrumentation().getTargetContext(), TAG);
        mResourceReleaser.add(session::release);

        MediaSessionCallback callback = new MediaSessionCallback(2, session);
        session.setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                        | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(callback, handler);
        PlaybackState state =
                new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1.0f).build();
        // Fake the media session service so this session can take the media key events.
        session.setPlaybackState(state);
        session.setActive(true);

        // A media playback is also needed to receive media key events.
        ListenableFuture<Void> isMediaButtonSession =
                SessionUtils.waitForMediaButtonSession(mSessionManager, session.getSessionToken());
        SessionUtils.startAudioTrack(mResourceReleaser::add);
        isMediaButtonSession.get(TIMEOUT_MS, TimeUnit.MILLISECONDS);

        // Ensure that the listener is called for media key event,
        // and any other media sessions don't get the key.
        MediaKeyListener listener = new MediaKeyListener(2, true, handler);
        mSessionManager.setOnMediaKeyListener(listener, handler);
        mResourceReleaser.add(() -> mSessionManager.setOnMediaKeyListener(null, handler));
        simulateMediaKeyInput(KeyEvent.KEYCODE_HEADSETHOOK, delayBetweenKeyDownUpMs);
        assertThat(listener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        assertThat(listener.mKeyEvents).hasSize(2);
        assertKeyEventEquals(
                listener.mKeyEvents.get(0), KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, 0);
        assertKeyEventEquals(
                listener.mKeyEvents.get(1), KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP, 0);
        assertThat(callback.mCountDownLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
        assertThat(callback.mKeyEvents).isEmpty();

        // Ensure that the listener is called for media key event,
        // and another media session gets the key.
        listener = new MediaKeyListener(2, false, handler);
        mSessionManager.setOnMediaKeyListener(listener, handler);
        simulateMediaKeyInput(KeyEvent.KEYCODE_HEADSETHOOK, delayBetweenKeyDownUpMs);
        assertThat(listener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        assertThat(listener.mKeyEvents).hasSize(2);
        assertKeyEventEquals(
                listener.mKeyEvents.get(0), KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, 0);
        assertKeyEventEquals(
                listener.mKeyEvents.get(1), KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP, 0);
        assertThat(callback.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        assertThat(callback.mKeyEvents).hasSize(2);
        assertKeyEventEquals(
                callback.mKeyEvents.get(0), KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, 0);
        assertKeyEventEquals(
                callback.mKeyEvents.get(1), KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP, 0);

        // Ensure that the listener isn't called anymore.
        listener = new MediaKeyListener(1, true, handler);
        mSessionManager.setOnMediaKeyListener(listener, handler);
        mSessionManager.setOnMediaKeyListener(null, handler);
        simulateMediaKeyInput(KeyEvent.KEYCODE_HEADSETHOOK, delayBetweenKeyDownUpMs);
        assertThat(listener.mCountDownLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
        assertThat(listener.mKeyEvents).isEmpty();
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureHasPermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testRemoteUserInfo() throws Exception {
        final Context context = getInstrumentation().getTargetContext();
        Handler handler = createHandlerWithScheduledLooperQuit();

        MediaSession session = new MediaSession(context, TAG);
        mResourceReleaser.add(session::release);
        MediaSessionCallback callback = new MediaSessionCallback(5, session);
        session.setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                        | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(callback, handler);
        PlaybackState state =
                new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1.0f).build();
        // Fake the media session service so this session can take the media key events.
        session.setPlaybackState(state);
        session.setActive(true);

        // A media playback is also needed to receive media key events.
        ListenableFuture<Void> isMediaButtonSession =
                SessionUtils.waitForMediaButtonSession(mSessionManager, session.getSessionToken());
        SessionUtils.startAudioTrack(mResourceReleaser::add);
        isMediaButtonSession.get(TIMEOUT_MS, TimeUnit.MILLISECONDS);

        // Dispatch key events 5 times.
        KeyEvent event = new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY);
        // (1), (2): dispatch through key -- this will trigger event twice for up & down.
        simulateMediaKeyInput(KeyEvent.KEYCODE_HEADSETHOOK);
        // (3): dispatch through controller
        session.getController().dispatchMediaButtonEvent(event);

        // Creating another controller.
        MediaController controller = new MediaController(context, session.getSessionToken());
        // (4): dispatch through different controller.
        controller.dispatchMediaButtonEvent(event);
        // (5): dispatch through the same controller
        controller.dispatchMediaButtonEvent(event);

        // Wait.
        assertThat(callback.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

        // Caller of (1) ~ (4) shouldn't be the same as any others.
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < i; j++) {
                assertThat(callback.mCallers.get(i)).isNotSameInstanceAs(callback.mCallers.get(j));
            }
        }
        // Caller of (5) should be the same as (4), since they're called from the same
        assertThat(callback.mCallers.get(4)).isEqualTo(callback.mCallers.get(3));
    }

    @Test
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureHasPermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testGetSession2Tokens() throws Exception {
        final Context context = getInstrumentation().getTargetContext();
        Handler handler = createHandlerWithScheduledLooperQuit();
        Executor handlerExecutor = new HandlerExecutor(handler);

        Session2TokenListener listener = new Session2TokenListener();
        mSessionManager.addOnSession2TokensChangedListener(listener, handler);
        mResourceReleaser.add(
                () -> mSessionManager.removeOnSession2TokensChangedListener(listener));

        Session2Callback sessionCallback = new Session2Callback();
        try (MediaSession2 session = new MediaSession2.Builder(context)
                .setSessionCallback(handlerExecutor, sessionCallback)
                .build()) {
            assertThat(sessionCallback.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                    .isTrue();
            assertThat(listener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            Session2Token currentToken = session.getToken();
            assertThat(listContainsToken(listener.mTokens, currentToken)).isTrue();
            assertThat(listContainsToken(mSessionManager.getSession2Tokens(), currentToken))
                    .isTrue();
        }
    }

    @Ignore // TODO(b/291800179): Diagnose flakiness and re-enable.
    @Test
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureHasPermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testGetSession2TokensWithTwoSessions() throws Exception {
        final Context context = getInstrumentation().getTargetContext();
        Handler handler = createHandlerWithScheduledLooperQuit();
        Executor handlerExecutor = new HandlerExecutor(handler);

        Session2TokenListener listener = new Session2TokenListener();
        mSessionManager.addOnSession2TokensChangedListener(listener, handler);
        mResourceReleaser.add(
                () -> mSessionManager.removeOnSession2TokensChangedListener(listener));

        try (MediaSession2 session1 = new MediaSession2.Builder(context)
                .setSessionCallback(handlerExecutor, new Session2Callback())
                .setId("testGetSession2TokensWithTwoSessions_session1")
                .build()) {

            assertThat(listener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
            Session2Token session1Token = session1.getToken();
            assertThat(listContainsToken(mSessionManager.getSession2Tokens(), session1Token))
                    .isTrue();

            // Create another session and check the result of getSession2Token().
            listener.resetCountDownLatch();
            Session2Token session2Token = null;
            try (MediaSession2 session2 = new MediaSession2.Builder(context)
                    .setSessionCallback(handlerExecutor, new Session2Callback())
                    .setId("testGetSession2TokensWithTwoSessions_session2")
                    .build()) {

                assertThat(listener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                        .isTrue();
                session2Token = session2.getToken();
                assertThat(session2Token).isNotNull();
                assertThat(listContainsToken(mSessionManager.getSession2Tokens(), session1Token))
                        .isTrue();
                assertThat(listContainsToken(mSessionManager.getSession2Tokens(), session2Token))
                        .isTrue();

                listener.resetCountDownLatch();
            }

            // Since the session2 is closed, getSession2Tokens() shouldn't include session2's token.
            assertThat(listener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                    .isTrue();
            assertThat(listContainsToken(mSessionManager.getSession2Tokens(), session1Token))
                    .isTrue();
            assertThat(listContainsToken(mSessionManager.getSession2Tokens(), session2Token))
                    .isFalse();
        }
    }

    @Ignore("Flaky: b/457584699")
    @Test
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureHasPermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testAddAndRemoveSession2TokensListener() throws Exception {
        final Context context = getInstrumentation().getTargetContext();
        Handler handler = createHandlerWithScheduledLooperQuit();
        Executor handlerExecutor = new HandlerExecutor(handler);

        Session2TokenListener listener1 = new Session2TokenListener();
        mSessionManager.addOnSession2TokensChangedListener(listener1, handler);
        mResourceReleaser.add(
                () -> mSessionManager.removeOnSession2TokensChangedListener(listener1));

        Session2Callback sessionCallback = new Session2Callback();
        try (MediaSession2 session = new MediaSession2.Builder(context)
                .setSessionCallback(handlerExecutor, sessionCallback)
                .build()) {
            assertThat(listener1.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
            Session2Token currentToken = session.getToken();
            assertThat(listContainsToken(listener1.mTokens, currentToken)).isTrue();

            // Test removing listener
            listener1.resetCountDownLatch();
            Session2TokenListener listener2 = new Session2TokenListener();
            mSessionManager.addOnSession2TokensChangedListener(listener2, handler);
            mResourceReleaser.add(
                    () -> mSessionManager.removeOnSession2TokensChangedListener(listener2));
            mSessionManager.removeOnSession2TokensChangedListener(listener1);

            session.close();
            assertThat(listener1.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                    .isFalse();
            assertThat(listener2.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        }
    }

    @Test
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureHasPermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testSession2TokensNotChangedBySession1() throws Exception {
        final Context context = getInstrumentation().getTargetContext();
        Handler handler = createHandlerWithScheduledLooperQuit();

        Session2TokenListener listener = new Session2TokenListener();
        List<Session2Token> initialSession2Tokens = mSessionManager.getSession2Tokens();
        mSessionManager.addOnSession2TokensChangedListener(listener, handler);
        mResourceReleaser.add(
                () -> mSessionManager.removeOnSession2TokensChangedListener(listener));
        MediaSession session = new MediaSession(context, TAG);
        mResourceReleaser.add(session::release);
        session.setActive(true);
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        assertThat(listener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isFalse();
        List<Session2Token> laterSession2Tokens = mSessionManager.getSession2Tokens();

        assertThat(laterSession2Tokens).hasSize(initialSession2Tokens.size());
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureHasPermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testCustomClassConfigValuesAreValid() throws Exception {
        Context context = getInstrumentation().getTargetContext();
        String customMediaKeyDispatcher = context.getString(
                android.R.string.config_customMediaKeyDispatcher);
        String customMediaSessionPolicyProvider = context.getString(
                android.R.string.config_customMediaSessionPolicyProvider);
        // MediaSessionService will call Class.forName(String) with the existing config value.
        // If the config value is not valid (i.e. given class doesn't exist), the following
        // methods will return false.
        if (!customMediaKeyDispatcher.isEmpty()) {
            assertThat(mSessionManager.hasCustomMediaKeyDispatcher(customMediaKeyDispatcher))
                    .isTrue();
        }
        if (!customMediaSessionPolicyProvider.isEmpty()) {
            assertThat(mSessionManager.hasCustomMediaSessionPolicyProvider(
                    customMediaSessionPolicyProvider)).isTrue();
        }
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureDoesNotHavePermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testIsTrustedForMediaControl_noPermissionWithEnabledNotificationListener_isTrusted()
            throws Exception {
        List<String> packageNames = getEnabledNotificationListenerPackages();
        for (String packageName : packageNames) {
            int packageUid =
                    mContext.getPackageManager().getPackageUid(packageName, /* flags= */ 0);
            MediaSessionManager.RemoteUserInfo info =
                    new MediaSessionManager.RemoteUserInfo(packageName, /* pid= */ 0, packageUid);
            assertThat(mSessionManager.isTrustedForMediaControl(info)).isTrue();
        }
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureHasPermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void
            testIsTrustedForMediaControl_withPermissionNoEnabledNotificationListener_isTrusted() {
        List<String> packageNames = getEnabledNotificationListenerPackages();
        for (String packageName : packageNames) {
            // When using Process.myUid() the package name and the uid does not match to an enabled
            // notification listener. The controller is trusted because it holds the
            // MEDIA_CONTENT_CONTROL permission instead.
            MediaSessionManager.RemoteUserInfo info =
                    new MediaSessionManager.RemoteUserInfo(
                            packageName, /* pid= */ 0, Process.myUid());
            assertThat(mSessionManager.isTrustedForMediaControl(info)).isTrue();
        }
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @EnsureDoesNotHavePermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void
            testIsTrustedForMediaControl_noPermissionNoEnabledNotificationListener_notTrusted() {
        List<String> packageNames = getEnabledNotificationListenerPackages();
        for (String packageName : packageNames) {
            // When using Process.myUid() the package name and the uid does not match to an enabled
            // notification listener.
            MediaSessionManager.RemoteUserInfo info =
                    new MediaSessionManager.RemoteUserInfo(
                            packageName, /* pid= */ 0, Process.myUid());
            assertThat(mSessionManager.isTrustedForMediaControl(info)).isFalse();
        }
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @RequiresFlagsEnabled(Flags.FLAG_FETCH_MEDIA_CONTROLLERS_FOR_APP)
    @EnsureDoesNotHavePermission(Manifest.permission.MEDIA_CONTENT_CONTROL)
    public void testGetActiveControllersForPackage_withoutPermission_throwsSecurityException() {
        assertThrows(
                "Expected security exception for unauthorized call to"
                        + " getActiveControllersForPackage",
                SecurityException.class,
                () -> mSessionManager.getActiveSessionsForPackage("com.different.package"));
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @RequiresFlagsEnabled(Flags.FLAG_FETCH_MEDIA_CONTROLLERS_FOR_APP)
    public void testGetActiveControllersForPackage_returnsAllExistingControllers() {
        createSessions(5);

        List<MediaSession.Token> controllers =
                mSessionManager.getActiveSessionsForPackage(getPackageName());

        assertThat(controllers.size()).isEqualTo(5);
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @RequiresFlagsEnabled(Flags.FLAG_FETCH_MEDIA_CONTROLLERS_FOR_APP)
    public void testAddOnActiveSessionChangedForPackageListener_updatesChangesInSession()
            throws Exception {
        List<MediaSession> sessions = createSessions(2);
        List<MediaSession.Token> controllers =
                mSessionManager.getActiveSessionsForPackage(getPackageName());
        assertThat(controllers.size()).isEqualTo(sessions.size());

        SessionChangeListener listener =
                new SessionChangeListener(
                        /* count= */ 1, /* expectedControllerCountFromListener= */ 1);
        mSessionManager.addOnActiveSessionsForPackageChangedListener(
                getPackageName(), createExecutorWithScheduledShutdown(), listener);
        mResourceReleaser.add(
                () -> mSessionManager.removeOnActiveSessionsForPackageChangedListener(listener));

        // Set the first session as non-active
        sessions.get(0).setActive(false);

        assertThat(listener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        assertThat(listener.mMediaControllers).hasSize(1);
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @RequiresFlagsEnabled(Flags.FLAG_FETCH_MEDIA_CONTROLLERS_FOR_APP)
    public void testRemoveOnActiveSessionsChangedForPackageListener_doNotUpdateChangesInSession()
            throws Exception {
        List<MediaSession> sessions = createSessions(2);
        List<MediaSession.Token> controllers =
                mSessionManager.getActiveSessionsForPackage(getPackageName());
        assertThat(controllers.size()).isEqualTo(2);

        SessionChangeListener listener =
                new SessionChangeListener(
                        /* count= */ 1, /* expectedControllerCountFromListener= */ -1);
        mSessionManager.addOnActiveSessionsForPackageChangedListener(
                getPackageName(), createExecutorWithScheduledShutdown(), listener);
        mResourceReleaser.add(
                () -> mSessionManager.removeOnActiveSessionsForPackageChangedListener(listener));

        // Remove the listener
        mSessionManager.removeOnActiveSessionsForPackageChangedListener(listener);

        // Set the first session as non-active
        sessions.get(0).setActive(false);

        // Assert that there was no update to the listener.
        assertThat(listener.mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isFalse();
    }

    @Test
    @FrameworkSpecificTest
    @UserTest({UserType.INITIAL_USER, UserType.WORK_PROFILE, UserType.SECONDARY_USER})
    @RequiresFlagsEnabled({
        Flags.FLAG_FETCH_MEDIA_CONTROLLERS_FOR_APP,
        Flags.FLAG_OVERRIDE_MEDIA_SESSION_OWNER
    })
    @EnsureHasPermission({
        Manifest.permission.MEDIA_CONTENT_CONTROL,
        Manifest.permission.OVERRIDE_MEDIA_SESSION_OWNER
    })
    public void testRegisterSessionWithPackageNameOverride_returnsSessionForPackage()
            throws Exception {
        createSessionWithOverride(3, "com.different.package");

        List<MediaSession.Token> controllers =
                mSessionManager.getActiveSessionsForPackage("com.different.package");

        assertThat(controllers).hasSize(3);
    }

    private boolean listContainsToken(List<Session2Token> tokens, Session2Token token) {
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).equals(token)) {
                return true;
            }
        }
        return false;
    }

    private void createSessionWithOverride(int count, String packageName) {
        for (int i = 0; i < count; i++) {
            MediaSession session =
                    new MediaSession(mContext, TAG + i, /* sessionInfo= */ null, packageName);
            session.setActive(true);
            mResourceReleaser.add(session::release);
        }
    }

    private List<MediaSession> createSessions(int count) {
        List<MediaSession> mediaSessions = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            MediaSession session = new MediaSession(mContext, TAG + i);
            mediaSessions.add(session);
            session.setActive(true);
            mResourceReleaser.add(session::release);
        }
        return mediaSessions;
    }

    private Executor createExecutorWithScheduledShutdown() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        mResourceReleaser.add(executor::shutdown);
        return executor;
    }

    private Handler createHandlerWithScheduledLooperQuit() {
        HandlerThread handlerThread = new HandlerThread("MediaSessionManagerTest");
        handlerThread.start();
        Looper looper = handlerThread.getLooper();
        mResourceReleaser.add(looper::quitSafely);
        return new Handler(looper);
    }

    private void simulateMediaKeyInput(int keyCode) {
        simulateMediaKeyInput(keyCode, /* delayBetweenKeyDownUpMs= */ 0);
    }

    // TODO(b/535927965): Remove delayBetweenKeyDownUpMs parameter when
    // com.android.media.mediasession.flags.enable_media_key_listener_fifo_queue flag is cleaned up.
    private void simulateMediaKeyInput(int keyCode, long delayBetweenKeyDownUpMs) {
        long downTime = SystemClock.uptimeMillis();
        mAudioManager.dispatchMediaKeyEvent(
                new KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, keyCode, /* repeat= */ 0));
        if (delayBetweenKeyDownUpMs > 0) {
            SystemClock.sleep(delayBetweenKeyDownUpMs);
        }
        mAudioManager.dispatchMediaKeyEvent(
                new KeyEvent(
                        downTime,
                        SystemClock.uptimeMillis(),
                        KeyEvent.ACTION_UP,
                        keyCode,
                        /* repeat= */ 0));
    }

    private List<String> getEnabledNotificationListenerPackages() {
        List<String> listeners = new ArrayList<>();
        String enabledNotificationListeners =
                Settings.Secure.getString(
                        mContext.getContentResolver(),
                        ENABLED_NOTIFICATION_LISTENERS);
        if (!TextUtils.isEmpty(enabledNotificationListeners)) {
            String[] components = enabledNotificationListeners.split(":");
            for (String componentString : components) {
                ComponentName component = ComponentName.unflattenFromString(componentString);
                if (component != null) {
                    listeners.add(component.getPackageName());
                }
            }
        }
        return listeners;
    }

    private static class SessionChangeListener
            implements MediaSessionManager.OnActiveSessionsChangedListener {
        private List<MediaController> mMediaControllers = null;
        private final CountDownLatch mCountDownLatch;
        // Set to -1 if this is not required from the listener.
        private final int mExpectedControllerCountFromListener;

        SessionChangeListener(int count, int expectedControllerCountFromListener) {
            mCountDownLatch = new CountDownLatch(count);
            mExpectedControllerCountFromListener = expectedControllerCountFromListener;
        }

        @Override
        public void onActiveSessionsChanged(@Nullable List<MediaController> controllers) {
            mMediaControllers = controllers;
            // Wait for the controller count to reach expected value.
            if (mExpectedControllerCountFromListener == -1 || hasExpectedLength()) {
                mCountDownLatch.countDown();
            }
        }

        private boolean hasExpectedLength() {
            return mMediaControllers != null
                    && mMediaControllers.size() == mExpectedControllerCountFromListener;
        }
    }

    private class VolumeKeyLongPressListener
            implements MediaSessionManager.OnVolumeKeyLongPressListener {
        private final List<KeyEvent> mKeyEvents = new ArrayList<>();
        private final CountDownLatch mCountDownLatch;
        private final Handler mHandler;

        VolumeKeyLongPressListener(int count, Handler handler) {
            mCountDownLatch = new CountDownLatch(count);
            mHandler = handler;
        }

        @Override
        public void onVolumeKeyLongPress(KeyEvent event) {
            mKeyEvents.add(event);
            // Ensure the listener is called on the thread.
            assertThat(mHandler.getLooper()).isEqualTo(Looper.myLooper());
            mCountDownLatch.countDown();
        }
    }

    private class MediaKeyListener implements MediaSessionManager.OnMediaKeyListener {
        private final CountDownLatch mCountDownLatch;
        private final boolean mConsume;
        private final Handler mHandler;
        private final List<KeyEvent> mKeyEvents = new ArrayList<>();

        MediaKeyListener(int count, boolean consume, Handler handler) {
            mCountDownLatch = new CountDownLatch(count);
            mConsume = consume;
            mHandler = handler;
        }

        @Override
        public boolean onMediaKey(KeyEvent event) {
            mKeyEvents.add(event);
            // Ensure the listener is called on the thread.
            assertThat(mHandler.getLooper()).isEqualTo(Looper.myLooper());
            mCountDownLatch.countDown();
            return mConsume;
        }
    }

    private class MediaSessionCallback extends MediaSession.Callback {
        private final CountDownLatch mCountDownLatch;
        private final MediaSession mSession;
        private final List<KeyEvent> mKeyEvents = new ArrayList<>();
        private final List<MediaSessionManager.RemoteUserInfo> mCallers = new ArrayList<>();

        private MediaSessionCallback(int count, MediaSession session) {
            mCountDownLatch = new CountDownLatch(count);
            mSession = session;
        }

        public boolean onMediaButtonEvent(Intent mediaButtonIntent) {
            KeyEvent event = (KeyEvent) mediaButtonIntent.getParcelableExtra(
                    Intent.EXTRA_KEY_EVENT);
            assertThat(event).isNotNull();
            mKeyEvents.add(event);
            mCallers.add(mSession.getCurrentControllerInfo());
            mCountDownLatch.countDown();
            return true;
        }
    }

    private class Session2Callback extends MediaSession2.SessionCallback {
        private CountDownLatch mCountDownLatch;

        private Session2Callback() {
            mCountDownLatch = new CountDownLatch(1);
        }

        @Override
        public Session2CommandGroup onConnect(MediaSession2 session,
                MediaSession2.ControllerInfo controller) {
            if (controller.getUid() == Process.SYSTEM_UID) {
                // System server will try to connect here for monitor session.
                mCountDownLatch.countDown();
            }
            return new Session2CommandGroup.Builder().build();
        }
    }

    private class Session2TokenListener implements
            MediaSessionManager.OnSession2TokensChangedListener {
        private CountDownLatch mCountDownLatch;
        private List<Session2Token> mTokens;

        private Session2TokenListener() {
            mCountDownLatch = new CountDownLatch(1);
        }

        @Override
        public void onSession2TokensChanged(List<Session2Token> tokens) {
            mTokens = tokens;
            mCountDownLatch.countDown();
        }

        public void resetCountDownLatch() {
            mCountDownLatch = new CountDownLatch(1);
        }
    }

    private static class MediaKeyEventSessionEvent {
        final String mPackageName;
        final MediaSession.Token mSessionToken;

        MediaKeyEventSessionEvent(String packageName, MediaSession.Token sessionToken) {
            mPackageName = packageName;
            mSessionToken = sessionToken;
        }
    }

    private class MediaKeyEventSessionListener
            implements MediaSessionManager.OnMediaKeyEventSessionChangedListener {
        final List<MediaKeyEventSessionEvent> mEvents =
                Collections.synchronizedList(new ArrayList<>());
        CountDownLatch mCountDownLatch;

        MediaKeyEventSessionListener(int expectedCallCount) {
            mCountDownLatch = new CountDownLatch(expectedCallCount);
        }

        void reset(int expectedCallCount) {
            mEvents.clear();
            mCountDownLatch = new CountDownLatch(expectedCallCount);
        }

        @Override
        public void onMediaKeyEventSessionChanged(
                String packageName, MediaSession.Token sessionToken) {
            if (sIsAtLeastU) {
                assertWithMessage("The package name cannot be null.")
                        .that(packageName)
                        .isNotNull();
            }
            mEvents.add(new MediaKeyEventSessionEvent(packageName, sessionToken));
            mCountDownLatch.countDown();
        }
    }

    private class MediaKeyEventDispatchedListener
            implements MediaSessionManager.OnMediaKeyEventDispatchedListener {
        CountDownLatch mCountDownLatch;
        KeyEvent mKeyEvent;
        String mPackageName;
        MediaSession.Token mSessionToken;

        MediaKeyEventDispatchedListener() {
            resetCountDownLatch();
        }

        void resetCountDownLatch() {
            // Initial count reflects that we expect 2 events when we dispatch a key event. One for
            // key down and one for key up.
            mCountDownLatch = new CountDownLatch(2);
        }

        @Override
        public void onMediaKeyEventDispatched(KeyEvent event, String packageName,
                MediaSession.Token sessionToken) {
            mKeyEvent = event;
            mPackageName = packageName;
            mSessionToken = sessionToken;

            mCountDownLatch.countDown();
        }
    }

    private static final class TestRemoteSessionCallback
            implements MediaSessionManager.RemoteSessionCallback {

        private final LinkedBlockingQueue<MediaSession.Token> volumeChangedEvents =
                new LinkedBlockingQueue<>();
        private final LinkedBlockingQueue<Optional<MediaSession.Token>> defaultRemoteSessionEvents =
                new LinkedBlockingQueue<>();

        @Override
        public void onVolumeChanged(@NonNull MediaSession.Token sessionToken, int flags) {
            volumeChangedEvents.offer(sessionToken);
        }

        @Override
        public void onDefaultRemoteSessionChanged(@Nullable MediaSession.Token sessionToken) {
            defaultRemoteSessionEvents.offer(Optional.ofNullable(sessionToken));
        }
    }

    private static class HandlerExecutor implements Executor {
        private final Handler mHandler;

        HandlerExecutor(Handler handler) {
            mHandler = handler;
        }

        @Override
        public void execute(Runnable command) {
            mHandler.post(command);
        }
    }
}
