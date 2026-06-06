/*
 * Copyright (C) 2019 The Android Open Source Project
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

import static com.android.cts.verifier.TestListActivity.sCurrentDisplayMode;
import static com.android.cts.verifier.TestListAdapter.setTestNameSuffix;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.android.compatibility.common.util.ResultType;
import com.android.compatibility.common.util.ResultUnit;
import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.audiolib.DisplayUtils;
import com.android.cts.verifier.audio.wavelib.DspBufferDouble;
import com.android.cts.verifier.audio.wavelib.DspBufferMath;
import com.android.cts.verifier.audio.wavelib.PipeShort;

/**
 * AcousticEchoCanceler (AEC) is an audio effect that removes the audio output signal from the
 * input stream.
 *
 * We can test AEC is enabled by playing output and recording its input. If AEC is enabled, the
 * input should not sound like the output.
 *
 * Similarly, we can test AEC is disabled by playing output and recording input. If AEC is
 * disabled, the input should sound like the output.
 *
 * On devices that support AEC on the VOICE_COMMUNICATION path, we test AEC enabled and disabled.
 * On devices that don't support AEC on the VOICE_COMMUNICATION path, we test only AEC disabled to
 * make sure there is unreported AEC (as required by the CDD).
 */
public class AudioAEC extends AudioFrequencyActivity implements View.OnClickListener {
    private static final String TAG = "AudioAEC";

    private static final int TEST_NONE = -1;
    private static final int TEST_AEC = 0;
    private static final int TEST_COUNT = 1;
    private static final float MAX_VAL = (float)(1 << 15);

    private static final int RESULT_CODE_OK = 0;
    private static final int RESULT_CODE_FAILED = 1; // test ran but results were out of range
    private static final int RESULT_CODE_NOT_RUN = 2;
    private static final int RESULT_CODE_AEC_CREATION_EXCEPTION = 3;
    private static final int RESULT_CODE_AEC_NULL = 4;
    private static final int RESULT_CODE_AEC_DISABLED = 5; // not enabled by default

    private int mCurrentTest = TEST_NONE;
    private LinearLayout mLinearLayout;
    private Button mButtonTest;
    private ProgressBar mProgress;
    private TextView mResultText;
    private SoundPlayerObject mSPlayer;
    private SoundRecorderObject mSRecorder;
    private AcousticEchoCanceler mAec;
    private NoiseSuppressor mNS;

    private static final int NS_MODE_DEFAULT = 0;
    private static final int NS_MODE_ON = 1;
    private static final int NS_MODE_OFF = 2;
    private int mNSMode = NS_MODE_DEFAULT;

    private Button mButtonNS;
    private boolean mNSIsSupported;
    private boolean mNSEnabledDefault;
    private boolean mNSEnabledAfter;

    private boolean mIsWatch;
    private boolean mDeviceHasAEC;
    private int mResultCode = RESULT_CODE_OK;
    private double mMaxAec;
    private double mMaxNoAec;

    private Button mButtonPlayAecOn;
    private Button mButtonPlayAecOff;
    private short[] mRecordingAecOn;
    private short[] mRecordingAecOff;
    private int mRecordingAecOnLength;
    private int mRecordingAecOffLength;
    private short[] mCurrentRecording;
    private int mCurrentRecordingIndex;

    private final int mBlockSizeSamples = 4096;
    private final int mSamplingRate = 48000;
    private final int mSelectedRecordSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION;

    private final int TEST_DURATION_MS = 8000;
    private final int SHOT_FREQUENCY_MS = 200;
    private final int CORRELATION_DURATION_MS = TEST_DURATION_MS - 3000;
    private final int SHOT_COUNT_CORRELATION = CORRELATION_DURATION_MS/SHOT_FREQUENCY_MS;
    private final int SHOT_COUNT = TEST_DURATION_MS/SHOT_FREQUENCY_MS;
    private final float MIN_RMS_DB = -60.0f; //dB
    private final float MIN_RMS_VAL = (float)Math.pow(10,(MIN_RMS_DB/20));

