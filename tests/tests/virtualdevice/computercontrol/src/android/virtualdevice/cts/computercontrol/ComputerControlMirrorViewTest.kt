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
import android.computercontrol.testapp.common.Constants as TestAppConstants
import android.computercontrol.testapp.common.TestAppFocusRequester
import android.computercontrol.testapp.common.TestAppInteractionReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Insets
import android.os.SystemClock
import android.os.SystemProperties
import android.platform.test.annotations.RequiresFlagsEnabled
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.cts.input.UinputTouchScreen
import com.android.cts.mockime.ImeEventStreamTestUtils.editorMatcher
import com.android.cts.mockime.ImeEventStreamTestUtils.expectCommand
import com.android.cts.mockime.ImeEventStreamTestUtils.expectEvent
import com.android.cts.mockime.ImeSettings
import com.android.cts.mockime.MockImeSession
import com.android.extensions.computercontrol.ComputerControlSession
import com.android.extensions.computercontrol.view.MirrorView
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_COMPUTER_CONTROL_ACCESS)
class ComputerControlMirrorViewTest {

    @get:Rule
    val computerControlRule = ComputerControlRule()

    private val context: Context
        get() = computerControlRule.context

    private lateinit var testAppInteractions: TestAppInteractionReceiver

    private val lazyTouchScreen = lazy {
        var hostDisplay: Display? = null
        computerControlRule.scenario.onActivity { activity ->
            hostDisplay = activity.display
        }
        UinputTouchScreen(
            InstrumentationRegistry.getInstrumentation(),
            hostDisplay!!
        )
    }
    private val touchScreen by lazyTouchScreen

    @Before
    fun setUp() {
        testAppInteractions = TestAppInteractionReceiver(context)
    }

    @After
    fun tearDown() {
        testAppInteractions.close()
        if (lazyTouchScreen.isInitialized()) {
            touchScreen.close()
        }
    }
    private fun launchTestApp(
        componentName: ComponentName = TEST_APP_COMPONENT_NAME
    ): TestAppAgent {
        return computerControlRule.launchApp(
            packageNames = listOf(componentName.packageName),
            intent = Intent().setComponent(componentName),
            waitAction = { testAppInteractions.nextAction<Action.ActivityReady>() }
        )
    }

    private fun launchSessionWithBlockTrigger(
        setupAgent: () -> TestAppAgent,
        expectedBlockReason: Int? = null,
        blockTrigger: (TestAppAgent) -> Unit,
    ): TestAppAgent {
        val agent = setupAgent()
        try {
            agent.assertInvokeOnBlocked {
                blockTrigger(agent)
            }
            if (expectedBlockReason != null) {
                assertThat(agent.blockReason).isEqualTo(expectedBlockReason)
            }
            return agent
        } catch (e: Throwable) {
            agent.close()
            throw e
        }
    }

    private fun launchBlockedSession(): TestAppAgent =
        launchSessionWithBlockTrigger(
            setupAgent = { launchTestApp() },
            expectedBlockReason = ComputerControlSession.BLOCK_REASON_CALLER_INITIATED
        ) { agent ->
            agent.notifyBlocked()
        }

    private fun launchSuspendedSession(
        componentName: ComponentName = TEST_APP_COMPONENT_NAME
    ): TestAppAgent =
        launchSessionWithBlockTrigger(
            setupAgent = { launchTestApp(componentName) },
            expectedBlockReason = ComputerControlSession.BLOCK_REASON_SUSPENDED
        ) { agent ->
            agent.notifySuspend()
        }

    private fun launchSecureContentSession(finishOnClick: Boolean = true): TestAppAgent =
        launchSessionWithBlockTrigger(
            setupAgent = {
                computerControlRule.launchApp(
                    listOf(TEST_APP_PACKAGE_NAME, TEST_APP2_PACKAGE_NAME),
                    Intent().setComponent(TEST_APP_COMPONENT_NAME),
                    waitAction = { testAppInteractions.nextAction<Action.ActivityReady>() }
                )
            },
            expectedBlockReason = ComputerControlSession.BLOCK_REASON_SECURE_CONTENT
        ) { agent ->
            val intent = Intent().setClassName(
                TEST_APP2_PACKAGE_NAME,
                TEST_APP2_SECURE_ACTIVITY_CLASS_NAME
            ).putExtra(TestAppConstants.EXTRA_FINISH_ON_CLICK, finishOnClick)
            agent.startActivity(intent)
        }

