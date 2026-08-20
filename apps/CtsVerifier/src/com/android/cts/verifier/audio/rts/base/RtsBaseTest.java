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
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;

/**
 * Universal abstract framework template class extended by individual automated Subsystem Test Suite
 * (RTS) items. Governs isolated execution worker threads, time-bounded lifecycle blocks, and
 * thread-safe teardown consolidations.
 */
public abstract class RtsBaseTest implements AudioTestInfoReporter, AudioArtifactReporter {
    private static final String BASE_TAG = "RtsBaseTest";
    protected final String TAG = getClass().getSimpleName();

    private final Context mContext;

    protected Bundle mConfig;
    protected CtsVerifierReportLog mReportLog;
    private AudioTestInfoManager mTestInfoManager;
    private RtsRigControllerBridge mRigController;

    public RtsBaseTest(Context context) {
        Objects.requireNonNull(context, "context must not be null");
        Context appCtx = context.getApplicationContext();
        mContext = (appCtx != null) ? appCtx : context;
    }

    protected Context getContext() {
        return mContext;
    }

    @Override
    public Context getReporterContext() {
        return getContext();
    }

    protected void writeArtifact(String fileName, byte[] content) {
        if (fileName == null || content == null) {
            Log.e(BASE_TAG, "[" + TAG + "] writeArtifact called with null fileName or content");
            return;
        }
        File dir = getArtifactDir(getTestInfo());
        if (dir == null) {
            Log.e(BASE_TAG, "[" + TAG + "] Artifact directory is null");
            return;
        }
        if (!dir.exists()) {
            if (!dir.mkdirs()) {
                Log.e(
                        BASE_TAG,
                        "[" + TAG + "] Failed to create directory: " + dir.getAbsolutePath());
                return;
            }
        }
        File file = new File(dir, fileName);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content);
            Log.i(BASE_TAG, "[" + TAG + "] Saved artifact: " + file.getAbsolutePath());
        } catch (IOException e) {
            Log.e(BASE_TAG, "[" + TAG + "] Failed to write artifact: " + fileName, e);
        }
    }

    protected void writeArtifact(String fileName, String content) {
        if (fileName == null || content == null) {
            Log.e(BASE_TAG, "[" + TAG + "] writeArtifact called with null fileName or content");
            return;
        }
        writeArtifact(fileName, content.getBytes(StandardCharsets.UTF_8));
    }

    public void setTestConfig(Bundle config) {
        mConfig = config;
    }

    public Bundle getConfig() {
        return mConfig;
    }

    protected String getConfigString(String key, String defaultValue) {
        return (mConfig != null && key != null)
                ? mConfig.getString(key, defaultValue)
                : defaultValue;
    }

    protected int getConfigInt(String key, int defaultValue) {
        return (mConfig != null && key != null) ? mConfig.getInt(key, defaultValue) : defaultValue;
    }

    protected boolean getConfigBoolean(String key, boolean defaultValue) {
        return (mConfig != null && key != null)
                ? mConfig.getBoolean(key, defaultValue)
                : defaultValue;
    }

    public void setTestInfoManager(AudioTestInfoManager manager) {
        mTestInfoManager = manager;
    }

    public void setReportLog(CtsVerifierReportLog reportLog) {
        mReportLog = reportLog;
    }

    public void setRigController(RtsRigControllerBridge rigController) {
        mRigController = rigController;
    }

    protected RtsRigControllerBridge getRigController() {
        return mRigController;
    }

    static AudioTestHarness mapRigNameToHarness(String rigName) {
        if (rigName == null || rigName.trim().isEmpty()) {
            return AudioTestHarness.UNSPECIFIED;
        }

        String upperRigName = rigName.trim().toUpperCase(Locale.ROOT);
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

    /**
     * Synchronous setup hook executed prior to {@link #runTestLogic()}.
     *
     * <p>Subclasses can override this method to perform synchronous local preparation (e.g. backing
     * up volume settings, initializing buffers, or issuing synchronous gRPC calls to configure rig
     * hardware peripherals).
     *
     * <p>If setup fails, call {@link #markAsFailed(String)} or throw an exception to skip test
     * logic execution and proceed directly to {@link #onTestCleanup()}.
     */
    protected void onTestSetup() {}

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
