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

import static android.app.admin.DevicePolicyManager.ID_TYPE_BASE_INFO;
import static android.app.admin.DevicePolicyManager.ID_TYPE_IMEI;
import static android.app.admin.DevicePolicyManager.ID_TYPE_INDIVIDUAL_ATTESTATION;
import static android.app.admin.DevicePolicyManager.ID_TYPE_MEID;
import static android.app.admin.DevicePolicyManager.ID_TYPE_SERIAL;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;
import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpcOnly;
import static com.android.bedstead.permissions.CommonPermissions.READ_PRIVILEGED_PHONE_STATE;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.keystore.cts.Attestation;
import android.keystore.cts.AuthorizationList;
import android.keystore.cts.KeyGenerationUtils;
import android.os.Build;
import android.security.AttestedKeyPair;
import android.security.KeyChain;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.telephony.TelephonyManager;

import com.android.bedstead.enterprise.annotations.CanSetPolicyTest;
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest;
import com.android.bedstead.enterprise.policies.KeyManagement;
import com.android.bedstead.enterprise.policies.KeyManagementWithDeviceIdAttestation;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.IntTestParameter;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.harrier.annotations.StringTestParameter;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.devicepolicy.DeviceOwner;
import com.android.bedstead.nene.devicepolicy.DeviceOwnerType;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.compatibility.common.util.FakeKeys;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.runner.RunWith;

