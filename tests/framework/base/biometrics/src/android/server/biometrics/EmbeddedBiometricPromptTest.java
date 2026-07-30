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

package android.server.biometrics;

import static android.hardware.biometrics.EmbeddedBiometricPrompt.START_MODE_DEFERRED;
import static android.hardware.biometrics.EmbeddedBiometricPrompt.START_MODE_IMMEDIATE;
import static android.hardware.biometrics.Flags.FLAG_EMBEDDED_BP_API;
import static android.hardware.biometrics.SensorProperties.STRENGTH_STRONG;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.hardware.biometrics.BiometricPromptStyleSpec;
import android.hardware.biometrics.BiometricTestSession;
import android.hardware.biometrics.EmbeddedBiometricPrompt;
import android.hardware.biometrics.FallbackOption;
import android.hardware.biometrics.PromptContentItemPlainText;
import android.hardware.biometrics.PromptContentView;
import android.hardware.biometrics.PromptVerticalListContentView;
import android.hardware.biometrics.SensorProperties;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.server.biometrics.util.Utils;
import android.view.View;
import android.widget.TextView;

import com.android.compatibility.common.util.ApiTest;
import com.android.server.biometrics.nano.BiometricServiceStateProto;

import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.concurrent.Executor;

/** CTS test cases for {@link EmbeddedBiometricPrompt} and its related APIs. */
@Presubmit
@RequiresFlagsEnabled(FLAG_EMBEDDED_BP_API)
public class EmbeddedBiometricPromptTest extends BiometricTestBase {
    private static final String TAG = "BiometricTests/EmbeddedPrompt";

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Executor mExecutor = mHandler::post;

