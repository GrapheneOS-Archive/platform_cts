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

package android.view.textclassifier.cts;

import android.app.PendingIntent;
import android.app.RemoteAction;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.CancellationSignal;
import android.service.textclassifier.TextClassifierService;
import android.util.Log;
import android.view.textclassifier.TextClassification;
import android.view.textclassifier.TextClassificationSessionId;

import java.util.UUID;

/**
 * A dedicated {@link TextClassifierService} that supports asynchronous self-crash and runs in an
 * isolated process, used specifically for E2E stability backoff tests. Includes a unique
 * process-level Session ID in its classification results to allow deterministic crash-and-recovery
 * detection without timing races.
 */
public final class CtsCrashTextClassifierService extends CtsTextClassifierService {

    private static final String TAG = "CtsCrashTextClassifierService";

    // Unique UUID generated once when this process JVM starts up.
    // Proves process birth logically across binder calls.
    private static final String SESSION_ID = UUID.randomUUID().toString();

    @Override
    public void onClassifyText(
            TextClassificationSessionId sessionId,
            TextClassification.Request request,
            CancellationSignal cancellationSignal,
            Callback<TextClassification> callback) {
        // We do not call super.handleRequest() here because we don't want to register
        // requests in the parent watcher's static lists (since we run in a different process).

        if (request.getText() != null && "trigger_crash".equals(request.getText().toString())) {
            Log.d(TAG, "Scheduling asynchronous self-crash in 50ms...");
            new Thread(
                            () -> {
                                try {
                                    Thread.sleep(50);
                                } catch (InterruptedException e) {
                                    // Restore the interrupted status.
                                    // The process is about to be killed anyway, so we don't need
                                    // further handling.
                                    Thread.currentThread().interrupt();
                                }
                                Log.d(TAG, "Executing asynchronous self-crash now!");
                                throw new RuntimeException("Simulated crash");
                            })
                    .start();
            callback.onSuccess(createTextClassification());
            return;
        }
        callback.onSuccess(createTextClassification());
    }

    @Override
    TextClassification createTextClassification() {
        return new TextClassification.Builder()
                .addAction(
                        new RemoteAction(
                                Icon.createWithResource("android", android.R.drawable.btn_star),
                                "Test Action:"
                                        + SESSION_ID, // Embed unique session ID in action title
                                "Test Action",
                                PendingIntent.getBroadcast(
                                        this, 0, new Intent(), PendingIntent.FLAG_IMMUTABLE)))
                .build();
    }
}
