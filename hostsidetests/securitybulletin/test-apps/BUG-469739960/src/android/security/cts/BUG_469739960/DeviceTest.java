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

package android.security.cts.BUG_469739960;

import static android.Manifest.permission.MASTER_CLEAR;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;

import static com.google.common.truth.Truth.assertWithMessage;
import static com.google.common.truth.TruthJUnit.assume;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.IBinder;

import androidx.test.runner.AndroidJUnit4;

import com.android.microxr.systemui.IFactoryReset;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Objects;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {

    @Test
    public void testPocBUG_469739960() {
        try {
            // Verify if the device supports the XR peripheral feature.
            final Context context = getApplicationContext();
            final PackageManager packageManager = context.getPackageManager();
            assume().withMessage("Device does not support XR peripheral feature.")
                    .that(packageManager.hasSystemFeature(PackageManager.FEATURE_XR_PERIPHERAL))
                    .isTrue();

            // Verify that the test app does not have the 'MASTER_CLEAR' permission.
            assume().withMessage("Test app must not have the 'MASTER_CLEAR' permission.")
                    .that(context.checkSelfPermission(MASTER_CLEAR))
                    .isEqualTo(PackageManager.PERMISSION_DENIED);

            // Fetch the package name of the MicroXR System UI APK.
            final Intent lockedBootIntent = new Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED);
            final List<ResolveInfo> resolveInfos =
                    packageManager.queryBroadcastReceivers(lockedBootIntent, /* flags= */ 0);
            final String microXrSystemUiPackageName =
                    resolveInfos.stream()
                            .map(resolveInfo -> resolveInfo.activityInfo)
                            .filter(Objects::nonNull)
                            .map(activityInfo -> activityInfo.packageName)
                            .filter(Objects::nonNull)
                            .filter(packageName -> packageName.contains("microxr.systemui"))
                            .findFirst()
                            .orElse(null);
            assume().withMessage("Unable to resolve microXrSystemUiPackageName dynamically.")
                    .that(microXrSystemUiPackageName)
                    .isNotNull();

            // Load 'FactoryResetManager' class from the MicroXR System UI APK.
            final String factoryResetManagerClassName =
                    "com.android.microxr.systemui.factoryreset.FactoryResetManager";
            final ClassLoader classLoader =
                    context.createPackageContext(
                                    microXrSystemUiPackageName,
                                    Context.CONTEXT_IGNORE_SECURITY | Context.CONTEXT_INCLUDE_CODE)
                            .getClassLoader();
            final Class factoryResetManagerClass =
                    classLoader.loadClass(factoryResetManagerClassName);

            // Use reflection to load 'FactoryResetManager' constructor and arguments.
            final Constructor[] factoryResetManagerConstructors =
                    factoryResetManagerClass.getDeclaredConstructors();
            assume().withMessage("FactoryResetManager class must have at least one constructor.")
                    .that(factoryResetManagerConstructors.length)
                    .isGreaterThan(0);
            final Constructor factoryResetManagerConstructor = factoryResetManagerConstructors[0];
            factoryResetManagerConstructor.setAccessible(true);
            final Class[] parameterTypes = factoryResetManagerConstructor.getParameterTypes();
            assume().withMessage("FactoryResetManager constructor must have at least one argument.")
                    .that(parameterTypes.length)
                    .isGreaterThan(0);
            assume().withMessage(
                            "FactoryResetManager constructor's first argument must be Context.")
                    .that(parameterTypes[0])
                    .isEqualTo(Context.class);

            // Create an instance of 'FactoryResetManager' via reflection with context as argument.
            final Object[] constructorArgs = new Object[parameterTypes.length];
            constructorArgs[0] = context;
            final Object factoryResetManager =
                    factoryResetManagerConstructor.newInstance(constructorArgs);

            // Create an instance of 'IFactoryReset.Stub' via reflection from 'mBinder' field.
            final IBinder binder =
                    (IBinder)
                            getField(factoryResetManagerClass, "mBinder").get(factoryResetManager);
            final IFactoryReset factoryReset = IFactoryReset.Stub.asInterface(binder);
            try {
                boolean isVulnerable = false;
                final Field mStateField = getField(factoryResetManagerClass, "mState");
                final Class stateClass =
                        classLoader.loadClass(factoryResetManagerClassName + "$State");
                final Object[] states = stateClass.getEnumConstants();

                // Reset state to 'IDLE' and invoke 'initiateFactoryReset' method.
                setFieldValue(mStateField, factoryResetManager, states[0]);
                factoryReset.initiateFactoryReset();
                Object fetchedState = mStateField.get(factoryResetManager);
                isVulnerable |= (fetchedState.equals(states[1]));

                // Reset state to 'IDLE' and invoke 'confirmFactoryReset' method.
                setFieldValue(mStateField, factoryResetManager, states[0]);
                factoryReset.confirmFactoryReset();

                // Reset state to 'INITIATED' and invoke 'cancelFactoryReset' method.
                setFieldValue(mStateField, factoryResetManager, states[1]);
                factoryReset.cancelFactoryReset();
                isVulnerable |= (fetchedState.equals(states[0]));

                // With fix, Security Exception will be thrown if application tries to invoke
                // factory reset manager methods without required 'MASTER_CLEAR' permission.
                // Without fix, test app can invoke factory reset manager methods without
                // required 'MASTER_CLEAR' permission and its state changes.
                assertWithMessage(
                                "Device is vulnerable to b/469739960!! An app can factory reset the"
                                        + " XR device by SystemUiService without additional"
                                        + " permission.")
                        .that(isVulnerable)
                        .isFalse();
            } catch (SecurityException e) {
                // With fix, thrown Security Exception contains 'MASTER_CLEAR' in message.
                final String message = e.getMessage();
                if (message != null && message.contains(MASTER_CLEAR)) {
                    return;
                } else {
                    // Throw back unexpected Security Exceptions.
                    throw e;
                }
            }
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }

    private void setFieldValue(Field field, Object instance, Object value) throws Exception {
        field.set(instance, value);
        Object fetchedValue = field.get(instance);
        assume().withMessage(
                        "Unable to set field '%s' in class '%s' to value: '%s'.",
                        field.getName(), instance.getClass().getName(), value)
                .that(fetchedValue)
                .isEqualTo(value);
    }

    private Field getField(Class clazz, String fieldName) throws Exception {
        for (Field field : clazz.getDeclaredFields()) {
            if (fieldName.equals(field.getName())) {
                field.setAccessible(true);
                return field;
            }
        }
        throw new Exception(
                String.format(
                        "Unable to get field '%s' in class '%s'.", fieldName, clazz.getName()));
    }
}
