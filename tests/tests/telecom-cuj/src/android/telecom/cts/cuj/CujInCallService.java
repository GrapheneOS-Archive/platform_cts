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

package android.telecom.cts.cuj;

import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;
import android.telecom.Call;
import android.telecom.InCallService;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class CujInCallService extends InCallService {

    public static class CujCallCallback extends Call.Callback {
        private final Object mLock = new Object();
        private String mExpectedEvent = null;
        private CountDownLatch mExpectedEventLatch = new CountDownLatch(1);
        private final List<String> mReceivedEvents = new ArrayList<>();

        @Override
        public void onConnectionEvent(Call call, String event, Bundle extras) {
            synchronized (mLock) {
                mReceivedEvents.add(event);
                if (Objects.equals(event, mExpectedEvent)) {
                    mExpectedEventLatch.countDown();
                }
            }
        }

        public void setExpectedEvent(String expectedEvent) {
            synchronized (mLock) {
                mExpectedEvent = expectedEvent;
                mExpectedEventLatch = new CountDownLatch(1);
                if (mReceivedEvents.contains(expectedEvent)) {
                    mExpectedEventLatch.countDown();
                }
            }
        }

        public boolean waitOnExpectedEvent(long timeout) {
            CountDownLatch latch;
            synchronized (mLock) {
                if (mExpectedEvent != null && mReceivedEvents.contains(mExpectedEvent)) {
                    return true;
                }
                latch = mExpectedEventLatch;
            }
            try {
                return latch.await(timeout, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                return false;
            }
        }
    }

    private static final String TAG = CujInCallService.class.getSimpleName();
    public static volatile boolean sIsServiceBound = false;
    public static final Map<String, Call> sCallIdToCall = new ConcurrentHashMap<>();
    public static final Map<String, CujCallCallback> sCallIdToCallback = new ConcurrentHashMap<>();
    public static volatile Call sLastCall = null;
    public static volatile Bundle sLastCallExtrasAtStart = null;

    @Override
    public IBinder onBind(Intent intent) {
        Log.i(TAG, "onBind");
        sIsServiceBound = true;
        return super.onBind(intent);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        Log.i(TAG, "onUnbind");
        sIsServiceBound = false;
        sLastCall = null;
        sLastCallExtrasAtStart = null;
        sCallIdToCall.clear();
        sCallIdToCallback.clear();
        return super.onUnbind(intent);
    }

    @Override
    public void onCallAdded(Call call) {
        Log.i(TAG, String.format("onCallAdded: call=[%s]", call));
        sLastCall = call;
        if (call.getDetails().getExtras() != null) {
            sLastCallExtrasAtStart = call.getDetails().getExtras().deepCopy();
        } else {
            sLastCallExtrasAtStart = null;
        }
        sCallIdToCall.put(call.getDetails().getId(), call);
        CujCallCallback cujCallCallback = new CujCallCallback();
        call.registerCallback(cujCallCallback);
        sCallIdToCallback.put(call.getDetails().getId(), cujCallCallback);
    }

    @Override
    public void onCallRemoved(Call call) {
        Log.i(TAG, String.format("onCallRemoved: call=[%s]", call));
        sCallIdToCall.remove(call.getDetails().getId());
        sCallIdToCallback.remove(call.getDetails().getId());
    }

    public static boolean isServiceBound() {
        return sIsServiceBound;
    }

    public static int getCurrentCallCount() {
        return sCallIdToCall.size();
    }

    public static List<Call> getOngoingCalls() {
        return sCallIdToCall.values().stream().toList();
    }

    public static Call getLastAddedCall() {
        return sLastCall;
    }

    public static Bundle getLastAddedCallExtrasAtStart() {
        return sLastCallExtrasAtStart;
    }

    public static CujCallCallback getCallbackForCall(String callId) {
        return sCallIdToCallback.get(callId);
    }
}

