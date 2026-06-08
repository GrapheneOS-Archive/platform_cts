/*
 * Copyright (C) 2025 The Android Open Source Project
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

package android.contentsafety.cts;

import static android.Manifest.permission.CHECK_CONTENT_SAFETY;
import static android.app.contentsafety.flags.Flags.FLAG_CONTENT_RESTRICTION_API;
import static android.app.contentsafety.flags.Flags.FLAG_CONTENT_SAFETY_API_V2;
import static android.app.contentsafety.flags.Flags.FLAG_ENABLE_CONTENTSAFETY;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.compatibility.common.util.ShellUtils.runShellCommand;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;

import android.app.contentsafety.CheckContentCallback;
import android.app.contentsafety.ClassifiableContent;
import android.app.contentsafety.ContentClassificationCallback;
import android.app.contentsafety.ContentClassificationResult;
import android.app.contentsafety.ContentSafetyManager;
import android.app.contentsafety.FeatureException;
import android.content.Context;
import android.content.Intent;
import android.content.LocusId;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.OutcomeReceiver;
import android.os.ParcelFileDescriptor;
import android.platform.test.annotations.AppModeFull;
import android.util.Log;

import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Test the ContentSafetyManager API. Run with "atest ContentSafetyManagerTest" */
@RunWith(BedsteadJUnit4.class)
@AppModeFull(reason = "PM will not recognize ContentSafetyManagerService in instantMode.")
public class ContentSafetyManagerTest {
    // Flags to be used by Cts services to handle different scenarios for contentsafety APIs.
    public static boolean isFeatureEnabledTestFlagFailureCase = false;
    public static boolean checkContentTestFlagFailureCase = false;
    public static int isFeatureEnabledCalledCounter = 0;

    private static final String TAG = "ContentSafetyManagerTest";
    private static final String CTS_PACKAGE_NAME =
            android.contentsafety.cts.CtsContentSafetyService.class.getPackageName();
    private static final String CTS_CONTENT_SAFETY_SERVICE_NAME =
            CTS_PACKAGE_NAME
                    + "/"
                    + android.contentsafety.cts.CtsContentSafetyService.class.getCanonicalName();
    private static final String CTS_CONTENT_SAFETY_PCC_SERVICE_NAME =
            CTS_PACKAGE_NAME
                    + "/"
                    + android.contentsafety.cts.CtsContentSafetyPccService.class.getCanonicalName();
    private static final String CTS_CONTENT_SAFETY_ISOLATED_SERVICE_NAME = "''";
    private static final String CTS_CONTENT_SAFETY_SETTINGS_SERVICE_NAME =
            CTS_PACKAGE_NAME
                    + "/"
                    + android.contentsafety.cts.CtsContentSafetySettingsService.class
                            .getCanonicalName();
    private static final int TEMPORARY_SERVICE_DURATION = 20000;
    private static final String CLEAR_FEATURE_BUNDLE_MAP_SHELL_COMMAND =
            "cmd content_safety clear-feature-bundle-map";
    private static final Executor EXECUTOR = Executors.newCachedThreadPool();
    private static final Uri MOCK_URI = Uri.parse("content://mock");
    private Context mContext;
    private ContentSafetyManager mContentSafetyManager;
    private PackageManager mPackageManager;

    // ContentSafetyManager constants, which are not exposed.
    private static final int SENSITIVE_IMAGE = 0;
    private static final int SENSITIVE_VIDEO = 1;
    private static final int CONTENT_SAFETY_SUCCESS_SENSITIVE = 2;
    private static final int TYPE_UNCLASSIFIED = 0;
    private static final int TYPE_ALLOWED = 1;

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @Before
    public void setUp() throws Exception {
        Log.i(TAG, "SetUp: Start Test Setup");
        mContext = getInstrumentation().getContext();
        mPackageManager = mContext.getPackageManager();
        assumeUnhandledDevice();
        mContentSafetyManager = mContext.getSystemService(ContentSafetyManager.class);
        Log.i(TAG, "SetUp: Clear testable services");
        bindToTestableContentSafetyServices();
        clearFeatureMap();
        Log.i(TAG, "SetUp: Finish binding");
    }

