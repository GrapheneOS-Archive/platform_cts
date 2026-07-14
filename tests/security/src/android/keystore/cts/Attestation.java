/*
 * Copyright (C) 2016 The Android Open Source Project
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

import com.google.common.base.CharMatcher;
import com.google.common.collect.ImmutableSet;
import com.google.common.io.BaseEncoding;

import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.Set;

import co.nstant.in.cbor.CborException;

/**
 * Parses an attestation certificate and provides an easy-to-use interface for examining the
 * contents.
 */
public abstract class Attestation {
    // OID for the EAT variant of the Android attestation extension. The corresponding OCTET
    // STRING holds an EAT-encoded attestation record.
    static final String EAT_OID = "1.3.6.1.4.1.11129.2.1.25";

    // OID for the Pixel Production state extension. The corresponding OCTET STRING holds an ASN.1
    // DER-encoded ENUMERATED value. 0:UNKNOWN, 1:NOT_PRODUCTION, 2:PRODUCTION
    static final String PIXEL_PROD_OID = "1.3.6.1.4.1.11129.2.1.59";

    // OID for the Android attestation extension.  The corresponding OCTET_STRING holds
    // an ASN.1 DER-encoded KeyDescription as described in
    // hardware/interfaces/security/keymint/aidl/android/hardware/security/keymint/KeyCreationResult.aidl
    static final String ASN1_OID = "1.3.6.1.4.1.11129.2.1.17";

    // OID for the standard key usage extension.  The corresponding OCTET STRING holds
    // an ASN.1 DER-encoded KeyUsage as described in section 4.2.1.3 of RFC 5280.
    static final String KEY_USAGE_OID = "2.5.29.15"; // Standard key usage extension.

    // The following extension OIDs are acceptable to appear as critical extensions in an
    // attestation certificate.
    static final Set<String> ALLOWED_CRITICAL_OIDS =
            Collections.unmodifiableSet(Set.of(KEY_USAGE_OID));

    // The following extension OIDs are acceptable to appear as non-critical extensions in an
    // attestation certificate.
    //
    // OEMs that want additional entries to be included in this set should provide:
    // - The OID value for the extension.
    // - The schema for the associated data.
    // - An example certificate that includes the extension.
    //
    // OEM extensions should not include device-specific identifiers.
    static final Set<String> ALLOWED_NON_CRITICAL_OIDS =
            Collections.unmodifiableSet(Set.of(ASN1_OID, EAT_OID, PIXEL_PROD_OID));

    static final String CRL_DP_OID = "2.5.29.31"; // Standard CRL Distribution Points extension.

    public static final int KM_SECURITY_LEVEL_SOFTWARE = 0;
    public static final int KM_SECURITY_LEVEL_TRUSTED_ENVIRONMENT = 1;
    public static final int KM_SECURITY_LEVEL_STRONG_BOX = 2;

    // Known KeyMaster/KeyMint versions. This is the version number
    // which appear in the keymasterVersion field.
    public static final int KM_VERSION_KEYMASTER_1 = 10;
    public static final int KM_VERSION_KEYMASTER_1_1 = 11;
    public static final int KM_VERSION_KEYMASTER_2 = 20;
    public static final int KM_VERSION_KEYMASTER_3 = 30;
    public static final int KM_VERSION_KEYMASTER_4 = 40;
    public static final int KM_VERSION_KEYMASTER_4_1 = 41;
    public static final int KM_VERSION_KEYMINT_1 = 100;
    public static final int KM_VERSION_KEYMINT_2 = 200;
    public static final int KM_VERSION_KEYMINT_3 = 300;
    public static final int KM_VERSION_KEYMINT_4 = 400;

    int attestationVersion;
    int keymasterVersion;
    int keymasterSecurityLevel;
    byte[] attestationChallenge;
    byte[] uniqueId;
    AuthorizationList softwareEnforced;
    AuthorizationList hardwareEnforced;
    Set<String> unexpectedExtensionOids;

    /**
     * Constructs an {@code Attestation} object from the provided {@link X509Certificate},
     * extracting the attestation data from the attestation extension.
     *
     * <p>This method ensures that at most one attestation extension is included in the certificate.
     *
     * @throws CertificateParsingException if the certificate does not contain a properly-formatted
     *     attestation extension, if it contains multiple attestation extensions, or if the
     *     attestation extension can not be parsed.
     */

