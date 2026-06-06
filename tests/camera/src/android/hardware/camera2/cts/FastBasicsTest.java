/*
 * Copyright 2017 The Android Open Source Project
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

package android.hardware.camera2.cts;

import static android.hardware.camera2.cts.CameraTestUtils.*;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.cts.CameraTestUtils.SimpleCaptureCallback;
import android.hardware.camera2.cts.CameraTestUtils.SimpleImageReaderListener;
import android.hardware.camera2.cts.helpers.StaticMetadata;
import android.hardware.camera2.cts.testcases.Camera2SurfaceViewTestCase;
import android.hardware.cts.helpers.CameraUtils;
import android.media.CamcorderProfile;
import android.media.Image;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaRecorder;
import android.os.SystemClock;
import android.platform.test.annotations.Presubmit;
import android.util.Log;
import android.util.Size;
import android.view.Surface;

import com.android.ex.camera2.blocking.BlockingSessionCallback;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Quick-running test for very basic camera operation for all cameras and both camera APIs.
 *
 * <p>May not take more than a few seconds to run, to be suitable for quick testing.
 */
@RunWith(Parameterized.class)
public class FastBasicsTest extends Camera2SurfaceViewTestCase {
    private static final String TAG = "FastBasicsTest";
    private static final boolean VERBOSE = Log.isLoggable(TAG, Log.VERBOSE);
    private static final boolean DEBUG = Log.isLoggable(TAG, Log.DEBUG);

    private static final int WAIT_FOR_FRAMES_TIMEOUT_MS = 3000;
    private static final int WAIT_FOR_PICTURE_TIMEOUT_MS = 8000;
    private static final int FRAMES_TO_WAIT_FOR_CAPTURE = 100;

    @Presubmit
    @Test
    public void testCamera2() throws Exception {
        String[] cameraIdsUnderTest = getCameraIdsUnderTest();
        for (int i = 0; i < cameraIdsUnderTest.length; i++) {
            try {
                Log.i(TAG, "Testing camera2 API for camera device " + cameraIdsUnderTest[i]);

                if (!mAllStaticInfo.get(cameraIdsUnderTest[i]).isColorOutputSupported()) {
                    Log.i(
                            TAG,
                            "Camera "
                                    + cameraIdsUnderTest[i]
                                    + " does not support color outputs, skipping");
                    continue;
                }

                openDevice(cameraIdsUnderTest[i]);
                camera2TestByCamera();
            } finally {
                closeDevice();
            }
        }
    }

    public void camera2TestByCamera() throws Exception {
        CaptureRequest.Builder previewRequest =
                mCamera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
        CaptureRequest.Builder stillCaptureRequest =
                mCamera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
        Size previewSize = mOrderedPreviewSizes.get(0);
        Size stillSize = mOrderedStillSizes.get(0);
        SimpleCaptureCallback resultListener = new SimpleCaptureCallback();
        SimpleImageReaderListener imageListener = new SimpleImageReaderListener();

        prepareStillCaptureAndStartPreview(
                previewRequest,
                stillCaptureRequest,
                previewSize,
                stillSize,
                resultListener,
                imageListener,
                false /*isHeic*/);

        CaptureResult result = resultListener.getCaptureResult(WAIT_FOR_FRAMES_TIMEOUT_MS);

        Long timestamp = result.get(CaptureResult.SENSOR_TIMESTAMP);
        assertNotNull("Can't read a capture result timestamp", timestamp);

        CaptureResult result2 = resultListener.getCaptureResult(WAIT_FOR_FRAMES_TIMEOUT_MS);

        Long timestamp2 = result2.get(CaptureResult.SENSOR_TIMESTAMP);
        assertNotNull("Can't read a capture result 2 timestamp", timestamp2);

        assertTrue("Bad timestamps", timestamp2 > timestamp);

        // If EnableZsl is supported, disable ZSL in order to compare preview and still timestamps.
        if (mStaticInfo.isEnableZslSupported()) {
            stillCaptureRequest.set(CaptureRequest.CONTROL_ENABLE_ZSL, false);
        }

        CaptureRequest capture = stillCaptureRequest.build();
        mSession.capture(capture, resultListener, mHandler);

        CaptureResult stillResult =
                resultListener.getTotalCaptureResultForRequest(capture, FRAMES_TO_WAIT_FOR_CAPTURE);

        Long timestamp3 = stillResult.get(CaptureResult.SENSOR_TIMESTAMP);
        assertNotNull("Can't read a still capture result timestamp", timestamp3);

        assertTrue("Bad timestamps", timestamp3 > timestamp2);

        Image img = imageListener.getImage(WAIT_FOR_PICTURE_TIMEOUT_MS);

        ByteBuffer jpegBuffer = img.getPlanes()[0].getBuffer();
        byte[] jpegData = new byte[jpegBuffer.remaining()];
        jpegBuffer.get(jpegData);

        Bitmap b = BitmapFactory.decodeByteArray(jpegData, 0, jpegData.length);

        assertNotNull("Unable to decode still capture JPEG", b);

        closeImageReader();
    }

