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

import android.app.privatecompute.AssistantQueryRequest;
import android.app.privatecompute.AssistantQueryResponse;
import android.app.privatecompute.EgressReceiverService;
import android.app.privatecompute.PccEgressException;
import android.content.Intent;
import android.os.OutcomeReceiver;
import android.util.Log;

import androidx.annotation.NonNull;

/** EgressReceiverService running in the non-PCC process (:non_pcc). */
public class EgressTestReceiverService extends EgressReceiverService {
    private static final String TAG = "EgressTestReceiverSvc";

    public static final String ACTION_QUERY_RECEIVED =
            "com.android.cts.pcc.egresstests.uiapp.ACTION_QUERY_RECEIVED";
    public static final String EXTRA_QUERY_STRING = "extra_query_string";

    private static OutcomeReceiver<AssistantQueryResponse, PccEgressException> sPendingCallback;
    private static String sPendingQueryId;

    @Override
    public void onQueryReceived(
            @NonNull AssistantQueryRequest request,
            @NonNull OutcomeReceiver<AssistantQueryResponse, PccEgressException> callback) {
        final String queryString =
                request.getQuery() != null ? request.getQuery().getQueryString() : null;
        sPendingQueryId = request.getQuery() != null ? request.getQuery().getQueryId() : null;
        sPendingCallback = callback;

        Log.d(TAG, "onQueryReceived in non-PCC process: " + queryString);

        Intent intent = new Intent(ACTION_QUERY_RECEIVED);
        intent.putExtra(EXTRA_QUERY_STRING, queryString);
        intent.setPackage(getPackageName());
        sendBroadcast(intent);
    }

    /** Completes the pending query by sending an egress response back. */
    public static boolean completePendingQuery(String responseText) {
        if (sPendingCallback == null) {
            Log.w(TAG, "No pending egress callback to complete");
            return false;
        }

        final AssistantQueryResponse response =
                new AssistantQueryResponse.Builder()
                        .setQueryId(sPendingQueryId)
                        .setQueryResponse(responseText)
                        .build();

        sPendingCallback.onResult(response);
        sPendingCallback = null;
        sPendingQueryId = null;
        return true;
    }
}