    /**
     * Test verifying all Builder setters and corresponding property getters on {@link
     * EmbeddedBiometricPrompt}.
     */
    @ApiTest(
            apis = {
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder"
                        + "#setAllowedAuthenticators",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder"
                        + "#setConfirmationRequired",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder"
                        + "#setEmbeddedContentFactory",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder"
                        + "#setExistingAuthSessionId",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder"
                        + "#setAuthenticationPurpose",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder"
                        + "#setAuthenticationCallback",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#setNegativeButton",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#setLogoRes",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#setLogoBitmap",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#setLogoDescription",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#setTitle",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#setSubtitle",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#setDescription",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#setContentView",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder"
                        + "#setPreviousTranslationOffset",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder"
                        + "#setNextTranslationOffset",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#addFallbackOption",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#build",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getEmbeddedContentFactory",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getAuthenticationCallback",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getAuthenticationExecutor",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getPreviousTranslationOffset",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getNextTranslationOffset",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#setNextTranslationOffset",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getStyleSpec",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getExistingAuthSessionId",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getFallbackOptions",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#isConfirmationRequired",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getAllowedAuthenticators",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getAuthenticationPurpose",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getLogoRes",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getLogoBitmap",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getLogoDescription",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getTitle",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getSubtitle",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getDescription",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getContentView",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getNegativeButton",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getNegativeButtonExecutor",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getNegativeButtonText"
            })
    @Test
    public void testBuilder_allGettersAndSetters() {
        assumeTrue(Utils.isFirstApiLevel29orGreater());

        final EmbeddedBiometricPrompt.EmbeddedContentFactory factory =
                context -> new TextView(context);
        final EmbeddedBiometricPrompt.AuthenticationCallback callback =
                new EmbeddedBiometricPrompt.AuthenticationCallback() {};
        final DialogInterface.OnClickListener negativeListener = (dialog, which) -> {};
        final DialogInterface.OnClickListener fallbackListener = (dialog, which) -> {};
        final Bitmap logoBitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        final PromptContentView contentView =
                new PromptVerticalListContentView.Builder()
                        .addListItem(new PromptContentItemPlainText("item"))
                        .build();

        final EmbeddedBiometricPrompt prompt =
                new EmbeddedBiometricPrompt.Builder(mContext)
                        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                        .setConfirmationRequired(true)
                        .setEmbeddedContentFactory(factory)
                        .setAuthenticationPurpose(BiometricManager.AUTHENTICATION_PURPOSE_PAYMENT)
                        .setAuthenticationCallback(mExecutor, callback)
                        .setNegativeButton("CancelText", mExecutor, negativeListener)
                        .setLogoBitmap(logoBitmap)
                        .setLogoDescription("TestLogoDesc")
                        .setTitle("TestTitle")
                        .setSubtitle("TestSubtitle")
                        .setDescription("TestDescription")
                        .setContentView(contentView)
                        .setPreviousTranslationOffset(12)
                        .setNextTranslationOffset(34)
                        .addFallbackOption(
                                "FallbackText",
                                BiometricManager.TYPE_FINGERPRINT,
                                mExecutor,
                                fallbackListener)
                        .build();

        assertEquals(factory, prompt.getEmbeddedContentFactory());
        assertEquals(callback, prompt.getAuthenticationCallback());
        assertEquals(mExecutor, prompt.getAuthenticationExecutor());
        assertTrue(prompt.isConfirmationRequired());
        assertEquals(
                BiometricManager.Authenticators.BIOMETRIC_STRONG,
                prompt.getAllowedAuthenticators());
        assertEquals(
                BiometricManager.AUTHENTICATION_PURPOSE_PAYMENT, prompt.getAuthenticationPurpose());
        assertEquals(12, prompt.getPreviousTranslationOffset());
        assertEquals(34, prompt.getNextTranslationOffset());
        assertEquals("CancelText", prompt.getNegativeButtonText().toString());
        assertEquals(negativeListener, prompt.getNegativeButton());
        assertEquals(mExecutor, prompt.getNegativeButtonExecutor());
        assertEquals(logoBitmap, prompt.getLogoBitmap());
        assertEquals("TestLogoDesc", prompt.getLogoDescription());
        assertEquals("TestTitle", prompt.getTitle().toString());
        assertEquals("TestSubtitle", prompt.getSubtitle().toString());
        assertEquals("TestDescription", prompt.getDescription().toString());
        assertEquals(contentView, prompt.getContentView());
        assertEquals(-1L, prompt.getExistingAuthSessionId());
        assertNull(prompt.getStyleSpec());

        final List<FallbackOption> fallbacks = prompt.getFallbackOptions();
        assertNotNull(fallbacks);
        assertEquals(1, fallbacks.size());
        assertEquals("FallbackText", fallbacks.get(0).getText().toString());
        assertEquals(BiometricManager.TYPE_FINGERPRINT, fallbacks.get(0).getIconType());
    }

    /** Test checking logo resource getter and setter with advanced permission. */
    @ApiTest(
            apis = {
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#setLogoRes",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getLogoRes"
            })
    @Test
    public void testBuilder_setLogoRes() {
        assumeTrue(Utils.isFirstApiLevel29orGreater());

        final int logoRes = android.R.drawable.btn_plus;
        final EmbeddedBiometricPrompt.EmbeddedContentFactory factory = context -> new View(context);

        final EmbeddedBiometricPrompt prompt =
                new EmbeddedBiometricPrompt.Builder(mContext)
                        .setEmbeddedContentFactory(factory)
                        .setTitle("Title")
                        .setLogoRes(logoRes)
                        .build();

        assertEquals(logoRes, prompt.getLogoRes());
    }

    /** Test setNextTranslationOffset updates the stored target offset dynamically. */
    @ApiTest(
            apis = {
                "android.hardware.biometrics.EmbeddedBiometricPrompt#setNextTranslationOffset",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#getNextTranslationOffset"
            })
    @Test
    public void testSetNextTranslationOffset() {
        assumeTrue(Utils.isFirstApiLevel29orGreater());

        final EmbeddedBiometricPrompt prompt =
                new EmbeddedBiometricPrompt.Builder(mContext)
                        .setEmbeddedContentFactory(context -> new View(context))
                        .setTitle("Title")
                        .setNextTranslationOffset(10)
                        .build();

        assertEquals(10, prompt.getNextTranslationOffset());
        prompt.setNextTranslationOffset(88);
        assertEquals(88, prompt.getNextTranslationOffset());
    }

