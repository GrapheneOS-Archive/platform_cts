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
import com.android.cts.verifier.audio.analyzers.FrequencyAnalyzer;
import com.android.cts.verifier.audio.analyzers.FrequencyBandAnalyzer;
import com.android.cts.verifier.audio.analyzers.FrequencyBandResult;
import com.android.cts.verifier.audio.analyzers.metric.SingleMetric;
import com.android.cts.verifier.audio.base.AudioDataConsumer;
import com.android.cts.verifier.audio.wavelib.DspBufferDouble;
import com.android.cts.verifier.audio.wavelib.VectorAverage;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.SkipReason;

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
    private static final int TEST_BASE = 0;
    private static final int TEST_LEFT = 1;
    private static final int TEST_RIGHT = 2;
    private static final String TEST_BASE_LABEL = "base";
    private static final String TEST_LEFT_LABEL = "left";
    private static final String TEST_RIGHT_LABEL = "right";

    final OnBtnClickListener mBtnClickListener = new OnBtnClickListener();

    Button mTestButton;                 //user to start test
    TextView mResultText;
    TextView mUsbStatusText;
    ProgressBar mProgressBar;

    private final int mBlockSizeSamples = 1024;
    private final int mSamplingRate = 48000;
    private final int mSelectedRecordSource = MediaRecorder.AudioSource.VOICE_RECOGNITION;
    SoundPlayerObject mSPlayer;
    private SoundRecorderObject mSRecorder;

    private DspBufferDouble mData;
    private FrequencyAnalyzer mFrequencyAnalyzer;
    private FrequencyBandAnalyzer mBandAnalyzer;
    private FrequencyBandAnalyzer mBaseBandAnalyzer;
    private VectorAverage mFreqAverageMain = new VectorAverage();

    private VectorAverage mFreqAverageBase = new VectorAverage();
    private VectorAverage mFreqAverageLeft = new VectorAverage();
    private VectorAverage mFreqAverageRight = new VectorAverage();

    private int mCurrentTest = -1;
    int mBands = 4;
    private FrequencyBandResult mResultsBase;
    private FrequencyBandResult mResultsLeft;
    private FrequencyBandResult mResultsRight;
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
                new SoundRecorderObjectBuilder()
                        .setSamplingRate(mSamplingRate)
                        .setBlockSize(mBlockSizeSamples)
                        .setSelectedRecordSource(mSelectedRecordSource)
                        .registerConsumer(
                                new AudioDataConsumer() {
                                    @Override
                                    public void onDataReady(double[] data) {
                                        System.arraycopy(data, 0, mData.mData, 0, mBlockSizeSamples);
                                        mWaveWriter.onDataReady(data);
                                        double[] halfMagnitude =
                                                mFrequencyAnalyzer.computeWhiteNoisePeakSpectrum(mData);
                                        mFreqAverageMain.setData(halfMagnitude, false); //average all of them!

                                        switch(mCurrentTest) {
                                            case TEST_BASE -> {
                                                mFreqAverageBase.setData(halfMagnitude, false);
                                            }
                                            case TEST_LEFT -> {
                                                mFreqAverageLeft.setData(halfMagnitude, false);
                                            }
                                            case TEST_RIGHT -> {
                                                mFreqAverageRight.setData(halfMagnitude, false);
                                            }
                                        }
                                    }
                                })
                        .build();

        //Init FFT stuff
        mData = new DspBufferDouble(mBlockSizeSamples);
        mFrequencyAnalyzer = new FrequencyAnalyzer.Builder().setWindowSize(mBlockSizeSamples).build();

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

        mBandAnalyzer =
                new FrequencyBandAnalyzer.Builder(mSamplingRate, bandSpecsArray)
                        .setMinFractionPointsInBand(MIN_FRACTION_POINTS_IN_BAND)
                        .setLevelMetric(
                                new SingleMetric<>(
                                        SingleMetric.Operator.GREATER_THAN_OR_EQUAL,
                                        MIN_ENERGY_BAND_1))
                        .setAnchorBand(1)
                        .build();
        mBaseBandAnalyzer =
                new FrequencyBandAnalyzer.Builder(mSamplingRate, baseBandSpecsArray)
                        .setMinFractionPointsInBand(MIN_FRACTION_POINTS_IN_BAND)
                        .setLevelMetric(
                                new SingleMetric<>(
                                        SingleMetric.Operator.LESS_THAN_OR_EQUAL,
                                        MAX_ENERGY_BAND_1_BASE))
                        .setAnchorBand(1)
                        .build();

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
            mCurrentTest = TEST_BASE;
            mSPlayer.setBalance(0.5f);
            mFreqAverageBase.reset();
            play();

            setMaxLevel();
            sendMessage("Testing Left Capture");
            mCurrentTest = TEST_LEFT;
            mFreqAverageLeft.reset();
            mSPlayer.setBalance(0.0f);
            play();

            sendMessage("Testing Right Capture");
            mCurrentTest = TEST_RIGHT;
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
            if (isSaveWaveFile()) {
                mWaveWriter.create(
                        getArtifactDir(getTestInfo()),
                        getSubTestName(mCurrentTest),
                        mSamplingRate);
            }
            mSRecorder.startRecording();
            mSPlayer.play(true);

            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            mSPlayer.play(false);
            mSRecorder.stopRecording();
            mWaveWriter.close();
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

    private void updateTestState() {
        if (!mSupportsUsbMic) {
            markAsSkipped(SkipReason.USB_MIC_UNSUPPORTED);
            return;
        }

        if (hasRun()) {
            boolean pass = mResultsLeft.isAllPassed() && mResultsRight.isAllPassed() && mResultsBase.isAllPassed();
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
        // Base test
        var baseResultBuilder = mBaseBandAnalyzer.analyze(mFreqAverageBase);
        baseResultBuilder.setTestId(TEST_BASE);
        baseResultBuilder.setLabel(TEST_BASE_LABEL);
        mResultsBase = baseResultBuilder.build();
        appendResultsToScreen(mResultsBase.toString());
        // Left test
        var leftResultBuilder = mBandAnalyzer.analyze(mFreqAverageLeft);
        leftResultBuilder.setTestId(TEST_LEFT);
        leftResultBuilder.setLabel(TEST_LEFT_LABEL);
        mResultsLeft = leftResultBuilder.build();
        appendResultsToScreen(mResultsLeft.toString());
        // Right test
        var rightResultBuilder = mBandAnalyzer.analyze(mFreqAverageRight);
        rightResultBuilder.setTestId(TEST_RIGHT);
        rightResultBuilder.setLabel(TEST_RIGHT_LABEL);
        mResultsRight = rightResultBuilder.build();
        appendResultsToScreen(mResultsRight.toString());
        if (mResultsLeft.isAllPassed() && mResultsRight.isAllPassed() && mResultsBase.isAllPassed()) {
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

    private String getSubTestName(int testId) {
        switch (testId) {
            case TEST_BASE -> {
                return "background";
            }
            case TEST_LEFT -> {
                return "left";
            }
            case TEST_RIGHT -> {
                return "right";
            }
            default -> {
                return "undefined";
            }
        }
    }
}
