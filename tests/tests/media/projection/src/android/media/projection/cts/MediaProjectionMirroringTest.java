/*
 * Copyright (C) 2024 The Android Open Source Project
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
package android.media.projection.cts;

import static android.server.wm.CtsWindowInfoUtils.waitForStableWindowGeometry;
import static android.view.Surface.ROTATION_270;
import static android.virtualdevice.cts.common.MirroringHierarchyValidator.calculateScaledMirroredActivitySize;
import static android.virtualdevice.cts.common.MirroringHierarchyValidator.calculateTaskMirroredActivitySize;
import static android.virtualdevice.cts.common.MirroringHierarchyValidator.supportsRotation;
import static android.virtualdevice.cts.common.MirroringHierarchyValidator.validateMirroredHierarchy;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static org.junit.Assume.assumeTrue;

import android.annotation.NonNull;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.cts.MediaProjectionRule;
import android.media.projection.MediaProjection;
import android.os.Bundle;
import android.os.UserHandle;
import android.server.wm.RotationSession;
import android.server.wm.WindowManagerStateHelper;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;
import android.view.WindowMetrics;

import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.FrameworkSpecificTest;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.time.Duration;
import java.util.Objects;

/**
 * Test {@link MediaProjection} successfully mirrors the display contents.
 *
 * <p>Validate that mirrored views are the expected size, for both full display and single app
 * capture (if offered). Instead of examining the pixels match exactly (which is historically a
 * flaky way of validating mirroring), examine the structure of the mirrored hierarchy, to ensure
 * that mirroring is initiated correctly, and any transformations are applied as expected.
 *
 * <p>Run with: atest CtsMediaProjectionTestCases:MediaProjectionMirroringTest
 */
@FrameworkSpecificTest
public class MediaProjectionMirroringTest {
    private static final String TAG = "MediaProjectionMirroringTest";
    private static final int TIMEOUT_MS = 1000;
    private Context mContext;

    @Rule public MediaProjectionRule mMediaProjectionRule = new MediaProjectionRule();

