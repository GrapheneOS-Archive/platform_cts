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

package android.allowlist.cts

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.RemoteCallback
import android.os.UserHandle
import android.os.allowlist.AllowlistRequest
import android.os.allowlist.AllowlistResponse
import com.android.compatibility.common.util.PollingCheck
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object AllowlistTestUtils {
    const val LATCH_TIMEOUT_MS = 5000L
    const val TEST_PROVIDER_PACKAGE = "android.allowlist.cts.provider"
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

    fun setTestProviderResponse(context: Context, response: AllowlistResponse?) {
        val latch = CountDownLatch(1)
        val intent = Intent(ACTION_SET_RESPONSE).apply {
            setPackage(TEST_PROVIDER_PACKAGE)
            putExtra(EXTRA_RESPONSE, response)
            putExtra(EXTRA_REMOTE_CALLBACK, RemoteCallback { latch.countDown() })
        }
        context.sendBroadcastAsUser(intent, UserHandle.SYSTEM)
        assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
    }

    fun notifyAllowlistChanged(context: Context, requests: ArrayList<AllowlistRequest>) {
        val latch = CountDownLatch(1)
        val intent = Intent(ACTION_NOTIFY_ALLOWLIST_CHANGED).apply {
            setPackage(TEST_PROVIDER_PACKAGE)
            putParcelableArrayListExtra(EXTRA_REQUESTS, requests)
            putExtra(EXTRA_REMOTE_CALLBACK, RemoteCallback { latch.countDown() })
        }
        context.sendBroadcastAsUser(intent, UserHandle.SYSTEM)
        assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
    }

    fun getListenerRequests(context: Context): List<AllowlistRequest> {
        val latch = CountDownLatch(1)
        var resultBundle: Bundle? = null
        val intent = Intent(ACTION_GET_LISTENER_REQUESTS).apply {
            setPackage(TEST_PROVIDER_PACKAGE)
            putExtra(EXTRA_REMOTE_CALLBACK, RemoteCallback { result ->
                resultBundle = result
                latch.countDown()
            })
        }
        context.sendBroadcastAsUser(intent, UserHandle.SYSTEM)
        assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
        return resultBundle?.getParcelableArrayList(
            EXTRA_LISTENER_REQUESTS,
            AllowlistRequest::class.java
        ) ?: emptyList()
    }

    fun waitForListenerRequest(
        context: Context,
        request: AllowlistRequest,
        registered: Boolean
    ) {
        PollingCheck.waitFor(
            LATCH_TIMEOUT_MS,
            { getListenerRequests(context).contains(request) == registered },
            "Timed out waiting for listener request registration status " +
                "to be $registered for request: $request"
        )
    }
}
