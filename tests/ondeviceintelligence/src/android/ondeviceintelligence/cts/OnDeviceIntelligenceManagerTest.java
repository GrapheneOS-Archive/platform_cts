/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.ondeviceintelligence.cts;

import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_25Q4;
import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q2;
import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q4;
import static android.app.privatecompute.flags.Flags.FLAG_ENABLE_INTENT_CLASSIFICATION;
import static android.content.Context.RECEIVER_EXPORTED;
import static android.ondeviceintelligence.cts.CtsIsolatedInferenceService.constructException;
import static android.ondeviceintelligence.cts.CtsIsolatedInferenceService.constructTokenInfo;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.compatibility.common.util.ShellUtils.runShellCommand;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import static java.util.concurrent.TimeUnit.HOURS;
import static java.util.concurrent.TimeUnit.SECONDS;

import android.Manifest;
import android.app.ondeviceintelligence.Content;
import android.app.ondeviceintelligence.DownloadCallback;
import android.app.ondeviceintelligence.Feature;
import android.app.ondeviceintelligence.InferenceInfo;
import android.app.ondeviceintelligence.ModelDownloadCallback;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.app.ondeviceintelligence.OnDeviceIntelligenceManager;
import android.app.ondeviceintelligence.Part;
import android.app.ondeviceintelligence.ProcessingCallback;
import android.app.ondeviceintelligence.ProcessingSignal;
import android.app.ondeviceintelligence.StreamingProcessingCallback;
import android.app.ondeviceintelligence.TokenInfo;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionModel;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionRequest;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionResponse;
import android.app.ondeviceintelligence.embedding.EmbeddingModel;
import android.app.ondeviceintelligence.embedding.EmbeddingRequest;
import android.app.ondeviceintelligence.embedding.EmbeddingResponse;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionCallback;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionModel;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionRequest;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionResponse;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.IBinder;
import android.os.OutcomeReceiver;
import android.os.PersistableBundle;
import android.os.Process;
import android.os.UserHandle;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.DeviceConfig;
import android.provider.Settings;
import android.service.ondeviceintelligence.OnDeviceIntelligenceService;
import android.service.ondeviceintelligence.OnDeviceSandboxedInferenceService.LifecycleListener;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.DeviceConfigStateChangerRule;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;
import org.junit.runner.RunWith;
import org.junit.runners.model.Statement;

import java.io.IOException;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Test the OnDeviceIntelligenceManager API. Run with "atest OnDeviceIntelligenceManagerTest".
 * TODO:b/458658574 - Please consider using Bedstead permissions APIs.
 * .
 */
@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "PM will not recognize OnDeviceIntelligenceManagerService in instantMode.")
public class OnDeviceIntelligenceManagerTest extends BaseOnDeviceIntelligenceTest {
    public static final String TEST_FILE_NAME = "test_file.txt";
    public static final String TEST_KEY = "test_key";
    public static final String TEST_CONTENT = "test_content";
    public static final String TEST_AUGMENT_KEY = "test_augment_key";
    public static final String TEST_AUGMENT_CONTENT = "test_augment_content";
    public static final String EXCEPTION_MESSAGE_KEY = "message_key";
    public static final String EXCEPTION_STATUS_CODE_KEY = "code_key";
    public static final String EXCEPTION_PARAMS_KEY = "params_key";
    public static final String TOKEN_INFO_COUNT_KEY = "tokenInfo_count_key";
    public static final String TOKEN_INFO_PARAMS_KEY = "tokenInfo_params_key";
    public static final String TEST_OD_NAMESPACE = "test_od_namespace";
    public static final String ID_FILTER_KEY = "id_filter";
    private static final String DOWNLOAD_STATUS_STARTED = "Started";
    private static final String DOWNLOAD_STATUS_PROGRESS = "Progress";
    private static final String DOWNLOAD_STATUS_COMPLETED = "Completed";


    private static final String TAG = OnDeviceIntelligenceManagerTest.class.getSimpleName();
    public static final String CTS_DEFAULT_INTELLIGENCE_SERVICE_NAME =
            CTS_PACKAGE_NAME + "/"
                    + android.ondeviceintelligence.cts.CtsDefaultIntelligenceService.class.getCanonicalName();
    public static final String CTS_DEFAULT_INFERENCE_SERVICE_NAME =
            CTS_PACKAGE_NAME + "/"
                    + android.ondeviceintelligence.cts.CtsDefaultInferenceService.class.getCanonicalName();
    public static final String NAMESPACE_ON_DEVICE_INTELLIGENCE = "ondeviceintelligence";
    public static final String KEY_SERVICE_ENABLED = "service_enabled";

    public static final int REQUEST_TYPE_GET_PACKAGE_NAME = 1000;

    public static final int REQUEST_TYPE_GET_FILE_FROM_MAP = 1001;
    public static final int REQUEST_TYPE_GET_FILE_FROM_STREAM = 1002;
    public static final int REQUEST_TYPE_GET_FILE_FROM_PFD = 1003;
    public static final int REQUEST_TYPE_GET_AUGMENTED_DATA = 1004;
    public static final int REQUEST_TYPE_GET_CALLER_UID = 1005;
    public static final int REQUEST_TYPE_GET_UPDATED_DEVICE_CONFIG = 1006;
    public static final int REQUEST_TYPE_GET_FILE_FROM_NON_FILES_DIRECTORY = 1007;
    public static final int REQUEST_TYPE_POPULATE_INFERENCE_INFO_CALLBACK = 1008;
    public static final int REQUEST_TYPE_FETCH_FEATURE_METADATA = 1010;
    public static final int REQUEST_TYPE_TRIGGER_MODEL_LOAD = 1011;
    public static final int REQUEST_TYPE_TRIGGER_MODEL_UNLOAD = 1012;

    private static final String MODEL_LOADED_BROADCAST_ACTION =
            "android.service.ondeviceintelligence.MODEL_LOADED";
    private final ProcessingCallback mNoOpProcessingCallback = new ProcessingCallback() {
        @Override
        public void onResult(@NonNull Bundle result) {
        }

        @Override
        public void onError(@NonNull OnDeviceIntelligenceException error) {
        }
    };

    @Rule
    public final DeviceConfigStateChangerRule mDeviceConfigStateChangerRule =
            new DeviceConfigStateChangerRule(
                    getInstrumentation().getTargetContext(),
                    NAMESPACE_ON_DEVICE_INTELLIGENCE,
                    KEY_SERVICE_ENABLED,
                    "true");


    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        setTestableDeviceConfigNamespace(TEST_OD_NAMESPACE);
    }

    @Test
    @SkipSetupAndTeardown
    public void cannotBindToIsolatedComputeAppEvenFromSamePackage() {
        assertThrows(
                "Cannot bind to isolated_compute_app process from same package",
                SecurityException.class,
                () -> getInstrumentation().getContext().bindService(
                        new Intent().setComponent(new ComponentName(CTS_PACKAGE_NAME,
                                CtsIsolatedInferenceService.class.getCanonicalName())),
                        new ServiceConnection() {
                            @Override
                            public void onServiceConnected(ComponentName name,
                                    IBinder service) {
                                Log.i(TAG, "Service connected");
                            }

                            @Override
                            public void onServiceDisconnected(ComponentName name) {
                                Log.i(TAG, "Service disconnected");
                            }
                        },
                        Context.BIND_AUTO_CREATE));
    }

