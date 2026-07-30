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

import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.os.PersistableBundle;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q2;
import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q4;

import static com.google.common.truth.Truth.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import android.app.ondeviceintelligence.Content;
import android.app.ondeviceintelligence.Feature;
import android.app.ondeviceintelligence.DownloadCallback;
import android.app.ondeviceintelligence.ModelDownloadCallback;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.app.ondeviceintelligence.OnDeviceIntelligenceManager;
import android.app.ondeviceintelligence.Part;
import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import android.Manifest;
import android.app.ondeviceintelligence.TokenInfo;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionModel;
import android.content.Context;
import android.os.CancellationSignal;
import android.os.OutcomeReceiver;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.annotation.NonNull;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import android.ondeviceintelligence.cts.BaseOnDeviceIntelligenceTest;
import static org.junit.Assert.fail;
import static java.util.concurrent.TimeUnit.SECONDS;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionRequest;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionResponse;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionCallback;
import java.io.IOException;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.app.ondeviceintelligence.ModelDownloadCallback;

@RunWith(AndroidJUnit4.class)
public class ImageDescriptionModelTest extends BaseOnDeviceIntelligenceTest {

    @Before
    public void setUpPermissions() {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testImageDescriptionModelMethods() throws Exception {
        Feature feature = new Feature.Builder(1).build();
        android.os.LocaleList locales = android.os.LocaleList.forLanguageTags("en-US");
        ImageDescriptionModel model = new ImageDescriptionModel(feature, "signature", 100, locales);

        assertThat(model.getMaxTokenLimit()).isEqualTo(100);
        assertThat(model.getModelSignature()).isEqualTo("signature");
        assertThat(model.getSupportedLocales()).isEqualTo(locales);
        assertThat(model.getName()).isEqualTo("signature");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testCountTokens() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        Content content = new Content(List.of(Part.createText("test")));
                        model.countTokens(
                                content,
                                EXECUTOR,
                                new OutcomeReceiver<Long, OnDeviceIntelligenceException>() {
                                    @Override
                                    public void onResult(Long result) {
                                        assertThat(result).isEqualTo(1L);
                                        statusLatch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("countTokens failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listImageDescriptionModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testDownload() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        CancellationSignal cancellationSignal = new CancellationSignal();
                        model.download(
                                cancellationSignal,
                                EXECUTOR,
                                new ModelDownloadCallback() {
                                    @Override
                                    public void onDownloadCompleted() {
                                        statusLatch.countDown();
                                    }

                                    @Override
                                    public void onDownloadFailed(int status, String msg) {
                                        fail("Download failed: " + status + " " + msg);
                                    }

                                    @Override
                                    public void onDownloadProgress(long totalBytes) {}

                                    @Override
                                    public void onDownloadStarted(long bytes) {}
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listImageDescriptionModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void testPrewarm() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        model.prewarm(
                                null,
                                EXECUTOR,
                                new OutcomeReceiver<
                                        PersistableBundle, OnDeviceIntelligenceException>() {
                                    @Override
                                    public void onResult(PersistableBundle result) {
                                        statusLatch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("prewarm failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listImageDescriptionModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testFetchImageDescriptionModel() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchImageDescriptionModel(
                "test-image-description-model",
                EXECUTOR,
                new OutcomeReceiver<ImageDescriptionModel, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(ImageDescriptionModel result) {
                        assertThat(result.getModelSignature())
                                .isEqualTo("test-image-description-model");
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
    public void testListImageDescriptionModels() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        assertThat(result).hasSize(1);
                        assertThat(result.get(0).getModelSignature())
                                .isEqualTo("test-image-description-model");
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
    public void testGenerateImageDescription() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        android.graphics.Bitmap bitmap =
                                android.graphics.Bitmap.createBitmap(
                                        100, 100, android.graphics.Bitmap.Config.ARGB_8888);
                        try (ImageDescriptionRequest request =
                                new ImageDescriptionRequest(
                                        bitmap, /* prompt= */ null, java.util.Locale.US)) {
                            model.generateImageDescription(
                                    request,
                                    /* cancellationSignal= */ null,
                                    EXECUTOR,
                                    new ImageDescriptionCallback() {
                                        @Override
                                        public void onNewText(@NonNull String text) {}

                                        @Override
                                        public void onResult(ImageDescriptionResponse result) {
                                            assertThat(
                                                            result.getImageDescriptions()
                                                                    .get(0)
                                                                    .getDescription()
                                                                    .toString())
                                                    .isEqualTo("test-description");
                                            statusLatch.countDown();
                                        }

                                        @Override
                                        public void onError(
                                                @NonNull OnDeviceIntelligenceException error) {
                                            fail("onError called: " + error);
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing ImageDescriptionRequest: " + e);
                        } finally {
                            bitmap.recycle();
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listImageDescriptionModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateImageDescription_requestTooLarge() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);

        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        // Create a large string (approx 10MB) to trigger
                        // TransactionTooLargeException
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < 10000000; i++) {
                            sb.append("a");
                        }
                        String largeText = sb.toString();
                        android.graphics.Bitmap bitmap =
                                android.graphics.Bitmap.createBitmap(
                                        100, 100, android.graphics.Bitmap.Config.ARGB_8888);

                        try (ImageDescriptionRequest request =
                                new ImageDescriptionRequest(bitmap, largeText)) {
                            model.generateImageDescription(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new ImageDescriptionCallback() {
                                        @Override
                                        public void onNewText(@NonNull String text) {}

                                        @Override
                                        public void onResult(ImageDescriptionResponse result) {
                                            fail("Should have failed with REQUEST_TOO_LARGE");
                                        }

                                        @Override
                                        public void onError(
                                                @NonNull OnDeviceIntelligenceException error) {
                                            assertThat(error.getErrorCode())
                                                    .isEqualTo(
                                                            OnDeviceIntelligenceException
                                                                    .PROCESSING_ERROR_REQUEST_TOO_LARGE);
                                            statusLatch.countDown();
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing ImageDescriptionRequest: " + e);
                        } finally {
                            bitmap.recycle();
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listImageDescriptionModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateImageDescription_serviceNotConfigured() throws Exception {
        // Set invalid service names to trigger IllegalStateException in validateServiceElevated
        setTestableOnDeviceIntelligenceServiceNames(
                new String[] {"invalid_component", "invalid_component"});

        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        android.graphics.Bitmap bitmap =
                                android.graphics.Bitmap.createBitmap(
                                        100, 100, android.graphics.Bitmap.Config.ARGB_8888);
                        try (ImageDescriptionRequest request =
                                new ImageDescriptionRequest(bitmap, null)) {
                            model.generateImageDescription(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new ImageDescriptionCallback() {
                                        @Override
                                        public void onNewText(@NonNull String text) {}

                                        @Override
                                        public void onResult(ImageDescriptionResponse result) {
                                            fail("Should have failed with SERVICE_NOT_CONFIGURED");
                                        }

                                        @Override
                                        public void onError(
                                                @NonNull OnDeviceIntelligenceException error) {
                                            assertThat(error.getErrorCode())
                                                    .isEqualTo(
                                                            OnDeviceIntelligenceException
                                                                    .PROCESSING_ERROR_SERVICE_NOT_CONFIGURED);
                                            statusLatch.countDown();
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing ImageDescriptionRequest: " + e);
                        } finally {
                            bitmap.recycle();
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
    public void testImageDescriptionModel_getStatus() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        model.getStatus(
                                EXECUTOR,
                                new OutcomeReceiver<>() {
                                    @Override
                                    public void onResult(Integer status) {
                                        // ID 4 maps to default status -> MODEL_STATUS_UNAVAILABLE
                                        // (0)
                                        assertThat(status).isEqualTo(0);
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
                        fail("listImageDescriptionModels failed");
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
    }
}
