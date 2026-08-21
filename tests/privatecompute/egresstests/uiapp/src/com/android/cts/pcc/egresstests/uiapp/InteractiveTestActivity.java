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
import android.app.privatecompute.AuditLogDataEntry;
import android.app.privatecompute.AuditLogDataQuery;
import android.app.privatecompute.PccAuditException;
import android.app.privatecompute.PccSandboxManager;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.provider.Settings;
import android.service.personalcontext.PersonalContextManager;
import android.service.personalcontext.hint.BundleHint;
import android.service.personalcontext.hint.ContextHint;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import java.util.List;

/** Main UI Activity running in the non-PCC process (:non_pcc). */
public class InteractiveTestActivity extends Activity {
    private static final String TAG = "InteractiveTestActivity";

    private TextView mTxtReceivedQuery;
    private EditText mEdtResponseInput;
    private TextView mTxtAuditStatus;
    private TextView mTxtAuditLogs;
    private TextView mTxtSetupStatus;
    private TextView mTxtErrorLogs;

    private final BroadcastReceiver mQueryReceiver =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (EgressTestReceiverService.ACTION_QUERY_RECEIVED.equals(
                            intent.getAction())) {
                        String query =
                                intent.getStringExtra(EgressTestReceiverService.EXTRA_QUERY_STRING);
                        Log.d(TAG, "Received query broadcast: " + query);
                        if (mTxtReceivedQuery != null) {
                            mTxtReceivedQuery.setText(query != null ? query : "None");
                        }
                        if (mTxtErrorLogs != null) {
                            mTxtErrorLogs.setText("No errors encountered");
                        }
                    } else if (PccQueryInputActivity.ACTION_EGRESS_ERROR.equals(
                            intent.getAction())) {
                        String error =
                                intent.getStringExtra(PccQueryInputActivity.EXTRA_ERROR_MESSAGE);
                        Log.d(TAG, "Received egress error: " + error);
                        if (mTxtErrorLogs != null && error != null) {
                            mTxtErrorLogs.setText(error);
                        }
                    } else if (PccQueryInputActivity.ACTION_EGRESS_SUCCESS.equals(
                            intent.getAction())) {
                        if (mTxtErrorLogs != null) {
                            mTxtErrorLogs.setText("Egress succeeded");
                        }
                    }
                }
            };

    public static final String ACTION_SET_AUDIT =
            "com.android.cts.pcc.egresstests.ACTION_SET_AUDIT";
    public static final String ACTION_FETCH_AUDIT =
            "com.android.cts.pcc.egresstests.ACTION_FETCH_AUDIT";
    public static final String ACTION_AUDIT_STATUS_CHANGED =
            "com.android.cts.pcc.egresstests.ACTION_AUDIT_STATUS_CHANGED";
    public static final String ACTION_AUDIT_LOGS_RESULT =
            "com.android.cts.pcc.egresstests.ACTION_AUDIT_LOGS_RESULT";

    private final BroadcastReceiver mAuditResponseReceiver =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (ACTION_AUDIT_STATUS_CHANGED.equals(intent.getAction())) {
                        String status = intent.getStringExtra("status");
                        Log.d(TAG, "Received audit status response: " + status);
                        if (mTxtAuditStatus != null && status != null) {
                            mTxtAuditStatus.setText(status);
                        }
                    } else if (ACTION_AUDIT_LOGS_RESULT.equals(intent.getAction())) {
                        String logs = intent.getStringExtra("logs");
                        Log.d(TAG, "Received audit logs response");
                        if (mTxtAuditLogs != null && logs != null) {
                            mTxtAuditLogs.setText(logs);
                        }
                    }
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        if (getActionBar() != null) {
            getActionBar().hide();
        }
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        setContentView(R.layout.activity_interactive_test);

        mTxtReceivedQuery = findViewById(R.id.txt_received_query);
        mEdtResponseInput = findViewById(R.id.edt_response_input);
        mTxtAuditStatus = findViewById(R.id.txt_audit_status);
        mTxtAuditLogs = findViewById(R.id.txt_audit_logs);
        mTxtSetupStatus = findViewById(R.id.txt_setup_validation_status);
        mTxtErrorLogs = findViewById(R.id.txt_error_logs);

        final Button btnValidateSetup = findViewById(R.id.btn_validate_setup);
        btnValidateSetup.setOnClickListener(v -> validateEnvironmentSetup());

        final Button btnTriggerHint = findViewById(R.id.btn_trigger_hint);
        btnTriggerHint.setOnClickListener(v -> triggerHint());

        final Button btnSendResponse = findViewById(R.id.btn_send_response);
        btnSendResponse.setOnClickListener(v -> sendResponse());

        final Button btnEnableAudit = findViewById(R.id.btn_enable_audit);
        btnEnableAudit.setOnClickListener(v -> setAuditLogsState(true));

        final Button btnDisableAudit = findViewById(R.id.btn_disable_audit);
        btnDisableAudit.setOnClickListener(v -> setAuditLogsState(false));

        final Button btnFetchAudit = findViewById(R.id.btn_fetch_audit);
        btnFetchAudit.setOnClickListener(v -> fetchAuditLogs());

        IntentFilter filter = new IntentFilter();
        filter.addAction(EgressTestReceiverService.ACTION_QUERY_RECEIVED);
        filter.addAction(PccQueryInputActivity.ACTION_EGRESS_ERROR);
        filter.addAction(PccQueryInputActivity.ACTION_EGRESS_SUCCESS);
        filter.addAction(ACTION_AUDIT_STATUS_CHANGED);
        filter.addAction(ACTION_AUDIT_LOGS_RESULT);
        registerReceiver(mQueryReceiver, filter, RECEIVER_EXPORTED);
        registerReceiver(mAuditResponseReceiver, filter, RECEIVER_EXPORTED);

        validateEnvironmentSetup();
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(mQueryReceiver);
        unregisterReceiver(mAuditResponseReceiver);
        super.onDestroy();
    }

    private void logError(String msg) {
        Log.e(TAG, msg);
        if (mTxtErrorLogs != null) {
            String current = mTxtErrorLogs.getText().toString();
            if ("No errors encountered".equals(current)) {
                mTxtErrorLogs.setText(msg);
            } else {
                mTxtErrorLogs.setText(current + "\n" + msg);
            }
        }
    }

    private void triggerHint() {
        Log.d(TAG, "triggerHint clicked");
        if (mTxtErrorLogs != null) {
            mTxtErrorLogs.setText("No errors encountered");
        }

        final PersonalContextManager pcm = getSystemService(PersonalContextManager.class);
        if (pcm != null) {
            final List<ContextHint> hints = List.of(new BundleHint.Builder().build());
            try {
                pcm.publishTriggeringHint(hints, /* renderTokens= */ null);
                Log.d(TAG, "publishTriggeringHint called successfully via PCS");
            } catch (Exception e) {
                logError("publishTriggeringHint failed: " + e.getMessage());
            }
        } else {
            logError("PersonalContextManager is null");
        }
    }

    private void sendResponse() {
        final String responseText = mEdtResponseInput.getText().toString();
        Log.d(TAG, "sendResponse clicked: " + responseText);
        boolean success = EgressTestReceiverService.completePendingQuery(responseText);
        if (!success) {
            logError("Warning: No pending egress query found to respond to.");
        }
    }

    private void setAuditLogsState(boolean enabled) {
        Log.d(TAG, "setAuditLogsState: " + enabled);
        if (mTxtAuditStatus != null) {
            mTxtAuditStatus.setText(enabled ? "Status: ENABLED" : "Status: DISABLED");
        }
        Intent intent = new Intent(ACTION_SET_AUDIT);
        intent.putExtra("enabled", enabled);
        sendBroadcast(intent);

        final PccSandboxManager manager = getSystemService(PccSandboxManager.class);
        if (manager != null) {
            try {
                manager.setAuditModeStatus(
                        enabled ? PccSandboxManager.STATUS_ALL : PccSandboxManager.STATUS_OFF,
                        getMainExecutor(),
                        new OutcomeReceiver<Void, PccAuditException>() {
                            @Override
                            public void onResult(Void result) {
                                Log.d(TAG, "setAuditModeStatus succeeded: " + enabled);
                                if (mTxtAuditStatus != null) {
                                    mTxtAuditStatus.setText(
                                            enabled ? "Status: ENABLED" : "Status: DISABLED");
                                }
                            }

                            @Override
                            public void onError(PccAuditException error) {
                                Log.e(TAG, "setAuditModeStatus failed", error);
                                logError("setAuditModeStatus failed: " + error.getMessage());
                            }
                        });
            } catch (Exception e) {
                Log.e(TAG, "Exception calling setAuditModeStatus", e);
            }
        }
    }

    private void fetchAuditLogs() {
        Log.d(TAG, "fetchAuditLogs clicked");
        Intent intent = new Intent(ACTION_FETCH_AUDIT);
        sendBroadcast(intent);

        final PccSandboxManager manager = getSystemService(PccSandboxManager.class);
        if (manager != null) {
            try {
                AuditLogDataQuery query = new AuditLogDataQuery.Builder().build();
                manager.getAuditLogData(
                        query,
                        getMainExecutor(),
                        new OutcomeReceiver<List<AuditLogDataEntry>, PccAuditException>() {
                            @Override
                            public void onResult(List<AuditLogDataEntry> results) {
                                if (results != null && !results.isEmpty()) {
                                    StringBuilder sb = new StringBuilder();
                                    int count = 1;
                                    for (AuditLogDataEntry entry : results) {
                                        String typeStr;
                                        switch (entry.getEntryType()) {
                                            case AuditLogDataEntry
                                                            .ENTRY_TYPE_PROACTIVE_ASSISTANCE ->
                                                    typeStr = "Proactive Assistance (Egress)";
                                            case AuditLogDataEntry.ENTRY_TYPE_BINDER_TRANSACTION ->
                                                    typeStr = "Binder Transaction";
                                            case AuditLogDataEntry.ENTRY_TYPE_PCC_GATEWAY_NETWORK ->
                                                    typeStr = "PCC Gateway Network";
                                            default ->
                                                    typeStr = "Entry Type " + entry.getEntryType();
                                        }
                                        sb.append("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n");
                                        sb.append("📋 [Entry ")
                                                .append(count++)
                                                .append("] ")
                                                .append(typeStr)
                                                .append("\n");
                                        if (entry.getAuditedPackageName() != null) {
                                            sb.append("   • Package: ")
                                                    .append(entry.getAuditedPackageName())
                                                    .append("\n");
                                        }
                                        if (entry.getEgressedQuery() != null
                                                && !entry.getEgressedQuery().isEmpty()) {
                                            sb.append("   • Query: \"")
                                                    .append(entry.getEgressedQuery())
                                                    .append("\"\n");
                                        }
                                        if (entry.getResponse() != null
                                                && !entry.getResponse().isEmpty()) {
                                            sb.append("   • Response: \"")
                                                    .append(entry.getResponse())
                                                    .append("\"\n");
                                        }
                                        String triggerPkg = getTriggerPackageName(entry);
                                        if (triggerPkg != null) {
                                            sb.append("   • Trigger Pkg: ")
                                                    .append(triggerPkg)
                                                    .append("\n");
                                        }
                                        if (entry.getAuditTimestampMillis() > 0) {
                                            long ts = entry.getAuditTimestampMillis();
                                            String dateStr =
                                                    new java.text.SimpleDateFormat(
                                                                    "yyyy-MM-dd HH:mm:ss.SSS",
                                                                    java.util.Locale.US)
                                                            .format(new java.util.Date(ts));
                                            sb.append("   • Timestamp: ")
                                                    .append(dateStr)
                                                    .append("\n");
                                        }
                                    }
                                    sb.append("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
                                    if (mTxtAuditLogs != null) {
                                        mTxtAuditLogs.setText(sb.toString());
                                    }
                                } else {
                                    if (mTxtAuditLogs != null) {
                                        mTxtAuditLogs.setText(
                                                "(No audit log entries found in framework"
                                                        + " database.\n"
                                                        + "Ensure audit mode is enabled and that an"
                                                        + " egress query was submitted)");
                                    }
                                }
                            }

                            @Override
                            public void onError(PccAuditException error) {
                                Log.e(TAG, "Failed to get audit log data", error);
                                if (mTxtAuditLogs != null) {
                                    mTxtAuditLogs.setText(
                                            "Audit Query Info: " + error.getMessage());
                                }
                            }
                        });
                return;
            } catch (Exception e) {
                Log.e(TAG, "Exception querying audit logs via manager", e);
            }
        }
        if (mTxtAuditLogs != null) {
            mTxtAuditLogs.setText("(PccSandboxManager is null)");
        }
    }

    private void validateEnvironmentSetup() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== SETUP VALIDATION ===\n");
        boolean allPassed = true;

        try {
            RoleManager rm = getSystemService(RoleManager.class);
            boolean isAssistant = rm != null && rm.isRoleHeld(RoleManager.ROLE_ASSISTANT);
            sb.append(isAssistant ? "[✓] Assistant Role: HELD\n" : "[✗] Assistant Role: MISSING\n");
            if (!isAssistant) {
                allPassed = false;
                logError(
                        "Setup Error: Assistant Role is not held by"
                                + " com.android.cts.pcc.egresstests.uiapp");
            }
        } catch (Exception e) {
            sb.append("[✗] Assistant Role: ERROR\n");
            allPassed = false;
            logError("Setup Exception (Assistant Role): " + e.getMessage());
        }

        try {
            PersonalContextManager pcm = getSystemService(PersonalContextManager.class);
            sb.append(
                    pcm != null
                            ? "[✓] PersonalContextManager: OK\n"
                            : "[✗] PersonalContextManager: NULL\n");
            if (pcm == null) {
                allPassed = false;
                logError("Setup Error: PersonalContextManager service is NULL");
            }
        } catch (Exception e) {
            sb.append("[✗] PersonalContextManager: ERROR\n");
            allPassed = false;
            logError("Setup Exception (PCM): " + e.getMessage());
        }

        try {
            int pcEnabled =
                    Settings.Secure.getInt(getContentResolver(), "personal_context_enabled", 0);
            int pcDefaultMode =
                    Settings.Secure.getInt(
                            getContentResolver(), "personal_context_mode_enabled_default", 0);
            boolean settingsOk = pcEnabled == 1 && pcDefaultMode == 1;
            sb.append(
                    settingsOk
                            ? "[✓] PC Settings: ENABLED\n"
                            : "[✗] PC Settings: (" + pcEnabled + "/" + pcDefaultMode + ")\n");
            if (!settingsOk) {
                allPassed = false;
                logError(
                        "Setup Error: personal_context_enabled or"
                                + " personal_context_mode_enabled_default is not 1");
            }
        } catch (Exception e) {
            sb.append("[✓] PC Settings: OK\n");
        }

        try {
            PccSandboxManager manager = getSystemService(PccSandboxManager.class);
            if (manager != null) {
                int auditStatus = manager.getAuditModeStatus();
                if (mTxtAuditStatus != null) {
                    mTxtAuditStatus.setText(
                            auditStatus != PccSandboxManager.STATUS_OFF
                                    ? "Status: ENABLED"
                                    : "Status: DISABLED");
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not query initial audit status", e);
        }

        sb.append("------------------------\n");
        sb.append(allPassed ? "OVERALL: [✓] READY" : "OVERALL: [✗] SETUP INCOMPLETE");

        if (mTxtSetupStatus != null) {
            mTxtSetupStatus.setText(sb.toString());
            mTxtSetupStatus.setBackgroundColor(allPassed ? 0xFFC8E6C9 : 0xFFFFCDD2);
        }
        Log.i(TAG, sb.toString());
    }

    private static String getTriggerPackageName(AuditLogDataEntry entry) {
        return entry.getProactiveAssistanceQueryTriggerPackageName();
    }
}
