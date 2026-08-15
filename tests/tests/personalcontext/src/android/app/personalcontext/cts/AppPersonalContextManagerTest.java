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

package android.app.personalcontext.cts;

import static com.android.bedstead.testapps.TestAppsDeviceStateExtensionsKt.testApp;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import android.Manifest;
import android.app.Instrumentation;
import android.app.personalcontext.PersonalContextManager;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.personalcontext.Flags;
import android.service.personalcontext.cts.Util;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.bedstead.testapp.TestAppInstance;
import com.android.bedstead.testapps.annotations.EnsureTestAppInstalled;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.RequiredServiceRule;

import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.Executors;

/** Build/Install/Run: atest CtsPersonalContextTestCases:AppPersonalContextManagerTest */
@RequiresFlagsEnabled(Flags.FLAG_PUBLIC_APIS)
@RunWith(BedsteadJUnit4.class)
public class AppPersonalContextManagerTest {
    private static final long CALLBACK_TIMEOUT_MS = 5000;

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final RequiredServiceRule mRequiredServiceRule =
            new RequiredServiceRule(Util.PERSONAL_CONTEXT_SERVICE_NAME);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private final Instrumentation mInstrumentation = InstrumentationRegistry.getInstrumentation();

    private PersonalContextManager mPersonalContextManager;

