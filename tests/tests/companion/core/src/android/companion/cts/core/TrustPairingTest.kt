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

package android.companion.cts.core

import android.Manifest.permission.MANAGE_COMPANION_DEVICES
import android.Manifest.permission.USE_COMPANION_TRANSPORTS
import android.annotation.CallSuper
import android.bluetooth.BluetoothManager
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceManager.ERROR_TRUST_OUT_OF_BAND_PAIRING_FAILED
import android.companion.CompanionDeviceManager.ERROR_TRUST_PAIRING_TRANSPORT_NOT_ATTACHED
import android.companion.CompanionDeviceManager.MESSAGE_REQUEST_TRUST_PAIRING
import android.companion.CompanionDeviceManager.TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION
import android.companion.CompanionDeviceManager.TRUST_TYPE_SCREEN_AUTOMATION
import android.companion.Flags
import android.companion.OutOfBandPairingRequest
import android.companion.cts.common.CdmMessage
import android.companion.cts.common.MAC_ADDRESS_A
import android.companion.cts.common.MessageDemuxer
import android.companion.cts.common.MessageFeeder
import android.companion.cts.common.PrimaryCompanionService
import android.companion.cts.common.waitFor
import android.companion.cts.uicommon.CompanionDeviceManagerUi
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.UiDevice
import com.android.compatibility.common.util.FeatureUtil
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Test the APIs related to establishing trust pairing between devices.
 *
 * Run: atest CtsCompanionDeviceManagerCoreTestCases:TrustPairingTest
 */
@AppModeFull(reason = "CompanionDeviceManager APIs are not available to the instant apps.")
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_TRUST_PAIRING)
class TrustPairingTest : CoreTestBase() {
    @get:Rule
    val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val uiDevice by lazy { UiDevice.getInstance(instrumentation) }
    private val confirmationUi by lazy { CompanionDeviceManagerUi(uiDevice) }

    @CallSuper
    override fun setUp() {
        super.setUp()
        withShellPermissionIdentity(MANAGE_COMPANION_DEVICES) {
            cdm.overrideTransportType(1) // Force RawTransport for mock CTS testing
        }
    }

    @CallSuper
    override fun tearDown() {
        withShellPermissionIdentity(MANAGE_COMPANION_DEVICES) {
            cdm.overrideTransportType(0) // Reset transport type
        }
        super.tearDown()
    }

    @Test
    fun test_requestDeviceTrustPairing_missingTransport_failsImmediately() {
        assumeFalse("Skipping initiator test for wear devices", FeatureUtil.isWatch())

        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        val callback = RecordingTrustPairingCallback()

        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS, MANAGE_COMPANION_DEVICES) {
            cdm.requestDeviceTrustPairing(
                associationId,
                null,
                intArrayOf(),
                context.mainExecutor,
                callback
            )
        }

