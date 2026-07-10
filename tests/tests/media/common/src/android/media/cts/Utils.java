/*
 * Copyright (C) 2015 The Android Open Source Project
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

package android.media.cts;

import android.app.Instrumentation;
import android.app.NotificationManager;
import android.app.UiAutomation;
import android.content.Context;
import android.content.res.Resources;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.media.MediaPlayer;
import android.media.session.MediaSessionManager.RemoteUserInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.os.UserHandle;
import android.util.Log;

import com.android.compatibility.common.util.AmUtils;

import junit.framework.Assert;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class Utils {
    private static final String TAG = "CtsMediaTestUtil";
    private static final int TEST_TIMING_TOLERANCE_MS = 500;
    private static final String MEDIA_PATH_INSTR_ARG_KEY = "media-path";

    public static final Uri RINGTONE_TEST_URI = Uri.parse("content://cts/ringtone/");

    public static void enableAppOps(String packageName, String operation,
            Instrumentation instrumentation) {
        setAppOps(packageName, operation, instrumentation, true);
    }

    public static void disableAppOps(String packageName, String operation,
            Instrumentation instrumentation) {
        setAppOps(packageName, operation, instrumentation, false);
    }

    public static String convertStreamToString(InputStream is) {
        try (Scanner scanner = new Scanner(is).useDelimiter("\\A")) {
            return scanner.hasNext() ? scanner.next() : "";
        }
    }

    private static void setAppOps(String packageName, String operation,
            Instrumentation instrumentation, boolean enable) {
        UiAutomation uiAutomation = instrumentation.getUiAutomation();
        StringBuilder cmd = new StringBuilder();
        cmd.append("appops set --user ");
        cmd.append(UserHandle.myUserId());
        cmd.append(" ");
        cmd.append(packageName);
        cmd.append(" ");
        cmd.append(operation);
        cmd.append(enable ? " allow" : " deny");
        try (InputStream inputStream =
                new ParcelFileDescriptor.AutoCloseInputStream(
                        uiAutomation.executeShellCommand(cmd.toString()))) {
            String result = convertStreamToString(inputStream);
            if (!result.isEmpty()) {
                Log.e(TAG, result);
                return;
            }
        } catch (IOException e) {
            Log.w(TAG, "Failure closing ParcelFileDescriptor");
        }

        StringBuilder query = new StringBuilder();
        query.append("appops get ");
        query.append(packageName);
        query.append(" ");
        query.append(operation);
        String queryStr = query.toString();

        String expectedResult = enable ? "allow" : "deny";
        try (InputStream inputStream =
                new ParcelFileDescriptor.AutoCloseInputStream(
                        uiAutomation.executeShellCommand(queryStr.toString()))) {
            if (!convertStreamToString(inputStream).contains(expectedResult)) {
                Log.w(TAG, "setAppOps did not return " + expectedResult);
            }
        } catch (IOException e) {
            Log.w(TAG, "Failure closing ParcelFileDescriptor");
        }
    }

    public static void toggleNotificationPolicyAccess(String packageName,
            Instrumentation instrumentation, boolean on) throws IOException {

        int userId = instrumentation.getTargetContext().getUserId();
        String command = " cmd notification " + (on ? "allow_dnd " : "disallow_dnd ") + packageName
                + " " + userId;

        // Get permission to enable accessibility
        UiAutomation uiAutomation = instrumentation.getUiAutomation();
        // Execute command
        try (ParcelFileDescriptor fd = uiAutomation.executeShellCommand(command)) {
            Assert.assertNotNull("Failed to execute shell command: " + command, fd);
            // Wait for the command to finish by reading until EOF
            try (InputStream in = new FileInputStream(fd.getFileDescriptor())) {
                byte[] buffer = new byte[4096];
                while (in.read(buffer) > 0) {}
            } catch (IOException e) {
                throw new IOException("Could not read stdout of command: " + command, e);
            }
        }

        AmUtils.waitForBroadcastBarrier();

        NotificationManager nm = (NotificationManager) instrumentation.getContext()
                .getSystemService(Context.NOTIFICATION_SERVICE);
        Assert.assertEquals("Notification Policy Access Grant is "
                + nm.isNotificationPolicyAccessGranted() + " not " + on + " for "
                + packageName, on, nm.isNotificationPolicyAccessGranted());
    }

    public static boolean compareRemoteUserInfo(RemoteUserInfo a, RemoteUserInfo b) {
        if (a == null && b == null) {
            return true;
        } else if (a == null || b == null) {
            return false;
        }
        return a.getPackageName().equals(b.getPackageName())
                && a.getPid() == b.getPid()
                && a.getUid() == b.getUid();
    }

    /**
     * Assert that a media playback is started and an active {@link AudioPlaybackConfiguration}
     * is created once. The playback will be stopped immediately after that.
     * <p>For a media session to receive media button events, an actual playback is needed.
     */
    public static void assertMediaPlaybackStarted(Context context) {
        final AudioManager am = context.getSystemService(AudioManager.class);
        final HandlerThread handlerThread = new HandlerThread(TAG);
        handlerThread.start();
        final TestAudioPlaybackCallback callback = new TestAudioPlaybackCallback();
        MediaPlayer mediaPlayer = null;

        try {
            final int activeConfigSizeBeforeStart = am.getActivePlaybackConfigurations().size();
            final int expectedSize = activeConfigSizeBeforeStart + 1;
            final Handler handler = new Handler(handlerThread.getLooper());

            am.registerAudioPlaybackCallback(callback, handler);
            mediaPlayer = MediaPlayer.create(context, R.raw.sine1khzs40dblong);
            mediaPlayer.start();

            // Split our total timeout into smaller polling windows (e.g., 3 attempts of 400ms)
            final int maxAttempts = 3;
            final long sliceTimeoutMs = TEST_TIMING_TOLERANCE_MS / maxAttempts;
            boolean success = false;

            for (int attempt = 0; attempt < maxAttempts; attempt++) {
                // Wait for *a* configuration change event to happen
                if (callback.waitForEvent(sliceTimeoutMs)) {
                    // Check if this event brought us to our expected size
                    if (callback.getActiveConfigSize() == expectedSize) {
                        success = true;
                        break; // Found it! Exit loop early.
                    } else {
                        Log.w(TAG, "Callback fired but config size was " + callback.getActiveConfigSize()
                                + " instead of " + expectedSize + ". Resetting latch to try again.");
                        callback.resetLatch(); // Reset to listen for the NEXT event
                    }
                }
            }
            if (!success) {
                Assert.fail("Failed to create an active AudioPlaybackConfiguration"
                        + " activeConfigSizeBeforeStart=" + activeConfigSizeBeforeStart
                        + ", callback.mActiveConfigSize=" + callback.getActiveConfigSize());
            }
        } catch (InterruptedException e) {
            Assert.fail("Failed to create an active AudioPlaybackConfiguration");
        } finally {
            am.unregisterAudioPlaybackCallback(callback);
            if (mediaPlayer != null) {
                mediaPlayer.stop();
                mediaPlayer.release();
                mediaPlayer = null;
            }
            handlerThread.quitSafely();
        }
    }

    /**
     * Gets the {@link com.android.internal.R.bool#config_ringtoneVibrationSettingsSupported} value.
     * @return {@code true} If the device supports ringtone vibration settings.
     */
    public static boolean isRingtoneVibrationSupported(Context context) {
        try {
            int resId = Resources.getSystem().getIdentifier(
                    "config_ringtoneVibrationSettingsSupported", "bool", "android");
            return context.getResources().getBoolean(resId);
        } catch (Resources.NotFoundException e) {
            Log.w(TAG, "Unable to read system resource " + e.getMessage());
            return false;
        }
    }

    /**
     * Returns a temp file which includes predefined the {@link android.os.VibrationEffect}
     * information.
     */
    public static File getTestVibrationFile() throws IOException {
        File tempFile = File.createTempFile("test_vibration_file", ".xml");
        FileWriter writer = new FileWriter(tempFile);
        writer.write("<vibration-effect>\n"
                + "    <waveform-effect>\n"
                + "        <!-- PRIMING -->\n"
                + "        <waveform-entry durationMs=\"0\" amplitude=\"0\"/>\n"
                + "        <waveform-entry durationMs=\"12\" amplitude=\"255\"/>\n"
                + "        <waveform-entry durationMs=\"250\" amplitude=\"100\"/>\n"
                + "        <waveform-entry durationMs=\"12\" amplitude=\"255\"/>\n"
                + "        <waveform-entry durationMs=\"500\" amplitude=\"100\"/>\n"
                + "    </waveform-effect>\n"
                + "</vibration-effect>");
        writer.close();
        return tempFile;
    }

    private static class TestAudioPlaybackCallback extends AudioManager.AudioPlaybackCallback {
        private final Object mLock = new Object(); // Ensures atomic reads/writes
        private CountDownLatch mCountDownLatch = new CountDownLatch(1);
        private int mActiveConfigSize;

        @Override
        public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) {
            synchronized (mLock) {
                mActiveConfigSize = configs.size();
            }
            mCountDownLatch.countDown();
        }

        // Helper to safely read the size from the test thread
        public int getActiveConfigSize() {
            synchronized (mLock) {
                return mActiveConfigSize;
            }
        }

        // Helper to wait for an event
        public boolean waitForEvent(long timeoutMs) throws InterruptedException {
            return mCountDownLatch.await(timeoutMs, TimeUnit.MILLISECONDS);
        }

        // Helper to clear the latch for the next configuration update
        public void resetLatch() {
            mCountDownLatch = new CountDownLatch(1);
        }
    }
}
