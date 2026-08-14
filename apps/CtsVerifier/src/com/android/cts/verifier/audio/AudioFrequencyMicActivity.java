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

import android.content.DialogInterface;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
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
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.FrequencyBand;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.FrequencyPath;

/**
 * Tests Audio built in Microphone response using external speakers and USB reference microphone.
 */
public class AudioFrequencyMicActivity extends AudioFrequencyActivity {
    private static final String TAG = "AudioFrequencyMicActivity";

    private static final int TEST_STARTED = 900;
    private static final int TEST_MESSAGE = 903;
    private static final int TEST_ENDED = 904;
    private static final int TEST_ENDED_ERROR = 905;

    private static final double MIN_ENERGY_BAND_1 = -50.0;          //dB Full Scale
    private static final double MAX_ENERGY_BAND_1_BASE = -60.0;     //dB Full Scale
    private static final double MIN_FRACTION_POINTS_IN_BAND = 0.3;
    private static final double MAX_VAL = Math.pow(2, 15);
    private static final double CLIP_LEVEL = (MAX_VAL-10) / MAX_VAL;

    private static final int TEST_NONE = -1;
    private static final int TEST_NOISE = 0;
    private static final int TEST_USB_BACKGROUND = 1;
    private static final int TEST_USB_NOISE = 2;
    private static final int TEST_COUNT = 3;
    private int mCurrentTest = TEST_NONE;
    private boolean mTestsDone[] = new boolean[TEST_COUNT];
    private FrequencyBandResult mResultsBuiltIn;
    private FrequencyBandResult mResultsBase;
    private FrequencyBandResult mResultsUsbNoise;

    private static final int TEST_DURATION_DEFAULT = 2000;
    private static final int TEST_DURATION_NOISE = TEST_DURATION_DEFAULT;
    private static final int TEST_DURATION_USB_BACKGROUND = TEST_DURATION_DEFAULT;
    private static final int TEST_DURATION_USB_NOISE = TEST_DURATION_DEFAULT;

    final OnBtnClickListener mBtnClickListener = new OnBtnClickListener();

    ProgressBar mProgressNoise;
    TextView mResultTestNoise;
    Button mButtonPlayNoise;

    ProgressBar mProgressUsbBackground;
    TextView mResultTestUsbBackground;

    ProgressBar mProgressUsbNoise;
    TextView mResultTestUsbNoise;
    Button mButtonPlayUsbNoise;

    TextView mGlobalResultText;
    TextView mUsbStatusText;

    private final int mBlockSizeSamples = 4096;
    private final int mSamplingRate = 48000;
    private final int mSelectedRecordSource = MediaRecorder.AudioSource.VOICE_RECOGNITION;
    SoundPlayerObject mSPlayer;
    private SoundRecorderObject mSRecorder;
    private AudioDeviceInfo mPrimaryMic;

    private DspBufferDouble mData;

    private FrequencyAnalyzer mFrequencyAnalyzer;
    private FrequencyBandAnalyzer mBandAnalyzer;
    private FrequencyBandAnalyzer mBaseBandAnalyzer;

    private VectorAverage mFreqAverageUsbBackground = new VectorAverage();
    private VectorAverage mFreqAverageNoise = new VectorAverage();
    private VectorAverage mFreqAverageUsbNoise = new VectorAverage();


