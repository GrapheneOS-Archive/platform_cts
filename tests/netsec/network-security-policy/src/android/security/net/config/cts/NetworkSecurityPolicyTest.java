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
package android.security.net.config.cts;

import static com.android.org.conscrypt.net.flags.Flags.FLAG_DYNAMIC_NETWORK_SECURITY_POLICY;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.security.NetworkSecurityPolicy;
import android.security.net.config.Domain;
import android.security.net.config.NetworkSecurityConfig;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class NetworkSecurityPolicyTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private final Context mContext =
            InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final NetworkSecurityPolicy mNetworkSecurityConfigPolicy =
            NetworkSecurityPolicy.getInstance();
    private final NetworkSecurityPolicy mEmptyPolicy =
            (com.android.org.conscrypt.net.flags.Flags.dynamicNetworkSecurityPolicy())
                    ? new NetworkSecurityPolicy.Builder(mContext).build()
                    : null;

    ///////////////////////////////////////////////////////////////////////////////////////////////
    ///////////////////////////////////// CLEARTEXT TRAFFIC ///////////////////////////////////////
    ///////////////////////////////////////////////////////////////////////////////////////////////

    @Test
    public void testGetInstance_cleartextTraffic() {
        assertFalse(mNetworkSecurityConfigPolicy.isCleartextTrafficPermitted());
        assertTrue(mNetworkSecurityConfigPolicy.isCleartextTrafficPermitted("localhost"));
        assertTrue(mNetworkSecurityConfigPolicy.isCleartextTrafficPermitted("ip6-localhost"));
        assertTrue(mNetworkSecurityConfigPolicy.isCleartextTrafficPermitted("android.com"));
        assertFalse(mNetworkSecurityConfigPolicy.isCleartextTrafficPermitted("sub.android.com"));
        assertTrue(mNetworkSecurityConfigPolicy.isCleartextTrafficPermitted("google.com"));
        assertTrue(mNetworkSecurityConfigPolicy.isCleartextTrafficPermitted("sub.google.com"));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_cleartextTraffic_inheritedPolicy() {
        NetworkSecurityPolicy inheritedPolicy =
                new NetworkSecurityPolicy.Builder(mContext, true).build();

        assertCleartextEquals(mNetworkSecurityConfigPolicy, inheritedPolicy);
        assertCleartextEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "localhost");
        assertCleartextEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "ip6-localhost");
        assertCleartextEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "android.com");
        assertCleartextEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "sub.android.com");
        assertCleartextEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "google.com");
        assertCleartextEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "sub.google.com");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_cleartextTraffic_emptyPolicy() {
        assertFalse(mEmptyPolicy.isCleartextTrafficPermitted());
        assertTrue(mEmptyPolicy.isCleartextTrafficPermitted("localhost"));
        assertTrue(mEmptyPolicy.isCleartextTrafficPermitted("ip6-localhost"));
        assertFalse(mEmptyPolicy.isCleartextTrafficPermitted("android.com"));
        assertFalse(mEmptyPolicy.isCleartextTrafficPermitted("sub.android.com"));
        assertFalse(mEmptyPolicy.isCleartextTrafficPermitted("google.com"));
        assertFalse(mEmptyPolicy.isCleartextTrafficPermitted("sub.google.com"));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_cleartextTraffic_localhostOverride() {
        NetworkSecurityPolicy localhostOverridePolicy =
                new NetworkSecurityPolicy.Builder(mContext)
                        .setLocalhostConfig(
                                new NetworkSecurityConfig.Builder(
                                                NetworkSecurityConfig.getLocalhostConfig())
                                        .setCleartextTrafficPermitted(false)
                                        .build())
                        .build();

        assertCleartextEquals(mEmptyPolicy, localhostOverridePolicy);
        assertFalse(localhostOverridePolicy.isCleartextTrafficPermitted("localhost"));
        assertFalse(localhostOverridePolicy.isCleartextTrafficPermitted("ip6-localhost"));
        assertCleartextEquals(mEmptyPolicy, localhostOverridePolicy, "android.com");
        assertCleartextEquals(mEmptyPolicy, localhostOverridePolicy, "sub.android.com");
        assertCleartextEquals(mEmptyPolicy, localhostOverridePolicy, "google.com");
        assertCleartextEquals(mEmptyPolicy, localhostOverridePolicy, "sub.google.com");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_cleartextTraffic_baseConfigOverride() {
        NetworkSecurityPolicy baseOverridePolicy =
                new NetworkSecurityPolicy.Builder(mContext)
                        .setBaseConfig(
                                new NetworkSecurityConfig.Builder(
                                                NetworkSecurityConfig.createBaseConfig(mContext))
                                        .setCleartextTrafficPermitted(true)
                                        .build())
                        .build();

        assertTrue(baseOverridePolicy.isCleartextTrafficPermitted());
        assertCleartextEquals(mEmptyPolicy, baseOverridePolicy, "localhost");
        assertCleartextEquals(mEmptyPolicy, baseOverridePolicy, "ip6-localhost");
        assertTrue(baseOverridePolicy.isCleartextTrafficPermitted("android.com"));
        assertTrue(baseOverridePolicy.isCleartextTrafficPermitted("sub.android.com"));
        assertTrue(baseOverridePolicy.isCleartextTrafficPermitted("google.com"));
        assertTrue(baseOverridePolicy.isCleartextTrafficPermitted("sub.google.com"));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_cleartextTraffic_domainOverrides() {
        NetworkSecurityPolicy domainOverridesPolicy =
                new NetworkSecurityPolicy.Builder(mContext)
                        .addDomainConfig(
                                new Domain("android.com", false),
                                new NetworkSecurityConfig.Builder()
                                        .setCleartextTrafficPermitted(true)
                                        .build())
                        .addDomainConfig(
                                new Domain("google.com", true),
                                new NetworkSecurityConfig.Builder()
                                        .setCleartextTrafficPermitted(true)
                                        .build())
                        .build();

        assertCleartextEquals(mEmptyPolicy, domainOverridesPolicy);
        assertCleartextEquals(mEmptyPolicy, domainOverridesPolicy, "localhost");
        assertCleartextEquals(mEmptyPolicy, domainOverridesPolicy, "ip6-localhost");
        assertTrue(domainOverridesPolicy.isCleartextTrafficPermitted("android.com"));
        assertCleartextEquals(mEmptyPolicy, domainOverridesPolicy, "sub.android.com");
        assertTrue(domainOverridesPolicy.isCleartextTrafficPermitted("google.com"));
        assertTrue(domainOverridesPolicy.isCleartextTrafficPermitted("sub.google.com"));
    }

    ///////////////////////////////////////////////////////////////////////////////////////////////
    ////////////////////////////////// CERTIFICATE TRANSPARENCY ///////////////////////////////////
    ///////////////////////////////////////////////////////////////////////////////////////////////

    @Test
    public void testGetInstance_certificateTransparency() {
        assertTrue(
                mNetworkSecurityConfigPolicy.isCertificateTransparencyVerificationRequired(
                        "base.com"));
        assertFalse(
                mNetworkSecurityConfigPolicy.isCertificateTransparencyVerificationRequired(
                        "localhost"));
        assertFalse(
                mNetworkSecurityConfigPolicy.isCertificateTransparencyVerificationRequired(
                        "ip6-localhost"));
        assertFalse(
                mNetworkSecurityConfigPolicy.isCertificateTransparencyVerificationRequired(
                        "android.com"));
        assertTrue(
                mNetworkSecurityConfigPolicy.isCertificateTransparencyVerificationRequired(
                        "sub.android.com"));
        assertFalse(
                mNetworkSecurityConfigPolicy.isCertificateTransparencyVerificationRequired(
                        "google.com"));
        assertFalse(
                mNetworkSecurityConfigPolicy.isCertificateTransparencyVerificationRequired(
                        "sub.google.com"));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_certificateTransparency_inheritedPolicy() {
        NetworkSecurityPolicy inheritedPolicy =
                new NetworkSecurityPolicy.Builder(mContext, true).build();

        assertCTEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "base.com");
        assertCTEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "localhost");
        assertCTEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "ip6-localhost");
        assertCTEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "android.com");
        assertCTEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "sub.android.com");
        assertCTEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "google.com");
        assertCTEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "sub.google.com");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_certificateTransparency_emptyPolicy() {
        assertTrue(mEmptyPolicy.isCertificateTransparencyVerificationRequired("base.com"));
        assertFalse(mEmptyPolicy.isCertificateTransparencyVerificationRequired("localhost"));
        assertFalse(mEmptyPolicy.isCertificateTransparencyVerificationRequired("ip6-localhost"));
        assertTrue(mEmptyPolicy.isCertificateTransparencyVerificationRequired("android.com"));
        assertTrue(mEmptyPolicy.isCertificateTransparencyVerificationRequired("sub.android.com"));
        assertTrue(mEmptyPolicy.isCertificateTransparencyVerificationRequired("google.com"));
        assertTrue(mEmptyPolicy.isCertificateTransparencyVerificationRequired("sub.google.com"));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_certificateTransparency_localhostOverride() {
        NetworkSecurityPolicy localhostOverridePolicy =
                new NetworkSecurityPolicy.Builder(mContext)
                        .setLocalhostConfig(
                                new NetworkSecurityConfig.Builder(
                                                NetworkSecurityConfig.getLocalhostConfig())
                                        .setCertificateTransparencyVerificationRequired(true)
                                        .build())
                        .build();

        assertCTEquals(mEmptyPolicy, localhostOverridePolicy, "base.com");
        assertTrue(
                localhostOverridePolicy.isCertificateTransparencyVerificationRequired("localhost"));
        assertTrue(
                localhostOverridePolicy.isCertificateTransparencyVerificationRequired(
                        "ip6-localhost"));
        assertCTEquals(mEmptyPolicy, localhostOverridePolicy, "android.com");
        assertCTEquals(mEmptyPolicy, localhostOverridePolicy, "sub.android.com");
        assertCTEquals(mEmptyPolicy, localhostOverridePolicy, "google.com");
        assertCTEquals(mEmptyPolicy, localhostOverridePolicy, "sub.google.com");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_certificateTransparency_baseConfigOverride() {
        NetworkSecurityPolicy baseOverridePolicy =
                new NetworkSecurityPolicy.Builder(mContext)
                        .setBaseConfig(
                                new NetworkSecurityConfig.Builder(
                                                NetworkSecurityConfig.createBaseConfig(mContext))
                                        .setCertificateTransparencyVerificationRequired(false)
                                        .build())
                        .build();

        assertFalse(baseOverridePolicy.isCertificateTransparencyVerificationRequired("base.com"));
        assertCTEquals(mEmptyPolicy, baseOverridePolicy, "localhost");
        assertCTEquals(mEmptyPolicy, baseOverridePolicy, "ip6-localhost");
        assertFalse(
                baseOverridePolicy.isCertificateTransparencyVerificationRequired("android.com"));
        assertFalse(
                baseOverridePolicy.isCertificateTransparencyVerificationRequired(
                        "sub.android.com"));
        assertFalse(baseOverridePolicy.isCertificateTransparencyVerificationRequired("google.com"));
        assertFalse(
                baseOverridePolicy.isCertificateTransparencyVerificationRequired("sub.google.com"));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_certificateTransparency_domainOverrides() {
        NetworkSecurityPolicy domainOverridesPolicy =
                new NetworkSecurityPolicy.Builder(mContext)
                        .addDomainConfig(
                                new Domain("android.com", false),
                                new NetworkSecurityConfig.Builder()
                                        .setCertificateTransparencyVerificationRequired(false)
                                        .build())
                        .addDomainConfig(
                                new Domain("google.com", true),
                                new NetworkSecurityConfig.Builder()
                                        .setCertificateTransparencyVerificationRequired(false)
                                        .build())
                        .build();

        assertCTEquals(mEmptyPolicy, domainOverridesPolicy, "base.com");
        assertCTEquals(mEmptyPolicy, domainOverridesPolicy, "localhost");
        assertCTEquals(mEmptyPolicy, domainOverridesPolicy, "ip6-localhost");
        assertFalse(
                domainOverridesPolicy.isCertificateTransparencyVerificationRequired("android.com"));
        assertCTEquals(mEmptyPolicy, domainOverridesPolicy, "sub.android.com");
        assertFalse(
                domainOverridesPolicy.isCertificateTransparencyVerificationRequired("google.com"));
        assertFalse(
                domainOverridesPolicy.isCertificateTransparencyVerificationRequired(
                        "sub.google.com"));
    }

    ///////////////////////////////////////////////////////////////////////////////////////////////
    ///////////////////////////////////////////// ECH /////////////////////////////////////////////
    ///////////////////////////////////////////////////////////////////////////////////////////////

    @Test
    // TODO(b/450001346): Update test when the default ECH mode changes.
    public void testGetInstance_domainEncryption() {
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mNetworkSecurityConfigPolicy.getDomainEncryptionMode("base.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mNetworkSecurityConfigPolicy.getDomainEncryptionMode("localhost"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mNetworkSecurityConfigPolicy.getDomainEncryptionMode("ip6-localhost"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                mNetworkSecurityConfigPolicy.getDomainEncryptionMode("android.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mNetworkSecurityConfigPolicy.getDomainEncryptionMode("sub.android.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                mNetworkSecurityConfigPolicy.getDomainEncryptionMode("google.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                mNetworkSecurityConfigPolicy.getDomainEncryptionMode("sub.google.com"));
    }

    @Test
    // TODO(b/450001346): Update test when the default ECH mode changes.
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    public void testBuilder_domainEncryption_inheritedPolicy() {
        NetworkSecurityPolicy inheritedPolicy =
                new NetworkSecurityPolicy.Builder(mContext, true).build();

        assertECHEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "base.com");
        assertECHEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "localhost");
        assertECHEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "ip6-localhost");
        assertECHEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "android.com");
        assertECHEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "sub.android.com");
        assertECHEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "google.com");
        assertECHEquals(mNetworkSecurityConfigPolicy, inheritedPolicy, "sub.google.com");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    // TODO(b/450001346): Update test when the default ECH mode changes.
    public void testBuilder_domainEncryption_emptyPolicy() {
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mEmptyPolicy.getDomainEncryptionMode("base.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mEmptyPolicy.getDomainEncryptionMode("localhost"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mEmptyPolicy.getDomainEncryptionMode("ip6-localhost"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mEmptyPolicy.getDomainEncryptionMode("android.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mEmptyPolicy.getDomainEncryptionMode("sub.android.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mEmptyPolicy.getDomainEncryptionMode("google.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC,
                mEmptyPolicy.getDomainEncryptionMode("sub.google.com"));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    // TODO(b/450001346): Update test when the default ECH mode changes.
    public void testBuilder_domainEncryption_localhostOverride() {
        NetworkSecurityPolicy localhostOverridePolicy =
                new NetworkSecurityPolicy.Builder(mContext)
                        .setLocalhostConfig(
                                new NetworkSecurityConfig.Builder(
                                                NetworkSecurityConfig.getLocalhostConfig())
                                        .setDomainEncryptionMode(
                                                NetworkSecurityPolicy
                                                        .DOMAIN_ENCRYPTION_MODE_DISABLED)
                                        .build())
                        .build();

        assertECHEquals(mEmptyPolicy, localhostOverridePolicy, "base.com");
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                localhostOverridePolicy.getDomainEncryptionMode("localhost"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                localhostOverridePolicy.getDomainEncryptionMode("ip6-localhost"));
        assertECHEquals(mEmptyPolicy, localhostOverridePolicy, "android.com");
        assertECHEquals(mEmptyPolicy, localhostOverridePolicy, "sub.android.com");
        assertECHEquals(mEmptyPolicy, localhostOverridePolicy, "google.com");
        assertECHEquals(mEmptyPolicy, localhostOverridePolicy, "sub.google.com");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    // TODO(b/450001346): Update test when the default ECH mode changes.
    public void testBuilder_domainEncryption_baseConfigOverride() {
        NetworkSecurityPolicy baseOverridePolicy =
                new NetworkSecurityPolicy.Builder(mContext)
                        .setBaseConfig(
                                new NetworkSecurityConfig.Builder(
                                                NetworkSecurityConfig.createBaseConfig(mContext))
                                        .setDomainEncryptionMode(
                                                NetworkSecurityPolicy
                                                        .DOMAIN_ENCRYPTION_MODE_DISABLED)
                                        .build())
                        .build();

        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                baseOverridePolicy.getDomainEncryptionMode("base.com"));
        assertECHEquals(mEmptyPolicy, baseOverridePolicy, "localhost");
        assertECHEquals(mEmptyPolicy, baseOverridePolicy, "ip6-localhost");
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                baseOverridePolicy.getDomainEncryptionMode("android.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                baseOverridePolicy.getDomainEncryptionMode("sub.android.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                baseOverridePolicy.getDomainEncryptionMode("google.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                baseOverridePolicy.getDomainEncryptionMode("sub.google.com"));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_DYNAMIC_NETWORK_SECURITY_POLICY)
    // TODO(b/450001346): Update test when the default ECH mode changes.
    public void testBuilder_domainEncryption_domainOverrides() {
        NetworkSecurityPolicy domainOverridesPolicy =
                new NetworkSecurityPolicy.Builder(mContext)
                        .addDomainConfig(
                                new Domain("android.com", false),
                                new NetworkSecurityConfig.Builder()
                                        .setDomainEncryptionMode(
                                                NetworkSecurityPolicy
                                                        .DOMAIN_ENCRYPTION_MODE_DISABLED)
                                        .build())
                        .addDomainConfig(
                                new Domain("google.com", true),
                                new NetworkSecurityConfig.Builder()
                                        .setDomainEncryptionMode(
                                                NetworkSecurityPolicy
                                                        .DOMAIN_ENCRYPTION_MODE_DISABLED)
                                        .build())
                        .build();

        assertECHEquals(mEmptyPolicy, domainOverridesPolicy, "base.com");
        assertECHEquals(mEmptyPolicy, domainOverridesPolicy, "localhost");
        assertECHEquals(mEmptyPolicy, domainOverridesPolicy, "ip6-localhost");
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                domainOverridesPolicy.getDomainEncryptionMode("android.com"));
        assertECHEquals(mEmptyPolicy, domainOverridesPolicy, "sub.android.com");
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                domainOverridesPolicy.getDomainEncryptionMode("google.com"));
        assertEquals(
                NetworkSecurityPolicy.DOMAIN_ENCRYPTION_MODE_DISABLED,
                domainOverridesPolicy.getDomainEncryptionMode("sub.google.com"));
    }

    private static void assertCleartextEquals(
            NetworkSecurityPolicy expected, NetworkSecurityPolicy actual) {
        Assert.assertEquals(
                "Cleartext traffic does not match.",
                expected.isCleartextTrafficPermitted(),
                actual.isCleartextTrafficPermitted());
    }

    private static void assertCleartextEquals(
            NetworkSecurityPolicy expected, NetworkSecurityPolicy actual, String domain) {
        Assert.assertEquals(
                "Cleartext traffic for " + domain + " does not match.",
                expected.isCleartextTrafficPermitted(domain),
                actual.isCleartextTrafficPermitted(domain));
    }

    private static void assertCTEquals(
            NetworkSecurityPolicy expected, NetworkSecurityPolicy actual, String domain) {
        Assert.assertEquals(
                "Certificate Transparency for " + domain + " does not match.",
                expected.isCertificateTransparencyVerificationRequired(domain),
                actual.isCertificateTransparencyVerificationRequired(domain));
    }

    private static void assertECHEquals(
            NetworkSecurityPolicy expected, NetworkSecurityPolicy actual, String domain) {
        Assert.assertEquals(
                "Domain Encryption for " + domain + " does not match.",
                expected.getDomainEncryptionMode(domain),
                actual.getDomainEncryptionMode(domain));
    }
}
