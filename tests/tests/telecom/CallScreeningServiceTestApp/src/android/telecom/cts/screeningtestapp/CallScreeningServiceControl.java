/*
 * Copyright (C) 2018 The Android Open Source Project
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
 * limitations under the License
 */

package android.telecom.cts.screeningtestapp;

import android.annotation.SuppressLint;
import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.telecom.CallScreeningService;
import android.util.Log;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@SuppressLint("NewApi")
public class CallScreeningServiceControl extends Service {
    private static final int ASYNC_TIMEOUT = 10000;
    private static final String TAG = CallScreeningServiceControl.class.getSimpleName();
    public static final String CONTROL_INTERFACE_ACTION =
            "android.telecom.cts.screeningtestapp.ACTION_CONTROL_CALL_SCREENING_SERVICE";
    public static final ComponentName CONTROL_INTERFACE_COMPONENT =
            new ComponentName(
                    "android.telecom.cts.screeningtestapp",
                    "android.telecom.cts.screeningtestapp.CallScreeningServiceControl");

    private static CallScreeningServiceControl sCallScreeningServiceControl = null;
    private static CountDownLatch sBindingLatch = new CountDownLatch(1);

    /** mIsBound represents the binding status from the test class to the test app */
    public static boolean mIsBound = false;

    private final IBinder mControlInterface =
            new android.telecom.cts.screeningtestapp.ICallScreeningControl.Stub() {
                @Override
                public void reset() {
                    Log.i(TAG, "reset: mCallResponse");
                    mCallResponse.set(
                            new CallScreeningService.CallResponse.Builder()
                                    .setDisallowCall(false)
                                    .setRejectCall(false)
                                    .setSkipCallLog(false)
                                    .setSkipNotification(false)
                                    .build());
                    sBindingLatch = new CountDownLatch(1);
                    CtsPostCallActivity.resetPostCallActivity();
                }

                @Override
                public void setCallResponse(
                        boolean shouldDisallowCall,
                        boolean shouldRejectCall,
                        boolean shouldSilenceCall,
                        boolean shouldSkipCallLog,
                        boolean shouldSkipNotification) {

                    CallScreeningService.CallResponse.Builder builder =
                            new CallScreeningService.CallResponse.Builder()
                                    .setSkipNotification(shouldSkipNotification)
                                    .setSkipCallLog(shouldSkipCallLog)
                                    .setDisallowCall(shouldDisallowCall)
                                    .setRejectCall(shouldRejectCall)
                                    .setSilenceCall(shouldSilenceCall);
                    mCallResponse.set(builder.build());

                    Log.i(
                            TAG,
                            String.format(
                                    "setCallResponse: shouldDisallowCall=[%b],"
                                        + " shouldRejectCall=[%b], shouldSilenceCall=[%b],"
                                        + " shouldSkipCallLog=[%b], shouldSkipNotification=[%b] ,"
                                        + " mCallResponse.hash=[%d] (AR)",
                                    shouldDisallowCall,
                                    shouldRejectCall,
                                    shouldSilenceCall,
                                    shouldSkipCallLog,
                                    shouldSkipNotification,
                                    mCallResponse.hashCode()));
                }

                @Override
                public void setCallResponseExtended(
                        boolean shouldDisallowCall,
                        boolean shouldRejectCall,
                        boolean shouldSilenceCall,
                        boolean shouldSkipCallLog,
                        boolean shouldSkipNotification,
                        boolean shouldRejectAsMissed) {

                    CallScreeningService.CallResponse.Builder builder =
                            new CallScreeningService.CallResponse.Builder()
                                    .setSkipNotification(shouldSkipNotification)
                                    .setSkipCallLog(shouldSkipCallLog)
                                    .setDisallowCall(shouldDisallowCall)
                                    .setRejectCall(shouldRejectCall)
                                    .setRejectedAsMissed(shouldRejectAsMissed)
                                    .setSilenceCall(shouldSilenceCall);
                    mCallResponse.set(builder.build());

                    Log.i(
                            TAG,
                            String.format(
                                    "setCallResponseExtended: shouldDisallowCall=[%b],"
                                        + " shouldRejectCall=[%b], shouldSilenceCall=[%b],"
                                        + " shouldSkipCallLog=[%b], shouldSkipNotification=[%b] ,"
                                        + " shouldRejectAsMissed=[%b], mCallResponse.hash=[%d]"
                                        + " (AR)",
                                    shouldDisallowCall,
                                    shouldRejectCall,
                                    shouldSilenceCall,
                                    shouldSkipCallLog,
                                    shouldSkipNotification,
                                    shouldRejectAsMissed,
                                    mCallResponse.hashCode()));
                }

                @Override
                public boolean waitForBind() {
                    try {
                        return sBindingLatch.await(ASYNC_TIMEOUT, TimeUnit.MILLISECONDS);
                    } catch (InterruptedException e) {
                        return false;
                    }
                }

                @Override
                public boolean waitForActivity() {
                    return CtsPostCallActivity.waitForActivity();
                }

                @Override
                public String getCachedHandle() {
                    return CtsPostCallActivity.getCachedHandle().getSchemeSpecificPart();
                }

                @Override
                public int getCachedDisconnectCause() {
                    return CtsPostCallActivity.getCachedDisconnectCause();
                }

                @Override
                public boolean isBound() {
                    return mIsBound;
                }
            };

    private static CallScreeningService.CallResponse createDefaultCallResponse() {
        CallScreeningService.CallResponse.Builder builder =
                new CallScreeningService.CallResponse.Builder()
                        .setDisallowCall(false)
                        .setRejectCall(false)
                        .setSkipCallLog(false)
                        .setSkipNotification(false)
                        .setSilenceCall(false);
        return builder.build();
    }

    private AtomicReference<CallScreeningService.CallResponse> mCallResponse =
            new AtomicReference<>(createDefaultCallResponse());

    public static CallScreeningServiceControl getInstance() {
        return sCallScreeningServiceControl;
    }

    @Override
    public IBinder onBind(Intent intent) {
        if (CONTROL_INTERFACE_ACTION.equals(intent.getAction())) {
            Log.i(TAG, "onBind: returning control interface");
            sCallScreeningServiceControl = this;
            mIsBound = true;
            return mControlInterface;
        }
        Log.i(TAG, "onBind: uh oh");
        return null;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        Log.i(TAG, "onUnbind: call screening control interface: intent= " + intent);
        sCallScreeningServiceControl = null;
        mIsBound = false;
        super.onUnbind(intent);
        return false;
    }

    public void onScreeningServiceBound() {
        sBindingLatch.countDown();
    }

    public CallScreeningService.CallResponse getCallResponse() {
        CallScreeningService.CallResponse currentResponse = mCallResponse.get();
        Log.i(
                TAG,
                String.format(
                        "getCallResponse: shouldDisallowCall=[%b], "
                                + "shouldRejectCall=[%b], "
                                + "shouldSilenceCall=[%b], "
                                + "shouldSkipCallLog=[%b], "
                                + "shouldSkipNotification=[%b] , mCallResponse.hash=[%d] (AR)",
                        currentResponse.getDisallowCall(),
                        currentResponse.getRejectCall(),
                        currentResponse.getSilenceCall(),
                        currentResponse.getSkipCallLog(),
                        currentResponse.getSkipNotification(),
                        currentResponse.hashCode()));
        return currentResponse;
    }
}
