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

import com.android.cts.verifier.audio.AudioBandSpecs;
import com.android.cts.verifier.audio.analyzers.metric.SingleMetric;
import com.android.cts.verifier.audio.wavelib.VectorAverage;

/**
 * FrequencyBandAnalyzer performs analysis on a frequency spectrum. In each band, it checks if the
 * average level satisfies the level metric and if the number of in bound points is above the
 * threshold.
 */
public class FrequencyBandAnalyzer {
    private int mSamplingRate;
    private double mMinFractionPointsInBand;
    private AudioBandSpecs[] mBandSpecs;
    private SingleMetric<Double> mLevelMetric;
    private int mAnchorBand = -1;

    private FrequencyBandAnalyzer(
            int samplingRate,
            double minFractionPointsInBand,
            AudioBandSpecs[] bandSpecs,
            SingleMetric<Double> levelMetric,
            int anchorBand) {
        mSamplingRate = samplingRate;
        mMinFractionPointsInBand = minFractionPointsInBand;
        mBandSpecs = bandSpecs;
        mLevelMetric = levelMetric;
        mAnchorBand = anchorBand;
    }

    public static class Builder {
        private int mSamplingRate;
        private AudioBandSpecs[] mBandSpecs;
        private double mMinFractionPointsInBand = 0.5;
        private int mAnchorBand = -1;
        private SingleMetric<Double> mLevelMetric;

        public Builder(int samplingRate, AudioBandSpecs[] bandSpecs) {
            mBandSpecs = bandSpecs;
            mSamplingRate = samplingRate;
        }

        public Builder setMinFractionPointsInBand(double minFractionPointsInBand) {
            mMinFractionPointsInBand = minFractionPointsInBand;
            return this;
        }

        public Builder setLevelMetric(SingleMetric<Double> levelMetric) {
            mLevelMetric = levelMetric;
            return this;
        }

        public Builder setAnchorBand(int anchorBand) {
            mAnchorBand = anchorBand;
            return this;
        }

        public FrequencyBandAnalyzer build() {
            return new FrequencyBandAnalyzer(
                    mSamplingRate,
                    mMinFractionPointsInBand,
                    mBandSpecs,
                    mLevelMetric,
                    mAnchorBand);
        }
    }


    public FrequencyBandResult.Builder analyze(
            VectorAverage averageVector, VectorAverage refAverageVector) {
        double[] values = new double[averageVector.getSize()];
        double[] refValues = new double[refAverageVector.getSize()];
        if (averageVector.getSize() != refAverageVector.getSize()) {
            throw new IllegalArgumentException(
                    "Average vectors must have the same size. "
                            + "Average vector size: "
                            + averageVector.getSize()
                            + " Ref average vector size: "
                            + refAverageVector.getSize());
        }
        averageVector.getData(values, false);
        refAverageVector.getData(refValues, false);
        for (int i = 0; i < averageVector.getSize(); i++) {
            double value = 20 * Math.log10(values[i]);
            double refValue = 20 * Math.log10(refValues[i]);
            values[i] = value - refValue;
        }
        return analyze(values);
    }

    public FrequencyBandResult.Builder analyze(VectorAverage freqAverage) {
        double[] values = new double[freqAverage.getSize()];
        freqAverage.getData(values, false);
        for (int i = 0; i < values.length; i++) {
            values[i] = 20 * Math.log10(values[i]);
        }
        return analyze(values);
    }

    private FrequencyBandResult.Builder analyze(double[] valuesDb) {
        FrequencyBandResult.Builder builder = new FrequencyBandResult.Builder(mBandSpecs.length);
        builder.mValuesLog = valuesDb;
        processSpectrum(builder);
        testAll(builder);
        return builder;
    }

    private void processSpectrum(FrequencyBandResult.Builder builder) {
        int points = builder.mValuesLog != null ? builder.mValuesLog.length : 0;
        if (points == 0 || mBandSpecs == null || mBandSpecs.length == 0) {
            return;
        }
        int windowSize = points * 2;
        int bandCount = mBandSpecs.length;
        int currentBand = 0;
        for (int i = 0; i < points; i++) {
            double freq = (double) mSamplingRate * i / (double) windowSize;
            if (freq > mBandSpecs[currentBand].getFreqStop()) {
                currentBand++;
                if (currentBand >= bandCount) {
                    break;
                }
            }

            if (freq >= mBandSpecs[currentBand].getFreqStart()) {
                builder.mAverageEnergyPerBand[currentBand] += builder.mValuesLog[i];
                builder.mPointsPerBand[currentBand]++;
            }
        }

        for (int b = 0; b < bandCount; b++) {
            if (builder.mPointsPerBand[b] > 0) {
                builder.mAverageEnergyPerBand[b] =
                        builder.mAverageEnergyPerBand[b] / builder.mPointsPerBand[b];
            }
        }

        // set offset relative to anchor band level
        double offset =
                (mAnchorBand > -1 && mAnchorBand < bandCount)
                        ? builder.mAverageEnergyPerBand[mAnchorBand]
                        : 0;
        for (int b = 0; b < bandCount; b++) {
            mBandSpecs[b].setOffset(offset);
        }

        // test points in band
        currentBand = 0;
        for (int i = 0; i < points; i++) {
            double freq = (double) mSamplingRate * i / (double) windowSize;
            if (freq > mBandSpecs[currentBand].getFreqStop()) {
                currentBand++;
                if (currentBand >= bandCount) {
                    break;
                }
            }

            if (freq >= mBandSpecs[currentBand].getFreqStart()) {
                double value = builder.mValuesLog[i];
                if (mBandSpecs[currentBand].isInBounds(freq, value)) {
                    builder.mInBoundPointsPerBand[currentBand]++;
                }
            }
        }
    }

    private boolean testLevel(FrequencyBandResult.Builder builder) {
        if (mLevelMetric != null
                && mAnchorBand >= 0
                && mAnchorBand < builder.mBandCount) {
            builder.setHasLevelTest(true);
            builder.setAnchorBand(mAnchorBand);
            builder.setLevelPassed(mLevelMetric.evaluate(builder.mAverageEnergyPerBand[mAnchorBand]));
        } else {
            builder.setHasLevelTest(false);
            builder.setLevelPassed(true);
        }
        return builder.getLevelPassed();
    }

    private boolean testInBand(FrequencyBandResult.Builder builder, int b) {
        if (b >= 0 && b < builder.mBandCount && builder.mPointsPerBand[b] > 0) {
            double fraction = (double) builder.mInBoundPointsPerBand[b] / builder.mPointsPerBand[b];
            builder.mInBandPassed[b] = fraction > mMinFractionPointsInBand;
        } else {
            builder.mInBandPassed[b] = false;
        }
        return builder.mInBandPassed[b];
    }

    private void testAll(FrequencyBandResult.Builder builder) {
        boolean levelPass = testLevel(builder);
        boolean allInBandPass = true;
        for (int b = 0; b < builder.mBandCount; b++) {
            if (!testInBand(builder, b)) {
                allInBandPass = false;
            }
        }
        builder.setAllPassed(levelPass && allInBandPass);
    }
}
