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

package android.suspendapps.cts;

import static android.content.pm.PackageManager.RESTRICTION_CONFIRM_WITH_SPEEDBUMP;
import static android.suspendapps.cts.Constants.ALL_TEST_PACKAGES;
import static android.suspendapps.cts.Constants.TEST_PACKAGE_ARRAY;

import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.annotation.NonNull;
import android.content.Context;
import android.content.pm.PackageManager;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.InstrumentationRegistry;
import androidx.test.filters.SmallTest;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.SystemUtil;
import com.android.internal.util.ArrayUtils;
import com.android.window.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;

@RunWith(BedsteadJUnit4.class)
@SmallTest
public class SpeedbumpTest {
    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private PackageManager mPackageManager;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getTargetContext();
        mPackageManager = mContext.getPackageManager();
    }

    @After
    public void tearDown() throws Exception {
        setDistractionFlagsAndAssertResult(
                ALL_TEST_PACKAGES,
                PackageManager.RESTRICTION_NONE,
                ArrayUtils.emptyArray(String.class));
    }

    private void setDistractionFlagsAndAssertResult(
            String[] packagesToRestrict, int distractionFlags, @NonNull String[] expectedToFail)
            throws Exception {
        final String[] failed =
                SystemUtil.callWithShellPermissionIdentity(
                        () ->
                                mPackageManager.setDistractingPackageRestrictions(
                                        packagesToRestrict, distractionFlags));
        if (failed == null
                || failed.length != expectedToFail.length
                || !ArrayUtils.containsAll(failed, expectedToFail)) {
            fail(
                    "setDistractingPackageRestrictions failure: failed packages: "
                            + Arrays.toString(failed)
                            + "; expected to fail: "
                            + Arrays.toString(expectedToFail));
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ACTIVITY_START_INTERCEPTOR_SPEEDBUMPS)
    @ApiTest(apis = {"android.content.pm.PackageManager#RESTRICTION_CONFIRM_WITH_SPEEDBUMP"})
    public void testShouldConfirmWithSpeedbump() throws Exception {
        assumeTrue(
                "Device does not support Wellbeing feature",
                mPackageManager.hasSystemFeature("com.google.android.feature.WELLBEING"));

        assumeTrue(
                "Wellbeing app is required for this test",
                mPackageManager.getWellbeingPackageName() != null);

        setDistractionFlagsAndAssertResult(
                TEST_PACKAGE_ARRAY,
                RESTRICTION_CONFIRM_WITH_SPEEDBUMP,
                ArrayUtils.emptyArray(String.class));
    }
}
