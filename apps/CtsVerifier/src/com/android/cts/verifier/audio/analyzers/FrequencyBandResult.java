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

package com.android.cts.verifier.audio.analyzers;

import com.android.cts.verifier.audio.wavelib.VectorAverage;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.FrequencyBand;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.FrequencyPath;

/** FrequencyBandResult holds the final, immutable result data from frequency band analysis. */
public class FrequencyBandResult {
    private final String mLabel;
    private final int mTestId;
    private final int mBandCount;
    private final double[] mValuesLog;
    private final int[] mPointsPerBand;
    private final double[] mAverageEnergyPerBand;
    private final int[] mInBoundPointsPerBand;
    private final int mAnchorBand;
    private final boolean mHasLevelTest;
    private final boolean mLevelPassed;
    private final boolean[] mInBandPassed;
    private final boolean mAllPassed;

    private FrequencyBandResult(Builder builder) {
        mLabel = builder.mLabel;
        mTestId = builder.mTestId;
        mBandCount = builder.mBandCount;
        mValuesLog = builder.mValuesLog.clone();
        mPointsPerBand = builder.mPointsPerBand.clone();
        mAverageEnergyPerBand = builder.mAverageEnergyPerBand.clone();
        mInBoundPointsPerBand = builder.mInBoundPointsPerBand.clone();
        mAnchorBand = builder.mAnchorBand;
        mHasLevelTest = builder.mHasLevelTest;
        mLevelPassed = builder.mLevelPassed;
        mInBandPassed = builder.mInBandPassed.clone();
        mAllPassed = builder.mAllPassed;
    }

    public String getLabel() {
        return mLabel;
    }

    public int getTestId() {
        return mTestId;
    }

    public int getBandCount() {
        return mBandCount;
    }

    public double[] getValuesLog() {
        return mValuesLog.clone();
    }

    public int[] getPointsPerBand() {
        return mPointsPerBand.clone();
    }

    public double[] getAverageEnergyPerBand() {
        return mAverageEnergyPerBand.clone();
    }

    public int[] getInBoundPointsPerBand() {
        return mInBoundPointsPerBand.clone();
    }

    public int getAnchorBand() {
        return mAnchorBand;
    }

    public boolean hasLevelTest() {
        return mHasLevelTest;
    }

    public boolean isLevelPassed() {
        return mLevelPassed;
    }

    public boolean isInBandPassed(int b) {
        if (b >= 0 && b < mBandCount) {
            return mInBandPassed[b];
        }
        return false;
    }

    public boolean isAllPassed() {
        return mAllPassed;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Channel %s\n", mLabel));
        if (mHasLevelTest) {
            sb.append(
                    String.format(
                            "Level in Band %d: %s\n",
                            mAnchorBand, isLevelPassed() ? "OK" : "Not Optimal"));
        }
        for (int b = 0; b < mBandCount; b++) {
            double percent = 0;
            if (mPointsPerBand[b] > 0) {
                percent = 100.0 * (double) mInBoundPointsPerBand[b] / mPointsPerBand[b];
            }
            sb.append(
                    String.format(
                            " Band %d: Av. Level: %.1f dB InBand: %d/%d (%.1f%%) %s\n",
                            b,
                            mAverageEnergyPerBand[b],
                            mInBoundPointsPerBand[b],
                            mPointsPerBand[b],
                            percent,
                            (isInBandPassed(b) ? "OK" : "Not Optimal")));
        }
        return sb.toString();
    }

    public FrequencyPath toProto() {
        var pathBuilder = FrequencyPath.newBuilder();
        for (int b = 0; b < mBandCount; b++) {
            pathBuilder.addBands(
                    FrequencyBand.newBuilder()
                            .setLevel((float) mAverageEnergyPerBand[b])
                            .setPointsInBound(mInBoundPointsPerBand[b])
                            .setPointsTotal(mPointsPerBand[b])
                            .build());
        }
        if (mValuesLog != null) {
            for (double val : mValuesLog) {
                pathBuilder.addMagnitudeSpectrumLog((float) val);
            }
        }
        return pathBuilder.build();
    }

    public static class Builder {
        private String mLabel;
        private int mTestId;
        public final int mBandCount;
        public double[] mValuesLog;

        // Computation results populated during analysis
        public final int[] mPointsPerBand;
        public final double[] mAverageEnergyPerBand;
        public final int[] mInBoundPointsPerBand;
        public final boolean[] mInBandPassed;
        private boolean mHasLevelTest = false;
        private boolean mLevelPassed = true;
        private boolean mAllPassed = false;
        private int mAnchorBand = -1;

        public Builder(int bandCount) {
            mBandCount = bandCount;
            mPointsPerBand = new int[mBandCount];
            mAverageEnergyPerBand = new double[mBandCount];
            mInBoundPointsPerBand = new int[mBandCount];
            mInBandPassed = new boolean[mBandCount];
            mValuesLog = new double[0];
        }

        public Builder setLabel(String label) {
            mLabel = label;
            return this;
        }

        public Builder setTestId(int testId) {
            mTestId = testId;
            return this;
        }

        public Builder setHasLevelTest(boolean hasLevelTest) {
            mHasLevelTest = hasLevelTest;
            return this;
        }

        public Builder setLevelPassed(boolean levelPassed) {
            mLevelPassed = levelPassed;
            return this;
        }

        public Builder setAllPassed(boolean allPassed) {
            mAllPassed = allPassed;
            return this;
        }

        public Builder setValuesLog(double[] valuesLog) {
            if (valuesLog != null) {
                mValuesLog = valuesLog;
            }
            return this;
        }

        public Builder setAnchorBand(int anchorBand) {
            mAnchorBand = anchorBand;
            return this;
        }

        public boolean getHasLevelTest() {
            return mHasLevelTest;
        }

        public boolean getLevelPassed() {
            return mLevelPassed;
        }

        public boolean getAllPassed() {
            return mAllPassed;
        }

        public int getAnchorBand() {
            return mAnchorBand;
        }

        public FrequencyBandResult build() {
            return new FrequencyBandResult(this);
        }
    }
}
