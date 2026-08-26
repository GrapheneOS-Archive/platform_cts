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

package com.android.cts.pcc.egresstests.uiapp;

import android.content.Intent;
import android.service.personalcontext.hint.BundleHint;
import android.service.personalcontext.hint.HintFilter;
import android.service.personalcontext.hint.PublishedContextHint;
import android.service.personalcontext.insight.ContextInsight;
import android.service.personalcontext.understander.ContextUnderstanderService;
import android.service.personalcontext.understander.UnderstandRequest;
import android.service.personalcontext.understander.UnderstandResult;
import android.util.Log;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Mock ContextUnderstanderService running in the PCC process (:pcc). */
public class InteractiveUnderstanderService extends ContextUnderstanderService {
    private static final String TAG = "InteractiveUnderstander";

    @Override
    public HintFilter onInitializeFilter() {
        Log.d(TAG, "onInitializeFilter called");
        return new HintFilter.Builder()
                .addHintType(BundleHint.class, HintFilter.FILTER_TYPE_ALLOWED)
                .build();
    }

    public static final String EXTRA_SESSION_ID = "extra_session_id";
    public static volatile String sLastSessionId = null;

    private static CountDownLatch sUiLatch;

    /** Sets the CountDownLatch to await UI submission. */
    public static void setUiLatch(CountDownLatch latch) {
        sUiLatch = latch;
    }

    /** Counts down the UI submission latch. */
    public static void notifyUiSubmitted() {
        if (sUiLatch != null) {
            sUiLatch.countDown();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        setExecutor(Executors.newSingleThreadExecutor());
    }

    @Override
    public List<ContextInsight> onUnderstand(List<PublishedContextHint> hints) {
        Log.d(TAG, "onUnderstand (legacy) received hints: " + (hints != null ? hints.size() : 0));
        triggerUi(/* sessionId= */ null);
        return Collections.emptyList();
    }

    @Override
    public UnderstandResult onUnderstand(UnderstandRequest request) {
        sLastSessionId = request.getSessionId();
        Log.d(TAG, "onUnderstand (UnderstandRequest) called, sessionId=" + sLastSessionId);
        CountDownLatch latch = new CountDownLatch(1);
        sUiLatch = latch;
        triggerUi(request.getSessionId());
        try {
            Log.d(TAG, "Waiting for UI input in PccQueryInputActivity...");
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Log.e(TAG, "Interrupted waiting for UI input", e);
        }
        Log.d(TAG, "UI input completed, returning UnderstandResult");
        return new UnderstandResult.Builder(request).build();
    }

    private void triggerUi(String sessionId) {
        Log.d(TAG, "triggerUi starting PccQueryInputActivity with sessionId: " + sessionId);
        Intent intent = new Intent(this, PccQueryInputActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (sessionId != null) {
            intent.putExtra(EXTRA_SESSION_ID, sessionId);
        }
        android.app.ActivityOptions options = android.app.ActivityOptions.makeBasic();
        options.setPendingIntentCreatorBackgroundActivityStartMode(
                android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        startActivity(intent, options.toBundle());
    }
}
