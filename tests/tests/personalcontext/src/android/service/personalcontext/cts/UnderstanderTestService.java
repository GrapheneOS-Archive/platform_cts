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

package android.service.personalcontext.cts;

import android.app.Service;
import android.app.personalcontext.hint.ContextHintWrapper;
import android.app.personalcontext.insight.ContextInsightWrapper;
import android.app.personalcontext.understander.RegistrationResponse;
import android.content.ComponentName;
import android.content.Intent;
import android.os.IBinder;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import android.personalcontext.cts.testapp.IUnderstanderEventListener;
import android.personalcontext.cts.testapp.IUnderstanderHintListener;
import android.personalcontext.cts.testapp.IUnderstanderTestService;
import android.util.Log;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Test service hosted in the CTS runner process providing IPC communication for understander
 * registration flows, hint dispatching, and lifecycle event broadcasting.
 */
public class UnderstanderTestService extends Service {
    private static final String TAG = "UnderstanderTestService";

    public static final String ACTION_BIND_TEST_SERVICE =
            "android.service.personalcontext.cts.action.BIND_UNDERSTANDER_TEST_SERVICE";

    public static final ComponentName SERVICE_COMPONENT =
            new ComponentName(
                    "android.personalcontext.cts",
                    "android.service.personalcontext.cts.UnderstanderTestService");

    private int mRegistrationResponseCode = RegistrationResponse.RESPONSE_PROCEED;
    private final RemoteCallbackList<IUnderstanderEventListener> mEventListeners =
            new RemoteCallbackList<>();
    private final RemoteCallbackList<IUnderstanderHintListener> mHintListeners =
            new RemoteCallbackList<>();
    private final Map<Integer, ContextInsightWrapper> mResponseInsights = new ConcurrentHashMap<>();

    private final IUnderstanderTestService.Stub mBinder =
            new IUnderstanderTestService.Stub() {
                @Override
                public int getRegistrationResponseCode() {
                    return mRegistrationResponseCode;
                }

                @Override
                public void setRegistrationResponseCode(int responseCode) {
                    mRegistrationResponseCode = responseCode;
                }

                @Override
                public void registerEventListener(IUnderstanderEventListener listener) {
                    mEventListeners.register(listener);
                }

                @Override
                public void unregisterEventListener(IUnderstanderEventListener listener) {
                    mEventListeners.unregister(listener);
                }

                @Override
                public void publishEvent(int eventType) {
                    final int count = mEventListeners.beginBroadcast();
                    try {
                        for (int i = 0; i < count; i++) {
                            try {
                                mEventListeners.getBroadcastItem(i).onEvent(eventType);
                            } catch (RemoteException e) {
                                Log.w(TAG, "Failed to deliver remote event", e);
                            }
                        }
                    } finally {
                        mEventListeners.finishBroadcast();
                    }
                }

                @Override
                public void registerHintListener(IUnderstanderHintListener listener) {
                    mHintListeners.register(listener);
                }

                @Override
                public void unregisterHintListener(IUnderstanderHintListener listener) {
                    mHintListeners.unregister(listener);
                }

                @Override
                public void publishHints(List<ContextHintWrapper> hints) {
                    final int count = mHintListeners.beginBroadcast();
                    try {
                        for (int i = 0; i < count; i++) {
                            try {
                                mHintListeners.getBroadcastItem(i).onHintsReceived(hints);
                            } catch (RemoteException e) {
                                Log.w(TAG, "Failed to deliver remote hints", e);
                            }
                        }
                    } finally {
                        mHintListeners.finishBroadcast();
                    }
                }

                @Override
                public void publishHint(ContextHintWrapper hint) {
                    if (hint != null) {
                        publishHints(List.of(hint));
                    }
                }

                @Override
                public void setResponseInsight(int destination, ContextInsightWrapper insight) {
                    if (insight != null) {
                        mResponseInsights.put(destination, insight);
                    } else {
                        mResponseInsights.remove(destination);
                    }
                }

                @Override
                public ContextInsightWrapper getResponseInsight(int destination) {
                    return mResponseInsights.get(destination);
                }

                @Override
                public void clearResponseInsights() {
                    mResponseInsights.clear();
                }
            };

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }
}
