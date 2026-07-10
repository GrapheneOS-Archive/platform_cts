/*
 * Copyright 2026 The Android Open Source Project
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

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.io.IOException;

/**
 * Rule to ensure PersonalContextManagerService test mode is disabled during tests.
 *
 * <p>Queries the active test mode via {@code cmd personal_context get-test-mode} before evaluation
 * and restores the saved operating mode during teardown.
 */
public final class DisablePersonalContextTestModeRule implements TestRule {
    @Override
    public Statement apply(Statement base, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                final String initialMode = getTestMode();

                if (!"disabled".equals(initialMode)) {
                    setTestMode("disabled");
                }

                try {
                    base.evaluate();
                } finally {
                    if (!"disabled".equals(initialMode)) {
                        setTestMode(initialMode);
                    }
                }
            }
        };
    }

    private static String getTestMode() throws IOException {
        return SystemUtil.runShellCommand(
                        InstrumentationRegistry.getInstrumentation(),
                        "cmd personal_context get-test-mode")
                .trim();
    }

    private static void setTestMode(String mode) throws IOException {
        SystemUtil.runShellCommand(
                InstrumentationRegistry.getInstrumentation(),
                "cmd personal_context set-test-mode " + mode);
    }
}
