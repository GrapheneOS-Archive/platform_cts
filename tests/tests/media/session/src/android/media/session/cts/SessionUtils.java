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

package android.media.session.cts;

import static android.Manifest.permission.MEDIA_CONTENT_CONTROL;

import static com.android.bedstead.nene.TestApis.permissions;

import android.annotation.NonNull;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.cts.ResourceReleaser;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;

import com.android.bedstead.permissions.PermissionContext;
import com.android.compatibility.common.util.PollingCheck;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.ListeningExecutorService;
import com.google.common.util.concurrent.MoreExecutors;

import java.util.concurrent.Executors;
import java.util.function.Consumer;

final class SessionUtils {

    /** Static holder for lazy initialization, see Effective Java (3rd ed.) Item 83. */
    private static final class ExecutorServiceHolder {
        private static final ListeningExecutorService EXECUTOR_SERVICE =
                MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor());
    }

    /**
     * Returns a future which will resolve when {@code targetSession} becomes the media key event
     * session.
     *
     * @param mediaSessionManager The {@link MediaSessionManager} instance.
     * @param targetSession The token of the session expected to become the media button session.
     * @return A {@link ListenableFuture} that completes when the session is detected.
     */
    static ListenableFuture<Void> waitForMediaButtonSession(
            @NonNull MediaSessionManager mediaSessionManager,
            @NonNull MediaSession.Token targetSession) {
        // We have to poll rather than register a listener because
        // MediaSessionManager.addOnMediaKeyEventSessionChangedListener doesn't support work profile
        // UIDs.
        return ExecutorServiceHolder.EXECUTOR_SERVICE.submit(
                () -> {
                    try (PermissionContext p2 =
                            permissions().withPermission(MEDIA_CONTENT_CONTROL)) {
                        PollingCheck.waitFor(
                                () ->
                                        targetSession.equals(
                                                mediaSessionManager.getMediaKeyEventSession()));
                    }
                },
                /* result= */ null);
    }

    /**
     * Starts continuous audio playback on loop with {@link AudioManager#STREAM_MUSIC} and registers
     * teardown with the provided {@code releaser}.
     *
     * @param releaser Consumer (e.g. {@link ResourceReleaser#add(Runnable)}) to schedule AudioTrack
     *     release at test teardown.
     */
    static void startAudioTrack(@NonNull Consumer<Runnable> releaser) {
        AudioTrack track = startAudioTrack(AudioManager.STREAM_MUSIC);
        releaser.accept(
                () -> {
                    track.stop();
                    track.release();
                });
    }

    /**
     * Starts continuous audio playback on loop with the specified stream type.
     *
     * @param streamType The legacy stream type for audio playback.
     * @return The started {@link AudioTrack}.
     */
    static AudioTrack startAudioTrack(int streamType) {
        int sampleRate = 44100;
        int bufferSize = sampleRate * 2; // 16-bit mono = 2 bytes per frame
        AudioTrack track =
                new AudioTrack.Builder()
                        .setAudioAttributes(
                                new AudioAttributes.Builder()
                                        .setLegacyStreamType(streamType)
                                        .build())
                        .setAudioFormat(
                                new AudioFormat.Builder()
                                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                        .setSampleRate(sampleRate)
                                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                        .build())
                        .setBufferSizeInBytes(bufferSize)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build();

        byte[] pcmData = new byte[bufferSize];
        for (int i = 0; i < pcmData.length; i++) {
            pcmData[i] = (byte) (i % 256 - 128);
        }
        track.write(pcmData, 0, pcmData.length);
        // 1 second of audio frames so frameCount == sampleRate, and loop forever.
        track.setLoopPoints(0, /* endInFrames */ sampleRate, /* loopCount= */ -1);
        track.play();
        return track;
    }

    private SessionUtils() {}
}