    private final WindowManagerStateHelper mWmState = new WindowManagerStateHelper();

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        runWithShellPermissionIdentity(() -> {
            mContext.getPackageManager().revokeRuntimePermission(
                    mContext.getPackageName(),
                    android.Manifest.permission.SYSTEM_ALERT_WINDOW,
                    new UserHandle(mContext.getUserId()));
        });
    }

    // Validate that the mirrored hierarchy is the expected size.
    @Test
    public void testDisplayCapture() throws Exception {
        Intent testActivityIntent = new Intent(mContext, Activity.class);
        // Start full screen capture.
        mMediaProjectionRule.startMediaProjection();

        Display display = getLaunchDisplay();
        final Context windowContext =
                mContext.createWindowContext(
                        display, WindowManager.LayoutParams.TYPE_APPLICATION, null);
        final WindowManager wm = windowContext.getSystemService(WindowManager.class);
        final WindowMetrics maxWindowMetrics = wm.getMaximumWindowMetrics();

        VirtualDisplay virtualDisplay =
                mMediaProjectionRule.createVirtualDisplay(
                        maxWindowMetrics.getBounds().width(),
                        maxWindowMetrics.getBounds().height());

        ActivityOptions options = ActivityOptions.makeBasic();
        options.setLaunchDisplayId(display.getDisplayId());
        try (ActivityScenario<Activity> activityScenario =
                ActivityScenario.launch(testActivityIntent, options.toBundle())) {
            activityScenario.onActivity(
                    activity -> {
                        // Get the bounds of the activity on screen - use getGlobalVisibleRect to
                        // account for
                        // possible insets caused by DisplayCutout
                        final Rect activityRect = new Rect();
                        activity.getWindow().getDecorView().getGlobalVisibleRect(activityRect);
                        // On multi-display/Automotive environments, the task container may report
                        // wider virtual bounds than the physical display bounds.
                        // Clamp to maxWindowMetrics.
                        final int expectedWidth =
                                Math.min(
                                        activityRect.width(), maxWindowMetrics.getBounds().width());
                        final int expectedHeight =
                                Math.min(
                                        activityRect.height(),
                                        maxWindowMetrics.getBounds().height());
                        validateMirroredHierarchy(
                                activity,
                                virtualDisplay.getDisplay().getDisplayId(),
                                new Point(expectedWidth, expectedHeight));
                    });
        }
    }

    // Validate that the mirrored hierarchy is the expected size after rotating the default display.
    @Test
    public void testDisplayCapture_rotation() throws Exception {
        assumeTrue("Skipping test: no rotation support", supportsRotation(mContext, mWmState));

        // Start full screen capture.
        mMediaProjectionRule.startMediaProjection();
        Activity activity = mMediaProjectionRule.getActivity();

        final WindowMetrics maxWindowMetrics =
                activity.getWindowManager().getMaximumWindowMetrics();
        final int initialRotation = activity.getDisplay().getRotation();

        VirtualDisplay virtualDisplay =
                mMediaProjectionRule.createVirtualDisplay(
                        maxWindowMetrics.getBounds().width(),
                        maxWindowMetrics.getBounds().height());

        Intent testActivityIntent = new Intent(mContext, TestRotationActivity.class);

        try (ActivityScenario<TestRotationActivity> activityScenario =
                        ActivityScenario.launch(testActivityIntent);
                RotationSession rotationSession = new RotationSession(mWmState); ) {
            rotateDeviceAndWaitForActivity(rotationSession, initialRotation);
            // Re-fetch the activity since reference may have been modified during rotation.
            activityScenario.onActivity(
                    testActivity -> {
                        // Get the bounds of the activity on screen - use getGlobalVisibleRect to
                        // account for
                        // possible insets caused by DisplayCutout
                        final Rect activityRect = new Rect();
                        testActivity.getWindow().getDecorView().getGlobalVisibleRect(activityRect);

                        WindowMetrics metrics = testActivity.getWindowManager().getCurrentWindowMetrics();
                        final Point mirroredSize =
                                calculateScaledMirroredActivitySize(
                                        new Point(metrics.getBounds().width(), metrics.getBounds().height()),
                                        virtualDisplay,
                                        new Point(activityRect.width(), activityRect.height()));
                        validateMirroredHierarchy(
                                testActivity,
                                virtualDisplay.getDisplay().getDisplayId(),
                                mirroredSize);
                    });
        }
    }

    // Validate that the mirrored hierarchy is the expected size.
    @Test
    public void testSingleAppCapture() throws Exception {
        final ActivityOptions.LaunchCookie launchCookie = new ActivityOptions.LaunchCookie();

        // Select single app capture if supported.
        mMediaProjectionRule.startMediaProjection(launchCookie);

        try (ActivityScenario<Activity> activityScenario =
                ActivityScenario.launch(
                        new Intent(mContext, Activity.class),
                        createActivityScenarioWithLaunchCookie(launchCookie))) {
            activityScenario.onActivity(
                    activity -> {
                        Rect bounds = activity.getResources()
                                .getConfiguration().windowConfiguration.getBounds();
                        final Point containerSize = new Point(bounds.width(), bounds.height());

                        // Get the bounds of the activity on screen - use getGlobalVisibleRect to
                        // account for possible insets caused by DisplayCutout
                        final Rect activityRect = new Rect();
                        activity.getWindow().getDecorView().getGlobalVisibleRect(activityRect);
                        Log.d(
                                TAG,
                                "Source Activity: ContainerSize="
                                        + containerSize
                                        + " VisibleRect="
                                        + activityRect);

                        try {
                            // Start capture of the single app.
                            // Create a virtual display that matches the container size to ensure
                            // a 1:1 mirror factor by default.
                            VirtualDisplay virtualDisplay =
                                    mMediaProjectionRule.createVirtualDisplay(
                                            containerSize.x,
                                            containerSize.y);
                            Log.d(
                                    TAG,
                                    "Virtual Display created with size: "
                                            + virtualDisplay.getSurface().getDefaultSize());

                            final Point mirroredSize =
                                    calculateTaskMirroredActivitySize(activity, virtualDisplay);
                            validateMirroredHierarchy(
                                    activity,
                                    virtualDisplay.getDisplay().getDisplayId(),
                                    mirroredSize);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    });
        }
    }

    // TODO (b/284968776): test single app capture in split screen

    private Display getLaunchDisplay() {
        int displayId = mMediaProjectionRule.getLaunchDisplayId();
        Display display = mContext.getSystemService(DisplayManager.class).getDisplay(displayId);
        if (display == null) {
            display =
                    mContext.getSystemService(DisplayManager.class)
                            .getDisplay(Display.DEFAULT_DISPLAY);
        }
        return Objects.requireNonNull(display, "Launch display must not be null");
    }

    /** Returns ActivityOptions with the given launch cookie set. */
    private Bundle createActivityScenarioWithLaunchCookie(
            @NonNull ActivityOptions.LaunchCookie launchCookie) {
        ActivityOptions activityOptions = ActivityOptions.makeBasic();
        activityOptions.setLaunchCookie(launchCookie);
        activityOptions.setLaunchDisplayId(getLaunchDisplay().getDisplayId());
        return activityOptions.toBundle();
    }

    /**
     * Rotates the device 90 degrees & waits for the display & activity configuration to stabilize.
     */
    private void rotateDeviceAndWaitForActivity(
            @NonNull RotationSession rotationSession, @Surface.Rotation int initialRotation) {
        // Rotate the device by 90 degrees
        rotationSession.set((initialRotation + 1) % (ROTATION_270 + 1),
                /* waitForDeviceRotation=*/ true);
        try {
            waitForStableWindowGeometry(Duration.ofMillis(TIMEOUT_MS));
        } catch (InterruptedException e) {
            Log.e(TAG, "Unable to wait for window to stabilize after rotation: " + e.getMessage());
        }
    }

    /**
     * Stub activity for launching an activity meant to be rotated.
     */
    public static class TestRotationActivity extends Activity {
        // Stub
    }
}
