/*
 * Copyright (C) 2019 The Android Open Source Project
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
package android.telephony.cts;

import android.content.Intent;
import android.telephony.NetworkSecurityEvent;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class AsyncSmsMessageListener {

    private static final AsyncSmsMessageListener sInstance = new AsyncSmsMessageListener();

    public static final AsyncSmsMessageListener getInstance() {
        return sInstance;
    }

    private final LinkedBlockingQueue<String> mMessages = new LinkedBlockingQueue<>(1);
    private final LinkedBlockingQueue<Intent> mSentMessageResults = new LinkedBlockingQueue<>(1);
    private final LinkedBlockingQueue<Intent> mDeliveredMessageResults =
            new LinkedBlockingQueue<>(1);
    private final LinkedBlockingQueue<NetworkSecurityEvent> mNetworkSecurityEvents =
            new LinkedBlockingQueue<>(1);
    private final LinkedBlockingQueue<Intent> mSmsReceivedIntents = new LinkedBlockingQueue<>(1);
    private final LinkedBlockingQueue<Intent> mSmsDeliverIntents = new LinkedBlockingQueue<>(1);
    private final LinkedBlockingQueue<Intent> mSmsNetworkSecurityEventIntents =
            new LinkedBlockingQueue<>(1);

    /**
     * Clear internal cache data.
     */
    public void clear() {
        mMessages.clear();
        mSentMessageResults.clear();
        mDeliveredMessageResults.clear();
        mNetworkSecurityEvents.clear();
        mSmsReceivedIntents.clear();
        mSmsDeliverIntents.clear();
        mSmsNetworkSecurityEventIntents.clear();
    }

    /**
     * Offer a SMS message to the queue of SMS messages waiting to be processed.
     */
    public void offerSmsMessage(String smsMessage) {
        mMessages.offer(smsMessage);
    }

    /**
     * Wait for timeoutMs for a incoming SMS message to be received and return that SMS message,
     * or null if the SMS message was not received before the timeout.
     */
    public String waitForSmsMessage(int timeoutMs) {
        try {
            return mMessages.poll(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return null;
        }
    }

    /**
     * Offer a message sent intent to the queue.
     *
     * @param intent The intent to offer.
     */
    public void offerMessageSentIntent(Intent intent) {
        mSentMessageResults.offer(intent);
    }

    /**
     * Wait for a message sent intent to be received.
     *
     * @param timeoutMs The timeout in milliseconds.
     * @return The message sent intent, or null if timeout occurs.
     */
    public Intent waitForMessageSentIntent(int timeoutMs) {
        try {
            return mSentMessageResults.poll(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return null;
        }
    }

    /**
     * Offer a message delivered intent to the queue.
     *
     * @param intent The intent to offer.
     */
    public void offerMessageDeliveredIntent(Intent intent) {
        mDeliveredMessageResults.offer(intent);
    }

    /**
     * Wait for a message delivered intent to be received.
     *
     * @param timeoutMs The timeout in milliseconds.
     * @return The message delivered intent, or null if timeout occurs.
     */
    public Intent waitForMessageDeliveredIntent(int timeoutMs) {
        try {
            return mDeliveredMessageResults.poll(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return null;
        }
    }

    /**
     * Offer a network security event to the queue.
     *
     * @param event The event to offer.
     */
    public void offerNetworkSecurityEvent(NetworkSecurityEvent event) {
        mNetworkSecurityEvents.offer(event);
    }

    /**
     * Wait for a network security event to be received.
     *
     * @param timeoutMs The timeout in milliseconds.
     * @return The network security event, or null if timeout occurs.
     */
    public NetworkSecurityEvent waitForNetworkSecurityEvent(int timeoutMs) {
        try {
            return mNetworkSecurityEvents.poll(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return null;
        }
    }

    /**
     * Offer a SMS received intent to the queue.
     *
     * @param intent The intent to offer.
     */
    public void offerSmsReceivedIntent(Intent intent) {
        mSmsReceivedIntents.offer(intent);
    }

    /**
     * Wait for a SMS received intent to be received.
     *
     * @param timeoutMs The timeout in milliseconds.
     * @return The SMS received intent, or null if timeout occurs.
     */
    public Intent waitForSmsReceivedIntent(int timeoutMs) {
        try {
            return mSmsReceivedIntents.poll(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return null;
        }
    }

    /**
     * Offer a SMS deliver intent to the queue.
     *
     * @param intent The intent to offer.
     */
    public void offerSmsDeliverIntent(Intent intent) {
        mSmsDeliverIntents.offer(intent);
    }

    /**
     * Wait for a SMS deliver intent to be received.
     *
     * @param timeoutMs The timeout in milliseconds.
     * @return The SMS deliver intent, or null if timeout occurs.
     */
    public Intent waitForSmsDeliverIntent(int timeoutMs) {
        try {
            return mSmsDeliverIntents.poll(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return null;
        }
    }

    /**
     * Offer a SMS network security event intent to the queue.
     *
     * @param intent The intent to offer.
     */
    public void offerSmsNetworkSecurityEventIntent(Intent intent) {
        mSmsNetworkSecurityEventIntents.offer(intent);
    }

    /**
     * Wait for a SMS network security event intent to be received.
     *
     * @param timeoutMs The timeout in milliseconds.
     * @return The SMS network security event intent, or null if timeout occurs.
     */
    public Intent waitForSmsNetworkSecurityEventIntent(int timeoutMs) {
        try {
            return mSmsNetworkSecurityEventIntents.poll(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return null;
        }
    }
}
