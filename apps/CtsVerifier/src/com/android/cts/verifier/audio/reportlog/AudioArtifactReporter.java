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

import android.content.Context;
import android.util.Log;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;

import java.io.File;

/** Interface contract for tests that generate physical debug assets (WAV files, plots, etc.). */
public interface AudioArtifactReporter {
    String TAG = AudioArtifactReporter.class.getSimpleName();
    String ROOT_DIR_NAME = "verifierWaves";

    /** Optional contract allowing subclasses to define test group isolation. */
    default String getTestGroup() {
        return "";
    }

    /**
     * Retrieves the active Context associated with this reporter. Defaults to casting self to
     * Context.
     *
     * <p>Implementors must either be an instance of {@link Context} (such as an Activity) or
     * override this method to provide an explicit Context.
     *
     * @return The active Context.
     */
    default Context getReporterContext() {
        if (this instanceof Context) {
            return (Context) this;
        }
        throw new IllegalStateException(
                "AudioArtifactReporter implementer must be a Context or override"
                        + " getReporterContext() to provide one.");
    }

    /**
     * Retrieves the artifacts root directory. Defaults to the device's external files directory
     * verifierWaves folder. Subclasses or implementors can override this method to redirect where
     * the artifacts folder structure is resolved.
     *
     * @return The artifacts root directory.
     */
    default File getArtifactsRootDir() {
        // It resolves to /sdcard/Android/data/com.android.cts.verifier/files/verifierWaves
        return new File(getReporterContext().getExternalFilesDir(null), ROOT_DIR_NAME);
    }

    /**
     * Resolves the target directory where test artifacts (such as WAV files, frequency plots, etc.)
     * should be stored on the device.
     *
     * <p>The resolved path structure compiles as follows: {@code
     * {getArtifactsRootDir()}/{TestHarness}/{TestGroup (if present)}/{TestName}/{DisplayMode}}
     *
     * @param testInfo The core test metadata container.
     * @return The resolved File object pointing to the directory.
     */
    default File getArtifactDir(AudioTestInfo testInfo) {
        String group = getTestGroup();
        File root = getArtifactsRootDir();
        File dir = new File(root, testInfo.getTestHarness().name());
        if (group != null && !group.isEmpty()) {
            dir = new File(dir, group);
        }
        dir = new File(dir, testInfo.getTestName());
        dir = new File(dir, testInfo.getDisplayMode());
        return dir;
    }

    /** Clears all files and subdirectories recursively inside the test artifact directory. */
    default void clearArtifacts(AudioTestInfo testInfo) {
        File dir = getArtifactDir(testInfo);
        Log.i(TAG, "clearArtifacts: clearing directory " + dir.getAbsolutePath());
        deleteRecursive(dir, false /* deleteSelf */);
    }

    private void deleteRecursive(File file, boolean deleteSelf) {
        if (file.isDirectory()) {
            File[] files = file.listFiles();
            if (files != null) {
                for (File child : files) {
                    deleteRecursive(child, true /* deleteSelf */);
                }
            }
        }
        if (deleteSelf && file.exists()) {
            if (!file.delete()) {
                Log.e(TAG, "deleteRecursive: Failed to delete: " + file.getAbsolutePath());
            }
        }
    }
}
