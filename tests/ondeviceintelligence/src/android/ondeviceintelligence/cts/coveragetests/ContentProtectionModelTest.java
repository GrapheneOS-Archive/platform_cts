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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import android.app.ondeviceintelligence.Content;
import android.app.ondeviceintelligence.Feature;
import android.app.ondeviceintelligence.IOnDeviceIntelligenceManager;
import android.app.ondeviceintelligence.ITokenInfoCallback;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.app.ondeviceintelligence.OnDeviceIntelligenceManager;
import android.app.ondeviceintelligence.Part;
import android.app.ondeviceintelligence.TokenInfo;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionModel;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionResponse;
import android.content.Context;
import android.os.OutcomeReceiver;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.concurrent.Executor;

@RunWith(AndroidJUnit4.class)
public class ContentProtectionModelTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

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
        assertThat(model.getFeature()).isEqualTo(feature);
        assertThat(model.getManager()).isNull();
        IOnDeviceIntelligenceManager mockService = mock(IOnDeviceIntelligenceManager.class);
        OnDeviceIntelligenceManager manager = createManager(mockService);
        model.setOnDeviceIntelligenceManager(manager);
        assertThat(model.getManager()).isEqualTo(manager);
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
        Feature feature = new Feature.Builder(1).setName("test-feature").build();
        ContentProtectionModel model = new ContentProtectionModel(feature, "signature", 1L, 100000);
        IOnDeviceIntelligenceManager mockService = mock(IOnDeviceIntelligenceManager.class);
        OnDeviceIntelligenceManager manager = createManager(mockService);
        model.setOnDeviceIntelligenceManager(manager);

        Content content = new Content(List.of(Part.createText("test")));
        Executor executor = Runnable::run;
        OutcomeReceiver<Long, OnDeviceIntelligenceException> callback = mock(OutcomeReceiver.class);

        model.countTokens(content, executor, callback);

        ArgumentCaptor<ITokenInfoCallback> captor =
                ArgumentCaptor.forClass(ITokenInfoCallback.class);
        verify(mockService)
                .requestTokenInfoWithContent(eq(feature), eq(content), any(), captor.capture());

        TokenInfo tokenInfo = new TokenInfo(10L);
        captor.getValue().onSuccess(tokenInfo);
        verify(callback).onResult(10L);
    }

    private OnDeviceIntelligenceManager createManager(IOnDeviceIntelligenceManager service) throws Exception {
        Context mockContext = mock(Context.class);
        java.lang.reflect.Constructor<OnDeviceIntelligenceManager> constructor =
                OnDeviceIntelligenceManager.class.getDeclaredConstructor(Context.class, IOnDeviceIntelligenceManager.class);
        return constructor.newInstance(mockContext, service);
    }
}
