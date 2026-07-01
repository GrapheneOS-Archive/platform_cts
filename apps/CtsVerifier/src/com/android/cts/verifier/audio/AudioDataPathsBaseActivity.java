/*
 * Copyright (C) 2022 The Android Open Source Project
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

import android.content.Intent;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.webkit.WebView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.compatibility.common.util.ResultType;
import com.android.compatibility.common.util.ResultUnit;
import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.PassFailButtons;
import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.analyzers.BaseSineAnalyzer;
import com.android.cts.verifier.audio.analyzers.FloatRecording;
import com.android.cts.verifier.audio.audiolib.AudioDeviceUtils;
import com.android.cts.verifier.audio.audiolib.AudioSystemFlags;
import com.android.cts.verifier.audio.audiolib.DisplayUtils;
import com.android.cts.verifier.audio.audiolib.WaveFileWriter;
import com.android.cts.verifier.audio.audiolib.WaveScopeView;
import com.android.cts.verifier.libs.ui.HtmlFormatter;
import com.android.cts.verifier.libs.ui.PlainTextFormatter;
import com.android.cts.verifier.libs.ui.TextFormatter;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import org.hyphonate.megaaudio.common.BuilderBase;
import org.hyphonate.megaaudio.common.Globals;
import org.hyphonate.megaaudio.common.StreamBase;
import org.hyphonate.megaaudio.duplex.DuplexAudioManager;
import org.hyphonate.megaaudio.player.AudioSource;
import org.hyphonate.megaaudio.player.AudioSourceProvider;
import org.hyphonate.megaaudio.recorder.AudioSinkProvider;
import org.hyphonate.megaaudio.recorder.sinks.AppCallback;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Timer;
import java.util.TimerTask;

/**
 * CtsVerifier test for audio data paths.
 */
