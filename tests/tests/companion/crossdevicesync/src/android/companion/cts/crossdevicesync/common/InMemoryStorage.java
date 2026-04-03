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

package android.companion.cts.crossdevicesync.common;

import android.annotation.Nullable;
import android.util.Log;

import com.android.internal.infra.AndroidFuture;
import com.android.internal.util.FunctionalUtils.ThrowingConsumer;
import com.android.internal.util.FunctionalUtils.ThrowingFunction;
import com.android.server.companion.datatransfer.crossdevicesync.common.Utils;
import com.android.server.companion.datatransfer.crossdevicesync.data.storage.IStorage;

import com.google.android.submerge.StorageInterface.StorageException;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** In-memory implementation of {@link IStorage} for testing. */
public class InMemoryStorage implements IStorage {
    private static final String TAG = "InMemoryStorage";

    private final Map<String, byte[]> mDocuments = new HashMap<>();
    private final Map<String, byte[]> mMetadata = new HashMap<>();
    private final Map<String, byte[]> mSchema = new HashMap<>();
    private final ExecutorService mExecutorService = Executors.newSingleThreadExecutor();
    private int mOpenCount;

    @Override
    public void open() {
        mOpenCount++;
        Log.i(TAG, "InMemoryStorage is open!");
    }

    @Override
    public boolean isOpen() {
        return mOpenCount > 0;
    }

    @Nullable
    @Override
    public byte[] getDocument(String docId) throws StorageException {
        if (!isOpen()) {
            throw new StorageException();
        }
        return mDocuments.get(docId);
    }

    @Override
    public void persistDocument(String docId, byte[] document) throws StorageException {
        if (!isOpen()) {
            throw new StorageException();
        }
        mDocuments.put(docId, document);
    }

    @Override
    public byte[] getDocumentSchema(String docId) throws StorageException {
        if (!isOpen()) {
            throw new StorageException();
        }
        return mSchema.get(docId);
    }

    @Override
    public void persistDocumentSchema(String docId, byte[] documentSchema) throws StorageException {
        if (!isOpen()) {
            throw new StorageException();
        }
        mSchema.put(docId, documentSchema);
    }

    @Override
    @Nullable
    public byte[] getMetadata(String docId) throws StorageException {
        if (!isOpen()) {
            throw new StorageException();
        }
        return mMetadata.get(docId);
    }

    @Override
    public void persistMetadata(String docId, byte[] metadata) throws StorageException {
        if (!isOpen()) {
            throw new StorageException();
        }
        mMetadata.put(docId, metadata);
    }

    @Override
    @Nullable
    public <T> T transactAndReturn(ThrowingFunction<IStorage, T> transactionApplier)
            throws Exception {
        if (!isOpen()) {
            throw new StorageException();
        }
        return transactionApplier.applyOrThrow(this);
    }

    @Override
    public void transact(ThrowingConsumer<IStorage> transactionApplier) throws Exception {
        if (!isOpen()) {
            throw new StorageException();
        }
        transactionApplier.acceptOrThrow(this);
    }

    @Override
    public List<String> getAllDocumentIds() throws StorageException {
        if (!isOpen()) {
            throw new StorageException();
        }
        Set<String> ids = new HashSet<>();
        ids.addAll(mDocuments.keySet());
        ids.addAll(mMetadata.keySet());
        ids.addAll(mSchema.keySet());
        return ids.stream().toList();
    }

    @Override
    public void deleteDocuments(List<String> docIds) throws StorageException {
        if (!isOpen()) {
            throw new StorageException();
        }
        for (String docId : docIds) {
            mDocuments.remove(docId);
            mMetadata.remove(docId);
            mSchema.remove(docId);
        }
    }

    @Override
    public void close() {
        mOpenCount--;
        if (mOpenCount < 0) {
            mOpenCount = 0;
        }
        Log.i(TAG, "InMemoryStorage is closed!");
    }

    @Override
    public <R> AndroidFuture<R> submitToIoThread(Callable<R> task) {
        if (mExecutorService.isShutdown()) {
            return Utils.failedAndroidFuture(new IllegalStateException("Shutdown"));
        }
        return AndroidFuture.supplyAsync(
                () -> {
                    try {
                        return task.call();
                    } catch (Exception e) {
                        throw new CompletionException(e);
                    }
                },
                mExecutorService);
    }

    @Override
    public void shutdownIoThread() {
        mExecutorService.shutdown();
    }

    @Override
    public boolean deleteDatabase() {
        mOpenCount = 0;
        boolean hasData = !mDocuments.isEmpty() || !mMetadata.isEmpty() || !mSchema.isEmpty();
        mDocuments.clear();
        mMetadata.clear();
        mSchema.clear();
        return hasData;
    }
}
