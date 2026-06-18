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
package android.cts.calmediatestapp;

import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.car.app.Screen;
import androidx.car.app.ScreenManager;
import androidx.car.app.Session;

public class TestSession extends Session {
    private static final String SHOW_MEDIA_PLAYBACK =
            "androidx.car.app.media.action.SHOW_MEDIA_PLAYBACK";

    @NonNull
    @Override
    public Screen onCreateScreen(@NonNull Intent intent) {
        return createTestScreen(intent);
    }

    @Override
    public void onNewIntent(@NonNull Intent intent) {
        getCarContext().getCarService(ScreenManager.class).push(createTestScreen(intent));
    }

    @NonNull
    private Screen createTestScreen(@NonNull Intent intent) {
        if (SHOW_MEDIA_PLAYBACK.equals(intent.getAction())) {
            return new ShowMediaPlaybackScreen(getCarContext());
        }
        return new TestScreen(getCarContext());
    }
}