    private final double TEST_THRESHOLD_AEC_ON = 0.5;
    private final double TEST_THRESHOLD_AEC_OFF = 0.6;
    private RmsHelper mRMSRecorder1 = new RmsHelper(mBlockSizeSamples, SHOT_COUNT);
    private RmsHelper mRMSRecorder2 = new RmsHelper(mBlockSizeSamples, SHOT_COUNT);

    private RmsHelper mRMSPlayer1 = new RmsHelper(mBlockSizeSamples, SHOT_COUNT);
    private RmsHelper mRMSPlayer2 = new RmsHelper(mBlockSizeSamples, SHOT_COUNT);

    private Thread mTestThread;

    //RMS helpers
    public class RmsHelper {
        private double mRmsCurrent;
        public int mBlockSize;
        private int mShoutCount;
        public boolean mRunning = false;

        private short[] mAudioShortArray;

        private DspBufferDouble mRmsSnapshots;
        private int mShotIndex;
        private boolean mCapture = false;

        public void setCapture(boolean capture) {
            mCapture = capture;
        }

        public RmsHelper(int blockSize, int shotCount) {
            mBlockSize = blockSize;
            mShoutCount = shotCount;
            reset();
        }

        public void reset() {
            mAudioShortArray = new short[mBlockSize];
            mRmsSnapshots = new DspBufferDouble(mShoutCount);
            mShotIndex = 0;
            mRmsCurrent = 0;
            mRunning = false;
        }

        public void captureShot() {
            if (mShotIndex >= 0 && mShotIndex < mRmsSnapshots.getSize()) {
                mRmsSnapshots.setValue(mShotIndex++, mRmsCurrent);
            }
        }

        public void setRunning(boolean running) {
            mRunning = running;
        }

        public double getRmsCurrent() {
            return mRmsCurrent;
        }

        public DspBufferDouble getRmsSnapshots() {
            return mRmsSnapshots;
        }

        public boolean updateRms(PipeShort pipe, int channelCount, int channel) {
            if (mRunning) {
                int samplesAvailable = pipe.availableToRead();
                while (samplesAvailable >= mBlockSize) {
                    pipe.read(mAudioShortArray, 0, mBlockSize);

                    if (mCapture && mCurrentRecording != null && mCurrentRecordingIndex < mCurrentRecording.length) {
                        int toCopy = Math.min(mBlockSize, mCurrentRecording.length - mCurrentRecordingIndex);
                        System.arraycopy(mAudioShortArray, 0, mCurrentRecording, mCurrentRecordingIndex, toCopy);
                        mCurrentRecordingIndex += toCopy;
                    }

                    double rmsTempSum = 0;
                    int count = 0;
                    for (int i = channel; i < mBlockSize; i += channelCount) {
                        float value = mAudioShortArray[i] / MAX_VAL;

                        rmsTempSum += value * value;
                        count++;
                    }
                    float rms = count > 0 ? (float)Math.sqrt(rmsTempSum / count) : 0f;
                    if (rms < MIN_RMS_VAL) {
                        rms = MIN_RMS_VAL;
                    }

                    double alpha = 0.9;
                    double total_rms = rms * alpha + mRmsCurrent * (1.0f - alpha);
                    mRmsCurrent = total_rms;

                    samplesAvailable = pipe.availableToRead();
                }
                return true;
            }
            return false;
        }
    }