    @Presubmit
    @Test
    public void testCamera2Recording() throws Exception {
        String[] cameraIdsUnderTest = getCameraIdsUnderTest();
        for (int i = 0; i < cameraIdsUnderTest.length; i++) {
            try {
                Log.i(TAG, "Testing camera2 recording for camera device " + cameraIdsUnderTest[i]);

                StaticMetadata staticInfo = mAllStaticInfo.get(cameraIdsUnderTest[i]);
                if (!staticInfo.isColorOutputSupported()) {
                    Log.i(
                            TAG,
                            "Camera "
                                    + cameraIdsUnderTest[i]
                                    + " does not support color outputs, skipping");
                    continue;
                }

                if (staticInfo.isExternalCamera()) {
                    Log.i(
                            TAG,
                            "Camera "
                                    + cameraIdsUnderTest[i]
                                    + " does not support CamcorderProfile, skipping");
                    continue;
                }

                openDevice(cameraIdsUnderTest[i]);
                camera2RecordingTestByCamera();
            } finally {
                closeDevice();
            }
        }
    }

    private void camera2RecordingTestByCamera() throws Exception {
        int cameraId = Integer.valueOf(mCamera.getId());
        CamcorderProfile profile = null;
        if (CamcorderProfile.hasProfile(cameraId, CamcorderProfile.QUALITY_480P)) {
            profile = CamcorderProfile.get(cameraId, CamcorderProfile.QUALITY_480P);
        } else if (CamcorderProfile.hasProfile(cameraId, CamcorderProfile.QUALITY_LOW)) {
            profile = CamcorderProfile.get(cameraId, CamcorderProfile.QUALITY_LOW);
        }
        assertNotNull("CamcorderProfile not found for camera " + cameraId, profile);

        Size videoSize = new Size(profile.videoFrameWidth, profile.videoFrameHeight);
        int videoFrameRate = profile.videoFrameRate;
        String videoFileName = mDebugFileNameBase + "/fast_basics_video.mp4";

        MediaRecorder mediaRecorder = new MediaRecorder(mContext);
        try {
            mediaRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
            mediaRecorder.setOutputFormat(profile.fileFormat);
            mediaRecorder.setVideoEncoder(profile.videoCodec);
            mediaRecorder.setVideoSize(videoSize.getWidth(), videoSize.getHeight());
            mediaRecorder.setVideoFrameRate(videoFrameRate);
            mediaRecorder.setVideoEncodingBitRate(profile.videoBitRate);
            mediaRecorder.setOutputFile(videoFileName);
            mediaRecorder.prepare();

            Surface recordingSurface = mediaRecorder.getSurface();
            assertNotNull("Recording surface is null", recordingSurface);

            updatePreviewSurface(videoSize);

            List<Surface> outputSurfaces = new ArrayList<Surface>();
            outputSurfaces.add(mPreviewSurface);
            outputSurfaces.add(recordingSurface);

            mSessionListener = new BlockingSessionCallback();
            mSession = configureCameraSession(mCamera, outputSurfaces, mSessionListener, mHandler);

            CaptureRequest.Builder recordingRequestBuilder =
                    mCamera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
            recordingRequestBuilder.addTarget(mPreviewSurface);
            recordingRequestBuilder.addTarget(recordingSurface);

            mSession.setRepeatingRequest(recordingRequestBuilder.build(), null, mHandler);

            mediaRecorder.start();
            SystemClock.sleep(1000);
            mediaRecorder.stop();

            mSession.stopRepeating();

            // Validation
            File outFile = new File(videoFileName);
            assertTrue("Video file does not exist", outFile.exists());
            assertTrue("Video file is empty", outFile.length() > 0);

            MediaExtractor extractor = new MediaExtractor();
            try {
                extractor.setDataSource(videoFileName);
                int numTracks = extractor.getTrackCount();
                assertTrue("Video file has no tracks", numTracks > 0);

                boolean foundVideoTrack = false;
                for (int i = 0; i < numTracks; i++) {
                    MediaFormat format = extractor.getTrackFormat(i);
                    String mime = format.getString(MediaFormat.KEY_MIME);
                    if (mime.startsWith("video/")) {
                        foundVideoTrack = true;
                        int width = format.getInteger(MediaFormat.KEY_WIDTH);
                        int height = format.getInteger(MediaFormat.KEY_HEIGHT);
                        assertEquals("Video width mismatch", videoSize.getWidth(), width);
                        assertEquals("Video height mismatch", videoSize.getHeight(), height);

                        long durationUs = format.getLong(MediaFormat.KEY_DURATION);
                        assertTrue(
                                "Video duration too short: " + durationUs + "us",
                                durationUs > 400000); // Expect > 0.4s for 1.0s sleep
                        break;
                    }
                }
                assertTrue("No video track found in recorded file", foundVideoTrack);
            } finally {
                extractor.release();
                if (!DEBUG) {
                    outFile.delete();
                }
            }
        } finally {
            mediaRecorder.release();
        }
    }

