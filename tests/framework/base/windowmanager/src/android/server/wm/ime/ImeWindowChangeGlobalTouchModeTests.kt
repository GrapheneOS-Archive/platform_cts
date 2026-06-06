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

package android.server.wm.ime

import android.Manifest
import android.app.Activity
import android.app.ActivityOptions
import android.app.UiAutomation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.SystemClock
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.server.wm.ActivityManagerTestBase
import android.server.wm.BuildUtils.HW_TIMEOUT_MULTIPLIER
import android.server.wm.CtsWindowInfoUtils
import android.view.InputEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.PollingCheck
import com.android.compatibility.common.util.SystemUtil
import com.android.cts.input.BlockingQueueEventVerifier
import com.android.cts.input.UinputTouchScreen
import com.android.cts.input.inputeventmatchers.withMotionAction
import com.android.cts.mockime.ImeEventStream
import com.android.cts.mockime.ImeEventStreamTestUtils.editorMatcher
import com.android.cts.mockime.ImeEventStreamTestUtils.expectCommand
import com.android.cts.mockime.ImeEventStreamTestUtils.expectEvent
import com.android.cts.mockime.ImeEventStreamTestUtils.expectEventWithKeyValue
import com.android.cts.mockime.ImeSettings
import com.android.cts.mockime.MockImeSession
import com.android.window.flags.Flags
import java.time.Duration
import java.util.concurrent.LinkedBlockingQueue
import org.junit.After
import org.junit.Assert
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@MediumTest
@ApiTest(
    apis = ["android.view.WindowManager.LayoutParams#setCanChangeGlobalTouchMode",
    "android.view.WindowManager.LayoutParams#canChangeGlobalTouchMode"]
)
@RequiresFlagsEnabled(Flags.FLAG_CAN_CONTROL_TOUCH_MODE_API)
class ImeWindowChangeGlobalTouchModeTests : ActivityManagerTestBase() {
    @get:Rule
    val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private lateinit var touchScreen: UinputTouchScreen

    @Before
    fun setup() {
        val displayManager =
            context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val display = displayManager.getDisplay(mainDisplayId)!!
        touchScreen = UinputTouchScreen(instrumentation, display)
    }

    @After
    fun tearDown() {
        instrumentation.resetInTouchMode()
        if (this::touchScreen.isInitialized) {
            touchScreen.close()
        }
    }

    @Test
    fun canChangeGlobalTouchModeFalse_touchModeInitiallyDisabled_ImeDoesNotChangeTouchMode() {
        launchActivityWithMockImeChangingGlobalTouchMode(false, uiAutomation) {
            activity ->
                // Set touch mode to false.
                setInitialTouchModeState(activity, false)

                touchActivityCenterOfDisplay(activity)

                // Expect no state change while polling.
                assertConditionStays{!activity.window.decorView.isInTouchMode}
        }
    }

    @Test
    fun canChangeGlobalTouchModeFalse_touchModeInitiallyEnabled_ImeDoesNotChangeTouchMode() {
        launchActivityWithMockImeChangingGlobalTouchMode(false, uiAutomation) {
            activity ->
                setInitialTouchModeState(activity, true)

                touchActivityCenterOfDisplay(activity)

                // Expect no state change while polling.
                assertConditionStays{activity.window.decorView.isInTouchMode}
            }
    }

    @Test
    fun canChangeGlobalTouchModeTrue_touchModeInitiallyDisabled_ImeChangesTouchMode() {
        launchActivityWithMockImeChangingGlobalTouchMode(true, uiAutomation) {
            activity ->
                setInitialTouchModeState(activity, false)

                touchActivityCenterOfDisplay(activity)

                // Verify that the activity is in touch mode.
                PollingCheck.waitFor(
                    { activity.window.decorView.isInTouchMode },
                    "Activity should be in touch mode after IME touch"
                )
        }
    }

