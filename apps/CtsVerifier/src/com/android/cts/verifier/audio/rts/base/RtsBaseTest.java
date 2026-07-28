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

import android.content.Context;
import android.os.Bundle;
import android.util.Log;

import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.audio.reportlog.AudioArtifactReporter;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoManager;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoReporter;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Locale;

/**
 * Universal abstract framework template class extended by individual automated Subsystem Test Suite
 * (RTS) items. Governs isolated execution worker threads, time-bounded lifecycle blocks, and
 * thread-safe teardown consolidations.
 */
// TODO(fredjksung): Remove AudioRTS annotation for base class once actual tests are implemented.
@AudioRTS(enabled = false)
public abstract class RtsBaseTest implements AudioTestInfoReporter, AudioArtifactReporter {
    private static final String TAG = "RtsBaseTest";

    private final Context mContext;

    protected Bundle mConfig;
    protected CtsVerifierReportLog mReportLog;
    private AudioTestInfoManager mTestInfoManager;

    public RtsBaseTest(Context context) {
        mContext = context.getApplicationContext();
    }

    protected Context getContext() {
        return mContext;
    }

    @Override
    public Context getReporterContext() {
        return getContext();
    }

    protected void writeArtifact(String fileName, byte[] content) {
        File dir = getArtifactDir(getTestInfo());
        if (!dir.exists()) {
            if (!dir.mkdirs()) {
                Log.e(TAG, "Failed to create directory: " + dir.getAbsolutePath());
                return;
            }
        }
        File file = new File(dir, fileName);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content);
            Log.i(TAG, "Saved artifact: " + file.getAbsolutePath());
        } catch (IOException e) {
            Log.e(TAG, "Failed to write artifact: " + fileName, e);
        }
    }

    protected void writeArtifact(String fileName, String content) {
        writeArtifact(fileName, content.getBytes());
    }

    public void setTestConfig(Bundle config) {
        mConfig = config;
    }

    Bundle getConfig() {
        return mConfig;
    }

    protected String getConfigString(String key, String defaultValue) {
        return (mConfig != null && mConfig.containsKey(key))
                ? mConfig.getString(key)
                : defaultValue;
    }

    protected int getConfigInt(String key, int defaultValue) {
        return (mConfig != null && mConfig.containsKey(key)) ? mConfig.getInt(key) : defaultValue;
    }

    protected boolean getConfigBoolean(String key, boolean defaultValue) {
        return (mConfig != null && mConfig.containsKey(key))
                ? mConfig.getBoolean(key)
                : defaultValue;
    }

    void setTestInfoManager(AudioTestInfoManager manager) {
        mTestInfoManager = manager;
    }

    void setReportLog(CtsVerifierReportLog reportLog) {
        mReportLog = reportLog;
    }

    static AudioTestHarness mapRigNameToHarness(String rigName) {
        if (rigName == null || rigName.isEmpty()) {
            return AudioTestHarness.UNSPECIFIED;
        }

        String upperRigName = rigName.toUpperCase(Locale.ROOT);
        for (AudioTestHarness harness : AudioTestHarness.values()) {
            if (harness.name().equals(upperRigName)) {
                return harness;
            }
        }

        throw new IllegalArgumentException(
                "Unknown rigName: "
                        + rigName
                        + ". Must match one of AudioTestHarness enum values.");
    }

    /**
     * Executed entirely on a dedicated background Java worker thread after host handshakes
     * complete.
     */
    protected abstract void runTestLogic();

    /** Teardown hook allowing concrete tests to safely release local resources before reporting. */
    protected void onTestCleanup() {}

    @Override
    public AudioTestInfoManager getTestInfoManager() {
        return mTestInfoManager;
    }

    @Override
    public CtsVerifierReportLog getReportLog() {
        return mReportLog;
    }
}
