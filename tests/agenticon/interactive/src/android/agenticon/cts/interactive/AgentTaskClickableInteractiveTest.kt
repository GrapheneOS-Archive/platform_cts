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
import android.agenticon.AgentTaskState
import android.agenticon.AgentTaskUpdate
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.OutcomeReceiver
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.bedstead.nene.TestApis
import com.android.compatibility.common.util.ApiTest
import com.android.interactive.Step
import com.android.interactive.annotations.Interactive
import com.android.interactive.steps.agenticon.ClickOnIconStep
import com.android.interactive.steps.agenticon.EnableSettingStep
import com.android.interactive.steps.agenticon.GetSettingValueStep
import com.android.interactive.steps.agenticon.VerifyAliasActivityAfterIconClickStep
import com.android.interactive.steps.agenticon.VerifyAliasActivityOpenedStep
import com.android.interactive.steps.agenticon.VerifyAnimatedIconStep
import com.android.interactive.steps.agenticon.VerifyBoxSurroundsEventAfterClickStep
import com.android.interactive.steps.agenticon.VerifyBoxSurroundsIconAfterClickStep
import com.android.interactive.steps.agenticon.VerifyDefaultEventTextVisibleAndClickStep
import com.android.interactive.steps.agenticon.VerifyEventTextVisibleAndClickStep
import com.android.interactive.steps.agenticon.VerifyExampleActivityAfterIconClickStep
import com.android.interactive.steps.agenticon.VerifyIconVisibleStep
import com.android.interactive.steps.agenticon.VerifyNoAppOpenOnClick
import com.android.interactive.steps.agenticon.VerifySettingsOpenedStep
import com.android.interactive.steps.agenticon.eventicons.ConfirmReadyToObserveEventStep
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executor
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Interactive CTS tests for the AgentIcon API when clicks are supported.
 *
 * All the test in this suite run with the test (instrumentation) application as an assistant.
 */
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON)
class AgentTaskClickableInteractiveTest {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context: Context = TestApis.context().instrumentationContext()
    private val statusBarManager: StatusBarManager =
        context.getSystemService(StatusBarManager::class.java)
    private val executor: Executor = context.mainExecutor
    private val emptyReceiver = object : OutcomeReceiver<AgentTaskOutcome, Throwable> {
        override fun onResult(result: AgentTaskOutcome) {}
        override fun onError(error: Throwable) {}
    }