public abstract class AudioDataPathsBaseActivity
        extends AudioMultiApiActivity
        implements View.OnClickListener, AppCallback {
    private static final String TAG = "AudioDataPathsActivity";

    // ReportLog Schema
    private static final String KEY_DATAPATHS = "data_paths";
    private static final String KEY_STATUS = "status";

    public static final int TYPICAL_SAMPLE_RATE = 48000;
    public static final int TYPICAL_CHANNEL_COUNT = 2;

    protected boolean mHasMic;
    protected boolean mHasSpeaker;

    // UI
    protected View mStartButton;
    protected View mNextButton;
    protected View mPrevButton;
    protected View mCancelButton;
    protected View mClearResultsButton;
    protected View mShowResultsButton;
    protected View mShareResultsButton;

    protected View mNavigationRow;

    protected AudioLoopbackUtilitiesHandler mUtiltitiesHandler;

    private TextView mRoutesTx;
    private View mResultsView;
    private TextView mCurrentTestView;

    private WaveScopeView mWaveView = null;

    private TextFormatter mTextFormatter;

    // Test Manager
    protected ArrayList<TestManager> mTestManagers;
    protected TestManager mTestManager;

    // Audio I/O
    private AudioManager mAudioManager;

    AudioDeviceConnectionCallback mConnectListener;

    private boolean mSupportsMMAP;
    private boolean mSupportsMMAPExclusive;

    protected boolean mIsHandheld;
    protected boolean mIsEmulator;

    protected boolean mIsManualMode = false;

    // Analysis
    private BaseSineAnalyzer mAnalyzer = new BaseSineAnalyzer();

    private DuplexAudioManager mDuplexAudioManager;

    protected AppCallback mAnalysisCallbackHandler;
    private File mRecordingDir;
    // Enough to record several seconds of stereo data.
    FloatRecording mRecording = new FloatRecording(8 * TYPICAL_SAMPLE_RATE * TYPICAL_CHANNEL_COUNT);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // MegaAudio Initialization
        StreamBase.setup(this);

        //
        // Header Fields
        //
        // When it is first created, isMMapEnabled will always return false due to b/326989822
        // Reenable this code when the fix lands in extern/oboe.
        mSupportsMMAP = Globals.isMMapSupported() /*&& Globals.isMMapEnabled()*/;
        mSupportsMMAPExclusive = Globals.isMMapExclusiveSupported() /*&& Globals.isMMapEnabled()*/;

        mHasMic = AudioSystemFlags.claimsInput(this);
        mHasSpeaker = AudioSystemFlags.claimsOutput(this);

        mIsHandheld = AudioSystemFlags.isHandheld(this);
        mIsEmulator = Build.IS_EMULATOR;

        String yesString = getResources().getString(R.string.audio_general_yes);
        String noString = getResources().getString(R.string.audio_general_no);
        ((TextView) findViewById(R.id.audio_datapaths_mic))
                .setText(mHasMic ? yesString : noString);
        ((TextView) findViewById(R.id.audio_datapaths_speaker))
                .setText(mHasSpeaker ? yesString : noString);
        ((TextView) findViewById(R.id.audio_datapaths_MMAP))
                .setText(mSupportsMMAP ? yesString : noString);
        ((TextView) findViewById(R.id.audio_datapaths_MMAP_exclusive))
                .setText(mSupportsMMAPExclusive ? yesString : noString);

        // Utilities
        mUtiltitiesHandler = new AudioLoopbackUtilitiesHandler(this);

        mStartButton = findViewById(R.id.audio_datapaths_start);
        mStartButton.setOnClickListener(this);
        mNextButton = findViewById(R.id.audio_datapaths_next);
        mNextButton.setOnClickListener(this);
        mPrevButton = findViewById(R.id.audio_datapaths_prev);
        mPrevButton.setOnClickListener(this);
        mNavigationRow = findViewById(R.id.audio_datapaths_navigation);
        mCancelButton = findViewById(R.id.audio_datapaths_cancel);
        mCancelButton.setOnClickListener(this);
        mCancelButton.setEnabled(false);
        (mClearResultsButton =
                findViewById(R.id.audio_datapaths_clearresults)).setOnClickListener(this);
        (mShowResultsButton =
                findViewById(R.id.audio_datapaths_showresults)).setOnClickListener(this);
        (mShareResultsButton =
                findViewById(R.id.audio_datapaths_shareresults)).setOnClickListener(this);
        mRoutesTx = (TextView) findViewById(R.id.audio_datapaths_routes);

        LinearLayout resultsLayout = findViewById(R.id.audio_datapaths_results);
        if (AudioSystemFlags.supportsWebView(this)) {
            mTextFormatter = new HtmlFormatter();
            mResultsView = new WebView(this);
        } else {
            // No WebView
            mTextFormatter = new PlainTextFormatter();
            mResultsView = new TextView(this);
        }
        resultsLayout.addView(mResultsView,
                new LayoutParams(LayoutParams.FILL_PARENT, LayoutParams.WRAP_CONTENT));

        boolean isWatch = AudioSystemFlags.isWatch(this);
        if (isWatch) {
            // Device Attributes Header
            ((LinearLayout) findViewById(R.id.audio_datapaths_header))
                    .setOrientation(LinearLayout.VERTICAL);
            // Utilities UI
            ((LinearLayout) findViewById(R.id.audio_loopback_utilities_layout))
                    .setOrientation(LinearLayout.VERTICAL);
        }

        mCurrentTestView = findViewById(R.id.audio_datapaths_current_test);
        mWaveView = findViewById(R.id.uap_recordWaveView);
        mWaveView.setBackgroundColor(Color.DKGRAY);
        mWaveView.setTraceColor(Color.WHITE);

        setPassFailButtonClickListeners();

        mAudioManager = getSystemService(AudioManager.class);

        mAnalysisCallbackHandler = this;

        mTestManagers = new ArrayList<>(NUM_TEST_APIS);
        for (int i = 0; i < NUM_TEST_APIS; i++) {
            TestManager manager = new TestManager();
            // Each TestManager instance in the list is responsible for a specific API.
            manager.mApi = i;
            mTestManagers.add(manager);
        }
        // Set the initial active TestManager based on the currently selected API.
        mTestManager = mTestManagers.get(mActiveTestAPI);
        mTestManager.initializeTests();

        mConnectListener = new AudioDeviceConnectionCallback();

        DisplayUtils.setKeepScreenOn(this, true);

        getPassButton().setEnabled(!mIsHandheld || !hasPeripheralSupport() || mIsEmulator);
        if (!mIsHandheld) {
            displayNonHandheldMessage();
        } else if (mIsEmulator) {
            displayEmulatorMessage();
        }

        // Write to a directory that can be read on production builds using 'adb pull'.
        // This works because we have WRITE_EXTERNAL_STORAGE permission.
        mRecordingDir = new File(Environment.getExternalStorageDirectory(), "verifierWaves");
        if (!mRecordingDir.exists()) {
            mRecordingDir.mkdir();
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        mAudioManager.registerAudioDeviceCallback(mConnectListener, null);
    }

    @Override
    public void onStop() {
        stopTest();
        mAudioManager.unregisterAudioDeviceCallback(mConnectListener);
        super.onStop();
    }

    protected void setTestStartDelay(int delayMillis) {
        for(var manager : mTestManagers) {
            manager.setTestStartDelay(delayMillis);
        }
    }
    //
    // UI Helpers
    //
    protected abstract String getTestCategory();

    protected abstract boolean grantAutoPass();

    protected void enableTestButtons(boolean enabled) {
        mStartButton.setEnabled(enabled);
        mClearResultsButton.setEnabled(enabled);
        mShareResultsButton.setEnabled(enabled);
    }

    void enableTestButtons(boolean startEnabled, boolean stopEnabled) {
        mStartButton.setEnabled(startEnabled);
        mClearResultsButton.setEnabled(startEnabled);
        mShareResultsButton.setEnabled(startEnabled);
        mCancelButton.setEnabled(stopEnabled);
    }

    private void showDeviceView() {
        mRoutesTx.setVisibility(View.VISIBLE);
        mWaveView.setVisibility(View.VISIBLE);

        mResultsView.setVisibility(View.GONE);
    }

    private void updateResultsView() {
        mTestManager.generateResultsText(mTextFormatter);
        mTextFormatter.put(mResultsView);
    }

    private void showResultsView() {
        mRoutesTx.setVisibility(View.GONE);
        mWaveView.setVisibility(View.GONE);

        mResultsView.setVisibility(View.VISIBLE);
        mResultsView.invalidate();
    }

    class TestModule implements Cloneable {
        //
        // Analysis Type
        //
        public static final int TYPE_SIGNAL_PRESENCE    = 0;
        public static final int TYPE_SIGNAL_ABSENCE     = 1;
        private int mAnalysisType = TYPE_SIGNAL_PRESENCE;

        //
        // Datapath specifications
        //
        // Playback Specification
        final int mOutDeviceType; // TYPE_BUILTIN_SPEAKER for example
        final int mOutSampleRate;
        int mOutChannelCount;
        int mOutChannelMask = 0;
        int mOutPerformanceMode;
        AudioAttributes mOutAudioAttributes;
        //TODO - Add usage and content types to output stream

        // captured signal
        final int mInDeviceType;  // TYPE_BUILTIN_MIC for example
        final int mInSampleRate;
        final int mInChannelCount;
        int mInChannelIndexMask = 0;
        int mInPerformanceMode;

        int mOutChannelIndexMask = 0;
        int mEncoding = BuilderBase.ENCODING_PCM_FLOAT;
        int mAnalysisChannel = 0;
        int mInputPreset;
        int mModuleIndex;
        int mApi;

        AudioDeviceInfo mOutDeviceInfo;
        AudioDeviceInfo mInDeviceInfo;

        static final int TRANSFER_LEGACY = 0;
        static final int TRANSFER_MMAP_SHARED = 1;
        static final int TRANSFER_MMAP_EXCLUSIVE = 2;
        int mTransferType = TRANSFER_LEGACY;

        public AudioSourceProvider mSourceProvider;
        public AudioSinkProvider mSinkProvider;

        private String mSectionTitle = null;
        private String mDescription = "";

        private String mSavedFileMessage; // OK if null

        private static final String PLAYER_FAILED_TO_GET_STRING = "Player failed to get ";
        private static final String RECORDER_FAILED_TO_GET_STRING = "Recorder failed to get ";

        int mTestStateCode;
        TestStateData mTestStateData;

        TestResults mTestResults;

        // Pass/Fail criteria (with defaults)
        static final double MIN_SIGNAL_PASS_MAGNITUDE = 0.005;
        static final double MIN_SIGNAL_PASS_SPEAKER_SAFE_MAGNITUDE = 0.003;
        static final double MAX_SIGNAL_PASS_JITTER = 0.1;
        static final double MAX_XTALK_PASS_MAGNITUDE = 0.02;

        double getMinSignalPassMagnitude() {
            if (mOutDeviceType == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE) {
                return MIN_SIGNAL_PASS_SPEAKER_SAFE_MAGNITUDE;
            } else {
                return MIN_SIGNAL_PASS_MAGNITUDE;
            }
        }

        //
        // A set of classes to store information specific to the
        // different failure modes
        //
        static class TestStateData {
            final TestModule  mTestModule;

            final boolean mPlayerFailed;
            final boolean mRecorderFailed;

            TestStateData(TestModule testModule,
                          boolean playerFailed, boolean recorderFailed) {
                mTestModule = testModule;

                mPlayerFailed = playerFailed;
                mRecorderFailed = recorderFailed;
            }

            // Recorder and/or Player
            String buildComponentString() {
                StringBuilder sb = new StringBuilder();
                if (mPlayerFailed) {
                    sb.append("Player");
                    if (mRecorderFailed) {
                        sb.append("|");
                    }
                }
                if (mRecorderFailed) {
                    sb.append("Recorder");
                }
                return sb.toString();
            }

            String buildErrorString(TestModule testModule) {
                return "Error: - " + buildComponentString();
            }
        }

        //
        // Stores information about sharing mode failures
        //
        class BadSharingTestState extends TestStateData {

            BadSharingTestState(TestModule testModule,
                                boolean playerFailed, boolean recorderFailed) {
                super(testModule, playerFailed, recorderFailed);
            }

            String buildErrorString(TestModule testModule) {
                StringBuilder sb = new StringBuilder();

                if (testModule.mTransferType == TRANSFER_LEGACY) {
                    sb.append(" SKIP: can't set LEGACY mode");
                } else if (testModule.mTransferType == TRANSFER_MMAP_EXCLUSIVE) {
                    sb.append(" SKIP: can't set MMAP EXCLUSIVE mode");
                } else {
                    sb.append(" SKIP: can't set MMAP SHARED mode");
                }

                sb.append(" - " + buildComponentString());

                return sb.toString();
            }
        }

        class BadMMAPTestState extends TestStateData {
            BadMMAPTestState(TestModule testModule,
                                boolean playerFailed, boolean recorderFailed) {
                super(testModule, playerFailed, recorderFailed);
            }

            String buildErrorString(TestModule testModule) {
                StringBuilder sb = new StringBuilder();
                sb.append(" Didn't get MMAP");
                sb.append(" - " + buildComponentString());

                return sb.toString();
            }
        }

        TestModule(int outDeviceType, int outSampleRate, int outChannelCount,
                   int inDeviceType, int inSampleRate, int inChannelCount) {
            mOutDeviceType = outDeviceType;
            mOutSampleRate = outSampleRate;
            mOutChannelCount = outChannelCount;

            // Default
            mInDeviceType = inDeviceType;
            mInChannelCount = inChannelCount;
            mInSampleRate = inSampleRate;

            initializeTestState();
        }

        public void setApi(int api) {
            mApi = api;
        }

        private void initializeTestState() {
            mTestStateCode = TestModule.TESTSTATUS_NOT_RUN;
            mTestStateData = null;
            mTestResults = null;
        }

        /**
         * We need a more-or-less deep copy so as not to share mTestState and mTestResults
         * arrays. We are only using this to setup closely related test modules, so it is
         * sufficient to initialize mTestState and mTestResults to their "not tested" states.
         *
         * @return The (mostly) cloned TestModule object.
         */
        @Override
        public TestModule clone() throws CloneNotSupportedException {
            // this will clone all the simple data members
            TestModule clonedModule = (TestModule) super.clone();

            // Each clone needs it own set of states and results
            clonedModule.initializeTestState();

            return clonedModule;
        }

        public int getModuleIndex() {
            return mModuleIndex;
        }

        public void setModuleIndex(int index) {
            this.mModuleIndex = index;
        }

        public void setSavedFileMessage(String s) {
            mSavedFileMessage = s;
        }

        /**
         * A message generated when saving a WAV file.
         *
         * @return message or null
         */
        public String getSavedFileMessage() {
            return mSavedFileMessage;
        }

        public void setAnalysisType(int type) {
            mAnalysisType = type;
        }

        // Test states that indicate a not run or successful (not failures) test are
        // zero or positive
        // Test states that indicate an executed test that failed are negative.
        public static final int TESTSTATUS_NOT_RUN = 1;
        public static final int TESTSTATUS_RUN = 0;
        public static final int TESTSTATUS_BAD_START = -1;
        public static final int TESTSTATUS_BAD_ROUTING = -2;
        public static final int TESTSTATUS_BAD_ANALYSIS_CHANNEL = -3;
        public static final int TESTSTATUS_CANT_SET_MMAP = -4;
        public static final int TESTSTATUS_BAD_SHARINGMODE = -5;
        public static final int TESTSTATUS_MISMATCH_MMAP = -6;  // we didn't get the MMAP mode
                                                                // we asked for
        public static final int TESTSTATUS_BAD_BUILD = -7;

        void clearTestState() {
            mTestStateCode = TESTSTATUS_NOT_RUN;
            mTestResults = null;
            mSavedFileMessage = null;
        }

        int getTestState() {
            return mTestStateCode;
        }

        int setTestState(int state, TestStateData data) {
            mTestStateData = data;
            mTestStateCode = state;
            return mTestStateCode;
        }

        String getOutDeviceName() {
            return AudioDeviceUtils.getShortDeviceTypeName(mOutDeviceType);
        }

        String getInDeviceName() {
            return AudioDeviceUtils.getShortDeviceTypeName(mInDeviceType);
        }

        void setSectionTitle(String title) {
            mSectionTitle = title;
        }

        String getSectionTitle() {
            return mSectionTitle;
        }

        void setDescription(String description) {
            mDescription = description;
        }

        String getDescription() {
            return "(" + getModuleIndex() + ") " + mDescription
                    + "-" + transferTypeToString(mTransferType)
                    + ":" + performanceModeToString(mOutPerformanceMode);
        }

        void setAnalysisChannel(int channel) {
            mAnalysisChannel = channel;
        }

        void setChannelMask(int channelMask) {
            mOutChannelMask = channelMask;
            mOutChannelCount = Integer.bitCount(channelMask);
        }

        void setOutChannelIndexMask(int mask) {
            mOutChannelIndexMask = mask;
        }

        void setInChannelIndexMask(int mask) {
            mInChannelIndexMask = mask;
        }

        void setEncoding(int encoding) {
            mEncoding = encoding;
        }

        void setSources(AudioSourceProvider sourceProvider, AudioSinkProvider sinkProvider) {
            mSourceProvider = sourceProvider;
            mSinkProvider = sinkProvider;
        }

        void setOutputAudioAttributes(AudioAttributes audioAttributes) {
            mOutAudioAttributes = audioAttributes;
        }

        void setInputPreset(int preset) {
            mInputPreset = preset;
        }

        void setTransferType(int type) {
            mTransferType = type;
        }

        boolean canRun() {
            return mInDeviceInfo != null && mOutDeviceInfo != null;
        }

        void setTestResults(BaseSineAnalyzer analyzer) {
            mTestResults = new TestResults(mApi,
                    analyzer.getMagnitude(),
                    analyzer.getMaxMagnitude(),
                    analyzer.getPhaseOffset(),
                    analyzer.getPhaseJitter());
        }

        //
        // Predicates
        //
        // Ran to completion, maybe with failures
        boolean hasRun() {
            return mTestStateCode != TESTSTATUS_NOT_RUN;
        }

        // Ran and passed the criteria
        boolean hasPassed() {
            boolean passed = false;
            if (hasRun() && mTestResults != null) {
                if (mAnalysisType == TYPE_SIGNAL_PRESENCE) {
                    passed =
                            mTestResults.mMaxMagnitude >= getMinSignalPassMagnitude()
                                    && mTestResults.mPhaseJitter <= MAX_SIGNAL_PASS_JITTER;
                } else {
                    passed = mTestResults.mMaxMagnitude <= MAX_XTALK_PASS_MAGNITUDE;
                }
            }
            return passed;
        }

        // Should've been able to run, but ran into errors opening/starting streams
        boolean hasError() {
            // TESTSTATUS_NOT_RUN && TESTSTATUS_RUN are not errors
            return mTestStateCode < 0;
        }

        //
        // UI Helpers
        //
        static String transferTypeToString(int transferType) {
            switch (transferType) {
                case TRANSFER_LEGACY:
                    return "Legacy";
                case TRANSFER_MMAP_SHARED:
                    return "MMAP-Shared";
                case TRANSFER_MMAP_EXCLUSIVE:
                    return "MMAP-Exclusive";
                default:
                    return "Unknown Transfer Type [" + transferType + "]";
            }
        }

        static String transferTypeToSharingString(int transferType) {
            switch (transferType) {
                case TRANSFER_LEGACY:
                case TRANSFER_MMAP_SHARED:
                    return "Shared";
                case TRANSFER_MMAP_EXCLUSIVE:
                    return "Exclusive";
                default:
                    return "Unknown Transfer Type [" + transferType + "]";
            }
        }

        String performanceModeToString(int performanceMode) {
            switch (performanceMode) {
                case BuilderBase.PERFORMANCE_MODE_NONE:
                    return getString(R.string.perf_mode_none_abreviation);
                case BuilderBase.PERFORMANCE_MODE_POWERSAVING:
                    return getString(R.string.perf_mode_powersave_abreviation);
                case BuilderBase.PERFORMANCE_MODE_LOWLATENCY:
                    return getString(R.string.perf_mode_lowlatency_abreviation);
                default:
                    return getString(R.string.perf_mode_none_abreviation);
            }
        }

        // {device}:{channel}:{channelCount}:{SR}:{path}
        // SpeakerSafe:0:2:48000:Legacy
        String formatOutputAttributes() {
            String deviceName = AudioDeviceUtils.getShortDeviceTypeName(mOutDeviceType);
            return deviceName + ":" + mAnalysisChannel
                    + ":" + mOutChannelCount
                    + ":" + mOutSampleRate
                    + ":" + transferTypeToString(mTransferType)
                    + ":" + performanceModeToString(mOutPerformanceMode);
        }

        String formatInputAttributes() {
            String deviceName = AudioDeviceUtils.getShortDeviceTypeName(mInDeviceType);
            return deviceName + ":" + mAnalysisChannel
                    + ":" + mInChannelCount
                    + ":" + mInSampleRate
                    + ":" + transferTypeToString(mTransferType);
        }

        String getTestStateString() {
            int state = getTestState();
            switch (state) {
                case TESTSTATUS_NOT_RUN:
                    return " NOT TESTED";
                case TESTSTATUS_RUN:
                    if (mTestResults == null) {
                        // This can happen when the test sequence is cancelled.
                        return " NO RESULTS";
                    } else {
                        return hasPassed() ? " PASS" : " FAIL";
                    }
                case TESTSTATUS_BAD_START:
                    return " BAD START - Couldn't start streams";
                case TESTSTATUS_BAD_BUILD:
                    return " BAD BUILD - Couldn't open streams";
                case TESTSTATUS_BAD_ROUTING:
                    return " BAD ROUTE";
                case TESTSTATUS_BAD_ANALYSIS_CHANNEL:
                    return " BAD ANALYSIS CHANNEL";
                case TESTSTATUS_CANT_SET_MMAP:
                case TESTSTATUS_MISMATCH_MMAP: {
                    BadMMAPTestState errorData = (BadMMAPTestState) mTestStateData;
                    return errorData.buildErrorString(this);
                }
                case TESTSTATUS_BAD_SHARINGMODE: {
                    BadSharingTestState errorData = (BadSharingTestState) mTestStateData;
                    return errorData.buildErrorString(this);
                }
                default:
                    return " UNKNOWN STATE ID [" + state + "]";
            }
        }

        private void logBeginning() {
            Log.d(TAG, "BEGIN_SUB_TEST: " + getDescription() + ", " + audioApiToString(mApi));
        }

        private void logEnding() {
            Log.d(TAG, "END_SUB_TEST: " + getDescription()
                    + ", " + audioApiToString(mApi)
                    + "," + getTestStateString()); // has leading space!
        }

        //
        // Process
        //

        /**
         * Note: The caller unwinds the DuplexManager if the start fails.
         * @return a TESTSTATUS_ constant indicating the result.
         */
        private int startTestModule() {
            logBeginning();
            if (mOutDeviceInfo != null && mInDeviceInfo != null) {
                mRecording.clear();
                mAnalyzer.reset();
                mAnalyzer.setSampleRate(mInSampleRate);
                if (mAnalysisChannel < mInChannelCount) {
                    mAnalyzer.setInputChannel(mAnalysisChannel);
                } else {
                    Log.e(TAG, "Invalid analysis channel " + mAnalysisChannel
                            + " for " + mInChannelCount + " input signal.");
                    return setTestState(TESTSTATUS_BAD_ANALYSIS_CHANNEL, null);
                }

                // Player
                mDuplexAudioManager.setSources(mSourceProvider, mSinkProvider);
                mDuplexAudioManager.setPlayerRouteDevice(mOutDeviceInfo);
                mDuplexAudioManager.setPlayerSampleRate(mOutSampleRate);
                if (mOutChannelIndexMask != 0) {
                    mDuplexAudioManager.setPlayerChannelIndexMask(mOutChannelIndexMask);
                } else if (mOutChannelMask != 0) {
                    mDuplexAudioManager.setPlayerChannelMask(mOutChannelMask);
                } else {
                    mDuplexAudioManager.setNumPlayerChannels(mOutChannelCount);
                }
                mDuplexAudioManager.setPlayerSharingMode(mTransferType == TRANSFER_MMAP_EXCLUSIVE
                        ? BuilderBase.SHARING_MODE_EXCLUSIVE : BuilderBase.SHARING_MODE_SHARED);
                mDuplexAudioManager.setPlayerPerformanceMode(mOutPerformanceMode);
                mDuplexAudioManager.setPlayerAudioAttributes(mOutAudioAttributes);

                // Recorder
                mDuplexAudioManager.setRecorderRouteDevice(mInDeviceInfo);
                mDuplexAudioManager.setInputPreset(mInputPreset);
                mDuplexAudioManager.setEncoding(mEncoding);
                mDuplexAudioManager.setRecorderSampleRate(mInSampleRate);
                if (mInChannelIndexMask != 0) {
                    mDuplexAudioManager.setRecorderChannelIndexMask(mInChannelIndexMask);
                } else {
                    mDuplexAudioManager.setNumRecorderChannels(mInChannelCount);
                }
                mDuplexAudioManager.setRecorderSharingMode(mTransferType == TRANSFER_MMAP_EXCLUSIVE
                        ? BuilderBase.SHARING_MODE_EXCLUSIVE : BuilderBase.SHARING_MODE_SHARED);
                mDuplexAudioManager.setRecorderPerformanceMode(mInPerformanceMode);

                final boolean enableMMAP = mTransferType != TRANSFER_LEGACY;
                Globals.setMMapEnabled(enableMMAP);
                // This should never happen as MMAP TestModules will not get allocated
                // in the case that MMAP isn't supported on the device.
                // See addTestModule() and initialization of
                // mSupportsMMAP and mSupportsMMAPExclusive.
                if (Globals.isMMapEnabled() != enableMMAP) {
                    Log.d(TAG, "  Invalid MMAP request - " + getDescription());
                    Globals.setMMapEnabled(Globals.isMMapSupported());
                    return setTestState(TESTSTATUS_CANT_SET_MMAP,
                            new BadMMAPTestState(this, false, false));
                }
                try {
                    // Open the streams.
                    // Note AudioSources and AudioSinks get allocated at this point
                    int status = mDuplexAudioManager.buildStreams(mAudioApi, mAudioApi);
                    if ((status & DuplexAudioManager.DUPLEX_ERROR_CODE)
                            != DuplexAudioManager.DUPLEX_ERROR_NONE) {
                        Log.e(TAG, "  mDuplexAudioManager.buildStreams() failed. status:0x"
                                + Integer.toHexString(status));
                        int processStep = status & DuplexAudioManager.DUPLEX_ERROR_CODE;

                        boolean recorderFailed =
                                (status & DuplexAudioManager.DUPLEX_STREAM_ID
                                        & DuplexAudioManager.DUPLEX_RECORDER) != 0;
                        boolean playerFailed =
                                (status & DuplexAudioManager.DUPLEX_STREAM_ID
                                        & DuplexAudioManager.DUPLEX_PLAYER) != 0;

                        mDuplexAudioManager.unwind();

                        return setTestState(
                                (processStep & DuplexAudioManager.DUPLEX_ERR_BUILD)
                                        != DuplexAudioManager.DUPLEX_ERROR_NONE
                                        ? TESTSTATUS_BAD_START : TESTSTATUS_BAD_BUILD,
                                new TestStateData(this, playerFailed, recorderFailed));
                    }
                } finally {
                    // handle the failure here...
                    Globals.setMMapEnabled(Globals.isMMapSupported());
                }

                // (potentially) Adjust AudioSource parameters
                AudioSource audioSource = mSourceProvider.getActiveSource();

                // Set the sample rate for the source (the sample rate for the player gets
                // set in the DuplexAudioManager.Builder.
                audioSource.setSampleRate(mOutSampleRate);

                // Adjust the player frequency to match with the quantized frequency
                // of the analyzer.
                audioSource.setFreq((float) mAnalyzer.getAdjustedFrequency());

                mWaveView.setNumChannels(mInChannelCount);

                // Validate Sharing Mode
                boolean playerSharingModeVerified =
                        mDuplexAudioManager.isSpecifiedPlayerSharingMode();
                boolean recorderSharingModeVerified =
                        mDuplexAudioManager.isSpecifiedRecorderSharingMode();
                if (!playerSharingModeVerified || !recorderSharingModeVerified) {
                    Log.w(TAG, "  Invalid Sharing Mode - " + getDescription());
                    return setTestState(TESTSTATUS_BAD_SHARINGMODE,
                            new BadSharingTestState(this,
                                    !playerSharingModeVerified,
                                    !recorderSharingModeVerified));
                }

                // Validate MMAP
                boolean playerIsMMap = false;
                boolean recorderIsMMap = false;
                if (enableMMAP) {
                    // This is (should be) an MMAP stream
                    playerIsMMap = mDuplexAudioManager.isPlayerStreamMMap();
                    recorderIsMMap = mDuplexAudioManager.isRecorderStreamMMap();

                    if (!playerIsMMap && !recorderIsMMap) {
                        Log.w(TAG, "  Neither stream is MMAP - " + getDescription());
                        return setTestState(TESTSTATUS_MISMATCH_MMAP,
                                new BadMMAPTestState(this, !playerIsMMap, !recorderIsMMap));
                    }
                }

                int status = mDuplexAudioManager.start();
                boolean recorderFailed =
                        (status & DuplexAudioManager.DUPLEX_STREAM_ID
                                & DuplexAudioManager.DUPLEX_RECORDER) != 0;
                boolean playerFailed =
                        (status & DuplexAudioManager.DUPLEX_STREAM_ID
                                & DuplexAudioManager.DUPLEX_PLAYER) != 0;
                if ((status & DuplexAudioManager.DUPLEX_ERROR_CODE)
                        !=  DuplexAudioManager.DUPLEX_ERROR_NONE)  {
                    Log.e(TAG, "  Couldn't start duplex streams - " + getDescription());
                    mDuplexAudioManager.unwind();

                    return setTestState(TESTSTATUS_BAD_START,
                            new TestStateData(this, playerFailed, recorderFailed));
                }

                // Validate routing
                if (!mDuplexAudioManager.validateRouting()) {
                    Log.w(TAG, "  Invalid Routing - " + getDescription());
                    return setTestState(TESTSTATUS_BAD_ROUTING,
                            new TestStateData(this, playerFailed, recorderFailed));
                }

                BadMMAPTestState mmapState = null;
                if (enableMMAP && (!playerIsMMap || !recorderIsMMap)) {
                    // asked for MMAP, but at least one route is Legacy
                    if (!playerIsMMap) {
                        Log.w(TAG, "  Player stream isn't MMAP - " + getDescription());
                    }
                    if (!recorderIsMMap) {
                        Log.w(TAG, "  Recorder stream isn't MMAP - " + getDescription());
                    }
                    mmapState = new BadMMAPTestState(this, !playerIsMMap, !recorderIsMMap);
                }

                return setTestState(TESTSTATUS_RUN, mmapState);
            }

            return setTestState(TESTSTATUS_NOT_RUN, null);
        }

        int advanceTestPhase(int api) {
            return 0;
        }

        //
        // HTML Reporting
        //
        TextFormatter generateReport(TextFormatter textFormatter) {
            // Description
            textFormatter.openParagraph()
                    .appendText(getDescription());

            // Result
            int state = getTestState();
            if (state != TESTSTATUS_NOT_RUN) {
                textFormatter.appendBreak()
                        .openBold()
                        .appendText(getTestStateString())
                        .closeBold();
            }

            // Any Data?
            TestResults results = mTestResults;    // need this (potentially) below.
            TestStateData stateData = mTestStateData;
            if (results != null && stateData != null) {
                textFormatter.appendBreak()
                        .openTextColor("blue")
                        .appendText(stateData.buildErrorString(this))
                        .closeTextColor();
            }

            // Report Error
            String componentString =
                    stateData != null ?  " - " + stateData.buildComponentString() : "";

            if (hasRun() && hasError()) {
                textFormatter.appendBreak();
                switch (mTestStateCode) {
                    case TESTSTATUS_BAD_START -> {
                        textFormatter.openTextColor("red");
                        textFormatter.appendText("Error : Couldn't Start Stream" + componentString);
                        textFormatter.closeTextColor();
                    }
                    case TESTSTATUS_BAD_BUILD -> {
                        textFormatter.openTextColor("red");
                        textFormatter.appendText("Error : Couldn't Open Stream" + componentString);
                        textFormatter.closeTextColor();
                    }
                    case TESTSTATUS_BAD_ROUTING -> {
                        textFormatter.openTextColor("red");
                        textFormatter.appendText("Error : Invalid Route" + componentString);
                        textFormatter.closeTextColor();
                    }
                    case TESTSTATUS_BAD_ANALYSIS_CHANNEL -> {
                        textFormatter.openTextColor("red");
                        textFormatter.appendText("Error : Invalid Analysis Channel"
                                + componentString);
                        textFormatter.closeTextColor();
                    }
                    case TESTSTATUS_CANT_SET_MMAP -> {
                        textFormatter.openTextColor("red");
                        textFormatter.appendText("Error : Did not set MMAP mode - "
                                + transferTypeToSharingString(mTransferType) + componentString);
                        textFormatter.closeTextColor();
                    }
                    case TESTSTATUS_MISMATCH_MMAP -> {
                        textFormatter.openTextColor("blue");
                        textFormatter.appendText("Note : ");
                        BadMMAPTestState errorData = (BadMMAPTestState) mTestStateData;
                        String transferTypeString = transferTypeToSharingString(mTransferType);
                        if (errorData.mPlayerFailed) {
                            textFormatter.appendText(PLAYER_FAILED_TO_GET_STRING
                                    + transferTypeString);
                            textFormatter.appendBreak();
                            textFormatter.appendText(formatOutputAttributes());
                        }
                        if (errorData.mRecorderFailed) {
                            if (errorData.mPlayerFailed) {
                                textFormatter.appendBreak();
                            }
                            textFormatter.appendText(RECORDER_FAILED_TO_GET_STRING
                                    + transferTypeString);
                            textFormatter.appendBreak();
                            textFormatter.appendText(formatInputAttributes());
                        }
                        textFormatter.closeTextColor();
                    }
                    case TESTSTATUS_BAD_SHARINGMODE -> {
                        textFormatter.openTextColor("blue");
                        textFormatter.appendText("Note : ");
                        BadSharingTestState errorData =
                                (BadSharingTestState) mTestStateData;
                        String transferTypeString = transferTypeToSharingString(mTransferType);
                        if (errorData.mPlayerFailed) {
                            textFormatter.appendText(PLAYER_FAILED_TO_GET_STRING
                                    + transferTypeString);
                        }
                        if (errorData.mRecorderFailed) {
                            textFormatter.appendText(RECORDER_FAILED_TO_GET_STRING
                                    + transferTypeString);
                        }
                        textFormatter.appendBreak();
                        textFormatter.appendText(formatOutputAttributes());
                        textFormatter.closeTextColor();
                    }
                }
                textFormatter.closeTextColor();
            }

            // Results Data
            if (results != null) {
                // We (attempted to) run this module. Let's see how it turned out.
                // we can get null here if the test was cancelled
                Locale locale = Locale.getDefault();
                String maxMagString = String.format(
                        locale, "mag:%.5f ", results.mMaxMagnitude);
                String phaseJitterString = String.format(
                        locale, "jitter:%.5f ", results.mPhaseJitter);

                boolean passMagnitude = mAnalysisType == TYPE_SIGNAL_PRESENCE
                        ? results.mMaxMagnitude >= getMinSignalPassMagnitude()
                        : results.mMaxMagnitude <= MAX_XTALK_PASS_MAGNITUDE;

                // Values / Criteria
                // NOTE: The criteria is why the test passed or failed, not what
                // was needed to pass.
                // So, for a cross-talk test, "mag:0.01062 > 0.01000" means that the test
                // failed, because 0.01062 > 0.01000
                textFormatter.appendBreak();
                textFormatter.openTextColor(passMagnitude ? "black" : "red");
                if (mAnalysisType == TYPE_SIGNAL_PRESENCE) {
                    textFormatter.appendText(maxMagString
                            + String.format(locale,
                            passMagnitude ? " >= %.5f " : " < %.5f ",
                            getMinSignalPassMagnitude()));
                } else {
                    textFormatter.appendText(maxMagString
                            + String.format(locale,
                            passMagnitude ? " <= %.5f " : " > %.5f ",
                            MAX_XTALK_PASS_MAGNITUDE));
                }
                textFormatter.closeTextColor();

                if (mAnalysisType == TYPE_SIGNAL_PRESENCE) {
                    // Do we want a threshold value for jitter in crosstalk tests?
                    boolean passJitter =
                            results.mPhaseJitter <= MAX_SIGNAL_PASS_JITTER;
                    textFormatter.openTextColor(passJitter ? "black" : "red");
                    textFormatter.appendText(phaseJitterString
                            + String.format(locale, passJitter ? " <= %.5f" : " > %.5f",
                            MAX_SIGNAL_PASS_JITTER));
                    textFormatter.closeTextColor();
                } else {
                    textFormatter.appendText(phaseJitterString);
                }

                textFormatter.appendBreak();

                // "Prose" status messages
                textFormatter.openItalic();
                if (mAnalysisType == TYPE_SIGNAL_PRESENCE) {
                    if (results.mMaxMagnitude == 0.0) {
                        textFormatter.appendText("Dead Channel?");
                    } else if (results.mMaxMagnitude > 0.0
                            && results.mMaxMagnitude < getMinSignalPassMagnitude()) {
                        textFormatter.appendText("Low Gain or Volume.");
                    } else if (results.mPhaseJitter > MAX_SIGNAL_PASS_JITTER) {
                        // if the signal is absent or really low, the jitter will be high, so
                        // only call out a high jitter if there seems to be a reasonable signal.
                        textFormatter.appendText("Noisy or Corrupt Signal.");
                    }
                } else {
                    // TYPE_SIGNAL_ABSENCE
                    if (results.mMaxMagnitude > MAX_XTALK_PASS_MAGNITUDE) {
                        textFormatter.appendText("Cross Talk Failed. "
                                + "Crossed patch cables on interface?");
                    }
                }
                textFormatter.closeItalic();

                String savedFileMessage = getSavedFileMessage();
                if (savedFileMessage != null) {
                    textFormatter.appendBreak().appendText(savedFileMessage);
                }
            } else {
                // results == null
                textFormatter.appendBreak()
                        .openBold()
                        .appendText("Skipped.")
                        .closeBold();
            }

            textFormatter.closeParagraph();

            return textFormatter;
        }

        //
        // CTS VerifierReportLog stuff
        //
        // ReportLog Schema
        private static final String KEY_TEST_API = "test_api";
        private static final String KEY_TEST_STEP = "test_step";
        private static final String KEY_TEST_DESCRIPTION = "test_description";
        private static final String KEY_OUT_DEVICE_NAME = "out_device_name";
        private static final String KEY_OUT_DEVICE_TYPE = "out_device_type";
        private static final String KEY_OUT_DEVICE_RATE = "out_device_rate";
        private static final String KEY_OUT_DEVICE_CHANS = "out_device_chans";
        private static final String KEY_IN_DEVICE_NAME = "in_device_name";
        private static final String KEY_IN_DEVICE_TYPE = "in_device_type";
        private static final String KEY_IN_DEVICE_RATE = "in_device_rate";
        private static final String KEY_IN_DEVICE_CHANS = "in_device_chans";
        private static final String KEY_IN_PRESET = "in_preset";
        private static final String KEY_MAGNITUDE = "magnitude";
        private static final String KEY_MAX_MAGNITUDE = "max_magnitude";
        private static final String KEY_PHASE = "phase";
        private static final String KEY_PHASE_JITTER = "phase_jitter";
        private static final String KEY_CRITERIA_MAG = "criteria_magnitude";
        private static final String KEY_CRITERIA_JITTER = "criteria_jitter";

        //
        // CTS VerifierReportLog stuff
        public JSONObject toJson() throws JSONException {
            JSONObject moduleJson = new JSONObject();

            moduleJson.put(KEY_TEST_API, mApi);
            moduleJson.put(KEY_TEST_STEP, mModuleIndex);
            moduleJson.put(KEY_TEST_DESCRIPTION, getDescription());

            moduleJson.put(KEY_OUT_DEVICE_NAME, getOutDeviceName());
            moduleJson.put(KEY_OUT_DEVICE_TYPE, mOutDeviceType);
            moduleJson.put(KEY_OUT_DEVICE_RATE, mOutSampleRate);
            moduleJson.put(KEY_OUT_DEVICE_CHANS, mOutChannelCount);

            moduleJson.put(KEY_IN_DEVICE_NAME, getInDeviceName());
            moduleJson.put(KEY_IN_DEVICE_TYPE, mInDeviceType);
            moduleJson.put(KEY_IN_DEVICE_RATE, mInSampleRate);
            moduleJson.put(KEY_IN_DEVICE_CHANS, mInChannelCount);

            moduleJson.put(KEY_IN_PRESET, mInputPreset);

            if (mTestResults != null) {
                moduleJson.put(KEY_MAGNITUDE, mTestResults.mMagnitude);
                moduleJson.put(KEY_MAX_MAGNITUDE, mTestResults.mMaxMagnitude);
                moduleJson.put(KEY_PHASE, mTestResults.mPhase);
                moduleJson.put(KEY_PHASE_JITTER, mTestResults.mPhaseJitter);

                if (mAnalysisType == TYPE_SIGNAL_PRESENCE) {
                    moduleJson.put(KEY_CRITERIA_MAG, getMinSignalPassMagnitude());
                    moduleJson.put(KEY_CRITERIA_JITTER, MAX_SIGNAL_PASS_JITTER);
                } else {
                    moduleJson.put(KEY_CRITERIA_MAG, MAX_XTALK_PASS_MAGNITUDE);
                    // We don't have a criteria for jitter in cross-talk, so set it to negative
                    // to indicate that it was not used.
                    moduleJson.put(KEY_CRITERIA_JITTER, -1);
                }
            }

            return moduleJson;
        }
    }

    /*
     * TestResults
     */
    class TestResults {
        int mApi;
        double mMagnitude;
        double mMaxMagnitude;
        double mPhase;
        double mPhaseJitter;

        TestResults(int api, double magnitude, double maxMagnitude, double phase,
                    double phaseJitter) {
            mApi = api;
            mMagnitude = magnitude;
            mMaxMagnitude = maxMagnitude;
            mPhase = phase;
            mPhaseJitter = phaseJitter;
        }
    }

    abstract void gatherTestModules(TestManager testManager);

    abstract void postValidateTestDevices(int numValidTestModules);

    /*
     * TestManager
     */
    class TestManager {
        static final String TAG = "TestManager";

        // Audio Device Type ID -> TestProfile
        private ArrayList<TestModule> mTestModules = new ArrayList<TestModule>();

        public int mApi;

        private int    mPhaseCount;

        // which route are we running
        static final int TESTSTEP_NONE = -1;
        private int mTestStep = TESTSTEP_NONE;

        private volatile Timer mTimer;
        private final Object mTimerMutex = new Object();
        private boolean mTestHasBeenRun;
        private boolean mTestCanceledByUser;
        private boolean mIsTestModulesGathered = false;
        private int mTestStartDelayMillis = 0;

        private boolean mManualMode;

        public void setManualMode(boolean manualMode) {
            mManualMode = manualMode;
        }

        public void runNextTest() {
            advanceTestModule(); // Start the next test, if any.
            // Schedule the end of this test and the beginning of the next.
            synchronized (mTimerMutex) {
                if (mTimer != null) {
                    // Analyze data for the same amount of time for every test.
                    mTimer.schedule(new MyTimerTask(), ANALYSIS_TIME_MILLIS);
                }
            }
        }

        public void runPrevTest() {
            // We want to go back to the previous test.
            // mTestStep is the index of the test that just finished.
            if (mTestStep >= 0) {
                mTestModules.get(mTestStep).clearTestState();
                mTestStep--;
                if (mTestStep >= 0) {
                    mTestModules.get(mTestStep).clearTestState();
                    mTestStep--;
                }
            }
            runNextTest();
        }

        public void initializeTests() {
            // Get the test modules from the sub-class
            if (!mIsTestModulesGathered) {
                clearTestModules();
                gatherTestModules(this);
                mIsTestModulesGathered = true;
            }
            validateTestDevices();
            displayTestDevices();
        }

        public void setTestStartDelay(int delayMillis) {
            mTestStartDelayMillis = delayMillis;
        }

        public void cancelTest() {
            stopTest();
            displayTestDevices();
            mTestCanceledByUser = true;
            mTestHasBeenRun = false;
        }

        public void clearTestState() {
            mTestHasBeenRun = false;
            mTestCanceledByUser = false;
            for (TestModule module: mTestModules) {
                module.clearTestState();
            }
        }

        public void clearTestModules() {
            mTestModules.clear();
        }

        public void reset() {
            clearTestModules();
            mIsTestModulesGathered = false;
        }

        public boolean hasRun() {
            return mTestHasBeenRun;
        }

        private void addIndexedTestModule(TestModule module) {
            module.setModuleIndex(mTestModules.size());
            module.setApi(mApi);
            mTestModules.add(module);
        }

        public void addTestModule(TestModule module) {
            // Expand each module to four modules with different settings.

            try {
                // Legacy, NONE
                TestModule clonedModule = module.clone();
                module.setTransferType(TestModule.TRANSFER_LEGACY);
                // Test Performance Mode LowLatency for both Output and Input
                clonedModule.mOutPerformanceMode =
                        clonedModule.mInPerformanceMode = BuilderBase.PERFORMANCE_MODE_NONE;
                addIndexedTestModule(clonedModule);
            } catch (CloneNotSupportedException ex) {
                Log.e(TAG, "Couldn't clone TestModule - PERFORMANCE_MODE_NONE");
            }

            try {
                // Legacy, LOW_LATENCY
                TestModule clonedModule = module.clone();
                module.setTransferType(TestModule.TRANSFER_LEGACY);
                // Test Performance Mode LowLatency for both Output and Input
                clonedModule.mOutPerformanceMode = clonedModule.mInPerformanceMode =
                        BuilderBase.PERFORMANCE_MODE_LOWLATENCY;
                clonedModule.mSectionTitle = null;
                addIndexedTestModule(clonedModule);
            } catch (CloneNotSupportedException ex) {
                Log.e(TAG, "Couldn't clone TestModule - PERFORMANCE_MODE_LOWLATENCY");
            }

            // MMAP Modes - BuilderBase.PERFORMANCE_MODE_LOWLATENCY
            // Note: Java API doesn't support MMAP Modes
            if (mSupportsMMAP && mApi == TEST_API_NATIVE) {
                try {
                    // MMAP LOW_LATENCY, SHARED
                    TestModule moduleMMAP = module.clone();
                    moduleMMAP.setTransferType(TestModule.TRANSFER_MMAP_SHARED);
                    // Test Performance Mode LowLatency for both Output and Input
                    moduleMMAP.mOutPerformanceMode = moduleMMAP.mInPerformanceMode =
                            BuilderBase.PERFORMANCE_MODE_LOWLATENCY;
                    addIndexedTestModule(moduleMMAP);
                    moduleMMAP.mSectionTitle = null;
                } catch (CloneNotSupportedException ex) {
                    Log.e(TAG, "Couldn't clone TestModule - TRANSFER_MMAP_SHARED");
                }
            }

            // Note: Java API doesn't support MMAP Modes
            if (mSupportsMMAPExclusive && mApi == TEST_API_NATIVE) {
                try {
                    // MMAP LOW_LATENCY, EXCLUSIVE
                    TestModule moduleExclusive = module.clone();
                    moduleExclusive.setTransferType(TestModule.TRANSFER_MMAP_EXCLUSIVE);
                    // Test Performance Mode LowLatency for both Output and Input
                    moduleExclusive.mOutPerformanceMode = moduleExclusive.mInPerformanceMode =
                            BuilderBase.PERFORMANCE_MODE_LOWLATENCY;
                    addIndexedTestModule(moduleExclusive);
                    moduleExclusive.mSectionTitle = null;
                } catch (CloneNotSupportedException ex) {
                    Log.e(TAG, "Couldn't clone TestModule - TRANSFER_MMAP_EXCLUSIVE");
                }
            }
        }

        public void validateTestDevices() {
            // do we have the output device we need
            AudioDeviceInfo[] outputDevices =
                    mAudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            for (TestModule testModule : mTestModules) {
                testModule.mOutDeviceInfo = null;
                // Check to see if we have a (physical) device of this type
                for (AudioDeviceInfo devInfo : outputDevices) {
                    // Don't invalidate previously validated devices
                    // Tests that test multiple device instances (like USB headset/interface)
                    // need to remember what devices are valid after being disconnected
                    // in order to connect the next device instance.
                    if (testModule.mOutDeviceType == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                            && !mHasSpeaker) {
                        break;
                    } else if (testModule.mOutDeviceType == devInfo.getType()) {
                        testModule.mOutDeviceInfo = devInfo;
                        break;
                    }
                }
            }

            // do we have the input device we need
            AudioDeviceInfo[] inputDevices =
                    mAudioManager.getDevices(AudioManager.GET_DEVICES_INPUTS);
            for (TestModule testModule : mTestModules) {
                testModule.mInDeviceInfo = null;
                // Check to see if we have a (physical) device of this type
                for (AudioDeviceInfo devInfo : inputDevices) {
                    // Don't invalidate previously validated devices?
                    // See comment above.
                    if (testModule.mInDeviceType == AudioDeviceInfo.TYPE_BUILTIN_MIC
                            && !mHasMic) {
                        break;
                    } else if (testModule.mInDeviceType == devInfo.getType()) {
                        testModule.mInDeviceInfo = devInfo;
                        break;
                    }
                }
            }

            // Is the Transfer Mode valid for this API?
            for (TestModule testModule : mTestModules) {
                if (mApi == TEST_API_JAVA
                        && testModule.mTransferType != TestModule.TRANSFER_LEGACY) {
                    // MMAP transfer modes are not supported on JAVA
                    testModule.mInDeviceInfo = null;
                    testModule.mOutDeviceInfo = null;
                }
            }

            postValidateTestDevices(countValidTestModules());
        }

        public int getNumTestModules() {
            return mTestModules.size();
        }

        public int countValidTestModules() {
            int numValid = 0;
            for (TestModule testModule : mTestModules) {
                if (testModule.mOutDeviceInfo != null && testModule.mInDeviceInfo != null
                        // ignore MMAP Failures
                        && testModule.mTestStateCode != TestModule.TESTSTATUS_MISMATCH_MMAP
                        && testModule.mTestStateCode
                            != TestModule.TESTSTATUS_BAD_SHARINGMODE) {
                    numValid++;
                }
            }
            return numValid;
        }

        public int countValidOrPassedTestModules() {
            int numValid = 0;
            for (TestModule testModule : mTestModules) {
                if ((testModule.mOutDeviceInfo != null && testModule.mInDeviceInfo != null)
                        || testModule.hasPassed()) {
                    numValid++;
                }
            }
            return numValid;
        }

        public int countTestedTestModules() {
            int numTested = 0;
            for (TestModule testModule : mTestModules) {
                if (testModule.hasRun()) {
                    numTested++;
                }
            }
            return numTested;
        }

        public void displayTestDevices() {
            StringBuilder sb = new StringBuilder();
            sb.append("Tests:");
            int testStep = 0;
            for (TestModule testModule : mTestModules) {
                sb.append("\n");
                if (testModule.getSectionTitle() != null) {
                    sb.append("---" + testModule.getSectionTitle() + "---\n");
                }
                if (testStep == mTestStep) {
                    sb.append(">>>");
                }
                sb.append(testModule.getDescription());

                if (testStep == mTestStep) {
                    sb.append("<<<");
                }

                sb.append(testModule.getTestStateString());

                String savedFileMessage = testModule.getSavedFileMessage();
                if (savedFileMessage != null) {
                    sb.append("\n").append(savedFileMessage);
                }
                testStep++;
            }
            mRoutesTx.setText(sb.toString());

            showDeviceView();
        }

        public TestModule getActiveTestModule() {
            return mTestStep != TESTSTEP_NONE && mTestStep < mTestModules.size()
                    ? mTestModules.get(mTestStep)
                    : null;
        }

        private int countFailures() {
            int numFailed = 0;
            for (TestModule module : mTestModules) {
                if (module.hasRun() // can only fail if it has run
                        && (module.hasError() || !module.hasPassed())) {
                    // Ignore MMAP "Inconsistencies"
                    // (we didn't get an MMAP stream so we skipped the test)
                    if (module.mTestStateCode
                                != TestModule.TESTSTATUS_MISMATCH_MMAP
                            && module.mTestStateCode
                                != TestModule.TESTSTATUS_BAD_SHARINGMODE) {
                        numFailed++;
                    }
                }
            }
            return numFailed;
        }

        public int startTest(TestModule testModule) {
            if (mTestCanceledByUser) {
                return TestModule.TESTSTATUS_NOT_RUN;
            }

            if (mManualMode) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        showDeviceView();
                        mUtiltitiesHandler.setEnabled(false);
                    }
                });
            }

            return testModule.startTestModule();
        }

        private static final int MS_PER_SEC = 1000;
        private static final int ANALYSIS_TIME_MILLIS = 1000;

        class MyTimerTask extends TimerTask {
            @Override
            public void run() {
                completeTestStep(); // Finish the currently running test, if any.
                if (mManualMode) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            mNavigationRow.setVisibility(View.VISIBLE);
                            mPrevButton.setEnabled(mTestStep >= 0);
                            mNextButton.setEnabled(mTestStep + 1 < mTestModules.size());
                            if (mTestStep + 1 < mTestModules.size()) {
                                TestModule nextModule = mTestModules.get(mTestStep + 1);
                                if (mCurrentTestView != null) {
                                    mCurrentTestView.setText(
                                            "Pending: " + nextModule.getDescription());
                                }
                            } else {
                                if (mCurrentTestView != null) {
                                    mCurrentTestView.setText("All Tests Done");
                                }
                                mPrevButton.setEnabled(true);
                                mNextButton.setEnabled(false);
                                completeTest();
                            }
                        }
                    });
                    return;
                }
                runNextTest();
            }
        }

        public void startTest(int api) {
            showDeviceView();

            mApi = api;

            mTestStep = TESTSTEP_NONE;
            mTestCanceledByUser = false;

            mNavigationRow.setVisibility(View.GONE);

            mUtiltitiesHandler.setEnabled(false);
            synchronized (mTimerMutex) {
                mTimer = new Timer();
                mTimer.schedule(new MyTimerTask(), mTestStartDelayMillis);
            }
        }

        public void stopTest() {
            if (mTestStep != TESTSTEP_NONE) {
                mTestStep = TESTSTEP_NONE;

                synchronized (mTimerMutex) {
                    if (mTimer != null) {
                        mTimer.cancel();
                        mTimer = null;
                    }
                }
                mDuplexAudioManager.unwind();
            }
        }

        protected boolean calculatePass() {
            int numFailures = countFailures();
            int numUntested = countValidTestModules() - countTestedTestModules();
            return mTestHasBeenRun && !mTestCanceledByUser && numFailures == 0 && numUntested <= 0;
        }

        public void generateResultsText(TextFormatter formatter) {
            formatter.clear();
            formatter.openDocument();

            formatter.openHeading(3)
                    .appendText(getTestCategory())
                    .closeHeading(3);

            mTestManager.generateReport(formatter);

            formatter.openParagraph();
            formatter.appendText("Audio Test Version: " + Common.VERSION_CODE);
            formatter.appendBreak();
            formatter.appendText("Android SDK Version: " + Build.VERSION.SDK_INT);
            formatter.appendBreak();
            formatter.appendText("- " + Build.MANUFACTURER + " - " + Build.MODEL);
            formatter.appendBreak().appendBreak();

            int numFailures = countFailures();
            int numUntested = getNumTestModules() - countTestedTestModules();
            formatter.appendText("Failure Count: " + numFailures);
            formatter.appendBreak();
            formatter.appendText("Untested Paths: " + numUntested);

            if (numFailures == 0 && numUntested == 0) {
                formatter.appendBreak();
                formatter.appendText("All tests passed.");
            }
            formatter.closeParagraph();

            if (mTestCanceledByUser) {
                formatter.openParagraph();
                formatter.appendText("Test Canceled");
                formatter.appendBreak();

                formatter.openBold()
                        .appendText("Please run the test sequence to completion.")
                        .closeBold()
                        .appendBreak()
                        .appendBreak();
            }

            mTestHasBeenRun = !mTestCanceledByUser;
            boolean passEnabled = passBtnEnabled();
            getPassButton().setEnabled(passEnabled);

            if (passEnabled && numFailures != 0) {
                formatter.appendText("Although not all test modules passed, "
                        + "for this OS version you may press the ");
                formatter.openBold();
                formatter.appendText("PASS");
                formatter.closeBold();
                formatter.appendText(" button.");
                formatter.appendBreak();
                formatter.appendText("Note: In future versions, "
                        + "ALL test modules will be required to pass.");
                formatter.appendBreak();
            }

            if (passEnabled) {
                formatter.appendText("Press the ");
                formatter.openBold();
                formatter.appendText("PASS");
                formatter.closeBold();
                formatter.appendText(" button below to complete the test.");
                formatter.closeParagraph();
            }
            formatter.closeDocument();
        }

        public void completeTest() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    enableTestButtons(true, false);

                    mRoutesTx.setVisibility(View.GONE);
                    mWaveView.setVisibility(View.GONE);

                    updateResultsView();
                    showResultsView();

                    mUtiltitiesHandler.setEnabled(true);
                }
            });
        }

        public void completeTestStep() {
            if (mTestStep != TESTSTEP_NONE) {
                mDuplexAudioManager.unwind();
                // Give the audio system a chance to settle from the previous state
                // It is often the case that the Java API will not route to the specified
                // device if we teardown/startup too quickly. This sleep cirmumvents that.
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ex) {
                    Log.e(TAG, "sleep failed?");
                }

                TestModule testModule = getActiveTestModule();
                if (testModule != null) {
                    if (testModule.canRun()) {
                        testModule.setTestResults(mAnalyzer);
                        String message = saveWaveFile(testModule);
                        if (!testModule.hasPassed()) {
                            testModule.setSavedFileMessage(message);
                        } else {
                            testModule.setSavedFileMessage(null); // erase any old messages
                        }
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                displayTestDevices();
                                mWaveView.resetPersistentMaxMagnitude();
                            }
                        });
                    }
                    testModule.logEnding();
                }
            }
        }

        public void advanceTestModule() {
            Log.d(TAG, "advanceTestModule() user cancel:" + mTestCanceledByUser);
            if (mTestCanceledByUser) {
                // test shutting down. Bail.
                return;
            }

            while (++mTestStep < mTestModules.size()) {
                // update the display to show progress
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        displayTestDevices();
                        TestModule module = getActiveTestModule();
                        if (module != null && mCurrentTestView != null) {
                            mCurrentTestView.setText(module.getDescription());
                        }
                    }
                });

                // Scan until we find a TestModule that starts playing/recording
                TestModule testModule = mTestModules.get(mTestStep);
                Log.d(TAG, " - testModule: " + testModule.getModuleIndex());

                // Don't run if it has already been run. This to preserve (possible) error
                // codes from previous runs
                Log.d(TAG, " - hasRun:" + testModule.hasRun());
                if (!testModule.hasRun()) {
                    int status = startTest(testModule);
                    Log.d(TAG, " - status: " + status);
                    if (status == TestModule.TESTSTATUS_RUN) {
                        // Allow this test to run to completion.
                        Log.d(TAG, "Run Test Module:" + testModule.getDescription());
                        break;
                    }
                    Log.d(TAG, "Cancel Test Module:" + testModule.getDescription()
                            + " status:" + testModule.getTestStateString());
                    // Otherwise, playing/recording failed, look for the next TestModule
                    mDuplexAudioManager.unwind();
                    if (mManualMode) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (mCurrentTestView != null) {
                                    mCurrentTestView.setText(
                                            "Failed: " + testModule.getDescription());
                                }
                                mNavigationRow.setVisibility(View.VISIBLE);
                                mPrevButton.setEnabled(mTestStep >= 0);
                                mNextButton.setEnabled(mTestStep + 1 < mTestModules.size());
                            }
                        });
                        return;
                    }
                }
            }

            if (mTestStep >= mTestModules.size()) {
                stopTest();
                completeTest();
            }
        }

        TextFormatter generateReport(TextFormatter textFormatter) {
            textFormatter.openHeading(3);
            textFormatter.appendText("Test API: ");
            textFormatter.appendText(audioApiToString(mApi));
            textFormatter.closeHeading(3);

            for (TestModule module : mTestModules) {
                module.generateReport(textFormatter);
            }

            return textFormatter;
        }

        //
        // CTS VerifierReportLog stuff
        public JSONArray toJsonArray() throws JSONException {
            JSONArray tests = new JSONArray();
            for (TestModule module : mTestModules) {
                if (module.hasRun()) {
                    tests.put(module.toJson());
                }
            }
            return tests;
        }
    }

    /**
     * @return short name of the physical route
     */
    abstract String getRouteDescription();

    /**
     * Delete all the previously saved WAV files so the user does not
     * debug obsolete data.
     */
    public void deleteOldWaveFiles() {
        if (mRecordingDir.exists()) {
            File[] files = mRecordingDir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isFile()) {
                        if (!file.delete()) {
                            Log.e(TAG, "Failed to delete file: " + file.getAbsolutePath());
                        }
                    }
                }
            }
        }
    }

    private String saveWaveFile(TestModule testModule) {
        File waveFile =
                new File(
                        mRecordingDir,
                        String.format(
                                Locale.US,
                                "paths_%s_%03d.wav",
                                getRouteDescription(),
                                testModule.getModuleIndex()));

        float[] data = mRecording.readAll();
        int numSamples = data.length;
        if (numSamples > 0) {
            try {
                WaveFileWriter writer = new WaveFileWriter(waveFile);
                writer.setFrameRate(mAnalyzer.getSampleRate());
                writer.setBitsPerSample(24);
                writer.setSamplesPerFrame(testModule.mInChannelCount);
                writer.write(data);
                writer.close();
                return "Wrote " + numSamples + " samples to " + waveFile.getAbsolutePath();
            } catch (IOException e) {
                return "FAILED to save " + waveFile.getAbsolutePath()
                        + ", " + e.getMessage();
            }
        } else {
            return "No recorded data!";
        }
    }

    //
    // Process Handling
    //
    private void startTest(int api) {
        if (mDuplexAudioManager == null) {
            mDuplexAudioManager = new DuplexAudioManager(null, null);
        }

        enableTestButtons(false, true);
        getPassButton().setEnabled(false);
        deleteOldWaveFiles();

        mTestManager.startTest(api);
    }

    private void stopTest() {
        mTestManager.stopTest();
        mTestManager.displayTestDevices();
    }

    protected boolean calculatePass() {
        return mTestManagers.stream().anyMatch(TestManager::calculatePass);
    }

    protected TestStatus getStatus() {
        if (calculatePass()) {
            return TestStatus.TEST_STATUS_PASSED;
        } else if (!mIsHandheld || !hasPeripheralSupport() || mIsEmulator) {
            return TestStatus.TEST_STATUS_SKIPPED_UNSUPPORTED_DEVICE;
        } else if (hasRun() && grantAutoPass()) {
            return TestStatus.TEST_STATUS_PASSED_ON_COMPLETION;
        } else if (hasRun()) {
            return TestStatus.TEST_STATUS_FAILED;
        } else {
            return TestStatus.TEST_STATUS_NOT_RUN;
        }
    }

    private boolean hasRun() {
        return mTestManagers.stream().anyMatch(TestManager::hasRun);
    }

    protected abstract boolean hasPeripheralSupport();

    boolean passBtnEnabled() {
        return (hasRun() && calculatePass())
                || (hasRun() && grantAutoPass())
                || !hasPeripheralSupport()
                || !mIsHandheld
                || mIsEmulator;
    }

    void displayNonHandheldMessage() {
        mTextFormatter.clear();
        mTextFormatter.openDocument();
        mTextFormatter.openParagraph();
        mTextFormatter.appendText(getResources().getString(R.string.audio_exempt_nonhandheld));
        mTextFormatter.closeParagraph();

        mTextFormatter.closeDocument();
        mTextFormatter.put(mResultsView);
        showResultsView();
    }

    void displayEmulatorMessage() {
        mTextFormatter.clear();
        mTextFormatter.openDocument();
        mTextFormatter.openParagraph();
        mTextFormatter.appendText(getResources().getString(R.string.audio_exempt_emulator));
        mTextFormatter.closeParagraph();

        mTextFormatter.closeDocument();
        mTextFormatter.put(mResultsView);
        showResultsView();
    }

    //
    // PassFailButtons Overrides
    //
    @Override
    public boolean requiresReportLog() {
        return true;
    }

    //
    // CTS VerifierReportLog stuff
    //
    @Override
    public String getReportFileName() {
        return PassFailButtons.AUDIO_TESTS_REPORT_LOG_NAME;
    }

    @Override
    public void recordTestResults() {
        CtsVerifierReportLog reportLog = getReportLog();
        try {
            JSONArray tests = new JSONArray();
            for (TestManager manager : mTestManagers) {
                if (manager.hasRun()) {
                    JSONArray testsForManager = manager.toJsonArray();
                    for (int i = 0; i < testsForManager.length(); i++) {
                        tests.put(testsForManager.get(i));
                    }
                }
            }
            reportLog.addValues(KEY_DATAPATHS, tests);
            reportLog.addValue(
                    KEY_STATUS,
                    getStatus().name(),
                    ResultType.NEUTRAL,
                    ResultUnit.NONE);
        } catch (JSONException e) {
            Log.e(TAG, "Failed to generate JSON report.", e);
        }
        reportLog.submit();
    }

    private static String getTimestampString() {
        DateFormat df = DateFormat.getDateTimeInstance();
        Date now = Calendar.getInstance().getTime();
        return "[" + df.format(now) + "]";
    }

    private void shareResults() {
        if (mTextFormatter != null) {
            Intent sharingIntent = new Intent(android.content.Intent.ACTION_SEND);
            sharingIntent.setType("text/text");

            String subjectText = "CTS Verifier - Results " + getTestCategory()
                    + " " + getTimestampString();

            sharingIntent.putExtra(android.content.Intent.EXTRA_SUBJECT, subjectText);

            // Regenerate the results in text-only format
            PlainTextFormatter formatter = new PlainTextFormatter();
            mTestManager.generateResultsText(formatter);
            sharingIntent.putExtra(android.content.Intent.EXTRA_TEXT, formatter.toString());

            // Put up the chooser
            startActivity(Intent.createChooser(sharingIntent, "Share using:"));
        }
    }

    protected void setManualMode(boolean manualMode) {
        mIsManualMode = manualMode;
        updateManualModeUI();
        if (mTestManager != null) {
            mTestManager.setManualMode(mIsManualMode);
            mTestManager.reset();
            mTestManager.initializeTests();
        }
    }

    private void updateManualModeUI() {
        if (mNavigationRow != null) {
            mNavigationRow.setVisibility(mIsManualMode ? View.VISIBLE : View.GONE);
        }
    }

    //
    // AudioMultiApiActivity Overrides
    //
    @Override
    public void onApiChange(int api) {
        // Stop all listening and playing before switching APIs
        stopTest();
        mAudioManager.unregisterAudioDeviceCallback(mConnectListener);
        mTestManager = mTestManagers.get(api);
        mTestManager.setManualMode(mIsManualMode);
        mAudioManager.registerAudioDeviceCallback(mConnectListener, null);
        mTestManager.validateTestDevices();
        mResultsView.invalidate();
        getPassButton().setEnabled(passBtnEnabled());

        mTestManager.initializeTests();
    }

    //
    // View.OnClickHandler
    //
    @Override
    public void onClick(View view) {
        int id = view.getId();
        if (id == R.id.audio_datapaths_start) {
            startTest(mActiveTestAPI);
        } else if (id == R.id.audio_datapaths_next) {
            mNavigationRow.setVisibility(View.GONE);
            mTestManager.runNextTest();
        } else if (id == R.id.audio_datapaths_prev) {
            mNavigationRow.setVisibility(View.GONE);
            mTestManager.runPrevTest();
        } else if (id == R.id.audio_datapaths_cancel) {
            mTestManager.cancelTest();
            mTestManager.completeTest();
        } else if (id == R.id.audio_datapaths_clearresults) {
            mTestManager.clearTestState();
            getPassButton().setEnabled(passBtnEnabled());
            mTestManager.displayTestDevices();
        } else if (id == R.id.audio_datapaths_shareresults) {
            shareResults();
        } else if (id == R.id.audio_datapaths_showresults) {
            updateResultsView();
            showResultsView();
        } else if (id == R.id.audioJavaApiBtn || id == R.id.audioNativeApiBtn) {
            super.onClick(view);
            stopTest();
            showDeviceView();
            mTestManager.displayTestDevices();
        }
    }

    //
    // (MegaAudio) AppCallback overrides
    //
    @Override
    public void onDataReady(float[] audioData, int numFrames) {
        TestModule testModule = mTestManager.getActiveTestModule();
        if (testModule != null) {
            mRecording.write(audioData, 0, testModule.mInChannelCount * numFrames);
            mAnalyzer.analyzeBuffer(audioData, testModule.mInChannelCount, numFrames);
            mWaveView.setPCMFloatBuff(audioData, testModule.mInChannelCount, numFrames);
        }
    }

    //
    // AudioDeviceCallback overrides
    //
    private class AudioDeviceConnectionCallback extends AudioDeviceCallback {
        void stateChangeHandler() {
            Log.d(TAG, "  stateChangeHandler()");
            mTestManager.validateTestDevices();
            if (!mIsHandheld) {
                displayNonHandheldMessage();
                getPassButton().setEnabled(true);
            } else if (mIsEmulator) {
                displayEmulatorMessage();
                getPassButton().setEnabled(true);
            } else {
                showDeviceView();
                mTestManager.displayTestDevices();
                if (mTestManager.hasRun()) {
                    getPassButton().setEnabled(passBtnEnabled());
                }
            }
        }

        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            Log.d(TAG, "onAudioDevicesAdded()");
            stateChangeHandler();
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            Log.d(TAG, "onAudioDevicesRemoved()");
            stateChangeHandler();
        }
    }
}
