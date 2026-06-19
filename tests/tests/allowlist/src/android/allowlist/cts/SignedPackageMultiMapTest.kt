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
import android.os.BadParcelableException
import android.os.Parcel
import android.os.allowlist.SignedPackageMultiMap
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class SignedPackageMultiMapTest {

    @Test
    fun testParceling_valid() {
        val pkg1 = SignedPackage("pkg1", byteArrayOf(1))
        val pkg2 = SignedPackage("pkg2", byteArrayOf(2))
        val map = mapOf(pkg1 to listOf(pkg2))
        val original = SignedPackageMultiMap(map)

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
                SignedPackageMultiMap.CREATOR.createFromParcel(parcel)
            }
        } finally {
            parcel.recycle()
        }
    }

    private fun parcelAndUnparcel(original: SignedPackageMultiMap): SignedPackageMultiMap {
        val parcel = Parcel.obtain()
        return try {
            original.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            SignedPackageMultiMap.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }
}
