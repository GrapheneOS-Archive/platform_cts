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
import android.os.Bundle;
import android.os.IBinder;
import android.os.IInterface;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import android.personalcontext.cts.testapp.IUnderstanderEventListener;
import android.personalcontext.cts.testapp.IUnderstanderTestService;
import android.service.personalcontext.insight.interaction.InsightEvent;
import android.util.Log;
import android.widget.RemoteViews;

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

    private RemoteViews mVisualizerRemoteViews = null;
    private final Map<Integer, ContextInsightWrapper> mResponseInsights = new ConcurrentHashMap<>();

    private final IUnderstanderTestService.Stub mBinder =
            new IUnderstanderTestService.Stub() {
                @FunctionalInterface
                private interface RemoteConsumer<T extends IInterface> {
                    void accept(T listener) throws RemoteException;
                }

                private static <T extends IInterface> void broadcast(
                        RemoteCallbackList<T> list, RemoteConsumer<T> action, String description) {
                    final int count = list.beginBroadcast();
                    try {
                        for (int i = 0; i < count; i++) {
                            try {
                                action.accept(list.getBroadcastItem(i));
                            } catch (RemoteException e) {
                                Log.w(TAG, String.format("Failed to deliver %s", description), e);
                            }
                        }
                    } finally {
                        list.finishBroadcast();
                    }
                }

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
                    broadcast(mEventListeners, l -> l.onEvent(eventType), "remote event");
                }

                @Override
                public void publishUnderstand(List<ContextHintWrapper> hints, int destinations) {
                    broadcast(
                            mEventListeners,
                            l -> l.onUnderstand(hints, destinations),
                            "understand event");
                }

                @Override
                public void publishInsightEvent(String packageName, InsightEvent event) {
                    broadcast(
                            mEventListeners,
                            l -> l.onInsightEvent(packageName, event),
                            "insight event");
                }

                @Override
                public void publishVisualizerCreateRemoteViews(
                        int maxWidth, int maxHeight, int backgroundColor, Bundle extras) {
                    broadcast(
                            mEventListeners,
                            l ->
                                    l.onVisualizerCreateRemoteViews(
                                            maxWidth, maxHeight, backgroundColor, extras),
                            "visualizer create remote views");
                }

                @Override
                public void publishVisualizerClose(int reason) {
                    broadcast(
                            mEventListeners, l -> l.onVisualizerClose(reason), "visualizer close");
                }

                @Override
                public void setVisualizerRemoteViews(RemoteViews remoteViews) {
                    mVisualizerRemoteViews = remoteViews;
                }

                @Override
                public RemoteViews getVisualizerRemoteViews() {
                    return mVisualizerRemoteViews;
                }

                @Override
                public void clearVisualizerRemoteViews() {
                    mVisualizerRemoteViews = null;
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
