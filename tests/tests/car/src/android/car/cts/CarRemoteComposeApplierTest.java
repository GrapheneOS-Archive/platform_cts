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

package android.car.cts;

import static org.junit.Assert.assertThrows;

import android.car.widget.remotecompose.CarRemoteComposeApplier;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.widget.RemoteViews;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;

public final class CarRemoteComposeApplierTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @ApiTest(
            apis = {
                "android.car.widget.remotecompose.CarRemoteComposeApplier"
                        + "#applyCarRemoteComposePlayer"
            })
    @RequiresFlagsEnabled("android.appwidget.flags.replaceable_remote_compose_player")
    public void testApplyCarRemoteComposePlayer_withNullRemoteViews_throwsNpe() {
        assertThrows(
                NullPointerException.class,
                () -> CarRemoteComposeApplier.applyCarRemoteComposePlayer(null, "android.car.cts"));
    }

    @Test
    @ApiTest(
            apis = {
                "android.car.widget.remotecompose.CarRemoteComposeApplier"
                        + "#applyCarRemoteComposePlayer"
            })
    @RequiresFlagsEnabled("android.appwidget.flags.replaceable_remote_compose_player")
    public void testApplyCarRemoteComposePlayer_withValidRemoteViews_success() {
        RemoteViews remoteViews = new RemoteViews("android.car.cts", 0);
        CarRemoteComposeApplier.applyCarRemoteComposePlayer(remoteViews, "android.car.cts");
    }
}
