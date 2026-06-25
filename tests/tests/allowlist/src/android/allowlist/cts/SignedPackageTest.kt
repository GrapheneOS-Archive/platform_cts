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
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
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
}
