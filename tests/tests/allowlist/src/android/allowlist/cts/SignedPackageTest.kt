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
package android.allowlist.cts

import android.content.pm.SignedPackage
import android.permission.flags.Flags
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import java.util.Collections.nCopies
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
class SignedPackageTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @ApiTest(apis = ["android.content.pm.SignedPackage#isWildcardPackageName"])
    @Test
    fun testIsWildcardPackageName_wildcard_returnsTrue() {
        val signedPackage = SignedPackage("*", null)
        assertThat(signedPackage.isWildcardPackageName).isTrue()
    }

    @ApiTest(apis = ["android.content.pm.SignedPackage#isWildcardPackageName"])
    @Test
    fun testIsWildcardPackageName_normalPackage_returnsFalse() {
        val signedPackage = SignedPackage("test.package", byteArrayOf(0x1))
        assertThat(signedPackage.isWildcardPackageName).isFalse()
    }

    @ApiTest(apis = ["android.content.pm.SignedPackage#createWithCertificateDigestHistory"])
    @Test
    fun testCreateWithCertificateDigestHistory_validHistory_returnsSignedPackage() {
        val certHistory = listOf(byteArrayOf(0x1), byteArrayOf(0x2))
        val signedPackage = SignedPackage.createWithCertificateDigestHistory(
            "test.package.certhistory",
            certHistory
        )

        assertThat(signedPackage.packageName).isEqualTo("test.package.certhistory")
        assertThat(signedPackage.certificateDigestHistory).isEqualTo(certHistory)
        // Verify it sets the most recent digest (last element in the list) correctly
        assertThat(signedPackage.certificateDigest).isEqualTo(byteArrayOf(0x2))
        assertThat(signedPackage.hasCertificateDigest()).isTrue()
        assertThat(signedPackage.isWildcardPackageName).isFalse()
    }

    @ApiTest(apis = ["android.content.pm.SignedPackage#createWithCertificateDigestHistory"])
    @Test
    fun testCreateWithCertificateDigestHistory_emptyHistory_throwsException() {
        assertThrows(IllegalArgumentException::class.java) {
            SignedPackage.createWithCertificateDigestHistory("test.package", emptyList())
        }
    }

    @ApiTest(apis = ["android.content.pm.SignedPackage#createWithCertificateDigestHistory"])
    @Test
    fun testCreateWithCertificateDigestHistory_nullHistory_returnsSignedPackage() {
        val signedPackage = SignedPackage.createWithCertificateDigestHistory("test.package", null)

        assertThat(signedPackage.packageName).isEqualTo("test.package")
        assertThat(signedPackage.certificateDigestHistory).isNull()
        assertThat(signedPackage.hasCertificateDigest()).isFalse()
        assertThat(signedPackage.isWildcardPackageName).isFalse()
    }

    @ApiTest(apis = ["android.content.pm.SignedPackage#createWithCertificateDigestHistory"])
    @Test
    fun testCreateWithCertificateDigestHistory_maxSize128_returnsSignedPackage() {
        val maxHistory = nCopies(128, byteArrayOf(0x1))
        val signedPackage = SignedPackage.createWithCertificateDigestHistory(
            "test.package",
            maxHistory
        )
        assertThat(signedPackage.certificateDigestHistory).hasSize(128)
    }

    @ApiTest(apis = ["android.content.pm.SignedPackage#createWithCertificateDigestHistory"])
    @Test
    fun testCreateWithCertificateDigestHistory_absurdSize_throwsException() {
        // Use an absurd number so the limit can be raised in the future without breaking this test
        val largeHistory = nCopies(Int.MAX_VALUE, byteArrayOf(0x1))
        assertThrows(IllegalArgumentException::class.java) {
            SignedPackage.createWithCertificateDigestHistory("test.package", largeHistory)
        }
    }

    @ApiTest(apis = ["android.content.pm.SignedPackage#createWithCertificateDigestHistory"])
    @Test
    fun testCreateWithCertificateDigestHistory_containsNullDigest_throwsException() {
        // Cast is used to bypass Kotlin's null safety to test the Java implementation's null check
        @Suppress("UNCHECKED_CAST")
        val historyWithNull = listOf(byteArrayOf(0x1), null) as List<ByteArray>
        assertThrows(IllegalArgumentException::class.java) {
            SignedPackage.createWithCertificateDigestHistory("test.package", historyWithNull)
        }
    }

    @ApiTest(apis = ["android.content.pm.SignedPackage#createWithCertificateDigestHistory"])
    @Test
    fun testCreateWithCertificateDigestHistory_wildcardPackage_returnsSignedPackage() {
        val certHistory = listOf(byteArrayOf(0x1))
        val signedPackage = SignedPackage.createWithCertificateDigestHistory("*", certHistory)

        assertThat(signedPackage.isWildcardPackageName).isTrue()
        assertThat(signedPackage.certificateDigestHistory).isEqualTo(certHistory)
    }
}
