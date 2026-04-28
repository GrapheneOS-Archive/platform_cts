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

package android.app.appsearch.cts.app;

import android.app.appsearch.AppSearchSessionShim;
import android.app.appsearch.SetSchemaRequest;

import com.google.common.util.concurrent.ListenableFuture;

import org.jspecify.annotations.NonNull;

import java.util.concurrent.ExecutorService;

/**
 * Fixture for AppSearch session tests, holding the database instances and providing
 * lazy initialization.
 */
public abstract class AppSearchSessionTestFixture {
    static final String DB_NAME_1 = "";
    static final String DB_NAME_2 = "testDb2";

    private AppSearchSessionShim mDb1;
    private AppSearchSessionShim mDb2;

    protected abstract ListenableFuture<AppSearchSessionShim>
            createSearchSessionAsync(@NonNull String dbName) throws Exception;

    protected abstract ListenableFuture<AppSearchSessionShim>
            createSearchSessionAsync(
                    @NonNull String dbName, @NonNull ExecutorService executor)
                    throws Exception;

    protected AppSearchSessionShim getDb1() {
        if (mDb1 == null) {
            try {
                mDb1 = createSearchSessionAsync(DB_NAME_1).get();
                mDb1.setSchemaAsync(
                                new SetSchemaRequest.Builder()
                                        .setForceOverride(true)
                                        .build())
                        .get();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        return mDb1;
    }

    protected AppSearchSessionShim getDb2() {
        if (mDb2 == null) {
            try {
                mDb2 = createSearchSessionAsync(DB_NAME_2).get();
                mDb2.setSchemaAsync(
                                new SetSchemaRequest.Builder()
                                        .setForceOverride(true)
                                        .build())
                        .get();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        return mDb2;
    }

    protected void reopenDb1() throws Exception {
        if (mDb1 != null) {
            mDb1.close();
        }
        mDb1 = createSearchSessionAsync(DB_NAME_1).get();
    }
}
