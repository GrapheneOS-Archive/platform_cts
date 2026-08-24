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

package android.virtualdevice.cts.defaultcameraaccesstestbase;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assume.assumeNotNull;

import android.app.Activity;
import android.companion.virtual.VirtualDeviceManager.VirtualDevice;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.ImageReader;
import android.os.ConditionVariable;
import android.util.Size;
import android.virtualdevice.cts.common.VirtualDeviceRule;

import androidx.annotation.NonNull;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Rule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

public abstract class DefaultCameraAccessTestBase {

    private static final long TIMEOUT_MILLIS = TimeUnit.SECONDS.toMillis(10);
    private static final int NO_ERROR = 0;

    @Rule
    public VirtualDeviceRule virtualDeviceRule = VirtualDeviceRule.createDefault();

    protected void verifyCameraAccessAllowed(VirtualDevice virtualDevice) throws Exception {
        Activity activity = setupWithVirtualDevice(virtualDevice);
        String[] cameras = getCameraIds();
        for (String cameraId : cameras) {
            assertThat(
                            accessCameraFromActivity(
                                    activity, cameraId, /* expectAccessAllowed= */ true))
                    .isEqualTo(NO_ERROR);
        }
    }

    protected void verifyCameraAccessBlocked(VirtualDevice virtualDevice) throws Exception {
        Activity activity = setupWithVirtualDevice(virtualDevice);
        String[] cameras = getCameraIds();
        for (String cameraId : cameras) {
            assertThat(
                            accessCameraFromActivity(
                                    activity, cameraId, /* expectAccessAllowed= */ false))
                    .isGreaterThan(NO_ERROR);
        }
    }

    private Activity setupWithVirtualDevice(VirtualDevice virtualDevice) {
        VirtualDisplay virtualDisplay = virtualDeviceRule.createManagedVirtualDisplayWithFlags(
                virtualDevice,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
        return virtualDeviceRule.startActivityOnDisplaySync(virtualDisplay, Activity.class);
    }

    private String[] getCameraIds() throws Exception {
        CameraManager manager = getApplicationContext().getSystemService(CameraManager.class);
        String[] cameras = manager.getCameraIdList();
        assumeNotNull((Object) cameras);
        return cameras;
    }

    private int accessCameraFromActivity(
            Activity activity, String cameraId, boolean expectAccessAllowed) {
        ConditionVariable cond = new ConditionVariable();
        final CameraManager cameraManager = activity.getSystemService(CameraManager.class);

        final int selectedFormat;
        final Size selectedSize;
        try {
            StreamConfigurationMap map =
                    cameraManager
                            .getCameraCharacteristics(cameraId)
                            .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null || map.getOutputFormats().length == 0) {
                return CameraDevice.StateCallback.ERROR_CAMERA_DEVICE;
            }
            selectedFormat = map.getOutputFormats()[0];
            selectedSize = map.getOutputSizes(selectedFormat)[0];
        } catch (CameraAccessException e) {
            return e.getReason();
        }

        final int[] cameraError = {NO_ERROR};
        final List<CameraDevice> cameraDevices = new ArrayList<>();
        final List<ImageReader> imageReaders = new ArrayList<>();

        final CameraDevice.StateCallback cameraCallback =
                new CameraDevice.StateCallback() {
                    @Override
                    public void onOpened(@NonNull CameraDevice cameraDevice) {
                        cameraDevices.add(cameraDevice);
                        final ImageReader imageReader =
                                ImageReader.newInstance(
                                        selectedSize.getWidth(),
                                        selectedSize.getHeight(),
                                        selectedFormat,
                                        1);
                        imageReaders.add(imageReader);
                        try {
                            cameraDevice.createCaptureSession(
                                    Collections.singletonList(imageReader.getSurface()),
                                    new CameraCaptureSession.StateCallback() {
                                        @Override
                                        public void onConfigured(
                                                @NonNull CameraCaptureSession session) {
                                            if (expectAccessAllowed) {
                                                cond.open();
                                            }
                                        }

                                        @Override
                                        public void onConfigureFailed(
                                                @NonNull CameraCaptureSession session) {
                                            cameraError[0] =
                                                    CameraDevice.StateCallback.ERROR_CAMERA_DEVICE;
                                            cond.open();
                                        }
                                    },
                                    null);
                        } catch (CameraAccessException e) {
                            cameraError[0] = e.getReason();
                            cond.open();
                        } catch (IllegalStateException e) {
                            cameraError[0] = CameraDevice.StateCallback.ERROR_CAMERA_DEVICE;
                            cond.open();
                        }
                    }

                    @Override
                    public void onDisconnected(@NonNull CameraDevice cameraDevice) {
                        cameraError[0] = CameraDevice.StateCallback.ERROR_CAMERA_DISABLED;
                        cond.open();
                    }

                    @Override
                    public void onError(@NonNull CameraDevice cameraDevice, int error) {
                        cameraError[0] = error;
                        cond.open();
                    }
                };

        InstrumentationRegistry.getInstrumentation()
                .runOnMainSync(
                        () -> {
                            try {
                                cameraManager.openCamera(cameraId, cameraCallback, null);
                            } catch (CameraAccessException e) {
                                cameraError[0] = e.getReason();
                                cond.open();
                            } catch (IllegalStateException e) {
                                cameraError[0] = CameraDevice.StateCallback.ERROR_CAMERA_DEVICE;
                                cond.open();
                            }
                        });
        boolean signalled = cond.block(TIMEOUT_MILLIS);
        for (CameraDevice device : cameraDevices) {
            device.close();
        }
        for (ImageReader imageReader : imageReaders) {
            imageReader.close();
        }
        assertThat(signalled).isTrue();
        return cameraError[0];
    }
}
