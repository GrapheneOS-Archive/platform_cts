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

package android.media.misc.cts;

import static androidx.heifwriter.AvifWriter.INPUT_MODE_BITMAP;
import static androidx.heifwriter.AvifWriter.INPUT_MODE_BUFFER;
import static androidx.heifwriter.AvifWriter.INPUT_MODE_SURFACE;
import static androidx.test.InstrumentationRegistry.getTargetContext;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assume.assumeTrue;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.media.MediaFormat;
import android.media.cts.InputSurface;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.platform.test.annotations.AppModeFull;
import android.util.Log;

import androidx.heifwriter.AvifWriter;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.RequiresDevice;
import androidx.test.filters.SmallTest;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.HashMap;
import java.util.Map;

/**
 * Test {@link AvifWriter}.
 */
@RunWith(AndroidJUnit4.class)
@SmallTest
@RequiresDevice
@AppModeFull(reason = "Instant apps cannot access the SD card")
public class AvifWriterTest extends ImageWriterTestBase {
    private static final String TAG = AvifWriterTest.class.getSimpleName();
    private static final boolean DEBUG = false;
    private static final boolean DUMP_YUV_INPUT = false;
    private static final String AVIFWRITER_INPUT = "heifwriter_input.heic";
    private static final String OUTPUT_FILENAME = "output.avif";
    private static final File TEST_DIR =
            new File(Environment.getExternalStorageDirectory(), "avifwriter_tests");
    private static final HashMap<Integer, String> IMAGES = new HashMap<Integer, String>();
    {
        IMAGES.put(R.raw.heifwriter_input, AVIFWRITER_INPUT);
    }

    @Before
    public void setUp() throws Exception {
        if (TEST_DIR.exists() && !TEST_DIR.isDirectory()) {
            TEST_DIR.delete();
        }
        if (!TEST_DIR.exists()) {
            TEST_DIR.mkdirs();
        }
        // Unpack test assets from APK onto external storage for file-based decoders.
        for (Map.Entry<Integer, String> image : IMAGES.entrySet()) {
            String outputPath = new File(TEST_DIR,
                    image.getValue()).getAbsolutePath();

            InputStream inputStream = null;
            FileOutputStream outputStream = null;
            try {
                inputStream = getTargetContext().getResources().openRawResource(image.getKey());
                outputStream = new FileOutputStream(outputPath);
                copy(inputStream, outputStream);
            } finally {
                closeQuietly(inputStream);
                closeQuietly(outputStream);
            }
        }

        HandlerThread handlerThread = new HandlerThread(
                "AvifEncoderThread", Process.THREAD_PRIORITY_FOREGROUND);
        handlerThread.start();
        mHandler = new Handler(handlerThread.getLooper());
    }

    @After
    public void tearDown() throws Exception {
        // Clean up temporary copies of test assets created in setUp().
        for (String imageFileName : IMAGES.values()) {
            File imageFile = new File(TEST_DIR, imageFileName);
            if (imageFile.exists()) {
                imageFile.delete();
            }
        }
        File outputFile = new File(TEST_DIR, OUTPUT_FILENAME);
        if (outputFile.exists()) {
            outputFile.delete();
        }
        if (TEST_DIR.exists()) {
            TEST_DIR.delete();
        }
    }