    @Before
    fun setUp() {
        assumeTrue(
            "Agent Task Feature not supported on this device",
            statusBarManager.isAgentTaskFeatureSupported()
        )
        assumeTrue(
            "Agent task feature not clickable",
            statusBarManager.isAgentTaskLaunchSupported(),
        )
        TestApis.ui().goHome()
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
        "android.app.StatusBarManager#setAgentTask",
        "android.app.StatusBarManager#isAgentTaskLaunchSupported"
    ]
    )
    fun testSetAgentTaskEvent_displaysText_opensSettingsOnClick() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        TestApis.ui().goHome()

        val intent = Intent(Settings.ACTION_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val eventText = "Tap to open Settings"
        val event = AgentTaskEvent.Builder(eventText).setClickAction(pendingIntent).build()
        val update = AgentTaskUpdate.Builder().setAgentTaskEvent(event).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val textVisible = Step.execute(VerifyEventTextVisibleAndClickStep::class.java)
        assertTrue("Tester verified that the event text is visible", textVisible)

        val clickedAndOpened = Step.execute(VerifySettingsOpenedStep::class.java)
        assertTrue("Tester verified clicking the event opened Settings", clickedAndOpened)
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
        "android.app.StatusBarManager#setAgentTask",
        "android.app.StatusBarManager#isAgentTaskLaunchSupported"
    ]
    )
    fun testSetAgentTaskEvent_clickable_nullPendingIntent_opensDefault() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        TestApis.ui().goHome()

        val eventText = "Tap to open default"
        val event = AgentTaskEvent.Builder(eventText).build()
        val update = AgentTaskUpdate.Builder().setAgentTaskEvent(event).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val textVisible = Step.execute(VerifyDefaultEventTextVisibleAndClickStep::class.java)
        assertTrue("Tester verified that the event text is visible", textVisible)

        val clickedAndOpened = Step.execute(VerifyAliasActivityOpenedStep::class.java)
        assertTrue("Tester verified clicking the event opened Alias activity", clickedAndOpened)
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
        "android.app.StatusBarManager#setAgentTask",
        "android.app.StatusBarManager#isAgentTaskLaunchSupported"
    ]
    )
    fun testSetAgentTaskState_opensExampleActivityOnClick() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val intent = Intent(context, ExampleActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val icon = Icon.createWithResource(context, R.drawable.ic_test_spinning)
        val contentDescription = "Tap to open Example Activity"
        val state = AgentTaskState.Builder(icon, contentDescription)
            .setClickAction(pendingIntent)
            .build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val iconVisible = Step.execute(VerifyIconVisibleStep::class.java)
        assertTrue("Tester verified that the icon is visible", iconVisible)

        val clickedAndOpened = Step.execute(VerifyExampleActivityAfterIconClickStep::class.java)
        assertTrue("Tester verified clicking icon opened ExampleActivity", clickedAndOpened)
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
        "android.app.StatusBarManager#setAgentTask",
        "android.app.StatusBarManager#isAgentTaskLaunchSupported"
    ]
    )
    fun testSetAgentTaskState_nullPendingIntent_noActivityOpenOnClick() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val icon = Icon.createWithResource(context, R.drawable.ic_test_spinning)
        val contentDescription = "Tap to open Default Activity"
        val state = AgentTaskState.Builder(icon, contentDescription).build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val iconVisible = Step.execute(VerifyAnimatedIconStep::class.java)
        assertTrue("Tester verified that the icon is visible", iconVisible)

        Step.execute(ClickOnIconStep::class.java)

        val appNotOpened = Step.execute(VerifyNoAppOpenOnClick::class.java)
        assertTrue("Tester verified that no app was opened", appNotOpened)
    }

    @Test
    @Interactive
    @ApiTest(apis = ["android.app.StatusBarManager#setAgentTask"])
    fun testSetAgentTaskState_nullRequest_resetsToDefault() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val intent = Intent(context, ExampleActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val icon = Icon.createWithResource(context, R.drawable.ic_test_spinning)
        val state = AgentTaskState.Builder(icon, "Animated Icon State")
            .setClickAction(pendingIntent)
            .build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val passed = Step.execute(VerifyAnimatedIconStep::class.java)
        assertTrue("Tester verified that the animated icon is spinning", passed)

        statusBarManager.setAgentTask(null, executor, emptyReceiver)

        val iconVisible = Step.execute(VerifyIconVisibleStep::class.java)
        assertTrue("Tester verified that the icon is visible", iconVisible)

        val clickedAndOpened = Step.execute(VerifyAliasActivityAfterIconClickStep::class.java)
        assertTrue("Tester verified clicking icon opened ExampleActivity", clickedAndOpened)
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
            "android.app.StatusBarManager#setAgentTask",
        ]
    )
    fun testSetAgentTaskState_getsScreenBoundsOnClick() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val intent = Intent(
            context,
            AgentScreenLocationActivity::class.java,
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_MUTABLE
                    or PendingIntent.FLAG_UPDATE_CURRENT
                    or Intent.FILL_IN_SOURCE_BOUNDS
        )

        val icon = Icon.createWithResource(context, R.drawable.ic_test_spinning)
        val contentDescription = "Tap to open Bounds activity"
        val state = AgentTaskState.Builder(icon, contentDescription)
            .setClickAction(pendingIntent)
            .build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val iconVisible = Step.execute(VerifyIconVisibleStep::class.java)
        assertTrue("Tester verified that the icon is visible", iconVisible)

        val clickedAndBoundsShown = Step.execute(VerifyBoxSurroundsIconAfterClickStep::class.java)
        assertTrue(
            "Tester verified clicking icon opened new activity that shows the bounds",
            clickedAndBoundsShown
        )
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
            "android.app.StatusBarManager#setAgentTask",
        ]
    )
    fun testSetAgentTaskEvent_getsScreenBoundsOnClick() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        TestApis.ui().goHome()

        val intent = Intent(
            context,
            AgentScreenLocationActivity::class.java,
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_MUTABLE
                    or PendingIntent.FLAG_UPDATE_CURRENT
                    or Intent.FILL_IN_SOURCE_BOUNDS
        )

        Step.execute(ConfirmReadyToObserveEventStep::class.java)

        val eventText = "Tap to open"
        val event = AgentTaskEvent.Builder(eventText).setClickAction(pendingIntent).build()
        val update = AgentTaskUpdate.Builder().setAgentTaskEvent(event).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val clickedAndBoundsShown = Step.execute(VerifyBoxSurroundsEventAfterClickStep::class.java)
        assertTrue(
            "Tester verified clicking event opened new activity that shows the bounds",
            clickedAndBoundsShown
        )
    }
}