    @After
    public void tearDown() throws Exception {
        Log.i(TAG, "tearDown: started");
        clearTestableContentSafetyService();
    }

    // ================Tests for Access Denied without Permission on all manager
    // methods===============

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureDoesNotHavePermission(CHECK_CONTENT_SAFETY)
    public void noAccessWhenAttemptingCheckContent() {
        Log.i(TAG, "Test noAccessWhenAttemptingCheckContent:  started");
        assertThat(mContext.checkCallingOrSelfPermission(CHECK_CONTENT_SAFETY))
                .isEqualTo(PackageManager.PERMISSION_DENIED);

        // Test non system app throws SecurityException
        Consumer<Map<Integer, List<Integer>>> checkContentConsumer =
                result -> {
                    // If the SecurityException is thrown synchronously as expected,
                    // this consumer will never be invoked.
                    fail(
                            "Consumer callback should not be invoked when SecurityException is"
                                    + " expected during the API call.");
                };
        assertThrows(
                "no access to checkContent from non system component",
                SecurityException.class,
                () ->
                        mContentSafetyManager.requestCheckContent(
                                SENSITIVE_VIDEO,
                                new HashMap<Integer, List<ParcelFileDescriptor>>(),
                                new CancellationSignal(),
                                EXECUTOR,
                                checkContentConsumer));
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureDoesNotHavePermission(CHECK_CONTENT_SAFETY)
    public void noAccessWhenAttemptingIsFeatureEnabled() {
        Log.i(TAG, "Test noAccessWhenAttemptingIsFeatureEnabled:  started");
        assertThat(mContext.checkCallingOrSelfPermission(CHECK_CONTENT_SAFETY))
                .isEqualTo(PackageManager.PERMISSION_DENIED);

        // Test non system app throws SecurityException
        assertThrows(
                "no access to isFeatureEnabled from non system component",
                SecurityException.class,
                () ->
                        mContentSafetyManager.requestIsFeatureEnabled(
                                SENSITIVE_VIDEO, null, EXECUTOR, null));
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_SAFETY_API_V2)
    @EnsureDoesNotHavePermission(CHECK_CONTENT_SAFETY)
    public void noAccessWhenAttemptingGetSupportedMimeTypes() {
        Log.i(TAG, "Test noAccessWhenAttemptingGetSupportedMimeTypes:  started");
        assertThat(mContext.checkCallingOrSelfPermission(CHECK_CONTENT_SAFETY))
                .isEqualTo(PackageManager.PERMISSION_DENIED);

        // Test non system app throws SecurityException
        assertThrows(
                "no access to getSupportedMimeTypes from non system component",
                SecurityException.class,
                () -> mContentSafetyManager.getSupportedMimeTypes());
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_SAFETY_API_V2)
    @EnsureDoesNotHavePermission(CHECK_CONTENT_SAFETY)
    public void noAccessWhenAttemptingCancelClassification() {
        assertThat(mContext.checkCallingOrSelfPermission(CHECK_CONTENT_SAFETY))
                .isEqualTo(PackageManager.PERMISSION_DENIED);

        // Test non system app throws SecurityException
        assertThrows(
                "no access to cancelClassification from non system component",
                SecurityException.class,
                () -> mContentSafetyManager.cancelClassification(List.of(new LocusId("id"))));
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureDoesNotHavePermission(CHECK_CONTENT_SAFETY)
    public void noAccessWhenAttemptingGetRemoteSettingsServicePackageName() {
        Log.i(TAG, "Test noAccessWhenAttemptingGetRemoteSettingsServicePackageName:  started");
        assertThat(mContext.checkCallingOrSelfPermission(CHECK_CONTENT_SAFETY))
                .isEqualTo(PackageManager.PERMISSION_DENIED);

        // Test non system app throws SecurityException
        assertThrows(
                "no access to getRemoteSettingsServicePackageName from non system component",
                SecurityException.class,
                () -> mContentSafetyManager.getRemoteSettingsServicePackageName());
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureDoesNotHavePermission(CHECK_CONTENT_SAFETY)
    public void noAccessWhenAttemptingGetRemoteSandboxedServicePackageName() {
        Log.i(TAG, "Test noAccessWhenAttemptingGetSandboxedSettingsServicePackageName:  started");
        assertThat(mContext.checkCallingOrSelfPermission(CHECK_CONTENT_SAFETY))
                .isEqualTo(PackageManager.PERMISSION_DENIED);

        // Test non system app throws SecurityException
        assertThrows(
                "no access to getRemoteSandboxedServicePackageName from non system component",
                SecurityException.class,
                () -> mContentSafetyManager.getRemoteSandboxedServicePackageName());
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureDoesNotHavePermission(CHECK_CONTENT_SAFETY)
    public void noAccessWhenAttemptingGetRemoteServicePackageName() {
        Log.i(TAG, "Test noAccessWhenAttemptingGetRemoveServicePackageName:  started");

        // getRemoveServicePackageName is exposed as it's required for testing.
        assertThat(mContentSafetyManager.getRemoteServicePackageName()).isNotEmpty();
    }

    // ================Tests for result callbacks invoked on all manager
    // methods========================

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void checkContentWithFilesPass() throws IOException, InterruptedException {
        Log.i(TAG, "Test checkContentTestServicesPass:  started");
        CountDownLatch latch = new CountDownLatch(1);
        File content = File.createTempFile("content_safety", "checkContentWithFilesPass");
        try (ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(content, ParcelFileDescriptor.MODE_READ_ONLY)) {
            Files.writeString(Paths.get(content.getAbsolutePath()), "42");
            Consumer<Map<Integer, List<Integer>>> checkContentConsumer =
                    result -> {
                        assertThat(result)
                                .containsExactly(
                                        SENSITIVE_VIDEO, List.of(CONTENT_SAFETY_SUCCESS_SENSITIVE));
                        latch.countDown();
                    };
            mContentSafetyManager.requestCheckContent(
                    SENSITIVE_VIDEO,
                    Map.of(SENSITIVE_VIDEO, List.of(pfd)),
                    null,
                    EXECUTOR,
                    checkContentConsumer);
        }
        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void isFeatureEnabledPass() throws InterruptedException {
        Log.i(TAG, "Test isFeatureEnabledPass:  started");

        clearFeatureEnabledMap();

        CountDownLatch latch = new CountDownLatch(1);
        mContentSafetyManager.requestIsFeatureEnabled(
                SENSITIVE_VIDEO,
                null,
                EXECUTOR,
                new OutcomeReceiver<Boolean, FeatureException>() {
                    @Override
                    public void onResult(Boolean result) {
                        assertThat(result).isTrue();
                        latch.countDown();
                    }

                    @Override
                    public void onError(FeatureException ex) {
                        assertWithMessage("onFailure: " + ex.toString()).fail();
                    }
                });
        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
    }

    private ClassifiableContent createClassifiableContent(LocusId locusId, File file)
            throws Exception {
        ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        return new ClassifiableContent.Builder(locusId, "image/jpeg").setData(pfd).build();
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_SAFETY_API_V2)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void requestCheckContent_featureEnabledCacheEmpty_checksIsFeatureEnabled()
            throws Exception {
        isFeatureEnabledCalledCounter = 0;

        clearFeatureEnabledMap();
        assertThat(getCachedFeatureEnabled(SENSITIVE_IMAGE)).isFalse();

        LocusId locusId = new LocusId("test_locus");
        File file = File.createTempFile("content_safety", "file");

        verifyCheckContent(List.of(createClassifiableContent(locusId, file)), TYPE_ALLOWED);
        assertThat(isFeatureEnabledCalledCounter).isEqualTo(1);

        // send another request again, the isFeatureEnabled should be cached now and have the value
        // true.
        assertThat(getCachedFeatureEnabled(SENSITIVE_IMAGE)).isTrue();

        verifyCheckContent(List.of(createClassifiableContent(locusId, file)), TYPE_ALLOWED);
        assertThat(isFeatureEnabledCalledCounter).isEqualTo(1);
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_SAFETY_API_V2)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void getSupportedMimeTypesPass() throws InterruptedException {
        List<String> types = mContentSafetyManager.getSupportedMimeTypes();

        assertThat(types).isNotNull();
        assertThat(types).containsExactly("JPEG", "PNG", "MPEG");
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_SAFETY_API_V2)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void cancelClassificationPass() {
        mContentSafetyManager.cancelClassification(List.of(new LocusId("id")));
    }

    // ================Tests cancellation signal is executed as expected=====================

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void cancellationSignalInvokedDuringRequestCheckContent() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        CancellationSignal cancellationSignal = new CancellationSignal();
        File content =
                File.createTempFile(
                        "content_safety",
                        "cancellationSignalSentWhenAttemptingRequestCheckContent");
        try (ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(content, ParcelFileDescriptor.MODE_READ_ONLY)) {
            Files.writeString(Paths.get(content.getAbsolutePath()), "42");
            Consumer<Map<Integer, List<Integer>>> checkContentConsumer =
                    result -> {
                        assertThat(result)
                                .containsExactly(
                                        SENSITIVE_VIDEO, List.of(CONTENT_SAFETY_SUCCESS_SENSITIVE));
                        cancellationSignal.cancel();
                        latch.countDown();
                    };
            mContentSafetyManager.requestCheckContent(
                    SENSITIVE_VIDEO,
                    Map.of(SENSITIVE_VIDEO, List.of(pfd)),
                    cancellationSignal,
                    EXECUTOR,
                    checkContentConsumer);
        }
        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void cancellationSignalInvokedBeforeRequestCheckContent() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        CancellationSignal cancellationSignal = new CancellationSignal();
        File content =
                File.createTempFile(
                        "content_safety",
                        "cancellationSignalSentWhenAttemptingRequestCheckContent");
        try (ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(content, ParcelFileDescriptor.MODE_READ_ONLY)) {
            Files.writeString(Paths.get(content.getAbsolutePath()), "42");
            Consumer<Map<Integer, List<Integer>>> checkContentConsumer =
                    result -> {
                        assertThat(result)
                                .containsExactly(
                                        SENSITIVE_VIDEO, List.of(CONTENT_SAFETY_SUCCESS_SENSITIVE));
                        cancellationSignal.cancel();
                        latch.countDown();
                    };
            cancellationSignal.cancel();
            mContentSafetyManager.requestCheckContent(
                    SENSITIVE_VIDEO,
                    Map.of(SENSITIVE_VIDEO, List.of(pfd)),
                    cancellationSignal,
                    EXECUTOR,
                    checkContentConsumer);
        }
        assertThat(latch.await(1, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void cancellationSignalInvokedDuringRequestIsFeatureEnabled()
            throws InterruptedException {
        Log.i(TAG, "Test isFeatureEnabledPass:  started");

        clearFeatureEnabledMap();

        CountDownLatch latch = new CountDownLatch(1);
        CancellationSignal cancellationSignal = new CancellationSignal();
        mContentSafetyManager.requestIsFeatureEnabled(
                SENSITIVE_VIDEO,
                null,
                EXECUTOR,
                new OutcomeReceiver<Boolean, FeatureException>() {
                    @Override
                    public void onResult(Boolean result) {
                        assertThat(result).isTrue();
                        cancellationSignal.cancel();
                        latch.countDown();
                    }

                    @Override
                    public void onError(FeatureException ex) {
                        assertWithMessage("onFailure: " + ex.toString()).fail();
                    }
                });
        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void cancellationSignalInvokedBeforeRequestIsFeatureEnabled()
            throws InterruptedException {
        Log.i(TAG, "Test isFeatureEnabledPass:  started");

        clearFeatureEnabledMap();

        CountDownLatch latch = new CountDownLatch(1);
        CancellationSignal cancellationSignal = new CancellationSignal();
        cancellationSignal.cancel();
        mContentSafetyManager.requestIsFeatureEnabled(
                SENSITIVE_VIDEO,
                null,
                EXECUTOR,
                new OutcomeReceiver<Boolean, FeatureException>() {
                    @Override
                    public void onResult(Boolean result) {
                        assertThat(result).isTrue();
                        latch.countDown();
                    }

                    @Override
                    public void onError(FeatureException ex) {
                        assertWithMessage("onFailure: " + ex.toString()).fail();
                    }
                });
        assertThat(latch.await(1, TimeUnit.SECONDS)).isTrue();
    }

    // ======================= Testing Failure case =============

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void isFeatureEnabledFailed() throws InterruptedException {
        Log.i(TAG, "Test isFeatureEnabledFailed:  started");
        isFeatureEnabledTestFlagFailureCase = true;

        clearFeatureEnabledMap();

        CountDownLatch latch = new CountDownLatch(1);

        mContentSafetyManager.requestIsFeatureEnabled(
                SENSITIVE_VIDEO,
                null,
                EXECUTOR,
                new OutcomeReceiver<Boolean, FeatureException>() {
                    @Override
                    public void onResult(Boolean result) {
                        assertThat(result).isTrue();
                    }

                    @Override
                    public void onError(FeatureException ex) {
                        latch.countDown();
                        Log.i(
                                TAG,
                                "requestIsFeatureEnabled failed with the errorCode:"
                                        + ex.getErrorCode());
                        assertThat(ex.getErrorCode()).isEqualTo(1);
                    }
                });
        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
        isFeatureEnabledTestFlagFailureCase = false;
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void checkContentFailedPropagatedFromLoadFeature()
            throws IOException, InterruptedException {
        Log.i(TAG, "Test checkContentFailedPropagatedFromLoadFeature:  started");
        // enable test flag for failure case
        checkContentTestFlagFailureCase = true;
        int errorCode = ContentSafetyManager.CONTENT_SAFETY_LOAD_FEATURE_INTERNAL_ERROR;

        try {
            // clear featureBundleMap tp ensure getFeature and loadFeature will be called
            clearFeatureMap();

            // Start testing checks
            CountDownLatch latch = new CountDownLatch(1);
            File content = File.createTempFile("content_safety", "checkContentWithFilesFail");
            try (ParcelFileDescriptor pfd =
                    ParcelFileDescriptor.open(content, ParcelFileDescriptor.MODE_READ_ONLY)) {
                Files.writeString(Paths.get(content.getAbsolutePath()), "42");
                Consumer<Map<Integer, List<Integer>>> checkContentConsumer =
                        result -> {
                            assertThat(result).containsExactly(SENSITIVE_VIDEO, List.of(errorCode));
                            latch.countDown();
                        };
                mContentSafetyManager.requestCheckContent(
                        SENSITIVE_VIDEO,
                        Map.of(SENSITIVE_VIDEO, List.of(pfd)),
                        null,
                        EXECUTOR,
                        checkContentConsumer);
            }
            assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
            checkContentTestFlagFailureCase = false;

        } catch (java.io.IOException e) {
            e.printStackTrace();
            Assert.fail("Shell command failed: " + e.getMessage());
        }
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void checkContentFailedWhenServiceIsNotAvailable()
            throws IOException, InterruptedException {
        // enable test flag for failure case
        checkContentTestFlagFailureCase = true;
        int errorCode = ContentSafetyManager.CONTENT_SAFETY_SANDBOXED_SERVICE_ERROR_NOT_AVAILABLE;

        try {
            CountDownLatch latch = new CountDownLatch(1);
            // Disable the service
            setIsServiceEnabled(false);

            // Start testing checks
            File content = File.createTempFile("content_safety", "checkContentWithFilesFail");
            try (ParcelFileDescriptor pfd =
                    ParcelFileDescriptor.open(content, ParcelFileDescriptor.MODE_READ_ONLY)) {
                Files.writeString(Paths.get(content.getAbsolutePath()), "42");
                Consumer<Map<Integer, List<Integer>>> checkContentConsumer =
                        result -> {
                            assertThat(result).containsExactly(SENSITIVE_VIDEO, List.of(errorCode));
                            latch.countDown();
                        };
                mContentSafetyManager.requestCheckContent(
                        SENSITIVE_VIDEO,
                        Map.of(SENSITIVE_VIDEO, List.of(pfd)),
                        null,
                        EXECUTOR,
                        checkContentConsumer);
            }
            assertThat(latch.await(1, TimeUnit.SECONDS)).isTrue();
            checkContentTestFlagFailureCase = false;
            // Re-enable the service again
            setIsServiceEnabled(true);

        } catch (java.io.IOException e) {
            e.printStackTrace();
            Assert.fail("Shell command failed: " + e.getMessage());
        }
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void checkContentFailedWhenInputNotReadOnly() throws Exception {
        int errorCode = ContentSafetyManager.CONTENT_SAFETY_PAYLOAD_NOT_READ_ONLY_ERROR;
        CountDownLatch latch = new CountDownLatch(1);
        CancellationSignal cancellationSignal = new CancellationSignal();
        File content =
                File.createTempFile(
                        "content_safety",
                        "cancellationSignalSentWhenAttemptingRequestCheckContent");
        try (ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(content, ParcelFileDescriptor.MODE_READ_WRITE)) {
            Files.writeString(Paths.get(content.getAbsolutePath()), "42");
            Consumer<Map<Integer, List<Integer>>> checkContentConsumer =
                    result -> {
                        assertThat(result).containsExactly(SENSITIVE_VIDEO, List.of(errorCode));
                        cancellationSignal.cancel();
                        latch.countDown();
                    };
            cancellationSignal.cancel();
            mContentSafetyManager.requestCheckContent(
                    SENSITIVE_VIDEO,
                    Map.of(SENSITIVE_VIDEO, List.of(pfd)),
                    cancellationSignal,
                    EXECUTOR,
                    checkContentConsumer);
        }
        assertThat(latch.await(1, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequireFlagsEnabled(FLAG_ENABLE_CONTENTSAFETY)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void checkContentFailedWhenInputKeysAreInvalid() throws Exception {
        int errorCode = ContentSafetyManager.CONTENT_SAFETY_PAYLOAD_NOT_READ_ONLY_ERROR;
        int invalid_key = 100; /* 100 is invalid key in ContentSafetyManager.FeatureType */
        CountDownLatch latch = new CountDownLatch(1);
        CancellationSignal cancellationSignal = new CancellationSignal();
        File content =
                File.createTempFile(
                        "content_safety",
                        "cancellationSignalSentWhenAttemptingRequestCheckContent");
        try (ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(content, ParcelFileDescriptor.MODE_READ_WRITE)) {
            Files.writeString(Paths.get(content.getAbsolutePath()), "42");
            Consumer<Map<Integer, List<Integer>>> checkContentConsumer =
                    result -> {
                        assertThat(result).containsExactly(invalid_key, List.of(errorCode));
                        cancellationSignal.cancel();
                        latch.countDown();
                    };
            cancellationSignal.cancel();
            mContentSafetyManager.requestCheckContent(
                    invalid_key,
                    Map.of(invalid_key, List.of(pfd)),
                    cancellationSignal,
                    EXECUTOR,
                    checkContentConsumer);
        }
        assertThat(latch.await(1, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_RESTRICTION_API)
    public void testCreateContentRestrictedIntent() {
        LocusId locusId = new LocusId("test_locus");
        Intent intent = mContentSafetyManager.createContentRestrictedIntent(locusId);

        assertThat(intent).isNotNull();
        assertThat(intent.getComponent()).isNotNull();
        assertThat(intent.getComponent().getPackageName()).isEqualTo("android");
        assertThat(intent.getComponent().getClassName())
                .isEqualTo("com.android.internal.app.ContentSafetyDialogActivity");
        assertThat(intent.hasExtra(ContentSafetyManager.EXTRA_CONTENT_LOCUS_ID)).isTrue();
        assertThat(intent.getParcelableExtra(
                ContentSafetyManager.EXTRA_CONTENT_LOCUS_ID, LocusId.class)).isEqualTo(locusId);
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_RESTRICTION_API)
    public void testRequestContentClassification() throws InterruptedException {
        LocusId locusId = new LocusId("test_locus");
        ClassifiableContent content =
                new ClassifiableContent.Builder(locusId, "text/plain").setUri(MOCK_URI).build();

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ContentClassificationResult> classificationResult = new AtomicReference<>();

        mContentSafetyManager.requestContentClassification(
                content,
                EXECUTOR,
                new OutcomeReceiver<ContentClassificationResult, Exception>() {
                    @Override
                    public void onResult(ContentClassificationResult result) {
                        classificationResult.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onError(Exception error) {
                        latch.countDown();
                    }
                });

        latch.await(1, TimeUnit.SECONDS);

        assertThat(classificationResult.get()).isNotNull();
        assertThat(classificationResult.get().getType())
                .isEqualTo(ContentClassificationResult.TYPE_UNCLASSIFIED);
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_RESTRICTION_API)
    public void testRequestContentClassification_withCallback() throws InterruptedException {
        LocusId locusId = new LocusId("test_locus_cb");
        ClassifiableContent content =
                new ClassifiableContent.Builder(locusId, "text/plain").setUri(MOCK_URI).build();

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ContentClassificationResult> classificationResult = new AtomicReference<>();

        ContentClassificationCallback callback =
                result -> {
                    classificationResult.set(result);
                    latch.countDown();
                };

        mContentSafetyManager.requestContentClassification(content, EXECUTOR, callback);

        latch.await(1, TimeUnit.SECONDS);

        assertThat(classificationResult.get()).isNotNull();
        assertThat(classificationResult.get().getType())
                .isEqualTo(ContentClassificationResult.TYPE_UNCLASSIFIED);
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_SAFETY_API_V2)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void testRequestCheckContent_singleContent_succeeds() throws Exception {
        LocusId locusId = new LocusId("test");
        ClassifiableContent content =
                new ClassifiableContent.Builder(locusId, "text/plain").setUri(MOCK_URI).build();
        verifyCheckContent(List.of(content), ContentClassificationResult.TYPE_ALLOWED);
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_SAFETY_API_V2)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void testRequestCheckContent_largeBatch_succeeds() throws Exception {
        int count = 100;
        List<ClassifiableContent> input = new ArrayList<>();
        List<File> tempFiles = new ArrayList<>();
        try {
            for (int i = 0; i < count; i++) {
                LocusId locusId = new LocusId("test_" + i);
                File file = File.createTempFile("content_safety", "stress_" + i);
                tempFiles.add(file);
                ParcelFileDescriptor pfd =
                        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                input.add(
                        new ClassifiableContent.Builder(locusId, "text/plain")
                                .setData(pfd)
                                .build());
            }
            verifyCheckContent(input, ContentClassificationResult.TYPE_ALLOWED);
        } finally {
            for (File file : tempFiles) {
                if (file.exists()) {
                    file.delete();
                }
            }
        }
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_SAFETY_API_V2)
    @EnsureDoesNotHavePermission(CHECK_CONTENT_SAFETY)
    public void testRequestCheckContent_noPermission_throwsException() {
        assertThat(mContext.checkCallingOrSelfPermission(CHECK_CONTENT_SAFETY))
                .isEqualTo(PackageManager.PERMISSION_DENIED);
        LocusId locusId = new LocusId("test");
        ClassifiableContent content =
                new ClassifiableContent.Builder(locusId, "text/plain").setUri(MOCK_URI).build();
        assertThrows(
                SecurityException.class,
                () ->
                        verifyCheckContent(
                                List.of(content), ContentClassificationResult.TYPE_ALLOWED));
    }

    @Test
    @RequireFlagsEnabled(FLAG_CONTENT_SAFETY_API_V2)
    @EnsureHasPermission(CHECK_CONTENT_SAFETY)
    public void testRequestCheckContent_serviceDisabled_fails() throws Exception {
        setIsServiceEnabled(false);
        LocusId locusId = new LocusId("test");
        ClassifiableContent content =
                new ClassifiableContent.Builder(locusId, "text/plain").setUri(MOCK_URI).build();
        try {
            verifyCheckContent(List.of(content), ContentClassificationResult.TYPE_UNCLASSIFIED);
        } finally {
            setIsServiceEnabled(true);
        }
    }

    private List<ContentClassificationResult> verifyCheckContent(
            List<ClassifiableContent> content, int expectedType) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        List<ContentClassificationResult> allResults =
                Collections.synchronizedList(new ArrayList<>());
        try {
            mContentSafetyManager.requestCheckContent(
                    content,
                    Runnable::run,
                    new CheckContentCallback() {
                        @Override
                        public void onClassification(List<ContentClassificationResult> results) {
                            allResults.addAll(results);
                        }

                        @Override
                        public void onClassificationComplete() {
                            latch.countDown();
                        }
                    });
            assertThat(latch.await(30, TimeUnit.SECONDS)).isTrue();
            assertThat(allResults).hasSize(content.size());
            for (int i = 0; i < content.size(); i++) {
                assertThat(allResults.get(i).getLocusId()).isEqualTo(content.get(i).getId());
                assertThat(allResults.get(i).getType()).isEqualTo(expectedType);
            }
            return allResults;
        } finally {
            for (ClassifiableContent cc : content) {
                if (cc.getData() != null) {
                    cc.getData().close();
                }
            }
        }
    }

    // ========== Helper functions ================== //

    private void clearTestableContentSafetyService() {
        Log.i(TAG, "clearTestableContentSafetyService: Started");
        runShellCommand("cmd content_safety set-temporary-services");
    }

    private void bindToTestableContentSafetyServices() {
        Log.i(TAG, "bindToTestableContentSafetyServices: Started");
        setTestableContentSafetyServiceNames(
                new String[] {
                    CTS_CONTENT_SAFETY_SERVICE_NAME,
                    CTS_CONTENT_SAFETY_SETTINGS_SERVICE_NAME,
                    CTS_CONTENT_SAFETY_PCC_SERVICE_NAME,
                    CTS_CONTENT_SAFETY_ISOLATED_SERVICE_NAME
                });
        assertThat(CTS_CONTENT_SAFETY_PCC_SERVICE_NAME).contains(getContentSafetyPackageName());
        Log.i(TAG, "bindToTestableContentSafetyServices: finished");
    }

    private String getContentSafetyPackageName() {
        Log.i(TAG, "getContentSafetyPackageName: Started");
        return mContentSafetyManager.getRemoteServicePackageName();
    }

    private void setTestableContentSafetyServiceNames(String[] serviceNames) {
        runShellCommand(
                "cmd content_safety set-temporary-services %s %s %s %s %d",
                serviceNames[0],
                serviceNames[1],
                serviceNames[2],
                serviceNames[3],
                TEMPORARY_SERVICE_DURATION);
    }

    private void clearFeatureMap() {
        runShellCommand("cmd content_safety clear-feature-bundle-map %s", "");
    }

    private boolean getCachedFeatureEnabled(int featureId) {
        boolean isEnabled =
                Boolean.parseBoolean(
                        runShellCommand(
                                        "cmd content_safety get-feature-enabled-cached %d",
                                        featureId)
                                .trim());
        Log.i(TAG, "Value of cached isEnabled = " + isEnabled); // TODO remove
        return isEnabled;
    }

    private void clearFeatureEnabledMap() {
        runShellCommand("cmd content_safety clear-feature-enabled-map %s", "");
    }

    private void setIsServiceEnabled(boolean val) {
        runShellCommand("cmd content_safety set-service-enabled %b", val);
    }


    private void assumeUnhandledDevice() {
        assumeFalse(
                "Skipping test on PC (ChromeOS) and Auto devices",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)
                        || mPackageManager.hasSystemFeature(PackageManager.FEATURE_PC));
    }
}
