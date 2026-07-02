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

package android.contentcaptureservice.cts.processing;

import android.service.contentcapture.ContentCaptureAllowlistEntry;
import android.service.contentcapture.ContentCaptureProcessingConfigurationProviderService;
import android.service.contentcapture.ContentCaptureProcessingRule;
import android.service.contentcapture.MemoryRecentViewRule;
import android.service.contentcapture.MemoryUserInputRule;

import androidx.annotation.NonNull;

import java.util.List;

/** CTS implementation of ContentCaptureProcessingConfigurationProviderService. */
public class CtsConfigurationProviderService extends ContentCaptureProcessingConfigurationProviderService {

    public static final java.util.concurrent.CountDownLatch sRulesFetchedLatch =
            new java.util.concurrent.CountDownLatch(1);

    @NonNull
    @Override
    public List<ContentCaptureAllowlistEntry> onGetAllowlist() {
        return List.of(
                new ContentCaptureAllowlistEntry("android.contentcaptureservice.cts")
        );
    }

    @NonNull
    @Override
    public List<ContentCaptureProcessingRule> onGetRules() {
        android.util.Log.d("CtsConfProvider", "onGetRules invoked by system server");
        sRulesFetchedLatch.countDown();
        return List.of(
                new MemoryRecentViewRule("android.contentcaptureservice.cts"),
                new MemoryUserInputRule("android.contentcaptureservice.cts", "android.contentcaptureservice.cts:id/search_input"),
                new MemoryUserInputRule("android.contentcaptureservice.cts", "android.contentcaptureservice.cts/id:search_input")
        );
    }
}
