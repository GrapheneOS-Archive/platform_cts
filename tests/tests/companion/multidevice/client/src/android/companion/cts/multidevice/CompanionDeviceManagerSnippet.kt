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

package android.companion.cts.multidevice

import android.app.Instrumentation
import android.bluetooth.BluetoothManager
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.companion.datatransfer.continuity.TaskContinuityManager
import android.companion.cts.common.CompanionActivity
import android.companion.cts.common.HandoffActivity
import android.companion.cts.common.PrimaryCompanionService
import android.companion.cts.multidevice.CallbackUtils.SystemDataTransferCallback
import android.companion.cts.uicommon.CompanionDeviceManagerUi
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.HandlerExecutor
import android.os.HandlerThread
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.google.android.mobly.snippet.Snippet
import com.google.android.mobly.snippet.rpc.Rpc
import java.util.concurrent.Executor

/**
 * Snippet class that exposes Android APIs in CompanionDeviceManager.
 */
class CompanionDeviceManagerSnippet : Snippet {
    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()!!
    private val context: Context = instrumentation.targetContext
    private val companionDeviceManager = context.getSystemService(Context.COMPANION_DEVICE_SERVICE)
            as CompanionDeviceManager

    private val taskContinuityManager: TaskContinuityManager by lazy {
        context.getSystemService(Context.TASK_CONTINUITY_SERVICE) as TaskContinuityManager
    }

    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val btConnector = BluetoothConnector(btManager.adapter, companionDeviceManager)

    private val uiDevice by lazy { UiDevice.getInstance(instrumentation) }
    private val confirmationUi by lazy { CompanionDeviceManagerUi(uiDevice) }

    private val handlerThread = HandlerThread("Snippet-Aware")
    private val handler: Handler
    private val executor: Executor

    init {
        handlerThread.start()
        handler = Handler(handlerThread.looper)
        executor = HandlerExecutor(handler)
    }

    /**
     * Associate with a nearby device with given name and return newly-created association ID.
     */
    @Rpc(description = "Start device association flow.")
    @Throws(Exception::class)
    fun associate(deviceAddress: String): Int {
        val filter = BluetoothDeviceFilter.Builder()
                .setAddress(deviceAddress)
                .build()
        val request = AssociationRequest.Builder()
                .setSingleDevice(true)
                .addDeviceFilter(filter)
                .build()
        val callback = CallbackUtils.AssociationCallback()
        companionDeviceManager.associate(request, callback, handler)
        val pendingConfirmation = callback.waitForPendingIntent()
                ?: throw RuntimeException("Association is pending but intent sender is null.")
        CompanionActivity.launchAndWait(context)
        CompanionActivity.startIntentSender(pendingConfirmation)
        confirmationUi.waitUntilVisible()
        confirmationUi.scrollToBottom()
        confirmationUi.waitUntilPositiveButtonIsEnabledAndClick()
        confirmationUi.waitUntilGone()

        val (_, result) = CompanionActivity.waitForActivityResult()
        CompanionActivity.safeFinish()
        CompanionActivity.waitUntilGone()

        if (result == null) {
            throw RuntimeException("Association result can't be null.")
        }

        val association = checkNotNull(result.getParcelableExtra(
                CompanionDeviceManager.EXTRA_ASSOCIATION,
                AssociationInfo::class.java
        ))

        return association.id
    }

    /**
     * Request user consent to system data transfer and accept.
     */
    @Rpc(description = "Start permissions sync.")
    fun requestPermissionTransferUserConsent(associationId: Int) {
        val pendingIntent = checkNotNull(
                companionDeviceManager.buildPermissionTransferUserConsentIntent(associationId)
        )
        CompanionActivity.launchAndWait(context)
        CompanionActivity.startIntentSender(pendingIntent)
        confirmationUi.waitUntilSystemDataTransferConfirmationVisible()
        confirmationUi.scrollToBottom()
        confirmationUi.clickPositiveButton()
        confirmationUi.waitUntilGone()

        CompanionActivity.waitForActivityResult()
        CompanionActivity.safeFinish()
        CompanionActivity.waitUntilGone()
    }

