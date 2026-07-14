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
package com.android.bedstead.settings

import android.Manifest.permission.READ_SYSTEM_PREFERENCES
import android.Manifest.permission.WRITE_SYSTEM_PREFERENCES
import android.os.OutcomeReceiver
import android.service.settings.preferences.GetValueRequest
import android.service.settings.preferences.GetValueResult
import android.service.settings.preferences.MetadataRequest
import android.service.settings.preferences.SetValueRequest
import android.service.settings.preferences.SetValueResult
import android.service.settings.preferences.SettingsPreferenceMetadata
import android.service.settings.preferences.SettingsPreferenceServiceClient
import android.service.settings.preferences.SettingsPreferenceValue
import android.util.Log
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.TestApis.permissions
import com.android.bedstead.nene.exceptions.NeneException
import com.android.bedstead.nene.utils.BlockingCallback.DefaultBlockingCallback
import com.android.bedstead.nene.utils.Poll
import java.util.concurrent.TimeUnit

/**
 * A blocking wrapper of [SettingsPreferenceServiceClient] (with a limited functionality).
 */
class BlockingSettingsPreferenceServiceClient(val packageName: String) {

    private val context by lazy { TestApis.context().instrumentedContext() }
    internal val client: SettingsPreferenceServiceClient by lazy { initClient() }

    /**
     * Cached result of [SettingsPreferenceServiceClient.getAllPreferenceMetadata].
     */
    val allMetadata: List<SettingsPreferenceMetadata> by lazy { initMetadata() }

    private fun initClient(): SettingsPreferenceServiceClient {
        val callback = DefaultBlockingCallback<SettingsPreferenceServiceClient>()
        permissions().withPermission(READ_SYSTEM_PREFERENCES).use {
            SettingsPreferenceServiceClient(
                context,
                packageName,
                context.mainExecutor,
                object : OutcomeReceiver<SettingsPreferenceServiceClient, Exception> {
                    override fun onResult(result: SettingsPreferenceServiceClient) {
                        Log.d(LOG_TAG, "SettingsPreferenceServiceClient initialized")
                        callback.triggerCallback(result)
                    }

                    override fun onError(error: Exception) {
                        throw IllegalStateException("Binding failed", error)
                    }
                }
            )
            return callback.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
    }

    private fun initMetadata(): List<SettingsPreferenceMetadata> {
        val callback = DefaultBlockingCallback<List<SettingsPreferenceMetadata>>()
        permissions().withPermission(READ_SYSTEM_PREFERENCES).use {
            client.getAllPreferenceMetadata(
                MetadataRequest.Builder().build(),
                context.mainExecutor
            ) { result ->
                callback.triggerCallback(result.metadataList)
            }

            return callback.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
    }

    /**
     * A blocking wrapper of [SettingsPreferenceServiceClient.getPreferenceValue]
     */
    fun getValueResult(
        metadata: SettingsPreferenceMetadata,
        grantRequiredPermissions: Boolean = true
    ): GetValueResult {
        if (grantRequiredPermissions) {
            try {
                permissions().withPermission(
                    *metadata.readPermissions.toTypedArray().plus(READ_SYSTEM_PREFERENCES)
                ).use {
                    return getValueResultInternal(metadata)
                }
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Failed to adopt read permissions for ${metadata.key}", e)
                return GetValueResult.Builder(GetValueResult.RESULT_UNSUPPORTED).build()
            }
        } else {
            return getValueResultInternal(metadata)
        }
    }

    private fun getValueResultInternal(
        metadata: SettingsPreferenceMetadata
    ): GetValueResult {
        return try {
            val callback = DefaultBlockingCallback<GetValueResult>()
            client.getPreferenceValue(
                GetValueRequest.Builder(metadata.screenKey, metadata.key).build(),
                context.mainExecutor
            ) { result ->
                callback.triggerCallback(result)
            }
            callback.await(SHORT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Failed or timed out getting preference value for ${metadata.key}", e)
            GetValueResult.Builder(GetValueResult.RESULT_UNSUPPORTED).build()
        }
    }

    /**
     * A blocking wrapper of [SettingsPreferenceServiceClient.setPreferenceValue]
     */
    fun setValueResult(
        metadata: SettingsPreferenceMetadata,
        settingsPreferenceValue: SettingsPreferenceValue,
        grantRequiredPermissions: Boolean = true
    ): SetValueResult {
        if (grantRequiredPermissions) {
            try {
                permissions().withPermission(
                    *READ_AND_WRITE_SYSTEM_PREFERENCES_PERMISSIONS.plus(metadata.writePermissions)
                ).use {
                    return setValueResultInternalWithRetryingMechanism(
                        metadata,
                        settingsPreferenceValue
                    )
                }
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Failed to adopt write permissions for ${metadata.key}", e)
                return SetValueResult.Builder(SetValueResult.RESULT_UNSUPPORTED).build()
            }
        } else {
            return setValueResultInternalWithRetryingMechanism(metadata, settingsPreferenceValue)
        }
    }

    /**
     * This function is a workaround for b/444408146
     * Remove it when the bug is resolved and replace it with setValueResultInternal()
     */
    private fun setValueResultInternalWithRetryingMechanism(
        metadata: SettingsPreferenceMetadata,
        settingsPreferenceValue: SettingsPreferenceValue
    ): SetValueResult {
        repeat(5) {
            val result = setValueResultInternal(metadata, settingsPreferenceValue)
            if (result.resultCode == SetValueResult.RESULT_OK) {
                Thread.sleep(RETRYING_INTERVAL_MILLISECONDS)
                val getResult = Poll.forValue { getValueResult(metadata).value }
                    .toMeet { settingsPreferenceValue.isEqualTo(it) }
                    .interval(RETRYING_INTERVAL_MILLISECONDS)
                    .timeout(java.time.Duration.ofSeconds(3))
                    .await()
                if (getResult != null) {
                    return result
                }
            } else {
                return result
            }
        }
        throw NeneException(
            "unable to execute setPreferenceValue() effectively across 5 trials"
        )
    }

    private fun setValueResultInternal(
        metadata: SettingsPreferenceMetadata,
        settingsPreferenceValue: SettingsPreferenceValue
    ): SetValueResult {
        return try {
            val callback = DefaultBlockingCallback<SetValueResult>()
            client.setPreferenceValue(
                SetValueRequest.Builder(
                    metadata.screenKey,
                    metadata.key,
                    settingsPreferenceValue
                ).build(),
                context.mainExecutor
            ) { result ->
                callback.triggerCallback(result)
            }
            callback.await(SHORT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.w(LOG_TAG, "Failed or timed out setting preference value for ${metadata.key}", e)
            SetValueResult.Builder(SetValueResult.RESULT_UNSUPPORTED).build()
        }
    }

    companion object {
        private const val SHORT_TIMEOUT_SECONDS = 1L
        private const val TIMEOUT_SECONDS = 10L
        private const val RETRYING_INTERVAL_MILLISECONDS = 100L
        private val READ_AND_WRITE_SYSTEM_PREFERENCES_PERMISSIONS = arrayOf(
            READ_SYSTEM_PREFERENCES,
            WRITE_SYSTEM_PREFERENCES
        )
    }
}
