/*
 * Copyright (C) 2021 The Android Open Source Project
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

package android.text.fonts;

import static com.google.common.truth.Truth.assertThat;

import static org.testng.Assert.assertThrows;

import android.graphics.fonts.FontFileUpdateRequest;
import android.os.ParcelFileDescriptor;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Random;

@SmallTest
@RunWith(AndroidJUnit4.class)
public final class FontFileUpdateRequestTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void construct() throws Exception {
        // Roboto-Regular.ttf is always available.
        File robotoFile = new File(FontTestUtil.getFontsDir() + "Roboto-Regular.ttf");
        ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(robotoFile, ParcelFileDescriptor.MODE_READ_ONLY);
        byte[] signature = new byte[256];
        new Random(0).nextBytes(signature);

        FontFileUpdateRequest request = new FontFileUpdateRequest(pfd, signature);
        assertThat(request.getParcelFileDescriptor()).isEqualTo(pfd);
        assertThat(request.getSignature()).isEqualTo(signature);

        assertThrows(NullPointerException.class, () -> new FontFileUpdateRequest(null, signature));
        assertThrows(NullPointerException.class, () -> new FontFileUpdateRequest(pfd, null));
    }

    @Test
    @RequiresFlagsEnabled(com.android.text.flags.Flags.FLAG_ADD_SUPPLEMENTAL_FONT)
    @ApiTest(apis = {"android.graphics.fonts.FontFileUpdateRequest#getType"})
    public void getType_fromDefaultConstructor_getDefaultType() throws Exception {
        File robotoFile = new File(FontTestUtil.getFontsDir() + "Roboto-Regular.ttf");
        ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(robotoFile, ParcelFileDescriptor.MODE_READ_ONLY);
        byte[] signature = new byte[256];
        new Random(0).nextBytes(signature);

        FontFileUpdateRequest request = new FontFileUpdateRequest(pfd, signature);
        assertThat(request.getType()).isEqualTo(FontFileUpdateRequest.TYPE_DEFAULT);
    }

    @Test
    @RequiresFlagsEnabled(com.android.text.flags.Flags.FLAG_ADD_SUPPLEMENTAL_FONT)
    @ApiTest(
            apis = {
                "android.graphics.fonts.FontFamilyUpdateRequest.FontFamily.Builder#Builder",
                "android.graphics.fonts.FontFileUpdateRequest#getType"
            })
    public void constructWithType_defaultType() throws Exception {
        File robotoFile = new File(FontTestUtil.getFontsDir() + "Roboto-Regular.ttf");
        ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(robotoFile, ParcelFileDescriptor.MODE_READ_ONLY);
        byte[] signature = new byte[256];
        new Random(0).nextBytes(signature);
        FontFileUpdateRequest request =
                new FontFileUpdateRequest(pfd, signature, FontFileUpdateRequest.TYPE_DEFAULT);

        assertThat(request.getParcelFileDescriptor()).isEqualTo(pfd);
        assertThat(request.getSignature()).isEqualTo(signature);
        assertThat(request.getType()).isEqualTo(FontFileUpdateRequest.TYPE_DEFAULT);
    }

    @Test
    @RequiresFlagsEnabled(com.android.text.flags.Flags.FLAG_ADD_SUPPLEMENTAL_FONT)
    @ApiTest(
            apis = {
                "android.graphics.fonts.FontFamilyUpdateRequest.FontFamily.Builder#Builder",
                "android.graphics.fonts.FontFileUpdateRequest#getType"
            })
    public void constructWithType_supplementalType() throws Exception {
        File robotoFile = new File(FontTestUtil.getFontsDir() + "Roboto-Regular.ttf");
        ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(robotoFile, ParcelFileDescriptor.MODE_READ_ONLY);
        byte[] signature = new byte[256];
        new Random(0).nextBytes(signature);
        FontFileUpdateRequest request =
                new FontFileUpdateRequest(pfd, signature, FontFileUpdateRequest.TYPE_SUPPLEMENTAL);

        assertThat(request.getParcelFileDescriptor()).isEqualTo(pfd);
        assertThat(request.getSignature()).isEqualTo(signature);
        assertThat(request.getType()).isEqualTo(FontFileUpdateRequest.TYPE_SUPPLEMENTAL);
    }
}
