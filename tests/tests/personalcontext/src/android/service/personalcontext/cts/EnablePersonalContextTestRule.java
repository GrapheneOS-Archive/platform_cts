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

import static com.google.common.truth.Truth.assertThat;

import android.content.Context;
import android.service.personalcontext.PersonalContextManager;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.PermissionContext;

import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class EnablePersonalContextTestRule implements TestRule {
    private static final long TIMEOUT_MS = 5000;
    private final Context mContext;

    public EnablePersonalContextTestRule() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Override
    public Statement apply(Statement base, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                try (PermissionContext ignored =
                        TestApis.permissions()
                                .withPermission(
                                        android.Manifest.permission.PERSONAL_CONTEXT_WRITE_SETTINGS,
                                        android.Manifest.permission
                                                .PERSONAL_CONTEXT_READ_SETTINGS)) {
                    final PersonalContextManager personalContextManager =
                            mContext.getSystemService(PersonalContextManager.class);
                    final boolean wasEnabled = personalContextManager.isEnabled();
                    final CountDownLatch enabledLatch = new CountDownLatch(1);
                    final Runnable enabledListener =
                            () -> {
                                if (personalContextManager.isEnabled()) {
                                    enabledLatch.countDown();
                                }
                            };
                    personalContextManager.registerOnPersonalContextEnabledChangedListener(
                            mContext.getMainExecutor(), enabledListener);
                    try {
                        personalContextManager.setEnabled(true);
                        if (!personalContextManager.isEnabled()) {
                            assertThat(enabledLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                                    .isTrue();
                        }
                        base.evaluate();
                    } finally {
                        personalContextManager.unregisterOnPersonalContextEnabledChangedListener(
                                enabledListener);
                        personalContextManager.setEnabled(wasEnabled);
                    }
                }
            }
        };
    }
}
