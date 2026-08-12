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

import android.Manifest.permission.BYPASS_ROLE_QUALIFICATION
import android.Manifest.permission.FORCE_STOP_PACKAGES
import android.Manifest.permission.MANAGE_NOTIFICATIONS
import android.Manifest.permission.MANAGE_ROLE_HOLDERS
import android.Manifest.permission.OBSERVE_ROLE_HOLDERS
import android.Manifest.permission.QUERY_USERS
import android.app.Notification as AndroidNotification
import android.app.NotificationManager
import android.app.supervision.PackageUsagePolicy
import android.app.supervision.flags.Flags
import android.app.usage.AppUsageDuration
import android.app.usage.AppUsageDurationQuery
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.annotations.NotificationsTest
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.notifications.Notification
import com.android.bedstead.nene.notifications.NotificationListener
import com.android.bedstead.nene.utils.Poll
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.bedstead.testapp.TestAppInstance
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.SystemUtil.runShellCommand
import com.android.compatibility.common.util.supervision.waitForSupervisionRoleHolderRemoved
import com.android.compatibility.common.util.supervision.withSupervisionRoleHeld
import com.android.eventlib.EventLogs
import com.android.eventlib.truth.EventLogsSubject.assertThat
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(Flags.FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS)
class SupervisionPolicyTest : BaseSupervisionTest() {

    private val usageStatsManager by lazy {
        context.getSystemService(UsageStatsManager::class.java)!!
    }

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
                assertThat(policy.getTimeLimit()).isEqualTo(Duration.ZERO)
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