import java.io.InputStream;
import java.security.KeyPair;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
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
                            ? buildRsaKeySpec(alias, useStrongBox, null)
                            : buildEcKeySpec(alias, useStrongBox, null);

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
            KeyGenParameterSpec spec = buildEcKeySpec(alias, false, null);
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
            KeyGenParameterSpec spec = buildEcKeySpec(alias, false, null);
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

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    public void generateKeyPair_withKeyAttestation_success(
            @StringTestParameter({RSA, EC}) String algorithm,
            @StringTestParameter({"StrongBox", "NotStrongBox"}) String useStrongBoxStr,
            @IntTestParameter({0, ID_TYPE_BASE_INFO}) int deviceIdAttestationFlags)
            throws Exception {
        boolean useStrongBox = "StrongBox".equals(useStrongBoxStr);
        if (useStrongBox) {
            assumeTrue("Device declares no StrongBox support", hasStrongBox());
        }
        if (deviceIdAttestationFlags != 0) {
            assumeTrue(
                    "Device does not support Device ID attestation",
                    dpc(sDeviceState).devicePolicyManager().isDeviceIdAttestationSupported());
        }
        final String alias = "com.android.test.attested-key-1";
        byte[] attestationChallenge = new byte[] {0x01, 0x02, 0x03};

        KeyGenParameterSpec spec =
                RSA.equals(algorithm)
                        ? buildRsaKeySpec(alias, useStrongBox, attestationChallenge)
                        : buildEcKeySpec(alias, useStrongBox, attestationChallenge);

        try {
            AttestedKeyPair generated = null;
            try {
                generated =
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .generateKeyPair(
                                        dpc(sDeviceState).componentName(),
                                        algorithm,
                                        spec,
                                        deviceIdAttestationFlags);
            } catch (UnsupportedOperationException e) {
                assumeNoException("Device does not support Device ID attestation", e);
            }

            assertThat(generated).isNotNull();
            final KeyPair keyPair = generated.getKeyPair();
            String signatureAlgorithm = RSA.equals(algorithm) ? SHA256_WITH_RSA : SHA256_WITH_ECDSA;
            verifySignature(
                    signatureAlgorithm,
                    keyPair.getPublic(),
                    "hello".getBytes(),
                    dpc(sDeviceState).signData(alias, signatureAlgorithm, "hello".getBytes()));

            List<Certificate> attestation = generated.getAttestationRecord();
            validateAttestationRecord(attestation, attestationChallenge);
            validateSignatureChain(attestation, keyPair.getPublic());
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .removeKeyPair(dpc(sDeviceState).componentName(), alias);
        }
    }

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagementWithDeviceIdAttestation.class)
    @EnsureHasPermission({READ_PRIVILEGED_PHONE_STATE})
    public void generateKeyPair_withDeviceIdAttestation_success(
            @StringTestParameter({RSA, EC}) String algorithm,
            @StringTestParameter({"StrongBox", "NotStrongBox"}) String useStrongBoxStr,
            @IntTestParameter({ID_TYPE_SERIAL, ID_TYPE_IMEI, ID_TYPE_MEID})
                    int deviceIdAttestationFlags)
            throws Exception {
        assumeFalse(
                "Skip test on pre-production devices", KeyGenerationUtils.isPreProductionDevice());
        boolean useStrongBox = "StrongBox".equals(useStrongBoxStr);
        if (useStrongBox) {
            assumeTrue("Device declares no StrongBox support", hasStrongBox());
        }
        assumeTrue(
                "Device declarations no Device ID attestation support",
                dpc(sDeviceState).devicePolicyManager().isDeviceIdAttestationSupported());

        TelephonyManager telephonyService = sContext.getSystemService(TelephonyManager.class);
        String imei = telephonyService != null ? telephonyService.getImei(0) : null;
        String meid = telephonyService != null ? telephonyService.getMeid(0) : null;

        if ((deviceIdAttestationFlags & ID_TYPE_IMEI) != 0) {
            assumeTrue("Device must have IMEI to test IMEI attestation", imei != null);
        }
        if ((deviceIdAttestationFlags & ID_TYPE_MEID) != 0) {
            assumeTrue("Device must have MEID to test MEID attestation", meid != null);
        }

        final String alias = "com.android.test.attested-key-1";
        byte[] attestationChallenge = new byte[] {0x01, 0x02, 0x03};

        KeyGenParameterSpec spec =
                RSA.equals(algorithm)
                        ? buildRsaKeySpec(alias, useStrongBox, attestationChallenge)
                        : buildEcKeySpec(alias, useStrongBox, attestationChallenge);

        try {
            AttestedKeyPair generated =
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .generateKeyPair(
                                    dpc(sDeviceState).componentName(),
                                    algorithm,
                                    spec,
                                    deviceIdAttestationFlags);

            assertThat(generated).isNotNull();
            final KeyPair keyPair = generated.getKeyPair();
            String signatureAlgorithm = RSA.equals(algorithm) ? SHA256_WITH_RSA : SHA256_WITH_ECDSA;
            verifySignature(
                    signatureAlgorithm,
                    keyPair.getPublic(),
                    "hello".getBytes(),
                    dpc(sDeviceState).signData(alias, signatureAlgorithm, "hello".getBytes()));

            List<Certificate> attestation = generated.getAttestationRecord();
            validateAttestationRecord(attestation, attestationChallenge);
            validateSignatureChain(attestation, keyPair.getPublic());

            String expectedSerial = null;
            if ((deviceIdAttestationFlags & ID_TYPE_SERIAL) != 0) {
                expectedSerial = Build.getSerial();
            }
            String expectedImei = null;
            if ((deviceIdAttestationFlags & ID_TYPE_IMEI) != 0) {
                expectedImei = imei;
            }
            String expectedMeid = null;
            if ((deviceIdAttestationFlags & ID_TYPE_MEID) != 0) {
                expectedMeid = meid;
            }
            validateDeviceIdAttestationData(
                    attestation.get(0), expectedSerial, expectedImei, expectedMeid);
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .removeKeyPair(dpc(sDeviceState).componentName(), alias);
        }
    }

    @Postsubmit(reason = "new test")
    @CannotSetPolicyTest(policy = KeyManagementWithDeviceIdAttestation.class)
    public void generateKeyPair_deviceIdAttestation_cannotSetPolicy_throwsException(
            @StringTestParameter({RSA, EC}) String algorithm,
            @StringTestParameter({"StrongBox", "NotStrongBox"}) String useStrongBoxStr,
            @IntTestParameter({ID_TYPE_SERIAL, ID_TYPE_IMEI, ID_TYPE_MEID})
                    int deviceIdAttestationFlags)
            throws Exception {
        assumeFalse(
                "Skip test on pre-production devices", KeyGenerationUtils.isPreProductionDevice());
        boolean useStrongBox = "StrongBox".equals(useStrongBoxStr);
        if (useStrongBox) {
            assumeTrue("Device declares no StrongBox support", hasStrongBox());
        }

        // Financed DO should probably not have access to device id attestation but it's
        // currently partially allowed: generateKeyPair() works but removeKeyPair() does
        // not. Hence we can't codify this in KeyManagementWithDeviceIdAttestation, instead
        // skip the test here manually.
        DeviceOwner deviceOwner = TestApis.devicePolicy().getDeviceOwner();
        if (deviceOwner != null) {
            assumeFalse(
                    "Exclude Financed Device Owner",
                    deviceOwner.getType() == DeviceOwnerType.FINANCED);
        }

        assumeTrue(
                "Device does not support Device ID attestation",
                dpc(sDeviceState).devicePolicyManager().isDeviceIdAttestationSupported());

        final String alias = "com.android.test.attested-key-1";
        byte[] attestationChallenge = new byte[] {0x01, 0x02, 0x03};
        KeyGenParameterSpec spec =
                RSA.equals(algorithm)
                        ? buildRsaKeySpec(alias, useStrongBox, attestationChallenge)
                        : buildEcKeySpec(alias, useStrongBox, attestationChallenge);

        assertThrows(
                SecurityException.class,
                () ->
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .generateKeyPair(
                                        dpc(sDeviceState).componentName(),
                                        algorithm,
                                        spec,
                                        deviceIdAttestationFlags));
    }

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagement.class)
    public void generateKeyPair_deviceIdAttestationNotSupported_throwsException(
            @StringTestParameter({RSA, EC}) String algorithm,
            @StringTestParameter({"StrongBox", "NotStrongBox"}) String useStrongBoxStr,
            @IntTestParameter({ID_TYPE_BASE_INFO, ID_TYPE_SERIAL, ID_TYPE_IMEI, ID_TYPE_MEID})
                    int deviceIdAttestationFlags)
            throws Exception {
        boolean useStrongBox = "StrongBox".equals(useStrongBoxStr);
        if (useStrongBox) {
            assumeTrue("Device declares no StrongBox support", hasStrongBox());
        }

        assumeFalse(
                "Device declarations Device ID attestation is supported",
                dpc(sDeviceState).devicePolicyManager().isDeviceIdAttestationSupported());

        final String alias = "com.android.test.attested-key-1";
        byte[] attestationChallenge = new byte[] {0x01, 0x02, 0x03};
        KeyGenParameterSpec spec =
                RSA.equals(algorithm)
                        ? buildRsaKeySpec(alias, useStrongBox, attestationChallenge)
                        : buildEcKeySpec(alias, useStrongBox, attestationChallenge);

        assertThrows(
                UnsupportedOperationException.class,
                () -> {
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .generateKeyPair(
                                    dpc(sDeviceState).componentName(),
                                    algorithm,
                                    spec,
                                    deviceIdAttestationFlags);
                });
    }

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagementWithDeviceIdAttestation.class)
    public void generateKeyPair_uniqueDeviceAttestation_differentCerts() throws Exception {
        assumeFalse(
                "Skip test on pre-production devices", KeyGenerationUtils.isPreProductionDevice());
        assumeTrue("Device declares no StrongBox support", hasStrongBox());
        assumeTrue(
                "Device does not support unique device attestation",
                dpc(sDeviceState).devicePolicyManager().isUniqueDeviceAttestationSupported());

        final String noIdAlias = "com.android.test.key_attested";
        final String devUniqueAlias = "com.android.test.individual_dev_attested";
        byte[] attestationChallenge = new byte[] {0x01, 0x02, 0x03};

        try {
            KeyGenParameterSpec specKeyAttOnly =
                    new KeyGenParameterSpec.Builder(
                                    noIdAlias,
                                    KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                            .setDigests(KeyProperties.DIGEST_SHA256)
                            .setAttestationChallenge(attestationChallenge)
                            .setIsStrongBoxBacked(true)
                            .build();

            AttestedKeyPair attestedKeyPair =
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .generateKeyPair(
                                    dpc(sDeviceState).componentName(),
                                    KeyProperties.KEY_ALGORITHM_EC,
                                    specKeyAttOnly,
                                    0);

            assertThat(attestedKeyPair).isNotNull();

            KeyGenParameterSpec specIndividualAtt =
                    new KeyGenParameterSpec.Builder(
                                    devUniqueAlias,
                                    KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                            .setDigests(KeyProperties.DIGEST_SHA256)
                            .setAttestationChallenge(attestationChallenge)
                            .setIsStrongBoxBacked(true)
                            .build();

            AttestedKeyPair individuallyAttestedPair =
                    dpc(sDeviceState)
                            .devicePolicyManager()
                            .generateKeyPair(
                                    dpc(sDeviceState).componentName(),
                                    KeyProperties.KEY_ALGORITHM_EC,
                                    specIndividualAtt,
                                    ID_TYPE_INDIVIDUAL_ATTESTATION);

            assertThat(individuallyAttestedPair).isNotNull();

            X509Certificate keyAttestationIntermediate =
                    (X509Certificate) attestedKeyPair.getAttestationRecord().get(1);
            X509Certificate devUniqueAttestationIntermediate =
                    (X509Certificate) individuallyAttestedPair.getAttestationRecord().get(1);

            assertThat(devUniqueAttestationIntermediate.getEncoded())
                    .isNotEqualTo(keyAttestationIntermediate.getEncoded());
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .removeKeyPair(dpc(sDeviceState).componentName(), noIdAlias);
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .removeKeyPair(dpc(sDeviceState).componentName(), devUniqueAlias);
        }
    }

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = KeyManagementWithDeviceIdAttestation.class)
    public void generateKeyPair_uniqueDeviceAttestation_unsupported_throwsException()
            throws Exception {
        assumeFalse(
                "Skip test on pre-production devices", KeyGenerationUtils.isPreProductionDevice());
        assumeTrue("Device declares no StrongBox support", hasStrongBox());
        assumeFalse(
                "Device supports unique device attestation",
                dpc(sDeviceState).devicePolicyManager().isUniqueDeviceAttestationSupported());

        final String someAlias = "com.android.test.should_not_exist";
        byte[] attestationChallenge = new byte[] {0x01, 0x02, 0x03};

        try {
            KeyGenParameterSpec specIndividualAtt =
                    new KeyGenParameterSpec.Builder(
                                    someAlias,
                                    KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                            .setDigests(KeyProperties.DIGEST_SHA256)
                            .setAttestationChallenge(attestationChallenge)
                            .setIsStrongBoxBacked(true)
                            .build();

            assertThrows(
                    UnsupportedOperationException.class,
                    () -> {
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .generateKeyPair(
                                        dpc(sDeviceState).componentName(),
                                        KeyProperties.KEY_ALGORITHM_EC,
                                        specIndividualAtt,
                                        ID_TYPE_INDIVIDUAL_ATTESTATION);
                    });
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .removeKeyPair(dpc(sDeviceState).componentName(), someAlias);
        }
    }

    private static void validateAttestationRecord(
            List<Certificate> attestation, byte[] providedChallenge)
            throws java.security.cert.CertificateParsingException {
        assertThat(attestation).isNotNull();
        assertThat(attestation.size()).isGreaterThan(1);
        X509Certificate leaf = (X509Certificate) attestation.get(0);
        Attestation attestationRecord = Attestation.loadFromCertificate(leaf);
        assertThat(attestationRecord.getAttestationChallenge()).isEqualTo(providedChallenge);
    }

    private static boolean isPropertyEmptyOrUnknown(String property) {
        return property == null || property.isEmpty() || property.equalsIgnoreCase("unknown");
    }

    private static void validateDeviceIdAttestationData(
            Certificate leaf, String expectedSerial, String expectedImei, String expectedMeid)
            throws java.security.cert.CertificateParsingException {
        Attestation attestationRecord = Attestation.loadFromCertificate((X509Certificate) leaf);
        AuthorizationList hardwareAttestation = attestationRecord.getHardwareEnforced();
        assertThat(hardwareAttestation).isNotNull();
        final String platformReportedBrand =
                isPropertyEmptyOrUnknown(Build.BRAND_FOR_ATTESTATION)
                        ? Build.BRAND
                        : Build.BRAND_FOR_ATTESTATION;
        assertThat(hardwareAttestation.getBrand()).isEqualTo(platformReportedBrand);
        final String platformReportedDevice =
                isPropertyEmptyOrUnknown(Build.DEVICE_FOR_ATTESTATION)
                        ? Build.DEVICE
                        : Build.DEVICE_FOR_ATTESTATION;
        assertThat(hardwareAttestation.getDevice()).isEqualTo(platformReportedDevice);
        final String platformReportedProduct =
                isPropertyEmptyOrUnknown(Build.PRODUCT_FOR_ATTESTATION)
                        ? Build.PRODUCT
                        : Build.PRODUCT_FOR_ATTESTATION;
        assertThat(hardwareAttestation.getProduct()).isEqualTo(platformReportedProduct);
        final String platformReportedManufacturer =
                isPropertyEmptyOrUnknown(Build.MANUFACTURER_FOR_ATTESTATION)
                        ? Build.MANUFACTURER
                        : Build.MANUFACTURER_FOR_ATTESTATION;
        assertThat(hardwareAttestation.getManufacturer()).isEqualTo(platformReportedManufacturer);
        final String platformReportedModel =
                isPropertyEmptyOrUnknown(Build.MODEL_FOR_ATTESTATION)
                        ? Build.MODEL
                        : Build.MODEL_FOR_ATTESTATION;
        assertThat(hardwareAttestation.getModel()).isEqualTo(platformReportedModel);
        assertThat(hardwareAttestation.getSerialNumber()).isEqualTo(expectedSerial);
        assertThat(hardwareAttestation.getImei()).isEqualTo(expectedImei);
        assertThat(hardwareAttestation.getMeid()).isEqualTo(expectedMeid);
    }

    private static void validateSignatureChain(List<Certificate> chain, PublicKey leafKey)
            throws java.security.GeneralSecurityException {
        X509Certificate leaf = (X509Certificate) chain.get(0);
        PublicKey keyFromCert = leaf.getPublicKey();
        assertThat(keyFromCert.getEncoded()).isEqualTo(leafKey.getEncoded());
        for (int i = 1; i < chain.size(); i++) {
            X509Certificate intermediate = (X509Certificate) chain.get(i);
            PublicKey intermediateKey = intermediate.getPublicKey();
            leaf.verify(intermediateKey);
            leaf = intermediate;
        }
        PublicKey rootKey = leaf.getPublicKey();
        leaf.verify(rootKey);
    }

    private static List<Certificate> loadCertificateChain(String assetName) throws Exception {
        CertificateFactory certFactory = CertificateFactory.getInstance("X.509");
        try (InputStream is = sContext.getAssets().open(assetName)) {
            java.util.Collection<? extends Certificate> certs =
                    certFactory.generateCertificates(is);
            return new java.util.ArrayList<>(certs);
        }
    }

    private static KeyGenParameterSpec buildRsaKeySpec(
            String alias, boolean useStrongBox, byte[] attestationChallenge) {
        KeyGenParameterSpec.Builder builder =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setKeySize(2048)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setSignaturePaddings(
                                KeyProperties.SIGNATURE_PADDING_RSA_PSS,
                                KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .setIsStrongBoxBacked(useStrongBox);
        if (attestationChallenge != null) {
            builder.setAttestationChallenge(attestationChallenge);
        }
        return builder.build();
    }

    private static KeyGenParameterSpec buildEcKeySpec(
            String alias, boolean useStrongBox, byte[] attestationChallenge) {
        KeyGenParameterSpec.Builder builder =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setIsStrongBoxBacked(useStrongBox);
        if (attestationChallenge != null) {
            builder.setAttestationChallenge(attestationChallenge);
        }
        return builder.build();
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
