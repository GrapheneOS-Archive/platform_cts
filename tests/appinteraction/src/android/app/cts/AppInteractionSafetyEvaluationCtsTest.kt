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

package android.app.cts

import android.Manifest
import android.app.AppInteractionException
import android.app.AppInteractionManager
import android.app.AppInteractionManager.ACCESS_FLAG_MASK_ALL
import android.app.AppInteractionManager.ACCESS_FLAG_USER_GRANTED
import android.app.AppInteractionSession
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper
import android.app.appfunctions.testutils.AppFunctionUtils
import android.app.appfunctions.testutils.DisabledSafetyEvaluatorService
import android.app.appfunctions.testutils.TestSafetyEvaluatorService
import android.content.ComponentName
import android.content.Context
import android.os.Process
import android.os.allowlist.AllowlistManager
import android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED
import androidx.core.os.asOutcomeReceiver
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.enterprise.annotations.EnsureHasNoDeviceOwner
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.extensions.safetyevaluator.SafetyEvaluatorExtensions
import com.android.extensions.safetyevaluator.events.AppInteractionSessionCreateSafetyEvent
import com.android.extensions.safetyevaluator.events.AppInteractionSessionUpdateSafetyEvent
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
@EnsureHasPermission(
    Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    Manifest.permission.EXECUTE_APP_FUNCTIONS,
)
@EnsureHasNoDeviceOwner
class AppInteractionSafetyEvaluationCtsTest {

    private lateinit var context: Context
    private lateinit var appInteractionManager: AppInteractionManager
    private val userId: Int
        get() = Process.myUserHandle().identifier

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(
            "SafetyEvaluator is not enabled on this device",
            AppFunctionUtils.isSafetyEvaluatorEnabled(context),
        )
        assumeTrue(
            "SafetyEvaluator version is not 1",
            SafetyEvaluatorExtensions.getVersion() == 1,
        )

        TestSafetyEvaluatorService.reset()
        appInteractionManager = context.getSystemService(AppInteractionManager::class.java)!!

        val componentName = ComponentName(
            context.packageName,
            TestSafetyEvaluatorService::class.java.name,
        ).flattenToString()

        AppFunctionUtils.setTemporarySafetyEvaluatorService(
            userId,
            componentName,
        )

        AppFunctionUtils.setInteractionAllowlistWithAgentMetadata(
            AppFunctionMetadataTestHelper.AppInteractionCtsTestApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED to true,
            listOf(
                AppFunctionMetadataTestHelper.HelperApp.TEST_ALLOWLIST_PACKAGE,
                AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.TEST_ALLOWLIST_PACKAGE,
            ),
        )

