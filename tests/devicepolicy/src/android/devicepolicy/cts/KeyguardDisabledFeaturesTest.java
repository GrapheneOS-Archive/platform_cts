/*
 * Copyright (C) 2022 The Android Open Source Project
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

import static android.app.admin.DevicePolicyManager.KEYGUARD_DISABLE_FACE;
import static android.app.admin.DevicePolicyManager.KEYGUARD_DISABLE_FINGERPRINT;
import static android.app.admin.DevicePolicyManager.KEYGUARD_DISABLE_IRIS;
import static android.app.admin.DevicePolicyManager.KEYGUARD_DISABLE_REMOTE_INPUT;
import static android.app.admin.DevicePolicyManager.KEYGUARD_DISABLE_SECURE_CAMERA;
import static android.app.admin.DevicePolicyManager.KEYGUARD_DISABLE_SECURE_NOTIFICATIONS;
import static android.app.admin.DevicePolicyManager.KEYGUARD_DISABLE_TRUST_AGENTS;
import static android.app.admin.DevicePolicyManager.KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS;
import static android.content.pm.PackageManager.FEATURE_DEVICE_ADMIN;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;

import static com.google.common.truth.Truth.assertThat;

import android.app.admin.DevicePolicyManager;
import android.app.admin.RemoteDevicePolicyManager;

import com.android.bedstead.enterprise.annotations.PolicyAppliesTest;
import com.android.bedstead.enterprise.annotations.PolicyDoesNotApplyTest;
import com.android.bedstead.enterprise.policies.KeyguardDisabledFeatures;
import com.android.bedstead.enterprise.policies.KeyguardDisabledFeaturesForOrgOwnedParentProfileOwner;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.IntTestParameter;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.harrier.annotations.RequireFeature;
import com.android.bedstead.nene.TestApis;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.runner.RunWith;

@RunWith(BedsteadJUnit4.class)
@RequireFeature(FEATURE_DEVICE_ADMIN)
public final class KeyguardDisabledFeaturesTest {
    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @PolicyAppliesTest(policy = KeyguardDisabledFeatures.class)
    @Postsubmit(reason = "new test")
    public void setKeyguardDisabledFeature_isSet(
            @IntTestParameter({
                        KEYGUARD_DISABLE_SECURE_CAMERA,
                        KEYGUARD_DISABLE_SECURE_NOTIFICATIONS,
                        KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS,
                        KEYGUARD_DISABLE_TRUST_AGENTS,
                        KEYGUARD_DISABLE_FINGERPRINT,
                        KEYGUARD_DISABLE_REMOTE_INPUT,
                        KEYGUARD_DISABLE_FACE,
                        KEYGUARD_DISABLE_IRIS
                    })
                    int flag) {
        try {
            dpm().setKeyguardDisabledFeatures(dpc(sDeviceState).componentName(), flag);

            assertThat(TestApis.devicePolicy().getKeyguardDisabledFeatures()).isEqualTo(flag);
        } finally {
            cleanUp();
        }
    }

    @PolicyAppliesTest(policy = KeyguardDisabledFeaturesForOrgOwnedParentProfileOwner.class)
    @Postsubmit(reason = "new test")
    public void setKeyguardDisabledFeature_forOrgOwnedParentProfileOwner_isSet(
            @IntTestParameter({KEYGUARD_DISABLE_SECURE_CAMERA}) int flag) {
        try {
            dpm().setKeyguardDisabledFeatures(dpc(sDeviceState).componentName(), flag);

            assertThat(TestApis.devicePolicy().getKeyguardDisabledFeatures()).isEqualTo(flag);
        } finally {
            cleanUp();
        }
    }

    @PolicyDoesNotApplyTest(policy = KeyguardDisabledFeatures.class)
    @Postsubmit(reason = "new test")
    public void setKeyguardDisabledFeature_cannotSet_isNotSet(
            @IntTestParameter({
                        KEYGUARD_DISABLE_SECURE_CAMERA,
                        KEYGUARD_DISABLE_SECURE_NOTIFICATIONS,
                        KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS,
                        KEYGUARD_DISABLE_TRUST_AGENTS,
                        KEYGUARD_DISABLE_FINGERPRINT,
                        KEYGUARD_DISABLE_REMOTE_INPUT,
                        KEYGUARD_DISABLE_FACE,
                        KEYGUARD_DISABLE_IRIS
                    })
                    int flag) {
        try {
            dpm().setKeyguardDisabledFeatures(dpc(sDeviceState).componentName(), flag);

            assertThat(TestApis.devicePolicy().getKeyguardDisabledFeatures()).isNotEqualTo(flag);
        } finally {
            cleanUp();
        }
    }

    @PolicyDoesNotApplyTest(policy = KeyguardDisabledFeaturesForOrgOwnedParentProfileOwner.class)
    @Postsubmit(reason = "new test")
    public void setKeyguardDisabledFeature_forOrgOwnedParentProfileOwner_cannotSet_isNotSet(
            @IntTestParameter({KEYGUARD_DISABLE_SECURE_CAMERA}) int flag) {
        try {
            dpm().setKeyguardDisabledFeatures(dpc(sDeviceState).componentName(), flag);

            assertThat(TestApis.devicePolicy().getKeyguardDisabledFeatures()).isNotEqualTo(flag);
        } finally {
            cleanUp();
        }
    }

    private static void cleanUp() {
        dpm().setKeyguardDisabledFeatures(
                        dpc(sDeviceState).componentName(),
                        DevicePolicyManager.KEYGUARD_DISABLE_FEATURES_NONE);
    }

    private static RemoteDevicePolicyManager dpm() {
        return dpc(sDeviceState).devicePolicyManager();
    }
}
