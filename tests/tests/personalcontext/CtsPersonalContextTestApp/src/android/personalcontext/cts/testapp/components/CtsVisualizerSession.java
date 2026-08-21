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
import android.annotation.Nullable;
import android.app.personalcontext.hint.ContextHint;
import android.content.Context;
import android.personalcontext.cts.testapp.UnderstanderTestServiceClient;
import android.service.personalcontext.embedded.InsightVisualizerClientConfig;
import android.service.personalcontext.embedded.InsightVisualizerSession;
import android.util.Log;
import android.widget.RemoteViews;

import java.util.Set;

/** A test implementation of {@link InsightVisualizerSession} used by CTS tests. */
public class CtsVisualizerSession implements InsightVisualizerSession {
    private static final String TAG = "CtsVisualizerSession";

    private final Context mContext;

    public CtsVisualizerSession(@NonNull Context context) {
        Log.i(TAG, "Session created");
        mContext = context;
    }

    @Override
    @Nullable
    public RemoteViews createRemoteViewsForHints(
            @NonNull Set<ContextHint> hints, @NonNull InsightVisualizerClientConfig config) {
        Log.i(
                TAG,
                String.format(
                        "createRemoteViewsForHints() called: hints=%s, maxWidth=%d, maxHeight=%d",
                        hints, config.getMaximumWidth(), config.getMaximumHeight()));

        try (UnderstanderTestServiceClient client =
                UnderstanderTestServiceClient.connect(mContext)) {
            client.publishVisualizerCreateRemoteViews(config);
            return client.getVisualizerRemoteViews();
        } catch (Exception e) {
            Log.w(TAG, "Error fetching visualizer RemoteViews from test service", e);
            return null;
        }
    }

    @Override
    public void close(int reason) {
        Log.i(TAG, String.format("close() called with reason=%d", reason));
        UnderstanderTestServiceClient.publishVisualizerClose(mContext, reason);
    }

    @Override
    public void close() {
        close(CLOSE_REASON_UNKNOWN);
    }
}
