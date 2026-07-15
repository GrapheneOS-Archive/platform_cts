/*
 * Copyright 2024 The Android Open Source Project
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
import static android.graphics.ImageFormat.JPEG;
import static android.graphics.ImageFormat.YUV_420_888;
import static android.hardware.camera2.CameraMetadata.INFO_DEVICE_TYPE_EXTERNAL;
import static android.hardware.camera2.CameraMetadata.LENS_FACING_BACK;
import static android.hardware.camera2.CameraMetadata.LENS_FACING_EXTERNAL;
import static android.hardware.camera2.CameraMetadata.LENS_FACING_FRONT;
import static android.virtualdevice.cts.camera.util.ImageSubject.assertThat;
import static android.virtualdevice.cts.camera.util.VirtualCameraCaptureHelper.TIMEOUT_MILLIS;
import static android.virtualdevice.cts.camera.util.VirtualCameraCaptureHelper.createBuilderWithDefaults;
import static android.virtualdevice.cts.camera.util.VirtualCameraUtils.jpegImageToBitmap;
import static android.virtualdevice.cts.camera.util.VirtualCameraUtils.loadBitmapFromRaw;
import static android.virtualdevice.cts.camera.util.VirtualCameraUtils.paintSurface;
import static android.virtualdevice.cts.camera.util.VirtualCameraUtils.toFormat;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;

import static com.android.internal.camera.flags.Flags.FLAG_CAMERA_DEVICE_TYPE_API;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeFalse;

import android.companion.virtual.VirtualDeviceManager.VirtualDevice;
import android.companion.virtual.VirtualDeviceParams;
import android.companion.virtual.camera.VirtualCameraCallback;
import android.companion.virtual.camera.VirtualCameraConfig;
import android.companion.virtual.camera.VirtualCameraSessionConfig;
import android.companion.virtualdevice.flags.Flags;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.SessionConfiguration;
import android.media.Image;
import android.media.ImageReader;
import android.media.ImageWriter;
import android.os.Build;
import android.os.Trace;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.util.Log;
import android.util.Size;
import android.view.Surface;
import android.virtualdevice.cts.camera.util.DefaultVirtualCameraCallback;
import android.virtualdevice.cts.camera.util.ImageSubject;
import android.virtualdevice.cts.camera.util.VirtualCameraCaptureHelper;
import android.virtualdevice.cts.camera.util.VirtualCameraCaptureHelper.CaptureConfiguration;
import android.virtualdevice.cts.camera.util.VirtualCameraUtils;
import android.virtualdevice.cts.common.VirtualDeviceRule;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.android.compatibility.common.util.PollingCheck;

import com.google.common.collect.Range;

import junitparams.JUnitParamsRunner;
import junitparams.Parameters;
import junitparams.naming.TestCaseName;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.ObjLongConsumer;

@AppModeFull(reason = "VirtualDeviceManager cannot be accessed by instant apps")
@RunWith(JUnitParamsRunner.class)
public class VirtualCameraCaptureTest {
    private static final boolean IS_EMULATOR =
            Build.IS_EMULATOR
                    || Build.BOARD.contains("cutf")
                    || Build.HARDWARE.contains("cutf_cvm");

    private static final int SECOND_TO_NANOS = 1_000_000_000;
    private static final int MILLISECOND_TO_NANOS = 1_000_000;
    private static final long TIMEOUT_MS = 15_000L;
    private static final Duration CAPTURE_PERIOD = Duration.ofMillis(100);

    private final VirtualCameraCaptureHelper mCaptureHelper = new VirtualCameraCaptureHelper();
    private VirtualDevice mVirtualDevice;

    @Rule
    public VirtualDeviceRule mRule =
            VirtualDeviceRule.withAdditionalPermissions(GRANT_RUNTIME_PERMISSIONS);

    @Before
    public void setUp() {
        mVirtualDevice =
                mRule.createManagedVirtualDevice(
                        new VirtualDeviceParams.Builder()
                                .setDevicePolicy(POLICY_TYPE_CAMERA, DEVICE_POLICY_CUSTOM)
                                .build());
        Context virtualDeviceContext =
                getApplicationContext().createDeviceContext(mVirtualDevice.getDeviceId());
        mCaptureHelper.setUp(mVirtualDevice, virtualDeviceContext);
        VirtualCameraUtils.grantCameraPermission(mVirtualDevice.getDeviceId());
    }

    @After
    public void tearDown() {
        mCaptureHelper.tearDown();
    }

    @Test
    public void captureImage_inputBufferDoesNotBlock() {
        mCaptureHelper.createVirtualCamera();
        CaptureConfiguration captureConfiguration =
                new CaptureConfiguration()
                        .addOutputFormat(YUV_420_888)
                        .setInputSurfaceConsumer(
                                (Surface surface) -> {
                                    // Submit 100 RED-colored buffers to virtual camera input
                                    // surface.
                                    // This should not block, the buffers should be consumed
                                    // immediately
                                    // although there are no incoming capture requests.
                                    for (int i = 0; i < 100; i++) {
                                        paintSurface(surface, Color.RED);
                                    }
                                    // Submit green buffer, expect this one will be visible.
                                    paintSurface(surface, Color.GREEN);
                                });
        Image image = mCaptureHelper.captureImage(captureConfiguration);
        assertThat(image.getFormat()).isEqualTo(YUV_420_888);
        assertThat(image.getWidth()).isEqualTo(VirtualCameraCaptureHelper.CAMERA_WIDTH);
        assertThat(image.getHeight()).isEqualTo(VirtualCameraCaptureHelper.CAMERA_HEIGHT);
        assertThat(image).hasOnlyColor(Color.GREEN);
    }

    @Parameters(method = "getOutputPixelFormats")
    @TestCaseName("{method}_{params}")
    @Test
    public void captureImage_withInput_succeeds(String format) {
        int outputPixelFormat = toFormat(format);

        mCaptureHelper.createVirtualCamera();
        CaptureConfiguration captureConfiguration =
                new CaptureConfiguration()
                        .addOutputFormat(outputPixelFormat)
                        .setInputSurfaceConsumer(VirtualCameraUtils::paintSurfaceRed);
        Image image = mCaptureHelper.captureImage(captureConfiguration);
        assertThat(image.getFormat()).isEqualTo(outputPixelFormat);
        assertThat(image.getWidth()).isEqualTo(VirtualCameraCaptureHelper.CAMERA_WIDTH);
        assertThat(image.getHeight()).isEqualTo(VirtualCameraCaptureHelper.CAMERA_HEIGHT);
        assertThat(image).hasOnlyColor(Color.RED);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_CAMERA_DEVICE_TYPE_API)
    public void captureImage_withCustomCharacteristics_hasCorrectDeviceTypeInResult()
            throws Exception {
        CameraCharacteristics characteristics =
                new CameraCharacteristics.Builder(
                                VirtualCameraConfig.DEFAULT_VIRTUAL_CAMERA_CHARACTERISTICS)
                        .set(CameraCharacteristics.LENS_FACING, CameraMetadata.LENS_FACING_BACK)
                        .set(
                                CameraCharacteristics.INFO_DEVICE_TYPE,
                                CameraMetadata.INFO_DEVICE_TYPE_VIRTUAL)
                        .build();

        VirtualCameraConfig.Builder builder =
                createBuilderWithDefaults("CustomCharCamera")
                        .setCameraCharacteristics(characteristics)
                        .setPerFrameCameraMetadataEnabled(true);

        final AtomicReference<ObjLongConsumer<CaptureResult>> consumerRef = new AtomicReference<>();

        VirtualCameraCallback callback =
                new DefaultVirtualCameraCallback() {
                    @Override
                    public void onConfigureSession(
                            VirtualCameraSessionConfig config,
                            ObjLongConsumer<CaptureResult> consumer) {
                        consumerRef.set(consumer);
                        super.onConfigureSession(config, consumer);
                    }
                };

        mCaptureHelper.createVirtualCamera(builder, callback);

        CaptureConfiguration captureConfiguration =
                new CaptureConfiguration()
                        .addOutputFormat(YUV_420_888)
                        .setPerFrameCameraMetadataEnabled(true)
                        .setInputSurfaceConsumer(
                                surface -> {
                                    ImageWriter writer =
                                            ImageWriter.newInstance(surface, 1, YUV_420_888);
                                    Image image = writer.dequeueInputImage();
                                    long timestamp = 1000L;
                                    image.setTimestamp(timestamp);
                                    writer.queueInputImage(image);
                                    writer.close();

                                    ObjLongConsumer<CaptureResult> consumer = consumerRef.get();
                                    if (consumer != null) {
                                        CaptureResult result =
                                                new CaptureResult.Builder()
                                                        .set(
                                                                CaptureResult.INFO_DEVICE_TYPE,
                                                                CameraMetadata
                                                                        .INFO_DEVICE_TYPE_VIRTUAL)
                                                        .build();
                                        consumer.accept(result, timestamp);
                                    }
                                });

        mCaptureHelper.captureImage(captureConfiguration);

        TotalCaptureResult result = mCaptureHelper.getLastResult();
        Integer deviceType = result.get(CaptureResult.INFO_DEVICE_TYPE);
        assertThat(deviceType).isEqualTo(CameraMetadata.INFO_DEVICE_TYPE_VIRTUAL);

        Context vdContext =
                getApplicationContext().createDeviceContext(mVirtualDevice.getDeviceId());
        CameraManager cameraManager = vdContext.getSystemService(CameraManager.class);
        CameraCharacteristics readCharacteristics =
                cameraManager.getCameraCharacteristics(VirtualCameraUtils.BACK_CAMERA_ID);
        Integer charDeviceType = readCharacteristics.get(CameraCharacteristics.INFO_DEVICE_TYPE);
        assertThat(charDeviceType).isEqualTo(CameraMetadata.INFO_DEVICE_TYPE_VIRTUAL);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_CAMERA_DEVICE_TYPE_API)
    public void captureImage_hasCorrectDeviceTypeInResult() {
        mCaptureHelper.createVirtualCamera();
        CaptureConfiguration captureConfiguration =
                new CaptureConfiguration()
                        .addOutputFormat(YUV_420_888)
                        .setInputSurfaceConsumer(VirtualCameraUtils::paintSurfaceRed);
        mCaptureHelper.captureImage(captureConfiguration);

        TotalCaptureResult result = mCaptureHelper.getLastResult();
        Integer deviceType = result.get(CaptureResult.INFO_DEVICE_TYPE);
        assertThat(deviceType).isEqualTo(INFO_DEVICE_TYPE_EXTERNAL);
    }

    @Parameters(method = "getOutputPixelFormats")
    @TestCaseName("{method}_{params}")
    @Test
    public void captureImage_withoutInput_fails(String format) {
        int outputPixelFormat = toFormat(format);
        mCaptureHelper.createVirtualCamera();

        // Take a fist image, but don't write anything on the input surface.
        // We should have a failed capture after the time expires.
        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(outputPixelFormat)
                        .setVerifyCaptureComplete(false)
                        .setFailOnCaptureError(false);

        Image image = mCaptureHelper.captureImage(config);
        mCaptureHelper.verifyCaptureFailed();
        assertThat(mCaptureHelper.getCaptureFailures()).hasSize(1);
        ImageSubject.assertThat(image).isNull();
    }

    @Test
    public void capture_withZeroOutput_doesNotTriggerOnStreamConfigured() throws Exception {
        mCaptureHelper.createVirtualCamera();

        CameraDevice cameraDevice = mCaptureHelper.getOrOpenCameraDevice();
        cameraDevice.createCaptureSession(
                new SessionConfiguration(
                        SessionConfiguration.SESSION_REGULAR,
                        Collections.emptyList(),
                        ApplicationProvider.getApplicationContext().getMainExecutor(),
                        new CameraCaptureSession.StateCallback() {
                            @Override
                            public void onConfigured(@NonNull CameraCaptureSession session) {}

                            @Override
                            public void onConfigureFailed(@NonNull CameraCaptureSession session) {}
                        }));

        assertThat(mCaptureHelper.getVirtualCameraCallback().getConfiguredStreamCount())
                .isEqualTo(0);
    }

    @Test
    public void captureImage_blocksUntilFirstFrame() {
        int width = 460;
        int height = 260;
        mCaptureHelper.createVirtualCamera(width, height, YUV_420_888, 30);

        // Take a fist image, but don't write anything on the input surface.
        // We should have a failed capture after the time expires.
        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(YUV_420_888)
                        .setVerifyCaptureComplete(false)
                        .setFailOnCaptureError(false);

        mCaptureHelper.captureImage(config);
        mCaptureHelper.verifyCaptureFailed();
        assertThat(mCaptureHelper.getCaptureFailures()).hasSize(1);
    }

    @Parameters(method = "getOutputPixelFormats")
    @TestCaseName("{method}_{params}")
    @Test
    public void captureDownscaledImage_succeeds(String format) {
        int outputPixelFormat = toFormat(format);
        int halfWidth = VirtualCameraCaptureHelper.CAMERA_WIDTH / 2;
        int halfHeight = VirtualCameraCaptureHelper.CAMERA_HEIGHT / 2;

        mCaptureHelper.createVirtualCamera();
        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(halfWidth, halfHeight, outputPixelFormat)
                        .setInputSurfaceConsumer(VirtualCameraUtils::paintSurfaceRed);
        Image image = mCaptureHelper.captureImage(config);
        assertThat(image.getFormat()).isEqualTo(outputPixelFormat);
        assertThat(image.getWidth()).isEqualTo(halfWidth);
        assertThat(image.getHeight()).isEqualTo(halfHeight);
        assertThat(image).hasOnlyColor(Color.RED);
    }

    /**
     * Test that when the input of virtual camera comes from an ImageReader, the output of virtual
     * camera is similar to the output of the image reader.
     */
    @Test
    public void captureImage_withMediaCodec_hasOutputSimilarToImageReader() throws Exception {
        // This must match the test video size to avoid down scaling the bitmap for the comparison
        // and limit at best the diff value.
        int width = 1280;
        int height = 720;
        double maxImageDiff = 20;

        mCaptureHelper.createVirtualCamera(width, height, YUV_420_888);
        CaptureConfiguration captureConfiguration =
                new CaptureConfiguration().addOutputFormat(width, height, JPEG);

        VirtualCameraUtils.VideoRenderer videoRenderer =
                new VirtualCameraUtils.VideoRenderer(R.raw.test_video);
        captureConfiguration.setInputSurfaceConsumer(videoRenderer);
        Image imageFromCamera = mCaptureHelper.captureImage(captureConfiguration);
        Bitmap bitmapFromVideo = videoRenderer.getGoldenBitmap();
        Bitmap bitmapFromCamera = jpegImageToBitmap(imageFromCamera);
        VirtualCameraUtils.assertImagesSimilar(
                bitmapFromCamera, bitmapFromVideo, "renderFromMediaCodec", maxImageDiff);
    }

    /**
     * Test that when the input of virtual camera comes from an ImageReader, the output of virtual
     * camera is similar to a golden file generated on a real device.
     */
    @Parameters(method = "getAllLensFacingDirections")
    @Test
    public void captureImage_withMediaCodec_hasOutputSimilarToGolden(int lensFacing)
            throws Exception {
        int width = 460;
        int height = 260;
        double maxImageDiff = 20;
        mCaptureHelper.createVirtualCamera(
                width, height, YUV_420_888, VirtualCameraCaptureHelper.CAMERA_MAX_FPS, lensFacing);
        testSimilarOutputToGolden(width, height, maxImageDiff);
    }

    private void testSimilarOutputToGolden(int width, int height, double maxImageDiff)
            throws Exception {
        CaptureConfiguration captureConfiguration =
                new CaptureConfiguration()
                        .addOutputFormat(width, height, JPEG)
                        .setInputSurfaceConsumer(
                                new VirtualCameraUtils.VideoRenderer(R.raw.test_video));

        Image imageFromCamera = mCaptureHelper.captureImage(captureConfiguration);
        Bitmap bitmapFromCamera = jpegImageToBitmap(imageFromCamera);
        Bitmap golden = loadBitmapFromRaw(R.raw.golden_test_video);
        VirtualCameraUtils.assertImagesSimilar(
                bitmapFromCamera, golden, "renderFromMediaCodec_golden_from_pixel", maxImageDiff);
    }

    @Test
    public void captureImage_withCustomTimestamp_withImageWriter() {
        int width = 460;
        int height = 260;
        long renderedTimestamp = 123456L;

        mCaptureHelper.createVirtualCamera(width, height, YUV_420_888);
        CaptureConfiguration captureConfiguration =
                new CaptureConfiguration()
                        .addOutputFormat(width, height, YUV_420_888)
                        .setInputSurfaceConsumer(
                                surface -> {
                                    ImageWriter imageWriter =
                                            ImageWriter.newInstance(surface, 1, YUV_420_888);
                                    Image image = imageWriter.dequeueInputImage();
                                    image.setTimestamp(renderedTimestamp);
                                    imageWriter.queueInputImage(image);
                                    imageWriter.close();
                                });
        Image imageFromCamera = mCaptureHelper.captureImage(captureConfiguration);
        Long captureTimestamp =
                mCaptureHelper.getLastResult().get(TotalCaptureResult.SENSOR_TIMESTAMP);
        assertThat(imageFromCamera.getTimestamp()).isEqualTo(renderedTimestamp);
        assertThat(captureTimestamp).isEqualTo(renderedTimestamp);
    }

    @Test
    public void inputRate_LowerThanMaxFps_allFulfilled() {
        // Render slower than the max fps to be sure that no input frame will be skipped
        int inputFps = 15;
        android.util.Range<Integer> requestFPSRange = android.util.Range.create(1, 30);
        testRenderingRate(requestFPSRange, inputFps);
    }

    @Test
    public void inputRate_HigherThanMaxFps_allFulfilled() {
        // We render faster than the max fps to be sure that no input frame will be skipped
        int inputFps = 60;
        android.util.Range<Integer> requestFPSRange = android.util.Range.create(1, 30);

        // Here we expect that the input will render more frame that required, so the virtual
        // camera hal should automatically advance when it gets out of sync with the input
        testRenderingRate(requestFPSRange, inputFps);
    }

    @Parameters(method = "getOutputPixelFormats")
    @TestCaseName("{method}_{params}")
    @Test
    public void captureImageWithFrameMetadata_withInput_succeeds(String format) {
        int outputPixelFormat = toFormat(format);
        VirtualCameraConfig.Builder configBuilder =
                createBuilderWithDefaults("FrameMetadataCamera")
                        .setPerFrameCameraMetadataEnabled(true);

        mCaptureHelper.createVirtualCamera(configBuilder);

        CaptureConfiguration captureConfiguration =
                new CaptureConfiguration()
                        .addOutputFormat(outputPixelFormat)
                        .setInputSurfaceConsumer(VirtualCameraUtils::paintSurfaceRed)
                        .setPerFrameCameraMetadataEnabled(true);
        Image image = mCaptureHelper.captureImage(captureConfiguration);
        assertThat(image.getFormat()).isEqualTo(outputPixelFormat);
        assertThat(image.getWidth()).isEqualTo(VirtualCameraCaptureHelper.CAMERA_WIDTH);
        assertThat(image.getHeight()).isEqualTo(VirtualCameraCaptureHelper.CAMERA_HEIGHT);
        assertThat(image).hasOnlyColor(Color.RED);
    }

    @Parameters(method = "getOutputPixelFormats")
    @TestCaseName("{method}_{params}")
    @Test
    public void captureImageWithFrameMetadata_withoutInput_fails(String format) {
        int outputPixelFormat = toFormat(format);
        VirtualCameraConfig.Builder virtualCameraConfigBuilder =
                createBuilderWithDefaults("FrameMetadataCamera")
                        .setPerFrameCameraMetadataEnabled(true);
        mCaptureHelper.createVirtualCamera(virtualCameraConfigBuilder);

        // Take a fist image, but don't write anything on the input surface.
        // We should have a failed capture after the time expires.
        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(outputPixelFormat)
                        .setPerFrameCameraMetadataEnabled(true)
                        .setVerifyCaptureComplete(false)
                        .setFailOnCaptureError(false);

        Image image = mCaptureHelper.captureImage(config);
        mCaptureHelper.verifyCaptureFailed();
        assertThat(mCaptureHelper.getCaptureFailures()).hasSize(1);
        ImageSubject.assertThat(image).isNull();
    }

    /**
     * Checks that the virtual camera hal will correctly throttle the requests if they come too fast
     * compared to the FPS declared by the virtual camera owner and that it will duplicate frames if
     * the camera owner does not fulfill the request min fps.
     */
    private void testRenderingRate(android.util.Range<Integer> requestFPSRange, int inputFps) {
        long initialRenderedTimestampNanos = 1000 * MILLISECOND_TO_NANOS; // start at t = 1s
        int width = 460;
        int height = 260;
        int imageCount = 25;

        mCaptureHelper.createVirtualCamera(width, height, YUV_420_888, inputFps);

        FixedRateImageWriter fixedRateImageWriter =
                new FixedRateImageWriter(initialRenderedTimestampNanos, inputFps);

        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(width, height, YUV_420_888)
                        .setImageCount(imageCount)
                        .setVerifyCaptureComplete(true)
                        .setRequestBuilderModifier(
                                (request) -> {
                                    request.set(
                                            CaptureRequest.CONTROL_CAPTURE_INTENT,
                                            CaptureRequest.CONTROL_CAPTURE_INTENT_PREVIEW);
                                    request.set(
                                            CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                                            requestFPSRange);
                                })
                        .setCapturePeriod(
                                Duration.ofNanos(
                                        SECOND_TO_NANOS
                                                / VirtualCameraCaptureHelper.CAMERA_MAX_FPS))
                        .setInputSurfaceConsumer(fixedRateImageWriter);
        mCaptureHelper.captureImage(config).close();
        List<TotalCaptureResult> captureResults = mCaptureHelper.getCaptureResults();
        assertThat(captureResults).hasSize(imageCount);

        List<Long> captureDeviceTimestampsNanos = mCaptureHelper.getCaptureDeviceTimestampsNanos();

        // The Virtual Camera HAL should write at a FPS within the requestFPSRange.
        // If inputFps is below the range, the lower fps should be used.
        // If inputFps is above the range, the upper fps should be used.
        int actualFps =
                Math.max(
                        requestFPSRange.getLower(), Math.min(inputFps, requestFPSRange.getUpper()));
        long outputPeriodNanos = Math.round((float) SECOND_TO_NANOS / actualFps);
        long outputTotalTimeNanos = outputPeriodNanos * imageCount;

        // The number of frame we allow to be out of sync between the input and output
        int toleranceFrameCount = 5;
        long toleranceNanos = toleranceFrameCount * outputPeriodNanos;

        long firstCaptureDeviceTimestampNanos = captureDeviceTimestampsNanos.getFirst();
        long lastCaptureDeviceTimestampNanos = captureDeviceTimestampsNanos.getLast();
        long captureTime = lastCaptureDeviceTimestampNanos - firstCaptureDeviceTimestampNanos;
        assertThat(captureTime).isWithin(toleranceNanos).of(outputTotalTimeNanos);

        double averageFrameDuration = 0;
        for (int i = 1; i < captureDeviceTimestampsNanos.size(); i++) {
            double frameDeviceTimeNanos =
                    captureDeviceTimestampsNanos.get(i) - captureDeviceTimestampsNanos.get(i - 1);
            averageFrameDuration += frameDeviceTimeNanos;
        }
        averageFrameDuration /= captureDeviceTimestampsNanos.size() - 1;

        // Check that lowerFps < averageFps < higherFps
        double tolerance = 0.2; // 20% tolerance because the time measurement is not accurate
        double lowerTolerance = 1 - tolerance;
        double higherTolerance = 1 + tolerance;

        double higherFps = requestFPSRange.getUpper();
        double lowerFps = requestFPSRange.getLower();
        double averageFps = SECOND_TO_NANOS / averageFrameDuration;

        assertWithMessage("Average frame fps out of range")
                .that(averageFps)
                .isIn(Range.closed(lowerFps * lowerTolerance, higherFps * higherTolerance));
    }

    @Test
    public void captureMultipleImages_withCustomTimestamp_withMediaCodec() {
        int width = 1280;
        int height = 720;
        long renderTimestamp = 100L;
        int fps = 5; // Low FPS to keep up with our codec

        CaptureConfiguration captureConfiguration =
                new CaptureConfiguration()
                        .setImageCount(5)
                        .addOutputFormat(width, height, YUV_420_888);

        try (SteadyTimestampCodec steadyTimestampCodec =
                new SteadyTimestampCodec(width, height, fps)) {
            VirtualCameraCallback callback =
                    new DefaultVirtualCameraCallback() {
                        private long mLastTimestamp = -1L;

                        @Override
                        public void onProcessCaptureRequest(int streamId, long frameId) {
                            mLastTimestamp =
                                    steadyTimestampCodec.waitForNextFrame(mLastTimestamp, 2000L);
                        }
                    };

            VirtualCameraConfig.Builder builder =
                    new VirtualCameraConfig.Builder("VirtualCamera")
                            .addStreamConfig(width, height, YUV_420_888, fps)
                            .setLensFacing(LENS_FACING_FRONT)
                            .setSensorOrientation(VirtualCameraConfig.SENSOR_ORIENTATION_0);
            mCaptureHelper.createVirtualCamera(builder, callback);

            captureConfiguration.setCodecName(steadyTimestampCodec.getCodecName());
            captureConfiguration.setInputSurfaceConsumer(steadyTimestampCodec::setSurfaceAndStart);
            Image image = mCaptureHelper.captureImage(captureConfiguration);
            Range<Long> timestampRange =
                    Range.closed(renderTimestamp, steadyTimestampCodec.getLastRenderTimestampNs());
            assertThat(mCaptureHelper.getLastResult().get(CaptureResult.SENSOR_TIMESTAMP))
                    .isIn(timestampRange);
            assertThat(image.getTimestamp()).isIn(timestampRange);
        }
    }

    @Test
    public void captureMultipleImages_motionCapture_noDuplication() {
        int width = 460;
        int height = 260;
        long renderedTimestampNanos = 1_000_000;
        int imageCount = 10;
        int virtualCameraDeclaredFPS = 5;
        int imageWriterFPS = 5;

        mCaptureHelper.createVirtualCamera(
                width, height, YUV_420_888, virtualCameraDeclaredFPS /* fps */);
        FixedRateImageWriter fixedRateImageWriter =
                new FixedRateImageWriter(renderedTimestampNanos, imageWriterFPS);
        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(width, height, YUV_420_888)
                        .setImageCount(imageCount)
                        .setInputSurfaceConsumer(fixedRateImageWriter)
                        .setRequestBuilderModifier(
                                request -> {
                                    request.set(
                                            CaptureRequest.CONTROL_CAPTURE_INTENT,
                                            CaptureRequest.CONTROL_CAPTURE_INTENT_MOTION_TRACKING);
                                    request.set(
                                            CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                                            android.util.Range.create(30, 30));
                                });

        mCaptureHelper.captureImage(config);

        List<TotalCaptureResult> captureResults = mCaptureHelper.getCaptureResults();

        List<Long> expectedTimestamps = fixedRateImageWriter.getWrittenTimestamps();
        List<Long> receivedTimestamps =
                captureResults.stream()
                        .map(result -> result.get(CaptureResult.SENSOR_TIMESTAMP))
                        .toList();

        // We check that the virtual camera HAL did not create a duplicate frame by checking that
        // all the timestamps we received are the ones the image writer wrote
        assertThat(receivedTimestamps).containsExactlyElementsIn(expectedTimestamps);
        assertThat(captureResults).hasSize(imageCount);
    }

    @Test
    public void captureMultipleImages_preview_noFrameDuplication() {
        // TODO: b/535396462 - Skip this timing-sensitive frame production and sampling test on
        //                     emulators (goldfish/cuttlefish) temporarily to avoid flakiness in
        //                     guest software pipelines.
        assumeFalse(IS_EMULATOR);

        int width = 460;
        int height = 260;
        long renderedTimestampNanos = 1_000_000;
        int imageCount = 10;
        int virtualCameraDeclaredFPS = 30;
        int imageWriterFPS = 30;

        mCaptureHelper.createVirtualCamera(width, height, YUV_420_888, virtualCameraDeclaredFPS);

        FixedRateImageWriter fixedRateImageWriter =
                new FixedRateImageWriter(renderedTimestampNanos, imageWriterFPS);
        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(width, height, YUV_420_888)
                        .setImageCount(imageCount)
                        .setInputSurfaceConsumer(fixedRateImageWriter)
                        .setRequestBuilderModifier(
                                request -> {
                                    request.set(
                                            CaptureRequest.CONTROL_CAPTURE_INTENT,
                                            CaptureRequest.CONTROL_CAPTURE_INTENT_PREVIEW);
                                    request.set(
                                            CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                                            android.util.Range.create(30, 30));
                                });

        mCaptureHelper.captureImage(config);

        List<TotalCaptureResult> captureResults = mCaptureHelper.getCaptureResults();

        List<Long> writtenTimestamps =
                fixedRateImageWriter.getWrittenTimestamps().stream().limit(imageCount).toList();
        List<Long> receivedTimestamps =
                captureResults.stream()
                        .map(result -> result.get(CaptureResult.SENSOR_TIMESTAMP))
                        .toList();

        // Since frame duplication is disabled, we expect exact match of timestamps.
        assertThat(receivedTimestamps).containsExactlyElementsIn(writtenTimestamps);
        assertThat(captureResults).hasSize(imageCount);
    }

    @Test
    public void captureMultipleImages_withCustomTimestamps_withImageWriter() {
        int width = 460;
        int height = 260;
        int imageCount = 10;
        long baseTimestampNanos = 1_000_000L;
        int virtualCameraDeclaredFPS = 30;

        List<Long> writtenTimestamps = Collections.synchronizedList(new ArrayList<>());

        VirtualCameraConfig.Builder builder =
                new VirtualCameraConfig.Builder("virtualCamera")
                        .addStreamConfig(width, height, YUV_420_888, virtualCameraDeclaredFPS)
                        .setLensFacing(LENS_FACING_FRONT);

        mCaptureHelper.createVirtualCamera(
                builder,
                new DefaultVirtualCameraCallback() {
                    private ImageWriter mImageWriter = null;

                    @Override
                    public void onProcessCaptureRequest(int streamId, long frameId) {
                        Surface surface = mCaptureHelper.getInputSurface(streamId);
                        if (surface == null) return;

                        try {
                            if (mImageWriter == null) {
                                mImageWriter = ImageWriter.newInstance(surface, 2, YUV_420_888);
                            }
                            Image image = mImageWriter.dequeueInputImage();
                            long timestamp = baseTimestampNanos + frameId * 100_000L;
                            image.setTimestamp(timestamp);
                            image.getPlanes()[0].getBuffer().putInt(1);
                            writtenTimestamps.add(timestamp);
                            mImageWriter.queueInputImage(image);
                        } catch (Exception e) {
                            Log.e("VirtualCameraTest", "Error in onProcessCaptureRequest", e);
                        }
                    }

                    @Override
                    public void onStreamClosed(int streamId) {
                        if (mImageWriter != null) {
                            mImageWriter.close();
                            mImageWriter = null;
                        }
                    }
                });

        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(width, height, YUV_420_888)
                        .setImageCount(imageCount)
                        .setCapturePeriod(CAPTURE_PERIOD);

        mCaptureHelper.captureImage(config);

        List<TotalCaptureResult> captureResults = mCaptureHelper.getCaptureResults();

        List<Long> receivedTimestamps =
                captureResults.stream()
                        .map(result -> result.get(CaptureResult.SENSOR_TIMESTAMP))
                        .toList();

        // Verify custom timestamps written to the surface propagate to capture results.
        assertThat(receivedTimestamps).containsExactlyElementsIn(writtenTimestamps);
        assertThat(captureResults).hasSize(imageCount);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIRTUAL_CAMERA_NOTIFY_ERROR)
    public void captureImage_notifyRequestError_reportsFailure() throws Exception {
        int width = 640;
        int height = 480;

        mCaptureHelper.createVirtualCamera(
                createBuilderWithDefaults(VirtualCameraCaptureHelper.CAMERA_NAME),
                new DefaultVirtualCameraCallback() {
                    public void onProcessCaptureRequest(int streamId, long frameId) {
                        mCaptureHelper.getVirtualCamera().notifyRequestError(frameId);
                    }
                });

        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(width, height, YUV_420_888)
                        .setImageCount(1)
                        .setFailOnCaptureError(false)
                        .setVerifyCaptureComplete(false);

        mCaptureHelper.captureImages(config);

        mCaptureHelper.verifyCaptureFailed();
        assertThat(mCaptureHelper.getCaptureFailures()).hasSize(1);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIRTUAL_CAMERA_NOTIFY_ERROR)
    public void captureImage_notifyError_verifiesSpecificFramesAndContent() throws Exception {
        int width = 640;
        int height = 480;
        int imageCount = 5;
        // Fail frames 1 and 3 (0-indexed: 1, 3)
        List<Long> framesToFail = List.of(1L, 3L);
        List<Integer> colors =
                List.of(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.MAGENTA);

        mCaptureHelper.createVirtualCamera(
                createBuilderWithDefaults(VirtualCameraCaptureHelper.CAMERA_NAME),
                new DefaultVirtualCameraCallback() {
                    public void onProcessCaptureRequest(int streamId, long frameId) {
                        if (framesToFail.contains(frameId)) {
                            mCaptureHelper.getVirtualCamera().notifyRequestError(frameId);
                        } else {
                            VirtualCameraUtils.paintSurface(
                                    mCaptureHelper.getInputSurface(streamId),
                                    colors.get((int) frameId % colors.size()));
                        }
                    }
                });

        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(width, height, YUV_420_888)
                        .setImageCount(imageCount)
                        .setFailOnCaptureError(false)
                        .setAccumulateImages(true);

        List<Image> images = mCaptureHelper.captureImages(config);

        List<TotalCaptureResult> captureResults = mCaptureHelper.getCaptureResults();

        Set<Long> failedFrameNumbers = mCaptureHelper.getFailedFrameNumbers();

        assertThat(captureResults.size() + failedFrameNumbers.size()).isEqualTo(imageCount);
        assertThat(captureResults).hasSize(imageCount - framesToFail.size());

        List<Long> successfulFrameNumbers =
                captureResults.stream().map(TotalCaptureResult::getFrameNumber).toList();

        assertThat(failedFrameNumbers).containsExactlyElementsIn(framesToFail);
        assertThat(successfulFrameNumbers).containsNoneIn(framesToFail);

        // Received images should match the colors of the successful frames.
        assertThat(images).hasSize(successfulFrameNumbers.size());
        for (int j = 0; j < images.size(); j++) {
            long frameNumber = successfulFrameNumbers.get(j);
            assertThat(images.get(j)).hasOnlyColor(colors.get((int) frameNumber % colors.size()));
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIRTUAL_CAMERA_NOTIFY_ERROR)
    public void captureImage_multistream_notifyRequestError_reportsFailure() throws Exception {
        int streamWidth = 1280;
        int streamHeight = 720;
        int stream2Width = streamWidth / 2;
        int stream2Height = streamHeight / 2;
        int imageCount = 5;

        VirtualCameraConfig.Builder builder =
                new VirtualCameraConfig.Builder("virtualCamera")
                        .addStreamConfig(streamWidth, streamHeight, YUV_420_888, 20)
                        .addStreamConfig(stream2Width, stream2Height, YUV_420_888, 20)
                        .setConcurrentStreamConfigSupported(true)
                        .setLensFacing(LENS_FACING_FRONT);

        mCaptureHelper.createVirtualCamera(
                builder,
                new DefaultVirtualCameraCallback() {
                    public void onProcessCaptureRequest(int streamId, long frameId) {
                        if (frameId == 1 || frameId == 3) {
                            if ((streamId == 0 && frameId == 1)
                                    || (streamId == 1 && frameId == 3)) {
                                mCaptureHelper.getVirtualCamera().notifyRequestError(frameId);
                            }
                        } else {
                            VirtualCameraUtils.paintSurface(
                                    mCaptureHelper.getInputSurface(streamId),
                                    streamId == 0 ? Color.RED : Color.BLUE);
                        }
                    }
                });

        CaptureConfiguration config =
                new CaptureConfiguration()
                        .setImageCount(imageCount)
                        .addOutputFormat(streamWidth, streamHeight, YUV_420_888)
                        .addOutputFormat(stream2Width, stream2Height, YUV_420_888)
                        .setFailOnCaptureError(false)
                        .setAccumulateImages(true)
                        .setCapturePeriod(
                                Duration.ofNanos(
                                        SECOND_TO_NANOS
                                                / VirtualCameraCaptureHelper.CAMERA_MAX_FPS));

        List<Image> images = mCaptureHelper.captureImages(config);

        Set<Long> failedFrameNumbers = mCaptureHelper.getFailedFrameNumbers();
        assertThat(failedFrameNumbers).containsExactly(1L, 3L);

        // Split images by dimensions to identify stream
        List<Image> stream0Images =
                images.stream().filter(img -> img.getWidth() == streamWidth).toList();
        List<Image> stream1Images =
                images.stream().filter(img -> img.getWidth() == stream2Width).toList();

        // 5 requests, frame 1 and 3 failed for all streams -> 3 successes
        assertThat(stream0Images).hasSize(3);
        for (Image img : stream0Images) {
            assertThat(img).hasOnlyColor(Color.RED);
        }

        // 5 requests, frame 1 and 3 failed for all streams -> 3 successes
        assertThat(stream1Images).hasSize(3);
        for (Image img : stream1Images) {
            assertThat(img).hasOnlyColor(Color.BLUE);
        }
    }

    @Test
    public void captureImage_fatalTimeout_reportsErrors() throws Exception {
        int width = 640;
        int height = 480;
        int imageCount = 5;

        mCaptureHelper.createVirtualCamera(width, height, YUV_420_888);

        CaptureConfiguration config =
                new CaptureConfiguration()
                        .addOutputFormat(width, height, YUV_420_888)
                        .setImageCount(imageCount)
                        .setCapturePeriod(CAPTURE_PERIOD)
                        .setFailOnCaptureError(false)
                        .setVerifyCaptureComplete(false)
                        .setInputSurfaceConsumer(
                                surface -> {
                                    // Provide only 1 frame.
                                    VirtualCameraUtils.paintSurface(surface, Color.RED);
                                });

        mCaptureHelper.captureImages(config);

        // First frame should be successful.
        // Verify that onError was called on the camera device due to fatal timeout.
        Mockito.verify(
                        mCaptureHelper.getCameraStateCallback(),
                        Mockito.timeout(TIMEOUT_MS).atLeastOnce())
                .onError(Mockito.any(), Mockito.eq(CameraDevice.StateCallback.ERROR_CAMERA_DEVICE));

        // We expect:
        // 1. One successful capture (the one we painted).
        // 2. Subsequent captures to fail with ERROR_REQUEST (due to timeout).
        // 3. Eventually a fatal error (DEVICE_ERROR) triggered.
        assertThat(mCaptureHelper.getCaptureResults()).isNotEmpty();

        // Wait until capture failures are populated to avoid race condition.
        PollingCheck.waitFor(TIMEOUT_MS, () -> !mCaptureHelper.getCaptureFailures().isEmpty());
    }

    @Test
    public void captureImageCharacteristicsFrameMetadata_withRequestAndResultMetadata_succeeds() {
        final int sensorWidth = 4032;
        final int sensorHeight = 3024;
        final int cropLeft = 1000;
        final int cropTop = 1000;
        final int cropRight = 2024;
        final int cropBottom = 1768;

        final CameraCharacteristics characteristics =
                new CameraCharacteristics.Builder(
                                VirtualCameraConfig.DEFAULT_VIRTUAL_CAMERA_CHARACTERISTICS)
                        .set(
                                CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE,
                                new Rect(0, 0, sensorWidth, sensorHeight))
                        .set(
                                CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE,
                                new Size(sensorWidth, sensorHeight))
                        // disable zoom ratio for the virtual camera so the crop region metadata
                        // is not adjusted
                        .set(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE, null)
                        .build();

        VirtualCameraConfig.Builder configBuilder =
                createBuilderWithDefaults("CharacteristicsFrameMetadataCamera")
                        .setCameraCharacteristics(characteristics)
                        .setLensFacing(LENS_FACING_FRONT)
                        .setPerFrameCameraMetadataEnabled(true);

        verifyCaptureImageWithRequestAndResultMetadata(
                configBuilder, new Rect(cropLeft, cropTop, cropRight, cropBottom));
    }

    @Test
    public void captureImageWithFrameMetadata_withRequestAndResultMetadata_succeeds() {
        final int cropLeft = 100;
        final int cropTop = 200;
        final int cropRight = 300;
        final int cropBottom = 400;

        VirtualCameraConfig.Builder configBuilder =
                createBuilderWithDefaults("FrameMetadataCamera")
                        .setPerFrameCameraMetadataEnabled(true);

        verifyCaptureImageWithRequestAndResultMetadata(
                configBuilder, new Rect(cropLeft, cropTop, cropRight, cropBottom));
    }

    private void verifyCaptureImageWithRequestAndResultMetadata(
            VirtualCameraConfig.Builder configBuilder, Rect cropRect) {
        final int imageCount = 2;
        final int requestAeMode = CaptureRequest.CONTROL_AE_MODE_OFF;
        final long[] fakeTimestamp = {1234567890L, 1234567900L};
        final int resultAePriorityMode =
                CaptureResult.CONTROL_AE_PRIORITY_MODE_SENSOR_SENSITIVITY_PRIORITY;
        final int resultAfState = CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED;

        VirtualCameraCallback callback =
                new DefaultVirtualCameraCallback() {
                    private Surface mSurface;
                    private ObjLongConsumer<CaptureResult> mCaptureResultConsumer;

                    @Override
                    public void onConfigureSession(
                            @NonNull VirtualCameraSessionConfig virtualCameraSessionConfig,
                            @Nullable ObjLongConsumer<CaptureResult> captureResultConsumer) {
                        mCaptureResultConsumer = captureResultConsumer;
                    }

                    @Override
                    public void onStreamConfigured(
                            int streamId,
                            @NonNull Surface surface,
                            int width,
                            int height,
                            int format) {
                        mSurface = surface;
                    }

                    @Override
                    public void onProcessCaptureRequest(
                            int streamId, long frameId, @Nullable CaptureRequest captureRequest) {
                        assertWithMessage("No capture result consumer has been set")
                                .that(mCaptureResultConsumer)
                                .isNotNull();
                        Trace.beginSection("VirtualCameraMetadata.sendCaptureResult");
                        CaptureResult resultToSend =
                                new CaptureResult.Builder()
                                        .set(
                                                CaptureResult.CONTROL_AE_PRIORITY_MODE,
                                                resultAePriorityMode)
                                        .set(CaptureResult.CONTROL_AF_STATE, resultAfState)
                                        .build();
                        long timestamp = fakeTimestamp[(int) frameId];
                        mCaptureResultConsumer.accept(resultToSend, timestamp);
                        try (ImageWriter writer =
                                ImageWriter.newInstance(mSurface, 1, YUV_420_888)) {
                            Image image = writer.dequeueInputImage();
                            image.setTimestamp(timestamp);
                            writer.queueInputImage(image);
                        }
                        Trace.endSection();
                    }
                };

        Trace.beginSection("VirtualCameraMetadata.createVirtualCameraWithPerFrameCameraMetadata");
        mCaptureHelper.createVirtualCamera(configBuilder, callback);
        Trace.endSection();
        VirtualCameraCaptureHelper.TestVirtualCameraCallback testCallback =
                mCaptureHelper.getVirtualCameraCallback();

        CaptureConfiguration config =
                new CaptureConfiguration()
                        .setPerFrameCameraMetadataEnabled(true)
                        .setImageCount(imageCount)
                        .setCapturePeriod(
                                Duration.ofNanos(
                                        SECOND_TO_NANOS
                                                / VirtualCameraCaptureHelper.CAMERA_MAX_FPS))
                        .addOutputFormat(YUV_420_888)
                        .setRequestBuilderModifier(
                                builder -> {
                                    builder.set(CaptureRequest.CONTROL_AE_MODE, requestAeMode);
                                    builder.set(CaptureRequest.SCALER_CROP_REGION, cropRect);
                                });

        Image image = mCaptureHelper.captureImage(config);
        testCallback.waitForCapture(2);
        assertThat(image).isNotNull();
        image.close();

        assertWithMessage("No session has been configured")
                .that(testCallback.getConfiguredSession())
                .isNotNull();

        CaptureRequest captureRequest = testCallback.getCaptureRequests().getFirst();
        assertThat(captureRequest).isNotNull();

        final Integer aeMode = captureRequest.get(CaptureRequest.CONTROL_AE_MODE);
        assertThat(aeMode).isEqualTo(requestAeMode);

        final Rect cropRectFromRequest = captureRequest.get(CaptureRequest.SCALER_CROP_REGION);
        assertThat(cropRectFromRequest).isEqualTo(cropRect);

        List<TotalCaptureResult> captureResults = mCaptureHelper.getCaptureResults();
        assertThat(captureResults).isNotNull();
        assertThat(captureResults).hasSize(imageCount);

        // Verify that the capture result metadata is received correctly for all results.
        for (TotalCaptureResult result : captureResults) {
            Integer aePriorityModeResult = result.get(TotalCaptureResult.CONTROL_AE_PRIORITY_MODE);
            assertThat(aePriorityModeResult).isEqualTo(resultAePriorityMode);
            Integer afStateResult = result.get(TotalCaptureResult.CONTROL_AF_STATE);
            assertThat(afStateResult).isEqualTo(resultAfState);
        }
    }

    @Test
    public void virtualCamera_multipleInputStreams_enabledInConfig() throws Exception {
        int imageCount = 5;
        int streamWidth = 1280;
        int streamHeight = 720;
        int stream2Width = streamWidth / 2;
        int stream2Height = streamHeight / 2;

        VirtualCameraConfig.Builder builder =
                new VirtualCameraConfig.Builder("virtualCamera")
                        .addStreamConfig(streamWidth, streamHeight, YUV_420_888, 20)
                        .addStreamConfig(stream2Width, stream2Height, YUV_420_888, 20)
                        .setConcurrentStreamConfigSupported(true)
                        .setLensFacing(LENS_FACING_FRONT);

        mCaptureHelper.createVirtualCamera(
                builder,
                new DefaultVirtualCameraCallback() {
                    @Override
                    public void onProcessCaptureRequest(int streamId, long frameId) {
                        Surface surface = mCaptureHelper.getInputSurface(streamId);
                        if (surface == null) return;

                        switch (streamId) {
                            case 0 -> VirtualCameraUtils.paintSurface(surface, Color.RED);
                            case 1 -> VirtualCameraUtils.paintSurface(surface, Color.BLUE);
                        }
                    }
                });

        CaptureConfiguration config =
                new CaptureConfiguration()
                        .setImageCount(imageCount)
                        .addOutputFormat(streamWidth, streamHeight, YUV_420_888)
                        .addOutputFormat(stream2Width, stream2Height, YUV_420_888)
                        .setAccumulateImages(true)
                        .setCapturePeriod(CAPTURE_PERIOD);

        List<Image> images = mCaptureHelper.captureImages(config);
        try {
            assertThat(images).hasSize(imageCount * 2);
            List<Image> stream0Images =
                    images.stream().filter(img -> img.getWidth() == streamWidth).toList();
            List<Image> stream1Images =
                    images.stream().filter(img -> img.getWidth() == stream2Width).toList();

            assertThat(stream0Images).hasSize(imageCount);
            for (Image img : stream0Images) {
                assertThat(img).hasOnlyColor(Color.RED);
            }

            assertThat(stream1Images).hasSize(imageCount);
            for (Image img : stream1Images) {
                assertThat(img).hasOnlyColor(Color.BLUE);
            }
        } finally {
            images.stream().filter(Objects::nonNull).forEach(Image::close);
        }
    }

    @Test
    public void virtualCamera_multipleInputStreams_disabledInConfig() {
        int imageCount = 5;
        int streamWidth = 1280;
        int streamHeight = 720;
        int stream2Width = streamWidth / 2;
        int stream2Height = streamHeight / 2;

        VirtualCameraConfig.Builder builder =
                new VirtualCameraConfig.Builder("virtualCamera")
                        .addStreamConfig(streamWidth, streamHeight, YUV_420_888, 20)
                        .addStreamConfig(stream2Width, stream2Height, YUV_420_888, 20)
                        .setConcurrentStreamConfigSupported(false)
                        .setLensFacing(LENS_FACING_FRONT);

        mCaptureHelper.createVirtualCamera(
                builder,
                new DefaultVirtualCameraCallback() {
                    @Override
                    public void onProcessCaptureRequest(int streamId, long frameId) {
                        Surface surface = mCaptureHelper.getInputSurface(streamId);
                        if (surface == null) return;

                        switch (streamId) {
                            case 0 -> VirtualCameraUtils.paintSurface(surface, Color.RED);
                            case 1 -> VirtualCameraUtils.paintSurface(surface, Color.BLUE);
                        }
                    }
                });

        CaptureConfiguration config =
                new CaptureConfiguration()
                        .setImageCount(imageCount)
                        .addOutputFormat(streamWidth, streamHeight, YUV_420_888)
                        .addOutputFormat(stream2Width, stream2Height, YUV_420_888)
                        .setAccumulateImages(true)
                        .setCapturePeriod(CAPTURE_PERIOD);

        List<Image> images = mCaptureHelper.captureImages(config);
        try {
            assertThat(images).hasSize(imageCount * 2);
            List<Image> stream0Images =
                    images.stream().filter(img -> img.getWidth() == streamWidth).toList();
            List<Image> stream1Images =
                    images.stream().filter(img -> img.getWidth() == stream2Width).toList();

            assertThat(stream0Images).hasSize(imageCount);
            for (Image img : stream0Images) {
                assertThat(img).hasOnlyColor(Color.RED);
            }

            assertThat(stream1Images).hasSize(imageCount);
            for (Image img : stream1Images) {
                assertThat(img).hasOnlyColor(Color.RED);
            }
        } finally {
            images.stream().filter(Objects::nonNull).forEach(Image::close);
        }
    }

    @Test
    public void virtualCamera_abortCapture_interruptWait()
            throws CameraAccessException, InterruptedException {
        int streamWidth = 1280;
        int streamHeight = 720;
        int requestCountBeforeAbort = 3;
        int fps = 10;
        int frameTimeMillis = 1000 / fps;
        // 3 frames + 20% of extra time to avoid flakiness.
        int frameTimeout = (int) ((frameTimeMillis * 3.20) + 0.5f);
        String singleCaptureTag = "single";
        String repeatingCaptureTag = "repeating";
        ArrayList<CaptureResult> results = new ArrayList<>();
        CountDownLatch singleRequestLatch = new CountDownLatch(1);
        CountDownLatch repeatingCaptureLatch = new CountDownLatch(requestCountBeforeAbort);
        ExecutorService callbackExecutor = Executors.newSingleThreadExecutor();
        AtomicLong singleRequestResultTimestamp = new AtomicLong();

        VirtualCameraConfig.Builder builder =
                new VirtualCameraConfig.Builder("virtualCamera")
                        .addStreamConfig(streamWidth, streamHeight, YUV_420_888, fps)
                        .setConcurrentStreamConfigSupported(false)
                        .setLensFacing(LENS_FACING_FRONT);

        mCaptureHelper.createVirtualCamera(
                builder,
                new DefaultVirtualCameraCallback() {

                    @Override
                    public void onProcessCaptureRequest(int streamId, long frameId) {
                        VirtualCameraUtils.paintSurfaceRed(
                                mCaptureHelper.getInputSurface(streamId));
                    }
                });

        CameraDevice cameraDevice = mCaptureHelper.getOrOpenCameraDevice();
        CaptureRequest.Builder requestBuilder =
                cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);

        ImageReader reader = ImageReader.newInstance(streamWidth, streamHeight, YUV_420_888, 10);
        android.os.HandlerThread handlerThread = new android.os.HandlerThread("ImageListener");
        handlerThread.start();
        reader.setOnImageAvailableListener(
                imageReader -> {
                    android.media.Image image = imageReader.acquireNextImage();
                    if (image != null) {
                        image.close();
                    }
                },
                new android.os.Handler(handlerThread.getLooper()));
        CameraCaptureSession cameraSession = mCaptureHelper.createCaptureSession(List.of(reader));

        CameraCaptureSession.CaptureCallback captureCallback =
                new CameraCaptureSession.CaptureCallback() {

                    @Override
                    public void onCaptureCompleted(
                            CameraCaptureSession session,
                            CaptureRequest request,
                            TotalCaptureResult result) {
                        results.add(result);

                        if (repeatingCaptureTag.equals(request.getTag())) {
                            // Let's count how many repeating request we got and abort after
                            // "requestCountBeforeAbort" requests.
                            if (results.size() == requestCountBeforeAbort) {
                                try {
                                    session.stopRepeating();
                                    session.abortCaptures();
                                } catch (CameraAccessException e) {
                                    throw new RuntimeException(e);
                                }
                            }
                            repeatingCaptureLatch.countDown();
                        } else {
                            singleRequestResultTimestamp.set(System.currentTimeMillis());
                            singleRequestLatch.countDown();
                        }
                    }
                };

        requestBuilder.addTarget(reader.getSurface());
        // We set a tag to identify the repeating capture vs single capture
        requestBuilder.setTag(repeatingCaptureTag);
        CaptureRequest repeatingRequest = requestBuilder.build();

        cameraSession.setSingleRepeatingRequest(
                repeatingRequest, callbackExecutor, captureCallback);

        // Let's make a few repeating captures before aborting
        assertThat(
                        repeatingCaptureLatch.await(
                                frameTimeout * (1 + requestCountBeforeAbort),
                                TimeUnit.MILLISECONDS))
                .isTrue();

        // Prepare and send the single request
        requestBuilder.setTag(singleCaptureTag);
        requestBuilder.set(
                CaptureRequest.CONTROL_CAPTURE_INTENT,
                CaptureRequest.CONTROL_CAPTURE_INTENT_STILL_CAPTURE);
        long singleCaptureSentTimestamp = System.currentTimeMillis();
        cameraSession.captureSingleRequest(
                requestBuilder.build(), callbackExecutor, captureCallback);

        // Wait until we received the frame
        assertThat(singleRequestLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)).isTrue();
        // Assert that we don't take more time than 1 frame.
        assertWithMessage(
                        "Expected single request took too much time to be executed after call to "
                                + "abortCaptures()")
                .that(singleRequestResultTimestamp.get() - singleCaptureSentTimestamp)
                .isLessThan(frameTimeout);

        List<CaptureResult> stillCaptureResult =
                results.stream()
                        .filter(
                                (result) ->
                                        result.get(CaptureResult.CONTROL_CAPTURE_INTENT)
                                                == CaptureRequest
                                                        .CONTROL_CAPTURE_INTENT_STILL_CAPTURE)
                        .toList();
        assertThat(stillCaptureResult).hasSize(1);
    }

    @SuppressWarnings("unused") // Parameter for parametrized tests
    private static String[] getOutputPixelFormats() {
        return new String[] {"YUV_420_888", "JPEG"};
    }

    @SuppressWarnings("unused") // Parameter for parametrized tests
    private static List<Integer> getAllLensFacingDirections() {
        return List.of(LENS_FACING_BACK, LENS_FACING_FRONT, LENS_FACING_EXTERNAL);
    }
}
