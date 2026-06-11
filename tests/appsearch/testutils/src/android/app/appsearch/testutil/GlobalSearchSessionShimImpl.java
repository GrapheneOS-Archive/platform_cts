/*
 * Copyright 2020 The Android Open Source Project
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
// @exportToGMSCore:skipFile()
package android.app.appsearch.testutil;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.app.appsearch.AppSearchBatchResult;
import android.app.appsearch.AppSearchBlobHandle;
import android.app.appsearch.AppSearchManager;
import android.app.appsearch.AppSearchResult;
import android.app.appsearch.Features;
import android.app.appsearch.GenericDocument;
import android.app.appsearch.GetByDocumentIdRequest;
import android.app.appsearch.GetSchemaResponse;
import android.app.appsearch.GlobalSearchSession;
import android.app.appsearch.GlobalSearchSessionShim;
import android.app.appsearch.OpenBlobForReadResponse;
import android.app.appsearch.ReportSystemUsageRequest;
import android.app.appsearch.SearchResults;
import android.app.appsearch.SearchResultsShim;
import android.app.appsearch.SearchSpec;
import android.app.appsearch.exceptions.AppSearchException;
import android.app.appsearch.observer.ObserverCallback;
import android.app.appsearch.observer.ObserverSpec;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.android.compatibility.common.util.UserAwareLogger;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.SettableFuture;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * This test class adapts the AppSearch Framework API to ListenableFuture, so it can be tested via a
 * consistent interface.
 */
@Hide
public final class GlobalSearchSessionShimImpl implements GlobalSearchSessionShim {

    private static final String TAG = GlobalSearchSessionShimImpl.class.getSimpleName();

    private final GlobalSearchSession mGlobalSearchSession;
    private final ExecutorService mExecutor;
    private final UserAwareLogger mLogger;

    /** Creates a global search session. */
    @NonNull
    public static ListenableFuture<GlobalSearchSessionShim> createGlobalSearchSessionAsync() {
        return createGlobalSearchSessionAsync(ApplicationProvider.getApplicationContext());
    }

    /** Only for use when called from a non-instrumented context. */
    @NonNull
    public static ListenableFuture<GlobalSearchSessionShim> createGlobalSearchSessionAsync(
            @NonNull Context context) {
        AppSearchManager appSearchManager = context.getSystemService(AppSearchManager.class);
        SettableFuture<AppSearchResult<GlobalSearchSession>> future = SettableFuture.create();
        ExecutorService executor = Executors.newCachedThreadPool();
        appSearchManager.createGlobalSearchSession(executor, future::set);
        return Futures.transform(
                future,
                instance -> new GlobalSearchSessionShimImpl(instance.getResultValue(), executor),
                executor);
    }

    private GlobalSearchSessionShimImpl(
            @NonNull GlobalSearchSession session, @NonNull ExecutorService executor) {
        mLogger = UserAwareLogger.newBuilder(TAG).build();
        mGlobalSearchSession = Objects.requireNonNull(session);
        mExecutor = Objects.requireNonNull(executor);
    }

    @NonNull
    @Override
    public ListenableFuture<AppSearchBatchResult<String, GenericDocument>> getByDocumentIdAsync(
            @NonNull String packageName,
            @NonNull String databaseName,
            @NonNull GetByDocumentIdRequest request) {
        mLogger.logV(
                "getByDocumentIdAsync(%s, %s, %s)",
                packageName, databaseName, FriendlyNeighborhoodStringerMan.toString(request));
        SettableFuture<AppSearchBatchResult<String, GenericDocument>> future =
                SettableFuture.create();
        mGlobalSearchSession.getByDocumentId(
                packageName,
                databaseName,
                request,
                mExecutor,
                new BatchResultCallbackAdapter<>(
                        "GlobalSearchSessionShimImpl.getByDocumentIdAsync()", future));
        return future;
    }

    @Override
    @NonNull
    public ListenableFuture<OpenBlobForReadResponse> openBlobForReadAsync(
            @NonNull Set<AppSearchBlobHandle> handles) {
        mLogger.logV("openBlobForReadAsync(%s)", handles);
        SettableFuture<AppSearchResult<OpenBlobForReadResponse>> future = SettableFuture.create();
        mGlobalSearchSession.openBlobForRead(handles, mExecutor, future::set);
        return Futures.transformAsync(future, this::transformResult, mExecutor);
    }

    @NonNull
    @Override
    public SearchResultsShim search(
            @NonNull String queryExpression, @NonNull SearchSpec searchSpec) {
        mLogger.logV("search(%s, %s)", queryExpression, searchSpec);
        SearchResults searchResults = mGlobalSearchSession.search(queryExpression, searchSpec);
        return new SearchResultsShimImpl(searchResults, mExecutor);
    }

    @NonNull
    @Override
    public ListenableFuture<Void> reportSystemUsageAsync(
            @NonNull ReportSystemUsageRequest request) {
        mLogger.logV("reportSystemUsageAsync(%s)", request);
        SettableFuture<AppSearchResult<Void>> future = SettableFuture.create();
        mGlobalSearchSession.reportSystemUsage(request, mExecutor, future::set);
        return Futures.transformAsync(future, this::transformResult, mExecutor);
    }

    @NonNull
    @Override
    public ListenableFuture<GetSchemaResponse> getSchemaAsync(
            @NonNull String packageName, @NonNull String databaseName) {
        mLogger.logV("getSchemaAsync(%s, %s)", packageName, databaseName);
        SettableFuture<AppSearchResult<GetSchemaResponse>> future = SettableFuture.create();
        mGlobalSearchSession.getSchema(packageName, databaseName, mExecutor, future::set);
        return Futures.transformAsync(future, this::transformResult, mExecutor);
    }

    @Override
    public void registerObserverCallback(
            @NonNull String targetPackageName,
            @NonNull ObserverSpec spec,
            @NonNull Executor executor,
            @NonNull ObserverCallback observer)
            throws AppSearchException {
        mLogger.logV("registerObserverCallback(%s, %s, %s)", targetPackageName, spec, observer);
        mGlobalSearchSession.registerObserverCallback(targetPackageName, spec, mExecutor, observer);
    }

    @Override
    public void unregisterObserverCallback(
            @NonNull String targetPackageName, @NonNull ObserverCallback observer)
            throws AppSearchException {
        mLogger.logV("unregisterObserverCallback(%s, %s)", targetPackageName, observer);
        mGlobalSearchSession.unregisterObserverCallback(targetPackageName, observer);
    }

    @NonNull
    @Override
    public Features getFeatures() {
        var features = new MainlineFeaturesImpl();
        mLogger.logV("getFeatures(%s)", features);
        return features;
    }

    @Override
    public void close() {
        mLogger.logV("close()");
        mGlobalSearchSession.close();
    }

    @Override
    public String toString() {
        return "GlobalSearchSessionShimImpl[mGlobalSearchSession=" + mGlobalSearchSession + "]";
    }

    private <T> ListenableFuture<T> transformResult(@NonNull AppSearchResult<T> result)
            throws AppSearchException {
        return AppSearchFrameworkTestUtils.transformResult(mLogger, result);
    }
}
