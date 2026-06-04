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
package android.allowlist.cts.provider

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.RemoteCallback
import android.os.allowlist.AllowlistManager
import android.os.allowlist.AllowlistProviderService
import android.os.allowlist.AllowlistRequest
import android.os.allowlist.AllowlistResponse

class TestAllowlistProviderService : AllowlistProviderService() {
    private var mockResponse: AllowlistResponse? = null

    private val controlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            var result: Bundle? = null
            when (intent.action) {
                ACTION_SET_RESPONSE -> {
                    val response =
                        intent.getParcelableExtra(EXTRA_RESPONSE, AllowlistResponse::class.java)
                    mockResponse = response
                }

                ACTION_NOTIFY_ALLOWLIST_CHANGED -> {
                    val requests =
                        intent.getParcelableArrayListExtra(
                            EXTRA_REQUESTS,
                            AllowlistRequest::class.java
                        )
                    requests?.let {
                        notifyAllowlistChanged(it)
                    }
                }

                ACTION_GET_LISTENER_REQUESTS -> {
                    result = Bundle().apply {
                        putParcelableArrayList(
                            EXTRA_LISTENER_REQUESTS,
                            ArrayList(getAllowlistListenerRequests())
                        )
                    }
                }
            }
            intent.getParcelableExtra(EXTRA_REMOTE_CALLBACK, RemoteCallback::class.java)
                ?.sendResult(result)
        }
    }

    override fun onCreate() {
        super.onCreate()

        val filter = IntentFilter().apply {
            addAction(ACTION_SET_RESPONSE)
            addAction(ACTION_NOTIFY_ALLOWLIST_CHANGED)
            addAction(ACTION_GET_LISTENER_REQUESTS)
        }
        registerReceiver(controlReceiver, filter, RECEIVER_EXPORTED)
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(controlReceiver)
    }

    override fun onQueryAllowlist(request: AllowlistRequest): AllowlistResponse {
        return mockResponse ?: AllowlistResponse(
            AllowlistManager.RESPONSE_STATUS_SUCCESS,
            Bundle.EMPTY
        )
    }

    companion object {
        const val ACTION_SET_RESPONSE = "android.allowlist.cts.provider.action.SET_RESPONSE"
        const val EXTRA_RESPONSE = "android.allowlist.cts.provider.extra.RESPONSE"
        const val ACTION_NOTIFY_ALLOWLIST_CHANGED =
            "android.allowlist.cts.provider.action.NOTIFY_ALLOWLIST_CHANGED"
        const val EXTRA_REQUESTS = "android.allowlist.cts.provider.extra.REQUESTS"
        const val ACTION_GET_LISTENER_REQUESTS =
            "android.allowlist.cts.provider.action.GET_LISTENER_REQUESTS"
        const val EXTRA_LISTENER_REQUESTS =
            "android.allowlist.cts.provider.extra.LISTENER_REQUESTS"
        const val EXTRA_REMOTE_CALLBACK = "android.allowlist.cts.provider.extra.REMOTE_CALLBACK"
    }
}