    public static Attestation loadFromCertificate(X509Certificate x509Cert)
            throws CertificateParsingException {
        return Attestation.loadFromCertificate(x509Cert, true);
    }
    public static Attestation loadFromCertificate(X509Certificate x509Cert, boolean strictParsing)
            throws CertificateParsingException {
        if (x509Cert.getExtensionValue(EAT_OID) == null
                && x509Cert.getExtensionValue(ASN1_OID) == null) {
            throw new CertificateParsingException("No attestation extensions found");
        }
        if (x509Cert.getExtensionValue(EAT_OID) != null) {
            if (x509Cert.getExtensionValue(ASN1_OID) != null) {
                throw new CertificateParsingException("Multiple attestation extensions found");
            }
            try {
                return new EatAttestation(x509Cert);
            } catch (CborException cbe) {
                throw new CertificateParsingException("Unable to parse EAT extension", cbe);
            }
        }
        Attestation attestation = new Asn1Attestation(x509Cert, strictParsing);
        if (x509Cert.getExtensionValue(CRL_DP_OID) != null
                && attestation.getKeymasterVersion() >= KM_VERSION_KEYMINT_3) {
            throw new CertificateParsingException(
                    "CRL Distribution Points extension found in leaf certificate.");
        }
        return attestation;
    }

    Attestation(X509Certificate x509Cert) {
        unexpectedExtensionOids = retrieveUnexpectedExtensionOids(x509Cert);
    }

    public static String securityLevelToString(int attestationSecurityLevel) {
        switch (attestationSecurityLevel) {
            case KM_SECURITY_LEVEL_SOFTWARE:
                return "Software";
            case KM_SECURITY_LEVEL_TRUSTED_ENVIRONMENT:
                return "TEE";
            case KM_SECURITY_LEVEL_STRONG_BOX:
                return "StrongBox";
            default:
                return "Unkown";
        }
    }

    public int getAttestationVersion() {
        return attestationVersion;
    }

    public abstract int getAttestationSecurityLevel();

    public abstract RootOfTrust getRootOfTrust();

    // Returns one of the KM_VERSION_* values define above.
    public int getKeymasterVersion() {
        return keymasterVersion;
    }

    public int getKeymasterSecurityLevel() {
        return keymasterSecurityLevel;
    }

    public byte[] getAttestationChallenge() {
        return attestationChallenge;
    }

    public byte[] getUniqueId() {
        return uniqueId;
    }

    public AuthorizationList getSoftwareEnforced() {
        return softwareEnforced;
    }

    public AuthorizationList getHardwareEnforced() {
        return hardwareEnforced;
    }

    public Set<String> getUnexpectedExtensionOids() {
        return unexpectedExtensionOids;
    }

    @Override
    public String toString() {
        StringBuilder s = new StringBuilder();
        s.append("Extension type: " + getClass());
        s.append("\nAttest version: " + attestationVersion);
        s.append("\nAttest security: " + securityLevelToString(getAttestationSecurityLevel()));
        s.append("\nKM version: " + keymasterVersion);
        s.append("\nKM security: " + securityLevelToString(keymasterSecurityLevel));

        s.append("\nChallenge");
        String stringChallenge =
                attestationChallenge != null ? new String(attestationChallenge) : "null";
        if (CharMatcher.ascii().matchesAllOf(stringChallenge)) {
            s.append(": [" + stringChallenge + "]");
        } else {
            s.append(" (base64): [" + BaseEncoding.base64().encode(attestationChallenge) + "]");
        }
        if (uniqueId != null) {
            s.append("\nUnique ID (base64): [" + BaseEncoding.base64().encode(uniqueId) + "]");
        }

        s.append("\n-- Software enforced --");
        s.append(softwareEnforced);
        s.append("\n-- Hardware enforced --");
        s.append(hardwareEnforced);

        return s.toString();
    }

    Set<String> retrieveUnexpectedExtensionOids(X509Certificate x509Cert) {
        return new ImmutableSet.Builder<String>()
                .addAll(
                        x509Cert.getCriticalExtensionOIDs().stream()
                                .filter(s -> !ALLOWED_CRITICAL_OIDS.contains(s))
                                .iterator())
                .addAll(
                        x509Cert.getNonCriticalExtensionOIDs().stream()
                                .filter(s -> !ALLOWED_NON_CRITICAL_OIDS.contains(s))
                                .iterator())
                .build();
    }
}