    //compute Acoustic Coupling Factor
    private double computeAcousticCouplingFactor(DspBufferDouble buffRmsPlayer,
                                                 DspBufferDouble buffRmsRecorder,
                                                 int firstShot, int lastShot) {
        int len = Math.min(buffRmsPlayer.getSize(), buffRmsRecorder.getSize());

        firstShot = Math.min(firstShot, 0);
        lastShot = Math.min(lastShot, len -1);

        int actualLen = lastShot - firstShot + 1;

        double maxValue = 0;
        if (actualLen > 0) {
            DspBufferDouble rmsPlayerdB = new DspBufferDouble(actualLen);
            DspBufferDouble rmsRecorderdB = new DspBufferDouble(actualLen);
            DspBufferDouble crossCorr = new DspBufferDouble(actualLen);

            for (int i = firstShot, index = 0; i <= lastShot; ++i, ++index) {
                double valPlayerdB =
                        Math.max(20 * Math.log10(buffRmsPlayer.mData[i]), MIN_RMS_DB);
                rmsPlayerdB.setValue(index, valPlayerdB);
                double valRecorderdB = Math.max(20 * Math.log10(buffRmsRecorder.mData[i]),
                        MIN_RMS_DB);
                rmsRecorderdB.setValue(index, valRecorderdB);
            }

            //cross correlation...
            if (DspBufferMath.crossCorrelation(crossCorr, rmsPlayerdB, rmsRecorderdB) !=
                    DspBufferMath.MATH_RESULT_SUCCESS) {
                Log.v(TAG, "math error in cross correlation");
            }

            for (int i = 0; i < len; i++) {
                if (Math.abs(crossCorr.mData[i]) > maxValue) {
                    maxValue = Math.abs(crossCorr.mData[i]);
                }
            }
        }
        return maxValue;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.audio_aec_activity);

        mDeviceHasAEC = false;
        if (AcousticEchoCanceler.isAvailable()) {
            int minSize = AudioRecord.getMinBufferSize(mSamplingRate,
                    android.media.AudioFormat.CHANNEL_IN_MONO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT);
            if (minSize > 0) {
                AudioRecord record = new AudioRecord(mSelectedRecordSource,
                        mSamplingRate, android.media.AudioFormat.CHANNEL_IN_MONO,
                        android.media.AudioFormat.ENCODING_PCM_16BIT, minSize);
                if (record.getState() == AudioRecord.STATE_INITIALIZED) {
                    AcousticEchoCanceler aec =
                            AcousticEchoCanceler.create(record.getAudioSessionId());
                    if (aec != null) {
                        mDeviceHasAEC = aec.getEnabled();
                        aec.release();
                    }
                }
                record.release();
            }
        }

        mLinearLayout = (LinearLayout)findViewById(R.id.audio_aec_test_layout);

        // Test
        mButtonTest = (Button) findViewById(R.id.audio_aec_button_test);
        mButtonTest.setOnClickListener(this);
        mButtonNS = (Button) findViewById(R.id.audio_aec_button_ns);
        mButtonNS.setOnClickListener(this);

        mRMSRecorder1.setCapture(true);
        mRMSRecorder2.setCapture(true);

        mButtonPlayAecOn = (Button) findViewById(R.id.audio_aec_button_play_aec_on);
        mButtonPlayAecOn.setOnClickListener(this);
        mButtonPlayAecOn.setEnabled(false);
        mButtonPlayAecOff = (Button) findViewById(R.id.audio_aec_button_play_aec_off);
        mButtonPlayAecOff.setOnClickListener(this);
        mButtonPlayAecOff.setEnabled(false);
        mProgress = (ProgressBar) findViewById(R.id.audio_aec_test_progress_bar);
        mResultText = (TextView) findViewById(R.id.audio_aec_test_result);

        showView(mProgress, false);

        mSPlayer = new SoundPlayerObject(false, mBlockSizeSamples) {

            @Override
            public void periodicNotification(AudioTrack track) {
                int channelCount = getChannelCount();
                mRMSPlayer1.updateRms(mPipe, channelCount, 0); //Only updated if running
                mRMSPlayer2.updateRms(mPipe, channelCount, 0);
            }
        };

