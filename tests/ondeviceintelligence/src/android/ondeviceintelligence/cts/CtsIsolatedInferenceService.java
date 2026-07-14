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

import static android.ondeviceintelligence.cts.OnDeviceIntelligenceManagerTest.EXCEPTION_MESSAGE_KEY;
import static android.ondeviceintelligence.cts.OnDeviceIntelligenceManagerTest.EXCEPTION_PARAMS_KEY;
import static android.ondeviceintelligence.cts.OnDeviceIntelligenceManagerTest.EXCEPTION_STATUS_CODE_KEY;
import static android.ondeviceintelligence.cts.OnDeviceIntelligenceManagerTest.TEST_FILE_NAME;
import static android.ondeviceintelligence.cts.OnDeviceIntelligenceManagerTest.TEST_KEY;
import static android.ondeviceintelligence.cts.OnDeviceIntelligenceManagerTest.TOKEN_INFO_COUNT_KEY;
import static android.ondeviceintelligence.cts.OnDeviceIntelligenceManagerTest.TOKEN_INFO_PARAMS_KEY;

import android.app.ondeviceintelligence.Content;
import android.app.ondeviceintelligence.Feature;
import android.app.ondeviceintelligence.InferenceInfo;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.app.ondeviceintelligence.Part;
import android.app.ondeviceintelligence.ProcessingCallback;
import android.app.ondeviceintelligence.ProcessingSignal;
import android.app.ondeviceintelligence.StreamingProcessingCallback;
import android.app.ondeviceintelligence.TokenInfo;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionRequest;
import android.app.ondeviceintelligence.contentprotection.ContentProtectionResponse;
import android.app.ondeviceintelligence.embedding.EmbeddingRequest;
import android.app.ondeviceintelligence.embedding.EmbeddingResponse;
import android.app.ondeviceintelligence.embedding.EmbeddingVector;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionCallback;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionRequest;
import android.app.ondeviceintelligence.imagedescription.ImageDescriptionResponse;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Looper;
import android.os.OutcomeReceiver;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.PersistableBundle;
import android.os.Process;
import android.service.ondeviceintelligence.OnDeviceSandboxedInferenceService;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.concurrent.futures.CallbackToFutureAdapter;

