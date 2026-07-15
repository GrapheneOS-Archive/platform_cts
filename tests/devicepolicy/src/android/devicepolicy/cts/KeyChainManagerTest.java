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

import static android.security.KeyChainManager.KEYPAIR_SCOPE_DEVICE;
import static android.security.KeyChainManager.KEYPAIR_SCOPE_USER;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;
import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpcOnly;
import static com.android.bedstead.testapps.TestAppsDeviceStateExtensionsKt.testApps;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assume.assumeTrue;

import android.app.admin.RemoteDevicePolicyManager;
import android.security.GrantedKeyInfo;

import com.android.bedstead.enterprise.annotations.CanSetPolicyTest;
import com.android.bedstead.enterprise.policies.KeyManagement;
import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.testapp.TestApp;
import com.android.bedstead.testapp.TestAppInstance;
import com.android.compatibility.common.util.ApiTest;

import org.junit.ClassRule;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.stream.Collectors;

/** Test KeyChainManager operations that accept a user- or device- scope. */
@RunWith(BedsteadJUnit4.class)
public final class KeyChainManagerTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private static final String RSA = "RSA";

    private static final TestApp sTestApp = testApps(sDeviceState).any();

    private static String uniqueAlias(String description, int scope) {
        String scopeName = scope == KEYPAIR_SCOPE_DEVICE ? "device" : "user";
        return "cts-keychain-granted-"
                + scopeName
                + "-"
                + description
                + "-"
                + System.currentTimeMillis();
    }

    private RemoteDevicePolicyManager dpm() {
        return dpc(sDeviceState).devicePolicyManager();
    }

    private AutoRemovableKey createAutoRemovableKey(String algorithm, int scope) throws Exception {
        return new AutoRemovableKey(
                dpc(sDeviceState), algorithm, uniqueAlias("test", scope), scope);
    }

    @Test
    @ApiTest(apis = {"android.security.KeyChainManager#getGrantedKeyPairs"})
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void getGrantedKeyPairs_userScope_containsGrantedAlias() throws Exception {
        assumeTrue(
                "Retrieving user-scoped keys requires DPC to be in the same user",
                dpc(sDeviceState).user().equals(TestApis.users().instrumented()));

        try (TestAppInstance testApp = sTestApp.install()) {
            try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_USER)) {
                String alias = key.getAlias();
                dpcOnly(sDeviceState)
                        .devicePolicyManager()
                        .grantKeyPairToApp(
                                dpcOnly(sDeviceState).componentName(),
                                alias,
                                testApp.packageName());

                List<GrantedKeyInfo> grantedKeys =
                        testApp.keyChainManager().getGrantedKeyPairs(KEYPAIR_SCOPE_USER);
                List<String> grantedAliases =
                        grantedKeys.stream()
                                .map(GrantedKeyInfo::getAlias)
                                .collect(Collectors.toList());
                assertThat(grantedAliases).contains(alias);

                List<GrantedKeyInfo> deviceKeys =
                        testApp.keyChainManager().getGrantedKeyPairs(KEYPAIR_SCOPE_DEVICE);
                List<String> deviceAliases =
                        deviceKeys.stream()
                                .map(GrantedKeyInfo::getAlias)
                                .collect(Collectors.toList());
                assertThat(deviceAliases).doesNotContain(alias);
            }
        }
    }

    @Test
    @ApiTest(apis = {"android.security.KeyChainManager#getGrantedKeyPairs"})
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @Ignore("b/503659359")
    public void getGrantedKeyPairs_deviceScope_containsGrantedAlias() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        try (TestAppInstance testApp = sTestApp.install()) {
            try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE)) {
                String alias = key.getAlias();
                dpcOnly(sDeviceState)
                        .devicePolicyManager()
                        .grantKeyPairToApp(
                                dpcOnly(sDeviceState).componentName(),
                                alias,
                                testApp.packageName());

                List<GrantedKeyInfo> grantedKeys =
                        testApp.keyChainManager().getGrantedKeyPairs(KEYPAIR_SCOPE_DEVICE);
                List<String> grantedAliases =
                        grantedKeys.stream()
                                .map(GrantedKeyInfo::getAlias)
                                .collect(Collectors.toList());
                assertThat(grantedAliases).contains(alias);

                List<GrantedKeyInfo> userKeys =
                        testApp.keyChainManager().getGrantedKeyPairs(KEYPAIR_SCOPE_USER);
                List<String> userAliases =
                        userKeys.stream()
                                .map(GrantedKeyInfo::getAlias)
                                .collect(Collectors.toList());
                assertThat(userAliases).doesNotContain(alias);
            }
        }
    }
}
