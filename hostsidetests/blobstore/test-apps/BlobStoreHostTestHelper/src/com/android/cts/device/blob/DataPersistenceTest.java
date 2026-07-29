/*
 * Copyright (C) 2020 The Android Open Source Project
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
package com.android.cts.device.blob;

import static com.google.common.truth.Truth.assertThat;

import android.app.blob.BlobHandle;
import android.app.blob.BlobStoreManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.ParcelFileDescriptor;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.ShellIdentityUtils;
import com.android.utils.blob.FakeBlobData;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class DataPersistenceTest extends BaseBlobStoreDeviceTest {

    private static final String KEY_SESSION_ID_EMPTY = "session_empty";
    private static final String KEY_SESSION_ID_PARTIAL = "session_partial";

    private static final String PREFIX_PARTIAL = "partial_";
    private static final String PREFIX_COMMITTED = "committed_";

    private static final String BLOB_DATA_EMPTY_FILE_NAME = "test_blob_data_empty";
    private static final String BLOB_DATA_PARTIAL_FILE_NAME = "test_blob_data_partial";
    private static final String BLOB_DATA_COMMITTED_FILE_NAME = "test_blob_data_committed";

    private static final String LEASE_DESCRIPTION = "test desc";

    private static final long BLOB_SIZE_EMPTY_BYTES = 100 * 1024L;
    private static final long BLOB_SIZE_PARTIAL_BYTES = 1 * 1024 * 1024L;
    private static final long BLOB_SIZE_COMMITTED_BYTES = 1 * 1024 * 1024L;

    @Test
    public void testStageSessionsAndLeases() throws Exception {
        // 1. Stage Empty Session (created, no data written)
        final FakeBlobData blobDataEmpty =
                new FakeBlobData.Builder(mContext)
                        .setRandomSeed(21)
                        .setFileName(BLOB_DATA_EMPTY_FILE_NAME)
                        .setFileSize(BLOB_SIZE_EMPTY_BYTES)
                        .build();
        blobDataEmpty.prepare();
        final long sessionIdEmpty = createSession(blobDataEmpty.getBlobHandle());
        assertThat(sessionIdEmpty).isGreaterThan(0L);
        writeSessionIdToDisk(KEY_SESSION_ID_EMPTY, sessionIdEmpty);

        // 2. Stage Partial Session (created, partial data written)
        final FakeBlobData blobDataPartial =
                new FakeBlobData.Builder(mContext)
                        .setRandomSeed(22)
                        .setFileName(BLOB_DATA_PARTIAL_FILE_NAME)
                        .setFileSize(BLOB_SIZE_PARTIAL_BYTES)
                        .build();
        blobDataPartial.prepare();
        final long sessionIdPartial = createSession(blobDataPartial.getBlobHandle());
        assertThat(sessionIdPartial).isGreaterThan(0L);
        try (BlobStoreManager.Session session = mBlobStoreManager.openSession(sessionIdPartial)) {
            blobDataPartial.writeToSession(session, 0, PARTIAL_FILE_LENGTH_BYTES);
        }
        writeSessionIdToDisk(KEY_SESSION_ID_PARTIAL, sessionIdPartial);
        writeBlobHandleToDisk(PREFIX_PARTIAL, blobDataPartial.getBlobHandle());

        // 3. Stage Committed Session & Lease acquired
        final FakeBlobData blobDataCommitted =
                new FakeBlobData.Builder(mContext)
                        .setRandomSeed(23)
                        .setFileName(BLOB_DATA_COMMITTED_FILE_NAME)
                        .setFileSize(BLOB_SIZE_COMMITTED_BYTES)
                        .build();
        blobDataCommitted.prepare();
        final long sessionIdCommitted = createSession(blobDataCommitted.getBlobHandle());
        assertThat(sessionIdCommitted).isGreaterThan(0L);
        try (BlobStoreManager.Session session = mBlobStoreManager.openSession(sessionIdCommitted)) {
            blobDataCommitted.writeToSession(session, 0, blobDataCommitted.getFileSize());
            final CompletableFuture<Integer> callback = new CompletableFuture<>();
            session.commit(mContext.getMainExecutor(), callback::complete);
            assertThat(callback.get(TIMEOUT_COMMIT_CALLBACK_MS, TimeUnit.MILLISECONDS))
                    .isEqualTo(0);
        }
        final BlobHandle blobHandleCommitted = blobDataCommitted.getBlobHandle();
        mBlobStoreManager.acquireLease(blobHandleCommitted, LEASE_DESCRIPTION);
        writeBlobHandleToDisk(PREFIX_COMMITTED, blobHandleCommitted);

        ShellIdentityUtils.invokeThrowableMethodWithShellPermissionsNoReturn(
                mBlobStoreManager,
                (blobStoreManager) -> blobStoreManager.waitForIdle(TIMEOUT_WAIT_FOR_IDLE_MS),
                Exception.class,
                android.Manifest.permission.DUMP);
    }

    @Test
    public void testVerifySessionsAndLeasesAcrossReboot() throws Exception {
        // 1. Verify Empty Session can be opened and has size 0
        final long sessionIdEmpty = readSessionIdFromDisk(KEY_SESSION_ID_EMPTY);
        try (BlobStoreManager.Session session = mBlobStoreManager.openSession(sessionIdEmpty)) {
            assertThat(session.getSize()).isEqualTo(0L);
        }

        // 2. Verify Partial Session size, finish writing, and commit
        final long sessionIdPartial = readSessionIdFromDisk(KEY_SESSION_ID_PARTIAL);
        final FakeBlobData blobDataPartial =
                new FakeBlobData.Builder(mContext)
                        .setRandomSeed(22)
                        .setFileName(BLOB_DATA_PARTIAL_FILE_NAME)
                        .setFileSize(BLOB_SIZE_PARTIAL_BYTES)
                        .build();
        try (BlobStoreManager.Session session = mBlobStoreManager.openSession(sessionIdPartial)) {
            assertThat(session.getSize()).isEqualTo(PARTIAL_FILE_LENGTH_BYTES);
            blobDataPartial.writeToSession(
                    session,
                    PARTIAL_FILE_LENGTH_BYTES,
                    blobDataPartial.getFileSize() - PARTIAL_FILE_LENGTH_BYTES);
            final CompletableFuture<Integer> callback = new CompletableFuture<>();
            session.commit(mContext.getMainExecutor(), callback::complete);
            assertThat(callback.get(TIMEOUT_COMMIT_CALLBACK_MS, TimeUnit.MILLISECONDS))
                    .isEqualTo(0);
        }
        final BlobHandle blobHandlePartial = readBlobHandleFromDisk(PREFIX_PARTIAL);
        mBlobStoreManager.acquireLease(blobHandlePartial, LEASE_DESCRIPTION);
        try (ParcelFileDescriptor pfd = mBlobStoreManager.openBlob(blobHandlePartial)) {
            assertThat(pfd).isNotNull();
        }

        // 3. Verify Committed Blob can be opened
        final BlobHandle blobHandleCommitted = readBlobHandleFromDisk(PREFIX_COMMITTED);
        try (ParcelFileDescriptor pfd = mBlobStoreManager.openBlob(blobHandleCommitted)) {
            assertThat(pfd).isNotNull();
        }
    }

    private void writeSessionIdToDisk(String key, long sessionId) {
        final SharedPreferences sharedPref = getSharedPreferences();
        assertThat(sharedPref.edit().putLong(key, sessionId).commit()).isTrue();
    }

    private long readSessionIdFromDisk(String key) {
        final SharedPreferences sharedPref = getSharedPreferences();
        final long sessionId = sharedPref.getLong(key, -1);
        assertThat(sessionId).isNotEqualTo(-1);
        return sessionId;
    }

    private void writeBlobHandleToDisk(String prefix, BlobHandle handle) {
        final SharedPreferences.Editor sharedPrefEditor = getSharedPreferences().edit();
        sharedPrefEditor.putString(
                prefix + KEY_DIGEST, Base64.getEncoder().encodeToString(handle.getSha256Digest()));
        sharedPrefEditor.putString(
                prefix + KEY_LABEL,
                handle.getLabel() == null ? null : handle.getLabel().toString());
        sharedPrefEditor.putLong(prefix + KEY_EXPIRY, handle.getExpiryTimeMillis());
        sharedPrefEditor.putString(prefix + KEY_TAG, handle.getTag());
        assertThat(sharedPrefEditor.commit()).isTrue();
    }

    private BlobHandle readBlobHandleFromDisk(String prefix) {
        final SharedPreferences sharedPref = getSharedPreferences();
        final byte[] digest =
                Base64.getDecoder().decode(sharedPref.getString(prefix + KEY_DIGEST, null));
        final CharSequence label = sharedPref.getString(prefix + KEY_LABEL, null);
        final long expiryMillis = sharedPref.getLong(prefix + KEY_EXPIRY, -1);
        final String tag = sharedPref.getString(prefix + KEY_TAG, null);
        return BlobHandle.createWithSha256(digest, label, expiryMillis, tag);
    }

    private SharedPreferences getSharedPreferences() {
        return mContext.createDeviceProtectedStorageContext().getSharedPreferences(
                mContext.getPackageName(), Context.MODE_PRIVATE);
    }
}
