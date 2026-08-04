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

package com.android.cts.devicepolicy;

import static org.junit.Assume.assumeTrue;

import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.device.ITestDevice;

import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Custom rule used to skip tests when the device doesn't support single user device management
 * modes, i.e. DO / COPE.
 */
public final class SingleUserDeviceManagementRule implements TestRule {

    public static final String RESOURCE_PACKAGE = "android";
    public static final String RESOURCE_NAME =
            "android:bool/config_disableSingleUserDeviceManagementModes";

    private final BaseDevicePolicyTest mTest;

    public SingleUserDeviceManagementRule(BaseDevicePolicyTest test) {
        mTest = test;
    }

    @Override
    public Statement apply(final Statement base, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                ITestDevice testDevice = mTest.getDevice();
                assumeTrue("Test device is not available", testDevice != null);

                if (testRequiresSingleUserDeviceManagement()) {
                    assumeTrue(getSingleUserManagementModesEnabled(testDevice));
                }

                base.evaluate();
            }

            private boolean getSingleUserManagementModesEnabled(ITestDevice device)
                    throws DeviceNotAvailableException {
                String result =
                        device.executeShellCommand(
                                "cmd overlay lookup " + RESOURCE_PACKAGE + " " + RESOURCE_NAME);
                return "false".equalsIgnoreCase(result != null ? result.trim() : "");
            }

            private boolean testRequiresSingleUserDeviceManagement() {
                // Method annotation
                if (description.getAnnotation(RequiresSingleUserDeviceManagementModes.class)
                        != null) {
                    return true;
                }

                // Class annotation
                Class<?> clazz = description.getTestClass();
                while (clazz != Object.class) {
                    if (clazz.getAnnotation(RequiresSingleUserDeviceManagementModes.class)
                            != null) {
                        return true;
                    }
                    clazz = clazz.getSuperclass();
                }
                return false;
            }
        };
    }

    /**
     * Used to annotate a test method that requires single user management modes, i.e. DO or COPE.
     * Tests annotated with this annotation will be skipped if single user management modes are
     * disabled.
     *
     * <p><b>NOTE: </b>it doesn't work when used on overridden test methods (as {@code JUnit} will
     * only return the annotations of the superclass method).
     */
    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.METHOD, ElementType.TYPE})
    public @interface RequiresSingleUserDeviceManagementModes {}
}
