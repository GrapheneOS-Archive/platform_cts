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

package android.personalcontext.cts.testapp;

import android.app.personalcontext.hint.ContextHintWrapper;
import android.app.personalcontext.insight.ContextInsightWrapper;
import android.os.Bundle;
import android.personalcontext.cts.testapp.IUnderstanderEventListener;
import android.service.personalcontext.insight.interaction.InsightEvent;
import android.widget.RemoteViews;

/**
 * Controller API implemented for Understander test flows.
 */
interface IUnderstanderTestService {
    int getRegistrationResponseCode();
    void setRegistrationResponseCode(int responseCode);
    void registerEventListener(in IUnderstanderEventListener listener);
    void unregisterEventListener(in IUnderstanderEventListener listener);
    void publishEvent(int eventType);
    void publishUnderstand(in List<ContextHintWrapper> hints, int destinations);
    void publishInsightEvent(String packageName, in InsightEvent event);
    void publishVisualizerCreateRemoteViews(int maxWidth, int maxHeight, int backgroundColor, in Bundle extras);
    void publishVisualizerClose(int reason);

    void setResponseInsight(int destination, in ContextInsightWrapper insight);
    ContextInsightWrapper getResponseInsight(int destination);
    void clearResponseInsights();

    void setVisualizerRemoteViews(in RemoteViews remoteViews);
    RemoteViews getVisualizerRemoteViews();
    void clearVisualizerRemoteViews();
}
