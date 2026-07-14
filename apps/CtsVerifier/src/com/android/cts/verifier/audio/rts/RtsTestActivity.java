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

package com.android.cts.verifier.audio.rts;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.android.cts.audiorts.proto.RtsTestResult;
import com.android.cts.verifier.ArrayTestListAdapter;
import com.android.cts.verifier.DialogTestListActivity;
import com.android.cts.verifier.R;
import com.android.cts.verifier.TestListActivity;
import com.android.cts.verifier.TestListAdapter;
import com.android.cts.verifier.TestResult;
import com.android.cts.verifier.audio.rts.services.RtsExecutionService;

import java.util.regex.Pattern;

/**
 * Universal UI List panel activity and automated trigger entry point for the Subsystem Test Suite
 * (RTS) platform.
 */
public class RtsTestActivity extends DialogTestListActivity {
    private static final String TAG = "RtsTestActivity";
    private static final Pattern CAMEL_CASE_PATTERN =
            Pattern.compile("(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
    }

    private final BroadcastReceiver mTestFinishedReceiver =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (ACTION_RTS_TEST_FINISHED.equals(intent.getAction())) {
                        String testFqcn = intent.getStringExtra(EXTRA_TEST_NAME);
                        Log.i(TAG, "Received test finished broadcast for: " + testFqcn);
                        int resultInt =
                                intent.getIntExtra(
                                        EXTRA_TEST_RESULT, RtsTestResult.TEST_RESULT_UNKNOWN_VALUE);
                        RtsTestResult result = RtsTestResult.forNumber(resultInt);
                        if (result == null) {
                            result = RtsTestResult.TEST_RESULT_UNKNOWN;
                        }

                        String message = intent.getStringExtra(EXTRA_TEST_MESSAGE);

                        if (result == RtsTestResult.TEST_RESULT_PASSED) {
                            TestResult.setPassedResult(RtsTestActivity.this, testFqcn, message);
                        } else if (result == RtsTestResult.TEST_RESULT_FAILED) {
                            TestResult.setFailedResult(RtsTestActivity.this, testFqcn, message);
                        } else if (result == RtsTestResult.TEST_RESULT_SKIPPED) {
                            Log.i(
                                    TAG,
                                    "Test "
                                            + testFqcn
                                            + " was skipped. Marking as PASS. Message: "
                                            + message);
                            TestResult.setPassedResult(RtsTestActivity.this, testFqcn, message);
                        } else if (result == RtsTestResult.TEST_RESULT_UNKNOWN) {
                            Log.i(
                                    TAG,
                                    "Test "
                                            + testFqcn
                                            + " result unknown. Marking as FAILED. Message: "
                                            + message);
                            TestResult.setFailedResult(RtsTestActivity.this, testFqcn, message);
                        }
                    }
                }
            };

    public static final String ACTION_START_RTS_TEST =
            "com.android.cts.verifier.action.START_RTS_TEST";
    public static final String ACTION_LIST_TESTS = "com.android.cts.verifier.action.LIST_TESTS";
    public static final String ACTION_RTS_TEST_FINISHED =
            "com.android.cts.verifier.action.RTS_TEST_FINISHED";
    // TODO(fredjksung): Update EXTRA_TEST_NAME to EXTRA_TEST_FQCN.
    public static final String EXTRA_TEST_NAME = "test_name";
    public static final String EXTRA_PORT = "port";
    public static final String EXTRA_AUDIO_API = "audio_api";
    public static final String EXTRA_TEST_RESULT = "test_result";
    public static final String EXTRA_TEST_MESSAGE = "test_message";

    public RtsTestActivity() {
        super(
                R.layout.rts_main,
                com.android.cts.verifier.audio.rts.R.string.rts_test,
                com.android.cts.verifier.audio.rts.R.string.rts_test_info,
                com.android.cts.verifier.audio.rts.R.string.rts_test_info);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handleIntent(getIntent());

        TextView progressView = findViewById(R.id.rts_progress);
        if (progressView != null) {
            progressView.setText(com.android.cts.verifier.audio.rts.R.string.rts_test_progress);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_START_RTS_TEST.equals(action)) {
                String testFqcn = intent.getStringExtra(EXTRA_TEST_NAME);

                if (testFqcn != null) {
                    startRtsTestService(testFqcn, intent.getExtras());
                } else {
                    Log.w(TAG, "handleIntent: " + EXTRA_TEST_NAME + " is null");
                }
            } else if (ACTION_LIST_TESTS.equals(action)) {
                Log.i(
                        TAG,
                        "Received discovery Intent ACTION_LIST_TESTS. Routing down to execution"
                                + " service...");
                Intent serviceIntent = new Intent(this, RtsExecutionService.class);
                serviceIntent.setAction(ACTION_LIST_TESTS);
                serviceIntent.putExtras(intent);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent);
                } else {
                    startService(serviceIntent);
                }
                Toast.makeText(this, "Discovering test targets...", Toast.LENGTH_SHORT).show();
            } else {
                Log.d(TAG, "handleIntent: Ignored intent or wrong action: " + intent);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(
                    mTestFinishedReceiver,
                    new IntentFilter(ACTION_RTS_TEST_FINISHED),
                    Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mTestFinishedReceiver, new IntentFilter(ACTION_RTS_TEST_FINISHED));
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        unregisterReceiver(mTestFinishedReceiver);
    }

    private String formatToDisplayName(String testFqcn) {
        String shortName = testFqcn.substring(testFqcn.lastIndexOf('.') + 1);
        return CAMEL_CASE_PATTERN.matcher(shortName).replaceAll(" ");
    }

    @Override
    protected void setupTests(ArrayTestListAdapter adapter) {
        String[] testFqcns = RtsTestRegistry.RTS_TESTS;
        for (String testFqcn : testFqcns) {
            adapter.add(new RtsTestListItem(this, formatToDisplayName(testFqcn), testFqcn));
        }
    }

    private static class RtsTestListItem extends DialogTestListItem {
        RtsTestListItem(Context context, String title, String testId) {
            super(context, title, testId);
        }
    }

    @Override
    protected void handleItemClick(ListView l, View v, int position, long id) {
        // Do nothing when an item is clicked.
    }

    private void startRtsTestService(String testFqcn, Bundle extras) {
        Log.i(
                TAG,
                "Starting RTS Execution Service for module: "
                        + formatToDisplayName(testFqcn)
                        + "...");
        Intent intent = new Intent(this, RtsExecutionService.class);

        if (extras != null) {
            intent.putExtras(extras);
        }

        intent.putExtra(EXTRA_TEST_NAME, testFqcn);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }

        Toast.makeText(
                        this,
                        "Starting " + formatToDisplayName(testFqcn) + "...",
                        Toast.LENGTH_SHORT)
                .show();
    }
}
