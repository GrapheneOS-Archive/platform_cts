/*
 * Copyright (C) 2022 The Android Open Source Project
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
import android.Manifest.permission.REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE
import android.companion.DevicePresenceEvent.EVENT_BLE_APPEARED
import android.os.PowerManager
import android.companion.DevicePresenceEvent.EVENT_BLE_DISAPPEARED
import android.companion.ObservingDevicePresenceRequest
import android.companion.cts.common.MAC_ADDRESS_A
import android.companion.cts.common.MAC_ADDRESS_B
import android.companion.cts.common.PrimaryCompanionService
import android.companion.cts.common.SecondaryCompanionService
import android.companion.cts.common.assertEmpty
import android.companion.cts.common.assertInvalidCompanionDeviceServicesNotBound
import android.companion.cts.common.assertOnlyPrimaryCompanionDeviceServiceNotified
import android.companion.cts.common.assertValidCompanionDeviceServicesBind
import android.companion.cts.common.assertValidCompanionDeviceServicesRemainBound
import android.companion.cts.common.assertValidCompanionDeviceServicesRemainUnbound
import android.companion.cts.common.assertValidCompanionDeviceServicesUnbind
import android.companion.cts.common.toUpperCaseString
import android.platform.test.annotations.AppModeFull
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.companion.cts.common.waitFor
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Test CDM APIs for observing device presence.
 *
 * Run: atest CtsCompanionDeviceManagerCoreTestCases:ObservingDevicePresenceTest
 *
 * @see android.companion.CompanionDeviceManager.startObservingDevicePresence
 * @see android.companion.CompanionDeviceManager.stopObservingDevicePresence
 */
@AppModeFull(reason = "CompanionDeviceManager APIs are not available to the instant apps.")
@RunWith(AndroidJUnit4::class)
class ObservingDevicePresenceTest : CoreTestBase() {
    override fun tearDown() {
        PrimaryCompanionService.clearConnectedDevices()
        SecondaryCompanionService.clearConnectedDevices()
        withShellPermissionIdentity(
            MANAGE_COMPANION_DEVICES,
            REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE
        ) {
            for (associationInfo in cdm.allAssociations) {
                if (associationInfo.isNotifyOnDeviceNearby) {
                    cdm.stopObservingDevicePresence(
                        ObservingDevicePresenceRequest.Builder()
                            .setAssociationId(associationInfo.id).build()
                    )
                }
            }
        }

        super.tearDown()
    }

    @Test
    fun test_observingDevicePresence_isOffByDefault() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        simulateDeviceEvent(associationId, EVENT_BLE_APPEARED)

        // Make sure CDM does not bind application
        assertValidCompanionDeviceServicesRemainUnbound()

        // ... and does not trigger onDeviceAppeared ()
        assertEmpty(PrimaryCompanionService.connectedDevices)
        assertEmpty(SecondaryCompanionService.connectedDevices)

