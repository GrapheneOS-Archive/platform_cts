/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package android.input.cts

import android.graphics.Point
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.android.cts.input.BlockingQueueEventVerifier
import com.android.cts.input.CaptureEventActivity
import com.android.cts.input.EvdevInputEventCodes.Companion.BTN_LEFT
import com.android.cts.input.EvdevInputEventCodes.Companion.BTN_TOUCH
import com.android.cts.input.EvdevInputEventCodes.Companion.BTN_TOOL_FINGER
import com.android.cts.input.UinputTouchPad
import com.android.cts.input.VirtualDisplayActivityScenario
import com.android.cts.input.inputeventmatchers.withMotionAction
import com.android.cts.input.inputeventmatchers.withRelativeMotion
import org.hamcrest.CoreMatchers.allOf
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import kotlin.random.Random

@MediumTest
@RunWith(AndroidJUnit4::class)
class TouchpadGestureTest {
    private lateinit var touchpad: UinputTouchPad
    private lateinit var verifier: BlockingQueueEventVerifier
    private lateinit var activity: CaptureEventActivity

    private val TAG = "TouchpadGestureTest"

    @get:Rule
    val testName = TestName()

    @get:Rule
    val virtualDisplayRule = VirtualDisplayActivityScenario.Rule<CaptureEventActivity>(testName)

    @Before
    fun setUp() {
        activity = virtualDisplayRule.activity
        verifier = activity.verifier
        touchpad = UinputTouchPad(
            InstrumentationRegistry.getInstrumentation(),
            virtualDisplayRule.virtualDisplay.display
        )
    }

    @After
    fun tearDown() {
        if (this::touchpad.isInitialized) {
            touchpad.close()
        }
    }

    private fun getArbitraryTouchpadPoint(): Point {
        val randomX = Random.nextInt(10, 100)
        val randomY = Random.nextInt(10, 400)
        return Point(randomX, randomY)
    }

    private fun pressButton(slotId: Int, location: Point) {
        touchpad.sendDown(slotId, location)
        touchpad.sendBtn(BTN_TOOL_FINGER, true)
        touchpad.sendBtn(BTN_TOUCH, true)
        touchpad.sendBtn(BTN_LEFT, true)
        touchpad.sync()
    }

    private fun releaseButton(slotId: Int) {
        touchpad.sendBtn(BTN_LEFT, false)
        touchpad.sendUp(slotId)
        touchpad.sendBtn(BTN_TOOL_FINGER, false)
        touchpad.sendBtn(BTN_TOUCH, false)
        touchpad.sync()
    }

    private fun consumeOptionalHoverEvents() {
        if (verifier.acceptOptionalMotion(withMotionAction(MotionEvent.ACTION_HOVER_ENTER)) != null)
        {
            verifier.assertReceivedMotion(allOf(
                withMotionAction(MotionEvent.ACTION_HOVER_MOVE),
                withRelativeMotion(0, 0)
            ))
            verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_HOVER_EXIT))
        }
    }

    @CddTest(requirement = "7.2.5/C-1-3")
    @Test
    fun testTap_ReportedAsDownUp() {
        val clickPoint = getArbitraryTouchpadPoint()

        pressButton(0, clickPoint)
        consumeOptionalHoverEvents()
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_DOWN))
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_BUTTON_PRESS))

        releaseButton(0)
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_BUTTON_RELEASE))
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_UP))
    }

    @CddTest(requirement = "7.2.5/C-1-4")
    @Test
    fun testDoubleTap_ReportedAsTwoClicks() {
        val clickPoint = getArbitraryTouchpadPoint()

        pressButton(0, clickPoint)
        consumeOptionalHoverEvents()
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_DOWN))
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_BUTTON_PRESS))

        releaseButton(0)
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_BUTTON_RELEASE))
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_UP))

        pressButton(0, clickPoint)
        consumeOptionalHoverEvents()
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_DOWN))
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_BUTTON_PRESS))

        releaseButton(0)
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_BUTTON_RELEASE))
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_UP))
    }

    @CddTest(requirement = "7.2.5/C-1-6")
    @Test
    fun testFlingGesture_DirectionalCheck() {
        val start = getArbitraryTouchpadPoint()
        val stepPx = 10

        pressButton(0, start)
        consumeOptionalHoverEvents()
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_DOWN))
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_BUTTON_PRESS))

        var currentX = start.x
        var lastEventX = start.x.toFloat()

        for (i in 1..5) {
            currentX += stepPx
            val target = Point(currentX, start.y)
            touchpad.sendMove(0, target)
            touchpad.sync()

            val moveEvent = verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_MOVE))
            if (i == 1) {
                assertTrue("Initial move must be to the right", moveEvent.x > start.x)
            } else {
                assertTrue("Fling gesture should continue moving to the right",
                    moveEvent.x >= lastEventX)
            }
            lastEventX = moveEvent.x
        }

        releaseButton(0)

        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_BUTTON_RELEASE))
        verifier.assertReceivedMotion(withMotionAction(MotionEvent.ACTION_UP))
    }
}
