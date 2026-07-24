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

package android.virtualdevice.cts.common;

import static android.server.wm.CtsWindowInfoUtils.assertAndDumpWindowState;
import static android.server.wm.CtsWindowInfoUtils.waitForWindowInfo;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.VirtualDisplay;
import android.os.IBinder;
import android.server.wm.WindowManagerState;
import android.server.wm.WindowManagerStateHelper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowMetrics;
import android.window.WindowInfosListenerForTest.WindowInfo;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Common validator component to exactly verify WindowManager/SurfaceFlinger mirrored hierarchy
 * bounds alignments for both MediaProjection and VirtualDeviceManager Single-App mirroring CTS
 * tests.
 */
public final class MirroringHierarchyValidator {

    private static final String TAG = "MirroringHierarchyValidator";
    private static final int TOLERANCE = 1;

    private MirroringHierarchyValidator() {}

    /**
     * Calculates the expected size of a mirrored activity on a VirtualDisplay.
     *
     * <p>In "Single App" capture, the system mirrors the entire Task container. This container is
     * scaled to fit the VirtualDisplay using a "fit-center" approach, preserving aspect ratio. The
     * scale factor is determined by the ratio between the container's bounds and the
     * VirtualDisplay's surface size.
     *
     * @param containerSize The size of the container being mirrored (e.g. the source display or
     *     activity bounds).
     * @param virtualDisplay The VirtualDisplay where the content is mirrored and scaled.
     * @param activitySize The original size of the activity being mirrored. If null, the
     *     container's size is used.
     * @return The expected size of the mirrored activity on the VirtualDisplay.
     */
    public static Point calculateScaledMirroredActivitySize(
            @NonNull Point containerSize,
            @NonNull VirtualDisplay virtualDisplay,
            @Nullable Point activitySize) {
        // Find the size of the surface we are mirroring to.
        final Point surfaceSize = new Point();
        virtualDisplay.getDisplay().getRealSize(surfaceSize);

        // System scaling logic: scale = min(target_width / source_width, target_height /
        // source_height)
        float scaleX = (float) surfaceSize.x / containerSize.x;
        float scaleY = (float) surfaceSize.y / containerSize.y;
        float scale = Math.min(scaleX, scaleY);

        // The activity size to be scaled.
        final Point sourceSize =
                activitySize != null
                        ? activitySize
                        : new Point(containerSize.x, containerSize.y);

        int mirroredWidth = Math.round(sourceSize.x * scale);
        int mirroredHeight = Math.round(sourceSize.y * scale);

        return new Point(mirroredWidth, mirroredHeight);
    }

    /**
     * Helper method to get the container size for an activity based on device configuration.
     */
    public static Point getContainerSizeFromActivity(@NonNull Activity activity) {
        if (activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) {
            Rect bounds = activity.getWindowManager().getMaximumWindowMetrics().getBounds();
            return new Point(bounds.width(), bounds.height());
        }
        Rect bounds = activity.getResources().getConfiguration().windowConfiguration.getBounds();
        return new Point(bounds.width(), bounds.height());
    }

