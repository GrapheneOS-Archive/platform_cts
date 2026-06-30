/*
 * Copyright 2026 The Android Open Source Project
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

package android.sharesheet.cts;

import android.app.Instrumentation;
import android.content.Context;
import android.util.Log;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiDevice;
import java.io.File;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.junit.rules.TestWatcher;
import org.junit.runner.Description;

public class UiStateDumpTestWatcher extends TestWatcher {
    private final String mTag;
    private String mCurrentTestName;
    private File mDebugDumpDir;

    public UiStateDumpTestWatcher(String tag) {
        mTag = tag;
    }

    @Override
    protected void starting(Description description) {
        mCurrentTestName = description.getMethodName();
    }

    @Override
    protected void failed(Throwable e, Description description) {
        captureDebugState("failure");
    }

    @Override
    protected void succeeded(Description description) {
        clearDebugFilesForCurrentTest();
    }

    private void captureDebugState(String stepName) {
        if (mCurrentTestName == null) {
            Log.w(mTag, "Test name is not set, skipping debug capture");
            return;
        }
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        File dir = ensureDebugDumpDir(instrumentation);
        if (dir == null) {
            return;
        }

        String timestamp =
                LocalDateTime.now(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS", Locale.US));
        String baseName = mCurrentTestName + "_" + stepName + "_" + timestamp;

        UiDevice device = UiDevice.getInstance(instrumentation);
        captureScreenshot(device, dir, baseName);
        captureWindowHierarchy(device, dir, baseName);
    }

    private void captureScreenshot(UiDevice device, File dir, String baseName) {
        try {
            File screenshotFile = new File(dir, baseName + "_screenshot.png");
            device.takeScreenshot(screenshotFile);
        } catch (Throwable t) {
            Log.e(mTag, "Failed to capture screenshot: " + baseName, t);
        }
    }

    private void captureWindowHierarchy(UiDevice device, File dir, String baseName) {
        try {
            File dumpFile = new File(dir, baseName + "_hierarchy.xml");
            device.dumpWindowHierarchy(dumpFile);
        } catch (Throwable t) {
            Log.e(mTag, "Failed to capture window hierarchy: " + baseName, t);
        }
    }

    private File ensureDebugDumpDir(Instrumentation instrumentation) {
        Context context = instrumentation.getTargetContext();
        synchronized (this) {
            if (mDebugDumpDir == null) {
                mDebugDumpDir = context.getExternalCacheDir();
            }
        }
        try {
            if (!mDebugDumpDir.exists() && !mDebugDumpDir.mkdirs()) {
                Log.e(mTag, "Failed to create directory: " + mDebugDumpDir);
                return null;
            }
            return mDebugDumpDir;
        } catch (Throwable t) {
            Log.e(mTag, "Error creating debug directory: " + mDebugDumpDir, t);
            return null;
        }
    }

    private void clearDebugFilesForCurrentTest() {
        try {
            if (mDebugDumpDir != null) {
                deleteDirectoryQuietly(mDebugDumpDir);
            }
        } catch (Throwable t) {
            Log.e(mTag, "Failed to clear debug files for test: " + mCurrentTestName, t);
        }
    }

    private static void deleteDirectoryQuietly(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        try {
            if (file.isDirectory()) {
                File[] children = file.listFiles();
                if (children != null) {
                    for (File child : children) {
                        deleteDirectoryQuietly(child);
                    }
                }
            }
            file.delete();
        } catch (Throwable t) {
            Log.e("ScrennshotTestWatcher", "Failed to delete: " + file, t);
        }
    }
}
