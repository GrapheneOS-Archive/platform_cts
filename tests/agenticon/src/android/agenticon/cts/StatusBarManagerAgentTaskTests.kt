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

package android.agenticon.cts

import android.agenticon.AgentTaskOutcome
import android.agenticon.AgentTaskState
import android.agenticon.AgentTaskUpdate
import android.app.StatusBarManager
import android.content.Context
import android.content.res.Resources
import android.graphics.drawable.Icon
import android.os.OutcomeReceiver
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.service.personalcontext.PersonalContextManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.bedstead.nene.TestApis
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.UserSettings
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * All the test in this suite run with the test (instrumentation) application as NOT an assistant.
 */
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON)
class StatusBarManagerAgentTaskTests {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val userSettings = UserSettings()

    private lateinit var context: Context
    private lateinit var statusBarManager: StatusBarManager
    private var initialSettingValue: String? = null

    @Before
    fun setUp() {
        context = TestApis.context().instrumentationContext()
        val sbm = context.getSystemService(StatusBarManager::class.java)
        assumeTrue("StatusBarManager is null", sbm != null)
        statusBarManager = sbm
        initialSettingValue = userSettings.get(KEY)
    }

    @After
    fun tearDown() {
        userSettings.set(KEY, initialSettingValue)
    }

    @Test
    @ApiTest(apis = ["android.app.StatusBarManager#isAgentTaskFeatureSupported"])
    fun testIsAgentTaskFeatureSupported_matchesConfig() {
        val actualResult = statusBarManager.isAgentTaskFeatureSupported()

        val res = Resources.getSystem()
        val resId = res.getIdentifier("config_isAgentTaskFeatureSupported", "bool", "android")
        var expectedResult = false
        if (resId > 0) {
            expectedResult = res.getBoolean(resId)
        }

        assertThat(actualResult).isEqualTo(expectedResult)
    }

    @Test
    @ApiTest(apis = ["android.app.StatusBarManager#isAgentTaskLaunchSupported"])
    fun testIsAgentTaskLaunchSupported_matchesConfig() {
        // isAgentTaskLaunchSupported will always be false and will not utilize the config value
        // unless isAgentTaskFeatureSupported is true.
        assumeTrue(statusBarManager.isAgentTaskFeatureSupported())

        val actualResult = statusBarManager.isAgentTaskLaunchSupported()

        val res = Resources.getSystem()
        val resId = res.getIdentifier(
            "config_doesAgentTaskFeatureSupportLaunching",
            "bool",
            "android",
        )
        var expectedResult = false
        if (resId > 0) {
            expectedResult = res.getBoolean(resId)
        }

        assertThat(actualResult).isEqualTo(expectedResult)
    }

    @Test
    @RequiresFlagsEnabled(android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON)
    @ApiTest(apis = ["android.app.StatusBarManager#canSetAgentTask"])
    fun testCanSetAgentTask_settingIsEnabled_notAssistant_false() {
        // This test app cannot hold assistant role.
        // See AgentTaskInteractiveTest for positive test
        assumeTrue(statusBarManager.isAgentTaskFeatureSupported())

        userSettings.set(KEY, "1")

        assertThat(statusBarManager.canSetAgentTask()).isFalse()
    }

    @Test
    @ApiTest(apis = ["android.app.StatusBarManager#canSetAgentTask"])
    fun testCanSetAgentTask_settingIsDisabled_false() {
        assumeTrue(statusBarManager.isAgentTaskFeatureSupported())

        userSettings.set(KEY, "0")

        assertThat(statusBarManager.canSetAgentTask()).isFalse()
    }

    @Test
    @ApiTest(apis = ["android.app.StatusBarManager#setAgentTask"])
    fun testSetAgentTask_notAssistant_error() {
        val executor: Executor = context.mainExecutor
        val latch = CountDownLatch(1)

        val receiver = object : OutcomeReceiver<AgentTaskOutcome, Throwable> {
            override fun onResult(result: AgentTaskOutcome) {
                fail("setTaskAgent did not error")
            }
            override fun onError(error: Throwable) {
                latch.countDown()
            }
        }

        val icon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val state = AgentTaskState.Builder(icon, "Test State Description").build()
        val update = AgentTaskUpdate.Builder().setAgentTaskState(state).build()

        statusBarManager.setAgentTask(
            update,
            executor,
            receiver
        )
        latch.await(10L, TimeUnit.SECONDS)
    }

    @Test
    @ApiTest(apis = ["android.app.StatusBarManager#getAgentStateScreenLocation"])
    fun testGetAgentStateScreenLocation_notAssistant_error() {
        // If nothing is set, then no app is the assistant
        assertThrows(ExecutionException::class.java) {
            statusBarManager.getAgentStateScreenLocation(0)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.StatusBarManager#getAgentStateScreenLocation"])
    fun testGetAgentStateScreenLocation_settingIsDisabled_error() {
        assumeTrue(statusBarManager.isAgentTaskFeatureSupported())

        userSettings.set(KEY, "0")

        assertThrows(ExecutionException::class.java) {
            statusBarManager.getAgentStateScreenLocation(0)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.StatusBarManager#isAgentTaskFeatureSupported"])
    fun testAgentTaskSupportedIfPCMExists() {
        if (context.getSystemService(PersonalContextManager::class.java) != null) {
            assertThat(statusBarManager.isAgentTaskFeatureSupported()).isTrue()
        }
    }

    companion object {
        private const val KEY = "status_bar_agent_icon_enabled"
    }
}
