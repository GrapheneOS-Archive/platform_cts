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
import com.android.interactive.steps.agenticon.VerifyAnimatedIconStep
import com.android.interactive.steps.agenticon.VerifyEventTextVisibleAndClickStep
import com.android.interactive.steps.agenticon.VerifyNoAppOpenOnClick
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executor
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Interactive CTS tests for the AgentIcon API when clicks are not supported.
 *
 * All the test in this suite run with the test (instrumentation) application as an assistant.
 */
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON)
class AgentTaskNotClickableInteractiveTest {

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
        assumeFalse(
            "Agent task feature clickable",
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
     fun testSetAgentTaskEvent_displaysText_notClickable() {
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

        val appNotOpened = Step.execute(VerifyNoAppOpenOnClick::class.java)
        assertTrue("Tester verified that no app was opened", appNotOpened)
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
        "android.app.StatusBarManager#setAgentTask",
        "android.app.StatusBarManager#isAgentTaskLaunchSupported"
    ]
    )
    fun testSetAgentTaskState_notClickable_noActivityOpenOnClick() {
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

        val iconVisible = Step.execute(VerifyAnimatedIconStep::class.java)
        assertTrue("Tester verified that the icon is visible", iconVisible)

        Step.execute(ClickOnIconStep::class.java)

        val appNotOpened = Step.execute(VerifyNoAppOpenOnClick::class.java)
        assertTrue("Tester verified that no app was opened", appNotOpened)
    }
}
