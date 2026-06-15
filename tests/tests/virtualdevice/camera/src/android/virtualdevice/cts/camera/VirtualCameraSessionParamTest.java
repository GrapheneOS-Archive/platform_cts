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

package android.virtualdevice.cts.camera;

import static android.Manifest.permission.GRANT_RUNTIME_PERMISSIONS;
import static android.companion.virtual.VirtualDeviceParams.DEVICE_POLICY_CUSTOM;
import static android.companion.virtual.VirtualDeviceParams.POLICY_TYPE_CAMERA;
import static android.graphics.ImageFormat.YUV_420_888;
import static android.virtualdevice.cts.camera.util.VirtualCameraCaptureHelper.CAMERA_HEIGHT;
import static android.virtualdevice.cts.camera.util.VirtualCameraCaptureHelper.CAMERA_WIDTH;
import static android.virtualdevice.cts.camera.util.VirtualCameraUtils.grantCameraPermission;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.companion.virtual.VirtualDeviceManager;
import android.companion.virtual.VirtualDeviceParams;
import android.companion.virtual.camera.VirtualCameraSessionConfig;
import android.companion.virtualdevice.flags.Flags;
import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.ImageReader;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.virtualdevice.cts.camera.util.VirtualCameraCaptureHelper;
import android.virtualdevice.cts.common.VirtualDeviceRule;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockitoAnnotations;

import java.util.Arrays;
import java.util.List;

@AppModeFull(reason = "VirtualDeviceManager cannot be accessed by instant apps")
@RunWith(AndroidJUnit4.class)
public class VirtualCameraSessionParamTest {

    private static final String CUSTOM_BLOB_TAG_NAME =
            "com.android.virtualcamera.custom_configuration_blob";
    private static final CaptureRequest.Key<byte[]> CUSTOM_BLOB_KEY =
            new CaptureRequest.Key<>(CUSTOM_BLOB_TAG_NAME, byte[].class);

    private final VirtualCameraCaptureHelper mCaptureHelper = new VirtualCameraCaptureHelper();

    @Rule
    public VirtualDeviceRule mRule =
            VirtualDeviceRule.withAdditionalPermissions(GRANT_RUNTIME_PERMISSIONS);

    private AutoCloseable mMockitoSession;
    private VirtualDeviceManager.VirtualDevice mVirtualDevice;
    private Context mVirtualDeviceContext;

    @Before
    public void setUp() {
        mMockitoSession = MockitoAnnotations.openMocks(this);
        mVirtualDevice =
                mRule.createManagedVirtualDevice(
                        new VirtualDeviceParams.Builder()
                                .setDevicePolicy(POLICY_TYPE_CAMERA, DEVICE_POLICY_CUSTOM)
                                .build());
        mVirtualDeviceContext =
                getApplicationContext().createDeviceContext(mVirtualDevice.getDeviceId());
        mCaptureHelper.setUp(mVirtualDevice, mVirtualDeviceContext);
        grantCameraPermission(mVirtualDevice.getDeviceId());
    }

