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

package android.devicepolicy.cts;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;
import static com.android.bedstead.nene.userrestrictions.CommonUserRestrictions.DISALLOW_INSTALL_UNKNOWN_SOURCES_INCLUDING_REGISTERED_APP_STORES;

import static com.google.common.truth.Truth.assertThat;

import static org.testng.Assert.assertThrows;

import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest;
import com.android.bedstead.enterprise.annotations.EnsureDoesNotHaveUserRestriction;
import com.android.bedstead.enterprise.annotations.PolicyAppliesTest;
import com.android.bedstead.enterprise.annotations.PolicyDoesNotApplyTest;
import com.android.bedstead.enterprise.policies.DisallowInstallUnknownSourcesIncludingRegisteredAppStores;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.nene.TestApis;
import com.android.compatibility.common.util.ApiTest;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(BedsteadJUnit4.class)
public class InstallUnknownSourcesIncludingRegisteredAppStoresTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private static final String DISALLOW =
            DISALLOW_INSTALL_UNKNOWN_SOURCES_INCLUDING_REGISTERED_APP_STORES;

    /** Tests that non-admin callers cannot set the restriction. */
    @Test
    @CannotSetPolicyTest(
            policy = DisallowInstallUnknownSourcesIncludingRegisteredAppStores.class,
            includeNonDeviceAdminStates = false)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.os.UserManager#"
                        + "DISALLOW_INSTALL_UNKNOWN_SOURCES_INCLUDING_REGISTERED_APP_STORES"
            })
    public void addUserRestriction_cannotSet_throwsException() {
        assertThrows(
                SecurityException.class,
                () ->
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .addUserRestriction(dpc(sDeviceState).componentName(), DISALLOW));
    }

    /** Tests that the restriction applies when set. */
    @Test
    @PolicyAppliesTest(policy = DisallowInstallUnknownSourcesIncludingRegisteredAppStores.class)
    @EnsureDoesNotHaveUserRestriction(DISALLOW)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.os.UserManager#"
                        + "DISALLOW_INSTALL_UNKNOWN_SOURCES_INCLUDING_REGISTERED_APP_STORES"
            })
    public void addUserRestriction_isSet() {
        try {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .addUserRestriction(dpc(sDeviceState).componentName(), DISALLOW);

            assertThat(TestApis.devicePolicy().userRestrictions().isSet(DISALLOW)).isTrue();
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .clearUserRestriction(dpc(sDeviceState).componentName(), DISALLOW);
        }
    }

    /** Tests that the restriction does not apply when not set. */
    @Test
    @PolicyDoesNotApplyTest(
            policy = DisallowInstallUnknownSourcesIncludingRegisteredAppStores.class)
    @EnsureDoesNotHaveUserRestriction(DISALLOW)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.os.UserManager#"
                        + "DISALLOW_INSTALL_UNKNOWN_SOURCES_INCLUDING_REGISTERED_APP_STORES"
            })
    public void addUserRestriction_isNotSet() {
        try {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .addUserRestriction(dpc(sDeviceState).componentName(), DISALLOW);

            assertThat(TestApis.devicePolicy().userRestrictions().isSet(DISALLOW)).isFalse();
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .clearUserRestriction(dpc(sDeviceState).componentName(), DISALLOW);
        }
    }
}