        assertTrue(
            waitFor { callback.errorCode == ERROR_TRUST_PAIRING_TRANSPORT_NOT_ATTACHED },
            "Expected callback.errorCode to be " +
                "ERROR_TRUST_PAIRING_TRANSPORT_NOT_ATTACHED " +
                "($ERROR_TRUST_PAIRING_TRANSPORT_NOT_ATTACHED), but was ${callback.errorCode}"
        )
    }

    @Test
    fun test_requestDeviceTrustPairing_initiatorFlow() {
        assumeFalse("Skipping initiator test for wear devices", FeatureUtil.isWatch())

        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        val input = MessageFeeder()
        val output = MessageDemuxer {}
        cdm.attachSystemDataTransport(associationId, input, output)

        val callback = RecordingTrustPairingCallback()

        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS, MANAGE_COMPANION_DEVICES) {
            cdm.requestDeviceTrustPairing(
                associationId,
                null,
                intArrayOf(TRUST_TYPE_SCREEN_AUTOMATION, TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION),
                context.mainExecutor,
                callback
            )
        }

        // 1. Verify initiator sends out MESSAGE_REQUEST_TRUST_PAIRING with INIT flag (0x01)
        val initMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(initMessage)
        assertEquals(0x01.toByte(), initMessage!!.payload[0])

        // Simulate remote device replying with MESSAGE_RESPONSE_SUCCESS
        input.feedMessage(initMessage!!.success())

        // 2. Verify callback.onTrustPairingPending was invoked
        assertTrue(waitFor { callback.pendingIntentSender != null })
        assertNotNull(callback.pendingIntentSender)
        context.startIntentSender(callback.pendingIntentSender!!, null, 0, 0, 0)

        // 3. Simulate User Clicking "Allow" on the Initiator confirmation dialog
        confirmationUi.scrollToBottom()
        confirmationUi.waitUntilPositiveButtonIsEnabledAndClick()

        // 4. Verify initiator sends out MESSAGE_REQUEST_TRUST_PAIRING with ACK flag (0x02)
        val ackMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(ackMessage)
        assertEquals(0x02.toByte(), ackMessage!!.payload[0])
        input.feedMessage(ackMessage!!.success())

        // 5. Simulate remote device sending its own ACK (0x02) back to initiator
        val remoteAck = CdmMessage(MESSAGE_REQUEST_TRUST_PAIRING, 1, byteArrayOf(0x02))
        input.feedMessage(remoteAck)

        // 6. Verify association becomes trusted and callback.onDeviceTrusted is fired
        assertTrue(waitFor { cdm.myAssociations[0].isTrusted })
        assertTrue(waitFor { callback.trustedAssociation != null })
        assertNotNull(cdm.myAssociations[0].trustTypes)
        assertEquals(2, cdm.myAssociations[0].trustTypes!!.size)
        assertTrue(
            cdm.myAssociations[0].trustTypes!!.contentEquals(
                intArrayOf(TRUST_TYPE_SCREEN_AUTOMATION, TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION)
            )
        )
    }

    @Test
    fun test_requestDeviceTrustPairing_responderFlow() {
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        val input = MessageFeeder()
        val output = MessageDemuxer {}
        cdm.attachSystemDataTransport(associationId, input, output)

        // 1. Simulate remote initiator sending MESSAGE_REQUEST_TRUST_PAIRING with INIT flag (0x01)
        // and both trust types (0, 2)
        val remoteInit =
            CdmMessage(
                MESSAGE_REQUEST_TRUST_PAIRING,
                1,
                byteArrayOf(
                    0x01, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 2
                )
            )
        input.feedMessage(remoteInit)

        // 2. Verify responder companion app receives onTrustPairingResponsePending
        PrimaryCompanionService.waitToTrustPairingResponsePending(
            expectedAssociationId = associationId
        )

        // 3. Simulate User Clicking "Allow" on the Responder confirmation dialog
        confirmationUi.scrollToBottom()
        confirmationUi.waitUntilPositiveButtonIsEnabledAndClick()

        // 4. Verify responder sends out MESSAGE_REQUEST_TRUST_PAIRING with ACK flag (0x02)
        val ackMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(ackMessage)
        assertEquals(0x02.toByte(), ackMessage!!.payload[0])
        input.feedMessage(ackMessage!!.success())

        // 5. Simulate remote initiator sending its ACK (0x02) back to responder
        val remoteAck = CdmMessage(MESSAGE_REQUEST_TRUST_PAIRING, 2, byteArrayOf(0x02))
        input.feedMessage(remoteAck)

        // 6. Verify association becomes trusted and app receives onDeviceTrusted
        assertTrue(waitFor { cdm.myAssociations[0].isTrusted })
        PrimaryCompanionService.waitToDeviceTrusted(expectedAssociationId = associationId)
        assertNotNull(cdm.myAssociations[0].trustTypes)
        assertEquals(2, cdm.myAssociations[0].trustTypes!!.size)
        assertTrue(
            cdm.myAssociations[0].trustTypes!!.contentEquals(
                intArrayOf(TRUST_TYPE_SCREEN_AUTOMATION, TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION)
            )
        )
    }

    @Test
    fun test_requestDeviceTrustPairing_initiatorFlow_withOob() {
        assumeFalse("Skipping initiator test for wear devices", FeatureUtil.isWatch())

        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        val input = MessageFeeder()
        val output = MessageDemuxer {}
        cdm.attachSystemDataTransport(associationId, input, output)

        val callback = RecordingTrustPairingCallback()
        val oobRequest = OutOfBandPairingRequest.Builder()
            .setBluetoothLe(true)
            .build()

        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS, MANAGE_COMPANION_DEVICES) {
            cdm.requestDeviceTrustPairing(
                associationId,
                oobRequest,
                intArrayOf(TRUST_TYPE_SCREEN_AUTOMATION, TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION),
                context.mainExecutor,
                callback
            )
        }

        // 1. Verify initiator sends out MESSAGE_REQUEST_TRUST_PAIRING with INIT flag (0x01)
        val initMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(initMessage)
        assertEquals(0x01.toByte(), initMessage!!.payload[0])

        // Simulate remote device replying with MESSAGE_RESPONSE_SUCCESS
        input.feedMessage(initMessage!!.success())

        // 2. Verify callback.onTrustPairingPending was invoked
        assertTrue(waitFor { callback.pendingIntentSender != null })
        assertNotNull(callback.pendingIntentSender)
        context.startIntentSender(callback.pendingIntentSender!!, null, 0, 0, 0)

        // 3. Simulate User Clicking "Allow" on the Initiator confirmation dialog
        confirmationUi.scrollToBottom()
        confirmationUi.waitUntilPositiveButtonIsEnabledAndClick()

        // 4. Verify initiator sends out MESSAGE_REQUEST_TRUST_PAIRING with ACK flag (0x02)
        val ackMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(ackMessage)
        assertEquals(0x02.toByte(), ackMessage!!.payload[0])
        input.feedMessage(ackMessage!!.success())

        // 5. Simulate remote device sending its own ACK (0x02) back to initiator
        val remoteAck = CdmMessage(MESSAGE_REQUEST_TRUST_PAIRING, 1, byteArrayOf(0x02))
        input.feedMessage(remoteAck)

        // 6. Verify association becomes trusted and callback.onDeviceTrusted is fired
        assertTrue(waitFor { cdm.myAssociations[0].isTrusted })
        assertTrue(waitFor { callback.trustedAssociation != null })
        assertNotNull(cdm.myAssociations[0].trustTypes)
        assertEquals(2, cdm.myAssociations[0].trustTypes!!.size)
        assertTrue(
            cdm.myAssociations[0].trustTypes!!.contentEquals(
                intArrayOf(TRUST_TYPE_SCREEN_AUTOMATION, TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION)
            )
        )

        // 7. Check if BT is ON first; if not ON, assert ERROR_TRUST_OUT_OF_BAND_PAIRING_FAILED
        val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            assertTrue(waitFor { callback.errorCode == ERROR_TRUST_OUT_OF_BAND_PAIRING_FAILED })
            return
        }

        // 8. Verify initiator sends out MESSAGE_REQUEST_TRUST_PAIRING with OOB_REQ flag (0x04)
        // after trust is established
        val oobReqMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(oobReqMessage)
        assertEquals(0x04.toByte(), oobReqMessage!!.payload[0])
    }

    @Test
    fun test_requestDeviceTrustPairing_remoteCancel_triggersOnTrustPairingCanceledFromRemote() {
        assumeFalse("Skipping initiator test for wear devices", FeatureUtil.isWatch())

        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        val input = MessageFeeder()
        val output = MessageDemuxer {}
        cdm.attachSystemDataTransport(associationId, input, output)

        val callback = RecordingTrustPairingCallback()

        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS, MANAGE_COMPANION_DEVICES) {
            cdm.requestDeviceTrustPairing(
                associationId,
                null,
                intArrayOf(TRUST_TYPE_SCREEN_AUTOMATION),
                context.mainExecutor,
                callback
            )
        }

        // 1. Verify initiator sends out MESSAGE_REQUEST_TRUST_PAIRING with INIT flag (0x01)
        val initMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(initMessage)
        assertEquals(0x01.toByte(), initMessage!!.payload[0])

        // Simulate remote device replying with MESSAGE_RESPONSE_SUCCESS for INIT
        input.feedMessage(initMessage!!.success())

        // 2. Verify callback.onTrustPairingPending was invoked
        assertTrue(waitFor { callback.pendingIntentSender != null })

        // 3. Simulate remote device sending TRUST_PAIRING_MSG_CANCEL (0x03)
        val remoteCancel = CdmMessage(MESSAGE_REQUEST_TRUST_PAIRING, 1, byteArrayOf(0x03))
        input.feedMessage(remoteCancel)

        // 4. Verify callback.onTrustPairingCanceledFromRemote was invoked with cancelIntentSender
        assertTrue(waitFor { callback.cancelIntentSender != null })
        assertNotNull(callback.cancelIntentSender)
    }

    @Test
    fun test_requestDeviceTrustPairing_responderFlow_remoteCancel_triggersCompanionService() {
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        val input = MessageFeeder()
        val output = MessageDemuxer {}
        cdm.attachSystemDataTransport(associationId, input, output)

        // 1. Simulate remote initiator sending MESSAGE_REQUEST_TRUST_PAIRING with INIT flag (0x01)
        val remoteInit =
            CdmMessage(
                MESSAGE_REQUEST_TRUST_PAIRING,
                1,
                byteArrayOf(
                    0x01, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 2
                )
            )
        input.feedMessage(remoteInit)

        // 2. Verify responder companion app service receives onTrustPairingResponsePending
        PrimaryCompanionService.waitToTrustPairingResponsePending(
            expectedAssociationId = associationId
        )

        // 3. Simulate remote initiator sending TRUST_PAIRING_MSG_CANCEL (0x03)
        val remoteCancel = CdmMessage(MESSAGE_REQUEST_TRUST_PAIRING, 2, byteArrayOf(0x03))
        input.feedMessage(remoteCancel)

        // 4. Verify responder companion app service receives
        // CompanionDeviceService.onTrustPairingCanceledFromRemote
        PrimaryCompanionService.waitToTrustPairingCanceledFromRemote(
            expectedAssociationId = associationId
        )
    }
}

class RecordingTrustPairingCallback : CompanionDeviceManager.TrustPairingCallback() {
    var pendingIntentSender: android.content.IntentSender? = null
    var trustedAssociation: android.companion.AssociationInfo? = null
    var cancelIntentSender: android.content.IntentSender? = null
    var errorCode: Int = -1

    override fun onTrustPairingPending(intentSender: android.content.IntentSender) {
        pendingIntentSender = intentSender
    }

    override fun onTrustPairingCanceledFromRemote(
        association: android.companion.AssociationInfo,
        cancelIntentSender: android.content.IntentSender
    ) {
        this.cancelIntentSender = cancelIntentSender
    }

    override fun onDeviceTrusted(association: android.companion.AssociationInfo) {
        trustedAssociation = association
    }

    override fun onFailure(errorCode: Int) {
        this.errorCode = errorCode
    }
}
