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

package android.service.personalcontext.cts;

import android.service.contentcapture.ContentCaptureAllowlistEntry;
import android.service.contentcapture.ContentCaptureProcessingConfigurationProviderService;
import android.service.contentcapture.ContentCaptureProcessingRule;
import android.service.contentcapture.MemoryRecentViewRule;
import android.service.contentcapture.MemoryUserInputRule;
import android.util.Log;

import androidx.annotation.NonNull;

import java.util.List;
import java.util.concurrent.CountDownLatch;

/**
 * Test configuration provider service returning allowlists and rules for {@code
 * android.personalcontext.cts}.
 */
public class TestConfigurationProviderService
        extends ContentCaptureProcessingConfigurationProviderService {
    private static final String TAG = "TestConfigProvider";
    public static final String PACKAGE_NAME = "android.personalcontext.cts";
    public static volatile CountDownLatch sRulesFetchedLatch = new CountDownLatch(1);

    @Override
    @NonNull
    public List<ContentCaptureAllowlistEntry> onGetAllowlist() {
        Log.d(TAG, "onGetAllowlist called");
        return List.of(new ContentCaptureAllowlistEntry(PACKAGE_NAME));
    }

    @Override
    @NonNull
    public List<ContentCaptureProcessingRule> onGetRules() {
        Log.d(TAG, "onGetRules called");
        try {
            return List.of(
                    new MemoryRecentViewRule(PACKAGE_NAME),
                    new MemoryUserInputRule(PACKAGE_NAME, PACKAGE_NAME + "/id:search_input"));
        } finally {
            if (sRulesFetchedLatch != null) {
                sRulesFetchedLatch.countDown();
            }
        }
    }
}
