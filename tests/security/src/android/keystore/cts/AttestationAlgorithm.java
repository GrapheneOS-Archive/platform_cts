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

package android.keystore.cts;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.security.keystore.KeyProperties;
import androidx.test.platform.app.InstrumentationRegistry;
import java.security.Provider;
import java.security.Provider.Service;
import java.security.Security;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Algorithm families for keys that can be attested (i.e. asymmetric algorithms).
 *
 * <p>Some of these algorithms have multiple variants. However, the only goal of the tests that use
 * this enum is to check that attestation works correctly for each algorithm family supported by
 * KeyMint and Keystore. Exhaustive testing of all algorithm variants is done separately,
 * independently of attestation.
 */
public enum AttestationAlgorithm {
    RSA(
            KeyProperties.KEY_ALGORITHM_RSA,
            "RSA",
            KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY),
    ECDSA(
            KeyProperties.KEY_ALGORITHM_EC,
            "ECDSA",
            KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY),
    ECDH(KeyProperties.KEY_ALGORITHM_EC, "ECDH", KeyProperties.PURPOSE_AGREE_KEY),
    ED25519(
            KeyProperties.KEY_ALGORITHM_EC,
            "Ed25519",
            KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY),
    XDH(KeyProperties.KEY_ALGORITHM_XDH, "XDH", KeyProperties.PURPOSE_AGREE_KEY),
    ML_DSA(
            KeyProperties.KEY_ALGORITHM_ML_DSA_65,
            "MLDSA",
            KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY);

    /** Algorithm name used to instantiate KeyPairGenerator. */
    private final String mAlgorithm;

    /**
     * Algorithm name used in test names. "Sanitized" because JUnitParamsRunner doesn't handle
     * hyphens in test names.
     */
    private final String mSanitizedName;

    /** Key purpose(s) used when generating key pair for attestation testing. */
    private final int mKeyPurposes;

    AttestationAlgorithm(String algorithm, String sanitizedName, int keyPurposes) {
        mAlgorithm = algorithm;
        mSanitizedName = sanitizedName;
        mKeyPurposes = keyPurposes;
    }

    public String getAlgorithm() {
        return mAlgorithm;
    }

    public String getSanitizedName() {
        return mSanitizedName;
    }

    public int getKeyPurposes() {
        return mKeyPurposes;
    }

    public static Set<AttestationAlgorithm> fromAlgorithmName(String algorithm) {
        String algUpper = algorithm.toUpperCase(Locale.US);
        if (algUpper.contains("RSA")) {
            return Set.of(RSA);
        } else if (algUpper.equals("EC")) {
            return Set.of(ECDSA, ECDH);
        } else if (algUpper.equals("ED25519")) {
            return Set.of(ED25519);
        } else if (algUpper.equals("XDH")) {
            return Set.of(XDH);
        } else if (algUpper.startsWith("ML-DSA")) {
            return Set.of(ML_DSA);
        } else {
            throw new IllegalArgumentException("Unsupported algorithm: " + algUpper);
        }
    }

    public static void checkAlgorithmSupported(
            AttestationAlgorithm algorithm, boolean useStrongBox) {
        if (useStrongBox) {
            switch (algorithm) {
                case RSA, ECDSA, ECDH -> {}
                case ML_DSA, ED25519, XDH ->
                        assumeFalse("StrongBox KeyMint does not support " + algorithm, true);
            }
        } else {
            Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            PackageManager pm = context.getPackageManager();
            switch (algorithm) {
                case RSA, ECDSA, ECDH -> {}
                case ML_DSA ->
                        assumeTrue(
                                "TEE KeyMint does not support ML-DSA (requires KeyMint v5+)",
                                pm.hasSystemFeature(PackageManager.FEATURE_HARDWARE_KEYSTORE, 500));
                case ED25519, XDH ->
                        assumeTrue(
                                "TEE KeyMint does not support " + algorithm.getSanitizedName()
                                        + " (requires KeyMint v2+)",
                                pm.hasSystemFeature(PackageManager.FEATURE_HARDWARE_KEYSTORE, 200));
            }
        }
    }

    /**
     * Returns test parameters for JUnitParamsRunner tests. Each parameter set consists of a
     * sanitized algorithm name (to be used in the test name) and an {@link AttestationAlgorithm}
     * instance.
     */
    public static Object[] getTestParameters() {
        Provider provider = Security.getProvider("AndroidKeyStore");
        assertNotNull(provider);
        Set<AttestationAlgorithm> algorithms = new HashSet<>();
        for (Service service : provider.getServices()) {
            if ("KeyPairGenerator".equalsIgnoreCase(service.getType())) {
                algorithms.addAll(fromAlgorithmName(service.getAlgorithm()));
            }
        }

        List<Object[]> testParams = new ArrayList<>();
        for (AttestationAlgorithm algorithm : algorithms) {
            testParams.add(new Object[] {algorithm.getSanitizedName(), algorithm});
        }
        return testParams.toArray(new Object[0][0]);
    }
}