    @Before
    public void setUp() {
        mPersonalContextManager =
                mInstrumentation.getTargetContext().getSystemService(PersonalContextManager.class);
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager#isEnabled",
                "android.app.personalcontext.PersonalContextManager#setEnabled",
            })
    @EnsureHasPermission(
            value = {
                Manifest.permission.PERSONAL_CONTEXT_WRITE_SETTINGS,
                Manifest.permission.PERSONAL_CONTEXT_READ_SETTINGS,
            })
    @Test
    public void testIsEnabled() {
        final boolean initialEnabled = mPersonalContextManager.isEnabled();
        try {
            mPersonalContextManager.setEnabled(true);
            assertThat(mPersonalContextManager.isEnabled()).isTrue();
        } finally {
            mPersonalContextManager.setEnabled(initialEnabled);
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager#isEnabled",
                "android.app.personalcontext.PersonalContextManager#setEnabled",
            })
    @EnsureHasPermission(
            value = {
                Manifest.permission.PERSONAL_CONTEXT_WRITE_SETTINGS,
                Manifest.permission.PERSONAL_CONTEXT_READ_SETTINGS,
            })
    @Test
    public void testIsDisabled() {
        final boolean initialEnabled = mPersonalContextManager.isEnabled();
        try {
            mPersonalContextManager.setEnabled(false);
            assertThat(mPersonalContextManager.isEnabled()).isFalse();
        } finally {
            mPersonalContextManager.setEnabled(initialEnabled);
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager#isEnabled",
                "android.app.personalcontext.PersonalContextManager#setEnabled",
            })
    @EnsureHasPermission(
            value = {
                Manifest.permission.PERSONAL_CONTEXT_WRITE_SETTINGS,
                Manifest.permission.PERSONAL_CONTEXT_READ_SETTINGS,
            })
    @Test
    public void testSetEnabled_toggle() {
        final boolean initialEnabled = mPersonalContextManager.isEnabled();
        try {
            mPersonalContextManager.setEnabled(false);
            assertThat(mPersonalContextManager.isEnabled()).isFalse();

            mPersonalContextManager.setEnabled(true);
            assertThat(mPersonalContextManager.isEnabled()).isTrue();
        } finally {
            mPersonalContextManager.setEnabled(initialEnabled);
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager"
                        + "#registerOnPersonalContextEnabledChangedListener",
                "android.app.personalcontext.PersonalContextManager#setEnabled",
            })
    @EnsureHasPermission(
            value = {
                Manifest.permission.PERSONAL_CONTEXT_WRITE_SETTINGS,
                Manifest.permission.PERSONAL_CONTEXT_READ_SETTINGS,
            })
    @Test
    public void testRegisterOnPersonalContextEnabledChangedListener() {
        final boolean initialEnabled = mPersonalContextManager.isEnabled();
        final Runnable listener = mock(Runnable.class);

        mPersonalContextManager.registerOnPersonalContextEnabledChangedListener(
                Executors.newSingleThreadExecutor(), listener);

        try {
            mPersonalContextManager.setEnabled(!initialEnabled);
            verify(listener, timeout(CALLBACK_TIMEOUT_MS)).run();
        } finally {
            mPersonalContextManager.unregisterOnPersonalContextEnabledChangedListener(listener);
            mPersonalContextManager.setEnabled(initialEnabled);
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager"
                        + "#registerOnPersonalContextEnabledChangedListener",
                "android.app.personalcontext.PersonalContextManager"
                        + "#unregisterOnPersonalContextEnabledChangedListener",
                "android.app.personalcontext.PersonalContextManager#setEnabled",
            })
    @EnsureHasPermission(
            value = {
                Manifest.permission.PERSONAL_CONTEXT_WRITE_SETTINGS,
                Manifest.permission.PERSONAL_CONTEXT_READ_SETTINGS,
            })
    @Test
    public void testUnregisterOnPersonalContextEnabledChangedListener() {
        final boolean initialEnabled = mPersonalContextManager.isEnabled();
        final Runnable unregisteredListener = mock(Runnable.class);
        final Runnable activeListener = mock(Runnable.class);

        mPersonalContextManager.registerOnPersonalContextEnabledChangedListener(
                Executors.newSingleThreadExecutor(), unregisteredListener);
        mPersonalContextManager.registerOnPersonalContextEnabledChangedListener(
                Executors.newSingleThreadExecutor(), activeListener);
        mPersonalContextManager.unregisterOnPersonalContextEnabledChangedListener(
                unregisteredListener);

        try {
            // Toggle in first direction: activeListener must be notified, unregisteredListener
            // should not be
            mPersonalContextManager.setEnabled(!initialEnabled);
            verify(activeListener, timeout(CALLBACK_TIMEOUT_MS)).run();
            verify(unregisteredListener, never()).run();

            // Toggle back in second direction: activeListener must be notified again,
            // unregisteredListener still should not be
            mPersonalContextManager.setEnabled(initialEnabled);
            verify(activeListener, timeout(CALLBACK_TIMEOUT_MS).times(2)).run();
            verify(unregisteredListener, never()).run();
        } finally {
            mPersonalContextManager.unregisterOnPersonalContextEnabledChangedListener(
                    activeListener);
            mPersonalContextManager.setEnabled(initialEnabled);
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager"
                        + "#registerOnPersonalContextEnabledChangedListener",
                "android.app.personalcontext.PersonalContextManager"
                        + "#unregisterOnPersonalContextEnabledChangedListener",
                "android.app.personalcontext.PersonalContextManager#setEnabled",
            })
    @EnsureHasPermission(
            value = {
                Manifest.permission.PERSONAL_CONTEXT_WRITE_SETTINGS,
                Manifest.permission.PERSONAL_CONTEXT_READ_SETTINGS,
            })
    @Test
    public void testRegisterOnPersonalContextEnabledChangedListener_multipleListeners() {
        final boolean initialEnabled = mPersonalContextManager.isEnabled();
        final Runnable listener1 = mock(Runnable.class);
        final Runnable listener2 = mock(Runnable.class);

        mPersonalContextManager.registerOnPersonalContextEnabledChangedListener(
                Executors.newSingleThreadExecutor(), listener1);
        mPersonalContextManager.registerOnPersonalContextEnabledChangedListener(
                Executors.newSingleThreadExecutor(), listener2);

        try {
            // Both listeners should receive the first toggle
            mPersonalContextManager.setEnabled(!initialEnabled);
            verify(listener1, timeout(CALLBACK_TIMEOUT_MS)).run();
            verify(listener2, timeout(CALLBACK_TIMEOUT_MS)).run();

            // Unregister listener1 only
            mPersonalContextManager.unregisterOnPersonalContextEnabledChangedListener(listener1);

            // Toggle back: listener2 should be called again, listener1 should not be called again
            mPersonalContextManager.setEnabled(initialEnabled);

            verify(listener2, timeout(CALLBACK_TIMEOUT_MS).times(2)).run();
            verify(listener1, timeout(CALLBACK_TIMEOUT_MS).times(1)).run();
        } finally {
            mPersonalContextManager.unregisterOnPersonalContextEnabledChangedListener(listener1);
            mPersonalContextManager.unregisterOnPersonalContextEnabledChangedListener(listener2);
            mPersonalContextManager.setEnabled(initialEnabled);
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager"
                        + "#registerOnPersonalContextEnabledChangedListener",
                "android.app.personalcontext.PersonalContextManager"
                        + "#unregisterOnPersonalContextEnabledChangedListener",
            })
    @Test
    public void
            testRegisterOnPersonalContextEnabledChangedListener_nullParameters_throwsException() {
        assertThrows(
                NullPointerException.class,
                () ->
                        mPersonalContextManager.registerOnPersonalContextEnabledChangedListener(
                                null, () -> {}));
        assertThrows(
                NullPointerException.class,
                () ->
                        mPersonalContextManager.registerOnPersonalContextEnabledChangedListener(
                                Executors.newSingleThreadExecutor(), null));
        assertThrows(
                NullPointerException.class,
                () ->
                        mPersonalContextManager.unregisterOnPersonalContextEnabledChangedListener(
                                null));
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager"
                        + "#isPersonalContextModeEnabled",
                "android.app.personalcontext.PersonalContextManager"
                        + "#setPersonalContextModeEnabled",
            })
    @EnsureTestAppInstalled
    @EnsureHasPermission(android.Manifest.permission.CHANGE_PERSONAL_CONTEXT_MODE)
    @Test
    public void testPersonalContextMode_setPersonalContextModeEnabled_succeeds() {
        try (TestAppInstance testApp = testApp(sDeviceState)) {
            final boolean initialMode =
                    mPersonalContextManager.isPersonalContextModeEnabled(testApp.packageName());
            try {
                boolean updatedValue = true;
                mPersonalContextManager.setPersonalContextModeEnabled(
                        testApp.packageName(), updatedValue);

                // Value that is set is read back.
                assertThat(
                                mPersonalContextManager.isPersonalContextModeEnabled(
                                        testApp.packageName()))
                        .isEqualTo(updatedValue);
            } finally {
                mPersonalContextManager.setPersonalContextModeEnabled(
                        testApp.packageName(), initialMode);
            }
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager"
                        + "#isPersonalContextModeEnabled",
                "android.app.personalcontext.PersonalContextManager"
                        + "#setPersonalContextModeEnabled",
            })
    @EnsureTestAppInstalled
    @EnsureHasPermission(android.Manifest.permission.CHANGE_PERSONAL_CONTEXT_MODE)
    @Test
    public void testPersonalContextMode_setPersonalContextModeEnabled_toggle() {
        try (TestAppInstance testApp = testApp(sDeviceState)) {
            final boolean initialMode =
                    mPersonalContextManager.isPersonalContextModeEnabled(testApp.packageName());
            try {
                mPersonalContextManager.setPersonalContextModeEnabled(testApp.packageName(), false);
                mPersonalContextManager.setPersonalContextModeEnabled(testApp.packageName(), true);

                // Value is set back to true.
                assertThat(
                                mPersonalContextManager.isPersonalContextModeEnabled(
                                        testApp.packageName()))
                        .isEqualTo(true);
            } finally {
                mPersonalContextManager.setPersonalContextModeEnabled(
                        testApp.packageName(), initialMode);
            }
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager"
                        + "#registerOnPersonalContextModeChangedListener",
                "android.app.personalcontext.PersonalContextManager"
                        + "#unregisterOnPersonalContextModeChangedListener",
                "android.app.personalcontext.PersonalContextManager"
                        + "#setPersonalContextModeEnabled",
            })
    @EnsureTestAppInstalled
    @EnsureHasPermission(android.Manifest.permission.CHANGE_PERSONAL_CONTEXT_MODE)
    @Test
    public void testRegisterOnPersonalContextModeChangedListener() {
        final String packageName = mInstrumentation.getTargetContext().getPackageName();
        final boolean initialMode =
                mPersonalContextManager.isPersonalContextModeEnabled(packageName);
        final PersonalContextManager.OnPersonalContextModeChangedListener listener =
                mock(PersonalContextManager.OnPersonalContextModeChangedListener.class);

        mPersonalContextManager.registerOnPersonalContextModeChangedListener(
                Executors.newSingleThreadExecutor(), listener);

        try {
            mPersonalContextManager.setPersonalContextModeEnabled(packageName, !initialMode);
            verify(listener, timeout(CALLBACK_TIMEOUT_MS))
                    .onPersonalContextModeChanged(packageName);
        } finally {
            mPersonalContextManager.unregisterOnPersonalContextModeChangedListener(listener);
            mPersonalContextManager.setPersonalContextModeEnabled(packageName, initialMode);
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager"
                        + "#registerOnPersonalContextModeChangedListener",
                "android.app.personalcontext.PersonalContextManager"
                        + "#unregisterOnPersonalContextModeChangedListener",
                "android.app.personalcontext.PersonalContextManager"
                        + "#setPersonalContextModeEnabled",
            })
    @EnsureTestAppInstalled
    @EnsureHasPermission(android.Manifest.permission.CHANGE_PERSONAL_CONTEXT_MODE)
    @Test
    public void testUnregisterOnPersonalContextModeChangedListener() {
        final String packageName = mInstrumentation.getTargetContext().getPackageName();
        final boolean initialMode =
                mPersonalContextManager.isPersonalContextModeEnabled(packageName);
        final PersonalContextManager.OnPersonalContextModeChangedListener unregisteredListener =
                mock(PersonalContextManager.OnPersonalContextModeChangedListener.class);
        final PersonalContextManager.OnPersonalContextModeChangedListener activeListener =
                mock(PersonalContextManager.OnPersonalContextModeChangedListener.class);

        mPersonalContextManager.registerOnPersonalContextModeChangedListener(
                Executors.newSingleThreadExecutor(), unregisteredListener);
        mPersonalContextManager.registerOnPersonalContextModeChangedListener(
                Executors.newSingleThreadExecutor(), activeListener);

        mPersonalContextManager.unregisterOnPersonalContextModeChangedListener(
                unregisteredListener);

        try {
            // Toggle in first direction
            mPersonalContextManager.setPersonalContextModeEnabled(packageName, !initialMode);
            verify(activeListener, timeout(CALLBACK_TIMEOUT_MS))
                    .onPersonalContextModeChanged(packageName);
            verify(unregisteredListener, never()).onPersonalContextModeChanged(any());

            // Toggle back in second direction
            mPersonalContextManager.setPersonalContextModeEnabled(packageName, initialMode);
            verify(activeListener, timeout(CALLBACK_TIMEOUT_MS).times(2))
                    .onPersonalContextModeChanged(packageName);
            verify(unregisteredListener, never()).onPersonalContextModeChanged(any());
        } finally {
            mPersonalContextManager.unregisterOnPersonalContextModeChangedListener(activeListener);
            mPersonalContextManager.setPersonalContextModeEnabled(packageName, initialMode);
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager"
                        + "#registerOnPersonalContextModeChangedListener",
                "android.app.personalcontext.PersonalContextManager"
                        + "#unregisterOnPersonalContextModeChangedListener",
            })
    @Test
    public void testRegisterOnPersonalContextModeChangedListener_nullParameters_throwsException() {
        final PersonalContextManager.OnPersonalContextModeChangedListener listener = pkg -> {};
        assertThrows(
                NullPointerException.class,
                () ->
                        mPersonalContextManager.registerOnPersonalContextModeChangedListener(
                                null, listener));
        assertThrows(
                NullPointerException.class,
                () ->
                        mPersonalContextManager.registerOnPersonalContextModeChangedListener(
                                Executors.newSingleThreadExecutor(), null));
        assertThrows(
                NullPointerException.class,
                () ->
                        mPersonalContextManager.registerOnPersonalContextModeChangedListener(
                                null, Executors.newSingleThreadExecutor(), listener));
        assertThrows(
                NullPointerException.class,
                () -> mPersonalContextManager.unregisterOnPersonalContextModeChangedListener(null));
    }
}
