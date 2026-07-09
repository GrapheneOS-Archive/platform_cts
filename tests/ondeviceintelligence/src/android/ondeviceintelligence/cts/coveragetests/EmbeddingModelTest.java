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
import android.app.ondeviceintelligence.OnDeviceIntelligenceManager;
import android.os.OutcomeReceiver;
import android.os.PersistableBundle;
import java.time.LocalDate;
import java.util.concurrent.Executor;
import android.app.ondeviceintelligence.IOnDeviceIntelligenceManager;
import android.content.Context;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import org.mockito.ArgumentCaptor;
import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q2;
import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q4;

import static com.google.common.truth.Truth.assertThat;

import android.app.ondeviceintelligence.Feature;
import android.app.ondeviceintelligence.embedding.EmbeddingModel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class EmbeddingModelTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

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
        assertThat(model.getFeature()).isEqualTo(feature);
        assertThat(model.getManager()).isNull();
        IOnDeviceIntelligenceManager mockService = mock(IOnDeviceIntelligenceManager.class);
        OnDeviceIntelligenceManager manager = createManager(mockService);
        model.setOnDeviceIntelligenceManager(manager);
        assertThat(model.getManager()).isEqualTo(manager);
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
        Feature feature = new Feature.Builder(1).build();
        android.os.LocaleList locales = android.os.LocaleList.forLanguageTags("en-US");
        EmbeddingModel model =
                new EmbeddingModel(
                        feature,
                        "signature",
                        128,
                        List.of(EmbeddingModel.MODALITY_TEXT),
                        100,
                        locales,
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2027, 1, 1));

        IOnDeviceIntelligenceManager mockService = mock(IOnDeviceIntelligenceManager.class);
        OnDeviceIntelligenceManager manager = createManager(mockService);
        model.setOnDeviceIntelligenceManager(manager);

        Executor executor = Runnable::run;
        OutcomeReceiver<PersistableBundle, OnDeviceIntelligenceException> callback = mock(OutcomeReceiver.class);

        model.prewarm(/* cancellationSignal= */ null, executor, callback);

        verify(mockService).processRequest(
                eq(feature),
                any(),
                eq(OnDeviceIntelligenceManager.REQUEST_TYPE_PREPARE),
                any(),
                any(),
                any()
        );
    }

    private OnDeviceIntelligenceManager createManager(IOnDeviceIntelligenceManager service) throws Exception {
        Context mockContext = mock(Context.class);
        java.lang.reflect.Constructor<OnDeviceIntelligenceManager> constructor =
                OnDeviceIntelligenceManager.class.getDeclaredConstructor(Context.class, IOnDeviceIntelligenceManager.class);
        return constructor.newInstance(mockContext, service);
    }
}
