/*
 * Copyright (C) 2021 The Android Open Source Project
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

package android.companion.cts.common

import android.companion.ActionRequest
import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.companion.DevicePresenceEvent.EVENT_BT_CONNECTED
import android.companion.DevicePresenceEvent.EVENT_BT_DISCONNECTED
import android.content.Intent
import android.os.Handler
import android.os.ParcelUuid
import android.util.Log
import java.util.Collections.synchronizedMap
import java.util.Collections.synchronizedSet
import java.util.Queue
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

sealed class CompanionService<T : CompanionService<T>>(
    private val instanceHolder: InstanceHolder<T>
) : CompanionDeviceService() {
    @Volatile var isBound: Boolean = false
        private set(isBound) {
            Log.d(TAG, "$this.isBound=$isBound")
            if (!isBound && !connectedDevices.isEmpty()) {
                error("Unbinding while there are connected devices")
            }
            field = isBound
        }

    var currentEvent: Int = -2
    val receivedActionRequests: Queue<Pair<Int, Int>> = ConcurrentLinkedQueue()
    val connectedDevices: Collection<AssociationInfo>
        get() = _connectedDevices.values

    val associationIdsForConnectedDevices: Collection<Int>
        get() = _connectedDevices.keys

    val connectedUuidDevices: MutableSet<ParcelUuid?> = synchronizedSet(mutableSetOf())

    val associationIdsForBtBondDevices: MutableSet<Int> = synchronizedSet(mutableSetOf())

    private val _connectedDevices: MutableMap<Int, AssociationInfo> =
            synchronizedMap(mutableMapOf())

    override fun onCreate() {
        Log.d(TAG, "$this.onCreate()")
        super.onCreate()
        instanceHolder.instance = this as T
    }

    override fun onBindCompanionDeviceService(intent: Intent) {
        Log.d(TAG, "$this.onBindCompanionDeviceService()")
        isBound = true
    }

    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        Log.d(TAG, "$this.onDevice_Appeared(), association=$associationInfo")
        _connectedDevices[associationInfo.id] = associationInfo

        super.onDeviceAppeared(associationInfo)
    }

    override fun onDeviceDisappeared(associationInfo: AssociationInfo) {
        Log.d(TAG, "$this.onDevice_Disappeared(), association=$associationInfo")
        _connectedDevices.remove(associationInfo.id)

        super.onDeviceDisappeared(associationInfo)
    }

    override fun onDevicePresenceEvent(devicePresenceEvent: DevicePresenceEvent) {
        currentEvent = devicePresenceEvent.event

        if (devicePresenceEvent.uuid == null) {
            Log.i(
                TAG,
                "$this.onDevicePresenceEvent(), " +
                        "association id=${devicePresenceEvent.associationId}" +
                        " event is: $currentEvent"
            )

            var associationId: Int = devicePresenceEvent.associationId
            if (currentEvent == EVENT_BT_CONNECTED) {
                associationIdsForBtBondDevices.add(associationId)
            } else if (currentEvent == EVENT_BT_DISCONNECTED) {
                associationIdsForBtBondDevices.remove(associationId)
                    ?: error("onDeviceDisconnected() has not been called for association with id " +
                            "${devicePresenceEvent.associationId}")
            }
        } else {
            val uuid: ParcelUuid? = devicePresenceEvent.uuid
            Log.i(TAG, "$this.onDeviceEvent(), ParcelUuid=$uuid event is: $currentEvent")
            if (currentEvent == EVENT_BT_CONNECTED) {
                connectedUuidDevices.add(uuid)
            } else if (currentEvent == EVENT_BT_DISCONNECTED) {
                if (!connectedUuidDevices.remove(uuid)) {
                    error(
                        "onDeviceEvent() with event " +
                                "$EVENT_BT_CONNECTED has not been called"
                    )
                }
            }
        }

        super.onDevicePresenceEvent(devicePresenceEvent)
    }

    override fun onActionRequested(
        associationInfo: AssociationInfo,
        request: ActionRequest,
    ) {
        super.onActionRequested(associationInfo, request)
        Log.i(
            TAG,
            "$this.onActionRequested() associationId=${associationInfo.id}, request=$request"
        )
        receivedActionRequests.offer(associationInfo.id to request.action)
    }

    val receivedTrustPairingPending: Queue<Int> = ConcurrentLinkedQueue()
    val receivedTrustPairingCanceledFromRemote: Queue<Int> = ConcurrentLinkedQueue()
    val receivedDeviceTrusted: Queue<Int> = ConcurrentLinkedQueue()
    val receivedDeviceTrustFailure: Queue<Pair<Int, Int>> = ConcurrentLinkedQueue()

    override fun onTrustPairingResponsePending(
        associationInfo: AssociationInfo,
        intentSender: android.content.IntentSender
    ) {
        super.onTrustPairingResponsePending(associationInfo, intentSender)
        Log.i(TAG, "$this.onTrustPairingResponsePending() associationId=${associationInfo.id}")
        receivedTrustPairingPending.offer(associationInfo.id)
        try {
            startIntentSender(intentSender, null, 0, 0, 0)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch trust pairing response: ${e.message}")
        }
    }

    override fun onTrustPairingCanceledFromRemote(
        associationInfo: AssociationInfo,
        cancelIntentSender: android.content.IntentSender
    ) {
        super.onTrustPairingCanceledFromRemote(associationInfo, cancelIntentSender)
        Log.i(TAG, "$this.onTrustPairingCanceledFromRemote() associationId=${associationInfo.id}")
        receivedTrustPairingCanceledFromRemote.offer(associationInfo.id)
        try {
            startIntentSender(cancelIntentSender, null, 0, 0, 0)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch cancel trust pairing: ${e.message}")
        }
    }

    override fun onDeviceTrusted(associationInfo: AssociationInfo) {
        super.onDeviceTrusted(associationInfo)
        Log.i(TAG, "$this.onDeviceTrusted() associationId=${associationInfo.id}")
        receivedDeviceTrusted.offer(associationInfo.id)
    }

    override fun onDeviceTrustFailure(
        associationInfo: AssociationInfo,
        errorCode: Int
    ) {
        super.onDeviceTrustFailure(associationInfo, errorCode)
        Log.i(TAG, "$this.onDeviceTrustFailure()" +
                " associationId=${associationInfo.id}, errorCode=$errorCode")
        receivedDeviceTrustFailure.offer(associationInfo.id to errorCode)
    }

    // For now, we need to "post" a Runnable that sets isBound to false to the Main Thread's
    // Handler, because this may be called between invocations of
    // CompanionDeviceService.Stub.onDeviceAppeared() and the "real"
    // CompanionDeviceService.onDeviceAppeared(), which would cause an error() in isBound setter.
    override fun onUnbind(intent: Intent?) = super.onUnbind(intent)
            .also {
                Log.d(TAG, "$this.onUnbind()")
                Handler.getMain().post { isBound = false }
            }

    override fun onDestroy() {
        Log.d(TAG, "$this.onDestroy()")
        instanceHolder.instance = null
        super.onDestroy()
    }

    fun removeConnectedDevice(associationId: Int) {
        _connectedDevices.remove(associationId)
    }

    fun clearConnectedDevices() {
        _connectedDevices.clear()
    }
}

sealed class InstanceHolder<T : CompanionService<T>> {
    // Need synchronization, because the setter will be called from the Main thread, while the
    // getter is expected to be called mostly from the instrumentation thread.
    var instance: T? = null
        @Synchronized internal set

        @Synchronized get

    val isBound: Boolean
        get() = instance?.isBound ?: false

    val connectedDevices: Collection<AssociationInfo>
        get() = instance?.connectedDevices ?: emptySet()

    val connectedBtBondDevices: Collection<AssociationInfo>
        get() = instance?.connectedDevices ?: emptySet()

    val connectedUuidBondDevices: Collection<ParcelUuid?>
        get() = instance?.connectedUuidDevices ?: emptySet()

    val associationIdsForConnectedDevices: Collection<Int>
        get() = instance?.associationIdsForConnectedDevices ?: emptySet()

    val associationIdsForBtBondDevices: Collection<Int>
        get() = instance?.associationIdsForBtBondDevices ?: emptySet()

    fun waitForBind(timeout: Duration = 1.seconds) {
        if (!waitFor(timeout) { isBound }) {
            throw AssertionError("Service hasn't been bound")
        }
    }

    fun waitForUnbind(timeout: Duration) {
        if (!waitFor(timeout) { !isBound }) {
            throw AssertionError("Service hasn't been unbound")
        }
    }

    fun waitAssociationToAppear(associationId: Int, timeout: Duration = 1.seconds) {
        val appeared = waitFor(timeout) {
            associationIdsForConnectedDevices.contains(associationId)
        }
        if (!appeared) {
            throw AssertionError("""Association with $associationId hasn't "appeared"""")
        }
    }

    fun waitAssociationToDisappear(associationId: Int, timeout: Duration = 1.seconds) {
        val gone = waitFor(timeout) {
            !associationIdsForConnectedDevices.contains(associationId)
        }
        if (!gone) throw AssertionError("""Association with $associationId hasn't "disappeared"""")
    }

    fun waitAssociationToBtConnect(associationId: Int, timeout: Duration = 1.seconds) {
        val appeared = waitFor(timeout) {
            associationIdsForBtBondDevices.contains(associationId)
        }
        if (!appeared) {
            throw AssertionError("""Association with$associationId hasn't "connected"""")
        }
    }

    fun waitAssociationToBtDisconnect(associationId: Int, timeout: Duration = 1.seconds) {
        val gone = waitFor(timeout) {
            !associationIdsForBtBondDevices.contains(associationId)
        }
        if (!gone) {
            throw AssertionError("""Association with $associationId hasn't "disconnected"""")
        }
    }

    fun waitDeviceUuidConnect(uuid: ParcelUuid, timeout: Duration = 1.seconds) {
        val appeared = waitFor(timeout) {
            connectedUuidBondDevices.contains(uuid)
        }
        if (!appeared) {
            throw AssertionError("""Uuid $uuid hasn't "connected"""")
        }
    }

    fun waitDeviceUuidDisconnect(uuid: ParcelUuid, timeout: Duration = 1.seconds) {
        val gone = waitFor(timeout) {
            !connectedUuidBondDevices.contains(uuid)
        }
        if (!gone) {
            throw AssertionError("""Uuid $uuid hasn't "disconnected"""")
        }
    }

    // This is a useful function to use to conveniently "forget" that a device is currently present.
    // Use to bypass the "unbinding while there are connected devices" for simulated devices.
    // (Don't worry! they would have removed themselves after 1 minute anyways!)
    fun forgetDevicePresence(associationId: Int) {
        instance?.removeConnectedDevice(associationId)
    }

    fun clearDeviceUuidPresence() {
        instance?.connectedUuidDevices?.clear()
    }

    fun clearConnectedDevices() {
        instance?.clearConnectedDevices()
    }

    fun getCurrentEvent(): Int? {
        return instance?.currentEvent
    }

    fun clearReceivedActions() {
        instance?.receivedActionRequests?.clear()
    }

    fun waitToActionRequest(
        timeout: Duration = 1.seconds,
        expectedAssociationId: Int,
        expectedAction: Int
    ) {
        val found = waitFor(timeout) {
            // Peek at the next item without removing it
            val nextAction = instance?.receivedActionRequests?.peek()
            if (nextAction == null) return@waitFor false

            // Check if it matches what we expect
            val (associationId, action) = nextAction
            associationId == expectedAssociationId && action == expectedAction
        }

        if (!found) {
            throw AssertionError(
                "Action request with id=$expectedAssociationId and action=$expectedAction " +
                        "has not been received. " +
                        "Queue head is ${instance?.receivedActionRequests?.peek()}"
            )
        }
        // If found, remove it from the queue
        instance?.receivedActionRequests?.poll()
    }

    /**
     * Asserts that no onActionRequest callback is received within a short timeout.
     */
    fun assertNoActionRequest(timeout: Duration = 1.seconds) {
        // waitFor polls until the lambda returns true. We check if the queue becomes non-empty.
        val actionWasReceived = waitFor(timeout) {
            instance?.receivedActionRequests?.isNotEmpty() == true
        }

        // If an action was received within the timeout, it's a test failure.
        if (actionWasReceived) {
            throw AssertionError(
                "onActionStateChanged was called unexpectedly. " +
                        "Received: ${instance?.receivedActionRequests?.peek()}"
            )
        }
    }

    fun waitToTrustPairingResponsePending(
        expectedAssociationId: Int,
        timeout: Duration = 1.seconds
    ) {
        val found = waitFor(timeout) {
            instance?.receivedTrustPairingPending?.contains(expectedAssociationId) == true
        }

        if (!found) {
            throw AssertionError(
                "onTrustPairingResponsePending with id=$expectedAssociationId has not been received."
            )
        }
        instance?.receivedTrustPairingPending?.remove(expectedAssociationId)
    }

    fun waitToTrustPairingCanceledFromRemote(
        expectedAssociationId: Int,
        timeout: Duration = 1.seconds
    ) {
        val found = waitFor(timeout) {
            instance?.receivedTrustPairingCanceledFromRemote?.contains(expectedAssociationId) == true
        }

        if (!found) {
            throw AssertionError(
                "onTrustPairingCanceledFromRemote with id=$expectedAssociationId has not been received."
            )
        }
        instance?.receivedTrustPairingCanceledFromRemote?.remove(expectedAssociationId)
    }

    fun waitToDeviceTrusted(
        expectedAssociationId: Int,
        timeout: Duration = 1.seconds
    ) {
        val found = waitFor(timeout) {
            instance?.receivedDeviceTrusted?.contains(expectedAssociationId) == true
        }

        if (!found) {
            throw AssertionError(
                "onDeviceTrusted with id=$expectedAssociationId has not been received."
            )
        }
        instance?.receivedDeviceTrusted?.remove(expectedAssociationId)
    }

    fun waitToDeviceTrustFailure(
        expectedAssociationId: Int,
        expectedErrorCode: Int,
        timeout: Duration = 2.seconds
    ) {
        val expected = expectedAssociationId to expectedErrorCode
        val found = waitFor(timeout) {
            instance?.receivedDeviceTrustFailure?.contains(expected) == true
        }

        if (!found) {
            throw AssertionError(
                "onDeviceTrustFailure with id=$expectedAssociationId and code=$expectedErrorCode has not been received."
            )
        }
        instance?.receivedDeviceTrustFailure?.remove(expected)
    }
}

class PrimaryCompanionService : CompanionService<PrimaryCompanionService>(Companion) {
    companion object : InstanceHolder<PrimaryCompanionService>()
}

class SecondaryCompanionService : CompanionService<SecondaryCompanionService>(Companion) {
    companion object : InstanceHolder<SecondaryCompanionService>()
}

class MissingPermissionCompanionService : CompanionService<
        MissingPermissionCompanionService>(Companion) {
    companion object : InstanceHolder<MissingPermissionCompanionService>()
}

class MissingIntentFilterActionCompanionService : CompanionService<
        MissingIntentFilterActionCompanionService>(Companion) {
    companion object : InstanceHolder<MissingIntentFilterActionCompanionService>()
}
