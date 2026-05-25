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

package android.input.cts

import android.hardware.input.UriSystemAction
import android.net.Uri
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.compatibility.common.util.ApiTest
import com.android.hardware.input.Flags.FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION
import com.google.common.testing.EqualsTester
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(FLAG_ENABLE_POEM_INPUT_CUSTOMIZATION)
class UriSystemActionTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val testUri = Uri.parse("https://www.google.com")

    @Test
    @ApiTest(
        apis = [
            "android.hardware.input.UriSystemAction#getType",
            "android.hardware.input.UriSystemAction#getUri",
        ]
    )
    fun testUriSystemAction_validCreationAndFields() {
        val action = UriSystemAction(
            UriSystemAction.URI_SYSTEM_ACTION_TYPE_OPEN_URL,
            testUri
        )

        assertThat(action.type).isEqualTo(UriSystemAction.URI_SYSTEM_ACTION_TYPE_OPEN_URL)
        assertThat(action.uri).isEqualTo(testUri)
    }

    @Test
    fun testUriSystemAction_invalidActionTypeValidation() {
        assertThrows(IllegalArgumentException::class.java) {
            UriSystemAction(0, testUri)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UriSystemAction(-1, testUri)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UriSystemAction(1000, testUri)
        }
    }

    @Test
    fun testUriSystemAction_equalsAndHashCode() {
        val testUri2 = Uri.parse(
            "content://com.android.externalstorage.documents/document/primary%3ADownload"
        )

        val action1 = UriSystemAction(
            UriSystemAction.URI_SYSTEM_ACTION_TYPE_OPEN_FILE,
            testUri
        )

        val action2 = UriSystemAction(
            UriSystemAction.URI_SYSTEM_ACTION_TYPE_OPEN_FILE,
            testUri
        )

        val actionDiffType = UriSystemAction(
            UriSystemAction.URI_SYSTEM_ACTION_TYPE_OPEN_URL,
            testUri
        )

        val actionDiffData = UriSystemAction(
            UriSystemAction.URI_SYSTEM_ACTION_TYPE_OPEN_FILE,
            testUri2
        )

        EqualsTester()
            .addEqualityGroup(action1, action2)
            .addEqualityGroup(actionDiffType)
            .addEqualityGroup(actionDiffData)
            .testEquals()
    }
}
