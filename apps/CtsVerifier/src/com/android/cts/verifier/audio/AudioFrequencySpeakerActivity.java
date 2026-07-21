/*
 * Copyright (C) 2015 The Android Open Source Project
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

package com.android.cts.verifier.audio;

import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Message;
import android.util.Log;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.wavelib.DspBufferComplex;
import com.android.cts.verifier.audio.wavelib.DspBufferDouble;
import com.android.cts.verifier.audio.wavelib.DspBufferMath;
import com.android.cts.verifier.audio.wavelib.DspFftServer;
import com.android.cts.verifier.audio.wavelib.DspWindow;
import com.android.cts.verifier.audio.wavelib.VectorAverage;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.SkipReason;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.FrequencyBand;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.FrequencyPath;

/**
 * Tests Audio Device roundtrip latency by using a loopback plug.
 */
public class AudioFrequencySpeakerActivity extends AudioFrequencyActivity {
    private static final String TAG = "AudioFrequencySpeakerActivity";

    static final int TEST_STARTED = 900;
    static final int TEST_ENDED = 901;
    static final int TEST_MESSAGE = 902;
    static final double MIN_ENERGY_BAND_1 = -50.0;          //dB Full Scale
    static final double MAX_ENERGY_BAND_1_BASE = -60.0;     //dB Full Scale
    static final double MIN_FRACTION_POINTS_IN_BAND = 0.3;

    final OnBtnClickListener mBtnClickListener = new OnBtnClickListener();

    Button mTestButton;                 //user to start test
    TextView mResultText;
    TextView mUsbStatusText;
    ProgressBar mProgressBar;

    private short[] mAudioShortArray2;

    private final int mBlockSizeSamples = 1024;
    private final int mSamplingRate = 48000;
    private final int mSelectedRecordSource = MediaRecorder.AudioSource.VOICE_RECOGNITION;
    SoundPlayerObject mSPlayer;
    private SoundRecorderObject mSRecorder;

    private DspBufferComplex mC;
    private DspBufferDouble mData;

    private DspWindow mWindow;
    private DspFftServer mFftServer;
    private VectorAverage mFreqAverageMain = new VectorAverage();

    private VectorAverage mFreqAverageBase = new VectorAverage();
    private VectorAverage mFreqAverageLeft = new VectorAverage();
    private VectorAverage mFreqAverageRight = new VectorAverage();

    private int mCurrentTest = -1;
    int mBands = 4;
    private Results mResultsBase;
    private Results mResultsLeft;
    private Results mResultsRight;
    AudioBandSpecs[] bandSpecsArray = new AudioBandSpecs[mBands];
    AudioBandSpecs[] baseBandSpecsArray = new AudioBandSpecs[mBands];

