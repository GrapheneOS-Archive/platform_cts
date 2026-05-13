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

import android.server.wm.CtsWindowInfoUtils;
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

    @Test
    public void testRecordsVideoAndChecksFileExists() throws Exception {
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

            // Run screenrecord
            String command = "screenrecord --time-limit 2 " + VIDEO_PATH;
            SystemUtil.runShellCommandOrThrow(command);

            // Verify file exists
            String lsOutput = mDevice.executeShellCommand("ls " + VIDEO_PATH);
            assertEquals("Output video file was not created", VIDEO_PATH, lsOutput.trim());
        }
    }
}
