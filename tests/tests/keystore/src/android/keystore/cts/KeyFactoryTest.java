/*
 * Copyright (C) 2015 The Android Open Source Project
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

package android.keystore.cts;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;

import android.content.Context;
import android.keystore.cts.R;
import android.keystore.cts.util.TestUtils;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyInfo;
import android.security.keystore.KeyProperties;
import android.test.MoreAsserts;

import androidx.test.InstrumentationRegistry;

import com.android.compatibility.common.util.CddTest;

import junitparams.JUnitParamsRunner;
import junitparams.Parameters;
import junitparams.naming.TestCaseName;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.InputStream;
import java.security.InvalidKeyException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.Provider.Service;
import java.security.PublicKey;
import java.security.Security;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.KeySpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPrivateKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

@RunWith(JUnitParamsRunner.class)
@CddTest(requirements = {"9.11/C-1-2"})
public class KeyFactoryTest {
    private static final String EXPECTED_PROVIDER_NAME = TestUtils.EXPECTED_PROVIDER_NAME;

    private Context getContext() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    // The parameters are a pair of:
    // 1. The Java Security Standard Algorithm Name as used in KeyFactory.getInstance().
    // 2. The algorithm name as used in test names. This must match a regex that doesn't allow
    //    dashes, meaning algorithm names like "ML-DSA" must be sanitized.
    private static Object[][] getExpectedAlgorithmsForTee() {
        // ML-DSA is supported for TEE KeyMint v5+ and is not supported for any StrongBox KeyMint
        // version. We don't check the StrongBox KeyMint version here since this function should
        // only be used for tests that use TEE KeyMint. Tests that exercise StrongBox KeyMint don't
        // use this function and are instead parameterized using parameter sets that include the
        // security level. Note that we also need to check whether the algorithm is exposed in the
        // AndroidKeyStore provider because these test exercise KeyMint's ML-DSA implementation via
        // the provider.
        if (TestUtils.mlDsaSupportedByTeeKeyMint()) {
            return new Object[][] {
                {"EC", "EC"},
                {"RSA", "RSA"},
                {"ML-DSA", "MLDSA"},
                {"ML-DSA-65", "MLDSA65"},
                {"ML-DSA-87", "MLDSA87"},
            };
        } else {
            return new Object[][] {
                {"EC", "EC"},
                {"RSA", "RSA"},
            };
        }
    }

    @Test
    public void testAlgorithmList() {
        // Assert that Android Keystore Provider exposes exactly the expected KeyFactory algorithms.
        // We don't care whether the algorithms are exposed via aliases, as long as canonical names
        // of algorithms are accepted. If the Provider exposes extraneous algorithms, it'll be
        // caught because it'll have to expose at least one Service for such an algorithm, and this
        // Service's algorithm will not be in the expected set.

        Provider provider = Security.getProvider(EXPECTED_PROVIDER_NAME);
        Set<Service> services = provider.getServices();
        Set<String> actualAlgsLowerCase = new HashSet<String>();
        Set<String> expectedAlgsLowerCase = new HashSet<String>();
        for (Object[] pair : getExpectedAlgorithmsForTee()) {
            expectedAlgsLowerCase.add(((String) pair[0]).toLowerCase(Locale.US));
        }

        expectedAlgsLowerCase.add("ml-dsa");
        expectedAlgsLowerCase.add("ml-dsa-65");
        expectedAlgsLowerCase.add("ml-dsa-87");

        // TODO(b/485888773): Add these values in getExpectedAlgorithmsForTee() once the
        // remaining tests in this file are updated to handle them.
        expectedAlgsLowerCase.add("ed25519");
        expectedAlgsLowerCase.add("xdh");

        for (Service service : services) {
            if ("KeyFactory".equalsIgnoreCase(service.getType())) {
                String algLowerCase = service.getAlgorithm().toLowerCase(Locale.US);
                actualAlgsLowerCase.add(algLowerCase);
            }
        }

        TestUtils.assertContentsInAnyOrder(actualAlgsLowerCase,
                expectedAlgsLowerCase.toArray(new String[0]));
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGetKeySpecWithKeystorePrivateKeyAndKeyInfoReflectsAllAuthorizations(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        Date keyValidityStart = new Date(System.currentTimeMillis() - TestUtils.DAY_IN_MILLIS);
        Date keyValidityForOriginationEnd =
                new Date(System.currentTimeMillis() + TestUtils.DAY_IN_MILLIS);
        Date keyValidityForConsumptionEnd =
                new Date(System.currentTimeMillis() + 3 * TestUtils.DAY_IN_MILLIS);
        String[] blockModes = new String[] {KeyProperties.BLOCK_MODE_ECB};
        String[] encryptionPaddings =
                new String[] {KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1,
                        KeyProperties.ENCRYPTION_PADDING_RSA_OAEP};
        String[] digests;
        if (algorithm.startsWith("ML-DSA")) {
            digests = new String[] {KeyProperties.DIGEST_NONE};
        } else {
            digests =
                    new String[] {
                        KeyProperties.DIGEST_SHA1,
                        KeyProperties.DIGEST_SHA224,
                        KeyProperties.DIGEST_SHA384,
                        KeyProperties.DIGEST_SHA512
                    };
        }
        int purposes = KeyProperties.PURPOSE_SIGN;
        KeyPairGenerator keyGenerator =
                KeyPairGenerator.getInstance(algorithm, EXPECTED_PROVIDER_NAME);
        keyGenerator.initialize(new KeyGenParameterSpec.Builder("test1", purposes)
                .setBlockModes(blockModes)
                .setEncryptionPaddings(encryptionPaddings)
                .setDigests(digests)
                .setKeyValidityStart(keyValidityStart)
                .setKeyValidityForOriginationEnd(keyValidityForOriginationEnd)
                .setKeyValidityForConsumptionEnd(keyValidityForConsumptionEnd)
                .build());
        KeyPair keyPair = keyGenerator.generateKeyPair();
        KeyFactory keyFactory = getKeyFactory(algorithm);
        KeyInfo keyInfo = keyFactory.getKeySpec(keyPair.getPrivate(), KeyInfo.class);
        assertEquals("test1", keyInfo.getKeystoreAlias());
        assertEquals(purposes, keyInfo.getPurposes());
        TestUtils.assertContentsInAnyOrder(
                Arrays.asList(keyInfo.getBlockModes()), blockModes);

        List<String> actualEncryptionPaddings =
                new ArrayList<String>(Arrays.asList(keyInfo.getEncryptionPaddings()));
        // Keystore may have added ENCRYPTION_PADDING_NONE to allow software padding.
        actualEncryptionPaddings.remove(KeyProperties.ENCRYPTION_PADDING_NONE);
        TestUtils.assertContentsInAnyOrder(
                actualEncryptionPaddings, encryptionPaddings);

        List<String> actualDigests =
                new ArrayList<String>(Arrays.asList(keyInfo.getDigests()));
        if (!algorithm.startsWith("ML-DSA")) {
            // Keystore may have added DIGEST_NONE to allow software digesting. For ML-DSA,
            // we set DIGEST_NONE in the spec, so we expect it to appear in the KeyInfo.
            actualDigests.remove(KeyProperties.DIGEST_NONE);
        }
        TestUtils.assertContentsInAnyOrder(actualDigests, digests);

        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        assertEquals(keyValidityStart, keyInfo.getKeyValidityStart());
        assertEquals(keyValidityForOriginationEnd,
                keyInfo.getKeyValidityForOriginationEnd());
        assertEquals(keyValidityForConsumptionEnd,
                keyInfo.getKeyValidityForConsumptionEnd());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertFalse(keyInfo.isUserAuthenticationRequirementEnforcedBySecureHardware());
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGetKeySpecWithKeystorePublicKeyRejectsKeyInfo(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        KeyPairGenerator keyGenerator =
                KeyPairGenerator.getInstance(algorithm, EXPECTED_PROVIDER_NAME);
        keyGenerator.initialize(
                new KeyGenParameterSpec.Builder("test1", KeyProperties.PURPOSE_SIGN)
                        .build());
        KeyPair keyPair = keyGenerator.generateKeyPair();
        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.getKeySpec(keyPair.getPublic(), KeyInfo.class);
            fail();
        } catch (InvalidKeySpecException expected) {}
    }

    // A "transparent key spec" is a class that implements java.security.spec.KeySpec and exposes
    // information about a key. The only such class that Android Keystore supports for its
    // private keys is android.security.keystore.KeyInfo.
    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGetKeySpecWithKeystorePrivateKeyRejectsTransparentKeySpec(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        if (algorithm.startsWith("ML-DSA")) {
            // There is no transparent key spec for ML-DSA private keys, so skip.
            return;
        }
        Class<? extends KeySpec> transparentKeySpecClass = getPrivateKeySpecClass(algorithm);

        KeyPairGenerator keyGenerator =
                KeyPairGenerator.getInstance(algorithm, EXPECTED_PROVIDER_NAME);
        keyGenerator.initialize(
                new KeyGenParameterSpec.Builder("test1", KeyProperties.PURPOSE_SIGN)
                        .build());
        KeyPair keyPair = keyGenerator.generateKeyPair();

        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.getKeySpec(keyPair.getPrivate(), transparentKeySpecClass);
            fail();
        } catch (InvalidKeySpecException expected) {}
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGetKeySpecWithKeystorePrivateKeyRejectsPKCS8EncodedKeySpec(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        KeyPairGenerator keyGenerator =
                KeyPairGenerator.getInstance(algorithm, EXPECTED_PROVIDER_NAME);
        keyGenerator.initialize(
                new KeyGenParameterSpec.Builder("test1", KeyProperties.PURPOSE_SIGN)
                        .build());
        KeyPair keyPair = keyGenerator.generateKeyPair();
        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.getKeySpec(keyPair.getPrivate(), PKCS8EncodedKeySpec.class);
            fail();
        } catch (InvalidKeySpecException expected) {}
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGetKeySpecWithKeystorePublicKeyAcceptsX509EncodedKeySpec(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        KeyPairGenerator keyGenerator =
                KeyPairGenerator.getInstance(algorithm, EXPECTED_PROVIDER_NAME);
        keyGenerator.initialize(
                new KeyGenParameterSpec.Builder("test1", KeyProperties.PURPOSE_SIGN)
                        .build());
        KeyPair keyPair = keyGenerator.generateKeyPair();
        PublicKey publicKey = keyPair.getPublic();

        KeyFactory keyFactory = getKeyFactory(algorithm);
        X509EncodedKeySpec x509EncodedSpec =
                keyFactory.getKeySpec(publicKey, X509EncodedKeySpec.class);
        MoreAsserts.assertEquals(publicKey.getEncoded(), x509EncodedSpec.getEncoded());
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGetKeySpecWithKeystorePublicKeyAcceptsTransparentKeySpec(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        KeyPairGenerator keyGenerator =
                KeyPairGenerator.getInstance(algorithm, EXPECTED_PROVIDER_NAME);
        keyGenerator.initialize(
                new KeyGenParameterSpec.Builder("test1", KeyProperties.PURPOSE_SIGN)
                        .build());
        KeyPair keyPair = keyGenerator.generateKeyPair();
        PublicKey publicKey = keyPair.getPublic();

        KeyFactory keyFactory = getKeyFactory(algorithm);
        if ("EC".equalsIgnoreCase(algorithm)) {
            ECPublicKey ecPublicKey = (ECPublicKey) publicKey;
            ECPublicKeySpec spec =
                    keyFactory.getKeySpec(publicKey, ECPublicKeySpec.class);
            assertEquals(ecPublicKey.getW(), spec.getW());
            TestUtils.assertECParameterSpecEqualsIgnoreSeedIfNotPresent(
                    ecPublicKey.getParams(), spec.getParams());
        } else if ("RSA".equalsIgnoreCase(algorithm)) {
            RSAPublicKey rsaPublicKey = (RSAPublicKey) publicKey;
            RSAPublicKeySpec spec =
                    keyFactory.getKeySpec(publicKey, RSAPublicKeySpec.class);
            assertEquals(rsaPublicKey.getModulus(), spec.getModulus());
            assertEquals(rsaPublicKey.getPublicExponent(), spec.getPublicExponent());
        } else if (algorithm.startsWith("ML-DSA")) {
            X509EncodedKeySpec keySpec =
                    keyFactory.getKeySpec(publicKey, X509EncodedKeySpec.class);
            assertEquals(keySpec.getFormat(), "X.509");
            assertArrayEquals(keySpec.getEncoded(), publicKey.getEncoded());
        } else {
            throw new RuntimeException("Unsupported key algorithm: " + algorithm);
        }
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testTranslateKeyWithNullKeyThrowsInvalidKeyException(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.translateKey(null);
            fail();
        } catch (InvalidKeyException expected) {}
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testTranslateKeyRejectsNonAndroidKeystoreKeys(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        SecretKey key = new SecretKeySpec(new byte[16], algorithm);
        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.translateKey(key);
            fail();
        } catch (InvalidKeyException expected) {}
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testTranslateKeyAcceptsAndroidKeystoreKeys(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        KeyPairGenerator keyGenerator =
                KeyPairGenerator.getInstance(algorithm, EXPECTED_PROVIDER_NAME);
        keyGenerator.initialize(
                new KeyGenParameterSpec.Builder("test1", KeyProperties.PURPOSE_SIGN)
                        .build());
        KeyPair keyPair = keyGenerator.generateKeyPair();

        KeyFactory keyFactory = getKeyFactory(algorithm);
        assertSame(keyPair.getPrivate(), keyFactory.translateKey(keyPair.getPrivate()));
        assertSame(keyPair.getPublic(), keyFactory.translateKey(keyPair.getPublic()));
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGeneratePrivateWithNullSpecThrowsInvalidKeySpecException(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.generatePrivate(null);
            fail();
        } catch (InvalidKeySpecException expected) {}
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGeneratePublicWithNullSpecThrowsInvalidKeySpecException(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.generatePublic(null);
            fail();
        } catch (InvalidKeySpecException expected) {}
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGeneratePrivateRejectsPKCS8EncodedKeySpec(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        int resId = getPkcs8KeyResId(algorithm);
        byte[] pkcs8EncodedForm;
        try (InputStream in = getContext().getResources().openRawResource(resId)) {
            pkcs8EncodedForm = TestUtils.drain(in);
        }
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(pkcs8EncodedForm);
        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.generatePrivate(spec);
            fail();
        } catch (InvalidKeySpecException expected) {}
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGeneratePublicRejectsX509EncodedKeySpec(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        int resId = getCertResId(algorithm);
        byte[] x509EncodedForm;
        try (InputStream in = getContext().getResources().openRawResource(resId)) {
            x509EncodedForm = TestUtils.drain(in);
        }
        X509EncodedKeySpec spec = new X509EncodedKeySpec(x509EncodedForm);
        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.generatePublic(spec);
            fail();
        } catch (InvalidKeySpecException expected) {}
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGeneratePrivateRejectsTransparentKeySpec(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        // TODO(b/542568894): Remove this once testGeneratePrivateRejectsTransparentKeySpecMlDsa
        // is merged into this test (see TODO on that test).
        if (algorithm.startsWith("ML-DSA")) {
            return;
        }

        int resId = getPkcs8KeyResId(algorithm);
        Class<? extends KeySpec> keySpecClass = getPrivateKeySpecClass(algorithm);
        PrivateKey key = TestUtils.getRawResPrivateKey(getContext(), resId);
        KeyFactory anotherKeyFactory = KeyFactory.getInstance(algorithm);
        KeySpec spec = anotherKeyFactory.getKeySpec(key, keySpecClass);

        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.generatePrivate(spec);
            fail();
        } catch (InvalidKeySpecException expected) {}
    }

    // TODO(b/542568894): Merge this test into testGeneratePrivateRejectsTransparentKeySpec once
    // we figure out why key generation fails with the ML-DSA test resources.
    @Test
    public void testGeneratePrivateRejectsTransparentKeySpecMlDsa() throws Exception {
        KeyFactory keyFactory = getKeyFactory(KeyProperties.KEY_ALGORITHM_ML_DSA);
        KeyFactory anotherKeyFactory = KeyFactory.getInstance(KeyProperties.KEY_ALGORITHM_ML_DSA);

        // ML-DSA-65
        PrivateKey key = TestUtils.getMlDsa65PrivateKey();
        KeySpec spec65 = anotherKeyFactory.getKeySpec(key, PKCS8EncodedKeySpec.class);
        assertThrows(InvalidKeySpecException.class, () -> keyFactory.generatePrivate(spec65));

        // ML-DSA-87
        key = TestUtils.getMlDsa87PrivateKey();
        KeySpec spec87 = anotherKeyFactory.getKeySpec(key, PKCS8EncodedKeySpec.class);
        assertThrows(InvalidKeySpecException.class, () -> keyFactory.generatePrivate(spec87));
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGeneratePublicRejectsTransparentKeySpec(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        int resId = getCertResId(algorithm);
        Class<? extends KeySpec> keySpecClass = getPublicKeySpecClass(algorithm);
        PublicKey key = TestUtils.getRawResX509Certificate(getContext(), resId).getPublicKey();
        KeyFactory anotherKeyFactory = KeyFactory.getInstance(algorithm);
        KeySpec spec = anotherKeyFactory.getKeySpec(key, keySpecClass);

        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.generatePublic(spec);
            fail();
        } catch (InvalidKeySpecException expected) {}
    }

    @Test
    @Parameters(method = "getExpectedAlgorithmsForTee")
    @TestCaseName(value = "{method}_{1}")
    public void testGeneratePrivateAndPublicRejectKeyInfo(
            String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        KeyPairGenerator keyGenerator =
                KeyPairGenerator.getInstance(algorithm, EXPECTED_PROVIDER_NAME);
        keyGenerator.initialize(
                new KeyGenParameterSpec.Builder("test1", KeyProperties.PURPOSE_SIGN)
                        .build());
        KeyPair keyPair = keyGenerator.generateKeyPair();
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());

        KeyFactory keyFactory = getKeyFactory(algorithm);
        try {
            keyFactory.generatePrivate(keyInfo);
            fail();
        } catch (InvalidKeySpecException expected) {}

        try {
            keyFactory.generatePublic(keyInfo);
            fail();
        } catch (InvalidKeySpecException expected) {}
    }

    private static int getPkcs8KeyResId(String algorithm) {
        if ("EC".equalsIgnoreCase(algorithm)) {
            return R.raw.ec_key1_pkcs8;
        } else if ("RSA".equalsIgnoreCase(algorithm)) {
            return R.raw.rsa_key2_pkcs8;
        } else if ("ML-DSA".equalsIgnoreCase(algorithm)
                || "ML-DSA-65".equalsIgnoreCase(algorithm)) {
            return R.raw.mldsa65_pkcs8;
        } else if ("ML-DSA-87".equalsIgnoreCase(algorithm)) {
            return R.raw.mldsa87_pkcs8;
        } else {
            throw new IllegalArgumentException("Unsupported key algorithm: " + algorithm);
        }
    }

    private static int getCertResId(String algorithm) {
        if ("EC".equalsIgnoreCase(algorithm)) {
            return R.raw.ec_key2_cert;
        } else if ("RSA".equalsIgnoreCase(algorithm)) {
            return R.raw.rsa_key1_cert;
        } else if ("ML-DSA".equalsIgnoreCase(algorithm)
                || "ML-DSA-65".equalsIgnoreCase(algorithm)) {
            return R.raw.mldsa65_cert;
        } else if ("ML-DSA-87".equalsIgnoreCase(algorithm)) {
            return R.raw.mldsa87_cert;
        } else {
            throw new IllegalArgumentException("Unsupported key algorithm: " + algorithm);
        }
    }

    private static Class<? extends KeySpec> getPublicKeySpecClass(String algorithm) {
        if ("EC".equalsIgnoreCase(algorithm)) {
            return ECPublicKeySpec.class;
        } else if ("RSA".equalsIgnoreCase(algorithm)) {
            return RSAPublicKeySpec.class;
        } else if (algorithm.startsWith("ML-DSA")) {
            return X509EncodedKeySpec.class;
        } else {
            throw new IllegalArgumentException("Unsupported key algorithm: " + algorithm);
        }
    }

    private static Class<? extends KeySpec> getPrivateKeySpecClass(String algorithm) {
        if ("EC".equalsIgnoreCase(algorithm)) {
            return ECPrivateKeySpec.class;
        } else if ("RSA".equalsIgnoreCase(algorithm)) {
            return RSAPrivateKeySpec.class;
        } else if (algorithm.startsWith("ML-DSA")) {
            return PKCS8EncodedKeySpec.class;
        } else {
            throw new IllegalArgumentException("Unsupported key algorithm: " + algorithm);
        }
    }

    private KeyFactory getKeyFactory(String algorithm) throws NoSuchAlgorithmException,
            NoSuchProviderException {
        return KeyFactory.getInstance(algorithm, EXPECTED_PROVIDER_NAME);
    }
}