    private class OnBtnClickListener implements OnClickListener {
        @Override
        public void onClick(View v) {
            int id = v.getId();
            if (id == R.id.audio_frequency_speaker_test_btn) {
                setMaxLevel();
                testMaxLevel();
                startAudioTest();
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.audio_frequency_speaker_activity);

        mTestButton = (Button)findViewById(R.id.audio_frequency_speaker_test_btn);
        mTestButton.setOnClickListener(mBtnClickListener);
        mResultText = (TextView)findViewById(R.id.audio_frequency_speaker_results_text);
        mUsbStatusText = (TextView)findViewById(R.id.audio_frequency_speaker_usb_status);
        mProgressBar = (ProgressBar)findViewById(R.id.audio_frequency_speaker_progress_bar);
        showWait(false);
        enableLayout(R.id.audio_frequency_speaker_layout,false);         //disabled all content

        mSPlayer = new SoundPlayerObject();
        mSPlayer.setSoundWithResId(mContext, R.raw.stereo_mono_white_noise_48);
        mSPlayer.setBalance(0.5f);
        mSRecorder =
                new SoundRecorderObject(mSamplingRate, mBlockSizeSamples, mSelectedRecordSource) {
                    @Override
                    public void periodicNotification(AudioRecord recorder) {

                        int samplesAvailable = mPipe.availableToRead();
                        int samplesNeeded = mBlockSizeSamples;
                        if (samplesAvailable >= samplesNeeded) {
                            mPipe.read(mAudioShortArray2, 0, samplesNeeded);

                            //compute stuff.
                            double maxval = Math.pow(2, 15);
                            double sum = 0;
                            double maxabs = 0;
                            int i;
                            int index = 0;

                            for (i = 0; i < samplesNeeded; i++) {
                                double value = mAudioShortArray2[i] / maxval;
                                double valueabs = Math.abs(value);

                                if (valueabs > maxabs) {
                                    maxabs = valueabs;
                                }

                                sum += value * value;
                                //fft stuff
                                if (index < mBlockSizeSamples) {
                                    mData.mData[index] = value;
                                }
                                index++;
                            }

                            //for the current frame, compute FFT and send to the viewer.

                            //apply window and pack as complex for now.
                            DspBufferMath.mult(mData, mData, mWindow.mBuffer);
                            DspBufferMath.set(mC, mData);
                            mFftServer.fft(mC, 1);

                            double[] halfMagnitude = estimateWhiteNoisePeak(mC, mWindow, mSamplingRate);

                            mFreqAverageMain.setData(halfMagnitude, false); //average all of them!

                            switch(mCurrentTest) {
                                case 0:
                                    mFreqAverageBase.setData(halfMagnitude, false);
                                    break;
                                case 1:
                                    mFreqAverageLeft.setData(halfMagnitude, false);
                                    break;
                                case 2:
                                    mFreqAverageRight.setData(halfMagnitude, false);
                                    break;
                            }
                        }
                    }
                };

        //Init FFT stuff
        mAudioShortArray2 = new short[mBlockSizeSamples*2];
        mData = new DspBufferDouble(mBlockSizeSamples);
        mC = new DspBufferComplex(mBlockSizeSamples);
        mFftServer = new DspFftServer(mBlockSizeSamples);

        int overlap = mBlockSizeSamples / 2;

        mWindow = new DspWindow(DspWindow.WINDOW_HANNING, mBlockSizeSamples, overlap);

        setPassFailButtonClickListeners();
        setInfoResources(R.string.audio_frequency_speaker_test,
                R.string.audio_frequency_speaker_info, -1);

        //Init bands for Left/Right test
        bandSpecsArray[0] = new AudioBandSpecs(
                50, 500,        /* frequency start,stop */
                4.0, -50,     /* start top,bottom value */
                4.0, -4.0       /* stop top,bottom value */);

        bandSpecsArray[1] = new AudioBandSpecs(
                500,4000,       /* frequency start,stop */
                4.0, -4.0,      /* start top,bottom value */
                4.0, -4.0        /* stop top,bottom value */);

        bandSpecsArray[2] = new AudioBandSpecs(
                4000, 12000,    /* frequency start,stop */
                4.0, -4.0,      /* start top,bottom value */
                10.0, -10.0       /* stop top,bottom value */);

        bandSpecsArray[3] = new AudioBandSpecs(
                12000, 20000,   /* frequency start,stop */
                10.0, -10.0,      /* start top,bottom value */
                10.0, -40.0      /* stop top,bottom value */);

        //Init base bands for silence
        baseBandSpecsArray[0] = new AudioBandSpecs(
                50, 500,        /* frequency start,stop */
                40.0, -50.0,     /* start top,bottom value */
                5.0, -50.0       /* stop top,bottom value */);

        baseBandSpecsArray[1] = new AudioBandSpecs(
                500,4000,       /* frequency start,stop */
                5.0, -50.0,      /* start top,bottom value */
                5.0, -50.0        /* stop top,bottom value */);

        baseBandSpecsArray[2] = new AudioBandSpecs(
                4000, 12000,    /* frequency start,stop */
                5.0, -50.0,      /* start top,bottom value */
                5.0, -50.0       /* stop top,bottom value */);

        baseBandSpecsArray[3] = new AudioBandSpecs(
                12000, 20000,   /* frequency start,stop */
                5.0, -50.0,      /* start top,bottom value */
                5.0, -50.0      /* stop top,bottom value */);

        updateTestState();
        if (mSupportsUsbMic) {
            Log.i(TAG, "Device supports USB reference microphone.");
            showSkipDialog(R.string.skip_reason_non_mandatory_test);
        } else {
            Log.i(TAG, "Device lacks support for USB reference microphone.");
            showSkipDialog(R.string.skip_reason_lacks_support_template, "USB Microphone");
        }
    }

    @Override
    protected void updateConnectStatus() {
        if (!mSupportsUsbMic) {
            enableTestUI(false);
            mUsbStatusText.setText("");
            return;
        }

        boolean hasUsbMic = getUsbMic() != null;

        enableTestUI(hasUsbMic);

        if (hasUsbMic) {
            mUsbStatusText.setText(getString(R.string.audio_frequency_speaker_mic_ready_text));
        } else {
            mUsbStatusText.setText(getString(R.string.audio_frequency_ref_mic_connect));
        }
    }

    //
    // Overrides
    //
    void enableTestUI(boolean enable) {
        enableLayout(R.id.audio_frequency_speaker_layout, enable);
    }

    /**
     * show active progress bar
     */
    private void showWait(boolean show) {
        if (show) {
            mProgressBar.setVisibility(View.VISIBLE);
        } else {
            mProgressBar.setVisibility(View.INVISIBLE);
        }
    }

