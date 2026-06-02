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

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.security.AttestedKeyPair;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.android.bedstead.enterprise.annotations.CanSetPolicyTest;
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest;
import com.android.bedstead.enterprise.policies.Delegation;
import com.android.bedstead.enterprise.policies.KeyManagement;
import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.IntTestParameter;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.harrier.annotations.StringTestParameter;
import com.android.bedstead.nene.TestApis;

import org.junit.ClassRule;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collections;

@RunWith(BedsteadJUnit4.class)
public final class ScopedKeyManagementTest {
    // TODO(b/512102118): Switch @CanSetPolicyTest annotations to KeyManagement.class
    // once Bedstead fully supports modular DPM Role Holder configurations and permission callers.

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private static final String RSA = "RSA";
    private static final String EC = "EC";
    private static final Context sContext = TestApis.context().instrumentedContext();
    private static final DevicePolicyManager sDevicePolicyManager =
            sContext.getSystemService(DevicePolicyManager.class);

    private String scopeName(int scope) {
        return scope == KEYPAIR_SCOPE_DEVICE ? "device" : "user";
    }

    private boolean isAffiliated() {
        return dpc(sDeviceState).devicePolicyManager().isAffiliatedUser();
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void generateKeyPair_callerNotAuthorized_throwsException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope) {

        // Ensure DELEGATION_CERT_INSTALL is not set.
        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.emptyList());

        String alias =
                "scoped-" + scopeName(keyPairScope) + "-unauth-" + System.currentTimeMillis();
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build();

        assertThrows(
                SecurityException.class,
                () -> sDevicePolicyManager.generateKeyPair(RSA, spec, 0, keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @CanSetPolicyTest(policy = Delegation.class)
    public void generateKeyPair_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope,
            @StringTestParameter({RSA, EC}) String algorithm)
            throws Exception {

        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            // Skip KEYPAIR_SCOPE_DEVICE test if not running in an affiliated context.
            assumeTrue("Device-scoped key generation requires affiliation", isAffiliated());
        }
        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias =
                "test-"
                        + scopeName(keyPairScope)
                        + "-"
                        + algorithm.toLowerCase()
                        + "-"
                        + System.currentTimeMillis();

        KeyGenParameterSpec.Builder builder =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256);

