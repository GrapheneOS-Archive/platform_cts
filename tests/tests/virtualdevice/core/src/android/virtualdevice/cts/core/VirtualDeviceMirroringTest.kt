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

package android.virtualdevice.cts.core

import android.app.Activity
import android.app.ActivityOptions
import android.app.ActivityOptions.LaunchCookie
import android.companion.virtual.VirtualDeviceManager
import android.companion.virtual.VirtualDeviceManager.VirtualDevice
import android.companion.virtualdevice.flags.Flags
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig
import android.hardware.input.VirtualKeyEvent
import android.hardware.input.VirtualKeyboardConfig
import android.hardware.input.VirtualMouseButtonEvent
import android.hardware.input.VirtualMouseConfig
import android.hardware.input.VirtualMouseRelativeEvent
import android.hardware.input.VirtualTouchEvent
import android.hardware.input.VirtualTouchscreenConfig
import android.os.IBinder
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.RequiresFlagsEnabled
import android.server.wm.CtsWindowInfoUtils.tapOnWindowCenter
import android.server.wm.CtsWindowInfoUtils.waitForStableWindowGeometry
import android.server.wm.CtsWindowInfoUtils.waitForWindowInfo
import android.server.wm.CtsWindowInfoUtils.waitForWindowVisible
import android.server.wm.RotationSession
import android.server.wm.WindowManagerStateHelper
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface.ROTATION_270
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.cts.surfacevalidator.BitmapPixelChecker
import android.virtualdevice.cts.common.MirroringHierarchyValidator.calculateScaledMirroredActivitySize
import android.virtualdevice.cts.common.MirroringHierarchyValidator.calculateTaskMirroredActivitySize
import android.virtualdevice.cts.common.MirroringHierarchyValidator.supportsRotation
import android.virtualdevice.cts.common.MirroringHierarchyValidator.validateMirroredHierarchy
import android.virtualdevice.cts.common.VirtualDeviceRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.PollingCheck
import com.android.compatibility.common.util.UserHelper
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.time.Duration
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Test [VirtualDeviceManager] successfully mirrors display and single-app contents. */
@RunWith(AndroidJUnit4::class)
@AppModeFull(reason = "VirtualDeviceManager cannot be accessed by instant apps")
@RequiresFlagsEnabled(Flags.FLAG_SUPPORT_SINGLE_APP_MIRRORING)
class VirtualDeviceMirroringTest {

    private lateinit var context: Context
    private lateinit var virtualDeviceManager: VirtualDeviceManager
    private lateinit var virtualDevice: VirtualDevice
    private lateinit var defaultDisplay: Display
    private lateinit var userHelper: UserHelper

    private val SENSITIVE_CONTENT_THRESHOLD = 0.80f

    @get:Rule
    val rule =
        VirtualDeviceRule.withAdditionalPermissions(
            android.Manifest.permission.ACCESS_SURFACE_FLINGER
        )

    private val wmState = WindowManagerStateHelper()

    @Before
    fun setUp() {
        context = getApplicationContext()
        virtualDeviceManager = context.getSystemService(VirtualDeviceManager::class.java)!!
        virtualDevice = rule.createManagedVirtualDevice()
        defaultDisplay =
            context
                .getSystemService(DisplayManager::class.java)!!
                .getDisplay(Display.DEFAULT_DISPLAY)!!
        userHelper = UserHelper(context)
    }

