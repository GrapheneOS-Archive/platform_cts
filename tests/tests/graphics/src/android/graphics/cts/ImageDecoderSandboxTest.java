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

package android.graphics.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.ImageDecoder.DecodeException;
import android.graphics.cts.utils.DecoderUtils;
import android.graphics.drawable.Drawable;
import android.os.RemoteException;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.InstrumentationRegistry;

import com.android.graphics.hwui.flags.Flags;

import com.google.testing.junit.testparameterinjector.TestParameterInjector;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;

@RunWith(TestParameterInjector.class)
@RequiresFlagsEnabled(Flags.FLAG_IMAGE_DECODER_SANDBOX)
public class ImageDecoderSandboxTest {
    /* ImageDecoderTest.java is parametarized to run with and without
     * sandboxing enabled. This class tests things specific to the sandboxed
     * code path
     */

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();


    @After public void cleanup() {
        DecoderUtils.disableSandboxing();
    }

    private static Resources getResources() {
        return InstrumentationRegistry.getTargetContext().getResources();
    }

    @Test
    public void testSandboxCrashRecovery()
            throws IOException, RemoteException, InterruptedException {
        DecoderUtils.enableSandboxing();

        // establish initial connection
        ImageDecoder.pingSandbox();

        // simulate crash
        try {
            ImageDecoder.crashSandbox();
        } catch (IllegalStateException e) {
            fail("Failed to crash sandbox");
        }

        boolean pingSuccessful = false;

        int retry = 0;
        while (!pingSuccessful && retry < 5) {
            try {
                ImageDecoder.pingSandbox();
                pingSuccessful = true;
            } catch (IOException e) {
                retry = retry + 1;
                Thread.sleep(1000);
            }
        }
        assertTrue(pingSuccessful);
    }

    @Test
    public void testSandboxInFlightCrash() throws IOException, RemoteException {
        DecoderUtils.enableSandboxing();
        ImageDecoder.Source src =
                    ImageDecoder.createSource(getResources(), R.drawable.png_test);

        src.setTrusted(false); // force remote decode
        ImageDecoder.OnHeaderDecodedListener listener =
                new ImageDecoder.OnHeaderDecodedListener() {
                    public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info,
                                                ImageDecoder.Source source) {
                        try {
                            ImageDecoder.crashSandbox();
                        } catch (Exception e) {
                            // expected
                        }
                    }
                };

        DecodeException thrown = assertThrows(DecodeException.class,
                () -> ImageDecoder.decodeBitmap(src, listener)
        );
        assertEquals(DecodeException.SANDBOX_UNREACHABLE, thrown.getError());

        // A new decoder from the same source should work fine (it will trigger a re-bind)
        Bitmap bm = ImageDecoder.decodeBitmap(src);
        assertNotNull(bm);
    }

    @Test
    public void testTrustedSourceSkipsSandbox() throws IOException {
        DecoderUtils.enableSandboxing();
        ImageDecoder.Source src = ImageDecoder.createSource(getResources(), R.drawable.png_test);
        assertTrue(src.isTrusted()); // Verify it's trusted by default

        // Add listener to simulate sandbox crash
        ImageDecoder.OnHeaderDecodedListener listener = (decoder, info, source) -> {
            try {
                ImageDecoder.crashSandbox();
            } catch (Exception e) {
                // expected
            }
        };

        // Decode should succeed because it runs locally (bypassing sandbox)
        Bitmap bm = ImageDecoder.decodeBitmap(src, listener);
        assertNotNull(bm);
    }

    @Test
    public void testUntrustedSourceUsesSandbox() throws IOException {
        DecoderUtils.enableSandboxing();
        ImageDecoder.Source src = ImageDecoder.createSource(getResources(), R.drawable.png_test);
        src.setTrusted(false); // Force it to be untrusted
        assertFalse(src.isTrusted());

        ImageDecoder.OnHeaderDecodedListener listener = (decoder, info, source) -> {
            try {
                ImageDecoder.crashSandbox();
            } catch (Exception e) {
                // expected
            }
        };

        DecodeException thrown = assertThrows(DecodeException.class,
                () -> ImageDecoder.decodeBitmap(src, listener)
        );
        assertEquals(DecodeException.SANDBOX_UNREACHABLE, thrown.getError());
    }

    @Test
    public void testSandboxDisabledLocalFallback() throws IOException {
        assertFalse(ImageDecoder.isSandboxEnabled());
        ImageDecoder.Source src = ImageDecoder.createSource(getResources(), R.drawable.png_test);
        src.setTrusted(false); // Explicitly untrusted

        // Decode should succeed locally since sandbox is disabled
        Bitmap bm = ImageDecoder.decodeBitmap(src);
        assertNotNull(bm);
    }

    @Test
    public void testSandboxDisabledThrowsIllegalState() {
        assertFalse(ImageDecoder.isSandboxEnabled());
        assertThrows(IllegalStateException.class, ImageDecoder::pingSandbox);
        assertThrows(IllegalStateException.class, ImageDecoder::crashSandbox);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMAGE_DECODER_SANDBOX)
    public void testSetTrustedImmutableAfterDecodeBitmap() throws IOException {
        DecoderUtils.enableSandboxing();
        ImageDecoder.Source src = ImageDecoder.createSource(getResources(), R.drawable.png_test);
        assertTrue(src.isTrusted());
        src.setTrusted(false);
        assertFalse(src.isTrusted());

        Bitmap bm = ImageDecoder.decodeBitmap(src);
        assertNotNull(bm);

        assertThrows(IllegalStateException.class, () -> src.setTrusted(false));
        assertThrows(IllegalStateException.class, () -> src.setTrusted(true));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMAGE_DECODER_SANDBOX)
    public void testSetTrustedImmutableAfterDecodeDrawable() throws IOException {
        DecoderUtils.enableSandboxing();
        ImageDecoder.Source src = ImageDecoder.createSource(getResources(), R.drawable.png_test);
        assertTrue(src.isTrusted());
        src.setTrusted(false);
        assertFalse(src.isTrusted());

        Drawable d = ImageDecoder.decodeDrawable(src);
        assertNotNull(d);

        assertThrows(IllegalStateException.class, () -> src.setTrusted(false));
        assertThrows(IllegalStateException.class, () -> src.setTrusted(true));
    }
}
