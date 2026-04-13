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

package android.display.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.hardware.display.DisplayManager.DisplayListener;
import android.os.Handler;
import android.os.Looper;
import android.provider.DeviceConfig;
import android.view.Display;

import androidx.test.InstrumentationRegistry;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.rules.ActivityScenarioRule;

import com.android.compatibility.common.util.AdoptShellPermissionsRule;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class ResolutionRestrictionsTest {
    private DisplayManager mDisplayManager;
    private Display mDefaultDisplay;
    private boolean mIsRestrictionFeatureEnabled;

    private Display.Mode mCurrentMode;
    private Display.Mode mTargetMode;

    @Rule
    public AdoptShellPermissionsRule mAdoptShellPermissionsRule =
            new AdoptShellPermissionsRule(
                    InstrumentationRegistry.getInstrumentation().getUiAutomation(),
                    Manifest.permission.WRITE_DEVICE_CONFIG);

    @Rule
    public ActivityScenarioRule<DisplayTestActivity> mActivityRule =
            new ActivityScenarioRule<>(DisplayTestActivity.class);

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        mDisplayManager = context.getSystemService(DisplayManager.class);
        mDefaultDisplay = mDisplayManager.getDisplay(Display.DEFAULT_DISPLAY);

        String flagValue =
                DeviceConfig.getProperty(
                        DeviceConfig.NAMESPACE_DISPLAY_MANAGER, "configure_app_resolution_change");
        mIsRestrictionFeatureEnabled = Boolean.parseBoolean(flagValue);
        mCurrentMode = mDefaultDisplay.getMode();
        mTargetMode = findModeWithDifferentResolution(mCurrentMode);

        assumeTrue("No mode with different resolution found", mTargetMode != null);
    }

    @After
    public void tearDown() {
        // Restore test API state
        mDisplayManager.setAppRequestEnabledForTesting(false);
    }

    @Test
    public void testRestrictionDisabled_DefaultBehavior() throws Exception {
        assumeFalse("Restriction feature is enabled", mIsRestrictionFeatureEnabled);

        mActivityRule
                .getScenario()
                .onActivity(
                        activity -> {
                            activity.setPreferredDisplayMode(mTargetMode);
                        });

        assertTrue("Timeout waiting for mode change", waitForMode(mTargetMode, 2000));

        Display.Mode newMode = mDefaultDisplay.getMode();
        assertEquals(
                "Mode should have changed when restrictions are disabled",
                mTargetMode.getModeId(),
                newMode.getModeId());
    }

    @Test
    public void testRestrictionEnabled_DefaultBehavior() throws Exception {
        assumeTrue("Restriction feature is not enabled", mIsRestrictionFeatureEnabled);

        mActivityRule
                .getScenario()
                .onActivity(
                        activity -> {
                            activity.setPreferredDisplayMode(mTargetMode);
                        });

        assertFalse("Mode changed unexpectedly", waitForMode(mTargetMode, 1000));

        Display.Mode newMode = mDefaultDisplay.getMode();
        assertEquals(
                "Mode should not have changed when restrictions are enabled",
                mCurrentMode.getModeId(),
                newMode.getModeId());
    }

    @Test
    public void testRestrictionEnabled_TestApiBypasses() throws Exception {
        assumeTrue("Restriction feature is not enabled", mIsRestrictionFeatureEnabled);
        mDisplayManager.setAppRequestEnabledForTesting(true);

        mActivityRule
                .getScenario()
                .onActivity(
                        activity -> {
                            activity.setPreferredDisplayMode(mTargetMode);
                        });

        assertTrue("Timeout waiting for mode change", waitForMode(mTargetMode, 2000));

        Display.Mode newMode = mDefaultDisplay.getMode();
        assertEquals(
                "Mode should have changed when test API bypasses restrictions",
                mTargetMode.getModeId(),
                newMode.getModeId());
    }

    private Display.Mode findModeWithDifferentResolution(Display.Mode mCurrentMode) {
        Display.Mode[] supportedModes = mDefaultDisplay.getSupportedModes();
        for (Display.Mode mode : supportedModes) {
            if (mode.getPhysicalWidth() != mCurrentMode.getPhysicalWidth()
                    || mode.getPhysicalHeight() != mCurrentMode.getPhysicalHeight()) {
                return mode;
            }
        }
        return null;
    }

    private boolean waitForMode(Display.Mode mTargetMode, long timeoutMs)
            throws InterruptedException {
        final CountDownLatch latch = new CountDownLatch(1);
        DisplayListener listener =
                new DisplayListener() {
                    @Override
                    public void onDisplayAdded(int displayId) {}

                    @Override
                    public void onDisplayRemoved(int displayId) {}

                    @Override
                    public void onDisplayChanged(int displayId) {
                        if (displayId != mDefaultDisplay.getDisplayId()) {
                            return;
                        }
                        if (mTargetMode.getModeId() == mDefaultDisplay.getMode().getModeId()) {
                            latch.countDown();
                        }
                    }
                };
        Handler handler = new Handler(Looper.getMainLooper());
        mDisplayManager.registerDisplayListener(listener, handler);
        try {
            return latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } finally {
            mDisplayManager.unregisterDisplayListener(listener);
        }
    }
}
