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
import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpcOnly;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.security.AttestedKeyPair;
import android.security.KeyChain;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.android.bedstead.enterprise.annotations.CanSetPolicyTest;
import com.android.bedstead.enterprise.policies.KeyManagement;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.harrier.annotations.StringTestParameter;
import com.android.bedstead.nene.TestApis;
import com.android.compatibility.common.util.FakeKeys;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.runner.RunWith;

import java.io.InputStream;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.List;

/** Test that a DPC can generate key pairs via DevicePolicyManager.generateKeyPair() API. */
@RunWith(BedsteadJUnit4.class)
public final class GenerateKeyPairTest {
    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private static final Context sContext = TestApis.context().instrumentedContext();

    private static final String RSA = "RSA";
    private static final String EC = "EC";
    private static final String SHA256_WITH_RSA = "SHA256withRSA";
    private static final String SHA256_WITH_ECDSA = "SHA256withECDSA";

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    public void generateKeyPair_canSignData(
            @StringTestParameter({RSA, EC}) String algorithm,
            @StringTestParameter({"StrongBox", "NotStrongBox"}) String useStrongBoxStr)
            throws Exception {
        boolean useStrongBox = "StrongBox".equals(useStrongBoxStr);
        if (useStrongBox) {
            assumeTrue("Device declares no StrongBox support", hasStrongBox());
        }
        final String alias = "com.android.test.generated-keypair-1";

        try {
            KeyGenParameterSpec spec =
                    RSA.equals(algorithm)
                            ? buildRsaKeySpec(alias, useStrongBox)
                            : buildEcKeySpec(alias, useStrongBox);

            AttestedKeyPair generated =
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .generateKeyPair(dpc(sDeviceState).componentName(), algorithm, spec, 0);

            assertThat(generated).isNotNull();

            byte[] data = "hello".getBytes();
            String signatureAlgorithm = RSA.equals(algorithm) ? SHA256_WITH_RSA : SHA256_WITH_ECDSA;
            byte[] signature = dpc(sDeviceState).signData(alias, signatureAlgorithm, data);

            verifySignature(
                    signatureAlgorithm, generated.getKeyPair().getPublic(), data, signature);
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .removeKeyPair(dpc(sDeviceState).componentName(), alias);
        }
    }

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    public void setKeyPairCertificate_canSetCert() throws Exception {
        final String alias = "com.android.test.set-ec-1";
        try {
            KeyGenParameterSpec spec = buildEcKeySpec(alias, false);
            AttestedKeyPair generated =
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .generateKeyPair(dpc(sDeviceState).componentName(), EC, spec, 0);
            assertThat(generated).isNotNull();

            Certificate cert =
                    TestApis.certificates().generateCertificate(FakeKeys.FAKE_RSA_1.caCertificate);

            List<Certificate> certs = new java.util.ArrayList<>();
            certs.add(cert);

            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setKeyPairCertificate(
                            dpc(sDeviceState).componentName(),
                            alias,
                            certs,
                            /* isUserSelectable */ true);

            // When run as CERT_INSTALL delegates, the delegate itself cannot grant keypair access.
            // So we need to ask the DPC (via dpcOnly()) to grant keypair access instead.
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            alias,
                            sContext.getPackageName());

            Certificate[] fetchedCerts = KeyChain.getCertificateChain(sContext, alias);
            assertThat(fetchedCerts.length).isEqualTo(certs.size());
            assertThat(fetchedCerts[0].getEncoded()).isEqualTo(certs.get(0).getEncoded());
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .removeKeyPair(dpc(sDeviceState).componentName(), alias);
        }
    }

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    public void setKeyPairCertificate_canSetCertChain() throws Exception {
        final String alias = "com.android.test.set-ec-2";
        try {
            KeyGenParameterSpec spec = buildEcKeySpec(alias, false);
            AttestedKeyPair generated =
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .generateKeyPair(dpc(sDeviceState).componentName(), EC, spec, 0);
            assertThat(generated).isNotNull();

            List<Certificate> chain = loadCertificateChain("user-cert-chain.crt");
            assertThat(chain).isNotEmpty();

            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setKeyPairCertificate(
                            dpc(sDeviceState).componentName(),
                            alias,
                            chain,
                            /* isUserSelectable */ true);

            // When run as CERT_INSTALL delegates, the delegate itself cannot grant keypair access.
            // So we need to ask the DPC (via dpcOnly()) to grant keypair access instead.
            dpcOnly(sDeviceState)
                    .devicePolicyManager()
                    .grantKeyPairToApp(
                            dpcOnly(sDeviceState).componentName(),
                            alias,
                            sContext.getPackageName());

            Certificate[] fetchedCerts = KeyChain.getCertificateChain(sContext, alias);
            assertThat(fetchedCerts.length).isEqualTo(chain.size());
            for (int i = 0; i < chain.size(); i++) {
                assertThat(fetchedCerts[i].getEncoded()).isEqualTo(chain.get(i).getEncoded());
            }
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .removeKeyPair(dpc(sDeviceState).componentName(), alias);
        }
    }

    private static List<Certificate> loadCertificateChain(String assetName) throws Exception {
        CertificateFactory certFactory = CertificateFactory.getInstance("X.509");
        try (InputStream is = sContext.getAssets().open(assetName)) {
            java.util.Collection<? extends Certificate> certs =
                    certFactory.generateCertificates(is);
            return new java.util.ArrayList<>(certs);
        }
    }

    private static KeyGenParameterSpec buildRsaKeySpec(String alias, boolean useStrongBox) {
        return new KeyGenParameterSpec.Builder(
                        alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(
                        KeyProperties.SIGNATURE_PADDING_RSA_PSS,
                        KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setIsStrongBoxBacked(useStrongBox)
                .build();
    }

    private static KeyGenParameterSpec buildEcKeySpec(String alias, boolean useStrongBox) {
        return new KeyGenParameterSpec.Builder(
                        alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setIsStrongBoxBacked(useStrongBox)
                .build();
    }

    private static boolean hasStrongBox() {
        return sContext.getPackageManager()
                .hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE);
    }

    private static void verifySignature(
            String algoIdentifier, PublicKey publicKey, byte[] data, byte[] signature)
            throws Exception {
        Signature verify = Signature.getInstance(algoIdentifier);
        verify.initVerify(publicKey);
        verify.update(data);
        assertThat(verify.verify(signature)).isTrue();
    }
}
