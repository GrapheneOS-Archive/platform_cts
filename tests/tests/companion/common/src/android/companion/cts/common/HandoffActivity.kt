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

package android.companion.cts.common

import android.app.Activity
import android.app.HandoffActivityData
import android.app.HandoffActivityDataRequestInfo
import android.app.HandoffActivityParams
import android.content.Context
import android.content.Intent
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import android.net.Uri
import android.os.Bundle
import android.os.PersistableBundle
import android.util.Log
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** An [Activity] for testing Handoff of a simple integer between devices. */
class HandoffActivity : Activity() {

    // A number which will be reported as part of onHandoffActivityDataRequested.
    private var handoffData: Int = 0
    private var fallbackUri: String? = null
    private var isWebFallbackOnly: Boolean = false
    private var isHandoffEnabled: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        Log.d(TAG, "$this.onCreate()")
        super.onCreate(savedInstanceState)
        handoffData = intent.getIntExtra(HANDOFF_DATA_KEY, 0)
        fallbackUri = intent.getStringExtra(FALLBACK_URI_KEY)
        isWebFallbackOnly = intent.getBooleanExtra(IS_WEB_FALLBACK_ONLY_KEY, false)
        isHandoffEnabled = intent.getBooleanExtra(IS_HANDOFF_ENABLED_KEY, true)
        Log.d(TAG, "handoffData: $handoffData, fallbackUri: $fallbackUri, isWebFallbackOnly: $isWebFallbackOnly, isHandoffEnabled: $isHandoffEnabled")
        currentInstance = this

        val params = HandoffActivityParams.Builder()
            .setAllowHandoffWithoutPackageInstalled(isWebFallbackOnly)
            .build()
        setHandoffEnabled(isHandoffEnabled, params)
        Log.d(TAG, "Handoff enabled=$isHandoffEnabled")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handoffData = intent.getIntExtra(HANDOFF_DATA_KEY, 0)
        fallbackUri = intent.getStringExtra(FALLBACK_URI_KEY)
        isWebFallbackOnly = intent.getBooleanExtra(IS_WEB_FALLBACK_ONLY_KEY, false)
        isHandoffEnabled = intent.getBooleanExtra(IS_HANDOFF_ENABLED_KEY, true)
        Log.d(TAG, "onNewIntent handoffData: $handoffData")
    }

    override fun onDestroy() {
        Log.d(TAG, "$this.onDestroy()")
        currentInstance = null
        super.onDestroy()
    }

    override fun onHandoffActivityDataRequested(
        request: HandoffActivityDataRequestInfo
    ): HandoffActivityData? {
        val uri = fallbackUri?.let { Uri.parse(it) }
        if (isWebFallbackOnly && uri != null) {
            return HandoffActivityData.createWebHandoff(uri)
        }
        val bundle = PersistableBundle()
        bundle.putInt(HANDOFF_DATA_KEY, handoffData)
        val builder = HandoffActivityData.Builder(this.componentName).setExtras(bundle)
        if (uri != null) {
            builder.setFallbackUri(uri)
        }
        return builder.build()
    }

    companion object {

        private const val TAG = "CDM_HandoffActivity"
        private const val HANDOFF_DATA_KEY = "handoffData"
        private const val FALLBACK_URI_KEY = "fallbackUri"
        private const val IS_WEB_FALLBACK_ONLY_KEY = "isWebFallbackOnly"
        private const val IS_HANDOFF_ENABLED_KEY = "isHandoffEnabled"

        private var currentInstance: HandoffActivity? = null

        /**
         * Wait for an instance of HandoffActivity to appear locally, and return its [handoffData].
         */
        fun waitForHandoff(): Int? {
            return waitForResult(timeout = 3.seconds, interval = 100.milliseconds) {
                currentInstance?.takeIf { it.isResumed }?.handoffData
            } ?: error("HandoffActivity has not appeared")
        }

        /** Launch a HandoffActivity instance with [handoffData] and wait for it to appear. */
        fun launchHandoffActivity(
            context: Context,
            handoffData: Int,
            fallbackUri: String? = null,
            isWebFallbackOnly: Boolean = false,
            isHandoffEnabled: Boolean = true,
        ): Int {
            val intent = Intent(context, HandoffActivity::class.java)
            intent.addFlags(FLAG_ACTIVITY_NEW_TASK)
            intent.putExtra(HANDOFF_DATA_KEY, handoffData)
            fallbackUri?.let { intent.putExtra(FALLBACK_URI_KEY, it) }
            intent.putExtra(IS_WEB_FALLBACK_ONLY_KEY, isWebFallbackOnly)
            intent.putExtra(IS_HANDOFF_ENABLED_KEY, isHandoffEnabled)
            context.startActivity(intent)

            return waitForResult(timeout = 3.seconds, interval = 100.milliseconds) {
                currentInstance?.takeIf { it.isResumed }?.taskId
            } ?: error("HandoffActivity has not appeared")
        }

        fun finishHandoffActivity() {
            currentInstance?.finish()
        }

        fun finishCurrentInstance() {
            finishHandoffActivity()
        }
    }
}

