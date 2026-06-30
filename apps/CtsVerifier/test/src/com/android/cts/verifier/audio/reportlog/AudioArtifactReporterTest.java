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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;

import java.io.File;

@RunWith(AndroidJUnit4.class)
public class AudioArtifactReporterTest {

    @Rule public TemporaryFolder mTempFolder = new TemporaryFolder();

    private static class MockArtifactReporter implements AudioArtifactReporter {
        private final String mGroup;
        private final File mMockSdcard;

        MockArtifactReporter(String group, File mockSdcard) {
            mGroup = group;
            mMockSdcard = mockSdcard;
        }

        @Override
        public String getTestGroup() {
            return mGroup;
        }

        @Override
        public File getArtifactsRootDir() {
            return mMockSdcard;
        }
    }

    @Test
    public void testGetArtifactDir_noGroup() {
        AudioTestInfo info =
                AudioTestInfo.newBuilder()
                        .setTestName("mock_flat_test")
                        .setDisplayMode("unfolded")
                        .setTestHarness(AudioTestHarness.MANUAL)
                        .build();

        MockArtifactReporter reporter = new MockArtifactReporter("", mTempFolder.getRoot());
        File artifactDir = reporter.getArtifactDir(info);

        String expectedSubstring = "/MANUAL/mock_flat_test/unfolded";
        assertTrue(
                "Unexpected path: " + artifactDir.getPath(),
                artifactDir.getPath().endsWith(expectedSubstring));
    }

    @Test
    public void testGetArtifactDir_withGroup() {
        AudioTestInfo info =
                AudioTestInfo.newBuilder()
                        .setTestName("mock_group_test")
                        .setDisplayMode("folded")
                        .setTestHarness(AudioTestHarness.AUDIO_RTS_RIG_V1)
                        .build();

        MockArtifactReporter reporter =
                new MockArtifactReporter("test_group_42", mTempFolder.getRoot());
        File artifactDir = reporter.getArtifactDir(info);

        String expectedSubstring = "/AUDIO_RTS_RIG_V1/test_group_42/mock_group_test/folded";
        assertTrue(
                "Unexpected path: " + artifactDir.getPath(),
                artifactDir.getPath().endsWith(expectedSubstring));
    }

    @Test
    public void testClearArtifacts() throws Exception {
        AudioTestInfo info =
                AudioTestInfo.newBuilder()
                        .setTestName("clear_test")
                        .setDisplayMode("folded")
                        .setTestHarness(AudioTestHarness.MANUAL)
                        .build();

        MockArtifactReporter reporter = new MockArtifactReporter("", mTempFolder.getRoot());
        File artifactDir = reporter.getArtifactDir(info);
        assertTrue(artifactDir.mkdirs());

        // Create some temp mock files inside the directory
        File file1 = new File(artifactDir, "test1.wav");
        File file2 = new File(artifactDir, "test2.jpg");
        assertTrue(file1.createNewFile());
        assertTrue(file2.createNewFile());
        assertTrue(file1.exists());
        assertTrue(file2.exists());

        // Create nested sub-directory and file
        File subDir = new File(artifactDir, "sub_folder");
        assertTrue(subDir.mkdir());
        File subFile = new File(subDir, "nested_file.wav");
        assertTrue(subFile.createNewFile());
        assertTrue(subDir.exists());
        assertTrue(subFile.exists());

        // Execute purge action
        reporter.clearArtifacts(info);

        // Verify files and sub-directory are deleted, but parent directory remains
        assertFalse(file1.exists());
        assertFalse(file2.exists());
        assertFalse(subFile.exists());
        assertFalse(subDir.exists());
        assertTrue(artifactDir.exists());
    }

    private static class MockContextReporter extends android.content.ContextWrapper
            implements AudioArtifactReporter {
        MockContextReporter(Context base) {
            super(base);
        }
    }

    @Test
    public void testGetReporterContext_throwsException() {
        MockArtifactReporter reporter = new MockArtifactReporter("", mTempFolder.getRoot());
        IllegalStateException ex =
                assertThrows(IllegalStateException.class, () -> reporter.getReporterContext());
        assertTrue(ex.getMessage().contains("AudioArtifactReporter implementer must be a Context"));
    }

    @Test
    public void testGetReporterContext_returnsContext() {
        Context appContext = ApplicationProvider.getApplicationContext();
        MockContextReporter reporter = new MockContextReporter(appContext);
        Context result = reporter.getReporterContext();
        assertNotNull(result);
        assertEquals(reporter, result);
    }
}