    /**
     * Returns the list of association IDs owned by the test app.
     */
    @Rpc(description = "Get my association IDs.")
    @Throws(Exception::class)
    fun getMyAssociations(): List<Int> {
        return companionDeviceManager.myAssociations.stream().map { it.id }.toList()
    }

    /**
     * Returns the association info for the given association ID.
     */
    @Rpc(description = "Get association info.")
    @Throws(Exception::class)
    fun getAssociationInfo(associationId: Int): AssociationInfo {
        return companionDeviceManager.myAssociations
                .first { it.id == associationId }
    }


    /**
     * Disassociate an association with given ID.
     */
    @Rpc(description = "Disassociate device.")
    @Throws(Exception::class)
    fun disassociate(associationId: Int) {
        companionDeviceManager.disassociate(associationId)
    }

    /**
     * Clean up all associations.
     */
    @Rpc(description = "Disassociate all associations.")
    fun disassociateAll() {
        companionDeviceManager.myAssociations.forEach {
            Log.d(TAG, "Disassociating id=${it.id}.")
            companionDeviceManager.disassociate(it.id)
        }
    }

    /**
     * Initiate system data transfer using Bluetooth socket.
     */
    @Rpc(description = "Start permissions sync.")
    fun startPermissionsSync(associationId: Int) {
        val callback = SystemDataTransferCallback()
        companionDeviceManager.startSystemDataTransfer(associationId, executor, callback)
        callback.waitForCompletion()
    }

    @Rpc(description = "Remove bluetooth bond.")
    fun removeBond(associationId: Int): Boolean {
        return companionDeviceManager.removeBond(associationId)
    }

    @Rpc(description = "Start listening for device presence event.")
    fun startObservingDevicePresence(associationId: Int) {
        val request = ObservingDevicePresenceRequest.Builder()
            .setAssociationId(associationId)
            .build()
        companionDeviceManager.startObservingDevicePresence(request)
    }

    @Rpc(description = "Stop listening for device presence event.")
    fun stopObservingDevicePresence(associationId: Int) {
        val request = ObservingDevicePresenceRequest.Builder()
            .setAssociationId(associationId)
            .build()
        companionDeviceManager.stopObservingDevicePresence(request)
    }

    @Rpc(description = "Wait for a BT classic device to connect to a test service.")
    fun isAssociationBtConnected(associationId: Int): Boolean {
        return PrimaryCompanionService.associationIdsForBtBondDevices.contains(associationId)
    }

    @Rpc(description = "Attach client socket.")
    fun attachClientSocket(associationId: Int) {
        btConnector.attachClientSocket(associationId)
    }

    @Rpc(description = "Attach server socket.")
    fun attachServerSocket(associationId: Int) {
        btConnector.attachServerSocket(associationId)
    }

    @Rpc(description = "Remove all sockets.")
    fun detachAllSockets() {
        btConnector.closeAllSockets()
    }

