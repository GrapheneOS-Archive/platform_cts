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

import static com.android.bedstead.testapps.TestAppsDeviceStateExtensionsKt.testApp;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.Manifest;
import android.content.res.Resources;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.personalcontext.Flags;
import android.service.personalcontext.PersonalContextManager;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission;
import com.android.bedstead.testapp.TestAppInstance;
import com.android.bedstead.testapps.annotations.EnsureTestAppInstalled;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.RequiredServiceRule;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;

/**
 * Tests that require test mode to be disabled.
 *
 * <p>Build/Install/Run: atest
 * CtsPersonalContextTestCases:PersonalContextManagerDisabledTestModeTest
 */
public class PersonalContextManagerDisabledTestModeTest {
    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final RequiredServiceRule requiredServiceRule =
            new RequiredServiceRule(Util.PERSONAL_CONTEXT_SERVICE_NAME);

    @Rule
    public final CheckFlagsRule checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public final DisablePersonalContextTestModeRule disableTestModeRule =
            new DisablePersonalContextTestModeRule();

    @Rule
    public final SetPersonalContextModeEnabledDefaultRule setDefaultModeRule =
            new SetPersonalContextModeEnabledDefaultRule(
                    SetPersonalContextModeEnabledDefaultRule.Mode.UNSET);

    private final PersonalContextManager mPersonalContextManager =
            InstrumentationRegistry.getInstrumentation()
                    .getTargetContext()
                    .getSystemService(PersonalContextManager.class);

    @ApiTest(
            apis = {
                "android.service.personalcontext.PersonalContextManager"
                        + "#isPersonalContextModeEnabled",
            })
    @EnsureTestAppInstalled
    @Test
    public void testPersonalContextMode_defaultValue() {
        try (TestAppInstance testApp = testApp(sDeviceState)) {
            final int resId =
                    Resources.getSystem()
                            .getIdentifier(
                                    "config_personalContextPerAppSettingDefault",
                                    "bool",
                                    "android");
            final boolean resourceDefault = resId != 0 && Resources.getSystem().getBoolean(resId);

            // From a clean slate, the framework calculates the per-app setting default value as:
            // (settingDefault || (flagEnabled && resourceDefault)). Since the setting default is
            // not set (false), the default is the flag && the resource default.
            final boolean expectedMode = Flags.perAppSettingResourceDefault() && resourceDefault;

            assertThat(mPersonalContextManager.isPersonalContextModeEnabled(testApp.packageName()))
                    .isEqualTo(expectedMode);
        }
    }
    @ApiTest(
            apis = {
                "android.service.personalcontext.PersonalContextManager"
                        + "#isPersonalContextModeEnabled",
                "android.service.personalcontext.PersonalContextManager"
                        + "#setPersonalContextModeEnabled",
            })
    @EnsureTestAppInstalled
    @RequiresFlagsEnabled(Flags.FLAG_ENFORCE_PERSONAL_CONTEXT_PERMISSIONS)
    @EnsureDoesNotHavePermission(Manifest.permission.CHANGE_PERSONAL_CONTEXT_MODE)
    @Test
    public void testPersonalContextMode_noPermissions_fails() {
        try (TestAppInstance testApp = testApp(sDeviceState)) {
            final boolean initialMode =
                    mPersonalContextManager.isPersonalContextModeEnabled(testApp.packageName());

            assertThrows(
                    SecurityException.class,
                    () ->
                            mPersonalContextManager.setPersonalContextModeEnabled(
                                    testApp.packageName(), !initialMode));

            // Value has not changed since the call failed.
            assertThat(mPersonalContextManager.isPersonalContextModeEnabled(testApp.packageName()))
                    .isEqualTo(initialMode);
        }
    }

    @ApiTest(
            apis = {
                "android.service.personalcontext.PersonalContextManager#setEnabled",
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENFORCE_PERSONAL_CONTEXT_PERMISSIONS)
    @EnsureDoesNotHavePermission(Manifest.permission.PERSONAL_CONTEXT_WRITE_SETTINGS)
    @Test
    public void testSetEnabledNoPermissions() {
        assertThrows(SecurityException.class, () -> mPersonalContextManager.setEnabled(true));
    }
}
