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
import android.app.ondeviceintelligence.Part;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionRequest;
import android.os.Parcel;
import android.os.PersistableBundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class ContentProtectionRequestTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionRequestMethods() throws IOException {
        Content content = new Content(List.of(Part.createText("text")));
        try (ContentProtectionRequest request = new ContentProtectionRequest(content)) {
            assertThat(request.getContent()).isEqualTo(content);
            assertThat(request.describeContents()).isEqualTo(0);
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionRequestParceling() throws IOException {
        Content content = new Content(List.of(Part.createText("text")));
        try (ContentProtectionRequest request = new ContentProtectionRequest(content)) {
            Parcel parcel = Parcel.obtain();
            request.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);

            try (ContentProtectionRequest unparceledRequest =
                    ContentProtectionRequest.CREATOR.createFromParcel(parcel)) {
                assertThat(unparceledRequest.getContent().getParts()).hasSize(1);
                assertThat(unparceledRequest.getContent().getParts().get(0).getText())
                        .isEqualTo("text");
            }
            parcel.recycle();
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionRequestParcelingWithOptions() throws IOException {
        Content content = new Content(List.of(Part.createText("text")));
        PersistableBundle options = new PersistableBundle();
        options.putString("key", "val");
        try (ContentProtectionRequest request =
                new ContentProtectionRequest.Builder(content).setRequestOptions(options).build()) {
            Parcel parcel = Parcel.obtain();
            request.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);

            try (ContentProtectionRequest unparceledRequest =
                    ContentProtectionRequest.CREATOR.createFromParcel(parcel)) {
                assertThat(unparceledRequest.getContent().getParts()).hasSize(1);
                assertThat(unparceledRequest.getContent().getParts().get(0).getText())
                        .isEqualTo("text");
                assertThat(unparceledRequest.getRequestOptions().getString("key")).isEqualTo("val");
            }
            parcel.recycle();
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionRequestBuilder() throws IOException {
        Content content = new Content(List.of(Part.createText("text")));
        PersistableBundle options = new PersistableBundle();
        options.putString("key", "val");
        try (ContentProtectionRequest request =
                new ContentProtectionRequest.Builder(content).setRequestOptions(options).build()) {
            assertThat(request.getContent()).isEqualTo(content);
            assertThat(request.getRequestOptions().getString("key")).isEqualTo("val");
        }
    }
}
