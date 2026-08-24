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

import static org.junit.Assume.assumeNotNull;

import android.content.Context;
import android.service.personalcontext.PersonalContextManager;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

/**
 * Rule to ensure personal_context_mode_enabled_default is set during tests.
 *
 * <p>Note: We execute secure settings updates wrapped in {@code runWithShellPermissionIdentity} so
 * shell permissions are acquired strictly for the read/write call and dropped before test runs.
 */
public final class SetPersonalContextModeEnabledDefaultRule implements TestRule {
    public enum Mode {
        DISABLED(0),
        ENABLED(1),
        UNSET(-1);

        private final int mValue;

        Mode(int value) {
            mValue = value;
        }

        int getValue() {
            return mValue;
        }

        static Mode fromValue(int value) {
            for (Mode mode : values()) {
                if (mode.mValue == value) {
                    return mode;
                }
            }
            throw new IllegalArgumentException("Unknown mode: " + value);
        }
    }

    private final Mode mMode;

    public SetPersonalContextModeEnabledDefaultRule(Mode mode) {
        mMode = mode;
    }

    @Override
    public Statement apply(Statement base, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                final Context context =
                        InstrumentationRegistry.getInstrumentation().getTargetContext();
                final PersonalContextManager pcm =
                        context.getSystemService(PersonalContextManager.class);
                assumeNotNull(pcm);

                final Mode initialVal = getMode(pcm);

                try {
                    setMode(pcm, mMode);
                    base.evaluate();
                } finally {
                    setMode(pcm, initialVal);
                }
            }
        };
    }

    private static Mode getMode(PersonalContextManager pcm) {
        return SystemUtil.runWithShellPermissionIdentity(
                () -> Mode.fromValue(pcm.getPersonalContextModeEnabledDefault()));
    }

    private static void setMode(PersonalContextManager pcm, Mode mode) {
        SystemUtil.runWithShellPermissionIdentity(
                () -> pcm.setPersonalContextModeEnabledDefault(mode.getValue()));
    }
}
