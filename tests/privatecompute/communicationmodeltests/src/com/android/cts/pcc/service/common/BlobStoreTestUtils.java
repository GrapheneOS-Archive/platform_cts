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
package com.android.cts.pcc.service.common;

import android.app.blob.BlobHandle;
import android.app.blob.BlobStoreManager;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class BlobStoreTestUtils {
    private static final String TAG = "BlobStoreTestUtils";

    public static final String BLOB_DATA_STRING = "PCC_BLOB_DATA_FOR_EGRESS_TEST";
    public static final String BLOB_LABEL = "PCC Egress Test Blob";
    public static final long BLOB_EXPIRY_TIME = 0L;
    public static final String BLOB_TAG = "pcc_egress_test_tag";

    /** Returns dummy test blob data with suffix for isolation */
    public static byte[] getTestBlobData(String suffix) {
        return (BLOB_DATA_STRING + "_" + suffix).getBytes(StandardCharsets.UTF_8);
    }

    /** Returns a dummy blob handle with suffix for isolation. */
    public static BlobHandle getTestBlobHandle(String suffix) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(getTestBlobData(suffix));
        return BlobHandle.createWithSha256(
                digest, BLOB_LABEL + "_" + suffix, BLOB_EXPIRY_TIME, BLOB_TAG + "_" + suffix);
    }

    /**
     * Helper to attempt to read and lease the test blob, returning whether it was allowed. Only
     * catches SecurityException as a valid 'blocked' state. Other exceptions will propagate.
     */
    public static boolean tryReadBlob(BlobStoreManager blobStoreManager, String suffix)
            throws Exception {
        BlobHandle blobHandle = getTestBlobHandle(suffix);
        try {
            try (ParcelFileDescriptor pfd = blobStoreManager.openBlob(blobHandle)) {
                blobStoreManager.acquireLease(blobHandle, "Test lease reason", BLOB_EXPIRY_TIME);
                blobStoreManager.releaseLease(blobHandle);
                return true;
            }
        } catch (SecurityException e) {
            Log.i(TAG, "Access blocked : " + e.getMessage());
            return false;
        }
    }

    /** Helper to commit the test blob and allow public access. */
    public static void commitBlob(BlobStoreManager blobStoreManager, String suffix)
            throws Exception {
        BlobHandle blobHandle = getTestBlobHandle(suffix);
        byte[] blobData = getTestBlobData(suffix);

        // Check if already exists and is accessible
        try (ParcelFileDescriptor pfd = blobStoreManager.openBlob(blobHandle)) {
            return;
        } catch (SecurityException e) {
            // Expected if it doesn't exist yet, proceed to commit
            Log.i(TAG, "Blob does not exist yet, proceeding to commit");
        }

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            long sessionId = blobStoreManager.createSession(blobHandle);
            try (BlobStoreManager.Session session = blobStoreManager.openSession(sessionId)) {
                try (OutputStream out =
                        new ParcelFileDescriptor.AutoCloseOutputStream(
                                session.openWrite(0, blobData.length))) {
                    out.write(blobData);
                }

                // Set public access so other apps can read it
                session.allowPublicAccess();

                // Commit and wait
                CompletableFuture<Integer> commitResult = new CompletableFuture<>();
                session.commit(executor, commitResult::complete);

                int result = commitResult.get(10, TimeUnit.SECONDS);
                if (result != 0) { // 0 is success
                    throw new IllegalStateException("Commit failed with status: " + result);
                }
            }

            // Verify we can read it back ourselves
            try (ParcelFileDescriptor pfd = blobStoreManager.openBlob(blobHandle)) {
                // do nothing; an exception should not be thrown
            }
            Log.i(TAG, "Blob committed and verified successfully");
        } finally {
            executor.shutdown();
        }
    }
}