import com.google.protobuf.nano.MessageNano;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class CtsIsolatedInferenceService extends OnDeviceSandboxedInferenceService {
    static final String TAG = "CtsIsolatedInferenceService";

    // TODO(339594686): replace with API constants
    private static final String REGISTER_MODEL_UPDATE_CALLBACK_BUNDLE_KEY =
            "register_model_update_callback";
    private static final String MODEL_LOADED_BUNDLE_KEY = "model_loaded";
    public static final String INFERENCE_INFO_BUNDLE_KEY = "inference_info";

    private final Executor mAsyncRequestExecutor = Executors.newCachedThreadPool();

    private final Object mConfigLock = new Object();
    private final PersistableBundle mReceivedDeviceConfig = new PersistableBundle();
    private LifecycleListener mLifecycleListener;

    public static TokenInfo constructTokenInfo(int status, PersistableBundle persistableBundle) {
        if (persistableBundle == null) {
            return new TokenInfo(status);
        } else {
            return new TokenInfo(status, persistableBundle);
        }
    }

    public static EmbeddingResponse getSampleEmbeddingResponse() {
        return new EmbeddingResponse(List.of(new EmbeddingVector(new float[]{0.1f, 0.2f, 0.3f},
                new int[]{3})));
    }

    public static EmbeddingResponse getLargeEmbeddingResponse() {
        int numVectors = 100;
        int dim = 5000;
        List<EmbeddingVector> vectors = new ArrayList<>();
        float[] v = new float[dim];
        int[] shape = new int[]{dim};
        Arrays.fill(v, 0.1f);
        for (int i = 0; i < numVectors; i++) {
            vectors.add(new EmbeddingVector(v, shape));
        }
        return new EmbeddingResponse(vectors);
    }

    public static ImageDescriptionResponse getSampleImageDescriptionResponse() {
        return new ImageDescriptionResponse(List.of(
                new ImageDescriptionResponse.ImageDescription("test-description", 0.9f)));
    }

    @NonNull
    @Override
    public Executor getCallbackExecutor() {
        return getMainExecutor();
    }

    @Override
    public void onTokenInfoRequest(int callerUid, @NonNull Feature feature, @NonNull Bundle request,
            @Nullable CancellationSignal cancellationSignal,
            @NonNull OutcomeReceiver<TokenInfo, OnDeviceIntelligenceException> callback) {
        callback.onResult(constructTokenInfo(request.getInt(TOKEN_INFO_COUNT_KEY),
                request.getParcelable(TOKEN_INFO_PARAMS_KEY, PersistableBundle.class)));
    }

    @Override
    public void onTokenInfoRequest(
            int callerUid, @NonNull Feature feature,
            @NonNull Content request,
            @Nullable CancellationSignal cancellationSignal,
            @NonNull OutcomeReceiver<TokenInfo, OnDeviceIntelligenceException> callback) {
        callback.onResult(new TokenInfo(request.getParts().size()));
    }

    @Override
    public void onProcessRequestStreaming(int callerUid, @NonNull Feature feature,
            @NonNull Bundle request,
            int requestType, @Nullable CancellationSignal cancellationSignal,
            @Nullable ProcessingSignal processingSignal,
            @NonNull StreamingProcessingCallback callback) {
        mAsyncRequestExecutor.execute(() -> {
            processRequestStreaming(cancellationSignal, processingSignal, callback);
        });
    }

    private void processRequestStreaming(@Nullable CancellationSignal cancellationSignal,
            @Nullable ProcessingSignal processingSignal,
            @NonNull StreamingProcessingCallback callback) {
        waitForSignalPropagation();
        if (processingSignal != null) {
            processingSignal.setOnProcessingSignalCallback(getCallbackExecutor(),
                    actionParams -> {
                        Log.i(TAG,
                                "Received processing signal which has action Params : "
                                        + actionParams);
                        callback.onPartialResult(new Bundle(actionParams));
                    });
        }
        if (cancellationSignal != null) {
            if (cancellationSignal.isCanceled()) {
                callback.onResult(Bundle.EMPTY);
                return; //already canceled,can exit from here.
            }

            callback.onPartialResult(Bundle.EMPTY);
            cancellationSignal.setOnCancelListener(() -> {
                Log.i(TAG,
                        "Received cancellation signal");
                Bundle bundle = new Bundle();
                bundle.putBoolean(OnDeviceIntelligenceManagerTest.TEST_KEY, true);
                callback.onResult(bundle);
            });
            return;
        }
        callback.onResult(Bundle.EMPTY);
    }

    private static void waitForSignalPropagation() {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void onProcessRequest(int callerUid, @NonNull Feature feature, @Nullable Bundle request,
            int requestType, @Nullable CancellationSignal cancellationSignal,
            @Nullable ProcessingSignal processingSignal,
            @NonNull ProcessingCallback callback) {
        if (!isMainThread()) {
            callback.onError(new OnDeviceIntelligenceException(-1, "Not running on app thread."));
        }
        mAsyncRequestExecutor.execute(() -> {
            processRequest(callerUid, feature, request, requestType, cancellationSignal, callback);
        });
    }

    private void processRequest(int callerUid, @NonNull Feature feature, @Nullable Bundle request,
            int requestType, @Nullable CancellationSignal cancellationSignal,
            @NonNull ProcessingCallback callback) {
        if (requestType
                == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_GET_FILE_FROM_MAP) {
            try {
                Bundle bundle = new Bundle();
                bundle.putString(TEST_KEY, getFileContentFromFdMap(feature).get());
                callback.onResult(bundle);
            } catch (InterruptedException | ExecutionException e) {
                throw new RuntimeException(e);
            }
            return;
        }

        if (requestType
                == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_GET_FILE_FROM_STREAM) {
            Bundle bundle = new Bundle();
            try {
                bundle.putString(TEST_KEY, fetchFileContent());
                callback.onResult(bundle);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return;
        }

        if (requestType
                == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_GET_FILE_FROM_PFD) {
            Bundle bundle = new Bundle();
            try {
                bundle.putString(TEST_KEY,
                        fetchFileContentFromPfd(
                                getFilesDir().getPath() + "/" + TEST_FILE_NAME).get());
                callback.onResult(bundle);
            } catch (IOException | InterruptedException | ExecutionException e) {
                throw new RuntimeException(e);
            }
            return;
        }

        if (requestType
                == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_GET_FILE_FROM_NON_FILES_DIRECTORY) {
            Bundle bundle = new Bundle();
            try {
                bundle.putString(TEST_KEY, fetchFileContentFromPfd(TEST_FILE_NAME).get());
                callback.onResult(bundle);
            } catch (IOException | InterruptedException | ExecutionException e) {
                throw new RuntimeException(e);
            }
            return;
        }

        if (requestType
                == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_FETCH_FEATURE_METADATA) {
            try {
                callback.onResult(getFeatureMetadata(feature).get());
            } catch (InterruptedException | ExecutionException e) {
                throw new RuntimeException(e);
            }
            return;
        }

        if (requestType == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_GET_PACKAGE_NAME) {
            PackageManager mPm = getPackageManager();
            Bundle bundle = new Bundle();
            bundle.putString(TEST_KEY, mPm.getNameForUid(Process.myUid()));
            callback.onResult(bundle);
            return;
        }

        if (requestType == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_GET_CALLER_UID) {
            Bundle bundle = new Bundle();
            bundle.putInt(TEST_KEY, callerUid);
            callback.onResult(bundle);
            return;
        }

        if (requestType
                == BundleValidationTest.REQUEST_TYPE_PROCESS_CUSTOM_PARCELABLE_AS_BYTES) {
            byte[] bytes = request.getByteArray("request");
            Parcel parcel = Parcel.obtain();
            parcel.unmarshall(bytes, 0, bytes.length);
            parcel.setDataPosition(0);
            Log.i(TAG, "Bytes : "
                    + bytes.length);
            SimpleParcelable simpleParcelable = SimpleParcelable.CREATOR.createFromParcel(parcel);
            Bundle bundle = new Bundle();
            bundle.putString(TEST_KEY, simpleParcelable.getMyString());
            callback.onResult(bundle);
            Log.i(TAG, "My Simple Parcelable : " + simpleParcelable.getMyString());
            parcel.recycle();
            return;
        }

        if (requestType
                == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_GET_AUGMENTED_DATA) {
            callback.onDataAugmentRequest(Bundle.EMPTY,
                    callback::onResult);
            return;
        }

        if (requestType
                == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_POPULATE_INFERENCE_INFO_CALLBACK) {
            callback.onInferenceInfo(
                    new InferenceInfo.Builder(1).setStartTimeMillis(2).setEndTimeMillis(
                            3).build());
            callback.onResult(Bundle.EMPTY);
            return;
        }

        if (requestType
                == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_GET_UPDATED_DEVICE_CONFIG) {
            synchronized (mConfigLock) {
                long startTime = System.currentTimeMillis();
                while (!mReceivedDeviceConfig.containsKey("key1")
                        && (System.currentTimeMillis() - startTime < 10000)) {
                    try {
                        mConfigLock.wait(10000 - (System.currentTimeMillis() - startTime));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                Bundle bundle = new Bundle();
                bundle.putParcelable(TEST_KEY, new PersistableBundle(mReceivedDeviceConfig));
                mReceivedDeviceConfig.clear();
                callback.onResult(bundle);
            }
            Log.e(TAG, "Sent DeviceConfig Update to caller.");
            return;
        }

        if (requestType == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_TRIGGER_MODEL_LOAD) {
            if (mLifecycleListener != null) {
                mAsyncRequestExecutor.execute(() -> {
                    mLifecycleListener.onLifecycleEvent(
                            LifecycleListener.LIFECYCLE_EVENT_MODEL_LOADED, feature);
                    callback.onResult(Bundle.EMPTY);
                });
                Log.d(TAG, "Invoking onModelLoaded from isolated service.");
            } else {
                Log.i(TAG, "Model listener is not registered.");
            }
            return;
        }

        if (requestType == OnDeviceIntelligenceManagerTest.REQUEST_TYPE_TRIGGER_MODEL_UNLOAD) {
            if (mLifecycleListener != null) {
                mAsyncRequestExecutor.execute(() -> {
                    mLifecycleListener.onLifecycleEvent(
                            LifecycleListener.LIFECYCLE_EVENT_MODEL_UNLOADED, feature);

                    callback.onResult(Bundle.EMPTY);
                });
                Log.d(TAG, "Invoking onModelUnloaded from isolated service.");
            } else {
                Log.i(TAG, "Model listener is not registered.");
            }
            return;
        }

        if (request.containsKey(EXCEPTION_STATUS_CODE_KEY)) {
            populateExceptionInCallback(request, callback);
            return;
        }

        if (cancellationSignal != null) {
            waitForSignalPropagation();
            cancellationSignal.setOnCancelListener(() -> {
                Bundle bundle = new Bundle();
                bundle.putBoolean(OnDeviceIntelligenceManagerTest.TEST_KEY, true);
                callback.onResult(bundle);
                Log.i(TAG,
                        "Received cancellation signal");
            });
        } else {
            Log.i(TAG,
                    "Received NULL cancellation signal.");
            callback.onResult(request);
        }
    }

    private void populateExceptionInCallback(Bundle request, ProcessingCallback callback) {
        callback.onError(constructException(request));
    }

    @Override
    public void onUpdateProcessingState(@NonNull Bundle processingState,
            @NonNull OutcomeReceiver<PersistableBundle, OnDeviceIntelligenceException> callback) {
        mAsyncRequestExecutor.execute(() -> updateProcessingState(processingState, callback));
    }

    private void updateProcessingState(@NonNull Bundle processingState,
            @NonNull OutcomeReceiver<PersistableBundle, OnDeviceIntelligenceException> callback) {
        Log.i(TAG, "onUpdateProcessingState invoked.");
        if (processingState.containsKey(REGISTER_MODEL_UPDATE_CALLBACK_BUNDLE_KEY)) {
            Log.i(TAG, "ModelUpdate callback received.");
            PersistableBundle resultBundle = new PersistableBundle();
            resultBundle.putBoolean(MODEL_LOADED_BUNDLE_KEY, true);
            callback.onResult(resultBundle);
            return;
        }

        if (processingState.containsKey(
                OnDeviceSandboxedInferenceService.KEY_DEVICE_CONFIG_UPDATE)) {
            Log.e(TAG, "DeviceConfig Update callback received.");
            PersistableBundle update = processingState.getParcelable(
                    OnDeviceSandboxedInferenceService.KEY_DEVICE_CONFIG_UPDATE,
                    PersistableBundle.class);

            if (update != null) {
                synchronized (mConfigLock) {
                    mReceivedDeviceConfig.putAll(update);
                    // Wake up the waiting thread whenever there is a config update.
                    mConfigLock.notifyAll();
                }
            }

            PersistableBundle resultBundle = new PersistableBundle();
            resultBundle.putBoolean("deviceConfig", true);
            callback.onResult(resultBundle);
            return;
        }

        callback.onResult(PersistableBundle.EMPTY);
    }

    @Override
    public void onRegisterInferenceServiceLifecycleListener(@NonNull LifecycleListener listener) {
        Log.i(TAG, "Lifecycle listener registered.");
        mLifecycleListener = listener;
    }

    @Override
    public void onGenerateEmbeddings(
            int callerUid,
            @NonNull Feature feature,
            @NonNull EmbeddingRequest request,
            @Nullable CancellationSignal cancellationSignal,
            @NonNull OutcomeReceiver<EmbeddingResponse, OnDeviceIntelligenceException> callback) {
        Log.i(TAG, "onGenerateEmbeddings called");
        if (request.getContent() != null && !request.getContent().isEmpty()) {
            Content content = request.getContent().get(0);
            if (content.getParts() != null && !content.getParts().isEmpty()) {
                Part part = content.getParts().get(0);
                if (part.getText() != null && part.getText().startsWith("GenerateLargeResponse")) {
                    callback.onResult(getLargeEmbeddingResponse());
                    return;
                }
            }
        }
        callback.onResult(getSampleEmbeddingResponse());
    }

    @Override
    public void onGenerateImageDescription(
            int callerUid,
            @NonNull Feature feature,
            @NonNull ImageDescriptionRequest request,
            @Nullable CancellationSignal cancellationSignal,
            @NonNull ImageDescriptionCallback callback) {
        callback.onResult(getSampleImageDescriptionResponse());
    }

    @Override
    public void onScanContent(
            int callerUid,
            @NonNull Feature feature,
            @NonNull ContentProtectionRequest request,
            @Nullable CancellationSignal cancellationSignal,
            @NonNull
                    OutcomeReceiver<ContentProtectionResponse, OnDeviceIntelligenceException>
                            callback) {
        Log.i(TAG, "onScanContent called");

        if (cancellationSignal != null) {
            if (cancellationSignal.isCanceled()) {
                callback.onError(
                        new OnDeviceIntelligenceException(
                                OnDeviceIntelligenceException.PROCESSING_ERROR_CANCELLED,
                                "Cancelled"));
                return;
            }
            cancellationSignal.setOnCancelListener(
                    () -> {
                        Log.i(TAG, "onScanContent: Received cancellation signal");
                    });
        }

        Content content = request.getContent();
        boolean isSensitive = false;

        if (content != null && !content.getParts().isEmpty()) {
            for (Part part : content.getParts()) {
                if (part.getText() != null && part.getText().contains("sensitive")) {
                    isSensitive = true;
                    break;
                }
            }
        }

        ContentProtectionResponse response =
                isSensitive
                        ? ContentProtectionResponse.createSensitive(
                                ContentProtectionResponse.FLAG_CATEGORY_HEALTH)
                        : ContentProtectionResponse.createInsensitive();

        callback.onResult(response);
    }

    private Future<String> getFileContentFromFdMap(@NonNull Feature feature) {
        return CallbackToFutureAdapter.getFuture(
                completer -> {
                    fetchFeatureFileDescriptorMap(feature, getMainExecutor(),
                            fileMap -> {
                                Log.w(TAG,
                                        "Got Map of Length : " + fileMap.size() + " and has keys "
                                                + fileMap.keySet());

                                try (ParcelFileDescriptor pfd = fileMap.get(
                                        OnDeviceIntelligenceManagerTest.TEST_FILE_NAME);
                                     InputStreamReader isr = new InputStreamReader(
                                             new FileInputStream(pfd.getFileDescriptor()));
                                     BufferedReader br = new BufferedReader(isr)) {
                                    String line;
                                    String result = "";
                                    while ((line = br.readLine()) != null) {
                                        Log.w(TAG, line);
                                        result = result.concat(line);
                                    }
                                    completer.set(result);
                                } catch (IOException e) {
                                    completer.setException(e);
                                }
                            });
                    // Used only for debugging.
                    return "Fetch file contents from map";
                });
    }

    private Future<Bundle> getFeatureMetadata(@NonNull Feature feature) {
        return CallbackToFutureAdapter.getFuture(
                completer -> {
                    fetchFeatureMetadata(feature, getMainExecutor(),
                            bundle -> {
                                completer.set(bundle);
                            });
                    // Used only for debugging.
                    return "Fetch feature metadata";
                });
    }

    private String fetchFileContent() throws IOException {
        FileInputStream fileInputStream = openFileInput(TEST_FILE_NAME);
        String result = "";
        try (InputStreamReader isr = new InputStreamReader(fileInputStream);
             BufferedReader br = new BufferedReader(isr)) {
            String line;
            while ((line = br.readLine()) != null) {
                Log.w(TAG, line);
                result = result.concat(line);
            }
            return result;
        } catch (IOException e) {
            throw e;
        }
    }

    private Future<String> fetchFileContentFromPfd(String filePath) throws IOException {
        return CallbackToFutureAdapter.getFuture(
                completer -> {
                    getReadOnlyFileDescriptor(filePath, getMainExecutor(),
                            pfd -> {
                                try (InputStreamReader isr = new InputStreamReader(
                                        new FileInputStream(pfd.getFileDescriptor()));
                                     BufferedReader br = new BufferedReader(isr)) {
                                    String line;
                                    String result = "";
                                    while ((line = br.readLine()) != null) {
                                        Log.w(TAG, line);
                                        result = result.concat(line);
                                    }
                                    completer.set(result);
                                } catch (IOException e) {
                                    completer.setException(e);
                                }
                            });
                    // Used only for debugging.
                    return "Fetch file contents from map";
                });
    }

    public static OnDeviceIntelligenceException constructException(Bundle bundle) {
        boolean hasStatusCode = bundle.containsKey(EXCEPTION_STATUS_CODE_KEY);
        boolean hasMessage = bundle.containsKey(EXCEPTION_MESSAGE_KEY);

        if (hasStatusCode && bundle.size() == 1) {
            return new OnDeviceIntelligenceException(bundle.getInt(EXCEPTION_STATUS_CODE_KEY));
        }

        if (bundle.size() == 2) {
            if (hasStatusCode && hasMessage) {
                return new OnDeviceIntelligenceException(bundle.getInt(EXCEPTION_STATUS_CODE_KEY),
                        bundle.getString(EXCEPTION_MESSAGE_KEY));
            } else {
                return new OnDeviceIntelligenceException(bundle.getInt(EXCEPTION_STATUS_CODE_KEY),
                        bundle.getParcelable(EXCEPTION_PARAMS_KEY, PersistableBundle.class));
            }
        }

        return new OnDeviceIntelligenceException(bundle.getInt(EXCEPTION_STATUS_CODE_KEY),
                bundle.getString(EXCEPTION_MESSAGE_KEY),
                bundle.getParcelable(EXCEPTION_PARAMS_KEY, PersistableBundle.class));
    }

    private static boolean isMainThread() {
        return Looper.myLooper() == Looper.getMainLooper();
    }

    private byte[] getInferenceInfoBytes(int uid, long startTime, long endTime) {
        android.ondeviceintelligence.cts.nano.InferenceInfo inferenceInfo =
                new android.ondeviceintelligence.cts.nano.InferenceInfo();
        inferenceInfo.uid = uid;
        inferenceInfo.startTimeMs = startTime;
        inferenceInfo.endTimeMs = endTime;
        return MessageNano.toByteArray(inferenceInfo);
    }

    @Override
    public void onGetLatestInferenceInfo(
            int callerUid,
            long startTimeEpochMillis,
            @NonNull OutcomeReceiver<List<InferenceInfo>, OnDeviceIntelligenceException> callback) {
        List<InferenceInfo> list = new ArrayList<>();
        list.add(new InferenceInfo.Builder(1)
                .setStartTimeMillis(startTimeEpochMillis + 100)
                .setEndTimeMillis(startTimeEpochMillis + 200)
                .build());
        callback.onResult(list);
    }
}

