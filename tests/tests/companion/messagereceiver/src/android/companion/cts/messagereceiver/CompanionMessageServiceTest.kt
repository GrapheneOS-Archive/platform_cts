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

package android.companion.cts.messagereceiver

import android.Manifest.permission.MANAGE_COMPANION_DEVICES
import android.annotation.CallSuper
import android.companion.CompanionDeviceManager
import android.companion.Flags
import android.companion.cts.common.CompanionMessageReceiverService
import android.companion.cts.common.MAC_ADDRESS_A
import android.companion.cts.common.MessageDemuxer
import android.companion.cts.common.MessageFeeder
import android.companion.cts.common.TestBase
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import org.junit.Assert.assertArrayEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@AppModeFull(reason = "CompanionDeviceManager APIs are not available to the instant apps.")
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_MESSAGE_RECEIVER)
class CompanionMessageServiceTest : TestBase() {

    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @CallSuper
    override fun setUp() {
        super.setUp()
        CompanionMessageReceiverService.clearQueue()
        withShellPermissionIdentity(MANAGE_COMPANION_DEVICES) { cdm.overrideTransportType(1) }
    }

    @CallSuper
    override fun tearDown() {
        withShellPermissionIdentity(MANAGE_COMPANION_DEVICES) { cdm.overrideTransportType(0) }
        super.tearDown()
    }

    @Test
    fun testMessageDelivery_PCC_Success() {
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id

        val input = MessageFeeder()
        val output = MessageDemuxer {}

        cdm.attachSystemDataTransport(associationId, input, output)

        val expectedPayload = byteArrayOf(0x0A, 0x0B, 0x0C)

        input.feedMessage(CompanionDeviceManager.MESSAGE_ONEWAY_PCC, expectedPayload)

        val received = CompanionMessageReceiverService.receivedMessages.poll(5, TimeUnit.SECONDS)

        assertNotNull(received, "Timed out waiting for message delivery")
        assertEquals(associationId, received.associationId)
        assertEquals(CompanionDeviceManager.MESSAGE_ONEWAY_PCC, received.messageType)
        assertArrayEquals(expectedPayload, received.payload)
    }
}