    /**
     *  Start the loopback audio test
     */
    private void startAudioTest() {
        if (mTestThread != null && !mTestThread.isAlive()) {
            mTestThread = null; //kill it.
        }

        if (mTestThread == null) {
            Log.v(TAG,"Executing test Thread");
            mTestThread = new Thread(mPlayRunnable);
            resetTestStatus();
            if (!mSPlayer.isAlive())
                mSPlayer.start();
            mTestThread.start();
        } else {
            Log.v(TAG,"test Thread already running.");
        }
    }

    Thread mTestThread;
    Runnable mPlayRunnable = new Runnable() {
        public void run() {
            Message msg = Message.obtain();
            msg.what = TEST_STARTED;
            mMessageHandler.sendMessage(msg);

            setMinLevel();
            sendMessage("Testing Background Environment");
            mCurrentTest = 0;
            mSPlayer.setBalance(0.5f);
            mFreqAverageBase.reset();
            play();

            setMaxLevel();
            sendMessage("Testing Left Capture");
            mCurrentTest = 1;
            mFreqAverageLeft.reset();
            mSPlayer.setBalance(0.0f);
            play();

            sendMessage("Testing Right Capture");
            mCurrentTest = 2;
            mFreqAverageRight.reset();
            mSPlayer.setBalance(1.0f);
            play();

            mCurrentTest = -1;
            sendMessage("Testing Completed");

            Message msg2 = Message.obtain();
            msg2.what = TEST_ENDED;
            mMessageHandler.sendMessage(msg2);
        }

        private void play() {
            mSRecorder.startRecording();
            mSPlayer.play(true);

            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            mSPlayer.play(false);
            mSRecorder.stopRecording();
        }

        private void sendMessage(String str) {
            Message msg = Message.obtain();
            msg.what = TEST_MESSAGE;
            msg.obj = str;
            mMessageHandler.sendMessage(msg);
        }
    };

    private Handler mMessageHandler = new Handler() {
        public void handleMessage(Message msg) {
            super.handleMessage(msg);
            switch (msg.what) {
            case TEST_STARTED:
                showWait(true);
                resetTestStatus();
                break;
            case TEST_ENDED:
                showWait(false);
                computeResults();
                break;
            case TEST_MESSAGE:
                String str = (String)msg.obj;
                if (str != null) {
                    mResultText.setText(str);
                }
                break;
            default:
                Log.e(TAG, String.format("Unknown message: %d", msg.what));
            }
        }
    };

    private class Results {
        private String mLabel;
        public double[] mValuesLog;
        int[] mPointsPerBand = new int[mBands];
        double[] mAverageEnergyPerBand = new double[mBands];
        int[] mInBoundPointsPerBand = new int[mBands];
        public boolean mIsBaseMeasurement = false;
        Results(String label) {
            mLabel = label;
        }

        //append results
        public String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Channel %s\n", mLabel));
            sb.append("Level in Band 1 : " + (testLevel() ? "OK" :"Not Optimal") +
                    (mIsBaseMeasurement ? " (Base Meas.)" : "") + "\n");
            for (int b = 0; b < mBands; b++) {
                double percent = 0;
                if (mPointsPerBand[b] > 0) {
                    percent = 100.0 * (double)mInBoundPointsPerBand[b] / mPointsPerBand[b];
                }
                sb.append(String.format(
                        " Band %d: Av. Level: %.1f dB InBand: %d/%d (%.1f%%) %s\n",
                        b, mAverageEnergyPerBand[b],
                        mInBoundPointsPerBand[b],
                        mPointsPerBand[b],
                        percent,
                        (testInBand(b) ? "OK" : "Not Optimal")));
            }
            return sb.toString();
        }

        public boolean testLevel() {
            if (mIsBaseMeasurement && mAverageEnergyPerBand[1] <= MAX_ENERGY_BAND_1_BASE) {
                return true;
            } else if (mAverageEnergyPerBand[1] >= MIN_ENERGY_BAND_1) {
                return true;
            }
            return false;
        }

        public boolean testInBand(int b) {
            if (b >= 0 && b < mBands && mPointsPerBand[b] > 0) {
                if ((double)mInBoundPointsPerBand[b] / mPointsPerBand[b] >
                MIN_FRACTION_POINTS_IN_BAND)
                    return true;
            }
            return false;
        }

        public boolean testAll() {
            if (!testLevel()) {
                return false;
            }
            for (int b = 0; b < mBands; b++) {
                if (!testInBand(b)) {
                    return false;
                }
            }
            return true;
        }

