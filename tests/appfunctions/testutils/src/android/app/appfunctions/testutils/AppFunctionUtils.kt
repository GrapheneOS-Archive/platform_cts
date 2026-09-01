/*
 * Copyright (C) 2024 The Android Open Source Project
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
package android.app.appfunctions.testutils

import android.Manifest.permission.EXECUTE_APP_FUNCTIONS
import android.app.AppInteractionSession
import android.app.appfunctions.AppFunctionException
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.AppFunctionManager.EnabledState
import android.app.appfunctions.AppFunctionMetadata
import android.app.appfunctions.AppFunctionPackageMetadata
import android.app.appfunctions.AppFunctionRuntimeMetadata
import android.app.appfunctions.AppFunctionSearchSpec
import android.app.appfunctions.AppFunctionStaticMetadataHelper
import android.app.appfunctions.AppFunctionStaticMetadataHelper.APP_FUNCTION_STATIC_NAMESPACE
import android.app.appfunctions.ExecuteAppFunctionRequest
import android.app.appfunctions.ExecuteAppFunctionResponse
import android.app.appfunctions.testutils.AppSearchUtils.collectAllSearchResults
import android.app.appfunctions.testutils.AppSearchUtils.sanitizeGenericDocument
import android.app.appfunctions.testutils.CtsTestUtil.retryAssert
import android.app.appfunctions.testutils.CtsTestUtil.runWithShellPermission
import android.app.appsearch.GenericDocument
import android.app.appsearch.GlobalSearchSessionShim
import android.app.appsearch.SearchResultsShim
import android.app.appsearch.SearchSpec
import android.app.appsearch.testutil.GlobalSearchSessionShimImpl
import android.content.Context
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.core.os.asOutcomeReceiver
import com.android.bedstead.nene.users.UserReference
import com.android.bedstead.nene.utils.ShellCommand
import com.android.compatibility.common.util.SystemUtil
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject

object AppFunctionUtils {
    suspend fun getAllAppFunctionPackages(context: Context): List<String> {
        var result: List<String> = emptyList()
        runWithShellPermission(EXECUTE_APP_FUNCTIONS) {
            val session = getGlobalSearchSession(context)
            val getSchemaResponse = session.getSchemaAsync("android", "apps-db").get()
            result = buildList {
                for (schema in getSchemaResponse.schemas) {
                    val schemaType = schema.schemaType
                    if (!schemaType.startsWith("AppFunctionStaticMetadata")) {
                        continue
                    }
                    val packageName = parsePackageNameFromSchemaType(schemaType)
                    if (packageName != null) {
                        add(packageName)
                    }
                }
            }
        }
        return result
    }

    suspend fun assertFunctionEnabledState(
        packageName: String,
        functionId: String,
        manager: AppFunctionManager,
        isEnabled: Boolean,
    ) {
        runWithShellPermission(EXECUTE_APP_FUNCTIONS) {
            assertThat(
                    ShellCommand.builder("cmd app_function is-enabled")
                        .addOption("--package", packageName)
                        .addOption("--function", functionId)
                        .execute()
                        .trim()
                )
                .isEqualTo(isEnabled.toString())
        }
    }

    /** Checks if target AppFunction is enabled or not. */
    suspend fun AppFunctionManager.isAppFunctionEnabled(
        packageName: String,
        functionIdentifier: String,
    ): Result<Boolean> {
        return suspendCancellableCoroutine { cont ->
            isAppFunctionEnabled(
                functionIdentifier,
                packageName,
                Runnable::run,
                object : OutcomeReceiver<Boolean, Exception> {
                    override fun onResult(isEnabled: Boolean) {
                        cont.resume(Result.success(isEnabled))
                    }

                    override fun onError(error: Exception) {
                        cont.resume(Result.failure(error))
                    }
                },
            )
        }
    }

    /** Executes an app function and waits for the response. */
    suspend fun AppFunctionManager.executeAppFunction(
        request: ExecuteAppFunctionRequest,
        appInteractionSession: AppInteractionSession? = null,
    ): Result<ExecuteAppFunctionResponse> {
        return suspendCancellableCoroutine { continuation ->
            val cancellationSignal = CancellationSignal()
            continuation.invokeOnCancellation { cancellationSignal.cancel() }
            val outcomeReceiver =
                object : OutcomeReceiver<ExecuteAppFunctionResponse, AppFunctionException> {
                    override fun onResult(result: ExecuteAppFunctionResponse) {
                        continuation.resume(Result.success(result))
                    }

                    override fun onError(e: AppFunctionException) {
                        continuation.resume(Result.failure(e))
                    }
                }
            if (appInteractionSession != null) {
                executeAppFunction(
                    appInteractionSession,
                    request,
                    Runnable::run,
                    cancellationSignal,
                    outcomeReceiver,
                )
            } else {
                executeAppFunction(
                    request,
                    Runnable::run,
                    cancellationSignal,
                    outcomeReceiver,
                )
            }
        }
    }

    /** Searches for [AppFunctionMetadata] that follow match given search spec. */
    suspend fun AppFunctionManager.searchAppFunctions(
        searchSpec: AppFunctionSearchSpec
    ): List<AppFunctionMetadata> = suspendCancellableCoroutine { continuation ->
        searchAppFunctions(searchSpec, Runnable::run, continuation.asOutcomeReceiver())
    }

    /** Sets the enabled state of an app function. */
    suspend fun AppFunctionManager.setAppFunctionEnabled(
        functionIdentifier: String,
        @EnabledState state: Int,
    ): Unit = suspendCancellableCoroutine { continuation ->
        setAppFunctionEnabled(
            functionIdentifier,
            state,
            Runnable::run,
            object : OutcomeReceiver<Void, Exception> {
                override fun onResult(result: Void?) {
                    continuation.resume(Unit)
                }

                override fun onError(error: Exception) {
                    continuation.resumeWithException(error)
                }
            },
        )
    }

    /** Sets [functionId] from [targetPackage] to [state]. */
    fun setAppFunctionEnabledRemote(
        targetPackage: String,
        functionId: String,
        @EnabledState state: Int,
    ) {
        val enableStateString =
            when (state) {
                AppFunctionManager.APP_FUNCTION_STATE_DEFAULT -> "default"
                AppFunctionManager.APP_FUNCTION_STATE_ENABLED -> "enable"
                AppFunctionManager.APP_FUNCTION_STATE_DISABLED -> "disable"
                else -> throw IllegalArgumentException("Unknown state of $state")
            }

        assertThat(
                ShellCommand.builder("cmd app_function set-enabled")
                    .addOption("--package", targetPackage)
                    .addOption("--function", functionId)
                    .addOption("--state", enableStateString)
                    .execute()
            )
            .isEqualTo("App function enabled state updated successfully.\n")
    }

    /** Install package as the context's user. */
    suspend fun installPackage(
        apkPath: String,
        packageName: String,
        userContext: Context,
        checkIndexation: Boolean,
    ) {
        assertThat(
                SystemUtil.runShellCommand(
                    "pm install -r -t -g --user ${userContext.userId} $apkPath"
                )
            )
            .isEqualTo("Success\n")

        if (checkIndexation) {
            retryAssert { assertThat(isMetadataIndexed(packageName, userContext.userId)).isTrue() }
        }
    }

    /** Install an existing package to the user. */
    suspend fun installExistingPackageAsUser(
        packageName: String,
        user: UserReference,
        context: Context? = null,
        checkIndexation: Boolean = false,
    ) {
        val userId = user.id()
        assertThat(SystemUtil.runShellCommand("pm install-existing --user $userId $packageName"))
            .isEqualTo("Package $packageName installed for user: $userId\n")

        if (checkIndexation) {
            retryAssert { assertThat(isMetadataIndexed(packageName, userId)).isTrue() }
        }
    }

    suspend fun uninstallPackage(
        packageName: String,
        userContext: Context,
        checkIndexation: Boolean = false,
    ) {
        SystemUtil.runShellCommand("pm uninstall --user ${userContext.userId} $packageName")

        if (checkIndexation) {
            retryAssert { assertThat(isMetadataIndexed(packageName, userContext.userId)).isFalse() }
        }
    }

    fun uninstallPackageAsUser(packageName: String, user: UserReference) {
        val userId = user.id()
        SystemUtil.runShellCommand("pm uninstall --user $userId $packageName")
    }

    fun isMetadataIndexed(packageName: String, userId: Int): Boolean {
        val shellResult =
            ShellCommand.builder("cmd app_function list-app-functions")
                .addOption("--package", packageName)
                .addOption("--user", userId.toString())
                .execute()
        return shellResult.contains(
            "${AppFunctionStaticMetadataHelper.STATIC_SCHEMA_TYPE}-$packageName"
        ) && shellResult.contains("${AppFunctionRuntimeMetadata.RUNTIME_SCHEMA_TYPE}-$packageName")
    }

    /** Gets all the static metadata packages. */
    fun getAllStaticMetadataPackages(context: Context? = null) =
        searchStaticMetadata(context).map { it.getPropertyString(PROPERTY_PACKAGE_NAME) }.toSet()

    /** Gets all the runtime metadata packages. */
    fun getAllRuntimeMetadataPackages(context: Context? = null) =
        searchRuntimeMetadata(context).map { it.getPropertyString(PROPERTY_PACKAGE_NAME) }.toSet()

    /** Flushes pending allowlist change notifications. */
    fun flushAllowlistChanges() {
        ShellCommand.builder("cmd app_function flush-allowlist-changes").execute()
    }

    /** Gets the allowlist cache update timestamp from the platform. */
    fun getAllowlistCacheTimestamp(): Long {
        val output = SystemUtil.runShellCommand("cmd app_function dump-allowlist-cache").trim()
        if (output == "null" || output.isEmpty()) {
            return 0
        }
        try {
            val jsonObject = JSONObject(output)
            return jsonObject.getLong("last_updated_timestamp")
        } catch (e: Exception) {
            throw RuntimeException("Failed to parse cache dump: $output", e)
        }
    }

    /** Waits for the allowlist cache to update after performing [action]. */
    suspend fun waitForCacheUpdate(action: suspend () -> Unit) {
        val initialTimestamp = getAllowlistCacheTimestamp()
        // Wait 2ms so SystemClock.elapsedRealtime() ticks. Fast consecutive shell operations
        // can apply in <1ms causing identical timestamps, deadlocking the > check below.
        delay(2)
        action()
        retryAssert {
            val currentTimestamp = getAllowlistCacheTimestamp()
            assertWithMessage("Cache timestamp did not increase")
                .that(currentTimestamp)
                .isGreaterThan(initialTimestamp)
        }
    }

    /** Sets interaction allowlist. */
    fun setInteractionAllowlist(
        agentPackage: TestAllowlistPackage,
        appPackages: List<TestAllowlistPackage>,
    ) {
        clearInteractionAllowlist()
        val shellCommand = buildString {
            append("cmd allowlist add-package-multimap")
            append(" ")
            append("$APP_FUNCTION_ALLOWLIST_TYPE")
            append(" ")
            append(agentPackage.format())
            append(" ")
            val targetPackages = appPackages.map { it.format() }.joinToString(",")
            append(targetPackages)
        }
        runBlocking {
            waitForCacheUpdate {
                val result = ShellCommand.builder(shellCommand).execute()
                assertWithMessage("Failed to set interaction allowlist. Actual result: $result")
                    .that(result)
                    .startsWith("Added")
            }
        }
        flushAllowlistChanges()
    }

    /** Sets interaction allowlist with agent metadata. */
    fun setInteractionAllowlistWithAgentMetadata(
        agentPackage: TestAllowlistPackage,
        agentMetadata: Pair<String, Boolean>,
        appPackages: List<TestAllowlistPackage>,
    ) {
        clearInteractionAllowlist()
        val shellCommand = buildString {
            append("cmd allowlist add-package-with-metadata-multimap")
            append(" ")
            append("$APP_FUNCTION_ALLOWLIST_TYPE")
            append(" ")
            append(agentPackage.format())
            append(" ")
            append("${agentMetadata.first}:boolean:${agentMetadata.second}")
            append(" ")
            val targetPackages = appPackages.map { it.format() }.joinToString(",")
            append(targetPackages)
            append(" ignore:string:default") // empty target metadata
        }
        runBlocking {
            waitForCacheUpdate {
                val result = ShellCommand.builder(shellCommand).execute()
                assertWithMessage(
                    "Failed to set interaction allowlist with metadata. Actual result: $result"
                )
                    .that(result)
                    .startsWith("Added")
            }
        }
        flushAllowlistChanges()
    }

    /** Sets the temporary caller. */
    fun setTemporaryCaller(packageName: String) {
        SystemUtil.runShellCommand("cmd app_function set-temporary-caller $packageName")
    }

    /** Clears the temporary caller. */
    fun clearTemporaryCaller() {
        SystemUtil.runShellCommand("cmd app_function clear-temporary-caller")
    }

    /** Clear interaction allowlist. */
    fun clearInteractionAllowlist() {
        runBlocking {
            waitForCacheUpdate {
                ShellCommand.builder(
                    "cmd allowlist clear-shell-allowlist $APP_FUNCTION_ALLOWLIST_TYPE"
                )
                    .execute()
            }
        }
        flushAllowlistChanges()
    }

    /** Runs [runnable] with interaction between [agentPackage] and [appPackages] allowlisted. */
    suspend fun runWithInteractionAllowlisted(
        agentPackage: TestAllowlistPackage,
        appPackages: List<TestAllowlistPackage>,
        runnable: suspend () -> Unit,
    ) {
        setInteractionAllowlist(agentPackage, appPackages)
        try {
            runnable.invoke()
        } finally {
            clearInteractionAllowlist()
        }
    }

    /**
     * Runs [runnable] with interaction between [agentPackage] and [appPackages] allowlisted,
     * with the given [agentMetadata].
     */
    suspend fun runWithInteractionAllowlistedWithAgentMetadata(
        agentPackage: TestAllowlistPackage,
        agentMetadata: Pair<String, Boolean>,
        appPackages: List<TestAllowlistPackage>,
        runnable: suspend () -> Unit,
    ) {
        setInteractionAllowlistWithAgentMetadata(agentPackage, agentMetadata, appPackages)
        try {
            runnable.invoke()
        } finally {
            clearInteractionAllowlist()
        }
    }

    /**
     * The package that can be used to add to AppFunction allowlist.
     *
     * To retrieve the certificate for a test APK,
     * 1. Run `m <BuildTarget>` (e.g., `m CtsAppFunctionsTestHelper`)
     * 2. Look up the APK file from output directory
     * 3. Run `apksigner verify --print-certs <APK file name>` to get SHA-256 digest.
     */
    data class TestAllowlistPackage(val packageName: String, val certificate: String? = null) {
        internal fun format(): String {
            return if (certificate == null) {
                packageName
            } else {
                "$packageName:$certificate"
            }
        }
    }

    fun assertAppFunctionMetadataEquals(
        actual: AppFunctionMetadata,
        expected: AppFunctionMetadata,
    ) {
        assertThat(actual.name).isEqualTo(expected.name)
        assertThat(actual.schemaMetadata).isEqualTo(expected.schemaMetadata)
        assertThat(actual.scope).isEqualTo(expected.scope)
        val clearedActualGd = sanitizeGenericDocument(actual.metadataDocument)
        val expectedGd = sanitizeGenericDocument(expected.metadataDocument)
        assertThat(clearedActualGd).isEqualTo(expectedGd)
        assertAppFunctionPackageMetadataEquals(actual.packageMetadata, expected.packageMetadata)
    }

    fun assertAppFunctionPackageMetadataEquals(
        actual: AppFunctionPackageMetadata,
        expected: AppFunctionPackageMetadata,
    ) {
        assertThat(actual.packageName).isEqualTo(expected.packageName)
        val clearedActualGd = sanitizeGenericDocument(actual.metadataDocument)
        val expectedGd = sanitizeGenericDocument(expected.metadataDocument)
        assertThat(clearedActualGd).isEqualTo(expectedGd)
    }

    private fun searchStaticMetadata(context: Context? = null): List<GenericDocument> {
        val globalSearchSession = getGlobalSearchSession(context)

        val searchResults: SearchResultsShim =
            globalSearchSession.search(
                "",
                SearchSpec.Builder()
                    .addFilterNamespaces(APP_FUNCTION_STATIC_NAMESPACE)
                    .addFilterPackageNames(APP_FUNCTION_INDEXER_PACKAGE)
                    .addFilterSchemas(AppFunctionStaticMetadataHelper.STATIC_SCHEMA_TYPE)
                    .setVerbatimSearchEnabled(true)
                    .build(),
            )
        return collectAllSearchResults(searchResults)
    }

    private fun searchRuntimeMetadata(context: Context? = null): List<GenericDocument> {
        val globalSearchSession = getGlobalSearchSession(context)

        val searchResults: SearchResultsShim =
            globalSearchSession.search(
                "",
                SearchSpec.Builder()
                    .addFilterNamespaces(AppFunctionRuntimeMetadata.APP_FUNCTION_RUNTIME_NAMESPACE)
                    .addFilterSchemas(AppFunctionRuntimeMetadata.RUNTIME_SCHEMA_TYPE)
                    .setVerbatimSearchEnabled(true)
                    .build(),
            )
        return collectAllSearchResults(searchResults)
    }

    private fun getGlobalSearchSession(context: Context? = null): GlobalSearchSessionShim {
        return if (context == null) {
            GlobalSearchSessionShimImpl.createGlobalSearchSessionAsync().get()
        } else {
            GlobalSearchSessionShimImpl.createGlobalSearchSessionAsync(context).get()
        }
    }

    private fun parsePackageNameFromSchemaType(schemaType: String): String? {
        val indexBeforePackageName = schemaType.indexOf("-")
        if (indexBeforePackageName == -1) {
            return null
        }
        return schemaType.substring(indexBeforePackageName + 1)
    }

    /** Checks whether SafetyEvaluator service is configured on this device. */
    fun isSafetyEvaluatorEnabled(context: Context): Boolean {
        val resId = context.resources.getIdentifier(
            "config_defaultSafetyEvaluatorService", "string", "android"
        )
        return resId != 0 && !context.resources.getString(resId).isNullOrEmpty()
    }

    /** Sets a temporary safety evaluator service for the given user. */
    fun setTemporarySafetyEvaluatorService(
        userId: Int,
        componentName: String,
        durationMs: Int = 120000,
    ) {
        SystemUtil.runShellCommand(
            "cmd safety_evaluator_manager set temporary-service $userId $componentName $durationMs"
        )
    }

    /** Resets the temporary safety evaluator service for the given user. */
    fun resetTemporarySafetyEvaluatorService(userId: Int) {
        SystemUtil.runShellCommand(
            "cmd safety_evaluator_manager reset temporary-service $userId"
        )
    }

    private const val PROPERTY_PACKAGE_NAME = "packageName"
    private const val APP_FUNCTION_INDEXER_PACKAGE = "android"
    private const val APP_FUNCTION_ALLOWLIST_TYPE = 2
}
