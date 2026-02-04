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

package android.graphics.cts.utils;

import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.graphics.ImageDecoder;

import com.android.graphics.hwui.flags.Flags;

import java.io.IOException;

public class DecoderUtils {
    /**
     * Programmatically enable remote out-of-process image decoding sandboxing.
     *
     * If the underlying feature flag is disabled, this is a no-op.
     */
    public static void enableSandboxing() {
        assumeTrue(Flags.imageDecoderSandbox());

        try {
            ImageDecoder.setSandboxEnabled(true);
        } catch (IOException e) {
            fail("Failed to enable sandboxing: " + e);
        }
    }

    /**
     * Enable sandboxing and ensure all sources get routed to the sandbox.
     *
     * Some sources are trusted by default which allows them to bypass the sandbox. For better
     * coverage when parameterizing tests with and without the sandbox, it is often useful to force
     * all sources through the sandbox.
     */
    public static void forceSandboxing() {
        enableSandboxing();
        ImageDecoder.setForceUntrusted(true);
    }

    /**
     * Programmatically disable remote out-of-process image decoding sandboxing and revert back to
     * standard local in-process decoding.
     *
     * Also, reset the forceUntrusted flag to false.
     *
     * If the underlying feature flag is disabled, the entire function is a no-op.
     */
    public static void disableSandboxing() {
        if (!Flags.imageDecoderSandbox()) {
            return;
        }

        try {
            ImageDecoder.setSandboxEnabled(false);
        } catch (IOException e) {
            fail("Failed to disable sandboxing: " + e);
        }

        ImageDecoder.setForceUntrusted(false);
    }
}
