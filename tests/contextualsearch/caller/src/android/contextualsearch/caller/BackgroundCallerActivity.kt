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
package android.contextualsearch.caller

import android.app.Activity
import android.app.contextualsearch.ContextualSearchConfig
import android.app.contextualsearch.ContextualSearchManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.util.Log
import android.view.Display
import com.android.compatibility.common.util.BroadcastMessenger
import java.util.concurrent.CountDownLatch

class BackgroundCallerActivity : Activity() {

    private val invokeReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                Log.d(TAG, "invokeReceiver.onReceive: calling startContextualSearch")
                val manager = getSystemService(ContextualSearchManager::class.java)
                try {
                    if (
                        intent.getBooleanExtra(
                            ContextualSearchExtras.EXTRA_USE_CONFIG_ONLY_API,
                            false,
                        ) ||
                            this@BackgroundCallerActivity.intent.getBooleanExtra(
                                ContextualSearchExtras.EXTRA_USE_CONFIG_ONLY_API,
                                false,
                            )
                    ) {
                        val config =
                            this@BackgroundCallerActivity.intent.getParcelableExtra(
                                ContextualSearchExtras.EXTRA_CONTEXTUAL_SEARCH_CONFIG,
                                ContextualSearchConfig::class.java,
                            )
                        val configWithDisplay =
                            if (config == null || config.displayId == Display.INVALID_DISPLAY) {
                                val builder =
                                    if (config != null) {
                                        ContextualSearchConfig.Builder(config)
                                    } else {
                                        ContextualSearchConfig.Builder()
                                    }
                                builder.setDisplayId(display!!.displayId).build()
                            } else {
                                config
                            }
                        manager.startContextualSearch(configWithDisplay)
                    } else {
                        manager.startContextualSearch(this@BackgroundCallerActivity, null)
                    }
                    BroadcastMessenger.send(
                        this@BackgroundCallerActivity,
                        ContextualSearchMessage.TAG,
                        ContextualSearchMessage(ContextualSearchMessage.RESULT_OK),
                    )
                } catch (e: SecurityException) {
                    Log.d(TAG, "Caught expected SecurityException", e)
                    BroadcastMessenger.send(
                        this@BackgroundCallerActivity,
                        ContextualSearchMessage.TAG,
                        ContextualSearchMessage(ContextualSearchMessage.RESULT_EXCEPTION),
                    )
                }
                finish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate")
        registerReceiver(
            invokeReceiver,
            IntentFilter(ACTION_START_SEARCH),
            Context.RECEIVER_EXPORTED,
        )
        WATCHER?.instance = this
        WATCHER?.created?.countDown()
    }

    override fun onResume() {
        super.onResume()
        Log.d(TAG, "onResume")
        BroadcastMessenger.send(
            this,
            RESUMED_TAG,
            ContextualSearchMessage(ContextualSearchMessage.RESULT_OK),
        )
        WATCHER?.resumed?.countDown()
    }

    override fun onStop() {
        super.onStop()
        Log.d(TAG, "onStop")
        BroadcastMessenger.send(
            this,
            STOPPED_TAG,
            ContextualSearchMessage(ContextualSearchMessage.RESULT_OK),
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "onDestroy")
        unregisterReceiver(invokeReceiver)
    }

    companion object {
        private val TAG = BackgroundCallerActivity::class.java.simpleName
        val RESUMED_TAG = "$TAG.RESUMED"
        val STOPPED_TAG = "$TAG.STOPPED"
        const val ACTION_START_SEARCH = "android.contextualsearch.caller.ACTION_START_SEARCH"
        var WATCHER: Watcher? = null
            set(value) {
                if (field == null) {
                    Log.d(TAG, "setting WATCHER.")
                } else {
                    if (value != null) {
                        throw IllegalStateException("WATCHER already set. Cannot set again.")
                    } else {
                        Log.d(TAG, "clearing WATCHER.")
                    }
                }
                field = value
            }
    }

    class Watcher {
        var created = CountDownLatch(1)
        var resumed = CountDownLatch(1)
        var instance: BackgroundCallerActivity? = null
    }
}
