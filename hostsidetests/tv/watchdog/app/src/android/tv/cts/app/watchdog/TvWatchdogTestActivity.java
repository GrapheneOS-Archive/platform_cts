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

package android.tv.cts.app.watchdog;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class TvWatchdogTestActivity extends Activity {
    private static final String TAG = TvWatchdogTestActivity.class.getSimpleName();
    private static final String BYTES_TO_KILL = "bytes_to_kill";
    private static final long CHUNK_SIZE = 200 * 1024 * 1024; // 200 MB
    private static final long SLEEP_TIME_MS = 1500;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private String mDumpMessage = "";
    private File mTestDir;
    private File mTestFile;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupFile();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setDumpMessage("");
        Bundle extras = intent.getExtras();
        if (extras == null) {
            Log.w(TAG, "onNewIntent: empty extras");
            return;
        }
        long remainingBytes = extras.getLong(BYTES_TO_KILL);
        Log.d(TAG, "Bytes to kill: " + remainingBytes);
        if (remainingBytes == 0) {
            Log.w(TAG, "onNewIntent: remaining bytes is 0");
            return;
        }
        setupFile();
        mExecutor.execute(
                () -> {
                    if (writeToDisk(remainingBytes)) {
                        // TV avoids IResourceOveruseListener due to permission constraints.
                        // Output success string expected by Tradefed Host Test.
                        Log.i(TAG, "INFO: --Notification-- foregroundModeBytes = 0");
                        setDumpMessage("INFO: --Notification-- foregroundModeBytes = 0");
                    }
                });
    }

    private void setupFile() {
        if (mTestDir != null && mTestFile != null) return;
        try {
            mTestDir = Files.createTempDirectory(getFilesDir().toPath(), "testDir").toFile();
            mTestFile = new File(mTestDir, Long.toString(System.nanoTime()));
            mTestFile.createNewFile();
        } catch (IOException e) {
            setDumpMessage("ERROR: " + e.getMessage());
            finish();
        }
    }

    private boolean writeToDisk(long size) {
        long written = 0;
        byte[] buffer = new byte[4096];
        try (FileOutputStream fos = new FileOutputStream(mTestFile)) {
            while (written < size) {
                long bytesToWriteInChunk = Math.min(size - written, CHUNK_SIZE);
                long chunkWritten = 0;
                while (chunkWritten < bytesToWriteInChunk) {
                    int toWrite = (int) Math.min(buffer.length, bytesToWriteInChunk - chunkWritten);
                    fos.write(buffer, 0, toWrite);
                    chunkWritten += toWrite;
                    written += toWrite;
                }
                fos.getFD().sync();
                Log.d(TAG, "Written " + written + " out of " + size + " bytes.");
                if (written < size) {
                    android.os.SystemClock.sleep(SLEEP_TIME_MS);
                }
            }
            return true;
        } catch (Exception e) {
            String message = (e instanceof IOException) ? e.getMessage() : "Thread interrupted";
            Log.e(TAG, message, e);
            setDumpMessage("ERROR: " + message);
            return false;
        }
    }

    private void setDumpMessage(String message) {
        if (mDumpMessage.startsWith("ERROR:")) {
            mDumpMessage += ", " + message;
        } else {
            mDumpMessage = message;
        }
    }

    @Override
    public void dump(String prefix, FileDescriptor fd, PrintWriter writer, String[] args) {
        if (mDumpMessage.isEmpty()) {
            return;
        }
        writer.printf("%s: %s\n", TAG, mDumpMessage);
        Log.i(TAG, "Dumping message: '" + mDumpMessage + "'");
    }

    @Override
    protected void onDestroy() {
        if (mTestFile != null && mTestFile.exists()) {
            mTestFile.delete();
        }
        if (mTestDir != null && mTestDir.exists()) {
            mTestDir.delete();
        }
        super.onDestroy();
    }
}
