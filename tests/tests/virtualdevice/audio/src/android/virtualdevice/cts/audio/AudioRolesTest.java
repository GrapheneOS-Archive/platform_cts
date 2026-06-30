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

package android.virtualdevice.cts.audio;

import static android.Manifest.permission.GRANT_RUNTIME_PERMISSIONS;
import static android.Manifest.permission.MODIFY_AUDIO_ROUTING;
import static android.Manifest.permission.RECORD_AUDIO;
import static android.companion.virtual.VirtualDeviceManager.PERSISTENT_DEVICE_ID_DEFAULT;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assume.assumeTrue;

import android.app.role.RoleManager;
import android.companion.virtual.VirtualDeviceManager.VirtualDevice;
import android.companion.virtual.VirtualDeviceParams;
import android.companion.virtualdevice.flags.Flags;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.os.Bundle;
import android.os.UserHandle;
import android.permission.PermissionManager;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.virtualdevice.cts.common.VirtualDeviceRule;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.SettableFuture;
import com.google.common.util.concurrent.Uninterruptibles;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "VirtualDeviceManager cannot be accessed by instant apps")
public class AudioRolesTest {

    private static final long TIMEOUT_MS = 5000L;

    @Rule
    public VirtualDeviceRule mVirtualDeviceRule =
            VirtualDeviceRule.withAdditionalPermissions(
                    MODIFY_AUDIO_ROUTING, GRANT_RUNTIME_PERMISSIONS);

    private VirtualDevice mVirtualDevice;
    private Context mVirtualDeviceContext;
    private int mRecordingSessionId;
    private SpeechRecognizer mSpeechRecognizer;

    @Before
    public void setUp() {
        assumeTrue(
                "Speech recognition is not available",
                SpeechRecognizer.isRecognitionAvailable(getInstrumentation().getTargetContext()));

        AudioManager audioManager =
                getInstrumentation().getTargetContext().getSystemService(AudioManager.class);
        mRecordingSessionId = audioManager.generateAudioSessionId();

        VirtualDeviceParams params =
                new VirtualDeviceParams.Builder()
                        .setDevicePolicy(
                                VirtualDeviceParams.POLICY_TYPE_AUDIO,
                                VirtualDeviceParams.DEVICE_POLICY_CUSTOM)
                        .setAudioRecordingSessionId(mRecordingSessionId)
                        .build();

        mVirtualDevice = mVirtualDeviceRule.createManagedVirtualDevice(params);
        mVirtualDeviceContext =
                getInstrumentation()
                        .getTargetContext()
                        .createDeviceContext(mVirtualDevice.getDeviceId());

        grantRecordAudioPermission(mVirtualDeviceContext);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VDM_PROPAGATE_DEVICE_ID_TO_ATTRIBUTION_CONTEXT)
    public void speechRecognizer_fromVirtualContext_usesVirtualAudioSource() throws Exception {
        AudioManager audioManager = mVirtualDeviceContext.getSystemService(AudioManager.class);

        SpeechRecordingObserver observer = new SpeechRecordingObserver(mRecordingSessionId);
        audioManager.registerAudioRecordingCallback(observer, null);

        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);

            getInstrumentation()
                    .runOnMainSync(
                            () -> {
                                mSpeechRecognizer =
                                        SpeechRecognizer.createSpeechRecognizer(
                                                mVirtualDeviceContext);
                                mSpeechRecognizer.setRecognitionListener(
                                        new RecognitionListener() {
                                            @Override
                                            public void onReadyForSpeech(Bundle params) {}

                                            @Override
                                            public void onBeginningOfSpeech() {}

                                            @Override
                                            public void onRmsChanged(float rmsdB) {}

                                            @Override
                                            public void onBufferReceived(byte[] buffer) {}

                                            @Override
                                            public void onEndOfSpeech() {}

                                            @Override
                                            public void onError(int error) {}

                                            @Override
                                            public void onResults(Bundle results) {}

                                            @Override
                                            public void onPartialResults(Bundle partialResults) {}

                                            @Override
                                            public void onEvent(int eventType, Bundle params) {}
                                        });
                                mSpeechRecognizer.startListening(intent);
                            });

            AudioRecordingConfiguration config =
                    Uninterruptibles.getUninterruptibly(
                            observer.getFuture(), TIMEOUT_MS, TimeUnit.MILLISECONDS);

