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

import android.annotation.UserIdInt
import android.companion.AssociationInfo
import android.companion.AssociationRequest.DEVICE_PROFILE_AUTOMOTIVE_PROJECTION
import android.companion.AssociationRequest.DEVICE_PROFILE_WATCH
import android.companion.AssociationRequest.PERMISSION_GROUP_NEARBY
import android.companion.CompanionDeviceManager
import android.companion.cts.common.AppHelper
import android.companion.cts.common.MAC_ADDRESS_A
import android.companion.cts.common.MAC_ADDRESS_B
import android.companion.cts.common.waitFor
import android.content.pm.PackageManager
import android.net.MacAddress
import android.platform.test.annotations.AppModeFull
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Test CDM APIs for backing up CDM states and restoring them.
 *
 * Run: atest CtsCompanionDeviceManagerCoreTestCases:BackupAndRestoreTest
 *
 * @see android.companion.CompanionDeviceManager.getBackupPayload
 * @see android.companion.CompanionDeviceManager.applyRestoredPayload
 */
@AppModeFull(reason = "CompanionDeviceManager APIs are not available to the instant apps.")
@RunWith(AndroidJUnit4::class)
class BackupAndRestoreTest : CoreTestBase() {

    @Test
    fun test_backupPayload() {
        // Create two new associations and back up
        targetApp.associate(MAC_ADDRESS_A)
        targetApp.associate(MAC_ADDRESS_B)
        val payload = getBackupPayload(userId)

        // Assert a non-null payload is generated
        assertNotNull(payload)
    }

