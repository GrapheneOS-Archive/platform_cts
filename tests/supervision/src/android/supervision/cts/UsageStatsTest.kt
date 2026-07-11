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

package android.supervision.cts

import android.Manifest.permission.BYPASS_ROLE_QUALIFICATION
import android.Manifest.permission.FORCE_STOP_PACKAGES
import android.Manifest.permission.MANAGE_ROLE_HOLDERS
import android.Manifest.permission.OBSERVE_ROLE_HOLDERS
import android.Manifest.permission.QUERY_USERS
import android.app.supervision.flags.Flags.FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS
import android.app.supervision.flags.Flags.FLAG_ENABLE_SUPERVISION_PACKAGE_USAGE_APIS
import android.app.usage.AppUsageDuration
import android.app.usage.AppUsageDurationQuery
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.SystemClock
import android.permission.flags.Flags.FLAG_ENABLE_SYSTEM_SUPERVISION_ROLE_BEHAVIOR
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.nene.TestApis
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.supervision.withSupervisionRoleHeld
import com.google.common.truth.Truth.assertThat
import com.android.bedstead.nene.utils.Poll
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import com.android.eventlib.EventLogs
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(
    FLAG_ENABLE_SUPERVISION_PACKAGE_USAGE_APIS,
    FLAG_ENABLE_SYSTEM_SUPERVISION_ROLE_BEHAVIOR,
    FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS,
)
class UsageStatsTest : BaseSupervisionTest() {

    val usageStatsManager by lazy {
        context.getSystemService(UsageStatsManager::class.java)!!
    }