            assertThat(config).isNotNull();
            assertThat(config.getClientAudioSessionId()).isEqualTo(mRecordingSessionId);

        } finally {
            audioManager.unregisterAudioRecordingCallback(observer);
            if (mSpeechRecognizer != null) {
                getInstrumentation().runOnMainSync(() -> mSpeechRecognizer.destroy());
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VDM_PROPAGATE_DEVICE_ID_TO_ATTRIBUTION_CONTEXT)
    public void systemSpeechRecognizerRoleHolder_hasRecordAudioPermissionOnVirtualDevice() {
        assertRoleHolderHasRecordAudioPermissionOnVirtualDevice(
                "android.app.role.SYSTEM_SPEECH_RECOGNIZER");
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VDM_PROPAGATE_DEVICE_ID_TO_ATTRIBUTION_CONTEXT)
    public void systemAmbientAudioIntelligenceRoleHolder_hasRecordAudioPermissionOnVirtualDevice() {
        assertRoleHolderHasRecordAudioPermissionOnVirtualDevice(
                "android.app.role.SYSTEM_AMBIENT_AUDIO_INTELLIGENCE");
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VDM_PROPAGATE_DEVICE_ID_TO_ATTRIBUTION_CONTEXT)
    public void systemAudioIntelligenceRoleHolder_hasRecordAudioPermissionOnVirtualDevice() {
        assertRoleHolderHasRecordAudioPermissionOnVirtualDevice(
                "android.app.role.SYSTEM_AUDIO_INTELLIGENCE");
    }

    private void assertRoleHolderHasRecordAudioPermissionOnVirtualDevice(String roleName) {
        RoleManager roleManager =
                getInstrumentation().getTargetContext().getSystemService(RoleManager.class);
        assumeTrue("Role " + roleName + " is not available",
                roleManager.isRoleAvailable(roleName));
        List<String> roleHolders = roleManager.getRoleHolders(roleName);
        assumeTrue("No role holder for " + roleName, !roleHolders.isEmpty());

        PermissionManager permissionManager =
                getInstrumentation().getTargetContext().getSystemService(PermissionManager.class);

        PackageManager devicePackageManager = mVirtualDeviceContext.getPackageManager();

        for (String roleHolder : roleHolders) {
            assumeTrue(
                    "Role holder " + roleHolder + " must have RECORD_AUDIO on default device",
                    permissionManager.checkPermission(
                                    RECORD_AUDIO, roleHolder, PERSISTENT_DEVICE_ID_DEFAULT)
                            == PackageManager.PERMISSION_GRANTED);

            assertThat(
                            permissionManager.checkPermission(
                                    RECORD_AUDIO,
                                    roleHolder,
                                    mVirtualDevice.getPersistentDeviceId()))
                    .isEqualTo(PackageManager.PERMISSION_GRANTED);

            assertThat(devicePackageManager.checkPermission(RECORD_AUDIO, roleHolder))
                    .isEqualTo(PackageManager.PERMISSION_GRANTED);
        }
    }

    private void grantRecordAudioPermission(@NonNull Context deviceContext) {
        deviceContext
                .getPackageManager()
                .grantRuntimePermission(
                        "android.virtualdevice.cts.audio",
                        RECORD_AUDIO,
                        UserHandle.of(deviceContext.getUserId()));
        deviceContext.getSystemService(AudioManager.class).permissionUpdateBarrier();
    }

    private static class SpeechRecordingObserver extends AudioManager.AudioRecordingCallback {
        private final SettableFuture<AudioRecordingConfiguration> mFuture = SettableFuture.create();
        private final int mTargetSessionId;

        SpeechRecordingObserver(int targetSessionId) {
            mTargetSessionId = targetSessionId;
        }

        @Override
        public void onRecordingConfigChanged(List<AudioRecordingConfiguration> configs) {
            super.onRecordingConfigChanged(configs);
            for (AudioRecordingConfiguration config : configs) {
                if (config.getClientAudioSessionId() == mTargetSessionId) {
                    mFuture.set(config);
                    break;
                }
            }
        }

        ListenableFuture<AudioRecordingConfiguration> getFuture() {
            return mFuture;
        }
    }
}
