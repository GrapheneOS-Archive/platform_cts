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
 * Rule to allowlist an agent understander package in AllowlistManager before a test is run and
 * restore it afterwards if it was not already in the allowlist.
 */
public final class AllowlistAgentUnderstanderPackageRule implements TestRule {
    // Corresponds to AllowlistManager.ALLOWLIST_ID_PERSONAL_CONTEXT_AGENT_UNDERSTANDERS
    private static final int ALLOWLIST_ID_PERSONAL_CONTEXT_AGENT_UNDERSTANDERS = 9;

    private final String mPackageName;

    public AllowlistAgentUnderstanderPackageRule(String packageName) {
        mPackageName = Objects.requireNonNull(packageName);
    }

    @Override
    public Statement apply(Statement base, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                boolean alreadyAllowlisted = isPackageInShellAllowlist(mPackageName);
                if (!alreadyAllowlisted) {
                    SystemUtil.runShellCommand(
                            "cmd allowlist add-packages "
                                    + ALLOWLIST_ID_PERSONAL_CONTEXT_AGENT_UNDERSTANDERS
                                    + " "
                                    + mPackageName);
                }
                try {
                    base.evaluate();
                } finally {
                    if (!alreadyAllowlisted) {
                        SystemUtil.runShellCommand(
                                "cmd allowlist remove-package "
                                        + ALLOWLIST_ID_PERSONAL_CONTEXT_AGENT_UNDERSTANDERS
                                        + " "
                                        + mPackageName);
                    }
                }
            }
        };
    }

    private static boolean isPackageInShellAllowlist(String packageName) {
        String output =
                SystemUtil.runShellCommand(
                        "cmd allowlist list-shell-allowlist "
                                + ALLOWLIST_ID_PERSONAL_CONTEXT_AGENT_UNDERSTANDERS);
        return output != null && output.contains("packageName='" + packageName + "'");
    }
}
