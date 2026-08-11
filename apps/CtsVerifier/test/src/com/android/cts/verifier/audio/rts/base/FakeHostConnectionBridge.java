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

package com.android.cts.verifier.audio.rts.base;

import androidx.annotation.NonNull;

import com.android.cts.audiorts.proto.PullTestResultsResponse;
import com.android.cts.audiorts.proto.RtsTestEntry;
import com.android.cts.audiorts.proto.RtsTestResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Fake implementation of HostConnectionBridge for unit tests. Provides predictable state management
 * and explicit lifecycle simulation.
 */
public class FakeHostConnectionBridge implements HostConnectionBridge {

    private Listener mListener;
    private boolean mIsBound = false;
    private boolean mShouldBindSucceed = true;
    private boolean mAutoConnectOnBind = true;
    private String mBoundHost;
    private int mBoundPort;
    private String mStartedTestFqcn;
    private RtsTestResult mReportedResult;
    private PullTestResultsResponse mPullTestResultsResponse;
    private final List<RtsTestEntry> mRegisteredEntries = new ArrayList<>();
    private String mRegisteredDisplayMode;
    private boolean mWasUnbound = false;
    private Boolean mReportedSyncSuccess;
    private Integer mReportedSyncCount;
    private String mReportedSyncErrorMessage;

    @Override
    public void setListener(Listener listener) {
        mListener = listener;
    }

    @Override
    public boolean bind(String host, int port) {
        if (!mShouldBindSucceed) {
            return false;
        }
        mIsBound = true;
        mBoundHost = host;
        mBoundPort = port;

        if (mAutoConnectOnBind && mListener != null) {
            mListener.onServiceConnected();
        }
        return true;
    }

    @Override
    public void unbind() {
        mIsBound = false;
        mWasUnbound = true;
    }

    @Override
    public boolean isBound() {
        return mIsBound;
    }

    @Override
    public boolean registerRtsTestTargets(List<RtsTestEntry> entries, @NonNull String displayMode) {
        if (entries == null) {
            return false;
        }
        mRegisteredEntries.clear();
        mRegisteredEntries.addAll(entries);
        mRegisteredDisplayMode = displayMode;
        return true;
    }

    @Override
    public void reportTestResult(RtsTestResult result) {
        mReportedResult = result;
    }

    @Override
    public void startTest(String testFqcn) {
        mStartedTestFqcn = testFqcn;
    }

    @Override
    public PullTestResultsResponse pullTestResults() {
        return mPullTestResultsResponse;
    }

    @Override
    public boolean reportResultSyncStatus(boolean success, int syncedCount, String errorMessage) {
        mReportedSyncSuccess = success;
        mReportedSyncCount = syncedCount;
        mReportedSyncErrorMessage = errorMessage;
        return true;
    }

    // --- Helper methods for unit tests ---

    public void setShouldBindSucceed(boolean shouldSucceed) {
        mShouldBindSucceed = shouldSucceed;
    }

    public void setAutoConnectOnBind(boolean autoConnect) {
        mAutoConnectOnBind = autoConnect;
    }

    public void simulateConnected() {
        if (mListener != null) {
            mListener.onServiceConnected();
        }
    }

    public void simulateDisconnected() {
        if (mListener != null) {
            mListener.onServiceDisconnected();
        }
    }

    public String getBoundHost() {
        return mBoundHost;
    }

    public int getBoundPort() {
        return mBoundPort;
    }

    public String getStartedTestFqcn() {
        return mStartedTestFqcn;
    }

    public RtsTestResult getReportedResult() {
        return mReportedResult;
    }

    public boolean wasUnbound() {
        return mWasUnbound;
    }

    public List<RtsTestEntry> getRegisteredEntries() {
        return mRegisteredEntries;
    }

    public String getRegisteredDisplayMode() {
        return mRegisteredDisplayMode;
    }

    public void setPullTestResultsResponse(PullTestResultsResponse response) {
        mPullTestResultsResponse = response;
    }

    public Boolean getReportedSyncSuccess() {
        return mReportedSyncSuccess;
    }

    public Integer getReportedSyncCount() {
        return mReportedSyncCount;
    }

    public String getReportedSyncErrorMessage() {
        return mReportedSyncErrorMessage;
    }
}
