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
import android.content.res.Resources;
import android.hardware.devicestate.DeviceState;
import android.hardware.devicestate.DeviceStateManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.ListView;
import android.widget.Toast;

import com.android.compatibility.common.util.TestResultHistory;
import com.android.cts.verifier.ArrayTestListAdapter;
import com.android.cts.verifier.DialogTestListActivity;
import com.android.cts.verifier.R;
import com.android.cts.verifier.TestListActivity;
import com.android.cts.verifier.TestListAdapter;
import com.android.cts.verifier.TestListAdapter.TestListItem;
import com.android.cts.verifier.TestResult;
import com.android.cts.verifier.TestResultHistoryCollection;
import com.android.cts.verifier.audio.rts.base.AudioRTS;
import com.android.cts.verifier.audio.rts.base.RtsConstants;
import com.android.cts.verifier.audio.rts.services.RtsExecutionService;
import com.android.cts.verifier.audio.rts.utils.RtsTestUtils;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Universal UI List panel activity and automated trigger entry point for the Subsystem Test Suite
 * (RTS) platform.
 */
public class RtsTestActivity extends DialogTestListActivity {
    private static final String TAG = "RtsTestActivity";
    private static final Pattern CAMEL_CASE_PATTERN =
            Pattern.compile("(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");

