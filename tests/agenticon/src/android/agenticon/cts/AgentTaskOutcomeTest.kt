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
import android.app.StatusBarManager
import android.os.Parcel
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.bedstead.nene.TestApis
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON)
class AgentTaskOutcomeTest {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Before
    fun setUp() {
        assumeTrue(
            "Agent Task Feature not supported on this device",
            TestApis.context().instrumentationContext()
                .getSystemService(StatusBarManager::class.java)
                ?.isAgentTaskFeatureSupported() ?: false
        )
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskOutcome.Builder#Builder",
        "android.agenticon.AgentTaskOutcome.Builder#build",
        "android.agenticon.AgentTaskOutcome#isStateChanged",
        "android.agenticon.AgentTaskOutcome#isEventShown"
    ]
    )
    fun testBuilder_default_succeeds() {
        val outcome = AgentTaskOutcome.Builder().build()

        assertThat(outcome).isNotNull()
        assertThat(outcome.isStateChanged).isFalse()
        assertThat(outcome.isEventShown).isFalse()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskOutcome.Builder#setStateChanged",
        "android.agenticon.AgentTaskOutcome.Builder#setEventShown"
    ]
    )
    fun testBuilder_setters_work() {
        val outcome = AgentTaskOutcome.Builder()
            .setStateChanged(true)
            .setEventShown(true)
            .build()

        assertThat(outcome.isStateChanged).isTrue()
        assertThat(outcome.isEventShown).isTrue()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskOutcome.Builder#setStateChanged",
        "android.agenticon.AgentTaskOutcome.Builder#setEventShown"
    ]
    )
    fun testBuilder_settersOnlyOne_work() {
        val outcome = AgentTaskOutcome.Builder()
            .setEventShown(true)
            .build()

        assertThat(outcome.isStateChanged).isFalse()
        assertThat(outcome.isEventShown).isTrue()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskOutcome#writeToParcel",
        "android.agenticon.AgentTaskOutcome#describeContents",
        "android.agenticon.AgentTaskOutcome#CREATOR"
    ]
    )
    fun testParcelable_works() {
        val outcome = AgentTaskOutcome.Builder()
            .setStateChanged(true)
            .setEventShown(true)
            .build()

        val parcel = Parcel.obtain()
        outcome.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val createdOutcome = AgentTaskOutcome.CREATOR.createFromParcel(parcel)
        parcel.recycle()

        assertThat(createdOutcome).isNotNull()
        assertThat(createdOutcome.isStateChanged).isTrue()
        assertThat(createdOutcome.isEventShown).isTrue()
    }
}
