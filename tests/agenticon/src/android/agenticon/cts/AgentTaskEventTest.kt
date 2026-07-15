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
    private val contentDescription: CharSequence = "test content description"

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
    fun testBuilder_validArgs_succeeds_deprecated() {
        val event = AgentTaskEvent.Builder(text)
            .build()

        assertThat(event).isNotNull()
        assertThat(event.text).isEqualTo(text)
        assertThat(event.clickAction).isNull()
        assertThat(event.icon).isNull()
        assertThat(event.textBackground).isNull()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskEvent.Builder#Builder",
        "android.agenticon.AgentTaskEvent.Builder#build",
        "android.agenticon.AgentTaskEvent#getText",
        "android.agenticon.AgentTaskEvent#getClickAction",
        "android.agenticon.AgentTaskEvent#getLeadingIcons",
        "android.agenticon.AgentTaskEvent#getTrailingIcons",
        "android.agenticon.AgentTaskEvent#getBackground",
        "android.agenticon.AgentTaskEvent#getContentDescription",
        "android.agenticon.AgentTaskEvent#getExtraContent"
    ]
    )
    fun testBuilder_text_validArgs_succeeds() {
        val event = AgentTaskEvent.Builder(text)
            .build()

        assertThat(event).isNotNull()
        assertThat(event.text).isEqualTo(text)
        assertThat(event.background).isNull()
        assertThat(event.clickAction).isNull()
        assertThat(event.leadingIcons).isEmpty()
        assertThat(event.trailingIcons).isEmpty()
        assertThat(event.contentDescription).isNull()
        assertThat(event.extraContent).isNull()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.Builder#build",
            "android.agenticon.AgentTaskEvent#getText",
            "android.agenticon.AgentTaskEvent#getClickAction",
            "android.agenticon.AgentTaskEvent#getLeadingIcons",
            "android.agenticon.AgentTaskEvent#getTrailingIcons",
            "android.agenticon.AgentTaskEvent#getBackground",
            "android.agenticon.AgentTaskEvent#getContentDescription",
            "android.agenticon.AgentTaskEvent#getExtraContent"
        ]
    )
    fun testBuilder_leadingIcons_validArgs_succeeds() {
        val event = AgentTaskEvent.Builder(
            /*leadingIcons =*/
            listOf(icon),
            /*trailingIcons =*/
            emptyList(),
        ).build()

        assertThat(event).isNotNull()
        assertThat(event.text).isNull()
        assertThat(event.clickAction).isNull()
        assertThat(event.background).isNull()
        assertThat(event.leadingIcons).containsExactly(icon)
        assertThat(event.trailingIcons).isEmpty()
        assertThat(event.contentDescription).isNull()
        assertThat(event.extraContent).isNull()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.Builder#build",
            "android.agenticon.AgentTaskEvent#getText",
            "android.agenticon.AgentTaskEvent#getClickAction",
            "android.agenticon.AgentTaskEvent#getLeadingIcons",
            "android.agenticon.AgentTaskEvent#getTrailingIcons",
            "android.agenticon.AgentTaskEvent#getBackground",
            "android.agenticon.AgentTaskEvent#getContentDescription",
            "android.agenticon.AgentTaskEvent#getExtraContent"
        ]
    )
    fun testBuilder_trailingIcons_validArgs_succeeds() {
        val event = AgentTaskEvent.Builder(
            /*leadingIcons =*/
            emptyList(),
            /*trailingIcons =*/
            listOf(icon),
        ).build()

        assertThat(event).isNotNull()
        assertThat(event.text).isNull()
        assertThat(event.clickAction).isNull()
        assertThat(event.background).isNull()
        assertThat(event.leadingIcons).isEmpty()
        assertThat(event.trailingIcons).containsExactly(icon)
        assertThat(event.contentDescription).isNull()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent#getMaxAllowedLeadingIcons"
        ]
    )
    fun testMaxLeadingIcons_atLeastOne() {
        assertThat(AgentTaskEvent.getMaxAllowedLeadingIcons()).isAtLeast(1)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent#getMaxAllowedLeadingIcons"
        ]
    )
    fun testMaxLeadingIcons_correctValue() {
        assertThat(AgentTaskEvent.getMaxAllowedLeadingIcons()).isEqualTo(1)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent#getMaxAllowedTrailingIcons"
        ]
    )
    fun testMaxTrailingIcons_atLeastOne() {
        assertThat(AgentTaskEvent.getMaxAllowedTrailingIcons()).isAtLeast(1)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent#getMaxAllowedTrailingIcons"
        ]
    )
    fun testMaxTrailingIcons_correctValue() {
        assertThat(AgentTaskEvent.getMaxAllowedTrailingIcons()).isEqualTo(3)
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskEvent.Builder#Builder"
    ]
    )
    fun testBuilder_nullText_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.Builder(nullValue<CharSequence>())
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder"
        ]
    )
    fun testBuilder_emptyText_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentTaskEvent.Builder("")
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder"
        ]
    )
    fun testBuilder_nullIconLeadingIconsList_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.Builder(
                /*leadingIcons=*/
                nullValue(),
                /*trailingIcons=*/
                listOf(icon),
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder"
        ]
    )
    fun testBuilder_nullIconTrailingIconsList_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.Builder(
                /*leadingIcons=*/
                listOf(icon),
                /*trailingIcons=*/
                nullValue(),
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder"
        ]
    )
    fun testBuilder_emptyIconLists_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentTaskEvent.Builder(emptyList(), emptyList())
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder"
        ]
    )
    fun testBuilder_leadingIconListWithNull_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.Builder(listOf(null), listOf(icon))
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder"
        ]
    )
    fun testBuilder_trailingIconListWithNull_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.Builder(listOf(icon), listOf(null))
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#setIcon",
            "android.agenticon.AgentTaskEvent.Builder#setTextBackground",
            "android.agenticon.AgentTaskEvent.Builder#setClickAction"
        ]
    )
    fun testBuilder_setters_work_deprecated() {
        val event = AgentTaskEvent.Builder(text)
            .setClickAction(activityPendingIntent)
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
        "android.agenticon.AgentTaskEvent.Builder#setBackground",
        "android.agenticon.AgentTaskEvent.Builder#setClickAction",
        "android.agenticon.AgentTaskEvent.Builder#setLeadingIcons",
        "android.agenticon.AgentTaskEvent.Builder#setTrailingIcons",
        "android.agenticon.AgentTaskEvent.Builder#setContentDescription",
        "android.agenticon.AgentTaskEvent.Builder#setExtraContent"
    ]
    )
    fun testBuilder_setters_work() {
        val leadingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val trailingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val extraContent = AgentTaskEvent.ExtraContent.Builder("extraContent").build()
        val event = AgentTaskEvent.Builder(text)
            .setClickAction(activityPendingIntent)
            .setLeadingIcons(listOf(leadingIcon))
            .setTrailingIcons(listOf(trailingIcon))
            .setBackground(background)
            .setContentDescription(contentDescription)
            .setExtraContent(extraContent)
            .build()

        assertThat(event.text).isEqualTo(text)
        assertThat(event.clickAction).isEqualTo(activityPendingIntent)
        assertThat(event.leadingIcons).containsExactly(leadingIcon)
        assertThat(event.trailingIcons).containsExactly(trailingIcon)
        assertThat(event.background).isEqualTo(background)
        assertThat(event.contentDescription).isEqualTo(contentDescription)
        assertThat(event.extraContent).isEqualTo(extraContent)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#setText"
        ]
    )
    fun testBuilder_setText_work() {
        val event = AgentTaskEvent.Builder(listOf(icon), emptyList())
            .setText(text)
            .build()

        assertThat(event.text).isEqualTo(text)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#setIcon",
            "android.agenticon.AgentTaskEvent.Builder#setTextBackground",
            "android.agenticon.AgentTaskEvent.Builder#setClickAction"
        ]
    )
    fun testBuilder_settersNull_work_deprecated() {
        val event = AgentTaskEvent.Builder(text)
            .setClickAction(activityPendingIntent)
            .setIcon(icon)
            .setTextBackground(background)
            .setIcon(null)
            .setTextBackground(null)
            .setClickAction(null)
            .build()

        assertThat(event.icon).isNull()
        assertThat(event.textBackground).isNull()
        assertThat(event.clickAction).isNull()
    }

    @Test
    @ApiTest(
        apis = [
        "android.agenticon.AgentTaskEvent.Builder#setLeadingIcons",
        "android.agenticon.AgentTaskEvent.Builder#setTrailingIcons",
        "android.agenticon.AgentTaskEvent.Builder#setBackground",
        "android.agenticon.AgentTaskEvent.Builder#setClickAction",
        "android.agenticon.AgentTaskEvent.Builder#setContentDescription",
        "android.agenticon.AgentTaskEvent.Builder#setExtraContent"
    ]
    )
    fun testBuilder_settersNullOrEmpty_work() {
        val leadingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val trailingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val extraContent = AgentTaskEvent.ExtraContent.Builder("extraContent").build()
        val event = AgentTaskEvent.Builder(text)
            .setClickAction(activityPendingIntent)
            .setLeadingIcons(listOf(leadingIcon))
            .setTrailingIcons(listOf(trailingIcon))
            .setBackground(background)
            .setContentDescription(contentDescription)
            .setExtraContent(extraContent)
            .setLeadingIcons(emptyList())
            .setTrailingIcons(emptyList())
            .setBackground(null)
            .setClickAction(null)
            .setContentDescription(null)
            .setExtraContent(null)
            .build()

        assertThat(event.leadingIcons).isEmpty()
        assertThat(event.trailingIcons).isEmpty()
        assertThat(event.background).isNull()
        assertThat(event.clickAction).isNull()
        assertThat(event.contentDescription).isNull()
        assertThat(event.extraContent).isNull()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder"
        ]
    )
    fun testBuilder_copyConstructor_works_deprecated() {
        val originalBuilder = AgentTaskEvent.Builder(text)
            .setClickAction(activityPendingIntent)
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
        "android.agenticon.AgentTaskEvent.Builder#Builder"
    ]
    )
    fun testBuilder_copyConstructor_works() {
        val leadingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val trailingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val extraContent = AgentTaskEvent.ExtraContent.Builder("extraContent").build()
        val originalBuilder = AgentTaskEvent.Builder(text)
            .setClickAction(activityPendingIntent)
            .setLeadingIcons(listOf(leadingIcon))
            .setTrailingIcons(listOf(trailingIcon))
            .setBackground(background)
            .setContentDescription(contentDescription)
            .setExtraContent(extraContent)

        val copiedBuilder = AgentTaskEvent.Builder(originalBuilder)
        val event = copiedBuilder.build()

        assertThat(event.text).isEqualTo(text)
        assertThat(event.clickAction).isEqualTo(activityPendingIntent)
        assertThat(event.leadingIcons).containsExactly(leadingIcon)
        assertThat(event.trailingIcons).containsExactly(trailingIcon)
        assertThat(event.background).isEqualTo(background)
        assertThat(event.contentDescription).isEqualTo(contentDescription)
        assertThat(event.extraContent).isEqualTo(extraContent)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent#writeToParcel",
            "android.agenticon.AgentTaskEvent#describeContents",
            "android.agenticon.AgentTaskEvent#CREATOR"
        ]
    )
    fun testParcelable_works_deprecated() {
        val event = AgentTaskEvent.Builder(text)
            .setClickAction(activityPendingIntent)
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
        "android.agenticon.AgentTaskEvent#writeToParcel",
        "android.agenticon.AgentTaskEvent#describeContents",
        "android.agenticon.AgentTaskEvent#CREATOR"
    ]
    )
    fun testParcelable_works() {
        val leadingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val trailingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val extraContent = AgentTaskEvent.ExtraContent.Builder("extraContent").build()
        val event = AgentTaskEvent.Builder(text)
            .setClickAction(activityPendingIntent)
            .setLeadingIcons(listOf(leadingIcon))
            .setTrailingIcons(listOf(trailingIcon))
            .setBackground(background)
            .setContentDescription(contentDescription)
            .setExtraContent(extraContent)
            .build()

        val parcel = Parcel.obtain()
        event.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val createdEvent = AgentTaskEvent.CREATOR.createFromParcel(parcel)
        parcel.recycle()

        assertThat(createdEvent).isNotNull()
        assertThat(createdEvent.text.toString()).isEqualTo(event.text.toString())
        assertThat(createdEvent.clickAction).isEqualTo(event.clickAction)
        assertThat(createdEvent.background!!.resId).isEqualTo(event.background!!.resId)

        assertThat(createdEvent.leadingIcons.size).isEqualTo(event.leadingIcons.size)
        createdEvent.leadingIcons
            .zip(event.leadingIcons)
            .forEach { (createdIcon, originalIcon) ->
                assertThat(createdIcon.resId).isEqualTo(originalIcon.resId)
            }

        createdEvent.trailingIcons
            .zip(event.trailingIcons)
            .forEach { (createdIcon, originalIcon) ->
                assertThat(createdIcon.resId).isEqualTo(originalIcon.resId)
            }

        assertThat(createdEvent.contentDescription).isEqualTo(event.contentDescription)

        assertThat(createdEvent.extraContent!!.text).isEqualTo(extraContent.text)
    }

    @Test
    @ApiTest(apis = ["android.agenticon.AgentTaskEvent.Builder#setClickAction"])
    fun testBuilder_setClickAction_invalidBroadcast_throwsException() {
        val builder = AgentTaskEvent.Builder(text)
        assertThrows(IllegalArgumentException::class.java) {
            builder.setClickAction(broadcastPendingIntent)
        }
    }

    @Test
    @ApiTest(apis = ["android.agenticon.AgentTaskEvent.Builder#build"])
    fun testBuilder_noTextOrIcon_throwsException() {
        val builder = AgentTaskEvent.Builder(text).setText(null)
        assertThrows(IllegalStateException::class.java) {
            builder.build()
        }

        builder.setText("")
        assertThrows(IllegalStateException::class.java) {
            builder.build()
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.Builder#build"
        ]
    )
    fun testBuilder_tooManyLeadingIcons_truncatesList() {
        val leadingIcons = buildList {
            repeat(AgentTaskEvent.getMaxAllowedLeadingIcons() + 1) {
                add(Icon.createWithResource(context, android.R.drawable.ic_menu_help))
            }
        }
        val event = AgentTaskEvent.Builder(leadingIcons, emptyList()).build()

        assertThat(event.leadingIcons)
            .containsExactlyElementsIn(
                leadingIcons.take(AgentTaskEvent.getMaxAllowedLeadingIcons())
            ).inOrder()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#setLeadingIcons",
            "android.agenticon.AgentTaskEvent.Builder#build"
        ]
    )
    fun testSetLeadingIcons_tooManyLeadingIcons_truncatesList() {
        val leadingIcons = buildList {
            repeat(AgentTaskEvent.getMaxAllowedLeadingIcons() + 1) {
                add(Icon.createWithResource(context, android.R.drawable.ic_menu_help))
            }
        }
        val event = AgentTaskEvent.Builder("test")
            .setLeadingIcons(leadingIcons)
            .build()

        assertThat(event.leadingIcons)
            .containsExactlyElementsIn(
                leadingIcons.take(AgentTaskEvent.getMaxAllowedLeadingIcons())
            ).inOrder()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.Builder#build"
        ]
    )
    fun testBuilder_tooManyTrailingIcons_truncatesList() {
        val trailingIcons = buildList {
            repeat(AgentTaskEvent.getMaxAllowedTrailingIcons() + 1) {
                add(Icon.createWithResource(context, android.R.drawable.ic_menu_help))
            }
        }

        val event = AgentTaskEvent.Builder(emptyList(), trailingIcons).build()

        assertThat(event.trailingIcons)
            .containsExactlyElementsIn(
                trailingIcons.take(AgentTaskEvent.getMaxAllowedTrailingIcons())
            ).inOrder()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.Builder#build"
        ]
    )
    fun testSetTrailingIcons_tooManyTrailingIcons_truncatesList() {
        val trailingIcons = buildList {
            repeat(AgentTaskEvent.getMaxAllowedTrailingIcons() + 1) {
                add(Icon.createWithResource(context, android.R.drawable.ic_menu_help))
            }
        }
        val event = AgentTaskEvent.Builder("test")
            .setTrailingIcons(trailingIcons)
            .build()

        assertThat(event.trailingIcons)
            .containsExactlyElementsIn(
                trailingIcons.take(AgentTaskEvent.getMaxAllowedTrailingIcons())
            ).inOrder()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> nullValue(): T = null as T
}
