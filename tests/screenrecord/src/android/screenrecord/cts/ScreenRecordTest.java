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

package android.screenrecord.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.hardware.display.DisplayManager;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecInfo.VideoCapabilities;
import android.media.MediaFormat;
import android.server.wm.CtsWindowInfoUtils;
import android.util.Log;
import android.view.Display;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiDevice;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;

@RunWith(AndroidJUnit4.class)
public class ScreenRecordTest {

    private static final String VIDEO_PATH = "/data/local/tmp/test_screenrecord.mp4";
    private static final String TAG = "ScreenRecordTest";
    private UiDevice mDevice;

    @Before
    public void setUp() throws Exception {
        mDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        cleanup();
    }

    @After
    public void tearDown() throws Exception {
        cleanup();
    }

    private void cleanup() throws IOException {
        mDevice.executeShellCommand("rm -f " + VIDEO_PATH);
    }

    private VideoCapabilities getAvcVideoCapabilities() {
        MediaCodec codec = null;
        try {
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            MediaCodecInfo info = codec.getCodecInfo();
            MediaCodecInfo.CodecCapabilities caps =
                    info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC);
            return caps != null ? caps.getVideoCapabilities() : null;
        } catch (IOException | IllegalArgumentException e) {
            Log.w(TAG, "Unable to create default AVC encoder", e);
            return null;
        } finally {
            if (codec != null) {
                codec.release();
            }
        }
    }

    @Test
    public void testRecordsVideoAndChecksFileExists() throws Exception {
        // Check if default AVC (H.264) encoder supports native resolution/rate or 720p fallback
        DisplayManager dm =
                InstrumentationRegistry.getInstrumentation()
                        .getContext()
                        .getSystemService(DisplayManager.class);
        Display display = dm != null ? dm.getDisplay(Display.DEFAULT_DISPLAY) : null;
        Display.Mode mode = display != null ? display.getMode() : null;
        assumeTrue("Default display or mode not available", display != null && mode != null);

        int width = (mode.getPhysicalWidth() / 2) * 2;
        int height = (mode.getPhysicalHeight() / 2) * 2;
        double fps = mode.getRefreshRate();

        VideoCapabilities videoCaps = getAvcVideoCapabilities();
        assumeTrue("No regular AVC video encoder found on device", videoCaps != null);

        boolean sizeAndRateSupported = videoCaps.areSizeAndRateSupported(width, height, fps);
        boolean needSwap = width < height;
        int fallbackWidth = needSwap ? 720 : 1280;
        int fallbackHeight = needSwap ? 1280 : 720;
        boolean fallbackSupported =
                videoCaps.areSizeAndRateSupported(fallbackWidth, fallbackHeight, fps);
        assumeTrue(
                "AVC encoder does not support native resolution/rate or 720p fallback at "
                        + fps
                        + "fps",
                sizeAndRateSupported || fallbackSupported);

        // Launch the animating activity
        try (ActivityScenario<AnimatingActivity> scenario =
                ActivityScenario.launch(AnimatingActivity.class)) {
            // Wait until activity is visible using CtsWindowInfoUtils
            final View[] decorView = new View[1];
            scenario.onActivity(
                    activity -> {
                        decorView[0] = activity.getWindow().getDecorView();
                    });
            assertTrue(
                    "Activity window not visible",
                    CtsWindowInfoUtils.waitForWindowVisible(decorView[0]));

            // Run screenrecord. If the default AVC encoder does not support the native
            // resolution/rate, explicitly specify the 720p fallback resolution to avoid
            // runtime encoder initialization failures on high-resolution/high-refresh displays.
            String sizeOption =
                    !sizeAndRateSupported ? " --size " + fallbackWidth + "x" + fallbackHeight : "";
            String command = "screenrecord --time-limit 2" + sizeOption + " " + VIDEO_PATH;
            SystemUtil.runShellCommand(command);

            // Verify file exists
            String lsOutput = mDevice.executeShellCommand("ls " + VIDEO_PATH);
            assertEquals("Output video file was not created", VIDEO_PATH, lsOutput.trim());
        }
    }
}
