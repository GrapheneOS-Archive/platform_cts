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

import android.app.supervision.PackageUsagePolicy
import android.app.supervision.flags.Flags
import android.content.Intent
import android.content.pm.PackageManager
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.nene.TestApis
import com.android.bedstead.testapp.TestApp
import com.android.bedstead.testapp.TestAppInstance
import com.android.bedstead.testapp.TestAppProvider
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.supervision.waitForSupervisionRoleHolderRemoved
import com.android.compatibility.common.util.supervision.withSupervisionRoleHeld
import com.android.eventlib.EventLogs
import com.android.eventlib.truth.EventLogsSubject.assertThat
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(Flags.FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS)
class SupervisionPolicyTest : BaseSupervisionTest() {

    @Before
    fun setUp() {
        EventLogs.resetLogs()
        setSupervisionEnabled(false)
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.Policy.Builder#setVersion",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
            ]
    )
    fun setPolicy_packagePolicy_blocked_successfullyHidesApp() {
        verifySetPackageUsagePolicy(PackageUsagePolicy.TYPE_BLOCKED, expectedEnabledState = false)
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.Policy.Builder#setVersion",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
            ]
    )
    fun setPolicy_packagePolicy_allowed_successfullyUnhidesApp() {
        verifySetPackageUsagePolicy(PackageUsagePolicy.TYPE_ALLOWED, expectedEnabledState = true)
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.PackageUsagePolicy#getPackageName",
                "android.app.supervision.PackageUsagePolicy#getType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.Policy.Builder#setVersion",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
            ]
    )
    fun setPolicy_multiplePolicies_successfullyApplied() {
        withTestApp(MULTIPLE_ACTIVITIES_TEST_APP_PACKAGE_NAME) { multipleActivitiesTestApp ->
            withTestApp(NOT_EMPTY_TEST_APP_PACKAGE_NAME) { notEmptyTestApp ->
                withSupervisionApps(count = 1) { (supervisionApp) ->
                    val policy1 =
                        PackageUsagePolicy.Builder(
                                multipleActivitiesTestApp.packageName(),
                                PackageUsagePolicy.TYPE_BLOCKED,
                            )
                            .build()
                    val policy2 =
                        PackageUsagePolicy.Builder(
                                notEmptyTestApp.packageName(),
                                PackageUsagePolicy.TYPE_ALLOWED,
                            )
                            .build()

                    setAndVerifyPackageUsagePolicy(
                        policy1,
                        supervisionApp,
                        expectEnabled = false,
                        expectSuspended = false,
                    )
                    setAndVerifyPackageUsagePolicy(
                        policy2,
                        supervisionApp,
                        expectEnabled = true,
                        expectSuspended = false,
                    )
                }
            }
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.PackageUsagePolicy#getPackageName",
                "android.app.supervision.PackageUsagePolicy#getType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.Policy.Builder#setVersion",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
            ]
    )
    fun setPolicy_multipleSupervisionApps_mostRecentPolicyApplied() {
        withTestApp(NOT_EMPTY_TEST_APP_PACKAGE_NAME) { testApp ->
            withSupervisionApps(count = 2) { apps ->
                val policy1 =
                    PackageUsagePolicy.Builder(
                            testApp.packageName(),
                            PackageUsagePolicy.TYPE_ALLOWED,
                        )
                        .build()
                val policy2 =
                    PackageUsagePolicy.Builder(
                            testApp.packageName(),
                            PackageUsagePolicy.TYPE_ALLOWED,
                        )
                        .setVersion(1)
                        .build()

                val (app1, app2) = apps
                setAndVerifyPackageUsagePolicy(
                    policy1,
                    app1,
                    expectEnabled = true,
                    expectSuspended = false,
                )
                setAndVerifyPackageUsagePolicy(
                    policy2,
                    app2,
                    expectEnabled = true,
                    expectSuspended = false,
                )
            }
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#setPolicy",
            ]
    )
    fun setPolicy_multipleSupervisionApps_oneSetsAllNotified() {
        withTestApp(NOT_EMPTY_TEST_APP_PACKAGE_NAME) { testApp ->
            withSupervisionApps(count = 3) { apps ->
                apps[0]
                    .supervisionManager()
                    .setPolicy(
                        PackageUsagePolicy.Builder(
                                testApp.packageName(),
                                PackageUsagePolicy.TYPE_BLOCKED,
                            )
                            .build()
                    )

                runBlocking {
                    apps.forEachParallel { assertThat(it.events().policyChanged()).eventOccurred() }
                }
            }
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.PackageUsagePolicy#getPackageName",
                "android.app.supervision.PackageUsagePolicy#getType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.Policy.Builder#setVersion",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
            ]
    )
    fun disableSupervision_clearsPoliciesAndUnblocksApps() {
        withTestApp(NOT_EMPTY_TEST_APP_PACKAGE_NAME) { testApp ->
            withSupervisionApps(count = 1) { (supervisionApp) ->
                val policy =
                    PackageUsagePolicy.Builder(
                            testApp.packageName(),
                            PackageUsagePolicy.TYPE_BLOCKED,
                        )
                        .build()
                setAndVerifyPackageUsagePolicy(
                    policy,
                    supervisionApp,
                    expectEnabled = false,
                    expectSuspended = false,
                )
                assertThat(getApplicationEnabledState(testApp.packageName())).isFalse()

                waitForBroadcast(testApp.packageName(), Intent.ACTION_PACKAGE_ADDED) {
                    setSupervisionEnabled(false)
                }
                assertThat(getApplicationEnabledState(testApp.packageName())).isTrue()

                // Wait until role holder is actually cleared before re-adding it
                roleManager.waitForSupervisionRoleHolderRemoved(supervisionApp.packageName())

                // Re-add the supervision role, which was lost when supervision was disabled.
                withSupervisionRoleHeld(listOf(supervisionApp.packageName())) {
                    assertThat(supervisionApp.supervisionManager().getPolicies()).isEmpty()
                }
            }
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.SupervisionManager#setPolicy",
            ]
    )
    fun setPolicy_supervisionDisabled_throwsIllegalStateException() {
        withTestApp(NOT_EMPTY_TEST_APP_PACKAGE_NAME) { testApp ->
            withSupervisionApps(count = 1, supervisionEnabled = false) { (supervisionApp) ->
                assertThat(supervisionManager.isSupervisionEnabled()).isFalse()

                val policy =
                    PackageUsagePolicy.Builder(
                            testApp.packageName(),
                            PackageUsagePolicy.TYPE_BLOCKED,
                        )
                        .build()

                assertFailsWith<IllegalStateException> {
                    supervisionApp.supervisionManager().setPolicy(policy)
                }
            }
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.PackageUsagePolicy.Builder#setTimeLimit",
                "android.app.supervision.PackageUsagePolicy#getPackageName",
                "android.app.supervision.PackageUsagePolicy#getType",
                "android.app.supervision.PackageUsagePolicy#getTimeLimit",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
            ]
    )
    @RequireFlagsEnabled(Flags.FLAG_ENABLE_SUPERVISION_PACKAGE_USAGE_APIS)
    fun setPolicy_packageUsagePolicy_timeLimit_successfullyApplied() {
        withTestApp(MULTIPLE_ACTIVITIES_TEST_APP_PACKAGE_NAME) { testApp ->
            withSupervisionApps(count = 1) { (supervisionApp) ->
                val policy =
                    PackageUsagePolicy.Builder(
                            testApp.packageName(),
                            PackageUsagePolicy.TYPE_TIME_LIMIT,
                        )
                        .setTimeLimit(Duration.ZERO)
                        .build()
                setAndVerifyPackageUsagePolicy(
                    policy,
                    supervisionApp,
                    expectEnabled = true,
                    expectSuspended = true,
                )
                // TODO(b/479504075): Assert that the notification is shown.
            }
        }
    }

    private fun verifySetPackageUsagePolicy(
        type: Int,
        expectedEnabledState: Boolean,
        expectSuspended: Boolean = false,
    ) {
        withTestApp(MULTIPLE_ACTIVITIES_TEST_APP_PACKAGE_NAME) { testApp ->
            withSupervisionApps(count = 1) { (supervisionApp) ->
                val policy = PackageUsagePolicy.Builder(testApp.packageName(), type).build()
                setAndVerifyPackageUsagePolicy(
                    policy,
                    supervisionApp,
                    expectedEnabledState,
                    expectSuspended,
                )
            }
        }
    }

    private fun setAndVerifyPackageUsagePolicy(
        policy: PackageUsagePolicy,
        supervisionApp: TestAppInstance,
        expectEnabled: Boolean,
        expectSuspended: Boolean,
    ) {
        // If the app is already in the expected state, then no broadcast will be sent.
        val expectBroadcast = getApplicationEnabledState(policy.packageName) != expectEnabled
        val expectedPolicy =
            PackageUsagePolicy.Builder(policy).setVersion(policy.version + 1).build()

        maybeWaitForPackageBroadcast(expectBroadcast, expectEnabled, policy.packageName) {
            supervisionApp.supervisionManager().setPolicy(policy)
        }

        val onPolicyChangedEvent =
            supervisionApp.events().policyChanged().wherePolicy().isEqualTo(expectedPolicy)
        assertThat(onPolicyChangedEvent).eventOccurredWithin(TIMEOUT)
        assertThat(supervisionApp.supervisionManager().getPolicies()).contains(expectedPolicy)
        assertThat(getApplicationEnabledState(policy.packageName)).isEqualTo(expectEnabled)
        assertThat(context.packageManager.isPackageSuspended(policy.packageName))
            .isEqualTo(expectSuspended)
    }

    private fun withTestApp(packageName: String, action: (app: TestAppInstance) -> Unit) {
        val app: TestApp = TestAppProvider().query().wherePackageName().isEqualTo(packageName).get()

        installAndWaitForBroadcast(app)
        val appInstance = app.instance(TestApis.users().instrumented())

        try {
            action(appInstance)
        } finally {
            uninstallAndWaitForBroadcast(appInstance)
        }
    }

    private fun maybeWaitForPackageBroadcast(
        shouldWait: Boolean,
        packageAdded: Boolean,
        packageName: String,
        action: () -> Unit,
    ) {
        if (!shouldWait) {
            action()
            return
        }
        val intentAction =
            if (packageAdded) Intent.ACTION_PACKAGE_ADDED else Intent.ACTION_PACKAGE_REMOVED
        waitForBroadcast(packageName, intentAction, action)
    }

    private fun getApplicationEnabledState(packageName: String): Boolean {
        val pm: PackageManager = context.packageManager
        try {
            // First, check for installed apps. This will return the correct enabled state.
            val appInfo = pm.getApplicationInfo(packageName, 0)
            return appInfo.enabled
        } catch (e: PackageManager.NameNotFoundException) {
            // Not found in installed apps, check uninstalled apps.
            try {
                pm.getApplicationInfo(packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES)
                // If found in uninstalled, it is not enabled.
                return false
            } catch (e2: PackageManager.NameNotFoundException) {
                // Not found in either installed or uninstalled.
                throw IllegalStateException(
                    "Package $packageName not found in installed or uninstalled apps"
                )
            }
        }
    }

    private companion object {
        const val MULTIPLE_ACTIVITIES_TEST_APP_PACKAGE_NAME =
            "com.android.bedstead.testapp.MultipleActivitiesTestApp"
        const val NOT_EMPTY_TEST_APP_PACKAGE_NAME = "com.android.bedstead.testapp.NotEmptyTestApp"
    }
}
