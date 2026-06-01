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

package com.android.cts.verifier.audio.reportlog;

import com.android.cts.verifier.audio.audiolib.ListenerRegistry;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

/**
 * Centralized observable state container managing the active AudioTestInfo instance and its listener
 * registry. Encapsulates listener registration and state mutation under the formal TestInfoListener
 * interface.
 */
public class AudioTestInfoManager {
    private AudioTestInfo mTestInfo;
    private final ListenerRegistry<TestInfoListener> mRegistry =
            new ListenerRegistry<>(TestInfoListener.class);

    public interface TestInfoListener {
        void onTestInfoChanged(AudioTestInfo newInfo);
    }

    public AudioTestInfoManager(String testName, String displayMode, AudioTestHarness testHarness) {
        mTestInfo =
                AudioTestInfo.newBuilder()
                        .setTestName(testName)
                        .setDisplayMode(displayMode)
                        .setTestHarness(testHarness)
                        .setTestStatus(TestStatus.TEST_STATUS_UNSPECIFIED)
                        .build();
    }

    public void addListener(TestInfoListener listener) {
        mRegistry.addListener(listener);
    }

    public void removeListener(TestInfoListener listener) {
        mRegistry.removeListener(listener);
    }

    public AudioTestInfo getTestInfo() {
        return mTestInfo;
    }

    public void setTestInfo(AudioTestInfo testInfo) {
        mTestInfo = testInfo;
        mRegistry.getDispatcher().onTestInfoChanged(testInfo);
    }
}
