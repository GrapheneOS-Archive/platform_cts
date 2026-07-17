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

package com.android.cts.pcc.egresstests.app;

import android.app.ondeviceintelligence.DownloadCallback;
import android.app.ondeviceintelligence.Feature;
import android.app.ondeviceintelligence.FeatureDetails;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionModel;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionResponse;
import android.app.ondeviceintelligence.embedding.EmbeddingModel;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionModel;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.LocaleList;
import android.os.OutcomeReceiver;
import android.os.ParcelFileDescriptor;
import android.os.PersistableBundle;
import android.service.ondeviceintelligence.OnDeviceIntelligenceService;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

/** Sample implementation of {@link OnDeviceIntelligenceService} for PCC Egress CTS testing. */
public class TestPccIntelligenceService extends OnDeviceIntelligenceService {
    private static final String TAG = "TestPccIntelligenceService";

    @Override
    public void onReady() {
        Log.i(TAG, "TestPccIntelligenceService onReady()");
    }

    @Override
    public void onInferenceServiceConnected() {
        Log.i(TAG, "TestPccIntelligenceService onInferenceServiceConnected()");
    }

    @Override
    public void onInferenceServiceDisconnected() {
        Log.i(TAG, "TestPccIntelligenceService onInferenceServiceDisconnected()");
    }

    @Override
    public void onGetVersion(@NonNull LongConsumer versionConsumer) {
        versionConsumer.accept(1);
    }

    @Override
    public void onGetFeature(
            int callerUid,
            int featureId,
            @NonNull OutcomeReceiver<Feature, OnDeviceIntelligenceException> featureCallback) {
        Feature feature =
                new Feature.Builder(featureId)
                        .setFeatureParams(PersistableBundle.EMPTY)
                        .setModelName("test-pcc-model")
                        .setName("test-pcc-feature")
                        .setType(1)
                        .setVariant(2)
                        .build();
        featureCallback.onResult(feature);
    }

    @Override
    public void onListFeatures(
            int callerUid,
            @NonNull OutcomeReceiver<List<Feature>, OnDeviceIntelligenceException> callback) {
        List<Feature> list = new ArrayList<>();
        list.add(
                new Feature.Builder(1)
                        .setFeatureParams(PersistableBundle.EMPTY)
                        .setModelName("test-pcc-model")
                        .setName("test-pcc-feature")
                        .setType(1)
                        .setVariant(2)
                        .build());
        callback.onResult(list);
    }

    @Override
    public void onGetFeatureDetails(
            int callerUid,
            @NonNull Feature feature,
            @NonNull
                    OutcomeReceiver<FeatureDetails, OnDeviceIntelligenceException>
                            featureDetailsCallback) {
        featureDetailsCallback.onResult(new FeatureDetails(feature.getId()));
    }

    @Override
    public void onDownloadFeature(
            int callerUid,
            @NonNull Feature feature,
            @Nullable CancellationSignal cancellationSignal,
            @NonNull DownloadCallback downloadCallback) {
        downloadCallback.onDownloadStarted(100);
        downloadCallback.onDownloadProgress(100);
        downloadCallback.onDownloadCompleted(PersistableBundle.EMPTY);
    }

    @Override
    public void onGetReadOnlyFeatureFileDescriptorMap(
            @NonNull Feature feature,
            @NonNull Consumer<Map<String, ParcelFileDescriptor>> consumer) {
        consumer.accept(new HashMap<>());
    }

    @Override
    public void onGetFeatureMetadata(@NonNull Feature feature, @NonNull Consumer<Bundle> consumer) {
        consumer.accept(new Bundle());
    }

    @Override
    public void onListEmbeddingModels(
            int callerUid,
            @NonNull
                    OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException> callback) {
        callback.onResult(new ArrayList<>());
    }

    @Override
    public void onFetchEmbeddingModel(
            int callerUid,
            @NonNull String modelSignature,
            @NonNull OutcomeReceiver<EmbeddingModel, OnDeviceIntelligenceException> callback) {
        callback.onResult(
                new EmbeddingModel(
                        new Feature.Builder(1).build(),
                        "test-embedding-model",
                        128,
                        List.of(EmbeddingModel.MODALITY_TEXT),
                        1024,
                        LocaleList.getEmptyLocaleList()));
    }

    @Override
    public void onFetchImageDescriptionModel(
            int callerUid,
            @NonNull String modelSignature,
            @NonNull
                    OutcomeReceiver<ImageDescriptionModel, OnDeviceIntelligenceException>
                            callback) {
        callback.onResult(
                new ImageDescriptionModel(
                        new Feature.Builder(1).build(),
                        "test-image-description-model",
                        1024,
                        LocaleList.getEmptyLocaleList()));
    }

    @Override
    public void onListImageDescriptionModels(
            int callerUid,
            @NonNull
                    OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>
                            callback) {
        callback.onResult(new ArrayList<>());
    }

    @Override
    public void onFetchContentProtectionModel(
            int callerUid,
            @NonNull
                    OutcomeReceiver<ContentProtectionModel, OnDeviceIntelligenceException>
                            callback) {
        callback.onResult(
                new ContentProtectionModel(
                        new Feature.Builder(1).build(),
                        "test-cp-model",
                        ContentProtectionResponse.FLAG_CATEGORY_HEALTH,
                        100000));
    }
}
