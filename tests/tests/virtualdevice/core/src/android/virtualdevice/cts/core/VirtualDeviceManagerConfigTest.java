/*
 * Copyright (C) 2023 The Android Open Source Project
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

package android.virtualdevice.cts.core;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.companion.virtual.VirtualDeviceManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.platform.test.annotations.AppModeFull;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "VirtualDeviceManager cannot be accessed by instant apps")
public class VirtualDeviceManagerConfigTest {

    @Test
    public void virtualDeviceManagerIsNull_iff_configIsDisabled_exceptOnWatch() {
        final Context context = getApplicationContext();
        assumeFalse(isWatch(context));

        final boolean isVirtualDeviceManagerConfigEnabled = context.getResources().getBoolean(
                Resources.getSystem().getIdentifier(
                        "config_enableVirtualDeviceManager",
                        "bool",
                        "android"));

        final boolean isVirtualDeviceManagerNonNull =
                context.getSystemService(VirtualDeviceManager.class) != null;

        // VirtualDeviceManager should be started iff config_enableVirtualDeviceManager is true.
        assertThat(isVirtualDeviceManagerNonNull).isEqualTo(isVirtualDeviceManagerConfigEnabled);
    }

    @Test
    public void virtualDeviceManagerIsNull_if_configIsDisabled_watchOnly() {
        final Context context = getApplicationContext();
        assumeTrue(isWatch(context));

        final boolean isVirtualDeviceManagerConfigEnabled =
                context.getResources()
                        .getBoolean(
                                Resources.getSystem()
                                        .getIdentifier(
                                                "config_enableVirtualDeviceManager",
                                                "bool",
                                                "android"));
        assumeFalse(isVirtualDeviceManagerConfigEnabled);

        // VirtualDeviceManager should not be started if config_enableVirtualDeviceManager is false.
        assertThat(context.getSystemService(VirtualDeviceManager.class)).isNull();
    }

    private static boolean isWatch(@NonNull Context context) {
        final PackageManager packageManager = context.getPackageManager();
        return packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH);
    }
}
