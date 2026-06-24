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

import android.agenticon.AgentTaskEvent
import android.agenticon.AgentTaskState
import android.agenticon.AgentTaskUpdate
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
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
class AgentTaskUpdateTest {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private lateinit var context: Context
    private lateinit var state: AgentTaskState
    private lateinit var event: AgentTaskEvent

    @Before
    fun setUp() {
        context = TestApis.context().instrumentationContext()
        assumeTrue(
            "Agent Task Feature not supported on this device",
            context
                .getSystemService(StatusBarManager::class.java)
                ?.isAgentTaskFeatureSupported() ?: false
        )

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(),
            PendingIntent.FLAG_IMMUTABLE
        )
        val icon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)

        state = AgentTaskState.Builder(icon, "description", pendingIntent).build()
        event = AgentTaskEvent.Builder("text", pendingIntent).build()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskUpdate.Builder#Builder",
        "android.agenticon.AgentTaskUpdate.Builder#build",
        "android.agenticon.AgentTaskUpdate#getAgentTaskState",
        "android.agenticon.AgentTaskUpdate#getAgentTaskEvent"
    ]
    )
    fun testBuilder_default_succeeds() {
        val update = AgentTaskUpdate.Builder().build()

        assertThat(update).isNotNull()
        assertThat(update.agentTaskState).isNull()
        assertThat(update.agentTaskEvent).isNull()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskUpdate.Builder#setAgentTaskState",
        "android.agenticon.AgentTaskUpdate.Builder#setAgentTaskEvent"
    ]
    )
    fun testBuilder_setters_work() {
        val update = AgentTaskUpdate.Builder()
            .setAgentTaskState(state)
            .setAgentTaskEvent(event)
            .build()

        assertThat(update.agentTaskState).isEqualTo(state)
        assertThat(update.agentTaskEvent).isEqualTo(event)
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskUpdate.Builder#setAgentTaskState",
        "android.agenticon.AgentTaskUpdate.Builder#setAgentTaskEvent"
    ]
    )
    fun testBuilder_settersNull_work() {
        val update = AgentTaskUpdate.Builder()
            .setAgentTaskState(state)
            .setAgentTaskEvent(event)
            .setAgentTaskState(null)
            .setAgentTaskEvent(null)
            .build()

        assertThat(update.agentTaskState).isNull()
        assertThat(update.agentTaskEvent).isNull()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskUpdate.Builder#Builder"
    ]
    )
    fun testBuilder_copyConstructor_works() {
        val originalBuilder = AgentTaskUpdate.Builder()
            .setAgentTaskState(state)
            .setAgentTaskEvent(event)

        val copiedBuilder = AgentTaskUpdate.Builder(originalBuilder)
        val update = copiedBuilder.build()

        assertThat(update.agentTaskState).isEqualTo(state)
        assertThat(update.agentTaskEvent).isEqualTo(event)
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskUpdate#writeToParcel",
        "android.agenticon.AgentTaskUpdate#describeContents",
        "android.agenticon.AgentTaskUpdate#CREATOR"
    ]
    )
    fun testParcelable_works() {
        val update = AgentTaskUpdate.Builder()
            .setAgentTaskState(state)
            .setAgentTaskEvent(event)
            .build()

        val parcel = Parcel.obtain()
        update.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val createdUpdate = AgentTaskUpdate.CREATOR.createFromParcel(parcel)
        parcel.recycle()

        assertThat(createdUpdate).isNotNull()
        assertThat(createdUpdate.agentTaskState).isNotNull()
        assertThat(createdUpdate.agentTaskEvent).isNotNull()

        // Compare content of nested objects
        assertThat(createdUpdate.agentTaskState!!.icon.resId)
            .isEqualTo(update.agentTaskState!!.icon.resId)
        assertThat(createdUpdate.agentTaskEvent!!.text.toString())
            .isEqualTo(update.agentTaskEvent!!.text.toString())
    }
}
