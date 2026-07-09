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
import android.content.Context
import android.content.Intent
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplayConfig
import android.hardware.display.VirtualDisplayConfig.MirroringDisplayConfig
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.RequiresFlagsEnabled
import android.server.wm.CtsWindowInfoUtils.waitForStableWindowGeometry
import android.server.wm.RotationSession
import android.server.wm.WindowManagerStateHelper
import android.view.Display
import android.view.Surface.ROTATION_270
import android.virtualdevice.cts.common.MirroringHierarchyValidator.calculateScaledMirroredActivitySize
import android.virtualdevice.cts.common.MirroringHierarchyValidator.getContainerSizeFromActivity
import android.virtualdevice.cts.common.MirroringHierarchyValidator.supportsRotation
import android.virtualdevice.cts.common.MirroringHierarchyValidator.validateMirroredHierarchy
import android.virtualdevice.cts.common.VirtualDeviceRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import org.junit.Assert.assertThrows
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
    }

    /**
     * Verifies that creating an AUTO_MIRROR virtual display successfully captures and maps the
     * entire primary display hierarchy.
     */
    @ApiTest(apis = ["android.hardware.display.VirtualDisplayConfig.Builder#setFlags"])
    @Test
    fun fullDisplayMirror_recordsEntireScreen() {
        val testActivityIntent = Intent(context, Activity::class.java)
        val virtualDisplay =
            rule.createManagedVirtualDisplayWithFlags(
                virtualDevice,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            )!!

        ActivityScenario.launch<Activity>(testActivityIntent).use { activityScenario ->
            activityScenario.onActivity { activity ->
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

        val mirroringConfig = MirroringDisplayConfig.Builder()
                .setTaskToMirror(launchCookie)
                .build()
        val builder =
            VirtualDisplayConfig.Builder(
                    "VirtualDisplay_SingleApp_Mirror",
                    VirtualDeviceRule.DEFAULT_VIRTUAL_DISPLAY_WIDTH,
                    VirtualDeviceRule.DEFAULT_VIRTUAL_DISPLAY_HEIGHT,
                    VirtualDeviceRule.DEFAULT_VIRTUAL_DISPLAY_DPI,
                )
                .setFlags(DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR)
                .setMirroringDisplayConfig(mirroringConfig)

        val options = ActivityOptions.makeBasic()
        options.setLaunchCookie(launchCookie)

        ActivityScenario.launch<Activity>(
                Intent(getApplicationContext(), Activity::class.java),
                options.toBundle(),
            )
            .use { activityScenario ->
                activityScenario.onActivity { activity ->
                    val virtualDisplay = rule.createManagedVirtualDisplay(virtualDevice, builder)!!
                    assertThat(virtualDisplay).isNotNull()

                    val activityRect = Rect()
                    activity.window.decorView.getGlobalVisibleRect(activityRect)

                    val containerBounds = getContainerSizeFromActivity(activity)

                    try {
                        val mirroredSize =
                            calculateScaledMirroredActivitySize(
                                containerBounds,
                                virtualDisplay,
                                Point(activityRect.width(), activityRect.height()),
                            )
                        validateMirroredHierarchy(
                            activity,
                            virtualDisplay.display.displayId,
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

        val mirroringConfig = MirroringDisplayConfig.Builder()
                .setTaskToMirror(launchCookieA)
                .build()
        val builder =
            VirtualDisplayConfig.Builder(
                    "VirtualDisplay_SingleApp_Mirror_Mismatched",
                    VirtualDeviceRule.DEFAULT_VIRTUAL_DISPLAY_WIDTH,
                    VirtualDeviceRule.DEFAULT_VIRTUAL_DISPLAY_HEIGHT,
                    VirtualDeviceRule.DEFAULT_VIRTUAL_DISPLAY_DPI,
                )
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
                val activityRect = Rect()
                val containerBounds = Point()
                scenarioB.onActivity { activity ->
                    activityB = activity
                    activity.window.decorView.getGlobalVisibleRect(activityRect)
                    val containerSize = getContainerSizeFromActivity(activity)
                    containerBounds.set(containerSize.x, containerSize.y)
                }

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

                val mirroredSize =
                    calculateScaledMirroredActivitySize(
                        containerBounds,
                        virtualDisplay,
                        Point(activityRect.width(), activityRect.height()),
                    )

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

    private fun rotateDeviceAndWaitForActivity(
        rotationSession: RotationSession,
        initialRotation: Int,
    ) {
        rotationSession.set((initialRotation + 1) % (ROTATION_270 + 1), true)
        waitForStableWindowGeometry(Duration.ofMillis(TIMEOUT_MS.toLong()))
    }

    class TestRotationActivity : Activity()

    companion object {
        private const val TAG = "VirtualDeviceMirroringTest"
        private const val TIMEOUT_MS = 1000
    }
}
