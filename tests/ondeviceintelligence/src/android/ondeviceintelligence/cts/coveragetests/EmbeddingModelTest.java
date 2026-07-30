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

package android.ondeviceintelligence.cts.coveragetests;

import android.app.ondeviceintelligence.OnDeviceIntelligenceManager;
import android.os.OutcomeReceiver;
import android.os.PersistableBundle;
import java.time.LocalDate;
import java.util.concurrent.Executor;
import android.content.Context;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import org.mockito.ArgumentCaptor;
import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q2;
import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q4;

import static com.google.common.truth.Truth.assertThat;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import android.Manifest;
import android.app.ondeviceintelligence.Feature;
import android.app.ondeviceintelligence.embedding.EmbeddingModel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import android.ondeviceintelligence.cts.BaseOnDeviceIntelligenceTest;
import static org.junit.Assert.fail;
import static java.util.concurrent.TimeUnit.SECONDS;
import android.app.ondeviceintelligence.embedding.EmbeddingRequest;
import android.app.ondeviceintelligence.embedding.EmbeddingResponse;
import android.app.ondeviceintelligence.Content;
import android.app.ondeviceintelligence.Part;
import java.io.IOException;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.app.ondeviceintelligence.ModelDownloadCallback;

@RunWith(AndroidJUnit4.class)
public class EmbeddingModelTest extends BaseOnDeviceIntelligenceTest {

