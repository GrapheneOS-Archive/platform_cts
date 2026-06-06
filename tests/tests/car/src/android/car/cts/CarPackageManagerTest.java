/*
 * Copyright (C) 2016 The Android Open Source Project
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

import static android.Manifest.permission.QUERY_ALL_PACKAGES;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;

import android.app.PendingIntent;
import android.car.Car;
import android.car.CarVersion;
import android.car.content.pm.CarPackageManager;
import android.car.feature.Flags;
import android.car.test.PermissionsCheckerRule.EnsureHasPermission;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager.NameNotFoundException;
import android.os.Build;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;

import androidx.test.filters.SmallTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "Instant apps cannot see other packages")
public final class CarPackageManagerTest extends AbstractCarTestCase {

    private CarPackageManager mCarPm;
    private static String TAG = CarPackageManagerTest.class.getSimpleName();

    /** Name of the meta-data attribute for the automotive application XML resource */
    private static final String METADATA_ATTRIBUTE = "android.car.application";

    @Before
    public void setUp() throws Exception {
        mCarPm = (CarPackageManager) getCar().getCarManager(Car.PACKAGE_SERVICE);
    }

    @Test
    @ApiTest(apis = {"android.car.content.pm.CarPackageManager#getTargetCarVersion"})
    public void testgetTargetCarVersion_noPackage() throws Exception {
        String pkg = "I can't believe a package with this name exist. If so, well, too bad!";

        NameNotFoundException e =
                assertThrows(NameNotFoundException.class, () -> mCarPm.getTargetCarVersion(pkg));

        assertWithMessage("exception msg").that(e.getMessage()).contains(pkg);
    }

    @Test
    @ApiTest(apis = {"android.car.Car#getCarManager"})
    public void testCreate() throws Exception {
        assertThat(mCarPm).isNotNull();
    }

    @Test
    @ApiTest(apis = {"android.car.content.pm.CarPackageManager#getTargetCarVersion"})
    public void testGetTargetCarVersion_self() throws Exception {
        CarVersion apiVersion = mCarPm.getTargetCarVersion();

        assertWithMessage("getTargetCarVersion()").that(apiVersion).isNotNull();
        assertWithMessage("major version").that(apiVersion.getMajorVersion()).isEqualTo(33);
        assertWithMessage("minor version for").that(apiVersion.getMinorVersion()).isEqualTo(1);
    }

    @Test
    @ApiTest(apis = {"android.car.content.pm.CarPackageManager#getTargetCarVersion"})
    public void testGetTargetCarMajorAndMinorVersion_set() throws Exception {
        String pkg = mContext.getPackageName();

        CarVersion apiVersion = mCarPm.getTargetCarVersion(pkg);

        assertWithMessage("getTargetCarVersion(%s)", pkg).that(apiVersion).isNotNull();
        assertWithMessage("major version for %s", pkg)
                .that(apiVersion.getMajorVersion())
                .isEqualTo(33);
        assertWithMessage("minor version for %s", pkg)
                .that(apiVersion.getMinorVersion())
                .isEqualTo(1);
    }

    @Test
    @ApiTest(apis = {"android.car.content.pm.CarPackageManager#isActivityDistractionOptimized"})
    public void testActivityDistractionOptimized() throws Exception {
        assertThat(mCarPm.isActivityDistractionOptimized("com.basic.package", "DummyActivity"))
                .isFalse();

        try {
            mCarPm.isActivityDistractionOptimized("com.android.settings", null);
            fail();
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
        try {
            mCarPm.isActivityDistractionOptimized(null, "Any");
            fail();
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
        try {
            mCarPm.isActivityDistractionOptimized(null, null);
            fail();
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    @Test
    @ApiTest(apis = {"android.car.content.pm.CarPackageManager#isActivityDistractionOptimized"})
    public void testDistractionOptimizedActivityIsAllowed() {
        assertThat(mCarPm.isActivityDistractionOptimized("com.android.car",
                "com.android.car.DistractionOptimizedActivityForTesting")).isTrue();
        if (Build.TYPE.equalsIgnoreCase("user")) {
            // Should be false as not from trusted source.
            assertThat(mCarPm.isActivityDistractionOptimized("android.car.cts",
                    "android.car.cts.drivingstate.DistractionOptimizedActivity")).isFalse();
        } else {
            assertThat(mCarPm.isActivityDistractionOptimized("android.car.cts",
                    "android.car.cts.drivingstate.DistractionOptimizedActivity")).isTrue();
        }
    }

    @Test
    @ApiTest(
            apis = {
                    "android.car.content.pm.CarPackageManager#isActivityBackedBySafeActivity"
            })
    public void testIsActivityBackedBySafeActivity_carNotMoving_nonDoActivity_returnsTrue() {
        ComponentName nonDoActivityComponent = ComponentName.createRelative(mContext,
                ".drivingstate.NonDistractionOptimizedActivity");

        InstrumentationRegistry.getInstrumentation().startActivitySync(
                Intent.makeMainActivity(nonDoActivityComponent)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), /* option */ null);

        assertThat(mCarPm.isActivityBackedBySafeActivity(nonDoActivityComponent)).isTrue();
    }

    @Test
    @ApiTest(apis = {"android.car.content.pm.CarPackageManager#isServiceDistractionOptimized"})
    public void testIsServiceDistractionOptimized() {
        assertThat(mCarPm.isServiceDistractionOptimized("com.android.car",
                "anything.anything")).isTrue();
        if (Build.TYPE.equalsIgnoreCase("user")) {
            // Should be false as not from trusted source.
            assertThat(mCarPm.isServiceDistractionOptimized("android.car.cts",
                    "anything.anything")).isFalse();
        } else {
            assertThat(mCarPm.isServiceDistractionOptimized("android.car.cts",
                    "anything.anything")).isTrue();
        }
    }

    @Test
    @ApiTest(apis = {"android.car.content.pm.CarPackageManager#isActivityDistractionOptimized"})
    public void testNonDistractionOptimizedActivityNotAllowed() {
        // Not distraction optimized, but from system app
        assertThat(mCarPm.isActivityDistractionOptimized("com.android.car",
                "com.android.car.NonDistractionOptimizedActivityForTesting")).isFalse();
        // Not distraction optimized, also not from trusted source
        assertThat(mCarPm.isActivityDistractionOptimized("android.car.cts",
                "android.car.cts.drivingstate.NonDistractionOptimizedActivity")).isFalse();
    }

    @Test
    @ApiTest(apis = {
        "android.car.content.pm.CarPackageManager#isPendingIntentDistractionOptimized"})
    public void testPendingIntentToDistractionOptimizedActivityIsAllowed() {
        assertThat(mCarPm.isPendingIntentDistractionOptimized(
                createIntent("com.android.car", ".DistractionOptimizedActivityForTesting")))
                        .isTrue();
    }

    @Test
    @ApiTest(apis = {
        "android.car.content.pm.CarPackageManager#isPendingIntentDistractionOptimized"})
    public void testPendingIntentToNonDistractionOptimizedActivityNotAllowed() {
        assertThat(mCarPm.isPendingIntentDistractionOptimized(
                createIntent("com.android.car", ".NonDistractionOptimizedActivityForTesting")))
                        .isFalse();
    }

    @Test
    @ApiTest(apis = {"android.car.content.pm.CarPackageManager#requiresDisplayCompat"})
    @RequiresFlagsEnabled(Flags.FLAG_DISPLAY_COMPATIBILITY)
    @Ignore("b/303074481") // Can't read flags when using `sdk_version: "test_current",`
    @EnsureHasPermission({Car.PERMISSION_MANAGE_DISPLAY_COMPATIBILITY, QUERY_ALL_PACKAGES})
    public void testApplicationRequiresDisplayCompat() throws NameNotFoundException {
        assertThat(mCarPm.requiresDisplayCompat("android.car.cts.apps.displaycompat"))
                .isTrue();
    }

    private PendingIntent createIntent(String packageName, String relativeClassName) {
        Intent intent = new Intent();
        intent.setClassName(packageName, packageName + relativeClassName);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(mContext, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }
}
