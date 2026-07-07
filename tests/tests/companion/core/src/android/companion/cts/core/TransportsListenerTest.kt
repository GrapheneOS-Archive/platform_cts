/*
 * Copyright (C) 2023 The Android Open Source Project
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

import android.Manifest
import android.Manifest.permission.ACCESS_COMPANION_MESSAGE_PCC
import android.Manifest.permission.MANAGE_COMPANION_DEVICES
import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager.MESSAGE_ONEWAY_PCC
import android.companion.CompanionDeviceManager.MESSAGE_REQUEST_PING
import android.companion.Flags
import android.companion.cts.common.MAC_ADDRESS_A
import android.companion.cts.common.MAC_ADDRESS_B
import android.companion.cts.common.RecordingOnTransportsChangedListener
import android.companion.cts.common.SIMPLE_EXECUTOR
import android.companion.cts.common.assertEmpty
import android.companion.cts.common.getAssociationForPackage
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.util.function.BiConsumer
import java.util.function.Consumer
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Test System APIs for using CDM transports.
 *
 * Run: atest CtsCompanionDeviceManagerCoreTestCases:TransportsListenerTest
 */
@AppModeFull(reason = "CompanionDeviceManager APIs are not available to the instant apps.")
@RunWith(AndroidJUnit4::class)
class TransportsListenerTest : CoreTestBase() {
    @get:Rule
    val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    fun test_addOnTransportsChangedListener_requiresPermission() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)
        val listener = Consumer<List<AssociationInfo>> { _: List<AssociationInfo> -> }

        // Attempts to call addOnTransportChangedListener without the
        // USE_COMPANION_TRANSPORTS permission should lead to a SecurityException
        // being thrown.
        assertFailsWith(SecurityException::class) {
            cdm.addOnTransportsChangedListener(SIMPLE_EXECUTOR, listener)
        }

        // Same call with the USE_COMPANION_TRANSPORTS permissions should succeed.
        withShellPermissionIdentity(Manifest.permission.USE_COMPANION_TRANSPORTS) {
            cdm.addOnTransportsChangedListener(SIMPLE_EXECUTOR, listener)
        }

        // Attempts to call removeOnTransportChangedListener without the
        // USE_COMPANION_TRANSPORTS permission should lead to a SecurityException
        // being thrown.
        assertFailsWith(SecurityException::class) {
            cdm.removeOnTransportsChangedListener(listener)
        }

        // Same call with the USE_COMPANION_TRANSPORTS permissions should succeed.
        withShellPermissionIdentity(Manifest.permission.USE_COMPANION_TRANSPORTS) {
            cdm.removeOnTransportsChangedListener(listener)
        }
    }

    @Test
    fun test_addOnMessageReceivedListener_requiresPermission() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)
        val listener = BiConsumer<Int, ByteArray> { _: Int, _: ByteArray -> }

        // Attempts to call addOnMessageReceivedListener without the
        // USE_COMPANION_TRANSPORTS permission should lead to a SecurityException
        // being thrown.
        assertFailsWith(SecurityException::class) {
            cdm.addOnMessageReceivedListener(SIMPLE_EXECUTOR, MESSAGE_REQUEST_PING, listener)
        }

        // Same call with the USE_COMPANION_TRANSPORTS permissions should succeed.
        withShellPermissionIdentity(Manifest.permission.USE_COMPANION_TRANSPORTS) {
            cdm.addOnMessageReceivedListener(SIMPLE_EXECUTOR, MESSAGE_REQUEST_PING, listener)
        }

        // Attempts to call removeOnMessageReceivedListener without the
        // USE_COMPANION_TRANSPORTS permission should lead to a SecurityException
        // being thrown.
        assertFailsWith(SecurityException::class) {
            cdm.removeOnMessageReceivedListener(MESSAGE_REQUEST_PING, listener)
        }

        // Same call with the USE_COMPANION_TRANSPORTS permissions should succeed.
        withShellPermissionIdentity(Manifest.permission.USE_COMPANION_TRANSPORTS) {
            cdm.removeOnMessageReceivedListener(MESSAGE_REQUEST_PING, listener)
        }
    }

    @Test
    fun test_sendMessage_requiresPermission() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id

        // Attempts to call sendMessage without the
        // USE_COMPANION_TRANSPORTS  permission should lead to a SecurityException
        // being thrown.
        assertFailsWith(SecurityException::class) {
            cdm.sendMessage(MESSAGE_REQUEST_PING, byteArrayOf(), intArrayOf(associationId))
        }

        // Same call with the USE_COMPANION_TRANSPORTS permissions should succeed.
        withShellPermissionIdentity(Manifest.permission.USE_COMPANION_TRANSPORTS) {
            cdm.sendMessage(MESSAGE_REQUEST_PING, byteArrayOf(), intArrayOf(associationId))
        }

        if (Flags.trustedDevices()) {
            assertFailsWith(SecurityException::class) {
                cdm.sendMessage(MESSAGE_ONEWAY_PCC, byteArrayOf(), intArrayOf(associationId))
            }

            // Same call with the USE_COMPANION_TRANSPORTS permissions should succeed.
            withShellPermissionIdentity(Manifest.permission.ACCESS_COMPANION_MESSAGE_PCC) {
                cdm.sendMessage(MESSAGE_ONEWAY_PCC, byteArrayOf(), intArrayOf(associationId))
            }
        }
    }

    @Test
    fun test_onTransportsChangedListener() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        val listener = RecordingOnTransportsChangedListener()

        withShellPermissionIdentity(Manifest.permission.USE_COMPANION_TRANSPORTS) {
            cdm.addOnTransportsChangedListener(SIMPLE_EXECUTOR, listener)
        }

        // Assert listener is invoked by new transport attachment
        listener.assertInvokedByActions {
            val input = ByteArrayInputStream(byteArrayOf())
            val output = ByteArrayOutputStream()
            cdm.attachSystemDataTransport(associationId, input, output)
        }

        withShellPermissionIdentity(Manifest.permission.USE_COMPANION_TRANSPORTS) {
            cdm.removeOnTransportsChangedListener(listener)
        }
        listener.clearRecordedInvocations()

        val input = ByteArrayInputStream(byteArrayOf())
        val output = ByteArrayOutputStream()
        cdm.attachSystemDataTransport(associationId, input, output)

        // The listener shouldn't get invoked after removing the onAssociationsChangedListener.
        assertEmpty(listener.invocations)
    }

    @Test
    fun test_onTransportsChangedListener_notifiesOnRegister() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        val listener = RecordingOnTransportsChangedListener()

        // Hold on reading the input stream to prevent it from detaching
        val input = BlockedInputStream()
        val output = ByteArrayOutputStream()
        cdm.attachSystemDataTransport(associationId, input, output)

        // Assert registering listener also triggers it
        listener.assertInvokedByActions {
            withShellPermissionIdentity(Manifest.permission.USE_COMPANION_TRANSPORTS) {
                cdm.addOnTransportsChangedListener(SIMPLE_EXECUTOR, listener)
            }
        }

        withShellPermissionIdentity(Manifest.permission.USE_COMPANION_TRANSPORTS) {
            cdm.removeOnTransportsChangedListener(listener)
        }
        listener.clearRecordedInvocations()
    }

    @Ignore("Temporary until 26Q4")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_DATA_SYNC)
    fun test_isSystemDataTransportAttached() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations.first().id

        // 1. Verify that the transport is not attached initially.
        assertFalse(
            actual = cdm.isSystemDataTransportAttached(associationId),
            message = "Transport should not be attached before" +
                    "attachSystemDataTransport() is called."
        )

        val input = BlockedInputStream()
        val output = ByteArrayOutputStream()

        // 2. Attach the transport and verify it is now attached.
        cdm.attachSystemDataTransport(associationId, input, output)
        assertTrue(
            actual = cdm.isSystemDataTransportAttached(associationId),
            message = "Transport should be attached after" +
                    "attachSystemDataTransport() is called."
        )

        // 3. Detach the transport and verify it is no longer attached.
        cdm.detachSystemDataTransport(associationId)
        assertFalse(
            actual = cdm.isSystemDataTransportAttached(associationId),
            message = "Transport should not be attached after" +
                    "detachSystemDataTransport() is called."
        )
    }

    @Ignore("Temporary until 26Q4")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_TRUSTED_DEVICES)
    fun test_isSystemDataTransportAttached_with_pcc_permission() {
        targetApp.associate(MAC_ADDRESS_A)
        val associationA = cdm.myAssociations[0]
        testApp.associate(MAC_ADDRESS_B)
        val associationB = withShellPermissionIdentity(MANAGE_COMPANION_DEVICES) {
            getAssociationForPackage(userId, testApp.packageName, MAC_ADDRESS_B, cdm)
        }

        withShellPermissionIdentity(ACCESS_COMPANION_MESSAGE_PCC) {
            // Target app can always access its own association's transport
            val attached = cdm.isSystemDataTransportAttached(associationA.id)
            assertFalse(attached, "No transport should be attached at the moment.")

            // Other app's associations are only accessible if trusted
            assertFailsWith(SecurityException::class) {
                cdm.isSystemDataTransportAttached(associationB.id)
            }
        }
    }

    class BlockedInputStream : FilterInputStream(ByteArrayInputStream(byteArrayOf(0))) {

        @Throws(IOException::class)
        override fun read(b: ByteArray?, off: Int, len: Int): Int {
            return 0 // do nothing
        }
    }
}
