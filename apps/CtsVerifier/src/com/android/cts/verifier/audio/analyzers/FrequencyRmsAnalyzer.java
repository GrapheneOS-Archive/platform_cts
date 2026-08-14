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

import com.android.cts.verifier.audio.base.AudioDataConsumer;

/**
 * FrequencyRmsAnalyzer accumulates RMS values using exponential moving average. The expected value
 * and tolerance are specified in dB, but the smoothing is done in linear domain.
 */
public class FrequencyRmsAnalyzer implements AudioDataConsumer {
    private double mRms;
    private double mRmsMax;
    private double mRmsLatest;
    private double mRmsExpectedDb;
    private double mRmsToleranceDb;
    private double mRmsSmoothingParam;

    public FrequencyRmsAnalyzer(double rmsExpectedDb, double rmsToleranceDb) {
        this(rmsExpectedDb, rmsToleranceDb, 0.9);
    }

    public FrequencyRmsAnalyzer(
            double rmsExpectedDb, double rmsToleranceDb, double rmsSmoothingParam) {
        mRmsExpectedDb = rmsExpectedDb;
        mRmsToleranceDb = rmsToleranceDb;
        mRmsSmoothingParam = rmsSmoothingParam;
    }

    public void reset() {
        mRms = 0;
        mRmsMax = 0;
        mRmsLatest = 0;
    }

    @Override
    public void onDataReady(double[] data) {
        double rmsTempSum = 0;
        for (int i = 0; i < data.length; i++) {
            rmsTempSum += data[i] * data[i];
        }
        double rms = Math.sqrt(rmsTempSum / data.length);
        mRmsLatest = rms;
        mRms = mRmsLatest * mRmsSmoothingParam + mRms * (1 - mRmsSmoothingParam);
        if (mRms > mRmsMax) {
            mRmsMax = mRms;
        }
    }

    public double getRmsDb() {
        return rmsToDb(mRms);
    }

    public double getRmsMaxDb() {
        return rmsToDb(mRmsMax);
    }

    public double getRmsLatestDb() {
        return rmsToDb(mRmsLatest);
    }

    public boolean isPassed() {
        return Math.abs(rmsToDb(mRmsMax) - mRmsExpectedDb) <= mRmsToleranceDb;
    }

    private double rmsToDb(double rms) {
        return 20 * Math.log10(rms);
    }
}
