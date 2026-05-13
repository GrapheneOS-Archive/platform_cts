/*
 * Copyright 2026 The Android Open Source Project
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

package com.android.server.cts.device.statsdatom;

import android.graphics.Bitmap;
import android.media.projection.AppContentProjectionService;
import android.media.projection.AppContentProjectionSession;
import android.media.projection.AppContentRequest;
import android.media.projection.MediaProjectionAppContent;
import android.util.Log;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * Service implementation of {@link AppContentProjectionService} for statsd atom tests. This service
 * provides dummy content to the MediaProjection app selector UI.
 */
public class StatsdMediaProjectionAppContentService extends AppContentProjectionService {
    private static final String TAG = "StatsdMediaProjectionAppContentService";

    private static final List<MediaProjectionAppContent> TEST_APP_CONTENT_LIST =
            List.of(
                    createAppContent("StatsdAtomApp Content 1", 1),
                    createAppContent("StatsdAtomApp Content 2", 2));

    @Override
    public void onContentRequest(@NonNull AppContentRequest request) {
        Log.i(TAG, "onContentRequest called");
        request.provideContent(TEST_APP_CONTENT_LIST);
    }

    @NonNull
    private static MediaProjectionAppContent createAppContent(String title, int id) {
        return new MediaProjectionAppContent.Builder(id)
                .setThumbnail(Bitmap.createBitmap(5, 5, Bitmap.Config.ARGB_8888))
                .setTitle(title)
                .build();
    }

    @Override
    public boolean onLoopbackProjectionStarted(
            @NonNull AppContentProjectionSession session, int contentId) {
        Log.i(TAG, "onLoopbackProjectionStarted called for contentId: " + contentId);
        return true;
    }

    @Override
    public void onSessionStopped(@NonNull AppContentProjectionSession session) {
        Log.i(TAG, "onSessionStopped called");
    }

    @Override
    public void onContentRequestCanceled() {
        Log.i(TAG, "onContentRequestCanceled called");
    }
}
