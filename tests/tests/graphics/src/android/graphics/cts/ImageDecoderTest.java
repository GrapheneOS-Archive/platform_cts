/*
 * Copyright (C) 2017 The Android Open Source Project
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

package android.graphics.cts;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorSpace;
import android.graphics.ImageDecoder;
import android.graphics.ImageDecoder.DecodeException;
import android.graphics.ImageDecoder.OnPartialImageListener;
import android.graphics.PixelFormat;
import android.graphics.PostProcessor;
import android.graphics.Rect;
import android.graphics.cts.utils.DecoderUtils;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.NinePatchDrawable;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.platform.test.annotations.DisabledOnRavenwood;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.platform.test.ravenwood.RavenwoodRule;
import android.util.DisplayMetrics;
import android.util.Size;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.test.InstrumentationRegistry;
import androidx.test.filters.LargeTest;
import androidx.test.filters.RequiresDevice;

import com.android.compatibility.common.util.BitmapUtils;
import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.MediaUtils;
import com.android.graphics.hwui.flags.Flags;

import com.google.testing.junit.testparameterinjector.TestParameter;
import com.google.testing.junit.testparameterinjector.TestParameterInjector;
import com.google.testing.junit.testparameterinjector.TestParameterValuesProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

@RunWith(TestParameterInjector.class)
public class ImageDecoderTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @TestParameter boolean mSandbox;

    @Before
    public void enableSandboxing() {
        if (mSandbox) {
            DecoderUtils.forceSandboxing();
        }
    }

    @After
    public void disableSandboxing() {
        DecoderUtils.disableSandboxing();
    }

    @After
    public void clearDefaultListeners() {
        ImageDecoder.setDefaultProcessListener(null);
        ImageDecoder.setDefaultThreadListener(null);
    }

    static final class Record {
        public final int resId;
        public final int width;
        public final int height;
        public final boolean isGray;
        public final boolean hasAlpha;
        public final String mimeType;
        public final ColorSpace colorSpace;
        public final String name;

        Record(int resId, int width, int height, String mimeType, boolean isGray,
                boolean hasAlpha, ColorSpace colorSpace) {
            this.resId    = resId;
            this.width    = width;
            this.height   = height;
            this.mimeType = mimeType;
            this.isGray   = isGray;
            this.hasAlpha = hasAlpha;
            this.colorSpace = colorSpace;

            Resources resources = InstrumentationRegistry.getTargetContext().getResources();
            this.name = resources.getResourceEntryName(resId);
        }

        @Override
        public String toString() {
            return this.name;
        }
    }

    // we could use value(val).withName("name"), but it is hard to extract just a list of the values
    // (some tests use a list of values but not via the parametarization framework)
    static final class NamedParam<T extends Object> {
        public String name;
        public T value;

        NamedParam(String name, T value) {
            this.value = value;
            this.name = name;
        }

        T getValue() {
            return value;
        }

        public String getName() {
            return name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private static class RecordProvider extends TestParameterValuesProvider {
        @Override
        public List<Record> provideValues(Context context) {
            return getRecords();
        }
    }

    private static class AssetRecordProvider extends TestParameterValuesProvider {
        @Override
        public List<AssetRecord> provideValues(Context context) {
            return getAssetRecords();
        }
    }

    private static final ColorSpace sSRGB = ColorSpace.get(ColorSpace.Named.SRGB);

    static List<Record> getRecords() {
        ArrayList<Record> records = new ArrayList<>(Arrays.asList(new Record[] {
                new Record(R.drawable.baseline_jpeg, 1280, 960, "image/jpeg", false, false, sSRGB),
                new Record(R.drawable.grayscale_jpg, 128, 128, "image/jpeg", true, false, sSRGB),
                new Record(R.drawable.png_test, 640, 480, "image/png", false, false, sSRGB),
                new Record(R.drawable.gif_test, 320, 240, "image/gif", false, false, sSRGB),
                new Record(R.drawable.bmp_test, 320, 240, "image/bmp", false, false, sSRGB),
                new Record(R.drawable.webp_test, 640, 480, "image/webp", false, false, sSRGB),
                new Record(R.drawable.google_chrome, 256, 256, "image/x-ico", false, true, sSRGB),
                new Record(R.drawable.color_wheel, 128, 128, "image/x-ico", false, true, sSRGB),
                new Record(R.raw.sample_1mp, 600, 338, "image/x-adobe-dng", false, false, sSRGB)
        }));
        if (ImageDecoder.isMimeTypeSupported("image/heif")) {
            // HEIF support is optional when HEVC decoder is not supported.
            records.add(new Record(R.raw.heifwriter_input, 1920, 1080, "image/heif", false, false,
                                   sSRGB));
            if (android.media.swcodec.flags.Flags.hevc400()) {
                records.add(
                        new Record(
                                R.raw.monochrome_heic, 212, 142, "image/heif", true, false, sSRGB));
            }
        }
        if (ImageDecoder.isMimeTypeSupported("image/avif")) {
            records.add(new Record(R.raw.avif_yuv_420_8bit, 120, 160, "image/avif", false, false,
                                   sSRGB));
        }
        return records;
    }


    // offset is how many bytes to offset the beginning of the image.
    // extra is how many bytes to append at the end.
    private static byte[] getAsByteArray(int resId, int offset, int extra) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        writeToStream(output, resId, offset, extra);
        return output.toByteArray();
    }

    static void writeToStream(OutputStream output, int resId, int offset, int extra) {
        InputStream input = getResources().openRawResource(resId);
        byte[] buffer = new byte[4096];
        int bytesRead;
        try {
            for (int i = 0; i < offset; ++i) {
                output.write(0);
            }

            while ((bytesRead = input.read(buffer)) != -1) {
                output.write(buffer, 0, bytesRead);
            }

            for (int i = 0; i < extra; ++i) {
                output.write(0);
            }

            input.close();
        } catch (IOException e) {
            fail();
        }
    }

    static byte[] getAsByteArray(int resId) {
        return getAsByteArray(resId, 0, 0);
    }

    private static ByteBuffer getAsByteBufferWrap(int resId) {
        byte[] buffer = getAsByteArray(resId);
        return ByteBuffer.wrap(buffer);
    }

    private static ByteBuffer getAsDirectByteBuffer(int resId) {
        byte[] buffer = getAsByteArray(resId);
        ByteBuffer byteBuffer = ByteBuffer.allocateDirect(buffer.length);
        byteBuffer.put(buffer);
        byteBuffer.position(0);
        return byteBuffer;
    }

    private static ByteBuffer getAsReadOnlyByteBuffer(int resId) {
        return getAsByteBufferWrap(resId).asReadOnlyBuffer();
    }

    private static File getAsFile(int resId) {
        File file = null;
        try {
            Context context = InstrumentationRegistry.getTargetContext();
            File dir = new File(context.getFilesDir(), "images");
            dir.mkdirs();
            file = new File(dir, "test_file" + resId);
            if (!file.createNewFile() && !file.exists()) {
                fail("Failed to create new File!");
            }

            FileOutputStream output = new FileOutputStream(file);
            writeToStream(output, resId, 0, 0);
            output.close();

        } catch (IOException e) {
            fail("Failed with exception " + e);
            return null;
        }
        return file;
    }

    private static Uri getAsFileUri(int resId) {
        return Uri.fromFile(getAsFile(resId));
    }

    private static Uri getAsContentUri(int resId) {
        Context context = InstrumentationRegistry.getTargetContext();
        return FileProvider.getUriForFile(context,
                "android.graphics.cts.fileprovider", getAsFile(resId));
    }

    private static Callable<AssetFileDescriptor> getAsCallable(int resId) {
        final Context context = InstrumentationRegistry.getTargetContext();
        return () -> {
            try {
                return context.getResources().openRawResourceFd(resId);
            } catch (Resources.NotFoundException e) {
                // Compressed assets, extract and get fd
                var file = getAsFile(resId);
                var fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                return new AssetFileDescriptor(fd, 0, file.length());
            }
        };
    }

    private interface SourceCreator extends IntFunction<ImageDecoder.Source> {};

    private static List<NamedParam<SourceCreator>> sNamedSourceCreators = Arrays.asList(
           new NamedParam<SourceCreator>("ByteArray",
                   resId -> ImageDecoder.createSource(getAsByteArray(resId))),
           new NamedParam<SourceCreator>("ByteBufferWrap",
                   resId -> ImageDecoder.createSource(getAsByteBufferWrap(resId))),
           new NamedParam<SourceCreator>("DirectByteBuffer",
                   resId -> ImageDecoder.createSource(getAsDirectByteBuffer(resId))),
           new NamedParam<SourceCreator>("ReadOnlyByteBuffer",
                   resId -> ImageDecoder.createSource(getAsReadOnlyByteBuffer(resId))),
           new NamedParam<SourceCreator>("File",
                   resId -> ImageDecoder.createSource(getAsFile(resId))),
           new NamedParam<SourceCreator>("Callable",
                   resId -> ImageDecoder.createSource(getAsCallable(resId))));

    private List<SourceCreator> mCreators = sNamedSourceCreators.stream()
            .map(NamedParam::getValue)
            .collect(Collectors.toList());

    // Return a single Creator for simple tests.
    private static SourceCreator getCreator() {
        return sNamedSourceCreators.get(0).value;
    }

    private interface UriCreator extends IntFunction<Uri> {};

    private static class UriCreatorProvider extends TestParameterValuesProvider {
        @Override
        public List<?> provideValues(Context context) {
            return Arrays.asList(
                value((UriCreator) resId -> Utils.getAsResourceUri(resId))
                    .withName("ResourseUri"),
                value((UriCreator) resId -> getAsFileUri(resId)).withName("FileUri"),
                value((UriCreator) resId -> getAsContentUri(resId)).withName("ContentUri"));
        }
    }

    @Test
    @RequiresDevice
    public void testDecode10BitHeif() {
        assumeTrue("HEIF is not supported on this device, skip this test.",
                ImageDecoder.isMimeTypeSupported("image/heif"));
        assumeTrue("No 10-bit HEVC decoder, skip the test.", has10BitHEVCDecoder());

        Bitmap.Config expectedConfig = Bitmap.Config.RGBA_1010102;

        // Even if the device advertises that 10 bits profile is supported, the output
        // format might not be CPU readable, but the video can still be displayed. When the
        // hevc decoder doesn't support YUVP010 format, then the color type of output falls back
        // to RGBA_8888 automatically.
        if (!hasHEVCDecoderSupportsYUVP010()) {
            expectedConfig = Bitmap.Config.ARGB_8888;
        }

        try {
            Bitmap bm = decodeUnscaledBitmap(R.raw.heifimage_10bit, (decoder, info, source) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            assertNotNull(bm);
            assertEquals(4096, bm.getWidth());
            assertEquals(3072, bm.getHeight());
            assertEquals(expectedConfig, bm.getConfig());
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    @RequiresFlagsEnabled(android.media.swcodec.flags.Flags.FLAG_HEVC_400)
    @RequiresDevice
    public void testDecodeMonochromeHeic() {
        assumeTrue(
                "HEIF is not supported on this device, skip this test.",
                ImageDecoder.isMimeTypeSupported("image/heif"));

        try {
            Bitmap bm =
                    decodeUnscaledBitmap(
                            R.raw.monochrome_heic,
                            (decoder, info, source) -> {
                                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                            });
            assertNotNull(bm);
            assertEquals(212, bm.getWidth());
            assertEquals(142, bm.getHeight());
            assertEquals(Bitmap.Config.ARGB_8888, bm.getConfig());

            // Verify corner and center pixels are monochrome (R == G == B)
            int pixel1 = bm.getPixel(0, 0);
            assertEquals(Color.red(pixel1), Color.green(pixel1));
            assertEquals(Color.red(pixel1), Color.blue(pixel1));

            int pixel2 = bm.getPixel(100, 70);
            assertEquals(Color.red(pixel2), Color.green(pixel2));
            assertEquals(Color.red(pixel2), Color.blue(pixel2));

            int pixel3 = bm.getPixel(211, 141);
            assertEquals(Color.red(pixel3), Color.green(pixel3));
            assertEquals(Color.red(pixel3), Color.blue(pixel3));
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    @CddTest(requirements = {"5.1.5/C-0-7"})
    @RequiresDevice
    public void testDecode10BitAvif() {
        assumeTrue("AVIF is not supported on this device, skip this test.",
                ImageDecoder.isMimeTypeSupported("image/avif"));

        try {
            Bitmap bm = decodeUnscaledBitmap(R.raw.avif_yuv_420_10bit, (decoder, info, source) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            assertNotNull(bm);
            assertEquals(120, bm.getWidth());
            assertEquals(160, bm.getHeight());
            assertEquals(Bitmap.Config.RGBA_1010102, bm.getConfig());
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    @RequiresDevice
    public void testDecode10BitAvifHdrWithPqColorSpace() {
        assumeTrue(
                "AVIF is not supported on this device, skip this test.",
                ImageDecoder.isMimeTypeSupported("image/avif"));

        try {
            Bitmap bm =
                    decodeUnscaledBitmap(
                            R.raw.avif_yuv_420_10bit_pq,
                            (decoder, info, source) -> {
                                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                            });
            assertNotNull(bm);
            assertEquals(120, bm.getWidth());
            assertEquals(160, bm.getHeight());
            assertEquals(Bitmap.Config.RGBA_1010102, bm.getConfig());
            assertEquals(ColorSpace.get(ColorSpace.Named.BT2020_PQ), bm.getColorSpace());
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    @RequiresDevice
    public void testDecode10BitAvifHdrWithHlgColorSpace() {
        assumeTrue(
                "AVIF is not supported on this device, skip this test.",
                ImageDecoder.isMimeTypeSupported("image/avif"));

        try {
            Bitmap bm =
                    decodeUnscaledBitmap(
                            R.raw.avif_yuv_420_10bit_hlg,
                            (decoder, info, source) -> {
                                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                            });
            assertNotNull(bm);
            assertEquals(120, bm.getWidth());
            assertEquals(160, bm.getHeight());
            assertEquals(Bitmap.Config.RGBA_1010102, bm.getConfig());
            assertEquals(ColorSpace.get(ColorSpace.Named.BT2020_HLG), bm.getColorSpace());
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    private Bitmap decodeUnscaledBitmap(
            int resId, ImageDecoder.OnHeaderDecodedListener listener) throws IOException {
        // For tests which rely on ImageDecoder *not* scaling to account for density.
        // Temporarily change the DisplayMetrics to prevent that scaling.
        Resources res = getResources();
        final int originalDensity = res.getDisplayMetrics().densityDpi;
        res.getDisplayMetrics().densityDpi = DisplayMetrics.DENSITY_DEFAULT;

        try {
            ImageDecoder.Source src = ImageDecoder.createSource(res, resId);
            assertNotNull(src);
            return ImageDecoder.decodeBitmap(src, listener);
        } finally {
            res.getDisplayMetrics().densityDpi = originalDensity;
        }
    }

    @Test
    @RequiresDevice
    public void testDecode10BitHeifWithLowRam() {
        assumeTrue("HEIF is not supported on this device, skip this test.",
                ImageDecoder.isMimeTypeSupported("image/heif"));
        assumeTrue("No 10-bit HEVC decoder, skip the test.", has10BitHEVCDecoder());
        try {
            Bitmap bm = decodeUnscaledBitmap(R.raw.heifimage_10bit, (decoder, info, source) -> {
                decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM);
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            assertNotNull(bm);
            assertEquals(4096, bm.getWidth());
            assertEquals(3072, bm.getHeight());
            assertEquals(Bitmap.Config.RGB_565, bm.getConfig());
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    @CddTest(requirements = {"5.1.5/C-0-7"})
    @RequiresDevice
    public void testDecode10BitAvifWithLowRam() {
        assumeTrue("AVIF is not supported on this device, skip this test.",
                ImageDecoder.isMimeTypeSupported("image/avif"));

        ImageDecoder.Source src = ImageDecoder.createSource(getResources(),
                R.raw.avif_yuv_420_10bit);
        assertNotNull(src);
        try {
            Bitmap bm = decodeUnscaledBitmap(R.raw.avif_yuv_420_10bit, (decoder, info, source) -> {
                decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM);
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            assertNotNull(bm);
            assertEquals(120, bm.getWidth());
            assertEquals(160, bm.getHeight());
            assertEquals(Bitmap.Config.RGB_565, bm.getConfig());
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    @DisabledOnRavenwood(blockedBy = ContentResolver.class)
    public void testUris(@TestParameter(valuesProvider = RecordProvider.class) Record record,
                         @TestParameter(valuesProvider = UriCreatorProvider.class) UriCreator f) {
        int resId = record.resId;
        String name = record.name;
        ImageDecoder.Source src = null;
        Uri uri = f.apply(resId);
        String fullName = name + ": " + uri.toString();
        src = ImageDecoder.createSource(getContentResolver(), uri);

        assertNotNull("failed to create Source for " + fullName, src);
        try {
            Drawable d = ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setOnPartialImageListener((e) -> {
                    fail("error for image " + fullName + ":\n" + e);
                    return false;
                });
            });
            assertNotNull("failed to create drawable for " + fullName, d);
        } catch (IOException e) {
            fail("exception for image " + fullName + ":\n" + e);
        }
    }

    private static Resources getResources() {
        return InstrumentationRegistry.getTargetContext().getResources();
    }

    private static ContentResolver getContentResolver() {
        return InstrumentationRegistry.getTargetContext().getContentResolver();
    }

    @Test
    public void testInfo(@TestParameter(valuesProvider = RecordProvider.class) Record record) {
        for (SourceCreator f : mCreators) {
            ImageDecoder.Source src = f.apply(record.resId);
            assertNotNull(src);
            try {
                ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                    assertEquals(record.width,  info.getSize().getWidth());
                    assertEquals(record.height, info.getSize().getHeight());
                    assertEquals(record.mimeType, info.getMimeType());
                    assertSame(record.colorSpace, info.getColorSpace());
                });
            } catch (IOException e) {
                fail("Failed " + Utils.getAsResourceUri(record.resId) + " with exception " + e);
            }
        }
    }

    @Test
    public void testDecodeDrawable(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        for (SourceCreator f : mCreators) {
            ImageDecoder.Source src = f.apply(record.resId);
            assertNotNull(src);

            try {
                Drawable drawable = ImageDecoder.decodeDrawable(src);
                assertNotNull(drawable);
                assertEquals(record.width,  drawable.getIntrinsicWidth());
                assertEquals(record.height, drawable.getIntrinsicHeight());
            } catch (IOException e) {
                fail("Failed with exception " + e);
            }
        }
    }

    @Test
    public void testDecodeBitmap(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        for (SourceCreator f : mCreators) {
            ImageDecoder.Source src = f.apply(record.resId);
            assertNotNull(src);

            try {
                Bitmap bm = ImageDecoder.decodeBitmap(src);
                assertNotNull(bm);
                assertEquals(record.width, bm.getWidth());
                assertEquals(record.height, bm.getHeight());
                assertFalse(bm.isMutable());
                // FIXME: This may change for small resources, etc.
                if (Utils.isHardwareBufferSupported()) {
                    assertEquals(Bitmap.Config.HARDWARE, bm.getConfig());
                }
            } catch (IOException e) {
                fail("Failed with exception " + e);
            }
        }
    }

    // Return a single Record for simple tests.
    private static Record getRecord() {
        return getRecords().get(0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testSetBogusAllocator() {
        ImageDecoder.Source src = getCreator().apply(getRecord().resId);
        try {
            ImageDecoder.decodeBitmap(src, (decoder, info, s) -> decoder.setAllocator(15));
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    private static final List<NamedParam<Integer>> ALLOCATORS = Arrays.asList(
                new NamedParam<Integer>("ALLOCATOR_SOFTWARE",
                                            ImageDecoder.ALLOCATOR_SOFTWARE),
                new NamedParam<Integer>("ALLOCATOR_SHARED_MEMORY",
                                            ImageDecoder.ALLOCATOR_SHARED_MEMORY),
                new NamedParam<Integer>("ALLOCATOR_HARDWARD",
                                            ImageDecoder.ALLOCATOR_HARDWARE),
                new NamedParam<Integer>("ALLOCATOR_DEFAULT",
                                            ImageDecoder.ALLOCATOR_DEFAULT));

    private static class AllocatorProvider extends TestParameterValuesProvider {
        @Override
        public List<?> provideValues(Context context) {
            return ALLOCATORS;
        }
    }

    private static class CropTestResourceProvider extends TestParameterValuesProvider {
        @Override
        public List<?> provideValues(Context context) {
            return Arrays.asList(
                value(R.drawable.png_test).withName("png_test"),
                value(R.drawable.baseline_jpeg).withName("baseline_jpeg"));
        }
    }

    private static class SourceCreatorProvider extends TestParameterValuesProvider {
        @Override
        public List<NamedParam<SourceCreator>> provideValues(Context context) {
            return sNamedSourceCreators;
        }
    }

    @Test
    public void testGetAllocator() {
        final int resId = getRecord().resId;
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                assertEquals(ImageDecoder.ALLOCATOR_DEFAULT, decoder.getAllocator());
                for (NamedParam<Integer> a : ALLOCATORS) {
                    decoder.setAllocator(a.value);
                    assertEquals((int) a.value, decoder.getAllocator());
                }
            });
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(resId) + " with exception " + e);
        }
    }

    @Test
    public void testSetAllocatorDecodeBitmap(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record,
                    @TestParameter(valuesProvider = AllocatorProvider.class) NamedParam<Integer> a,
                    @TestParameter boolean doCrop, @TestParameter boolean doScale) {
        int allocator = a.value;
        if (!Utils.isHardwareBufferSupported()) {
            assumeTrue(
                    "Ravenwood only support software allocator",
                    allocator == ImageDecoder.ALLOCATOR_SOFTWARE);
        }

        class Listener implements ImageDecoder.OnHeaderDecodedListener {
            public int allocator;
            public boolean doCrop;
            public boolean doScale;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                decoder.setAllocator(allocator);
                if (doScale) {
                    decoder.setTargetSampleSize(2);
                }
                if (doCrop) {
                    decoder.setCrop(new Rect(1, 1, info.getSize().getWidth()  / 2 - 1,
                                                   info.getSize().getHeight() / 2 - 1));
                }
            }
        };

        Listener l = new Listener();
        l.doCrop = doCrop;
        l.doScale = doScale;
        l.allocator = allocator;

        Bitmap bm = null;
        try {
            bm = decodeUnscaledBitmap(record.resId, l);
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(record.resId)
                    + " with exception " + e);
        }
        assertNotNull(bm);

        switch (allocator) {
            case ImageDecoder.ALLOCATOR_SHARED_MEMORY:
                // For a Bitmap backed by shared memory, asShared will return
                // the same Bitmap.
                assertSame(bm, bm.asShared());

                // fallthrough
            case ImageDecoder.ALLOCATOR_SOFTWARE:
                assertNotEquals(Bitmap.Config.HARDWARE, bm.getConfig());

                if (!doScale && !doCrop) {
                    Resources res = getResources();
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inScaled = false;
                    Bitmap reference = BitmapFactory.decodeResource(res,
                            record.resId, options);
                    assertNotNull(reference);
                    assertTrue(BitmapUtils.compareBitmaps(bm, reference));
                }
                break;
            default:
                String name = Utils.getAsResourceUri(record.resId).toString();
                assertEquals("image " + name + "; allocator: " + allocator,
                             Bitmap.Config.HARDWARE, bm.getConfig());
                break;
        }
    }

    @Test
    public void testGetUnpremul() {
        final int resId = getRecord().resId;
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                assertFalse(decoder.isUnpremultipliedRequired());

                decoder.setUnpremultipliedRequired(true);
                assertTrue(decoder.isUnpremultipliedRequired());

                decoder.setUnpremultipliedRequired(false);
                assertFalse(decoder.isUnpremultipliedRequired());
            });
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(resId) + " with exception " + e);
        }
    }

    @Test
    public void testUnpremul() {
        int[] resIds = new int[] { R.drawable.png_test, R.drawable.alpha };
        boolean[] hasAlpha = new boolean[] { false,     true };
        for (int i = 0; i < resIds.length; ++i) {
            for (SourceCreator f : mCreators) {
                // Normal decode
                ImageDecoder.Source src = f.apply(resIds[i]);
                assertNotNull(src);

                try {
                    Bitmap normal = ImageDecoder.decodeBitmap(src);
                    assertNotNull(normal);
                    assertEquals(normal.hasAlpha(), hasAlpha[i]);
                    assertEquals(normal.isPremultiplied(), hasAlpha[i]);

                    // Require unpremul
                    src = f.apply(resIds[i]);
                    assertNotNull(src);

                    Bitmap unpremul = ImageDecoder.decodeBitmap(src,
                            (decoder, info, s) -> decoder.setUnpremultipliedRequired(true));
                    assertNotNull(unpremul);
                    assertEquals(unpremul.hasAlpha(), hasAlpha[i]);
                    assertFalse(unpremul.isPremultiplied());
                } catch (IOException e) {
                    fail("Failed with exception " + e);
                }
            }
        }
    }

    @Test
    public void testGetPostProcessor() {
        PostProcessor[] processors = new PostProcessor[] {
                (canvas) -> PixelFormat.UNKNOWN,
                (canvas) -> PixelFormat.UNKNOWN,
                null,
        };
        final int resId = getRecord().resId;
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                assertNull(decoder.getPostProcessor());

                for (PostProcessor pp : processors) {
                    decoder.setPostProcessor(pp);
                    assertSame(pp, decoder.getPostProcessor());
                }
            });
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(resId) + " with exception " + e);
        }
    }

    @Test
    public void testPostProcessor(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        class Listener implements ImageDecoder.OnHeaderDecodedListener {
            public boolean requireSoftware;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                if (requireSoftware) {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                }
                decoder.setPostProcessor((canvas) -> {
                    canvas.drawColor(Color.BLACK);
                    return PixelFormat.OPAQUE;
                });
            }
        };
        Listener l = new Listener();
        boolean trueFalse[] = new boolean[] { true, false };
        ImageDecoder.Source src = ImageDecoder.createSource(getResources(), record.resId);
        assertNotNull(src);
        for (boolean requireSoftware : trueFalse) {
            if (!Utils.isHardwareBufferSupported() && !requireSoftware) {
                continue;
            }

            l.requireSoftware = requireSoftware;

            Bitmap bitmap = null;
            try {
                bitmap = ImageDecoder.decodeBitmap(src, l);
            } catch (IOException e) {
                fail("Failed with exception " + e);
            }
            assertNotNull(bitmap);
            assertFalse(bitmap.isMutable());
            if (requireSoftware) {
                assertNotEquals(Bitmap.Config.HARDWARE, bitmap.getConfig());
                for (int x = 0; x < bitmap.getWidth(); ++x) {
                    for (int y = 0; y < bitmap.getHeight(); ++y) {
                        int color = bitmap.getPixel(x, y);
                        assertEquals("pixel at (" + x + ", " + y + ") does not match!",
                                color, Color.BLACK);
                    }
                }
            } else {
                assertEquals(bitmap.getConfig(), Bitmap.Config.HARDWARE);
            }
        }
    }

    @Test
    public void testNinepatchWithDensityNone() {
        Resources res = getResources();
        TypedValue value = new TypedValue();
        InputStream is = res.openRawResource(R.drawable.ninepatch_nodpi, value);
        // This does not call ImageDecoder directly because this entry point is not public.
        Drawable dr = Drawable.createFromResourceStream(res, value, is, null, null);
        assertNotNull(dr);
        assertEquals(5, dr.getIntrinsicWidth());
        assertEquals(5, dr.getIntrinsicHeight());
    }

    @Test
    public void testPostProcessorOverridesNinepatch() {
        class Listener implements ImageDecoder.OnHeaderDecodedListener {
            public boolean requireSoftware;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                if (requireSoftware) {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                }
                decoder.setPostProcessor((c) -> PixelFormat.UNKNOWN);
            }
        };
        Listener l = new Listener();
        int resIds[] = new int[] { R.drawable.ninepatch_0,
                                   R.drawable.ninepatch_1 };
        boolean trueFalse[] = new boolean[] { true, false };
        for (int resId : resIds) {
            for (SourceCreator f : mCreators) {
                for (boolean requireSoftware : trueFalse) {
                    l.requireSoftware = requireSoftware;
                    ImageDecoder.Source src = f.apply(resId);
                    try {
                        Drawable drawable = ImageDecoder.decodeDrawable(src, l);
                        assertFalse(drawable instanceof NinePatchDrawable);

                        src = f.apply(resId);
                        Bitmap bm = ImageDecoder.decodeBitmap(src, l);
                        assertNull(bm.getNinePatchChunk());
                    } catch (IOException e) {
                        fail("Failed with exception " + e);
                    }
                }
            }
        }
    }

    @Test
    public void testPostProcessorAndMadeOpaque() {
        class Listener implements ImageDecoder.OnHeaderDecodedListener {
            public boolean requireSoftware;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                if (requireSoftware) {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                }
                decoder.setPostProcessor((c) -> PixelFormat.OPAQUE);
            }
        };
        Listener l = new Listener();
        boolean trueFalse[] = new boolean[] { true, false };
        int resIds[] = new int[] { R.drawable.alpha, R.drawable.google_logo_2 };
        for (int resId : resIds) {
            for (SourceCreator f : mCreators) {
                for (boolean requireSoftware : trueFalse) {
                    l.requireSoftware = requireSoftware;
                    ImageDecoder.Source src = f.apply(resId);
                    try {
                        Bitmap bm = ImageDecoder.decodeBitmap(src, l);
                        assertFalse(bm.hasAlpha());
                        assertFalse(bm.isPremultiplied());
                    } catch (IOException e) {
                        fail("Failed with exception " + e);
                    }
                }
            }
        }
    }

    @Test
    public void testPostProcessorAndAddedTransparency(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        class Listener implements ImageDecoder.OnHeaderDecodedListener {
            public boolean requireSoftware;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                if (requireSoftware) {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                }
                decoder.setPostProcessor((c) -> PixelFormat.TRANSLUCENT);
            }
        };
        Listener l = new Listener();
        boolean trueFalse[] = new boolean[] { true, false };
        for (SourceCreator f : mCreators) {
            for (boolean requireSoftware : trueFalse) {
                l.requireSoftware = requireSoftware;
                ImageDecoder.Source src = f.apply(record.resId);
                try {
                    Bitmap bm = ImageDecoder.decodeBitmap(src, l);
                    assertTrue(bm.hasAlpha());
                    assertTrue(bm.isPremultiplied());
                } catch (IOException e) {
                    fail("Failed with exception " + e);
                }
            }
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void testPostProcessorTRANSPARENT() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.png_test);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setPostProcessor((c) -> PixelFormat.TRANSPARENT);
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void testPostProcessorInvalidReturn() {
        ImageDecoder.Source src = getCreator().apply(getRecord().resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setPostProcessor((c) -> 42);
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testPostProcessorAndUnpremul() {
        ImageDecoder.Source src = getCreator().apply(getRecord().resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setUnpremultipliedRequired(true);
                decoder.setPostProcessor((c) -> PixelFormat.UNKNOWN);
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    public void testPostProcessorAndScale(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        class PostProcessorWithSize implements PostProcessor {
            public int width;
            public int height;
            @Override
            public int onPostProcess(Canvas canvas) {
                return PixelFormat.UNKNOWN;
            };
        };
        final PostProcessorWithSize pp = new PostProcessorWithSize();
        pp.width =  record.width  / 2;
        pp.height = record.height / 2;
        for (SourceCreator f : mCreators) {
            ImageDecoder.Source src = f.apply(record.resId);
            try {
                Drawable drawable = ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                    decoder.setTargetSize(pp.width, pp.height);
                    decoder.setPostProcessor(pp);
                });
                assertEquals(pp.width,  drawable.getIntrinsicWidth());
                assertEquals(pp.height, drawable.getIntrinsicHeight());
            } catch (IOException e) {
                fail("Failed " + Utils.getAsResourceUri(record.resId) + " with exception " + e);
            }
        }
    }

    private void checkSampleSize(String name, int originalDimension, int sampleSize, int result) {
        if (originalDimension % sampleSize == 0) {
            assertEquals("Mismatch for " + name + ": " + originalDimension + " / " + sampleSize
                         + " != " + result, originalDimension / sampleSize, result);
        } else if (originalDimension <= sampleSize) {
            assertEquals(1, result);
        } else {
            // Rounding may result in differences.
            int size = result * sampleSize;
            assertTrue("Rounding mismatch for " + name + ": " + originalDimension + " / "
                       + sampleSize + " = " + result,
                       Math.abs(size - originalDimension) < sampleSize);
        }
    }

    @Test
    public void testSampleSize(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        final String name = Utils.getAsResourceUri(record.resId).toString();
        for (int sampleSize : new int[] { 2, 3, 4, 8, 32 }) {
            ImageDecoder.Source src = getCreator().apply(record.resId);
            try {
                Drawable dr = ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                    decoder.setTargetSampleSize(sampleSize);
                });

                checkSampleSize(name, record.width, sampleSize, dr.getIntrinsicWidth());
                checkSampleSize(name, record.height, sampleSize, dr.getIntrinsicHeight());
            } catch (IOException e) {
                fail("Failed " + name + " with exception " + e);
            }
        }
    }

    private interface SampleSizeSupplier extends ToIntFunction<Size> {};

    @Test
    public void testLargeSampleSize(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        ImageDecoder.Source src = getCreator().apply(record.resId);
        for (SampleSizeSupplier supplySampleSize : new SampleSizeSupplier[] {
                (size) -> size.getWidth(),
                (size) -> size.getWidth() + 5,
                (size) -> size.getWidth() * 5,
        }) {
            try {
                Drawable dr = ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                    int sampleSize = supplySampleSize.applyAsInt(info.getSize());
                    decoder.setTargetSampleSize(sampleSize);
                });
                assertEquals(1, dr.getIntrinsicWidth());
            } catch (Exception e) {
                String file = Utils.getAsResourceUri(record.resId).toString();
                fail("Failed to decode " + file + " with exception " + e);
            }
        }
    }

    @Test
    @DisabledOnRavenwood(blockedBy = AnimatedImageDrawable.class)
    public void testResizeTransparency() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.animated);
        Drawable dr = null;
        try {
            dr = ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                Size size = info.getSize();
                decoder.setTargetSize(size.getWidth() - 5, size.getHeight() - 5);
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }

        final int width = dr.getIntrinsicWidth();
        final int height = dr.getIntrinsicHeight();

        // Draw to a fully transparent Bitmap. Pixels that are transparent in the image will be
        // transparent.
        Bitmap normal = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        {
            Canvas canvas = new Canvas(normal);
            dr.draw(canvas);
        }

        // Draw to a BLUE Bitmap. Any pixels that are transparent in the image remain BLUE.
        Bitmap blended = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        {
            Canvas canvas = new Canvas(blended);
            canvas.drawColor(Color.BLUE);
            dr.draw(canvas);
        }

        boolean hasTransparency = false;
        for (int i = 0; i < width; ++i) {
            for (int j = 0; j < height; ++j) {
                int normalColor = normal.getPixel(i, j);
                int blendedColor = blended.getPixel(i, j);
                if (normalColor == Color.TRANSPARENT) {
                    hasTransparency = true;
                    assertEquals(Color.BLUE, blendedColor);
                } else if (Color.alpha(normalColor) == 255) {
                    assertEquals(normalColor, blendedColor);
                }
            }
        }

        // Verify that the image has transparency. Otherwise the test is not useful.
        assertTrue(hasTransparency);
    }

    @Test
    public void testGetOnPartialImageListener() {
        OnPartialImageListener[] listeners = new OnPartialImageListener[] {
                (e) -> true,
                (e) -> false,
                null,
        };

        final int resId = getRecord().resId;
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                assertNull(decoder.getOnPartialImageListener());

                for (OnPartialImageListener l : listeners) {
                    decoder.setOnPartialImageListener(l);
                    assertSame(l, decoder.getOnPartialImageListener());
                }
            });
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(resId) + " with exception " + e);
        }
    }

    @Test
    public void testEarlyIncomplete() {
        byte[] bytes = getAsByteArray(R.raw.basi6a16);
        // This is too early to create a partial image, so we throw the Exception
        // without calling the listener.
        int truncatedLength = 49;
        ImageDecoder.Source src = ImageDecoder.createSource(
                ByteBuffer.wrap(bytes, 0, truncatedLength));
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setOnPartialImageListener((e) -> {
                    fail("No need to call listener; no partial image to display!"
                            + " Exception: " + e);
                    return false;
                });
            });
        } catch (DecodeException e) {
            assertEquals(DecodeException.SOURCE_INCOMPLETE, e.getError());
            assertSame(src, e.getSource());
        } catch (IOException ioe) {
            fail("Threw some other exception: " + ioe);
        }
    }

    private class ExceptionStream extends InputStream {
        private final InputStream mInputStream;
        private final int mExceptionPosition;
        int mPosition;

        ExceptionStream(int resId, int exceptionPosition) {
            mInputStream = getResources().openRawResource(resId);
            mExceptionPosition = exceptionPosition;
            mPosition = 0;
        }

        @Override
        public int read() throws IOException {
            if (mPosition >= mExceptionPosition) {
                throw new IOException();
            }

            int value = mInputStream.read();
            mPosition++;
            return value;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (mPosition + len <= mExceptionPosition) {
                final int bytesRead = mInputStream.read(b, off, len);
                mPosition += bytesRead;
                return bytesRead;
            }

            len = mExceptionPosition - mPosition;
            mPosition += mInputStream.read(b, off, len);
            throw new IOException();
        }
    }

    @Test
    @DisabledOnRavenwood(blockedBy = AnimatedImageDrawable.class)
    public void testExceptionInStream() throws Throwable {
        InputStream is = new ExceptionStream(R.drawable.animated, 27570);
        ImageDecoder.Source src = ImageDecoder.createSource(getResources(), is,
                Bitmap.DENSITY_NONE);
        Drawable dr = null;
        try {
            dr = ImageDecoder.decodeDrawable(src);
            fail("Expected to throw an exception!");
        } catch (IOException ioe) {
            assertTrue(ioe instanceof DecodeException);
            DecodeException decodeException = (DecodeException) ioe;
            assertEquals(DecodeException.SOURCE_EXCEPTION, decodeException.getError());
            Throwable throwable = decodeException.getCause();
            assertNotNull(throwable);
            assertTrue(throwable instanceof IOException);
        }
        assertNull(dr);
    }

    @Test
    public void testOnPartialImage(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        class PartialImageCallback implements OnPartialImageListener {
            public boolean wasCalled;
            public boolean returnDrawable;
            public ImageDecoder.Source source;
            @Override
            public boolean onPartialImage(DecodeException e) {
                wasCalled = true;
                assertEquals(DecodeException.SOURCE_INCOMPLETE, e.getError());
                assertSame(source, e.getSource());
                return returnDrawable;
            }
        };
        final PartialImageCallback callback = new PartialImageCallback();
        boolean abortDecode[] = new boolean[] { true, false };
        byte[] bytes = getAsByteArray(record.resId);
        int truncatedLength = bytes.length / 2;
        if (record.mimeType.equals("image/x-ico")
                || record.mimeType.equals("image/x-adobe-dng")
                || record.mimeType.equals("image/heif")
                || record.mimeType.equals("image/avif")) {
            // FIXME (scroggo): Some codecs currently do not support incomplete images.
            return;
        }
        if (record.resId == R.drawable.grayscale_jpg) {
            // FIXME (scroggo): This is a progressive jpeg. If Skia switches to
            // decoding jpegs progressively, this image can be partially decoded.
            return;
        }
        for (boolean abort : abortDecode) {
            ImageDecoder.Source src = ImageDecoder.createSource(
                    ByteBuffer.wrap(bytes, 0, truncatedLength));
            callback.wasCalled = false;
            callback.returnDrawable = !abort;
            callback.source = src;
            try {
                Drawable drawable = ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                    decoder.setOnPartialImageListener(callback);
                });
                assertFalse(abort);
                assertNotNull(drawable);
                assertEquals(record.width,  drawable.getIntrinsicWidth());
                assertEquals(record.height, drawable.getIntrinsicHeight());
            } catch (IOException e) {
                assertTrue(abort);
            }
            assertTrue(callback.wasCalled);
        }

        // null listener behaves as if onPartialImage returned false.
        ImageDecoder.Source src = ImageDecoder.createSource(
                ByteBuffer.wrap(bytes, 0, truncatedLength));
        try {
            ImageDecoder.decodeDrawable(src);
            fail("Should have thrown an exception!");
        } catch (DecodeException incomplete) {
            // This is the correct behavior.
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    public void testCorruptException() {
        class PartialImageCallback implements OnPartialImageListener {
            public boolean wasCalled = false;
            public ImageDecoder.Source source;
            @Override
            public boolean onPartialImage(DecodeException e) {
                wasCalled = true;
                assertEquals(DecodeException.SOURCE_MALFORMED_DATA, e.getError());
                assertSame(source, e.getSource());
                return true;
            }
        };
        final PartialImageCallback callback = new PartialImageCallback();
        byte[] bytes = getAsByteArray(R.drawable.png_test);
        // The four bytes starting with byte 40,000 represent the CRC. Changing
        // them will cause the decode to fail.
        for (int i = 0; i < 4; ++i) {
            bytes[40000 + i] = 'X';
        }
        ImageDecoder.Source src = ImageDecoder.createSource(ByteBuffer.wrap(bytes));
        callback.wasCalled = false;
        callback.source = src;
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setOnPartialImageListener(callback);
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
        assertTrue(callback.wasCalled);
    }

    private static class DummyException extends RuntimeException {};

    @Test
    public void  testPartialImageThrowException() {
        byte[] bytes = getAsByteArray(R.drawable.png_test);
        ImageDecoder.Source src = ImageDecoder.createSource(
                ByteBuffer.wrap(bytes, 0, bytes.length / 2));
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setOnPartialImageListener((e) -> {
                    throw new DummyException();
                });
            });
            fail("Should have thrown an exception");
        } catch (DummyException dummy) {
            // This is correct.
        } catch (Throwable t) {
            fail("Should have thrown DummyException - threw " + t + " instead");
        }
    }

    @Test
    public void testGetMutable() {
        final int resId = getRecord().resId;
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                assertFalse(decoder.isMutableRequired());

                decoder.setMutableRequired(true);
                assertTrue(decoder.isMutableRequired());

                decoder.setMutableRequired(false);
                assertFalse(decoder.isMutableRequired());
            });
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(resId) + " with exception " + e);
        }
    }

    @Test
    public void testMutable(@TestParameter(valuesProvider = RecordProvider.class) Record record) {
        int allocators[] = new int[] { ImageDecoder.ALLOCATOR_DEFAULT,
                                       ImageDecoder.ALLOCATOR_SOFTWARE,
                                       ImageDecoder.ALLOCATOR_SHARED_MEMORY };
        class HeaderListener implements ImageDecoder.OnHeaderDecodedListener {
            int allocator;
            boolean postProcess;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder,
                                        ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                decoder.setMutableRequired(true);
                decoder.setAllocator(allocator);
                if (postProcess) {
                    decoder.setPostProcessor((c) -> PixelFormat.UNKNOWN);
                }
            }
        };
        HeaderListener l = new HeaderListener();
        boolean trueFalse[] = new boolean[] { true, false };
        ImageDecoder.Source src = getCreator().apply(record.resId);
        for (boolean postProcess : trueFalse) {
            for (int allocator : allocators) {
                l.allocator = allocator;
                l.postProcess = postProcess;

                try {
                    Bitmap bm = ImageDecoder.decodeBitmap(src, l);
                    assertTrue(bm.isMutable());
                    assertNotEquals(Bitmap.Config.HARDWARE, bm.getConfig());
                } catch (Exception e) {
                    String file = Utils.getAsResourceUri(record.resId).toString();
                    fail("Failed to decode " + file + " with exception " + e);
                }
            }
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testMutableHardware() {
        ImageDecoder.Source src = getCreator().apply(getRecord().resId);
        try {
            ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                decoder.setMutableRequired(true);
                decoder.setAllocator(ImageDecoder.ALLOCATOR_HARDWARE);
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testMutableDrawable() {
        ImageDecoder.Source src = getCreator().apply(getRecord().resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setMutableRequired(true);
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    private interface EmptyByteBufferCreator {
        public ByteBuffer apply();
    };

    @Test
    public void testEmptyByteBuffer() {
        class Direct implements EmptyByteBufferCreator {
            @Override
            public ByteBuffer apply() {
                return ByteBuffer.allocateDirect(0);
            }
        };
        class Wrap implements EmptyByteBufferCreator {
            @Override
            public ByteBuffer apply() {
                byte[] bytes = new byte[0];
                return ByteBuffer.wrap(bytes);
            }
        };
        class ReadOnly implements EmptyByteBufferCreator {
            @Override
            public ByteBuffer apply() {
                byte[] bytes = new byte[0];
                return ByteBuffer.wrap(bytes).asReadOnlyBuffer();
            }
        };
        EmptyByteBufferCreator creators[] = new EmptyByteBufferCreator[] {
            new Direct(), new Wrap(), new ReadOnly() };
        for (EmptyByteBufferCreator creator : creators) {
            try {
                ImageDecoder.decodeDrawable(
                        ImageDecoder.createSource(creator.apply()));
                fail("This should have thrown an exception");
            } catch (IOException e) {
                // This is correct.
            }
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void testZeroSampleSize() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.png_test);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> decoder.setTargetSampleSize(0));
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void testNegativeSampleSize() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.png_test);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> decoder.setTargetSampleSize(-2));
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    public void testTargetSize(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        class ResizeListener implements ImageDecoder.OnHeaderDecodedListener {
            public int width;
            public int height;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                decoder.setTargetSize(width, height);
            }
        };
        ResizeListener l = new ResizeListener();

        float[] scales = new float[] { .0625f, .125f, .25f, .5f, .75f, 1.1f, 2.0f };
        ImageDecoder.Source src = getCreator().apply(record.resId);
        for (int j = 0; j < scales.length; ++j) {
            l.width  = (int) (scales[j] * record.width);
            l.height = (int) (scales[j] * record.height);

            try {
                Drawable drawable = ImageDecoder.decodeDrawable(src, l);
                assertEquals(l.width,  drawable.getIntrinsicWidth());
                assertEquals(l.height, drawable.getIntrinsicHeight());

                Bitmap bm = ImageDecoder.decodeBitmap(src, l);
                assertEquals(l.width,  bm.getWidth());
                assertEquals(l.height, bm.getHeight());
            } catch (IOException e) {
                fail("Failed " + Utils.getAsResourceUri(record.resId) + " with exception " + e);
            }
        }

        try {
            // Arbitrary square.
            l.width  = 50;
            l.height = 50;
            Drawable drawable = ImageDecoder.decodeDrawable(src, l);
            assertEquals(50,  drawable.getIntrinsicWidth());
            assertEquals(50, drawable.getIntrinsicHeight());

            // Swap width and height, for different scales.
            l.height = record.width;
            l.width  = record.height;
            drawable = ImageDecoder.decodeDrawable(src, l);
            assertEquals(record.height, drawable.getIntrinsicWidth());
            assertEquals(record.width,  drawable.getIntrinsicHeight());
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMAGE_DECODER_SANDBOX)
    public void testParcelFileDescriptorSourceDecodeBitmap(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record)
                    throws IOException {
        File file = getAsFile(record.resId);
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(file,
                ParcelFileDescriptor.MODE_READ_ONLY)) {
            ImageDecoder.Source src = ImageDecoder.createSource(pfd, 0, file.length());
            assertNotNull(src);

            Bitmap bm = ImageDecoder.decodeBitmap(src);
            assertEquals(record.width,  bm.getWidth());
            assertEquals(record.height, bm.getHeight());
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMAGE_DECODER_SANDBOX)
    public void testParcelFileDescriptorSourceDecodeDrawable(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record)
                    throws IOException {
        File file = getAsFile(record.resId);
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(file,
                ParcelFileDescriptor.MODE_READ_ONLY)) {
            ImageDecoder.Source src = ImageDecoder.createSource(pfd, 0, file.length());
            assertNotNull(src);

            Drawable drawable = ImageDecoder.decodeDrawable(src);
            assertNotNull(drawable);
            assertEquals(record.width, drawable.getIntrinsicWidth());
            assertEquals(record.height, drawable.getIntrinsicHeight());
        }
    }

    private void setDefaultProcessListener50x50() {
        ImageDecoder.OnHeaderDecodedListener processListener =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                        decoder.setTargetSize(50, 50);
                    }
                };
        ImageDecoder.setDefaultProcessListener(processListener);
    }

    private void setDefaultThreadListener25x25() {
        ImageDecoder.OnHeaderDecodedListener threadListener =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                        decoder.setTargetSize(25, 25);
                    }
                };
        ImageDecoder.setDefaultThreadListener(threadListener);
    }

    @Test
    public void testDefaultProcessListener() throws IOException {
        setDefaultProcessListener50x50();
        ImageDecoder.Source source =
                ImageDecoder.createSource(getResources(), R.drawable.vector_icon_heart_golden);
        Drawable drawable = ImageDecoder.decodeDrawable(source);
        assertEquals(drawable.getIntrinsicWidth(), 50);
        assertEquals(drawable.getIntrinsicHeight(), 50);
    }

    @Test
    public void testDefaultThreadListener() throws IOException {
        // When process and thread listeners set, run the thread listener and skip
        // the process listener.
        setDefaultProcessListener50x50();
        setDefaultThreadListener25x25();
        ImageDecoder.Source source =
                ImageDecoder.createSource(getResources(), R.drawable.vector_icon_heart_golden);
        Drawable drawable = ImageDecoder.decodeDrawable(source);
        assertEquals(drawable.getIntrinsicWidth(), 25);
        assertEquals(drawable.getIntrinsicHeight(), 25);
    }

    @Test
    public void testDefaultsAndLocalListener() throws IOException {
        // When process, thread, and local listeners all set, process is not used, thread is used
        // followed by local.
        ImageDecoder.OnHeaderDecodedListener processListener =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                            fail("Process listener called!");
                    }
                };
        ImageDecoder.OnHeaderDecodedListener threadListener =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                        decoder.setTargetSize(25, 25);
                        decoder.setDecodeAsAlphaMaskEnabled(true);
                    }
                };
        ImageDecoder.OnHeaderDecodedListener localListener =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                        decoder.setTargetSize(20, 20);
                    }
                };

        ImageDecoder.setDefaultProcessListener(processListener);
        ImageDecoder.setDefaultThreadListener(threadListener);

        ImageDecoder.Source source =
                    ImageDecoder.createSource(getResources(), R.drawable.grayscale_jpg);

        Bitmap bm = ImageDecoder.decodeBitmap(source, localListener);

        // Confirm local listener was run by targetSize.
        assertEquals(bm.getWidth(), 20);
        assertEquals(bm.getHeight(), 20);

        // Confirm thread listener was run.
        assertEquals(Bitmap.Config.ALPHA_8, bm.getConfig());
    }

    // ImageDecoder_nDecodeBitmap does the first limited allocation when allocating a bitmap for the
    // output of the decode
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMAGE_DECODER_ALLOCATION_LIMIT)
    public void testAllocationLimitOutputBitmap(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {

        ImageDecoder.OnHeaderDecodedListener listener =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                        decoder.setAllocationLimit(1);
                        assertEquals(1, decoder.getAllocationLimit());
                    }
                };

        ImageDecoder.Source source =
                    ImageDecoder.createSource(getResources(), record.resId);

        IOException thrown = assertThrows(IOException.class,
                () -> ImageDecoder.decodeBitmap(source, listener)
        );

        //"exceeds allocation limit" only happens with the output bitmap allocation error
        assertThat(thrown).hasMessageThat().contains("exceeds allocation limit");
    }

    // compressed size under allocation limit but uncompressed over allocation limit, should
    // abort decode
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMAGE_DECODER_ALLOCATION_LIMIT)
    public void testAllocationLimitAboveCompressedSize() {
        ImageDecoder.OnHeaderDecodedListener listener =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                        decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_DEFAULT);
                        // compressed size 426765B, uncompressed size 921600B
                        long allocationLimit = 700000;
                        decoder.setAllocationLimit(allocationLimit);
                        assertEquals(allocationLimit, decoder.getAllocationLimit());
                    }
                };

        IOException thrown = assertThrows(IOException.class,
                () -> decodeUnscaledBitmap(R.drawable.png_test, listener)
        );

        //"exceeds allocation limit" only happens with the output bitmap allocation
        assertThat(thrown).hasMessageThat().contains("exceeds allocation limit");
    }

    // if we need to scale/subset, an extra temporary bitmap allocation is made in
    // ImageDecoder::decode()
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMAGE_DECODER_ALLOCATION_LIMIT)
    public void testAllocationLimitTmpBitmap() throws IOException {
        // png_test.png PNG 640x480 8-bit sRGB
        // compressed: 426765B
        // uncompressed: 640*480*3 bytes/pixel = 921600B
        // since we end up using bitmap configured with 4 bytes/pixel,
        // first allocation: 640*480*3 bytes/pixel = 1228800B

        // limit large enough for first allocation only
        long allocationLimit = 2000000;

        /* ---- without scaling we decode successfully ---- */
        ImageDecoder.OnHeaderDecodedListener listener =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                        decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_DEFAULT);
                        decoder.setAllocationLimit(allocationLimit);
                        assertEquals(allocationLimit, decoder.getAllocationLimit());
                    }
                };

        decodeUnscaledBitmap(R.drawable.png_test, listener);

        /* ---- same limit but with crop, we should fail due to extra tmp allocation ---- */
        ImageDecoder.OnHeaderDecodedListener listenerCrop =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                        decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_DEFAULT);
                        decoder.setAllocationLimit(allocationLimit);
                        assertEquals(allocationLimit, decoder.getAllocationLimit());

                        Rect rect = new Rect(0, // left
                                             0, // top
                                             info.getSize().getWidth() - 1,   // right
                                             info.getSize().getHeight() - 1); // bottom
                        decoder.setCrop(rect);
                    }
                };

        IOException thrown = assertThrows(IOException.class,
                () -> decodeUnscaledBitmap(R.drawable.png_test, listenerCrop)
        );

        assertThat(thrown).hasMessageThat().contains("getPixels failed with error out of memory");
    }

    // the codecs can make their own allocations during decoding, skia added support to track
    // allocations and enforce allocation limiting
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMAGE_DECODER_ALLOCATION_LIMIT)
    public void testAllocationLimitCodec() {
        ImageDecoder.OnHeaderDecodedListener listener =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                        decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_DEFAULT);
                        // allocation for output bitmap exactly 4915200, any future allocations by
                        // codec will push us over limit
                        long allocationLimit = 4915200;
                        decoder.setAllocationLimit(allocationLimit);
                        assertEquals(allocationLimit, decoder.getAllocationLimit());
                    }
                };

        IOException thrown = assertThrows(IOException.class,
                () -> decodeUnscaledBitmap(R.drawable.baseline_jpeg, listener)
        );

        // for this decode, we do not use scaling so there are only two places for limit enforcement
        // 1) output bitmap allocation with msg "exceeds allocation limit"
        // 2) internal to codec which ends up throwing "getPixels failed with error out of memory"
        // asserting from (2) ensures we are hitting the codec internal limit
        assertThat(thrown).hasMessageThat().contains("getPixels failed with error out of memory");
    }

    @Test
    public void testResizeWebp() {
        // libwebp supports unpremultiplied for downscaled output
        class ResizeListener implements ImageDecoder.OnHeaderDecodedListener {
            public int width;
            public int height;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                decoder.setTargetSize(width, height);
                decoder.setUnpremultipliedRequired(true);
            }
        };
        ResizeListener l = new ResizeListener();

        float[] scales = new float[] { .0625f, .125f, .25f, .5f, .75f };
        for (SourceCreator f : mCreators) {
            for (int j = 0; j < scales.length; ++j) {
                l.width  = (int) (scales[j] * 240);
                l.height = (int) (scales[j] *  87);

                ImageDecoder.Source src = f.apply(R.drawable.google_logo_2);
                try {
                    Bitmap bm = ImageDecoder.decodeBitmap(src, l);
                    assertEquals(l.width,  bm.getWidth());
                    assertEquals(l.height, bm.getHeight());
                    assertTrue(bm.hasAlpha());
                    assertFalse(bm.isPremultiplied());
                } catch (IOException e) {
                    fail("Failed with exception " + e);
                }
            }
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testResizeWebpLarger() {
        // libwebp does not upscale, so there is no way to get unpremul.
        ImageDecoder.Source src = getCreator().apply(R.drawable.google_logo_2);
        try {
            ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                Size size = info.getSize();
                decoder.setTargetSize(size.getWidth() * 2, size.getHeight() * 2);
                decoder.setUnpremultipliedRequired(true);
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testResizeUnpremul() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.alpha);
        try {
            ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                // Choose a width and height that cannot be achieved with sampling.
                Size size = info.getSize();
                int width = size.getWidth() / 2 + 3;
                int height = size.getHeight() / 2 + 3;
                decoder.setTargetSize(width, height);
                decoder.setUnpremultipliedRequired(true);
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    public void testGetCrop() {
        final int resId = getRecord().resId;
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                assertNull(decoder.getCrop());

                Rect r = new Rect(0, 0, info.getSize().getWidth() / 2, 5);
                decoder.setCrop(r);
                assertEquals(r, decoder.getCrop());

                r = new Rect(0, 0, 5, 10);
                decoder.setCrop(r);
                assertEquals(r, decoder.getCrop());
            });
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(resId) + " with exception " + e);
        }
    }

    @Test
    public void testCrop(@TestParameter(valuesProvider = RecordProvider.class) Record record) {
        class Listener implements ImageDecoder.OnHeaderDecodedListener {
            public boolean doScale;
            public boolean requireSoftware;
            public Rect cropRect;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                int width  = info.getSize().getWidth();
                int height = info.getSize().getHeight();
                if (doScale) {
                    width  /= 2;
                    height /= 2;
                    decoder.setTargetSize(width, height);
                }
                // Crop to the middle:
                int quarterWidth  = width  / 4;
                int quarterHeight = height / 4;
                cropRect = new Rect(quarterWidth, quarterHeight,
                        quarterWidth * 3, quarterHeight * 3);
                decoder.setCrop(cropRect);

                if (requireSoftware) {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                }
            }
        };
        Listener l = new Listener();
        boolean trueFalse[] = new boolean[] { true, false };
        for (SourceCreator f : mCreators) {
            for (boolean doScale : trueFalse) {
                l.doScale = doScale;
                for (boolean requireSoftware : trueFalse) {
                    l.requireSoftware = requireSoftware;
                    ImageDecoder.Source src = f.apply(record.resId);

                    try {
                        Drawable drawable = ImageDecoder.decodeDrawable(src, l);
                        assertEquals(l.cropRect.width(),  drawable.getIntrinsicWidth());
                        assertEquals(l.cropRect.height(), drawable.getIntrinsicHeight());
                    } catch (IOException e) {
                        fail("Failed " + Utils.getAsResourceUri(record.resId)
                                + " with exception " + e);
                    }
                }
            }
        }
    }

    @Test
    public void testScaleAndCrop() {
        class CropListener implements ImageDecoder.OnHeaderDecodedListener {
            public boolean doCrop = true;
            public Rect outScaledRect = null;
            public Rect outCropRect = null;

            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                // Use software for pixel comparison.
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);

                // Scale to a size that is not directly supported by sampling.
                Size originalSize = info.getSize();
                int scaledWidth = originalSize.getWidth() * 2 / 3;
                int scaledHeight = originalSize.getHeight() * 2 / 3;
                decoder.setTargetSize(scaledWidth, scaledHeight);

                outScaledRect = new Rect(0, 0, scaledWidth, scaledHeight);

                if (doCrop) {
                    outCropRect = new Rect(scaledWidth / 2, scaledHeight / 2,
                            scaledWidth, scaledHeight);
                    decoder.setCrop(outCropRect);
                }
            }
        }
        CropListener l = new CropListener();
        ImageDecoder.Source src = getCreator().apply(R.drawable.png_test);

        // Scale and crop in a single step.
        Bitmap oneStepBm = null;
        try {
            oneStepBm = ImageDecoder.decodeBitmap(src, l);
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
        assertNotNull(oneStepBm);
        assertNotNull(l.outCropRect);
        assertEquals(l.outCropRect.width(), oneStepBm.getWidth());
        assertEquals(l.outCropRect.height(), oneStepBm.getHeight());
        Rect cropRect = new Rect(l.outCropRect);

        assertNotNull(l.outScaledRect);
        Rect scaledRect = new Rect(l.outScaledRect);

        // Now just scale with ImageDecoder, and crop afterwards.
        l.doCrop = false;
        Bitmap twoStepBm = null;
        try {
            twoStepBm = ImageDecoder.decodeBitmap(src, l);
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
        assertNotNull(twoStepBm);
        assertEquals(scaledRect.width(), twoStepBm.getWidth());
        assertEquals(scaledRect.height(), twoStepBm.getHeight());

        Bitmap cropped = Bitmap.createBitmap(twoStepBm, cropRect.left, cropRect.top,
                cropRect.width(), cropRect.height());
        assertNotNull(cropped);

        // The two should look the same.
        assertTrue(BitmapUtils.compareBitmaps(cropped, oneStepBm, .99));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testResizeZeroX() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.png_test);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) ->
                    decoder.setTargetSize(0, info.getSize().getHeight()));
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void testResizeZeroY() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.png_test);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) ->
                    decoder.setTargetSize(info.getSize().getWidth(), 0));
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void testResizeNegativeX() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.png_test);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) ->
                    decoder.setTargetSize(-10, info.getSize().getHeight()));
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void testResizeNegativeY() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.png_test);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) ->
                    decoder.setTargetSize(info.getSize().getWidth(), -10));
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testStoreImageDecoder() {
        class CachingCallback implements ImageDecoder.OnHeaderDecodedListener {
            ImageDecoder cachedDecoder;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                cachedDecoder = decoder;
            }
        };
        CachingCallback l = new CachingCallback();
        ImageDecoder.Source src = getCreator().apply(R.drawable.png_test);
        try {
            ImageDecoder.decodeDrawable(src, l);
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
        l.cachedDecoder.setTargetSampleSize(2);
    }

    @Test(expected = IllegalStateException.class)
    public void testDecodeUnpremulDrawable() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.png_test);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) ->
                    decoder.setUnpremultipliedRequired(true));
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testInvertCropWidth(
                    @TestParameter(valuesProvider = CropTestResourceProvider.class) int resId) {
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                // This rect is unsorted.
                decoder.setCrop(new Rect(info.getSize().getWidth(), 0, 0,
                                         info.getSize().getHeight()));
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testInvertCropHeight(
                    @TestParameter(valuesProvider = CropTestResourceProvider.class) int resId) {
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                // This rect is unsorted.
                decoder.setCrop(new Rect(0, info.getSize().getWidth(),
                                         info.getSize().getHeight(), 0));
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testEmptyCrop(
                    @TestParameter(valuesProvider = CropTestResourceProvider.class) int resId) {
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setCrop(new Rect(1, 1, 1, 1));
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testCropNegativeLeft(
                    @TestParameter(valuesProvider = CropTestResourceProvider.class) int resId) {
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setCrop(new Rect(-1, 0, info.getSize().getWidth(),
                                                info.getSize().getHeight()));
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testCropNegativeTop(
                    @TestParameter(valuesProvider = CropTestResourceProvider.class) int resId) {
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setCrop(new Rect(0, -1, info.getSize().getWidth(),
                                                info.getSize().getHeight()));
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testCropTooWide(
                    @TestParameter(valuesProvider = CropTestResourceProvider.class) int resId) {
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setCrop(new Rect(1, 0, info.getSize().getWidth() + 1,
                                               info.getSize().getHeight()));
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }


    @Test(expected = IllegalStateException.class)
    public void testCropTooTall(
                    @TestParameter(valuesProvider = CropTestResourceProvider.class) int resId) {
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setCrop(new Rect(0, 1, info.getSize().getWidth(),
                                               info.getSize().getHeight() + 1));
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testCropResize(
                    @TestParameter(valuesProvider = CropTestResourceProvider.class) int resId) {
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                Size size = info.getSize();
                decoder.setTargetSize(size.getWidth() / 2, size.getHeight() / 2);
                decoder.setCrop(new Rect(0, 0, size.getWidth(),
                                               size.getHeight()));
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    public void testAlphaMaskNonGray() {
        // It is safe to call setDecodeAsAlphaMaskEnabled on a non-gray image.
        SourceCreator f = getCreator();
        ImageDecoder.Source src = f.apply(R.drawable.png_test);
        assertNotNull(src);
        try {
            Bitmap bm = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                decoder.setDecodeAsAlphaMaskEnabled(true);
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            assertNotNull(bm);
            assertNotEquals(Bitmap.Config.ALPHA_8, bm.getConfig());
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    public void testAlphaPlusSetTargetColorSpace() {
        // TargetColorSpace is ignored for ALPHA_8
        ImageDecoder.Source src = getCreator().apply(R.drawable.grayscale_png);
        for (ColorSpace cs : BitmapTest.getRgbColorSpaces()) {
            try {
                Bitmap bm = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                    decoder.setDecodeAsAlphaMaskEnabled(true);
                    decoder.setTargetColorSpace(cs);
                });
                assertNotNull(bm);
                assertEquals(Bitmap.Config.ALPHA_8, bm.getConfig());
                assertNull(bm.getColorSpace());
            } catch (IOException e) {
                fail("Failed with exception " + e);
            }
        }
    }

    @Test(expected = IllegalStateException.class)
    public void testAlphaMaskPlusHardware() {
        SourceCreator f = getCreator();
        ImageDecoder.Source src = f.apply(R.drawable.png_test);
        assertNotNull(src);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setDecodeAsAlphaMaskEnabled(true);
                decoder.setAllocator(ImageDecoder.ALLOCATOR_HARDWARE);
            });
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    @DisabledOnRavenwood(blockedBy = AnimatedImageDrawable.class)
    public void testAlphaMaskPlusHardwareAnimated() {
        // AnimatedImageDrawable ignores both of these settings, so it is okay
        // to combine them.
        SourceCreator f = getCreator();
        ImageDecoder.Source src = f.apply(R.drawable.animated);
        assertNotNull(src);
        try {
            Drawable d = ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setDecodeAsAlphaMaskEnabled(true);
                decoder.setAllocator(ImageDecoder.ALLOCATOR_HARDWARE);
            });
            assertNotNull(d);
        } catch (IOException e) {
            fail("Failed with exception " + e);
        }
    }

    @Test
    public void testGetAlphaMask() {
        final int resId = R.drawable.grayscale_png;
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                assertFalse(decoder.isDecodeAsAlphaMaskEnabled());

                decoder.setDecodeAsAlphaMaskEnabled(true);
                assertTrue(decoder.isDecodeAsAlphaMaskEnabled());

                decoder.setDecodeAsAlphaMaskEnabled(false);
                assertFalse(decoder.isDecodeAsAlphaMaskEnabled());
            });
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(resId) + " with exception " + e);
        }
    }

    @Test
    public void testAlphaMask() {
        class Listener implements ImageDecoder.OnHeaderDecodedListener {
            boolean doCrop;
            boolean doScale;
            boolean doPostProcess;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                decoder.setDecodeAsAlphaMaskEnabled(true);
                Size size = info.getSize();
                if (doScale) {
                    decoder.setTargetSize(size.getWidth() / 2,
                                          size.getHeight() / 2);
                }
                if (doCrop) {
                    decoder.setCrop(new Rect(0, 0, size.getWidth() / 4,
                                                   size.getHeight() / 4));
                }
                if (doPostProcess) {
                    decoder.setPostProcessor((c) -> {
                        c.drawColor(Color.BLACK);
                        return PixelFormat.UNKNOWN;
                    });
                }
            }
        };
        Listener l = new Listener();
        // Both of these are encoded as single channel gray images.
        int resIds[] = new int[] { R.drawable.grayscale_png, R.drawable.grayscale_jpg };
        boolean trueFalse[] = new boolean[] { true, false };
        SourceCreator f = getCreator();
        for (int resId : resIds) {
            // By default, this will decode to HARDWARE
            ImageDecoder.Source src = f.apply(resId);

            if (Utils.isHardwareBufferSupported()) {
                try {
                    Bitmap bm = ImageDecoder.decodeBitmap(src);
                    assertEquals(Bitmap.Config.HARDWARE, bm.getConfig());
                } catch (IOException e) {
                    fail("Failed with exception " + e);
                }
            }

            // Now set alpha mask, which is incompatible with HARDWARE
            for (boolean doCrop : trueFalse) {
                for (boolean doScale : trueFalse) {
                    for (boolean doPostProcess : trueFalse) {
                        l.doCrop = doCrop;
                        l.doScale = doScale;
                        l.doPostProcess = doPostProcess;
                        src = f.apply(resId);
                        try {
                            Bitmap bm = ImageDecoder.decodeBitmap(src, l);
                            assertEquals(Bitmap.Config.ALPHA_8, bm.getConfig());
                            assertNull(bm.getColorSpace());
                        } catch (IOException e) {
                            fail("Failed with exception " + e);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void testGetConserveMemory() {
        final int resId = getRecord().resId;
        ImageDecoder.Source src = getCreator().apply(resId);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                assertEquals(ImageDecoder.MEMORY_POLICY_DEFAULT, decoder.getMemorySizePolicy());

                decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM);
                assertEquals(ImageDecoder.MEMORY_POLICY_LOW_RAM, decoder.getMemorySizePolicy());

                decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_DEFAULT);
                assertEquals(ImageDecoder.MEMORY_POLICY_DEFAULT, decoder.getMemorySizePolicy());
            });
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(resId) + " with exception " + e);
        }
    }

    @Test
    @DisabledOnRavenwood(reason = "Ravenwood does not have hardware support")
    public void testConserveMemoryPlusHardware() {
        class Listener implements ImageDecoder.OnHeaderDecodedListener {
            int allocator;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM);
                decoder.setAllocator(allocator);
            }
        };
        Listener l = new Listener();
        SourceCreator f = getCreator();
        for (int resId : new int[] { R.drawable.png_test, R.raw.f16 }) {
            Bitmap normal = null;
            try {
                normal = ImageDecoder.decodeBitmap(f.apply(resId), ((decoder, info, source) -> {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                }));
            } catch (IOException e) {
                fail("Failed with exception " + e);
            }
            assertNotNull(normal);
            int normalByteCount = normal.getAllocationByteCount();
            int[] allocators = { ImageDecoder.ALLOCATOR_HARDWARE, ImageDecoder.ALLOCATOR_DEFAULT };
            for (int allocator : allocators) {
                l.allocator = allocator;
                Bitmap test = null;
                try {
                    test = ImageDecoder.decodeBitmap(f.apply(resId), l);
                } catch (IOException e) {
                    fail("Failed with exception " + e);
                }
                assertNotNull(test);
                int byteCount = test.getAllocationByteCount();

                if (resId == R.drawable.png_test) {
                    // We do not support 565 in HARDWARE, so no RAM savings
                    // are possible.
                    // Provide a little wiggle room to allow for gralloc allocation size
                    // variances
                    assertTrue(byteCount < (normalByteCount * 1.1));
                    assertTrue(byteCount >= (normalByteCount * 0.9));
                } else { // R.raw.f16
                    // This image defaults to F16. MEMORY_POLICY_LOW_RAM
                    // forces "test" to decode to 8888.
                    assertTrue(byteCount < normalByteCount);
                }
            }
        }
    }

    @Test
    public void testConserveMemory() {
        class Listener implements ImageDecoder.OnHeaderDecodedListener {
            boolean doPostProcess;
            boolean preferRamOverQuality;
            @Override
            public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                        ImageDecoder.Source src) {
                if (preferRamOverQuality) {
                    decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM);
                }
                if (doPostProcess) {
                    decoder.setPostProcessor((c) -> {
                        c.drawColor(Color.BLACK);
                        return PixelFormat.TRANSLUCENT;
                    });
                }
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            }
        };
        Listener l = new Listener();
        // All of these images are opaque, so they can save RAM with
        // setConserveMemory.
        int resIds[] = new int[] { R.drawable.png_test, R.drawable.baseline_jpeg,
                                   // If this were stored in drawable/, it would
                                   // be converted from 16-bit to 8. FIXME: Is
                                   // behavior still desirable now that we have
                                   // F16? b/119760146
                                   R.raw.f16 };
        // An opaque image can be converted to 565, but postProcess will promote
        // to 8888 in case alpha is added. The third image defaults to F16, so
        // even with postProcess it will only be promoted to 8888.
        boolean postProcessCancels[] = new boolean[] { true, true, false };
        boolean trueFalse[] = new boolean[] { true, false };
        SourceCreator f = getCreator();
        for (int i = 0; i < resIds.length; ++i) {
            int resId = resIds[i];
            l.doPostProcess = false;
            l.preferRamOverQuality = false;
            Bitmap normal = null;
            try {
                normal = ImageDecoder.decodeBitmap(f.apply(resId), l);
            } catch (IOException e) {
                fail("Failed with exception " + e);
            }
            int normalByteCount = normal.getAllocationByteCount();
            for (boolean doPostProcess : trueFalse) {
                l.doPostProcess = doPostProcess;
                l.preferRamOverQuality = true;
                Bitmap saveRamOverQuality = null;
                try {
                    saveRamOverQuality = ImageDecoder.decodeBitmap(f.apply(resId), l);
                } catch (IOException e) {
                    fail("Failed with exception " + e);
                }
                int saveByteCount = saveRamOverQuality.getAllocationByteCount();
                if (doPostProcess && postProcessCancels[i]) {
                    // Promoted to normal.
                    assertEquals(normalByteCount, saveByteCount);
                } else {
                    assertTrue(saveByteCount < normalByteCount);
                }
            }
        }
    }

    @Test
    public void testRespectOrientation() {
        boolean isWebp = false;
        // These 8 images test the 8 EXIF orientations. If the orientation is
        // respected, they all have the same dimensions: 100 x 80.
        // They are also identical (after adjusting), so compare them.
        Bitmap reference = null;
        for (int resId : new int[] { R.drawable.orientation_1,
                                     R.drawable.orientation_2,
                                     R.drawable.orientation_3,
                                     R.drawable.orientation_4,
                                     R.drawable.orientation_5,
                                     R.drawable.orientation_6,
                                     R.drawable.orientation_7,
                                     R.drawable.orientation_8,
                                     R.drawable.webp_orientation1,
                                     R.drawable.webp_orientation2,
                                     R.drawable.webp_orientation3,
                                     R.drawable.webp_orientation4,
                                     R.drawable.webp_orientation5,
                                     R.drawable.webp_orientation6,
                                     R.drawable.webp_orientation7,
                                     R.drawable.webp_orientation8,
        }) {
            if (resId == R.drawable.webp_orientation1) {
                // The webp files may not look exactly the same as the jpegs.
                // Recreate the reference.
                reference.recycle();
                reference = null;
                isWebp = true;
            }
            try {
                Bitmap bm = decodeUnscaledBitmap(resId, (decoder, info, s) -> {
                    // Use software allocator so we can compare.
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                assertNotNull(bm);
                assertEquals(100, bm.getWidth());
                assertEquals(80,  bm.getHeight());

                if (reference == null) {
                    reference = bm;
                } else {
                    int mse = isWebp ? 70 : 1;
                    BitmapUtils.assertBitmapsMse(bm, reference, mse, true, false);
                    bm.recycle();
                }
            } catch (IOException e) {
                Uri uri = Utils.getAsResourceUri(resId);
                fail("Decoding " + uri.toString() + " yielded " + e);
            }
        }
    }

    @Test
    @DisabledOnRavenwood(blockedBy = ContentResolver.class)
    public void testOrientationWithSampleSize() {
        Uri uri = Utils.getAsResourceUri(R.drawable.orientation_6);
        ImageDecoder.Source src = ImageDecoder.createSource(getContentResolver(), uri);
        final int sampleSize = 7;
        try {
            Bitmap bm = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                decoder.setTargetSampleSize(sampleSize);
            });
            assertNotNull(bm);

            // The unsampled image, after rotation, is 100 x 80
            assertEquals(100 / sampleSize, bm.getWidth());
            assertEquals( 80 / sampleSize, bm.getHeight());
        } catch (IOException e) {
            fail("Failed to decode " + uri.toString() + " with a sampleSize (" + sampleSize + ")");
        }
    }

    @Test(expected = ArrayIndexOutOfBoundsException.class)
    public void testArrayOutOfBounds() {
        byte[] array = new byte[10];
        ImageDecoder.createSource(array, 1, 10);
    }

    @Test(expected = ArrayIndexOutOfBoundsException.class)
    public void testOffsetOutOfBounds() {
        byte[] array = new byte[10];
        ImageDecoder.createSource(array, 10, 0);
    }

    @Test(expected = ArrayIndexOutOfBoundsException.class)
    public void testLengthOutOfBounds() {
        byte[] array = new byte[10];
        ImageDecoder.createSource(array, 0, 11);
    }

    @Test(expected = ArrayIndexOutOfBoundsException.class)
    public void testNegativeLength() {
        byte[] array = new byte[10];
        ImageDecoder.createSource(array, 0, -1);
    }

    @Test(expected = ArrayIndexOutOfBoundsException.class)
    public void testNegativeOffset() {
        byte[] array = new byte[10];
        ImageDecoder.createSource(array, -1, 10);
    }

    @Test(expected = NullPointerException.class)
    public void testNullByteArray() {
        ImageDecoder.createSource((byte[]) null, 0, 0);
    }

    @Test(expected = NullPointerException.class)
    public void testNullByteArray2() {
        byte[] array = null;
        ImageDecoder.createSource(array);
    }

    @Test(expected = IOException.class)
    public void testZeroLengthByteArray() throws IOException {
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(new byte[10], 0, 0));
    }

    @Test(expected = IOException.class)
    public void testZeroLengthByteBuffer() throws IOException {
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(new byte[10], 0, 0)));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMAGE_DECODER_GAINMAP_FAIL)
    public void testGainmapExtractionPotentialFailure() throws IOException {
        assumeTrue(ImageDecoder.isMimeTypeSupported("image/heic"));
        DecodeException[] partialResult = new DecodeException[1];
        Bitmap result =
                ImageDecoder.decodeBitmap(
                        ImageDecoder.createSource(getResources(), R.raw.heic_with_mono_gainmap),
                        new ImageDecoder.OnHeaderDecodedListener() {
                            @Override
                            public void onHeaderDecoded(
                                    @NonNull ImageDecoder decoder,
                                    @NonNull ImageDecoder.ImageInfo info,
                                    @NonNull ImageDecoder.Source source) {
                                decoder.setOnPartialImageListener(
                                        new OnPartialImageListener() {
                                            @Override
                                            public boolean onPartialImage(
                                                    @NonNull DecodeException exception) {
                                                assertNull(partialResult[0]);
                                                partialResult[0] = exception;
                                                return true;
                                            }
                                        });
                            }
                        });
        assertNotNull(result);
        if (partialResult[0] == null) {
            // In case this is supported or targetSdkVersion <= 37 where
            // gainmap failures are swallowed
            Context targetContext =
                    InstrumentationRegistry.getTargetContext();
            int targetSdkVersion =
                    targetContext.getApplicationInfo().targetSdkVersion;
            if (targetSdkVersion > 37) {
                assertTrue(result.hasGainmap());
            }
            return;
        }
        assertEquals(partialResult[0].getError(), DecodeException.GAINMAP_EXTRACTION_FAILED);
        assertFalse(result.hasGainmap());
    }

    private interface ByteBufferSupplier extends Supplier<ByteBuffer> {};

    @Test
    public void testOffsetByteArray(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        int offset = 10;
        int extra = 15;
        byte[] array = getAsByteArray(record.resId, offset, extra);
        int length = array.length - extra - offset;
        // Used for SourceCreators that set both a position and an offset.
        int myOffset = 3;
        int myPosition = 7;
        assertEquals(offset, myOffset + myPosition);

        ByteBufferSupplier[] suppliers = new ByteBufferSupplier[] {
                // Internally, this gives the buffer a position, but not an offset.
                () -> ByteBuffer.wrap(array, offset, length),
                // Same, but make it readOnly to ensure that we test the
                // ByteBufferSource rather than the ByteArraySource.
                () -> ByteBuffer.wrap(array, offset, length).asReadOnlyBuffer(),
                () -> {
                    // slice() to give the buffer an offset.
                    ByteBuffer buf = ByteBuffer.wrap(array, 0, array.length - extra);
                    buf.position(offset);
                    return buf.slice();
                },
                () -> {
                    // Same, but make it readOnly to ensure that we test the
                    // ByteBufferSource rather than the ByteArraySource.
                    ByteBuffer buf = ByteBuffer.wrap(array, 0, array.length - extra);
                    buf.position(offset);
                    return buf.slice().asReadOnlyBuffer();
                },
                () -> {
                    // Use both a position and an offset.
                    ByteBuffer buf = ByteBuffer.wrap(array, myOffset,
                            array.length - extra - myOffset);
                    buf = buf.slice();
                    buf.position(myPosition);
                    return buf;
                },
                () -> {
                    // Same, as readOnly.
                    ByteBuffer buf = ByteBuffer.wrap(array, myOffset,
                            array.length - extra - myOffset);
                    buf = buf.slice();
                    buf.position(myPosition);
                    return buf.asReadOnlyBuffer();
                },
                () -> {
                    // Direct ByteBuffer with a position.
                    ByteBuffer buf = ByteBuffer.allocateDirect(array.length);
                    buf.put(array);
                    buf.position(offset);
                    return buf;
                },
                () -> {
                    // Sliced direct ByteBuffer, for an offset.
                    ByteBuffer buf = ByteBuffer.allocateDirect(array.length);
                    buf.put(array);
                    buf.position(offset);
                    return buf.slice();
                },
                () -> {
                    // Direct ByteBuffer with position and offset.
                    ByteBuffer buf = ByteBuffer.allocateDirect(array.length);
                    buf.put(array);
                    buf.position(myOffset);
                    buf = buf.slice();
                    buf.position(myPosition);
                    return buf;
                },
        };
        for (int i = 0; i < suppliers.length; ++i) {
            ByteBuffer buffer = suppliers[i].get();
            final int position = buffer.position();
            ImageDecoder.Source src = ImageDecoder.createSource(buffer);
            try {
                Drawable drawable = ImageDecoder.decodeDrawable(src);
                assertNotNull(drawable);
            } catch (IOException e) {
                fail("Failed with exception " + e);
            }
            assertEquals("Mismatch for supplier " + i,
                    position, buffer.position());
        }
    }

    @Test
    public void testOffsetByteArray2(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record)
                    throws IOException {
        ImageDecoder.Source src = ImageDecoder.createSource(getAsByteArray(record.resId));
        Bitmap expected = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });

        final int offset = 10;
        final int extra = 15;
        final byte[] array = getAsByteArray(record.resId, offset, extra);
        src = ImageDecoder.createSource(array, offset, array.length - (offset + extra));
        Bitmap actual = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        assertTrue(actual.sameAs(expected));
    }

    @Test
    public void testResourceSource(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        ImageDecoder.Source src = ImageDecoder.createSource(getResources(), record.resId);
        try {
            Drawable drawable = ImageDecoder.decodeDrawable(src);
            assertNotNull(drawable);
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(record.resId) + " with " + e);
        }
    }

    private BitmapDrawable decodeBitmapDrawable(int resId) {
        ImageDecoder.Source src = ImageDecoder.createSource(getResources(), resId);
        try {
            Drawable drawable = ImageDecoder.decodeDrawable(src);
            assertNotNull(drawable);
            assertTrue(drawable instanceof BitmapDrawable);
            return (BitmapDrawable) drawable;
        } catch (IOException e) {
            fail("Failed " + Utils.getAsResourceUri(resId) + " with " + e);
            return null;
        }
    }

    @Test
    public void testUpscale(@TestParameter(valuesProvider = RecordProvider.class) Record record) {
        Resources res = getResources();
        final int originalDensity = res.getDisplayMetrics().densityDpi;

        try {
            final int resId = record.resId;

            // Set a high density. This will result in a larger drawable, but
            // not a larger Bitmap.
            res.getDisplayMetrics().densityDpi = DisplayMetrics.DENSITY_XXXHIGH;
            BitmapDrawable drawable = decodeBitmapDrawable(resId);

            Bitmap bm = drawable.getBitmap();
            assertEquals(record.width, bm.getWidth());
            assertEquals(record.height, bm.getHeight());

            assertTrue(drawable.getIntrinsicWidth() > record.width);
            assertTrue(drawable.getIntrinsicHeight() > record.height);

            // Set a low density. This will result in a smaller drawable and
            // Bitmap, unless the true density is DENSITY_MEDIUM, which matches
            // the density of the asset.
            res.getDisplayMetrics().densityDpi = DisplayMetrics.DENSITY_LOW;
            drawable = decodeBitmapDrawable(resId);
            bm = drawable.getBitmap();

            if (originalDensity == DisplayMetrics.DENSITY_MEDIUM) {
                // Although we've modified |densityDpi|, ImageDecoder knows the
                // true density matches the asset, so it will not downscale at
                // decode time.
                assertEquals(bm.getWidth(), record.width);
                assertEquals(bm.getHeight(), record.height);

                // The drawable should still be smaller.
                assertTrue(bm.getWidth() > drawable.getIntrinsicWidth());
                assertTrue(bm.getHeight() > drawable.getIntrinsicHeight());
            } else {
                // The bitmap is scaled down at decode time, so it matches the
                // drawable size, and is smaller than the original.
                assertTrue(bm.getWidth() < record.width);
                assertTrue(bm.getHeight() < record.height);

                assertEquals(bm.getWidth(), drawable.getIntrinsicWidth());
                assertEquals(bm.getHeight(), drawable.getIntrinsicHeight());
            }
        } finally {
            res.getDisplayMetrics().densityDpi = originalDensity;
        }
    }

    static class AssetRecord {
        public final String name;
        public final int width;
        public final int height;
        public final boolean isF16;
        public final boolean isGray;
        public final boolean hasAlpha;
        private final ColorSpace mColorSpace;

        AssetRecord(String name, int width, int height, boolean isF16,
                boolean isGray, boolean hasAlpha, ColorSpace colorSpace) {
            this.name = name;
            this.width = width;
            this.height = height;
            this.isF16 = isF16;
            this.isGray = isGray;
            this.hasAlpha = hasAlpha;
            mColorSpace = colorSpace;
        }

        public ColorSpace getColorSpace() {
            return mColorSpace;
        }

        public void checkColorSpace(ColorSpace requested, ColorSpace actual) {
            assertNotNull("Null ColorSpace for " + this.name, actual);
            if (this.isF16 && requested != null) {
                if (requested == ColorSpace.get(ColorSpace.Named.LINEAR_SRGB)) {
                    assertSame(ColorSpace.get(ColorSpace.Named.LINEAR_EXTENDED_SRGB), actual);
                } else if (requested == ColorSpace.get(ColorSpace.Named.SRGB)) {
                    assertSame(ColorSpace.get(ColorSpace.Named.EXTENDED_SRGB), actual);
                } else {
                    assertSame(requested, actual);
                }
            } else if (requested != null) {
                // If the asset is *not* 16 bit, requesting EXTENDED will promote to 16 bit.
                assertSame(requested, actual);
            } else if (mColorSpace == null) {
                assertEquals(this.name, "Unknown", actual.getName());
            } else {
                assertSame(this.name, mColorSpace, actual);
            }
        }

        @Override
        public String toString() {
            return this.name;
        }
    }

    static List<AssetRecord> getAssetRecords() {
        return Arrays.asList(new AssetRecord[] {
            // A null ColorSpace means that the color space is "Unknown".
            new AssetRecord("almost-red-adobe.png", 1, 1, false, false, false, null),
            new AssetRecord("green-p3.png", 64, 64, false, false, false,
                    ColorSpace.get(ColorSpace.Named.DISPLAY_P3)),
            new AssetRecord("green-srgb.png", 64, 64, false, false, false, sSRGB),
            new AssetRecord("blue-16bit-prophoto.png", 100, 100, true, false, true,
                    ColorSpace.get(ColorSpace.Named.PRO_PHOTO_RGB)),
            new AssetRecord("blue-16bit-srgb.png", 64, 64, true, false, false,
                    ColorSpace.get(ColorSpace.Named.EXTENDED_SRGB)),
            new AssetRecord("purple-cmyk.png", 64, 64, false, false, false, sSRGB),
            new AssetRecord("purple-displayprofile.png", 64, 64, false, false, false, null),
            new AssetRecord("red-adobergb.png", 64, 64, false, false, false,
                    ColorSpace.get(ColorSpace.Named.ADOBE_RGB)),
            new AssetRecord("translucent-green-p3.png", 64, 64, false, false, true,
                    ColorSpace.get(ColorSpace.Named.DISPLAY_P3)),
            new AssetRecord("grayscale-linearSrgb.png", 32, 32, false, true, false,
                    ColorSpace.get(ColorSpace.Named.LINEAR_SRGB)),
            new AssetRecord("grayscale-16bit-linearSrgb.png", 32, 32, true, false, true,
                    ColorSpace.get(ColorSpace.Named.LINEAR_EXTENDED_SRGB)),
            new AssetRecord("red-hlg-profile.png", 100, 100, false, false, true,
                    ColorSpace.get(ColorSpace.Named.BT2020_HLG)),
            new AssetRecord("red-pq-profile.png", 100, 100, false, false, true,
                    ColorSpace.get(ColorSpace.Named.BT2020_PQ)),
        });
    }



    @Test
    public void testAssetSource(
                    @TestParameter(valuesProvider = AssetRecordProvider.class) AssetRecord record) {
        AssetManager assets = getResources().getAssets();
        ImageDecoder.Source src = ImageDecoder.createSource(assets, record.name);
        try {
            Bitmap bm = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                if (record.isF16) {
                    // CTS infrastructure fails to create F16 HARDWARE Bitmaps, so this
                    // switches to using software.
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                }

                record.checkColorSpace(null, info.getColorSpace());
            });
            assertEquals(record.name, record.width, bm.getWidth());
            assertEquals(record.name, record.height, bm.getHeight());
            record.checkColorSpace(null, bm.getColorSpace());
            assertEquals(record.hasAlpha, bm.hasAlpha());
        } catch (IOException e) {
            fail("Failed to decode asset " + record.name + " with " + e);
        }
    }

    @Test
    public void testTargetColorSpace(
                    @TestParameter(valuesProvider = AssetRecordProvider.class) AssetRecord record) {
        AssetManager assets = getResources().getAssets();
        ImageDecoder.Source src = ImageDecoder.createSource(assets, record.name);
        for (ColorSpace cs : BitmapTest.getRgbColorSpaces()) {
            try {
                Bitmap bm = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                    if (record.isF16 || isExtended(cs)) {
                        // CTS infrastructure and some devices fail to create F16
                        // HARDWARE Bitmaps, so this switches to using software.
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    }
                    decoder.setTargetColorSpace(cs);
                });
                record.checkColorSpace(cs, bm.getColorSpace());
            } catch (IOException e) {
                fail("Failed to decode asset " + record.name + " to " + cs + " with " + e);
            }
        }
    }

    @Test
    public void testTargetColorSpaceNoF16HARDWARE(
                    @TestParameter(valuesProvider = AssetRecordProvider.class) AssetRecord record) {
        final ColorSpace EXTENDED_SRGB = ColorSpace.get(ColorSpace.Named.EXTENDED_SRGB);
        final ColorSpace LINEAR_EXTENDED_SRGB = ColorSpace.get(
                ColorSpace.Named.LINEAR_EXTENDED_SRGB);
        AssetManager assets = getResources().getAssets();
        ImageDecoder.Source src = ImageDecoder.createSource(assets, record.name);
        for (ColorSpace cs : new ColorSpace[] { EXTENDED_SRGB, LINEAR_EXTENDED_SRGB }) {
            try {
                Bitmap bm = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                    decoder.setTargetColorSpace(cs);
                });
                // If the ColorSpace does not match the request, it should be because
                // F16 + HARDWARE is not supported. In that case, it should match the non-
                // EXTENDED variant.
                ColorSpace actual = bm.getColorSpace();
                if (actual != cs) {
                    assertEquals(BitmapTest.ANDROID_BITMAP_FORMAT_RGBA_8888,
                                 BitmapTest.nGetFormat(bm));
                    if (cs == EXTENDED_SRGB) {
                        assertSame(ColorSpace.get(ColorSpace.Named.SRGB), actual);
                    } else {
                        assertSame(ColorSpace.get(ColorSpace.Named.LINEAR_SRGB), actual);
                    }
                }
            } catch (IOException e) {
                fail("Failed to decode asset " + record.name + " to " + cs + " with " + e);
            }
        }
    }

    private boolean isExtended(ColorSpace colorSpace) {
        return colorSpace == ColorSpace.get(ColorSpace.Named.EXTENDED_SRGB)
            || colorSpace == ColorSpace.get(ColorSpace.Named.LINEAR_EXTENDED_SRGB);
    }

    @Test
    public void testTargetColorSpaceUpconvert(
                    @TestParameter(valuesProvider = AssetRecordProvider.class) AssetRecord record) {
        // Verify that decoding an asset to EXTENDED upconverts to F16.
        AssetManager assets = getResources().getAssets();
        boolean[] trueFalse = new boolean[] { true, false };
        final ColorSpace linearExtended = ColorSpace.get(ColorSpace.Named.LINEAR_EXTENDED_SRGB);
        final ColorSpace linearSrgb = ColorSpace.get(ColorSpace.Named.LINEAR_SRGB);

        if (record.isF16) {
            // These assets decode to F16 by default.
            return;
        }
        ImageDecoder.Source src = ImageDecoder.createSource(assets, record.name);
        for (ColorSpace cs : BitmapTest.getRgbColorSpaces()) {
            for (boolean alphaMask : trueFalse) {
                try {
                    Bitmap bm = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                        // Force software so we can check the Config.
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        decoder.setTargetColorSpace(cs);
                        // This has no effect on non-gray assets.
                        decoder.setDecodeAsAlphaMaskEnabled(alphaMask);
                    });

                    if (record.isGray && alphaMask) {
                        assertSame(Bitmap.Config.ALPHA_8, bm.getConfig());
                        assertNull(bm.getColorSpace());
                    } else {
                        assertSame(cs, bm.getColorSpace());
                        if (isExtended(cs)) {
                            assertSame(Bitmap.Config.RGBA_F16, bm.getConfig());
                        } else {
                            assertSame(Bitmap.Config.ARGB_8888, bm.getConfig());
                        }
                    }
                } catch (IOException e) {
                    fail("Failed to decode asset " + record.name + " to " + cs + " with " + e);
                }

                // Using MEMORY_POLICY_LOW_RAM prevents upconverting.
                try {
                    Bitmap bm = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                        // Force software so we can check the Config.
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        decoder.setTargetColorSpace(cs);
                        decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM);
                        // This has no effect on non-gray assets.
                        decoder.setDecodeAsAlphaMaskEnabled(alphaMask);
                    });

                    assertNotEquals(Bitmap.Config.RGBA_F16, bm.getConfig());

                    if (record.isGray && alphaMask) {
                        assertSame(Bitmap.Config.ALPHA_8, bm.getConfig());
                        assertNull(bm.getColorSpace());
                    } else {
                        ColorSpace actual = bm.getColorSpace();
                        if (isExtended(cs)) {
                            if (cs == ColorSpace.get(ColorSpace.Named.EXTENDED_SRGB)) {
                                assertSame(ColorSpace.get(ColorSpace.Named.SRGB), actual);
                            } else if (cs == linearExtended) {
                                assertSame(linearSrgb, actual);
                            } else {
                                fail("Test error: did isExtended() change?");
                            }
                        } else {
                            assertSame(cs, actual);
                            if (bm.hasAlpha()) {
                                assertSame(Bitmap.Config.ARGB_8888, bm.getConfig());
                            } else {
                                assertSame(Bitmap.Config.RGB_565, bm.getConfig());
                            }
                        }
                    }
                } catch (IOException e) {
                    fail("Failed to decode asset " + record.name
                            + " with MEMORY_POLICY_LOW_RAM to " + cs + " with " + e);
                }
            }
        }
    }

    @Test
    public void testTargetColorSpaceIllegal() {
        ColorSpace noTransferParamsCS = new ColorSpace.Rgb("NoTransferParams",
                new float[]{ 0.640f, 0.330f, 0.300f, 0.600f, 0.150f, 0.060f },
                ColorSpace.ILLUMINANT_D50,
                x -> Math.pow(x, 1.0f / 2.2f), x -> Math.pow(x, 2.2f),
                0, 1);
        for (int resId : new int[] { R.drawable.png_test, R.drawable.animated }) {
            ImageDecoder.Source src = getCreator().apply(resId);
            for (ColorSpace cs : new ColorSpace[] {
                    ColorSpace.get(ColorSpace.Named.CIE_LAB),
                    ColorSpace.get(ColorSpace.Named.CIE_XYZ),
                    noTransferParamsCS,
            }) {
                try {
                    ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                        decoder.setTargetColorSpace(cs);
                    });
                    fail("Should have thrown an IllegalArgumentException for setTargetColorSpace("
                            + cs + ")!");
                } catch (IOException e) {
                    fail("Failed to decode png_test with " + e);
                } catch (IllegalArgumentException illegal) {
                    // This is expected.
                }
            }
        }
    }

    private Bitmap drawToBitmap(Drawable dr) {
        Bitmap bm = Bitmap.createBitmap(dr.getIntrinsicWidth(), dr.getIntrinsicHeight(),
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bm);
        dr.draw(canvas);
        return bm;
    }

    private void testReuse(ImageDecoder.Source src, String name) {
        Drawable first = null;
        try {
            first = ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        } catch (IOException e) {
            fail("Failed on first decode of " + name + " using " + src + "!");
        }

        Drawable second = null;
        try {
            second = ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        } catch (IOException e) {
            fail("Failed on second decode of " + name + " using " + src + "!");
        }

        assertEquals(first.getIntrinsicWidth(), second.getIntrinsicWidth());
        assertEquals(first.getIntrinsicHeight(), second.getIntrinsicHeight());

        Bitmap bm1 = drawToBitmap(first);
        Bitmap bm2 = drawToBitmap(second);
        assertTrue(BitmapUtils.compareBitmaps(bm1, bm2));
    }

    @Test
    public void testJpegInfiniteLoop() {
        ImageDecoder.Source src = getCreator().apply(R.raw.b78329453);
        try {
            ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                decoder.setTargetSampleSize(19);
            });
        } catch (IOException e) {
            fail();
        }
    }


    @Test
    @LargeTest
    public void testReuse(@TestParameter(valuesProvider = RecordProvider.class) Record record,
                          @TestParameter(valuesProvider = SourceCreatorProvider.class)
                                                            NamedParam<SourceCreator> f) {
        if (record.mimeType.equals("image/heif") || record.mimeType.equals("image/avif")) {
            // These images take too long for this test.
            return;
        }

        String name = Utils.getAsResourceUri(record.resId).toString();
        SourceCreator sc = f.value;
        ImageDecoder.Source src = sc.apply(record.resId);
        testReuse(src, name);
    }

    @Test
    public void testReuse2(@TestParameter(valuesProvider = RecordProvider.class) Record record) {
        if (record.mimeType.equals("image/heif") || record.mimeType.equals("image/avif")) {
            // These images take too long for this test.
            return;
        }

        String name = Utils.getAsResourceUri(record.resId).toString();
        ImageDecoder.Source src = ImageDecoder.createSource(getResources(), record.resId);
        testReuse(src, name);

        src = ImageDecoder.createSource(getAsFile(record.resId));
        testReuse(src, name);
    }


    @Test
    @DisabledOnRavenwood(blockedBy = {ContentResolver.class, Drawable.class})
    public void testReuseUri(@TestParameter(valuesProvider = RecordProvider.class) Record record,
                             @TestParameter(valuesProvider = UriCreatorProvider.class)
                                                                UriCreator f) {
        if (record.mimeType.equals("image/heif") || record.mimeType.equals("image/avif")) {
            // These images take too long for this test.
            return;
        }

        Uri uri = f.apply(record.resId);
        ImageDecoder.Source src = ImageDecoder.createSource(getContentResolver(), uri);
        testReuse(src, uri.toString());
    }

    @Test
    public void testReuseAssetRecords(
                    @TestParameter(valuesProvider = AssetRecordProvider.class) AssetRecord record) {
        AssetManager assets = getResources().getAssets();
        ImageDecoder.Source src = ImageDecoder.createSource(assets, record.name);
        testReuse(src, record.name);
    }

    @Test
    @DisabledOnRavenwood(blockedBy = AnimatedImageDrawable.class)
    public void testReuseAnimated() {
        ImageDecoder.Source src = getCreator().apply(R.drawable.animated);
        testReuse(src, "animated.gif");
    }

    @Test
    public void testAllRecordsSupportMimeType(
                    @TestParameter(valuesProvider = RecordProvider.class) Record record) {
        assertTrue(record.mimeType, ImageDecoder.isMimeTypeSupported(record.mimeType));
    }

    @Test
    public void testIsMimeTypeSupported() {
        for (String mimeType : new String[] {
                "image/vnd.wap.wbmp",
                "image/x-sony-arw",
                "image/x-canon-cr2",
                "image/x-adobe-dng",
                "image/x-nikon-nef",
                "image/x-nikon-nrw",
                "image/x-olympus-orf",
                "image/x-fuji-raf",
                "image/x-panasonic-rw2",
                "image/x-pentax-pef",
                "image/x-samsung-srw",
        }) {
            assertTrue(mimeType, ImageDecoder.isMimeTypeSupported(mimeType));
        }

        if (RavenwoodRule.isOnRavenwood()) {
            assertFalse(ImageDecoder.isMimeTypeSupported("image/heic"));
        } else {
            assertEquals(
                    "image/heic",
                    ImageDecoder.isMimeTypeSupported("image/heic"),
                    MediaUtils.hasDecoder(MediaFormat.MIMETYPE_VIDEO_HEVC));
        }

        assertFalse(ImageDecoder.isMimeTypeSupported("image/x-does-not-exist"));
    }

    @Test(expected = FileNotFoundException.class)
    @DisabledOnRavenwood(blockedBy = ContentResolver.class)
    public void testBadUri() throws IOException {
        Uri uri = new Uri.Builder()
                .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
                .authority("authority")
                .appendPath("drawable")
                .appendPath("bad")
                .build();
        ImageDecoder.Source src = ImageDecoder.createSource(getContentResolver(), uri);
        ImageDecoder.decodeDrawable(src);
    }

    @Test(expected = FileNotFoundException.class)
    @DisabledOnRavenwood(blockedBy = ContentResolver.class)
    public void testBadUri2() throws IOException {
        // This URI will attempt to open a file from EmptyProvider, which always
        // returns null. This test ensures that we throw FileNotFoundException,
        // instead of a NullPointerException when attempting to dereference null.
        Uri uri = Uri.parse(ContentResolver.SCHEME_CONTENT + "://"
                + "android.graphics.cts.assets/bad");
        ImageDecoder.Source src = ImageDecoder.createSource(getContentResolver(), uri);
        ImageDecoder.decodeDrawable(src);
    }

    @Test(expected = FileNotFoundException.class)
    @DisabledOnRavenwood(blockedBy = ContentResolver.class)
    public void testUriWithoutScheme() throws IOException {
        Uri uri = new Uri.Builder()
                .authority("authority")
                .appendPath("missing")
                .appendPath("scheme")
                .build();
        ImageDecoder.Source src = ImageDecoder.createSource(getContentResolver(), uri);
        ImageDecoder.decodeDrawable(src);
    }

    @Test(expected = FileNotFoundException.class)
    public void testBadCallable() throws IOException {
        ImageDecoder.Source src = ImageDecoder.createSource(() -> null);
        ImageDecoder.decodeDrawable(src);
    }

    private static class DngProvider extends TestParameterValuesProvider {
        @Override
        public List<String> provideValues(Context context) {
            return List.of(
                    "dngs/test_b449728942.dng",
                    "dngs/test_b449728942_2.dng",
                    "dngs/test_b453649377.dng",
                    "dngs/test_b456471290.dng",
                    "dngs/test_b456471487.dng",
                    "dngs/test_b461790658.dng",
                    "dngs/test_b467352655.dng",
                    "dngs/test_b467994310.dng",
                    "dngs/test_b467994860.dng",
                    "dngs/test_b470966846.dng",
                    "dngs/test_b470966773.dng",
                    "dngs/test_b470965296.dng",
                    "dngs/test_b470966318.dng",
                    "dngs/test_b470967228.dng",
                    "dngs/test_b462431872.dng",
                    "dngs/test_b442571110.dng",
                    "dngs/test_b513832249.dng",
                    "dngs/test_b503545094.dng",
                    "dngs/test_b503553100.dng",
                    "dngs/test_b532345517.dng",
                    "dngs/test_b512581304.dng");
        }
    }

    @Test
    public void testInterestingDngs(
            @TestParameter(valuesProvider = DngProvider.class) String filename) {
        AssetManager assets = getResources().getAssets();
        String[] mimeType = new String[1];
        try {
            final ImageDecoder.Source src = ImageDecoder.createSource(assets, filename);
            Bitmap result =
                    ImageDecoder.decodeBitmap(
                            src,
                            (decoder, info, s) -> {
                                mimeType[0] = info.getMimeType();
                            });
            assertNotNull(result);
            assertNotEquals(0, result.getWidth());
            assertNotEquals(0, result.getHeight());
        } catch (FileNotFoundException e) {
            fail("DNG asset " + filename + " not found!");
        } catch (IOException e) {
            // Acceptable behavior for these images
        }
        if (mimeType[0] != null) {
            assertEquals("image/x-adobe-dng", mimeType[0]);
        }
    }

    public static boolean has10BitHEVCDecoder() {
        MediaFormat format = new MediaFormat();
        format.setString(MediaFormat.KEY_MIME, "video/hevc");
        format.setInteger(
            MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10);
        format.setInteger(
            MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.HEVCMainTierLevel5);

        MediaCodecList mcl = new MediaCodecList(MediaCodecList.ALL_CODECS);
        if (mcl.findDecoderForFormat(format) == null) {
            return false;
        }
        return true;
    }

    private static boolean hasHEVCDecoderSupportsYUVP010() {
        MediaCodecList codecList = new MediaCodecList(MediaCodecList.ALL_CODECS);
        for (MediaCodecInfo mediaCodecInfo : codecList.getCodecInfos()) {
            if (mediaCodecInfo.isEncoder()) {
                continue;
            }
            for (String mediaType : mediaCodecInfo.getSupportedTypes()) {
                if (mediaType.equalsIgnoreCase("video/hevc")) {
                    MediaCodecInfo.CodecCapabilities codecCapabilities =
                            mediaCodecInfo.getCapabilitiesForType(mediaType);
                    for (int i = 0; i < codecCapabilities.colorFormats.length; ++i) {
                        if (codecCapabilities.colorFormats[i]
                                == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    @Test
    public void testMamiyaMakerNoteLoopTimeout() {
        AssetManager assets = getResources().getAssets();
        String filename = "dngs/test_b495712859.dng";

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<?> future =
                executor.submit(
                        () -> {
                            try {
                                final ImageDecoder.Source src =
                                        ImageDecoder.createSource(assets, filename);
                                ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {});
                            } catch (IOException e) {
                                // Acceptable behavior, we only care if it hangs
                            }
                        });

        try {
            // Wait for 5 seconds max. If it takes longer, it's likely hung.
            future.get(5, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            fail("Decode hung (infinite loop likely)");
        } catch (Exception e) {
            // Other exceptions are acceptable (e.g. execution exception due to invalid file)
        } finally {
            executor.shutdownNow();
        }
    }
}
