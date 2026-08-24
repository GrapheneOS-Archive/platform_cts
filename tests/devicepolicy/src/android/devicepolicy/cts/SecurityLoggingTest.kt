/*
 * Copyright (C) 2023 The Android Open Source Project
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
package android.devicepolicy.cts

import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.app.admin.PackageDetails
import android.app.admin.SecurityLog
import android.app.admin.SecurityLog.SecurityEvent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.VersionedPackage
import android.os.SystemClock
import android.os.UserHandle
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest
import com.android.bedstead.enterprise.annotations.EnsureHasProfileOwner
import com.android.bedstead.enterprise.annotations.EnsureHasWorkProfile
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.enterprise.dpcOnly
import com.android.bedstead.enterprise.policies.GlobalSecurityLogging
import com.android.bedstead.enterprise.policies.SecurityLogging
import com.android.bedstead.enterprise.profileOwner
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.UserType
import com.android.bedstead.harrier.annotations.Postsubmit
import com.android.bedstead.harrier.annotations.SlowApiTest
import com.android.bedstead.multiuser.additionalUser
import com.android.bedstead.multiuser.annotations.EnsureHasAdditionalUser
import com.android.bedstead.multiuser.annotations.EnsureHasNoAdditionalUser
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.users.UserReference
import com.android.bedstead.nene.utils.BlockingBroadcastReceiver
import com.android.bedstead.permissions.CommonPermissions
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.bedstead.remotedpc.RemotePolicyManager
import com.android.bedstead.testapp.TestApp
import com.android.bedstead.testapps.testApps
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.BlockingCallback
import com.android.eventlib.truth.EventLogsSubject.assertThat
import com.google.common.truth.Truth.assertThat
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.util.concurrent.BlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.function.Consumer
import org.junit.Assume
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.testng.Assert.assertThrows

@RunWith(BedsteadJUnit4::class)
class SecurityLoggingTest {
    @CannotSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setSecurityLoggingEnabled"])
    fun setSecurityLoggingEnabled_notPermitted_throwsException() {
        assertThrows(SecurityException::class.java) {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), true)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setSecurityLoggingEnabled",
                "android.app.admin.DevicePolicyManager#isSecurityLoggingEnabled",
            ]
    )
    fun setSecurityLoggingEnabled_true_securityLoggingIsEnabled() {
        val originalSecurityLoggingEnabled =
            deviceState
                .dpc()
                .devicePolicyManager()
                .isSecurityLoggingEnabled(deviceState.dpc().componentName())
        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), true)
            assertThat(
                    deviceState
                        .dpc()
                        .devicePolicyManager()
                        .isSecurityLoggingEnabled(deviceState.dpc().componentName())
                )
                .isTrue()
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(
                    deviceState.dpc().componentName(),
                    originalSecurityLoggingEnabled,
                )
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setSecurityLoggingEnabled",
                "android.app.admin.DevicePolicyManager#isSecurityLoggingEnabled",
            ]
    )
    fun setSecurityLoggingEnabled_false_securityLoggingIsNotEnabled() {
        val originalSecurityLoggingEnabled =
            deviceState
                .dpc()
                .devicePolicyManager()
                .isSecurityLoggingEnabled(deviceState.dpc().componentName())
        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), false)
            assertThat(
                    deviceState
                        .dpc()
                        .devicePolicyManager()
                        .isSecurityLoggingEnabled(deviceState.dpc().componentName())
                )
                .isFalse()
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(
                    deviceState.dpc().componentName(),
                    originalSecurityLoggingEnabled,
                )
        }
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#isSecurityLoggingEnabled"])
    @Postsubmit(reason = "new test")
    @CannotSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    fun isSecurityLoggingEnabled_notPermitted_throwsException() {
        // TODO(b/357870197): Clean up the flag check when
        // policyStreamliningSecurityLoggingEnabled is enabled by default, and update
        // SecurityLogging.java enterprise policy definition to allow Profile Owner for the getter.
        if (android.app.admin.flags.Flags.policyStreamliningSecurityLoggingEnabled()) {
            Assume.assumeFalse(
                "Profile Owner is permitted for this getter under streamlining flag",
                isProfileOwner(deviceState.dpc()),
            )
        }

        assertThrows(SecurityException::class.java) {
            deviceState
                .dpc()
                .devicePolicyManager()
                .isSecurityLoggingEnabled(deviceState.dpc().componentName())
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#isSecurityLoggingEnabled"])
    @RequireFlagsEnabled(
        android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SECURITY_LOGGING_ENABLED
    )
    @EnsureHasWorkProfile
    @EnsureHasProfileOwner(onUser = UserType.WORK_PROFILE)
    fun isSecurityLoggingEnabled_profileOwnerUnderFlag_doesNotThrowException() {
        val dpc = deviceState.profileOwner(UserType.WORK_PROFILE)

        // Work Profile Owner is allowed to call isSecurityLoggingEnabled under the streamlining
        // flag.
        // It returns false by default.
        val enabled = dpc.devicePolicyManager().isSecurityLoggingEnabled(dpc.componentName())
        assertThat(enabled).isFalse()
    }

    @CannotSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrieveSecurityLogs"])
    fun retrieveSecurityLogs_notPermitted_throwsException() {
        if (android.app.admin.flags.Flags.policyStreamliningSecurityLoggingEnabled()) {
            Assume.assumeFalse(
                "Affiliated Profile Owner is permitted to retrieve security logs " +
                    "under streamlining flag",
                isAffiliatedProfileOwner(deviceState.dpc()),
            )
        }
        ensureNoAdditionalFullUsers()
        assertThrows(SecurityException::class.java) {
            deviceState
                .dpc()
                .devicePolicyManager()
                .retrieveSecurityLogs(deviceState.dpc().componentName())
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DeviceAdminReceiver#onSecurityLogsAvailable",
                "android.app.admin.DevicePolicyManager#retrieveSecurityLogs",
            ]
    )
    fun retrieveSecurityLogs_logsCanBeFetchedAfterOnSecurityLogsAvailableCallback() {
        ensureNoAdditionalFullUsers()

        val dpc = deviceState.dpc()

        try {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), true)

            TestApis.devicePolicy().forceSecurityLogs()
            assertThat(dpc.events().securityLogsAvailable()).eventOccurred()

            val logs = dpc.devicePolicyManager().retrieveSecurityLogs(dpc.componentName())
            assertThat(logs).isNotNull()
            assertThat(logs.stream().filter { e -> e.tag == SecurityLog.TAG_LOGGING_STARTED })
                .isNotNull()
        } finally {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(apis = ["android.app.admin.SecurityLog.SecurityEvent#getData"])
    @RequireFlagsEnabled(
        android.app.dataleakprevention.flags.Flags.FLAG_ENABLE_DATA_LEAK_PREVENTION
    )
    fun securityEvent_getDataWithTypedClass_returnsCorrectTypeOrThrowsClassCastException() {
        ensureNoAdditionalFullUsers()

        val dpc = deviceState.dpc()

        try {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), true)

            // Generate a real system log for TAG_KEY_GENERATED and get its finder predicate
            val predicate = makeUniqueEvent()

            TestApis.devicePolicy().forceSecurityLogs()
            assertThat(dpc.events().securityLogsAvailable()).eventOccurred()

            val logs = dpc.devicePolicyManager().retrieveSecurityLogs(dpc.componentName())
            assertThat(logs).isNotNull()

            // Find the unique KEY_GENERATED event we just caused
            val log = logs.find(predicate)
            assertThat(log).isNotNull()

            // POSITIVE testing path: successfully decode via the authentic underlying type (Array)
            val dataArray = log!!.getData(Array<Any>::class.java)
            assertThat(dataArray).isNotNull()
            assertThat(dataArray.size).isGreaterThan(0) // Has a result, alias, etc

            // NEGATIVE testing path: fails elegantly with a ClassCastException on mismatch
            assertThrows(ClassCastException::class.java) { log.getData(String::class.java) }
        } finally {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#reportUserLoginAttempt",
                "android.app.admin.DevicePolicyManager#retrieveSecurityLogs",
            ]
    )
    @RequireFlagsEnabled(
        android.app.admin.flags.Flags.FLAG_USER_LOGIN_ATTEMPT_SECURITY_LOGGING_ENABLED
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_ADMINS)
    fun reportUserLoginAttempt_logsSecurityEvents() {
        ensureNoAdditionalFullUsers()

        val dpc = deviceState.dpc()
        val userId = TestApis.users().instrumented().id()
        val testStartTimeNanos = System.currentTimeMillis() * 1_000_000

        try {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), true)

            localDpm.reportUserLoginAttempt(
                userId,
                DevicePolicyManager.LOGIN_ATTEMPT_STATUS_SUCCESS,
            )
            localDpm.reportUserLoginAttempt(userId, DevicePolicyManager.LOGIN_ATTEMPT_STATUS_FAILED)

            TestApis.devicePolicy().forceSecurityLogs()
            assertThat(dpc.events().securityLogsAvailable()).eventOccurred()

            val logs = dpc.devicePolicyManager().retrieveSecurityLogs(dpc.componentName())
            assertThat(logs).isNotNull()

            val loginEvents =
                logs
                    .stream()
                    .filter { e -> e.tag == SecurityLog.TAG_USER_LOGIN_ATTEMPT }
                    .filter { e -> e.timeNanos >= testStartTimeNanos }
                    .toList()
            assertThat(loginEvents.size).isEqualTo(2)

            for (event in loginEvents) {
                assertThat(event.data).isInstanceOf(Array::class.java)
                val dataArray = event.data as Array<*>
                assertThat(dataArray.size).isEqualTo(2)
                assertThat(dataArray[0]).isInstanceOf(UserHandle::class.java)
                assertThat(dataArray[1]).isInstanceOf(java.lang.Integer::class.java)
            }

            val firstEventData = loginEvents[0].data as Array<*>
            assertThat(firstEventData[0]).isEqualTo(UserHandle.of(userId))
            assertThat(firstEventData[1])
                .isEqualTo(DevicePolicyManager.LOGIN_ATTEMPT_STATUS_SUCCESS)

            val secondEventData = loginEvents[1].data as Array<*>
            assertThat(secondEventData[0]).isEqualTo(UserHandle.of(userId))
            assertThat(secondEventData[1])
                .isEqualTo(DevicePolicyManager.LOGIN_ATTEMPT_STATUS_FAILED)
        } finally {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrieveSecurityLogs"])
    @RequireFlagsEnabled(
        android.app.admin.flags.Flags.FLAG_PACKAGE_FAILURE_SECURITY_LOGGING_ENABLED
    )
    fun packageInstallAndUninstall_logsSecurityEvents() {
        val dpc = deviceState.dpc()
        val userId = TestApis.users().instrumented().id()

        try {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), true)

            val testApp = deviceState.testApps().query().get()
            val app = testApp.install()
            app.uninstall()

            TestApis.devicePolicy().forceSecurityLogs()
            assertThat(dpc.events().securityLogsAvailable()).eventOccurred()

            val logs = dpc.devicePolicyManager().retrieveSecurityLogs(dpc.componentName())
            assertThat(logs).isNotNull()

            val installEvent =
                logs
                    .stream()
                    .filter { e ->
                        e.tag == SecurityLog.TAG_PACKAGE_INSTALLED &&
                            (e.data as Array<*>)[0] == testApp.packageName() &&
                            (e.data as Array<*>)[2] == userId
                    }
                    .findFirst()
            assertThat(installEvent.isPresent).isTrue()

            val uninstallEvent =
                logs
                    .stream()
                    .filter { e ->
                        e.tag == SecurityLog.TAG_PACKAGE_UNINSTALLED &&
                            (e.data as Array<*>)[0] == testApp.packageName() &&
                            (e.data as Array<*>)[2] == userId
                    }
                    .findFirst()
            assertThat(uninstallEvent.isPresent).isTrue()
        } finally {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrieveSecurityLogs"])
    @RequireFlagsEnabled(
        android.app.admin.flags.Flags.FLAG_PACKAGE_FAILURE_SECURITY_LOGGING_ENABLED
    )
    fun packageInstallFailure_logsSecurityEvent() {
        val dpc = deviceState.dpc()
        val userId = TestApis.users().instrumented().id()
        val context = TestApis.context().instrumentedContext()

        try {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), true)

            val testOnlyApp = deviceState.testApps().query().whereTestOnly().isTrue().get()

            TestApis.permissions()
                .withPermission(
                    CommonPermissions.INSTALL_PACKAGES,
                    CommonPermissions.INSTALL_TEST_ONLY_PACKAGE,
                )
                .use { triggerInstallFailure(context, testOnlyApp) }

            TestApis.devicePolicy().forceSecurityLogs()
            assertThat(dpc.events().securityLogsAvailable()).eventOccurred()

            val logs = dpc.devicePolicyManager().retrieveSecurityLogs(dpc.componentName())
            assertThat(logs).isNotNull()

            assertPackageInstallFailureEvent(logs, userId, testOnlyApp.packageName())
        } finally {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrieveSecurityLogs"])
    @RequireFlagsEnabled(
        android.app.admin.flags.Flags.FLAG_PACKAGE_FAILURE_SECURITY_LOGGING_ENABLED
    )
    fun packageUninstallFailure_logsSecurityEvent() {
        val dpc = deviceState.dpc()
        val userId = TestApis.users().instrumented().id()
        val context = TestApis.context().instrumentedContext()

        try {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), true)

            val testApp = deviceState.testApps().query().whereTestOnly().isFalse().get()

            TestApis.permissions()
                .withPermission(
                    CommonPermissions.INSTALL_PACKAGES,
                    CommonPermissions.DELETE_PACKAGES,
                )
                .use { installAndTriggerUninstallFailure(context, testApp) }

            TestApis.devicePolicy().forceSecurityLogs()
            assertThat(dpc.events().securityLogsAvailable()).eventOccurred()

            val logs = dpc.devicePolicyManager().retrieveSecurityLogs(dpc.componentName())
            assertThat(logs).isNotNull()

            assertPackageUninstallFailureEvent(logs, userId, testApp.packageName())
        } finally {
            dpc.devicePolicyManager().setSecurityLoggingEnabled(dpc.componentName(), false)
        }
    }

    private fun installAndTriggerUninstallFailure(
        context: Context,
        testApp: TestApp,
    ) {
        val packageInstaller = context.packageManager.packageInstaller
        val installParams =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        installParams.setAppPackageName(testApp.packageName())
        val installSuccessAction = "android.devicepolicy.cts.INSTALL_SUCCESS_ACTION"
        // PackageInstaller session commit delivers result asynchronously via an IntentSender.
        // We register a BlockingBroadcastReceiver to synchronously await the installation result.
        BlockingBroadcastReceiver.create(context, installSuccessAction).register().use { receiver ->
            val intent = Intent(installSuccessAction).setPackage(context.packageName)
            val pendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    0,
                    intent,
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val sessionId = packageInstaller.createSession(installParams)
            val session = packageInstaller.openSession(sessionId)
            session.openWrite("base.apk", 0, -1).use { out -> out.write(testApp.apkBytes()) }
            session.commit(pendingIntent.intentSender)
            receiver.awaitForBroadcast()
        }

        try {
            // Trigger uninstall failure: uninstall with mismatched version code.
            // PackageInstaller uninstallation completes asynchronously via IntentSender.
            val uninstallAction = "android.devicepolicy.cts.UNINSTALL_ACTION"
            BlockingBroadcastReceiver.create(context, uninstallAction).register().use { receiver ->
                val intent = Intent(uninstallAction).setPackage(context.packageName)
                val pendingIntent =
                    PendingIntent.getBroadcast(
                        context,
                        0,
                        intent,
                        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                packageInstaller.uninstall(
                    VersionedPackage(testApp.packageName(), 999999),
                    pendingIntent.intentSender,
                )
                receiver.awaitForBroadcast()
            }
        } finally {
            // Clean up testApp
            val cleanupAction = "android.devicepolicy.cts.CLEANUP_ACTION"
            BlockingBroadcastReceiver.create(context, cleanupAction).register().use { receiver ->
                val intent = Intent(cleanupAction).setPackage(context.packageName)
                val pendingIntent =
                    PendingIntent.getBroadcast(
                        context,
                        0,
                        intent,
                        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                packageInstaller.uninstall(testApp.packageName(), pendingIntent.intentSender)
                receiver.awaitForBroadcast()
            }
        }
    }

    private fun triggerInstallFailure(
        context: Context,
        testOnlyApp: TestApp,
    ) {
        val packageInstaller = context.packageManager.packageInstaller
        val params =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(testOnlyApp.packageName())
        // Attempting to install a test-only application without setting the INSTALL_ALLOW_TEST flag
        // causes PackageManager to reject the installation with INSTALL_FAILED_TEST_ONLY,
        // triggering the TAG_PACKAGE_INSTALL_FAILED security event.
        val installAction = "android.devicepolicy.cts.INSTALL_ACTION"
        BlockingBroadcastReceiver.create(context, installAction).register().use { receiver ->
            val intent = Intent(installAction).setPackage(context.packageName)
            val pendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    0,
                    intent,
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val sessionId = packageInstaller.createSession(params)
            val session = packageInstaller.openSession(sessionId)
            session.openWrite("base.apk", 0, -1).use { out -> out.write(testOnlyApp.apkBytes()) }
            session.commit(pendingIntent.intentSender)
            receiver.awaitForBroadcast()
        }
    }

    private fun SecurityEvent.getPackageFailureDetails(): PackageDetails? {
        val array = data as? Array<*> ?: return null
        return if (array.size >= 2) array[1] as? PackageDetails else null
    }

    private fun SecurityEvent.getTargetUser(): UserHandle? {
        val array = data as? Array<*> ?: return null
        return if (array.isNotEmpty()) array[0] as? UserHandle else null
    }

    private fun assertPackageInstallFailureEvent(
        logs: List<SecurityEvent>,
        userId: Int,
        expectedPackageName: String,
    ) {
        val event =
            logs
                .stream()
                .filter { e ->
                    e.tag == SecurityLog.TAG_PACKAGE_INSTALL_FAILED &&
                        e.getTargetUser() == UserHandle.of(userId) &&
                        e.getPackageFailureDetails()?.packageName == expectedPackageName
                }
                .findFirst()
        assertThat(event.isPresent).isTrue()

        val details = event.get().getPackageFailureDetails()!!
        assertThat(details.packageName).isEqualTo(expectedPackageName)
        assertThat(details.installationSource)
            .isAnyOf(
                PackageDetails.INSTALLATION_SOURCE_UNSPECIFIED,
                PackageDetails.INSTALLATION_SOURCE_PRIVILEGED_INSTALLER,
                PackageDetails.INSTALLATION_SOURCE_CUSTOM,
            )
        assertThat(details.userFacingType)
            .isAnyOf(
                PackageDetails.USER_FACING_TYPE_UNSPECIFIED,
                PackageDetails.USER_FACING_TYPE_USER_FACING,
                PackageDetails.USER_FACING_TYPE_NOT_USER_FACING,
            )
    }

    private fun assertPackageUninstallFailureEvent(
        logs: List<SecurityEvent>,
        userId: Int,
        expectedPackageName: String,
    ) {
        val event =
            logs
                .stream()
                .filter { e ->
                    e.tag == SecurityLog.TAG_PACKAGE_UNINSTALL_FAILED &&
                        e.getTargetUser() == UserHandle.of(userId) &&
                        e.getPackageFailureDetails()?.packageName == expectedPackageName
                }
                .findFirst()
        assertThat(event.isPresent).isTrue()

        val details = event.get().getPackageFailureDetails()!!
        assertThat(details.packageName).isEqualTo(expectedPackageName)
        assertThat(details.installationSource)
            .isAnyOf(
                PackageDetails.INSTALLATION_SOURCE_PRIVILEGED_INSTALLER,
                PackageDetails.INSTALLATION_SOURCE_CUSTOM,
            )
        assertThat(details.userFacingType)
            .isAnyOf(
                PackageDetails.USER_FACING_TYPE_USER_FACING,
                PackageDetails.USER_FACING_TYPE_NOT_USER_FACING,
            )
    }

    // TODO: Add test that logs are filtered for non-device-owner
    // TODO: Add test for rate limiting

    @CannotSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrievePreRebootSecurityLogs"])
    fun retrievePreRebootSecurityLogs_notPermitted_throwsException() {
        ensureNoAdditionalFullUsers()

        assertThrows(SecurityException::class.java) {
            deviceState
                .dpc()
                .devicePolicyManager()
                .retrievePreRebootSecurityLogs(deviceState.dpc().componentName())
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrievePreRebootSecurityLogs"])
    fun retrievePreRebootSecurityLogs_doesNotThrow() {
        ensureNoAdditionalFullUsers()
        val originalSecurityLoggingEnabled =
            deviceState
                .dpc()
                .devicePolicyManager()
                .isSecurityLoggingEnabled(deviceState.dpc().componentName())
        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), true)

            // Nothing to assert as this can be null on some devices
            deviceState
                .dpc()
                .devicePolicyManager()
                .retrievePreRebootSecurityLogs(deviceState.dpc().componentName())
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(
                    deviceState.dpc().componentName(),
                    originalSecurityLoggingEnabled,
                )
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class], singleTestOnly = true)
    @EnsureHasAdditionalUser
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrieveSecurityLogs"])
    fun retrieveSecurityLogs_unaffiliatedAdditionalUser_throwsException() {
        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), true)
            assertThrows(SecurityException::class.java) {
                deviceState
                    .dpc()
                    .devicePolicyManager()
                    .retrieveSecurityLogs(deviceState.dpc().componentName())
            }
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @EnsureHasAdditionalUser
    @EnsureHasProfileOwner(onUser = UserType.ADDITIONAL_USER, affiliationIds = ["affiliated"])
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrieveSecurityLogs"])
    fun retrieveSecurityLogs_affiliatedAdditionalUser_doesNotThrowException() {
        TestApis.users().ensureNoOtherUsersExcept { u: UserReference ->
            u == deviceState.additionalUser() || u.isMain
        }
        val affiliationIds: MutableSet<String> =
            HashSet(
                deviceState
                    .dpcOnly()
                    .devicePolicyManager()
                    .getAffiliationIds(deviceState.dpcOnly().componentName())
            )
        affiliationIds.add("affiliated")
        deviceState
            .dpcOnly()
            .devicePolicyManager()
            .setAffiliationIds(deviceState.dpc().componentName(), affiliationIds)

        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), true)
            deviceState
                .dpc()
                .devicePolicyManager()
                .retrieveSecurityLogs(deviceState.dpc().componentName())
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @EnsureHasNoAdditionalUser
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrieveSecurityLogs"])
    fun retrieveSecurityLogs_noAdditionalUser_doesNotThrowException() {
        ensureNoAdditionalFullUsers()

        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), true)
            deviceState
                .dpc()
                .devicePolicyManager()
                .retrieveSecurityLogs(deviceState.dpc().componentName())
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class])
    @EnsureHasAdditionalUser
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrievePreRebootSecurityLogs"])
    fun retrievePreRebootSecurityLogs_unaffiliatedAdditionalUser_throwsException() {
        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), true)
            assertThrows(SecurityException::class.java) {
                deviceState
                    .dpc()
                    .devicePolicyManager()
                    .retrievePreRebootSecurityLogs(deviceState.dpc().componentName())
            }
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @EnsureHasAdditionalUser
    @EnsureHasProfileOwner(onUser = UserType.ADDITIONAL_USER, affiliationIds = ["affiliated"])
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrievePreRebootSecurityLogs"])
    fun retrievePreRebootSecurityLogs_affiliatedAdditionalUser_doesNotThrowException() {
        TestApis.users().ensureNoOtherUsersExcept { u: UserReference ->
            u == deviceState.additionalUser()
        }
        val affiliationIds: MutableSet<String> =
            HashSet(
                deviceState
                    .dpcOnly()
                    .devicePolicyManager()
                    .getAffiliationIds(deviceState.dpcOnly().componentName())
            )
        affiliationIds.add("affiliated")
        deviceState
            .dpcOnly()
            .devicePolicyManager()
            .setAffiliationIds(deviceState.dpc().componentName(), affiliationIds)

        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), true)
            deviceState
                .dpc()
                .devicePolicyManager()
                .retrievePreRebootSecurityLogs(deviceState.dpc().componentName())
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @EnsureHasNoAdditionalUser
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#retrievePreRebootSecurityLogs"])
    fun retrievePreRebootSecurityLogs_noAdditionalUser_doesNotThrowException() {
        ensureNoAdditionalFullUsers()

        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), true)
            deviceState
                .dpc()
                .devicePolicyManager()
                .retrievePreRebootSecurityLogs(deviceState.dpc().componentName())
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setSecurityLoggingEnabled(deviceState.dpc().componentName(), false)
        }
    }

    /**
     * Here and below - audit logging is only available on corporate owned devices, i.e. in the same
     * configurations when security logging is enabled, so this is a PolicyTest.
     */
    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
                "android.app.admin.DevicePolicyManager#isAuditLogEnabled",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun setAuditLogEnabled_withPermission_works() {
        ensureNoAdditionalFullUsers()

        localDpm.setAuditLogEnabled(true)
        try {
            assertThat(localDpm.isAuditLogEnabled()).isTrue()
        } finally {
            localDpm.setAuditLogEnabled(false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
                "android.app.admin.DevicePolicyManager#isAuditLogEnabled",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun setAuditLogEnabled_true_false_isFalse() {
        ensureNoAdditionalFullUsers()
        localDpm.setAuditLogEnabled(true)

        localDpm.setAuditLogEnabled(false)

        assertThat(localDpm.isAuditLogEnabled()).isFalse()
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setAuditLogEnabled"])
    @EnsureDoesNotHavePermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun setAuditLogEnabled_withoutPermission_throws() {
        ensureNoAdditionalFullUsers()

        try {
            assertThrows(SecurityException::class.java) { localDpm.setAuditLogEnabled(true) }
        } finally {
            try {
                localDpm.setAuditLogEnabled(false)
            } catch (e: Exception) {
                // ignored - the policy shouldn't be set in the first place.
            }
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
                "android.app.admin.DevicePolicyManager#setAuditLogEventCallback",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun setAuditLogEventCallback_callbackInvokedInitially() {
        ensureNoAdditionalFullUsers()

        localDpm.setAuditLogEnabled(true)
        try {
            val callback = SecurityEventCallback()
            localDpm.setAuditLogEventCallback(executor, callback)

            val events = callback.await()
            assertThat(events.stream().filter { e -> e.tag == SecurityLog.TAG_LOGGING_STARTED })
                .isNotNull()
        } finally {
            localDpm.setAuditLogEnabled(false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
                "android.app.admin.DevicePolicyManager#setAuditLogEventCallback",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun setAuditLogEventCallback_callbackInvokedFurther() {
        ensureNoAdditionalFullUsers()

        localDpm.setAuditLogEnabled(true)
        try {
            val callback = QueueingEventCallback()
            localDpm.setAuditLogEventCallback(executor, callback)

            TestApis.devicePolicy().forceSecurityLogs()

            // Wait for any events.
            assertThat(callback.poll({ true })).isNotNull()

            val eventPredicate = makeUniqueEvent()

            assertThat(callback.poll(eventPredicate)).isNotNull()
        } finally {
            localDpm.setAuditLogEnabled(false)
        }
    }

    @SlowApiTest("callback is invoked once a minute, this test waits for 2m to ensure it is not.")
    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
                "android.app.admin.DevicePolicyManager#setAuditLogEventCallback",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun setAuditLogEventCallback_auditLoggingDisabled_notInvoked() {
        ensureNoAdditionalFullUsers()

        localDpm.setAuditLogEnabled(true)
        try {
            val callback = QueueingEventCallback()
            localDpm.setAuditLogEventCallback(executor, callback)

            // Disable audit logging
            localDpm.setAuditLogEnabled(false)

            // Generate new event
            val eventPredicate = makeUniqueEvent()

            // We can't force logs since logging is not enabled, will need longer timeout.
            assertThat(callback.poll(eventPredicate, TimeUnit.MINUTES.toMillis(2))).isNull()
        } finally {
            localDpm.setAuditLogEnabled(false)
        }
    }

    @SlowApiTest("Test needs to wait to ensure the callback is not invoked.")
    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
                "android.app.admin.DevicePolicyManager#setAuditLogEventCallback",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun setAuditLogEventCallback_auditLoggingDisabled_withSecurityLoggingEnabled_notInvoked() {
        ensureNoAdditionalFullUsers()

        val dpc = deviceState.dpc()
        val remoteDpm = dpc.devicePolicyManager()
        val who = dpc.componentName()

        localDpm.setAuditLogEnabled(true)
        try {
            remoteDpm.setSecurityLoggingEnabled(who, true)
            val callback = QueueingEventCallback()
            localDpm.setAuditLogEventCallback(executor, callback)

            // Disable audit logging
            localDpm.setAuditLogEnabled(false)

            // Generate new event
            val eventPredicate = makeUniqueEvent()
            TestApis.devicePolicy().forceSecurityLogs()

            // Should timeout
            assertThat(callback.poll(eventPredicate)).isNull()
        } finally {
            localDpm.setAuditLogEnabled(false)
            remoteDpm.setSecurityLoggingEnabled(who, false)
        }
    }

    @SlowApiTest("Test needs to wait to ensure the callback is not invoked.")
    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
                "android.app.admin.DevicePolicyManager#setAuditLogEventCallback",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun setAuditLogEventCallback_callbackCleared_notInvoked() {
        ensureNoAdditionalFullUsers()

        localDpm.setAuditLogEnabled(true)
        try {
            val callback = QueueingEventCallback()
            localDpm.setAuditLogEventCallback(executor, callback)
            localDpm.clearAuditLogEventCallback()

            val eventPredicate = makeUniqueEvent()
            TestApis.devicePolicy().forceSecurityLogs()

            // Should timeout
            assertThat(callback.poll(eventPredicate)).isNull()
        } finally {
            localDpm.setAuditLogEnabled(false)
        }
    }

    @SlowApiTest("Test needs to wait to ensure the callback is not invoked.")
    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
                "android.app.admin.DevicePolicyManager#setAuditLogEventCallback",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun setAuditLogEventCallback_callbackReplaced_onlyNewCallbackInvoked() {
        ensureNoAdditionalFullUsers()

        localDpm.setAuditLogEnabled(true)
        try {
            val callback1 = QueueingEventCallback()
            localDpm.setAuditLogEventCallback(executor, callback1)

            val callback2 = QueueingEventCallback()
            localDpm.setAuditLogEventCallback(executor, callback2)

            val eventPredicate = makeUniqueEvent()
            TestApis.devicePolicy().forceSecurityLogs()

            // Should timeout on the old callback, but invoke the new one.
            assertThat(callback1.poll(eventPredicate)).isNull()
            assertThat(callback2.poll(eventPredicate)).isNotNull()
        } finally {
            localDpm.setAuditLogEnabled(false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setSecurityLoggingEnabled",
                "android.app.admin.DevicePolicyManager#retrieveSecurityLogs",
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
                "android.app.admin.DevicePolicyManager#setAuditLogEventCallback",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun mixedLogging_securityAndAuditLoggingWorkTogether() {
        ensureNoAdditionalFullUsers()

        val dpc = deviceState.dpc()
        val remoteDpm = dpc.devicePolicyManager()
        val who = dpc.componentName()

        try {
            // Enable both mechanisms
            remoteDpm.setSecurityLoggingEnabled(who, true)
            localDpm.setAuditLogEnabled(true)
            val callback = QueueingEventCallback()
            localDpm.setAuditLogEventCallback(executor, callback)

            // Generate new event
            val eventPredicate = makeUniqueEvent()

            // Verify that the new event is available in audit logging API.
            TestApis.devicePolicy().forceSecurityLogs()
            assertThat(callback.poll(eventPredicate)).isNotNull()

            // Verify that the new event is available in security logging API.
            assertThat(dpc.events().securityLogsAvailable()).eventOccurred()
            val logs = dpc.devicePolicyManager().retrieveSecurityLogs(dpc.componentName())
            assertThat(logs).isNotNull()
            assertThat(logs.stream().filter(eventPredicate)).isNotNull()
        } finally {
            localDpm.setAuditLogEnabled(false)
            remoteDpm.setSecurityLoggingEnabled(who, false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setSecurityLoggingEnabled",
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
                "android.app.admin.DevicePolicyManager#setAuditLogEventCallback",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun mixedLogging_auditLoggingWorksAfterSecurityLoggingDisabled() {
        ensureNoAdditionalFullUsers()

        val dpc = deviceState.dpc()
        val remoteDpm = dpc.devicePolicyManager()
        val who = dpc.componentName()

        try {
            // Enable both mechanisms
            remoteDpm.setSecurityLoggingEnabled(who, true)
            localDpm.setAuditLogEnabled(true)
            val callback = QueueingEventCallback()
            localDpm.setAuditLogEventCallback(executor, callback)

            TestApis.devicePolicy().forceSecurityLogs()

            // Ensure we get the first callback:
            assertThat(callback.poll({ it.tag == SecurityLog.TAG_LOGGING_STARTED })).isNotNull()

            // Disable security logging
            remoteDpm.setSecurityLoggingEnabled(who, false)

            // Generate new event
            val eventPredicate = makeUniqueEvent()

            // Verify that new event is still delivered via audit logging API.
            TestApis.devicePolicy().forceSecurityLogs()
            assertThat(callback.poll(eventPredicate)).isNotNull()
        } finally {
            localDpm.setAuditLogEnabled(false)
            remoteDpm.setSecurityLoggingEnabled(who, false)
        }
    }

    @CanSetPolicyTest(policy = [GlobalSecurityLogging::class, SecurityLogging::class])
    @Postsubmit(reason = "new test")
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setSecurityLoggingEnabled",
                "android.app.admin.DevicePolicyManager#retrieveSecurityLogs",
                "android.app.admin.DevicePolicyManager#setAuditLogEnabled",
            ]
    )
    @EnsureHasPermission(CommonPermissions.MANAGE_DEVICE_POLICY_AUDIT_LOGGING)
    fun mixedLogging_securityLoggingWorksAfterAuditLoggingDisabled() {
        ensureNoAdditionalFullUsers()

        val dpc = deviceState.dpc()
        val remoteDpm = dpc.devicePolicyManager()
        val who = dpc.componentName()

        try {
            // Enable both mechanisms
            remoteDpm.setSecurityLoggingEnabled(who, true)
            localDpm.setAuditLogEnabled(true)

            // Generate an event so the security log buffer is not empty before forcing logs
            makeUniqueEvent()

            // Ensure security logging is working initially.
            TestApis.devicePolicy().forceSecurityLogs()
            assertThat(dpc.events().securityLogsAvailable().poll()).isNotNull()

            // Disable audit logging
            localDpm.setAuditLogEnabled(false)

            // Generate new event
            val eventPredicate = makeUniqueEvent()

            // Verify that new event is still delivered via security logging API.
            TestApis.devicePolicy().forceSecurityLogs()
            assertThat(dpc.events().securityLogsAvailable().poll()).isNotNull()
            val logs = dpc.devicePolicyManager().retrieveSecurityLogs(dpc.componentName())
            assertThat(logs).isNotNull()
            assertThat(logs.stream().filter(eventPredicate)).isNotNull()
        } finally {
            localDpm.setAuditLogEnabled(false)
            remoteDpm.setSecurityLoggingEnabled(who, false)
        }
    }

    private fun isProfileOwner(dpc: RemotePolicyManager): Boolean {
        return TestApis.devicePolicy().getProfileOwner(dpc.user())?.componentName() ==
            dpc.componentName()
    }

    private fun isAffiliatedProfileOwner(dpc: RemotePolicyManager): Boolean {
        if (!isProfileOwner(dpc)) {
            return false
        }
        try {
            return dpc.devicePolicyManager().isAffiliatedUser()
        } catch (e: SecurityException) {
            return false
        }
    }

    private fun SecurityEvent.stringAt(idx: Int): String {
        val dataArray = this.data as Array<*>
        return dataArray[idx] as String
    }

    /** Emits a unique event into security log (if enabled) and returns a predicate to match it. */
    private fun makeUniqueEvent(): (SecurityEvent) -> Boolean {
        // Unique alias for a keystore key.
        val alias = "${this::class.qualifiedName}.key_${System.nanoTime()}"

        // Key generation emits TAG_KEY_GENERATED event.
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN).build()
        val keyPair =
            with(KeyPairGenerator.getInstance("RSA", "AndroidKeyStore")) {
                initialize(spec)
                generateKeyPair()
            }
        assertThat(keyPair).isNotNull()

        // Remove key pair from keystore.
        with(KeyStore.getInstance("AndroidKeyStore")) {
            load(null)
            deleteEntry(alias)
        }

        return { it.tag == SecurityLog.TAG_KEY_GENERATED && it.stringAt(KEY_ALIAS_INDEX) == alias }
    }

    private fun ensureNoAdditionalFullUsers() {
        val dpcUser = deviceState.dpc().user()
        TestApis.users().ensureNoOtherUsersExcept { u: UserReference -> u == dpcUser }
    }

    /** Callback that stores the list of events with which it is invoked. */
    private class SecurityEventCallback :
        BlockingCallback<List<SecurityEvent>>(), Consumer<List<SecurityEvent>> {
        override fun accept(events: List<SecurityEvent>) {
            callbackTriggered(events)
        }
    }

    /**
     * Callback that flattens all events it gets into a queue and allows querying.
     *
     * TODO(b/328738574): replace with BlockingCallback.
     */
    private class QueueingEventCallback : Consumer<List<SecurityEvent>> {

        private val queue: BlockingQueue<SecurityEvent> = LinkedBlockingQueue()

        override fun accept(items: List<SecurityEvent>) {
            items.forEach { queue.offer(it) }
        }

        fun poll(
            predicate: (SecurityEvent) -> Boolean,
            timeoutMs: Long = TimeUnit.MINUTES.toMillis(1),
        ): SecurityEvent? {
            val deadline = SystemClock.elapsedRealtime() + timeoutMs
            while (SystemClock.elapsedRealtime() < deadline) {
                queue.poll(deadline - SystemClock.elapsedRealtime(), TimeUnit.MILLISECONDS)?.let {
                    event ->
                    if (predicate(event)) {
                        return event
                    }
                }
            }

            return null
        }
    }

    companion object {
        @JvmField @ClassRule val deviceState = DeviceState()

        val context = TestApis.context().instrumentedContext()
        val executor = Executors.newSingleThreadExecutor()
        var localDpm = context.getSystemService(DevicePolicyManager::class.java)!!

        private const val KEY_ALIAS_INDEX = 1
    }

    @JvmField
    @Rule
    val mCheckFlagsRule =
        RuleChain.outerRule(DeviceFlagsValueProvider.createCheckFlagsRule()).around(deviceState)
}
