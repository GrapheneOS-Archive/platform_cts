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

package com.android.cts.pcc.egresstests.app;

import android.app.privatecompute.AssistantQueryRequest;
import android.app.privatecompute.AssistantQueryResponse;
import android.app.privatecompute.EgressReceiverService;
import android.app.privatecompute.PccEgressException;
import android.os.Handler;
import android.os.Looper;
import android.os.OutcomeReceiver;
import android.util.Log;

import androidx.annotation.NonNull;

import com.android.cts.pcc.egresstests.shared.EgressTestConstants;

import java.lang.reflect.Method;

/** Mock Assistant Egress Receiver Service implementing abstract AOSP EgressReceiverService. */
public class EgressTestService extends EgressReceiverService {
    private static final String TAG = "EgressTestService";
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onQueryReceived(
            @NonNull AssistantQueryRequest request,
            @NonNull OutcomeReceiver<AssistantQueryResponse, PccEgressException> callback) {

        final String queryString = request.getQuery().getQueryString();
        final String queryId = request.getQuery().getQueryId();

        final String responsePayload = "mock_response_for_" + queryId;
        final byte[] metadata = EgressTestConstants.getTestMetadata();
        final AssistantQueryResponse response =
                new AssistantQueryResponse.Builder()
                        .setQueryId(queryId)
                        .setQueryResponse(responsePayload)
                        .setMetadata(metadata)
                        .build();

        if (EgressTestConstants.DELAY_QUERY_STRING.equals(queryString)) {
            Log.i(TAG, "Delaying response to trigger watchdog timeout...");
            mHandler.postDelayed(
                    () -> {
                        Log.i(TAG, "Sending delayed response (expecting failure if unbound)...");
                        callback.onResult(response);
                    },
                    EgressTestConstants.WATCHDOG_DELAY_MS * getHwTimeoutMultiplier());
            return;
        }

        callback.onResult(response);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mHandler.removeCallbacksAndMessages(null);
    }

    private int getHwTimeoutMultiplier() {
        try {
            final Method getInt =
                    Class.forName("android.os.SystemProperties")
                            .getMethod("getInt", String.class, int.class);
            return (Integer) getInt.invoke(null, "ro.hw_timeout_multiplier", 1);
        } catch (Exception e) {
            Log.w(TAG, "Failed to read ro.hw_timeout_multiplier, defaulting to 1", e);
            return 1;
        }
    }
}
