/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.companion.cts.core

import android.companion.AssociationInfo
import android.companion.AssociationRequest.DEVICE_PROFILE_WATCH
import android.companion.AssociationRequest.PERMISSION_GROUP_NEARBY
import android.companion.CompanionDeviceManager.TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION
import android.companion.CompanionDeviceManager.TRUST_TYPE_PROACTIVE_ASSISTANCE
import android.companion.CompanionDeviceManager.TRUST_TYPE_SCREEN_AUTOMATION
import android.companion.Flags
import android.companion.cts.common.MAC_ADDRESS_A
import android.companion.cts.common.MAC_ADDRESS_B
import android.platform.test.annotations.AppModeFull
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

import java.util.UUID

/**
 * Test [android.companion.AssociationInfo.Builder].
 *
 * Run: atest CtsCompanionDeviceManagerCoreTestCases:AssociationInfoBuilderTest
 */
@AppModeFull(reason = "CompanionDeviceManager APIs are not available to the instant apps.")
@RunWith(AndroidJUnit4::class)
class AssociationInfoBuilderTest : CoreTestBase() {
    @Test
    fun test_setters() = with(targetApp) {
        associate(MAC_ADDRESS_A)

        var associationInfo = cdm.myAssociations[0]
        var currentTime = System.currentTimeMillis()

        var newAssociationInfo = AssociationInfo.Builder(associationInfo).apply {
            setDeviceProfile(DEVICE_PROFILE_WATCH)
            setSelfManaged(true)
            setDisplayName(DISPLAY_NAME)
            setLastTimeConnected(currentTime)
            setTimeApproved(currentTime)
            setDeviceMacAddress(MAC_ADDRESS_B)
            setExtraPermissions(setOf(PERMISSION_GROUP_NEARBY))
            if (Flags.supportAiAgent()) {
                setRemoteAiAgentSupported(true)
            }
            if (Flags.trustPairing()) {
                setTrustTypes(intArrayOf(TRUST_TYPE_SCREEN_AUTOMATION, TRUST_TYPE_PROACTIVE_ASSISTANCE, TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION))
                setAssociationToken(ASSOCIATION_TOKEN)
            }
        }.build()

        assertEquals(actual = newAssociationInfo.deviceProfile, expected = DEVICE_PROFILE_WATCH)
        assertEquals(actual = newAssociationInfo.displayName, expected = DISPLAY_NAME)
        assertEquals(actual = newAssociationInfo.lastTimeConnectedMs, expected = currentTime)
        assertEquals(actual = newAssociationInfo.timeApprovedMs, expected = currentTime)
        assertEquals(actual = newAssociationInfo.deviceMacAddress, expected = MAC_ADDRESS_B)
        assertEquals(
            actual = newAssociationInfo.extraPermissions,
            expected = setOf(PERMISSION_GROUP_NEARBY)
        )
        assertTrue(newAssociationInfo.isSelfManaged)
        if (Flags.supportAiAgent()) {
            assertTrue(newAssociationInfo.isRemoteAiAgentSupported)
        }
        if (Flags.trustPairing()) {
            assertTrue(newAssociationInfo.trustTypes.contentEquals(intArrayOf(TRUST_TYPE_SCREEN_AUTOMATION, TRUST_TYPE_PROACTIVE_ASSISTANCE, TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION)))
            assertEquals(actual = newAssociationInfo.associationToken, expected = ASSOCIATION_TOKEN)
        }
    }

    companion object {
        private const val DISPLAY_NAME = "My Device"
        private val ASSOCIATION_TOKEN = UUID.fromString("12345678-1234-1234-1234-123456789abc")
    }
}
