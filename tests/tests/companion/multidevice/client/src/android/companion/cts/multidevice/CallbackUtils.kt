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

import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager
import android.companion.CompanionException
import android.companion.datatransfer.continuity.TaskContinuityManager
import android.companion.datatransfer.continuity.RemoteTask
import android.content.IntentSender
import android.os.OutcomeReceiver
import android.security.attestationverification.VerificationToken
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.BiConsumer

/** Blocking callbacks for CDM callbacks. */
object CallbackUtils {
    private const val TAG = "CDM_CallbackUtils"
    private const val CALLBACK_TIMEOUT_SEC = 30L

    class AssociationCallback : CompanionDeviceManager.Callback() {
        private val pending = CountDownLatch(1)
        private val created = CountDownLatch(1)

        private var pendingIntent: IntentSender? = null
        private var associationInfo: AssociationInfo? = null
        private var error: String? = null

        override fun onAssociationPending(intentSender: IntentSender) {
            this.pendingIntent = intentSender
            pending.countDown()
        }

        override fun onAssociationCreated(associationInfo: AssociationInfo) {
            this.associationInfo = associationInfo
            created.countDown()
        }

        override fun onFailure(error: CharSequence?) {
            this.error = error?.toString() ?: "There was an unexpected failure."
            pending.countDown()
            created.countDown()
        }

        fun waitForPendingIntent(): IntentSender? {
            if (!pending.await(CALLBACK_TIMEOUT_SEC, SECONDS)) {
                throw TimeoutException("Pending association request timed out.")
            }

            error?.let {
                throw RuntimeException(it)
            }

            return pendingIntent
        }

        fun waitForAssociation(): AssociationInfo? {
            if (!created.await(CALLBACK_TIMEOUT_SEC, SECONDS)) {
                throw TimeoutException("Association request timed out.")
            }

            error?.let {
                throw RuntimeException(it)
            }

            return associationInfo
        }
    }

    class SystemDataTransferCallback : OutcomeReceiver<Void, CompanionException> {
        private val completed = CountDownLatch(1)

        private var error: CompanionException? = null

        override fun onResult(result: Void?) {
            completed.countDown()
        }

        override fun onError(error: CompanionException) {
            this.error = error
            completed.countDown()
        }

        fun waitForCompletion() {
            if (!completed.await(CALLBACK_TIMEOUT_SEC, SECONDS)) {
                throw TimeoutException("System data transfer timed out.")
            }

            error?.let {
                throw it
            }
        }
    }

    class AttestationVerificationCallback : BiConsumer<Int, VerificationToken?> {
        private val completed = CountDownLatch(1)
        private val result = AtomicBoolean(false)

        override fun accept(resultCode: Int, token: VerificationToken?) {
            result.set(resultCode == 0)
            completed.countDown()
        }

        fun waitForResult(): Boolean {
            if (!completed.await(CALLBACK_TIMEOUT_SEC, SECONDS)) {
                throw TimeoutException("Attestation verification timed out.")
            }

            return result.get()
        }
    }

    class HandoffRequestCallback : TaskContinuityManager.HandoffRequestCallback {
        private val completed = CountDownLatch(1)

        var result: Result? = null

        data class Result(val associationId: Int, val remoteTaskId: Int, val resultCode: Int)

        override fun onHandoffRequestFinished(
            associationId: Int,
            remoteTaskId: Int,
            resultCode: Int,
        ) {
            result = Result(associationId, remoteTaskId, resultCode)
            completed.countDown()
        }

        fun waitForCompletion(): Result? {
            if (!completed.await(CALLBACK_TIMEOUT_SEC, SECONDS)) {
                throw TimeoutException("Handoff request timed out.")
            }

            return result
        }
    }

    class HandoffFeatureStateCallback(private val expectedEnabled: Boolean) : TaskContinuityManager.HandoffFeatureStateListener {
        private val completed = CountDownLatch(1)
        var result: Pair<Boolean, Boolean>? = null

        override fun onHandoffFeatureStateChanged(associationId: Int, isEnabled: Boolean) {
            if (isEnabled == expectedEnabled) {
                result = Pair(true, isEnabled)
                completed.countDown()
            }
        }

        fun waitForCompletion(): Pair<Boolean, Boolean>? {
            if (!completed.await(CALLBACK_TIMEOUT_SEC, SECONDS)) {
                throw TimeoutException("Handoff feature state listener timed out.")
            }

            return result
        }
    }

    class RemoteTaskCallback() : TaskContinuityManager.RemoteTaskListener {

        private val callCountLatch = CountDownLatch(1)
        var lastRemoteTasks: List<RemoteTask> = emptyList()

        override fun onRemoteTasksChanged(remoteTasks: List<RemoteTask>) {
            lastRemoteTasks = remoteTasks
            callCountLatch.countDown()
        }

        fun waitForCompletion(): List<RemoteTask> {
            if (!callCountLatch.await(CALLBACK_TIMEOUT_SEC, SECONDS)) {
                throw TimeoutException("Remote task listener timed out.")
            }

            return lastRemoteTasks
        }
    }
}

