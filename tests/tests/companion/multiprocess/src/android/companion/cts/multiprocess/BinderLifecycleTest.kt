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

package android.companion.cts.multiprocess

import android.Manifest.permission.REQUEST_COMPANION_SELF_MANAGED
import android.Manifest.permission.USE_COMPANION_TRANSPORTS
import android.companion.ActionRequest
import android.companion.ActionResult
import android.companion.DevicePresenceEvent
import android.companion.cts.common.DEVICE_DISPLAY_NAME_A
import android.companion.cts.common.PRIMARY_PROCESS_NAME
import android.companion.cts.common.SECONDARY_PROCESS_NAME
import android.companion.cts.common.TestBase
import android.companion.cts.common.assertApplicationBinds
import android.companion.cts.common.assertApplicationRemainsBound
import android.companion.cts.common.assertApplicationUnbinds
import android.companion.cts.common.killProcess
import android.companion.cts.common.PrimaryCompanionService
import android.companion.cts.common.SecondaryCompanionService
import android.os.SystemClock
import android.platform.test.annotations.AppModeFull
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.function.BiConsumer
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Test CDM behavior at various parts of binder lifecycle.
 *
 * Run: atest CtsCompanionDeviceManagerMultiProcessTestCases:BinderLifecycleTest
 */
@AppModeFull(reason = "CompanionDeviceManager APIs are not available to the instant apps.")
@RunWith(AndroidJUnit4::class)
class BinderLifecycleTest : TestBase() {
    private val executor = Executors.newSingleThreadExecutor()

    @Test
    fun test_binderDied_primaryProcess() {
        // Create a self-managed association.
        val associationId = createSelfManagedAssociation(DEVICE_DISPLAY_NAME_A)

        // Publish device's presence and wait for callback.
        withShellPermissionIdentity(REQUEST_COMPANION_SELF_MANAGED) {
            cdm.notifyDevicePresence(
                associationId,
                DevicePresenceEvent.Builder()
                    .setAssociationId(associationId)
                    .setEvent(DevicePresenceEvent.EVENT_SELF_MANAGED_NEARBY)
                    .build()
            )
        }
        assertApplicationBinds(cdm)
        PrimaryCompanionService.waitForBind()

        // Kill primary process
        killProcess(PRIMARY_PROCESS_NAME)

        assertApplicationUnbinds(cdm)
    }

    @Test
    fun test_binderDied_actionRequest_failedToActivate() {
        val associationId = createSelfManagedAssociation(DEVICE_DISPLAY_NAME_A)
        val associationIdArray = intArrayOf(associationId)

        withShellPermissionIdentity(REQUEST_COMPANION_SELF_MANAGED) {
            cdm.notifyDevicePresence(
                associationId,
                DevicePresenceEvent.Builder()
                    .setAssociationId(associationId)
                    .setEvent(DevicePresenceEvent.EVENT_SELF_MANAGED_NEARBY)
                    .build()
            )
        }
        assertApplicationBinds(cdm)
        PrimaryCompanionService.waitForBind()

        var receivedResult: ActionResult? = null
        val latch = CountDownLatch(1)

        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS) {
            cdm.setRequestActionAllowList(listOf("TestService"))

            cdm.setOnActionResultListener(
                associationIdArray,
                "TestService",
                executor,
                BiConsumer { id: Int, result: ActionResult ->
                    if (id == associationId) {
                        receivedResult = result
                        latch.countDown()
                    }
                }
            )

            val request = ActionRequest.Builder(
                ActionRequest.REQUEST_TRANSPORT,
                ActionRequest.OP_ACTIVATE
            ).build()
            cdm.requestAction(request, "TestService", associationIdArray)
        }

        PrimaryCompanionService.waitToActionRequest(
            expectedAssociationId = associationId,
            expectedAction = ActionRequest.REQUEST_TRANSPORT
        )

        killProcess(PRIMARY_PROCESS_NAME)

