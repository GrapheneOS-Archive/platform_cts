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
import android.os.OutcomeReceiver;

import androidx.annotation.NonNull;

/** Mock Assistant Egress Receiver Service implementing abstract AOSP EgressReceiverService. */
public class EgressTestService extends EgressReceiverService {
    @Override
    public void onQueryReceived(
            @NonNull AssistantQueryRequest request,
            @NonNull OutcomeReceiver<AssistantQueryResponse, PccEgressException> callback) {
        final String queryId = request.getQuery().getQueryId();

        final String responsePayload = "mock_response_for_" + queryId;
        final AssistantQueryResponse response =
                new AssistantQueryResponse.Builder()
                        .setQueryId(queryId)
                        .setQueryResponse(responsePayload)
                        .build();
        callback.onResult(response);
    }
}
