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

import static android.app.privatecompute.flags.Flags.FLAG_ENABLE_INTENT_CLASSIFICATION;

import static com.google.common.truth.Truth.assertThat;

import android.app.ondeviceintelligence.Content;
import android.app.ondeviceintelligence.Feature;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.app.ondeviceintelligence.OnDeviceIntelligenceManager;
import android.app.ondeviceintelligence.Part;
import android.app.ondeviceintelligence.TokenInfo;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionModel;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionResponse;
import android.content.Context;
import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import android.Manifest;
import android.os.OutcomeReceiver;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import android.ondeviceintelligence.cts.BaseOnDeviceIntelligenceTest;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import android.os.OutcomeReceiver;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.os.PersistableBundle;
import static org.junit.Assert.fail;
import static java.util.concurrent.TimeUnit.SECONDS;
import android.app.ondeviceintelligence.Content;
import android.app.ondeviceintelligence.Part;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionRequest;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executor;

@RunWith(AndroidJUnit4.class)
public class ContentProtectionModelTest extends BaseOnDeviceIntelligenceTest {

    @Before
    public void setUpPermissions() {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionModelMethods() throws Exception {
        Feature feature = new Feature.Builder(1).setName("test-feature").build();
        long categories =
                ContentProtectionResponse.FLAG_CATEGORY_HEALTH
                        | ContentProtectionResponse.FLAG_CATEGORY_FINANCE;
        ContentProtectionModel model =
                new ContentProtectionModel(feature, "signature", categories, 100000);

        assertThat(model.getModelSignature()).isEqualTo("signature");
        assertThat(model.getSupportedSensitivityCategories()).isEqualTo(categories);
        assertThat(model.getMaxTokenLimit()).isEqualTo(100000);
        assertThat(model.getName()).isEqualTo("test-feature");
        assertThat(model.describeContents()).isEqualTo(0);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionModelParceling() {
        Feature feature = new Feature.Builder(1).setName("test-feature").build();
        long categories =
                ContentProtectionResponse.FLAG_CATEGORY_HEALTH
                        | ContentProtectionResponse.FLAG_CATEGORY_FINANCE;
        ContentProtectionModel model =
                new ContentProtectionModel(feature, "signature", categories, 100000);

        Parcel parcel = Parcel.obtain();
        model.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        ContentProtectionModel unparceledModel =
                ContentProtectionModel.CREATOR.createFromParcel(parcel);

        assertThat(unparceledModel.getModelSignature()).isEqualTo(model.getModelSignature());
        assertThat(unparceledModel.getSupportedSensitivityCategories())
                .isEqualTo(model.getSupportedSensitivityCategories());
        assertThat(unparceledModel.getMaxTokenLimit()).isEqualTo(model.getMaxTokenLimit());
        assertThat(unparceledModel.getName()).isEqualTo(model.getName());

        parcel.recycle();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testCountTokens() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchContentProtectionModel(
                EXECUTOR,
                new OutcomeReceiver<ContentProtectionModel, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(ContentProtectionModel model) {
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
                        fail("fetchContentProtectionModel failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled({
        FLAG_ENABLE_INTENT_CLASSIFICATION,
        android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q4
    })
    public void testPrewarm() throws Exception {
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchContentProtectionModel(
                EXECUTOR,
                new OutcomeReceiver<ContentProtectionModel, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(ContentProtectionModel model) {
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
                        fail("fetchContentProtectionModel failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testFetchContentProtectionModel() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchContentProtectionModel(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(ContentProtectionModel result) {
                        assertThat(result.getModelSignature())
                                .isEqualTo("test-content-protection-model");
                        assertThat(result.getSupportedSensitivityCategories())
                                .isEqualTo(
                                        ContentProtectionResponse.FLAG_CATEGORY_HEALTH
                                                | ContentProtectionResponse.FLAG_CATEGORY_FINANCE);
                        latch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("fetchContentProtectionModel failed: " + error);
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testScanContent_notSensitive() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchContentProtectionModel(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(ContentProtectionModel model) {
                        Content content =
                                new Content(List.of(Part.createText("this is safe content")));
                        try (ContentProtectionRequest request =
                                new ContentProtectionRequest(content)) {
                            model.scanContent(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<>() {
                                        @Override
                                        public void onResult(ContentProtectionResponse result) {
                                            assertThat(result.isSensitive()).isFalse();
                                            assertThat(result.getDetectedCategories())
                                                    .isEqualTo(0L);
                                            latch.countDown();
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            fail("scanContent failed: " + error);
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing ContentProtectionRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("fetchContentProtectionModel failed: " + error);
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testScanContent_sensitive() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchContentProtectionModel(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(ContentProtectionModel model) {
                        Content content =
                                new Content(List.of(Part.createText("sensitive content")));
                        try (ContentProtectionRequest request =
                                new ContentProtectionRequest(content)) {
                            model.scanContent(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<>() {
                                        @Override
                                        public void onResult(ContentProtectionResponse result) {
                                            assertThat(result.isSensitive()).isTrue();
                                            assertThat(result.getDetectedCategories())
                                                    .isEqualTo(
                                                            ContentProtectionResponse
                                                                    .FLAG_CATEGORY_HEALTH);
                                            latch.countDown();
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            fail("scanContent failed: " + error);
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing ContentProtectionRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("fetchContentProtectionModel failed: " + error);
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
    }
}
