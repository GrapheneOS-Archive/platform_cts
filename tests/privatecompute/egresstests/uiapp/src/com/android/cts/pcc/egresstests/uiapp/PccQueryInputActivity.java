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

import android.app.Activity;
import android.app.privatecompute.AssistantQueryRequest;
import android.app.privatecompute.AssistantQueryResponse;
import android.app.privatecompute.PccEgressException;
import android.app.privatecompute.PccSandboxManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

/** Dialog Activity running in the PCC sandbox process (:pcc) to accept user query input. */
public class PccQueryInputActivity extends Activity {
    private static final String TAG = "PccQueryInputActivity";

    public static final String ACTION_EGRESS_ERROR =
            "com.android.cts.pcc.egresstests.ACTION_EGRESS_ERROR";
    public static final String ACTION_EGRESS_SUCCESS =
            "com.android.cts.pcc.egresstests.ACTION_EGRESS_SUCCESS";
    public static final String EXTRA_ERROR_MESSAGE = "extra_error_message";

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        setContentView(R.layout.activity_pcc_query_input);

        final EditText edtQuery = findViewById(R.id.edt_pcc_user_query);
        final Button btnSubmit = findViewById(R.id.btn_pcc_submit_query);
        final TextView txtError = findViewById(R.id.txt_pcc_error);

        btnSubmit.setOnClickListener(
                v -> {
                    final String queryString = edtQuery.getText().toString();
                    final String queryId = "ui_query_" + System.currentTimeMillis();
                    String sessionId =
                            getIntent()
                                    .getStringExtra(
                                            InteractiveUnderstanderService.EXTRA_SESSION_ID);
                    if (sessionId == null || sessionId.isEmpty()) {
                        sessionId = InteractiveUnderstanderService.sLastSessionId;
                    }
                    if (sessionId == null || sessionId.trim().isEmpty()) {
                        sessionId =
                                "ui_session_"
                                        + System.currentTimeMillis()
                                        + "_"
                                        + System.nanoTime();
                    }
                    Log.d(
                            TAG,
                            "Submitting egress request with sessionId="
                                    + sessionId
                                    + ", query="
                                    + queryString);

                    final PccSandboxManager manager = getSystemService(PccSandboxManager.class);
                    if (manager == null) {
                        Log.e(TAG, "PccSandboxManager not available");
                        if (txtError != null) {
                            txtError.setText("Error: PccSandboxManager not available");
                            txtError.setVisibility(View.VISIBLE);
                        }
                        return;
                    }

                    if (txtError != null) {
                        txtError.setVisibility(View.GONE);
                    }
                    btnSubmit.setEnabled(false);
                    btnSubmit.setText("Submitting...");

                    final AssistantQueryRequest.Query query =
                            new AssistantQueryRequest.Query.Builder(queryString, sessionId)
                                    .setQueryId(queryId)
                                    .build();
                    final AssistantQueryRequest request =
                            new AssistantQueryRequest.Builder(query).build();

                    try {
                        manager.egressData(
                                request,
                                getMainExecutor(),
                                new OutcomeReceiver<AssistantQueryResponse, PccEgressException>() {
                                    @Override
                                    public void onResult(AssistantQueryResponse result) {
                                        Log.d(TAG, "Egress succeeded in PCC process: " + result);
                                        InteractiveUnderstanderService.notifyUiSubmitted();
                                        Intent successIntent = new Intent(ACTION_EGRESS_SUCCESS);
                                        sendBroadcast(successIntent);
                                    }

                                    @Override
                                    public void onError(PccEgressException error) {
                                        Log.e(TAG, "Egress failed in PCC process: " + error);
                                        InteractiveUnderstanderService.notifyUiSubmitted();
                                        btnSubmit.setEnabled(true);
                                        btnSubmit.setText("Submit Query");
                                        String errorMsg =
                                                "Egress Error: "
                                                        + error.getMessage()
                                                        + "\n(Status Code: "
                                                        + error.getStatusCode()
                                                        + ")";
                                        if (txtError != null) {
                                            txtError.setText(errorMsg);
                                            txtError.setVisibility(View.VISIBLE);
                                        }
                                        Intent errorIntent = new Intent(ACTION_EGRESS_ERROR);
                                        errorIntent.putExtra(EXTRA_ERROR_MESSAGE, errorMsg);
                                        sendBroadcast(errorIntent);
                                    }
                                });
                        finish();
                    } catch (Exception e) {
                        Log.e(TAG, "Failed to call egressData", e);
                        InteractiveUnderstanderService.notifyUiSubmitted();
                        btnSubmit.setEnabled(true);
                        btnSubmit.setText("Submit Query");
                        String errorMsg = "Egress Exception: " + e.getMessage();
                        if (txtError != null) {
                            txtError.setText(errorMsg);
                            txtError.setVisibility(View.VISIBLE);
                        }
                        Intent errorIntent = new Intent(ACTION_EGRESS_ERROR);
                        errorIntent.putExtra(EXTRA_ERROR_MESSAGE, errorMsg);
                        sendBroadcast(errorIntent);
                        finish();
                    }
                });
    }
}
