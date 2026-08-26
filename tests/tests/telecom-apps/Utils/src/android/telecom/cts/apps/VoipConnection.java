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

package android.telecom.cts.apps;

import android.content.Context;
import android.telecom.CallEndpoint;
import android.telecom.Connection;
import android.telecom.DisconnectCause;
import android.telecom.VideoProfile;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class VoipConnection extends Connection {
    private static final String TAG = VoipConnection.class.getSimpleName();
    private boolean mIsMuted = false;
    private CallEndpoint mCallEndpoint = null;
    private List<CallEndpoint> mCallEndpoints = null;
    private CallResources mCallResources = null;
    private final Context mContext;
    private final boolean mIsOutgoingCall;
    private boolean mHasUpdatedCallStyleNotification = false;
    private List<VoipConnection> mOngoingConnections = new ArrayList<>();
    // Delegates the completion of call state transition operations to potentially another entity
    // to control the completion.
    private Consumer<CallStateTransitionOperation> mOperationConsumer;

    public VoipConnection(Context context, boolean isOutgoingCall) {
        mContext = context;
        mIsOutgoingCall = isOutgoingCall;
    }

    public void setOngoingConnections(List<VoipConnection> ongoingConnections) {
        mOngoingConnections.clear();
        mOngoingConnections.addAll(ongoingConnections);
        mOngoingConnections.remove(this);
    }

    public void attachOngoingConnection(VoipConnection connection) {
        if (connection != this && !mOngoingConnections.contains(connection)) {
            mOngoingConnections.add(connection);
        }
    }

    public void removeOngoingConnection(VoipConnection connection) {
        mOngoingConnections.remove(connection);
    }

    private void removeFromPeers() {
        for (VoipConnection c : mOngoingConnections) {
            c.removeOngoingConnection(this);
        }
        mOngoingConnections.clear();
    }

    public boolean isMuted() {
        return mIsMuted;
    }

    public List<CallEndpoint> getCallEndpoints() {
        return mCallEndpoints;
    }

    public CallEndpoint getCurrentCallEndpointFromCallback() {
        return mCallEndpoint;
    }

    public void setIdAndResources(String id, CallResources callResources) {
        mCallResources = callResources;
        mCallResources.setCallId(id);
    }

    public CallResources getCallResources() {
        return mCallResources;
    }

    public void setCallToDialing() {
        this.setDialing();
    }

    public void setCallToRinging() {
        this.setRinging();
    }

    public void setCallToActive() {
        this.setActive();
        if (!mIsOutgoingCall && !mHasUpdatedCallStyleNotification) {
            mCallResources.updateNotificationToOngoing(mContext);
            mHasUpdatedCallStyleNotification = true;
        }
    }

    public void setCallToInactive() {
        this.setOnHold();
    }

    public void setCallToDisconnected(Context context) {
        removeFromPeers();
        this.setDisconnected(new DisconnectCause(DisconnectCause.LOCAL));
        this.destroy();
        mCallResources.destroyResources(context);
    }

    public void setCallToDisconnected(Context context, DisconnectCause cause) {
        removeFromPeers();
        this.setDisconnected(cause);
        this.destroy();
        mCallResources.destroyResources(context);
    }

    /**
     * Delegate operation completion to the test process so that it can control completion of the
     * request
     */
    public void setOperationConsumer(Consumer<CallStateTransitionOperation> consumer) {
        mOperationConsumer = consumer;
    }

    @Override
    public void onStateChanged(int callState) {

    }

    @Override
    public void onCallEndpointChanged(CallEndpoint callEndpoint) {
        mCallEndpoint = callEndpoint;
    }


    @Override
    public void onAvailableCallEndpointsChanged(List<CallEndpoint> endpoints) {
        mCallEndpoints = endpoints;
    }

    @Override
    public void onHold() {
        Log.i("VoipConnection", "onHold reached!");
        setOnHold();
        super.onHold();
        if (mOperationConsumer != null) {
            mOperationConsumer.accept(new CallStateTransitionOperation(
                    CallStateTransitionOperation.OPERATION_HOLD, System.currentTimeMillis()));
        }
    }

    @Override
    public void onUnhold() {
        setActive();
        super.onUnhold();
        if (mOperationConsumer != null) {
            mOperationConsumer.accept(new CallStateTransitionOperation(
                    CallStateTransitionOperation.OPERATION_UNHOLD, System.currentTimeMillis()));
        }
    }

    @Override
    public void onAnswer(int videoState) {
        setVideoState(videoState);

        if (mOngoingConnections != null) {
            for (VoipConnection c : new ArrayList<>(mOngoingConnections)) {
                if (c.getState() != Connection.STATE_DISCONNECTED) {
                    if ((c.getConnectionCapabilities() & Connection.CAPABILITY_HOLD)
                            == Connection.CAPABILITY_HOLD) {
                        c.setCallToInactive();
                    } else {
                        c.setCallToDisconnected(mContext);
                    }
                }
            }
        }

        setActive();
        mCallResources.updateNotificationToOngoing(mContext);
        mHasUpdatedCallStyleNotification = true;
        super.onAnswer(videoState);
        if (mOperationConsumer != null) {
            mOperationConsumer.accept(new CallStateTransitionOperation(
                    CallStateTransitionOperation.OPERATION_ANSWER, System.currentTimeMillis()));
        }
    }

    @Override
    public void onAnswer() {
        mCallResources.updateNotificationToOngoing(mContext);
        mHasUpdatedCallStyleNotification = true;
        onAnswer(VideoProfile.STATE_AUDIO_ONLY);
    }

    @Override
    public void onDisconnect() {
        removeFromPeers();
        setDisconnected(new DisconnectCause(DisconnectCause.LOCAL));
        destroy();
        mCallResources.destroyResources(mContext);
        super.onDisconnect();
        if (mOperationConsumer != null) {
            mOperationConsumer.accept(new CallStateTransitionOperation(
                    CallStateTransitionOperation.OPERATION_DISCONNECT, System.currentTimeMillis()));
        }
    }

    @Override
    public void onMuteStateChanged(boolean isMuted) {
        super.onMuteStateChanged(isMuted);
        mIsMuted = isMuted;
    }
}
