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

package com.android.cts.verifier.audio.sts;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ListView;
import android.widget.Toast;

import com.android.cts.audiosts.proto.StsTestResult;
import com.android.cts.verifier.ArrayTestListAdapter;
import com.android.cts.verifier.DialogTestListActivity;
import com.android.cts.verifier.R;
import com.android.cts.verifier.TestListActivity;
import com.android.cts.verifier.TestListAdapter;
import com.android.cts.verifier.TestResult;
import com.android.cts.verifier.audio.sts.services.StsExecutionService;

/**
 * Universal UI List panel activity and automated trigger entry point for the Subsystem Test Suite
 * (STS) platform.
 */
public class StsTestActivity extends DialogTestListActivity {
    private static final String TAG = "StsTestActivity";

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
    }

    private final BroadcastReceiver mTestFinishedReceiver =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (ACTION_STS_TEST_FINISHED.equals(intent.getAction())) {
                        String testName = intent.getStringExtra(EXTRA_TEST_NAME);
                        Log.i(TAG, "Received test finished broadcast for: " + testName);
                        int resultInt =
                                intent.getIntExtra(
                                        EXTRA_TEST_RESULT, StsTestResult.TEST_RESULT_UNKNOWN_VALUE);
                        StsTestResult result = StsTestResult.forNumber(resultInt);
                        if (result == null) {
                            result = StsTestResult.TEST_RESULT_UNKNOWN;
                        }

                        String message = intent.getStringExtra(EXTRA_TEST_MESSAGE);

                        if (result == StsTestResult.TEST_RESULT_PASSED) {
                            TestResult.setPassedResult(StsTestActivity.this, testName, message);
                        } else if (result == StsTestResult.TEST_RESULT_FAILED) {
                            TestResult.setFailedResult(StsTestActivity.this, testName, message);
                        } else if (result == StsTestResult.TEST_RESULT_SKIPPED) {
                            Log.i(
                                    TAG,
                                    "Test "
                                            + testName
                                            + " was skipped. Marking as PASS. Message: "
                                            + message);
                            TestResult.setPassedResult(StsTestActivity.this, testName, message);
                        } else if (result == StsTestResult.TEST_RESULT_UNKNOWN) {
                            Log.i(
                                    TAG,
                                    "Test "
                                            + testName
                                            + " result unknown. Marking as FAILED. Message: "
                                            + message);
                            TestResult.setFailedResult(StsTestActivity.this, testName, message);
                        }
                    }
                }
            };

    public static final String ACTION_START_STS_TEST =
            "com.android.cts.verifier.action.START_STS_TEST";
    public static final String ACTION_STS_TEST_FINISHED =
            "com.android.cts.verifier.action.STS_TEST_FINISHED";
    public static final String EXTRA_TEST_NAME = "test_name";
    public static final String EXTRA_AUDIO_API = "audio_api";
    public static final String EXTRA_TEST_RESULT = "test_result";
    public static final String EXTRA_TEST_MESSAGE = "test_message";

    public StsTestActivity() {
        super(R.layout.sts_main, R.string.sts_test, R.string.sts_test_info, R.string.sts_test_info);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent != null && ACTION_START_STS_TEST.equals(intent.getAction())) {
            String testName = intent.getStringExtra(EXTRA_TEST_NAME);
            if (testName != null) {
                startStsTestService(testName, intent.getExtras());
            } else {
                Log.w(TAG, "handleIntent: " + EXTRA_TEST_NAME + " is null");
            }
        } else {
            Log.d(TAG, "handleIntent: Ignored intent or wrong action: " + intent);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(
                    mTestFinishedReceiver,
                    new IntentFilter(ACTION_STS_TEST_FINISHED),
                    Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mTestFinishedReceiver, new IntentFilter(ACTION_STS_TEST_FINISHED));
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        unregisterReceiver(mTestFinishedReceiver);
    }

    @Override
    protected void setupTests(ArrayTestListAdapter adapter) {
        String[] testNames = getResources().getStringArray(R.array.audio_sts_tests);
        for (String testName : testNames) {
            adapter.add(new StsTestListItem(this, testName));
        }
    }

    private static class StsTestListItem extends DialogTestListItem {
        StsTestListItem(Context context, String testName) {
            super(context, testName, testName);
        }
    }

    @Override
    protected void handleItemClick(ListView l, View v, int position, long id) {
        // Do nothing when an item is clicked.
    }

    private void startStsTestService(String testName, Bundle extras) {
        String className =
                TestListAdapter.removeTestNameSuffix(
                        TestListActivity.sCurrentDisplayMode, testName);

        Log.i(TAG, "Starting STS Execution Service for module: " + className + "...");
        Intent intent = new Intent(this, StsExecutionService.class);
        if (extras != null) {
            intent.putExtras(extras);
        }
        intent.putExtra(EXTRA_TEST_NAME, className);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        Toast.makeText(this, "Starting " + className + "...", Toast.LENGTH_SHORT).show();
    }
}
