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

package android.personalcontext.cts.testapp.components;

import android.annotation.NonNull;
import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.insight.ContextInsight;
import android.personalcontext.cts.testapp.UnderstanderTestServiceClient;
import android.service.personalcontext.insight.interaction.InsightEvent;
import android.service.personalcontext.understander.ContextUnderstanderService;
import android.service.personalcontext.understander.UnderstandRequest;
import android.service.personalcontext.understander.UnderstandResult;
import android.util.Log;

import java.util.List;

/**
 * A context understander service in the test app that binds to {@code UnderstanderTestService} in
 * the test runner to publish received context hints.
 */
public class TestUnderstanderService extends ContextUnderstanderService {
    private static final String TAG = "TestUnderstanderService";

    @NonNull
    @Override
    public UnderstandResult onUnderstand(@NonNull UnderstandRequest request) {
        Log.w(
                TAG,
                String.format(
                        "onUnderstand(UnderstandRequest) received %d hints, destinations=%d",
                        request.getHints().size(), request.getDestinations()));
        final UnderstandResult.Builder builder = new UnderstandResult.Builder(request);
        try (UnderstanderTestServiceClient client = UnderstanderTestServiceClient.connect(this)) {
            client.publishUnderstand(request.getHints(), request.getDestinations());
            for (int destination :
                    List.of(
                            PersonalContextManager.DESTINATION_UNIVERSAL,
                            PersonalContextManager.DESTINATION_NOTIFICATION,
                            PersonalContextManager.DESTINATION_SCREEN_WHISPER,
                            PersonalContextManager.DESTINATION_REMOTE_AUTOFILL,
                            PersonalContextManager.DESTINATION_AUGMENTED_AUTOFILL)) {
                if ((request.getDestinations() & destination) != 0) {
                    final ContextInsight insight = client.getResponseInsight(destination);
                    if (insight != null) {
                        builder.setResponseForDestination(destination, insight);
                    }
                }
            }

            if ((request.getDestinations() & PersonalContextManager.DESTINATION_EMBEDDED) != 0) {
                Log.i(TAG, "onUnderstand() handling DESTINATION_EMBEDDED");
                builder.setVisualizerSession(new CtsVisualizerSession(this));
            }
        } catch (Exception e) {
            Log.w(TAG, "Error in onUnderstand communicating with test service", e);
        }
        return builder.build();
    }

    @Override
    public void onHandleEvent(@NonNull String packageName, @NonNull InsightEvent event) {
        Log.i(
                TAG,
                String.format(
                        "onHandleEvent() called: pkg=%s, eventType=%d",
                        packageName, event.getEventType()));
        UnderstanderTestServiceClient.publishInsightEvent(this, packageName, event);
        super.onHandleEvent(packageName, event);
    }
}
