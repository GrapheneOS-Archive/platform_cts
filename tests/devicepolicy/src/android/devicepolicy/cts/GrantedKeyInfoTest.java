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

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.security.GrantedKeyInfo;

import androidx.test.filters.SmallTest;

import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.ApiTest;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayInputStream;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

@SmallTest
@RunWith(BedsteadJUnit4.class)
@RequireFlagsEnabled(android.security.Flags.FLAG_ENABLE_DEVICE_CERTIFICATES)
public final class GrantedKeyInfoTest {

    private static final String ALIAS = "test_alias";
    private static final String TEST_CERT =
            "MIIC/zCCAeegAwIBAgIUIBTZDCrDgZnJNKmmTHEpwObHfcQwDQYJKoZIhvcNAQEL\n"
                    + "BQAwDzENMAsGA1UEAwwEdGVzdDAeFw0yNjA3MjIyMTMyMTNaFw0yNzA3MjIyMTMy\n"
                    + "MTNaMA8xDTALBgNVBAMMBHRlc3QwggEiMA0GCSqGSIb3DQEBAQUAA4IBDwAwggEK\n"
                    + "AoIBAQC028j11TE4c5meZxXpn3h+ilmw+VMG9o7UHlyyqipIv0rc3OTVipjCiMyi\n"
                    + "pxDZqEdtjN82UIK+F29q9p+DsZf6MsISQKUi4ui8uGGmn7nZyu2wSVAnPguVxWpC\n"
                    + "tFi3LKic/rWR97hluYaqIHeUByvUEY5cszvquQKrJRr41uHi43u1Qg8hPmexTmGC\n"
                    + "I2qtTkdkeZ4/YumlYiK0oMuzRzkvQdk8Lz/33oTtukm3ChgpOEN6lgl1tj0hTpgG\n"
                    + "TSGB+3DOA85+KCuRD5kI4eXLHEXjPZLwxV7Pjc9bZvzYAz0gAtrx6B5OQtKfWPXk\n"
                    + "H+iWzwq6VR7Cxqh3wQHUOclm6mIrAgMBAAGjUzBRMB0GA1UdDgQWBBTly9+e5P5n\n"
                    + "mMV1y9YGamUwUjmiajAfBgNVHSMEGDAWgBTly9+e5P5nmMV1y9YGamUwUjmiajAP\n"
                    + "BgNVHRMBAf8EBTADAQH/MA0GCSqGSIb3DQEBCwUAA4IBAQBkV+H3R1TPmn6WZ5/U\n"
                    + "XYeTd4FCi2fCvX7cqlMMqYJZcYFU2siodAdkqZPTRA4bfzct7roUW0pl9HNMUT3Y\n"
                    + "A/HttC8zFkAt3k8h11vVe9y9E+I4Y1/S79SM8o8NFsyHd0jwF+JwP28fdMSJ8qky\n"
                    + "Xb2Sv1ds8XVpdZgTbOagjdl88Rp7rG0UBELLt4fu0nPVjpR5i62xQbSOppN8R2bG\n"
                    + "3R5NpzKeHB3b4ukjAodRBmtJ38Kq28go6bDB4AQV+w36H0T7uSnDqyw7DFd1eLeV\n"
                    + "yCwgPe+6OBpOCQslrCLcrj4/WcUp3y3aQEi48dFkMolt8OD21cWhjvvkLbBHsgF8\n"
                    + "iSAe\n";

    private static final String TEST_CERT_WITH_HEADER_FOOTER =
            "-----BEGIN CERTIFICATE-----\n" + TEST_CERT + "-----END CERTIFICATE-----";
    private static final byte[] TEST_CERT_BYTES = TEST_CERT_WITH_HEADER_FOOTER.getBytes();

    private static final X509Certificate CERTIFICATE;

    static {
        try {
            CERTIFICATE =
                    (X509Certificate)
                            CertificateFactory.getInstance("X.509")
                                    .generateCertificate(new ByteArrayInputStream(TEST_CERT_BYTES));
        } catch (Exception e) {
            throw new RuntimeException("Failed to load certificate", e);
        }
    }

    @Test
    @ApiTest(
            apis = {
                "android.security.GrantedKeyInfo#GrantedKeyInfo",
                "android.security.GrantedKeyInfo#getAlias",
                "android.security.GrantedKeyInfo#getCertificate"
            })
    public void constructor_validAliasAndCertificate_success() {
        GrantedKeyInfo info = new GrantedKeyInfo(ALIAS, CERTIFICATE);

        assertThat(info.getAlias()).isEqualTo(ALIAS);
        assertThat(info.getCertificate()).isEqualTo(CERTIFICATE);
    }

    @Test
    @ApiTest(
            apis = {
                "android.security.GrantedKeyInfo#GrantedKeyInfo",
                "android.security.GrantedKeyInfo#getAlias",
                "android.security.GrantedKeyInfo#getCertificate"
            })
    public void constructor_validAliasAndNullCertificate_success() {
        GrantedKeyInfo info = new GrantedKeyInfo(ALIAS, /* certificate= */ null);

        assertThat(info.getAlias()).isEqualTo(ALIAS);
        assertThat(info.getCertificate()).isNull();
    }

    @Test
    @ApiTest(apis = {"android.security.GrantedKeyInfo#GrantedKeyInfo"})
    public void constructor_nullAlias_throwsNullPointerException() {
        assertThrows(
                NullPointerException.class,
                () -> new GrantedKeyInfo(/* alias= */ null, CERTIFICATE));
    }
}