//=====================Tests for Access Denied without Permission on all Manager Methods=========

    @Test
    public void noAccessWhenAttemptingGetFeature() {
        assertEquals(PackageManager.PERMISSION_DENIED, mContext.checkCallingOrSelfPermission(
                Manifest.permission.USE_ON_DEVICE_INTELLIGENCE));

        // Test non system app throws SecurityException
        assertThrows("no access to getFeature from non system component",
                SecurityException.class,
                () -> mOnDeviceIntelligenceManager.getFeature(1, EXECUTOR,
                        result -> {
                            Log.i(TAG, "Feature : =" + result);
                        }));
    }

    @Test
    public void noAccessWhenAttemptingGetFeatureDetails() {
        assertEquals(PackageManager.PERMISSION_DENIED, mContext.checkCallingOrSelfPermission(
                Manifest.permission.USE_ON_DEVICE_INTELLIGENCE));
        Feature feature = new Feature.Builder(1).build();

        // Test non system app throws SecurityException
        assertThrows("no access to getFeature from non system component",
                SecurityException.class,
                () -> mOnDeviceIntelligenceManager.getFeatureDetails(feature,
                        EXECUTOR,
                        result -> Log.i(TAG, "Feature details : =" + result)));
    }

    @Test
    public void noAccessWhenAttemptingGetVersion() {
        assertEquals(
                PackageManager.PERMISSION_DENIED,
                mContext.checkCallingOrSelfPermission(
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE));

        // Test non system app throws SecurityException
        assertThrows(
                "no access to getVersion from non system component",
                SecurityException.class,
                () ->
                        mOnDeviceIntelligenceManager.getVersion(EXECUTOR,
                                result -> {
                                    Log.i(TAG, "Version : =" + result);
                                }));
    }

    @Test
    public void noAccessWhenAttemptingRequestFeatureDownload() {
        assertEquals(
                PackageManager.PERMISSION_DENIED,
                mContext.checkCallingOrSelfPermission(
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE));

        Feature feature = new Feature.Builder(1).build();

        // Test non system app throws SecurityException
        assertThrows(
                "no access to requestFeatureDownload from non system component",
                SecurityException.class,
                () ->
                        mOnDeviceIntelligenceManager.requestFeatureDownload(feature, null, EXECUTOR,
                                new DownloadCallback() {
                                    @Override
                                    public void onDownloadFailed(int failureStatus,
                                            @Nullable String errorMessage,
                                            @NonNull PersistableBundle errorParams) {
                                        Log.e(TAG, "Got Error", new RuntimeException(errorMessage));
                                    }

                                    @Override
                                    public void onDownloadCompleted(
                                            @NonNull PersistableBundle downloadParams) {
                                        Log.i(TAG, "Response : =" + downloadParams.toString());
                                    }
                                }));
    }

    @Test
    public void noAccessWhenRequestTokenInfo() {
        assertEquals(
                PackageManager.PERMISSION_DENIED,
                mContext.checkCallingOrSelfPermission(
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE));


        Feature feature = new Feature.Builder(1).build();
        // Test non system app throws SecurityException
        assertThrows(
                "no access to requestTokenInfo from non system component",
                SecurityException.class,
                () ->
                        mOnDeviceIntelligenceManager.requestTokenInfo(feature,
                                new Bundle(), null,
                                EXECUTOR,
                                result -> {
                                    Log.i(TAG, "Response : =" + result.getCount());
                                }));
    }

    @Test
    public void noAccessWhenAttemptingProcessRequest() {
        assertEquals(
                PackageManager.PERMISSION_DENIED,
                mContext.checkCallingOrSelfPermission(
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE));

        Feature feature = new Feature.Builder(1).build();
        // Test non system app throws SecurityException
        assertThrows(
                "no access to processRequest from non system component",
                SecurityException.class,
                () -> mOnDeviceIntelligenceManager.processRequest(feature,
                        new Bundle(), 1, null,
                        null, EXECUTOR, new ProcessingCallback() {
                            @Override
                            public void onResult(@NonNull Bundle result) {
                                Log.i(TAG, "Final Result : " + result);
                            }

                            @Override
                            public void onError(@NonNull OnDeviceIntelligenceException error) {
                                Log.e(TAG, "Error Occurred", error);
                            }
                        }));
    }

    @Test
    public void noAccessWhenAttemptingProcessRequestStreaming() {
        assertEquals(
                PackageManager.PERMISSION_DENIED,
                mContext.checkCallingOrSelfPermission(
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE));

        Feature feature = new Feature.Builder(1).build();
        // Test non system app throws SecurityException
        assertThrows(
                "no access to processRequestStreaming from non system component",
                SecurityException.class,
                () -> mOnDeviceIntelligenceManager.processRequestStreaming(feature,
                        new Bundle(), 1,
                        null, null, EXECUTOR,
                        new StreamingProcessingCallback() {
                            @Override
                            public void onPartialResult(@NonNull Bundle partialResult) {
                                Log.i(TAG, "New Content : " + partialResult);
                            }

                            @Override
                            public void onResult(Bundle result) {
                                Log.i(TAG, "Final Result : " + result);
                            }

                            @Override
                            public void onError(@NonNull OnDeviceIntelligenceException error) {
                                Log.e(TAG, "Final Result : ", error);
                            }
                        }));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_25Q4)
    public void noAccessWhenRegisteringLifecycleListener() {
        assertEquals(
                PackageManager.PERMISSION_DENIED,
                mContext.checkCallingOrSelfPermission(
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE));

        // Test non system app throws SecurityException
        assertThrows(
                "no access to registerInferenceServiceLifecycleListener from non system component",
                SecurityException.class,
                () ->
                        mOnDeviceIntelligenceManager.registerInferenceServiceLifecycleListener(
                                EXECUTOR,
                                new LifecycleListener() {
                                    @Override
                                    public void onLifecycleEvent(
                                            /* LifecycleEvent */ int event,
                                            @NonNull Feature feature) {}
                                }));
    }

    @Test
    public void noAccessWhenAttemptingGetLatestInferenceInfo() {
        assertEquals(
                PackageManager.PERMISSION_DENIED,
                mContext.checkCallingOrSelfPermission(
                        Manifest.permission.DUMP));

        Feature feature = new Feature.Builder(1).build();
        // Test non system app throws SecurityException
        assertThrows(
                "no access to getLatestInferenceInfo when missing permission.",
                SecurityException.class,
                () -> mOnDeviceIntelligenceManager.getLatestInferenceInfo(0));
    }

