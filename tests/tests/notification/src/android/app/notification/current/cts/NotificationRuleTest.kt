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
package android.app.notification.current.cts

import android.app.Flags
import android.app.Notification
import android.app.NotificationRule
import android.app.NotificationRule.Action.PRIMARY_ACTION_HIGHLIGHT
import android.app.NotificationRule.Action.PRIMARY_ACTION_LOW
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Parcel
import android.os.UserHandle
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.service.notification.Adjustment
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import java.time.LocalDateTime
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_NM_CONTEXTUAL_DISPLAY_LAUNCH)
class NotificationRuleTest {
    private var mContext: Context? = null

    val ruleId: Int = 101
    val ruleName: String = "rules!"
    val primaryAction: Int = NotificationRule.Action.PRIMARY_ACTION_BUNDLE
    val editAction: String = "editAction"
    val lightColor: Int = Color.RED
    val excludedPackages = listOf(1234)
    val includedPackages = listOf(5678)
    val staticBundleTypes = listOf(Adjustment.TYPE_NEWS, Adjustment.TYPE_PROMOTION)
    val userHandles = listOf(UserHandle.SYSTEM)


    @JvmField
    @Rule
    public val mCheckFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Before
    @Throws(Exception::class)
    fun setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext()
    }

    private fun createFullRule(): NotificationRule {
        return NotificationRule.Builder(
                ruleId,
                NotificationRule.Action.Builder(primaryAction)
                    .setLightColorOverride(lightColor)
                    .build(),
            )
            .setFilters(
                listOf(
                    NotificationRule.Filter.Builder()
                        .setExcludedPackageUids(excludedPackages)
                        .setIncludedPackageUids(includedPackages)
                        .setStaticBundleTypes(staticBundleTypes)
                        .setUsers(userHandles)
                        .build(),
                    NotificationRule.Filter.Builder().build(),
                )
            )
            .setCanBeDisabled(false)
            .setEditIntentAction(editAction)
            .setEnabled(false)
            .build()
    }

    @Test
    fun testBuilderConstructor() {
        val rule = createFullRule()

        assertThat(rule.id).isEqualTo(ruleId)
        assertThat(rule.editIntentAction).isEqualTo(editAction)
        assertThat(rule.isEnabled).isFalse()
        assertThat(rule.canBeDisabled()).isFalse()

        assertThat(rule.action.primaryAction).isEqualTo(primaryAction)
        assertThat(rule.action.lightColorOverride).isEqualTo(lightColor)

        assertThat(rule.filters).hasSize(2)
        val actualFilter = rule.filters.get(0)
        assertThat(actualFilter.excludedPackageUids).isEqualTo(excludedPackages)
        assertThat(actualFilter.includedPackageUids).isEqualTo(includedPackages)
        assertThat(actualFilter.staticBundleTypes).isEqualTo(staticBundleTypes)
        assertThat(actualFilter.users).isEqualTo(userHandles)
    }

    @Test
    fun testBuilderConstructor_minimal() {
        val rule =
            NotificationRule.Builder(
                    ruleId,
                    NotificationRule.Action.Builder(PRIMARY_ACTION_HIGHLIGHT).build(),
                )
                .build()
        assertThat(rule.getId()).isEqualTo(ruleId)
        assertThat(rule.getEditIntentAction()).isNull()
        assertThat(rule.isEnabled()).isTrue()
        assertThat(rule.canBeDisabled()).isTrue()
    }

    @Test
    fun testBuilder_minimal() {
        val rule =
            NotificationRule.Builder(
                ruleId,
                NotificationRule.Action.Builder(PRIMARY_ACTION_HIGHLIGHT).build(),
            )
                .setAction(NotificationRule.Action.Builder(PRIMARY_ACTION_LOW).build())
                .build()
        assertThat(rule.getId()).isEqualTo(ruleId)
        assertThat(rule.getEditIntentAction()).isNull()
        assertThat(rule.isEnabled()).isTrue()
        assertThat(rule.canBeDisabled()).isTrue()
        assertThat(rule.action.primaryAction).isEqualTo(PRIMARY_ACTION_LOW)
    }

    @Test
    fun testDescribeContents() {
        val expected = 0
        val rule =
            NotificationRule.Builder(
                    ruleId,
                    NotificationRule.Action.Builder(PRIMARY_ACTION_HIGHLIGHT).build(),
                )
                .build()
        assertThat(expected).isEqualTo(rule.describeContents())
    }

    @Test
    fun testWriteToParcel() {
        val rule = createFullRule()

        val parcel = Parcel.obtain()
        rule.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val actual = NotificationRule.CREATOR.createFromParcel(parcel)

        assertThat(actual).isEqualTo(rule)
    }
}
