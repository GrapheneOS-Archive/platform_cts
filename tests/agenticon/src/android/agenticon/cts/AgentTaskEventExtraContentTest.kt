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
import android.agenticon.AgentTaskEvent.ExtraContent.getMaxAllowedLeadingIcons
import android.agenticon.AgentTaskEvent.ExtraContent.getMaxAllowedTrailingIcons
import android.app.StatusBarManager
import android.content.Context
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
class AgentTaskEventExtraContentTest {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context: Context = TestApis.context().instrumentationContext()
    private val text: CharSequence = "test event text"
    private val icon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)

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
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#build",
            "android.agenticon.AgentTaskEvent.ExtraContent#getText",
            "android.agenticon.AgentTaskEvent.ExtraContent#getLeadingIcons",
            "android.agenticon.AgentTaskEvent.ExtraContent#getTrailingIcons",
        ]
    )
    fun testBuilder_text_validArgs_succeeds() {
        val event = AgentTaskEvent.ExtraContent.Builder(text)
            .build()

        assertThat(event).isNotNull()
        assertThat(event.text).isEqualTo(text)
        assertThat(event.leadingIcons).isEmpty()
        assertThat(event.trailingIcons).isEmpty()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#build",
            "android.agenticon.AgentTaskEvent.ExtraContent#getText",
            "android.agenticon.AgentTaskEvent.ExtraContent#getLeadingIcons",
            "android.agenticon.AgentTaskEvent.ExtraContent#getTrailingIcons",
        ]
    )
    fun testBuilder_leadingIcons_validArgs_succeeds() {
        val event = AgentTaskEvent.ExtraContent.Builder(
            /*leadingIcons =*/
            listOf(icon),
            /*trailingIcons =*/
            emptyList(),
        ).build()

        assertThat(event).isNotNull()
        assertThat(event.text).isNull()
        assertThat(event.leadingIcons).containsExactly(icon)
        assertThat(event.trailingIcons).isEmpty()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#build",
            "android.agenticon.AgentTaskEvent.ExtraContent#getText",
            "android.agenticon.AgentTaskEvent.ExtraContent#getLeadingIcons",
            "android.agenticon.AgentTaskEvent.ExtraContent#getTrailingIcons",
        ]
    )
    fun testBuilder_trailingIcons_validArgs_succeeds() {
        val event = AgentTaskEvent.ExtraContent.Builder(
            /*leadingIcons =*/
            emptyList(),
            /*trailingIcons =*/
            listOf(icon),
        ).build()

        assertThat(event).isNotNull()
        assertThat(event.text).isNull()
        assertThat(event.leadingIcons).isEmpty()
        assertThat(event.trailingIcons).containsExactly(icon)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent#getMaxAllowedLeadingIcons"
        ]
    )
    fun testMaxLeadingIcons_atLeastOne() {
        assertThat(getMaxAllowedLeadingIcons()).isAtLeast(1)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent#getMaxAllowedLeadingIcons"
        ]
    )
    fun testMaxLeadingIcons_correctValue() {
        assertThat(getMaxAllowedLeadingIcons()).isEqualTo(3)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent#getMaxAllowedTrailingIcons"
        ]
    )
    fun testMaxTrailingIcons_atLeastOne() {
        assertThat(getMaxAllowedTrailingIcons()).isAtLeast(1)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent#getMaxAllowedTrailingIcons"
        ]
    )
    fun testMaxTrailingIcons_correctValue() {
        assertThat(getMaxAllowedTrailingIcons()).isEqualTo(1)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder"
        ]
    )
    fun testBuilder_nullText_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.ExtraContent.Builder(nullValue<CharSequence>())
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder"
        ]
    )
    fun testBuilder_emptyText_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentTaskEvent.ExtraContent.Builder("")
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder"
        ]
    )
    fun testBuilder_nullIconLeadingIconsList_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.ExtraContent.Builder(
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
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder"
        ]
    )
    fun testBuilder_nullIconTrailingIconsList_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.ExtraContent.Builder(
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
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder"
        ]
    )
    fun testBuilder_emptyIconLists_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentTaskEvent.ExtraContent.Builder(emptyList(), emptyList())
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder"
        ]
    )
    fun testBuilder_leadingIconListWithNull_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.ExtraContent.Builder(listOf(null), listOf(icon))
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder"
        ]
    )
    fun testBuilder_trailingIconListWithNull_throwsNPE() {
        assertThrows(NullPointerException::class.java) {
            AgentTaskEvent.ExtraContent.Builder(listOf(icon), listOf(null))
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#setLeadingIcons",
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#setTrailingIcons",
        ]
    )
    fun testBuilder_setters_work() {
        val leadingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val trailingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val event = AgentTaskEvent.ExtraContent.Builder(text)
            .setLeadingIcons(listOf(leadingIcon))
            .setTrailingIcons(listOf(trailingIcon))
            .build()

        assertThat(event.text).isEqualTo(text)
        assertThat(event.leadingIcons).containsExactly(leadingIcon)
        assertThat(event.trailingIcons).containsExactly(trailingIcon)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#setText"
        ]
    )
    fun testBuilder_setText_work() {
        val event = AgentTaskEvent.ExtraContent.Builder(listOf(icon), emptyList())
            .setText(text)
            .build()

        assertThat(event.text).isEqualTo(text)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#setLeadingIcons",
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#setTrailingIcons",
        ]
    )
    fun testBuilder_settersEmpty_work() {
        val leadingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val trailingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val event = AgentTaskEvent.ExtraContent.Builder(text)
            .setLeadingIcons(listOf(leadingIcon))
            .setTrailingIcons(listOf(trailingIcon))
            .setLeadingIcons(emptyList())
            .setTrailingIcons(emptyList())
            .build()

        assertThat(event.leadingIcons).isEmpty()
        assertThat(event.trailingIcons).isEmpty()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder"
        ]
    )
    fun testBuilder_copyConstructor_works() {
        val leadingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val trailingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val originalBuilder = AgentTaskEvent.ExtraContent.Builder(text)
            .setLeadingIcons(listOf(leadingIcon))
            .setTrailingIcons(listOf(trailingIcon))

        val copiedBuilder = AgentTaskEvent.ExtraContent.Builder(originalBuilder)
        val event = copiedBuilder.build()

        assertThat(event.text).isEqualTo(text)
        assertThat(event.leadingIcons).containsExactly(leadingIcon)
        assertThat(event.trailingIcons).containsExactly(trailingIcon)
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent#writeToParcel",
            "android.agenticon.AgentTaskEvent.ExtraContent#describeContents",
            "android.agenticon.AgentTaskEvent.ExtraContent#CREATOR"
        ]
    )
    fun testParcelable_works() {
        val leadingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val trailingIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_help)
        val event = AgentTaskEvent.ExtraContent.Builder(text)
            .setLeadingIcons(listOf(leadingIcon))
            .setTrailingIcons(listOf(trailingIcon))
            .build()

        val parcel = Parcel.obtain()
        event.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val createdEvent = AgentTaskEvent.ExtraContent.CREATOR.createFromParcel(parcel)
        parcel.recycle()

        assertThat(createdEvent).isNotNull()
        assertThat(createdEvent.text.toString()).isEqualTo(event.text.toString())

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
    }

    @Test
    @ApiTest(apis = ["android.agenticon.AgentTaskEvent.ExtraContent.Builder#build"])
    fun testBuilder_noTextOrIcon_throwsException() {
        val builder = AgentTaskEvent.ExtraContent.Builder(text).setText(null)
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
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#build"
        ]
    )
    fun testBuilder_tooManyLeadingIcons_truncatesList() {
        val leadingIcons = buildList {
            repeat(getMaxAllowedLeadingIcons() + 1) {
                add(Icon.createWithResource(context, android.R.drawable.ic_menu_help))
            }
        }
        val extraContent = AgentTaskEvent.ExtraContent.Builder(leadingIcons, emptyList()).build()

        assertThat(extraContent.leadingIcons)
            .containsExactlyElementsIn(
                leadingIcons.take(getMaxAllowedLeadingIcons())
            ).inOrder()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#setLeadingIcons",
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#build"
        ]
    )
    fun testSetLeadingIcons_tooManyLeadingIcons_truncatesList() {
        val leadingIcons = buildList {
            repeat(getMaxAllowedLeadingIcons() + 1) {
                add(Icon.createWithResource(context, android.R.drawable.ic_menu_help))
            }
        }
        val extraContent = AgentTaskEvent.ExtraContent.Builder("test")
            .setLeadingIcons(leadingIcons)
            .build()

        assertThat(extraContent.leadingIcons)
            .containsExactlyElementsIn(
                leadingIcons.take(getMaxAllowedLeadingIcons())
            ).inOrder()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#build"
        ]
    )
    fun testBuilder_tooManyTrailingIcons_truncatesList() {
        val trailingIcons = buildList {
            repeat(getMaxAllowedTrailingIcons() + 1) {
                add(Icon.createWithResource(context, android.R.drawable.ic_menu_help))
            }
        }

        val extraContent = AgentTaskEvent.ExtraContent.Builder(emptyList(), trailingIcons).build()

        assertThat(extraContent.trailingIcons)
            .containsExactlyElementsIn(
                trailingIcons.take(getMaxAllowedTrailingIcons())
            ).inOrder()
    }

    @Test
    @ApiTest(
        apis = [
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#Builder",
            "android.agenticon.AgentTaskEvent.ExtraContent.Builder#build"
        ]
    )
    fun testSetTrailingIcons_tooManyTrailingIcons_truncatesList() {
        val trailingIcons = buildList {
            repeat(getMaxAllowedTrailingIcons() + 1) {
                add(Icon.createWithResource(context, android.R.drawable.ic_menu_help))
            }
        }
        val extraContent = AgentTaskEvent.ExtraContent.Builder("test")
            .setTrailingIcons(trailingIcons)
            .build()

        assertThat(extraContent.trailingIcons)
            .containsExactlyElementsIn(
                trailingIcons.take(getMaxAllowedTrailingIcons())
            ).inOrder()
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        private fun <T> nullValue(): T = null as T
    }
}