    private DeviceStateManager mDeviceStateManager;
    private FoldStateListener mFoldStateListener;

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
    }

    private final BroadcastReceiver mTestFinishedReceiver =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (RtsConstants.ACTION_RTS_TEST_FINISHED.equals(intent.getAction())) {
                        String testFqcn = intent.getStringExtra(RtsConstants.EXTRA_TEST_FQCN);
                        Log.i(TAG, "Received test finished broadcast for: " + testFqcn);

                        int statusInt =
                                intent.getIntExtra(
                                        RtsConstants.EXTRA_TEST_STATUS,
                                        TestStatus.TEST_STATUS_UNSPECIFIED.getNumber());
                        TestStatus status = TestStatus.forNumber(statusInt);
                        if (status == null) {
                            status = TestStatus.TEST_STATUS_UNSPECIFIED;
                        }

                        String message = intent.getStringExtra(RtsConstants.EXTRA_TEST_MESSAGE);
                        long startTimeMs =
                                intent.getLongExtra(RtsConstants.EXTRA_START_TIME_MS, -1L);
                        long endTimeMs = intent.getLongExtra(RtsConstants.EXTRA_END_TIME_MS, -1L);
                        if (startTimeMs < 0 || endTimeMs < 0) {
                            Log.w(TAG, testFqcn + " missing start/end time. Setting to now.");
                            startTimeMs = endTimeMs = System.currentTimeMillis();
                        }

                        String displayMode = intent.getStringExtra(RtsConstants.EXTRA_DISPLAY_MODE);
                        if (displayMode == null) {
                            Log.w(
                                    TAG,
                                    "Received broadcast without EXTRA_DISPLAY_MODE. Falling back"
                                            + " to TestListActivity display mode.");
                            displayMode = TestListActivity.getDisplayMode(context);
                        }
                        setCtsvTestResult(
                                testFqcn, status, message, displayMode, startTimeMs, endTimeMs);
                    }
                }
            };

    private void setCtsvTestResult(
            String testFqcn,
            TestStatus status,
            String message,
            String displayMode,
            long startTimeMs,
            long endTimeMs) {
        boolean passed;
        switch (status) {
            case TEST_STATUS_PASSED:
            case TEST_STATUS_PASSED_ON_COMPLETION:
            case TEST_STATUS_MARGINAL_PASSED:
            case TEST_STATUS_SKIPPED:
            case TEST_STATUS_SKIPPED_UNSUPPORTED_DEVICE:
            case TEST_STATUS_FAILED_NOT_YET_MANDATED:
                passed = true;
                break;
            case TEST_STATUS_FAILED:
            case TEST_STATUS_NOT_RUN:
            case TEST_STATUS_UNSPECIFIED:
            default:
                passed = false;
                break;
        }

        String ctsvTestId = TestListAdapter.setTestNameSuffix(displayMode, testFqcn);
        TestResultHistoryCollection historyCollection =
                mAdapter != null ? mAdapter.getHistoryCollection(ctsvTestId) : null;
        if (historyCollection == null) {
            historyCollection = new TestResultHistoryCollection();
        }
        var record = new TestResultHistory.ExecutionRecord(startTimeMs, endTimeMs, true);
        historyCollection.addAll(ctsvTestId, new HashSet<>(Set.of(record)));

        if (passed) {
            Log.i(
                    TAG,
                    "Test: "
                            + ctsvTestId
                            + " status: "
                            + status.name()
                            + " -> marking as PASS. Message: "
                            + message);
            TestResult.setPassedResult(this, ctsvTestId, message, null, historyCollection);
        } else {
            Log.i(
                    TAG,
                    "Test: "
                            + ctsvTestId
                            + " status: "
                            + status.name()
                            + " -> marking as FAIL. Message: "
                            + message);
            TestResult.setFailedResult(this, ctsvTestId, message, null, historyCollection);
        }

        if (mAdapter != null) {
            mAdapter.loadTestResults();
        }
    }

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
            if (RtsConstants.ACTION_START_RTS_TEST.equals(action)) {
                String testFqcn = intent.getStringExtra(RtsConstants.EXTRA_TEST_FQCN);

                if (testFqcn != null) {
                    startRtsTestService(testFqcn, intent.getExtras());
                } else {
                    Log.w(TAG, "handleIntent: " + RtsConstants.EXTRA_TEST_FQCN + " is null");
                }
            } else if (RtsConstants.ACTION_LIST_TESTS.equals(action)) {
                Log.i(
                        TAG,
                        "Received discovery Intent ACTION_LIST_TESTS. Routing down to execution"
                                + " service...");
                Intent serviceIntent = new Intent(this, RtsExecutionService.class);
                serviceIntent.setAction(RtsConstants.ACTION_LIST_TESTS);
                serviceIntent.putExtras(ensureDisplayModeExtra(intent.getExtras()));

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
                    new IntentFilter(RtsConstants.ACTION_RTS_TEST_FINISHED),
                    Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(
                    mTestFinishedReceiver, new IntentFilter(RtsConstants.ACTION_RTS_TEST_FINISHED));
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
        // For foldable devices, the initial loading is deferred to FoldStateListener (registered
        // in onStart). The listener receives the physical state immediately upon registration
        // and loads the correct tests. We only load tests here for non-foldable devices using
        // the default/global display mode, preventing redundant loads or UI flashes on foldables.
        if (!adapter.isFoldableDevice()) {
            loadTestsForMode(adapter, TestListActivity.getDisplayMode(this));
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mAdapter != null && mAdapter.isFoldableDevice()) {
            Log.i(TAG, "Device is foldable. Registering fold state listener.");
            mFoldStateListener = new FoldStateListener(this);
            mDeviceStateManager = getSystemService(DeviceStateManager.class);
            mDeviceStateManager.registerCallback(getMainExecutor(), mFoldStateListener);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mDeviceStateManager != null && mFoldStateListener != null) {
            Log.i(TAG, "Unregistering fold state listener.");
            mDeviceStateManager.unregisterCallback(mFoldStateListener);
        }
    }

    private void loadTestsForMode(ArrayTestListAdapter adapter, String displayMode) {
        adapter.clear();
        String[] testFqcns = RtsTestRegistry.RTS_TESTS;
        List<TestListItem> items = new ArrayList<>();
        for (String testFqcn : testFqcns) {
            try {
                Class<?> clazz = Class.forName(testFqcn);
                AudioRTS annotation = clazz.getAnnotation(AudioRTS.class);
                if (RtsTestUtils.isTestSupported(this, annotation, displayMode)) {
                    items.add(new RtsTestListItem(this, formatToDisplayName(testFqcn), testFqcn));
                }
            } catch (ClassNotFoundException e) {
                Log.w(TAG, "Failed to load test class: " + testFqcn, e);
            }
        }
        adapter.addAll(items);
        adapter.loadTestResults();
    }

    private class FoldStateListener implements DeviceStateManager.DeviceStateCallback {
        private final int[] mFoldedDeviceStates;
        private boolean mFirstFoldCheck = false;
        private boolean mIsDeviceFolded = false;

        FoldStateListener(Context context) {
            Resources systemRes = context.getResources();
            int foldedStatesArrayIdentifier =
                    systemRes.getIdentifier("config_foldedDeviceStates", "array", "android");
            if (foldedStatesArrayIdentifier != 0) {
                mFoldedDeviceStates = systemRes.getIntArray(foldedStatesArrayIdentifier);
            } else {
                Log.w(
                        TAG,
                        "config_foldedDeviceStates resource not found. Defaulting to empty"
                                + " states.");
                mFoldedDeviceStates = new int[0];
            }
        }

        @Override
        public final void onDeviceStateChanged(DeviceState state) {
            int stateIdentifier = state.getIdentifier();
            boolean folded = false;
            for (int foldedState : mFoldedDeviceStates) {
                if (foldedState == stateIdentifier) {
                    folded = true;
                    break;
                }
            }

            if (!mFirstFoldCheck || mIsDeviceFolded != folded) {
                mIsDeviceFolded = folded;
                mFirstFoldCheck = true;
                Log.i(TAG, "Device fold state changed. Folded: " + folded);

                String newDisplayMode =
                        folded
                                ? RtsConstants.DISPLAY_MODE_FOLDED
                                : RtsConstants.DISPLAY_MODE_UNFOLDED;

                // Updating the display mode in TestListActivity to make sure the testId matches
                // when updating the test results. But for now it won't reflect to the
                // display mode status shown in the TestListActivity.
                TestListActivity.setDisplayMode(RtsTestActivity.this, newDisplayMode);

                if (mAdapter != null) {
                    loadTestsForMode((ArrayTestListAdapter) mAdapter, newDisplayMode);
                }
            }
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

        intent.putExtras(ensureDisplayModeExtra(extras));

        intent.putExtra(RtsConstants.EXTRA_TEST_FQCN, testFqcn);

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

    private Bundle ensureDisplayModeExtra(Bundle extras) {
        Bundle serviceExtras = extras != null ? new Bundle(extras) : new Bundle();
        serviceExtras.putString(
                RtsConstants.EXTRA_DISPLAY_MODE, TestListActivity.getDisplayMode(this));
        return serviceExtras;
    }
}
