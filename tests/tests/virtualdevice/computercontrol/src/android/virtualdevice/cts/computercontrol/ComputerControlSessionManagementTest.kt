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
import android.content.pm.LauncherApps
import android.hardware.display.DisplayManager
import android.os.Process
import android.platform.test.annotations.RequiresFlagsEnabled
import android.server.wm.WindowManagerStateHelper
import android.text.TextUtils
import android.util.Log
import android.view.Display
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.extensions.computercontrol.ComputerControlSession
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executors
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

        override fun onSessionStable() {}
    }

    @get:Rule
    val computerControlRule = ComputerControlRule()

    private val context = getInstrumentation().context
    private val windowManagerStateHelper: WindowManagerStateHelper
        get() = computerControlRule.windowManagerStateHelper
    private val testAppInteractions = TestAppInteractionReceiver(context)

    @After
    fun tearDown() {
        testAppInteractions.close()
    }

    fun assertActivityResumedOnVirtualDisplay(componentName: ComponentName): Int {
        // Wait and assert that the activity is launched.
        computerControlRule.waitAndAssertActivityResumed(componentName)
        // The activity is launched on the virtual display, not the default physical display.
        val displayId = computerControlRule.getDisplayId(componentName)
        // TODO: expose display id to assert activity is launched on the virtual
        // display.
        assertThat(displayId).isNotEqualTo(Display.DEFAULT_DISPLAY)
        return displayId
    }

    @Test
    fun launchApplication_emptyPackageName_throws() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            assertThrows(IllegalArgumentException::class.java) {
                testAppAgent.launchApplication("")
            }
        }
    }

    @Test
    fun launchApplication_invalidPackageName_throws() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            assertThrows(IllegalArgumentException::class.java) {
                testAppAgent.launchApplication("invalid.package.name")
            }
        }
    }

    @Test
    fun launchApplication_validPackageName_launchesActivity() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            testAppInteractions.nextAction<Action.ActivityReady>()
            // The activity is launched on the virtual display.
            assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    fun launchApplication_emptyComponentName_throws() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            assertThrows(IllegalArgumentException::class.java) {
                testAppAgent.launchApplication("", "")
            }
        }
    }

    @Test
    fun launchApplication_invalidComponentName_throws() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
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
    fun launchApplication_validComponentName_launchesActivity() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME, TEST_APP_CLASS_NAME)
            testAppInteractions.nextAction<Action.ActivityReady>()
            // The activity is launched on the virtual display.
            assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_FIX_COMPUTER_CONTROL_START_ACTIVITY_IDENTITY)
    fun launchApplication_validIntent_launchesActivity() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(TEST_APP_PACKAGE_NAME, TEST_APP_CLASS_NAME)
            testAppAgent.startActivity(intent, null)
            testAppInteractions.nextAction<Action.ActivityReady>()
            // The activity is launched on the virtual display.
            assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    fun launchApplication_multipleLaunchSameApplication_launchesActivityOnSameDisplay() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            // Launch the test app for the first time.
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            val displayId1 = assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)

            // Launch the test app for the second time.
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            val displayId2 = assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)
            // The display id is the same for the same application.
            assertThat(displayId1).isEqualTo(displayId2)
        }
    }

    @Test
    fun launchApplication_multipleApplications_launchesMultipleActivities() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            // Launch the test app for the first time.
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME)
            computerControlRule.waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)

            // Launch the test app2 for the first time.
            testAppAgent.launchApplication(TEST_APP2_PACKAGE_NAME)
            computerControlRule.waitAndAssertActivityResumed(TEST_APP2_COMPONENT_NAME)

            // Launch the test app for the second time.
            testAppAgent.launchApplication(TEST_APP_PACKAGE_NAME, TEST_APP_CLASS_NAME)
            computerControlRule.waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)

            // Launch the test app2 for the second time.
            testAppAgent.launchApplication(TEST_APP2_PACKAGE_NAME, TEST_APP2_CLASS_NAME)
            computerControlRule.waitAndAssertActivityResumed(TEST_APP2_COMPONENT_NAME)
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_COMPUTER_CONTROL_START_SHORTCUT)
    fun startShortcut_succeeds() {
        val launcherApps = context.getSystemService(LauncherApps::class.java)!!
        val shortcutId = "cts_static_shortcut"

        // 1. Verify we can get the static shortcut via LauncherApps (proves launcher/assistant
        // access)
        val query = LauncherApps.ShortcutQuery().apply {
            setPackage(TEST_APP_PACKAGE_NAME)
            setShortcutIds(listOf(shortcutId))
            setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        }
        val shortcuts = launcherApps.getShortcuts(query, Process.myUserHandle())
        assertThat(shortcuts).hasSize(1)
        assertThat(shortcuts!![0].id).isEqualTo(shortcutId)

        // 2. Launch VDM session with TEST_APP_PACKAGE_NAME as target package
        val agent = computerControlRule.launchTestAppAgent(listOf(TEST_APP_PACKAGE_NAME))
        agent.use {
            // 3. Start the shortcut
            it.startShortcut(TEST_APP_PACKAGE_NAME, shortcutId)

            // 4. Verify the target activity (AppActivity) was launched on the virtual display
            val componentName =
                ComponentName(
                    TEST_APP_PACKAGE_NAME,
                    TEST_APP_APP_ACTIVITY_CLASS_NAME
                )
            computerControlRule.waitAndAssertActivityResumed(componentName)
            val displayId = computerControlRule.getDisplayId(componentName)
            assertThat(displayId).isNotEqualTo(Display.DEFAULT_DISPLAY)
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_COMPUTER_CONTROL_START_SHORTCUT)
    fun startShortcut_disallowedPackage_throws() {
        val agent = computerControlRule.launchTestAppAgent(listOf(TEST_APP2_PACKAGE_NAME))
        agent.use {
            assertThrows(IllegalArgumentException::class.java) {
                it.startShortcut(TEST_APP_PACKAGE_NAME, "some_shortcut_id")
            }
        }
    }

    @Test
    fun session_canHaveSingleStabilityListener() {
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()
        computerControlRule.requestSession(params) { session ->
            session.setStabilityListener(
                Executors.newSingleThreadExecutor(),
                StabilityListenerImpl()
            )
            // Assert that stability listener can only be set once.
            assertThrows(IllegalStateException::class.java) {
                session.setStabilityListener(
                    Executors.newSingleThreadExecutor(),
                    StabilityListenerImpl(),
                )
            }

            session.clearStabilityListener()
            assertThrows(IllegalStateException::class.java) {
                // Assert that stability listener can only be cleared once.
                session.clearStabilityListener()
            }
        }
    }

    @Test
    fun session_canHaveSingleLifecycleCallback() {
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()

        computerControlRule.requestSession(params) { session ->
            val dummyCallback = object : ComputerControlSession.LifecycleCallback {
                override fun onActive() {}
                override fun onBlocked(reason: Int, blockingPackage: String?) {}
                override fun onClosed(reason: Int) {}
            }
            session.setLifecycleCallback(
                Executors.newSingleThreadExecutor(),
                dummyCallback,
            )
            // Assert that lifecycle callback can only be set once.
            assertThrows(IllegalStateException::class.java) {
                session.setLifecycleCallback(
                    Executors.newSingleThreadExecutor(),
                    dummyCallback,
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
    fun sessionCreation_invokesOnActiveLifeCycleCallback() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            testAppAgent.awaitActive()
        }
    }

    @Test
    fun secureContentVisible_invokesOnBlockedLifeCycleCallback() {
        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP2_COMPONENT_NAME)
        ).use { testAppAgent ->
            testAppAgent.assertInvokeOnBlocked { testAppAgent.tap(0, 0) }
            assertThat(testAppAgent.blockReason)
                .isEqualTo(ComputerControlSession.BLOCK_REASON_SECURE_CONTENT)
            assertThat(testAppAgent.blockingPackage).isEqualTo(TEST_APP2_PACKAGE_NAME)

            // Assert that interactions are no-op / prohibited.
            val exception = assertThrows(ComputerControlSession.ScreenshotException::class.java) {
                testAppAgent.getUiSnapshot()
            }
            assertThat(exception.errorCode)
                .isEqualTo(ComputerControlSession.ScreenshotException.ERROR_PROHIBITED)
        }
    }

    @Test
    fun disallowedActivityLaunch_invokesOnBlockedLifeCycleCallback() {
        computerControlRule.launchApp(
            listOf(TEST_APP2_PACKAGE_NAME),
            Intent().setComponent(TEST_APP2_COMPONENT_NAME)
        ).use { testAppAgent ->
            // Long press to launch the test app which is not allowlisted.
            testAppAgent.assertInvokeOnBlocked {
                val exception =
                    assertThrows(ComputerControlSession.InteractionException::class.java) {
                    testAppAgent.longPress(0, 0)
                }
                assertThat(exception.errorCode)
                    .isEqualTo(ComputerControlSession.InteractionException.ERROR_FAILED)
            }
            assertThat(testAppAgent.blockReason)
                .isEqualTo(ComputerControlSession.BLOCK_REASON_DISALLOWED_ACTIVITY_LAUNCH)
            assertThat(testAppAgent.blockingPackage)
                .isEqualTo("android.computercontrol.testapp")

            // Assert that interactions are no-op / prohibited.
            val exception = assertThrows(ComputerControlSession.ScreenshotException::class.java) {
                testAppAgent.getUiSnapshot()
            }
            assertThat(exception.errorCode)
                .isEqualTo(ComputerControlSession.ScreenshotException.ERROR_PROHIBITED)
        }
    }

    @Test
    fun callerInitiatedSessionClose_invokesOnClosedLifeCycleCallback() {
        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP2_COMPONENT_NAME)
        ).use { testAppAgent ->
            testAppAgent.assertInvokeOnClosed { testAppAgent.close() }
            assertThat(testAppAgent.closeReason)
                .isEqualTo(ComputerControlSession.CLOSE_REASON_CALLER_INITIATED)
        }
    }

    @Test
    fun handover_invokesOnClosedLifeCycleCallback() {
        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP2_COMPONENT_NAME)
        ).use { testAppAgent ->
            testAppAgent.assertInvokeOnClosed { testAppAgent.handOverApplications() }
            assertThat(testAppAgent.closeReason)
                .isEqualTo(ComputerControlSession.CLOSE_REASON_CALLER_INITIATED)
        }
    }

    @Ignore("b/491587958")
    @Test
    fun handOver_succeeds() {
        assumeReferenceDisplayInPortrait()

        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP_COMPONENT_NAME)
        ).use { testAppAgent ->
            testAppInteractions.nextAction<Action.ActivityReady>()

            // Launch the test app on the virtual display.
            val virtualDisplayId = assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)

            testAppAgent.assertInvokeOnClosed { testAppAgent.handOverApplications() }
            // Assert the application moved from the virtual display to the default physical
            // display.
            computerControlRule.waitAndAssertActivityResumed(TEST_APP_COMPONENT_NAME)
            val displayId = computerControlRule.getDisplayId(TEST_APP_COMPONENT_NAME)
            assertThat(displayId).isNotEqualTo(virtualDisplayId)
            assertThat(displayId).isEqualTo(Display.DEFAULT_DISPLAY)

            // TODO: b/491587958 - Activity should not be destroyed when being moved
            //  to the main display.
            testAppInteractions.assertNoAction<Action.Destroy>()
        }

        // Request a new session and re-launch the test app. The activity should
        // be launched on the virtual display again.
        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP_COMPONENT_NAME)
        ).use { testAppAgent ->
            assertActivityResumedOnVirtualDisplay(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    fun sessionClose_calledMultipleTimes_invokesOnClosedCallbackOnce() {
        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP_COMPONENT_NAME)
        ).use { testAppAgent ->
            testAppAgent.assertInvokeOnClosed { testAppAgent.close() }
            windowManagerStateHelper.waitAndAssertActivityRemoved(TEST_APP_COMPONENT_NAME)
            Log.d(TAG, "Closed testAppAgent")

            // Call close() again and assert that onClosed() isn't called again.
            testAppAgent.assertInvokeNone {
                testAppAgent.close()
                Log.d(TAG, "Closed testAppAgent again")
            }
        }
    }

    @Test
    fun sessionClose_removesActivityFromDisplay() {
        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP_COMPONENT_NAME)
        ).use { testAppAgent ->
            testAppAgent.assertInvokeOnClosed { testAppAgent.close() }
            windowManagerStateHelper.waitAndAssertActivityRemoved(TEST_APP_COMPONENT_NAME)
        }
    }

    @Test
    fun interaction_afterSessionClose_doesNothing() {
        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP_COMPONENT_NAME)
        ).use { testAppAgent ->
            testAppInteractions.nextAction<Action.ActivityReady>()
            testAppAgent.assertInvokeOnClosed { testAppAgent.close() }
            // Assert that the activity is removed.
            windowManagerStateHelper.waitAndAssertActivityRemoved(TEST_APP_COMPONENT_NAME)

            // Assert that the session is closed and interactions are no-op.
            testAppAgent.noOpTap()
            // Assert that test app isn't tapped.
            testAppInteractions.assertNoAction<Action.Tap>()
        }
    }

    @Test
    fun multipleLaunchAndCloseSession_succeeds() {
        // Launch the test app, tap on the screen and close the session.
        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP_COMPONENT_NAME)
        ).use { testAppAgent ->
            testAppInteractions.nextAction<Action.ActivityReady>()
            testAppAgent.tap(0, 0)
            testAppInteractions.nextAction<Action.Tap>()
            testAppAgent.close()
        }
        // Launch the test app, tap on the screen and close the session again.
        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP_COMPONENT_NAME)
        ).use { testAppAgent ->
            testAppInteractions.nextAction<Action.ActivityReady>()
            testAppAgent.tap(0, 0)
            testAppInteractions.nextAction<Action.Tap>()
            testAppAgent.close()
        }
    }

    @Test
    fun notifyBlocked_invokesOnBlockedCallback() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            testAppAgent.assertInvokeOnBlocked {
                testAppAgent.notifyBlocked()
            }
            assertThat(testAppAgent.blockReason)
                .isEqualTo(ComputerControlSession.BLOCK_REASON_CALLER_INITIATED)
            assertThat(testAppAgent.blockingPackage).isNull()
        }
    }

    @Test
    fun notifySuspend_invokesOnBlockedCallback() {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            testAppAgent.assertInvokeOnBlocked {
                testAppAgent.notifySuspend()
            }
            assertThat(testAppAgent.blockReason)
                .isEqualTo(ComputerControlSession.BLOCK_REASON_SUSPENDED)
            assertThat(testAppAgent.blockingPackage).isNull()
        }
    }

    @Test
    fun resume_fromCallerInitiatedBlock_succeeds() {
        verifyResumeSucceeds { agent -> agent.notifyBlocked() }
    }

    @Test
    fun resume_fromSuspend_succeeds() {
        verifyResumeSucceeds { agent -> agent.notifySuspend() }
    }

    private fun verifyResumeSucceeds(transitionToBlocked: (TestAppAgent) -> Unit) {
        computerControlRule.launchTestAppAgent(TEST_APP_PACKAGE_NAMES).use { testAppAgent ->
            testAppAgent.assertInvokeOnBlocked {
                transitionToBlocked(testAppAgent)
            }

            var resumeResult = false
            testAppAgent.assertInvokeOnActive {
                resumeResult = testAppAgent.requestResume()
            }
            assertThat(resumeResult).isTrue()
        }
    }

    @Test
    fun resume_fromSecureContentBlock_fails() {
        computerControlRule.launchApp(
            TEST_APP_PACKAGE_NAMES,
            Intent().setComponent(TEST_APP2_COMPONENT_NAME)
        ).use { testAppAgent ->
            testAppAgent.assertInvokeOnBlocked { testAppAgent.tap(0, 0) }
            assertThat(testAppAgent.blockReason)
                .isEqualTo(ComputerControlSession.BLOCK_REASON_SECURE_CONTENT)

            var resumeResult = true
            testAppAgent.assertInvokeNone {
                resumeResult = testAppAgent.requestResume()
            }
            assertThat(resumeResult).isFalse()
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
        private const val TEST_APP_APP_ACTIVITY_CLASS_NAME =
            "android.computercontrol.testapp.app.AppActivity"
        private const val TEST_APP2_PACKAGE_NAME = "android.computercontrol.testapp2"
        private const val TEST_APP2_CLASS_NAME = "android.computercontrol.testapp2.MainActivity"
        private val TEST_APP_COMPONENT_NAME =
            ComponentName(TEST_APP_PACKAGE_NAME, TEST_APP_CLASS_NAME)
        private val TEST_APP2_COMPONENT_NAME =
            ComponentName(TEST_APP2_PACKAGE_NAME, TEST_APP2_CLASS_NAME)
        private val TEST_APP_PACKAGE_NAMES = listOf(TEST_APP_PACKAGE_NAME, TEST_APP2_PACKAGE_NAME)
    }
}
