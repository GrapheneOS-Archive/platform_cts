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
package com.android.bedstead.settings.appfunctions

import android.Manifest
import android.app.appfunctions.AppFunctionException
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.ExecuteAppFunctionRequest
import android.app.appfunctions.ExecuteAppFunctionResponse
import android.app.appfunctions.flags.Flags
import android.permission.flags.Flags as PermissionFlags
import android.app.appsearch.GenericDocument
import android.content.pm.PackageManager
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.util.Log
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.exceptions.NeneException
import com.android.bedstead.nene.utils.BlockingCallback.DefaultBlockingCallback
import com.android.bedstead.nene.utils.ShellCommand
import com.android.bedstead.settings.LOG_TAG
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * A blocking wrapper of [AppFunctionManager].
 */
internal class AppFunctionsBlockingClient(private val packageName: String) {

    private val context = TestApis.context().instrumentedContext()
    private val appFunctionManager: AppFunctionManager =
        context.getSystemService(AppFunctionManager::class.java)

    internal fun getDeviceStateMetadata(): GenericDocument {
        return getResultDocument("getDeviceStateMetadata")
    }

    internal fun getDeviceStateMetadataItemization(): Array<out GenericDocument> {
        val result = getResultDocument("getDeviceStateMetadata")
        return result.getPropertyDocumentArray(
            "androidAppfunctionsReturnValue.itemizationTypes"
        ) ?: emptyArray()
    }

    internal fun getResultDocument(functionIdentifier: String): GenericDocument {
        val request = ExecuteAppFunctionRequest.Builder(packageName, functionIdentifier).build()
        return try {
            executeAppFunction(request).resultDocument
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Failed to get result document for $functionIdentifier", e)
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "").build()
        }
    }

    /**
     * Executes getDeviceStateItem app function and returns the result document.
     */
    internal fun getDeviceStateItem(key: String): GenericDocument {
        val innerParams = GenericDocument.Builder<GenericDocument.Builder<*>>(
            "namespace",
            "id",
            "getDeviceStateItemParams"
        )
            .setPropertyString("key", key)
            .build()

        val params = GenericDocument.Builder<GenericDocument.Builder<*>>(
            "namespace",
            "id",
            "schemaType"
        )
            .setPropertyDocument("getDeviceStateItemParams", innerParams)
            .build()

        val request = ExecuteAppFunctionRequest.Builder(packageName, "getDeviceStateItem")
            .setParameters(params)
            .build()

        return try {
            executeAppFunction(request).resultDocument
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Failed to get device state item for $key", e)
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "").build()
        }
    }

    /**
     * Executes setDeviceStateItem app function and returns the result document.
     */
    internal fun setDeviceStateItem(
        key: String,
        value: String,
        itemizationKey: String = ""
    ): GenericDocument {
        val builder = GenericDocument.Builder<GenericDocument.Builder<*>>(
            "namespace",
            "id",
            "setDeviceStateItemParams"
        )
            .setPropertyString("key", key)
            .setPropertyString("value", value)

        if (itemizationKey.isNotEmpty()) {
            builder.setPropertyString("itemizationKeys", itemizationKey)
        }

        val params = GenericDocument.Builder<GenericDocument.Builder<*>>(
            "namespace",
            "id",
            "schemaType"
        )
            .setPropertyDocument("setDeviceStateItemParams", builder.build())
            .build()

        val request = ExecuteAppFunctionRequest.Builder(
            packageName,
            "setDeviceStateItem"
        ).setParameters(params).build()

        return try {
            executeAppFunction(request).resultDocument
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Failed to set device state item for $key", e)
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "").build()
        }
    }

    private fun executeAppFunction(
        request: ExecuteAppFunctionRequest
    ): ExecuteAppFunctionResponse {
        try {
            setAppFunctionAllowlist(request.targetPackageName)
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Failed to set app function allowlist", e)
        }

        try {
            val callback = DefaultBlockingCallback<Any>()
            TestApis.permissions().withPermission(
                Manifest.permission.EXECUTE_APP_FUNCTIONS,
                Manifest.permission.EXECUTE_APP_FUNCTIONS_SYSTEM,
            ).use {
                appFunctionManager.executeAppFunction(
                    request,
                    context.mainExecutor,
                    CancellationSignal(),
                    object : OutcomeReceiver<ExecuteAppFunctionResponse, AppFunctionException> {
                        override fun onResult(result: ExecuteAppFunctionResponse) {
                            Log.d(LOG_TAG, "Successfully executed ${request.functionIdentifier}")
                            callback.triggerCallback(result)
                        }

                        override fun onError(error: AppFunctionException) {
                            Log.e(
                                LOG_TAG,
                                "Error executing ${request.functionIdentifier}: " +
                                        "${error.errorMessage}",
                                error
                            )
                            callback.triggerCallback(error)
                        }
                    }
                )
                val result = callback.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                if (result is Throwable) {
                    throw NeneException(result.message, result)
                } else {
                    return result as ExecuteAppFunctionResponse
                }
            }
        } finally {
            try {
                clearAppFunctionAllowlist()
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Failed to clear app function allowlist", e)
            }
        }
    }

    private fun setAppFunctionAllowlist(targetPackage: String) {
        if (!Flags.enableAppFunctionPermissionV2()) return
        val packageInfo =
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        val signatures = packageInfo.signingInfo?.signingCertificateHistory
        val certificate =
            if (!signatures.isNullOrEmpty()) {
                val digest =
                    MessageDigest.getInstance("SHA-256")
                        .digest(signatures.last().toByteArray())
                digest.joinToString("") { "%02X".format(it) }
            } else {
                throw IllegalStateException(
                    "No signatures found for package ${context.packageName}"
                )
            }
        val signedPackage = "${context.packageName}:$certificate"

        ShellCommand.builder("cmd app_function purge-allowlist-cache")
            .validate { output -> output.contains("Purge allowlist cache") }
            .execute()
        ShellCommand.builder(
            buildString {
                append("cmd allowlist add-package-multimap")
                append(" ")
                append("$APP_FUNCTION_ALLOWLIST_TYPE")
                append(" ")
                append(signedPackage)
                append(" ")
                append(targetPackage)
            }
        )
            .validate { output -> output.startsWith("Added") }
            .execute()
        if (PermissionFlags.allowlistV2ChangesEnabled()) {
            ShellCommand.builder(
                "cmd app_function set-temporary-caller ${context.packageName}"
            ).execute()
        }
    }

    private fun clearAppFunctionAllowlist() {
        if (!Flags.enableAppFunctionPermissionV2()) return
        ShellCommand.builder("cmd app_function purge-allowlist-cache")
            .validate { output -> output.contains("Purge allowlist cache") }
            .execute()
        ShellCommand.builder(
            "cmd allowlist clear-shell-allowlist $APP_FUNCTION_ALLOWLIST_TYPE"
        ).execute()
        if (PermissionFlags.allowlistV2ChangesEnabled()) {
            ShellCommand.builder("cmd app_function set-temporary-caller \"\"").execute()
        }
    }

    companion object {
        private const val TIMEOUT_SECONDS = 90L
        private const val APP_FUNCTION_ALLOWLIST_TYPE = 2
    }
}