        public FrequencyPath toProto() {
            var pathBuilder = FrequencyPath.newBuilder();
            for (int b = 0; b < mBands; b++) {
                pathBuilder.addBands(FrequencyBand.newBuilder()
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
    }

    private void updateTestState() {
        if (!mSupportsUsbMic) {
            markAsSkipped(SkipReason.USB_MIC_UNSUPPORTED);
            return;
        }

        if (hasRun()) {
            boolean pass = mResultsLeft.testAll() && mResultsRight.testAll() && mResultsBase.testAll();
            if (pass) {
                markAsPassed(null);
            } else {
                markAsFailedButNotMandated("The test is non-mandatory (for now)");
            }
        } else {
            resetTestStatus();
        }
    }

    /**
     * compute test results
     */
    private void computeResults() {
        mResultsBase = new Results("base");
        computeResultsForVector(mFreqAverageBase, mResultsBase, true, baseBandSpecsArray);
        mResultsLeft = new Results("left");
        computeResultsForVector(mFreqAverageLeft, mResultsLeft, false, bandSpecsArray);
        mResultsRight = new Results("right");
        computeResultsForVector(mFreqAverageRight, mResultsRight, false, bandSpecsArray);
        if (mResultsLeft.testAll() && mResultsRight.testAll() && mResultsBase.testAll()) {
            //enable button
            String strSuccess = getResources().getString(R.string.audio_general_test_passed);
            appendResultsToScreen(strSuccess);
        } else {
            String strFailed = getResources().getString(R.string.audio_general_test_failed);
            appendResultsToScreen(strFailed + "\n");
            String strWarning = getResources().getString(R.string.audio_general_deficiency_found);
            appendResultsToScreen(strWarning);
        }
        updateTestState();
    }

    private void computeResultsForVector(VectorAverage freqAverage,Results results, boolean isBase,
            AudioBandSpecs[] bandSpecs) {

        results.mIsBaseMeasurement = isBase;
        int points = freqAverage.getSize();
        if (points > 0) {
            //compute vector in db
            double[] values = new double[points];
            freqAverage.getData(values, false);
            results.mValuesLog = new double[points];
            for (int i = 0; i < points; i++) {
                results.mValuesLog[i] = 20 * Math.log10(values[i]);
            }

            int currentBand = 0;
            for (int i = 0; i < points; i++) {
                double freq = (double)mSamplingRate * i / (double)mBlockSizeSamples;
                if (freq > bandSpecs[currentBand].mFreqStop) {
                    currentBand++;
                    if (currentBand >= mBands)
                        break;
                }

                if (freq >= bandSpecs[currentBand].mFreqStart) {
                    results.mAverageEnergyPerBand[currentBand] += results.mValuesLog[i];
                    results.mPointsPerBand[currentBand]++;
                }
            }

            for (int b = 0; b < mBands; b++) {
                if (results.mPointsPerBand[b] > 0) {
                    results.mAverageEnergyPerBand[b] =
                            results.mAverageEnergyPerBand[b] / results.mPointsPerBand[b];
                }
            }

            //set offset relative to band 1 level
            for (int b = 0; b < mBands; b++) {
                bandSpecs[b].setOffset(results.mAverageEnergyPerBand[1]);
            }

            //test points in band.
            currentBand = 0;
            for (int i = 0; i < points; i++) {
                double freq = (double)mSamplingRate * i / (double)mBlockSizeSamples;
                if (freq >  bandSpecs[currentBand].mFreqStop) {
                    currentBand++;
                    if (currentBand >= mBands)
                        break;
                }

                if (freq >= bandSpecs[currentBand].mFreqStart) {
                    double value = results.mValuesLog[i];
                    if (bandSpecs[currentBand].isInBounds(freq, value)) {
                        results.mInBoundPointsPerBand[currentBand]++;
                    }
                }
            }

            appendResultsToScreen(results.toString());
        } else {
            appendResultsToScreen("Failed testing channel " + results.mLabel);
        }
    }

    //append results
    private void appendResultsToScreen(String str) {
        String currentText = mResultText.getText().toString();
        mResultText.setText(currentText + "\n" + str);
    }

    @Override
    public AudioMetricsRecord.MetricsRecordCase getMetricRecordType() {
        return AudioMetricsRecord.MetricsRecordCase.AUDIO_FREQUENCY_SPEAKER;
    }

    @Override
    public boolean hasRun() {
        return mResultsLeft != null && mResultsRight != null && mResultsBase != null;
    }

    @Override
    public void recordAudioMetrics(AudioMetricsRecord.Builder recordBuilder) {
        var builder = CtsVerifierAudioTestCases.AudioFrequencySpeaker.newBuilder()
                .setUserReportedRefMic(mSupportsUsbMic);

        if (mResultsBase != null) {
            builder.setBase(mResultsBase.toProto());
        }
        if (mResultsLeft != null) {
            builder.setLeft(mResultsLeft.toProto());
        }
        if (mResultsRight != null) {
            builder.setRight(mResultsRight.toProto());
        }
        builder.addAllBandSpecs(bandSpecsToProto(bandSpecsArray));
        builder.addAllBaseBandSpecs(bandSpecsToProto(baseBandSpecsArray));

        recordBuilder.setAudioFrequencySpeaker(builder.build());
    }
}