    @Test
    public void testInputBuffer_NoGrid_NoHandler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_BUFFER)
                .setUseGrid(false)
                .setUseHandler(false)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        doTestForVariousNumberImages(builder);
    }

    @Test
    public void testInputBuffer_Grid_NoHandler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_BUFFER)
                .setUseGrid(true)
                .setUseHandler(false)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        doTestForVariousNumberImages(builder);
    }

    @Test
    public void testInputBuffer_NoGrid_Handler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_BUFFER)
                .setUseGrid(false)
                .setUseHandler(true)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        doTestForVariousNumberImages(builder);
    }

    @Test
    public void testInputBuffer_Grid_Handler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_BUFFER)
                .setUseGrid(true)
                .setUseHandler(true)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        doTestForVariousNumberImages(builder);
    }

    @Test
    public void testInputSurface_NoGrid_NoHandler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_SURFACE)
                .setUseGrid(false)
                .setUseHandler(false)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        doTestForVariousNumberImages(builder);
    }

    @Test
    public void testInputSurface_Grid_NoHandler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_SURFACE)
                .setUseGrid(true)
                .setUseHandler(false)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        doTestForVariousNumberImages(builder);
    }

    @Test
    public void testInputSurface_NoGrid_Handler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_SURFACE)
                .setUseGrid(false)
                .setUseHandler(true)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        doTestForVariousNumberImages(builder);
    }

    @Test
    public void testInputSurface_Grid_Handler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_SURFACE)
                .setUseGrid(true)
                .setUseHandler(true)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        doTestForVariousNumberImages(builder);
    }

    @Test
    public void testInputBitmap_NoGrid_NoHandler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_BITMAP)
                .setUseGrid(false)
                .setUseHandler(false)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        for (String imageFileName : IMAGES.values()) {
            String inputPath = new File(TEST_DIR,
                    imageFileName).getAbsolutePath();
            doTestForVariousNumberImages(builder.setInputPath(inputPath));
        }
    }

    @Test
    public void testInputBitmap_Grid_NoHandler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_BITMAP)
                .setUseGrid(true)
                .setUseHandler(false)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        for (String imageFileName : IMAGES.values()) {
            String inputPath = new File(TEST_DIR,
                    imageFileName).getAbsolutePath();
            doTestForVariousNumberImages(builder.setInputPath(inputPath));
        }
    }

    @Test
    public void testInputBitmap_NoGrid_Handler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_BITMAP)
                .setUseGrid(false)
                .setUseHandler(true)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        for (String imageFileName : IMAGES.values()) {
            String inputPath = new File(TEST_DIR,
                    imageFileName).getAbsolutePath();
            doTestForVariousNumberImages(builder.setInputPath(inputPath));
        }
    }

    @Test
    public void testInputBitmap_Grid_Handler() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        TestConfig.Builder builder = new TestConfig.Builder()
                .setInputMode(INPUT_MODE_BITMAP)
                .setUseGrid(true)
                .setUseHandler(true)
                .setOutputLocation(TEST_DIR, OUTPUT_FILENAME);
        for (String imageFileName : IMAGES.values()) {
            String inputPath = new File(TEST_DIR,
                    imageFileName).getAbsolutePath();
            doTestForVariousNumberImages(builder.setInputPath(inputPath));
        }
    }

    @Test
    public void testCloseWithoutStart() throws Throwable {
        assumeTrue("no av1 encoder", hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1));

        final String outputPath = new File(TEST_DIR,
                OUTPUT_FILENAME).getAbsolutePath();
        AvifWriter avifWriter = new AvifWriter.Builder(
                outputPath, 1920, 1080, INPUT_MODE_SURFACE)
                .setGridEnabled(true)
                .setMaxImages(4)
                .setQuality(90)
                .setPrimaryIndex(0)
                .setHandler(mHandler)
                .build();

        avifWriter.close();
    }

    private void doTestForVariousNumberImages(TestConfig.Builder builder) throws Exception {
        builder.setHighBitDepthEnabled(false);
        builder.setNumImages(4);
        doTest(builder.setRotation(270).build());
        doTest(builder.setRotation(180).build());
        doTest(builder.setRotation(90).build());
        doTest(builder.setRotation(0).build());
        doTest(builder.setNumImages(1).build());
        doTest(builder.setNumImages(8).build());

        boolean is10BitSupported = (builder.mInputMode == INPUT_MODE_BUFFER)
                ? has10BitYuvEncoderForMime(MediaFormat.MIMETYPE_VIDEO_AV1)
                : is10BitEglSupported();

        if (is10BitSupported) {
            builder.setHighBitDepthEnabled(true);
            builder.setNumImages(4);
            doTest(builder.setRotation(270).build());
            doTest(builder.setRotation(180).build());
            doTest(builder.setRotation(90).build());
            doTest(builder.setRotation(0).build());
            doTest(builder.setNumImages(1).build());
            doTest(builder.setNumImages(8).build());
        } else {
            Log.i(TAG, "Skipping 10-bit tests as 10-bit is not supported for input mode "
                    + builder.mInputMode);
        }
    }

    private static byte[] sYuvData;

    private void doTest(final TestConfig config) throws Exception {
        final int width = config.mWidth;
        final int height = config.mHeight;
        final int actualNumImages = config.mActualNumImages;

        mInputIndex = 0;
        mHighBitDepthEnabled = config.mUseHighBitDepth;
        AvifWriter avifWriter = null;
        FileInputStream inputStream = null;
        FileOutputStream outputStream = null;
        String outputFileName;
        try {
            if (DEBUG) {
                Log.d(TAG, "started: " + config);
            }
            outputFileName = new File(TEST_DIR,
                    OUTPUT_FILENAME).getAbsolutePath();

            if(!mHighBitDepthEnabled){
                avifWriter =
                        new AvifWriter.Builder(outputFileName, width, height, config.mInputMode)
                        .setRotation(config.mRotation)
                        .setGridEnabled(config.mUseGrid)
                        .setMaxImages(config.mMaxNumImages)
                        .setQuality(config.mQuality)
                        .setPrimaryIndex(config.mMaxNumImages - 1)
                        .setHandler(config.mUseHandler ? mHandler : null)
                        .build();
            } else{
                avifWriter =
                        new AvifWriter.Builder(outputFileName, width, height, config.mInputMode)
                        .setRotation(config.mRotation)
                        .setGridEnabled(config.mUseGrid)
                        .setMaxImages(config.mMaxNumImages)
                        .setQuality(config.mQuality)
                        .setPrimaryIndex(config.mMaxNumImages - 1)
                        .setHandler(config.mUseHandler ? mHandler : null)
                        .setHighBitDepthEnabled(true)
                        .build();
            }

            if (config.mInputMode == INPUT_MODE_SURFACE) {
                mInputEglSurface = new InputSurface(avifWriter.getInputSurface(), mHighBitDepthEnabled);
            }

            avifWriter.start();

            if (config.mInputMode == INPUT_MODE_BUFFER) {
                if (!mHighBitDepthEnabled) {
                    if (sYuvData == null || sYuvData.length != width * height * 3 / 2) {
                        sYuvData = new byte[width * height * 3 / 2];
                    }
                } else {
                    if (sYuvData == null || sYuvData.length != width * height * 3) {
                        sYuvData = new byte[width * height * 3];
                    }
                }

                if (config.mInputPath != null) {
                    inputStream = new FileInputStream(config.mInputPath);
                }

                if (DUMP_YUV_INPUT) {
                    File outputFile = new File("/sdcard/input.yuv");
                    outputFile.createNewFile();
                    outputStream = new FileOutputStream(outputFile);
                }

                for (int i = 0; i < actualNumImages; i++) {
                    if (DEBUG) {
                        Log.d(TAG, "fillYuvBuffer: " + i);
                    }
                    fillYuvBuffer(i, sYuvData, width, height, inputStream);
                    if (DUMP_YUV_INPUT) {
                        Log.d(TAG, "@@@ dumping input YUV");
                        outputStream.write(sYuvData);
                    }
                    if (!mHighBitDepthEnabled) {
                        avifWriter.addYuvBuffer(ImageFormat.YUV_420_888, sYuvData);
                    } else {
                        avifWriter.addYuvBuffer(ImageFormat.YCBCR_P010, sYuvData);
                    }
                }
            } else if (config.mInputMode == INPUT_MODE_SURFACE) {
                // The input surface is a surface texture using single buffer mode, draws will be
                // blocked until onFrameAvailable is done with the buffer, which is dependant on
                // how fast MediaCodec processes them, which is further dependent on how fast the
                // MediaCodec callbacks are handled. We can't put draws on the same looper that
                // handles MediaCodec callback, it will cause deadlock.
                for (int i = 0; i < actualNumImages; i++) {
                    if (DEBUG) {
                        Log.d(TAG, "drawFrame: " + i);
                    }
                    drawFrame(width, height);
                }
                avifWriter.setInputEndOfStreamTimestamp(
                        1000 * computePresentationTime(actualNumImages - 1));
            } else if (config.mInputMode == INPUT_MODE_BITMAP) {
                if(!mHighBitDepthEnabled) {
                    Bitmap[] bitmaps = config.mBitmaps;
                    for (int i = 0; i < Math.min(bitmaps.length, actualNumImages); i++) {
                        if (DEBUG) {
                            Log.d(TAG, "addBitmap: " + i);
                        }
                        avifWriter.addBitmap(bitmaps[i]);
                        bitmaps[i].recycle();
                    }
                } else {
                    BitmapFactory.Options opt = new BitmapFactory.Options();
                    opt.inPreferredConfig = Bitmap.Config.RGBA_1010102;
                    InputStream inputStream10Bit = getTargetContext().getResources()
                            .openRawResource(R.raw.heifwriter_input10);
                    Bitmap bm = BitmapFactory.decodeStream(inputStream10Bit, null, opt);
                    assertNotNull(bm);
                    avifWriter.addBitmap(bm);
                    bm.recycle();
                }
            }

            avifWriter.stop(10000);
            // The test sets the primary index to the last image.
            // However, if we're testing early abort, the last image will not be
            // present and the muxer is supposed to set it to 0 by default.
            int expectedPrimary = config.mMaxNumImages - 1;
            int expectedImageCount = config.mMaxNumImages;
            if (actualNumImages < config.mMaxNumImages) {
                expectedPrimary = 0;
                expectedImageCount = actualNumImages;
            }
            verifyResult(outputFileName, width, height, config.mRotation, expectedImageCount,
                    expectedPrimary, config.mUseGrid, config.mInputMode == INPUT_MODE_SURFACE);
            if (DEBUG) {
                Log.d(TAG, "finished: PASS");
            }
        } finally {
            try {
                if (outputStream != null) {
                    outputStream.close();
                }
                if (inputStream != null) {
                    inputStream.close();
                }
            } catch (IOException e) {
                Log.w(TAG, "Failed to close stream", e);
            }

            if (avifWriter != null) {
                avifWriter.close();
                avifWriter = null;
            }
            if (mInputEglSurface != null) {
                // This also releases the surface from encoder.
                mInputEglSurface.release();
                mInputEglSurface = null;
            }
        }
    }
}