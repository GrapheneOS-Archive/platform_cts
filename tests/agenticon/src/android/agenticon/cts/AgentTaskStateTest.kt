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

import android.agenticon.AgentTaskState
import android.app.PendingIntent
import android.app.StatusBarManager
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
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON)
class AgentTaskStateTest {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context = TestApis.context().instrumentationContext()
    private val activityPendingIntent = PendingIntent
        .getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
    private val broadcastPendingIntent = PendingIntent
        .getBroadcast(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
    private val icon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
    private val contentDescription: CharSequence = "test description"

    @Before
    fun setUp() {
        assumeTrue(
            "Agent Task Feature not supported on this device",
            context
                .getSystemService(StatusBarManager::class.java)
                ?.isAgentTaskFeatureSupported() ?: false
        )
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskState.Builder#Builder",
        "android.agenticon.AgentTaskState.Builder#build",
        "android.agenticon.AgentTaskState#getIcon",
        "android.agenticon.AgentTaskState#getContentDescription",
        "android.agenticon.AgentTaskState#getClickAction",
        "android.agenticon.AgentTaskState#shouldInterruptPreviousAnimation"
    ]
    )
    fun testBuilder_validArgs_succeeds() {
        val builder = AgentTaskState.Builder(icon, contentDescription, activityPendingIntent)
        val state = builder.build()

        assertThat(state).isNotNull()
        assertThat(state.icon).isEqualTo(icon)
        assertThat(state.contentDescription).isEqualTo(contentDescription)
        assertThat(state.clickAction).isEqualTo(activityPendingIntent)
        assertThat(state.shouldInterruptPreviousAnimation()).isFalse()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskState.Builder#Builder"
    ]
    )
    fun testBuilder_nullArgs_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskState.Builder(nullValue(), contentDescription, activityPendingIntent)
        }
        assertThrows(NullPointerException::class.java) {
            AgentTaskState.Builder(icon, nullValue(), activityPendingIntent)
        }
        assertThrows(NullPointerException::class.java) {
            AgentTaskState.Builder(icon, contentDescription, nullValue())
        }
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskState.Builder#setIconAndContentDescription",
        "android.agenticon.AgentTaskState.Builder#setClickAction",
        "android.agenticon.AgentTaskState.Builder#setShouldInterruptPreviousAnimation"
    ]
    )
    fun testBuilder_setters_work() {
        val newIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_add)
        val newDescription = "new description"
        val newIntent = Intent("new_action")
        val newPendingIntent = PendingIntent.getActivity(
            context,
            1,
            newIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val state = AgentTaskState.Builder(icon, contentDescription, activityPendingIntent)
            .setIconAndContentDescription(newIcon, newDescription)
            .setClickAction(newPendingIntent)
            .setShouldInterruptPreviousAnimation(true)
            .build()

        assertThat(state.icon).isEqualTo(newIcon)
        assertThat(state.contentDescription).isEqualTo(newDescription)
        assertThat(state.clickAction).isEqualTo(newPendingIntent)
        assertThat(state.shouldInterruptPreviousAnimation()).isTrue()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskState.Builder#Builder"
    ]
    )
    fun testBuilder_copyConstructor_works() {
        val originalBuilder = AgentTaskState
            .Builder(icon, contentDescription, activityPendingIntent)
            .setShouldInterruptPreviousAnimation(true)

        val copiedBuilder = AgentTaskState.Builder(originalBuilder)
        val state = copiedBuilder.build()

        assertThat(state.icon).isEqualTo(icon)
        assertThat(state.contentDescription).isEqualTo(contentDescription)
        assertThat(state.clickAction).isEqualTo(activityPendingIntent)
        assertThat(state.shouldInterruptPreviousAnimation()).isTrue()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskState#writeToParcel",
        "android.agenticon.AgentTaskState#describeContents",
        "android.agenticon.AgentTaskState#CREATOR"
    ]
    )
    fun testParcelable_works() {
        val state = AgentTaskState.Builder(icon, contentDescription, activityPendingIntent)
            .setShouldInterruptPreviousAnimation(true)
            .build()

        val parcel = Parcel.obtain()
        state.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val createdState = AgentTaskState.CREATOR.createFromParcel(parcel)
        parcel.recycle()

        assertThat(createdState).isNotNull()
        // Note: Icon doesn't implement equals() in a way that compares content easily,
        // but we can check resource ID if it's a resource icon.
        assertThat(createdState.icon.resId).isEqualTo(state.icon.resId)
        assertThat(createdState.contentDescription.toString())
            .isEqualTo(state.contentDescription.toString())
        assertThat(createdState.clickAction).isEqualTo(state.clickAction)
        assertThat(createdState.shouldInterruptPreviousAnimation())
            .isEqualTo(state.shouldInterruptPreviousAnimation())
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskState.Builder#Builder"
    ]
    )
    fun testBuilder_invalidBroadcastPendingIntent_throwsException() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentTaskState.Builder(icon, contentDescription, broadcastPendingIntent)
        }
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskState.Builder#setClickAction"
    ]
    )
    fun testBuilder_setClickAction_invalidBroadcast_throwsException() {
        val builder = AgentTaskState.Builder(icon, contentDescription, activityPendingIntent)
        assertThrows(IllegalArgumentException::class.java) {
            builder.setClickAction(broadcastPendingIntent)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> nullValue(): T = null as T
}
