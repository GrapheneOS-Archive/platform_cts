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
import android.companion.CompanionDeviceManager.ERROR_TRUST_RESUMPTION_FAILED
import android.companion.CompanionDeviceManager.MESSAGE_REQUEST_TRUST_PAIRING
import android.companion.CompanionDeviceManager.MESSAGE_REQUEST_TRUST_RESUMPTION
import android.companion.CompanionDeviceManager.TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION
import android.companion.CompanionDeviceManager.TRUST_TYPE_SCREEN_AUTOMATION
import android.companion.Flags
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@AppModeFull(reason = "CompanionDeviceManager APIs are not available to the instant apps.")
@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_TRUST_PAIRING)
class TrustResumptionTest : CoreTestBase() {
    @get:Rule
    val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val uiDevice by lazy { UiDevice.getInstance(instrumentation) }
    private val confirmationUi by lazy { CompanionDeviceManagerUi(uiDevice) }

    override fun setUp() {
        super.setUp()
        withShellPermissionIdentity(MANAGE_COMPANION_DEVICES) {
            cdm.overrideTransportType(1) // Force RawTransport for mock CTS testing
        }
    }

    override fun tearDown() {
        withShellPermissionIdentity(MANAGE_COMPANION_DEVICES) {
            cdm.overrideTransportType(0) // Reset transport type
        }
        super.tearDown()
    }

    @Test
    fun test_trustResumption_untrustedAssociation_doesNotInitiateResumption() {
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        val input = MessageFeeder()
        val output = MessageDemuxer {}

        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS, MANAGE_COMPANION_DEVICES) {
            cdm.attachSystemDataTransport(associationId, input, output)
        }

        val resumeMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_RESUMPTION)
        assertNull(resumeMessage)
    }

    @Test
    fun test_trustResumption_trustedAssociation_initiatesResumption() {
        assumeFalse(
            "Skipping initiator-dependent trust resumption test for wear devices",
            FeatureUtil.isWatch()
        )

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

        // Complete Trust Pairing handshake
        val initMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(initMessage)
        input.feedMessage(initMessage!!.success())

        assertTrue(waitFor { callback.pendingIntentSender != null })
        context.startIntentSender(callback.pendingIntentSender!!, null, 0, 0, 0)
        confirmationUi.scrollToBottom()
        confirmationUi.waitUntilPositiveButtonIsEnabledAndClick()

        val ackMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(ackMessage)
        input.feedMessage(ackMessage!!.success())

        val remoteAck = CdmMessage(MESSAGE_REQUEST_TRUST_PAIRING, 1, byteArrayOf(0x02))
        input.feedMessage(remoteAck)

        assertTrue(waitFor { cdm.myAssociations[0].isTrusted })

        // Re-attach transport to trigger resumption
        cdm.detachSystemDataTransport(associationId)
        val inputResume = MessageFeeder()
        val outputResume = MessageDemuxer {}
        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS, MANAGE_COMPANION_DEVICES) {
            cdm.attachSystemDataTransport(associationId, inputResume, outputResume)
        }

        val resumeMessage = outputResume.getNextMessage(MESSAGE_REQUEST_TRUST_RESUMPTION)
        assertNotNull(resumeMessage)
        assertEquals(32, resumeMessage!!.payload.size)
    }

    @Test
    fun test_trustResumption_macMismatch_invokesFailureCallback() {
        assumeFalse(
            "Skipping initiator-dependent trust resumption test for wear devices",
            FeatureUtil.isWatch()
        )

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

        // Complete Trust Pairing handshake
        val initMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(initMessage)
        input.feedMessage(initMessage!!.success())

        assertTrue(waitFor { callback.pendingIntentSender != null })
        context.startIntentSender(callback.pendingIntentSender!!, null, 0, 0, 0)
        confirmationUi.scrollToBottom()
        confirmationUi.waitUntilPositiveButtonIsEnabledAndClick()

        val ackMessage = output.getNextMessage(MESSAGE_REQUEST_TRUST_PAIRING)
        assertNotNull(ackMessage)
        input.feedMessage(ackMessage!!.success())

        val remoteAck = CdmMessage(MESSAGE_REQUEST_TRUST_PAIRING, 1, byteArrayOf(0x02))
        input.feedMessage(remoteAck)

        assertTrue(waitFor { cdm.myAssociations[0].isTrusted })

        // Re-attach transport to trigger resumption
        cdm.detachSystemDataTransport(associationId)
        val inputResume = MessageFeeder()
        val outputResume = MessageDemuxer {}
        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS, MANAGE_COMPANION_DEVICES) {
            cdm.attachSystemDataTransport(associationId, inputResume, outputResume)
        }

        val resumeMessage = outputResume.getNextMessage(MESSAGE_REQUEST_TRUST_RESUMPTION)
        assertNotNull(resumeMessage)

        // Feed back an invalid resumption response (e.g. 32 zeros) to force MAC verification
        // mismatch
        val invalidToken = CdmMessage(MESSAGE_REQUEST_TRUST_RESUMPTION, 1, ByteArray(32) { 0 })
        inputResume.feedMessage(invalidToken)

        PrimaryCompanionService.waitToDeviceTrustFailure(
            associationId,
            ERROR_TRUST_RESUMPTION_FAILED
        )
    }
}
