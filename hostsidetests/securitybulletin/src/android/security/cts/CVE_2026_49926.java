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

import static com.android.sts.common.NativePoc.Bitness.ONLY32;
import static com.android.sts.common.NativePoc.Bitness.ONLY64;
import static com.android.sts.common.NativePocCrashAsserter.assertNoCrash;

import static com.google.common.truth.TruthJUnit.assume;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.NativePoc;
import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.sts.common.util.TombstoneUtils;
import com.android.sts.common.util.TombstoneUtils.Config.BacktraceFilterPattern;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_49926 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 513832249)
    @Test
    public void testPocCVE_2026_49926() {
        try {
            final String libraryName = "libjxl.so";
            final String vulnerableFunctionName = "GetUpsamplingStage";
            final String binaryName = "CVE-2026-49926";
            final TombstoneUtils.Config crashConfig =
                    new TombstoneUtils.Config()
                            .setProcessPatterns(binaryName)
                            .setBacktraceIncludes(
                                    new BacktraceFilterPattern(libraryName, vulnerableFunctionName))
                            .setSignals(TombstoneUtils.Signals.SIGABRT)
                            .setAbortMessageIncludes("ubsan: sub-overflow");

            final String abi = getDevice().getProperty("ro.product.cpu.abi");
            final boolean is64Bit = abi.contains("x86_64") || abi.contains("arm64");
            final String libPath = "/system/lib" + (is64Bit ? "64" : "") + "/libjxl.so";
            final String symbolName =
                    is64Bit
                            ? "_ZN3jxl18GetUpsamplingStageERKNS_19CustomTransformDataEmm"
                            : "_ZN3jxl18GetUpsamplingStageERKNS_19CustomTransformDataEjj";

            NativePoc.builder()
                    .pocName(binaryName)
                    .bitness(is64Bit ? ONLY64 : ONLY32)
                    .args(libPath, symbolName)
                    .asserter(assertNoCrash(crashConfig))
                    .build()
                    .run(this);
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }
}