    @After
    public void tearDown() throws Exception {
        mCaptureHelper.tearDown();
        if (mMockitoSession != null) {
            mMockitoSession.close();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIRTUAL_CAMERA_CUSTOM_SESSION_PARAMS)
    public void characteristics_containsCustomVendorTag_whenFlagEnabled() throws Exception {
        mCaptureHelper.createVirtualCamera();
        CameraDevice cameraDevice = mCaptureHelper.getOrOpenCameraDevice();
        CameraManager cameraManager = mVirtualDeviceContext.getSystemService(CameraManager.class);
        CameraCharacteristics characteristics =
                cameraManager.getCameraCharacteristics(cameraDevice.getId());

        List<CaptureRequest.Key<?>> sessionKeys = characteristics.getAvailableSessionKeys();
        assertThat(sessionKeys).isNotNull();
        List<String> keyNames = sessionKeys.stream().map(CaptureRequest.Key::getName).toList();
        assertThat(keyNames).contains(CUSTOM_BLOB_TAG_NAME);
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_VIRTUAL_CAMERA_CUSTOM_SESSION_PARAMS)
    public void characteristics_doesNotContainCustomVendorTag_whenFlagDisabled() throws Exception {
        mCaptureHelper.createVirtualCamera();
        CameraDevice cameraDevice = mCaptureHelper.getOrOpenCameraDevice();
        CameraManager cameraManager = mVirtualDeviceContext.getSystemService(CameraManager.class);
        CameraCharacteristics characteristics =
                cameraManager.getCameraCharacteristics(cameraDevice.getId());

        List<CaptureRequest.Key<?>> sessionKeys = characteristics.getAvailableSessionKeys();
        if (sessionKeys != null) {
            List<String> keyNames = sessionKeys.stream().map(CaptureRequest.Key::getName).toList();
            assertThat(keyNames).doesNotContain(CUSTOM_BLOB_TAG_NAME);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIRTUAL_CAMERA_CUSTOM_SESSION_PARAMS)
    public void virtualCamera_sessionParameters_customBlob_propagatedToCallback() throws Exception {
        mCaptureHelper.createVirtualCamera();

        try (ImageReader reader =
                ImageReader.newInstance(CAMERA_WIDTH, CAMERA_HEIGHT, YUV_420_888, 2)) {
            CameraDevice cameraDevice = mCaptureHelper.getOrOpenCameraDevice();
            CaptureRequest.Builder sessionParamsBuilder =
                    cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);

            byte[] expectedBlob = new byte[] {1, 2, 3, 4, 5, 42, (byte) 255};
            sessionParamsBuilder.set(CUSTOM_BLOB_KEY, expectedBlob);

            mCaptureHelper.createCaptureSession(List.of(reader), sessionParamsBuilder.build());

            VirtualCameraSessionConfig configuredSession =
                    mCaptureHelper.getVirtualCameraCallback().getConfiguredSession();

            CaptureRequest receivedSessionParams = configuredSession.getSessionParameters();
            assertThat(receivedSessionParams).isNotNull();

            byte[] receivedBlob = receivedSessionParams.get(CUSTOM_BLOB_KEY);
            assertThat(receivedBlob).isNotNull();
            assertThat(receivedBlob).isEqualTo(expectedBlob);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIRTUAL_CAMERA_CUSTOM_SESSION_PARAMS)
    public void virtualCamera_sessionParameters_emptyBlob_propagatedToCallback() throws Exception {
        mCaptureHelper.createVirtualCamera();

        try (ImageReader reader =
                ImageReader.newInstance(CAMERA_WIDTH, CAMERA_HEIGHT, YUV_420_888, 2)) {
            CameraDevice cameraDevice = mCaptureHelper.getOrOpenCameraDevice();
            CaptureRequest.Builder sessionParamsBuilder =
                    cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);

            byte[] expectedBlob = new byte[0];
            sessionParamsBuilder.set(CUSTOM_BLOB_KEY, expectedBlob);

            mCaptureHelper.createCaptureSession(List.of(reader), sessionParamsBuilder.build());

            VirtualCameraSessionConfig configuredSession =
                    mCaptureHelper.getVirtualCameraCallback().getConfiguredSession();

            CaptureRequest receivedSessionParams = configuredSession.getSessionParameters();
            assertThat(receivedSessionParams).isNotNull();

            byte[] receivedBlob = receivedSessionParams.get(CUSTOM_BLOB_KEY);
            // An empty byte array (length 0) is treated as unset/absent by the CameraMetadata
            // framework and returns null when retrieved.
            assertThat(receivedBlob).isNull();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIRTUAL_CAMERA_CUSTOM_SESSION_PARAMS)
    public void virtualCamera_sessionParameters_largeBlob_propagatedToCallback() throws Exception {
        mCaptureHelper.createVirtualCamera();

        try (ImageReader reader =
                ImageReader.newInstance(CAMERA_WIDTH, CAMERA_HEIGHT, YUV_420_888, 2)) {
            CameraDevice cameraDevice = mCaptureHelper.getOrOpenCameraDevice();
            CaptureRequest.Builder sessionParamsBuilder =
                    cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);

            // Create a 4KB blob representative of complex XR configuration protobuf payloads
            byte[] expectedBlob = new byte[4 * 1024];
            Arrays.fill(expectedBlob, (byte) 123);
            expectedBlob[0] = (byte) 42;
            expectedBlob[expectedBlob.length - 1] = (byte) 99;

            sessionParamsBuilder.set(CUSTOM_BLOB_KEY, expectedBlob);

            mCaptureHelper.createCaptureSession(List.of(reader), sessionParamsBuilder.build());

            VirtualCameraSessionConfig configuredSession =
                    mCaptureHelper.getVirtualCameraCallback().getConfiguredSession();

            CaptureRequest receivedSessionParams = configuredSession.getSessionParameters();
            assertThat(receivedSessionParams).isNotNull();

            byte[] receivedBlob = receivedSessionParams.get(CUSTOM_BLOB_KEY);
            assertThat(receivedBlob).isNotNull();
            assertThat(receivedBlob).isEqualTo(expectedBlob);
        }
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_VIRTUAL_CAMERA_CUSTOM_SESSION_PARAMS)
    public void virtualCamera_sessionParameters_withFlagDisabled_throwsExceptionOnSet()
            throws Exception {
        mCaptureHelper.createVirtualCamera();

        CameraDevice cameraDevice = mCaptureHelper.getOrOpenCameraDevice();
        CaptureRequest.Builder sessionParamsBuilder =
                cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);

        byte[] expectedBlob = new byte[] {1, 2, 3, 4};
        assertThrows(
                IllegalArgumentException.class,
                () -> sessionParamsBuilder.set(CUSTOM_BLOB_KEY, expectedBlob));
    }
}