    @Test
    fun canChangeGlobalTouchModeTrue_touchModeInitiallyEnabled_staysInTouchMode() {
        launchActivityWithMockImeChangingGlobalTouchMode(true, uiAutomation) {
            activity ->
                setInitialTouchModeState(activity, true)

                touchActivityCenterOfDisplay(activity)

                assertConditionStays{activity.window.decorView.isInTouchMode}
        }
    }

    @Test
    fun nonImeWindow_canChangeGlobalTouchModeFalse_alwaysChangesGlobalTouchMode() {
        val bundle = ActivityOptions.makeBasic().setLaunchDisplayId(mainDisplayId).toBundle()
        SystemUtil.runWithShellPermissionIdentity({
            ActivityScenario.launch(Activity::class.java, bundle).use { activityScenario ->
                instrumentation.waitForIdleSync()
                setInitialTouchModeStateDisabledWithActivityScenario(activityScenario)

                lateinit var activity: Activity
                activityScenario.onActivity {
                    activity = it
                }

                assertViewIsStableAndFocused(activity.window.decorView)

                activityScenario.onActivity {
                    activity = it
                    Assert.assertFalse(
                        "Activity should be in non-touch mode",
                        it.window.decorView.isInTouchMode
                    )
                    var layoutParams: WindowManager.LayoutParams = it.window.attributes
                    // For non-ime windows, this will no-op and touch mode will still be modified.
                    layoutParams.setCanChangeGlobalTouchMode(false)
                    it.window.attributes = layoutParams
                    // Should return true since the window type is not INPUT_METHOD.
                    Assert.assertTrue(it.window.attributes.canChangeGlobalTouchMode())
                }

                touchActivityAndVerifyTouchReceived(activity)

                // Wait for the activity to update and verify its touch mode state after
                // touching it.
                PollingCheck.waitFor {
                    var result = false
                    activityScenario.onActivity {
                        result = it.window.decorView.isInTouchMode
                    }
                    result
                }
            }
        }, Manifest.permission.INTERNAL_SYSTEM_WINDOW, Manifest.permission.ACCESS_SURFACE_FLINGER)
    }

    @Test
    fun nonImeWindow_canChangeGlobalTouchModeTrue_alwaysChangesGlobalTouchMode() {
        val bundle = ActivityOptions.makeBasic().setLaunchDisplayId(mainDisplayId).toBundle()
        SystemUtil.runWithShellPermissionIdentity({
            ActivityScenario.launch(Activity::class.java, bundle).use { activityScenario ->
                instrumentation.waitForIdleSync()
                setInitialTouchModeStateDisabledWithActivityScenario(activityScenario)

                lateinit var activity: Activity
                activityScenario.onActivity {
                   activity = it
                }

                assertViewIsStableAndFocused(activity.window.decorView)

                activityScenario.onActivity {
                    activity = it
                    Assert.assertFalse(
                        "Activity should be in non-touch mode",
                        it.window.decorView.isInTouchMode
                    )
                    var layoutParams: WindowManager.LayoutParams = it.window.attributes
                    // For non-ime windows, this will no-op and touch mode will still be modified.
                    layoutParams.setCanChangeGlobalTouchMode(true)
                    it.window.attributes = layoutParams
                    // Should return true since the window type is not INPUT_METHOD.
                    Assert.assertTrue(it.window.attributes.canChangeGlobalTouchMode())
                }

                touchActivityAndVerifyTouchReceived(activity)

                // Wait for the activity to update and verify its touch mode state after
                // touching it.
                PollingCheck.waitFor {
                    var result = false
                    activityScenario.onActivity {
                        result = it.window.decorView.isInTouchMode
                    }
                    result
                }
            }
        }, Manifest.permission.INTERNAL_SYSTEM_WINDOW, Manifest.permission.ACCESS_SURFACE_FLINGER)
    }

