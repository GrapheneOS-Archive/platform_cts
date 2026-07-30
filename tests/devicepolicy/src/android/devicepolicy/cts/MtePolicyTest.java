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

import static android.app.admin.DevicePolicyManager.MTE_DISABLED;
import static android.app.admin.DevicePolicyManager.MTE_ENABLED;
import static android.app.admin.DevicePolicyManager.MTE_NOT_CONTROLLED_BY_POLICY;
import static android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE;
import static android.app.admin.policy.AdvancedSecurityOverrides.MEMORY_TAGGING_EXTENSION;
import static android.app.admin.policy.AdvancedSecurityOverrides.MEMORY_TAGGING_EXTENSION_DISABLED;
import static android.app.admin.policy.AdvancedSecurityOverrides.MEMORY_TAGGING_EXTENSION_ENABLED;
import static android.app.admin.policy.AdvancedSecurityOverrides.MEMORY_TAGGING_EXTENSION_USER_CHOICE;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;
import static org.testng.Assert.assertThrows;

import android.app.admin.RemoteDevicePolicyManager;
import android.app.admin.UnsupportedHardwareException;
import android.app.admin.flags.Flags;

import com.android.bedstead.enterprise.annotations.CanSetPolicyTest;
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest;
import com.android.bedstead.enterprise.policies.MteForceOff;
import com.android.bedstead.enterprise.policies.MteForceOn;
import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.EnumTestParameter;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.nene.TestApis;
import com.android.compatibility.common.util.ApiTest;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.runner.RunWith;

@RunWith(BedsteadJUnit4.class)
@SuppressWarnings("JUnit4TestNotRun")
public final class MtePolicyTest {
    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private boolean isMteSupported() {
        return TestApis.systemProperties()
                .getBoolean(
                        "ro.arm64.memtag.bootctl_device_policy_manager",
                        TestApis.systemProperties()
                                .getBoolean("ro.arm64.memtag.bootctl_settings_toggle", false));
    }

    private void assumeMteSupported() {
        assumeTrue("Device must support MTE", isMteSupported());
    }

    private RemoteDevicePolicyManager dpm() {
        return dpc(sDeviceState).devicePolicyManager();
    }