    /**
     * Test building without an {@link EmbeddedBiometricPrompt.EmbeddedContentFactory} throws an
     * {@link IllegalArgumentException}.
     */
    @ApiTest(apis = {"android.hardware.biometrics.EmbeddedBiometricPrompt.Builder#build"})
    @Test
    public void testBuild_missingEmbeddedContentFactory_throwsException() {
        assumeTrue(Utils.isFirstApiLevel29orGreater());

        assertThrows(
                IllegalArgumentException.class,
                () -> new EmbeddedBiometricPrompt.Builder(mContext).setTitle("Title").build());
    }

    /**
     * Test calling {@link EmbeddedBiometricPrompt#resumeAuthentication()} before starting a session
     * throws an {@link IllegalStateException}.
     */
    @ApiTest(apis = {"android.hardware.biometrics.EmbeddedBiometricPrompt#resumeAuthentication"})
    @Test
    public void testResumeAuthentication_withoutSessionStarted_throwsException() {
        assumeTrue(Utils.isFirstApiLevel29orGreater());

        final EmbeddedBiometricPrompt prompt =
                new EmbeddedBiometricPrompt.Builder(mContext)
                        .setEmbeddedContentFactory(context -> new View(context))
                        .setTitle("Title")
                        .build();

        assertThrows(IllegalStateException.class, prompt::resumeAuthentication);
    }

    /**
     * Test calling {@link EmbeddedBiometricPrompt#pauseAuthentication()} before starting a session
     * throws an {@link IllegalStateException}.
     */
    @ApiTest(apis = {"android.hardware.biometrics.EmbeddedBiometricPrompt#pauseAuthentication"})
    @Test
    public void testPauseAuthentication_withoutSessionStarted_throwsException() {
        assumeTrue(Utils.isFirstApiLevel29orGreater());

        final EmbeddedBiometricPrompt prompt =
                new EmbeddedBiometricPrompt.Builder(mContext)
                        .setEmbeddedContentFactory(context -> new View(context))
                        .setTitle("Title")
                        .build();

        assertThrows(IllegalStateException.class, prompt::pauseAuthentication);
    }

    /** Test StartMode constants values. */
    @ApiTest(
            apis = {
                "android.hardware.biometrics.EmbeddedBiometricPrompt#START_MODE_IMMEDIATE",
                "android.hardware.biometrics.EmbeddedBiometricPrompt"
                        + "#START_MODE_IMMEDIATE_UNLESS_OCCLUDED",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#START_MODE_DEFERRED"
            })
    @Test
    public void testStartModeConstants() {
        assertEquals(0, START_MODE_IMMEDIATE);
        assertEquals(1, EmbeddedBiometricPrompt.START_MODE_IMMEDIATE_UNLESS_OCCLUDED);
        assertEquals(2, START_MODE_DEFERRED);
    }

    /**
     * Test calling default no-op methods on {@link EmbeddedBiometricPrompt.AuthenticationCallback}.
     */
    @ApiTest(
            apis = {
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onSessionStarted",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onAuthenticationError",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onAuthenticationHelp",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onAuthenticationSucceeded",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onAuthenticationFailed",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onAuthenticationPaused",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onAuthenticationResumed",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onTappedOutside",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onBackPressed"
            })
    @Test
    public void testAuthenticationCallback_defaultMethods() {
        final EmbeddedBiometricPrompt.AuthenticationCallback callback =
                new EmbeddedBiometricPrompt.AuthenticationCallback() {};

        callback.onSessionStarted(100L);
        callback.onAuthenticationError(BiometricPrompt.BIOMETRIC_ERROR_CANCELED, "Canceled");
        callback.onAuthenticationHelp(1, "Help");
        callback.onAuthenticationSucceeded(mock(BiometricPrompt.AuthenticationResult.class));
        callback.onAuthenticationFailed();
        callback.onAuthenticationPaused();
        callback.onAuthenticationResumed();
        callback.onTappedOutside();
        callback.onBackPressed();
    }

