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

package android.provider.cts.media.modern;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertNull;

import static src.android.provider.cts.media.modern.MediaStoreTestUtils.IS_CALL_SUCCESSFUL;
import static src.android.provider.cts.media.modern.MediaStoreTestUtils.queryMedia;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.cts.install.lib.TestApp;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.Arrays;

@RunWith(Parameterized.class)
public class MediaStoreLegacyLocationRedactionTest {
    private static final TestApp APP_LEGACY =
            new TestApp(
                    "TestAppLegacy",
                    "tests.mediaprovider.modern.testApp.TestAppLegacy",
                    1,
                    false,
                    "CtsMediaProviderTestAppLegacy.apk");

    @Parameterized.Parameter(0)
    public String mVolumeName;

    @Parameterized.Parameters(name = "volume={0}")
    public static Iterable<?> data() {
        return Arrays.asList(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    }

    private ContentResolver mContentResolver;

    @Before
    public void setUp() throws Exception {
        mContentResolver =
                InstrumentationRegistry.getInstrumentation()
                        .getTargetContext()
                        .getContentResolver();
    }

    @Test
    public void testQueryingMediaGeolocationDataBypasses_sdkBelowQ_returnsNull() throws Exception {
        final Uri imagesUri = MediaStore.Images.Media.getContentUri(mVolumeName);
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, "test_geo_" + System.nanoTime() + ".jpg");
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.ImageColumns.LATITUDE, 37.4220);
        values.put(MediaStore.Images.ImageColumns.LONGITUDE, -122.0841);
        final Uri testFileUri = mContentResolver.insert(imagesUri, values);

        String[][] projections =
                new String[][] {
                    new String[] {
                        MediaStore.Images.ImageColumns.LATITUDE,
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    },
                    new String[] {
                        MediaStore.Images.ImageColumns.LONGITUDE,
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    },
                    // Aggregate projection bypasses
                    new String[] {
                        "MIN(" + MediaStore.Images.ImageColumns.LATITUDE + ") AS min_lat",
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    },
                    new String[] {
                        MediaStore.Images.ImageColumns.LATITUDE + " AS my_lat",
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    },
                    new String[] {
                        MediaStore.Images.ImageColumns.LATITUDE + " my_lat",
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    },
                    new String[] {
                        "MIN(" + MediaStore.Images.ImageColumns.LATITUDE + ") min_lat",
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    },
                    // COUNT(*) - should NOT be redacted (returns row count "1")
                    new String[] {"count(*)", MediaStore.Images.ImageColumns.DISPLAY_NAME},
                    // COUNT(latitude) AS count_lat - should be redacted to null
                    new String[] {
                        "COUNT(" + MediaStore.Images.ImageColumns.LATITUDE + ") AS count_lat",
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    },
                    // DISTINCT and ALL prefix bypasses (should succeed and return null for legacy
                    // apps)
                    // Must be at index 0 so DISTINCT/ALL correctly follows SELECT in generated SQL
                    new String[] {
                        "DISTINCT " + MediaStore.Images.ImageColumns.LATITUDE,
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    },
                    new String[] {
                        "ALL " + MediaStore.Images.ImageColumns.LATITUDE,
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    },
                    new String[] {
                        "distinct " + MediaStore.Images.ImageColumns.LATITUDE,
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    },
                    new String[] {
                        "DISTINCT MIN(" + MediaStore.Images.ImageColumns.LATITUDE + ")",
                        MediaStore.Images.ImageColumns.DISPLAY_NAME
                    }
                };

        try {
            for (String[] projection : projections) {
                Bundle res = queryMedia(APP_LEGACY, testFileUri, projection);
                assertThat(res.getBoolean(IS_CALL_SUCCESSFUL)).isTrue();

                // Convert the expected column name to lowercase to be case-insensitive
                // Checked column is always at index 0
                String expectedCol =
                        getExpectedColumnName(projection[0]).toLowerCase(java.util.Locale.ROOT);

                if (expectedCol.equals("count(*)")) {
                    // count(*) does not contain sensitive columns and should remain unredacted,
                    // returning "1"
                    assertThat(getValueIgnoreCase(res, expectedCol)).isEqualTo("1");
                } else {
                    // Standard columns, MIN aggregates, and COUNT(latitude) must evaluate to null
                    assertNull(
                            "Column " + expectedCol + " should be null",
                            getValueIgnoreCase(res, expectedCol));
                }
            }
        } finally {
            mContentResolver.delete(testFileUri, null, null);
        }
    }

    private String getExpectedColumnName(String projElement) {
        String cleaned = projElement.trim();
        String upper = cleaned.toUpperCase(java.util.Locale.ROOT);
        if (upper.startsWith("DISTINCT ")) {
            cleaned = cleaned.substring("DISTINCT ".length()).trim();
        } else if (upper.startsWith("ALL ")) {
            cleaned = cleaned.substring("ALL ".length()).trim();
        }

        int lastCloseParen = cleaned.lastIndexOf(')');
        int lastSpace = cleaned.lastIndexOf(' ');

        if (lastSpace != -1 && lastSpace > lastCloseParen) {
            return cleaned.substring(lastSpace + 1).trim();
        } else {
            return cleaned;
        }
    }

    private String getValueIgnoreCase(Bundle bundle, String key) {
        for (String k : bundle.keySet()) {
            if (k.equalsIgnoreCase(key)) {
                return bundle.getString(k);
            }
        }
        return null;
    }
}
