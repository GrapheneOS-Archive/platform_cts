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

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.res.Resources;
import android.graphics.ImageDecoder;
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

    private void enableSandboxing() {
        try {
            ImageDecoder.setSandboxEnabled(true);
        } catch (IOException e) {
            fail("Failed to enable sandboxing: " + e);
        }
    }

    @After
    public void disableSandboxing() {
        try {
            ImageDecoder.setSandboxEnabled(false);
        } catch (IOException e) {
            fail("Failed to disable sandboxing: " + e);
        }
    }

    @Test
    public void testSandboxCrashRecovery()
            throws IOException, RemoteException, InterruptedException {
        enableSandboxing();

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
}