    @Test
    fun test_applyRestoredPayload_restoresAssociations() {
        // Create two new associations and back up
        targetApp.associate(MAC_ADDRESS_A)
        targetApp.associate(MAC_ADDRESS_B)
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_A)
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_B)
        val payload = getBackupPayload(userId)

        // Delete associations and then restore them
        targetApp.disassociateAll()
        assertAssociationsRemovedFor(targetApp)
        applyRestoredPayload(payload, userId)

        // They will have newly assigned association ID, so check for MAC address matches
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_A)
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_B)
    }

    @Test
    fun test_applyRestoredPayload_skipsExisting() {
        // Create one association and back up
        targetApp.associate(MAC_ADDRESS_A)
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_A)
        val payload = getBackupPayload(userId)

        // Create another association and then restore
        targetApp.associate(MAC_ADDRESS_B)
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_B)
        applyRestoredPayload(payload, userId)

        // Assert that CDM doesn't create a new association
        assertEquals(2, cdm.myAssociations.size)
    }

    @Test
    fun test_applyRestoredPayload_grantsRole() {
        // Create one association with watch profile
        targetApp.associate(MAC_ADDRESS_A, DEVICE_PROFILE_WATCH)
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_A)
        assertRoleGrantedToApp(targetApp, DEVICE_PROFILE_WATCH)
        val payload = getBackupPayload(userId)

        // Remove association and revoke role
        targetApp.disassociateAll()
        assertAssociationsRemovedFor(targetApp)

        // This normally happens automatically after disassociation, but CDM waits for the process
        // to go invisible first. So just forcefully remove app from the list of role holders
        targetApp.removeFromHoldersOfRole(DEVICE_PROFILE_WATCH)
        assertRoleRevokedFromApp(targetApp, DEVICE_PROFILE_WATCH)

        // Restoring adds association and re-grants role
        applyRestoredPayload(payload, userId)
        assertRoleGrantedToApp(targetApp, DEVICE_PROFILE_WATCH)
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_A)
    }

    @Test
    fun test_applyRestoredPayload_fromDifferentUser() {
        val payload = asSecondaryProfile { secondaryUserId ->
            val secondaryApp = AppHelper(instrumentation, secondaryUserId, targetPackageName)

            // Create a new associations as secondary user and back up
            secondaryApp.associate(MAC_ADDRESS_A)
            assertAssociationsAddedFor(secondaryApp, MAC_ADDRESS_A)
            val payload = getBackupPayload(secondaryUserId)

            // Delete associations and then restore them as original user
            secondaryApp.disassociateAll()
            assertAssociationsRemovedFor(secondaryApp)

            // Return payload
            payload
        }
        // Apply backup from secondary user into current user
        applyRestoredPayload(payload, userId)

        // They will have newly assigned association ID, so check for MAC address matches
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_A)
    }

    @Test
    fun test_applyRestoredPayload_futurePackage() {
        // Create a new association and back up
        testApp.associate(MAC_ADDRESS_A)
        assertAssociationsAddedFor(testApp, MAC_ADDRESS_A)
        val payload = getBackupPayload(userId)

        // Uninstall app and assert that associations are removed
        testApp.uninstall()
        assertAssociationsRemovedFor(testApp)

        // Assert that association isn't added for a non-existent package
        applyRestoredPayload(payload, userId)
        assertAssociationsRemovedFor(testApp)

        // Re-install package and assert that association is automatically restored
        testApp.install()
        assertAssociationsAddedFor(testApp, MAC_ADDRESS_A)
    }

    @Test
    fun test_applyRestoredPayload_grantsRoleToFuturePackage() {
        // Create a new association and back up
        testApp.associate(MAC_ADDRESS_A, DEVICE_PROFILE_WATCH)
        assertAssociationsAddedFor(testApp, MAC_ADDRESS_A)
        assertRoleGrantedToApp(testApp, DEVICE_PROFILE_WATCH)
        val payload = getBackupPayload(userId)

        // Uninstall app and assert that associations are removed
        testApp.uninstall()
        assertAssociationsRemovedFor(testApp)
        assertRoleRevokedFromApp(testApp, DEVICE_PROFILE_WATCH)

        // Assert that association isn't added for a non-existent package
        applyRestoredPayload(payload, userId)
        assertAssociationsRemovedFor(testApp)
        assertRoleRevokedFromApp(testApp, DEVICE_PROFILE_WATCH)

        // Re-install package and assert that association is automatically restored
        testApp.install()
        assertAssociationsAddedFor(testApp, MAC_ADDRESS_A)
        assertRoleGrantedToApp(testApp, DEVICE_PROFILE_WATCH)
    }

    @Test
    fun test_applyRestoredPayload_badPayloads_noExceptionsThrown() {
        // Empty payload
        applyRestoredPayload("", userId)

        // Bad version number
        applyRestoredPayload("/////w==", userId)

        // Correct version number but bad payload
        applyRestoredPayload("AAAAAKo=", userId)
    }

    @Test
    fun test_applyRestoredPayload_nonProfile_grantsExtraPermissions() = with (testApp) {
        associate(MAC_ADDRESS_A, permissions = PERMISSION_GROUP_NEARBY)

        val payload = getBackupPayload(userId)
        assertNotNull(payload)

        disassociateAll()
        applyRestoredPayload(payload, userId)
        assertAssociationsAddedFor(testApp, MAC_ADDRESS_A)

        nearbyPerms.forEach { p ->
            assertEquals(
                PackageManager.PERMISSION_GRANTED,
                pm.checkPermission(p, packageName)
            )
        }
    }

    @Test
    fun test_applyRestoredPayload_nonProfile_grantsExtraPermissionsToFuturePackage() =
        with (testApp) {
            associate(MAC_ADDRESS_A, permissions = PERMISSION_GROUP_NEARBY)
            val payload = getBackupPayload(userId)
            assertNotNull(payload)

            testApp.uninstall()
            assertAssociationsRemovedFor(testApp)
            applyRestoredPayload(payload, userId)

            testApp.install()
            assertAssociationsAddedFor(testApp, MAC_ADDRESS_A)

            nearbyPerms.forEach { p ->
                assertEquals(
                    PackageManager.PERMISSION_GRANTED,
                    pm.checkPermission(p, packageName)
                )
            }
        }

    @Test
    fun test_applyRestoredPayload_automotiveProjection_doesNotGrantRole() {
        // Associate with automotive projection profile (which is roleless)
        targetApp.associate(MAC_ADDRESS_A, DEVICE_PROFILE_AUTOMOTIVE_PROJECTION)
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_A)
        assertRoleRevokedFromApp(targetApp, DEVICE_PROFILE_AUTOMOTIVE_PROJECTION)

        val payload = getBackupPayload(userId)

        // Clean up association
        targetApp.disassociateAll()
        assertAssociationsRemovedFor(targetApp)

        // Restore and verify association is restored but role is still not granted
        applyRestoredPayload(payload, userId)
        assertAssociationsAddedFor(targetApp, MAC_ADDRESS_A)
        assertRoleRevokedFromApp(targetApp, DEVICE_PROFILE_AUTOMOTIVE_PROJECTION)
    }

    @Test
    fun test_applyRestoredPayload_signatureMismatch() {
        // Create a new association and back up
        testApp.associate(MAC_ADDRESS_A)
        assertAssociationsAddedFor(testApp, MAC_ADDRESS_A)
        val payload = getBackupPayload(userId)

        // Uninstall app and assert that associations are removed
        testApp.uninstall()
        assertAssociationsRemovedFor(testApp)

        // Apply backup payload (restores as pending because package is not installed)
        applyRestoredPayload(payload, userId)
        assertAssociationsRemovedFor(testApp)

        try {
            // Re-install package signed with DIFFERENT key
            testAppDifferentKey.install()

            // Assert that association is NOT restored because of signature mismatch
            // (The pending association should have been discarded when we tried to restore it on install)
            assertAssociationsRemovedFor(testApp)
        } finally {
            testAppDifferentKey.uninstall()
        }
    }

    private fun getBackupPayload(userId: Int) =
            runShellCommand("cmd companiondevice get-backup-payload $userId")

    private fun applyRestoredPayload(payload: String, userId: Int) =
            runShellCommand("cmd companiondevice apply-restored-payload $userId $payload")



    private fun <T> asSecondaryProfile(name: String = "CDM-tester", action: (Int) -> T): T {
        // "Success: created user id XX" where XX is the new user ID
        val out = runShellCommand("pm create-user --profileOf $userId --ephemeral $name")
                .split(" ")
        assumeTrue("Failed to create a secondary user.", out[0].contains("Success"))
        val secondaryUserId = out[out.size - 1].trim().toInt()

        try {
            return action.invoke(secondaryUserId)
        } finally {
            runShellCommand("pm remove-user $secondaryUserId")
        }
    }
}


