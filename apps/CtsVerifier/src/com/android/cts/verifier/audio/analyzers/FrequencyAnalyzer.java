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

import com.android.cts.verifier.audio.wavelib.DspBufferComplex;
import com.android.cts.verifier.audio.wavelib.DspBufferDouble;
import com.android.cts.verifier.audio.wavelib.DspBufferMath;
import com.android.cts.verifier.audio.wavelib.DspFftServer;
import com.android.cts.verifier.audio.wavelib.DspWindow;

import java.util.Arrays;


/**
 * FrequencyAnalyzer provides methods for analyzing frequency spectra of audio signals using FFT.
 */
public class FrequencyAnalyzer {
    private static final double SINE_CREST_FACTOR = Math.sqrt(2.0);

    private double mWhiteNoiseCrestFactor;
    private DspFftServer mFftServer;
    private DspWindow mWindow;
    private int mWindowSize;
    private double mIncoherent;
    private double mWindowSum;
    private DspBufferComplex mFftResult;

    private FrequencyAnalyzer(DspFftServer fftServer, DspWindow window, double whiteNoiseCrestFactor) {
        // Window function
        mWindow = window;
        mWindowSize = window.mBuffer.getSize();
        // Incoherent gain and crest factor
        mIncoherent = Arrays.stream(mWindow.mBuffer.mData).map(x -> x * x).sum();
        if (mIncoherent == 0.0) {
            // If the window function is all zeros, set the incoherent gain to 1.0.
            mIncoherent = 1.0;
        }
        mWindowSum = Arrays.stream(mWindow.mBuffer.mData).sum();
        mWhiteNoiseCrestFactor = whiteNoiseCrestFactor;
        // FFT server
        mFftServer = fftServer;
        mFftResult = new DspBufferComplex(mWindowSize);
    }

    public static class Builder {
        private int mWindowType = DspWindow.WINDOW_HANNING;
        private int mWindowSize = 4096;
        private int mOverlap = mWindowSize / 2;
        private double mWhiteNoiseCrestFactor = 4.0;

        public Builder setWindowType(int windowType) {
            mWindowType = windowType;
            return this;
        }

        public Builder setWindowSize(int windowSize) {
            mWindowSize = windowSize;
            mOverlap = windowSize / 2; // Default overlap is half the window size.
            return this;
        }

        public Builder setOverlap(int overlap) {
            if (overlap >= mWindowSize) {
                throw new IllegalArgumentException("Overlap must be less than window size.");
            }
            if (overlap <= 0) {
                throw new IllegalArgumentException("Overlap must be positive.");
            }
            mOverlap = overlap;
            return this;
        }

        public Builder setWhiteNoiseCrestFactor(double whiteNoiseCrestFactor) {
            mWhiteNoiseCrestFactor = whiteNoiseCrestFactor;
            return this;
        }

        public FrequencyAnalyzer build() {
            return new FrequencyAnalyzer(new DspFftServer(mWindowSize),
                    new DspWindow(mWindowType, mWindowSize, mOverlap),
                    mWhiteNoiseCrestFactor);
        }
    }

    public double[] computeSinePeakSpectrum(DspBufferDouble data) {
        DspBufferMath.set(mFftResult, data); // all imaginary parts are zero
        DspBufferMath.mult(mFftResult, mFftResult, mWindow.mBuffer);
        mFftServer.fft(mFftResult, 1);
        double[] magnitude = computeSineAmplitudePeak(mFftResult);
        return magnitude;
    }

    public double[] computeWhiteNoisePeakSpectrum(DspBufferDouble data) {
        DspBufferMath.set(mFftResult, data); // all imaginary parts are zero
        DspBufferMath.mult(mFftResult, mFftResult, mWindow.mBuffer);
        mFftServer.fft(mFftResult, 1);
        double[] magnitude = estimateWhiteNoisePeak(mFftResult);
        return magnitude;
    }


    ///////////////////////////////////////////////////////////////////////////////////////////////
    // White Noise Analysis
    //////////////////////////////////////////////////////////////////////////////////////////////
    private double[] estimateWhiteNoisePeak(DspBufferComplex complex) {
        double[] magnitudes = estimateWhiteNoiseRMS(complex);
        for (int i = 0; i < magnitudes.length; i++) {
            magnitudes[i] = mWhiteNoiseCrestFactor * magnitudes[i];
        }
        return magnitudes;
    }

    private double[] estimateWhiteNoiseRMS(DspBufferComplex complex) {
        int windowSize = mWindow.mBuffer.mData.length;
        double[] result = new double[windowSize / 2];
        for (int i = 0; i < windowSize / 2; i++) {
            result[i] = Math.sqrt(complex.mReal[i] * complex.mReal[i] +
                    complex.mImag[i] * complex.mImag[i]);
        }

        for (int i = 0; i < windowSize / 2; i++) {
            // Converts the magnitude spectrum to an estimate of the white noise RMS.
            // This involves two transformations:
            // 1. Magnitude spectrum to Power Spectral Density (PSD):
            //    PSD[i] = 2 * magnitudes[i]^2 / (incoherent * sampling rate)
            //    Ref: https://holometer.fnal.gov/GH_FFT.pdf
            // 2. PSD to White Noise RMS:
            //    White noise RMS = sqrt(PSD[i] * (sampling rate / 2))
            // Combining these yields: White noise RMS = magnitudes[i] / sqrt(incoherent)
            result[i] = result[i] / Math.sqrt(mIncoherent);
        }

        return result;
    }

    ///////////////////////////////////////////////////////////////////////////////////////////////
    // Sine Wave Analysis
    //////////////////////////////////////////////////////////////////////////////////////////////
    private double[] computeSineAmplitudePeak(DspBufferComplex fftResult) {
        double magnitudes[] = computeSineMagnitudeSpectrum(fftResult);
        for (int i = 0; i < magnitudes.length; i++) {
            magnitudes[i] = SINE_CREST_FACTOR * magnitudes[i];
        }
        return magnitudes;
    }

    private double[] computeSineMagnitudeSpectrum(DspBufferComplex fftResult) {
        int windowSize = mWindow.mBuffer.getSize();
        double[] halfMagnitude = new double[windowSize / 2];
        // The `sqrt(2.0)` factor is used to convert the magnitude of the single-sided
        // spectrum (which represents half the total amplitude of a real sine wave)
        // The sum of window weights compensates for the amplitude reduction caused by
        // the window function.
        // For details on FFT scaling, see:
        // https://holometer.fnal.gov/GH_FFT.pdf
        double scale = mWindowSum != 0 ? Math.sqrt(2.0) / mWindowSum : 0.0;
        for (int i = 0; i < windowSize / 2; i++) {
            halfMagnitude[i] = scale * Math.sqrt(fftResult.mReal[i] * fftResult.mReal[i] +
                    fftResult.mImag[i] * fftResult.mImag[i]);
        }
        return halfMagnitude;
    }
}
