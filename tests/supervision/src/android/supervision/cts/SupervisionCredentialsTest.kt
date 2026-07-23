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
import com.android.bedstead.testapp.TestAppInstance
import com.android.bedstead.testapp.supervisionapp.SupervisionConfirmCredentialsActivity
import com.android.compatibility.common.util.ApiTest
import com.android.eventlib.truth.EventLogsSubject.assertThat
import com.android.xts.root.annotations.RequireRootInstrumentation
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import kotlin.test.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireNotAutomotive(reason = "Supervision credentials are only supported on phones and tablets")
@RequireNotWatch(reason = "Supervision credentials are only supported on phones and tablets")
@RequireNotTv(reason = "Supervision credentials are only supported on phones and tablets")
@ApiTest(
    apis =
        [
            "android.app.supervision.SupervisionManager#createConfirmSupervisionCredentialsIntent",
            "android.app.supervision.SupervisionManager#hasSupervisionCredentials",
        ]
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
        withSupervisingUser(hasPin = false, supervisionEnabled = false) {
            withSupervisionApps(1) { apps ->
                val intent =
                    supervisionManager.createConfirmSupervisionCredentialsIntent()
                        ?: fail("createConfirmSupervisionCredentialsIntent() returned null")

                startActivityForResult(intent) {
                    // There's only one approval method, so the Supervision App activity should be
                    // launched immediately, without user action.
                    verifySupervisionConfirmCredentialsActivityStarted(apps[0])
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
        withSupervisingUser(hasPin = true, supervisionEnabled = false) {
            withSupervisionApps(1) { apps ->
                val intent =
                    supervisionManager.createConfirmSupervisionCredentialsIntent()
                        ?: fail("createConfirmSupervisionCredentialsIntent() returned null")
                startActivityForResult(intent) {
                    // Verify another way button is present and click on it
                    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                    val verifyAnotherWayButton =
                        device.wait(Until.findObject(By.res("fallback_button")), UI_TIMEOUT_MS)
                            ?: fail("Verify another way fallback button is missing")
                    verifyAnotherWayButton.click()

                    device.waitForIdle()

                    // Verify Test Supervision App option is present and click on it
                    val testSupervisionAppButton =
                        device.wait(
                            Until.findObject(By.textContains("Test Supervision App")),
                            UI_TIMEOUT_MS,
                        ) ?: fail("Test Supervision App option is missing")
                    device.waitForIdle()
                    testSupervisionAppButton.click()

                    verifySupervisionConfirmCredentialsActivityStarted(apps[0])
                }
            }
        }
    }

    @Test
    @ApiTest(
        apis = ["android.app.supervision.SupervisionManager#ACTION_CONFIRM_SUPERVISION_APPROVAL"]
    )
    @RequireFlagsEnabled(Flags.FLAG_FORWARD_ALTERNATIVE_APPROVAL_ACTIVITIES_RESULT_DATA)
    @EnsureHasPermission(QUERY_USERS, CREATE_USERS)
    fun confirmSupervisionCredentials_alternativeApproval_forwardsResultData() {
        withSupervisingUser(hasPin = false, supervisionEnabled = false) {
            withSupervisionApps(1) { apps ->
                val intent =
                    supervisionManager.createConfirmSupervisionCredentialsIntent()
                        ?: fail("createConfirmSupervisionCredentialsIntent() returned null")

                startActivityForResult(
                    intent = intent,
                    resultValidator = { resultCode, resultIntent ->
                        assertThat(resultCode).isEqualTo(android.app.Activity.RESULT_OK)
                        assertThat(resultIntent).isNotNull()
                        assertThat(resultIntent?.getStringExtra("test_payload_key"))
                            .isEqualTo("test_payload_value")
                    },
                    action = { verifySupervisionConfirmCredentialsActivityStarted(apps[0]) },
                )
            }
        }
    }

    @Test
    @RequireFlagsEnabled(Flags.FLAG_ALLOW_RESTRICTED_APPROVAL_METHODS)
    @EnsureHasPermission(MANAGE_USERS)
    @RequireRootInstrumentation(reason = "Use of MANAGE_USERS")
    fun hasSupervisionCredentials_hasManageUsersPermission_returnsTrue() {
        withSupervisingUser { assertThat(supervisionManager.hasSupervisionCredentials()).isTrue() }
    }

    @Test
    @RequireFlagsEnabled(Flags.FLAG_ALLOW_RESTRICTED_APPROVAL_METHODS)
    @EnsureHasPermission(QUERY_USERS)
    fun hasSupervisionCredentials_hasQueryUsersPermission_returnsTrue() {
        withSupervisingUser { assertThat(supervisionManager.hasSupervisionCredentials()).isTrue() }
    }

    @Test
    @RequireFlagsEnabled(Flags.FLAG_ALLOW_RESTRICTED_APPROVAL_METHODS)
    @EnsureDoesNotHavePermission(MANAGE_USERS, QUERY_USERS)
    fun hasSupervisionCredentials_noPermission_throwsException() {
        assertFailsWith<SecurityException> { supervisionManager.hasSupervisionCredentials() }
    }

    @Test
    @RequireFlagsEnabled(Flags.FLAG_ALLOW_RESTRICTED_APPROVAL_METHODS)
    @EnsureHasPermission(QUERY_USERS, CREATE_USERS)
    fun hasSupervisionCredentials_supervisionDisabled_noPin_returnsFalse() {
        withSupervisingUser(supervisionEnabled = false, hasPin = false) {
            assertThat(supervisionManager.hasSupervisionCredentials()).isFalse()
        }
    }

    @Test
    @RequireFlagsEnabled(Flags.FLAG_ALLOW_RESTRICTED_APPROVAL_METHODS)
    @EnsureHasPermission(QUERY_USERS, CREATE_USERS)
    fun hasSupervisionCredentials_supervisionEnabled_noPin_returnsFalse() {
        withSupervisingUser(hasPin = false) {
            assertThat(supervisionManager.hasSupervisionCredentials()).isFalse()
        }
    }

    /** Verifies that the Supervision Confirm Credentials Activity was launched. */
    private fun verifySupervisionConfirmCredentialsActivityStarted(app: TestAppInstance) {
        val activityStartedEvent =
            assertThat(
                    app.events()
                        .activityStarted()
                        .whereActivity()
                        .activityClass()
                        .className()
                        .isEqualTo(SupervisionConfirmCredentialsActivity.ACTIVITY_CLASS_NAME)
                )
                .eventOccurredWithin(TIMEOUT)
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

    private fun startActivityForResult(
        intent: Intent,
        resultValidator: (Int, Intent?) -> Unit = { _, _ -> },
        action: () -> Unit,
    ) {
        val requestCode = 123
        ActivityContext.runWithContext(
            { activity -> activity.startActivityForResult(intent, requestCode) },
            { activity ->
                action()

                try {
                    val result = activity.blockForActivityResult()
                    assertThat(result.requestCode).isEqualTo(requestCode)
                    resultValidator(result.resultCode, result.intent)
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
