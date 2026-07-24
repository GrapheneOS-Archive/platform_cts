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

package com.android.cts.pcc.egresstests.app;

import android.app.Service;
import android.app.privatecompute.AssistantQueryRequest;
import android.app.privatecompute.AssistantQueryResponse;
import android.app.privatecompute.PccEgressException;
import android.app.privatecompute.PccSandboxManager;
import android.content.Intent;
import android.os.IBinder;
import android.os.OutcomeReceiver;
import android.os.RemoteException;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Egress instrumentation trigger service invoked by CTS runner. */
public class EgressTriggerService extends Service {
    private static final String TAG = "EgressTriggerService";

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();

    @Override
    public void onDestroy() {
        mExecutor.shutdown();
        super.onDestroy();
    }

    private final IBinder mBinder =
            new IEgressTriggerService.Stub() {
                @Override
                public int getEgressResponseCode() {
                    // Intentional dummy value for stub implementation
                    return -1;
                }

                @Override
                public void triggerAssistantEgressFlow(
                        String queryId,
                        String queryString,
                        String sessionId,
                        final IEgressTriggerCallback callback) {
                    final PccSandboxManager manager = getSystemService(PccSandboxManager.class);
                    if (manager == null) {
                        try {
                            callback.onError(
                                    new PccEgressException(
                                            PccEgressException.ERROR_UNKNOWN,
                                            "PccSandboxManager not found"));
                        } catch (RemoteException re) {
                            Log.e(TAG, "Failed to report startup error", re);
                        }
                        return;
                    }

                    final AssistantQueryRequest.Query query =
                            new AssistantQueryRequest.Query.Builder(queryString, sessionId)
                                    .setQueryId(queryId)
                                    .build();
                    final AssistantQueryRequest request =
                            new AssistantQueryRequest.Builder(query).build();

                    try {
                        manager.egressData(
                                request,
                                mExecutor,
                                new OutcomeReceiver<AssistantQueryResponse, PccEgressException>() {
                                    @Override
                                    public void onResult(AssistantQueryResponse result) {
                                        try {
                                            callback.onResult(result);
                                        } catch (RemoteException re) {
                                            Log.e(TAG, "Failed to deliver onResult", re);
                                        }
                                    }

                                    @Override
                                    public void onError(PccEgressException error) {
                                        try {
                                            callback.onError(error);
                                        } catch (RemoteException re) {
                                            Log.e(TAG, "Failed to deliver onError", re);
                                        }
                                    }
                                });
                    } catch (Exception e) {
                        Log.e(TAG, "Failed to execute triggerAssistantEgressFlow", e);
                        try {
                            callback.onError(
                                    new PccEgressException(
                                            PccEgressException.ERROR_UNKNOWN,
                                            e.getClass().getName() + ": " + e.getMessage()));

                        } catch (RemoteException re) {
                            Log.e(TAG, "Failed to report execution error", re);
                        }
                    }
                }
            };

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    /** Test AgentUnderstanderService declared as an inner service class. */
    public static class Understander
            extends android.service.personalcontext.understander.ContextUnderstanderService {
        @Override
        public android.service.personalcontext.hint.HintFilter onInitializeFilter() {
            return new android.service.personalcontext.hint.HintFilter.Builder().build();
        }

        @Override
        public java.util.List<android.service.personalcontext.insight.ContextInsight> onUnderstand(
                java.util.List<android.service.personalcontext.hint.PublishedContextHint> hints) {
            return java.util.Collections.emptyList();
        }
    }
}
