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

import android.Manifest.permission.INTERACT_ACROSS_USERS
import android.Manifest.permission.INTERACT_ACROSS_USERS_FULL
import android.Manifest.permission.MANAGE_ROLE_HOLDERS
import android.agenticon.AgentTaskEvent
import android.agenticon.AgentTaskOutcome
import android.agenticon.AgentTaskState
import android.agenticon.AgentTaskUpdate
import android.agenticon.cts.interactive.utils.AgentTaskReceiver.Companion.createLatchAndReceiver
import android.app.ActivityOptions
import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.OutcomeReceiver
import android.os.UserHandle
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.multiuser.additionalUser
import com.android.bedstead.multiuser.annotations.EnsureHasAdditionalUser
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.types.OptionalBoolean
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.android.interactive.Step
import com.android.interactive.annotations.Interactive
import com.android.interactive.steps.agenticon.ConfirmReadyToObserveStateStep
import com.android.interactive.steps.agenticon.EnableSettingStep
import com.android.interactive.steps.agenticon.GetCanSetTaskAgentStep
import com.android.interactive.steps.agenticon.GetSettingValueStep
import com.android.interactive.steps.agenticon.GoToSettingsAndToggleOffStep
import com.android.interactive.steps.agenticon.GoToSettingsAndToggleOnStep
import com.android.interactive.steps.agenticon.VerifyAnimatedIconLoopsStep
import com.android.interactive.steps.agenticon.VerifyAnimatedIconStep
import com.android.interactive.steps.agenticon.VerifyAnimationCompletesBeforeNextStep
import com.android.interactive.steps.agenticon.VerifyAnimationInterruptedStep
import com.android.interactive.steps.agenticon.VerifyBoxSurroundsIconStep
import com.android.interactive.steps.agenticon.VerifyIconAndTextVisibleStep
import com.android.interactive.steps.agenticon.VerifyIconVisibleAfterWaitStep
import com.android.interactive.steps.agenticon.VerifyIconVisibleStep
import com.android.interactive.steps.agenticon.VerifySettingDisabledStep
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.ClassRule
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
    @ApiTest(
        apis = [
            "android.app.StatusBarManager#canSetTaskAgent",
            "android.app.StatusBarManager#setAgentTask",
        ]
    )
    fun testComponentDisabled_cannotSetAgentTask_andIconNotVisible() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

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

        val iconVisibleWhenDisabled = Step.execute(VerifyIconVisibleStep::class.java)
        assertFalse(
            "Tester verified that the icon is NOT visible when component disabled",
            iconVisibleWhenDisabled
        )

        packageManager.setComponentEnabledSetting(
            component,
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, // enabled by default
            PackageManager.DONT_KILL_APP or PackageManager.SYNCHRONOUS
        )
        assertThat(Step.execute(GetCanSetTaskAgentStep::class.java)).isTrue()

        val iconVisibleWhenEnabled = Step.execute(VerifyIconVisibleAfterWaitStep::class.java)
        assertTrue(
            "Tester verified that the icon is visible when component re-enabled",
            iconVisibleWhenEnabled
        )
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
            "android.app.StatusBarManager#setAgentTask",
            "android.agenticon.AgentTaskOutcome#isStateChanged",
            "android.agenticon.AgentTaskOutcome#isEventShown"
        ]
    )
    fun testSetAgentTaskState_displaysIcon() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val icon = Icon.createWithResource(context, R.drawable.ic_test_icon)
        val state = AgentTaskState.Builder(icon, "Test State Description").build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        val (latch, receiver) = createLatchAndReceiver()

        statusBarManager.setAgentTask(update, executor, receiver)

        val passed = Step.execute(VerifyIconVisibleStep::class.java)
        assertTrue("Tester verified that the icon is visible", passed)

        latch.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        assertThat(receiver.result!!.isStateChanged).isTrue()
        assertThat(receiver.result!!.isEventShown).isFalse()
        assertThat(receiver.error).isNull()
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
        "android.app.StatusBarManager#setAgentTask",
        "android.agenticon.AgentTaskOutcome#isStateChanged",
        "android.agenticon.AgentTaskOutcome#isEventShown"
    ]
    )
    fun testSetAgentTaskState_displaysAnimatedIcon() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val icon = Icon.createWithResource(context, R.drawable.ic_test_spinning)
        val state = AgentTaskState.Builder(icon, "Animated Icon State").build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        val (latch, receiver) = createLatchAndReceiver()

        statusBarManager.setAgentTask(update, executor, receiver)

        val passed = Step.execute(VerifyAnimatedIconStep::class.java)
        assertTrue("Tester verified that the animated icon is spinning", passed)

        latch.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        assertThat(receiver.result!!.isStateChanged).isTrue()
        assertThat(receiver.result!!.isEventShown).isFalse()
        assertThat(receiver.error).isNull()
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskState#shouldLoopAnimation",
            "android.app.StatusBarManager#setAgentTask"
        ]
    )
    fun testSetAgentTaskState_displaysLoopingAnimatedIcon() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val icon = Icon.createWithResource(context, R.drawable.ic_test_spinning_fast)
        val state = AgentTaskState.Builder(icon, "Looping Animated Icon State")
            .setShouldLoopAnimation(true)
            .build()
        assertThat(state.shouldLoopAnimation()).isTrue()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        val (latch, receiver) = createLatchAndReceiver()

        statusBarManager.setAgentTask(update, executor, receiver)

        val passed = Step.execute(VerifyAnimatedIconLoopsStep::class.java)
        assertTrue("Tester verified that the animated icon is continuously looping", passed)

        latch.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        assertThat(receiver.result!!.isStateChanged).isTrue()
        assertThat(receiver.result!!.isEventShown).isFalse()
        assertThat(receiver.error).isNull()
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
            "android.app.StatusBarManager#setAgentTask",
            "android.agenticon.AgentTaskState.Builder#setShouldInterruptPreviousAnimation",
            "android.agenticon.AgentTaskState#shouldInterruptPreviousAnimation",
            "android.agenticon.AgentTaskOutcome#isStateChanged",
        ]
    )
    fun testSetAgentTaskState_playsAnimationToCompletionBeforeNextState() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val animatedIcon = Icon.createWithResource(context, R.drawable.ic_test_spinning)
        val state1 = AgentTaskState.Builder(animatedIcon, "Animated Icon State 1").build()
        val update1 = AgentTaskUpdate.Builder().setAgentTaskState(state1).build()

        val staticIcon = Icon.createWithResource(context, R.drawable.ic_agent_task_play_white)
        val state2 = AgentTaskState.Builder(staticIcon, "Static Icon State 2")
            .setShouldInterruptPreviousAnimation(false)
            .build()
        assertFalse(state2.shouldInterruptPreviousAnimation())
        val update2 = AgentTaskUpdate.Builder().setAgentTaskState(state2).build()

        val (latch1, receiver1) = createLatchAndReceiver()
        val (latch2, receiver2) = createLatchAndReceiver()

        Step.execute(ConfirmReadyToObserveStateStep::class.java)

        statusBarManager.setAgentTask(update1, executor, receiver1)

        val timeBetweenIconUpdatesLatch = CountDownLatch(1)
        timeBetweenIconUpdatesLatch.await(1000, TimeUnit.MILLISECONDS)

        statusBarManager.setAgentTask(update2, executor, receiver2)

        val passed = Step.execute(VerifyAnimationCompletesBeforeNextStep::class.java)
        assertTrue(
            "Tester verified that the first animation played to completion " +
                    "before switching to the second icon",
            passed
        )

        latch1.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        latch2.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        assertThat(receiver1.result!!.isStateChanged).isTrue()
        assertThat(receiver2.result!!.isStateChanged).isTrue()
        assertThat(receiver1.error).isNull()
        assertThat(receiver2.error).isNull()
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
            "android.app.StatusBarManager#setAgentTask",
            "android.agenticon.AgentTaskState.Builder#setShouldInterruptPreviousAnimation",
            "android.agenticon.AgentTaskState#shouldInterruptPreviousAnimation",
            "android.agenticon.AgentTaskOutcome#isStateChanged",
        ]
    )
    fun testSetAgentTaskState_shouldInterruptPreviousAnimation_interruptsAnimation() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val animatedIcon = Icon.createWithResource(context, R.drawable.ic_test_spinning)
        val state1 = AgentTaskState.Builder(animatedIcon, "Animated Icon State 1").build()
        val update1 = AgentTaskUpdate.Builder().setAgentTaskState(state1).build()

        val staticIcon = Icon.createWithResource(context, R.drawable.ic_agent_task_play_white)
        val state2 = AgentTaskState.Builder(staticIcon, "Static Icon State 2")
            .setShouldInterruptPreviousAnimation(true)
            .build()
        assertTrue(state2.shouldInterruptPreviousAnimation())
        val update2 = AgentTaskUpdate.Builder().setAgentTaskState(state2).build()

        val (latch1, receiver1) = createLatchAndReceiver()
        val (latch2, receiver2) = createLatchAndReceiver()

        Step.execute(ConfirmReadyToObserveStateStep::class.java)

        statusBarManager.setAgentTask(update1, executor, receiver1)

        val timeBetweenIconUpdatesLatch = CountDownLatch(1)
        timeBetweenIconUpdatesLatch.await(1000, TimeUnit.MILLISECONDS)

        statusBarManager.setAgentTask(update2, executor, receiver2)

        val passed = Step.execute(VerifyAnimationInterruptedStep::class.java)
        assertTrue(
            "Tester verified that the first animation was interrupted " +
                    "when the second icon appeared",
            passed
        )

        latch1.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        latch2.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        assertThat(receiver1.result!!.isStateChanged).isTrue()
        assertThat(receiver2.result!!.isStateChanged).isTrue()
        assertThat(receiver1.error).isNull()
        assertThat(receiver2.error).isNull()
    }

    @Test
    @Interactive
    @ApiTest(
        apis = ["android.app.StatusBarManager#setAgentTask",
            "android.agenticon.AgentTaskOutcome#isStateChanged",
            "android.agenticon.AgentTaskOutcome#isEventShown"
        ]
    )
    fun testSetAgentTaskState_nullRequest_resetsToDefault() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val icon = Icon.createWithResource(context, R.drawable.ic_test_spinning)
        val state = AgentTaskState.Builder(icon, "Animated Icon State")
            .build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        val (latch1, receiver1) = createLatchAndReceiver()

        statusBarManager.setAgentTask(update, executor, receiver1)

        val passed = Step.execute(VerifyAnimatedIconStep::class.java)
        assertTrue("Tester verified that the animated icon is spinning", passed)

        latch1.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        assertThat(receiver1.result!!.isStateChanged).isTrue()
        assertThat(receiver1.result!!.isEventShown).isFalse()
        assertThat(receiver1.error).isNull()

        val (latch2, receiver2) = createLatchAndReceiver()

        statusBarManager.setAgentTask(null, executor, receiver2)

        val textVisible = Step.execute(VerifyIconVisibleStep::class.java)
        assertTrue("Tester verified that the icon is visible", textVisible)

        latch2.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        assertThat(receiver2.result!!.isStateChanged).isTrue()
        assertThat(receiver2.result!!.isEventShown).isFalse()
        assertThat(receiver2.error).isNull()
    }

    @Test
    @Interactive
    @ApiTest(
        apis = ["android.app.StatusBarManager#setAgentTask",
            "android.agenticon.AgentTaskOutcome#isStateChanged",
            "android.agenticon.AgentTaskOutcome#isEventShown"
        ]
    )
    fun testSetAgentTaskStateAndEvent_displaysBoth() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val icon = Icon.createWithResource(context, R.drawable.ic_test_icon)
        val state = AgentTaskState.Builder(icon, "State Description").build()
        val event = AgentTaskEvent.Builder("Event Text").build()
        val update = AgentTaskUpdate.Builder()
            .setAgentTaskState(state)
            .setAgentTaskEvent(event)
            .build()

        val (latch, receiver) = createLatchAndReceiver()

        statusBarManager.setAgentTask(update, executor, receiver)

        val passed = Step.execute(VerifyIconAndTextVisibleStep::class.java)
        assertTrue("Tester verified that both icon and text are visible in sequence", passed)

        latch.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        assertThat(receiver.result!!.isStateChanged).isTrue()
        assertThat(receiver.result!!.isEventShown).isTrue()
        assertThat(receiver.error).isNull()
    }

    @Test
    @Interactive
    @ApiTest(
        apis = [
            "android.app.StatusBarManager#setAgentTask",
            "android.app.StatusBarManager#getAgentStateScreenLocation"
        ]
    )
    fun testSetAgentTaskState_getAgentStateScreenLocation_boxSurroundsIcon() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        // Set to default state to have arrow down icon
        statusBarManager.setAgentTask(null, executor, emptyReceiver)

        val iconVisible = Step.execute(VerifyIconVisibleStep::class.java)
        assertTrue("Tester verified that the icon is visible", iconVisible)

        // The agent icon UI is only guaranteed to appear on the default display, so only check
        // those bounds
        val displayId = Display.DEFAULT_DISPLAY
        val bounds = statusBarManager.getAgentStateScreenLocation(displayId)
        assertThat(bounds).isNotNull()

        val activityOptions = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        val intent = Intent(context, AgentScreenLocationActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(AgentScreenLocationActivity.EXTRA_BOUNDS, bounds)
        }
        TestApis.activities().startActivity(intent, activityOptions.toBundle())

        try {
            val boxSurroundsIcon = Step.execute(VerifyBoxSurroundsIconStep::class.java)
            assertTrue(
                "Tester verified that the box surrounds the agent icon",
                boxSurroundsIcon
            )
        } finally {
            AgentScreenLocationActivity.instance?.finish()
            statusBarManager.setAgentTask(null, executor, emptyReceiver)
            TestApis.ui().goHome()
        }
    }

    @Test
    @Interactive
    @ApiTest(
        apis = ["android.app.StatusBarManager#setAgentTask"]
    )
    fun testSetAgentTaskState_settingDisabled_iconNotVisibleInStatusBarAndShade() {
        Step.execute(GoToSettingsAndToggleOffStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isFalse()

        val icon = Icon.createWithResource(context, R.drawable.ic_test_icon)
        val state = AgentTaskState.Builder(icon, "Test State Description").build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        val (latch, receiver) = createLatchAndReceiver(expectError = true)

        statusBarManager.setAgentTask(update, executor, receiver)

        val isIconVisible = Step.execute(VerifySettingDisabledStep::class.java)
        assertFalse(
            "Tester verified that the icon is NOT visible in Status Bar" +
            " and Shade when setting is disabled",
            isIconVisible
        )

        // The receiver gets error
        latch.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        assertThat(receiver.result).isNull()
        assertThat(receiver.error).isNotNull()
    }

    @Test
    @Interactive
    @EnsureHasAdditionalUser(installInstrumentedApp = OptionalBoolean.TRUE)
    @EnsureHasPermission(INTERACT_ACROSS_USERS_FULL, MANAGE_ROLE_HOLDERS, INTERACT_ACROSS_USERS)
    @ApiTest(apis = ["android.app.StatusBarManager#setAgentTask"])
    fun testRequestMadeForNotCurrentUser_error() {
        Step.execute(EnableSettingStep::class.java)
        assertThat(Step.execute(GetSettingValueStep::class.java)).isTrue()

        val secondaryUser = deviceState.additionalUser()
        assumeTrue(
            "Test requires an additional user different from the primary user.",
            secondaryUser != TestApis.users().instrumented(),
        )

        val secondaryUserContext = context.createContextAsUser(secondaryUser.userHandle(), 0)
        setSecondaryUserAsAssistantRole(secondaryUser.userHandle())
        val secondaryUserSBM = secondaryUserContext.getSystemService(StatusBarManager::class.java)

        val icon = Icon.createWithResource(context, R.drawable.ic_test_icon)
        val state = AgentTaskState.Builder(icon, "Test State Description").build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        val (latch, receiver) = createLatchAndReceiver(expectError = true)

        secondaryUserSBM.setAgentTask(update, executor, receiver)

        latch.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)

        assertThat(receiver.error).isNotNull()
    }

    private fun setSecondaryUserAsAssistantRole(userHandle: UserHandle) {
        val latch = CountDownLatch(1)
        context.getSystemService(RoleManager::class.java)
            .addRoleHolderAsUser(
                RoleManager.ROLE_ASSISTANT,
                context.packageName,
                0,
                userHandle,
                executor,
            ) {
                latch.countDown()
            }
        latch.await(LATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
    }

    private companion object {
        const val LATCH_TIMEOUT_MILLIS = 10_000L
        @JvmField @ClassRule @Rule val deviceState: DeviceState = DeviceState()
    }
}
