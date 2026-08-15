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

package android.service.personalcontext.cts;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.util.Objects;

/**
 * Rule to allowlist a package in the PCC sandbox before a test is run and restore it afterwards.
 */
public final class AllowlistPccPackageRule implements TestRule {
    private final String mPackageName;

    public AllowlistPccPackageRule(String packageName) {
        mPackageName = Objects.requireNonNull(packageName);
    }

    @Override
    public Statement apply(Statement base, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                SystemUtil.runShellCommand("cmd pcc_sandbox add-allowed-package " + mPackageName);
                SystemUtil.runShellCommand(
                        "cmd pcc_sandbox enable-trust-instrumented-clients " + mPackageName);
                try {
                    base.evaluate();
                } finally {
                    SystemUtil.runShellCommand(
                            "cmd pcc_sandbox remove-allowed-package " + mPackageName);
                    SystemUtil.runShellCommand(
                            "cmd pcc_sandbox disable-trust-instrumented-clients " + mPackageName);
                }
            }
        };
    }
}