        simulateDeviceEvent(associationId, EVENT_BLE_DISAPPEARED)
    }

    @Test
    fun test_startObservingDevicePresence_requiresPermission() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)

        // Attempts to call startObservingDevicePresence without the
        // REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE  permission should lead to a SecurityException
        // being thrown.
        assertFailsWith(SecurityException::class) {
            cdm.startObservingDevicePresence(MAC_ADDRESS_A.toUpperCaseString())
        }

        // Same call with the REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE permissions should succeed.
        withShellPermissionIdentity(REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE) {
            cdm.startObservingDevicePresence(MAC_ADDRESS_A.toUpperCaseString())
        }
    }

    @Test
    fun test_startObservingDevicePresence_singleDevice() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id

        // Start observing presence.
        withShellPermissionIdentity(REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE) {
            cdm.startObservingDevicePresence(MAC_ADDRESS_A.toUpperCaseString())
        }
        // Simulate device appeared.
        simulateDeviceEvent(associationId, EVENT_BLE_APPEARED)

        // Make sure valid CompanionDeviceServices are bound
        assertValidCompanionDeviceServicesBind()

        // ... and incorrectly defined CompanionDeviceServices are not
        assertInvalidCompanionDeviceServicesNotBound()

        // Check that only the primary CompanionDeviceService has received the onDeviceAppeared()
        // callback...
        assertOnlyPrimaryCompanionDeviceServiceNotified(associationId, appeared = true)

        // Make sure that both primary and secondary CompanionDeviceServices still bind.
        assertValidCompanionDeviceServicesRemainBound()

        simulateDeviceEvent(associationId, EVENT_BLE_DISAPPEARED)

        // Check that only the primary services has received the onDeviceDisappeared() callback.
        assertOnlyPrimaryCompanionDeviceServiceNotified(associationId, appeared = false)

        // Both primary and secondary CompanionDeviceServices should unbind now.
        assertValidCompanionDeviceServicesUnbind()
    }

    @Test
    fun test_stopObservingDevicePresence() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id

        // Start and stop observing presence.
        withShellPermissionIdentity(REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE) {
            cdm.startObservingDevicePresence(MAC_ADDRESS_A.toUpperCaseString())
            cdm.stopObservingDevicePresence(MAC_ADDRESS_A.toUpperCaseString())
        }

        // Simulate device appeared.
        simulateDeviceEvent(associationId, EVENT_BLE_APPEARED)

        // Make sure CDM does not bind application
        assertValidCompanionDeviceServicesRemainUnbound()

        // ... and does not trigger onDeviceAppeared ()
        assertEmpty(PrimaryCompanionService.connectedDevices)
        assertEmpty(SecondaryCompanionService.connectedDevices)

        // Simulate device disappeared.
        simulateDeviceEvent(associationId, EVENT_BLE_DISAPPEARED)
    }

    @Test
    fun test_startObservingDevicePresence_alreadyPresent() {
        // Create a regular (not self-managed) association.
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id
        // Simulate device appearing before observing it
        simulateDeviceEvent(associationId, EVENT_BLE_APPEARED)

        // Make sure CDM doesn't bind application yet
        assertValidCompanionDeviceServicesRemainUnbound()
        // Start observing presence of an already present device.
        withShellPermissionIdentity(REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE) {
            cdm.startObservingDevicePresence(MAC_ADDRESS_A.toUpperCaseString())
        }

        // Make sure valid CompanionDeviceServices are bound
        assertValidCompanionDeviceServicesBind()
        assertInvalidCompanionDeviceServicesNotBound()

        // Clean-up
        simulateDeviceEvent(associationId, EVENT_BLE_DISAPPEARED)
    }

    @Test
    fun test_startObservingDevicePresence_multipleDevices() {
        // Create two regular (not self-managed) associations.
        targetApp.associate(MAC_ADDRESS_A)
        targetApp.associate(MAC_ADDRESS_B)
        val idA = cdm.myAssociations[0].id
        val idB = cdm.myAssociations[1].id

        // Start observing presence of both devices.
        withShellPermissionIdentity(REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE) {
            cdm.startObservingDevicePresence(MAC_ADDRESS_A.toUpperCaseString())
            cdm.startObservingDevicePresence(MAC_ADDRESS_B.toUpperCaseString())
        }
        simulateDeviceEvent(idA, EVENT_BLE_APPEARED)

        // Assert only the valid CompanionDeviceServices (primary + secondary) bind
        assertValidCompanionDeviceServicesBind()
        assertInvalidCompanionDeviceServicesNotBound()

        // Assert only the primary CompanionDeviceService is notified of device A's appearance
        assertOnlyPrimaryCompanionDeviceServiceNotified(idA, appeared = true)
        assertContentEquals(
                actual = PrimaryCompanionService.associationIdsForConnectedDevices,
                expected = setOf(idA)
        )

        simulateDeviceEvent(idB, EVENT_BLE_APPEARED)

        // Assert only the primary CompanionDeviceService is notified of device B's appearance
        assertOnlyPrimaryCompanionDeviceServiceNotified(idB, appeared = true)
        assertContentEquals(
                actual = PrimaryCompanionService.associationIdsForConnectedDevices,
                expected = setOf(idA, idB)
        )

        // Make sure both valid services stay bound.
        assertValidCompanionDeviceServicesRemainBound()

        // "Disconnect" first device (A).
        simulateDeviceEvent(idA, EVENT_BLE_DISAPPEARED)

        // Assert only the primary CompanionDeviceService is notified of device A's disappearance
        assertOnlyPrimaryCompanionDeviceServiceNotified(idA, appeared = false)

        // Both valid services should stay bound for as long as there is at least one connected
        // device - device B in this case.
        assertValidCompanionDeviceServicesRemainBound()

        // "Disconnect" second (and last remaining) device (B).
        simulateDeviceEvent(idB, EVENT_BLE_DISAPPEARED)

        // Assert only the primary CompanionDeviceService is notified of device B's disappearance
        assertOnlyPrimaryCompanionDeviceServiceNotified(idB, appeared = false)

        // Both valid services should unbind now.
        assertValidCompanionDeviceServicesUnbind()
    }

    @Test
    fun test_stopObservingDevicePresence_unbindsApplication() {
        // Create two regular (not self-managed) association.s
        targetApp.associate(MAC_ADDRESS_A)
        targetApp.associate(MAC_ADDRESS_B)
        val idA = cdm.myAssociations[0].id
        val idB = cdm.myAssociations[1].id

        // Start observing presence of both devices.
        withShellPermissionIdentity(REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE) {
            cdm.startObservingDevicePresence(MAC_ADDRESS_A.toUpperCaseString())
            cdm.startObservingDevicePresence(MAC_ADDRESS_B.toUpperCaseString())
        }

        simulateDeviceEvent(idA, EVENT_BLE_APPEARED)
        simulateDeviceEvent(idB, EVENT_BLE_APPEARED)

        // Assert only the valid CompanionDeviceServices (primary + secondary) bind
        assertValidCompanionDeviceServicesBind()
        assertInvalidCompanionDeviceServicesNotBound()

        // Stop observing presence of device A.
        PrimaryCompanionService.forgetDevicePresence(idA)
        withShellPermissionIdentity(REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE) {
            cdm.stopObservingDevicePresence(MAC_ADDRESS_A.toUpperCaseString())
        }

        // Make sure both valid services stay bound.
        assertValidCompanionDeviceServicesRemainBound()

        // Stop observing presence of device B.
        PrimaryCompanionService.forgetDevicePresence(idB)
        withShellPermissionIdentity(REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE) {
            cdm.stopObservingDevicePresence(MAC_ADDRESS_B.toUpperCaseString())
        }

        // Both valid services should unbind now.
        assertValidCompanionDeviceServicesUnbind()
        simulateDeviceEvent(idA, EVENT_BLE_DISAPPEARED)
        simulateDeviceEvent(idB, EVENT_BLE_DISAPPEARED)
    }

    private fun simulateDeviceAppeared(associationId: Int) = runShellCommand(
            "cmd companiondevice simulate-device-appeared $associationId"
    )

    private fun simulateDeviceDisappeared(associationId: Int) = runShellCommand(
            "cmd companiondevice simulate-device-disappeared $associationId"
    )

    @Test
    fun test_disassociate_removesBatteryExemptions() {
        // Create a regular association.
        targetApp.associate(MAC_ADDRESS_A)
        val associationId = cdm.myAssociations[0].id

        // Start observing presence.
        withShellPermissionIdentity(REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE) {
            cdm.startObservingDevicePresence(MAC_ADDRESS_A.toUpperCaseString())
        }

        // Simulate device appeared.
        simulateDeviceEvent(associationId, EVENT_BLE_APPEARED)

        // Ensure the onDeviceAppeared callback has been processed.
        PrimaryCompanionService.waitAssociationToAppear(associationId)

        // Make sure valid CompanionDeviceServices bind.
        assertValidCompanionDeviceServicesBind()

        // Verify the package is exempt from battery optimizations.
        val powerManager = context.getSystemService(PowerManager::class.java)!!
        assertTrue("Battery exemption should be granted") {
            waitFor(timeout = 3.seconds, interval = 100.milliseconds) {
                powerManager.isIgnoringBatteryOptimizations(targetApp.packageName)
            }
        }

        // Clear mock service's internal state to prevent unbind crash
        PrimaryCompanionService.forgetDevicePresence(associationId)

        // Disassociate the association.
        withShellPermissionIdentity(MANAGE_COMPANION_DEVICES) {
            cdm.disassociate(associationId)
        }

        // Verify that targetApp unbinds.
        assertValidCompanionDeviceServicesUnbind()

        // Verify the package is no longer exempt from battery optimizations.
        assertTrue("Battery exemption should be cleaned up") {
            waitFor(timeout = 3.seconds, interval = 100.milliseconds) {
                !powerManager.isIgnoringBatteryOptimizations(
                    targetApp.packageName)
            }
        }
    }
}
