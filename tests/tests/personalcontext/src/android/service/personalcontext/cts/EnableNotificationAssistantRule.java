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

import android.app.stubs.shared.NotificationHelper;
import android.app.stubs.shared.TestNotificationAssistant;
import android.content.Context;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.util.Objects;

/**
 * Rule to enable a TestNotificationAssistant before a test is run and restore the previous
 * assistant afterwards.
 */
public final class EnableNotificationAssistantRule implements TestRule {
    private final String mPackageName;
    private TestNotificationAssistant mAssistant;

    public EnableNotificationAssistantRule(String packageName) {
        mPackageName = Objects.requireNonNull(packageName);
    }

    /** Returns the connected {@link TestNotificationAssistant} instance. */
    public TestNotificationAssistant getAssistant() {
        return mAssistant != null ? mAssistant : TestNotificationAssistant.getInstance();
    }

    @Override
    public Statement apply(Statement base, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                final Context context =
                        InstrumentationRegistry.getInstrumentation().getTargetContext();
                final NotificationHelper helper = new NotificationHelper(context);
                final String previousAssistant = helper.getEnabledAssistant();
                mAssistant = helper.enableAssistant(mPackageName);
                try {
                    base.evaluate();
                } finally {
                    helper.disableAssistant(mPackageName);
                    helper.enableOtherPkgAssistantIfNeeded(previousAssistant);
                }
            }
        };
    }
}
