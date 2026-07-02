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

package android.contentcaptureservice.cts.refinerapp;

import android.service.personalcontext.hint.ContentCaptureConversationHint;
import android.service.personalcontext.hint.ContextHint;
import android.service.personalcontext.hint.HintFilter;
import android.service.personalcontext.refiner.HintRefinerService;
import android.util.Log;

import java.util.List;

public class TestRefinerService extends HintRefinerService {

    private static final String TAG = "TestRefinerService";

    @Override
    public HintFilter onInitializeFilter() {
        Log.d(TAG, "onInitializeFilter()");
    return new HintFilter.Builder()
        .addHintType(ContentCaptureConversationHint.class, HintFilter.FILTER_TYPE_ALLOWED)
        .addHintType(
            android.service.personalcontext.hint.RecentViewHint.class,
            HintFilter.FILTER_TYPE_ALLOWED)
        .addHintType(
            android.service.personalcontext.hint.UserInputHint.class,
            HintFilter.FILTER_TYPE_ALLOWED)
        .build();
    }

    @Override
    public List<ContextHint> onRefine(List<ContextHint> inputHints) {
        Log.d(TAG, "onRefine(): received " + inputHints.size() + " hints");

        for (ContextHint hint : inputHints) {
            TestRefinerHelperService.notifyHintReceived(hint);
        }

        return List.of(); // Return empty list as we just want to capture them
    }
}