    @ApiTest(
        apis =
            [
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig.Builder#setCaptureLayersBelow"
            ]
    )
    @Test
    fun recordingOverlay_captureLayersBelow_overlayNotCaptured() {
        assumeFalse(
            "Mirroring secondary displays is not supported for visible background users",
            userHelper.isVisibleBackgroundUser,
        )
        val testActivityIntent =
            Intent(context, Activity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val activityScenario = ActivityScenario.launch<Activity>(testActivityIntent)
        activityScenario.use { scenario ->
            var overlayView: View? = null
            scenario.onActivity { activity ->
                overlayView = View(activity)
                val wm = activity.getSystemService(WindowManager::class.java)
                val params =
                    WindowManager.LayoutParams(
                        100,
                        100,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT,
                    )
                wm.addView(overlayView, params)
            }

            assertThat(waitForWindowVisible(overlayView!!)).isTrue()

            val mirroringConfig =
                MirroringDisplayConfig.Builder()
                    .setCaptureLayersBelow(overlayView!!.windowId)
                    .build()
            val builder =
                VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                    .setFlags(DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR)
                    .setMirroringDisplayConfig(mirroringConfig)

            val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

            // Verify overlay is not captured (not present in virtual display's window
            // hierarchy)
            val isOverlayCaptured =
                waitForWindowInfo(
                    { true },
                    Duration.ofSeconds(5),
                    { overlayView!!.windowToken },
                    virtualDisplay.display.displayId,
                )
            assertWithMessage("Overlay should not be captured when set as the stop layer")
                .that(isOverlayCaptured)
                .isFalse()

            scenario.onActivity { activity ->
                val wm = activity.getSystemService(WindowManager::class.java)
                wm.removeView(overlayView)
            }
        }
    }

    @ApiTest(
        apis =
            [
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig.Builder#setCaptureLayersBelow"
            ]
    )
    @Test
    fun recordingOverlay_captureLayersBelow_multipleOverlays_onlyTopOverlayNotCaptured() {
        assumeFalse(
            "Mirroring secondary displays is not supported for visible background users",
            userHelper.isVisibleBackgroundUser,
        )
        val testActivityIntent =
            Intent(context, Activity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val activityScenario = ActivityScenario.launch<Activity>(testActivityIntent)
        activityScenario.use { scenario ->
            var overlayView1: View? = null
            var overlayView2: View? = null
            scenario.onActivity { activity ->
                val wm = activity.getSystemService(WindowManager::class.java)

                overlayView1 = View(activity)
                val params1 =
                    WindowManager.LayoutParams(
                        100,
                        100,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT,
                    )
                wm.addView(overlayView1, params1)

                overlayView2 = View(activity)
                val params2 =
                    WindowManager.LayoutParams(
                        100,
                        100,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT,
                    )
                wm.addView(overlayView2, params2)
            }

            assertThat(waitForWindowVisible(overlayView1!!)).isTrue()
            assertThat(waitForWindowVisible(overlayView2!!)).isTrue()

            // Set the top overlay (overlayView2) as the stop layer.
            // Only overlayView2 should be excluded, overlayView1 should still be captured.
            val mirroringConfig =
                MirroringDisplayConfig.Builder()
                    .setCaptureLayersBelow(overlayView2!!.windowId)
                    .build()
            val builder =
                VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                    .setFlags(DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR)
                    .setMirroringDisplayConfig(mirroringConfig)

            val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

            // Verify overlayView2 is NOT captured
            val isOverlay2Captured =
                waitForWindowInfo(
                    { true },
                    Duration.ofSeconds(5),
                    { overlayView2!!.windowToken },
                    virtualDisplay.display.displayId,
                )
            assertWithMessage("Top overlay should not be captured")
                .that(isOverlay2Captured)
                .isFalse()

            // Verify overlayView1 IS captured
            val isOverlay1Captured =
                waitForWindowInfo(
                    { true },
                    Duration.ofSeconds(5),
                    { overlayView1!!.windowToken },
                    virtualDisplay.display.displayId,
                )
            assertWithMessage("Bottom overlay should be captured").that(isOverlay1Captured).isTrue()

            scenario.onActivity { activity ->
                val wm = activity.getSystemService(WindowManager::class.java)
                wm.removeView(overlayView1)
                wm.removeView(overlayView2)
            }
        }
    }

    @ApiTest(
        apis =
            [
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig.Builder#setCaptureLayersBelow"
            ]
    )
    @Test
    fun recordingOverlay_captureLayersBelow_multipleOverlays_neitherCaptured() {
        assumeFalse(
            "Mirroring secondary displays is not supported for visible background users",
            userHelper.isVisibleBackgroundUser,
        )
        val testActivityIntent =
            Intent(context, Activity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val activityScenario = ActivityScenario.launch<Activity>(testActivityIntent)
        activityScenario.use { scenario ->
            var overlayView1: View? = null
            var overlayView2: View? = null
            scenario.onActivity { activity ->
                val wm = activity.getSystemService(WindowManager::class.java)

                overlayView1 = View(activity)
                val params1 =
                    WindowManager.LayoutParams(
                        100,
                        100,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT,
                    )
                wm.addView(overlayView1, params1)

                overlayView2 = View(activity)
                val params2 =
                    WindowManager.LayoutParams(
                        100,
                        100,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT,
                    )
                wm.addView(overlayView2, params2)
            }

            assertThat(waitForWindowVisible(overlayView1!!)).isTrue()
            assertThat(waitForWindowVisible(overlayView2!!)).isTrue()

            // Set the bottom overlay (overlayView1) as the stop layer.
            // Both overlayView1 and everything above it (overlayView2) should be excluded.
            val mirroringConfig =
                MirroringDisplayConfig.Builder()
                    .setCaptureLayersBelow(overlayView1!!.windowId)
                    .build()
            val builder =
                VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                    .setFlags(DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR)
                    .setMirroringDisplayConfig(mirroringConfig)

            val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

            // Verify overlayView1 is NOT captured
            val isOverlay1Captured =
                waitForWindowInfo(
                    { true },
                    Duration.ofSeconds(5),
                    { overlayView1!!.windowToken },
                    virtualDisplay.display.displayId,
                )
            assertWithMessage("Bottom overlay should not be captured")
                .that(isOverlay1Captured)
                .isFalse()

            // Verify overlayView2 is NOT captured either (since it is above the stop layer)
            val isOverlay2Captured =
                waitForWindowInfo(
                    { true },
                    Duration.ofSeconds(5),
                    { overlayView2!!.windowToken },
                    virtualDisplay.display.displayId,
                )
            assertWithMessage(
                    "Top overlay should not be captured when bottom overlay is the stop layer"
                )
                .that(isOverlay2Captured)
                .isFalse()

            scenario.onActivity { activity ->
                val wm = activity.getSystemService(WindowManager::class.java)
                wm.removeView(overlayView1)
                wm.removeView(overlayView2)
            }
        }
    }

    @ApiTest(
        apis =
            [
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig.Builder#setCaptureLayersBelow"
            ]
    )
    @Test
    fun recordingOverlay_captureLayersBelow_overlayRemoved_secondOverlayCaptured() {
        assumeFalse(
            "Mirroring secondary displays is not supported for visible background users",
            userHelper.isVisibleBackgroundUser,
        )
        val testActivityIntent =
            Intent(context, Activity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val activityScenario = ActivityScenario.launch<Activity>(testActivityIntent)
        activityScenario.use { scenario ->
            var overlayView1: View? = null
            var overlayView2: View? = null
            try {
                scenario.onActivity { activity ->
                    val wm = activity.getSystemService(WindowManager::class.java)

                    overlayView1 = View(activity)
                    val params1 =
                        WindowManager.LayoutParams(
                            100,
                            100,
                            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                            android.graphics.PixelFormat.TRANSLUCENT,
                        )
                    wm.addView(overlayView1, params1)

                    overlayView2 = View(activity)
                    val params2 =
                        WindowManager.LayoutParams(
                            100,
                            100,
                            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                            android.graphics.PixelFormat.TRANSLUCENT,
                        )
                    wm.addView(overlayView2, params2)
                }

                assertThat(waitForWindowVisible(overlayView1!!)).isTrue()
                assertThat(waitForWindowVisible(overlayView2!!)).isTrue()

                val virtualDevice = rule.createManagedVirtualDevice()
                // Set bottom overlay (overlayView1) as the stop layer. Both should be excluded
                // initially.
                val mirroringConfig =
                    MirroringDisplayConfig.Builder()
                        .setCaptureLayersBelow(overlayView1!!.windowId)
                        .build()
                val builder =
                    VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                        .setFlags(DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR)
                        .setMirroringDisplayConfig(mirroringConfig)

                val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

                // Verify neither is captured initially
                val isOverlay1CapturedInit =
                    waitForWindowInfo(
                        { true },
                        Duration.ofSeconds(5),
                        { overlayView1!!.windowToken },
                        virtualDisplay.display.displayId,
                    )
                assertThat(isOverlay1CapturedInit).isFalse()

                val isOverlay2CapturedInit =
                    waitForWindowInfo(
                        { true },
                        Duration.ofSeconds(5),
                        { overlayView2!!.windowToken },
                        virtualDisplay.display.displayId,
                    )
                assertThat(isOverlay2CapturedInit).isFalse()

                // Dynamically remove the stop-at-layer overlay (overlayView1).
                // The recording session should fallback to full display recording,
                // so the remaining overlay (overlayView2) should now be captured!
                scenario.onActivity { activity ->
                    val wm = activity.getSystemService(WindowManager::class.java)
                    wm.removeView(overlayView1)
                    overlayView1 = null
                }

                // Verify overlayView2 is now captured!
                val isOverlay2CapturedAfterRemoval =
                    waitForWindowInfo(
                        { true },
                        Duration.ofSeconds(5),
                        { overlayView2!!.windowToken },
                        virtualDisplay.display.displayId,
                    )
                assertWithMessage(
                        "Remaining overlay should be captured after the stop layer is removed"
                    )
                    .that(isOverlay2CapturedAfterRemoval)
                    .isTrue()
            } finally {
                scenario.onActivity { activity ->
                    val wm = activity.getSystemService(WindowManager::class.java)
                    overlayView1?.let { wm.removeView(it) }
                    overlayView2?.let { wm.removeView(it) }
                }
            }
        }
    }

    @ApiTest(
        apis =
            [
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig.Builder#setSensitiveContentProtectionEnabled",
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig#isSensitiveContentProtectionEnabled",
            ]
    )
    @Test
    fun sensitiveContent_withSensitiveContentProtectionEnabled_isRedacted() {
        runSensitiveContentTest(
            sensitiveContentProtectionEnabled = true,
            contentSensitive = true,
            expectedColor = Color.BLACK,
        )
    }

    @ApiTest(
        apis =
            [
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig.Builder#setSensitiveContentProtectionEnabled",
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig#isSensitiveContentProtectionEnabled",
            ]
    )
    @Test
    fun sensitiveContent_withoutSensitiveContentProtectionEnabled_isNotRedacted() {
        runSensitiveContentTest(
            sensitiveContentProtectionEnabled = false,
            contentSensitive = true,
            expectedColor = Color.RED,
        )
    }

    @ApiTest(
        apis =
            [
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig.Builder#setSensitiveContentProtectionEnabled",
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig#isSensitiveContentProtectionEnabled",
            ]
    )
    @Test
    fun sensitiveContent_withSensitiveContentProtectionEnabled_butNoSensitiveContent_isNotRedacted() {
        runSensitiveContentTest(
            sensitiveContentProtectionEnabled = true,
            contentSensitive = false,
            expectedColor = Color.RED,
        )
    }

    @ApiTest(
        apis =
            [
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig.Builder#setSensitiveContentProtectionEnabled",
                "android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig#isSensitiveContentProtectionEnabled",
            ]
    )
    @Test
    fun sensitiveContent_withSensitiveContentProtectionDefault_isNotRedacted() {
        runSensitiveContentTest(
            sensitiveContentProtectionEnabled = null,
            contentSensitive = true,
            expectedColor = Color.RED,
        )
    }

    private fun runSensitiveContentTest(
        sensitiveContentProtectionEnabled: Boolean?,
        contentSensitive: Boolean,
        expectedColor: Int,
    ) {
        assumeFalse(
            "Mirroring secondary displays is not supported for visible background users",
            userHelper.isVisibleBackgroundUser,
        )
        // Step 1: Create intent for launching the test Activity on the default display.
        val testActivityIntent = Intent(context, Activity::class.java)
        testActivityIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        // We must match the aspect ratio of the default display to prevent letterboxing or
        // pillarboxing when mirroring. Mismatched aspect ratios cause black bars to flank the
        // content, dropping the percentage of expected pixels below the verification threshold.
        val displayBounds =
            context.getSystemService(WindowManager::class.java)!!.maximumWindowMetrics.bounds

        // Step 2: Configure and create the target virtual display before launching the Activity so
        // AUTO_MIRROR receives surface buffer updates during Activity launch.
        val builder =
            VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder(
                    displayBounds.width(),
                    displayBounds.height(),
                )
                .setFlags(DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR)

        if (sensitiveContentProtectionEnabled != null) {
            val mirroringConfig =
                MirroringDisplayConfig.Builder()
                    .setSensitiveContentProtectionEnabled(sensitiveContentProtectionEnabled)
                    .build()
            builder.setMirroringDisplayConfig(mirroringConfig)
        }

        val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

        // Step 3: Launch the test Activity and populate its view hierarchy on Display 0.
        var sensitiveView: View? = null
        val activityScenario: ActivityScenario<Activity> =
            ActivityScenario.launch(testActivityIntent)
        activityScenario.use { scenario ->
            scenario.onActivity { activity ->
                val view = View(activity)
                view.setBackgroundColor(Color.RED)
                view.layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                if (contentSensitive) {
                    view.contentSensitivity = View.CONTENT_SENSITIVITY_SENSITIVE
                }
                activity.setContentView(view)
                sensitiveView = view

                // Step 4: Hide system bars (status and navigation bars) to prevent system insets
                // from obscuring the content area during screenshot verification.
                val insetsController = activity.window.insetsController
                if (insetsController != null) {
                    insetsController.systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(
                        WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
                    )
                }
            }
            scenario.onActivity { activity -> activity.window.decorView.postInvalidate() }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            val uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation()
            var matchedRatio = 0.0f
            wmState.waitForAppTransitionIdleOnDisplay(virtualDisplay.display.displayId)
            wmState.waitForAppTransitionIdleOnDisplay(Display.DEFAULT_DISPLAY)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            // Step 5: Query the on-screen location bounds of the target sensitive View.
            val windowBounds = Rect()
            scenario.onActivity { activity ->
                val targetView =
                    sensitiveView ?: activity.findViewById<View>(android.R.id.content)!!
                val locationOnScreen = IntArray(2)
                targetView.getLocationOnScreen(locationOnScreen)
                windowBounds.set(
                    locationOnScreen[0],
                    locationOnScreen[1],
                    locationOnScreen[0] + targetView.width,
                    locationOnScreen[1] + targetView.height,
                )
            }

            // Step 6: Poll for SurfaceFlinger GPU composition to deliver the rendered frame.
            PollingCheck.waitFor(5000) {
                val screenshot = uiAutomation.takeScreenshot(virtualDisplay.display.displayId)
                if (screenshot != null) {
                    try {
                        val swBitmap = screenshot.copy(Bitmap.Config.ARGB_8888, false)
                        try {
                            val currentBounds = Rect(windowBounds)
                            currentBounds.intersect(0, 0, swBitmap.width, swBitmap.height)
                            val pixelChecker = BitmapPixelChecker(expectedColor)
                            val numMatchingPixels =
                                pixelChecker.getNumMatchingPixels(swBitmap, currentBounds)
                            matchedRatio =
                                numMatchingPixels.toFloat() /
                                    (windowBounds.width() * windowBounds.height())
                            Log.i(
                                "VirtualDeviceMirroringTest",
                                "matchedRatio for color $expectedColor across $windowBounds: $matchedRatio",
                            )
                            matchedRatio >= SENSITIVE_CONTENT_THRESHOLD
                        } finally {
                            swBitmap.recycle()
                        }
                    } finally {
                        screenshot.recycle()
                    }
                } else {
                    false
                }
            }

            // Step 7: Verify that the ratio of pixels matching the expected color (Black for
            // redacted, Red for non-redacted) across the view bounds meets the verification
            // threshold (80%).
            assertThat(matchedRatio).isAtLeast(SENSITIVE_CONTENT_THRESHOLD)
        }
    }

    /**
     * Verifies that creating an AUTO_MIRROR virtual display successfully captures and maps the
     * entire primary display hierarchy.
     */
    @ApiTest(apis = ["android.hardware.display.VirtualDisplayConfig.Builder#setFlags"])
    @Test
    fun fullDisplayMirror_recordsEntireScreen() {
        assumeFalse(
            "Mirroring secondary displays is not supported for visible background users",
            userHelper.isVisibleBackgroundUser,
        )
        val testActivityIntent = Intent(context, Activity::class.java)
        ActivityScenario.launch<Activity>(testActivityIntent).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertThat(waitForStableWindowGeometry(Duration.ofSeconds(5))).isTrue()

            val virtualDisplay =
                rule.createManagedVirtualDisplayWithFlags(
                    virtualDevice,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                )!!

            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertThat(waitForStableWindowGeometry(Duration.ofSeconds(5))).isTrue()

            scenario.onActivity { activity ->
                val activityRect = Rect()
                activity.window.decorView.getGlobalVisibleRect(activityRect)
                val bounds = activity.windowManager.maximumWindowMetrics.bounds
                val displaySize = Point(bounds.width(), bounds.height())
                val mirroredSize =
                    calculateScaledMirroredActivitySize(
                        displaySize,
                        virtualDisplay,
                        Point(activityRect.width(), activityRect.height()),
                    )
                validateMirroredHierarchy(activity, virtualDisplay.display.displayId, mirroredSize)
            }
        }
    }

    /**
     * Verifies that full screen mirroring tracks dynamically if the device undergoes rotation
     * orientation changes mid-session.
     */
    @ApiTest(apis = ["android.hardware.display.VirtualDisplayConfig.Builder#setFlags"])
    @Test
    fun fullDisplayMirror_withRotation_recordsEntireScreen() {
        assumeFalse(
            "Mirroring secondary displays is not supported for visible background users",
            userHelper.isVisibleBackgroundUser,
        )
        assumeTrue("Skipping test: no rotation support", supportsRotation(context, wmState))
        val virtualDisplay =
            rule.createManagedVirtualDisplayWithFlags(
                virtualDevice,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            )!!

        val testActivityIntent = Intent(context, TestRotationActivity::class.java)

        val initialRotation = defaultDisplay.rotation
        ActivityScenario.launch<TestRotationActivity>(testActivityIntent).use { activityScenario ->
            try {
                RotationSession(wmState).use { rotationSession ->
                    rotateDeviceAndWaitForActivity(rotationSession, initialRotation)

                    activityScenario.onActivity { testActivity ->
                        val activityRect = Rect()
                        testActivity.window.decorView.getGlobalVisibleRect(activityRect)

                        val bounds = testActivity.windowManager.maximumWindowMetrics.bounds
                        val displaySize = Point(bounds.width(), bounds.height())

                        val mirroredSize =
                            calculateScaledMirroredActivitySize(
                                displaySize,
                                virtualDisplay,
                                Point(activityRect.width(), activityRect.height()),
                            )

                        validateMirroredHierarchy(
                            testActivity,
                            virtualDisplay.display.displayId,
                            mirroredSize,
                        )
                    }
                }
            } finally {
                // TODO(b/529344291): Move permission re-acquisition into VirtualDeviceRule.
                rule.acquireNecessaryPermissions()
            }
        }
    }

    /**
     * Verifies that embedding a LaunchCookie into the setup accurately constrains mirroring bounds
     * only to that targeted activity.
     */
    @ApiTest(apis = ["android.hardware.display.VirtualDisplayConfig.Builder#setTaskToMirror"])
    @Test
    fun singleAppMirror_withLaunchCookie_recordsOnlyTargetApp() {
        val launchCookie = LaunchCookie()

        val mirroringConfig = MirroringDisplayConfig.Builder().setTaskToMirror(launchCookie).build()
        val builder =
            VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                .setFlags(DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR)
                .setMirroringDisplayConfig(mirroringConfig)

        val options = ActivityOptions.makeBasic()
        options.setLaunchCookie(launchCookie)

        val activityScenario: ActivityScenario<Activity> =
            ActivityScenario.launch(
                Intent(getApplicationContext(), Activity::class.java),
                options.toBundle(),
            )
        activityScenario.use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertThat(waitForStableWindowGeometry(Duration.ofSeconds(5))).isTrue()

            var virtualDisplay: VirtualDisplay? = null
            scenario.onActivity { activity ->
                virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)
            }
            assertThat(virtualDisplay).isNotNull()

            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertThat(waitForStableWindowGeometry(Duration.ofSeconds(5))).isTrue()

            scenario.onActivity { activity ->
                try {
                    val mirroredSize = calculateTaskMirroredActivitySize(activity, virtualDisplay!!)
                    validateMirroredHierarchy(
                        activity,
                        virtualDisplay!!.display.displayId,
                        mirroredSize,
                    )
                } catch (e: Exception) {
                    throw RuntimeException(e)
                }
            }
        }
    }

    /**
     * Verifies that launching an activity with a mismatched launch cookie does not result in it
     * being mirrored to the virtual display, ensuring strict isolation.
     */
    @ApiTest(apis = ["android.hardware.display.VirtualDisplayConfig.Builder#setTaskToMirror"])
    @Test
    fun singleAppMirror_mismatchedLaunchCookie_isNotMirrored() {
        val launchCookieA = LaunchCookie()
        val launchCookieB = LaunchCookie()

        val mirroringConfig =
            MirroringDisplayConfig.Builder().setTaskToMirror(launchCookieA).build()
        val builder =
            VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                .setFlags(DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR)
                .setMirroringDisplayConfig(mirroringConfig)

        val optionsA = ActivityOptions.makeBasic()
        optionsA.setLaunchCookie(launchCookieA)

        val optionsB = ActivityOptions.makeBasic()
        optionsB.setLaunchCookie(launchCookieB)

        // Launch Activity B (mismatched cookie) using ActivityScenario to monitor and validate it.
        ActivityScenario.launch<TestRotationActivity>(
                Intent(getApplicationContext(), TestRotationActivity::class.java),
                optionsB.toBundle(),
            )
            .use { scenarioB ->
                // Capture the Activity B instance and its layout bounds on the main thread
                lateinit var activityB: TestRotationActivity
                scenarioB.onActivity { activity -> activityB = activity }

                // Launch Activity A (matched cookie) using raw context.startActivity.
                // We force it into a separate task stack using FLAG_ACTIVITY_MULTIPLE_TASK
                // to prevent it from merging with Activity B's task stack!
                val intentA = Intent(context, Activity::class.java)
                val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                intentA.addFlags(flags)
                context.startActivity(intentA, optionsA.toBundle())

                // Execute verification on test worker thread to avoid blocking the main thread!
                val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!
                assertThat(virtualDisplay).isNotNull()

                val mirroredSize = calculateTaskMirroredActivitySize(activityB, virtualDisplay)

                // Assert that validating the mirrored hierarchy for Activity B throws an
                // AssertionError, proving that the activity with the mismatched cookie was NOT
                // mirrored onto the display!
                assertThrows(AssertionError::class.java) {
                    validateMirroredHierarchy(
                        activityB,
                        virtualDisplay.display.displayId,
                        mirroredSize,
                    )
                }
            }
    }

    // TODO(b/521868336): Move this test to the input framework for unified event verification.
    @Test
    fun singleAppMirror_touchscreenInputRedirection_replacesCoordinatesAndRedirects() {
        val launchCookie = LaunchCookie()

        val builder =
            VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                .setMirroringDisplayConfig(
                    MirroringDisplayConfig.Builder().setTaskToMirror(launchCookie).build()
                )
                .setFlags(
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR or
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                )

        val options = ActivityOptions.makeBasic()
        options.setLaunchCookie(launchCookie)

        val intent =
            Intent(context, Activity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

        val events = LinkedBlockingQueue<MotionEvent>()

        ActivityScenario.launch<Activity>(intent, options.toBundle()).use { activityScenario ->
            activityScenario.onActivity { activity ->
                // Set up touch listener on the activity's decor view
                activity.window.decorView.setOnTouchListener { _, event ->
                    Log.d(
                        TAG,
                        "singleAppMirror touchscreen setOnTouchListener received event: $event",
                    )
                    events.add(MotionEvent.obtain(event))
                    true
                }
            }

            // Create virtual display (triggers single-app mirroring)
            val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

            // Create virtual touchscreen associated with the virtual display
            val touchscreenConfig =
                VirtualTouchscreenConfig.Builder(
                        VirtualDeviceRule.DEFAULT_VIRTUAL_DISPLAY_WIDTH,
                        VirtualDeviceRule.DEFAULT_VIRTUAL_DISPLAY_HEIGHT,
                    )
                    .setAssociatedDisplayId(virtualDisplay.display.displayId)
                    .setInputDeviceName("VirtualTouchscreen_SingleApp_Input")
                    .build()
            val touchscreen = virtualDevice.createVirtualTouchscreen(touchscreenConfig)

            // Stage 1: Wait for WMS mirroring projection to establish on the virtual display.
            val mirrored =
                waitForWindowInfo(
                    { true },
                    Duration.ofSeconds(5),
                    {
                        var token: IBinder? = null
                        activityScenario.onActivity { activity ->
                            token = activity.window.decorView.windowToken
                        }
                        token!!
                    },
                    virtualDisplay.display.displayId,
                )
            assertThat(mirrored).isTrue()

            // Stage 2: Synchronize window bounds changes down to the InputDispatcher routing
            // tables.
            InstrumentationRegistry.getInstrumentation().uiAutomation.syncInputTransactions()

            // Stage 3: Wait for the main thread activity view layout pass to stabilize on Display
            // 0.
            assertThat(waitForStableWindowGeometry(Duration.ofSeconds(5))).isTrue()
            val center = getMirroredWindowCenter(virtualDisplay, activityScenario)

            // Inject DOWN event at center
            touchscreen.sendTouchEvent(
                VirtualTouchEvent.Builder()
                    .setAction(VirtualTouchEvent.ACTION_DOWN)
                    .setPointerId(1)
                    .setX(center.x)
                    .setY(center.y)
                    .setPressure(255f)
                    .setToolType(VirtualTouchEvent.TOOL_TYPE_FINGER)
                    .build()
            )

            // Inject UP event at center
            touchscreen.sendTouchEvent(
                VirtualTouchEvent.Builder()
                    .setAction(VirtualTouchEvent.ACTION_UP)
                    .setPointerId(1)
                    .setX(center.x)
                    .setY(center.y)
                    .setToolType(VirtualTouchEvent.TOOL_TYPE_FINGER)
                    .build()
            )

            // Verify DOWN event received
            val downEvent = events.poll(5, TimeUnit.SECONDS)
            assertThat(downEvent).isNotNull()
            assertThat(downEvent!!.action).isEqualTo(MotionEvent.ACTION_DOWN)

            // Verify UP event received
            val upEvent = events.poll(5, TimeUnit.SECONDS)
            assertThat(upEvent).isNotNull()
            assertThat(upEvent!!.action).isEqualTo(MotionEvent.ACTION_UP)
        }
    }

    // TODO(b/521868336): Move this test to the input framework for unified event verification.
    @Test
    fun mirroring_nonPointerInputDevice_redirectsToMirroredDisplay() {
        val launchCookie = LaunchCookie()
        val testActivityIntent =
            Intent(context, Activity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val options = ActivityOptions.makeBasic()
        options.setLaunchCookie(launchCookie)

        val keyEvents = LinkedBlockingQueue<KeyEvent>()
        ActivityScenario.launch<Activity>(testActivityIntent, options.toBundle()).use { scenario ->
            scenario.onActivity { activity ->
                val originalCallback = activity.window.callback
                activity.window.callback =
                    object : Window.Callback by originalCallback {
                        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                            keyEvents.add(event)
                            return originalCallback.dispatchKeyEvent(event)
                        }
                    }
                activity.window.decorView.setOnKeyListener { _, _, event ->
                    keyEvents.add(event)
                    true
                }
            }

            val builder =
                VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                    .setMirroringDisplayConfig(
                        MirroringDisplayConfig.Builder().setTaskToMirror(launchCookie).build()
                    )
                    .setFlags(
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR or
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                    )
            val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

            val keyboard =
                virtualDevice.createVirtualKeyboard(
                    VirtualKeyboardConfig.Builder()
                        .setAssociatedDisplayId(virtualDisplay.display.displayId)
                        .setVendorId(1)
                        .setProductId(1)
                        .setInputDeviceName("TestKeyboard")
                        .setLanguageTag(VirtualKeyboardConfig.DEFAULT_LANGUAGE_TAG)
                        .setLayoutType(VirtualKeyboardConfig.DEFAULT_LAYOUT_TYPE)
                        .build()
                )
            assertThat(keyboard).isNotNull()

            assertThat(waitForStableWindowGeometry(Duration.ofSeconds(5))).isTrue()
            InstrumentationRegistry.getInstrumentation().uiAutomation.syncInputTransactions()
            scenario.onActivity { activity ->
                activity.window.decorView.isFocusable = true
                activity.window.decorView.isFocusableInTouchMode = true
                activity.window.decorView.requestFocus()
            }

            keyboard.sendKeyEvent(
                VirtualKeyEvent.Builder()
                    .setKeyCode(KeyEvent.KEYCODE_A)
                    .setAction(VirtualKeyEvent.ACTION_DOWN)
                    .build()
            )

            val receivedEvent = keyEvents.poll(5, TimeUnit.SECONDS)
            assertThat(receivedEvent).isNotNull()
            assertThat(receivedEvent!!.keyCode).isEqualTo(KeyEvent.KEYCODE_A)
            assertThat(receivedEvent.action).isEqualTo(KeyEvent.ACTION_DOWN)
        }
    }

    // TODO(b/521868336): Move this test to the input framework for unified event verification.
    @Test
    fun mirroring_pointerInputDevice_remainsOnVirtualDisplay() {
        val launchCookie = LaunchCookie()
        val testActivityIntent =
            Intent(context, Activity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val options = ActivityOptions.makeBasic()
        options.setLaunchCookie(launchCookie)

        val motionEvents = LinkedBlockingQueue<MotionEvent>()
        ActivityScenario.launch<Activity>(testActivityIntent, options.toBundle()).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.decorView.setOnTouchListener { _, event ->
                    motionEvents.add(event)
                    true
                }
            }

            val builder =
                VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                    .setMirroringDisplayConfig(
                        MirroringDisplayConfig.Builder().setTaskToMirror(launchCookie).build()
                    )
                    .setFlags(
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR or
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                    )
            val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

            val mouse =
                virtualDevice.createVirtualMouse(
                    VirtualMouseConfig.Builder()
                        .setAssociatedDisplayId(virtualDisplay.display.displayId)
                        .setVendorId(1)
                        .setProductId(1)
                        .setInputDeviceName("TestMouse")
                        .build()
                )
            assertThat(mouse).isNotNull()

            // Stage 1: Wait for WMS mirroring projection to establish on the virtual display.
            val mirrored =
                waitForWindowInfo(
                    { true },
                    Duration.ofSeconds(5),
                    {
                        var token: IBinder? = null
                        scenario.onActivity { activity ->
                            token = activity.window.decorView.windowToken
                        }
                        token!!
                    },
                    virtualDisplay.display.displayId,
                )
            assertThat(mirrored).isTrue()

            // Stage 2: Synchronize window bounds changes down to the InputDispatcher routing
            // tables.
            InstrumentationRegistry.getInstrumentation().uiAutomation.syncInputTransactions()

            // Stage 3: Wait for the main thread activity view layout pass to stabilize on Display
            // 0.
            assertThat(waitForStableWindowGeometry(Duration.ofSeconds(5))).isTrue()
            motionEvents.clear()

            // Mouse pointer events depend on absolute spatial targeting coordinates. Since
            // the mirrored window is scaled, we query its dynamic center coordinates and
            // inject a relative movement event to align the mouse cursor over it.
            val center = getMirroredWindowCenter(virtualDisplay, scenario)
            val currentPos = mouse.cursorPosition
            val dx = center.x - currentPos.x
            val dy = center.y - currentPos.y
            if (dx != 0f || dy != 0f) {
                mouse.sendRelativeEvent(
                    VirtualMouseRelativeEvent.Builder().setRelativeX(dx).setRelativeY(dy).build()
                )
            }

            mouse.sendButtonEvent(
                VirtualMouseButtonEvent.Builder()
                    .setAction(VirtualMouseButtonEvent.ACTION_BUTTON_PRESS)
                    .setButtonCode(VirtualMouseButtonEvent.BUTTON_PRIMARY)
                    .build()
            )
            mouse.sendButtonEvent(
                VirtualMouseButtonEvent.Builder()
                    .setAction(VirtualMouseButtonEvent.ACTION_BUTTON_RELEASE)
                    .setButtonCode(VirtualMouseButtonEvent.BUTTON_PRIMARY)
                    .build()
            )

            // Pointer devices rely on spatial display coordinates and must remain targeted to the
            // virtual display
            val receivedEvent = motionEvents.poll(5, TimeUnit.SECONDS)
            assertThat(receivedEvent).isNotNull()
            assertThat(receivedEvent!!.displayId).isEqualTo(virtualDisplay.display.displayId)
        }
    }

    /**
     * Verifies that virtual input device redirection state transitions correctly toggle as display
     * mirroring is started, suspended, and resumed.
     *
     * Note: A single VirtualKeyboard is kept active across the transitions to verify that the
     * system server dynamically re-associates the existing input device's display routing when the
     * mirroring state changes.
     */
    // TODO(b/521868336): Move this test to the input framework for unified event verification.
    @Test
    fun mirroring_inputRedirection_stateTransitions() {
        val launchCookie = LaunchCookie()
        val activityAIntent =
            Intent(context, Activity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            }
        val optionsA = ActivityOptions.makeBasic()
        optionsA.setLaunchCookie(launchCookie)

        val keyEventsA = LinkedBlockingQueue<KeyEvent>()
        lateinit var activityA: Activity

        ActivityScenario.launch<Activity>(activityAIntent, optionsA.toBundle()).use { scenarioA ->
            scenarioA.onActivity { activity ->
                activityA = activity
                val originalCallback = activity.window.callback
                activity.window.callback =
                    object : Window.Callback by originalCallback {
                        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                            keyEventsA.add(event)
                            return originalCallback.dispatchKeyEvent(event)
                        }
                    }
            }

            val builder =
                VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                    .setMirroringDisplayConfig(
                        MirroringDisplayConfig.Builder().setTaskToMirror(launchCookie).build()
                    )
                    .setFlags(
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR or
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                    )
            val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!
            val displayId = virtualDisplay.display.displayId

            assertThat(waitForStableWindowGeometry(Duration.ofSeconds(5))).isTrue()
            InstrumentationRegistry.getInstrumentation().uiAutomation.syncInputTransactions()

            // Create a single VirtualKeyboard that will remain active throughout the test
            val keyboard =
                virtualDevice.createVirtualKeyboard(
                    VirtualKeyboardConfig.Builder()
                        .setAssociatedDisplayId(displayId)
                        .setInputDeviceName("TransitionKeyboard")
                        .build()
                )

            // Phase 1: Mirroring is active. Keyboard events should be redirected to Activity A on
            // default display.
            keyEventsA.clear()
            keyboard.sendKeyEvent(
                VirtualKeyEvent.Builder()
                    .setKeyCode(KeyEvent.KEYCODE_A)
                    .setAction(VirtualKeyEvent.ACTION_DOWN)
                    .build()
            )
            keyboard.sendKeyEvent(
                VirtualKeyEvent.Builder()
                    .setKeyCode(KeyEvent.KEYCODE_A)
                    .setAction(VirtualKeyEvent.ACTION_UP)
                    .build()
            )
            val downEventA = keyEventsA.poll(5, TimeUnit.SECONDS)
            assertThat(downEventA).isNotNull()
            assertThat(downEventA!!.keyCode).isEqualTo(KeyEvent.KEYCODE_A)

            // Phase 2: Launch Activity B on the virtual display. This suspends mirroring.
            // Keyboard events should now land on Activity B (not redirected to Activity A).
            keyEventsA.clear()
            val intentB =
                Intent(context, TestRotationActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                }
            val optionsB = ActivityOptions.makeBasic()
            optionsB.setLaunchDisplayId(displayId)

            val keyEventsB = LinkedBlockingQueue<KeyEvent>()
            ActivityScenario.launch<TestRotationActivity>(intentB, optionsB.toBundle()).use {
                scenarioB ->
                scenarioB.onActivity { activityB ->
                    val originalCallback = activityB.window.callback
                    activityB.window.callback =
                        object : Window.Callback by originalCallback {
                            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                                keyEventsB.add(event)
                                return originalCallback.dispatchKeyEvent(event)
                            }
                        }
                }

                assertThat(waitForStableWindowGeometry(Duration.ofSeconds(5))).isTrue()
                InstrumentationRegistry.getInstrumentation().uiAutomation.syncInputTransactions()

                keyEventsB.clear()
                keyboard.sendKeyEvent(
                    VirtualKeyEvent.Builder()
                        .setKeyCode(KeyEvent.KEYCODE_B)
                        .setAction(VirtualKeyEvent.ACTION_DOWN)
                        .build()
                )
                keyboard.sendKeyEvent(
                    VirtualKeyEvent.Builder()
                        .setKeyCode(KeyEvent.KEYCODE_B)
                        .setAction(VirtualKeyEvent.ACTION_UP)
                        .build()
                )

                // Key events should land on Activity B
                val downEventB = keyEventsB.poll(5, TimeUnit.SECONDS)
                assertThat(downEventB).isNotNull()
                assertThat(downEventB!!.keyCode).isEqualTo(KeyEvent.KEYCODE_B)
                assertThat(downEventB.action).isEqualTo(KeyEvent.ACTION_DOWN)
                val upEventB = keyEventsB.poll(5, TimeUnit.SECONDS)
                assertThat(upEventB).isNotNull()
                assertThat(upEventB!!.keyCode).isEqualTo(KeyEvent.KEYCODE_B)
                assertThat(upEventB.action).isEqualTo(KeyEvent.ACTION_UP)

                // Verify KEYCODE_B (sent in Phase 2) did NOT land on Activity A
                val leakedEventA = keyEventsA.poll(500, TimeUnit.MILLISECONDS)
                if (leakedEventA != null) {
                    assertThat(leakedEventA.keyCode).isNotEqualTo(KeyEvent.KEYCODE_B)
                }
            }

            // Phase 3: Activity B has closed (exiting scenarioB.use block).
            // Tap on Activity A on Display 0 so it reclaims top input focus from secondary display.
            tapOnWindowCenter(
                InstrumentationRegistry.getInstrumentation(),
                { activityA.window.decorView.windowToken },
                null,
            )
            InstrumentationRegistry.getInstrumentation().uiAutomation.syncInputTransactions()

            keyEventsA.clear()
            keyboard.sendKeyEvent(
                VirtualKeyEvent.Builder()
                    .setKeyCode(KeyEvent.KEYCODE_C)
                    .setAction(VirtualKeyEvent.ACTION_DOWN)
                    .build()
            )
            keyboard.sendKeyEvent(
                VirtualKeyEvent.Builder()
                    .setKeyCode(KeyEvent.KEYCODE_C)
                    .setAction(VirtualKeyEvent.ACTION_UP)
                    .build()
            )
            val downEventC = keyEventsA.poll(5, TimeUnit.SECONDS)
            assertThat(downEventC).isNotNull()
            assertThat(downEventC!!.keyCode).isEqualTo(KeyEvent.KEYCODE_C)

            keyboard.close()
        }
    }

    /**
     * Verifies that transferring mirrored tasks physically moves the activity to the virtual
     * display.
     */
    @ApiTest(
        apis =
            [
                "android.companion.virtual.VirtualDeviceManager.VirtualDevice#transferMirroredTasksToVirtualDisplay"
            ]
    )
    @Test
    fun transferMirroredTasksToVirtualDisplay_primaryToVirtual_movesActivity() {
        val launchCookie = LaunchCookie()
        launchActivityWithCookie<Activity>(launchCookie) { _, activityComponent, testActivity ->
            val mirroringConfig =
                MirroringDisplayConfig.Builder().setTaskToMirror(launchCookie).build()
            val builder =
                VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                    .setFlags(
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR or
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                    )
                    .setMirroringDisplayConfig(mirroringConfig)

            val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!
            rule.assumeActivityLaunchSupported(virtualDisplay.display.displayId)

            // Verify activity is initially on the default display, but mirrored.
            assertActivityOnDisplay(activityComponent, userHelper.mainDisplayId)

            val mirrored =
                waitForWindowInfo(
                    { true },
                    Duration.ofSeconds(5),
                    { testActivity.window.decorView.windowToken },
                    virtualDisplay.display.displayId,
                )
            assertWithMessage("Activity should be mirrored to Virtual Display")
                .that(mirrored)
                .isTrue()

            // Transfer the mirrored task to the virtual display (takeover).
            virtualDevice.transferMirroredTasksToVirtualDisplay(virtualDisplay.display.displayId)

            // Verify activity has physically moved to the virtual display.
            wmState.waitForActivityState(activityComponent, "RESUMED")
            assertActivityOnDisplay(activityComponent, virtualDisplay.display.displayId)
        }
    }

    /**
     * Verifies that transferring tasks from a virtual display to the primary display moves the
     * activity.
     */
    @ApiTest(
        apis =
            [
                "android.companion.virtual.VirtualDeviceManager.VirtualDevice#transferTasksFromVirtualDisplay"
            ]
    )
    @Test
    fun transferTasksFromVirtualDisplay_virtualToPrimary_movesActivity() {
        val builder =
            VirtualDeviceRule.createTrustedVirtualDisplayConfigBuilder()
                .setFlags(
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                )

        val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

        val activity = rule.startActivityOnDisplaySync(virtualDisplay, Activity::class.java)
        val activityComponent = activity.componentName

        virtualDevice.transferTasksFromVirtualDisplay(
            virtualDisplay.display.displayId,
            userHelper.mainDisplayId,
        )

        assertActivityOnDisplay(activityComponent, userHelper.mainDisplayId)
    }

    /**
     * Verifies that transferring mirrored tasks to an untrusted display throws a SecurityException.
     */
    @ApiTest(
        apis =
            [
                "android.companion.virtual.VirtualDeviceManager.VirtualDevice#transferMirroredTasksToVirtualDisplay"
            ]
    )
    @Test
    fun transferMirroredTasksToVirtualDisplay_untrustedDisplay_throwsException() {
        val launchCookie = LaunchCookie()
        launchActivityWithCookie<Activity>(launchCookie) { _, _, _ ->
            val mirroringConfig =
                MirroringDisplayConfig.Builder().setTaskToMirror(launchCookie).build()
            val builder =
                VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                    .setFlags(DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR)
                    .setMirroringDisplayConfig(mirroringConfig)

            val secondVirtualDevice = rule.createManagedVirtualDevice()
            val virtualDisplay = rule.createManagedVirtualDisplay(secondVirtualDevice, builder)!!

            assertThrows(SecurityException::class.java) {
                virtualDevice.transferMirroredTasksToVirtualDisplay(
                    virtualDisplay.display.displayId
                )
            }
        }
    }

    /**
     * Verifies that transferring mirrored tasks to a non-auto-mirror display throws an
     * IllegalArgumentException.
     */
    @ApiTest(
        apis =
            [
                "android.companion.virtual.VirtualDeviceManager.VirtualDevice#transferMirroredTasksToVirtualDisplay"
            ]
    )
    @Test
    fun transferMirroredTasksToVirtualDisplay_nonAutoMirrorDisplay_throwsException() {
        val builder = VirtualDeviceRule.createTrustedVirtualDisplayConfigBuilder()
        val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

        assertThrows(IllegalArgumentException::class.java) {
            virtualDevice.transferMirroredTasksToVirtualDisplay(virtualDisplay.display.displayId)
        }
    }

    /**
     * Verifies that transferring mirrored tasks to a display not configured for single-app
     * mirroring throws an IllegalArgumentException.
     */
    @ApiTest(
        apis =
            [
                "android.companion.virtual.VirtualDeviceManager.VirtualDevice#transferMirroredTasksToVirtualDisplay"
            ]
    )
    @Test
    fun transferMirroredTasksToVirtualDisplay_nonSingleAppDisplay_throwsException() {
        val builder =
            VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                .setFlags(
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR or
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                )

        val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!
        rule.assumeActivityLaunchSupported(virtualDisplay.display.displayId)

        assertThrows(IllegalArgumentException::class.java) {
            virtualDevice.transferMirroredTasksToVirtualDisplay(virtualDisplay.display.displayId)
        }
    }

    /**
     * Verifies that calling transferTasksFromVirtualDisplay with identical source and destination
     * displays returns early as a no-op without throwing an exception.
     */
    @ApiTest(
        apis =
            [
                "android.companion.virtual.VirtualDeviceManager.VirtualDevice#transferTasksFromVirtualDisplay"
            ]
    )
    @Test
    fun transferTasksFromVirtualDisplay_sameDisplay_returnsEarly() {
        val builder = VirtualDeviceRule.createTrustedVirtualDisplayConfigBuilder()
        val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

        // Calling with identical source and destination display ID should return early gracefully
        virtualDevice.transferTasksFromVirtualDisplay(
            virtualDisplay.display.displayId,
            virtualDisplay.display.displayId,
        )
    }

    /** Verifies that calling transferTasksFromVirtualDisplay to DEFAULT_DISPLAY succeeds. */
    @ApiTest(
        apis =
            [
                "android.companion.virtual.VirtualDeviceManager.VirtualDevice#transferTasksFromVirtualDisplay"
            ]
    )
    @Test
    fun transferTasksFromVirtualDisplay_toDefaultDisplay_succeeds() {
        val builder = VirtualDeviceRule.createTrustedVirtualDisplayConfigBuilder()
        val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!

        virtualDevice.transferTasksFromVirtualDisplay(
            virtualDisplay.display.displayId,
            Display.DEFAULT_DISPLAY,
        )
    }

    /**
     * Verifies that calling transferTasksFromVirtualDisplay to an unowned display throws
     * SecurityException.
     */
    @ApiTest(
        apis =
            [
                "android.companion.virtual.VirtualDeviceManager.VirtualDevice#transferTasksFromVirtualDisplay"
            ]
    )
    @Test
    fun transferTasksFromVirtualDisplay_toUnownedDisplay_throws() {
        val builder = VirtualDeviceRule.createTrustedVirtualDisplayConfigBuilder()
        val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!
        val otherDevice = rule.createManagedVirtualDevice()
        val otherDisplay = rule.createManagedVirtualDisplay(otherDevice)!!
        val unownedDisplayId = otherDisplay.display.displayId

        rule.startActivityOnDisplaySync(virtualDisplay, TestRotationActivity::class.java)
        assertThrows(SecurityException::class.java) {
            virtualDevice.transferTasksFromVirtualDisplay(
                virtualDisplay.display.displayId,
                unownedDisplayId,
            )
        }
    }

    /**
     * Verifies that calling transferMirroredTasksToVirtualDisplay on an unowned display without
     * MANAGE_ACTIVITY_TASKS permission throws SecurityException.
     */
    @ApiTest(
        apis =
            [
                "android.companion.virtual.VirtualDeviceManager.VirtualDevice#transferMirroredTasksToVirtualDisplay"
            ]
    )
    @Test
    fun transferMirroredTasksToVirtualDisplay_unownedDisplay_throws() {
        val unownedDisplayId = 9999

        assertThrows(SecurityException::class.java) {
            virtualDevice.transferMirroredTasksToVirtualDisplay(unownedDisplayId)
        }
    }

    @ApiTest(
        apis = ["android.hardware.display.VirtualDisplayConfig.Builder#setMirroringDisplayConfig"]
    )
    @Test
    fun createVirtualDisplay_taskToMirrorWithoutAutoMirrorFlag_throwsIllegalArgumentException() {
        val mirroringConfig =
            MirroringDisplayConfig.Builder().setTaskToMirror(LaunchCookie()).build()
        val builder =
            VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                .setMirroringDisplayConfig(mirroringConfig)

        assertThrows(IllegalArgumentException::class.java) {
            rule.createManagedVirtualDisplay(virtualDevice, builder)
        }
    }

    @ApiTest(
        apis = ["android.hardware.display.VirtualDisplayConfig.Builder#setMirroringDisplayConfig"]
    )
    @Test
    fun createVirtualDisplay_sensitiveContentProtectionWithoutAutoMirrorFlag_throwsIllegalArgumentException() {
        val mirroringConfig =
            MirroringDisplayConfig.Builder().setSensitiveContentProtectionEnabled(true).build()
        val builder =
            VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                .setMirroringDisplayConfig(mirroringConfig)

        assertThrows(IllegalArgumentException::class.java) {
            rule.createManagedVirtualDisplay(virtualDevice, builder)
        }
    }

    @ApiTest(
        apis = ["android.hardware.display.VirtualDisplayConfig.Builder#setMirroringDisplayConfig"]
    )
    @Test
    fun createVirtualDisplay_captureLayersBelowWithoutAutoMirrorFlag_throwsIllegalArgumentException() {
        val testActivityIntent = Intent(context, Activity::class.java)
        ActivityScenario.launch<Activity>(testActivityIntent).use { scenario ->
            var overlayView: View? = null
            scenario.onActivity { activity ->
                overlayView = View(activity)
                val wm = activity.getSystemService(WindowManager::class.java)
                val params =
                    WindowManager.LayoutParams(
                        100,
                        100,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT,
                    )
                wm.addView(overlayView, params)
            }

            assertThat(waitForWindowVisible(overlayView!!)).isTrue()

            val mirroringConfig =
                MirroringDisplayConfig.Builder()
                    .setCaptureLayersBelow(overlayView!!.windowId)
                    .build()
            val builder =
                VirtualDeviceRule.createDefaultVirtualDisplayConfigBuilder()
                    .setMirroringDisplayConfig(mirroringConfig)

            assertThrows(IllegalArgumentException::class.java) {
                rule.createManagedVirtualDisplay(virtualDevice, builder)
            }
        }
    }

    /**
     * Asserts that the specified activity is present on the given display.
     *
     * <p>Primary (`DEFAULT_DISPLAY`) vs. secondary displays require distinct verification logic:
     * - On `DEFAULT_DISPLAY`, reparented activities gain top system focus, so we poll for and
     *   assert top activity/app focus (`assertFocusedActivityOnDisplay`).
     * - On secondary virtual displays, activities reside on the display stack hierarchy but do not
     *   necessarily hold top system input focus, so we poll for display stack membership
     *   (`hasActivityInDisplay`).
     *
     * <p>Because WindowManagerService (WMS) display reparenting transitions are asynchronous, we
     * use polling loops (`waitForWithAmState`) before final assertions to eliminate timing
     * flakiness.
     */
    private fun assertActivityOnDisplay(activityComponent: ComponentName, displayId: Int) {
        if (displayId == userHelper.mainDisplayId) {
            // Activities reparented to DEFAULT_DISPLAY gain top system focus. Poll until both
            // focused activity and application on DEFAULT_DISPLAY update to the target component.
            wmState.waitForWithAmState(
                {
                    wmState.getFocusedActivityOnDisplay(displayId) ==
                        activityComponent.flattenToShortString() &&
                        wmState.getFocusedAppOnDisplay(displayId) ==
                            activityComponent.flattenToShortString()
                },
                "Waiting for activity $activityComponent to reparent to display $displayId",
            )
            wmState.computeState()
            wmState.assertFocusedActivityOnDisplay(
                "Activity should be on display $displayId",
                activityComponent,
                displayId,
            )
        } else {
            // Activities on secondary virtual displays reside on the display hierarchy but do not
            // necessarily steal top system focus. Poll for stack membership instead.
            wmState.waitForWithAmState(
                { wmState.hasActivityInDisplay(displayId, activityComponent) },
                "Waiting for activity $activityComponent to be on display $displayId",
            )
            wmState.computeState()
            assertThat(wmState.hasActivityInDisplay(displayId, activityComponent)).isTrue()
        }
    }

    private fun rotateDeviceAndWaitForActivity(
        rotationSession: RotationSession,
        initialRotation: Int,
    ) {
        rotationSession.set((initialRotation + 1) % (ROTATION_270 + 1), true)
        waitForStableWindowGeometry(Duration.ofMillis(TIMEOUT_MS.toLong()))
    }

    private inline fun <reified T : Activity> launchActivityWithCookie(
        launchCookie: LaunchCookie,
        crossinline block: (ActivityScenario<T>, ComponentName, T) -> Unit,
    ) {
        val options = ActivityOptions.makeBasic().apply { setLaunchCookie(launchCookie) }
        val intent =
            Intent(getApplicationContext(), T::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        ActivityScenario.launch<T>(intent, options.toBundle()).use { scenario ->
            lateinit var componentName: ComponentName
            lateinit var activityInstance: T
            scenario.onActivity { activity ->
                componentName = activity.componentName
                activityInstance = activity
            }
            waitForStableWindowGeometry(Duration.ofMillis(TIMEOUT_MS.toLong()))
            block(scenario, componentName, activityInstance)
        }
    }

    class TestRotationActivity : Activity()

    /**
     * Resolves the center coordinates of the mirrored activity window surface on the virtual
     * display directly from WindowManagerService WindowInfo bounds.
     */
    private fun getMirroredWindowCenter(
        virtualDisplay: VirtualDisplay,
        activityScenario: ActivityScenario<*>,
    ): PointF {
        val center = PointF()
        var windowToken: IBinder? = null
        activityScenario.onActivity { activity ->
            windowToken = activity.window.decorView.windowToken
        }
        checkNotNull(windowToken) { "Window token is null" }

        val bounds = Rect()
        val found =
            waitForWindowInfo(
                { windowInfo ->
                    bounds.set(windowInfo.bounds)
                    !bounds.isEmpty
                },
                Duration.ofSeconds(5),
                { windowToken!! },
                virtualDisplay.display.displayId,
            )
        check(found && !bounds.isEmpty) {
            "Failed to resolve WindowInfo bounds for mirrored activity"
        }
        center.set(bounds.exactCenterX(), bounds.exactCenterY())
        Log.d(
            TAG,
            "getMirroredWindowCenter resolved bounds=$bounds, center=$center for display=${virtualDisplay.display.displayId}",
        )
        return center
    }

    companion object {
        private const val TAG = "VirtualDeviceMirroringTest"
        private const val TIMEOUT_MS = 1000
    }
}
