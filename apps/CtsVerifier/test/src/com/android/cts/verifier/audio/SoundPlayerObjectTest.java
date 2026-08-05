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

package com.android.cts.verifier.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.media.AudioTrack;
import android.util.Log;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class SoundPlayerObjectTest {
    private static final String TAG = "SoundPlayerObjectTest";

    @Test
    public void testRestartPlayback() throws Exception {
        // Get the context and resource ID
        Context context = ApplicationProvider.getApplicationContext();
        int resId = context.getResources().getIdentifier("speech", "raw", context.getPackageName());
        if (resId == 0) {
            fail("Resource 'speech' not found in context " + context.getPackageName());
        }

        // Initialize flags and latches
        final AtomicInteger receivedCount = new AtomicInteger(0);
        final AtomicInteger eventCount = new AtomicInteger(0);
        final AtomicInteger eventCountOffset = new AtomicInteger(0);
        final CyclicBarrier barrier = new CyclicBarrier(2);
        int blockSize = 4800;
        short[] buffer = new short[blockSize];

        // Initialize in AudioTrack mode (useMediaPlayer = false)
        SoundPlayerObject player =
            new SoundPlayerObject(false, blockSize) {
                @Override
                public void periodicNotification(AudioTrack track) {
                    Log.d(TAG, "periodicNotification available: " + mPipe.availableToRead());
                    if (mPipe.availableToRead() >= blockSize) {
                        int numRead = mPipe.read(buffer, 0, blockSize);
                        receivedCount.addAndGet(numRead);
                    }
                    // Wait at the barrier when received 3 events after start or pause
                    eventCount.incrementAndGet();
                    if (eventCount.get() == 3 + eventCountOffset.get()) {
                        try {
                            barrier.await();
                            barrier.await();
                        } catch (InterruptedException | BrokenBarrierException e) {
                            Log.e(TAG, "Failed to await barrier", e);
                        }
                    }
                }
            };
        player.setSoundWithResId(context, resId);

        // First run
        player.play(true);
        assertTrue("Player did not start playing (first run)", player.isPlaying());
        assertTrue(player.isAlive());
        barrier.await();
        int receivedCountAfterFirstRun = receivedCount.get();
        barrier.await();
        assertEquals(
            "Received audio data size is not as expected (first run)",
            3L * blockSize,
            receivedCountAfterFirstRun);

        // Stop (Pause) and get current position
        player.play(false);
        int receivedCountAtPause = receivedCount.get();
        CountDownLatch pauseLatch = new CountDownLatch(1);
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        var unused =
            scheduler.schedule(
            () -> {
                    pauseLatch.countDown();
                },
            2000,
            TimeUnit.MILLISECONDS);
        boolean pauseLatchCompleted = pauseLatch.await(3000, TimeUnit.MILLISECONDS);
        scheduler.shutdown();
        int receivedCountAfterPause = receivedCount.get();
        assertTrue("Pause latch did not complete in time", pauseLatchCompleted);
        assertEquals(
            "Received audio data size changed during pause",
            receivedCountAtPause,
            receivedCountAfterPause);
        eventCountOffset.set(eventCount.get());

        // Second run
        try {
            player.play(true);
            assertTrue("Player did not start playing (second run)", player.isPlaying());
            assertTrue("Player thread is not alive (second run)", player.isAlive());
            barrier.await();
            int receivedCountAfterSecondRun = receivedCount.get();
            barrier.await();
            assertEquals(
                "Received audio data size is not as expected (second run)",
                3 * blockSize + receivedCountAtPause,
                receivedCountAfterSecondRun);
        } finally {
            player.finish();
        }
    }

    @Test
    public void testMultiplePlayPause() throws Exception {
        SoundPlayerObject soundPlayerObject = new SoundPlayerObject(false, 4800);
        Context context = ApplicationProvider.getApplicationContext();
        int resId = context.getResources().getIdentifier("speech", "raw", context.getPackageName());
        assertTrue("Resource speech not found", resId != 0);
        soundPlayerObject.setSoundWithResId(context, resId);
        for (int i = 0; i < 1000; i++) {
            soundPlayerObject.play(true);
            soundPlayerObject.play(false);
        }
        soundPlayerObject.finish();
        // Expect no crash
    }

    @Test
    public void testConcurrentStartAndRelease() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        int resId = context.getResources().getIdentifier("speech", "raw", context.getPackageName());
        if (resId == 0) {
            fail("Resource 'speech' not found");
        }

        final SoundPlayerObject player = new SoundPlayerObject(false, 4800);
        player.setSoundWithResId(context, resId);

        int iterations = 100;
        Thread startThread =
            new Thread(
                () -> {
                    for (int i = 0; i < iterations; i++) {
                        player.setSoundWithResId(context, resId);
                        player.play(true);
                    }
                });

        Thread releaseThread =
            new Thread(
                () -> {
                    for (int i = 0; i < iterations; i++) {
                        player.play(false);
                        player.finish();
                    }
                });

        startThread.start();
        releaseThread.start();

        startThread.join(30000);
        releaseThread.join(30000);

        assertFalse("Start thread deadlocked", startThread.isAlive());
        assertFalse("Release thread deadlocked", releaseThread.isAlive());

        player.finish();
    }
}
