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
package android.agenticon.cts.interactive

import android.agenticon.AgentTaskEvent
import android.agenticon.AgentTaskOutcome
import android.agenticon.AgentTaskUpdate
import android.app.StatusBarManager
import android.content.Context
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.OutcomeReceiver
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.bedstead.nene.TestApis
import com.android.compatibility.common.util.ApiTest
import com.android.interactive.Step
import com.android.interactive.annotations.Interactive
import com.android.interactive.steps.agenticon.EnableSettingStep
import com.android.interactive.steps.agenticon.GetSettingValueStep
import com.android.interactive.steps.agenticon.eventicons.ConfirmReadyToObserveEventStep
import com.android.interactive.steps.agenticon.eventicons.VerifyAllIconsAndTextStep
import com.android.interactive.steps.agenticon.eventicons.VerifyAllIconsNoTextStep
import com.android.interactive.steps.agenticon.eventicons.VerifyAnimatedRainbowBackgroundStep
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests for [AgentTaskEvent]. In particular, icons.
 *
 * All the test in this suite run with the test (instrumentation) application as an assistant.
 */
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON)
class AgentTaskEventInteractiveTest {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context: Context = TestApis.context().instrumentationContext()
    private val statusBarManager: StatusBarManager =
        context.getSystemService(StatusBarManager::class.java)
    private val executor: Executor = context.mainExecutor

    @Before
    fun setUp() {
        assumeTrue(
            "Agent Task Feature not supported on this device",
            statusBarManager.isAgentTaskFeatureSupported()
        )
        TestApis.ui().goHome()

        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        Step.execute(ConfirmReadyToObserveEventStep::class.java)
    }
    @Test
    @Interactive
    @ApiTest(apis = ["android.agenticon.AgentTaskEvent.Builder#setBackground"])
    fun testSetAgentTaskEvent_background() {
        val countDownLatch = CountDownLatch(1)
        val receiver = LatchedReceiver(countDownLatch)

        val background = Icon.createWithResource(context, R.drawable.ic_pill_animated_background)
        val event = AgentTaskEvent.Builder("Test")
            .setBackground(background)
            .build()
        val update = AgentTaskUpdate.Builder().setAgentTaskEvent(event).build()

        statusBarManager.setAgentTask(update, executor, receiver)

        val passed = Step.execute(VerifyAnimatedRainbowBackgroundStep::class.java)
        assertTrue("Tester verified that the background is correct", passed)

        val eventShown = countDownLatch.await(latchTimeOutMillis, TimeUnit.MILLISECONDS)
        assertTrue("Event shown to user", eventShown)
    }

    @Test
    @Interactive
    @ApiTest(apis = ["android.agenticon.AgentTaskEvent.Builder#setBackground"])
    fun testSetAgentTaskEvent_background_uri() {
        val countDownLatch = CountDownLatch(1)
        val receiver = LatchedReceiver(countDownLatch)

        val uri = Uri.parse(
            "android.resource://${context.packageName}/${R.drawable.ic_pill_animated_background}"
        )
        val background = Icon.createWithContentUri(uri)
        val event = AgentTaskEvent.Builder("Test")
            .setBackground(background)
            .build()
        val update = AgentTaskUpdate.Builder().setAgentTaskEvent(event).build()

        statusBarManager.setAgentTask(update, executor, receiver)

        val passed = Step.execute(VerifyAnimatedRainbowBackgroundStep::class.java)
        assertTrue("Tester verified that the background is correct", passed)

        val eventShown = countDownLatch.await(latchTimeOutMillis, TimeUnit.MILLISECONDS)
        assertTrue("Event shown to user", eventShown)
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#setLeadingIcons",
            "android.agenticon.AgentTaskEvent.Builder#setTrailingIcons"
        ]
    )
    fun testSetAgentTaskEvent_leading_trailingIcons() {
        val countDownLatch = CountDownLatch(1)
        val receiver = LatchedReceiver(countDownLatch)

        val background = Icon.createWithResource(context, R.drawable.bg_gray)
        // This icon is white to contrast with the background
        val leadingPlayIcon = Icon.createWithResource(context, R.drawable.ic_agent_task_play_white)
        val trailingRedTargetIcon = Icon.createWithResource(context, R.drawable.ic_nine_red_target)
        val trailingYellowStarIcon = Icon.createWithResource(
            context,
            R.drawable.ic_raster_yellow_star
        )
        val trailingBlueStarIcon = Icon.createWithResource(context, R.drawable.ic_raster_blue_star)

        val event = AgentTaskEvent.Builder("Test")
            .setBackground(background)
            .setLeadingIcons(listOf(leadingPlayIcon))
            .setTrailingIcons(
                listOf(trailingRedTargetIcon, trailingYellowStarIcon, trailingBlueStarIcon)
            )
            .build()
        val update = AgentTaskUpdate.Builder().setAgentTaskEvent(event).build()

        statusBarManager.setAgentTask(update, executor, receiver)

        val passed = Step.execute(VerifyAllIconsAndTextStep::class.java)
        assertTrue("Tester verified that the icons and text are correct", passed)

        val eventShown = countDownLatch.await(latchTimeOutMillis, TimeUnit.MILLISECONDS)
        assertTrue("Event shown to user", eventShown)
    }

    @Test
    @Interactive
    @ApiTest(apis = ["android.agenticon.AgentTaskEvent.Builder#Builder"])
    fun testSetAgentTaskEvent_leading_trailingIcons_noText() {
        val countDownLatch = CountDownLatch(1)
        val receiver = LatchedReceiver(countDownLatch)

        val background = Icon.createWithResource(context, R.drawable.bg_gray)
        // This icon is white to contrast with the background
        val leadingPlayIcon = Icon.createWithResource(context, R.drawable.ic_agent_task_play_white)
        val trailingRedTargetIcon = Icon.createWithResource(context, R.drawable.ic_nine_red_target)
        val trailingYellowStarIcon = Icon.createWithResource(
            context,
            R.drawable.ic_raster_yellow_star
        )
        val trailingBlueStarIcon = Icon.createWithResource(context, R.drawable.ic_raster_blue_star)

        val event = AgentTaskEvent.Builder(
            /*leadingIcons=*/
            listOf(leadingPlayIcon),
            /*trailingIcons=*/
            listOf(trailingRedTargetIcon, trailingYellowStarIcon, trailingBlueStarIcon),
        )
            .setBackground(background)
            .build()
        val update = AgentTaskUpdate.Builder().setAgentTaskEvent(event).build()

        statusBarManager.setAgentTask(update, executor, receiver)

        val passed = Step.execute(VerifyAllIconsNoTextStep::class.java)
        assertTrue("Tester verified that the icons and text are correct", passed)

        val eventShown = countDownLatch.await(latchTimeOutMillis, TimeUnit.MILLISECONDS)
        assertTrue("Event shown to user", eventShown)
    }

    private class LatchedReceiver(
        val latch: CountDownLatch
    ) : OutcomeReceiver<AgentTaskOutcome, Throwable> {
        override fun onResult(result: AgentTaskOutcome) {
            if (result.isEventShown) {
                latch.countDown()
            } else {
                fail("Event not shown")
            }
        }

        override fun onError(error: Throwable) {
            fail("Error on setAgentTask")
        }
    }

    private companion object {
        const val latchTimeOutMillis = 10_000L
    }
}
