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

package android.security.cts.cve_2026_49903;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assume.assumeTrue;

import android.app.UiAutomation;
import android.content.Context;
import android.provider.Settings;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {

  private String mOriginalOverlayDisplays;
  private Context mContext;
  private static final String OVERLAY_DISPLAY_DEVICES = "overlay_display_devices";

  @Before
  public void setUp() {
    mContext = InstrumentationRegistry.getInstrumentation().getContext();
    mOriginalOverlayDisplays =
        Settings.Global.getString(mContext.getContentResolver(), OVERLAY_DISPLAY_DEVICES);
  }

  @After
  public void tearDown() {
    UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
    uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.WRITE_SECURE_SETTINGS);
    try {
      Settings.Global.putString(
          mContext.getContentResolver(), OVERLAY_DISPLAY_DEVICES, mOriginalOverlayDisplays);
    } finally {
      uiAutomation.dropShellPermissionIdentity();
    }
  }

  @Test
  public void testPoc() throws Exception {
    String testPayload = "123x456/123";

    // Execute dumpsys using Runtime.exec to run as the unprivileged test app.
    // If the service is vulnerable, it will incorrectly process this command
    // using its own elevated identity, modifying a secure global setting.
    String cmd =
        "dumpsys activity service android.car.cluster/.ClusterRenderingService createOverlayDisplay"
            + " "
            + testPayload;
    Process p = Runtime.getRuntime().exec(cmd);

    // Consume output to prevent process blocking
    consumeStream(p.getInputStream());
    consumeStream(p.getErrorStream());

    // Wait for the command to finish, up to 5 seconds
    boolean finished = p.waitFor(5, TimeUnit.SECONDS);
    assumeTrue("dumpsys command timed out", finished);

    // Allow Settings some time to reflect the change globally
    Thread.sleep(1000);

    // Read the setting to see if it was modified
    String overlayDisplays =
        Settings.Global.getString(mContext.getContentResolver(), OVERLAY_DISPLAY_DEVICES);

    assertNotEquals(
        "Vulnerable to CVE-2026-49903: Unprivileged app successfully modified"
            + " Settings.Global.OVERLAY_DISPLAY_DEVICES through Confused Deputy",
        testPayload,
        overlayDisplays);
  }

  private void consumeStream(InputStream is) {
    new Thread(
            () -> {
              try {
                byte[] buffer = new byte[1024];
                while (is.read(buffer) != -1) {}
              } catch (Exception e) {
                // Ignore
              }
            })
        .start();
  }
}
