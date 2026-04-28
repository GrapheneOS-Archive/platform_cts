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

package android.security.cts;

import static com.android.sts.common.GhidraFunctionOffsets.getFunctionOffsetsAsCmdLineArgs;
import static com.android.sts.common.NativePocStatusAsserter.assertNotVulnerableExitCode;

import static com.google.common.truth.TruthJUnit.assume;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.Ghidra;
import com.android.sts.common.NativePoc;
import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2025_64720 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 463995203)
    @Test
    public void testPocCVE_2025_64720() {
        try {
            // Check if 'libpng.so' is present on the device
            final ITestDevice device = getDevice();
            final String libraryPath = "/system/lib64/libpng.so";
            assume().withMessage("libpng.so not found on device")
                    .that(device.doesFileExist(libraryPath))
                    .isTrue();

            // Use Ghidra to dynamically extract the offset of the vulnerable function.
            final String[] functionOffsets =
                    getFunctionOffsetsAsCmdLineArgs(
                                    new Ghidra(this),
                                    new File(libraryPath),
                                    List.of("png_init_read_transformations" /* function name */))
                            .split(" ");
            assume().withMessage("Failed to extract function offset via Ghidra")
                    .that(functionOffsets.length)
                    .isGreaterThan(0);

            // Run the C++ PoC using the dynamic library path and Ghidra offset.
            // Without the fix, libpng erroneously composites the alpha against the background which
            // is detected and 'EXIT_VULNERABLE' is returned.
            // With the fix, libpng correctly respects the flag and premultiplies the alpha and
            // 'EXIT_SUCCESS' is returned.
            NativePoc.builder()
                    .pocName("CVE-2025-64720" /* binaryName */)
                    .args(libraryPath, functionOffsets[0])
                    .asserter(assertNotVulnerableExitCode())
                    .build()
                    .run(this);

        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }
}