        appInteractionManager.setAppInteractionFlags(
            ACCESS_FLAG_USER_GRANTED,
            context.packageName,
            TARGET_PACKAGE,
        )
        appInteractionManager.setAppInteractionFlags(
            ACCESS_FLAG_USER_GRANTED,
            context.packageName,
            ADDITIONAL_PACKAGE,
        )
    }

    @After
    fun tearDown() {
        if (!AppFunctionUtils.isSafetyEvaluatorEnabled(context) ||
            SafetyEvaluatorExtensions.getVersion() != 1
        ) {
            return
        }
        AppFunctionUtils.resetTemporarySafetyEvaluatorService(userId)
        if (::appInteractionManager.isInitialized) {
            appInteractionManager.setAppInteractionFlags(0, context.packageName, TARGET_PACKAGE)
            appInteractionManager.setAppInteractionFlags(0, context.packageName, ADDITIONAL_PACKAGE)
        }
        AppFunctionUtils.clearInteractionAllowlist()
        TestSafetyEvaluatorService.reset()
    }

    @Test
    fun testSessionCreation_allowed() = runTest {
        TestSafetyEvaluatorService.withExpectations {
            enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent> { event ->
                assertThat(event.callingPackageName).isEqualTo(context.packageName)
                assertThat(event.requestedTargetPackages).containsExactly(TARGET_PACKAGE)
            }

            createSession(listOf(TARGET_PACKAGE)).use { session ->
                assertThat(session).isNotNull()
            }
        }
    }

    @Test
    fun testSessionCreation_denied() = runTest {
        TestSafetyEvaluatorService.withExpectations {
            enqueueDeniedEvent<AppInteractionSessionCreateSafetyEvent>()

            val exception = assertFailsWith<AppInteractionException> {
                createSession(listOf(TARGET_PACKAGE))
            }

            assertThat(exception.message).contains("blocked by safety policy")
        }
    }

    @Test
    fun testSessionCreation_evaluatorFails_failsOpen() = runTest {
        TestSafetyEvaluatorService.withExpectations {
            enqueueFailedEvent<AppInteractionSessionCreateSafetyEvent>()

            createSession(listOf(TARGET_PACKAGE)).use { session ->
                assertThat(session).isNotNull()
            }
        }
    }

    @Test
    fun testSessionUpdate_allowed() = runTest {
        TestSafetyEvaluatorService.withExpectations {
            enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
            enqueueAllowedEvent<AppInteractionSessionUpdateSafetyEvent> { event ->
                assertThat(event.callingPackageName).isEqualTo(context.packageName)
                assertThat(event.requestedAdditionalTargetPackages)
                    .containsExactly(ADDITIONAL_PACKAGE)
            }
            createSession(listOf(TARGET_PACKAGE)).use { session ->
                val result = runCatching { updateSession(session, listOf(ADDITIONAL_PACKAGE)) }

                assertThat(result.isSuccess).isTrue()
            }
        }
    }

    @Test
    fun testSessionUpdate_denied() = runTest {
        TestSafetyEvaluatorService.withExpectations {
            enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
            enqueueDeniedEvent<AppInteractionSessionUpdateSafetyEvent>()
            createSession(listOf(TARGET_PACKAGE)).use { session ->
                val exception = assertFailsWith<AppInteractionException> {
                    updateSession(session, listOf(ADDITIONAL_PACKAGE))
                }

                assertThat(exception.message).contains("blocked by safety policy")
            }
        }
    }

    @Test
    fun testSessionUpdate_evaluatorFails_failsOpen() = runTest {
        TestSafetyEvaluatorService.withExpectations {
            enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
            enqueueFailedEvent<AppInteractionSessionUpdateSafetyEvent>()
            createSession(listOf(TARGET_PACKAGE)).use { session ->
                val result = runCatching { updateSession(session, listOf(ADDITIONAL_PACKAGE)) }

                assertThat(result.isSuccess).isTrue()
            }
        }
    }

    @Test
    fun testSessionUpdate_whenClosed_failsWithoutEvaluating() = runTest {
        TestSafetyEvaluatorService.withExpectations {
            enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
            val session = createSession(listOf(TARGET_PACKAGE))
            session.close()

            val exception = assertFailsWith<AppInteractionException> {
                updateSession(session, listOf(ADDITIONAL_PACKAGE))
            }

            assertThat(exception.message).contains("already closed")
        }
    }

    @Test
    fun testSessionCreation_serviceMissing_failsOpen() = runTest {
        val missingComponent = ComponentName(
            context.packageName,
            "${context.packageName}.NonExistentSafetyEvaluatorService",
        ).flattenToString()
        AppFunctionUtils.setTemporarySafetyEvaluatorService(userId, missingComponent)

        createSession(listOf(TARGET_PACKAGE)).use { session ->
            assertThat(session).isNotNull()
        }
    }

    @Test
    fun testSessionCreation_serviceDisabled_failsOpen() = runTest {
        val disabledComponent = ComponentName(
            context.packageName,
            DisabledSafetyEvaluatorService::class.java.name,
        ).flattenToString()
        AppFunctionUtils.setTemporarySafetyEvaluatorService(userId, disabledComponent)

        createSession(listOf(TARGET_PACKAGE)).use { session ->
            assertThat(session).isNotNull()
        }
    }

    @Test
    fun testSessionUpdate_serviceMissing_failsOpen() = runTest {
        val missingComponent = ComponentName(
            context.packageName,
            "${context.packageName}.NonExistentSafetyEvaluatorService",
        ).flattenToString()
        AppFunctionUtils.setTemporarySafetyEvaluatorService(userId, missingComponent)

        createSession(listOf(TARGET_PACKAGE)).use { session ->
            val result = runCatching { updateSession(session, listOf(ADDITIONAL_PACKAGE)) }
            assertThat(result.isSuccess).isTrue()
        }
    }

    @Test
    fun testSessionUpdate_serviceDisabled_failsOpen() = runTest {
        val disabledComponent = ComponentName(
            context.packageName,
            DisabledSafetyEvaluatorService::class.java.name,
        ).flattenToString()
        AppFunctionUtils.setTemporarySafetyEvaluatorService(userId, disabledComponent)

        createSession(listOf(TARGET_PACKAGE)).use { session ->
            val result = runCatching { updateSession(session, listOf(ADDITIONAL_PACKAGE)) }
            assertThat(result.isSuccess).isTrue()
        }
    }

    private fun AppInteractionManager.setAppInteractionFlags(
        flags: Int,
        agentPackageName: String,
        targetPackageName: String,
    ) {
        updateAccessFlags(agentPackageName, targetPackageName, ACCESS_FLAG_MASK_ALL, flags)
    }

    private suspend fun createSession(targetPackages: List<String>): AppInteractionSession {
        return suspendCancellableCoroutine { continuation ->
            val params = AppInteractionSession.CreateParams.Builder()
                .setTargetPackages(targetPackages)
                .setOnStartIntentSenderCallback(context.mainExecutor) { }
                .build()
            appInteractionManager.createSession(
                params,
                context.mainExecutor,
                continuation.asOutcomeReceiver()
            )
        }
    }

    private suspend fun updateSession(
        session: AppInteractionSession,
        additionalTargetPackages: List<String>
    ) {
        suspendCancellableCoroutine { continuation ->
            val params = AppInteractionSession.UpdateParams.Builder()
                .setAdditionalTargetPackages(additionalTargetPackages)
                .setOnStartIntentSenderCallback(context.mainExecutor) { }
                .build()
            session.update(
                params,
                context.mainExecutor,
                continuation.asOutcomeReceiver()
            )
        }
    }

    companion object {
        @JvmField @ClassRule @Rule val deviceState = DeviceState()
        private const val TARGET_PACKAGE = "android.app.appfunctions.cts.helper"
        private const val ADDITIONAL_PACKAGE = "android.app.appfunctions.cts.dynamic.schema"
    }
}
