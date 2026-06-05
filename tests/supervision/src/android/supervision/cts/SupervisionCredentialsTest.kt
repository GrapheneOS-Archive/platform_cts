/*
 * Copyright (C) 2025 The Android Open Source Project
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

package android.supervision.cts

import android.Manifest.permission.CREATE_USERS
import android.Manifest.permission.MANAGE_USERS
import android.Manifest.permission.QUERY_USERS
import android.app.supervision.flags.Flags
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.android.activitycontext.ActivityContext
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.annotations.RequireNotAutomotive
import com.android.bedstead.harrier.annotations.RequireNotTv
import com.android.bedstead.harrier.annotations.RequireNotWatch
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.android.eventlib.truth.EventLogsSubject.assertThat
import com.android.xts.root.annotations.RequireRootInstrumentation
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import kotlin.test.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(Flags.FLAG_SUPERVISION_MANAGER_APIS)
@RequireNotAutomotive(reason = "Supervision credentials are only supported on phones and tablets")
@RequireNotWatch(reason = "Supervision credentials are only supported on phones and tablets")
@RequireNotTv(reason = "Supervision credentials are only supported on phones and tablets")
@ApiTest(
    apis = ["android.app.supervision.SupervisionManager#createConfirmSupervisionCredentialsIntent"]
)
class SupervisionCredentialsTest : BaseSupervisionTest() {

    @Test
    @EnsureHasPermission(MANAGE_USERS)
    @RequireRootInstrumentation(reason = "Use of MANAGE_USERS")
    fun createConfirmSupervisionCredentialsIntent_hasManageUsersPermission_returnsValidIntent() {
        withSupervisingUser { verifyCreateConfirmSupervisionCredentialsIntentIsValid() }
    }

    @Test
    @EnsureHasPermission(QUERY_USERS)
    fun createConfirmSupervisionCredentialsIntent_hasQueryUsersPermission_returnsValidIntent() {
        withSupervisingUser { verifyCreateConfirmSupervisionCredentialsIntentIsValid() }
    }

    @Test
    @EnsureDoesNotHavePermission(MANAGE_USERS, QUERY_USERS)
    fun createConfirmSupervisionCredentialsIntent_noPermission_throwsException() {
        assertFailsWith<SecurityException> {
            supervisionManager.createConfirmSupervisionCredentialsIntent()
        }
    }

    @Test
    @EnsureHasPermission(QUERY_USERS, CREATE_USERS)
    fun createConfirmSupervisionCredentialsIntent_supervisionNotEnabled_returnsNull() {
        withSupervisingUser(supervisionEnabled = false) {
            verifyCreateConfirmSupervisionCredentialsIntentIsNull()
        }
    }

    @Test
    @EnsureHasPermission(QUERY_USERS)
    fun createConfirmSupervisionCredentialsIntent_noSupervisingUser_returnsNull() {
        setSupervisionEnabled(true)
        verifyCreateConfirmSupervisionCredentialsIntentIsNull()
    }

    @Test
    @EnsureHasPermission(QUERY_USERS, CREATE_USERS)
    fun createConfirmSupervisionCredentialsIntent_supervisingUserMissingSecureLock_returnsNull() {
        withSupervisingUser(hasPin = false) {
            verifyCreateConfirmSupervisionCredentialsIntentIsNull()
        }
    }

    @Test
    @ApiTest(
        apis = ["android.app.supervision.SupervisionManager#ACTION_CONFIRM_SUPERVISION_APPROVAL"]
    )
    @RequireFlagsEnabled(Flags.FLAG_ENABLE_CONFIRM_SUPERVISION_APPROVAL_API)
    @EnsureHasPermission(QUERY_USERS, CREATE_USERS)
    fun supervisionCredentialsNotSet_singleApprovalMethod_launchApprovalActivity() {
        withSupervisionApps(1) { apps ->
            withSupervisingUser(hasPin = false) {
                val intent =
                    supervisionManager.createConfirmSupervisionCredentialsIntent()
                        ?: fail("createConfirmSupervisionCredentialsIntent() returned null")

                startActivityForResult(intent) {
                    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                    val testSupervisionAppButton =
                        device.wait(
                            Until.findObject(
                                By.res("android:id/title").text("Test Supervision App")
                            ),
                            UI_TIMEOUT_MS,
                        ) ?: fail("Test Supervision App option is missing")
                    testSupervisionAppButton.click()
                }
            }
        }
    }

    @Test
    @ApiTest(
        apis = ["android.app.supervision.SupervisionManager#ACTION_CONFIRM_SUPERVISION_APPROVAL"]
    )
    @RequireFlagsEnabled(Flags.FLAG_ENABLE_CONFIRM_SUPERVISION_APPROVAL_API)
    @EnsureHasPermission(QUERY_USERS, CREATE_USERS)
    fun supervisionCredentialsSet_otherApprovalMethodsAvailable_launchApprovalActivity() {
        withSupervisionApps(1) { apps ->
            withSupervisingUser(hasPin = true) {
                val intent =
                    supervisionManager.createConfirmSupervisionCredentialsIntent()
                        ?: fail("createConfirmSupervisionCredentialsIntent() returned null")
                startActivityForResult(intent) {
                    // Verify other options button is present and click on it
                    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                    val otherOptionsButton =
                        device.wait(
                            Until.findObject(By.res("com.android.settings:id/other_options")),
                            UI_TIMEOUT_MS,
                        ) ?: fail("Other options button is missing")
                    otherOptionsButton.click()

                    // Verify Test Supervision App option is present and click on it
                    val testSupervisionAppButton =
                        device.wait(
                            Until.findObject(
                                By.res("android:id/title").text("Test Supervision App")
                            ),
                            UI_TIMEOUT_MS,
                        ) ?: fail("Test Supervision App option is missing")
                    testSupervisionAppButton.click()
                }
            }
        }
    }

    private fun verifyCreateConfirmSupervisionCredentialsIntentIsValid() {
        val intent = supervisionManager.createConfirmSupervisionCredentialsIntent()
        assertThat(intent?.action).isEqualTo(ACTION_CONFIRM_SUPERVISION_CREDENTIALS)
        assertThat(intent?.getPackage()).isEqualTo(APPLICATION_PACKAGE)
    }

    private fun verifyCreateConfirmSupervisionCredentialsIntentIsNull() {
        val intent = supervisionManager.createConfirmSupervisionCredentialsIntent()
        assertThat(intent).isNull()
    }

    private fun startActivityForResult(intent: Intent, action: () -> Unit) {
        val requestCode = 123
        ActivityContext.runWithContext(
            { activity -> activity.startActivityForResult(intent, requestCode) },
            { activity ->
                action()

                try {
                    val result = activity.blockForActivityResult()
                    assertThat(result.requestCode).isEqualTo(requestCode)
                } catch (e: InterruptedException) {
                    throw AssertionError(e.message)
                }
            },
        )
    }

    companion object {
        private const val ACTION_CONFIRM_SUPERVISION_CREDENTIALS =
            "android.app.supervision.action.CONFIRM_SUPERVISION_CREDENTIALS"
        private const val APPLICATION_PACKAGE = "com.android.settings"
        private const val UI_TIMEOUT_MS = 5000L
    }
}
