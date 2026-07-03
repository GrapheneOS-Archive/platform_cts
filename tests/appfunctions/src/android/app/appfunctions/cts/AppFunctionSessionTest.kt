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

package android.app.appfunctions.cts

import android.Manifest
import android.app.AppInteractionAttribution
import android.app.appfunctions.AppFunctionException
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.AppFunctionSession
import android.app.appfunctions.AppFunctionSessionLifecycleCallback
import android.app.appfunctions.ExecuteAppFunctionRequest
import android.app.appfunctions.ExecuteAppFunctionResponse
import android.app.appfunctions.flags.Flags
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.CtsApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.LegacySchemaHelperApp
import android.app.appfunctions.testutils.AppFunctionUtils.TestAllowlistPackage
import android.app.appfunctions.testutils.AppFunctionUtils.installExistingPackageAsUser
import android.app.appfunctions.testutils.AppFunctionUtils.runWithInteractionAllowlisted
import android.app.appfunctions.testutils.AppFunctionUtils.setAppFunctionEnabledRemote
import android.app.appfunctions.testutils.AppFunctionUtils.uninstallPackageAsUser
import android.app.appfunctions.testutils.CtsTestUtil.assertReadAccessible
import android.app.appfunctions.testutils.CtsTestUtil.assertReadInaccessible
import android.app.appfunctions.testutils.CtsTestUtil.assertWriteAccessible
import android.app.appfunctions.testutils.CtsTestUtil.assertWriteInaccessible
import android.app.appfunctions.testutils.SetTemporaryCallerRule
import android.app.appfunctions.testutils.TestAppFunctionServiceLifecycleReceiver
import android.app.appfunctions.testutils.TestAppFunctionServiceLifecycleReceiver.waitForOperationCancellation
import android.app.appfunctions.testutils.TestAppFunctionServiceLifecycleReceiver.waitForServiceOnCreate
import android.app.appfunctions.testutils.TestAppFunctionServiceLifecycleReceiver.waitForServiceOnDestroy
import android.app.appsearch.GenericDocument
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.os.UserHandle
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnPrimaryUser
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnSecondaryUser
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.multiuser.additionalUser
import com.android.bedstead.multiuser.annotations.EnsureHasAdditionalUser
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.SystemUtil
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.Assert.fail
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppFunctionSessionTest {
    @get:Rule val setTemporaryCallerRule = SetTemporaryCallerRule()
    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var manager: AppFunctionManager

    @Before
    fun setup() {
        TestAppFunctionServiceLifecycleReceiver.reset()
        val appFunctionManager = context.getSystemService(AppFunctionManager::class.java)
        assumeNotNull(appFunctionManager)
        manager = appFunctionManager
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#createSession"])
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @IncludeRunOnPrimaryUser
    @IncludeRunOnSecondaryUser
    fun createSession_success() {
        var currentSession: AppFunctionSession? = null
        try {
            val latch = CountDownLatch(1)
            manager.createSession(
                context.mainExecutor,
                object : AppFunctionSessionLifecycleCallback {
                    override fun onSessionCreated(session: AppFunctionSession) {
                        currentSession = session
                        latch.countDown()
                    }

                    override fun onError(e: Exception) {
                        latch.countDown()
                    }

                    override fun onSessionClosed() {}
                },
            )
            latch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
            assertThat(currentSession).isNotNull()
        } finally {
            currentSession?.close()
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#createSession"])
    @EnsureHasAdditionalUser
    @EnsureDoesNotHavePermission(Manifest.permission.INTERACT_ACROSS_USERS_FULL)
    // Get INTERACT_ACROSS_USERS permission to create context user. This
    // does not affect AppFunctionManagerService's permission check.
    @EnsureHasPermission(Manifest.permission.INTERACT_ACROSS_USERS)
    fun createSession_inDifferentUserWithoutInteractionPermission_fail() = doBlocking {
        val secondaryUser = sDeviceState.additionalUser()
        try {
            installExistingPackageAsUser(context.packageName, secondaryUser)
            val secondaryContext = context.createContextAsUser(secondaryUser.userHandle(), 0)
            val secondaryManager = secondaryContext.getSystemService(AppFunctionManager::class.java)
            assumeNotNull(secondaryManager)

            val latch = CountDownLatch(1)
            var error: Exception? = null
            secondaryManager.createSession(
                secondaryContext.mainExecutor,
                object : AppFunctionSessionLifecycleCallback {
                    override fun onSessionCreated(session: AppFunctionSession) {
                        latch.countDown()
                    }

                    override fun onError(e: Exception) {
                        error = e
                        latch.countDown()
                    }

                    override fun onSessionClosed() {}
                },
            )

            latch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
            assertThat(error).isInstanceOf(SecurityException::class.java)
        } finally {
            uninstallPackageAsUser(context.packageName, secondaryUser)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#createSession"])
    @EnsureHasAdditionalUser
    @EnsureHasPermission(
        Manifest.permission.INTERACT_ACROSS_USERS_FULL,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    fun createSession_inDifferentUserWithInteractionPermission_succeed() = doBlocking {
        var currentSession: AppFunctionSession? = null
        val secondaryUser = sDeviceState.additionalUser()
        try {
            installExistingPackageAsUser(context.packageName, secondaryUser)
            val secondaryContext = context.createContextAsUser(secondaryUser.userHandle(), 0)
            val secondaryManager = secondaryContext.getSystemService(AppFunctionManager::class.java)
            assumeNotNull(secondaryManager)

            val latch = CountDownLatch(1)
            secondaryManager.createSession(
                secondaryContext.mainExecutor,
                object : AppFunctionSessionLifecycleCallback {
                    override fun onSessionCreated(session: AppFunctionSession) {
                        currentSession = session
                        latch.countDown()
                    }

                    override fun onError(e: Exception) {
                        latch.countDown()
                    }

                    override fun onSessionClosed() {}
                },
            )

            latch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
            assertThat(currentSession).isNotNull()
        } finally {
            currentSession?.close()
            uninstallPackageAsUser(context.packageName, secondaryUser)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#createSession"])
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun createSession_manualClose_shouldCallSessionClosed() {
        val creationLatch = CountDownLatch(1)
        val closeLatch = CountDownLatch(1)
        var createdSession: AppFunctionSession? = null
        manager.createSession(
            context.mainExecutor,
            object : AppFunctionSessionLifecycleCallback {
                override fun onSessionCreated(session: AppFunctionSession) {
                    createdSession = session
                    creationLatch.countDown()
                }

                override fun onError(e: Exception) {
                    creationLatch.countDown()
                }

                override fun onSessionClosed() {
                    closeLatch.countDown()
                }
            },
        )

        creationLatch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
        assertThat(createdSession).isNotNull()
        createdSession!!.close()

        val closed = closeLatch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
        assertThat(closed).isTrue()
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#createSession"])
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun createSession_timeout_sessionClosed() = doBlocking {
        try {
            val output =
                SystemUtil.runShellCommand(
                    "cmd app_function set-test-session-timeout --timeout 1000"
                )
            assertThat(output).contains("Set test session timeout to 1000")

            val creationLatch = CountDownLatch(1)
            val closeLatch = CountDownLatch(1)
            var createdSession: AppFunctionSession? = null

            manager.createSession(
                context.mainExecutor,
                object : AppFunctionSessionLifecycleCallback {
                    override fun onSessionCreated(session: AppFunctionSession) {
                        createdSession = session
                        creationLatch.countDown()
                    }

                    override fun onError(e: Exception) {}

                    override fun onSessionClosed() {
                        closeLatch.countDown()
                    }
                },
            )

            creationLatch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
            assertThat(createdSession).isNotNull()
            val closed = closeLatch.await(LONG_TIMEOUT_SECOND, TimeUnit.SECONDS)
            assertThat(closed).isTrue()
        } finally {
            SystemUtil.runShellCommand("cmd appfunctions reset-test-session-timeout")
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_success_async() = doBlocking {
        manager.createSessionAsync().use { session ->
            runWithInteractionAllowlisted(
                agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(LegacySchemaHelperApp.TEST_ALLOWLIST_PACKAGE),
            ) {
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 1)
                        .setPropertyLong("b", 2)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                            LegacySchemaHelperApp.PACKAGE_NAME,
                            LegacySchemaHelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                        )
                        .setParameters(parameters)
                        .build()

                val response = session.executeAppFunction(request)

                assertThat(response.isSuccess).isTrue()
                assertThat(
                        response
                            .getOrNull()!!
                            .resultDocument
                            .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                    )
                    .isEqualTo(3)
                assertServiceDestroyed()
            }
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureDoesNotHavePermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_otherNonExistingTargetPackage_withoutPermission() = doBlocking {
        manager.createSessionAsync().use { session ->
            val request = ExecuteAppFunctionRequest.Builder("other.package", "add").build()

            val response = session.executeAppFunction(request)

            assertThat(response.isSuccess).isFalse()
            assertThat(response.appFunctionException().errorCode)
                .isEqualTo(AppFunctionException.ERROR_DENIED)
            assertThat(response.appFunctionException().errorMessage)
                .endsWith("does not have permission to execute the appfunction")
            assertServiceWasNotCreated()
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_otherNonExistingTargetPackage_withPermission() = doBlocking {
        manager.createSessionAsync().use { session ->
            runWithInteractionAllowlisted(
                agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(TestAllowlistPackage("other.package")),
            ) {
                val request = ExecuteAppFunctionRequest.Builder("other.package", "add").build()

                val response = session.executeAppFunction(request)

                assertThat(response.isSuccess).isFalse()
                assertThat(response.appFunctionException().errorCode)
                    .isEqualTo(AppFunctionException.ERROR_FUNCTION_NOT_FOUND)
                assertServiceWasNotCreated()
            }
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_onRemoteProcessKilled() = doBlocking {
        manager.createSessionAsync().use { session ->
            runWithInteractionAllowlisted(
                agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(LegacySchemaHelperApp.TEST_ALLOWLIST_PACKAGE),
            ) {
                val request =
                    ExecuteAppFunctionRequest.Builder(
                            LegacySchemaHelperApp.PACKAGE_NAME,
                            LegacySchemaHelperApp.FunctionNames.KILL.functionIdentifier,
                        )
                        .build()

                val response = session.executeAppFunction(request)

                assertThat(response.isSuccess).isFalse()
                assertThat(response.appFunctionException().errorCode)
                    .isEqualTo(AppFunctionException.ERROR_APP_UNKNOWN_ERROR)
                TestAppFunctionServiceLifecycleReceiver.reset()
                assertServiceWasNotCreated()
            }
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_emptyPackage() = doBlocking {
        manager.createSessionAsync().use { session ->
            val request = ExecuteAppFunctionRequest.Builder("", "noOp").build()

            val response = session.executeAppFunction(request)

            assertThat(response.isSuccess).isFalse()
            assertThat(response.appFunctionException().errorCode)
                .isEqualTo(AppFunctionException.ERROR_INVALID_ARGUMENT)
            assertServiceWasNotCreated()
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_disabledByDefault_fail() = doBlocking {
        manager.createSessionAsync().use { session ->
            runWithInteractionAllowlisted(
                agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(LegacySchemaHelperApp.TEST_ALLOWLIST_PACKAGE),
            ) {
                val request =
                    ExecuteAppFunctionRequest.Builder(
                            LegacySchemaHelperApp.PACKAGE_NAME,
                            LegacySchemaHelperApp.FunctionNames.ADD_DISABLED_BY_DEFAULT
                                .functionIdentifier,
                        )
                        .build()

                val response = session.executeAppFunction(request)

                assertThat(response.isSuccess).isFalse()
                assertThat(response.appFunctionException().errorCode)
                    .isEqualTo(AppFunctionException.ERROR_DISABLED)
                assertServiceWasNotCreated()
            }
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_disabledInRuntime_fail() = doBlocking {
        manager.createSessionAsync().use { session ->
            runWithInteractionAllowlisted(
                agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(LegacySchemaHelperApp.TEST_ALLOWLIST_PACKAGE),
            ) {
                try {
                    val request =
                        ExecuteAppFunctionRequest.Builder(
                                LegacySchemaHelperApp.PACKAGE_NAME,
                                LegacySchemaHelperApp.FunctionNames.ADD_ENABLED_BY_DEFAULT
                                    .functionIdentifier,
                            )
                            .build()
                    setAppFunctionEnabledRemote(
                        LegacySchemaHelperApp.PACKAGE_NAME,
                        LegacySchemaHelperApp.FunctionNames.ADD_ENABLED_BY_DEFAULT
                            .functionIdentifier,
                        AppFunctionManager.APP_FUNCTION_STATE_DISABLED,
                    )

                    val response = session.executeAppFunction(request)

                    assertThat(response.isSuccess).isFalse()
                    assertThat(response.appFunctionException().errorCode)
                        .isEqualTo(AppFunctionException.ERROR_DISABLED)
                    assertServiceWasNotCreated()
                } finally {
                    setAppFunctionEnabledRemote(
                        LegacySchemaHelperApp.PACKAGE_NAME,
                        LegacySchemaHelperApp.FunctionNames.ADD_ENABLED_BY_DEFAULT
                            .functionIdentifier,
                        AppFunctionManager.APP_FUNCTION_STATE_DEFAULT,
                    )
                }
            }
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_largeBytes_success() = doBlocking {
        manager.createSessionAsync().use { session ->
            runWithInteractionAllowlisted(
                agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(LegacySchemaHelperApp.TEST_ALLOWLIST_PACKAGE),
            ) {
                val fiveMb = 1024 * 1024 * 5
                val largeByteArray = ByteArray(fiveMb)
                val parameters: GenericDocument =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyBytes("bytes", largeByteArray)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                            LegacySchemaHelperApp.PACKAGE_NAME,
                            LegacySchemaHelperApp.FunctionNames.ECHO_BYTES.functionIdentifier,
                        )
                        .setParameters(parameters)
                        .build()

                val response = session.executeAppFunction(request)

                assertThat(response.exceptionOrNull()).isNull()
                assertThat(response.isSuccess).isTrue()
                assertThat(response.getOrNull()!!.resultDocument.getPropertyBytes("bytes"))
                    .isEqualTo(largeByteArray)
                assertServiceDestroyed()
            }
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_sessionClosedBeforeExecution_fail() = doBlocking {
        val session = manager.createSessionAsync()
        session.close()
        val parameters =
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                .setPropertyLong("a", 1)
                .setPropertyLong("b", 2)
                .build()
        val request =
            ExecuteAppFunctionRequest.Builder(
                    LegacySchemaHelperApp.PACKAGE_NAME,
                    LegacySchemaHelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                )
                .setParameters(parameters)
                .build()

        val response = session.executeAppFunction(request)

        assertThat(response.isSuccess).isFalse()
        assertThat(response.appFunctionException().errorCode)
            .isEqualTo(AppFunctionException.ERROR_SYSTEM_ERROR)
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_sessionClosed_resultStillReturned() = doBlocking {
        manager.createSessionAsync().use { session ->
            runWithInteractionAllowlisted(
                agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(LegacySchemaHelperApp.TEST_ALLOWLIST_PACKAGE),
            ) {
                val parameters: GenericDocument =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "").build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                            LegacySchemaHelperApp.PACKAGE_NAME,
                            LegacySchemaHelperApp.FunctionNames.LONG_RUNNING_FUNCTION
                                .functionIdentifier,
                        )
                        .setParameters(parameters)
                        .build()
                val cancellationSignal = CancellationSignal()
                val blockingQueue = LinkedBlockingQueue<ExecuteAppFunctionResponse>()
                session.executeAppFunction(request, cancellationSignal, context.mainExecutor) {
                    response: ExecuteAppFunctionResponse ->
                    blockingQueue.add(response)
                }

                session.close()

                val response = blockingQueue.poll(LONG_TIMEOUT_SECOND, TimeUnit.SECONDS)
                assertThat(response).isNotNull()
                assertServiceDestroyed()
            }
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_cancellationSignal_cancelled_unbind() = doBlocking {
        manager.createSessionAsync().use { session ->
            val parameters: GenericDocument =
                GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "").build()
            val request =
                ExecuteAppFunctionRequest.Builder(
                        CtsApp.PACKAGE_NAME,
                        CtsApp.FunctionNames.LONG_RUNNING_FUNCTION.functionIdentifier,
                    )
                    .setParameters(parameters)
                    .build()
            val cancellationSignal = CancellationSignal()
            val blockingQueue = LinkedBlockingQueue<ExecuteAppFunctionResponse>()
            session.executeAppFunction(request, cancellationSignal, context.mainExecutor) {
                e: ExecuteAppFunctionResponse ->
                blockingQueue.add(e)
            }

            cancellationSignal.cancel()

            assertCancelListenerTriggered()
            assertServiceDestroyed()
            assertThat(blockingQueue).isEmpty()
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_cancellationSignal_cancellationTimedOut_unbind() = doBlocking {
        manager.createSessionAsync().use { session ->
            val parameters: GenericDocument =
                GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "").build()
            val request =
                ExecuteAppFunctionRequest.Builder(
                        CtsApp.PACKAGE_NAME,
                        CtsApp.FunctionNames.NOT_INVOKE_CALLBACK.functionIdentifier,
                    )
                    .setParameters(parameters)
                    .build()
            val cancellationSignal = CancellationSignal()
            val blockingQueue = LinkedBlockingQueue<ExecuteAppFunctionResponse>()
            session.executeAppFunction(request, cancellationSignal, context.mainExecutor) {
                e: ExecuteAppFunctionResponse ->
                blockingQueue.add(e)
            }

            cancellationSignal.cancel()

            assertCancelListenerTriggered()
            assertServiceDestroyed()
            assertThat(blockingQueue).isEmpty()
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    fun executeSelfAppFunctionWithoutPermission_processStateIsNotBfgs() = doBlocking {
        manager.createSessionAsync().use { session ->
            val parameters: GenericDocument =
                GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "").build()
            val request =
                ExecuteAppFunctionRequest.Builder(
                        CtsApp.PACKAGE_NAME,
                        CtsApp.FunctionNames.RUN_FOREVER.functionIdentifier,
                    )
                    .setParameters(parameters)
                    .build()

            val cancellationSignal = CancellationSignal()
            try {
                session.executeAppFunction(request, cancellationSignal, context.mainExecutor) {}
                waitForServiceOnCreate(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
                assertProcessState(isBfgs = false)
            } finally {
                cancellationSignal.cancel()
                assertServiceDestroyed()
            }
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeSelfAppFunctionWithPermission_processStateIsBfgs() = doBlocking {
        manager.createSessionAsync().use { session ->
            val parameters: GenericDocument =
                GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "").build()
            val request =
                ExecuteAppFunctionRequest.Builder(
                        CtsApp.PACKAGE_NAME,
                        CtsApp.FunctionNames.RUN_FOREVER.functionIdentifier,
                    )
                    .setParameters(parameters)
                    .build()

            val cancellationSignal = CancellationSignal()
            try {
                session.executeAppFunction(request, cancellationSignal, context.mainExecutor) {}
                waitForServiceOnCreate(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
                assertProcessState(isBfgs = true)
            } finally {
                cancellationSignal.cancel()
                assertServiceDestroyed()
            }
        }
    }

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_withPermissionAndAccess_getUris() = doBlocking {
        manager.createSessionAsync().use { session ->
            runWithInteractionAllowlisted(
                agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(LegacySchemaHelperApp.TEST_ALLOWLIST_PACKAGE),
            ) {
                val readOnlyUri =
                    Uri.parse(
                        "content://android.app.appfunctions.cts.helper.provider/read_only_test_file.txt"
                    )
                val writeOnlyUri =
                    Uri.parse(
                        "content://android.app.appfunctions.cts.helper.provider/write_only_test_file.txt"
                    )
                val readWriteUri =
                    Uri.parse(
                        "content://android.app.appfunctions.cts.helper.provider/read_write_test_file.txt"
                    )
                val request =
                    ExecuteAppFunctionRequest.Builder(
                            LegacySchemaHelperApp.PACKAGE_NAME,
                            LegacySchemaHelperApp.FunctionNames.GET_URIS.functionIdentifier,
                        )
                        .build()

                val response = session.executeAppFunction(request)

                assertThat(response.getOrThrow()).isNotNull()
                assertReadAccessible(contentResolver, readOnlyUri)
                assertReadAccessible(contentResolver, readWriteUri)
                assertReadInaccessible(contentResolver, writeOnlyUri)
                assertWriteAccessible(contentResolver, writeOnlyUri)
                assertWriteAccessible(contentResolver, readWriteUri)
                assertWriteInaccessible(contentResolver, readOnlyUri)
            }
        }
    }

    @ApiTest(apis = ["android.app.appfunctions.AppFunctionSession#executeAppFunction"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_withAttribution_attributionNotPropagated() = doBlocking {
        manager.createSessionAsync().use { session ->
            val attribution =
                AppInteractionAttribution.Builder(
                        AppInteractionAttribution.INTERACTION_TYPE_USER_QUERY
                    )
                    .build()
            val request =
                ExecuteAppFunctionRequest.Builder(
                        CtsApp.PACKAGE_NAME,
                        CtsApp.FunctionNames.CHECK_ATTRIBUTION.functionIdentifier,
                    )
                    .setAttribution(attribution)
                    .build()

            val response = session.executeAppFunction(request)

            assertThat(response.exceptionOrNull()).isNull()
            assertThat(
                    response
                        .getOrNull()!!
                        .resultDocument
                        .getPropertyBoolean(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                )
                .isFalse()
            assertServiceDestroyed()
        }
    }

    private suspend fun AppFunctionManager.createSessionAsync(): AppFunctionSession {
        return suspendCancellableCoroutine { continuation ->
            createSession(
                context.mainExecutor,
                object : AppFunctionSessionLifecycleCallback {
                    override fun onSessionCreated(session: AppFunctionSession) {
                        continuation.resume(session)
                    }

                    override fun onError(e: Exception) {
                        continuation.resumeWithException(e)
                    }

                    override fun onSessionClosed() {}
                },
            )
        }
    }

    private suspend fun AppFunctionSession.executeAppFunction(
        request: ExecuteAppFunctionRequest
    ): Result<ExecuteAppFunctionResponse> {
        return suspendCancellableCoroutine { continuation ->
            val cancellationSignal = CancellationSignal()
            continuation.invokeOnCancellation { cancellationSignal.cancel() }
            executeAppFunction(
                request,
                cancellationSignal,
                context.mainExecutor,
                object : OutcomeReceiver<ExecuteAppFunctionResponse, AppFunctionException> {
                    override fun onResult(result: ExecuteAppFunctionResponse) {
                        continuation.resume(Result.success(result))
                    }

                    override fun onError(e: AppFunctionException) {
                        continuation.resume(Result.failure(e))
                    }
                },
            )
        }
    }

    private fun assertServiceDestroyed() {
        assertThat(waitForServiceOnDestroy(LONG_TIMEOUT_SECOND, TimeUnit.SECONDS)).isTrue()
    }

    private fun assertServiceWasNotCreated() {
        assertThat(waitForServiceOnCreate(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)).isFalse()
    }

    private fun assertCancelListenerTriggered() {
        assertThat(waitForOperationCancellation(LONG_TIMEOUT_SECOND, TimeUnit.SECONDS)).isTrue()
    }

    private fun assertProcessState(isBfgs: Boolean) {
        val output = SystemUtil.runShellCommand("dumpsys activity lru")
        for (line in output.lines()) {
            if (
                line.contains("android.app.appfunctions.cts:appfunctions/u${UserHandle.myUserId()}")
            ) {
                if (isBfgs) {
                    assertThat(line).contains("BFGS")
                } else {
                    assertThat(line).doesNotContain("BFGS")
                }
                return
            }
        }
        fail(
            "Cannot find android.app.appfunctions.cts:appfunctions/u${UserHandle.myUserId()}" +
                " from dumpsys activity lru"
        )
    }

    private fun <T> Result<T>.appFunctionException(): AppFunctionException =
        exceptionOrNull() as AppFunctionException

    private val contentResolver: ContentResolver
        get() = context.contentResolver

    private fun doBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking(block = block)

    private companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()

        const val SHORT_TIMEOUT_SECOND: Long = 5
        const val LONG_TIMEOUT_SECOND: Long = 20
    }
}