    /**
     * Helper method to compute the expected size of a mirrored activity window on a scaled virtual
     * display in single-app mirroring mode.
     *
     * <p>WMS scales the captured activity surface using the parent task container bounds. On
     * form-factors like Automotive, the task container may be letterboxed/constrained inside the
     * physical display (e.g., 1068x444 task inside 1080x600 display bounds).
     */
    public static Point calculateTaskMirroredActivitySize(
            @NonNull Activity activity,
            @NonNull VirtualDisplay virtualDisplay) {
        // Step 1: Retrieve the visible global bounds of the activity's decorView.
        Rect activityRect = new Rect();
        activity.getWindow().getDecorView().getGlobalVisibleRect(activityRect);

        // Step 2: Query WindowManagerService via WindowManagerStateHelper to retrieve the actual
        // layout bounds of the parent task container.
        WindowManagerStateHelper wmState = new WindowManagerStateHelper();
        wmState.computeState(activity.getComponentName());
        WindowManagerState.Task task = wmState.getTaskByActivity(activity.getComponentName());
        Rect taskBounds = task != null ? task.getBounds() : null;
        Point taskSize = taskBounds != null
                ? new Point(taskBounds.width(), taskBounds.height())
                : new Point(activityRect.width(), activityRect.height());

        // Step 3: Extract physical surface metrics for the target virtual display context.
        Context displayContext = activity.createDisplayContext(virtualDisplay.getDisplay());
        DisplayMetrics metrics = displayContext.getResources().getDisplayMetrics();
        Point surfaceSize = new Point(metrics.widthPixels, metrics.heightPixels);

        // Step 4: Compute the scaling factor used by WMS (minimum of scaleX and scaleY).
        float scaleX = (float) surfaceSize.x / taskSize.x;
        float scaleY = (float) surfaceSize.y / taskSize.y;
        float scale = Math.min(scaleX, scaleY);

        // Step 5: Apply scale factor to visible activity bounds and round to nearest integer.
        int mirroredWidth = Math.round(activityRect.width() * scale);
        int mirroredHeight = Math.round(activityRect.height() * scale);

        return new Point(mirroredWidth, mirroredHeight);
    }

    /**
     * Rotation support is indicated by explicitly having both landscape and portrait features or
     * not listing either at all.
     */
    public static boolean supportsRotation(
            @NonNull Context context, @NonNull WindowManagerStateHelper wmState) {
        final PackageManager packageManager = context.getPackageManager();
        final boolean supportsLandscape =
                packageManager.hasSystemFeature(PackageManager.FEATURE_SCREEN_LANDSCAPE);
        final boolean supportsPortrait =
                packageManager.hasSystemFeature(PackageManager.FEATURE_SCREEN_PORTRAIT);
        wmState.computeState();
        final boolean isFixedToUserRotation = wmState.isFixedToUserRotation();
        return (supportsLandscape && supportsPortrait && !isFixedToUserRotation)
                || (!supportsLandscape && !supportsPortrait && !isFixedToUserRotation);
    }

    /**
     * Validate the given activity is in the hierarchy mirrored to the VirtualDisplay.
     *
     * <p>Note that the hierarchy is present on the VirtualDisplay because the hierarchy is mirrored
     * to the Surface provided to #createVirtualDisplay.
     *
     * @param activity The activity that we expect to be mirrored
     * @param virtualDisplayId The id of the virtual display we are mirroring to
     * @param expectedWindowSize The expected size of the mirrored activity
     */
    public static void validateMirroredHierarchy(
            Activity activity, int virtualDisplayId, @NonNull Point expectedWindowSize) {
        final List<String> checkedWindows = Collections.synchronizedList(new ArrayList<>());
        Predicate<WindowInfo> hasExpectedDimensions =
                windowInfo -> {
                    int widthDiff = Math.abs(windowInfo.bounds.width() - expectedWindowSize.x);
                    int heightDiff = Math.abs(windowInfo.bounds.height() - expectedWindowSize.y);
                    String log = windowInfo.name + " bounds=" + windowInfo.bounds;
                    checkedWindows.add(log);
                    Log.d(
                            TAG,
                            "Checking Window: "
                                    + windowInfo
                                    + " RawBounds="
                                    + windowInfo.bounds
                                    + " Expected="
                                    + expectedWindowSize
                                    + " Diff=("
                                    + widthDiff
                                    + ","
                                    + heightDiff
                                    + ")");
                    return widthDiff <= TOLERANCE && heightDiff <= TOLERANCE;
                };
        Supplier<IBinder> taskWindowTokenSupplier =
                activity.getWindow().getDecorView()::getWindowToken;
        try {
            Log.d(TAG, "WindowToken: " + taskWindowTokenSupplier.get());
            boolean condition =
                    waitForWindowInfo(
                            hasExpectedDimensions,
                            Duration.ofSeconds(5),
                            taskWindowTokenSupplier,
                            virtualDisplayId);
            assertAndDumpWindowState(
                    TAG,
                    "Mirrored activity isn't the expected size of "
                            + expectedWindowSize
                            + ". Checked windows: "
                            + String.join(", ", checkedWindows),
                    condition);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }
}
