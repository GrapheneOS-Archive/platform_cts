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
import android.personalcontext.cts.testapp.UnderstanderTestServiceClient;
import android.service.personalcontext.understander.ContextUnderstanderService;
import android.service.personalcontext.understander.UnderstandRequest;
import android.service.personalcontext.understander.UnderstandResult;
import android.util.Log;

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
                "onUnderstand(UnderstandRequest) received " + request.getHints().size() + " hints");
        UnderstanderTestServiceClient.publishHints(this, request.getHints());
        return new UnderstandResult.Builder(request).build();
    }
}