//===================== Tests for Result callback invoked on all Manager Methods ==================

    @Test
    public void resultPopulatedWhenAttemptingGetFeature() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        Feature expectedFeature = CtsIntelligenceService.getSampleFeature(1);
        mOnDeviceIntelligenceManager.getFeature(1,
                EXECUTOR,
                result -> {
                    Log.i(TAG, "Feature : =" + result);
                    assertEquals(result.getFeatureParams().size(),
                            expectedFeature.getFeatureParams().size());
                    assertEquals(result.getId(), expectedFeature.getId());
                    assertEquals(result.getName(), expectedFeature.getName());
                    assertEquals(result.getModelName(), expectedFeature.getModelName());
                    assertEquals(result.getType(), expectedFeature.getType());
                    assertEquals(result.getVariant(), expectedFeature.getVariant());
                    statusLatch.countDown();
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    public void resultPopulatedWhenAttemptingGetFeatureDetails() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);

        // Test coverage for response with params
        mOnDeviceIntelligenceManager.getFeatureDetails(CtsIntelligenceService.getSampleFeature(0),
                EXECUTOR,
                result -> {
                    Log.i(TAG, "Feature details : =" + result);
                    assertEquals(result.getFeatureStatus(), 0);
                    assertEquals(result.getFeatureDetailParams().getInt(TEST_KEY), 1);
                    statusLatch.countDown();
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();

        // Test coverage for response withOut params
        mOnDeviceIntelligenceManager.getFeatureDetails(CtsIntelligenceService.getSampleFeature(1),
                EXECUTOR,
                result -> {
                    Log.i(TAG, "Feature details : =" + result);
                    assertEquals(result.getFeatureStatus(), 1);
                    assertEquals(result.getFeatureDetailParams().size(), 0);
                    statusLatch.countDown();
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_25Q4)
    public void resultPopulatedWhenListFeaturesWithFilter() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        PersistableBundle filter = new PersistableBundle();
        filter.putInt(ID_FILTER_KEY, 0);

        mOnDeviceIntelligenceManager.listFeatures(filter,
                EXECUTOR,
                result -> {
                    assertThat(result).hasSize(1);
                    assertThat(result.get(0).getId()).isEqualTo(0);
                    statusLatch.countDown();
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();

        CountDownLatch statusLatch2 = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listFeatures(PersistableBundle.EMPTY,
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<Feature> result) {
                        assertThat(result).hasSize(2);
                        statusLatch2.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        // fail
                    }
                });
        assertThat(statusLatch2.await(1, SECONDS)).isTrue();
        CountDownLatch statusLatch3 = new CountDownLatch(1);

        mOnDeviceIntelligenceManager.listFeatures(EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<Feature> result) {
                        assertThat(result).hasSize(1);
                        statusLatch3.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        // fail
                    }
                });
        assertThat(statusLatch3.await(1, SECONDS)).isTrue();
    }

    @Test
    public void resultPopulatedWhenAttemptingGetVersion() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);

        mOnDeviceIntelligenceManager.getVersion(EXECUTOR,
                result -> {
                    Log.i(TAG, "Version : =" + result);
                    statusLatch.countDown();
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    public void resultPopulatedWhenAttemptingRequestFeatureDownload() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        Feature feature = new Feature.Builder(1).build();
        CountDownLatch statusLatch = new CountDownLatch(3);

        mOnDeviceIntelligenceManager.requestFeatureDownload(feature, null, EXECUTOR,
                new DownloadCallback() {
                    @Override
                    public void onDownloadFailed(int failureStatus,
                            @Nullable String errorMessage,
                            @NonNull PersistableBundle errorParams) {
                        Log.e(TAG, "Got Error", new RuntimeException(errorMessage));
                    }

                    @Override
                    public void onDownloadProgress(long bytesDownloaded) {
                        statusLatch.countDown();
                    }

                    @Override
                    public void onDownloadStarted(long bytesDownloaded) {
                        statusLatch.countDown();
                    }

                    @Override
                    public void onDownloadCompleted(
                            @NonNull PersistableBundle downloadParams) {
                        Log.i(TAG, "Response : =" + downloadParams);
                        statusLatch.countDown();
                    }
                });
        assertThat(statusLatch.await(2, SECONDS)).isTrue();

        // test download failed
        Feature feature2 = new Feature.Builder(2).build();
        CountDownLatch statusLatch2 = new CountDownLatch(1);

        mOnDeviceIntelligenceManager.requestFeatureDownload(feature2, null, EXECUTOR,
                new DownloadCallback() {
                    @Override
                    public void onDownloadFailed(int failureStatus,
                            @Nullable String errorMessage,
                            @NonNull PersistableBundle errorParams) {
                        Log.e(TAG, "Got Error", new RuntimeException(errorMessage));
                        statusLatch2.countDown();
                    }

                    @Override
                    public void onDownloadCompleted(
                            @NonNull PersistableBundle downloadParams) {
                        Log.i(TAG, "Response : =" + downloadParams);
                    }
                });
        assertThat(statusLatch2.await(2, SECONDS)).isTrue();
    }

    @Test
    public void resultPopulatedWhenRequestTokenInfo() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);

        Feature feature = new Feature.Builder(1).build();
        Bundle request = new Bundle();
        request.putInt(TOKEN_INFO_COUNT_KEY, 0);
        TokenInfo expectedTokenInfo = constructTokenInfo(0, null);
        mOnDeviceIntelligenceManager.requestTokenInfo(feature, request
                , null,
                EXECUTOR,
                result -> {
                    Log.i(TAG, "Response : =" + result.getCount());
                    assertEquals(expectedTokenInfo.getCount(), result.getCount());
                    statusLatch.countDown();
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();


        PersistableBundle params = new PersistableBundle();
        params.putInt("abc", 1);
        request.putParcelable(TOKEN_INFO_PARAMS_KEY, params);
        TokenInfo expectedTokenInfo2 = constructTokenInfo(0, params);
        mOnDeviceIntelligenceManager.requestTokenInfo(feature, request
                , null,
                EXECUTOR,
                result -> {
                    Log.i(TAG, "Response : =" + result.getCount());
                    assertEquals(expectedTokenInfo2.getCount(), result.getCount());
                    assertEquals(expectedTokenInfo2.getInfoParams().containsKey("abc"),
                            result.getInfoParams().containsKey("abc"));
                    statusLatch.countDown();
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void resultPopulatedWhenCountTokens() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        Content request = new Content(List.of(Part.createText("test")));
                        model.countTokens(
                                request,
                                EXECUTOR,
                                new OutcomeReceiver<Long, OnDeviceIntelligenceException>() {
                                    @Override
                                    public void onResult(Long result) {
                                        assertThat(result).isEqualTo(1L);
                                        statusLatch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("onError called: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }


    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void testEmbeddingModelPrewarm() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        model.prewarm(
                                null,
                                EXECUTOR,
                                new OutcomeReceiver<PersistableBundle, OnDeviceIntelligenceException>() {
                                    @Override
                                    public void onResult(PersistableBundle result) {
                                        statusLatch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("prewarm failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void testImageDescriptionModelPrewarm() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        model.prewarm(
                                null,
                                EXECUTOR,
                                new OutcomeReceiver<PersistableBundle, OnDeviceIntelligenceException>() {
                                    @Override
                                    public void onResult(PersistableBundle result) {
                                        statusLatch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("prewarm failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listImageDescriptionModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    public void resultPopulatedWhenAttemptingProcessRequest() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        Feature feature = new Feature.Builder(1).build();
        mOnDeviceIntelligenceManager.processRequest(feature,
                new Bundle(), 1, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Error Occurred", error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    public void resultPopulatedWhenAttemptingProcessRequestStreaming() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);

        Feature feature = new Feature.Builder(1).build();
        mOnDeviceIntelligenceManager.processRequestStreaming(feature,
                new Bundle(), 1,
                null, null, EXECUTOR,
                new StreamingProcessingCallback() {
                    @Override
                    public void onPartialResult(@NonNull Bundle partialResult) {
                        Log.i(TAG, "New Content : " + partialResult);
                    }

                    @Override
                    public void onResult(Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Final Result : ", error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }


//===================== Tests Exception populated ==================

    @Test
    public void exceptionPopulatedWhenAttemptingProcessRequest() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        Feature feature = new Feature.Builder(1).build();
        Bundle bundle = new Bundle();
        bundle.putInt(EXCEPTION_STATUS_CODE_KEY, 1);
        OnDeviceIntelligenceException expectedException = constructException(bundle);
        mOnDeviceIntelligenceManager.processRequest(feature, bundle, 1, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Error Occurred", error);
                        assertEquals(error.getErrorCode(), expectedException.getErrorCode());
                        statusLatch.countDown();
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();


        bundle.putString(EXCEPTION_MESSAGE_KEY, "test message");
        OnDeviceIntelligenceException expectedException2 = constructException(bundle);
        mOnDeviceIntelligenceManager.processRequest(feature, bundle, 1, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Error Occurred", error);
                        assertEquals(error.getErrorCode(), expectedException2.getErrorCode());
                        assertEquals(error.getMessage(), expectedException2.getMessage());
                        statusLatch.countDown();
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();


        PersistableBundle params = new PersistableBundle();
        params.putInt("abc", 1);
        bundle.putParcelable(EXCEPTION_PARAMS_KEY, params);
        OnDeviceIntelligenceException expectedException3 = constructException(bundle);
        mOnDeviceIntelligenceManager.processRequest(feature, bundle, 1, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Error Occurred", error);
                        assertEquals(error.getErrorCode(), expectedException3.getErrorCode());
                        assertEquals(error.getMessage(), expectedException3.getMessage());
                        assertEquals(error.getErrorParams().containsKey("abc"),
                                expectedException3.getErrorParams().containsKey("abc"));
                        statusLatch.countDown();
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

//===================== Tests for Processing and Cancellation signals  ==========================

    @Test
    public void cancellationPropagatedWhenInvokedDuringRequest() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(2);
        CancellationSignal cancellationSignal = new CancellationSignal();
        Feature feature = new Feature.Builder(1).build();
        CompletableFuture<Bundle> resultBundle = new CompletableFuture<>();
        mOnDeviceIntelligenceManager.processRequestStreaming(feature,
                new Bundle(), 1, cancellationSignal,
                null, EXECUTOR, new StreamingProcessingCallback() {
                    @Override
                    public void onPartialResult(@NonNull Bundle partialResult) {
                        Log.i(TAG, "New Content : " + partialResult);
                        cancellationSignal.cancel(); //cancel
                        statusLatch.countDown();
                    }

                    @Override
                    public void onResult(Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        resultBundle.complete(result);
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Final Result : ", error);
                    }
                });
        assertThat(statusLatch.await(2, SECONDS)).isTrue();
        assertThat(resultBundle.get()).isNotNull();
        assertThat(resultBundle.get().containsKey("test_key")).isTrue();
        assertThat(resultBundle.get().getBoolean(TEST_KEY)).isTrue();
    }

    @Test
    public void cancellationPropagatedWhenInvokedBeforeMakingRequest() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        CancellationSignal cancellationSignal = new CancellationSignal();
        cancellationSignal.cancel(); //cancel
        Feature feature = new Feature.Builder(1).build();
        CompletableFuture<Bundle> resultBundle = new CompletableFuture<>();
        mOnDeviceIntelligenceManager.processRequestStreaming(feature,
                new Bundle(), 1, cancellationSignal,
                null, EXECUTOR, new StreamingProcessingCallback() {
                    @Override
                    public void onPartialResult(@NonNull Bundle partialResult) {
                        Log.i(TAG, "New Content : " + partialResult);
                        statusLatch.countDown();
                    }

                    @Override
                    public void onResult(Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        resultBundle.complete(result);
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Final Result : ", error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
        assertThat(resultBundle.get()).isNotNull();
        assertThat(
                resultBundle.get().isEmpty()).isTrue(); // When cancelled before sending request,
        // we simulate empty response.
    }

    @Test
    public void signalPropagatedWhenSignalIsInvokedBeforeAndDuringRequest() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(4);
        ProcessingSignal processingSignal = new ProcessingSignal();
        processingSignal.sendSignal(PersistableBundle.EMPTY);
        processingSignal.sendSignal(PersistableBundle.EMPTY);
        Feature feature = new Feature.Builder(1).build();
        mOnDeviceIntelligenceManager.processRequestStreaming(feature,
                new Bundle(), 1, null,
                processingSignal, EXECUTOR, new StreamingProcessingCallback() {
                    @Override
                    public void onPartialResult(@NonNull Bundle partialResult) {
                        Log.i(TAG, "New Content : " + partialResult);
                        statusLatch.countDown();
                    }

                    @Override
                    public void onResult(Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Final Result : ", error);
                    }
                });
        processingSignal.sendSignal(PersistableBundle.EMPTY);
        assertThat(statusLatch.await(2, SECONDS)).isTrue();
    }

    //===================== Tests for Manager Methods When No Service is Configured =============

    @Test
    @SkipSetupAndTeardown
    public void exceptionWhenAttemptingGetVersionWithoutServiceConfigured() {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        assumeFalse("Service is already configured as part of the device overlay config.",
                isServiceOverlayConfigured());
        mOnDeviceIntelligenceManager =
                (OnDeviceIntelligenceManager)
                        mContext.getSystemService(Context.ON_DEVICE_INTELLIGENCE_SERVICE);
        clearTestableOnDeviceIntelligenceService();
        // Test throws IllegalStateException
        assertThrows("no service configured to perform getVersion",
                IllegalStateException.class,
                () -> mOnDeviceIntelligenceManager.getVersion(EXECUTOR,
                        result -> Log.i(TAG, "Feature : =" + result)));
    }

    @Test
    @SkipSetupAndTeardown
    public void exceptionWhenAttemptingProcessRequestWithoutServiceConfigured() {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        assumeFalse("Service is already configured as part of the device overlay config.",
                isServiceOverlayConfigured());
        mOnDeviceIntelligenceManager =
                (OnDeviceIntelligenceManager)
                        mContext.getSystemService(Context.ON_DEVICE_INTELLIGENCE_SERVICE);
        clearTestableOnDeviceIntelligenceService();
        Feature feature = new Feature.Builder(1).build();
        // Test throws IllegalStateException
        assertThrows(
                "no service configured for processRequestStreaming",
                IllegalStateException.class,
                () -> mOnDeviceIntelligenceManager.processRequestStreaming(feature,
                        new Bundle(), 1,
                        null, null, EXECUTOR,
                        new StreamingProcessingCallback() {
                            @Override
                            public void onPartialResult(@NonNull Bundle partialResult) {
                                Log.i(TAG, "New Content : " + partialResult);
                            }

                            @Override
                            public void onResult(Bundle result) {
                                Log.i(TAG, "Final Result : " + result);
                            }

                            @Override
                            public void onError(@NonNull OnDeviceIntelligenceException error) {
                                Log.e(TAG, "Final Result : ", error);
                            }
                        }));
    }

    // ========= Test package manager returns parent process package name for isolated_compute_app
    @Test
    public void inferenceServiceShouldReturnParentPackageName() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        Feature feature = new Feature.Builder(1).build();
        CompletableFuture<String> packageNameFuture = new CompletableFuture<>();
        mOnDeviceIntelligenceManager.processRequest(feature,
                Bundle.EMPTY, REQUEST_TYPE_GET_PACKAGE_NAME, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        packageNameFuture.complete(result.getString(TEST_KEY));
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Error Occurred", error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
        assertThat(packageNameFuture.get()).isEqualTo(CTS_PACKAGE_NAME);
    }

    @Test
    public void callerUidReceivedIsOriginalCallerUid() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        Feature feature = new Feature.Builder(1).build();
        mOnDeviceIntelligenceManager.processRequest(feature,
                Bundle.EMPTY, REQUEST_TYPE_GET_CALLER_UID, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        assertThat(result.getInt(TEST_KEY)).isEqualTo(Process.myUid());
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Error Occurred", error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }


    //===================== Tests for accessing file from isolated process via non-isolated =======
    @Test
    public void canAccessFilesInIsolated() throws Exception {
        int[] requestTypes =
                new int[]{REQUEST_TYPE_GET_FILE_FROM_MAP, REQUEST_TYPE_GET_FILE_FROM_STREAM,
                        REQUEST_TYPE_GET_FILE_FROM_PFD,
                        REQUEST_TYPE_GET_FILE_FROM_NON_FILES_DIRECTORY};
        for (int requestType : requestTypes) {
            sendRequestToReadTestFile(requestType);
        }
    }

    private void sendRequestToReadTestFile(int requestType)
            throws InterruptedException, ExecutionException {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        Feature feature = new Feature.Builder(1).build();
        CountDownLatch statusLatch = new CountDownLatch(1);
        CompletableFuture<String> fileContents = new CompletableFuture<>();
        mOnDeviceIntelligenceManager.processRequest(feature,
                Bundle.EMPTY, requestType, null,
                null, EXECUTOR, new StreamingProcessingCallback() {
                    @Override
                    public void onPartialResult(@NonNull Bundle partialResult) {
                        Log.i(TAG, "New Content : " + partialResult);
                    }

                    @Override
                    public void onResult(Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        fileContents.complete(result.getString(TEST_KEY));
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Final Result : ", error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
        assertThat(fileContents.get()).isEqualTo(TEST_CONTENT);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_25Q4)
    public void canFetchFeatureMetadata() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        Feature feature = new Feature.Builder(1).build();
        CountDownLatch featureMetadataLatch = new CountDownLatch(1);
        CompletableFuture<Bundle> featureMetadataFuture = new CompletableFuture<>();
        mOnDeviceIntelligenceManager.processRequest(
                feature,
                Bundle.EMPTY,
                REQUEST_TYPE_FETCH_FEATURE_METADATA,
                null,
                null,
                EXECUTOR,
                new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        featureMetadataFuture.complete(result);
                        featureMetadataLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Error Occurred", error);
                    }
                });
        assertThat(featureMetadataLatch.await(1, SECONDS)).isTrue();
        assertThat(featureMetadataFuture.get().getString(TEST_KEY)).isEqualTo("feature_metadata");
    }

    @Test
    public void updateProcessingStateReturnsSuccessfully() throws Exception {
        // When targets run as a different user than 0, it is not possible to get service
        // instance from user 0 in this test.
        assumeTrue(isSystemUser());
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        // init the intelligence service
        CtsIntelligenceService.initServiceConnectionLatch();
        mOnDeviceIntelligenceManager.getVersion(EXECUTOR, unused -> statusLatch.countDown());
        statusLatch.await(1, SECONDS);

        // call update state on the service instance
        CtsIntelligenceService.waitServiceConnect();
        OnDeviceIntelligenceService onDeviceIntelligenceService =
                CtsIntelligenceService.getServiceInstance();
        CountDownLatch statusLatch2 = new CountDownLatch(1);
        onDeviceIntelligenceService.updateProcessingState(Bundle.EMPTY, EXECUTOR, result -> {
            assertThat(result.isEmpty()).isTrue();
            statusLatch2.countDown();
        });

        assertThat(statusLatch2.await(1, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_25Q4)
    public void getLatestInferenceInfoReturnSuccessfully() throws Exception {
        // When targets run as a different user than 0, it is not possible to get service
        // instance from user 0 in this test.
        assumeTrue(isSystemUser());
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.DUMP,
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.processRequest(new Feature.Builder(1).build(),
                Bundle.EMPTY, REQUEST_TYPE_POPULATE_INFERENCE_INFO_CALLBACK, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Error Occurred", error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
        List<InferenceInfo> inferenceInfoList = mOnDeviceIntelligenceManager.getLatestInferenceInfo(
                0);
        assertThat(inferenceInfoList).isNotEmpty();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_25Q4)
    public void inferenceInfoCallbackIsConditional() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);

        // Case 1: No key in request, onInferenceInfo should not be called.
        CountDownLatch resultLatch1 = new CountDownLatch(1);
        CountDownLatch inferenceInfoLatch1 = new CountDownLatch(1);

        mOnDeviceIntelligenceManager.processRequest(new Feature.Builder(1).build(),
                Bundle.EMPTY, REQUEST_TYPE_POPULATE_INFERENCE_INFO_CALLBACK, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                        resultLatch1.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        resultLatch1.countDown();
                    }

                    @Override
                    public void onInferenceInfo(@NonNull InferenceInfo info) {
                        inferenceInfoLatch1.countDown();
                    }
                });
        assertThat(resultLatch1.await(2, SECONDS)).isTrue();
        // onInferenceInfo should not be called.
        assertThat(inferenceInfoLatch1.await(200, java.util.concurrent.TimeUnit.MILLISECONDS)).isFalse();

        // Case 2: Key in request is true, onInferenceInfo should be called.
        CountDownLatch resultLatch2 = new CountDownLatch(1);
        CountDownLatch inferenceInfoLatch2 = new CountDownLatch(1);
        CompletableFuture<InferenceInfo> inferenceInfoFuture2 = new CompletableFuture<>();
        Bundle request = new Bundle();
        request.putBoolean(OnDeviceIntelligenceManager.KEY_REQUEST_INFERENCE_INFO, true);

        mOnDeviceIntelligenceManager.processRequest(new Feature.Builder(1).build(),
                request, REQUEST_TYPE_POPULATE_INFERENCE_INFO_CALLBACK, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                        resultLatch2.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        resultLatch2.countDown();
                    }

                    @Override
                    public void onInferenceInfo(@NonNull InferenceInfo info) {
                        inferenceInfoFuture2.complete(info);
                        inferenceInfoLatch2.countDown();
                    }
                });
        assertThat(resultLatch2.await(2, SECONDS)).isTrue();
        assertThat(inferenceInfoLatch2.await(2, SECONDS)).isTrue();
        InferenceInfo receivedInfo = inferenceInfoFuture2.get();
        assertThat(receivedInfo).isNotNull();
        assertThat(receivedInfo.getUid()).isEqualTo(1);
        assertThat(receivedInfo.getStartTimeMillis()).isEqualTo(2);
        assertThat(receivedInfo.getEndTimeMillis()).isEqualTo(3);
    }

    // ===================== Tests for Model Listener ============================================
    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_25Q4)
    @ApiTest(
            apis = {
                "android.app.ondeviceintelligence.OnDeviceIntelligenceManager"
                        + "#registerInferenceServiceLifecycleListener",
                "android.app.ondeviceintelligence.OnDeviceIntelligenceManager"
                        + "#unregisterInferenceServiceLifecycleListener"
            })
    public void lifecycleListenerCallbacksAreInvoked() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        final CountDownLatch loadedLatch = new CountDownLatch(1);
        final CountDownLatch unloadedLatch = new CountDownLatch(2);
        final Feature feature = new Feature.Builder(1).build();

        final LifecycleListener listener = (event, eventFeature) -> {
            if (event == LifecycleListener.LIFECYCLE_EVENT_MODEL_LOADED) {
                Log.i(TAG, "Model Loaded callback received.");
                assertThat(eventFeature.getId()).isEqualTo(feature.getId());
                loadedLatch.countDown();
            } else if (event == LifecycleListener.LIFECYCLE_EVENT_MODEL_UNLOADED) {
                Log.i(TAG, "Model Unloaded callback received.");
                assertThat(eventFeature.getId()).isEqualTo(feature.getId());
                unloadedLatch.countDown();
            }
        };

        mOnDeviceIntelligenceManager.registerInferenceServiceLifecycleListener(EXECUTOR, listener);

        // Trigger model loaded
        mOnDeviceIntelligenceManager.processRequest(feature,
                Bundle.EMPTY, REQUEST_TYPE_TRIGGER_MODEL_LOAD, null,
                null, EXECUTOR, mNoOpProcessingCallback);

        assertThat(loadedLatch.await(2, SECONDS)).isTrue();


        // Trigger model unloaded
        mOnDeviceIntelligenceManager.processRequest(feature,
                Bundle.EMPTY, REQUEST_TYPE_TRIGGER_MODEL_UNLOAD, null,
                null, EXECUTOR, mNoOpProcessingCallback);

        // The latch should not be counted down to 0.
        assertThat(unloadedLatch.await(2, SECONDS)).isFalse();
        // Should have only counted down once.
        assertThat(unloadedLatch.getCount()).isEqualTo(1);

        // Unregister the listener and verify no more callbacks are received.
        mOnDeviceIntelligenceManager.unregisterInferenceServiceLifecycleListener(listener);

        // Trigger model unloaded again
        mOnDeviceIntelligenceManager.processRequest(feature,
                Bundle.EMPTY, REQUEST_TYPE_TRIGGER_MODEL_UNLOAD, null,
                null, EXECUTOR, mNoOpProcessingCallback);

        // The latch should not be counted down to 0.
        assertThat(unloadedLatch.await(2, SECONDS)).isFalse();
        // Should have only counted down once.
        assertThat(unloadedLatch.getCount()).isEqualTo(1);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_25Q4)
    @ApiTest(
            apis = {
                "android.app.ondeviceintelligence.OnDeviceIntelligenceManager"
                        + "#registerInferenceServiceLifecycleListener"
            })
    public void lifecycleListener_multipleListenersCanBeRegistered() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        try {
            CountDownLatch loadedLatchA = new CountDownLatch(1);
            CountDownLatch loadedLatchB = new CountDownLatch(1);
            Feature feature = new Feature.Builder(1).build();

            LifecycleListener listenerA = getLifecycleListenerForLoaded(loadedLatchA, null);
            LifecycleListener listenerB = getLifecycleListenerForLoaded(loadedLatchB, feature);

            // Register listener A, then B, with the same UID (shell's). B should replace A.
            mOnDeviceIntelligenceManager.registerInferenceServiceLifecycleListener(EXECUTOR, listenerA);
            mOnDeviceIntelligenceManager.registerInferenceServiceLifecycleListener(EXECUTOR, listenerB);

            // This is to ensure service connection is established and listeners are registered.
            CountDownLatch readyLatch = new CountDownLatch(1);
            mOnDeviceIntelligenceManager.getVersion(EXECUTOR, version -> readyLatch.countDown());
            assertThat(readyLatch.await(2, SECONDS)).isTrue();

            // Trigger model loaded
            mOnDeviceIntelligenceManager.processRequest(feature, Bundle.EMPTY,
                    REQUEST_TYPE_TRIGGER_MODEL_LOAD, null, null, EXECUTOR,
                    mNoOpProcessingCallback);

            // Listener B should receive the callback.
            assertThat(loadedLatchB.await(2, SECONDS)).isTrue();
            // Listener A should also receive the callback.
            assertThat(loadedLatchA.await(2, SECONDS)).isTrue();
        } finally {
            getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
        }
    }

    private LifecycleListener getLifecycleListenerForLoaded(
            CountDownLatch latch, @Nullable Feature expectedFeature) {
        return new LifecycleListener() {
            @Override
            public void onLifecycleEvent(
                    /* LifecycleEvent */ int event, @NonNull Feature loadedFeature) {
                if (event == LifecycleListener.LIFECYCLE_EVENT_MODEL_LOADED) {
                    Log.i(TAG, "Model loaded callback received.");
                    if (expectedFeature != null) {
                        assertThat(loadedFeature.getId()).isEqualTo(expectedFeature.getId());
                    }
                    latch.countDown();
                }
            }
        };
    }

    //===================== Tests data augmentation while processing request =====================
    @Test
    public void dataAugmentationReturnsDataToInference() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        Feature feature = new Feature.Builder(1).build();
        CountDownLatch statusLatch = new CountDownLatch(1);
        CompletableFuture<String> augmentedContent = new CompletableFuture<>();
        mOnDeviceIntelligenceManager.processRequest(feature,
                Bundle.EMPTY, REQUEST_TYPE_GET_AUGMENTED_DATA, null,
                null, EXECUTOR, new StreamingProcessingCallback() {
                    @Override
                    public void onPartialResult(@NonNull Bundle partialResult) {
                        Log.i(TAG, "New Content : " + partialResult);
                    }

                    @Override
                    public void onResult(Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        augmentedContent.complete(result.getString(TEST_AUGMENT_KEY));
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Final Result : ", error);
                    }

                    @Override
                    public void onDataAugmentRequest(Bundle processedContent,
                            Consumer<Bundle> contentConsumer) {
                        Bundle bundle = new Bundle();
                        bundle.putString(TEST_AUGMENT_KEY, TEST_AUGMENT_CONTENT);
                        contentConsumer.accept(bundle);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
        assertThat(augmentedContent.get()).isEqualTo(TEST_AUGMENT_CONTENT);
    }

    //===================== Tests broadcasts are sent for model updates =========================
    @Test
    public void broadcastsMustBeSentOnModelUpdates() throws Exception {
        assumeTrue(isSystemUser());
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        setTestableBroadcastKeys(new String[]{MODEL_LOADED_BROADCAST_ACTION, "blah"},
                mContext.getPackageName());
        Feature feature = new Feature.Builder(1).build();
        CountDownLatch statusLatch = new CountDownLatch(2);
        BroadcastReceiver broadcastReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (action != null) {
                    Log.d(TAG, "Received broadcast with action: " + action);
                    if (action == MODEL_LOADED_BROADCAST_ACTION) {
                        statusLatch.countDown();
                    }
                }
            }
        };
        mContext.registerReceiver(broadcastReceiver,
                new IntentFilter(MODEL_LOADED_BROADCAST_ACTION), RECEIVER_EXPORTED);
        mOnDeviceIntelligenceManager.processRequest(feature,
                Bundle.EMPTY, 1, null,
                null, EXECUTOR, new StreamingProcessingCallback() {
                    @Override
                    public void onPartialResult(@NonNull Bundle partialResult) {
                        Log.i(TAG, "New Content : " + partialResult);
                    }

                    @Override
                    public void onResult(Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Final Result : ", error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    //===================== Tests unbind based on timeout settings are invoked ====================

    @Test
    public void serviceUnbindsWhenCallbackIsNotPopulatedAfterIdleTimeout() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE,
                        Manifest.permission.WRITE_SECURE_SETTINGS);
        assumeTrue(isSystemUser());
        updateSecureSettings();
         try {
            // Feature Id to ensure no callbacks are invoked
            Feature feature = new Feature.Builder(3).build();
            CtsIntelligenceService.initServiceConnectionLatch();
            CtsIntelligenceService.initUnbindLatch();
            mOnDeviceIntelligenceManager.requestFeatureDownload(feature, null, EXECUTOR,
                    new DownloadCallback() {
                        @Override
                        public void onDownloadFailed(int failureStatus,
                                @Nullable String errorMessage,
                                @NonNull PersistableBundle errorParams) {
                            Log.e(TAG, "Got Error", new RuntimeException(errorMessage));
                        }

                        @Override
                        public void onDownloadProgress(long bytesDownloaded) {
                        }

                        @Override
                        public void onDownloadStarted(long bytesDownloaded) {

                        }

                        @Override
                        public void onDownloadCompleted(
                                @NonNull PersistableBundle downloadParams) {
                            Log.i(TAG, "Response : =" + downloadParams);
                        }
                    });
            CtsIntelligenceService.waitServiceConnect();
            CtsIntelligenceService.waitForUnbind();
        } finally {
            resetSecureSettings();
        }
    }

    @Test
    public void serviceUnbindsWhenCallbackIsPopulatedAfterIdleTimeout() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE,
                        Manifest.permission.WRITE_SECURE_SETTINGS);
        assumeTrue(isSystemUser());
        updateSecureSettings();
        try {
            CtsIntelligenceService.initServiceConnectionLatch();
            CtsIntelligenceService.initUnbindLatch();
            CountDownLatch statusLatch = new CountDownLatch(1);

            mOnDeviceIntelligenceManager.getVersion(EXECUTOR,
                    result -> {
                        Log.i(TAG, "Version : =" + result);
                        statusLatch.countDown();
                    });
            assertThat(statusLatch.await(1, SECONDS)).isTrue();
            CtsIntelligenceService.waitServiceConnect();
            CtsIntelligenceService.waitForUnbind();
        } finally {
            resetSecureSettings();
        }
    }

    @Test
    public void deviceConfigUpdateMustBeSentOnInferenceServiceConnected() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE,
                        "android.permission.WRITE_DEVICE_CONFIG",
                        "android.permission.WRITE_ALLOWLISTED_DEVICE_CONFIG",
                        "android.permission.READ_DEVICE_CONFIG",
                        "android.permission.MONITOR_DEVICE_CONFIG_ACCESS");
        Feature feature = new Feature.Builder(1).build();
        CountDownLatch statusLatch = new CountDownLatch(1);
        String currentVal = DeviceConfig.getProperty(TEST_OD_NAMESPACE, "key1");
        if (currentVal == null) {
            currentVal = "val1";
        }
        String modifiedVal = currentVal + "_new";
        mOnDeviceIntelligenceManager.processRequest(feature,
                Bundle.EMPTY, REQUEST_TYPE_GET_UPDATED_DEVICE_CONFIG, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(Bundle result) {
                        Log.i(TAG, "Final Result : " + result);
                        PersistableBundle receivedConfig = result.getParcelable(TEST_KEY,
                                PersistableBundle.class);
                        assertThat(receivedConfig.containsKey("key1")).isTrue();
                        assertThat(receivedConfig.getString("key1")).isEqualTo(modifiedVal);

                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Final Result : ", error);
                    }
                });
        Executors.newScheduledThreadPool(1).schedule(
                () -> {
                    DeviceConfig.setProperty(TEST_OD_NAMESPACE, "key1", modifiedVal, false);
                    Log.i(TAG, "Finished writing property to device config.");
                }, 2L,
                SECONDS);
        assertThat(statusLatch.await(10, SECONDS)).isTrue();
        DeviceConfig.deleteProperty(TEST_OD_NAMESPACE, "key1");
    }


    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testListEmbeddingModels() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        assertThat(result).hasSize(2);
                        assertThat(result.get(0).getModelSignature()).isEqualTo(
                                "test-embedding-model");
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("onError called: " + error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testFetchEmbeddingModel() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchEmbeddingModel(
                "test-embedding-model",
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(EmbeddingModel result) {
                        assertThat(result.getModelSignature()).isEqualTo("test-embedding-model");
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("onError called: " + error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testFetchImageDescriptionModel() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchImageDescriptionModel(
                "test-image-description-model",
                EXECUTOR,
                new OutcomeReceiver<ImageDescriptionModel, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(ImageDescriptionModel result) {
                        assertThat(result.getModelSignature()).isEqualTo(
                                "test-image-description-model");
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("onError called: " + error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testListImageDescriptionModels() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        assertThat(result).hasSize(1);
                        assertThat(result.get(0).getModelSignature()).isEqualTo(
                                "test-image-description-model");
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("onError called: " + error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateEmbeddings() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        try (EmbeddingRequest request = new EmbeddingRequest(
                                List.of(new Content(List.of(Part.createText("test text")))))) {
                            model.generateEmbeddings(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<EmbeddingResponse, OnDeviceIntelligenceException>() {
                                        @Override
                                        public void onResult(EmbeddingResponse result) {
                                            assertThat(result.getEmbeddings()).hasSize(1);
                                            assertThat(result.getEmbeddings().get(0).getVector())
                                                    .isEqualTo(new float[] {0.1f, 0.2f, 0.3f});
                                            statusLatch.countDown();
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            fail("onError called: " + error);
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing EmbeddingRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateImageDescription() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(100,
                                100,
                                android.graphics.Bitmap.Config.ARGB_8888);
                        try (ImageDescriptionRequest request = new ImageDescriptionRequest(bitmap,
                                /* prompt= */
                                null, java.util.Locale.US)) {
                            model.generateImageDescription(
                                    request,
                                    /* cancellationSignal= */ null,
                                    EXECUTOR,
                                    new ImageDescriptionCallback() {
                                        @Override
                                        public void onNewText(@NonNull String text) {
                                        }

                                        @Override
                                        public void onResult(ImageDescriptionResponse result) {
                                            assertThat(result.getImageDescriptions().get(0)
                                                    .getDescription().toString())
                                                    .isEqualTo("test-description");
                                            statusLatch.countDown();
                                        }

                                        @Override
                                        public void onError(@NonNull OnDeviceIntelligenceException error) {
                                            fail("onError called: " + error);
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing ImageDescriptionRequest: " + e);
                        } finally {
                            bitmap.recycle();
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listImageDescriptionModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void testPrewarm_embeddingModel() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        model.prewarm(
                                /* cancellationSignal= */ null,
                                EXECUTOR,
                                new OutcomeReceiver<PersistableBundle, OnDeviceIntelligenceException>() {
                                    @Override
                                    public void onResult(PersistableBundle result) {
                                        statusLatch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("prewarm failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void testPrewarm_imageDescriptionModel() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        model.prewarm(
                                /* cancellationSignal= */ null,
                                EXECUTOR,
                                new OutcomeReceiver<PersistableBundle, OnDeviceIntelligenceException>() {
                                    @Override
                                    public void onResult(PersistableBundle result) {
                                        statusLatch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("prewarm failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listImageDescriptionModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled({FLAG_ENABLE_INTENT_CLASSIFICATION, FLAG_ON_DEVICE_INTELLIGENCE_26Q4})
    public void testPrewarm_contentProtectionModel() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchContentProtectionModel(
                EXECUTOR,
                new OutcomeReceiver<ContentProtectionModel, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(ContentProtectionModel model) {
                        model.prewarm(
                                /* cancellationSignal= */ null,
                                EXECUTOR,
                                new OutcomeReceiver<PersistableBundle, OnDeviceIntelligenceException>() {
                                    @Override
                                    public void onResult(PersistableBundle result) {
                                        statusLatch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("prewarm failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("fetchContentProtectionModel failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateEmbeddings_requestTooLarge() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);

        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        // Create a large string (approx 10MB) to trigger TransactionTooLargeException
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < 10000000; i++) {
                            sb.append("a");
                        }
                        String largeText = sb.toString();

                        try (EmbeddingRequest request = new EmbeddingRequest(
                                List.of(new Content(List.of(Part.createText(largeText)))))) {
                            model.generateEmbeddings(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<EmbeddingResponse, OnDeviceIntelligenceException>() {
                                        @Override
                                        public void onResult(EmbeddingResponse result) {
                                            fail("Should have failed with REQUEST_TOO_LARGE");
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            assertThat(error.getErrorCode()).isEqualTo(
                                                    OnDeviceIntelligenceException.PROCESSING_ERROR_REQUEST_TOO_LARGE);
                                            statusLatch.countDown();
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing EmbeddingRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateImageDescription_requestTooLarge() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);

        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        // Create a large string (approx 10MB) to trigger TransactionTooLargeException
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < 10000000; i++) {
                            sb.append("a");
                        }
                        String largeText = sb.toString();
                        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(100,
                                100,
                                android.graphics.Bitmap.Config.ARGB_8888);

                        try (ImageDescriptionRequest request = new ImageDescriptionRequest(bitmap,
                                largeText)) {
                            model.generateImageDescription(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new ImageDescriptionCallback() {
                                        @Override
                                        public void onNewText(@NonNull String text) {
                                        }

                                        @Override
                                        public void onResult(ImageDescriptionResponse result) {
                                            fail("Should have failed with REQUEST_TOO_LARGE");
                                        }

                                        @Override
                                        public void onError(@NonNull OnDeviceIntelligenceException error) {
                                            assertThat(error.getErrorCode()).isEqualTo(
                                                    OnDeviceIntelligenceException.PROCESSING_ERROR_REQUEST_TOO_LARGE);
                                            statusLatch.countDown();
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing ImageDescriptionRequest: " + e);
                        } finally {
                            bitmap.recycle();
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listImageDescriptionModels failed: " + error);
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateLargeEmbeddings() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        Feature feature = CtsIntelligenceService.getSampleFeature(3);
        mOnDeviceIntelligenceManager.generateEmbeddings(
                feature,
                new EmbeddingRequest(List.of(new Content(List.of(
                        Part.createText("GenerateLargeResponse"))))),
                null,
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(EmbeddingResponse result) {
                        assertThat(result.getEmbeddings()).hasSize(100);
                        assertThat(result.getEmbeddings().get(0).getVector().length)
                            .isEqualTo(5000);
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("onError called: " + error);
                    }
                });
        assertThat(statusLatch.await(10, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateEmbeddings_serviceNotConfigured() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        // Set invalid service names to trigger IllegalStateException in validateServiceElevated
        setTestableOnDeviceIntelligenceServiceNames(
                new String[]{"invalid_component", "invalid_component"});

        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<List<EmbeddingModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        try (EmbeddingRequest request = new EmbeddingRequest(
                                List.of(new Content(List.of(Part.createText("test")))))) {
                            model.generateEmbeddings(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<EmbeddingResponse, OnDeviceIntelligenceException>() {
                                        @Override
                                        public void onResult(EmbeddingResponse result) {
                                            fail("Should have failed with SERVICE_NOT_CONFIGURED");
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            assertThat(error.getErrorCode()).isEqualTo(
                                                    OnDeviceIntelligenceException.PROCESSING_ERROR_SERVICE_NOT_CONFIGURED);
                                            statusLatch.countDown();
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing EmbeddingRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        assertThat(error.getErrorCode()).isEqualTo(
                                OnDeviceIntelligenceException.PROCESSING_ERROR_SERVICE_NOT_CONFIGURED);
                        statusLatch.countDown();
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testGenerateImageDescription_serviceNotConfigured() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        // Set invalid service names to trigger IllegalStateException in validateServiceElevated
        setTestableOnDeviceIntelligenceServiceNames(
                new String[]{"invalid_component", "invalid_component"});

        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<List<ImageDescriptionModel>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(100,
                                100,
                                android.graphics.Bitmap.Config.ARGB_8888);
                        try (ImageDescriptionRequest request = new ImageDescriptionRequest(bitmap,
                                null)) {
                            model.generateImageDescription(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new ImageDescriptionCallback() {
                                        @Override
                                        public void onNewText(@NonNull String text) {
                                        }

                                        @Override
                                        public void onResult(ImageDescriptionResponse result) {
                                            fail("Should have failed with SERVICE_NOT_CONFIGURED");
                                        }

                                        @Override
                                        public void onError(@NonNull OnDeviceIntelligenceException error) {
                                            assertThat(error.getErrorCode()).isEqualTo(
                                                    OnDeviceIntelligenceException.PROCESSING_ERROR_SERVICE_NOT_CONFIGURED);
                                            statusLatch.countDown();
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing ImageDescriptionRequest: " + e);
                        } finally {
                            bitmap.recycle();
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        assertThat(error.getErrorCode()).isEqualTo(
                                OnDeviceIntelligenceException.PROCESSING_ERROR_SERVICE_NOT_CONFIGURED);
                        statusLatch.countDown();
                    }
                });
        assertThat(statusLatch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testDefaultServiceMethods() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE,
                        Manifest.permission.WRITE_DEVICE_CONFIG,
                        "android.permission.WRITE_ALLOWLISTED_DEVICE_CONFIG",
                        "android.permission.READ_DEVICE_CONFIG",
                        "android.permission.MONITOR_DEVICE_CONFIG_ACCESS");

        // Bind to default services
        setTestableOnDeviceIntelligenceServiceNames(
                new String[] {
                    CTS_DEFAULT_INTELLIGENCE_SERVICE_NAME, CTS_DEFAULT_INFERENCE_SERVICE_NAME
                });

        // Verify getFeature succeeds
        CountDownLatch featureLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.getFeature(
                1,
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Feature result) {
                        featureLatch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("Should not fail: " + error);
                    }
                });
        assertThat(featureLatch.await(2, SECONDS)).isTrue();

        // Verify listFeatures returns empty
        CountDownLatch listLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listFeatures(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<Feature> result) {
                        assertThat(result).isEmpty();
                        listLatch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("Should not fail: " + error);
                    }
                });
        assertThat(listLatch.await(2, SECONDS)).isTrue();

        // Verify optional method (listEmbeddingModels) fails
        CountDownLatch errorLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        fail("Should have failed");
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        errorLatch.countDown();
                    }
                });
        assertThat(errorLatch.await(2, SECONDS)).isTrue();

        // Restore services
        bindToTestableOnDeviceIntelligenceServices();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testEmbeddingModel_getStatus() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        // Use CtsIntelligenceService which is already bound in setUp()
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        EmbeddingModel model = result.get(0);
                        model.getStatus(
                                EXECUTOR,
                                new OutcomeReceiver<>() {
                                    @Override
                                    public void onResult(Integer status) {
                                        // CtsIntelligenceService.getSampleFeature(3) ->
                                        // FeatureDetails status = 3 (AVAILABLE)
                                        // Assuming FeatureDetails.FEATURE_STATUS_AVAILABLE = 3
                                        assertThat(status).isEqualTo(3);
                                        latch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("getStatus failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed");
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testModelDownload() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch latch = new CountDownLatch(1);
        List<String> events =
                java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        // Get the model with ID 3 (which behaves successfully)
                        EmbeddingModel model =
                                result.stream()
                                        .filter(m -> m.getModelSignature()
                                                                .equals("test-embedding-model"))
                                        .findFirst()
                                        .orElseThrow();

                        model.download(
                                null,
                                EXECUTOR,
                                new ModelDownloadCallback() {
                                    @Override
                                    public void onDownloadCompleted() {
                                        events.add(DOWNLOAD_STATUS_COMPLETED);
                                        latch.countDown();
                                    }

                                    @Override
                                    public void onDownloadFailed(int status, String msg) {
                                        fail("Download failed: " + status + " " + msg);
                                    }

                                    @Override
                                    public void onDownloadProgress(long totalBytes) {
                                        events.add(DOWNLOAD_STATUS_PROGRESS);
                                    }

                                    @Override
                                    public void onDownloadStarted(long bytes) {
                                        events.add(DOWNLOAD_STATUS_STARTED);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed");
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
        assertThat(events)
                .containsExactly(
                        DOWNLOAD_STATUS_STARTED,
                        DOWNLOAD_STATUS_PROGRESS,
                        DOWNLOAD_STATUS_PROGRESS,
                        DOWNLOAD_STATUS_COMPLETED);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testModelDownload_failure() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listEmbeddingModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<EmbeddingModel> result) {
                        // Get the model with ID 2 (which fails)
                        EmbeddingModel model =
                                result.stream()
                                        .filter(
                                                m -> m.getModelSignature()
                                                            .equals(
                                                                "test-embedding-model-failure"))
                                        .findFirst()
                                        .orElseThrow();

                        model.download(
                                null,
                                EXECUTOR,
                                new ModelDownloadCallback() {
                                    @Override
                                    public void onDownloadCompleted() {
                                        fail("Download completed unexpectedly");
                                    }

                                    @Override
                                    public void onDownloadFailed(int status, String msg) {
                                        assertThat(status).isEqualTo(1);
                                        latch.countDown();
                                    }

                                    @Override
                                    public void onDownloadProgress(long totalBytes) {}

                                    @Override
                                    public void onDownloadStarted(long bytes) {}
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listEmbeddingModels failed");
                    }
                });
        assertThat(latch.await(2, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q2)
    public void testImageDescriptionModel_getStatus() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.listImageDescriptionModels(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<ImageDescriptionModel> result) {
                        ImageDescriptionModel model = result.get(0);
                        model.getStatus(
                                EXECUTOR,
                                new OutcomeReceiver<>() {
                                    @Override
                                    public void onResult(Integer status) {
                                        // ID 4 maps to default status -> MODEL_STATUS_UNAVAILABLE
                                        // (0)
                                        assertThat(status).isEqualTo(0);
                                        latch.countDown();
                                    }

                                    @Override
                                    public void onError(OnDeviceIntelligenceException error) {
                                        fail("getStatus failed: " + error);
                                    }
                                });
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("listImageDescriptionModels failed");
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testFetchContentProtectionModel() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchContentProtectionModel(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(ContentProtectionModel result) {
                        assertThat(result.getModelSignature())
                                .isEqualTo("test-content-protection-model");
                        assertThat(result.getSupportedSensitivityCategories())
                                .isEqualTo(
                                        ContentProtectionResponse.FLAG_CATEGORY_HEALTH
                                                | ContentProtectionResponse.FLAG_CATEGORY_FINANCE);
                        latch.countDown();
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("fetchContentProtectionModel failed: " + error);
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testScanContent_notSensitive() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchContentProtectionModel(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(ContentProtectionModel model) {
                        Content content =
                                new Content(List.of(Part.createText("this is safe content")));
                        try (ContentProtectionRequest request =
                                new ContentProtectionRequest(content)) {
                            model.scanContent(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<>() {
                                        @Override
                                        public void onResult(ContentProtectionResponse result) {
                                            assertThat(result.isSensitive()).isFalse();
                                            assertThat(result.getDetectedCategories())
                                                    .isEqualTo(0L);
                                            latch.countDown();
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            fail("scanContent failed: " + error);
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing ContentProtectionRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("fetchContentProtectionModel failed: " + error);
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testScanContent_sensitive() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch latch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.fetchContentProtectionModel(
                EXECUTOR,
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(ContentProtectionModel model) {
                        Content content =
                                new Content(List.of(Part.createText("sensitive content")));
                        try (ContentProtectionRequest request =
                                new ContentProtectionRequest(content)) {
                            model.scanContent(
                                    request,
                                    null,
                                    EXECUTOR,
                                    new OutcomeReceiver<>() {
                                        @Override
                                        public void onResult(ContentProtectionResponse result) {
                                            assertThat(result.isSensitive()).isTrue();
                                            assertThat(result.getDetectedCategories())
                                                    .isEqualTo(
                                                            ContentProtectionResponse
                                                                    .FLAG_CATEGORY_HEALTH);
                                            latch.countDown();
                                        }

                                        @Override
                                        public void onError(OnDeviceIntelligenceException error) {
                                            fail("scanContent failed: " + error);
                                        }
                                    });
                        } catch (IOException e) {
                            fail("Error closing ContentProtectionRequest: " + e);
                        }
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        fail("fetchContentProtectionModel failed: " + error);
                    }
                });
        assertThat(latch.await(5, SECONDS)).isTrue();
    }

    private void updateSecureSettings() {
        Settings.Secure.putLong(mContext.getContentResolver(),
                Settings.Secure.ON_DEVICE_INTELLIGENCE_UNBIND_TIMEOUT_MS, SECONDS.toMillis(1));
        Settings.Secure.putLong(mContext.getContentResolver(),
                Settings.Secure.ON_DEVICE_INTELLIGENCE_IDLE_TIMEOUT_MS, SECONDS.toMillis(1));
    }

    private void resetSecureSettings() {
        Settings.Secure.putLong(mContext.getContentResolver(),
                Settings.Secure.ON_DEVICE_INTELLIGENCE_UNBIND_TIMEOUT_MS, -1);
        Settings.Secure.putLong(mContext.getContentResolver(),
                Settings.Secure.ON_DEVICE_INTELLIGENCE_IDLE_TIMEOUT_MS, HOURS.toMillis(1));
    }



    private static boolean isSystemUser() {
        return Process.myUserHandle().equals(UserHandle.SYSTEM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void getLatestInferenceInfoAsyncReturnSuccessfully() throws Exception {
        assumeTrue(isSystemUser());
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.DUMP,
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);
        CountDownLatch statusLatch = new CountDownLatch(1);
        mOnDeviceIntelligenceManager.processRequest(new Feature.Builder(1).build(),
                Bundle.EMPTY, REQUEST_TYPE_POPULATE_INFERENCE_INFO_CALLBACK, null,
                null, EXECUTOR, new ProcessingCallback() {
                    @Override
                    public void onResult(@NonNull Bundle result) {
                        statusLatch.countDown();
                    }

                    @Override
                    public void onError(@NonNull OnDeviceIntelligenceException error) {
                        Log.e(TAG, "Error Occurred", error);
                    }
                });
        assertThat(statusLatch.await(1, SECONDS)).isTrue();
        CompletableFuture<List<InferenceInfo>> future = new CompletableFuture<>();
        mOnDeviceIntelligenceManager.getLatestInferenceInfo(0, EXECUTOR,
                new OutcomeReceiver<List<InferenceInfo>, OnDeviceIntelligenceException>() {
                    @Override
                    public void onResult(List<InferenceInfo> result) {
                        future.complete(result);
                    }

                    @Override
                    public void onError(OnDeviceIntelligenceException error) {
                        future.completeExceptionally(error);
                    }
                });
        List<InferenceInfo> inferenceInfoList = future.get(5, SECONDS);
        assertThat(inferenceInfoList).isNotEmpty();
    }


    public static void setTestableBroadcastKeys(String[] broadcastKeys, String packageName) {
        runShellCommand(
                "cmd on_device_intelligence set-model-broadcasts %s %s %s %d",
                broadcastKeys[0], broadcastKeys[1], packageName, TEMPORARY_SERVICE_DURATION_MS);
    }


    public static void setTestableDeviceConfigNamespace(String configNamespace) {
        runShellCommand(
                "cmd on_device_intelligence set-deviceconfig-namespace %s %d", configNamespace,
                TEMPORARY_SERVICE_DURATION_MS);
    }



    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.METHOD)
    public @interface SkipSetupAndTeardown {
    }

    @Rule
    public TestRule skipSetupAndTeardownRule = (base, description) -> new Statement() {
        @Override
        public void evaluate() throws Throwable {
            if (description.getAnnotation(SkipSetupAndTeardown.class) != null) {
                // Skip setup and teardown for annotated tests
                base.evaluate();
            } else {
                // Run setup and teardown for other tests
                setUp();
                try {
                    base.evaluate();
                } finally {
                    tearDown();
                }
            }
        }
    };
}
