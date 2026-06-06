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
import android.app.Instrumentation;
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

import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.MockitoAnnotations;

/**
 * Tests that require test mode to be disabled.
 *
 * <p>Build/Install/Run: atest
 * CtsPersonalContextTestCases:PersonalContextManagerDisabledTestModeTest
 */
public class PersonalContextManagerDisabledTestModeTest {
    @ClassRule public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final RequiredServiceRule mRequiredServiceRule =
            new RequiredServiceRule(Util.PERSONAL_CONTEXT_SERVICE_NAME);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule public final DisableTestModeRule mDisableTestModeRule = new DisableTestModeRule();

    private final Instrumentation mInstrumentation = InstrumentationRegistry.getInstrumentation();

    private AutoCloseable mMockCloseable;

    private PersonalContextManager mPersonalContextManager;

    @Before
    public void setUp() throws Exception {
        mMockCloseable = MockitoAnnotations.openMocks(this);

        mPersonalContextManager =
                mInstrumentation.getTargetContext().getSystemService(PersonalContextManager.class);
    }

    @After
    public void tearDown() throws Exception {
        mMockCloseable.close();
    }

    @ApiTest(
            apis = {
                "android.service.personalcontext.PersonalContextManager"
                        + "#isPersonalContextModeEnabled",
            })
    @EnsureTestAppInstalled
    @Test
    public void testPersonalContextMode_defaultValue() {
        try (TestAppInstance testApp = testApp(sDeviceState)) {
            // Default value is disabled.
            assertThat(mPersonalContextManager.isPersonalContextModeEnabled(testApp.packageName()))
                    .isEqualTo(false);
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
    @Test
    public void testPersonalContextMode_noPermissions_fails() {
        try (TestAppInstance testApp = testApp(sDeviceState)) {
            assertThrows(
                    SecurityException.class,
                    () ->
                            mPersonalContextManager.setPersonalContextModeEnabled(
                                    testApp.packageName(), true));

            // Value has not changed since the call failed.
            assertThat(mPersonalContextManager.isPersonalContextModeEnabled(testApp.packageName()))
                    .isEqualTo(false);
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