    /** Test {@link EmbeddedBiometricPrompt.EmbeddedContentFactory#createView(Context)}. */
    @ApiTest(
            apis = {
                "android.hardware.biometrics.EmbeddedBiometricPrompt.EmbeddedContentFactory"
                        + "#createView"
            })
    @Test
    public void testEmbeddedContentFactory_createView() {
        assumeTrue(Utils.isFirstApiLevel29orGreater());

        final EmbeddedBiometricPrompt.EmbeddedContentFactory factory =
                context -> new TextView(context);
        final View view = factory.createView(mContext);

        assertNotNull(view);
        assertTrue(view instanceof TextView);
    }

    /**
     * End-to-end integration test running an authenticating embedded biometric prompt session using
     * a hardware test session, verifying session startup, pausing, resuming, and termination
     * callbacks.
     */
    @ApiTest(
            apis = {
                "android.hardware.biometrics.EmbeddedBiometricPrompt#startAuthenticationSession",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#resumeAuthentication",
                "android.hardware.biometrics.EmbeddedBiometricPrompt#pauseAuthentication",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onSessionStarted",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onAuthenticationSucceeded",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onAuthenticationPaused",
                "android.hardware.biometrics.EmbeddedBiometricPrompt.AuthenticationCallback"
                        + "#onAuthenticationResumed"
            })
    @Test
    public void testStartAuthenticationSession_withBiometricTestSession() throws Exception {
        assumeTrue(Utils.isFirstApiLevel29orGreater());

        for (SensorProperties props : mSensorProperties) {
            if (props.getSensorStrength() != STRENGTH_STRONG) {
                continue;
            }

            try (BiometricTestSession session =
                            mBiometricManager.createTestSession(props.getSensorId());
                    CredentialSession credentialSession = new CredentialSession()) {
                final EmbeddedBiometricPrompt.AuthenticationCallback callback =
                        mock(EmbeddedBiometricPrompt.AuthenticationCallback.class);
                credentialSession.setCredential();
                enrollForSensor(session, props.getSensorId());

                final Handler handler = new Handler(Looper.getMainLooper());
                final Executor executor = handler::post;
                final EmbeddedBiometricPrompt prompt =
                        new EmbeddedBiometricPrompt.Builder(mContext)
                                .setAllowedAuthenticators(
                                        BiometricManager.Authenticators.BIOMETRIC_STRONG)
                                .setEmbeddedContentFactory(context -> new TextView(context))
                                .setTitle("Embedded Auth Test")
                                .setBackgroundAuthenticationAllowed(true)
                                .build();

                prompt.startAuthenticationSession(
                        new CancellationSignal(), START_MODE_IMMEDIATE, executor, callback);

                final ArgumentCaptor<Long> sessionIdCaptor = ArgumentCaptor.forClass(Long.class);
                verify(callback, timeout(3000)).onSessionStarted(sessionIdCaptor.capture());
                assertEquals((long) sessionIdCaptor.getValue(), prompt.getExistingAuthSessionId());

                waitForState(BiometricServiceStateProto.STATE_AUTH_STARTED_UI_SHOWING);

                // Verify pauseAuthentication and resumeAuthentication succeed during active session
                prompt.pauseAuthentication();
                verify(callback, timeout(3000)).onAuthenticationPaused();

                prompt.resumeAuthentication();
                verify(callback, timeout(3000)).onAuthenticationResumed();

                successfullyAuthenticate(session, Utils.getUserId(), callback);
            }
        }
    }

