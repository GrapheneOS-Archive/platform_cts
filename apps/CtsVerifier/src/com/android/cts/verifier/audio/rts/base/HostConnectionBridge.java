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

import com.android.cts.audiorts.proto.RtsTestEntry;
import com.android.cts.audiorts.proto.RtsTestResult;

import java.util.List;

/**
 * Transport bridge interface abstracting host communication from Android OS IPC mechanics. Enables
 * RtsTestRunner to run against both real device IPC and mock/fake transport implementations.
 */
public interface HostConnectionBridge {

    /** Listener contract for connection lifecycle notifications. */
    interface Listener {
        void onServiceConnected();

        void onServiceDisconnected();
    }

    /** Sets the connection lifecycle listener. */
    void setListener(Listener listener);

    /** Binds to the remote host service at the specified host address and port. */
    boolean bind(String host, int port);

    /** Unbinds and releases resources associated with the host connection. */
    void unbind();

    /** Returns whether the transport bridge is currently bound. */
    boolean isBound();

    /** Registers RTS test target entries with the remote host service. */
    boolean registerRtsTestTargets(List<RtsTestEntry> entries, @NonNull String displayMode);

    /** Reports a completed test result to the remote host service. */
    void reportTestResult(RtsTestResult result);

    /** Signals the host to start test execution for the given fully-qualified test class name. */
    void startTest(String testFqcn);

    /** Pulls test execution results from the remote host service. */
    com.android.cts.audiorts.proto.PullTestResultsResponse pullTestResults();

    /**
     * Reports the outcome/status of local result sync back to the remote host service.
     *
     * @param success Whether the result sync on the DUT was successful.
     * @param syncedCount The number of results successfully saved into the local device DB.
     * @param errorMessage Error message details if ingestion failed, or null/empty string if successful.
     * @return True if the host acknowledged receipt of the sync status.
     */
    boolean reportResultSyncStatus(boolean success, int syncedCount, String errorMessage);
}