    @Rpc(description = "Check if device is a watch.")
    fun isWatch(): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)
    }

    @Rpc(description = "Check if device is automotive.")
    fun isAutomotive(): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)
    }

    /**
     * Launch a test activity capable of Handoff, and return the hosted task ID of the launched
     * activity.
     */
    @Rpc(description = "Launch a handoff activity with data.")
    fun launchHandoffActivity(handoffData: Int): Int {
        return HandoffActivity.launchHandoffActivity(context, handoffData)
    }

    @Rpc(description = "Launch a handoff activity with fallback URI and web fallback flag.")
    fun launchHandoffActivityWithFallback(handoffData: Int, fallbackUri: String, isWebFallbackOnly: Boolean): Int {
        return HandoffActivity.launchHandoffActivity(context, handoffData, fallbackUri, isWebFallbackOnly)
    }

    @Rpc(description = "Launch a handoff activity with specified handoff enabled state.")
    fun launchHandoffActivityWithHandoffEnabled(handoffData: Int, isHandoffEnabled: Boolean): Int {
        return HandoffActivity.launchHandoffActivity(context, handoffData, isHandoffEnabled = isHandoffEnabled)
    }

    /**
     * Wait for the handoff activity to appear, and return the data it reports.
     */
    @Rpc(description = "Get the data from the handoff activity.")
    fun waitForHandoff(): Int? {
        return HandoffActivity.waitForHandoff()
    }

    @Rpc(description = "Finish the handoff activity.")
    fun finishHandoffActivity() {
        HandoffActivity.finishCurrentInstance()
    }


    @Rpc(description = "Enable handoff for an association.")
    fun enableHandoffForAssociation(associationId: Int) {
        companionDeviceManager.enableSystemDataSyncForTypes(
            associationId,
            CompanionDeviceManager.FLAG_TASK_CONTINUITY)
    }

    @Rpc(description = "Disable handoff for an association.")
    fun disableHandoffForAssociation(associationId: Int) {
        companionDeviceManager.disableSystemDataSyncForTypes(
            associationId,
            CompanionDeviceManager.FLAG_TASK_CONTINUITY)
    }

    @Rpc(description = "Set whether handoff is enabled for the device.")
    fun setHandoffForDeviceEnabled(enabled: Boolean) {
        taskContinuityManager.setHandoffForDeviceEnabled(enabled)
    }

    @Rpc(description = "Test feature state listener by registering, toggling enabled state, verifying callback, and unregistering.")
    fun testHandoffFeatureStateListener(enabled: Boolean): Boolean? {
        val callback = CallbackUtils.HandoffFeatureStateCallback(enabled)
        taskContinuityManager.registerHandoffFeatureStateListener(executor, callback)
        try {
            taskContinuityManager.setHandoffForDeviceEnabled(enabled)
            return callback.waitForCompletion()?.second
        } finally {
            try {
                taskContinuityManager.unregisterHandoffFeatureStateListener(callback)
            } catch (ignored: Exception) {}
        }
    }

    @Rpc(description = "Request task handoff and return the status of the request.")
    fun requestTaskHandoffAndGetStatus(associationId: Int, remoteTaskId: Int): Int? {
        val callback = CallbackUtils.HandoffRequestCallback()
        taskContinuityManager.requestHandoff(associationId, remoteTaskId, executor, callback)
        return callback.waitForCompletion()?.resultCode
    }

    @Rpc(description = "Confirm if a task has been received by registering a listener and reading the first update.")
    fun wasRemoteTaskReceived(taskId: Int): Boolean {
        val remoteTaskCallback = CallbackUtils.RemoteTaskCallback()
        taskContinuityManager.registerRemoteTaskListener(executor, remoteTaskCallback)
        try {
            val latestRemoteTasks =
                remoteTaskCallback.waitForCompletion() ?: error("Remote task listener timed out.")
            return latestRemoteTasks.any { it.taskId == taskId }
        } finally {
            try {
                taskContinuityManager.unregisterRemoteTaskListener(remoteTaskCallback)
            } catch (ignored: Exception) {}
        }
    }

    @Rpc(description = "Get current remote task IDs by temporarily registering a remote task listener.")
    fun getRemoteTaskIds(): List<Int> {
        val remoteTaskCallback = CallbackUtils.RemoteTaskCallback()
        taskContinuityManager.registerRemoteTaskListener(executor, remoteTaskCallback)
        try {
            val latestRemoteTasks = remoteTaskCallback.waitForCompletion()
            return latestRemoteTasks?.map { it.taskId } ?: emptyList()
        } finally {
            try {
                taskContinuityManager.unregisterRemoteTaskListener(remoteTaskCallback)
            } catch (ignored: Exception) {}
        }
    }

    companion object {
        private const val TAG = "CDM_CompanionDeviceManagerSnippet"
    }
}
