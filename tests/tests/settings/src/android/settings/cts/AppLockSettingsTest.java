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

package android.settings.cts;

import static com.google.common.truth.Truth.assertThat;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.cts.util.AppLockSupportRule;
import android.content.pm.cts.util.RequiresAppLockSupported;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;

import androidx.test.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Tests to ensure the Activity to handle {@link Settings#ACTION_APP_LOCK_SETTINGS}. */
@RunWith(AndroidJUnit4.class)
public class AppLockSettingsTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule public final AppLockSupportRule mAppLockSupportRule = new AppLockSupportRule();

    @Test
    @RequiresAppLockSupported
    @RequiresFlagsEnabled({
        android.security.Flags.FLAG_APP_LOCK_APIS,
        android.security.Flags.FLAG_APP_LOCK_CORE
    })
    public void testAppLockSettingsExists() {
        final Intent intent = new Intent(Settings.ACTION_APP_LOCK_SETTINGS);
        final ResolveInfo ri =
                InstrumentationRegistry.getTargetContext()
                        .getPackageManager()
                        .resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        assertThat(ri).isNotNull();
    }
}