    // The MockIme used is configured with FullscreenModePolicy.FORCE_FULLSCREEN and therefore
    // touching anywhere within the activity should also touch the MockIme if opened.
    private fun touchActivityCenterOfDisplay(activity: Activity) {
        val bounds = activity.windowManager.currentWindowMetrics.bounds
        val x = bounds.centerX()
        val y = bounds.centerY()

        val pointer = touchScreen.touchDown(x, y)
        pointer.lift()
        pointer.close()
    }

    private fun touchActivityAndVerifyTouchReceived(activity: Activity) {
        val eventsInView = LinkedBlockingQueue<InputEvent>()
        val view = activity.window.decorView
        view.setOnTouchListener { _, event ->
            eventsInView.add(MotionEvent.obtain(event))
        }
        val verifier = BlockingQueueEventVerifier(eventsInView)

        touchActivityCenterOfDisplay(activity)

        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_DOWN))
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_UP))
    }

    private fun launchActivityWithMockImeChangingGlobalTouchMode(
        canChangeGlobalTouchMode: Boolean,
        uiAutomation: UiAutomation,
        action: (
            activity: ImeTestActivity,
        ) -> Unit
    ) {
        MockImeSession.create(
            context,
            uiAutomation,
            ImeSettings.Builder().setCanChangeGlobalTouchMode(canChangeGlobalTouchMode)
                .setFullscreenModePolicy(ImeSettings.FullscreenModePolicy.FORCE_FULLSCREEN)
        ).use { imeSession ->
            createManagedTestActivitySession<ImeTestActivity>().use { activitySession ->
                // Launch the activity that contains an EditText.
                activitySession.launchTestActivityOnDisplaySync(
                    ImeTestActivity::class.java,
                    mainDisplayId
                )
                val activity = activitySession.activity as ImeTestActivity

                assertViewIsStableAndFocused(activity.window.decorView)

                val stream = imeSession.openEventStream()
                expectEvent(
                    stream,
                    editorMatcher(
                        "onStartInput",
                        activity.editText.getPrivateImeOptions()
                    ),
                    TIMEOUT
                )

                // Show the IME
                showSoftInputAndAssertImeShownOnDisplay(mainDisplayId, activitySession, stream)
                instrumentation.waitForIdleSync()

                // Verify that the IME can change touch mode state matches the expected state.
                val canChangeGlobalTouchModeEvent =
                    expectCommand(stream, imeSession.callCanChangeGlobalTouchMode(), TIMEOUT)
                Assert.assertEquals(
                    "MockIme canChangeGlobalTouchMode should match the requested value",
                    canChangeGlobalTouchMode,
                    canChangeGlobalTouchModeEvent.returnBooleanValue
                )
                action(activity)
            }
        }
    }

    @Throws(Exception::class)
    private fun showSoftInputAndAssertImeShownOnDisplay(
        displayId: Int,
        activitySession: TestActivitySession<out ImeTestActivity>,
        stream: ImeEventStream
    ) {
        val activity: ImeTestActivity = activitySession.getActivity()
        activitySession.runOnMainSyncAndWait(Runnable { activity.showSoftInput() })
        expectEvent(
            stream,
            editorMatcher(
                "onStartInputView",
                activity.editText.getPrivateImeOptions()
            ),
            TIMEOUT
        )

        // Wait until the IME window visibility changes to VISIBLE.
        expectEventWithKeyValue(
            stream,
            "onWindowVisibilityChanged",
            "visible",
            View.VISIBLE,
            TIMEOUT
        )

        // Assert the IME is shown on the expected display.
        mWmState.waitAndAssertImeWindowShownOnDisplay(displayId)
    }

    // The activity may be launched with either TouchMode enabled or disabled by default, so this
    // handles the case when the tests initially sets the TouchMode state.
    private fun setInitialTouchModeState(activity: Activity, enableTouchMode: Boolean) {
        val prevIsInTouchMode = activity.window.decorView.isInTouchMode
        instrumentation.setInTouchMode(enableTouchMode)
        if (enableTouchMode) {
            // There is some delay with the IPC calls when setting the global TouchMode state,
            // so either poll for a state change or assert the state does not change based on the
            // previous TouchMode state.
            if (prevIsInTouchMode) {
                assertConditionStays{activity.window.decorView.isInTouchMode}
            } else {
                // We expect a state change, so poll until the state is changed.
                PollingCheck.waitFor(
                    { activity.window.decorView.isInTouchMode },
                    "Activity should be in touch mode"
                )
            }
        } else {
            // There may be some delay with the IPC calls when setting the global TouchMode state,
            // so either poll for a state change or assert the state does not change.
            if (prevIsInTouchMode) {
                PollingCheck.waitFor(
                    { !activity.window.decorView.isInTouchMode },
                    "Activity should not be in touch mode"
                )
            } else {
                // No state change to be expected, so poll to confirm.
                assertConditionStays{!activity.window.decorView.isInTouchMode}
            }
        }
    }

    // The activity may be launched with either TouchMode enabled or disabled by default, so this
    // handles the case when the tests initially sets the TouchMode state to be disabled.
    private fun setInitialTouchModeStateDisabledWithActivityScenario(
        scenario: ActivityScenario<out Activity>
    ) {
        var prevIsInTouchMode = false
        scenario.onActivity {
            prevIsInTouchMode = it.window.decorView.isInTouchMode
        }
        instrumentation.setInTouchMode(false)
        // There is some delay with the IPC calls when setting the global TouchMode state,
        // so either poll for a state change or assert the state does not change based on the
        // previous TouchMode state.
        if (prevIsInTouchMode) {
            PollingCheck.waitFor{
                var result = false
                scenario.onActivity {
                    result = !it.window.decorView.isInTouchMode
                }
                result
            }
        } else {
            assertConditionStays{
                var result = false
                scenario.onActivity {
                    result = !it.window.decorView.isInTouchMode
                }
                result
            }
        }
    }

    private fun assertConditionStays(condition: () -> Boolean) {
        var remaining: Duration = TIMEOUT
        try {
            while (true) {
                if (remaining.isNegative()) {
                    return
                }
                Assert.assertTrue(condition())
                Thread.sleep(TIME_SLICE)
                remaining = remaining.minus(TIME_SLICE)
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw RuntimeException("assertConditionStays failed", e)
        }
    }

    class ImeTestActivity : Activity() {
        private lateinit var localEditText: EditText

        protected override fun onCreate(icicle: Bundle?) {
            super.onCreate(icicle)
            localEditText = EditText(this)
            localEditText.setHint("Enter text here")
            // Set private IME option for editorMatcher to identify which TextView received
            // onStartInput event.
            resetPrivateImeOptionsIdentifier()
            val layout = LinearLayout(this)
            layout.addView(localEditText)
            localEditText.requestFocus()
            setContentView(layout)
        }

        fun showSoftInput() {
            val imm: InputMethodManager =
                getSystemService(InputMethodManager::class.java)!!
            imm.showSoftInput(localEditText, 0)
        }

        fun resetPrivateImeOptionsIdentifier() {
            localEditText.setPrivateImeOptions(
                javaClass.getName() + "/" + SystemClock.elapsedRealtimeNanos()
            )
        }

        val editText: EditText
            get() = localEditText
    }

    companion object {
        private val instrumentation = InstrumentationRegistry.getInstrumentation()
        private val uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation()

        private val context: Context = instrumentation.targetContext
        private val TIMEOUT = Duration.ofSeconds(5L * HW_TIMEOUT_MULTIPLIER)
        private val TIME_SLICE = Duration.ofMillis(50)

        private fun assertViewIsStableAndFocused(view: View) {
            Assert.assertTrue(CtsWindowInfoUtils.waitForStableWindowGeometry(TIMEOUT))
            // Waiting for the window to be focused is a good enough proxy to determine if the
            // window is ready for input injection. Waiting for stable window geometry before
            // this check is necessary to ensure that no other window transitions occur before
            // waiting for the focus.
            PollingCheck.waitFor({ view.hasWindowFocus() }, "Activity should have window focus")
        }
    }
}