    @CanSetPolicyTest(policy = MteForceOn.class)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#setMtePolicy",
                "android.app.admin.DevicePolicyManager#getMtePolicy"
            })
    public void setMtePolicy_MTE_ENABLED_applies() {
        assumeMteSupported();
        try {
            dpm().setMtePolicy(MTE_ENABLED);
            assertThat(dpm().getMtePolicy()).isEqualTo(MTE_ENABLED);
        } finally {
            dpm().setMtePolicy(MTE_NOT_CONTROLLED_BY_POLICY);
        }
    }

    @CanSetPolicyTest(policy = MteForceOff.class)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#setMtePolicy",
                "android.app.admin.DevicePolicyManager#getMtePolicy"
            })
    public void setMtePolicy_MTE_DISABLED_applies() {
        assumeMteSupported();
        try {
            dpm().setMtePolicy(MTE_DISABLED);
            assertThat(dpm().getMtePolicy()).isEqualTo(MTE_DISABLED);
        } finally {
            dpm().setMtePolicy(MTE_NOT_CONTROLLED_BY_POLICY);
        }
    }

    @CannotSetPolicyTest(policy = MteForceOn.class)
    @Postsubmit(reason = "new test")
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#setMtePolicy")
    public void setMtePolicy_MTE_ENABLED_throwsException() {
        assumeMteSupported();
        assertThrows(SecurityException.class, () -> dpm().setMtePolicy(MTE_ENABLED));
    }

    @CannotSetPolicyTest(policy = MteForceOff.class)
    @Postsubmit(reason = "new test")
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#setMtePolicy")
    public void setMtePolicy_MTE_DISABLED_throwsException() {
        assumeMteSupported();
        assertThrows(SecurityException.class, () -> dpm().setMtePolicy(MTE_DISABLED));
    }

    private enum StreamlinedToOldValuesMapping {
        ENABLED(MEMORY_TAGGING_EXTENSION_ENABLED, MTE_ENABLED),
        DISABLED(MEMORY_TAGGING_EXTENSION_DISABLED, MTE_DISABLED),
        USER_CHOICE(null, MTE_NOT_CONTROLLED_BY_POLICY);

        final Integer streamlined;
        final int old;

        StreamlinedToOldValuesMapping(Integer streamlined, int old) {
            this.streamlined = streamlined;
            this.old = old;
        }
    }

    @CanSetPolicyTest(policy = MemoryTaggingExtensionPolicyScopeDevice.class)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#setPolicy",
                "android.app.admin.DevicePolicyManager#getMtePolicy"
            })
    @RequireFlagsEnabled({
        Flags.FLAG_POLICY_STREAMLINING,
        Flags.FLAG_POLICY_STREAMLINING_MEMORY_TAGGING_EXTENSION
    })
    public void test_setStreamlinedPolicy_getMtePolicy(
            @EnumTestParameter(StreamlinedToOldValuesMapping.class)
                    StreamlinedToOldValuesMapping testCase) {
        assumeMteSupported();
        if (testCase == StreamlinedToOldValuesMapping.DISABLED
                && !dpm().isDeviceOwnerApp(dpc(sDeviceState).packageName())) {
            assertThrows(
                    SecurityException.class,
                    () ->
                            dpm().setPolicy_integer(
                                            MEMORY_TAGGING_EXTENSION,
                                            POLICY_SCOPE_DEVICE,
                                            testCase.streamlined));
            return;
        }
        try {
            dpm().setPolicy_integer(
                            MEMORY_TAGGING_EXTENSION, POLICY_SCOPE_DEVICE, testCase.streamlined);
            assertThat(dpm().getMtePolicy()).isEqualTo(testCase.old);
        } finally {
            dpm().setPolicy_integer(MEMORY_TAGGING_EXTENSION, POLICY_SCOPE_DEVICE, null);
        }
    }

    @CanSetPolicyTest(policy = MemoryTaggingExtensionPolicyScopeDevice.class)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#setPolicy",
                "android.app.admin.DevicePolicyManager#getMtePolicy"
            })
    @RequireFlagsEnabled({
        Flags.FLAG_POLICY_STREAMLINING,
        Flags.FLAG_POLICY_STREAMLINING_MEMORY_TAGGING_EXTENSION
    })
    public void test_setStreamlinedPolicy_getMtePolicy_userChoice() {
        assumeMteSupported();
        try {
            dpm().setPolicy_integer(
                            MEMORY_TAGGING_EXTENSION,
                            POLICY_SCOPE_DEVICE,
                            MEMORY_TAGGING_EXTENSION_USER_CHOICE);
            assertThat(dpm().getMtePolicy()).isEqualTo(MTE_NOT_CONTROLLED_BY_POLICY);
        } finally {
            dpm().setPolicy_integer(MEMORY_TAGGING_EXTENSION, POLICY_SCOPE_DEVICE, null);
        }
    }

    @CannotSetPolicyTest(policy = MteForceOff.class)
    @Postsubmit(reason = "new test")
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#setPolicy")
    @RequireFlagsEnabled({
        Flags.FLAG_POLICY_STREAMLINING,
        Flags.FLAG_POLICY_STREAMLINING_MEMORY_TAGGING_EXTENSION
    })
    public void test_setStreamlinedPolicy_disabled_throwsException() {
        assumeMteSupported();
        assertThrows(
                SecurityException.class,
                () ->
                        dpm().setPolicy_integer(
                                        MEMORY_TAGGING_EXTENSION,
                                        POLICY_SCOPE_DEVICE,
                                        MEMORY_TAGGING_EXTENSION_DISABLED));
    }

    @CanSetPolicyTest(policy = MteForceOn.class)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#setMtePolicy",
                "android.app.admin.DevicePolicyManager#getPolicy"
            })
    @RequireFlagsEnabled({
        Flags.FLAG_POLICY_STREAMLINING,
        Flags.FLAG_POLICY_STREAMLINING_MEMORY_TAGGING_EXTENSION
    })
    public void test_setMtePolicy_ENABLED_getStreamlinedPolicy() {
        assumeMteSupported();
        try {
            dpm().setMtePolicy(MTE_ENABLED);
            assertThat(dpm().getPolicy_integer(MEMORY_TAGGING_EXTENSION, POLICY_SCOPE_DEVICE))
                    .isEqualTo(MEMORY_TAGGING_EXTENSION_ENABLED);
        } finally {
            dpm().setMtePolicy(MTE_NOT_CONTROLLED_BY_POLICY);
        }
    }

    @CanSetPolicyTest(policy = MteForceOn.class)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#setMtePolicy",
                "android.app.admin.DevicePolicyManager#getPolicy"
            })
    @RequireFlagsEnabled({
        Flags.FLAG_POLICY_STREAMLINING,
        Flags.FLAG_POLICY_STREAMLINING_MEMORY_TAGGING_EXTENSION
    })
    public void test_setMtePolicy_USER_CHOICE_getStreamlinedPolicy() {
        assumeMteSupported();
        try {
            dpm().setMtePolicy(MTE_NOT_CONTROLLED_BY_POLICY);
            assertThat(dpm().getPolicy_integer(MEMORY_TAGGING_EXTENSION, POLICY_SCOPE_DEVICE))
                    .isEqualTo(null);
        } finally {
            dpm().setMtePolicy(MTE_NOT_CONTROLLED_BY_POLICY);
        }
    }

    @CanSetPolicyTest(policy = MteForceOff.class)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#setMtePolicy",
                "android.app.admin.DevicePolicyManager#getPolicy"
            })
    @RequireFlagsEnabled({
        Flags.FLAG_POLICY_STREAMLINING,
        Flags.FLAG_POLICY_STREAMLINING_MEMORY_TAGGING_EXTENSION
    })
    public void test_setMtePolicy_DISABLED_getStreamlinedPolicy() {
        assumeMteSupported();
        try {
            dpm().setMtePolicy(MTE_DISABLED);
            assertThat(dpm().getPolicy_integer(MEMORY_TAGGING_EXTENSION, POLICY_SCOPE_DEVICE))
                    .isEqualTo(MEMORY_TAGGING_EXTENSION_DISABLED);
        } finally {
            dpm().setMtePolicy(MTE_NOT_CONTROLLED_BY_POLICY);
        }
    }

    @CannotSetPolicyTest(policy = MteForceOff.class)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#setMtePolicy",
                "android.app.admin.DevicePolicyManager#getPolicy"
            })
    @RequireFlagsEnabled({
        Flags.FLAG_POLICY_STREAMLINING,
        Flags.FLAG_POLICY_STREAMLINING_MEMORY_TAGGING_EXTENSION
    })
    public void test_setMtePolicy_DISABLED_throwsException() {
        assumeMteSupported();
        assertThrows(SecurityException.class, () -> dpm().setMtePolicy(MTE_DISABLED));
    }

    @CanSetPolicyTest(policy = MteForceOn.class)
    @Postsubmit(reason = "new test")
    @RequireFlagsEnabled({
        Flags.FLAG_POLICY_STREAMLINING,
        Flags.FLAG_POLICY_STREAMLINING_MEMORY_TAGGING_EXTENSION
    })
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#setPolicy")
    public void setPolicy_mte_notSupported_throwsUnsupportedHardwareException() {
        assumeFalse(isMteSupported());

        assertThrows(
                UnsupportedHardwareException.class,
                () ->
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .setPolicy_integer(
                                        MEMORY_TAGGING_EXTENSION,
                                        POLICY_SCOPE_DEVICE,
                                        MTE_ENABLED));
    }
}