    /**
     * Test passing an existing session ID not owned by calling process to setExistingAuthSessionId
     * triggers SecurityException during state restoration.
     */
    @ApiTest(
            apis = {
                "android.hardware.biometrics.EmbeddedBiometricPrompt.Builder"
                        + "#setExistingAuthSessionId"
            })
    @Test
    public void testSetExistingAuthSessionId_unownedSession_throwsSecurityException() {
        assumeTrue(Utils.isFirstApiLevel29orGreater());

        assertThrows(
                SecurityException.class,
                () ->
                        new EmbeddedBiometricPrompt.Builder(mContext)
                                .setEmbeddedContentFactory(context -> new TextView(context))
                                .setTitle("Title")
                                .setExistingAuthSessionId(9999999L)
                                .build());
    }

    /** Test {@link BiometricPromptStyleSpec} constructor and getters. */
    @ApiTest(
            apis = {
                "android.hardware.biometrics.BiometricPromptStyleSpec#BiometricPromptStyleSpec",
                "android.hardware.biometrics.BiometricPromptStyleSpec#getBackgroundColor",
                "android.hardware.biometrics.BiometricPromptStyleSpec#getWidth",
                "android.hardware.biometrics.BiometricPromptStyleSpec#getHeight",
                "android.hardware.biometrics.BiometricPromptStyleSpec#getCornerRadius"
            })
    @Test
    public void testBiometricPromptStyleSpec_constructorAndGetters() {
        final int backgroundColor = Color.BLUE;
        final int width = 100;
        final int height = 200;
        final int cornerRadius = 15;

        final BiometricPromptStyleSpec spec =
                new BiometricPromptStyleSpec(backgroundColor, width, height, cornerRadius);

        assertEquals(backgroundColor, spec.getBackgroundColor());
        assertEquals(width, spec.getWidth());
        assertEquals(height, spec.getHeight());
        assertEquals(cornerRadius, spec.getCornerRadius());
    }

    /** Test {@link BiometricPromptStyleSpec} parceling implementation. */
    @ApiTest(
            apis = {
                "android.hardware.biometrics.BiometricPromptStyleSpec#describeContents",
                "android.hardware.biometrics.BiometricPromptStyleSpec#writeToParcel",
                "android.hardware.biometrics.BiometricPromptStyleSpec#CREATOR"
            })
    @Test
    public void testBiometricPromptStyleSpec_parcelable() {
        final int backgroundColor = Color.RED;
        final int width = 300;
        final int height = 400;
        final int cornerRadius = 25;

        final BiometricPromptStyleSpec spec =
                new BiometricPromptStyleSpec(backgroundColor, width, height, cornerRadius);

        assertEquals(0, spec.describeContents());

        final Parcel parcel = Parcel.obtain();
        try {
            spec.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);

            final BiometricPromptStyleSpec createdFromParcel =
                    BiometricPromptStyleSpec.CREATOR.createFromParcel(parcel);

            assertEquals(spec, createdFromParcel);
            assertEquals(backgroundColor, createdFromParcel.getBackgroundColor());
            assertEquals(width, createdFromParcel.getWidth());
            assertEquals(height, createdFromParcel.getHeight());
            assertEquals(cornerRadius, createdFromParcel.getCornerRadius());
        } finally {
            parcel.recycle();
        }

        final BiometricPromptStyleSpec[] array = BiometricPromptStyleSpec.CREATOR.newArray(5);
        assertNotNull(array);
        assertEquals(5, array.length);
    }

    /** Test {@link BiometricPromptStyleSpec} equals and hashCode. */
    @Test
    public void testBiometricPromptStyleSpec_equalsAndHashCode() {
        final BiometricPromptStyleSpec spec1 =
                new BiometricPromptStyleSpec(Color.BLACK, 100, 200, 10);
        final BiometricPromptStyleSpec spec2 =
                new BiometricPromptStyleSpec(Color.BLACK, 100, 200, 10);
        final BiometricPromptStyleSpec spec3 =
                new BiometricPromptStyleSpec(Color.WHITE, 100, 200, 10);

        assertEquals(spec1, spec2);
        assertEquals(spec1.hashCode(), spec2.hashCode());

        assertNotEquals(spec1, spec3);
        assertNotEquals(spec1, null);
        assertNotEquals(spec1, new Object());
    }
}
