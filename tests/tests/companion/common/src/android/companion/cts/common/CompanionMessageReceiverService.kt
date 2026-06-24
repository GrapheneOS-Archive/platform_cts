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

package android.companion.cts.common

import android.companion.CompanionMessageService
import java.util.concurrent.LinkedBlockingQueue

class CompanionMessageReceiverService : CompanionMessageService() {

    override fun onMessageReceived(associationId: Int, messageType: Int, message: ByteArray) {
        receivedMessages.offer(ReceivedMessage(associationId, messageType, message))
    }

    data class ReceivedMessage(
        val associationId: Int,
        val messageType: Int,
        val payload: ByteArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ReceivedMessage) return false
            if (associationId != other.associationId) return false
            if (messageType != other.messageType) return false
            if (!payload.contentEquals(other.payload)) return false
            return true
        }

        override fun hashCode(): Int {
            var result = associationId
            result = 31 * result + messageType
            result = 31 * result + payload.contentHashCode()
            return result
        }
    }

    companion object {
        val receivedMessages = LinkedBlockingQueue<ReceivedMessage>()

        fun clearQueue() {
            receivedMessages.clear()
        }
    }
}