    int mBands = 4;
    AudioBandSpecs[] bandSpecsArray = new AudioBandSpecs[mBands];
    AudioBandSpecs[] baseBandSpecsArray = new AudioBandSpecs[mBands];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.audio_frequency_mic_activity);

        //Test Noise
        findViewById(R.id.frequency_mic_test_noise_btn).setOnClickListener(mBtnClickListener);
        mProgressNoise = (ProgressBar) findViewById(R.id.frequency_mic_test_noise_progress_bar);
        mResultTestNoise = (TextView) findViewById(R.id.frequency_mic_test_noise_result);
        mButtonPlayNoise = (Button) findViewById(R.id.frequency_mic_play_noise_btn);
        mButtonPlayNoise.setOnClickListener(mBtnClickListener);
        showWait(mProgressNoise, false);

        //USB Background
        findViewById(R.id.frequency_mic_test_usb_background_btn).
                setOnClickListener(mBtnClickListener);
        mProgressUsbBackground = (ProgressBar)
                findViewById(R.id.frequency_mic_test_usb_background_progress_bar);
        mResultTestUsbBackground = (TextView)
                findViewById(R.id.frequency_mic_test_usb_background_result);
        showWait(mProgressUsbBackground, false);

        findViewById(R.id.frequency_mic_test_usb_noise_btn).setOnClickListener(mBtnClickListener);
        mProgressUsbNoise = (ProgressBar)
                findViewById(R.id.frequency_mic_test_usb_noise_progress_bar);
        mResultTestUsbNoise = (TextView) findViewById(R.id.frequency_mic_test_usb_noise_result);
        mButtonPlayUsbNoise = (Button) findViewById(R.id.frequency_mic_play_usb_noise_btn);
        mButtonPlayUsbNoise.setOnClickListener(mBtnClickListener);
        showWait(mProgressUsbNoise, false);

        mGlobalResultText = (TextView) findViewById(R.id.frequency_mic_test_global_result);
        mUsbStatusText = (TextView) findViewById(R.id.audio_frequency_mic_usb_status);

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

                                        switch(mCurrentTest) {
                                            case TEST_NOISE:
                                                mFreqAverageNoise.setData(halfMagnitude, false);
                                                break;
                                            case TEST_USB_BACKGROUND:
                                                mFreqAverageUsbBackground.setData(halfMagnitude, false);
                                                break;
                                            case TEST_USB_NOISE:
                                                mFreqAverageUsbNoise.setData(halfMagnitude, false);
                                                break;
                                        }
                                    }
                                })
                        .build();

        //Init FFT stuff
        mData = new DspBufferDouble(mBlockSizeSamples);
        mFrequencyAnalyzer = new FrequencyAnalyzer.Builder().setWindowSize(mBlockSizeSamples).build();

        setPassFailButtonClickListeners();
        setInfoResources(R.string.audio_frequency_mic_test,
                R.string.frequency_mic_info, -1);

        //Init bands for BuiltIn/Reference test
        bandSpecsArray[0] = new AudioBandSpecs(
                30, 100,        /* frequency start,stop */
                20.0, -20.0,     /* start top,bottom value */
                20.0, -20.0       /* stop top,bottom value */);

        bandSpecsArray[1] = new AudioBandSpecs(
                100, 4000,       /* frequency start,stop */
                6.0, -6.0,      /* start top,bottom value */
                6.0, -6.0        /* stop top,bottom value */);

        bandSpecsArray[2] = new AudioBandSpecs(
                4000, 12000,    /* frequency start,stop */
                30.0, -30.0,      /* start top,bottom value */
                30.0, -30.0       /* stop top,bottom value */);

        bandSpecsArray[3] = new AudioBandSpecs(
                12000, 20000,   /* frequency start,stop */
                30.0, -30.0,      /* start top,bottom value */
                30.0, -30.0      /* stop top,bottom value */);

        //Init base bands for silence
        baseBandSpecsArray[0] = new AudioBandSpecs(
                50, 100,         /* frequency start,stop */
                50.0, -50.0,     /* start top,bottom value */
                20.0, -50.0       /* stop top,bottom value */);

        baseBandSpecsArray[1] = new AudioBandSpecs(
                100, 4000,        /* frequency start,stop */
                6.0, -50.0,      /* start top,bottom value */
                6.0, -50.0        /* stop top,bottom value */);

        baseBandSpecsArray[2] = new AudioBandSpecs(
                4000, 12000,    /* frequency start,stop */
                30.0, -50.0,      /* start top,bottom value */
                30.0, -50.0       /* stop top,bottom value */);

        baseBandSpecsArray[3] = new AudioBandSpecs(
                12000, 20000,   /* frequency start,stop */
                30.0, -50.0,      /* start top,bottom value */
                30.0, -50.0      /* stop top,bottom value */);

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

        enableTestUI(true);

        if (hasUsbMic) {
            mUsbStatusText.setText(getString(R.string.audio_frequency_ref_mic_detected));
        } else {
            mUsbStatusText.setText(getString(R.string.audio_frequency_ref_mic_connect));
        }
    }

    //
    // Overrides
    //
    void enableTestUI(boolean enable) {
        enableLayout(R.id.frequency_mic_layout_test_noise_dut_buttons, enable);
        enableLayout(R.id.frequency_mic_layout_test_noise_src_buttons, enable);

        enableLayout(R.id.frequency_mic_layout_test_usb_background_dut_buttons, enable);

        enableLayout(R.id.frequency_mic_layout_test_usb_noise_dut_buttons, enable);
        enableLayout(R.id.frequency_mic_layout_test_usb_noise_src_buttons, enable);
    }

    private void playerToggleButton(int buttonId) {
        if (playerIsPlaying()) {
            playerStopAll();
        } else {
            playerTransport(true);
            setButtonPlayStatus(buttonId);
        }
    }

    private class OnBtnClickListener implements OnClickListener {
        @Override
        public void onClick(View v) {
            int id = v.getId();
            if (id == R.id.frequency_mic_test_noise_btn) {
                triggerTest(TEST_NOISE);
            } else if (id == R.id.frequency_mic_play_noise_btn) {
                playerToggleButton(id);
            } else if (id == R.id.frequency_mic_test_usb_background_btn) {
                triggerTest(TEST_USB_BACKGROUND);
            } else if (id == R.id.frequency_mic_test_usb_noise_btn) {
                triggerTest(TEST_USB_NOISE);
            } else if (id == R.id.frequency_mic_play_usb_noise_btn) {
                playerToggleButton(id);
            }
        }
    }

    private void setButtonPlayStatus(int playResId) {
        String play = getResources().getText(R.string.frequency_mic_play).toString();
        String stop = getResources().getText(R.string.frequency_mic_stop).toString();

        mButtonPlayNoise.setText(playResId == R.id.frequency_mic_play_noise_btn ? stop : play);
        mButtonPlayUsbNoise.setText(playResId ==
                R.id.frequency_mic_play_usb_noise_btn ? stop : play);
    }

    private void playerTransport(boolean play) {
        mSPlayer.play(play);
    }

    private boolean playerIsPlaying() {
       return mSPlayer.isPlaying();
    }

    private void playerStopAll() {
        if (mSPlayer.isAlive() && mSPlayer.isPlaying()) {
            mSPlayer.play(false);
            setButtonPlayStatus(-1);
        }
    }

    private void showWait(ProgressBar pb, boolean show) {
        if (show) {
            pb.setVisibility(View.VISIBLE);
        } else {
            pb.setVisibility(View.INVISIBLE);
        }
    }

    private void showWait(int testId, boolean show) {
        switch(testId) {
            case TEST_NOISE:
                showWait(mProgressNoise, show);
                break;
            case TEST_USB_BACKGROUND:
                showWait(mProgressUsbBackground, show);
                break;
            case TEST_USB_NOISE:
                showWait(mProgressUsbNoise, show);
                break;
        }
    }

    private String getTestString(int testId) {
        String name = "undefined";
        switch(testId) {
            case TEST_NOISE:
                name = "built_in_noise";
                break;
            case TEST_USB_BACKGROUND:
                name = "usb_background";
                break;
            case TEST_USB_NOISE:
                name = "usb_noise";
                break;
        }
        return name;
    }

    private void showMessage(int testId, String msg) {
        if (msg != null && msg.length() > 0) {
            switch(testId) {
                case TEST_NOISE:
                    mResultTestNoise.setText(msg);
                    break;
                case TEST_USB_BACKGROUND:
                    mResultTestUsbBackground.setText(msg);
                    break;
                case TEST_USB_NOISE:
                    mResultTestUsbNoise.setText(msg);
                    break;
            }
        }
    }

    private void triggerTest(int testId) {
        AudioDeviceInfo builtinDevice = getBuiltInMic();
        if (testId == TEST_NOISE) {
            if (builtinDevice == null) {
                showNoBuiltInMicDialog(
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialogInterface, int i) {
                                startTest(testId, null);
                            }
                        });
            } else {
                startTest(testId, builtinDevice);
            }
        } else {
            if (mPrimaryMic == null) {
                showNoPrimaryMicDialog();
            } else {
                startTest(testId, getUsbMic(mPrimaryMic));
            }
        }
    }

    Thread mTestThread;
    private void startTest(int testId, AudioDeviceInfo mic) {
        if (mTestThread != null && !mTestThread.isAlive()) {
            mTestThread = null; //kill it.
        }

        if (mTestThread == null) {
            Log.v(TAG,"Executing test Thread");
            switch(testId) {
                case TEST_NOISE:
                    mTestThread =
                            new Thread(
                                    new TestRunnable(TEST_NOISE) {
                                        public void run() {
                                            super.run();
                                            sendMessage(
                                                    mTestId,
                                                    TEST_MESSAGE,
                                                    "Testing Primary Microphone: Noise");
                                            mFreqAverageNoise.reset();
                                            mFreqAverageNoise.setCaptureType(
                                                    VectorAverage.CAPTURE_TYPE_MAX);
                                            if (!record(TEST_DURATION_NOISE, mic)) {
                                                mTestsDone[mTestId] = false;
                                                sendMessage(
                                                        mTestId,
                                                        TEST_ENDED_ERROR,
                                                        "Error: " + getErrorMessage());
                                            } else {
                                                mTestsDone[mTestId] = true;
                                                sendMessage(
                                                        mTestId, TEST_ENDED, getEndMessage());
                                            }
                                        }
                                    });
                    break;
                case TEST_USB_BACKGROUND:
                    playerStopAll();
                    mTestThread = new Thread(new TestRunnable(TEST_USB_BACKGROUND) {
                        public void run() {
                            super.run();
                            sendMessage(mTestId, TEST_MESSAGE,
                                    "Testing External USB Reference Microphone: background");
                            mFreqAverageUsbBackground.reset();
                            mFreqAverageUsbBackground.setCaptureType(
                                    VectorAverage.CAPTURE_TYPE_AVERAGE);
                            if (!record(TEST_DURATION_USB_BACKGROUND, mic)) {
                                mTestsDone[mTestId] = false;
                                sendMessage(mTestId, TEST_ENDED_ERROR,
                                        "Error: " + getErrorMessage());
                            } else {
                                mTestsDone[mTestId] = true;
                                sendMessage(mTestId, TEST_ENDED, getEndMessage());
                            }
                        }
                    });
                break;
                case TEST_USB_NOISE:
                    mTestThread = new Thread(new TestRunnable(TEST_USB_NOISE) {
                        public void run() {
                            super.run();
                            sendMessage(mTestId, TEST_MESSAGE, "Testing External USB Reference Microphone: Noise");
                            mFreqAverageUsbNoise.reset();
                            mFreqAverageUsbNoise.setCaptureType(VectorAverage.CAPTURE_TYPE_MAX);
                            if (!record(TEST_DURATION_USB_NOISE, mic)) {
                                mTestsDone[mTestId] = false;
                                sendMessage(mTestId, TEST_ENDED_ERROR,
                                        "Error: " + getErrorMessage());
                            } else {
                                mTestsDone[mTestId] = true;
                                sendMessage(mTestId, TEST_ENDED, getEndMessage());
                            }
                        }
                    });
                break;
            }
            mTestThread.start();
        } else {
            Log.v(TAG,"test Thread already running.");
        }
    }
    public class TestRunnable implements Runnable {
        public int mTestId;
        private String mErrorMessage;

        TestRunnable(int testId) {
            Log.v(TAG,"New TestRunnable");
            mTestId = testId;
        }
        public void run() {
            mCurrentTest = mTestId;
            sendMessage(mTestId, TEST_STARTED,"");
        };

        public String getErrorMessage() {
            return mErrorMessage;
        }

        public boolean record(int durationMs, AudioDeviceInfo mic) {
            if (mic == null) {
                Log.d(TAG, "Test id " + mTestId  +" no preferred microphone");
            } else {
                Log.d(
                        TAG,
                        "Test id "
                                + mTestId
                                + " preferred microphone "
                                + mic.getType()
                                + " with address "
                                + mic.getAddress());
            }
            if (isSaveWaveFile()) {
                mWaveWriter.create(
                        getArtifactDir(getTestInfo()),
                        getSubTestName(mCurrentTest),
                        mSamplingRate);
            }
            mSRecorder.startRecording(mic);
            try {
                Thread.sleep(durationMs);
            } catch (InterruptedException e) {
                e.printStackTrace();
                // restore interrupted status
                Thread.currentThread().interrupt();
            }
            mLatestRoutedDevice = mSRecorder.getRoutedDevice();
            if (mLatestRoutedDevice == null) {
                Log.i(TAG, "Test id " + mTestId + " no routed microphone found");
                mErrorMessage = "No routed microphone found";
                mSRecorder.stopRecording();
                mWaveWriter.close();
                return false;
            }
            if (mTestId == TEST_NOISE) {
                mPrimaryMic = mLatestRoutedDevice;
            }
            if (mTestId != TEST_NOISE && mPrimaryMic.getId() == mLatestRoutedDevice.getId()) {
                Log.i(TAG, "Test id " + mTestId + " not using external usb reference microphone");
                mErrorMessage = "Not using external usb reference microphone";
                mSRecorder.stopRecording();
                mWaveWriter.close();
                return false;
            }
            mSRecorder.stopRecording();
            mWaveWriter.close();
            return true;
        }
        public void sendMessage(int testId, int msgType, String str) {
            Message msg = Message.obtain();
            msg.what = msgType;
            msg.obj = str;
            msg.arg1 = testId;
            mMessageHandler.sendMessage(msg);
        }
    }

    private Handler mMessageHandler = new Handler() {
        public void handleMessage(Message msg) {
            super.handleMessage(msg);
            int testId = msg.arg1; //testId
            String str = (String) msg.obj;
            switch (msg.what) {
            case TEST_STARTED:
                showWait(testId, true);
                resetTestStatus();
                break;
            case TEST_MESSAGE:
                    showMessage(testId, str);
                break;
            case TEST_ENDED:
                showWait(testId, false);
                playerStopAll();
                showMessage(testId, str);
                appendResultsToScreen(testId, "test finished");
                computeAllResults();
                break;
            case TEST_ENDED_ERROR:
                showWait(testId, false);
                playerStopAll();
                showMessage(testId, str);
                computeAllResults();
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

        if (!hasRun()) {
            resetTestStatus();
        } else {
            boolean pass =
                    mResultsBuiltIn != null
                            && mResultsBase != null
                            && mResultsUsbNoise != null
                            && mResultsBuiltIn.isAllPassed()
                            && mResultsBase.isAllPassed()
                            && mResultsUsbNoise.isAllPassed();
            if (pass) {
                markAsPassed(null);
            } else {
                markAsFailedButNotMandated("The test is non-mandatory (for now)");
            }
        }
    }

    private void computeAllResults() {
        StringBuilder sb = new StringBuilder();

        boolean allDone = true;

        for (int i = 0; i < TEST_COUNT; i++) {
            allDone = allDone & mTestsDone[i];
            sb.append(String.format("%s : %s\n", getTestString(i),
                    mTestsDone[i] ? "DONE" :" NOT DONE"));
        }

        if (allDone) {
            sb.append(computeResults());
        } else {
            sb.append("Please execute all tests for results\n");
        }
        mGlobalResultText.setText(sb.toString());
        updateTestState();
    }

    private String computeResults() {
        StringBuilder sb = new StringBuilder();

        sb.append("\n");

        // Default microphone: noise
        var builtInResultBuilder = mBandAnalyzer.analyze(mFreqAverageNoise);
        builtInResultBuilder.setTestId(TEST_NOISE);
        builtInResultBuilder.setLabel(getTestString(TEST_NOISE));
        mResultsBuiltIn = builtInResultBuilder.build();
        sb.append(mResultsBuiltIn.toString());
        sb.append("\n");

        // Reference microphone: background
        var baseResultBuilder = mBaseBandAnalyzer.analyze(mFreqAverageUsbBackground);
        baseResultBuilder.setTestId(TEST_USB_BACKGROUND);
        baseResultBuilder.setLabel(getTestString(TEST_USB_BACKGROUND));
        mResultsBase = baseResultBuilder.build();
        sb.append(mResultsBase.toString());
        sb.append("\n");

        // Reference microphone: noise
        var usbNoiseResultBuilder = mBandAnalyzer.analyze(mFreqAverageUsbNoise);
        usbNoiseResultBuilder.setTestId(TEST_USB_NOISE);
        usbNoiseResultBuilder.setLabel(getTestString(TEST_USB_NOISE));
        mResultsUsbNoise = usbNoiseResultBuilder.build();
        sb.append(mResultsUsbNoise.toString());
        sb.append("\n");
        return sb.toString();
    }

    //append results
    private void appendResultsToScreen(String str, TextView text) {
        String currentText = text.getText().toString();
        text.setText(currentText + "\n" + str);
    }

    private void appendResultsToScreen(int testId, String str) {
        switch(testId) {
            case TEST_NOISE:
                appendResultsToScreen(str, mResultTestNoise);
                break;
            case TEST_USB_BACKGROUND:
                appendResultsToScreen(str, mResultTestUsbBackground);
                break;
            case TEST_USB_NOISE:
                appendResultsToScreen(str, mResultTestUsbNoise);
                break;
        }
    }

    /**
     * Store test results in log
     */
    @Override
    public AudioMetricsRecord.MetricsRecordCase getMetricRecordType() {
        return AudioMetricsRecord.MetricsRecordCase.AUDIO_FREQUENCY_MIC;
    }

    @Override
    public boolean hasRun() {
        boolean allDone = true;
        for (int i = 0; i < TEST_COUNT; i++) {
            allDone &= mTestsDone[i];
        }
        return allDone;
    }

    @Override
    public void recordAudioMetrics(AudioMetricsRecord.Builder recordBuilder) {
        var builder =
                CtsVerifierAudioTestCases.AudioFrequencyMic.newBuilder()
                        .setUserReportedRefMic(mSupportsUsbMic);

        if (mResultsBuiltIn != null) {
            builder.setBuiltInNoise(mResultsBuiltIn.toProto());
        }
        if (mResultsBase != null) {
            builder.setUsbBackground(mResultsBase.toProto());
        }
        if (mResultsUsbNoise != null) {
            builder.setUsbNoise(mResultsUsbNoise.toProto());
        }

        builder.addAllBandSpecs(bandSpecsToProto(bandSpecsArray));
        builder.addAllBaseBandSpecs(bandSpecsToProto(baseBandSpecsArray));

        recordBuilder.setAudioFrequencyMic(builder.build());
    }

    private String getSubTestName(int testId) {
        switch (testId) {
            case TEST_NOISE -> {
                return "noise";
            }
            case TEST_USB_BACKGROUND -> {
                return "usb_background";
            }
            case TEST_USB_NOISE -> {
                return "usb_noise";
            }
            default -> {
                return "undefined";
            }
        }
    }
}
