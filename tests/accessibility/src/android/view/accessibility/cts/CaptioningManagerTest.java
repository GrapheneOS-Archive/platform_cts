/*
 * Copyright (C) 2015 The Android Open Source Project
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

package android.view.accessibility.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import android.Manifest;
import android.accessibility.cts.common.AccessibilityDumpOnFailureRule;
import android.accessibilityservice.cts.utils.ActivityLaunchUtils;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.res.Resources;
import android.os.ParcelFileDescriptor;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.accessibility.CaptioningManager;
import android.view.accessibility.CaptioningManager.CaptionStyle;
import android.view.accessibility.CaptioningManager.CaptioningChangeListener;
import android.view.accessibility.Flags;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * Tests whether the CaptioningManager APIs are functional.
 */
@RunWith(AndroidJUnit4.class)
public class CaptioningManagerTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public final AccessibilityDumpOnFailureRule mDumpOnFailureRule =
            new AccessibilityDumpOnFailureRule();

    private static final int LISTENER_TIMEOUT = 3000;
    private CaptioningManager mManager;
    private Instrumentation mInstrumentation;
    private UiAutomation mUiAutomation;

    @Before
    public void setUp() throws Exception {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();

        mManager = mInstrumentation.getTargetContext().getSystemService(CaptioningManager.class);

        assertNotNull("Obtained captioning manager", mManager);

        mUiAutomation = mInstrumentation.getUiAutomation();
    }

    @After
    public void cleanUp() {
        // Turn off all captioning related settings
        putSecureSetting("odi_captions_enabled", "0");
        putSecureSetting("odi_captions_volume_ui_enabled", "0");
        putSecureSetting("accessibility_captioning_enabled", "0");
        putSecureSetting("accessibility_captioning_easy_reader_enabled", "0");

        deleteSecureSetting("accessibility_captioning_locale");

        // Remove all system dialogs and go back home
        ActivityLaunchUtils.homeScreenOrBust(mInstrumentation.getContext(), mUiAutomation);
    }

    /**
     * Tests whether a client can observe changes in caption properties.
     */
    @Test
    public void testChangeListener() {
        putSecureSetting("accessibility_captioning_enabled","0");
        putSecureSetting("accessibility_captioning_preset", "1");
        putSecureSetting("accessibility_captioning_locale", "en_US");
        putSecureSetting("accessibility_captioning_font_scale", "1.0");
        // TODO (b209352162): We need to backup and restore the original values for
        //  these two setting keys.
        putSecureSetting("odi_captions_enabled", "0");
        putSecureSetting("odi_captions_volume_ui_enabled", "0");

        CaptioningChangeListener mockListener = mock(CaptioningChangeListener.class);
        mManager.addCaptioningChangeListener(mockListener);

        putSecureSetting("accessibility_captioning_enabled", "1");
        verify(mockListener, timeout(LISTENER_TIMEOUT)).onEnabledChanged(true);

        // Style change gets posted in a Runnable, so we need to wait for idle.
        putSecureSetting("accessibility_captioning_preset", "-1");
        mInstrumentation.waitForIdleSync();
        verify(mockListener, timeout(LISTENER_TIMEOUT)).onUserStyleChanged(any());

        putSecureSetting("accessibility_captioning_locale", "ja_JP");
        verify(mockListener, timeout(LISTENER_TIMEOUT)).onLocaleChanged(any());

        putSecureSetting("accessibility_captioning_font_scale", "2.0");
        verify(mockListener, timeout(LISTENER_TIMEOUT)).onFontScaleChanged(anyFloat());

        putSecureSetting("odi_captions_enabled", "1");
        verify(mockListener, timeout(LISTENER_TIMEOUT)).onSystemAudioCaptioningChanged(true);

        putSecureSetting("odi_captions_volume_ui_enabled", "1");
        verify(mockListener, timeout(LISTENER_TIMEOUT).atLeastOnce())
                .onSystemAudioCaptioningUiChanged(true);

        mManager.removeCaptioningChangeListener(mockListener);

        Mockito.reset(mockListener);

        putSecureSetting("accessibility_captioning_enabled","0");
        putSecureSetting("odi_captions_enabled", "0");
        putSecureSetting("odi_captions_volume_ui_enabled", "0");
        verifyNoMoreInteractions(mockListener);

        try {
            mManager.removeCaptioningChangeListener(mockListener);
        } catch (Exception e) {
            throw new AssertionError("Fails silently when removing listener twice", e);
        }
    }

    @Test
    public void testProperties() {
        putSecureSetting("accessibility_captioning_font_scale", "2.0");
        putSecureSetting("accessibility_captioning_locale", "ja_JP");
        putSecureSetting("accessibility_captioning_enabled", "1");

        assertEquals("Test runner set font scale to 2.0", 2.0f, mManager.getFontScale(), 0f);
        assertEquals("Test runner set locale to Japanese", Locale.JAPAN, mManager.getLocale());
        assertEquals("Test runner set enabled to true", true, mManager.isEnabled());
    }

    @Test
    public void testUserStyle() {
        putSecureSetting("accessibility_captioning_preset", "-1");
        putSecureSetting("accessibility_captioning_foreground_color", "511");
        putSecureSetting("accessibility_captioning_background_color", "511");
        putSecureSetting("accessibility_captioning_window_color", "511");
        putSecureSetting("accessibility_captioning_edge_color", "511");
        putSecureSetting("accessibility_captioning_edge_type", "-1");
        deleteSecureSetting("accessibility_captioning_typeface");

        CaptionStyle userStyle = mManager.getUserStyle();
        assertNotNull("Default user style is not null", userStyle);
        assertFalse("Default user style has no edge type", userStyle.hasEdgeType());
        assertFalse("Default user style has no edge color", userStyle.hasEdgeColor());
        assertFalse("Default user style has no foreground color", userStyle.hasForegroundColor());
        assertFalse("Default user style has no background color", userStyle.hasBackgroundColor());
        assertFalse("Default user style has no window color", userStyle.hasWindowColor());
        assertNull("Default user style has no typeface", userStyle.getTypeface());
    }

    @Test
    public void testCaptionLocaleWithScript() {
        putSecureSetting("accessibility_captioning_locale", "zh_HK_#Hant");

        Locale locale = mManager.getLocale();
        assertNotNull(locale);
        assertEquals("zh", locale.getLanguage());
        assertEquals("HK", locale.getCountry());
        assertEquals("Hant", locale.getScript());
        assertEquals("", locale.getVariant());
    }

    @Test
    public void testIsCallCaptioningEnabled() {
        Resources resources = mInstrumentation.getTargetContext().getResources();
        // com.android.internal.R is not visible to this test so we need
        // to query for the resource id.
        int resourceId = resources.getIdentifier(
                "config_systemCaptionsServiceCallsEnabled", "bool", "android");

        boolean expected = false;

        try {
            expected = resources.getBoolean(resourceId);
        } catch (Resources.NotFoundException e) {
            // If the resource isn't defined then the return value should be false
        }

        boolean actual = mManager.isCallCaptioningEnabled();

        assertEquals(expected, actual);
    }

    @Test(expected = SecurityException.class)
    public void testSetSystemAudioCaptionWithoutPermission_throwSecurityException() {
        mManager.setSystemAudioCaptioningEnabled(true);
    }

    @Test(expected = SecurityException.class)
    public void testSetSystemAudioCaptionUiWithoutPermission_throwSecurityException() {
        mManager.setSystemAudioCaptioningUiEnabled(true);
    }

    @Test
    public void testSystemAudioCaption() {
        putSecureSetting("odi_captions_enabled", "0");
        putSecureSetting("odi_captions_volume_ui_enabled", "0");
        mUiAutomation.adoptShellPermissionIdentity(Manifest.permission.SET_SYSTEM_AUDIO_CAPTION);
        try {
            mManager.setSystemAudioCaptioningEnabled(true);
            assertTrue("Test runner set system audio caption enabled to true",
                    mManager.isSystemAudioCaptioningEnabled());

            mManager.setSystemAudioCaptioningUiEnabled(true);
            assertTrue("Test runner set system audio caption ui enabled to true",
                    mManager.isSystemAudioCaptioningUiEnabled());
        } finally {
            mUiAutomation.dropShellPermissionIdentity();
            putSecureSetting("odi_captions_enabled", "0");
            putSecureSetting("odi_captions_volume_ui_enabled", "0");
        }
    }

    private boolean isEasyReaderSupported() {
        Resources resources = mInstrumentation.getTargetContext().getResources();
        int resourceId =
                resources.getIdentifier("config_easyReaderCaptionsSupported", "bool", "android");
        boolean isEasyReaderSupported = false;
        try {
            isEasyReaderSupported = resources.getBoolean(resourceId);
        } catch (Resources.NotFoundException e) {
            // If the resource isn't defined then the return value should be false
        }
        return isEasyReaderSupported;
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAPTIONS_EASY_READER)
    public void testEasyReaderCaptions_getLocale_singleVariant() {
        assumeTrue(isEasyReaderSupported());

        Locale locale;
        putSecureSetting("accessibility_captioning_locale", "ja_JP");

        // Easy Reader enabled.
        putSecureSetting("accessibility_captioning_easy_reader_enabled", "1");
        locale = mManager.getLocale();
        assertNotNull(locale);
        assertEquals("simple", locale.getVariant());

        // Easy Reader disabled.
        putSecureSetting("accessibility_captioning_easy_reader_enabled", "0");
        locale = mManager.getLocale();
        assertNotNull(locale);
        assertEquals("", locale.getVariant());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAPTIONS_EASY_READER)
    public void testEasyReaderCaptions_getLocale_singleVariant_defaultLanguage() {
        assumeTrue(isEasyReaderSupported());

        Locale locale;
        // Not setting a language = default/system language.
        assertNull(mManager.getLocale());

        // Easy Reader enabled.
        putSecureSetting("accessibility_captioning_easy_reader_enabled", "1");
        locale = mManager.getLocale();
        assertNotNull(locale);
        assertEquals("simple", locale.getVariant());

        // Easy Reader disabled.
        putSecureSetting("accessibility_captioning_easy_reader_enabled", "0");
        locale = mManager.getLocale();
        // No locale should be set if the default locale is used.
        assertNull(locale);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAPTIONS_EASY_READER)
    public void testEasyReaderCaptions_getLocale_multipleVariants() {
        assumeTrue(isEasyReaderSupported());

        Locale locale;
        putSecureSetting("accessibility_captioning_locale", "de_DE_1996");

        // Easy Reader enabled.
        putSecureSetting("accessibility_captioning_easy_reader_enabled", "1");
        locale = mManager.getLocale();
        assertNotNull(locale);
        assertEquals("1996_simple", locale.getVariant());

        // Easy Reader disabled.
        putSecureSetting("accessibility_captioning_easy_reader_enabled", "0");
        locale = mManager.getLocale();
        assertNotNull(locale);
        assertEquals("1996", locale.getVariant());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAPTIONS_EASY_READER)
    public void testEasyReaderCaptions_getLocale_withScript() {
        assumeTrue(isEasyReaderSupported());

        Locale locale;
        putSecureSetting("accessibility_captioning_locale", "zh_HK_#Hant");

        // Easy Reader enabled.
        putSecureSetting("accessibility_captioning_easy_reader_enabled", "1");
        locale = mManager.getLocale();
        assertNotNull(locale);
        assertEquals("simple", locale.getVariant());
        assertEquals("Hant", locale.getScript());

        // Easy Reader disabled.
        putSecureSetting("accessibility_captioning_easy_reader_enabled", "0");
        locale = mManager.getLocale();
        assertNotNull(locale);
        assertEquals("", locale.getVariant());
        assertEquals("Hant", locale.getScript());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAPTIONS_EASY_READER)
    public void testEasyReaderCaptions_changeListener_getLocaleUpdate() {
        assumeTrue(isEasyReaderSupported());

        putSecureSetting("accessibility_captioning_locale", "ja_JP");

        CaptioningChangeListener mockListener = mock(CaptioningChangeListener.class);
        mManager.addCaptioningChangeListener(mockListener);

        try {
            // Easy Reader disabled.
            putSecureSetting("accessibility_captioning_easy_reader_enabled", "1");
            verify(mockListener, timeout(LISTENER_TIMEOUT)).onLocaleChanged(any());
            Mockito.clearInvocations(mockListener);

            // Easy Reader disabled.
            putSecureSetting("accessibility_captioning_easy_reader_enabled", "0");
            verify(mockListener, timeout(LISTENER_TIMEOUT)).onLocaleChanged(any());
        } finally {
            mManager.removeCaptioningChangeListener(mockListener);
        }
    }

    private void deleteSecureSetting(String name) {
        execShellCommand("settings delete secure " + name);
    }

    private void putSecureSetting(String name, String value) {
        execShellCommand("settings put secure " + name + " " + value);
    }

    private void execShellCommand(String cmd) {
        ParcelFileDescriptor pfd = mUiAutomation.executeShellCommand(cmd);
        InputStream is = new FileInputStream(pfd.getFileDescriptor());
        try {
            final byte[] buffer = new byte[8192];
            while ((is.read(buffer)) != -1);
        } catch (IOException e) {
            throw new RuntimeException("Failed to exec: " + cmd);
        }
    }
}
