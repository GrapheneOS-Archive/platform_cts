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
import android.content.pm.SignedPackageWithMetadata
import android.os.BadParcelableException
import android.os.Bundle
import android.os.Parcel
import android.os.allowlist.SignedPackageWithMetadataMultiMap
import android.permission.flags.Flags
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
class SignedPackageWithMetadataMultiMapTest {

    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    fun testParceling_valid() {
        val pkg1 = SignedPackageWithMetadata(SignedPackage("pkg1", byteArrayOf(1)), Bundle.EMPTY)
        val pkg2 = SignedPackageWithMetadata(SignedPackage("pkg2", byteArrayOf(2)), Bundle.EMPTY)
        val map = mapOf(pkg1 to listOf(pkg2))
        val original = SignedPackageWithMetadataMultiMap(map)

        val parceled = parcelAndUnparcel(original)

        assertThat(parceled.map).isEqualTo(map)
    }

    @Test
    fun testParceling_negativeSize_throwsBadParcelableException() {
        val parcel = Parcel.obtain()
        try {
            parcel.writeInt(-1)
            parcel.setDataPosition(0)

            assertThrows(BadParcelableException::class.java) {
                SignedPackageWithMetadataMultiMap.CREATOR.createFromParcel(parcel)
            }
        } finally {
            parcel.recycle()
        }
    }

    private fun parcelAndUnparcel(
        original: SignedPackageWithMetadataMultiMap
    ): SignedPackageWithMetadataMultiMap {
        val parcel = Parcel.obtain()
        return try {
            original.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            SignedPackageWithMetadataMultiMap.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }
}
