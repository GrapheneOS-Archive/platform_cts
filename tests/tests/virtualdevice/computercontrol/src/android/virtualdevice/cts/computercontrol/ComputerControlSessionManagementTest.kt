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

package android.virtualdevice.cts.computercontrol

import android.companion.virtualdevice.flags.Flags
import android.computercontrol.testapp.common.Action
import android.computercontrol.testapp.common.TestAppInteractionReceiver
import android.content.ComponentName
import android.content.Intent
import android.hardware.display.DisplayManager
import android.platform.test.annotations.RequiresFlagsEnabled
import android.server.wm.WindowManagerState
import android.server.wm.WindowManagerStateHelper
import android.text.TextUtils
import android.util.Log
import android.view.Display
import android.view.Surface
import android.virtualdevice.cts.computercontrol.ComputerControlRule.Companion.getWithMessage
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.extensions.computercontrol.ComputerControlSession
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComputerControlSessionManagementTest {
    private class StabilityListenerImpl : ComputerControlSession.StabilityListener {
        private val future = CompletableFuture<Void>()

        fun waitForSessionStable() {
            future.getWithMessage(5, TimeUnit.SECONDS, "session stability")
        }

        override fun onSessionStable() {
            future.complete(null)
        }
    }

    private class LifecycleCallbackImpl : ComputerControlSession.LifecycleCallback {
        private var onActiveCalled: Boolean = false
        private var onBlockedCalled: Boolean = false
        private var onClosedCalled: Boolean = false
        private var onActiveComplete: CompletableFuture<Void>? = null
        private var onBlockedComplete: CompletableFuture<Void>? = null
        private var onClosedComplete: CompletableFuture<Void>? = null
        var closeReason: Int = ComputerControlSession.CLOSE_REASON_UNKNOWN
        var blockReason: Int = ComputerControlSession.BLOCK_REASON_UNKNOWN
        var blockingPackage: String? = null

        fun assertInvokeNone(block: () -> Unit) {
            Log.d(TAG, "assertInvokeNone")
            onActiveCalled = false
            onBlockedCalled = false
            onClosedCalled = false
            block()
            assertThat(onActiveCalled).isFalse()
            assertThat(onBlockedCalled).isFalse()
            assertThat(onClosedCalled).isFalse()
        }

        fun assertInvokeOnActive(block: () -> Unit) {
            Log.d(TAG, "assertInvokeOnActive")
            onActiveComplete = CompletableFuture<Void>()
            block()
            onActiveComplete!!.getWithMessage(5, TimeUnit.SECONDS, "onActive callback")
        }

        fun assertInvokeOnBlocked(block: () -> Unit) {
            Log.d(TAG, "assertInvokeOnBlocked")
            onBlockedComplete = CompletableFuture<Void>()
            block()
            onBlockedComplete!!.getWithMessage(5, TimeUnit.SECONDS, "onBlocked callback")
        }

        fun assertInvokeOnClosed(block: () -> Unit) {
            Log.d(TAG, "assertInvokeOnClosed")
            onClosedComplete = CompletableFuture<Void>()
            block()
            onClosedComplete!!.getWithMessage(5, TimeUnit.SECONDS, "onClosed callback")
        }

        override fun onActive() {
            Log.d(TAG, "onActive")
            onActiveCalled = true
            onActiveComplete?.complete(null)
        }

        override fun onBlocked(reason: Int, blockingPackage: String?) {
            Log.d(TAG, "onBlocked, reason: $reason, blockingPackage: $blockingPackage")
            onBlockedCalled = true
            this.blockReason = reason
            this.blockingPackage = blockingPackage
            onBlockedComplete?.complete(null)
        }

        override fun onClosed(reason: Int) {
            Log.d(TAG, "onClosed, reason: $reason")
            onClosedCalled = true
            this.closeReason = reason
            this.blockingPackage = null
            onClosedComplete?.complete(null)
        }
    }

    @get:Rule val computerControlRule = ComputerControlRule()

    private val context = getInstrumentation().context
    private val windowManagerStateHelper = WindowManagerStateHelper()
    private val testAppInteractions = TestAppInteractionReceiver(context)

    @After
    fun tearDown() {
        testAppInteractions.close()
    }

    private fun launchTestAppAgent(
        packageNames: List<String> = listOf(TEST_APP_PACKAGE_NAME, TEST_APP2_PACKAGE_NAME),
        lifecycleCallback: ComputerControlSession.LifecycleCallback? = null,
    ): TestAppAgent {
        return computerControlRule.launchTestAppAgent(
            packageNames = packageNames,
            lifecycleCallback = lifecycleCallback,
        )
    }

    // Returns the display id of the given component name.
    fun getDisplayId(componentName: ComponentName): Int {
        val windowState = windowManagerStateHelper.getWindowState(componentName)
        // Assert that the activity is launched on some display.
        assertThat(windowState).isNotNull()
        return windowState.getDisplayId()
    }

    fun waitAndAssertActivityResumed(componentName: ComponentName) {
        windowManagerStateHelper.waitAndAssertActivityState(
            componentName,
            WindowManagerState.STATE_RESUMED,
        )
        windowManagerStateHelper.waitForAppTransitionIdleOnDisplay(getDisplayId(componentName))
    }

    fun assertActivityResumedOnVirtualDisplay(componentName: ComponentName): Int {
        // Wait and assert that the activity is launched.
        waitAndAssertActivityResumed(componentName)
        // The activity is launched on the virtual display, not the default physical display.
        val displayId = getDisplayId(componentName)
        // TODO: expose display id to assert activity is launched on the virtual
        // display.
        assertThat(displayId).isNotEqualTo(Display.DEFAULT_DISPLAY)
        return displayId
    }

    @Test
    fun testLaunchApplication_emptyPackageName() {
        launchTestAppAgent().use { testAppAgent ->
            assertThrows(IllegalArgumentException::class.java) {
                testAppAgent.launchApplication("")
            }
        }
    }

    @Test
    fun testLaunchApplication_invalidPackageName() {
        launchTestAppAgent().use { testAppAgent ->
            assertThrows(IllegalArgumentException::class.java) {
                testAppAgent.launchApplication("invalid.package.name")
            }
        }
    }

    @Test
    fun testLaunchApplication_validPackageName() {
        launchTestAppAgent().use { testAppAgent ->
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            testAppInteractions.nextAction<Action.ActivityReady>()
            // The activity is launched on the virtual display.
            assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    fun testLaunchApplication_emptyComponentName() {
        launchTestAppAgent().use { testAppAgent ->
            assertThrows(IllegalArgumentException::class.java) {
                testAppAgent.launchApplication("", "")
            }
        }
    }

    @Test
    fun testLaunchApplication_invalidComponentName() {
        launchTestAppAgent().use { testAppAgent ->
            // Invalid package name.
            assertThrows(IllegalArgumentException::class.java) {
                testAppAgent.launchApplication("invalid.package.name", "invalid.class.name")
            }
            // Invalid class name.
            assertThrows(IllegalArgumentException::class.java) {
                testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME, "invalid.class.name")
            }
        }
    }

    @Test
    fun testLaunchApplication_validComponentName() {
        launchTestAppAgent().use { testAppAgent ->
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME, TEST_APP_CLASS_NAME)
            testAppInteractions.nextAction<Action.ActivityReady>()
            // The activity is launched on the virtual display.
            assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_FIX_COMPUTER_CONTROL_START_ACTIVITY_IDENTITY)
    fun testLaunchApplication_validIntent() {
        launchTestAppAgent().use { testAppAgent ->
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(TEST_APP_PACKAGE_NAME, TEST_APP_CLASS_NAME)
            testAppAgent.launchApplication(intent, null)
            testAppInteractions.nextAction<Action.ActivityReady>()
            // The activity is launched on the virtual display.
            assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    fun testLaunchApplication_multipleLaunchSameApplication() {
        launchTestAppAgent().use { testAppAgent ->
            // Launch the test app for the first time.
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            var displayId1 = assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)

            // Launch the test app for the second time.
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            var displayId2 = assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)
            // The display id is the same for the same application.
            assertThat(displayId1).isEqualTo(displayId2)
        }
    }

    @Test
    fun testLaunchApplication_multipleLaunchDifferentApplications() {
        launchTestAppAgent().use { testAppAgent ->
            // Launch the test app for the first time.
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)

            // Launch the test app2 for the first time.
            testAppAgent.launchApplication(TEST_APP2_PACKAGE_NAME)
            waitAndAssertActivityResumed(TEST_APP2_COMPONENT_NAME)

            // Launch the test app for the second time.
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME, TEST_APP_CLASS_NAME)
            waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)

            // Launch the test app2 for the second time.
            testAppAgent.launchApplication(TEST_APP2_PACKAGE_NAME, TEST_APP2_CLASS_NAME)
            waitAndAssertActivityResumed(TEST_APP2_COMPONENT_NAME)
        }
    }

    @Test
    fun testStabilityListener() {
        launchTestAppAgent().use { testAppAgent ->
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            testAppInteractions.nextAction<Action.ActivityReady>()
            waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    fun testStabilityListener_invalid() {
        val stabilityListener1 = StabilityListenerImpl()
        val stabilityListener2 = StabilityListenerImpl()
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()
        computerControlRule.requestSession(params) { session ->
            session.setStabilityListener(Executors.newSingleThreadExecutor(), stabilityListener1)
            // Assert that stability listener can only be set once.
            assertThrows(IllegalStateException::class.java) {
                session.setStabilityListener(
                    Executors.newSingleThreadExecutor(),
                    stabilityListener2,
                )
            }
        }
    }

    @Test
    fun testLifecycleCallback_invalid() {
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()

        computerControlRule.requestSession(params) { session ->
            session.setLifecycleCallback(
                Executors.newSingleThreadExecutor(),
                LifecycleCallbackImpl(),
            )
            // Assert that lifecycle callback can only be set once.
            assertThrows(IllegalStateException::class.java) {
                session.setLifecycleCallback(
                    Executors.newSingleThreadExecutor(),
                    LifecycleCallbackImpl(),
                )
            }

            session.clearLifecycleCallback()
            assertThrows(IllegalStateException::class.java) {
                // Assert that lifecycle callback can only be cleared once.
                session.clearLifecycleCallback()
            }
        }
    }

    @Test
    fun testLifecycleCallback_onActive() {
        LifecycleCallbackImpl().apply {
            assertInvokeOnActive { launchTestAppAgent(lifecycleCallback = this).use {} }
        }
    }

    @Test
    fun testLifecycleCallback_onBlocked_secureContent() {
        launchTestAppAgent().use { testAppAgent ->
            // Tap to launch the secure content activity.
            val lifecycleCallback = LifecycleCallbackImpl()
            testAppAgent.lifecycleCallback.set(lifecycleCallback)
            testAppAgent.launchApplication(TEST_APP2_PACKAGE_NAME)
            waitAndAssertActivityResumed(TEST_APP2_COMPONENT_NAME)

            lifecycleCallback.assertInvokeOnBlocked { testAppAgent.tap(0, 0) }
            assertThat(lifecycleCallback.blockReason)
                .isEqualTo(ComputerControlSession.BLOCK_REASON_SECURE_CONTENT)
            assertThat(lifecycleCallback.blockingPackage).isEqualTo(TEST_APP2_PACKAGE_NAME)

            // Assert that interactions are no-op.
            assertThat(testAppAgent.getAccessibilityWindows()).isEmpty()
        }
    }

    @Test
    fun testLifecycleCallback_onBlocked_disallowedActivityLaunch() {
        launchTestAppAgent(listOf(TEST_APP2_PACKAGE_NAME)).use { testAppAgent ->
            val lifecycleCallback = LifecycleCallbackImpl()
            testAppAgent.lifecycleCallback.set(lifecycleCallback)
            testAppAgent.launchApplication(TEST_APP2_PACKAGE_NAME)
            waitAndAssertActivityResumed(TEST_APP2_COMPONENT_NAME)

            // Long press to launch the test app which is not allowlisted.
            lifecycleCallback.assertInvokeOnBlocked { testAppAgent.longPress(0, 0) }
            assertThat(lifecycleCallback.blockReason)
                .isEqualTo(ComputerControlSession.BLOCK_REASON_DISALLOWED_ACTIVITY_LAUNCH)
            assertThat(lifecycleCallback.blockingPackage)
                .isEqualTo("android.computercontrol.testapp")

            // Assert that interactions are no-op.
            assertThat(testAppAgent.getAccessibilityWindows()).isEmpty()
        }
    }

    @Test
    fun testLifecycleCallback_onClosed_callerInitiated() {
        launchTestAppAgent().use { testAppAgent ->
            val lifecycleCallback = LifecycleCallbackImpl()
            testAppAgent.lifecycleCallback.set(lifecycleCallback)
            testAppAgent.launchApplication(TEST_APP2_PACKAGE_NAME)
            waitAndAssertActivityResumed(TEST_APP2_COMPONENT_NAME)

            lifecycleCallback.assertInvokeOnClosed { testAppAgent.close() }
            assertThat(lifecycleCallback.closeReason)
                .isEqualTo(ComputerControlSession.CLOSE_REASON_CALLER_INITIATED)
        }
    }

    @Test
    fun testLifecycleCallback_onClosed_callerInitiated_handOver() {
        launchTestAppAgent().use { testAppAgent ->
            val lifecycleCallback = LifecycleCallbackImpl()
            testAppAgent.lifecycleCallback.set(lifecycleCallback)
            testAppAgent.launchApplication(TEST_APP2_PACKAGE_NAME)
            waitAndAssertActivityResumed(TEST_APP2_COMPONENT_NAME)

            lifecycleCallback.assertInvokeOnClosed { testAppAgent.handOverApplications() }
            assertThat(lifecycleCallback.closeReason)
                .isEqualTo(ComputerControlSession.CLOSE_REASON_CALLER_INITIATED)
        }
    }

    @Ignore("b/491587958")
    @Test
    fun testHandOver() {
        assumeReferenceDisplayInPortrait()

        launchTestAppAgent().use { testAppAgent ->
            val lifecycleCallback = LifecycleCallbackImpl()
            testAppAgent.lifecycleCallback.set(lifecycleCallback)
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            testAppInteractions.nextAction<Action.ActivityReady>()

            // Launch the test app on the virtual display.
            val virtualDisplayId = assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)

            lifecycleCallback.assertInvokeOnClosed { testAppAgent.handOverApplications() }
            // Assert the application moved from the virtual display to the default physical
            // display.
            waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)
            val displayId = getDisplayId(TEST_APP_COMPONENT_NAME)
            assertThat(displayId).isNotEqualTo(virtualDisplayId)
            assertThat(displayId).isEqualTo(Display.DEFAULT_DISPLAY)

            // TODO: b/491587958 - Activity should not be destroyed when being moved
            //  to the main display.
            testAppInteractions.assertNoAction<Action.Destroy>()
        }

        // Request a new session and re-launch the test app. The activity should
        // be launched on the virtual display again.
        launchTestAppAgent().use { testAppAgent ->
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    fun testClose_multipleClose() {
        launchTestAppAgent().use { testAppAgent ->
            val lifecycleCallback = LifecycleCallbackImpl()
            testAppAgent.lifecycleCallback.set(lifecycleCallback)
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)
            lifecycleCallback.assertInvokeOnClosed { testAppAgent.close() }
            windowManagerStateHelper.waitAndAssertActivityRemoved(TEST_APP_COMPONENT_NAME)
            Log.d(TAG, "Closed testAppAgent")

            // Call close() again and assert that onClosed() isn't called again.
            lifecycleCallback.assertInvokeNone {
                testAppAgent.close()
                Log.d(TAG, "Closed testAppAgent again")
            }
        }
    }

    @Test
    fun testClose_closeWithoutLaunchApplication() {
        launchTestAppAgent().use { testAppAgent ->
            val lifecycleCallback = LifecycleCallbackImpl()
            testAppAgent.lifecycleCallback.set(lifecycleCallback)
            lifecycleCallback.assertInvokeOnClosed { testAppAgent.close() }
            windowManagerStateHelper.waitAndAssertActivityRemoved(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    fun testClose_interactionAfterClose() {
        launchTestAppAgent().use { testAppAgent ->
            val lifecycleCallback = LifecycleCallbackImpl()
            testAppAgent.lifecycleCallback.set(lifecycleCallback)
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            testAppInteractions.nextAction<Action.ActivityReady>()
            // Assert that launch the test app on the virtual display.
            waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)
            lifecycleCallback.assertInvokeOnClosed { testAppAgent.close() }
            // Assert that the activity is removed.
            windowManagerStateHelper.waitAndAssertActivityRemoved(TEST_APP_COMPONENT_NAME)

            // Assert that the session is closed and interactions are no-op.
            testAppAgent.noOpTap()
            // Assert that test app isn't tapped.
            testAppInteractions.assertNoAction<Action.Tap>()
        }
    }

    @Test
    fun testE2E_multipleLaunchAndCloseSession() {
        // Launch the test app, tap on the screen and close the session.
        launchTestAppAgent().use { testAppAgent ->
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            testAppInteractions.nextAction<Action.ActivityReady>()
            waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)
            testAppAgent.tap(0, 0)
            testAppInteractions.nextAction<Action.Tap>()
            testAppAgent.close()
        }
        // Launch the test app, tap on the screen and close the session again.
        launchTestAppAgent().use { testAppAgent ->
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            testAppInteractions.nextAction<Action.ActivityReady>()
            waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)
            testAppAgent.tap(0, 0)
            testAppInteractions.nextAction<Action.Tap>()
            testAppAgent.close()
        }
    }

    private fun getReferenceDisplay(): Display {
        val displayManager = context.getSystemService(DisplayManager::class.java)!!
        val resId =
            context.resources.getIdentifier(
                "config_computerControlReferenceDisplayPhysicalAddress",
                "string",
                "android",
            )
        val referenceDisplayAddress = if (resId != 0) context.getString(resId) else ""

        return if (TextUtils.isEmpty(referenceDisplayAddress)) {
            displayManager.getDisplay(Display.DEFAULT_DISPLAY)
        } else {
            val configAddress = referenceDisplayAddress.toLong()
            displayManager.displays.firstOrNull { display: Display ->
                display.getAddress()?.getPhysicalDisplayId() == configAddress
            } ?: throw IllegalStateException("Invalid display set as reference display")
        }
    }

    private fun assumeReferenceDisplayInPortrait() {
        val referenceDisplay = getReferenceDisplay()
        assumeTrue(
            "Reference display is not portrait",
            referenceDisplay.rotation == Surface.ROTATION_0 ||
                referenceDisplay.rotation == Surface.ROTATION_180,
        )
    }

    companion object {
        private const val TAG = "ComputerControlSessionManagementTest"
        private const val TEST_APP_PACKAGE_NAME = "android.computercontrol.testapp"
        private const val TEST_APP_CLASS_NAME = "android.computercontrol.testapp.app.MainActivity"
        private const val TEST_APP2_PACKAGE_NAME = "android.computercontrol.testapp2"
        private const val TEST_APP2_CLASS_NAME = "android.computercontrol.testapp2.MainActivity"
        private val TEST_APP_COMPONENT_NAME =
            ComponentName(TEST_APP_PACKAGE_NAME, TEST_APP_CLASS_NAME)
        private val TEST_APP2_COMPONENT_NAME =
            ComponentName(TEST_APP2_PACKAGE_NAME, TEST_APP2_CLASS_NAME)
    }
}
