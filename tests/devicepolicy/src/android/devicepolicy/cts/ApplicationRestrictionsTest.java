/*
 * Copyright (C) 2021 The Android Open Source Project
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
package android.devicepolicy.cts;

import static android.content.Context.RECEIVER_EXPORTED;
import static android.content.Intent.ACTION_APPLICATION_RESTRICTIONS_CHANGED;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;
import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpmRoleHolder;
import static com.android.bedstead.harrier.UserType.INITIAL_USER;
import static com.android.bedstead.harrier.UserType.PRIVATE_PROFILE;
import static com.android.bedstead.harrier.UserType.WORK_PROFILE;
import static com.android.bedstead.testapps.TestAppsDeviceStateExtensionsKt.testApps;
import static com.android.eventlib.truth.EventLogsSubject.assertThat;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;
import static org.testng.Assert.assertThrows;

import android.app.admin.flags.Flags;
import android.content.ComponentName;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.devicepolicy.cts.utils.BundleUtils;
import android.os.Bundle;

import com.android.bedstead.enterprise.annotations.CanSetPolicyTest;
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest;
import com.android.bedstead.enterprise.annotations.EnsureHasDevicePolicyManagerRoleHolder;
import com.android.bedstead.enterprise.annotations.EnsureHasProfileOwner;
import com.android.bedstead.enterprise.annotations.EnsureHasWorkProfile;
import com.android.bedstead.enterprise.annotations.PolicyAppliesTest;
import com.android.bedstead.enterprise.annotations.PolicyDoesNotApplyTest;
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnBackgroundDeviceOwnerUser;
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnDevicePolicyManagementRoleHolderUser;
import com.android.bedstead.enterprise.policies.ApplicationRestrictions;
import com.android.bedstead.enterprise.policies.ApplicationRestrictionsManagingPackage;
import com.android.bedstead.enterprise.policies.DpcOnlyApplicationRestrictions;
import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.harrier.annotations.RequireRunOnInitialUser;
import com.android.bedstead.harrier.annotations.UserTest;
import com.android.bedstead.testapp.TestApp;
import com.android.bedstead.testapp.TestAppInstance;

import org.junit.ClassRule;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(BedsteadJUnit4.class)
public final class ApplicationRestrictionsTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private static final String TAG = ApplicationRestrictionsTest.class.getSimpleName();

    private static final TestApp sTestApp = testApps(sDeviceState).any();

    private static final TestApp sDifferentTestApp = testApps(sDeviceState).any();

    @Postsubmit(reason = "New test")
    @PolicyAppliesTest(policy = DpcOnlyApplicationRestrictions.class)
    @IncludeRunOnBackgroundDeviceOwnerUser
    public void setApplicationRestrictions_applicationRestrictionsAreSet() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(
                                dpc(sDeviceState).componentName(), sTestApp.packageName());
        Bundle bundle =
                BundleUtils.createBundle(
                        "setApplicationRestrictions_applicationRestrictionsAreSet");

        try (TestAppInstance testApp = sTestApp.install()) {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(), sTestApp.packageName(), bundle);

            BundleUtils.assertEqualToBundle(
                    "setApplicationRestrictions_applicationRestrictionsAreSet",
                    testApp.userManager().getApplicationRestrictions(sTestApp.packageName()));
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            originalApplicationRestrictions);
        }
    }

    @Postsubmit(reason = "New test")
    @PolicyAppliesTest(policy = DpcOnlyApplicationRestrictions.class)
    @IncludeRunOnBackgroundDeviceOwnerUser
    @Ignore("b/290932414")
    public void setApplicationRestrictions_applicationRestrictionsAlreadySet_setsNewRestrictions() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());
        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(
                                dpc(sDeviceState).componentName(), sTestApp.packageName());
        Bundle bundle =
                BundleUtils.createBundle(
                        "setApplicationRestrictions_applicationRestrictionsAlreadySet_setsNewRestrictions");

        try (TestAppInstance testApp = sTestApp.install()) {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            new Bundle());
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(), sTestApp.packageName(), bundle);

            BundleUtils.assertEqualToBundle(
                    "setApplicationRestrictions_applicationRestrictionsAlreadySet_setsNewRestrictions",
                    testApp.userManager().getApplicationRestrictions(sTestApp.packageName()));
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            originalApplicationRestrictions);
        }
    }

    @Postsubmit(reason = "New test")
    @CanSetPolicyTest(policy = ApplicationRestrictions.class)
    @IncludeRunOnBackgroundDeviceOwnerUser
    @RequireFlagsEnabled(Flags.FLAG_APP_RESTRICTIONS_COEXISTENCE)
    public void setApplicationRestrictions_maxRestrictionsReached_throwsException() {
        Bundle bundle = BundleUtils.createBundle("test");
        int maxPackages = 1000;
        try {
            for (int i = 0; i < maxPackages; i++) {
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .setApplicationRestrictions(
                                dpc(sDeviceState).componentName(), "com.test.pkg" + i, bundle);
            }

            assertThrows(
                    IllegalStateException.class,
                    () -> {
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .setApplicationRestrictions(
                                        dpc(sDeviceState).componentName(),
                                        "com.test.pkg" + maxPackages,
                                        bundle);
                    });
        } finally {
            for (int i = 0; i < maxPackages + 1; i++) {
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .setApplicationRestrictions(
                                dpc(sDeviceState).componentName(),
                                "com.test.pkg" + i,
                                Bundle.EMPTY);
            }
        }
    }

    @Postsubmit(reason = "New test")
    @CanSetPolicyTest(policy = ApplicationRestrictions.class)
    @IncludeRunOnDevicePolicyManagementRoleHolderUser
    @IncludeRunOnBackgroundDeviceOwnerUser
    // TODO: wait for b/332662548 so we can test DMRH calling
    // dpm.getParentInstance().getApplicationRestrictions()
    public void
            getApplicationRestrictions_applicationRestrictionsAreSet_returnsApplicationRestrictions() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(
                                dpc(sDeviceState).componentName(), sTestApp.packageName());
        Bundle bundle =
                BundleUtils.createBundle(
                        "getApplicationRestrictions_applicationRestrictionsAreSet_returnsApplicationRestrictions");

        try {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(), sTestApp.packageName(), bundle);

            BundleUtils.assertEqualToBundle(
                    "getApplicationRestrictions_applicationRestrictionsAreSet_returnsApplicationRestrictions",
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .getApplicationRestrictions(
                                    dpc(sDeviceState).componentName(), sTestApp.packageName()));
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            originalApplicationRestrictions);
        }
    }

    @Postsubmit(reason = "New test")
    @CanSetPolicyTest(policy = ApplicationRestrictions.class)
    @IncludeRunOnBackgroundDeviceOwnerUser
    public void getApplicationRestrictions_differentPackage_throwsException() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(
                                dpc(sDeviceState).componentName(), sTestApp.packageName());
        Bundle bundle =
                BundleUtils.createBundle(
                        "getApplicationRestrictions_differentPackage_throwsException");

        try (TestAppInstance differentTestApp = sDifferentTestApp.install()) {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(), sTestApp.packageName(), bundle);

            assertThrows(
                    SecurityException.class,
                    () ->
                            differentTestApp
                                    .userManager()
                                    .getApplicationRestrictions(sTestApp.packageName()));
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            originalApplicationRestrictions);
        }
    }

    @Postsubmit(reason = "New test")
    @CanSetPolicyTest(policy = ApplicationRestrictions.class)
    @IncludeRunOnBackgroundDeviceOwnerUser
    public void getApplicationRestrictions_setForOtherPackage_returnsNull() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(
                                dpc(sDeviceState).componentName(), sTestApp.packageName());
        Bundle bundle =
                BundleUtils.createBundle(
                        "getApplicationRestrictions_setForOtherPackage_returnsNull");

        try (TestAppInstance differentTestApp = sDifferentTestApp.install()) {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(), sTestApp.packageName(), bundle);

            BundleUtils.assertNotEqualToBundle(
                    "getApplicationRestrictions_setForOtherPackage_returnsNull",
                    differentTestApp
                            .userManager()
                            .getApplicationRestrictions(sDifferentTestApp.packageName()));
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            originalApplicationRestrictions);
        }
    }

    @Postsubmit(reason = "New test")
    @PolicyDoesNotApplyTest(policy = ApplicationRestrictions.class)
    public void setApplicationRestrictions_policyDoesNotApply_applicationRestrictionsAreNotSet() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(
                                dpc(sDeviceState).componentName(), sTestApp.packageName());
        Bundle bundle =
                BundleUtils.createBundle(
                        "setApplicationRestrictions_policyDoesNotApply_applicationRestrictionsAreNotSet");

        try (TestAppInstance testApp = sTestApp.install()) {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(), sTestApp.packageName(), bundle);

            BundleUtils.assertNotEqualToBundle(
                    "setApplicationRestrictions_policyDoesNotApply_applicationRestrictionsAreNotSet",
                    testApp.userManager().getApplicationRestrictions(sTestApp.packageName()));
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            originalApplicationRestrictions);
        }
    }

    @Postsubmit(reason = "New test")
    @CannotSetPolicyTest(policy = ApplicationRestrictions.class)
    public void setApplicationRestrictions_cannotSetPolicy_throwsException() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        Bundle bundle =
                BundleUtils.createBundle(
                        "setApplicationRestrictions_cannotSetPolicy_throwsException");
        assertThrows(
                SecurityException.class,
                () -> {
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .setApplicationRestrictions(
                                    dpc(sDeviceState).componentName(),
                                    sTestApp.packageName(),
                                    bundle);
                });
    }

    @Postsubmit(reason = "New test")
    @CannotSetPolicyTest(policy = ApplicationRestrictions.class)
    public void getApplicationRestrictions_cannotSetPolicy_throwsException() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        assertThrows(
                SecurityException.class,
                () -> {
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .getApplicationRestrictions(
                                    dpc(sDeviceState).componentName(), sTestApp.packageName());
                });
    }

    @Postsubmit(reason = "New test")
    @CanSetPolicyTest(policy = ApplicationRestrictions.class, singleTestOnly = true)
    public void setApplicationRestrictions_nullComponent_throwsException() {
        // TODO(b/371032678): Remove test after rollout.
        assumeFalse(Flags.appRestrictionsCoexistence());

        Bundle bundle =
                BundleUtils.createBundle(
                        "setApplicationRestrictions_nullComponent_throwsException");
        assertThrows(
                SecurityException.class,
                () ->
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .setApplicationRestrictions(null, sTestApp.packageName(), bundle));
    }

    @Postsubmit(reason = "New test")
    @PolicyAppliesTest(policy = ApplicationRestrictions.class)
    @IncludeRunOnDevicePolicyManagementRoleHolderUser
    @IncludeRunOnBackgroundDeviceOwnerUser
    public void setApplicationRestrictions_restrictionsChangedBroadcastIsReceived() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(
                                dpc(sDeviceState).componentName(), sTestApp.packageName());
        Bundle bundle =
                BundleUtils.createBundle(
                        "setApplicationRestrictions_restrictionsChangedBroadcastIsReceived");

        try (TestAppInstance testApp = sTestApp.install()) {
            testApp.registerReceiver(
                    new IntentFilter(ACTION_APPLICATION_RESTRICTIONS_CHANGED), RECEIVER_EXPORTED);

            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(), sTestApp.packageName(), bundle);

            assertThat(
                            testApp.events()
                                    .broadcastReceived()
                                    .whereIntent()
                                    .action()
                                    .isEqualTo(ACTION_APPLICATION_RESTRICTIONS_CHANGED))
                    .eventOccurred();
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            originalApplicationRestrictions);
        }
    }

    @Postsubmit(reason = "New test")
    @CanSetPolicyTest(policy = ApplicationRestrictionsManagingPackage.class)
    @IncludeRunOnBackgroundDeviceOwnerUser
    public void
            setApplicationRestrictionsManagingPackage_applicationRestrictionsManagingPackageIsSet()
                    throws Exception {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        final String originalApplicationRestrictionsManagingPackage =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictionsManagingPackage(
                                dpc(sDeviceState).componentName());
        try (TestAppInstance testApp = sTestApp.install()) {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictionsManagingPackage(
                            dpc(sDeviceState).componentName(), sTestApp.packageName());

            assertThat(
                            dpc(sDeviceState)
                                    .devicePolicyManager()
                                    .getApplicationRestrictionsManagingPackage(
                                            dpc(sDeviceState).componentName()))
                    .isEqualTo(sTestApp.packageName());
        } finally {
            try {
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .setApplicationRestrictionsManagingPackage(
                                dpc(sDeviceState).componentName(),
                                originalApplicationRestrictionsManagingPackage);
            } catch (Throwable expected) {
                // If the original has been removed this can throw
            }
        }
    }

    @Postsubmit(reason = "New test")
    @CanSetPolicyTest(policy = ApplicationRestrictionsManagingPackage.class)
    @IncludeRunOnBackgroundDeviceOwnerUser
    public void setApplicationRestrictionsManagingPackage_appNotInstalled_throwsException() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        sDifferentTestApp.uninstall();

        assertThrows(
                PackageManager.NameNotFoundException.class,
                () ->
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .setApplicationRestrictionsManagingPackage(
                                        dpc(sDeviceState).componentName(),
                                        sDifferentTestApp.packageName()));
    }

    @Postsubmit(reason = "New test")
    @CanSetPolicyTest(policy = ApplicationRestrictions.class)
    @IncludeRunOnDevicePolicyManagementRoleHolderUser
    @IncludeRunOnBackgroundDeviceOwnerUser
    public void setApplicationRestrictions_invalidPackageName_throwsException() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        Bundle bundle =
                BundleUtils.createBundle(
                        "setApplicationRestrictions_invalidPackageName_throwsException");
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .setApplicationRestrictions(
                                        dpc(sDeviceState).componentName(), "/../blah", bundle));
    }

    /**
     * Test that exception is thrown when invalid type in Bundle.
     *
     * @see android.app.admin.BundlePolicyTypeVerifier#checkBundleRestrictions(android.os.Bundle)
     */
    @Postsubmit(reason = "New test")
    @PolicyAppliesTest(policy = ApplicationRestrictions.class)
    @IncludeRunOnDevicePolicyManagementRoleHolderUser
    @IncludeRunOnBackgroundDeviceOwnerUser
    public void setApplicationRestrictions_invalidBundleType_throwsIllegalArgumentException() {
        Bundle bundle = new Bundle();
        bundle.putLong("long_value_not_supported_in_bundle_policy_value", 1L);

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .setApplicationRestrictions(
                                        dpc(sDeviceState).componentName(),
                                        sTestApp.packageName(),
                                        bundle));
    }

    @Postsubmit(reason = "New test")
    @CanSetPolicyTest(policy = ApplicationRestrictions.class)
    @IncludeRunOnDevicePolicyManagementRoleHolderUser
    @IncludeRunOnBackgroundDeviceOwnerUser
    public void
            getApplicationRestrictionsPerAdmin_restrictionsSetForOneAdmin_returnsApplicationRestrictions() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(
                                dpc(sDeviceState).componentName(), sTestApp.packageName());
        Bundle bundle =
                BundleUtils.createBundle(
                        "getApplicationRestrictionsPerAdmin_applicationRestrictionsAreSetForOneAdmin"
                            + "_returnsApplicationRestrictions");

        try (TestAppInstance testApp = sTestApp.install()) {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(), sTestApp.packageName(), bundle);

            List<Bundle> restrictions =
                    testApp.restrictionsManager().getApplicationRestrictionsPerAdmin();
            assertThat(restrictions.size()).isEqualTo(1);
            BundleUtils.assertEqualToBundle(
                    "getApplicationRestrictionsPerAdmin"
                            + "_applicationRestrictionsAreSetForOneAdmin"
                            + "_returnsApplicationRestrictions",
                    restrictions.get(0));
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            originalApplicationRestrictions);
        }
    }

    @Postsubmit(reason = "New test")
    @Test
    @IncludeRunOnDevicePolicyManagementRoleHolderUser
    @RequireFlagsEnabled(Flags.FLAG_APP_RESTRICTIONS_COEXISTENCE)
    public void roleHolderSetApplicationRestrictions_UserManagerReturnsSameValue() {
        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(
                                dpc(sDeviceState).componentName(), sTestApp.packageName());
        String id = "roleHolderSetApplicationRestrictions_UserManagerReturnsThisValue";
        Bundle bundle = BundleUtils.createBundle(id);

        try (TestAppInstance testApp = sTestApp.install()) {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(), sTestApp.packageName(), bundle);

            BundleUtils.assertEqualToBundle(
                    id, testApp.userManager().getApplicationRestrictions(testApp.packageName()));
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            originalApplicationRestrictions);
        }
    }

    @Postsubmit(reason = "New test")
    @Test
    @IncludeRunOnDevicePolicyManagementRoleHolderUser
    public void roleHolderSetApplicationRestrictions_UserManagerReturnsNull() {
        // TODO(b/371032678): Remove this test after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null);

        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(
                                dpc(sDeviceState).componentName(), sTestApp.packageName());
        Bundle bundle =
                BundleUtils.createBundle(
                        "roleHolderSetApplicationRestrictions_UserManagerReturnsNull");

        try (TestAppInstance testApp = sTestApp.install()) {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(), sTestApp.packageName(), bundle);

            assertThat(
                            testApp.userManager()
                                    .getApplicationRestrictions(testApp.packageName())
                                    .isEmpty())
                    .isTrue();
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpc(sDeviceState).componentName(),
                            sTestApp.packageName(),
                            originalApplicationRestrictions);
        }
    }

    @EnsureHasDevicePolicyManagerRoleHolder(isPrimary = true, onUser = WORK_PROFILE)
    @EnsureHasWorkProfile(isOrganizationOwned = true)
    @UserTest({INITIAL_USER, PRIVATE_PROFILE})
    @Test
    public void roleHolderSetApplicationRestrictionsOnParent_successWithBroadcastSent() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        ComponentName admin = dpc(sDeviceState).componentName();
        Bundle originalApplicationRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getParentProfileInstance(admin)
                        .getApplicationRestrictions(admin, sTestApp.packageName());

        String bundleName = "parentUserBundle";

        try (TestAppInstance testApp = sTestApp.install()) {
            testApp.registerReceiver(
                    new IntentFilter(ACTION_APPLICATION_RESTRICTIONS_CHANGED), RECEIVER_EXPORTED);

            dpc(sDeviceState)
                    .devicePolicyManager()
                    .getParentProfileInstance(admin)
                    .setApplicationRestrictions(
                            admin, sTestApp.packageName(), BundleUtils.createBundle(bundleName));

            List<Bundle> restrictions =
                    testApp.restrictionsManager().getApplicationRestrictionsPerAdmin();
            assertThat(restrictions.size()).isEqualTo(1);
            BundleUtils.assertEqualToBundle(bundleName, restrictions.get(0));

            assertThat(
                            testApp.events()
                                    .broadcastReceived()
                                    .whereIntent()
                                    .action()
                                    .isEqualTo(ACTION_APPLICATION_RESTRICTIONS_CHANGED))
                    .eventOccurred();
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .getParentProfileInstance(admin)
                    .setApplicationRestrictions(
                            admin, sTestApp.packageName(), originalApplicationRestrictions);
        }
    }

    @EnsureHasDevicePolicyManagerRoleHolder(isPrimary = true, onUser = WORK_PROFILE)
    @EnsureHasWorkProfile(isOrganizationOwned = false)
    @RequireRunOnInitialUser
    @Test
    public void roleHolderSetApplicationRestrictionsOnParent_throwExceptionIfNotCope() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        assertThrows(
                IllegalStateException.class,
                () -> {
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .getParentProfileInstance(null)
                            .setApplicationRestrictions(
                                    dpc(sDeviceState).componentName(),
                                    sTestApp.packageName(),
                                    new Bundle());
                });
    }

    /**
     * Verifies that DMRH and DPC can both set application restrictions without overwriting each
     * other.
     *
     * <p>To ensure this works correctly on HSUM, make sure DMRH, DPC and the TestApp all run on the
     * instrumented user, using test annotations.
     */
    @Postsubmit(reason = "New test")
    @EnsureHasDevicePolicyManagerRoleHolder
    @EnsureHasProfileOwner(isPrimary = true)
    @RequireRunOnInitialUser
    @Test
    public void dpcAndRoleHolderSetApplicationRestrictions_doesNotOverlap() {
        // TODO(b/371032678): Remove assumption after flag rollout.
        assumeTrue(dpc(sDeviceState).componentName() != null || Flags.appRestrictionsCoexistence());

        ComponentName dpcAdmin = dpc(sDeviceState).componentName();
        ComponentName dmrhAdmin = dpmRoleHolder(sDeviceState).componentName();
        Bundle originalDpcAppRestrictions =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(dpcAdmin, sTestApp.packageName());
        Bundle originalRoleHolderAppRestrictions =
                dpmRoleHolder(sDeviceState)
                        .devicePolicyManager()
                        .getApplicationRestrictions(dmrhAdmin, sTestApp.packageName());

        try (TestAppInstance testApp = sTestApp.install()) {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpcAdmin,
                            sTestApp.packageName(),
                            BundleUtils.createBundle("dpcBundle"));
            dpmRoleHolder(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            null, sTestApp.packageName(), BundleUtils.createBundle("dmrhBundle"));

            BundleUtils.assertEqualToBundle(
                    "dpcBundle",
                    testApp.userManager().getApplicationRestrictions(sTestApp.packageName()));

            List<Bundle> restrictions =
                    testApp.restrictionsManager().getApplicationRestrictionsPerAdmin();
            BundleUtils.assertEqualToBundleList(restrictions, "dpcBundle", "dmrhBundle");
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dpcAdmin, sTestApp.packageName(), originalDpcAppRestrictions);
            dpmRoleHolder(sDeviceState)
                    .devicePolicyManager()
                    .setApplicationRestrictions(
                            dmrhAdmin, sTestApp.packageName(), originalRoleHolderAppRestrictions);
        }
    }
}
