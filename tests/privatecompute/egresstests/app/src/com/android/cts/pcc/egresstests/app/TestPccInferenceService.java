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

import android.app.ondeviceintelligence.Content;
import android.app.ondeviceintelligence.Feature;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.app.ondeviceintelligence.Part;
import android.app.ondeviceintelligence.ProcessingCallback;
import android.app.ondeviceintelligence.ProcessingSignal;
import android.app.ondeviceintelligence.StreamingProcessingCallback;
import android.app.ondeviceintelligence.TokenInfo;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionRequest;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionResponse;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OutcomeReceiver;
import android.os.PersistableBundle;
import android.service.ondeviceintelligence.OnDeviceSandboxedInferenceService;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.Executor;

/**
 * Sample implementation of {@link OnDeviceSandboxedInferenceService} for PCC Egress CTS testing.
 */
public class TestPccInferenceService extends OnDeviceSandboxedInferenceService {
    private static final String TAG = "TestPccInferenceService";

    @NonNull
    @Override
    public Executor getCallbackExecutor() {
        return getMainExecutor();
    }

    @Override
    public void onTokenInfoRequest(
            int callerUid,
            @NonNull Feature feature,
            @NonNull Bundle request,
            @Nullable CancellationSignal cancellationSignal,
            @NonNull OutcomeReceiver<TokenInfo, OnDeviceIntelligenceException> callback) {
        callback.onResult(new TokenInfo(0, PersistableBundle.EMPTY));
    }

    @Override
    public void onTokenInfoRequest(
            int callerUid,
            @NonNull Feature feature,
            @NonNull Content request,
            @Nullable CancellationSignal cancellationSignal,
            @NonNull OutcomeReceiver<TokenInfo, OnDeviceIntelligenceException> callback) {
        callback.onResult(new TokenInfo(request.getParts().size()));
    }

    @Override
    public void onProcessRequestStreaming(
            int callerUid,
            @NonNull Feature feature,
            @NonNull Bundle request,
            int requestType,
            @Nullable CancellationSignal cancellationSignal,
            @Nullable ProcessingSignal processingSignal,
            @NonNull StreamingProcessingCallback callback) {}

    @Override
    public void onProcessRequest(
            int callerUid,
            @NonNull Feature feature,
            @NonNull Bundle request,
            int requestType,
            @Nullable CancellationSignal cancellationSignal,
            @Nullable ProcessingSignal processingSignal,
            @NonNull ProcessingCallback callback) {
        callback.onResult(new Bundle());
    }

    @Override
    public void onUpdateProcessingState(
            @NonNull Bundle processingState,
            @NonNull OutcomeReceiver<PersistableBundle, OnDeviceIntelligenceException> callback) {
        callback.onResult(PersistableBundle.EMPTY);
    }

    @Override
    public void onScanContent(
            int callerUid,
            @NonNull Feature feature,
            @NonNull ContentProtectionRequest request,
            @Nullable CancellationSignal cancellationSignal,
            @NonNull
                    OutcomeReceiver<ContentProtectionResponse, OnDeviceIntelligenceException>
                            callback) {
        Log.i(TAG, "onScanContent called");

        Content content = request.getContent();
        long categoriesBitmask = 0L;
        boolean isSensitive = false;

        if (content != null && !content.getParts().isEmpty()) {
            for (Part part : content.getParts()) {
                String text = part.getText();
                if (text != null) {
                    if (text.contains("timeout")) {
                        Log.i(TAG, "Simulating onScanContent timeout by withholding callback");
                        return;
                    }
                    if (text.contains("health")) {
                        categoriesBitmask |= ContentProtectionResponse.FLAG_CATEGORY_HEALTH;
                        isSensitive = true;
                    }
                    if (text.contains("politics")) {
                        categoriesBitmask |= ContentProtectionResponse.FLAG_CATEGORY_POLITICS;
                        isSensitive = true;
                    }
                    if (text.contains("religion")) {
                        categoriesBitmask |= ContentProtectionResponse.FLAG_CATEGORY_RELIGION;
                        isSensitive = true;
                    }
                    if (text.contains("finance") || text.contains("financial")) {
                        categoriesBitmask |= ContentProtectionResponse.FLAG_CATEGORY_FINANCE;
                        isSensitive = true;
                    }
                    if (text.contains("race")) {
                        categoriesBitmask |= ContentProtectionResponse.FLAG_CATEGORY_RACE;
                        isSensitive = true;
                    }
                    if (text.contains("sexual_orientation")) {
                        categoriesBitmask |=
                                ContentProtectionResponse.FLAG_CATEGORY_SEXUAL_ORIENTATION;
                        isSensitive = true;
                    }
                    if (text.contains("biometrics")) {
                        categoriesBitmask |= ContentProtectionResponse.FLAG_CATEGORY_BIOMETRICS;
                        isSensitive = true;
                    }
                    if (text.contains("trade_unions")) {
                        categoriesBitmask |= ContentProtectionResponse.FLAG_CATEGORY_TRADE_UNIONS;
                        isSensitive = true;
                    }
                    if (text.contains("sensitive") && categoriesBitmask == 0L) {
                        categoriesBitmask |= ContentProtectionResponse.FLAG_CATEGORY_HEALTH;
                        isSensitive = true;
                    }
                }
            }
        }

        ContentProtectionResponse response =
                isSensitive
                        ? ContentProtectionResponse.createSensitive(categoriesBitmask)
                        : ContentProtectionResponse.createInsensitive();

        callback.onResult(response);
    }
}
