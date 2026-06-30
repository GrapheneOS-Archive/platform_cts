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

import android.app.admin.RemoteDevicePolicyManager;
import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.android.bedstead.enterprise.annotations.CanSetPolicyTest;
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest;
import com.android.bedstead.enterprise.policies.KeyManagement;
import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.IntTestParameter;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.nene.TestApis;
import com.android.compatibility.common.util.FakeKeys;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.security.cert.Certificate;
import java.util.Collections;
import java.util.List;

/** Test KeyChain operations that accept a user- or device- scope. */
@RunWith(BedsteadJUnit4.class)
public final class ScopedKeyManagementTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private static final String RSA = "RSA";
    private static final String EC = "EC";

    private static final Context sContext = TestApis.context().instrumentedContext();

    private static String uniqueAlias(String description) {
        return description + "-" + System.currentTimeMillis();
    }

    private static String uniqueAlias(String description, int scope) {
        String scopeName = scope == KEYPAIR_SCOPE_DEVICE ? "device" : "user";
        return uniqueAlias("scoped-" + scopeName + "-" + description);
    }

    private static List<Certificate> getFakeCertificates() throws Exception {
        return Collections.singletonList(
                TestApis.certificates().generateCertificate(FakeKeys.FAKE_RSA_1.caCertificate));
    }

    private RemoteDevicePolicyManager dpm() {
        return dpc(sDeviceState).devicePolicyManager();
    }

    private AutoRemovableKey createAutoRemovableKey(String algorithm, int scope) throws Exception {
        return new AutoRemovableKey(
                dpc(sDeviceState), algorithm, uniqueAlias("test", scope), scope);
    }

    @Test
    @Postsubmit(reason = "new test")
    @CannotSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void generateKeyPair_callerNotAuthorized_throwsException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope) {
        String alias = uniqueAlias("unauth", keyPairScope);
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build();

        assertThrows(
                SecurityException.class, () -> dpm().generateKeyPair(RSA, spec, 0, keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void generateKeyPair_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key generation requires affiliation", dpm().isAffiliatedUser());
        }

        // Sequential validation of RSA and EC in single method reduces setup overhead
        try (AutoRemovableKey rsaKey = createAutoRemovableKey(RSA, keyPairScope);
                AutoRemovableKey ecKey = createAutoRemovableKey(EC, keyPairScope)) {
            assertThat(rsaKey.getKeyPair()).isNotNull();
            assertThat(ecKey.getKeyPair()).isNotNull();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void generateKeyPair_invalidAlgorithm_throwsException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope) {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key generation requires affiliation", dpm().isAffiliatedUser());
        }

        String alias = uniqueAlias("invalid", keyPairScope);
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build();

        assertThrows(
                IllegalArgumentException.class,
                () -> dpm().generateKeyPair("INVALID_ALGO", spec, 0, keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void generateKeyPairWithDeviceScope_callerScopeNotAffiliated_throwsException() {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                dpm().isAffiliatedUser());

        String alias = uniqueAlias("unauth", KEYPAIR_SCOPE_DEVICE);
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build();

        assertThrows(
                SecurityException.class,
                () -> dpm().generateKeyPair(RSA, spec, 0, KEYPAIR_SCOPE_DEVICE));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        String alias;
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            alias = key.getAlias();
            assertThat(dpm().removeKeyPair(alias, keyPairScope)).isTrue();
            assertThat(dpm().hasKeyPair(alias, keyPairScope)).isFalse();
        }
    }

    // AndroidKeyStoreSpi silently suppresses KeyStoreException with ResponseCode.KEY_NOT_FOUND.
    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_nonExistentAlias_returnsTrue(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        String nonExistentAlias = uniqueAlias("nonexistent", keyPairScope);
        assertThat(dpm().removeKeyPair(nonExistentAlias, keyPairScope)).isTrue();
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_invalidScope_throwsException() throws Exception {
        String alias = "scope-err-" + System.currentTimeMillis();
        int invalidScope = 9999;

        assertThrows(
                IllegalArgumentException.class, () -> dpm().removeKeyPair(alias, invalidScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CannotSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_callerNotAuthorized_throwsException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        String alias = uniqueAlias("invalid", keyPairScope);
        assertThrows(SecurityException.class, () -> dpm().removeKeyPair(alias, keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_userScope_deviceKeyInstalled_noEffect() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        String alias;
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE)) {
            alias = key.getAlias();
            assertThat(dpm().removeKeyPair(alias, KEYPAIR_SCOPE_USER)).isTrue();
            assertThat(dpm().hasKeyPair(alias, KEYPAIR_SCOPE_DEVICE)).isTrue();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void removeKeyPair_deviceScope_userKeyInstalled_noEffect() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        String alias;
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_USER)) {
            alias = key.getAlias();
            assertThat(dpm().removeKeyPair(alias, KEYPAIR_SCOPE_DEVICE)).isTrue();
            assertThat(dpm().hasKeyPair(alias, KEYPAIR_SCOPE_USER)).isTrue();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CannotSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void hasKeyPair_callerNotAuthorized_throwsException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        String alias = uniqueAlias("invalid", keyPairScope);
        assertThrows(SecurityException.class, () -> dpm().hasKeyPair(alias, keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void hasKeyPairWithDeviceScope_callerScopeNotAffiliated_throwsException() {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                dpm().isAffiliatedUser());

        String alias = uniqueAlias("invalid", KEYPAIR_SCOPE_DEVICE);
        KeyGenParameterSpec spec =
                new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN).build();

        assertThrows(
                SecurityException.class,
                () -> dpm().generateKeyPair(RSA, spec, 0, KEYPAIR_SCOPE_DEVICE));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void hasKeyPair_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }
        String alias;
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            alias = key.getAlias();
            assertThat(dpm().hasKeyPair(alias, keyPairScope)).isTrue();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void hasKeyPair_userScopedKey_deviceScopedQuery_returnsFalse() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        String alias;
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_USER)) {
            alias = key.getAlias();
            assertThat(dpm().hasKeyPair(alias, KEYPAIR_SCOPE_DEVICE)).isFalse();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void hasKeyPair_deviceScopedKey_userScopedQuery_returnsFalse() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        String alias;
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE)) {
            alias = key.getAlias();
            assertThat(dpm().hasKeyPair(alias, KEYPAIR_SCOPE_USER)).isFalse();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void setKeyPairCertificate_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            String alias = key.getAlias();
            assertThat(
                            dpm().setKeyPairCertificate(
                                            alias,
                                            getFakeCertificates(),
                                            /* isUserSelectable= */ true,
                                            keyPairScope))
                    .isTrue();
            assertThat(dpm().hasKeyPair(alias, keyPairScope)).isTrue();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CannotSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void setKeyPairCertificate_callerNotAuthorized_throwsException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        String alias = uniqueAlias("set-cert-unauth", keyPairScope);
        List<Certificate> certs = getFakeCertificates();

        assertThrows(
                SecurityException.class,
                () ->
                        dpm().setKeyPairCertificate(
                                        alias, certs, /* isUserSelectable= */ true, keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void setKeyPairCertificateWithDeviceScope_callerScopeNotAffiliated_throwsException()
            throws Exception {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                dpm().isAffiliatedUser());

        String alias = uniqueAlias("set-cert-unaffiliated");
        List<Certificate> certs = getFakeCertificates();

        assertThrows(
                SecurityException.class,
                () ->
                        dpm().setKeyPairCertificate(
                                        alias,
                                        certs,
                                        /* isUserSelectable= */ true,
                                        KEYPAIR_SCOPE_DEVICE));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void setKeyPairCertificate_invalidScope_throwsException() throws Exception {
        String alias = uniqueAlias("set-cert-invalid-scope");
        List<Certificate> certs = getFakeCertificates();

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        dpm().setKeyPairCertificate(
                                        alias,
                                        certs,
                                        /* isUserSelectable= */ true,
                                        /* scope= */ 9999));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void setKeyPairCertificate_userScope_deviceKeyInstalled_isRejected() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE)) {
            String alias = key.getAlias();
            assertThat(
                            dpm().setKeyPairCertificate(
                                            alias,
                                            getFakeCertificates(),
                                            /* isUserSelectable= */ true,
                                            KEYPAIR_SCOPE_USER))
                    .isFalse();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void setKeyPairCertificate_deviceScope_userKeyInstalled_returnsFalse() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_USER)) {
            String alias = key.getAlias();
            List<Certificate> certs = getFakeCertificates();

            assertThat(
                            dpm().setKeyPairCertificate(
                                            alias,
                                            certs,
                                            /* isUserSelectable= */ true,
                                            KEYPAIR_SCOPE_DEVICE))
                    .isFalse();
        }
    }
}
