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

package android.localemanager.cts.legacy;

import static com.google.common.truth.Truth.assertThat;

import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Host-side CTS tests verifying end-to-end legacy vs. new ISO locale code behavior.
 *
 * <p>A host-side test is required here because reproducing the original app locale discrepancy bug
 * (b/372909029) requires setting per-app language overrides via shell commands ({@code cmd locale
 * set-app-locales}) prior to launching the test app process. When the device instrumentation test
 * runner launches the target app process, {@code ActivityThread} initializes the process resources,
 * default locale, and compat flags based on the pre-configured per-app locale override during early
 * process startup. Host-side orchestration is needed to set up the app locales, execute the
 * separate device test processes, and reset the app locales afterwards.
 *
 * <p>Verifies that for apps targeting SDK 34 (UPSIDE_DOWN_CAKE), Android continues to map new ISO
 * language codes (id, he, yi) to their legacy obsolete equivalents (in, iw, ji) during real process
 * startup and resource resolution, whereas apps targeting SDK 35 (VANILLA_ICE_CREAM) or later use
 * the modern ISO language codes.
 */
@RunWith(DeviceJUnit4ClassRunner.class)
public class LegacyLocaleCodeHostTest extends BaseHostJUnit4Test {

    private static final String APP34_PKG = "android.localemanager.cts.legacy.app34";
    private static final String APP34_APK = "CtsLegacyLocaleCodeTestApp34.apk";
    private static final String APP34_CLASS =
            "android.localemanager.cts.legacy.app34.LegacyLocaleCodeTest";

    private static final String APP_PKG = "android.localemanager.cts.legacy.app";
    private static final String APP_APK = "CtsLegacyLocaleCodeTestApp.apk";
    private static final String APP_CLASS =
            "android.localemanager.cts.legacy.app.NewLocaleCodeTest";

    private static final String EMPTY_LANGUAGE_TAGS = "";

    @Before
    public void setUp() throws Exception {
        ITestDevice device = getDevice();
        assertThat(device).isNotNull();
        installPackage(APP34_APK);
        installPackage(APP_APK);
        resetAppLocales();
    }

    @After
    public void tearDown() throws Exception {
        resetAppLocales();
    }

    @Test
    public void testIndonesian_sdk34_returnsLegacyCodeIn() throws Exception {
        setAppLocales(APP34_PKG, "id");
        assertThat(runDeviceTests(APP34_PKG, APP34_CLASS, "testIndonesian_sdk34")).isTrue();
    }

    @Test
    public void testHebrew_sdk34_returnsLegacyCodeIw() throws Exception {
        setAppLocales(APP34_PKG, "he");
        assertThat(runDeviceTests(APP34_PKG, APP34_CLASS, "testHebrew_sdk34")).isTrue();
    }

    @Test
    public void testYiddish_sdk34_returnsLegacyCodeJi() throws Exception {
        setAppLocales(APP34_PKG, "yi");
        assertThat(runDeviceTests(APP34_PKG, APP34_CLASS, "testYiddish_sdk34")).isTrue();
    }

    @Test
    public void testIndonesian_currentSdk_returnsNewIsoCodeId() throws Exception {
        setAppLocales(APP_PKG, "id");
        assertThat(runDeviceTests(APP_PKG, APP_CLASS, "testIndonesian_currentSdk")).isTrue();
    }

    @Test
    public void testHebrew_currentSdk_returnsNewIsoCodeHe() throws Exception {
        setAppLocales(APP_PKG, "he");
        assertThat(runDeviceTests(APP_PKG, APP_CLASS, "testHebrew_currentSdk")).isTrue();
    }

    @Test
    public void testYiddish_currentSdk_returnsNewIsoCodeYi() throws Exception {
        setAppLocales(APP_PKG, "yi");
        assertThat(runDeviceTests(APP_PKG, APP_CLASS, "testYiddish_currentSdk")).isTrue();
    }

    private void resetAppLocales() throws Exception {
        setAppLocales(APP34_PKG, EMPTY_LANGUAGE_TAGS);
        setAppLocales(APP_PKG, EMPTY_LANGUAGE_TAGS);
    }

    private void setAppLocales(String packageName, String languageTags) throws Exception {
        int currentUser = getDevice().getCurrentUser();
        getDevice()
                .executeShellCommand(
                        String.format(
                                "cmd locale set-app-locales %s --user %d --locales %s",
                                packageName, currentUser, languageTags));
    }
}