    @Test
    @EnsureHasPermission(
        BYPASS_ROLE_QUALIFICATION,
        MANAGE_ROLE_HOLDERS,
        QUERY_USERS,
        OBSERVE_ROLE_HOLDERS,
        FORCE_STOP_PACKAGES,
    )
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setTimeLimit",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.PackageUsagePolicy#getPackageName",
                "android.app.supervision.PackageUsagePolicy#getTimeLimit",
                "android.app.supervision.PackageUsagePolicy#getType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.Policy.Builder#setVersion",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
                "android.app.usage.UsageStatsManager#queryAppUsageDuration",
                "android.content.pm.PackageManager#isPackageSuspended",
            ]
    )
    @RequireFlagsEnabled(
        Flags.FLAG_ENABLE_SUPERVISION_PACKAGE_USAGE_APIS,
        Flags.FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS,
    )
    fun setPolicy_packageUsagePolicy_timeLimitReached_suspendsApp() {
        withTestApp(NOT_EMPTY_TEST_APP_PACKAGE_NAME) { testApp ->
            withSupervisionApps(count = 1) { (supervisionApp) ->
                val targetPkg = testApp.packageName()
                setAndVerifyPackageUsageTimeLimitPolicy(
                    supervisionApp,
                    targetPkg,
                    Duration.ofSeconds(3),
                )

                launchAppAndEnsureForeground(targetPkg)
                try {
                    awaitPackageSuspendedState(targetPkg, suspended = true)
                } finally {
                    // Ensure the test app is force-stopped even if polling fails or times out.
                    stopAndAwaitTermination(testApp)
                }
            }
        }
    }

    @Test
    @EnsureHasPermission(
        BYPASS_ROLE_QUALIFICATION,
        MANAGE_ROLE_HOLDERS,
        QUERY_USERS,
        OBSERVE_ROLE_HOLDERS,
        FORCE_STOP_PACKAGES,
    )
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setTimeLimit",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.PackageUsagePolicy#getPackageName",
                "android.app.supervision.PackageUsagePolicy#getTimeLimit",
                "android.app.supervision.PackageUsagePolicy#getType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.Policy.Builder#setVersion",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
                "android.app.usage.UsageStatsManager#queryAppUsageDuration",
                "android.content.pm.PackageManager#isPackageSuspended",
            ]
    )
    @RequireFlagsEnabled(
        Flags.FLAG_ENABLE_SUPERVISION_PACKAGE_USAGE_APIS,
        Flags.FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS,
    )
    fun setPolicy_packageUsagePolicy_policyChange_updatesSuspensionState() {
        withTestApp(NOT_EMPTY_TEST_APP_PACKAGE_NAME) { testApp ->
            withSupervisionApps(count = 1) { (supervisionApp) ->
                val targetPkg = testApp.packageName()

                val timeZone = ZoneId.systemDefault()
                val today = LocalDate.now(timeZone)
                val baselineUsage = getAppUsageForPackage(today, timeZone, targetPkg)

                // Accumulate foreground usage time.
                launchAppAndEnsureForeground(targetPkg)

                val usageTimeMs =
                    Poll.forValue("accumulated usage duration") {
                            val current = getAppUsageForPackage(today, timeZone, targetPkg)
                            current - baselineUsage
                        }
                        .toMeet { duration -> duration >= 4000L }
                        .timeout(Duration.ofSeconds(15))
                        .errorOnFail()
                        .await()

                stopAndAwaitTermination(testApp)

                val accumulatedUsage = baselineUsage + usageTimeMs

                // Sub-case A: Set limit above usage (L1 > U)
                val policyHigherLimit =
                    PackageUsagePolicy.Builder(targetPkg, PackageUsagePolicy.TYPE_TIME_LIMIT)
                        .setTimeLimit(Duration.ofMillis(accumulatedUsage + 10000L))
                        .build()
                setAndVerifyPackageUsagePolicy(
                    policyHigherLimit,
                    supervisionApp,
                    expectEnabled = true,
                    expectSuspended = false,
                )

                // Sub-case B: Lower limit below usage (L2 < U)
                val lowerLimitMs = baselineUsage + (usageTimeMs / 2)
                val policyLowerLimit =
                    PackageUsagePolicy.Builder(targetPkg, PackageUsagePolicy.TYPE_TIME_LIMIT)
                        .setTimeLimit(Duration.ofMillis(lowerLimitMs))
                        .setVersion(1)
                        .build()
                setAndVerifyPackageUsagePolicy(
                    policyLowerLimit,
                    supervisionApp,
                    expectEnabled = true,
                    expectSuspended = true,
                )

                // Sub-case C: Change to TYPE_ALLOWED
                val policyAllowed =
                    PackageUsagePolicy.Builder(targetPkg, PackageUsagePolicy.TYPE_ALLOWED)
                        .setVersion(2)
                        .build()
                setAndVerifyPackageUsagePolicy(
                    policyAllowed,
                    supervisionApp,
                    expectEnabled = true,
                    expectSuspended = false,
                )

                // Sub-case D: Change to TYPE_BLOCKED
                val policyBlocked =
                    PackageUsagePolicy.Builder(targetPkg, PackageUsagePolicy.TYPE_BLOCKED)
                        .setVersion(3)
                        .build()
                setAndVerifyPackageUsagePolicy(
                    policyBlocked,
                    supervisionApp,
                    expectEnabled = false,
                    expectSuspended = false,
                )
            }
        }
    }

    @Test
    @EnsureHasPermission(
        BYPASS_ROLE_QUALIFICATION,
        MANAGE_ROLE_HOLDERS,
        QUERY_USERS,
        OBSERVE_ROLE_HOLDERS,
        FORCE_STOP_PACKAGES,
        MANAGE_NOTIFICATIONS,
    )
    @NotificationsTest
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setTimeLimit",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.PackageUsagePolicy#getPackageName",
                "android.app.supervision.PackageUsagePolicy#getTimeLimit",
                "android.app.supervision.PackageUsagePolicy#getType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.Policy.Builder#setVersion",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
                "android.app.usage.UsageStatsManager#queryAppUsageDuration",
            ]
    )
    @RequireFlagsEnabled(
        Flags.FLAG_ENABLE_SUPERVISION_PACKAGE_USAGE_APIS,
        Flags.FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS,
    )
    fun setPolicy_packageUsagePolicy_thresholdReached_postsWarningNotification() {
        TestApis.notifications().createListener().use { notificationListener ->
            withTestApp(NOT_EMPTY_TEST_APP_PACKAGE_NAME) { testApp ->
                withSupervisionApps(count = 1) { (supervisionApp) ->
                    val targetPkg = testApp.packageName()
                    setAndVerifyPackageUsageTimeLimitPolicy(
                        supervisionApp,
                        targetPkg,
                        TIME_LIMIT_WITHIN_WARNING_THRESHOLD,
                    )

                    val appLabel = getAppLabel(targetPkg)
                    val expectedTitle =
                        getFrameworkString("supervision_app_time_limit_warning_title", appLabel)
                    verifyAndClearNotification(
                        notificationListener,
                        targetPkg,
                        NOTIFICATION_ID_TIME_LIMIT_WARNING,
                        expectedTitle,
                        testApp,
                    )
                }
            }
        }
    }

    @Test
    @EnsureHasPermission(
        BYPASS_ROLE_QUALIFICATION,
        MANAGE_ROLE_HOLDERS,
        QUERY_USERS,
        OBSERVE_ROLE_HOLDERS,
        FORCE_STOP_PACKAGES,
        MANAGE_NOTIFICATIONS,
    )
    @NotificationsTest
    @ApiTest(
        apis =
            [
                "android.app.supervision.PackageUsagePolicy.Builder#setPackageName",
                "android.app.supervision.PackageUsagePolicy.Builder#setTimeLimit",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.PackageUsagePolicy#getPackageName",
                "android.app.supervision.PackageUsagePolicy#getTimeLimit",
                "android.app.supervision.PackageUsagePolicy#getType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.Policy.Builder#setVersion",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
                "android.app.usage.UsageStatsManager#queryAppUsageDuration",
            ]
    )
    @RequireFlagsEnabled(
        Flags.FLAG_ENABLE_SUPERVISION_PACKAGE_USAGE_APIS,
        Flags.FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS,
    )
    fun setPolicy_packageUsagePolicy_thresholdNotReached_postsTimeLimitSetNotification() {
        TestApis.notifications().createListener().use { notificationListener ->
            withTestApp(NOT_EMPTY_TEST_APP_PACKAGE_NAME) { testApp ->
                withSupervisionApps(count = 1) { (supervisionApp) ->
                    val targetPkg = testApp.packageName()
                    setAndVerifyPackageUsageTimeLimitPolicy(
                        supervisionApp,
                        targetPkg,
                        TIME_LIMIT_ABOVE_WARNING_THRESHOLD,
                    )

                    val expectedTitle = getFrameworkString("supervision_policy_update_title")
                    verifyAndClearNotification(
                        notificationListener,
                        targetPkg,
                        NOTIFICATION_ID_POLICY_UPDATE,
                        expectedTitle,
                        testApp,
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
                "android.app.supervision.PackageUsagePolicy.Builder#setTimeLimit",
                "android.app.supervision.PackageUsagePolicy.Builder#setType",
                "android.app.supervision.PackageUsagePolicy#getPackageName",
                "android.app.supervision.PackageUsagePolicy#getTimeLimit",
                "android.app.supervision.PackageUsagePolicy#getType",
                "android.app.supervision.Policy.Builder#build",
                "android.app.supervision.Policy.Builder#setVersion",
                "android.app.supervision.SupervisionAppService#onPolicyChanged",
                "android.app.supervision.SupervisionManager#getPolicies",
                "android.app.supervision.SupervisionManager#setPolicy",
                "android.app.usage.UsageStatsManager#queryAppUsageDuration",
                "android.content.pm.PackageManager#isPackageSuspended",
            ]
    )
    @RequireFlagsEnabled(
        Flags.FLAG_ENABLE_SUPERVISION_PACKAGE_USAGE_APIS,
        Flags.FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS,
    )
    fun setPolicy_packageUsagePolicy_dailyUsageReset_unsuspendsApp() {
        withTestApp(NOT_EMPTY_TEST_APP_PACKAGE_NAME) { testApp ->
            withSupervisionApps(count = 1) { (supervisionApp) ->
                val targetPkg = testApp.packageName()
                val expectedPolicy =
                    setAndVerifyPackageUsageTimeLimitPolicy(
                        supervisionApp,
                        targetPkg,
                        Duration.ofSeconds(3),
                    )

                launchAppAndEnsureForeground(targetPkg)
                try {
                    awaitPackageSuspendedState(targetPkg, suspended = true)
                } finally {
                    stopAndAwaitTermination(testApp)
                }

                // Advance system clock to 00:00:01 of the next calendar day to trigger midnight
                // alarm & daily usage reset
                withSystemTimeAdvancedToNextDayStart {
                    awaitPackageSuspendedState(targetPkg, suspended = false)
                    assertThat(supervisionApp.supervisionManager().getPolicies())
                        .contains(expectedPolicy)
                }
            }
        }
    }

    /** Force-stops app and waits until process terminates. */
    private fun stopAndAwaitTermination(testApp: TestAppInstance) {
        testApp.pkg().forceStop()
        Poll.forValue("test app process terminated") { testApp.process() }
            .toBeNull()
            .timeout(Duration.ofSeconds(5))
            .errorOnFail()
            .await()
    }

    /** Polls until package suspension state matches [suspended]. */
    private fun awaitPackageSuspendedState(packageName: String, suspended: Boolean) {
        Poll.forValue("package suspended = $suspended") { isPackageSuspended(packageName) }
            .toBeEqualTo(suspended)
            .timeout(TIMEOUT)
            .errorOnFail()
            .await()
    }

    /**
     * Safely advances system time to 00:00:01 of the next day for [action], restoring initial time
     * in finally.
     */
    private inline fun withSystemTimeAdvancedToNextDayStart(action: () -> Unit) {
        val originalAutoTime = TestApis.settings().global().getInt("auto_time", 1)
        val startRealtime = SystemClock.elapsedRealtime()
        val startWallTime = System.currentTimeMillis()

        val timeZone = ZoneId.systemDefault()
        val nextDayOneSecMillis =
            LocalDate.now(timeZone)
                .plusDays(1)
                .atTime(0, 0, 1)
                .atZone(timeZone)
                .toInstant()
                .toEpochMilli()

        try {
            TestApis.settings().global().putInt("auto_time", 0)
            runShellCommand("cmd alarm set-time $nextDayOneSecMillis")
            action()
        } finally {
            val elapsed = SystemClock.elapsedRealtime() - startRealtime
            runShellCommand("cmd alarm set-time ${startWallTime + elapsed}")
            TestApis.settings().global().putInt("auto_time", originalAutoTime)
        }
    }

    private fun verifyAndClearNotification(
        notificationListener: NotificationListener,
        targetPkg: String,
        notificationId: Int,
        expectedTitle: String,
        testApp: TestAppInstance,
    ) {
        var notification: Notification? = null
        try {
            notification =
                notificationListener
                    .query()
                    .whereNotification()
                    .tag()
                    .isEqualTo(targetPkg)
                    .poll(TIMEOUT)
            assertThat(notification).isNotNull()

            val title =
                notification
                    ?.notification
                    ?.extras
                    ?.getCharSequence(AndroidNotification.EXTRA_TITLE)
                    ?.toString()
            assertThat(title).isEqualTo(expectedTitle)
        } finally {
            notification?.cancel()
            clearNotification(targetPkg, notificationId)
            testApp.pkg().forceStop()
        }
    }

    private fun getAppLabel(packageName: String): String {
        return context.packageManager
            .getApplicationInfo(packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES)
            .loadLabel(context.packageManager)
            .toString()
    }

    private fun getFrameworkString(name: String, vararg formatArgs: Any): String {
        val resId = context.resources.getIdentifier(name, "string", "android")
        if (resId == 0) {
            throw IllegalStateException("Framework string resource $name not found")
        }
        return context.resources.getString(resId, *formatArgs)
    }

    private fun clearNotification(packageName: String, notificationId: Int) {
        callWithShellPermissionIdentity(
            BYPASS_ROLE_QUALIFICATION,
            MANAGE_NOTIFICATIONS,
            OBSERVE_ROLE_HOLDERS,
        ) {
            val notificationManager = context.getSystemService(NotificationManager::class.java)!!
            notificationManager.cancel(packageName, notificationId)
        }
    }

    private fun launchAppAndEnsureForeground(packageName: String) {
        TestApis.device().wakeUp()
        TestApis.device().unlock()

        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)!!
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        TestApis.activities().startActivity(launchIntent)

        Poll.forValue("foreground activity") {
                TestApis.activities().foregroundActivity()?.pkg()?.packageName()
            }
            .toBeEqualTo(packageName)
            .timeout(Duration.ofSeconds(5))
            .errorOnFail()
            .await()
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
    ): PackageUsagePolicy {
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
        assertThat(isPackageSuspended(policy.packageName)).isEqualTo(expectSuspended)

        return expectedPolicy
    }

    private fun setAndVerifyPackageUsageTimeLimitPolicy(
        supervisionApp: TestAppInstance,
        targetPkg: String,
        usageLimit: Duration,
    ): PackageUsagePolicy {
        val timeZone = ZoneId.systemDefault()
        val today = LocalDate.now(timeZone)
        val baselineUsage = getAppUsageForPackage(today, timeZone, targetPkg)

        val limitMs = baselineUsage + usageLimit.toMillis()
        val policy =
            PackageUsagePolicy.Builder(targetPkg, PackageUsagePolicy.TYPE_TIME_LIMIT)
                .setTimeLimit(Duration.ofMillis(limitMs))
                .build()

        return setAndVerifyPackageUsagePolicy(
            policy,
            supervisionApp,
            expectEnabled = true,
            expectSuspended = false,
        )
    }

    private fun isPackageSuspended(packageName: String): Boolean =
        context.packageManager.isPackageSuspended(packageName)

    private fun getAppUsageForPackage(date: LocalDate, zoneId: ZoneId, packageName: String): Long {
        val statsList: MutableList<AppUsageDuration> = mutableListOf()

        withSupervisionRoleHeld {
            val dayStart = date.atStartOfDay(zoneId)
            val startTime = dayStart.toInstant()
            val endTime = dayStart.plusDays(1).toInstant()

            statsList.addAll(
                usageStatsManager.queryAppUsageDuration(
                    AppUsageDurationQuery.Builder(
                            startTime.toEpochMilli(),
                            endTime.toEpochMilli(),
                            UsageStatsManager.INTERVAL_DAILY,
                        )
                        .build()
                )
            )
        }

        return statsList
            .filter { it.packageName == packageName }
            .sumOf { it.totalUsageDurationMillis }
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
        const val NOTIFICATION_ID_POLICY_UPDATE = 1
        const val NOTIFICATION_ID_TIME_LIMIT_WARNING = 2
        val TIME_LIMIT_WITHIN_WARNING_THRESHOLD = Duration.ofMinutes(4)
        val TIME_LIMIT_ABOVE_WARNING_THRESHOLD = Duration.ofMinutes(10)
    }
}
