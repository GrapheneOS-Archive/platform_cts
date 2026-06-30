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
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import com.android.interactive.steps.agenticon.EnableSettingStep
import com.android.interactive.steps.agenticon.GetCanSetTaskAgentStep
import com.android.interactive.steps.agenticon.GetSettingValueStep
import com.android.interactive.steps.agenticon.GoToSettingsAndToggleOffStep
import com.android.interactive.steps.agenticon.GoToSettingsAndToggleOnStep
import com.android.interactive.steps.agenticon.VerifyAliasActivityAfterIconClickStep
import com.android.interactive.steps.agenticon.VerifyAnimatedIconStep
import com.android.interactive.steps.agenticon.VerifyEventTextVisibleAndClickStep
import com.android.interactive.steps.agenticon.VerifyExampleActivityAfterIconClickStep
import com.android.interactive.steps.agenticon.VerifyExampleActivityOpenedStep
import com.android.interactive.steps.agenticon.VerifyExampleEventTextVisibleAndClickStep
import com.android.interactive.steps.agenticon.VerifyIconAndTextVisibleStep
import com.android.interactive.steps.agenticon.VerifyIconVisibleStep
import com.android.interactive.steps.agenticon.VerifySettingsOpenedStep
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executor
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Interactive CTS tests for the AgentIcon API.
 *
 * All the test in this suite run with the test (instrumentation) application as an assistant.
 */
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON)
class AgentTaskInteractiveTest {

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
        TestApis.ui().goHome()
    }

    @Test
    @Interactive
    // TODO(b/525112978) @CddTest(requirement = "Exposes a user setting")
    @ApiTest(apis = ["android.app.StatusBarManager#canSetTaskAgent"])
    fun testUserSetting_togglesUnderlyingSetting() {
        Step.execute(GoToSettingsAndToggleOffStep::class.java)

        assertThat(Step.execute(GetSettingValueStep::class.java)).isFalse()
        assertThat(Step.execute(GetCanSetTaskAgentStep::class.java)).isFalse()

        Step.execute(GoToSettingsAndToggleOnStep::class.java)

        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()
        assertThat(Step.execute(GetCanSetTaskAgentStep::class.java)).isTrue()
    }

    @Test
    @Interactive
    @ApiTest(apis = ["android.app.StatusBarManager#canSetTaskAgent"])
    fun testComponentDisabled_cannotSetAgentTask() {
        val component = ComponentName(
            "android.agenticon.cts.interactive",
            "android.agenticon.cts.interactive.AgentTaskAlias"
        )
        val packageManager = context.packageManager

        packageManager.setComponentEnabledSetting(
            component,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP or PackageManager.SYNCHRONOUS
        )
        assertThat(Step.execute(GetCanSetTaskAgentStep::class.java)).isFalse()

        packageManager.setComponentEnabledSetting(
            component,
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, // enabled by default
            PackageManager.DONT_KILL_APP or PackageManager.SYNCHRONOUS
        )
        assertThat(Step.execute(GetCanSetTaskAgentStep::class.java)).isTrue()
    }

    @Test
    @Interactive
    @ApiTest(apis = ["android.app.StatusBarManager#setAgentTask"])
    fun testSetAgentTaskState_displaysIcon() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val intent = Intent(context, ExampleActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val icon = Icon.createWithResource(context, R.drawable.ic_test_icon)
        val state = AgentTaskState.Builder(icon, "Test State Description", pendingIntent).build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val passed = Step.execute(VerifyIconVisibleStep::class.java)
        assertTrue("Tester verified that the icon is visible", passed)
    }

    @Test
    @Interactive
    @ApiTest(apis = ["android.app.StatusBarManager#setAgentTask"])
    fun testSetAgentTaskState_displaysAnimatedIcon() {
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
        val state = AgentTaskState.Builder(icon, "Animated Icon State", pendingIntent).build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val passed = Step.execute(VerifyAnimatedIconStep::class.java)
        assertTrue("Tester verified that the animated icon is spinning", passed)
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
        val state = AgentTaskState.Builder(icon, "Animated Icon State", pendingIntent).build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val passed = Step.execute(VerifyAnimatedIconStep::class.java)
        assertTrue("Tester verified that the animated icon is spinning", passed)

        statusBarManager.setAgentTask(null, executor, emptyReceiver)

        val textVisible = Step.execute(VerifyIconVisibleStep::class.java)
        assertTrue("Tester verified that the icon is visible", textVisible)

        val clickedAndOpened = Step.execute(VerifyAliasActivityAfterIconClickStep::class.java)
        assertTrue("Tester verified clicking icon opened AliasActivity", clickedAndOpened)
    }

    @Test
    @Interactive
    @ApiTest(apis = ["android.app.StatusBarManager#setAgentTask"])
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
        val event = AgentTaskEvent.Builder(eventText, pendingIntent).build()
        val update = AgentTaskUpdate.Builder().setAgentTaskEvent(event).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val textVisible = Step.execute(VerifyEventTextVisibleAndClickStep::class.java)
        assertTrue("Tester verified that the event text is visible", textVisible)

        val clickedAndOpened = Step.execute(VerifySettingsOpenedStep::class.java)
        assertTrue("Tester verified clicking the event opened Settings", clickedAndOpened)
    }

    @Test
    @Interactive
    @ApiTest(apis = ["android.app.StatusBarManager#setAgentTask"])
    fun testSetAgentTaskEvent_opensExampleActivityOnClick() {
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

        val eventText = "Tap to open Example Activity"
        val event = AgentTaskEvent.Builder(eventText, pendingIntent).build()
        val update = AgentTaskUpdate.Builder().setAgentTaskEvent(event).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val textVisible = Step.execute(VerifyExampleEventTextVisibleAndClickStep::class.java)
        assertTrue("Tester verified that the event text is visible", textVisible)

        val clickedAndOpened = Step.execute(VerifyExampleActivityOpenedStep::class.java)
        assertTrue("Tester verified clicking event opened ExampleActivity", clickedAndOpened)
    }

    @Test
    @Interactive
    @ApiTest(apis = ["android.app.StatusBarManager#setAgentTask"])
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
        val state = AgentTaskState.Builder(icon, contentDescription, pendingIntent).build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val textVisible = Step.execute(VerifyIconVisibleStep::class.java)
        assertTrue("Tester verified that the icon is visible", textVisible)

        val clickedAndOpened = Step.execute(VerifyExampleActivityAfterIconClickStep::class.java)
        assertTrue("Tester verified clicking icon opened ExampleActivity", clickedAndOpened)
    }

    @Test
    @Interactive
    @ApiTest(apis = ["android.app.StatusBarManager#setAgentTask"])
    fun testSetAgentTaskStateAndEvent_displaysBoth() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val intent = Intent(context, ExampleActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val icon = Icon.createWithResource(context, R.drawable.ic_test_icon)
        val state = AgentTaskState.Builder(icon, "State Description", pendingIntent).build()
        val event = AgentTaskEvent.Builder("Event Text", pendingIntent).build()
        val update = AgentTaskUpdate.Builder()
            .setAgentTaskState(state)
            .setAgentTaskEvent(event)
            .build()

        statusBarManager.setAgentTask(update, executor, emptyReceiver)

        val passed = Step.execute(VerifyIconAndTextVisibleStep::class.java)
        assertTrue("Tester verified that both icon and text are visible in sequence", passed)
    }
}