        assertTrue(latch.await(5, TimeUnit.SECONDS), "Did not receive ActionResult from CDM")
        assertEquals(ActionResult.RESULT_FAILED_TO_ACTIVATE, receivedResult?.resultCode)

        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS) {
            cdm.clearOnActionResultListener("TestService")
            cdm.setRequestActionAllowList(null)
        }
        assertApplicationUnbinds(cdm)
    }

    @Test
    fun test_binderDied_actionRequest_deactivated() {
        val associationId = createSelfManagedAssociation(DEVICE_DISPLAY_NAME_A)
        val associationIdArray = intArrayOf(associationId)

        withShellPermissionIdentity(REQUEST_COMPANION_SELF_MANAGED) {
            cdm.notifyDevicePresence(
                associationId,
                DevicePresenceEvent.Builder()
                    .setAssociationId(associationId)
                    .setEvent(DevicePresenceEvent.EVENT_SELF_MANAGED_NEARBY)
                    .build()
            )
        }
        assertApplicationBinds(cdm)
        PrimaryCompanionService.waitForBind()

        var receivedResult: ActionResult? = null
        val activatedLatch = CountDownLatch(1)
        val deactivatedLatch = CountDownLatch(1)

        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS) {
            cdm.setRequestActionAllowList(listOf("TestService"))

            cdm.setOnActionResultListener(
                associationIdArray,
                "TestService",
                executor,
                BiConsumer { id: Int, result: ActionResult ->
                    if (id == associationId) {
                        receivedResult = result
                        if (result.resultCode == ActionResult.RESULT_ACTIVATED) {
                            activatedLatch.countDown()
                        } else if (result.resultCode == ActionResult.RESULT_DEACTIVATED) {
                            deactivatedLatch.countDown()
                        }
                    }
                }
            )

            val request = ActionRequest.Builder(
                ActionRequest.REQUEST_TRANSPORT,
                ActionRequest.OP_ACTIVATE
            ).build()
            cdm.requestAction(request, "TestService", associationIdArray)
        }

        PrimaryCompanionService.waitToActionRequest(
            expectedAssociationId = associationId,
            expectedAction = ActionRequest.REQUEST_TRANSPORT
        )

        val resultFromApp = ActionResult.Builder(
            ActionRequest.REQUEST_TRANSPORT,
            ActionResult.RESULT_ACTIVATED
        ).build()
        withShellPermissionIdentity(REQUEST_COMPANION_SELF_MANAGED) {
            cdm.notifyActionResult(associationId, resultFromApp)
        }

        assertTrue(
            activatedLatch.await(5, TimeUnit.SECONDS),
            "Did not receive RESULT_ACTIVATED from CDM"
        )

        killProcess(PRIMARY_PROCESS_NAME)

        assertTrue(
            deactivatedLatch.await(5, TimeUnit.SECONDS),
            "Did not receive RESULT_DEACTIVATED from CDM"
        )
        assertEquals(ActionResult.RESULT_DEACTIVATED, receivedResult?.resultCode)

        withShellPermissionIdentity(USE_COMPANION_TRANSPORTS) {
            cdm.clearOnActionResultListener("TestService")
            cdm.setRequestActionAllowList(null)
        }
        assertApplicationUnbinds(cdm)
    }

    @Test
    fun test_binderDied_secondaryProcess() {
        // Create a self-managed association.
        val associationId = createSelfManagedAssociation(DEVICE_DISPLAY_NAME_A)

        // Publish device's presence and wait for callback.
        withShellPermissionIdentity(REQUEST_COMPANION_SELF_MANAGED) {
            cdm.notifyDevicePresence(
                associationId,
                DevicePresenceEvent.Builder()
                    .setAssociationId(associationId)
                    .setEvent(DevicePresenceEvent.EVENT_SELF_MANAGED_NEARBY)
                    .build()
            )
        }
        assertApplicationBinds(cdm)
        SecondaryCompanionService.waitForBind()

        // Kill secondary process
        killProcess(SECONDARY_PROCESS_NAME)
        assertApplicationRemainsBound(cdm)
    }
}