    private fun addMirrorViewToHost(
        agent: TestAppAgent,
        interactive: Boolean,
        width: Int = ViewGroup.LayoutParams.MATCH_PARENT,
        height: Int = ViewGroup.LayoutParams.MATCH_PARENT,
    ): MirrorView {
        var mirrorView: MirrorView? = null
        computerControlRule.scenario.onActivity { activity ->
            mirrorView = MirrorView(activity).apply {
                agent.setSessionOn(this)
                setInteractive(interactive)
            }
            activity.setContentView(mirrorView, FrameLayout.LayoutParams(width, height))
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        // Mirror view initialization is asynchronous.
        SystemClock.sleep(MIRROR_VIEW_INITIALIZATION_TIMEOUT_MS)
        return mirrorView!!
    }

    private fun injectTouchToMirrorView(mirrorView: MirrorView, x: Float, y: Float) {
        val xy = IntArray(2)
        mirrorView.getLocationOnScreen(xy)
        val screenX = xy[0] + x
        val screenY = xy[1] + y

        val pointer = touchScreen.touchDown(screenX.toInt(), screenY.toInt())
        pointer.lift()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    // --- Touch Forwarding Tests (Non-Interactive) ---

    @Test
    fun nonInteractiveMirrorView_doesNotForwardInput_whenCallerBlocked() {
        launchBlockedSession().use { agent ->
            val mirrorView = addMirrorViewToHost(agent, interactive = false)
            injectTouchToMirrorView(mirrorView, 100f, 100f)
            testAppInteractions.assertNoAction<Action.Tap>()
        }
    }

    @Test
    fun nonInteractiveMirrorView_doesNotForwardInput_whenSuspended() {
        launchSuspendedSession().use { agent ->
            val mirrorView = addMirrorViewToHost(agent, interactive = false)
            injectTouchToMirrorView(mirrorView, 100f, 100f)
            testAppInteractions.assertNoAction<Action.Tap>()
        }
    }

    @Test
    fun nonInteractiveMirrorView_doesNotForwardInput_whenSecureContentBlocked() {
        launchSecureContentSession().use { agent ->
            val mirrorView = addMirrorViewToHost(agent, interactive = false)
            injectTouchToMirrorView(mirrorView, 100f, 100f)
            testAppInteractions.assertNoAction<Action.Tap>()
        }
    }

    // --- Touch Forwarding Tests (Interactive) ---

    @Test
    fun interactiveMirrorView_doesNotForwardInput_whenAlphaIsZeroPointOne() {
        launchSuspendedSession().use { agent ->
            val mirrorView = addMirrorViewToHost(agent, interactive = true)
            computerControlRule.scenario.onActivity { _ ->
                mirrorView.alpha = 0.1f
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            val width = mirrorView.width
            val height = mirrorView.height
            injectTouchToMirrorView(mirrorView, width / 2f, height / 2f)

            testAppInteractions.assertNoAction<Action.Tap>()
        }
    }

    @Test
    fun interactiveMirrorView_forwardsInput_whenCallerBlocked() {
        launchBlockedSession().use { agent ->
            val mirrorView = addMirrorViewToHost(agent, interactive = true)
            val width = mirrorView.width
            val height = mirrorView.height
            injectTouchToMirrorView(mirrorView, width / 2f, height / 2f)

            testAppInteractions.nextAction<Action.Tap>()
        }
    }

    @Test
    fun interactiveMirrorView_forwardsInput_whenSuspended() {
        launchSuspendedSession().use { agent ->
            val mirrorView = addMirrorViewToHost(agent, interactive = true)
            val width = mirrorView.width
            val height = mirrorView.height
            injectTouchToMirrorView(mirrorView, width / 2f, height / 2f)

            testAppInteractions.nextAction<Action.Tap>()
        }
    }

    @Test
    fun interactiveMirrorView_forwardsInput_whenSecureContentBlocked() {
        launchSecureContentSession().use { agent ->
            val mirrorView = addMirrorViewToHost(agent, interactive = true)
            val width = mirrorView.width
            val height = mirrorView.height
            // Tap center to finish SecureContentActivity
            injectTouchToMirrorView(mirrorView, width / 2f, height / 2f)

            // SecureContentActivity should finish, revealing MainActivity
            computerControlRule.windowManagerStateHelper.waitAndAssertActivityRemoved(
                TEST_APP2_SECURE_COMPONENT_NAME
            )
        }
    }

    @Test
    fun interactiveMirrorView_doesNotForwardInputWhenActive() {
        launchTestApp().use { agent ->
            // Session starts ACTIVE
            val mirrorView = addMirrorViewToHost(agent, interactive = true)
            injectTouchToMirrorView(mirrorView, 100f, 100f)

            // Touch should NOT be forwarded because agent is active and has control
            testAppInteractions.assertNoAction<Action.Tap>()
        }
    }

    // --- Screenshot Blocked After Interaction Tests ---

    @Test
    fun screenshotBlocked_afterUserInteraction_whenCallerBlocked() {
        launchBlockedSession().use { agent ->
            val imageBefore = agent.getScreenshot()
            assertThat(imageBefore).isNotNull()
            imageBefore?.close()

            val mirrorView = addMirrorViewToHost(agent, interactive = true)
            val width = mirrorView.width
            val height = mirrorView.height
            injectTouchToMirrorView(mirrorView, width / 2f, height / 2f)

            agent.assertScreenshotBlocked()
        }
    }

    @Test
    fun screenshotBlocked_afterUserInteraction_whenSuspended() {
        launchSuspendedSession().use { agent ->
            val imageBefore = agent.getScreenshot()
            assertThat(imageBefore).isNotNull()
            imageBefore?.close()

            val mirrorView = addMirrorViewToHost(agent, interactive = true)
            val width = mirrorView.width
            val height = mirrorView.height
            injectTouchToMirrorView(mirrorView, width / 2f, height / 2f)

            agent.assertScreenshotBlocked()
        }
    }

    @Test
    fun screenshotBlocked_afterUserInteraction_whenSecureContentBlocked() {
        launchSecureContentSession(finishOnClick = false).use { agent ->
            val imageBefore = agent.getScreenshot()
            assertThat(imageBefore).isNotNull()
            imageBefore?.close()

            val mirrorView = addMirrorViewToHost(agent, interactive = true)
            val width = mirrorView.width
            val height = mirrorView.height
            injectTouchToMirrorView(mirrorView, width / 2f, height / 2f)

            agent.assertScreenshotBlocked()
        }
    }

    @Test
    fun screenshotSuccessful_afterUnblocked_whenInitiallyBlockedAfterUserInteraction() {
        launchBlockedSession().use { agent ->
            val imageBefore = agent.getScreenshot()
            assertThat(imageBefore).isNotNull()
            imageBefore?.close()

            val mirrorView = addMirrorViewToHost(agent, interactive = true)
            val width = mirrorView.width
            val height = mirrorView.height
            injectTouchToMirrorView(mirrorView, width / 2f, height / 2f)

            agent.assertScreenshotBlocked()

            agent.assertInvokeOnActive {
                assertThat(agent.requestResume()).isTrue()
            }

            val imageAfter = agent.getScreenshot()
            assertThat(imageAfter).isNotNull()
            imageAfter?.close()
        }
    }

    @Test
    fun interactiveMirrorView_redirectsImeInput() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assumeTrue(
            MockImeSession.getUnavailabilityReason(instrumentation.context) == null
        )

        val mockImeSession = MockImeSession.create(
            instrumentation.context,
            instrumentation.uiAutomation,
            ImeSettings.Builder()
        )

        mockImeSession.use { imeSession ->
            val stream = imeSession.openEventStream()

            // Re-adopt permissions because MockImeSession.create drops them due to internal
            // runWithShellPermissionIdentity calls.
            instrumentation.uiAutomation.adoptShellPermissionIdentity(
                "android.permission.ACCESS_COMPUTER_CONTROL",
                "android.permission.POST_NOTIFICATIONS"
            )
            launchSuspendedSession(TEST_APP_APP_ACTIVITY_COMPONENT_NAME).use { agent ->
                val mirrorView = addMirrorViewToHost(agent, interactive = true)

                // Tap MirrorView to focus the virtual display
                val width = mirrorView.width
                val height = mirrorView.height
                injectTouchToMirrorView(mirrorView, width / 2f, height / 2f)

                // Request focus on TextField 1 programmatically
                val focusRequester = TestAppFocusRequester(context)
                focusRequester.requestFocus(TestAppConstants.TEXT_FIELD_1)

                // Verify MockIme receives onStartInput
                expectEvent(
                    stream,
                    editorMatcher("onStartInput", TestAppConstants.TEXT_FIELD_1),
                    MOCK_IME_TIMEOUT_MS
                )

                // Verify MockIme is shown on the host display
                val imeDisplayId = expectCommand(
                    stream,
                    imeSession.callGetDisplayId(),
                    MOCK_IME_TIMEOUT_MS
                )
                    .returnIntegerValue
                var hostDisplayId = Display.INVALID_DISPLAY
                computerControlRule.scenario.onActivity { activity ->
                    hostDisplayId = activity.display.displayId
                }
                assertThat(imeDisplayId).isEqualTo(hostDisplayId)

                // Commit text via IME
                imeSession.callCommitText("Hello Virtual Device", 1)

                // Verify AppActivity receives the text
                val textChange = testAppInteractions.nextAction<Action.TextFieldValueChange>()
                assertThat(textChange.textFieldId).isEqualTo(TestAppConstants.TEXT_FIELD_1)
                assertThat(textChange.text).isEqualTo("Hello Virtual Device")
            }
        }
    }

    @Test
    fun interactiveMirrorView_propagatesInsets() {
        launchSuspendedSession(TEST_APP_APP_ACTIVITY_COMPONENT_NAME).use { agent ->
            // Specify MirrorView layout size on first layout to 1/4 of session display size to
            // test scaling propagation.
            val displaySize = agent.getDisplaySize()
            val mirrorView = addMirrorViewToHost(
                agent,
                interactive = true,
                width = displaySize.width / 4,
                height = displaySize.height / 4,
            )
            val targetInsets = Insets.of(10, 20, 30, 40)

            computerControlRule.scenario.onActivity { activity ->
                // Calculate base insets using the helper function.
                val baseInsets = mirrorView.getViewBoundsAsWindowInsets()

                // Dispatch window insets combined with base insets.
                val totalInsets = Insets.add(targetInsets, Insets.max(Insets.NONE, baseInsets))
                val windowInsets = WindowInsets.Builder()
                    .setInsets(WindowInsets.Type.systemBars(), totalInsets)
                    .build()
                mirrorView.dispatchApplyWindowInsets(windowInsets)
            }

            // Verify testAppInteractions receives Action.WindowInsetsChanged with insets
            // scaled up by 4x.
            val expectedInsets = Insets.of(40, 80, 120, 160)
            testAppInteractions.nextAction<Action.WindowInsetsChanged> {
                it.insets == expectedInsets
            }
        }
    }

    companion object {
        private fun View.getViewBoundsAsWindowInsets(): Insets {
            val windowBounds = context.getSystemService(WindowManager::class.java)
                .currentWindowMetrics.bounds
            val location = IntArray(2)
            getLocationInWindow(location)
            return Insets.of(
                location[0] - windowBounds.left,
                location[1] - windowBounds.top,
                windowBounds.right - (location[0] + width),
                windowBounds.bottom - (location[1] + height)
            )
        }

        private const val TEST_APP_PACKAGE_NAME = "android.computercontrol.testapp"
        private val TEST_APP_COMPONENT_NAME =
            ComponentName(TEST_APP_PACKAGE_NAME, "android.computercontrol.testapp.app.MainActivity")
        private const val TEST_APP_APP_ACTIVITY_CLASS_NAME =
            "android.computercontrol.testapp.app.AppActivity"
        private val TEST_APP_APP_ACTIVITY_COMPONENT_NAME =
            ComponentName(TEST_APP_PACKAGE_NAME, TEST_APP_APP_ACTIVITY_CLASS_NAME)

        private const val TEST_APP2_PACKAGE_NAME = "android.computercontrol.testapp2"
        private val TEST_APP2_COMPONENT_NAME =
            ComponentName(TEST_APP2_PACKAGE_NAME, "android.computercontrol.testapp2.MainActivity")
        private const val TEST_APP2_SECURE_ACTIVITY_CLASS_NAME =
            "android.computercontrol.testapp2.SecureContentActivity"
        private val TEST_APP2_SECURE_COMPONENT_NAME =
            ComponentName(TEST_APP2_PACKAGE_NAME, TEST_APP2_SECURE_ACTIVITY_CLASS_NAME)

        private val HW_TIMEOUT_MULTIPLIER =
            SystemProperties.getInt("ro.hw_timeout_multiplier", 1)
        private val MOCK_IME_TIMEOUT_MS = 5000L * HW_TIMEOUT_MULTIPLIER
        private val MIRROR_VIEW_INITIALIZATION_TIMEOUT_MS = 1000L * HW_TIMEOUT_MULTIPLIER
    }
}
