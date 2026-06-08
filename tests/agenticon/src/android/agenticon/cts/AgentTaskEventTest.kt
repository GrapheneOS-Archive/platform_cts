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
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(android.app.Flags.FLAG_STATUS_BAR_AGENT_ICON)
class AgentTaskEventTest {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context: Context = TestApis.context().instrumentationContext()
    private val activityPendingIntent = PendingIntent
        .getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
    private val broadcastPendingIntent = PendingIntent
        .getBroadcast(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
    private val text: CharSequence = "test event text"
    private val icon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
    private val background: Icon = Icon
        .createWithResource(context, android.R.drawable.ic_menu_gallery)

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
        "android.agenticon.AgentTaskEvent.Builder#Builder",
        "android.agenticon.AgentTaskEvent.Builder#build",
        "android.agenticon.AgentTaskEvent#getText",
        "android.agenticon.AgentTaskEvent#getClickAction",
        "android.agenticon.AgentTaskEvent#getIcon",
        "android.agenticon.AgentTaskEvent#getTextBackground"
    ]
    )
    fun testBuilder_validArgs_succeeds() {
        val event = AgentTaskEvent.Builder(text, activityPendingIntent).build()

        assertThat(event).isNotNull()
        assertThat(event.text).isEqualTo(text)
        assertThat(event.clickAction).isEqualTo(activityPendingIntent)
        assertThat(event.icon).isNull()
        assertThat(event.textBackground).isNull()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskEvent.Builder#Builder"
    ]
    )
    fun testBuilder_nullRequiredArgs_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.Builder(nullValue(), activityPendingIntent)
        }
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.Builder(text, nullValue())
        }
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskEvent.Builder#setIcon",
        "android.agenticon.AgentTaskEvent.Builder#setTextBackground"
    ]
    )
    fun testBuilder_setters_work() {
        val event = AgentTaskEvent.Builder(text, activityPendingIntent)
            .setIcon(icon)
            .setTextBackground(background)
            .build()

        assertThat(event.text).isEqualTo(text)
        assertThat(event.clickAction).isEqualTo(activityPendingIntent)
        assertThat(event.icon).isEqualTo(icon)
        assertThat(event.textBackground).isEqualTo(background)
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskEvent.Builder#setIcon",
        "android.agenticon.AgentTaskEvent.Builder#setTextBackground"
    ]
    )
    fun testBuilder_settersNull_work() {
        val event = AgentTaskEvent.Builder(text, activityPendingIntent)
            .setIcon(icon)
            .setTextBackground(background)
            .setIcon(null)
            .setTextBackground(null)
            .build()

        assertThat(event.icon).isNull()
        assertThat(event.textBackground).isNull()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskEvent.Builder#Builder"
    ]
    )
    fun testBuilder_copyConstructor_works() {
        val originalBuilder = AgentTaskEvent.Builder(text, activityPendingIntent)
            .setIcon(icon)
            .setTextBackground(background)

        val copiedBuilder = AgentTaskEvent.Builder(originalBuilder)
        val event = copiedBuilder.build()

        assertThat(event.text).isEqualTo(text)
        assertThat(event.clickAction).isEqualTo(activityPendingIntent)
        assertThat(event.icon).isEqualTo(icon)
        assertThat(event.textBackground).isEqualTo(background)
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskEvent#writeToParcel",
        "android.agenticon.AgentTaskEvent#describeContents",
        "android.agenticon.AgentTaskEvent#CREATOR"
    ]
    )
    fun testParcelable_works() {
        val event = AgentTaskEvent.Builder(text, activityPendingIntent)
            .setIcon(icon)
            .setTextBackground(background)
            .build()

        val parcel = Parcel.obtain()
        event.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val createdEvent = AgentTaskEvent.CREATOR.createFromParcel(parcel)
        parcel.recycle()

        assertThat(createdEvent).isNotNull()
        assertThat(createdEvent.text.toString()).isEqualTo(event.text.toString())
        assertThat(createdEvent.clickAction).isEqualTo(event.clickAction)
        assertThat(createdEvent.icon!!.resId).isEqualTo(event.icon!!.resId)
        assertThat(createdEvent.textBackground!!.resId).isEqualTo(event.textBackground!!.resId)
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskEvent.Builder#Builder"
    ]
    )
    fun testBuilder_invalidBroadcastPendingIntent_throwsException() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentTaskEvent.Builder(text, broadcastPendingIntent)
        }
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskEvent.Builder#setClickAction"
    ]
    )
    fun testBuilder_setClickAction_invalidBroadcast_throwsException() {
        val builder = AgentTaskEvent.Builder(text, activityPendingIntent)
        assertThrows(IllegalArgumentException::class.java) {
            builder.setClickAction(broadcastPendingIntent)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> nullValue(): T = null as T
}
