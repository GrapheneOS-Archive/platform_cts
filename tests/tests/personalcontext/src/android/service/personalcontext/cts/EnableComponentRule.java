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

import android.content.ComponentName;
import android.content.pm.PackageManager;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.util.Objects;

/** Rule to enable a component before a test is run and restore its state afterwards. */
public final class EnableComponentRule implements TestRule {
    private final ComponentName mComponentName;

    public EnableComponentRule(ComponentName componentName) {
        mComponentName = Objects.requireNonNull(componentName);
    }

    @Override
    public Statement apply(Statement base, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                final PackageManager pm =
                        InstrumentationRegistry.getInstrumentation()
                                .getTargetContext()
                                .getPackageManager();
                final int original = pm.getComponentEnabledSetting(mComponentName);
                SystemUtil.runWithShellPermissionIdentity(
                        () ->
                                pm.setComponentEnabledSetting(
                                        mComponentName,
                                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                                        PackageManager.DONT_KILL_APP));
                try {
                    base.evaluate();
                } finally {
                    SystemUtil.runWithShellPermissionIdentity(
                            () ->
                                    pm.setComponentEnabledSetting(
                                            mComponentName,
                                            original,
                                            PackageManager.DONT_KILL_APP));
                }
            }
        };
    }
}