    private class Camera1Listener
            implements SurfaceTexture.OnFrameAvailableListener, Camera.PictureCallback {

        private Object mFrameSignal = new Object();
        private boolean mGotFrame = false;

        public boolean waitForFrame() {
            synchronized (mFrameSignal) {
                boolean waited = false;
                while (!waited) {
                    try {
                        mFrameSignal.wait(WAIT_FOR_FRAMES_TIMEOUT_MS);
                        waited = true;
                    } catch (InterruptedException e) {
                        // Ignore
                    }
                }
                return mGotFrame;
            }
        }

        public void onFrameAvailable(SurfaceTexture s) {
            synchronized (mFrameSignal) {
                mGotFrame = true;
                mFrameSignal.notifyAll();
            }
        }

        private Object mPictureSignal = new Object();
        private boolean mGotPicture = false;
        private byte[] mPictureData = null;

        public byte[] waitForPicture() {
            Log.i(TAG, "waitForPicture called");
            synchronized (mPictureSignal) {
                boolean waited = false;
                while (!waited) {
                    try {
                        mPictureSignal.wait(WAIT_FOR_PICTURE_TIMEOUT_MS);
                        waited = true;
                        Log.i(TAG, "waitForPicture returned with mGotPicture = " + mGotPicture);
                    } catch (InterruptedException e) {
                        Log.e(TAG, "waitForPicture gets interrupted exception!");
                    }
                }
                return mPictureData;
            }
        }

        public void onPictureTaken(byte[] data, Camera camera) {
            Log.i(TAG, "onPictureTaken called");
            synchronized (mPictureSignal) {
                mPictureData = data;
                mGotPicture = true;
                mPictureSignal.notifyAll();
            }
        }
    }

    @Presubmit
    @Test
    public void testCamera1() throws Exception {
        int[] cameraIds = CameraUtils.deriveCameraIdsUnderTest();
        for (int i : cameraIds) {
            Camera camera = null;
            try {
                Log.i(TAG, "Testing android.hardware.Camera API for camera device " + i);

                camera = Camera.open(i);

                Camera1Listener listener = new Camera1Listener();

                SurfaceTexture st = new SurfaceTexture(/*random int*/ 5);
                st.setOnFrameAvailableListener(listener);

                camera.setPreviewTexture(st);
                camera.startPreview();

                assertTrue("No preview received from camera", listener.waitForFrame());

                camera.takePicture(null, null, listener);

                byte[] picture = listener.waitForPicture();

                assertNotNull("No still picture received from camera", picture);

                Bitmap b = BitmapFactory.decodeByteArray(picture, 0, picture.length);

                assertNotNull("Still picture could not be decoded into Bitmap", b);

            } finally {
                if (camera != null) {
                    camera.release();
                }
            }
        }
    }
}
