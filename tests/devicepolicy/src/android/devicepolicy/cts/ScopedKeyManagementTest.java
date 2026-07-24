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

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.app.admin.RemoteDevicePolicyManager;
import android.content.Context;
import android.os.Process;
import android.security.KeyChain;
import android.security.KeyChainManager;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.android.bedstead.enterprise.annotations.CanSetPolicyTest;
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest;
import com.android.bedstead.enterprise.policies.KeyManagement;
import com.android.bedstead.enterprise.policies.KeySelection;
import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.IntTestParameter;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.compatibility.common.util.FakeKeys;

import org.junit.ClassRule;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.security.auth.x500.X500Principal;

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

    private AutoRemovableKey createAutoRemovableKey(
            String algorithm, int scope, X500Principal subject) throws Exception {
        return new AutoRemovableKey(
                dpc(sDeviceState), algorithm, uniqueAlias("test", scope), scope, subject);
    }

    private AutoRemovableKey createAutoRemovableKey(
            String algorithm, int scope, String alias, X500Principal subject) throws Exception {
        return new AutoRemovableKey(dpc(sDeviceState), algorithm, alias, scope, subject);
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

        assertThrows(
                SecurityException.class,
                () -> dpm().hasKeyPair(alias, KEYPAIR_SCOPE_DEVICE));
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
    @Ignore("b/503659359")
    public void getPrivateKey_transparentFallback_returnsDeviceKey() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE)) {
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            key.getAlias(),
                            sContext.getPackageName());
            PrivateKey privateKey = KeyChain.getPrivateKey(sContext, key.getAlias());
            assertThat(privateKey).isNotNull();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void getPrivateKey_returnsUserKey() throws Exception {
        // Retrieving user-scoped keys requires the DPC and test app to share the same user profile.
        assumeTrue(
                "Retrieving user-scoped keys requires DPC to be in the same user",
                dpc(sDeviceState).user().equals(TestApis.users().instrumented()));

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_USER)) {
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            key.getAlias(),
                            sContext.getPackageName());
            PrivateKey privateKey = KeyChain.getPrivateKey(sContext, key.getAlias());
            assertThat(privateKey).isNotNull();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @Ignore("b/503659359")
    public void getPrivateKeyWithDeviceScope_returnsDeviceKey() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE)) {
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            key.getAlias(),
                            sContext.getPackageName());
            PrivateKey privateKey =
                    keyChainManager.getPrivateKey(key.getAlias(), KEYPAIR_SCOPE_DEVICE);
            assertThat(privateKey).isNotNull();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void getPrivateKeyWithUserScope_returnsUserKey() throws Exception {
        // Retrieving user-scoped keys requires the DPC and test app to share the same user profile.
        assumeTrue(
                "Retrieving user-scoped keys requires DPC to be in the same user",
                dpc(sDeviceState).user().equals(TestApis.users().instrumented()));

        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        assertThat(keyChainManager).isNotNull();

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_USER)) {
            PrivateKey privateKey =
                    keyChainManager.getPrivateKey(key.getAlias(), KEYPAIR_SCOPE_USER);
            // The test app was not yet granted access to the key.
            assertThat(privateKey).isNull();

            // Grant the test app access to the key.
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            key.getAlias(),
                            sContext.getPackageName());
            privateKey = keyChainManager.getPrivateKey(key.getAlias(), KEYPAIR_SCOPE_USER);
            assertThat(privateKey).isNotNull();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void getPrivateKeyWithUserScope_onlyDeviceKeyExists_returnsNull() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        assertThat(keyChainManager).isNotNull();

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE)) {
            PrivateKey privateKey =
                    keyChainManager.getPrivateKey(key.getAlias(), KEYPAIR_SCOPE_USER);
            assertThat(privateKey).isNull();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @Ignore("b/503659359")
    public void getPrivateKeyWithDeviceScope_withoutGrant_returnsNull() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        assertThat(keyChainManager).isNotNull();

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE)) {
            // Explicitly revoke any automatic grant created during key generation
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .revokeKeyPairFromApp(
                            dpcOnly(sDeviceState).componentName(),
                            key.getAlias(),
                            sContext.getPackageName());

            PrivateKey privateKey =
                    keyChainManager.getPrivateKey(key.getAlias(), KEYPAIR_SCOPE_DEVICE);
            assertThat(privateKey).isNull();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @Ignore("b/503659359")
    public void getCertificateChain_transparentFallback_returnsDeviceKey() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        X500Principal subject = new X500Principal("CN=device cert");
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE, subject)) {
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            key.getAlias(),
                            sContext.getPackageName());
            X509Certificate[] chain = KeyChain.getCertificateChain(sContext, key.getAlias());
            assertThat(chain).isNotNull();
            assertThat(chain.length).isGreaterThan(0);
            assertThat(chain[0].getSubjectX500Principal().getName()).contains("CN=device cert");
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void getCertificateChain_returnsUserKey() throws Exception {
        assumeTrue(
                "Retrieving user-scoped keys requires DPC to be in the same user",
                dpc(sDeviceState).user().equals(TestApis.users().instrumented()));

        X500Principal subject = new X500Principal("CN=user cert");
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_USER, subject)) {
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            key.getAlias(),
                            sContext.getPackageName());
            X509Certificate[] chain = KeyChain.getCertificateChain(sContext, key.getAlias());
            assertThat(chain).isNotNull();
            assertThat(chain.length).isGreaterThan(0);
            assertThat(chain[0].getSubjectX500Principal().getName()).contains("CN=user cert");
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void getCertificateChain_bothUserAndDeviceExist_returnsUserCert() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        assumeTrue(
                "Retrieving user-scoped keys requires DPC to be in the same user",
                dpc(sDeviceState).user().equals(TestApis.users().instrumented()));

        String alias = uniqueAlias("both-cert", KEYPAIR_SCOPE_USER);
        X500Principal userSubject = new X500Principal("CN=user cert");
        X500Principal deviceSubject = new X500Principal("CN=device cert");

        try (AutoRemovableKey userKey =
                        createAutoRemovableKey(RSA, KEYPAIR_SCOPE_USER, alias, userSubject);
                AutoRemovableKey deviceKey =
                        createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE, alias, deviceSubject)) {
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            alias,
                            sContext.getPackageName());

            X509Certificate[] chain = KeyChain.getCertificateChain(sContext, alias);
            assertThat(chain).isNotNull();
            assertThat(chain.length).isGreaterThan(0);
            assertThat(chain[0].getSubjectX500Principal().getName()).contains("CN=user cert");
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @Ignore("b/503659359")
    public void getCertificateChainWithDeviceScope_returnsDeviceKey() throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        assertThat(keyChainManager).isNotNull();

        X500Principal subject = new X500Principal("CN=device cert");
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE, subject)) {
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            key.getAlias(),
                            sContext.getPackageName());
            List<X509Certificate> chain =
                    keyChainManager.getCertificateChain(key.getAlias(), KEYPAIR_SCOPE_DEVICE);
            assertThat(chain).isNotNull();
            assertThat(chain).isNotEmpty();
            assertThat(chain.get(0).getSubjectX500Principal().getName()).contains("CN=device cert");
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void getCertificateChainWithUserScope_returnsUserKey() throws Exception {
        // Retrieving user-scoped keys requires the DPC and test app to share the same user profile.
        assumeTrue(
                "Retrieving user-scoped keys requires DPC to be in the same user",
                dpc(sDeviceState).user().equals(TestApis.users().instrumented()));

        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        assertThat(keyChainManager).isNotNull();

        X500Principal subject = new X500Principal("CN=user cert");
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_USER, subject)) {
            List<X509Certificate> chain =
                    keyChainManager.getCertificateChain(key.getAlias(), KEYPAIR_SCOPE_USER);
            // The test app was not yet granted access to the key.
            assertThat(chain).isEmpty();

            // Grant the test app access to the key.
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            key.getAlias(),
                            sContext.getPackageName());
            chain = keyChainManager.getCertificateChain(key.getAlias(), KEYPAIR_SCOPE_USER);
            assertThat(chain).isNotNull();
            assertThat(chain).isNotEmpty();
            assertThat(chain.get(0).getSubjectX500Principal().getName()).contains("CN=user cert");
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void getCertificateChainWithUserScope_onlyDeviceKeyExists_returnsEmptyList()
            throws Exception {
        assumeTrue("Device-scoped key operations require affiliation", dpm().isAffiliatedUser());

        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        assertThat(keyChainManager).isNotNull();

        X500Principal subject = new X500Principal("CN=device cert");
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, KEYPAIR_SCOPE_DEVICE, subject)) {
            List<X509Certificate> chain =
                    keyChainManager.getCertificateChain(key.getAlias(), KEYPAIR_SCOPE_USER);
            assertThat(chain).isEmpty();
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
    public void getCertificateChain_invalidScope_throwsException() throws Exception {
        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        assertThat(keyChainManager).isNotNull();

        String alias = "scope-err-" + System.currentTimeMillis();
        int invalidScope = 9999;

        assertThrows(
                IllegalArgumentException.class,
                () -> keyChainManager.getCertificateChain(alias, invalidScope));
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

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void grantKeyPairToApp_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            boolean granted =
                    dpm().grantKeyPairToApp(
                                    key.getAlias(),
                                    sContext.getPackageName(),
                                    keyPairScope);
            assertThat(granted).isTrue();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void getKeyPairGrants_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            boolean granted =
                    dpm().grantKeyPairToApp(
                                    key.getAlias(),
                                    sContext.getPackageName(),
                                    keyPairScope);
            assertThat(granted).isTrue();

            Map<Integer, Set<String>> grants = dpm().getKeyPairGrants(key.getAlias(), keyPairScope);
            assertThat(grants).isNotNull();
            assertThat(grants.get(Process.myUid())).contains(sContext.getPackageName());
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void revokeKeyPairFromApp_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            boolean granted =
                    dpm().grantKeyPairToApp(
                                    key.getAlias(),
                                    sContext.getPackageName(),
                                    keyPairScope);
            assertThat(granted).isTrue();

            boolean revoked =
                    dpm().revokeKeyPairFromApp(
                                    key.getAlias(),
                                    sContext.getPackageName(),
                                    keyPairScope);
            assertThat(revoked).isTrue();

            Map<Integer, Set<String>> grants = dpm().getKeyPairGrants(key.getAlias(), keyPairScope);
            if (grants != null && grants.get(Process.myUid()) != null) {
                assertThat(grants.get(Process.myUid())).doesNotContain(sContext.getPackageName());
            }
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void grantKeyPairToWifiAuth_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            boolean granted = dpm().grantKeyPairToWifiAuth(key.getAlias(), keyPairScope);
            assertThat(granted).isTrue();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void isKeyPairGrantedToWifiAuth_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            boolean granted = dpm().grantKeyPairToWifiAuth(key.getAlias(), keyPairScope);
            assertThat(granted).isTrue();
            assertThat(dpm().isKeyPairGrantedToWifiAuth(key.getAlias(), keyPairScope)).isTrue();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void revokeKeyPairFromWifiAuth_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            boolean granted = dpm().grantKeyPairToWifiAuth(key.getAlias(), keyPairScope);
            assertThat(granted).isTrue();
            assertThat(dpm().isKeyPairGrantedToWifiAuth(key.getAlias(), keyPairScope)).isTrue();

            boolean revoked = dpm().revokeKeyPairFromWifiAuth(key.getAlias(), keyPairScope);
            assertThat(revoked).isTrue();
            assertThat(dpm().isKeyPairGrantedToWifiAuth(key.getAlias(), keyPairScope)).isFalse();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void grantKeyPairToWifiAuth_nonExistentAlias_throwsIllegalArgumentException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope) {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        String nonExistentAlias = "nonexistent-wifi-grant-" + System.currentTimeMillis();

        assertThrows(
                IllegalArgumentException.class,
                () -> dpm().grantKeyPairToWifiAuth(nonExistentAlias, keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void grantKeyPairToApp_nonExistentAlias_throwsIllegalArgumentException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope) {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }

        String nonExistentAlias = "nonexistent-app-grant-" + System.currentTimeMillis();

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        dpm().grantKeyPairToApp(
                                        nonExistentAlias, sContext.getPackageName(), keyPairScope));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void grantKeyPairToApp_callerScopeNotAffiliated_throwsException() {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                dpm().isAffiliatedUser());

        String alias = uniqueAlias("unauth-grant-app", KEYPAIR_SCOPE_DEVICE);

        assertThrows(
                IllegalStateException.class,
                () ->
                        dpm().grantKeyPairToApp(
                                        alias, sContext.getPackageName(), KEYPAIR_SCOPE_DEVICE));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void revokeKeyPairFromApp_callerScopeNotAffiliated_throwsException() {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                dpm().isAffiliatedUser());

        String alias = uniqueAlias("unauth-revoke-app", KEYPAIR_SCOPE_DEVICE);

        assertThrows(
                IllegalStateException.class,
                () ->
                        dpm().revokeKeyPairFromApp(
                                        alias, sContext.getPackageName(), KEYPAIR_SCOPE_DEVICE));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void grantKeyPairToWifiAuth_callerScopeNotAffiliated_throwsException() {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                dpm().isAffiliatedUser());

        String alias = uniqueAlias("unauth-grant-wifi", KEYPAIR_SCOPE_DEVICE);

        assertThrows(
                IllegalStateException.class,
                () -> dpm().grantKeyPairToWifiAuth(alias, KEYPAIR_SCOPE_DEVICE));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void revokeKeyPairFromWifiAuth_callerScopeNotAffiliated_throwsException() {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                dpm().isAffiliatedUser());

        String alias = uniqueAlias("unauth-revoke-wifi", KEYPAIR_SCOPE_DEVICE);

        assertThrows(
                IllegalStateException.class,
                () -> dpm().revokeKeyPairFromWifiAuth(alias, KEYPAIR_SCOPE_DEVICE));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeySelection.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    public void isKeyPairGrantedToWifiAuth_callerScopeNotAffiliated_throwsException() {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                dpm().isAffiliatedUser());

        String alias = uniqueAlias("unauth-query-wifi", KEYPAIR_SCOPE_DEVICE);

        assertThrows(
                IllegalStateException.class,
                () -> dpm().isKeyPairGrantedToWifiAuth(alias, KEYPAIR_SCOPE_DEVICE));
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @EnsureHasPermission("android.permission.MANAGE_WIFI_INTERFACES")
    public void getWifiKeyGrant_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }
        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            dpm().grantKeyPairToWifiAuth(key.getAlias(), keyPairScope);

            String grant = keyChainManager.getWifiKeyGrant(key.getAlias(), keyPairScope);
            assertThat(grant).isNotNull();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @EnsureHasPermission("android.permission.MANAGE_WIFI_INTERFACES")
    public void hasWifiKeyGrant_success(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }
        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            dpm().grantKeyPairToWifiAuth(key.getAlias(), keyPairScope);

            boolean hasGrant = keyChainManager.hasWifiKeyGrant(key.getAlias(), keyPairScope);
            assertThat(hasGrant).isTrue();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @EnsureHasPermission("android.permission.MANAGE_WIFI_INTERFACES")
    public void getWifiKeyGrant_noGrant_returnsNull(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }
        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            // No grant given

            String grant = keyChainManager.getWifiKeyGrant(key.getAlias(), keyPairScope);
            assertThat(grant).isNull();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @EnsureHasPermission("android.permission.MANAGE_WIFI_INTERFACES")
    public void hasWifiKeyGrant_noGrant_returnsFalse(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }
        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            // No grant given

            boolean hasGrant = keyChainManager.hasWifiKeyGrant(key.getAlias(), keyPairScope);
            assertThat(hasGrant).isFalse();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @EnsureDoesNotHavePermission("android.permission.MANAGE_WIFI_INTERFACES")
    public void getWifiKeyGrant_withoutPermission_throwsSecurityException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }
        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            dpm().grantKeyPairToWifiAuth(key.getAlias(), keyPairScope);

            assertThrows(
                    SecurityException.class,
                    () -> keyChainManager.getWifiKeyGrant(key.getAlias(), keyPairScope));
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @EnsureDoesNotHavePermission("android.permission.MANAGE_WIFI_INTERFACES")
    public void hasWifiKeyGrant_withoutPermission_throwsSecurityException(
            @IntTestParameter({KEYPAIR_SCOPE_USER, KEYPAIR_SCOPE_DEVICE}) int keyPairScope)
            throws Exception {
        assumeFalse(
                "Delegates cannot both generate and grant keys in one test",
                dpc(sDeviceState).isDelegate());
        if (keyPairScope == KEYPAIR_SCOPE_DEVICE) {
            assumeTrue(
                    "Device-scoped key operations require affiliation", dpm().isAffiliatedUser());
        }
        KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
        try (AutoRemovableKey key = createAutoRemovableKey(RSA, keyPairScope)) {
            dpm().grantKeyPairToWifiAuth(key.getAlias(), keyPairScope);

            assertThrows(
                    SecurityException.class,
                    () -> keyChainManager.hasWifiKeyGrant(key.getAlias(), keyPairScope));
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @EnsureHasPermission("android.permission.MANAGE_WIFI_INTERFACES")
    public void getWifiKeyGrant_deviceScope_unaffiliatedUser_returnsNull() throws Exception {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                dpm().isAffiliatedUser());

        String alias = uniqueAlias("get-wifi-unaffiliated", KEYPAIR_SCOPE_DEVICE);
        try (AutoRemovableKey key =
                new AutoRemovableKey(dpcOnly(sDeviceState), RSA, alias, KEYPAIR_SCOPE_DEVICE)) {
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToWifiAuth(key.getAlias(), KEYPAIR_SCOPE_DEVICE);

            KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
            String grant = keyChainManager.getWifiKeyGrant(key.getAlias(), KEYPAIR_SCOPE_DEVICE);
            assertThat(grant).isNull();
        }
    }

    @Test
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    @RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
    @EnsureHasPermission("android.permission.MANAGE_WIFI_INTERFACES")
    public void hasWifiKeyGrant_deviceScope_unaffiliatedUser_returnsFalse() throws Exception {
        assumeFalse(
                "Testing authorization exception requires the user to be unaffiliated",
                dpm().isAffiliatedUser());

        String alias = uniqueAlias("has-wifi-unaffiliated", KEYPAIR_SCOPE_DEVICE);
        try (AutoRemovableKey key =
                new AutoRemovableKey(dpcOnly(sDeviceState), RSA, alias, KEYPAIR_SCOPE_DEVICE)) {
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToWifiAuth(key.getAlias(), KEYPAIR_SCOPE_DEVICE);

            KeyChainManager keyChainManager = sContext.getSystemService(KeyChainManager.class);
            boolean hasGrant =
                    keyChainManager.hasWifiKeyGrant(key.getAlias(), KEYPAIR_SCOPE_DEVICE);
            assertThat(hasGrant).isFalse();
        }
    }
}
