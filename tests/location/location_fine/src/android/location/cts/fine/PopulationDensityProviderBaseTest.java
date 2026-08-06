/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.location.cts.fine;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;

import android.content.Context;
import android.location.provider.IPopulationDensityProvider;
import android.location.provider.PopulationDensityProviderBase;
import android.os.OutcomeReceiver;
import android.os.RemoteException;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class PopulationDensityProviderBaseTest {

    private static final String TAG = "PopulationDensityProviderBaseTest";
    private static final long TEST_WORKER_TIMEOUT_SECONDS = 10;
    private static final double TEST_LATITUDE = 51.5;
    private static final double TEST_LONGITUDE = -0.12;
    private static final long TEST_EXPECTED_CELL_ID = 0x42L;
    private static final long TEST_IGNORED_CELL_ID = 0x24L;
    private static final long[] TEST_CELL_IDS = {TEST_EXPECTED_CELL_ID};

    private Context mContext;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
    }

    @ApiTest(apis = "android.location.provider.PopulationDensityProviderBase#getBinder")
    @Test
    public void testGetBinder_returnsBinder() {
        TestProvider provider =
                new TestProvider(
                        mContext,
                        (latitude, longitude, numAdditionalCells, callback) ->
                                callback.onResult(TEST_CELL_IDS));

        assertNotNull(provider.getBinder());
    }

    @ApiTest(apis = "android.location.provider.PopulationDensityProviderBase#onGetCoarsenedS2Cells")
    @Test
    public void testGetCoarsenedS2CellId_forwardsQueryAndReturnsFirstCell() throws Exception {
        AtomicReference<QueryArguments> queriedArguments = new AtomicReference<>();
        TestProvider provider =
                new TestProvider(
                        mContext,
                        (latitude, longitude, numAdditionalCells, callback) -> {
                            queriedArguments.set(
                                    new QueryArguments(latitude, longitude, numAdditionalCells));
                            callback.onResult(TEST_CELL_IDS);
                        });

        long s2CellId = query(provider);
        QueryArguments arguments = queriedArguments.get();

        assertThat(s2CellId).isEqualTo(TEST_EXPECTED_CELL_ID);
        assertThat(arguments.mLatitude).isEqualTo(TEST_LATITUDE);
        assertThat(arguments.mLongitude).isEqualTo(TEST_LONGITUDE);
        assertThat(arguments.mNumAdditionalCells).isEqualTo(0);
    }

    @ApiTest(apis = "android.location.provider.PopulationDensityProviderBase#onGetCoarsenedS2Cells")
    @Test
    public void testGetCoarsenedS2CellId_providerReportsError_throws() {
        TestProvider provider =
                new TestProvider(
                        mContext,
                        (latitude, longitude, numAdditionalCells, callback) ->
                                callback.onError(new RuntimeException("provider failure")));

        IllegalStateException exception =
                assertThrows(IllegalStateException.class, () -> query(provider));

        assertThat(exception).hasCauseThat().isInstanceOf(RuntimeException.class);
    }

    @ApiTest(apis = "android.location.provider.PopulationDensityProviderBase#onGetCoarsenedS2Cells")
    @Test
    public void testGetCoarsenedS2CellId_providerReturnsNoCells_throws() {
        TestProvider provider =
                new TestProvider(
                        mContext,
                        (latitude, longitude, numAdditionalCells, callback) ->
                                callback.onResult(new long[0]));

        IllegalStateException exception =
                assertThrows(IllegalStateException.class, () -> query(provider));

        assertThat(exception).hasMessageThat().contains("returned no S2 cells");
    }

    @ApiTest(apis = "android.location.provider.PopulationDensityProviderBase#onGetCoarsenedS2Cells")
    @Test
    public void testGetCoarsenedS2CellId_providerReturnsNullCells_throws() {
        TestProvider provider =
                new TestProvider(
                        mContext,
                        (latitude, longitude, numAdditionalCells, callback) ->
                                callback.onResult(null));

        IllegalStateException exception =
                assertThrows(IllegalStateException.class, () -> query(provider));

        assertThat(exception).hasMessageThat().contains("returned no S2 cells");
    }

    @ApiTest(apis = "android.location.provider.PopulationDensityProviderBase#onGetCoarsenedS2Cells")
    @Test
    public void testGetCoarsenedS2CellId_providerReportsNullError_throws() {
        TestProvider provider =
                new TestProvider(
                        mContext,
                        (latitude, longitude, numAdditionalCells, callback) ->
                                callback.onError(null));

        IllegalStateException exception =
                assertThrows(IllegalStateException.class, () -> query(provider));

        assertThat(exception).hasMessageThat().contains("reported an error");
        assertThat(exception).hasCauseThat().isInstanceOf(IllegalStateException.class);
    }

    @ApiTest(apis = "android.location.provider.PopulationDensityProviderBase#onGetCoarsenedS2Cells")
    @Test
    public void testGetCoarsenedS2CellId_providerDoesNotRespond_throws() {
        TestProvider provider =
                new TestProvider(
                        mContext, (latitude, longitude, numAdditionalCells, callback) -> {});

        IllegalStateException exception =
                assertThrows(IllegalStateException.class, () -> query(provider));

        assertThat(exception).hasMessageThat().contains("did not respond within");
    }

    @ApiTest(apis = "android.location.provider.PopulationDensityProviderBase#onGetCoarsenedS2Cells")
    @Test
    public void testGetCoarsenedS2CellId_callbackOnWorkerThread_returnsCell() throws Exception {
        CountDownLatch responseWorkerReady = new CountDownLatch(1);
        SynchronousQueue<OutcomeReceiver<long[], Throwable>> callbackQueue =
                new SynchronousQueue<>();
        FutureTask<Void> responseWorkerTask =
                new FutureTask<>(
                        () -> {
                            responseWorkerReady.countDown();
                            callbackQueue.take().onResult(TEST_CELL_IDS);
                            return null;
                        });
        Thread responseWorkerThread =
                new Thread(responseWorkerTask, "PopulationDensityCtsResponse");
        responseWorkerThread.start();

        try {
            assertThat(responseWorkerReady.await(TEST_WORKER_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .isTrue();
            TestProvider provider =
                    new TestProvider(
                            mContext,
                            (latitude, longitude, numAdditionalCells, callback) ->
                                    deliverResultFromWorker(
                                            callbackQueue, responseWorkerTask, callback));

            assertThat(query(provider)).isEqualTo(TEST_EXPECTED_CELL_ID);
        } finally {
            responseWorkerTask.cancel(true);
            responseWorkerThread.join(TimeUnit.SECONDS.toMillis(TEST_WORKER_TIMEOUT_SECONDS));
            assertThat(responseWorkerThread.isAlive()).isFalse();
        }
    }

    @ApiTest(apis = "android.location.provider.PopulationDensityProviderBase#onGetCoarsenedS2Cells")
    @Test
    public void testGetCoarsenedS2CellId_providerRespondsTwice_returnsFirstCell() throws Exception {
        TestProvider provider =
                new TestProvider(
                        mContext,
                        (latitude, longitude, numAdditionalCells, callback) -> {
                            callback.onResult(new long[] {TEST_EXPECTED_CELL_ID});
                            callback.onResult(new long[] {TEST_IGNORED_CELL_ID});
                        });

        assertThat(query(provider)).isEqualTo(TEST_EXPECTED_CELL_ID);
    }

    private static void deliverResultFromWorker(
            SynchronousQueue<OutcomeReceiver<long[], Throwable>> callbackQueue,
            FutureTask<Void> responseWorkerTask,
            OutcomeReceiver<long[], Throwable> callback) {
        try {
            if (!callbackQueue.offer(callback, TEST_WORKER_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new AssertionError("timed out handing callback to response worker");
            }
            responseWorkerTask.get(TEST_WORKER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted awaiting response worker", exception);
        } catch (ExecutionException exception) {
            throw new AssertionError("response worker failed", exception.getCause());
        } catch (TimeoutException exception) {
            throw new AssertionError("timed out awaiting response worker", exception);
        }
    }

    private static long query(PopulationDensityProviderBase provider) throws RemoteException {
        return IPopulationDensityProvider.Stub.asInterface(provider.getBinder())
                .getCoarsenedS2CellId(TEST_LATITUDE, TEST_LONGITUDE);
    }

    private interface CoarsenedCellsResponder {
        void respond(
                double latitude,
                double longitude,
                int numAdditionalCells,
                OutcomeReceiver<long[], Throwable> callback);
    }

    private static final class QueryArguments {
        private final double mLatitude;
        private final double mLongitude;
        private final int mNumAdditionalCells;

        QueryArguments(double latitude, double longitude, int numAdditionalCells) {
            mLatitude = latitude;
            mLongitude = longitude;
            mNumAdditionalCells = numAdditionalCells;
        }
    }

    private static final class TestProvider extends PopulationDensityProviderBase {

        private final CoarsenedCellsResponder mResponder;

        TestProvider(Context context, CoarsenedCellsResponder responder) {
            super(context, TAG);
            mResponder = responder;
        }

        @Override
        public void onGetCoarsenedS2Cells(
                double latitude,
                double longitude,
                int numAdditionalCells,
                OutcomeReceiver<long[], Throwable> callback) {
            mResponder.respond(latitude, longitude, numAdditionalCells, callback);
        }

        @Override
        public void onGetDefaultCoarseningLevel(OutcomeReceiver<Integer, Throwable> callback) {
            callback.onError(new UnsupportedOperationException(
                    "default coarsening level is not supported"));
        }
    }
}
