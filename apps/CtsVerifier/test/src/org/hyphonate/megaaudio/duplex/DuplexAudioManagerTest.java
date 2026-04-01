/*
 * Copyright 2026 The Android Open Source Project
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

package org.hyphonate.megaaudio.duplex;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.hyphonate.megaaudio.common.BuilderBase;
import org.hyphonate.megaaudio.common.StreamBase;
import org.hyphonate.megaaudio.player.Player;
import org.hyphonate.megaaudio.player.sources.SilenceAudioSourceProvider;
import org.hyphonate.megaaudio.recorder.sinks.NopAudioSinkProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class DuplexAudioManagerTest {
    private static final String TAG = DuplexAudioManagerTest.class.getSimpleName();

    private DuplexAudioManager mDuplexAudioManager;
    private AudioManager mAudioManager;

    @org.junit.After
    public void tearDown() {
        if (mDuplexAudioManager != null) {
            mDuplexAudioManager.stop();
        }
    }

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        StreamBase.setup(context);
        mAudioManager = context.getSystemService(AudioManager.class);
        mDuplexAudioManager =
                new DuplexAudioManager(
                        new SilenceAudioSourceProvider(), new NopAudioSinkProvider());
    }

    // Alarm stream
    @Test
    public void testAlarmStreamOnJavaPlayer() {
        testGetAudioDevicesForAttributes(
                BuilderBase.TYPE_JAVA,
                AudioAttributes.USAGE_ALARM,
                AudioAttributes.CONTENT_TYPE_SONIFICATION);
    }

    @Test
    public void testAlarmStreamOnOboePlayer() {
        testGetAudioDevicesForAttributes(
                BuilderBase.TYPE_OBOE,
                AudioAttributes.USAGE_ALARM,
                AudioAttributes.CONTENT_TYPE_SONIFICATION);
    }

    @Test
    public void testLegacyAlarmStreamOnJavaPlayer() {
        testOnLegacyStream(BuilderBase.TYPE_JAVA, AudioManager.STREAM_ALARM);
    }

    @Test
    public void testLegacyAlarmStreamOnOboePlayer() {
        testOnLegacyStream(BuilderBase.TYPE_OBOE, AudioManager.STREAM_ALARM);
    }

    // Music stream
    @Test
    public void testMusicStreamOnJavaPlayer() {
        testGetAudioDevicesForAttributes(
                BuilderBase.TYPE_JAVA,
                AudioAttributes.USAGE_MEDIA,
                AudioAttributes.CONTENT_TYPE_MUSIC);
    }

    @Test
    public void testMusicStreamOnOboePlayer() {
        testGetAudioDevicesForAttributes(
                BuilderBase.TYPE_OBOE,
                AudioAttributes.USAGE_MEDIA,
                AudioAttributes.CONTENT_TYPE_MUSIC);
    }

    @Test
    public void testLegacyMusicStreamOnJavaPlayer() {
        testOnLegacyStream(BuilderBase.TYPE_JAVA, AudioManager.STREAM_MUSIC);
    }

    @Test
    public void testLegacyMusicStreamOnOboePlayer() {
        testOnLegacyStream(BuilderBase.TYPE_OBOE, AudioManager.STREAM_MUSIC);
    }

    // Notification stream
    @Test
    public void testNotificationStreamOnJavaPlayer() {
        testGetAudioDevicesForAttributes(
                BuilderBase.TYPE_JAVA,
                AudioAttributes.USAGE_NOTIFICATION,
                AudioAttributes.CONTENT_TYPE_SONIFICATION);
    }

    @Test
    public void testNotificationStreamOnOboePlayer() {
        testGetAudioDevicesForAttributes(
                BuilderBase.TYPE_OBOE,
                AudioAttributes.USAGE_NOTIFICATION,
                AudioAttributes.CONTENT_TYPE_SONIFICATION);
    }

    @Test
    public void testLegacyNotificationStreamOnJavaPlayer() {
        testOnLegacyStream(BuilderBase.TYPE_JAVA, AudioManager.STREAM_NOTIFICATION);
    }

    @Test
    public void testLegacyNotificationStreamOnOboePlayer() {
        testOnLegacyStream(BuilderBase.TYPE_OBOE, AudioManager.STREAM_NOTIFICATION);
    }

    // System stream
    @Test
    public void testSystemStreamOnJavaPlayer() {
        testGetAudioDevicesForAttributes(
                BuilderBase.TYPE_JAVA,
                AudioAttributes.USAGE_ASSISTANCE_SONIFICATION,
                AudioAttributes.CONTENT_TYPE_SONIFICATION);
    }

    @Test
    public void testSystemStreamOnOboePlayer() {
        testGetAudioDevicesForAttributes(
                BuilderBase.TYPE_OBOE,
                AudioAttributes.USAGE_ASSISTANCE_SONIFICATION,
                AudioAttributes.CONTENT_TYPE_SONIFICATION);
    }

    @Test
    public void testLegacySystemStreamOnJavaPlayer() {
        testOnLegacyStream(BuilderBase.TYPE_JAVA, AudioManager.STREAM_SYSTEM);
    }

    @Test
    public void testLegacySystemStreamOnOboePlayer() {
        testOnLegacyStream(BuilderBase.TYPE_OBOE, AudioManager.STREAM_SYSTEM);
    }

    // Voice call stream
    @Test
    public void testVoiceCallStreamOnJavaPlayer() {
        testGetAudioDevicesForAttributes(
                BuilderBase.TYPE_JAVA,
                AudioAttributes.USAGE_VOICE_COMMUNICATION,
                AudioAttributes.CONTENT_TYPE_SPEECH);
    }

    @Test
    public void testVoiceCallStreamOnOboePlayer() {
        testGetAudioDevicesForAttributes(
                BuilderBase.TYPE_OBOE,
                AudioAttributes.USAGE_VOICE_COMMUNICATION,
                AudioAttributes.CONTENT_TYPE_SPEECH);
    }

    @Test
    public void testLegacyVoiceCallStreamOnJavaPlayer() {
        testOnLegacyStream(BuilderBase.TYPE_JAVA, AudioManager.STREAM_VOICE_CALL);
    }

    @Test
    public void testLegacyVoiceCallStreamOnOboePlayer() {
        testOnLegacyStream(BuilderBase.TYPE_OBOE, AudioManager.STREAM_VOICE_CALL);
    }

    private void testOnLegacyStream(int apiType, int streamType) {
        AudioAttributes attributes =
                new AudioAttributes.Builder().setLegacyStreamType(streamType).build();
        mDuplexAudioManager.setPlayerAudioAttributes(attributes);
        // Build streams
        int result = mDuplexAudioManager.buildStreams(apiType, BuilderBase.TYPE_NONE);
        assertEquals(
                "Stream should build successfully",
                DuplexAudioManager.DUPLEX_PLAYER
                        | DuplexAudioManager.DUPLEX_RECORDER
                        | StreamBase.OK,
                result);

        // Register a callback to wait for the stream to start
        final CountDownLatch latch = new CountDownLatch(1);
        AudioManager.AudioPlaybackCallback callback =
                new AudioManager.AudioPlaybackCallback() {
                    @Override
                    public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) {
                        for (AudioPlaybackConfiguration config : configs) {
                            if (config.getAudioAttributes().getVolumeControlStream()
                                    == streamType) {
                                latch.countDown();
                            }
                        }
                    }
                };
        mAudioManager.registerAudioPlaybackCallback(callback, new Handler(Looper.getMainLooper()));

        // Start streams
        try {
            mDuplexAudioManager.start();
            if (!latch.await(2, TimeUnit.SECONDS)) {
                Log.w(TAG, "Timeout waiting for stream to start for stream type: " + streamType);
            }
        } catch (InterruptedException e) {
            Log.e(TAG, "Interrupted while waiting for stream to start", e);
        } finally {
            mAudioManager.unregisterAudioPlaybackCallback(callback);
        }

        // Check that the stream type is in the list of active playback configurations
        boolean foundStreamType = false;
        List<AudioPlaybackConfiguration> configs = mAudioManager.getActivePlaybackConfigurations();
        for (AudioPlaybackConfiguration config : configs) {
            Log.i(
                    TAG,
                    "Found stream type: " + config.getAudioAttributes().getVolumeControlStream());
            if (config.getAudioAttributes().getVolumeControlStream() == streamType) {
                foundStreamType = true;
                break;
            }
        }
        // Unwind streams
        mDuplexAudioManager.unwind();
        assertTrue(
                "No playback configuration found for stream type " + streamType, foundStreamType);
    }

    private void testGetAudioDevicesForAttributes(int apiType, int usage, int contentType) {
        AudioAttributes attributes =
                new AudioAttributes.Builder().setUsage(usage).setContentType(contentType).build();
        mDuplexAudioManager.setPlayerAudioAttributes(attributes);
        // Build streams
        int result = mDuplexAudioManager.buildStreams(apiType, BuilderBase.TYPE_NONE);
        assertEquals(
                "Stream should build successfully",
                DuplexAudioManager.DUPLEX_PLAYER
                        | DuplexAudioManager.DUPLEX_RECORDER
                        | StreamBase.OK,
                result);

        // Get the routed device ID from the player
        Player player = mDuplexAudioManager.getPlayer();
        int routedDeviceId = player.getRoutedDeviceId();

        // Get the audio devices for the attributes
        List<AudioDeviceInfo> devicesForAttributes =
                mAudioManager.getAudioDevicesForAttributes(attributes);

        // Check that the routed device is in the list of devices for the attributes
        assertTrue(
                "Routed device must be in the devices returned by getAudioDevicesForAttributes",
                devicesForAttributes.stream().anyMatch(device -> device.getId() == routedDeviceId));
    }
}