        mSRecorder = new SoundRecorderObject(mSamplingRate, mBlockSizeSamples,
                mSelectedRecordSource) {
            @Override
            public void periodicNotification(AudioRecord recorder) {
                mRMSRecorder1.updateRms(mPipe, 1, 0); //always 1 channel
                mRMSRecorder2.updateRms(mPipe, 1, 0);
            }
        };

        setPassFailButtonClickListeners();
        getPassButton().setEnabled(false);

        // Instructions
        TextView instructionTx = (TextView) findViewById(R.id.audio_aec_instructions);
        Resources resources = getResources();
        instructionTx.setText(resources.getString(R.string.audio_aec_instructions));

        mIsWatch = getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH);

        String msg = "";
        if (AcousticEchoCanceler.isAvailable()) {
            if (mDeviceHasAEC) {
                msg = "AEC available, testing AEC";
            } else {
                msg = "AEC isn't enabled by default: testing AEC is not on";
            }
        } else {
            msg = "AEC API indicates effect unavailable: testing that no echo cancellation" +
                    " is applied.";
        }

        if (mIsWatch) {
            msg += "\nThis test is optional for watches as watches are tuned for VOICE_CALL.";
            getPassButton().setEnabled(true);
        }

        mResultText.setText(msg);

        enableUILayout(mLinearLayout, true);

        setInfoResources(R.string.audio_aec_test,
                R.string.audio_aec_info, -1);
        // Show the info dialog so the user knows how to run the test
        View infoButton = findViewById(R.id.info_button);
        if (infoButton != null) {
            infoButton.performClick();
        }

        DisplayUtils.setKeepScreenOn(this, true);
    }

    private void showView(View v, boolean show) {
        v.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.audio_aec_button_test) {
            startTest();
        } else if (id == R.id.audio_aec_button_ns) {
            mNSMode = (mNSMode + 1) % 3;
            updateNSButton();
        } else if (id == R.id.audio_aec_button_play_aec_on) {
            playRecording(mRecordingAecOn, mRecordingAecOnLength);
        } else if (id == R.id.audio_aec_button_play_aec_off) {
            playRecording(mRecordingAecOff, mRecordingAecOffLength);
        }
    }

    private void playRecording(short[] recording, int length) {
        if (recording == null || length <= 0) return;
        final int playbackLength = length;
        final short[] playbackBuffer = recording;

        Thread t = new Thread(() -> {
            int bufferSize = AudioTrack.getMinBufferSize(mSamplingRate,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT) * 4;
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(mSamplingRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setBufferSizeInBytes(bufferSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            try {
                track.play();
                track.write(playbackBuffer, 0, playbackLength);
                track.stop();
            } catch (Exception e) {
                Log.e(TAG, "Playback failed: " + e.getMessage());
            } finally {
                track.release();
            }
        });
        t.start();
    }

    private void updateNSButton() {
        int stringId = switch (mNSMode) {
            case NS_MODE_DEFAULT -> R.string.audio_aec_ns_default;
            case NS_MODE_ON -> R.string.audio_aec_ns_on;
            case NS_MODE_OFF -> R.string.audio_aec_ns_off;
            default -> R.string.audio_aec_ns_default;
        };
        mButtonNS.setText(stringId);
    }

    private void startTest() {

        if (mTestThread != null && mTestThread.isAlive()) {
            Log.v(TAG,"test Thread already running.");
            return;
        }
        mTestThread = new Thread(new AudioTestRunner(TAG, TEST_AEC, mMessageHandler) {
            public void run() {
                super.run();

                mResultCode = RESULT_CODE_NOT_RUN;
                mMaxAec = 0.0;
                mMaxNoAec = 0.0;
                mRecordingAecOnLength = 0;
                mRecordingAecOffLength = 0;

                int maxSamples = mSamplingRate * TEST_DURATION_MS / 1000;
                if (mRecordingAecOn == null || mRecordingAecOn.length < maxSamples) {
                    mRecordingAecOn = new short[maxSamples];
                }
                if (mRecordingAecOff == null || mRecordingAecOff.length < maxSamples) {
                    mRecordingAecOff = new short[maxSamples];
                }

                runOnUiThread(() -> {
                    mButtonPlayAecOn.setEnabled(false);
                    mButtonPlayAecOff.setEnabled(false);
                });

                StringBuilder sb = new StringBuilder(); //test results strings
                sendMessage(AudioTestRunner.TEST_MESSAGE,
                        "Testing Recording with AEC");

                //Step 0. Prepare system
                AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                int targetMode = AudioManager.MODE_IN_COMMUNICATION;
                int originalMode = am.getMode();
                am.setMode(targetMode);

                if (am.getMode() != targetMode) {
                    sendMessage(AudioTestRunner.TEST_ENDED_ERROR,
                            "Couldn't set mode to MODE_IN_COMMUNICATION.");
                    return;
                }

                int playbackStreamType = AudioManager.STREAM_VOICE_CALL;
                int maxLevel = getMaxLevelForStream(playbackStreamType);
                int desiredLevel = maxLevel - 1;
                setLevelForStream(playbackStreamType, desiredLevel);

                int currentLevel = getLevelForStream(playbackStreamType);
                if (am.isVolumeFixed()) {
                    sendMessage(AudioTestRunner.TEST_MESSAGE,
                        "configured for Fixed volume, bypassing volume level check");

                } else if (currentLevel != desiredLevel) {
                    am.setMode(originalMode);
                    sendMessage(AudioTestRunner.TEST_ENDED_ERROR,
                        "Couldn't set level for STREAM_VOICE_CALL. Expected " +
                        desiredLevel +" got: " + currentLevel);
                    return;
                }

                boolean originalSpeakerPhone = am.isSpeakerphoneOn();
                am.setSpeakerphoneOn(true);

                //Step 1. With AEC (on by Default when using VOICE_COMMUNICATION audio source).
                mSPlayer.setStreamType(playbackStreamType);
                mSPlayer.setSoundWithResId(getApplicationContext(), R.raw.speech);
                mSRecorder.startRecording();
                int audioSessionId = mSRecorder.getAudioSessionId();

                // get NS
                mNSIsSupported = false;
                mNSEnabledDefault = false;
                mNSEnabledAfter = false;
                if (mNS != null) {
                    mNS.release();
                    mNS = null;
                }

                if (NoiseSuppressor.isAvailable()) {
                    mNSIsSupported = true;
                    try {
                        mNS = NoiseSuppressor.create(audioSessionId);
                    } catch (Exception e) {
                        Log.e(TAG, "Could not create NS Effect. " + e.toString());
                    }
                }

                if (mNS != null) {
                    mNSEnabledDefault = mNS.getEnabled();
                    if (mNSMode == NS_MODE_ON) {
                        mNS.setEnabled(true);
                    } else if (mNSMode == NS_MODE_OFF) {
                        mNS.setEnabled(false);
                    }
                    mNSEnabledAfter = mNS.getEnabled();
                }

                String nsInfo = !mNSIsSupported ? " (NS: N/S)" :
                        (mNSEnabledAfter ? " (NS: ON)" : " (NS: OFF)");

                double maxAEC = 0;
                int lastShot = SHOT_COUNT - 1;
                int firstShot = SHOT_COUNT - SHOT_COUNT_CORRELATION;

                if (mDeviceHasAEC) {
                    //get AEC
                    if (mAec != null) {
                        mAec.release();
                        mAec = null;
                    }
                    try {
                        mAec = AcousticEchoCanceler.create(audioSessionId);
                    } catch (Exception e) {
                        mSRecorder.stopRecording();
                        String msg = "Could not create AEC Effect. " + e.toString();
                        mResultCode = RESULT_CODE_AEC_CREATION_EXCEPTION;
                        if (mNS != null) {
                            mNS.release();
                            mNS = null;
                        }
                        am.setSpeakerphoneOn(originalSpeakerPhone);
                        am.setMode(originalMode);
                        sendMessage(AudioTestRunner.TEST_ENDED_ERROR, msg);
                        return;
                    }

                    if (mAec == null) {
                        mSRecorder.stopRecording();
                        String msg = "Could not create AEC Effect (AEC Null)";
                        mResultCode = RESULT_CODE_AEC_NULL;
                        if (mNS != null) {
                            mNS.release();
                            mNS = null;
                        }
                        am.setSpeakerphoneOn(originalSpeakerPhone);
                        am.setMode(originalMode);
                        sendMessage(AudioTestRunner.TEST_ENDED_ERROR, msg);
                        return;
                    }

                    if (!mAec.getEnabled()) {
                        String msg = "AEC is not enabled by default.";
                        mSRecorder.stopRecording();
                        if (mNS != null) {
                            mNS.release();
                            mNS = null;
                        }
                        am.setSpeakerphoneOn(originalSpeakerPhone);
                        am.setMode(originalMode);
                        sendMessage(AudioTestRunner.TEST_ENDED_ERROR, msg);
                        return;
                    }

                    mRMSPlayer1.reset();
                    mRMSRecorder1.reset();
                    mSPlayer.play(true);
                    mRMSPlayer1.setRunning(true);
                    mRMSRecorder1.setRunning(true);
                    mCurrentRecording = mRecordingAecOn;
                    mCurrentRecordingIndex = 0;

                    for (int s = 0; s < SHOT_COUNT; s++) {
                        sleep(SHOT_FREQUENCY_MS);
                        mRMSRecorder1.captureShot();
                        mRMSPlayer1.captureShot();

                        sendMessage(AudioTestRunner.TEST_MESSAGE,
                                String.format("AEC ON%s. Rec: %.2f dB, Play: %.2f dB",
                                        nsInfo,
                                        20 * Math.log10(mRMSRecorder1.getRmsCurrent()),
                                        20 * Math.log10(mRMSPlayer1.getRmsCurrent())));
                    }

                    mRecordingAecOnLength = mCurrentRecordingIndex;
                    mCurrentRecording = null;
                    mRMSPlayer1.setRunning(false);
                    mRMSRecorder1.setRunning(false);
                    mSPlayer.play(false);

                    maxAEC = computeAcousticCouplingFactor(mRMSPlayer1.getRmsSnapshots(),
                            mRMSRecorder1.getRmsSnapshots(), firstShot, lastShot);
                    sendMessage(AudioTestRunner.TEST_MESSAGE,
                            String.format("AEC On: Acoustic Coupling: %.2f", maxAEC));

                    //Wait
                    sleep(1000);
                }

                sendMessage(AudioTestRunner.TEST_MESSAGE, "Testing Recording AEC OFF" + nsInfo);

                //Step 2. Turn off the AEC
                mSPlayer.setSoundWithResId(getApplicationContext(),
                        R.raw.speech);

                // Ensure AEC is off. NS stays in the same state.
                if (mAec != null) {
                    mAec.setEnabled(false);
                }

                // mSRecorder.startRecording();
                mRMSPlayer2.reset();
                mRMSRecorder2.reset();
                mSPlayer.play(true);
                mRMSPlayer2.setRunning(true);
                mRMSRecorder2.setRunning(true);
                mCurrentRecording = mRecordingAecOff;
                mCurrentRecordingIndex = 0;

                for (int s = 0; s < SHOT_COUNT; s++) {
                    sleep(SHOT_FREQUENCY_MS);
                    mRMSRecorder2.captureShot();
                    mRMSPlayer2.captureShot();

                    sendMessage(AudioTestRunner.TEST_MESSAGE,
                            String.format("AEC OFF%s. Rec: %.2f dB, Play: %.2f dB",
                                    nsInfo,
                                    20 * Math.log10(mRMSRecorder2.getRmsCurrent()),
                                    20 * Math.log10(mRMSPlayer2.getRmsCurrent())));
                }

                mRecordingAecOffLength = mCurrentRecordingIndex;
                mCurrentRecording = null;
                mRMSPlayer2.setRunning(false);
                mRMSRecorder2.setRunning(false);
                mSRecorder.stopRecording();
                mSPlayer.play(false);

                am.setSpeakerphoneOn(originalSpeakerPhone);
                am.setMode(originalMode);

                double maxNoAEC = computeAcousticCouplingFactor(mRMSPlayer2.getRmsSnapshots(),
                        mRMSRecorder2.getRmsSnapshots(), firstShot, lastShot);
                sendMessage(AudioTestRunner.TEST_MESSAGE, String.format("AEC Off: Corr: %.2f",
                        maxNoAEC));

                //test decision
                boolean testPassed = true;

                if (mDeviceHasAEC) {
                    sb.append(String.format(" Acoustic Coupling AEC ON: %.2f <= %.2f : ", maxAEC,
                            TEST_THRESHOLD_AEC_ON));
                    if (maxAEC <= TEST_THRESHOLD_AEC_ON) {
                        sb.append("SUCCESS\n");
                    } else {
                        sb.append("FAILED\n");
                        testPassed = false;
                    }
                }

                sb.append(String.format(" Acoustic Coupling AEC OFF: %.2f >= %.2f : ", maxNoAEC,
                        TEST_THRESHOLD_AEC_OFF));
                if (maxNoAEC >= TEST_THRESHOLD_AEC_OFF) {
                    sb.append("SUCCESS\n");
                } else {
                    sb.append("FAILED\n");
                    testPassed = false;
                }

                mMaxAec = maxAEC;
                mMaxNoAec = maxNoAEC;

                if (testPassed) {
                    if (mDeviceHasAEC) {
                        sb.append("All Tests Passed");
                    } else {
                        sb.append("Acoustic Coupling Levels passed without AEC.");
                    }
                    mResultCode = RESULT_CODE_OK;
                    sendMessage(AudioTestRunner.TEST_ENDED_OK, "\n" + sb.toString());
                } else {
                    if (!mDeviceHasAEC) {
                        sb.append("Error. AEC is active but not reported.");
                    } else {
                        sb.append("Test failed. Please fix issues and try again");
                    }
                    mResultCode = RESULT_CODE_FAILED;
                    sendMessage(AudioTestRunner.TEST_ENDED_ERROR, "\n" + sb.toString());
                }

                // Cleanup
                if (mAec != null) {
                    mAec.release();
                    mAec = null;
                }
                if (mNS != null) {
                    mNS.release();
                    mNS = null;
                }
                am.setSpeakerphoneOn(originalSpeakerPhone);
                am.setMode(originalMode);
                mCurrentRecording = null;

                runOnUiThread(() -> {
                    mButtonPlayAecOn.setEnabled(mRecordingAecOnLength > 0);
                    mButtonPlayAecOff.setEnabled(mRecordingAecOffLength > 0);
                });
            }
        });
        mTestThread.start();
    }

    // These must match the definitions in the AECActivity protobuffer at:
    // google3/wireless/android/partner/adl/proto/testmetrics/ctsv_audio_metrics.proto
    private static final String SECTION_AEC = "aec_activity";
    private static final String KEY_AEC_MANDATORY = "aec_mandatory"; // bool, 1
    private static final String KEY_AEC_MAX_WITH = "max_with_aec"; // float, 2
    private static final String KEY_AEC_MAX_WITHOUT = "max_without_aec"; // float, 3
    private static final String KEY_AEC_RESULT = "result"; // bool, 4
    private static final String KEY_AEC_SUPPORTED = "aec_supported"; // bool 5
    private static final String KEY_AEC_RESULT_CODE = "result_code"; // int, 6
    private static final String KEY_NS_SUPPORTED = "ns_supported";
    private static final String KEY_NS_ENABLED_DEFAULT = "ns_enabled_default";
    private static final String KEY_NS_ENABLED_AFTER = "ns_enabled_after";

    //
    // PassFailButtons
    //
    @Override
    public final String getReportSectionName() {
        return setTestNameSuffix(sCurrentDisplayMode, SECTION_AEC);
    }

    @Override
    public void recordTestResults() {
        CtsVerifierReportLog reportLog = getReportLog();

        reportLog.addValue(KEY_AEC_MANDATORY,
                mDeviceHasAEC, // AEC was never mandatory. But this can simplify our queries.
                ResultType.NEUTRAL,
                ResultUnit.NONE);

        reportLog.addValue(KEY_AEC_MAX_WITH,
                mMaxAec,
                ResultType.LOWER_BETTER,
                ResultUnit.SCORE);

        reportLog.addValue(KEY_AEC_MAX_WITHOUT,
                mMaxNoAec,
                ResultType.HIGHER_BETTER,
                ResultUnit.SCORE);

        reportLog.addValue(KEY_AEC_RESULT,
                (mResultCode == RESULT_CODE_OK), // true if passed
                ResultType.NEUTRAL,
                ResultUnit.NONE);

        reportLog.addValue(KEY_AEC_SUPPORTED,
                mDeviceHasAEC,
                ResultType.NEUTRAL,
                ResultUnit.NONE);

        reportLog.addValue(KEY_AEC_RESULT_CODE,
                mResultCode,
                ResultType.LOWER_BETTER,
                ResultUnit.NONE);

        reportLog.addValue(KEY_NS_SUPPORTED,
                mNSIsSupported,
                ResultType.NEUTRAL,
                ResultUnit.NONE);

        reportLog.addValue(KEY_NS_ENABLED_DEFAULT,
                mNSEnabledDefault,
                ResultType.NEUTRAL,
                ResultUnit.NONE);

        reportLog.addValue(KEY_NS_ENABLED_AFTER,
                mNSEnabledAfter,
                ResultType.NEUTRAL,
                ResultUnit.NONE);

        getReportLog().submit();
    }

    // TestMessageHandler
    private AudioTestRunner.AudioTestRunnerMessageHandler mMessageHandler =
            new AudioTestRunner.AudioTestRunnerMessageHandler() {

        @Override
        public void testStarted(int testId, String str) {
            super.testStarted(testId, str);
            Log.v(TAG, "Test Started! " + testId + " str:"+str);
            showView(mProgress, true);
            getPassButton().setEnabled(false);
            mResultText.setText("test in progress..");
        }

        @Override
        public void testMessage(int testId, String str) {
            super.testMessage(testId, str);
            Log.v(TAG, "Message TestId: " + testId + " str:"+str);
            mResultText.setText("test in progress.. " + str);
        }

        @Override
        public void testEndedOk(int testId, String str) {
            super.testEndedOk(testId, str);
            Log.v(TAG, "Test EndedOk. " + testId + " str:" + str);
            showView(mProgress, false);
            mResultText.setText("test completed. " + str);
            if (mIsWatch) {
                mResultText.append("\nThis test is optional for watches.");
            }
            if (!isReportLogOkToPass()) {
                mResultText.setText(getResources().getString(
                        R.string.audio_general_reportlogtest));
            } else if (mResultCode == RESULT_CODE_OK || mIsWatch) {
                getPassButton().setEnabled(true);
            }
        }

        @Override
        public void testEndedError(int testId, String str) {
            super.testEndedError(testId, str);
            Log.v(TAG, "Test EndedError. " + testId + " str:"+str);
            showView(mProgress, false);
            mResultText.setText("test failed. " + str);
            if (mIsWatch) {
                mResultText.append("\nThis test is optional for watches.");
                getPassButton().setEnabled(true);
            }
        }
    };
}