    @Before
    fun setUp() {
        EventLogs.resetLogs()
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
        apis = [
            "android.app.usage.UsageStatsManager#queryAppUsageDuration",
            "android.app.usage.AppUsageDurationQuery.Builder#build",
            "android.app.usage.AppUsageDuration#getPackageName",
            "android.app.usage.AppUsageDuration#getTotalUsageDurationMillis",
        ]
    )
    fun queryAppUsageDuration_returnsCorrectAndPartialDurations() {
        withSupervisionRoleHeld {
            setSupervisionEnabled(true)
            withTestApp(NOT_EMPTY_TEST_APP_PKG) { testApp ->
                val targetPkg = testApp.packageName()

                wakeDevice()
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                TestApis
                    .context()
                    .instrumentedContext()
                    .startActivity(homeIntent)

                val timeZone = ZoneId.systemDefault()
                val today = LocalDate.now(timeZone)

                // Retrieve baseline usage for today (prior to test app
                // launch)
                var baselineUsage =
                    getAppUsageForPackage(today, timeZone, targetPkg)

                // Launch activity and wait (partial usage reporting setup)
                launchTestActivity(targetPkg)
                Poll.forValue("foreground activity") {
                    TestApis
                        .activities()
                        .foregroundActivity()?.pkg()?.packageName()
                }
                .toBeEqualTo(targetPkg)
                .timeout(Duration.ofSeconds(5))
                .errorOnFail()
                .await()
                val startRealtime = SystemClock.elapsedRealtime()

                // Poll until the usage duration registers the foreground
                // time
                val partialUsage = Poll.forValue("partial usage duration") {
                    val current =
                        getAppUsageForPackage(today, timeZone, targetPkg)
                    if (current < baselineUsage) {
                        baselineUsage = current
                    }
                    current - baselineUsage
                }
                .toMeet { duration -> duration >= TEST_DURATION_MS }
                .timeout(Duration.ofSeconds(10))
                .errorOnFail()
                .await()

                val elapsedAfterSleep =
                    SystemClock.elapsedRealtime() - startRealtime

                assertThat(partialUsage)
                    .isAtMost(elapsedAfterSleep + TOLERANCE_MS)

                TestApis.packages().find(targetPkg).forceStop()

                Poll.forValue("test app process") { testApp.process() }
                    .toBeNull()
                    .timeout(Duration.ofSeconds(5))
                    .errorOnFail()
                    .await()

                val endRealtime = SystemClock.elapsedRealtime()
                val totalElapsed = endRealtime - startRealtime

                // Poll to ensure the final committed duration is updated
                // and remains correct
                val finalUsage = Poll.forValue("final usage duration") {
                    val current =
                        getAppUsageForPackage(today, timeZone, targetPkg)
                    if (current < baselineUsage) {
                        baselineUsage = current
                    }
                    current - baselineUsage
                }
                .toMeet { duration -> duration >= partialUsage }
                .timeout(Duration.ofSeconds(5))
                .errorOnFail()
                .await()

                assertThat(finalUsage)
                    .isAtMost(totalElapsed + TOLERANCE_MS)
            }
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.usage.AppUsageDuration#getPackageName",
            "android.app.usage.AppUsageDuration#getEndTimeMillis",
            "android.app.usage.AppUsageDuration#getStartTimeMillis",
            "android.app.usage.AppUsageDuration#getTotalUsageDurationMillis",
        ]
    )
    fun appUsageDuration_constructor_validArguments() {
        val appUsageDuration = AppUsageDuration(NOT_EMPTY_TEST_APP_PKG,
            TEST_DURATION_MS,
            TEST_START_TIME_MILLIS,
            TEST_END_TIME_MILLIS);

        assertThat(appUsageDuration.getPackageName())
            .isEqualTo(NOT_EMPTY_TEST_APP_PKG);
        assertThat(appUsageDuration.getTotalUsageDurationMillis())
            .isEqualTo(TEST_DURATION_MS);
        assertThat(appUsageDuration.getStartTimeMillis())
            .isEqualTo(TEST_START_TIME_MILLIS);
        assertThat(appUsageDuration.getEndTimeMillis())
            .isEqualTo(TEST_END_TIME_MILLIS);
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.usage.AppUsageDurationQuery#getStartTimeMillis",
            "android.app.usage.AppUsageDurationQuery#getEndTimeMillis",
            "android.app.usage.AppUsageDurationQuery#getIntervalType",
            "android.app.usage.AppUsageDurationQuery.Builder#build",
            "android.app.usage.AppUsageDurationQuery.Builder#setStartTimeMillis",
            "android.app.usage.AppUsageDurationQuery.Builder#setEndTimeMillis",
            "android.app.usage.AppUsageDurationQuery.Builder#setIntervalType",
        ]
    )
    fun appUsageDurationQuery_builder_setterMethods() {
        val query =
            AppUsageDurationQuery.Builder(
                    TEST_START_TIME_MILLIS,
                    TEST_END_TIME_MILLIS,
                    UsageStatsManager.INTERVAL_DAILY)
                .setStartTimeMillis(150L)
                .setEndTimeMillis(250L)
                .setIntervalType(UsageStatsManager.INTERVAL_WEEKLY)
                .build()

        assertThat(query.getStartTimeMillis()).isEqualTo(150L)
        assertThat(query.getEndTimeMillis()).isEqualTo(250L)
        assertThat(query.getIntervalType())
            .isEqualTo(UsageStatsManager.INTERVAL_WEEKLY)
    }

    private fun getAppUsageForPackage(
        date: LocalDate,
        zoneId: ZoneId,
        packageName: String
    ): Long {
        val dayStart = date.atStartOfDay(zoneId)
        val startTime = dayStart.toInstant()
        // Query a 2-day range (today and tomorrow) to handle any midnight
        // boundary crossings.
        val endTime = dayStart.plusDays(2).toInstant()

        val statsList =
            usageStatsManager.queryAppUsageDuration(
                AppUsageDurationQuery.Builder(
                        startTime.toEpochMilli(),
                        endTime.toEpochMilli(),
                        UsageStatsManager.INTERVAL_DAILY,
                    )
                    .build()
            )

        var totalDuration = 0L
        for (stats in statsList) {
            if (packageName == stats.packageName) {
                totalDuration += stats.totalUsageDurationMillis
            }
        }
        return totalDuration
    }

    private fun wakeDevice() {
        TestApis.device().wakeUp()
        TestApis.device().unlock()
    }

    private fun launchTestActivity(pkgName: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(pkgName)!!
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TASK
        intent.addFlags(flags)
        TestApis.context().instrumentedContext().startActivity(intent)
    }

    companion object {
        const val NOT_EMPTY_TEST_APP_PKG =
            "com.android.bedstead.testapp.NotEmptyTestApp"
        const val TEST_DURATION_MS = 3000L
        const val TOLERANCE_MS = 2000L
        const val TEST_START_TIME_MILLIS = 100L
        const val TEST_END_TIME_MILLIS = 200L
    }
}
