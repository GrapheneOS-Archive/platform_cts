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

package android.localemanager.cts.legacy.app;

import static com.google.common.truth.Truth.assertThat;

import android.content.Context;
import android.content.res.Resources;
import android.os.LocaleList;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/**
 * Device-side instrumentation tests for apps targeting the current SDK.
 *
 * <p>Verifies that for apps targeting current SDK, Android maps language codes to new ISO language
 * codes (id, he, yi) rather than obsolete equivalents (in, iw, ji) during real process startup,
 * both in {@link Locale#getDefault()} and in {@link Resources} string resolution.
 */
@RunWith(AndroidJUnit4.class)
public class NewLocaleCodeTest {

    @Test
    public void testIndonesian_currentSdk() {
        assertNewLocaleAndResource("id", "Indonesian ISO (id)");
    }

    @Test
    public void testHebrew_currentSdk() {
        assertNewLocaleAndResource("he", "Hebrew ISO (he)");
    }

    @Test
    public void testYiddish_currentSdk() {
        assertNewLocaleAndResource("yi", "Yiddish ISO (yi)");
    }

    private void assertNewLocaleAndResource(
            String expectedLanguageCode, String expectedResourceString) {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Resources resources = context.getResources();

        // 1. Verify default locale language code
        assertThat(Locale.getDefault().getLanguage()).isEqualTo(expectedLanguageCode);

        // 2. Verify configuration locale language code
        LocaleList locales = resources.getConfiguration().getLocales();
        assertThat(locales.isEmpty()).isFalse();
        assertThat(locales.get(0).getLanguage()).isEqualTo(expectedLanguageCode);

        // 3. Verify AAPT resource string resolution from new ISO resource folder (e.g. values-id)
        assertThat(resources.getString(R.string.test_string)).isEqualTo(expectedResourceString);
    }
}