        if (RSA.equals(algorithm)) {
            builder.setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1);
        }

        KeyGenParameterSpec spec = builder.build();
        AttestedKeyPair generated = null;
        try {
            generated = sDevicePolicyManager.generateKeyPair(algorithm, spec, 0, keyPairScope);

            assertThat(generated).isNotNull();
        } finally {
            sDevicePolicyManager.removeKeyPair(alias, keyPairScope);
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void generateKeyPair_invalidAlgorithm_throwsException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope) {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue("Device-scoped key generation requires affiliation", isAffiliated());
        }
        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias =
                "scoped-" + scopeName(keyPairScope) + "-invalid-" + System.currentTimeMillis();
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build();

        assertThrows(
                IllegalArgumentException.class,
                () -> sDevicePolicyManager.generateKeyPair("INVALID_ALGO", spec, 0, keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void generateKeyPairWithDeviceScope_callerScopeNotAffiliated_throwsException() {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                isAffiliated());

        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias =
                "scoped-"
                        + scopeName(KEYPAIR_SCOPE_DEVICE)
                        + "-unauth-"
                        + System.currentTimeMillis();
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build();

        assertThrows(
                SecurityException.class,
                () -> sDevicePolicyManager.generateKeyPair(RSA, spec, 0, KEYPAIR_SCOPE_DEVICE));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue("Device-scoped key operations require affiliation", isAffiliated());
        }
        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias =
                "remove-test-" + scopeName(keyPairScope) + "-" + System.currentTimeMillis();
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .build();

        // Generate Key
        AttestedKeyPair generated =
                sDevicePolicyManager.generateKeyPair(RSA, spec, 0, keyPairScope);
        assertThat(generated).isNotNull();

        // Verify removeKeyPair returns true upon successful deletion
        assertThat(sDevicePolicyManager.removeKeyPair(alias, keyPairScope)).isTrue();
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_nonExistentAlias_returnsFalse(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope) {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue("Device-scoped key operations require affiliation", isAffiliated());
        }
        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String nonExistentAlias = "nonexistent-" + System.currentTimeMillis();

        // Verify removeKeyPair returns false for non-existent keys without throwing exceptions
        assertThat(sDevicePolicyManager.removeKeyPair(nonExistentAlias, keyPairScope)).isFalse();
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_invalidScope_throwsException() {
        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias = "scope-err-" + System.currentTimeMillis();
        int invalidScope = 9999;

        // Verify removeKeyPair throws IllegalArgumentException when an invalid scope is passed
        assertThrows(
                IllegalArgumentException.class,
                () -> sDevicePolicyManager.removeKeyPair(alias, invalidScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CannotSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_callerNotAuthorized_throwsException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope) {

        String alias = "scoped-" + scopeName(keyPairScope) + "-unauth-"
                + System.currentTimeMillis();

        assertThrows(
                SecurityException.class,
                () -> sDevicePolicyManager.removeKeyPair(alias, keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_userScope_deviceKeyInstalled_returnsFalse() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", isAffiliated());
        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias = "cross-scope-dev-" + System.currentTimeMillis();
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .build();

        // Generate Key in DEVICE scope
        AttestedKeyPair generated =
                sDevicePolicyManager.generateKeyPair(RSA, spec, 0, KEYPAIR_SCOPE_DEVICE);
        assertThat(generated).isNotNull();

        try {
            // Attempt to remove with USER scope
            assertThat(sDevicePolicyManager.removeKeyPair(alias, KEYPAIR_SCOPE_USER)).isFalse();
        } finally {
            sDevicePolicyManager.removeKeyPair(alias, KEYPAIR_SCOPE_DEVICE);
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_deviceScope_userKeyInstalled_returnsFalse() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", isAffiliated());
        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias = "cross-scope-usr-" + System.currentTimeMillis();
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .build();

        // Generate Key in USER scope
        AttestedKeyPair generated =
                sDevicePolicyManager.generateKeyPair(RSA, spec, 0, KEYPAIR_SCOPE_USER);
        assertThat(generated).isNotNull();

        try {
            // Attempt to remove with DEVICE scope
            assertThat(sDevicePolicyManager.removeKeyPair(alias, KEYPAIR_SCOPE_DEVICE)).isFalse();
        } finally {
            sDevicePolicyManager.removeKeyPair(alias, KEYPAIR_SCOPE_USER);
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CannotSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void hasKeyPair_callerNotAuthorized_throwsException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope) {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue("Device-scoped key generation requires affiliation", isAffiliated());
        }

        String alias =
                "scoped-" + scopeName(keyPairScope) + "-unauth-" + System.currentTimeMillis();
        assertThrows(
                SecurityException.class,
                () -> sDevicePolicyManager.hasKeyPair(alias, keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = Delegation.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void hasKeyPairWithDeviceScope_callerScopeNotAffiliated_throwsException() {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                isAffiliated());

        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias =
                "scoped-"
                        + scopeName(KEYPAIR_SCOPE_DEVICE)
                        + "-unauth-"
                        + System.currentTimeMillis();

        assertThrows(
                SecurityException.class,
                () -> sDevicePolicyManager.hasKeyPair(alias, KEYPAIR_SCOPE_DEVICE));
    }

    @Test
    @Postsubmit(reason = "new test")
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @CanSetPolicyTest(policy = Delegation.class)
    public void hasKeyPair_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {

        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue("Device-scoped key generation requires affiliation", isAffiliated());
        }
        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias = "test-" + scopeName(keyPairScope) + "-has-" + System.currentTimeMillis();

        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build();
        try {
            assertThat(sDevicePolicyManager.hasKeyPair(alias, keyPairScope)).isFalse();
            sDevicePolicyManager.generateKeyPair(RSA, spec, 0, keyPairScope);
            assertThat(sDevicePolicyManager.hasKeyPair(alias, keyPairScope)).isTrue();
        } finally {
            sDevicePolicyManager.removeKeyPair(alias, keyPairScope);
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @CanSetPolicyTest(policy = Delegation.class)
    public void hasKeyPair_userScopedKey_deviceScopedQuery_returnsFalse() throws Exception {
        assumeTrue("Device-scoped key generation requires affiliation", isAffiliated());

        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias = "test-user-to-device-" + System.currentTimeMillis();
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build();

        try {
            sDevicePolicyManager.generateKeyPair(RSA, spec, 0, KEYPAIR_SCOPE_USER);
            assertThat(sDevicePolicyManager.hasKeyPair(alias, KEYPAIR_SCOPE_DEVICE)).isFalse();
        } finally {
            sDevicePolicyManager.removeKeyPair(alias, KEYPAIR_SCOPE_USER);
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @CanSetPolicyTest(policy = Delegation.class)
    public void hasKeyPair_deviceScopedKey_userScopedQuery_returnsFalse() throws Exception {
        assumeTrue("Device-scoped key generation requires affiliation", isAffiliated());

        dpc(sDeviceState)
                .devicePolicyManager()
                .setDelegatedScopes(
                        dpc(sDeviceState).componentName(),
                        sContext.getPackageName(),
                        Collections.singletonList(DevicePolicyManager.DELEGATION_CERT_INSTALL));

        String alias = "test-device-to-user-" + System.currentTimeMillis();
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build();

        try {
            sDevicePolicyManager.generateKeyPair(RSA, spec, 0, KEYPAIR_SCOPE_DEVICE);
            assertThat(sDevicePolicyManager.hasKeyPair(alias, KEYPAIR_SCOPE_USER)).isFalse();
        } finally {
            sDevicePolicyManager.removeKeyPair(alias, KEYPAIR_SCOPE_DEVICE);
        }
    }
}

