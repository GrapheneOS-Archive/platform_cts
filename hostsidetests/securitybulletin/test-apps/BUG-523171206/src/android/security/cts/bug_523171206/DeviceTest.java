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

package android.security.cts.bug_523171206;

import static com.android.compatibility.common.util.SystemUtil.runShellCommand;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {

    private static final String HELPER_PKG = "android.security.cts.bug_523171206";
    private static final String HELPER_ACTIVITY = HELPER_PKG + ".HelperActivity";
    private static final String TEST_WINDOW_TITLE = "StsTestWindow-BUG_523171206";

    private Context mContext;

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        runShellCommand("input keyevent KEYCODE_WAKEUP");
        runShellCommand("wm dismiss-keyguard");
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .revokeRuntimePermission(HELPER_PKG, Manifest.permission.SYSTEM_ALERT_WINDOW);
    }

    @Test
    public void testOverlayVisibilityRevokedOnModeDefault() throws Exception {
        runShellCommand("cmd appops set " + HELPER_PKG + " SYSTEM_ALERT_WINDOW allow");

        final Intent intent = new Intent();
        intent.setComponent(new ComponentName(HELPER_PKG, HELPER_ACTIVITY));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        mContext.startActivity(intent);

        SystemClock.sleep(2000);

        final String dumpsysOutputAfterAllow = runShellCommand("dumpsys window windows");
        final Pattern windowPattern =
                Pattern.compile(
                        String.format(
                                "^(\\s*)Window #\\d+"
                                        + " Window\\{[^:]*%s.*\\}:((?:\\R\\1\\s+.*|\\R\\s*)*)",
                                Pattern.quote(TEST_WINDOW_TITLE)),
                        Pattern.MULTILINE);
        final Matcher allowMatcher = windowPattern.matcher(dumpsysOutputAfterAllow);

        assumeTrue(
                "Overlay window failed to be created when AppOp is MODE_ALLOWED",
                allowMatcher.find());

        runShellCommand("cmd appops set " + HELPER_PKG + " SYSTEM_ALERT_WINDOW default");

        SystemClock.sleep(2000);

        final String dumpsysOutputAfterDefault = runShellCommand("dumpsys window windows");
        final Matcher defaultMatcher = windowPattern.matcher(dumpsysOutputAfterDefault);

        final boolean isWindowHidden =
                !defaultMatcher.find()
                        || defaultMatcher.group(2).contains("mAppOpVisibility=false");
        assertTrue(
                "Overlay window remained visible when SYSTEM_ALERT_WINDOW AppOp is MODE_DEFAULT "
                        + "and static permission is not granted (b/523171206)",
                isWindowHidden);
    }
}
