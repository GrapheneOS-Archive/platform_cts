/*
 * Copyright 2013 The Android Open Source Project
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

import static android.keystore.cts.util.TestUtils.KmType;
import static android.keystore.cts.util.TestUtils.assumeKmAlgorithmSupport;
import static android.keystore.cts.util.TestUtils.assumeKmSupport;
import static android.keystore.cts.util.TestUtils.isStrongboxKeyMint;
import static android.keystore.cts.util.TestUtils.assumeLockScreenSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.keystore.cts.util.StrictModeDetector;
import android.keystore.cts.util.TestUtils;
import android.security.KeyPairGeneratorSpec;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyInfo;
import android.security.keystore.KeyProperties;
import android.test.MoreAsserts;
import android.text.TextUtils;
import android.util.Log;
import android.util.Pair;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.CddTest;
import com.android.internal.util.HexDump;

import junitparams.JUnitParamsRunner;
import junitparams.Parameters;
import junitparams.naming.TestCaseName;

import libcore.java.security.TestKeyStore;
import libcore.javax.net.ssl.TestKeyManager;
import libcore.javax.net.ssl.TestSSLContext;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.math.BigInteger;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidParameterException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.Provider.Service;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Security;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECKey;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.AlgorithmParameterSpec;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.RSAKeyGenParameterSpec;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import javax.crypto.KeyAgreement;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.security.auth.x500.X500Principal;

@RunWith(JUnitParamsRunner.class)
@CddTest(requirements = {"9.11/C-1-2"})
public class KeyPairGeneratorTest {

    private static final String TAG = "KeyPairGeneratorTest";

    private KeyStore mKeyStore;

    private CountingSecureRandom mRng;

    private String[] mExpectedAlgorithms;

    private static final String TEST_ALIAS_1 = "test1";

    private static final String TEST_ALIAS_2 = "test2";

    private static final String TEST_ALIAS_3 = "test3";

    private static final X500Principal TEST_DN_1 = new X500Principal("CN=test1");

    private static final X500Principal TEST_DN_2 = new X500Principal("CN=test2");

    private static final BigInteger TEST_SERIAL_1 = BigInteger.ONE;

    private static final BigInteger TEST_SERIAL_2 = BigInteger.valueOf(2L);

    private static final long NOW_MILLIS = System.currentTimeMillis();

    /* We have to round this off because X509v3 doesn't store milliseconds. */
    private static final Date NOW = new Date(NOW_MILLIS - (NOW_MILLIS % 1000L));

    @SuppressWarnings("deprecation")
    private static final Date NOW_PLUS_10_YEARS = new Date(NOW.getYear() + 10, 0, 1);

    private static final long DAY_IN_MILLIS = 1000 * 60 * 60 * 24;

    private static final X500Principal DEFAULT_CERT_SUBJECT = new X500Principal("CN=fake");
    private static final BigInteger DEFAULT_CERT_SERIAL_NUMBER = new BigInteger("1");
    private static final Date DEFAULT_CERT_NOT_BEFORE = new Date(0L); // Jan 1 1970
    private static final Date DEFAULT_CERT_NOT_AFTER = new Date(2461449600000L); // Jan 1 2048

    private static final String EXPECTED_PROVIDER_NAME = TestUtils.EXPECTED_PROVIDER_NAME;

    private static final Map<String, Integer> DEFAULT_KEY_SIZES =
            new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    static {
        DEFAULT_KEY_SIZES.put("EC", 256);
        DEFAULT_KEY_SIZES.put("RSA", 2048);
        // Key size doesn't make sense for X25519, but since the original implementation of X25519
        // in the AndroidKeyStore provider uses 256, we can't update it (e.g. to -1 like for ML-DSA)
        // for backwards-compatibility reasons.
        DEFAULT_KEY_SIZES.put("XDH", 256);
        DEFAULT_KEY_SIZES.put("ML-DSA", -1);
        DEFAULT_KEY_SIZES.put("ML-DSA-65", -1);
        DEFAULT_KEY_SIZES.put("ML-DSA-87", -1);
    }

    private static KmType[] kmTypes() {
        return new KmType[] {KmType.SB, KmType.TEE};
    }

    // The parameters used in parameterized test names must match a regex that doesn't allow dashes.
    // This means algorithm names like "ML-DSA" can't be used and we add a third parameter that's
    // only used to generate the test name.
    private static Object[] kmTypes_x_algorithms_x_algorithmNamesForTests() {
        return new Object[][] {
            {KmType.SB, "EC", "EC"},
            {KmType.SB, "RSA", "RSA"},
            {KmType.TEE, "EC", "EC"},
            {KmType.TEE, "RSA", "RSA"},
            {KmType.TEE, "XDH", "XDH"},
            {KmType.TEE, "ML-DSA", "MLDSA"},
        };
    }

    private Context getContext() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Before
    public void setUp() throws Exception {
        mRng = new CountingSecureRandom();
        mKeyStore = KeyStore.getInstance("AndroidKeyStore");
        mKeyStore.load(null, null);
    }

    // ML-DSA is supported for TEE KeyMint v5+ and is not supported for any StrongBox KeyMint
    // version. We don't check the StrongBox KeyMint version here since this function should only be
    // used for tests that use TEE KeyMint. Tests that exercise StrongBox KeyMint don't use this
    // function and are instead parameterized using parameter sets that include the security level.
    // Note that we also need to check whether the algorithm is exposed in the AndroidKeyStore
    // provider because these test exercise KeyMint's ML-DSA implementation via the provider.
    private String[] getExpectedAlgorithmsForTee() {
        // Lazily initialize the array of expected algorithms. The array can't be initialized in a
        // static initializer (e.g. a @BeforeClass method) because it depends on the Keystore
        // version, which comes from the context and is not available.
        if (mExpectedAlgorithms == null) {
            mExpectedAlgorithms =
                    TestUtils.mlDsaSupportedByTeeKeyMint() && TestUtils.mlDsaExposedInProvider()
                            ? new String[] {"EC", "RSA", "XDH", "ML-DSA", "ML-DSA-65", "ML-DSA-87"}
                            : new String[] {"EC", "RSA", "XDH"};
        }

        // Clone the array so that one test cannot accidentally modify the array in a way that
        // affects subsequent tests.
        return mExpectedAlgorithms.clone();
    }

    @Test
    public void testAlgorithmList() {
        // Assert that Android Keystore Provider exposes exactly the expected KeyPairGenerator
        // algorithms. We don't care whether the algorithms are exposed via aliases, as long as
        // canonical names of algorithms are accepted. If the Provider exposes extraneous
        // algorithms, it'll be caught because it'll have to expose at least one Service for such an
        // algorithm, and this Service's algorithm will not be in the expected set.

        Provider provider = Security.getProvider(EXPECTED_PROVIDER_NAME);
        Set<Service> services = provider.getServices();
        Set<String> actualAlgsLowerCase = new HashSet<String>();
        Set<String> expectedAlgsLowerCase = new HashSet<String>(
                Arrays.asList(TestUtils.toLowerCase(getExpectedAlgorithmsForTee())));

        if (TestUtils.mlDsaExposedInProvider()) {
            expectedAlgsLowerCase.add("ml-dsa");
            expectedAlgsLowerCase.add("ml-dsa-65");
            expectedAlgsLowerCase.add("ml-dsa-87");
        }

        // TODO(b/485887290): Add these values in getExpectedAlgorithmsForTee() and add new tests
        // specific to Curve 22519.
        expectedAlgsLowerCase.add("ed25519");

        for (Service service : services) {
            if ("KeyPairGenerator".equalsIgnoreCase(service.getType())) {
                String algLowerCase = service.getAlgorithm().toLowerCase(Locale.US);
                actualAlgsLowerCase.add(algLowerCase);
            }
        }

        TestUtils.assertContentsInAnyOrder(actualAlgsLowerCase,
                expectedAlgsLowerCase.toArray(new String[0]));
    }

    @Test
    public void testInitialize_LegacySpec() throws Exception {
        @SuppressWarnings("deprecation")
        KeyPairGeneratorSpec spec = new KeyPairGeneratorSpec.Builder(getContext())
                .setAlias(TEST_ALIAS_1)
                .setSubject(TEST_DN_1)
                .setSerialNumber(TEST_SERIAL_1)
                .setStartDate(NOW)
                .setEndDate(NOW_PLUS_10_YEARS)
                .build();
        getRsaGenerator().initialize(spec);
        getRsaGenerator().initialize(spec, new SecureRandom());

        getEcGenerator().initialize(spec);
        getEcGenerator().initialize(spec, new SecureRandom());

        getMlDsaGenerator().initialize(spec);
        getMlDsaGenerator().initialize(spec, new SecureRandom());
    }

    @Test
    public void testInitialize_ModernSpec() throws Exception {
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .build();
        getRsaGenerator().initialize(spec);
        getRsaGenerator().initialize(spec, new SecureRandom());

        getEcGenerator().initialize(spec);
        getEcGenerator().initialize(spec, new SecureRandom());

        getMlDsaGenerator().initialize(spec);
        getMlDsaGenerator().initialize(spec, new SecureRandom());
    }

    @Test
    public void testInitialize_KeySizeOnly() throws Exception {
        assertThrows(
                "RSA KeyPairGenerator should not support setting the key size",
                IllegalArgumentException.class,
                () -> getRsaGenerator().initialize(1024));
        assertThrows(
                "EC KeyPairGenerator should not support setting the key size",
                IllegalArgumentException.class,
                () -> getEcGenerator().initialize(256));
        assertThrows(
                "ML-DSA KeyPairGenerator should not support setting the key size",
                InvalidParameterException.class,
                () -> getMlDsaGenerator().initialize(12345));
    }

    @Test
    public void testInitialize_KeySizeAndSecureRandomOnly()
            throws Exception {
        assertThrows(
                "RSA KeyPairGenerator should not support initialization with a key size",
                IllegalArgumentException.class,
                () -> getRsaGenerator().initialize(1024, new SecureRandom()));
        assertThrows(
                "EC KeyPairGenerator should not support initialization with a key size",
                IllegalArgumentException.class,
                () -> getEcGenerator().initialize(1024, new SecureRandom()));
        assertThrows(
                "ML-DSA KeyPairGenerator should not support initialization with a key size",
                InvalidParameterException.class,
                () -> getMlDsaGenerator().initialize(12345, new SecureRandom()));
    }

    @Test
    public void testDefaultKeySize() throws Exception {
        for (String algorithm : getExpectedAlgorithmsForTee()) {
            StrictModeDetector strict = new StrictModeDetector(getContext());
            try {
                int expectedSizeBits = DEFAULT_KEY_SIZES.get(algorithm);
                KeyPairGenerator generator = getGenerator(algorithm);
                generator.initialize(getWorkingSpec(algorithm).build());
                KeyPair keyPair = generator.generateKeyPair();
                assertEquals(expectedSizeBits,
                        TestUtils.getKeyInfo(keyPair.getPrivate()).getKeySize());
            } catch (Throwable e) {
                throw new RuntimeException("Failed for " + algorithm, e);
            }
            strict.check(algorithm + " keypair generation");
        }
    }

    @Test
    public void testInitWithUnknownBlockModeFails() {
        for (String algorithm : getExpectedAlgorithmsForTee()) {
            try {
                KeyPairGenerator generator = getGenerator(algorithm);
                assertThrows(
                        InvalidAlgorithmParameterException.class,
                        () ->
                                generator.initialize(
                                        getWorkingSpec(algorithm).setBlockModes("weird").build()));
            } catch (Throwable e) {
                throw new RuntimeException("Failed for " + algorithm, e);
            }
        }
    }

    @Test
    public void testInitWithUnknownEncryptionPaddingFails() {
        for (String algorithm : getExpectedAlgorithmsForTee()) {
            try {
                KeyPairGenerator generator = getGenerator(algorithm);
                assertThrows(
                        InvalidAlgorithmParameterException.class,
                        () ->
                                generator.initialize(
                                        getWorkingSpec(algorithm)
                                                .setEncryptionPaddings("weird")
                                                .build()));
            } catch (Throwable e) {
                throw new RuntimeException("Failed for " + algorithm, e);
            }
        }
    }

    @Test
    public void testInitWithUnknownSignaturePaddingFails() {
        for (String algorithm : getExpectedAlgorithmsForTee()) {
            try {
                KeyPairGenerator generator = getGenerator(algorithm);
                assertThrows(InvalidAlgorithmParameterException.class, () -> generator.initialize(
                            getWorkingSpec(algorithm).setSignaturePaddings("weird").build()));
            } catch (Throwable e) {
                throw new RuntimeException("Failed for " + algorithm, e);
            }
        }
    }

    @Test
    public void testInitWithUnknownDigestFails() {
        for (String algorithm : getExpectedAlgorithmsForTee()) {
            try {
                KeyPairGenerator generator = getGenerator(algorithm);
                assertThrows(
                        InvalidAlgorithmParameterException.class,
                        () ->
                                generator.initialize(
                                        getWorkingSpec(algorithm).setDigests("weird").build()));
            } catch (Throwable e) {
                throw new RuntimeException("Failed for " + algorithm, e);
            }
        }
    }

    @Test
    public void testInitRandomizedEncryptionRequiredButViolatedFails() throws Exception {
        for (String algorithm : getExpectedAlgorithmsForTee()) {
            try {
                KeyPairGenerator generator = getGenerator(algorithm);
                assertThrows(
                        InvalidAlgorithmParameterException.class,
                        () ->
                                generator.initialize(
                                        getWorkingSpec(KeyProperties.PURPOSE_ENCRYPT)
                                                .setEncryptionPaddings(
                                                        KeyProperties.ENCRYPTION_PADDING_NONE)
                                                .build()));
            } catch (Throwable e) {
                throw new RuntimeException("Failed for " + algorithm, e);
            }
        }
    }

    @Test
    @Parameters(method = "kmTypes_x_algorithms_x_algorithmNamesForTests")
    @TestCaseName(value = "{method}_{0}_{2}")
    public void testGenerateHonorsRequestedAuthorizations(
            KmType kmType, String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        assumeKmAlgorithmSupport(kmType, algorithm);

        Date keyValidityStart = new Date(System.currentTimeMillis() - TestUtils.DAY_IN_MILLIS);
        Date keyValidityForOriginationEnd =
                new Date(System.currentTimeMillis() + TestUtils.DAY_IN_MILLIS);
        Date keyValidityForConsumptionEnd =
                new Date(System.currentTimeMillis() + 3 * TestUtils.DAY_IN_MILLIS);
        String[] blockModes =
                new String[] {KeyProperties.BLOCK_MODE_GCM, KeyProperties.BLOCK_MODE_CBC};
        String[] encryptionPaddings =
                new String[] {KeyProperties.ENCRYPTION_PADDING_RSA_OAEP,
                        KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1};
        String[] digests;
        if (algorithm.startsWith("ML-DSA")) {
            digests = new String[] {KeyProperties.DIGEST_NONE};
        } else if (algorithm.equals("XDH")) {
            digests = new String[] {};
        } else {
            digests = new String[] {KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1};
        }
        KeyPairGenerator generator = getGenerator(algorithm);
        int purposes;
        KeyGenParameterSpec.Builder specBuilder;
        if (algorithm.equals("XDH")) {
            purposes = KeyProperties.PURPOSE_AGREE_KEY;
            specBuilder =
                    getWorkingSpec(purposes)
                            .setAlgorithmParameterSpec(new ECGenParameterSpec("x25519"));
        } else {
            purposes = KeyProperties.PURPOSE_SIGN;
            specBuilder = getWorkingSpec(purposes);
        }
        specBuilder
                .setBlockModes(blockModes)
                .setEncryptionPaddings(encryptionPaddings)
                .setDigests(digests)
                .setKeyValidityStart(keyValidityStart)
                .setKeyValidityForOriginationEnd(keyValidityForOriginationEnd)
                .setKeyValidityForConsumptionEnd(keyValidityForConsumptionEnd)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType));
        generator.initialize(specBuilder.build());

        KeyPair keyPair = generator.generateKeyPair();
        assertEquals(algorithm, keyPair.getPrivate().getAlgorithm());

        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(purposes, keyInfo.getPurposes());
        TestUtils.assertContentsInAnyOrder(
                Arrays.asList(keyInfo.getBlockModes()), blockModes);

        List<String> actualEncryptionPaddings =
                new ArrayList<String>(Arrays.asList(keyInfo.getEncryptionPaddings()));
        // Keystore may have added ENCRYPTION_PADDING_NONE to allow software OAEP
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
    @Parameters(method = "kmTypes_x_algorithms_x_algorithmNamesForTests")
    @TestCaseName(value = "{method}_{0}_{2}")
    public void testLimitedUseKey(
            KmType kmType, String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        assumeKmAlgorithmSupport(kmType, algorithm);
        int maxUsageCount = 1;
        int expectedSizeBits = DEFAULT_KEY_SIZES.get(algorithm);
        KeyPairGenerator generator = getGenerator(algorithm);
        generator.initialize(
                getWorkingSpec(algorithm)
                        .setMaxUsageCount(maxUsageCount)
                        .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                        .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertEquals(expectedSizeBits,
                TestUtils.getKeyInfo(keyPair.getPrivate()).getKeySize());
        assertEquals(maxUsageCount,
                TestUtils.getKeyInfo(keyPair.getPrivate()).getRemainingUsageCount());
    }

    @Test
    @Parameters(method = "kmTypes_x_algorithms_x_algorithmNamesForTests")
    @TestCaseName(value = "{method}_{0}_{2}")
    public void testGenerateAuthBoundKey_Lskf(
            KmType kmType, String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        assumeLockScreenSupport();
        assumeKmAlgorithmSupport(kmType, algorithm);
        try (var dl = new DeviceLockSession(InstrumentationRegistry.getInstrumentation())) {
            KeyPairGenerator generator = getGenerator(algorithm);
            generator.initialize(getWorkingSpec(
                        KeyProperties.PURPOSE_SIGN)
                    .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(0 /* seconds */,
                            KeyProperties.AUTH_DEVICE_CREDENTIAL)
                    .build());
            generator.generateKeyPair();
        }
    }

    @Test
    @Parameters(method = "kmTypes_x_algorithms_x_algorithmNamesForTests")
    @TestCaseName(value = "{method}_{0}_{2}")
    public void testGenerateAuthBoundKey_LskfOrStrongBiometric(
            KmType kmType, String algorithm, String unusedAlgorithmNameForTest) throws Exception {
        assumeLockScreenSupport();
        assumeKmAlgorithmSupport(kmType, algorithm);
        try (var dl = new DeviceLockSession(InstrumentationRegistry.getInstrumentation())) {
            KeyPairGenerator generator = getGenerator(algorithm);
            generator.initialize(getWorkingSpec(
                        KeyProperties.PURPOSE_SIGN)
                    .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(0 /* seconds */,
                            KeyProperties.AUTH_BIOMETRIC_STRONG
                            | KeyProperties.AUTH_DEVICE_CREDENTIAL)
                    .build());
            generator.generateKeyPair();
        }
    }

    @SuppressWarnings("deprecation")
    @Test
    public void testGenerate_EC_LegacySpec() throws Exception {
        // There are three legacy ways to generate an EC key pair using Android Keystore
        // KeyPairGenerator:
        // 1. Use an RSA KeyPairGenerator and specify EC as key type,
        // 2. Use an EC KeyPairGenerator and specify EC as key type,
        // 3. Use an EC KeyPairGenerator and leave the key type unspecified.
        //
        // We test all three.

        // 1. Use an RSA KeyPairGenerator and specify EC as key type.
        KeyPairGenerator generator = getRsaGenerator();
        generator.initialize(new KeyPairGeneratorSpec.Builder(getContext())
                .setAlias(TEST_ALIAS_1)
                .setKeyType("EC")
                .setSubject(TEST_DN_1)
                .setSerialNumber(TEST_SERIAL_1)
                .setStartDate(NOW)
                .setEndDate(NOW_PLUS_10_YEARS)
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "EC",
                256,
                TEST_DN_1,
                TEST_SERIAL_1, NOW,
                NOW_PLUS_10_YEARS);
        assertSelfSignedCertificateSignatureVerifies(TEST_ALIAS_1);
        assertKeyPairAndCertificateUsableForTLSPeerAuthentication(TEST_ALIAS_1);
        TestUtils.assertECParameterSpecEqualsIgnoreSeedIfNotPresent(
                ECCurves.NIST_P_256_SPEC, ((ECPublicKey) keyPair.getPublic()).getParams());
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(256, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(keyInfo.getOrigin(),
                KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY,
                keyInfo.getPurposes());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertNull(keyInfo.getKeyValidityStart());
        assertNull(keyInfo.getKeyValidityForOriginationEnd());
        assertNull(keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getDigests()),
                KeyProperties.DIGEST_NONE,
                KeyProperties.DIGEST_SHA1,
                KeyProperties.DIGEST_SHA224,
                KeyProperties.DIGEST_SHA256,
                KeyProperties.DIGEST_SHA384,
                KeyProperties.DIGEST_SHA512);
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));

        // 2. Use an EC KeyPairGenerator and specify EC as key type.
        generator = getEcGenerator();
        generator.initialize(new KeyPairGeneratorSpec.Builder(getContext())
                .setAlias(TEST_ALIAS_2)
                .setKeyType("EC")
                .setSubject(TEST_DN_1)
                .setSerialNumber(TEST_SERIAL_1)
                .setStartDate(NOW)
                .setEndDate(NOW_PLUS_10_YEARS)
                .build());
        keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_2,
                "EC",
                256,
                TEST_DN_1,
                TEST_SERIAL_1,
                NOW,
                NOW_PLUS_10_YEARS);
        assertSelfSignedCertificateSignatureVerifies(TEST_ALIAS_2);
        assertKeyPairAndCertificateUsableForTLSPeerAuthentication(TEST_ALIAS_2);
        TestUtils.assertECParameterSpecEqualsIgnoreSeedIfNotPresent(
                ECCurves.NIST_P_256_SPEC, ((ECPublicKey) keyPair.getPublic()).getParams());
        keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(256, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_2, keyInfo.getKeystoreAlias());
        assertOneOf(keyInfo.getOrigin(),
                KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY,
                keyInfo.getPurposes());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertNull(keyInfo.getKeyValidityStart());
        assertNull(keyInfo.getKeyValidityForOriginationEnd());
        assertNull(keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getDigests()),
                KeyProperties.DIGEST_NONE,
                KeyProperties.DIGEST_SHA1,
                KeyProperties.DIGEST_SHA224,
                KeyProperties.DIGEST_SHA256,
                KeyProperties.DIGEST_SHA384,
                KeyProperties.DIGEST_SHA512);
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));

        // 3. Use an EC KeyPairGenerator and leave the key type unspecified.
        generator = getEcGenerator();
        generator.initialize(new KeyPairGeneratorSpec.Builder(getContext())
                .setAlias(TEST_ALIAS_3)
                .setSubject(TEST_DN_1)
                .setSerialNumber(TEST_SERIAL_1)
                .setStartDate(NOW)
                .setEndDate(NOW_PLUS_10_YEARS)
                .build());
        keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_3,
                "EC",
                256,
                TEST_DN_1,
                TEST_SERIAL_1,
                NOW,
                NOW_PLUS_10_YEARS);
        assertSelfSignedCertificateSignatureVerifies(TEST_ALIAS_3);
        assertKeyPairAndCertificateUsableForTLSPeerAuthentication(TEST_ALIAS_3);
        TestUtils.assertECParameterSpecEqualsIgnoreSeedIfNotPresent(
                ECCurves.NIST_P_256_SPEC, ((ECPublicKey) keyPair.getPublic()).getParams());
        keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(256, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_3, keyInfo.getKeystoreAlias());
        assertOneOf(keyInfo.getOrigin(),
                KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY,
                keyInfo.getPurposes());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertNull(keyInfo.getKeyValidityStart());
        assertNull(keyInfo.getKeyValidityForOriginationEnd());
        assertNull(keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getDigests()),
                KeyProperties.DIGEST_NONE,
                KeyProperties.DIGEST_SHA1,
                KeyProperties.DIGEST_SHA224,
                KeyProperties.DIGEST_SHA256,
                KeyProperties.DIGEST_SHA384,
                KeyProperties.DIGEST_SHA512);
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
    }

    @Test
    public void testGenerate_RSA_LegacySpec() throws Exception {
        KeyPairGenerator generator = getRsaGenerator();
        generator.initialize(new KeyPairGeneratorSpec.Builder(getContext())
                .setAlias(TEST_ALIAS_1)
                .setSubject(TEST_DN_1)
                .setSerialNumber(TEST_SERIAL_1)
                .setStartDate(NOW)
                .setEndDate(NOW_PLUS_10_YEARS)
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "RSA",
                2048,
                TEST_DN_1,
                TEST_SERIAL_1,
                NOW,
                NOW_PLUS_10_YEARS);
        assertSelfSignedCertificateSignatureVerifies(TEST_ALIAS_1);
        assertKeyPairAndCertificateUsableForTLSPeerAuthentication(TEST_ALIAS_1);
        assertEquals(RSAKeyGenParameterSpec.F4,
                ((RSAPublicKey) keyPair.getPublic()).getPublicExponent());
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(2048, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(keyInfo.getOrigin(),
                KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT,
                keyInfo.getPurposes());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertNull(keyInfo.getKeyValidityStart());
        assertNull(keyInfo.getKeyValidityForOriginationEnd());
        assertNull(keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getDigests()),
                KeyProperties.DIGEST_NONE,
                KeyProperties.DIGEST_MD5,
                KeyProperties.DIGEST_SHA1,
                KeyProperties.DIGEST_SHA224,
                KeyProperties.DIGEST_SHA256,
                KeyProperties.DIGEST_SHA384,
                KeyProperties.DIGEST_SHA512);
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getEncryptionPaddings()),
                KeyProperties.ENCRYPTION_PADDING_NONE,
                KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1,
                KeyProperties.ENCRYPTION_PADDING_RSA_OAEP);
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getSignaturePaddings()),
                KeyProperties.SIGNATURE_PADDING_RSA_PSS,
                KeyProperties.SIGNATURE_PADDING_RSA_PKCS1);
    }

    @SuppressWarnings("deprecation")
    @Test
    public void testGenerate_X25519_LegacySpec() throws Exception {
        KeyPairGenerator generator = getXdhGenerator();
        generator.initialize(
                new KeyPairGeneratorSpec.Builder(getContext())
                        .setAlias(TEST_ALIAS_1)
                        .setKeyType("EC")
                        .setAlgorithmParameterSpec(new ECGenParameterSpec("x25519"))
                        .setSubject(TEST_DN_1)
                        .setSerialNumber(TEST_SERIAL_1)
                        .setStartDate(NOW)
                        .setEndDate(NOW_PLUS_10_YEARS)
                        .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "XDH",
                256,
                TEST_DN_1,
                TEST_SERIAL_1,
                NOW,
                NOW_PLUS_10_YEARS);
        // Note: Unlike for RSA/EC, we don't assert that the self-signed certificate signature
        // verifies since X25519 is for key agreement, not signing.

        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(256, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(
                keyInfo.getOrigin(), KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_AGREE_KEY, keyInfo.getPurposes());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertNull(keyInfo.getKeyValidityStart());
        assertNull(keyInfo.getKeyValidityForOriginationEnd());
        assertNull(keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getDigests()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
    }

    @SuppressWarnings("deprecation")
    @Test
    public void testGenerate_MlDsa_LegacySpec() throws Exception {
        TestUtils.assumeMlDsaSupported(/* useStrongBox= */ false);
        KeyPairGenerator generator = getMlDsaGenerator();
        generator.initialize(
                new KeyPairGeneratorSpec.Builder(getContext())
                        .setAlias(TEST_ALIAS_1)
                        .setKeyType("ML-DSA")
                        .setSubject(TEST_DN_1)
                        .setSerialNumber(TEST_SERIAL_1)
                        .setStartDate(NOW)
                        .setEndDate(NOW_PLUS_10_YEARS)
                        .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "ML-DSA",
                123, // Dummy value since the key size check should be skipped for ML-DSA.
                TEST_DN_1,
                TEST_SERIAL_1,
                NOW,
                NOW_PLUS_10_YEARS);
        assertSelfSignedCertificateSignatureVerifies(TEST_ALIAS_1);

        // Unlike in the tests for key generation with the legacy spec for other algorithms, we
        // don't call "assertKeyPairAndCertificateUsableForTLSPeerAuthentication(TEST_ALIAS_1)".
        // This is because Conscrypt doesn't support ML-DSA signatures in the TLS handshake. As of
        // February 2026, the use of ML-DSA in TLS 1.3 is still a draft:
        // https://datatracker.ietf.org/doc/draft-ietf-tls-mldsa/

        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());

        // AndroidKeyStoreSecretKeyFactorySpi returns this placeholder value for ML-DSA since key
        // size is ignored for ML-DSA keys.
        assertEquals(-1, keyInfo.getKeySize());

        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(
                keyInfo.getOrigin(), KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY, keyInfo.getPurposes());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertNull(keyInfo.getKeyValidityStart());
        assertNull(keyInfo.getKeyValidityForOriginationEnd());
        assertNull(keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));

        // AndroidKeyStoreKeyPairGeneratorSpi always adds DIGEST_NONE for ML-DSA keys if it is not
        // already specified in the KeyGenParameterSpec (as the sole digest).
        MoreAsserts.assertContentsInAnyOrder(
                Arrays.asList(keyInfo.getDigests()), KeyProperties.DIGEST_NONE);

        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_ReplacesOldEntryWithSameAlias(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        // Generate the first key
        {
            KeyPairGenerator generator = getRsaGenerator();
            generator.initialize(new KeyGenParameterSpec.Builder(
                    TEST_ALIAS_1,
                    KeyProperties.PURPOSE_SIGN
                            | KeyProperties.PURPOSE_VERIFY
                            | KeyProperties.PURPOSE_ENCRYPT
                            | KeyProperties.PURPOSE_DECRYPT)
                    .setDigests(KeyProperties.DIGEST_NONE)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                    .setCertificateSubject(TEST_DN_1)
                    .setCertificateSerialNumber(TEST_SERIAL_1)
                    .setCertificateNotBefore(NOW)
                    .setCertificateNotAfter(NOW_PLUS_10_YEARS)
                    .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                    .build());
            assertGeneratedKeyPairAndSelfSignedCertificate(
                    generator.generateKeyPair(),
                    TEST_ALIAS_1,
                    "RSA",
                    2048,
                    TEST_DN_1,
                    TEST_SERIAL_1,
                    NOW,
                    NOW_PLUS_10_YEARS);
        }

        // Replace the original key
        {
            KeyPairGenerator generator = getRsaGenerator();
            generator.initialize(new KeyGenParameterSpec.Builder(
                    TEST_ALIAS_1,
                    KeyProperties.PURPOSE_SIGN
                            | KeyProperties.PURPOSE_VERIFY
                            | KeyProperties.PURPOSE_ENCRYPT
                            | KeyProperties.PURPOSE_DECRYPT)
                    .setDigests(KeyProperties.DIGEST_NONE)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                    .setCertificateSubject(TEST_DN_2)
                    .setCertificateSerialNumber(TEST_SERIAL_2)
                    .setCertificateNotBefore(NOW)
                    .setCertificateNotAfter(NOW_PLUS_10_YEARS)
                    .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                    .build());
            assertGeneratedKeyPairAndSelfSignedCertificate(
                    generator.generateKeyPair(),
                    TEST_ALIAS_1,
                    "RSA",
                    2048,
                    TEST_DN_2,
                    TEST_SERIAL_2,
                    NOW,
                    NOW_PLUS_10_YEARS);
        }
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_VerifyDifferentValidityPeriods(KmType kmType) throws Exception {
        if (isStrongboxKeyMint(kmType)) {
            TestUtils.assumeStrongBox();
            assumeTrue(TestUtils.hasKeystoreVersion(true /*isStrongBoxBased*/,
                    Attestation.KM_VERSION_KEYMINT_3));
        }
        // Generate keys with different validity durations, (Now, Now + 1 year),
        // (Now, Now + 2 years), ..., (Now, Now + 10 years)
        List<Pair<Date, Date>> certDurations = new ArrayList<Pair<Date, Date>>();
        for (int year = 1; year <= 10; year++) {
            Date notAfterDate = new Date(NOW.getYear() + year, 0, 1);
            certDurations.add(new Pair<Date, Date>(NOW, notAfterDate));
        }
        // Add a new entry with not-before = Jan, 01, 2011 and not-after = Jan 01, 2032
        certDurations.add(new Pair<Date, Date>(new Date(1293840000000L), new Date(1956528000000L)));

        for (Pair<Date, Date> pair : certDurations) {
            KeyPairGenerator generator = getRsaGenerator();
            Date certNotBefore = pair.first;
            Date certNotAfter = pair.second;
            generator.initialize(new KeyGenParameterSpec.Builder(
                    TEST_ALIAS_1,
                    KeyProperties.PURPOSE_SIGN
                            | KeyProperties.PURPOSE_VERIFY
                            | KeyProperties.PURPOSE_ENCRYPT
                            | KeyProperties.PURPOSE_DECRYPT)
                    .setDigests(KeyProperties.DIGEST_NONE)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                    .setCertificateSubject(TEST_DN_1)
                    .setCertificateSerialNumber(TEST_SERIAL_1)
                    .setCertificateNotBefore(certNotBefore)
                    .setCertificateNotAfter(certNotAfter)
                    .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                    .build());
            assertGeneratedKeyPairAndSelfSignedCertificate(
                    generator.generateKeyPair(),
                    TEST_ALIAS_1,
                    "RSA",
                    2048,
                    TEST_DN_1,
                    TEST_SERIAL_1,
                    certNotBefore,
                    certNotAfter);
        }
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_DoesNotReplaceOtherEntries(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        // Generate the first key
        KeyPairGenerator generator = getRsaGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN
                        | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT
                        | KeyProperties.PURPOSE_DECRYPT)
                .setDigests(KeyProperties.DIGEST_NONE)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                .setCertificateSubject(TEST_DN_1)
                .setCertificateSerialNumber(TEST_SERIAL_1)
                .setCertificateNotBefore(NOW)
                .setCertificateNotAfter(NOW_PLUS_10_YEARS)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .build());
        KeyPair keyPair1 = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair1,
                TEST_ALIAS_1,
                "RSA",
                2048,
                TEST_DN_1,
                TEST_SERIAL_1,
                NOW,
                NOW_PLUS_10_YEARS);

        // Generate the second key
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_2,
                KeyProperties.PURPOSE_SIGN
                        | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT
                        | KeyProperties.PURPOSE_DECRYPT)
                .setDigests(KeyProperties.DIGEST_NONE)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                .setCertificateSubject(TEST_DN_2)
                .setCertificateSerialNumber(TEST_SERIAL_2)
                .setCertificateNotBefore(NOW)
                .setCertificateNotAfter(NOW_PLUS_10_YEARS)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .build());
        KeyPair keyPair2 = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair2,
                TEST_ALIAS_2,
                "RSA",
                2048,
                TEST_DN_2,
                TEST_SERIAL_2,
                NOW,
                NOW_PLUS_10_YEARS);

        // Check the first key pair again
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair1,
                TEST_ALIAS_1,
                "RSA",
                2048,
                TEST_DN_1,
                TEST_SERIAL_1,
                NOW,
                NOW_PLUS_10_YEARS);
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_EC_Different_Keys(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        KeyPairGenerator generator = getEcGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .build());
        KeyPair keyPair1 = generator.generateKeyPair();
        PublicKey pub1 = keyPair1.getPublic();

        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_2,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .build());
        KeyPair keyPair2 = generator.generateKeyPair();
        PublicKey pub2 = keyPair2.getPublic();
        if(Arrays.equals(pub1.getEncoded(), pub2.getEncoded())) {
            fail("The same EC key pair was generated twice");
        }
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_RSA_Different_Keys(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        KeyPairGenerator generator = getRsaGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .build());
        KeyPair keyPair1 = generator.generateKeyPair();
        PublicKey pub1 = keyPair1.getPublic();

        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_2,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .build());
        KeyPair keyPair2 = generator.generateKeyPair();
        PublicKey pub2 = keyPair2.getPublic();
        if(Arrays.equals(pub1.getEncoded(), pub2.getEncoded())) {
            fail("The same RSA key pair was generated twice");
        }
    }

    @Test
    public void testGenerate_X25519_Different_Keys() throws Exception {
        KeyPairGenerator generator = getXdhGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_AGREE_KEY)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("x25519"))
                .build());
        KeyPair keyPair1 = generator.generateKeyPair();
        PublicKey pub1 = keyPair1.getPublic();

        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_2,
                KeyProperties.PURPOSE_AGREE_KEY)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("x25519"))
                .build());
        KeyPair keyPair2 = generator.generateKeyPair();
        PublicKey pub2 = keyPair2.getPublic();
        if(Arrays.equals(pub1.getEncoded(), pub2.getEncoded())) {
            fail("The same X25519 key pair was generated twice");
        }
    }

    // Note that unlike for RSA/EC, this test isn't parameterized by KeyMint type since only TEE
    // KeyMint supports ML-DSA.
    @Test
    public void testGenerate_MlDsa_Different_Keys() throws Exception {
        TestUtils.assumeMlDsaSupported(/* useStrongBox= */ false);
        KeyPairGenerator generator = getMlDsaGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .build());
        KeyPair keyPair1 = generator.generateKeyPair();
        PublicKey pub1 = keyPair1.getPublic();

        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_2,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .build());
        KeyPair keyPair2 = generator.generateKeyPair();
        PublicKey pub2 = keyPair2.getPublic();
        if(Arrays.equals(pub1.getEncoded(), pub2.getEncoded())) {
            fail("The same ML-DSA key pair was generated twice");
        }
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testRSA_Key_Quality(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        final int numKeysToGenerate = 10;
        Log.w(TAG, "Starting key quality testing");
        List<PublicKey> publicKeys = getPublicKeys(numKeysToGenerate, isStrongboxKeyMint(kmType));

        testRSA_Key_Quality_All_DifferentHelper(publicKeys);
        testRSA_Key_Quality_Not_Too_Many_ZerosHelper(publicKeys);
        // Run the GCD test after verifying all keys are distinct. (Identical keys have a trivial
        // common divisor greater than one.)
        testRSA_Key_Quality_Not_Perfect_SquareHelper(publicKeys);
        testRSA_Key_Quality_Public_Modulus_GCD_Is_One_Helper(publicKeys);
    }

    private void testRSA_Key_Quality_Not_Perfect_SquareHelper(Iterable<PublicKey> publicKeys) {
        for (PublicKey publicKey : publicKeys) {
            RSAPublicKey rsaPublicKey = (RSAPublicKey) publicKey;
            BigInteger publicModulus = rsaPublicKey.getModulus();
            BigInteger[] sqrtAndRemainder = publicModulus.sqrtAndRemainder();
            BigInteger sqrt = sqrtAndRemainder[0];
            BigInteger remainder = sqrtAndRemainder[1];
            if (remainder.equals(BigInteger.ZERO)) {
                fail("RSA key public modulus is perfect square. "
                        + HexDump.dumpHexString(publicKey.getEncoded()));
            }
        }
    }

    private void testRSA_Key_Quality_Public_Modulus_GCD_Is_One_Helper(
            Iterable<PublicKey> publicKeys) {
        // Inspired by Heninger et al 2012 ( https://factorable.net/paper.html ).

        // First, compute the product of all public moduli.
        BigInteger allProduct = BigInteger.ONE;
        for (PublicKey publicKey : publicKeys) {
            RSAPublicKey rsaPublicKey = (RSAPublicKey) publicKey;
            BigInteger publicModulus = rsaPublicKey.getModulus();
            allProduct = allProduct.multiply(publicModulus);
        }
        // There are better batch GCD algorithms (eg Bernstein 2004
        // (https://cr.yp.to/factorization/smoothparts-20040510.pdf)).
        // Since we are dealing with a small set of keys, we just use BigInteger.gcd().
        for (PublicKey publicKey : publicKeys) {
            RSAPublicKey rsaPublicKey = (RSAPublicKey) publicKey;
            BigInteger publicModulus = rsaPublicKey.getModulus();
            BigInteger gcd = allProduct.divide(publicModulus).gcd(publicModulus);

            if (!gcd.equals(BigInteger.ONE)) {
                Log.i(TAG, "Common factor found");
                Log.i(TAG, "Key: " + HexDump.dumpHexString(publicKey.getEncoded()));
                Log.i(TAG, "GCD : " + gcd.toString(16));
                fail(
                        "RSA keys have shared prime factor. Key: "
                                + HexDump.dumpHexString(publicKey.getEncoded())
                                + " GCD: "
                                + gcd.toString());
            }
        }
    }

    private List<PublicKey> getPublicKeys(int numKeysToGenerate, boolean useStrongbox)
            throws NoSuchAlgorithmException, NoSuchProviderException,
                    InvalidAlgorithmParameterException {
        List<PublicKey> publicKeys = new ArrayList<PublicKey>();
        KeyPairGenerator generator = getRsaGenerator();
        for (int i = 0; i < numKeysToGenerate; i++) {
            generator.initialize(
                    new KeyGenParameterSpec.Builder(
                                    "test" + Integer.toString(i), KeyProperties.PURPOSE_SIGN)
                            .setIsStrongBoxBacked(useStrongbox)
                            .build());
            KeyPair kp = generator.generateKeyPair();
            PublicKey pk = kp.getPublic();
            publicKeys.add(pk);
            Log.v(TAG, "Key generation round " + Integer.toString(i));
        }
        return publicKeys;
    }

    public void testRSA_Key_Quality_All_DifferentHelper(Iterable<PublicKey> publicKeys) {
        Log.d(TAG, "Testing all keys different.");
        Set<Integer> keyHashSet = new HashSet<Integer>();
        for (PublicKey pk : publicKeys) {
            int keyHash = java.util.Arrays.hashCode(pk.getEncoded());
            if (keyHashSet.contains(keyHash)) {
                fail("The same RSA key was generated twice. Key: "
                        + HexDump.dumpHexString(pk.getEncoded()));
            }
            keyHashSet.add(keyHash);
        }
    }

    public void testRSA_Key_Quality_Not_Too_Many_ZerosHelper(Iterable<PublicKey> publicKeys) {
        // For 256 random bytes, there is less than a 1 in 10^16 chance of there being 17
        // or more zero bytes.
        int maxZerosAllowed = 17;

        for (PublicKey pk : publicKeys) {
            byte[] keyBytes = pk.getEncoded();
            int zeroCount = 0;
            for (int i = 0; i < keyBytes.length; i++) {
                if (keyBytes[i] == 0x00) {
                    zeroCount++;
                }
            }
            if (zeroCount >= maxZerosAllowed) {
                fail("RSA public key has " + Integer.toString(zeroCount)
                        + " zeros. Key: " + HexDump.dumpHexString(keyBytes));
            }
        }
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_EC_ModernSpec_Defaults(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        KeyPairGenerator generator = getEcGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "EC",
                256,
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        TestUtils.assertECParameterSpecEqualsIgnoreSeedIfNotPresent(
                ECCurves.NIST_P_256_SPEC, ((ECKey) keyPair.getPrivate()).getParams());
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(256, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(keyInfo.getOrigin(),
                KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY, keyInfo.getPurposes());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertNull(keyInfo.getKeyValidityStart());
        assertNull(keyInfo.getKeyValidityForOriginationEnd());
        assertNull(keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getDigests()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_RSA_ModernSpec_Defaults(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        KeyPairGenerator generator = getRsaGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "RSA",
                2048,
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        assertEquals(RSAKeyGenParameterSpec.F4,
                ((RSAPublicKey) keyPair.getPublic()).getPublicExponent());
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(2048, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(keyInfo.getOrigin(),
                KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT,
                keyInfo.getPurposes());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertNull(keyInfo.getKeyValidityStart());
        assertNull(keyInfo.getKeyValidityForOriginationEnd());
        assertNull(keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getDigests()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
    }

    @Test
    public void testGenerate_X25519_ModernSpec_Defaults() throws Exception {
        KeyPairGenerator generator = getXdhGenerator();
        generator.initialize(
                new KeyGenParameterSpec.Builder(
                                TEST_ALIAS_1,
                                KeyProperties.PURPOSE_AGREE_KEY)
                        .setAlgorithmParameterSpec(new ECGenParameterSpec("x25519"))
                        .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "XDH",
                256,
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());

        assertEquals(256, keyInfo.getKeySize());

        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(
                keyInfo.getOrigin(), KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_AGREE_KEY, keyInfo.getPurposes());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertNull(keyInfo.getKeyValidityStart());
        assertNull(keyInfo.getKeyValidityForOriginationEnd());
        assertNull(keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getDigests()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
    }

    @Test
    public void testGenerate_MlDsa_ModernSpec_Defaults() throws Exception {
        TestUtils.assumeMlDsaSupported(/* useStrongBox= */ false);
        KeyPairGenerator generator = getMlDsaGenerator();
        generator.initialize(
                new KeyGenParameterSpec.Builder(
                                TEST_ALIAS_1,
                                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "ML-DSA",
                123, // Dummy value since the key size check should be skipped for ML-DSA.
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());

        // AndroidKeyStoreSecretKeyFactorySpi returns this placeholder value for ML-DSA since key
        // size is ignored for ML-DSA keys.
        assertEquals(-1, keyInfo.getKeySize());

        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(
                keyInfo.getOrigin(), KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY, keyInfo.getPurposes());
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertNull(keyInfo.getKeyValidityStart());
        assertNull(keyInfo.getKeyValidityForOriginationEnd());
        assertNull(keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));

        // AndroidKeyStoreKeyPairGeneratorSpi always adds DIGEST_NONE for ML-DSA keys if it is not
        // already specified in the KeyGenParameterSpec (as the sole digest).
        MoreAsserts.assertContentsInAnyOrder(
                Arrays.asList(keyInfo.getDigests()), KeyProperties.DIGEST_NONE);

        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
    }

    @Test
    public void testGenerate_EC_ModernSpec_AsCustomAsPossible() throws Exception {
        KeyPairGenerator generator = getEcGenerator();
        Date keyValidityStart = new Date(System.currentTimeMillis());
        Date keyValidityEndDateForOrigination = new Date(System.currentTimeMillis() + 1000000);
        Date keyValidityEndDateForConsumption = new Date(System.currentTimeMillis() + 10000000);

        Date certNotBefore = new Date(System.currentTimeMillis() - 1000 * 60 * 60 * 24 * 7);
        Date certNotAfter = new Date(System.currentTimeMillis() + 1000 * 60 * 60 * 24 * 7);
        BigInteger certSerialNumber = new BigInteger("12345678");
        X500Principal certSubject = new X500Principal("cn=hello");
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT)
                .setKeySize(224)
                .setDigests(KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                .setKeyValidityStart(keyValidityStart)
                .setKeyValidityForOriginationEnd(keyValidityEndDateForOrigination)
                .setKeyValidityForConsumptionEnd(keyValidityEndDateForConsumption)
                .setCertificateSerialNumber(certSerialNumber)
                .setCertificateSubject(certSubject)
                .setCertificateNotBefore(certNotBefore)
                .setCertificateNotAfter(certNotAfter)
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "EC",
                224,
                certSubject,
                certSerialNumber,
                certNotBefore,
                certNotAfter);
        TestUtils.assertECParameterSpecEqualsIgnoreSeedIfNotPresent(
                ECCurves.NIST_P_224_SPEC, ((ECKey) keyPair.getPrivate()).getParams());
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(224, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(keyInfo.getOrigin(),
                KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT,
                keyInfo.getPurposes());
        assertEquals(keyValidityStart, keyInfo.getKeyValidityStart());
        assertEquals(keyValidityEndDateForOrigination, keyInfo.getKeyValidityForOriginationEnd());
        assertEquals(keyValidityEndDateForConsumption, keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));

        List<String> actualDigests = new ArrayList<String>(Arrays.asList(keyInfo.getDigests()));
        // Keystore may have added DIGEST_NONE, to allow software digesting.
        actualDigests.remove(KeyProperties.DIGEST_NONE);
        TestUtils.assertContentsInAnyOrder(
                actualDigests, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512);

        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertEquals(0, keyInfo.getUserAuthenticationValidityDurationSeconds());
    }

    // Strongbox has more restrictions on key properties than general keystore.
    // This is a reworking of the generic test to still be as custom as possible while
    // respecting the spec constraints.
    // Test fails until the resolution of b/113276806
    @Test
    public void testGenerate_EC_ModernSpec_AsCustomAsPossibleStrongbox() throws Exception {
        if (!TestUtils.hasStrongBox(getContext())) {
            return;
        }
        KeyPairGenerator generator = getEcGenerator();
        Date keyValidityStart = new Date(System.currentTimeMillis());
        Date keyValidityEndDateForOrigination = new Date(System.currentTimeMillis() + 1000000);
        Date keyValidityEndDateForConsumption = new Date(System.currentTimeMillis() + 10000000);

        Date certNotBefore = new Date(System.currentTimeMillis() - 1000 * 60 * 60 * 24 * 7);
        Date certNotAfter = new Date(System.currentTimeMillis() + 1000 * 60 * 60 * 24 * 7);
        BigInteger certSerialNumber = new BigInteger("12345678");
        X500Principal certSubject = new X500Principal("cn=hello");
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT)
                .setKeySize(256)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setKeyValidityStart(keyValidityStart)
                .setKeyValidityForOriginationEnd(keyValidityEndDateForOrigination)
                .setKeyValidityForConsumptionEnd(keyValidityEndDateForConsumption)
                .setCertificateSerialNumber(certSerialNumber)
                .setCertificateSubject(certSubject)
                .setCertificateNotBefore(certNotBefore)
                .setCertificateNotAfter(certNotAfter)
                .setIsStrongBoxBacked(true)
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "EC",
                256,
                certSubject,
                certSerialNumber,
                certNotBefore,
                certNotAfter);
        TestUtils.assertECParameterSpecEqualsIgnoreSeedIfNotPresent(
                ECCurves.NIST_P_256_SPEC, ((ECKey) keyPair.getPrivate()).getParams());
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(256, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(keyInfo.getOrigin(),
                KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT,
                keyInfo.getPurposes());
        assertEquals(keyValidityStart, keyInfo.getKeyValidityStart());
        assertEquals(keyValidityEndDateForOrigination, keyInfo.getKeyValidityForOriginationEnd());
        assertEquals(keyValidityEndDateForConsumption, keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));

        List<String> actualDigests = new ArrayList<String>(Arrays.asList(keyInfo.getDigests()));
        // Keystore may have added DIGEST_NONE, to allow software digesting.
        actualDigests.remove(KeyProperties.DIGEST_NONE);
        TestUtils.assertContentsInAnyOrder(
                actualDigests, KeyProperties.DIGEST_SHA256);

        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertEquals(0, keyInfo.getUserAuthenticationValidityDurationSeconds());
    }

    @Test
    public void testGenerate_RSA_ModernSpec_AsCustomAsPossible() throws Exception {
        KeyPairGenerator generator = getRsaGenerator();
        Date keyValidityStart = new Date(System.currentTimeMillis());
        Date keyValidityEndDateForOrigination = new Date(System.currentTimeMillis() + 1000000);
        Date keyValidityEndDateForConsumption = new Date(System.currentTimeMillis() + 10000000);

        Date certNotBefore = new Date(System.currentTimeMillis() - 1000L * 60 * 60 * 24 * 210);
        Date certNotAfter = new Date(System.currentTimeMillis() + 1000L * 60 * 60 * 24 * 210);
        BigInteger certSerialNumber = new BigInteger("1234567890");
        X500Principal certSubject = new X500Principal("cn=hello2");
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT)
                .setAlgorithmParameterSpec(
                        new RSAKeyGenParameterSpec(3072, RSAKeyGenParameterSpec.F0))
                .setKeySize(3072)
                .setDigests(KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PSS,
                        KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setBlockModes(KeyProperties.BLOCK_MODE_ECB)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP,
                        KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                .setKeyValidityStart(keyValidityStart)
                .setKeyValidityForOriginationEnd(keyValidityEndDateForOrigination)
                .setKeyValidityForConsumptionEnd(keyValidityEndDateForConsumption)
                .setCertificateSerialNumber(certSerialNumber)
                .setCertificateSubject(certSubject)
                .setCertificateNotBefore(certNotBefore)
                .setCertificateNotAfter(certNotAfter)
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "RSA",
                3072,
                certSubject,
                certSerialNumber,
                certNotBefore,
                certNotAfter);
        assertEquals(RSAKeyGenParameterSpec.F0,
                ((RSAPublicKey) keyPair.getPublic()).getPublicExponent());
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(3072, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(keyInfo.getOrigin(),
                KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT,
                keyInfo.getPurposes());
        assertEquals(keyValidityStart, keyInfo.getKeyValidityStart());
        assertEquals(keyValidityEndDateForOrigination, keyInfo.getKeyValidityForOriginationEnd());
        assertEquals(keyValidityEndDateForConsumption, keyInfo.getKeyValidityForConsumptionEnd());

        List<String> actualDigests =
	    new ArrayList<String>(Arrays.asList(keyInfo.getDigests()));
        // Keystore may have added DIGEST_NONE, to allow software digesting.
        actualDigests.remove(KeyProperties.DIGEST_NONE);
        TestUtils.assertContentsInAnyOrder(
                actualDigests, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512);

        TestUtils.assertContentsInAnyOrder(Arrays.asList(keyInfo.getSignaturePaddings()),
                KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                KeyProperties.SIGNATURE_PADDING_RSA_PSS);
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getBlockModes()),
                KeyProperties.BLOCK_MODE_ECB);

        List<String> actualEncryptionPaddings =
                new ArrayList<String>(Arrays.asList(keyInfo.getEncryptionPaddings()));
        // Keystore may have added ENCRYPTION_PADDING_NONE, to allow software padding.
        actualEncryptionPaddings.remove(KeyProperties.ENCRYPTION_PADDING_NONE);
        TestUtils.assertContentsInAnyOrder(actualEncryptionPaddings,
                KeyProperties.ENCRYPTION_PADDING_RSA_OAEP,
                KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1);

        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertEquals(0, keyInfo.getUserAuthenticationValidityDurationSeconds());
    }

    // Strongbox has more restrictions on key properties than general keystore.
    // This is a reworking of the generic test to still be as custom as possible while
    // respecting the spec constraints.
    // Test fails until the resolution of b/113276806
    @Test
    public void testGenerate_RSA_ModernSpec_AsCustomAsPossibleStrongbox() throws Exception {
        if (!TestUtils.hasStrongBox(getContext())) {
            return;
        }
        KeyPairGenerator generator = getRsaGenerator();
        Date keyValidityStart = new Date(System.currentTimeMillis());
        Date keyValidityEndDateForOrigination = new Date(System.currentTimeMillis() + 1000000);
        Date keyValidityEndDateForConsumption = new Date(System.currentTimeMillis() + 10000000);

        Date certNotBefore = new Date(System.currentTimeMillis() - 1000L * 60 * 60 * 24 * 210);
        Date certNotAfter = new Date(System.currentTimeMillis() + 1000L * 60 * 60 * 24 * 210);
        BigInteger certSerialNumber = new BigInteger("1234567890");
        X500Principal certSubject = new X500Principal("cn=hello2");
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT)
                .setAlgorithmParameterSpec(
                        new RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4))
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PSS,
                        KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setBlockModes(KeyProperties.BLOCK_MODE_ECB)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP,
                        KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                .setKeyValidityStart(keyValidityStart)
                .setKeyValidityForOriginationEnd(keyValidityEndDateForOrigination)
                .setKeyValidityForConsumptionEnd(keyValidityEndDateForConsumption)
                .setCertificateSerialNumber(certSerialNumber)
                .setCertificateSubject(certSubject)
                .setCertificateNotBefore(certNotBefore)
                .setCertificateNotAfter(certNotAfter)
                .setIsStrongBoxBacked(true)
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "RSA",
                2048,
                certSubject,
                certSerialNumber,
                certNotBefore,
                certNotAfter);
        assertEquals(RSAKeyGenParameterSpec.F4,
                ((RSAPublicKey) keyPair.getPublic()).getPublicExponent());
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(2048, keyInfo.getKeySize());
        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(keyInfo.getOrigin(),
                KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT,
                keyInfo.getPurposes());
        assertEquals(keyValidityStart, keyInfo.getKeyValidityStart());
        assertEquals(keyValidityEndDateForOrigination, keyInfo.getKeyValidityForOriginationEnd());
        assertEquals(keyValidityEndDateForConsumption, keyInfo.getKeyValidityForConsumptionEnd());

        List<String> actualDigests =
	    new ArrayList<String>(Arrays.asList(keyInfo.getDigests()));
        // Keystore may have added DIGEST_NONE, to allow software digesting.
        actualDigests.remove(KeyProperties.DIGEST_NONE);
        TestUtils.assertContentsInAnyOrder(
                actualDigests, KeyProperties.DIGEST_SHA256);

        TestUtils.assertContentsInAnyOrder(Arrays.asList(keyInfo.getSignaturePaddings()),
                KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                KeyProperties.SIGNATURE_PADDING_RSA_PSS);
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getBlockModes()),
                KeyProperties.BLOCK_MODE_ECB);

        List<String> actualEncryptionPaddings =
                new ArrayList<String>(Arrays.asList(keyInfo.getEncryptionPaddings()));
        // Keystore may have added ENCRYPTION_PADDING_NONE, to allow software padding.
        actualEncryptionPaddings.remove(KeyProperties.ENCRYPTION_PADDING_NONE);
        TestUtils.assertContentsInAnyOrder(actualEncryptionPaddings,
                KeyProperties.ENCRYPTION_PADDING_RSA_OAEP,
                KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1);

        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertEquals(0, keyInfo.getUserAuthenticationValidityDurationSeconds());
    }

    @Test
    public void testGenerate_X25519_ModernSpec_AsCustomAsPossible() throws Exception {
        KeyPairGenerator generator = getXdhGenerator();
        Date keyValidityStart = new Date(System.currentTimeMillis());
        Date keyValidityEndDateForOrigination = new Date(System.currentTimeMillis() + 1000000);
        Date keyValidityEndDateForConsumption = new Date(System.currentTimeMillis() + 10000000);

        Date certNotBefore = new Date(System.currentTimeMillis() - 1000 * 60 * 60 * 24 * 7);
        Date certNotAfter = new Date(System.currentTimeMillis() + 1000 * 60 * 60 * 24 * 7);
        BigInteger certSerialNumber = new BigInteger("12345678");
        X500Principal certSubject = new X500Principal("cn=hello");
        generator.initialize(
                new KeyGenParameterSpec.Builder(
                                TEST_ALIAS_1,
                                KeyProperties.PURPOSE_AGREE_KEY)
                        .setAlgorithmParameterSpec(new ECGenParameterSpec("x25519"))
                        .setKeyValidityStart(keyValidityStart)
                        .setKeyValidityForOriginationEnd(keyValidityEndDateForOrigination)
                        .setKeyValidityForConsumptionEnd(keyValidityEndDateForConsumption)
                        .setCertificateSerialNumber(certSerialNumber)
                        .setCertificateSubject(certSubject)
                        .setCertificateNotBefore(certNotBefore)
                        .setCertificateNotAfter(certNotAfter)
                        .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "XDH",
                256,
                certSubject,
                certSerialNumber,
                certNotBefore,
                certNotAfter);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());

        // Key size doesn't make sense for X25519, but since the original implementation produces
        // 256, we can't update it for backwards-compatibility reasons.
        assertEquals(256, keyInfo.getKeySize());

        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(
                keyInfo.getOrigin(), KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_AGREE_KEY,
                keyInfo.getPurposes());
        assertEquals(keyValidityStart, keyInfo.getKeyValidityStart());
        assertEquals(keyValidityEndDateForOrigination, keyInfo.getKeyValidityForOriginationEnd());
        assertEquals(keyValidityEndDateForConsumption, keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getDigests()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertEquals(0, keyInfo.getUserAuthenticationValidityDurationSeconds());
    }

    @Test
    public void testGenerate_MlDsa_ModernSpec_AsCustomAsPossible() throws Exception {
        TestUtils.assumeMlDsaSupported(/* useStrongBox= */ false);
        KeyPairGenerator generator = getMlDsaGenerator();
        Date keyValidityStart = new Date(System.currentTimeMillis());
        Date keyValidityEndDateForOrigination = new Date(System.currentTimeMillis() + 1000000);
        Date keyValidityEndDateForConsumption = new Date(System.currentTimeMillis() + 10000000);

        Date certNotBefore = new Date(System.currentTimeMillis() - 1000 * 60 * 60 * 24 * 7);
        Date certNotAfter = new Date(System.currentTimeMillis() + 1000 * 60 * 60 * 24 * 7);
        BigInteger certSerialNumber = new BigInteger("12345678");
        X500Principal certSubject = new X500Principal("cn=hello");
        generator.initialize(
                new KeyGenParameterSpec.Builder(
                                TEST_ALIAS_1,
                                KeyProperties.PURPOSE_SIGN
                                        | KeyProperties.PURPOSE_VERIFY
                                        | KeyProperties.PURPOSE_ENCRYPT)
                        .setKeySize(
                                123) // Dummy value since the key size should be ignored for ML-DSA.
                        .setDigests(KeyProperties.DIGEST_NONE)
                        .setKeyValidityStart(keyValidityStart)
                        .setKeyValidityForOriginationEnd(keyValidityEndDateForOrigination)
                        .setKeyValidityForConsumptionEnd(keyValidityEndDateForConsumption)
                        .setCertificateSerialNumber(certSerialNumber)
                        .setCertificateSubject(certSubject)
                        .setCertificateNotBefore(certNotBefore)
                        .setCertificateNotAfter(certNotAfter)
                        .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "ML-DSA",
                123, // Dummy value since the key size check should be skipped for ML-DSA.
                certSubject,
                certSerialNumber,
                certNotBefore,
                certNotAfter);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());

        // AndroidKeyStoreSecretKeyFactorySpi returns this placeholder value for ML-DSA since key
        // size is ignored for ML-DSA keys.
        assertEquals(-1, keyInfo.getKeySize());

        assertEquals(TEST_ALIAS_1, keyInfo.getKeystoreAlias());
        assertOneOf(
                keyInfo.getOrigin(), KeyProperties.ORIGIN_GENERATED, KeyProperties.ORIGIN_UNKNOWN);
        assertEquals(
                KeyProperties.PURPOSE_SIGN
                        | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT,
                keyInfo.getPurposes());
        assertEquals(keyValidityStart, keyInfo.getKeyValidityStart());
        assertEquals(keyValidityEndDateForOrigination, keyInfo.getKeyValidityForOriginationEnd());
        assertEquals(keyValidityEndDateForConsumption, keyInfo.getKeyValidityForConsumptionEnd());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertContentsInAnyOrder(
                Arrays.asList(keyInfo.getDigests()), KeyProperties.DIGEST_NONE);
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
        assertFalse(keyInfo.isUserAuthenticationRequired());
        assertEquals(0, keyInfo.getUserAuthenticationValidityDurationSeconds());
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_EC_ModernSpec_UsableForTLSPeerAuth(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        KeyPairGenerator generator = getEcGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "EC",
                256,
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getDigests()),
                KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256);
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getSignaturePaddings()));
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getEncryptionPaddings()));
        assertSelfSignedCertificateSignatureVerifies(TEST_ALIAS_1);
        assertKeyPairAndCertificateUsableForTLSPeerAuthentication(TEST_ALIAS_1);
    }

    @Test
    public void testGenerate_RSA_ModernSpec_UsableForTLSPeerAuth() throws Exception {
        KeyPairGenerator generator = getRsaGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN
                        | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_DECRYPT)
                .setDigests(KeyProperties.DIGEST_NONE,
                        KeyProperties.DIGEST_SHA256,
                        KeyProperties.DIGEST_SHA512)
                .setEncryptionPaddings(
                        KeyProperties.ENCRYPTION_PADDING_NONE,
                        KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "RSA",
                2048,
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        MoreAsserts.assertEmpty(Arrays.asList(keyInfo.getBlockModes()));
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getDigests()),
                KeyProperties.DIGEST_NONE,
                KeyProperties.DIGEST_SHA256,
                KeyProperties.DIGEST_SHA512);
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getSignaturePaddings()),
                KeyProperties.SIGNATURE_PADDING_RSA_PKCS1);
        MoreAsserts.assertContentsInAnyOrder(Arrays.asList(keyInfo.getEncryptionPaddings()),
                KeyProperties.ENCRYPTION_PADDING_NONE,
                KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1);
        assertSelfSignedCertificateSignatureVerifies(TEST_ALIAS_1);
        assertKeyPairAndCertificateUsableForTLSPeerAuthentication(TEST_ALIAS_1);
    }

    // TODO: Test fingerprint-authorized and secure lock screen-authorized keys. These can't
    // currently be tested here because CTS does not require that secure lock screen is set up and
    // that at least one fingerprint is enrolled.

    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_EC_ModernSpec_KeyNotYetValid(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        KeyPairGenerator generator = getEcGenerator();
        Date validityStart = new Date(System.currentTimeMillis() + DAY_IN_MILLIS);
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setKeySize(256)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setKeyValidityStart(validityStart)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "EC",
                256,
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(validityStart, keyInfo.getKeyValidityStart());
    }

    @Test
    public void testGenerate_RSA_ModernSpec_KeyExpiredForOrigination() throws Exception {
        KeyPairGenerator generator = getRsaGenerator();
        Date originationEnd = new Date(System.currentTimeMillis() - DAY_IN_MILLIS);
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setKeySize(1024)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setKeyValidityForOriginationEnd(originationEnd)
                .build());
        KeyPair keyPair = generator.generateKeyPair();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "RSA",
                1024,
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(originationEnd, keyInfo.getKeyValidityForOriginationEnd());
    }

    @Test
    public void testGenerate_EC_ModernSpec_SupportedSizes() throws Exception {
        assertKeyGenUsingECSizeOnlyUsesCorrectCurve(224, ECCurves.NIST_P_224_SPEC);
        assertKeyGenUsingECSizeOnlyUsesCorrectCurve(256, ECCurves.NIST_P_256_SPEC);
        assertKeyGenUsingECSizeOnlyUsesCorrectCurve(384, ECCurves.NIST_P_384_SPEC);
        assertKeyGenUsingECSizeOnlyUsesCorrectCurve(521, ECCurves.NIST_P_521_SPEC);
        if (TestUtils.hasStrongBox(getContext())) {
            assertKeyGenUsingECSizeOnlyUsesCorrectCurve(256, ECCurves.NIST_P_256_SPEC, true);
        }
    }

    //TODO: Fix b/113108008 so this test will pass for strongbox.
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_EC_ModernSpec_UnsupportedSizesRejected(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        boolean useStrongbox = isStrongboxKeyMint(kmType);
        for (int keySizeBits = 0; keySizeBits <= 1024; keySizeBits++) {
            if (!useStrongbox) {
                if ((keySizeBits == 224) || (keySizeBits == 256) || (keySizeBits == 384)
                        || (keySizeBits == 521)) {
                    // Skip supported sizes
                    continue;
                }
            } else {
                // Strongbox only supports 256 bit EC key size
                if (keySizeBits == 256) {
                    continue;
                }
            }
            KeyPairGenerator generator = getEcGenerator();
            final int currentKeySizeBits = keySizeBits;  // Needed to avoid lambda capture issues.

            assertThrows(
                    "EC KeyPairGenerator initialized with unsupported key size: "
                            + currentKeySizeBits
                            + " bits",
                    InvalidAlgorithmParameterException.class,
                    () ->
                            generator.initialize(
                                    new KeyGenParameterSpec.Builder(
                                                    TEST_ALIAS_1,
                                                    KeyProperties.PURPOSE_SIGN
                                                            | KeyProperties.PURPOSE_VERIFY)
                                            .setKeySize(currentKeySizeBits)
                                            .setIsStrongBoxBacked(useStrongbox)
                                            .build()));
        }
    }

    @Test
    public void testGenerate_EC_ModernSpec_SupportedNamedCurves() throws Exception {
        assertKeyGenUsingECNamedCurveSupported("P-224", ECCurves.NIST_P_224_SPEC);
        assertKeyGenUsingECNamedCurveSupported("p-224", ECCurves.NIST_P_224_SPEC);
        assertKeyGenUsingECNamedCurveSupported("secp224r1", ECCurves.NIST_P_224_SPEC);
        assertKeyGenUsingECNamedCurveSupported("SECP224R1", ECCurves.NIST_P_224_SPEC);

        assertKeyGenUsingECNamedCurveSupported("P-256", ECCurves.NIST_P_256_SPEC);
        assertKeyGenUsingECNamedCurveSupported("p-256", ECCurves.NIST_P_256_SPEC);
        assertKeyGenUsingECNamedCurveSupported("secp256r1", ECCurves.NIST_P_256_SPEC);
        assertKeyGenUsingECNamedCurveSupported("SECP256R1", ECCurves.NIST_P_256_SPEC);
        assertKeyGenUsingECNamedCurveSupported("prime256v1", ECCurves.NIST_P_256_SPEC);
        assertKeyGenUsingECNamedCurveSupported("PRIME256V1", ECCurves.NIST_P_256_SPEC);

        if (TestUtils.hasStrongBox(getContext())) {
            assertKeyGenUsingECNamedCurveSupported("P-256", ECCurves.NIST_P_256_SPEC, true);
            assertKeyGenUsingECNamedCurveSupported("p-256", ECCurves.NIST_P_256_SPEC, true);
            assertKeyGenUsingECNamedCurveSupported("secp256r1", ECCurves.NIST_P_256_SPEC, true);
            assertKeyGenUsingECNamedCurveSupported("SECP256R1", ECCurves.NIST_P_256_SPEC, true);
            assertKeyGenUsingECNamedCurveSupported("prime256v1", ECCurves.NIST_P_256_SPEC, true);
            assertKeyGenUsingECNamedCurveSupported("PRIME256V1", ECCurves.NIST_P_256_SPEC, true);
        }

        assertKeyGenUsingECNamedCurveSupported("P-384", ECCurves.NIST_P_384_SPEC);
        assertKeyGenUsingECNamedCurveSupported("p-384", ECCurves.NIST_P_384_SPEC);
        assertKeyGenUsingECNamedCurveSupported("secp384r1", ECCurves.NIST_P_384_SPEC);
        assertKeyGenUsingECNamedCurveSupported("SECP384R1", ECCurves.NIST_P_384_SPEC);

        assertKeyGenUsingECNamedCurveSupported("P-521", ECCurves.NIST_P_521_SPEC);
        assertKeyGenUsingECNamedCurveSupported("p-521", ECCurves.NIST_P_521_SPEC);
        assertKeyGenUsingECNamedCurveSupported("secp521r1", ECCurves.NIST_P_521_SPEC);
        assertKeyGenUsingECNamedCurveSupported("SECP521R1", ECCurves.NIST_P_521_SPEC);
    }

    @Test
    public void testGenerate_RSA_ModernSpec_SupportedSizes() throws Exception {
        assertKeyGenUsingRSASizeOnlySupported(512);
        assertKeyGenUsingRSASizeOnlySupported(768);
        assertKeyGenUsingRSASizeOnlySupported(1024);
        assertKeyGenUsingRSASizeOnlySupported(2048);
        if (TestUtils.hasStrongBox(getContext())) {
            assertKeyGenUsingRSASizeOnlySupported(2048, true);
        }
        assertKeyGenUsingRSASizeOnlySupported(3072);
        assertKeyGenUsingRSASizeOnlySupported(4096);

        // The above use F4. Check that F0 is supported as well, just in case somebody is crazy
        // enough.
        assertKeyGenUsingRSAKeyGenParameterSpecSupported(new RSAKeyGenParameterSpec(
                2048, RSAKeyGenParameterSpec.F0));
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_RSA_IndCpaEnforced(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        KeyGenParameterSpec.Builder goodBuilder = new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1, KeyProperties.PURPOSE_ENCRYPT)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP,
                        KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1);
        assertKeyGenInitSucceeds("RSA", goodBuilder.build());

        // Should be fine because IND-CPA restriction applies only to encryption keys
        assertKeyGenInitSucceeds("RSA",
                TestUtils.buildUpon(goodBuilder, KeyProperties.PURPOSE_DECRYPT)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build());

        assertKeyGenInitThrowsInvalidAlgorithmParameterException("RSA",
                TestUtils.buildUpon(goodBuilder)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build());

        assertKeyGenInitSucceeds("RSA",
                TestUtils.buildUpon(goodBuilder)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(false)
                        .build());

        // Should fail because PKCS#7 padding doesn't work with RSA
        assertKeyGenInitThrowsInvalidAlgorithmParameterException("RSA",
                TestUtils.buildUpon(goodBuilder)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_PKCS7)
                        .build());
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerate_EC_IndCpaEnforced(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        KeyGenParameterSpec.Builder goodBuilder = new KeyGenParameterSpec.Builder(
                TEST_ALIAS_2, KeyProperties.PURPOSE_ENCRYPT)
                .setIsStrongBoxBacked(isStrongboxKeyMint(kmType));
        assertKeyGenInitSucceeds("EC", goodBuilder.build());

        // Should be fine because IND-CPA restriction applies only to encryption keys
        assertKeyGenInitSucceeds("EC",
                TestUtils.buildUpon(goodBuilder, KeyProperties.PURPOSE_DECRYPT)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build());

        assertKeyGenInitThrowsInvalidAlgorithmParameterException("EC",
                TestUtils.buildUpon(goodBuilder)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build());

        assertKeyGenInitSucceeds("EC",
                TestUtils.buildUpon(goodBuilder)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(false)
                        .build());
    }

    // http://b/28384942
    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testGenerateWithFarsiLocale(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        Locale defaultLocale = Locale.getDefault();
        // Note that we use farsi here because its number formatter doesn't use
        // arabic digits.
        Locale fa_IR = Locale.forLanguageTag("fa-IR");
        DecimalFormatSymbols dfs = DecimalFormatSymbols.getInstance(fa_IR);
        assertFalse('0' == dfs.getZeroDigit());

        Locale.setDefault(fa_IR);
        try {
            KeyPairGenerator keyGenerator = KeyPairGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");

            keyGenerator.initialize(new KeyGenParameterSpec.Builder(
                   TEST_ALIAS_1, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                   .setBlockModes(KeyProperties.BLOCK_MODE_ECB)
                   .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                   .setIsStrongBoxBacked(isStrongboxKeyMint(kmType))
                   .build());

            keyGenerator.generateKeyPair();
        } finally {
            Locale.setDefault(defaultLocale);
        }
    }

    private void assertKeyGenInitSucceeds(String algorithm, AlgorithmParameterSpec params)
            throws Exception {
        KeyPairGenerator generator = getGenerator(algorithm);
        generator.initialize(params);
    }

    private void assertKeyGenInitThrowsInvalidAlgorithmParameterException(
            String algorithm, AlgorithmParameterSpec params) throws Exception {
        KeyPairGenerator generator = getGenerator(algorithm);
        assertThrows(InvalidAlgorithmParameterException.class, () -> generator.initialize(params));
    }

    private void assertKeyGenUsingECSizeOnlyUsesCorrectCurve(
            int keySizeBits, ECParameterSpec expectedParams) throws Exception {
        assertKeyGenUsingECSizeOnlyUsesCorrectCurve(keySizeBits, expectedParams, false);
    }

    private void assertKeyGenUsingECSizeOnlyUsesCorrectCurve(
            int keySizeBits, ECParameterSpec expectedParams, boolean useStrongbox) throws Exception {
        KeyPairGenerator generator = getEcGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setKeySize(keySizeBits)
                .setIsStrongBoxBacked(useStrongbox)
                .build(),
                mRng);
        mRng.resetCounters();
        KeyPair keyPair = generator.generateKeyPair();
        long consumedEntropyAmountBytes = mRng.getOutputSizeBytes();
        int expectedKeySize = expectedParams.getCurve().getField().getFieldSize();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "EC",
                expectedKeySize,
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(expectedKeySize, keyInfo.getKeySize());
        TestUtils.assertECParameterSpecEqualsIgnoreSeedIfNotPresent(
                expectedParams,
                ((ECKey) keyPair.getPublic()).getParams());
        assertEquals(((keySizeBits + 7) / 8) * 8, consumedEntropyAmountBytes * 8);
    }

    private void assertKeyGenUsingECNamedCurveSupported(
            String curveName, ECParameterSpec expectedParams) throws Exception {
        assertKeyGenUsingECNamedCurveSupported(curveName, expectedParams, false);
    }
    private void assertKeyGenUsingECNamedCurveSupported(
            String curveName, ECParameterSpec expectedParams, boolean useStrongbox) throws Exception {
        KeyPairGenerator generator = getEcGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(new ECGenParameterSpec(curveName))
                .setIsStrongBoxBacked(useStrongbox)
                .build(),
                mRng);
        mRng.resetCounters();
        KeyPair keyPair = generator.generateKeyPair();
        long consumedEntropyAmountBytes = mRng.getOutputSizeBytes();
        int expectedKeySize = expectedParams.getCurve().getField().getFieldSize();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "EC",
                expectedKeySize,
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(expectedKeySize, keyInfo.getKeySize());
        TestUtils.assertECParameterSpecEqualsIgnoreSeedIfNotPresent(
                expectedParams,
                ((ECKey) keyPair.getPublic()).getParams());
        assertEquals(((expectedKeySize + 7) / 8) * 8, consumedEntropyAmountBytes * 8);
    }

    private void assertKeyGenUsingRSASizeOnlySupported(int keySizeBits) throws Exception {
        assertKeyGenUsingRSASizeOnlySupported(keySizeBits, false);
    }

    private void assertKeyGenUsingRSASizeOnlySupported(int keySizeBits, boolean useStrongbox) throws Exception {
        KeyPairGenerator generator = getRsaGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setKeySize(keySizeBits)
                .setIsStrongBoxBacked(useStrongbox)
                .build(),
                mRng);
        mRng.resetCounters();
        KeyPair keyPair = generator.generateKeyPair();
        long consumedEntropyAmountBytes = mRng.getOutputSizeBytes();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "RSA",
                keySizeBits,
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(keySizeBits, keyInfo.getKeySize());
        assertEquals(((keySizeBits + 7) / 8) * 8, consumedEntropyAmountBytes * 8);
    }

    private void assertKeyGenUsingRSAKeyGenParameterSpecSupported(
            RSAKeyGenParameterSpec spec) throws Exception {
        KeyPairGenerator generator = getRsaGenerator();
        generator.initialize(new KeyGenParameterSpec.Builder(
                TEST_ALIAS_1,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(spec)
                .build(),
                mRng);
        mRng.resetCounters();
        KeyPair keyPair = generator.generateKeyPair();
        long consumedEntropyAmountBytes = mRng.getOutputSizeBytes();
        assertGeneratedKeyPairAndSelfSignedCertificate(
                keyPair,
                TEST_ALIAS_1,
                "RSA",
                spec.getKeysize(),
                DEFAULT_CERT_SUBJECT,
                DEFAULT_CERT_SERIAL_NUMBER,
                DEFAULT_CERT_NOT_BEFORE,
                DEFAULT_CERT_NOT_AFTER);
        assertEquals(spec.getPublicExponent(),
                ((RSAPublicKey) keyPair.getPublic()).getPublicExponent());
        KeyInfo keyInfo = TestUtils.getKeyInfo(keyPair.getPrivate());
        assertEquals(spec.getKeysize(), keyInfo.getKeySize());
        assertEquals(((spec.getKeysize() + 7) / 8) * 8, consumedEntropyAmountBytes * 8);
    }

    private static void assertSelfSignedCertificateSignatureVerifies(Certificate certificate) {
        try {
            Log.i(TAG, HexDump.dumpHexString(certificate.getEncoded()));
            certificate.verify(certificate.getPublicKey());
        } catch (Exception e) {
            throw new RuntimeException("Failed to verify self-signed certificate signature", e);
        }
    }

    private void assertGeneratedKeyPairAndSelfSignedCertificate(
            KeyPair keyPair, String alias,
            String expectedKeyAlgorithm,
            int expectedKeySize,
            X500Principal expectedCertSubject,
            BigInteger expectedCertSerialNumber,
            Date expectedCertNotBefore,
            Date expectedCertNotAfter)
            throws Exception {
        assertNotNull(keyPair);
        TestUtils.assertKeyPairSelfConsistent(keyPair);
        assertEquals(expectedKeyAlgorithm, keyPair.getPublic().getAlgorithm());
        TestUtils.assertKeyStoreKeyPair(mKeyStore, alias, keyPair);

        // Key size is ignored for ML-DSA and XDH keys.
        if (!expectedKeyAlgorithm.equalsIgnoreCase("ML-DSA")
                && !expectedKeyAlgorithm.equalsIgnoreCase("XDH")) {
            TestUtils.assertKeySize(expectedKeySize, keyPair);
        }

        X509Certificate cert = (X509Certificate) mKeyStore.getCertificate(alias);
        assertTrue(Arrays.equals(keyPair.getPublic().getEncoded(),
                cert.getPublicKey().getEncoded()));
        assertX509CertificateParameters(cert,
                expectedCertSubject,
                expectedCertSerialNumber,
                expectedCertNotBefore,
                expectedCertNotAfter);
        // Assert that the certificate chain consists only of the above certificate
        MoreAsserts.assertContentsInOrder(
                Arrays.asList(mKeyStore.getCertificateChain(alias)), cert);
    }

    private void assertSelfSignedCertificateSignatureVerifies(String alias) throws Exception {
        assertSelfSignedCertificateSignatureVerifies(mKeyStore.getCertificate(alias));
    }

    private void assertKeyPairAndCertificateUsableForTLSPeerAuthentication(String alias)
            throws Exception {
        assertUsableForTLSPeerAuthentication(
                (PrivateKey) mKeyStore.getKey(alias, null),
                mKeyStore.getCertificateChain(alias));
    }

    private static void assertX509CertificateParameters(
            X509Certificate actualCert,
            X500Principal expectedSubject, BigInteger expectedSerialNumber,
            Date expectedNotBefore, Date expectedNotAfter) {
        assertEquals(expectedSubject, actualCert.getSubjectDN());
        assertEquals(expectedSubject, actualCert.getIssuerDN());
        assertEquals(expectedSerialNumber, actualCert.getSerialNumber());
        assertDateEquals(expectedNotBefore, actualCert.getNotBefore());
        assertDateEquals(expectedNotAfter, actualCert.getNotAfter());
    }

    private static void assertUsableForTLSPeerAuthentication(
            PrivateKey privateKey,
            Certificate[] certificateChain) throws Exception {
        // Set up both client and server to use the same private key + cert, and to trust that cert
        // when it's presented by peer. This exercises the use of the private key both in client
        // and server scenarios.
        X509Certificate[] x509CertificateChain = new X509Certificate[certificateChain.length];
        for (int i = 0; i < certificateChain.length; i++) {
            x509CertificateChain[i] = (X509Certificate) certificateChain[i];
        }
        TestKeyStore serverKeyStore = TestKeyStore.getServer();
        // Make the peer trust the root certificate in the chain. As opposed to making the peer
        // trust the leaf certificate, this will ensure that the whole chain verifies.
        serverKeyStore.keyStore.setCertificateEntry(
                "trusted", certificateChain[certificateChain.length - 1]);
        SSLContext serverContext = TestSSLContext.createSSLContext("TLS",
                new KeyManager[] {
                    TestKeyManager.wrap(new MyKeyManager(privateKey, x509CertificateChain))
                },
                TestKeyStore.createTrustManagers(serverKeyStore.keyStore));
        SSLContext clientContext = serverContext;

        if ("EC".equalsIgnoreCase(privateKey.getAlgorithm())
                || "ML-DSA".equalsIgnoreCase(privateKey.getAlgorithm())) {
            // As opposed to RSA (see below) EC keys are used in the same way in all cipher suites.
            // Assert that the key works with the default list of cipher suites.
            assertSSLConnectionWithClientAuth(
                    clientContext, serverContext, null, x509CertificateChain, x509CertificateChain);
        } else if ("RSA".equalsIgnoreCase(privateKey.getAlgorithm())) {
            // RSA keys are used differently between Forward Secure and non-Forward Secure cipher
            // suites. For example, RSA key exchange requires the server to decrypt using its RSA
            // private key, whereas ECDHE_RSA key exchange requires the server to sign usnig its
            // RSA private key. We thus assert that the key works with Forward Secure cipher suites
            // and that it works with non-Forward Secure cipher suites.
            List<String> fsCipherSuites = new ArrayList<String>();
            List<String> nonFsCipherSuites = new ArrayList<String>();
            for (String cipherSuite : clientContext.getDefaultSSLParameters().getCipherSuites()) {
                if (cipherSuite.contains("_ECDHE_RSA_") || cipherSuite.contains("_DHE_RSA_")) {
                    fsCipherSuites.add(cipherSuite);
                } else if (cipherSuite.contains("_RSA_WITH_")) {
                    nonFsCipherSuites.add(cipherSuite);
                }
            }
            assertFalse("No FS RSA cipher suites enabled by default", fsCipherSuites.isEmpty());
            assertFalse("No non-FS RSA cipher suites enabled", nonFsCipherSuites.isEmpty());

            // Assert that the key works with RSA Forward Secure cipher suites.
            assertSSLConnectionWithClientAuth(
                    clientContext, serverContext, fsCipherSuites.toArray(new String[0]),
                    x509CertificateChain, x509CertificateChain);
            // Assert that the key works with RSA non-Forward Secure cipher suites.
            assertSSLConnectionWithClientAuth(
                    clientContext, serverContext, nonFsCipherSuites.toArray(new String[0]),
                    x509CertificateChain, x509CertificateChain);
        } else {
            fail("Unsupported key algorithm: " + privateKey.getAlgorithm());
        }
    }

    private static void assertSSLConnectionWithClientAuth(
            SSLContext clientContext, SSLContext serverContext, String[] enabledCipherSuites,
            X509Certificate[] expectedClientCertChain, X509Certificate[] expectedServerCertChain)
            throws Exception {
        SSLServerSocket serverSocket = (SSLServerSocket) serverContext.getServerSocketFactory()
                .createServerSocket(0);
        InetAddress host = InetAddress.getLocalHost();
        int port = serverSocket.getLocalPort();
        SSLSocket client = (SSLSocket) clientContext.getSocketFactory().createSocket(host, port);

        final SSLSocket server = (SSLSocket) serverSocket.accept();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<Certificate[]> future = executor.submit(new Callable<Certificate[]>() {
            @Override
            public Certificate[] call() throws Exception {
                server.setNeedClientAuth(true);
                server.setWantClientAuth(true);
                server.startHandshake();
                return server.getSession().getPeerCertificates();
            }
        });
        executor.shutdown();
        if (enabledCipherSuites != null) {
            client.setEnabledCipherSuites(enabledCipherSuites);
        }
        client.startHandshake();
        Certificate[] usedServerCerts = client.getSession().getPeerCertificates();
        Certificate[] usedClientCerts = future.get();
        client.close();
        server.close();

        assertNotNull(usedServerCerts);
        assertEquals(Arrays.asList(expectedServerCertChain), Arrays.asList(usedServerCerts));

        assertNotNull(usedClientCerts);
        assertEquals(Arrays.asList(expectedClientCertChain), Arrays.asList(usedClientCerts));
    }

    private static class MyKeyManager extends X509ExtendedKeyManager {
        private final PrivateKey key;
        private final X509Certificate[] chain;

        public MyKeyManager(PrivateKey key, X509Certificate[] certChain) {
            this.key = key;
            this.chain = certChain;
        }

        @Override
        public String chooseClientAlias(String[] keyType, Principal[] issuers, Socket socket) {
            return "fake";
        }

        @Override
        public String chooseEngineClientAlias(String[] keyType, Principal[] issuers,
            SSLEngine engine) {
            throw new IllegalStateException();
        }

        @Override
        public String chooseServerAlias(String keyType, Principal[] issuers, Socket socket) {
            return "fake";
        }

        @Override
        public String chooseEngineServerAlias(String keyType, Principal[] issuers,
            SSLEngine engine) {
            throw new IllegalStateException();
        }

        @Override
        public X509Certificate[] getCertificateChain(String alias) {
            return chain;
        }

        @Override
        public String[] getClientAliases(String keyType, Principal[] issuers) {
            return new String[] { "fake" };
        }

        @Override
        public String[] getServerAliases(String keyType, Principal[] issuers) {
            return new String[] { "fake" };
        }

        @Override
        public PrivateKey getPrivateKey(String alias) {
            return key;
        }
    }


    private static void assertDateEquals(Date date1, Date date2) {
        assertDateEquals(null, date1, date2);
    }

    private static void assertDateEquals(String message, Date date1, Date date2) {
        SimpleDateFormat formatter = new SimpleDateFormat("dd MMM yyyy HH:mm:ss");

        String result1 = formatter.format(date1);
        String result2 = formatter.format(date2);

        assertEquals(message, result1, result2);
    }

    private KeyPairGenerator getRsaGenerator()
            throws NoSuchAlgorithmException, NoSuchProviderException {
        return getGenerator("RSA");
    }

    private KeyPairGenerator getEcGenerator()
            throws NoSuchAlgorithmException, NoSuchProviderException {
        return getGenerator("EC");
    }

    private KeyPairGenerator getXdhGenerator()
            throws NoSuchAlgorithmException, NoSuchProviderException {
        return getGenerator("XDH");
    }

    private KeyPairGenerator getEd25519Generator()
            throws NoSuchAlgorithmException, NoSuchProviderException {
        return getGenerator("Ed25519");
    }

    private KeyPairGenerator getMlDsaGenerator()
            throws NoSuchAlgorithmException, NoSuchProviderException {
        return getGenerator("ML-DSA");
    }

    private KeyPairGenerator getGenerator(String algorithm)
            throws NoSuchAlgorithmException, NoSuchProviderException {
        return KeyPairGenerator.getInstance(algorithm, "AndroidKeyStore");
    }

    private static void assertOneOf(int actual, int... expected) {
        assertOneOf(null, actual, expected);
    }

    private static void assertOneOf(String message, int actual, int... expected) {
        for (int expectedValue : expected) {
            if (actual == expectedValue) {
                return;
            }
        }
        fail(((message != null) ? message + ". " : "")
                + "Expected one of " + Arrays.toString(expected)
                + ", actual: <" + actual + ">");
    }

    private KeyGenParameterSpec.Builder getWorkingSpec(String algorithm) {
        if (algorithm.startsWith("ML-DSA")) {
            return getWorkingSpec(KeyProperties.PURPOSE_SIGN);
        } else if (algorithm.equals("XDH")) {
            return getWorkingSpec(KeyProperties.PURPOSE_AGREE_KEY);
        }
        return getWorkingSpec(0);
    }

    private KeyGenParameterSpec.Builder getWorkingSpec(@KeyProperties.PurposeEnum int purposes) {
        return new KeyGenParameterSpec.Builder(TEST_ALIAS_1, purposes);
    }

    @Test
    public void testUniquenessOfRsaKeys() throws Exception {
        KeyGenParameterSpec.Builder specBuilder = getWorkingSpec(KeyProperties.PURPOSE_SIGN)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setDigests(KeyProperties.DIGEST_SHA256);
        KeyPairGenerator generator = getRsaGenerator();
        testUniquenessOfAsymmetricKeys("RSA", "SHA256WithRSA",
                specBuilder.build(), generator);
    }

    @Test
    public void testUniquenessOfRsaKeysInStrongBox() throws Exception {
        TestUtils.assumeStrongBox();
        KeyGenParameterSpec.Builder specBuilder = getWorkingSpec(KeyProperties.PURPOSE_SIGN)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setDigests(KeyProperties.DIGEST_SHA256);
        specBuilder.setIsStrongBoxBacked(true);
        KeyPairGenerator generator = getRsaGenerator();
        testUniquenessOfAsymmetricKeys("RSA", "SHA256WithRSA",
                specBuilder.build(), generator);
    }

    @Test
    public void testUniquenessOfEcKeys() throws Exception {
        KeyGenParameterSpec.Builder specBuilder = getWorkingSpec(KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256);
        KeyPairGenerator generator = getEcGenerator();
        testUniquenessOfAsymmetricKeys("EC", "SHA256WithECDSA",
                specBuilder.build(), generator);
    }

    @Test
    public void testUniquenessOfEcKeysInStrongBox() throws Exception {
        TestUtils.assumeStrongBox();
        KeyGenParameterSpec.Builder specBuilder = getWorkingSpec(KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256);
        specBuilder.setIsStrongBoxBacked(true);
        KeyPairGenerator generator = getEcGenerator();
        testUniquenessOfAsymmetricKeys("EC", "SHA256WithECDSA",
                specBuilder.build(), generator);
    }

    @Test
    public void testUniquenessOfEd25519Keys() throws Exception {
        KeyGenParameterSpec.Builder specBuilder = getWorkingSpec(KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("ed25519"))
                .setDigests(KeyProperties.DIGEST_NONE);
        KeyPairGenerator generator = getEd25519Generator();
        testUniquenessOfAsymmetricKeys("EC", "Ed25519",
                specBuilder.build(), generator);
    }

    private void testUniquenessOfAsymmetricKeys(
            String keyAlgo, String signAlgo, KeyGenParameterSpec spec, KeyPairGenerator generator)
            throws Exception {
        byte []randomMsg = new byte[20];
        SecureRandom.getInstance("SHA1PRNG").nextBytes(randomMsg);
        byte[][] msgArr = new byte[][]{
                {},
                "message".getBytes(StandardCharsets.UTF_8),
                randomMsg
        };
        for (byte[] msg : msgArr) {
            int numberOfKeysToTest = 10;
            Set results = new HashSet();
            for (int i = 0; i < numberOfKeysToTest; i++) {
                generator.initialize(spec);
                KeyPair keyPair = generator.generateKeyPair();
                Signature signer = Signature.getInstance(signAlgo,
                        TestUtils.EXPECTED_CRYPTO_OP_PROVIDER_NAME);
                signer.initSign(keyPair.getPrivate());
                signer.update(msg);
                byte[] signature = signer.sign();
                // Add generated signature to HashSet so that only unique signatures will be
                // counted.
                results.add(new String(signature));
            }
            // Verify different signatures are generated for fixed message with all different keys
            assertEquals(TextUtils.formatSimple("%d different signatures should have been generated"
                                         + " for %d different keys over message |%s|.",
                                 numberOfKeysToTest, numberOfKeysToTest, HexEncoding.encode(msg)),
                    numberOfKeysToTest, results.size());
        }
    }

    @Test
    @Parameters(method = "kmTypes")
    @TestCaseName(value = "{method}_{0}")
    public void testUniquenessOfEcdhKeys(KmType kmType) throws Exception {
        assumeKmSupport(kmType);
        KeyPairGenerator generator = getEcGenerator();
        testUniquenessOfECAgreementKeys(generator, "secp256r1", "ECDH", isStrongboxKeyMint(kmType));
    }

    @Test
    public void testUniquenessOfX25519Keys() throws Exception {
        KeyPairGenerator generator = getXdhGenerator();
        testUniquenessOfECAgreementKeys(generator,"x25519", "XDH", false /* useStrongbox */);
    }

    private void testUniquenessOfECAgreementKeys(
            KeyPairGenerator generator, String curve, String agreeAlgo, boolean useStrongbox)
            throws Exception {
        int numberOfKeysToTest = 10;
        Set results = new HashSet();
        KeyGenParameterSpec spec = getWorkingSpec(KeyProperties.PURPOSE_AGREE_KEY)
                .setIsStrongBoxBacked(useStrongbox)
                .setAlgorithmParameterSpec(new ECGenParameterSpec(curve))
                .build();
        // Generate a local key pair
        generator.initialize(spec);
        KeyPair keyPairA = generator.generateKeyPair();

        for (int i = 0; i < numberOfKeysToTest; i++) {
            // Generate remote key
            generator.initialize(spec);
            KeyPair keyPairB = generator.generateKeyPair();
            KeyAgreement keyAgreement = KeyAgreement.getInstance(agreeAlgo,
                    EXPECTED_PROVIDER_NAME);
            keyAgreement.init(keyPairB.getPrivate());
            keyAgreement.doPhase(keyPairA.getPublic(), true);
            byte[] secret = keyAgreement.generateSecret();
            // Add generated secret to HashSet so that only unique secrets will be counted.
            results.add(new String(secret));
        }
        // Verify different key agreement secrets generated for all different keys
        assertEquals(TextUtils.formatSimple("%d different secrets should have been generated for "
                + "%d different keys.", numberOfKeysToTest, numberOfKeysToTest),
                numberOfKeysToTest, results.size());
    }
}