    @Before
    public void setUpPermissions() {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testEmbeddingModelMethods() throws Exception {
        Feature feature = new Feature.Builder(1).setName("test_feature").build();
        android.os.LocaleList locales = android.os.LocaleList.forLanguageTags("en-US");
        EmbeddingModel model =
                new EmbeddingModel(
                        feature,
                        "signature",
                        128,
                        List.of(EmbeddingModel.MODALITY_TEXT),
                        100,
                        locales);

        assertThat(model.getDimension()).isEqualTo(128);
        assertThat(model.getMaxTokenLimit()).isEqualTo(100);
        assertThat(model.getModelSignature()).isEqualTo("signature");
        assertThat(model.getSupportedLocales()).isEqualTo(locales);
        assertThat(model.getSupportedModalities()).containsExactly(EmbeddingModel.MODALITY_TEXT);
        assertThat(model.getName()).isEqualTo("test_feature");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void testEmbeddingModelMethods_26q4() {
        Feature feature = new Feature.Builder(1).setName("test_feature").build();
        android.os.LocaleList locales = android.os.LocaleList.forLanguageTags("en-US");
        LocalDate releaseDate = LocalDate.of(2026, 1, 1);
        LocalDate shutDownDate = LocalDate.of(2027, 1, 1);
        EmbeddingModel model =
                new EmbeddingModel(
                        feature,
                        "signature",
                        128,
                        List.of(EmbeddingModel.MODALITY_TEXT),
                        100,
                        locales,
                        releaseDate,
                        shutDownDate);

        assertThat(model.getDimension()).isEqualTo(128);
        assertThat(model.getMaxTokenLimit()).isEqualTo(100);
        assertThat(model.getModelSignature()).isEqualTo("signature");
        assertThat(model.getSupportedLocales()).isEqualTo(locales);
        assertThat(model.getSupportedModalities()).containsExactly(EmbeddingModel.MODALITY_TEXT);
        assertThat(model.getName()).isEqualTo("test_feature");
        assertThat(model.getReleaseDate()).isEqualTo(releaseDate);
        assertThat(model.getShutdownDate()).isEqualTo(shutDownDate);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void testPrewarm() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<
                        List<EmbeddingModel>,
                        android.app.ondeviceintelligence.OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        model.prewarm(
                                /* cancellationSignal= */ null,
                                EXECUTOR,
                                new OutcomeReceiver<
                                        PersistableBundle,
                                        android.app.ondeviceintelligence
                                                .OnDeviceIntelligenceException>() {
                                    @Override
                                    public void onResult(PersistableBundle result) {
                                        statusLatch.countDown();
                                    }

                                    @Override
                                    public void onError(
                                            android.app.ondeviceintelligence
                                                            .OnDeviceIntelligenceException
                                                    error) {
                                        fail("prewarm failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(
                            android.app.ondeviceintelligence.OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testFetchEmbeddingModel() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchEmbeddingModel(
                "test-embedding-model",
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(EmbeddingModel result) {
                        assertThat(result.getModelSignature()).isEqualTo("test-embedding-model");
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("onError called: " + error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testListEmbeddingModels() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        assertThat(result).hasSize(2);
                        assertThat(result.get(0).getModelSignature())
                                .isEqualTo("test-embedding-model");
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("onError called: " + error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateEmbeddings() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        try (EmbeddingRequest request =
                                new EmbeddingRequest(
                                        List.of(
                                                new Content(
                                                        List.of(Part.createText("test text")))))) {
                            model.generateEmbeddings(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<
                                            EmbeddingResponse, OnDeviceIntelligenceException>() {
                                        @Override
                                        public void onResult(EmbeddingResponse result) {
                                            assertThat(result.getEmbeddings()).hasSize(1);
                                            assertThat(result.getEmbeddings().get(0).getVector())
                                                    .isEqualTo(new float[] {0.1f, 0.2f, 0.3f});
                                            statusLatch.countDown();
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            fail("onError called: " + error);
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing EmbeddingRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateEmbeddings_requestTooLarge() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);

        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        // Create a large string (approx 10MB) to trigger
                        // TransactionTooLargeException
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < 10000000; i++) {
                            sb.append("a");
                        }
                        String largeText = sb.toString();

                        try (EmbeddingRequest request =
                                new EmbeddingRequest(
                                        List.of(
                                                new Content(
                                                        List.of(Part.createText(largeText)))))) {
                            model.generateEmbeddings(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<
                                            EmbeddingResponse, OnDeviceIntelligenceException>() {
                                        @Override
                                        public void onResult(EmbeddingResponse result) {
                                            fail("Should have failed with REQUEST_TOO_LARGE");
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            assertThat(error.getErrorCode())
                                                    .isEqualTo(
                                                            OnDeviceIntelligenceException
                                                                    .PROCESSING_ERROR_REQUEST_TOO_LARGE);
                                            statusLatch.countDown();
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing EmbeddingRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateLargeEmbeddings() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        try (EmbeddingRequest request =
                                new EmbeddingRequest(
                                        List.of(
                                                new Content(
                                                        List.of(
                                                                Part.createText(
                                                                        "GenerateLargeResponse")))))) {
                            model.generateEmbeddings(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<>() {
                                        @Override
                                        public void onResult(EmbeddingResponse result) {
                                            assertThat(result.getEmbeddings()).hasSize(100);
                                            assertThat(
                                                            result.getEmbeddings()
                                                                    .get(0)
                                                                    .getVector()
                                                                    .length)
                                                    .isEqualTo(5000);
                                            statusLatch.countDown();
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            fail("onError called: " + error);
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing EmbeddingRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(10, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateEmbeddings_serviceNotConfigured() throws Exception {
        // Set invalid service names to trigger IllegalStateException in validateServiceElevated
        setTestableOnDeviceIntelligenceServiceNames(
                new String[] {"invalid_component", "invalid_component"});

        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        try (EmbeddingRequest request =
                                new EmbeddingRequest(
                                        List.of(new Content(List.of(Part.createText("test")))))) {
                            model.generateEmbeddings(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<
                                            EmbeddingResponse, OnDeviceIntelligenceException>() {
                                        @Override
                                        public void onResult(EmbeddingResponse result) {
                                            fail("Should have failed with SERVICE_NOT_CONFIGURED");
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            assertThat(error.getErrorCode())
                                                    .isEqualTo(
                                                            OnDeviceIntelligenceException
                                                                    .PROCESSING_ERROR_SERVICE_NOT_CONFIGURED);
                                            statusLatch.countDown();
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing EmbeddingRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        assertThat(error.getErrorCode())
                                .isEqualTo(
                                        OnDeviceIntelligenceException
                                                .PROCESSING_ERROR_SERVICE_NOT_CONFIGURED);
                        statusLatch.countDown();
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testEmbeddingModel_getStatus() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        model.getStatus(
                                EXECUTOR,
                                new OutcomeReceiver<>() {
                                    @Override
                                    public void onResult(Integer status) {
                                        // CtsIntelligenceService.getSampleFeature(3) ->
                                        // FeatureDetails status = 3 (AVAILABLE)
                                        // Assuming FeatureDetails.FEATURE_STATUS_AVAILABLE = 3
                                        assertThat(status).isEqualTo(3);
                                        latch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("getStatus failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed");
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testModelDownload() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        List<String> events = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        // Get the model with ID 3 (which behaves successfully)
                        EmbeddingModel model =
                                result.stream()
                                        .filter(
                                                m ->
                                                        m.getModelSignature()
                                                                .equals("test-embedding-model"))
                                        .findFirst()
                                        .orElseThrow();

                        model.download(
                                null,
                                EXECUTOR,
                                new ModelDownloadCallback() {
                                    @Override
                                    public void onDownloadCompleted() {
                                        events.add("Completed");
                                        latch.countDown();
                                    }

                                    @Override
                                    public void onDownloadFailed(int status, String msg) {
                                        fail("Download failed: " + status + " " + msg);
                                    }

                                    @Override
                                    public void onDownloadProgress(long totalBytes) {
                                        events.add("Progress");
                                    }

                                    @Override
                                    public void onDownloadStarted(long bytes) {
                                        events.add("Started");
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed");
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
        assertThat(events).containsExactly("Started", "Progress", "Progress", "Completed");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testModelDownload_failure() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        // Get the model with ID 2 (which fails)
                        EmbeddingModel model =
                                result.stream()
                                        .filter(
                                                m ->
                                                        m.getModelSignature()
                                                                .equals(
                                                                        "test-embedding-model-failure"))
                                        .findFirst()
                                        .orElseThrow();

                        model.download(
                                null,
                                EXECUTOR,
                                new ModelDownloadCallback() {
                                    @Override
                                    public void onDownloadCompleted() {
                                        fail("Download completed unexpectedly");
                                    }

                                    @Override
                                    public void onDownloadFailed(int status, String msg) {
                                        assertThat(status).isEqualTo(1);
                                        latch.countDown();
                                    }

                                    @Override
                                    public void onDownloadProgress(long totalBytes) {}

                                    @Override
                                    public void onDownloadStarted(long bytes) {}
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed");
                    }
                });
        assertThat(latch.await(2, SECONDS)).isTrue();
    }
}
