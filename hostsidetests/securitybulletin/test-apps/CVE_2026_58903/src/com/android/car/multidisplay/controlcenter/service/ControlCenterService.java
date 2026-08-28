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

package com.android.car.multidisplay.controlcenter.service;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.util.Log;

public class ControlCenterService extends Service {
  private static final String TAG = "ControlCenterService";
  private static final int MSG_REGISTER = 1;
  private static final int MSG_SEND = 3;

  private Messenger mMessenger;

  @Override
  public void onCreate() {
    super.onCreate();
    mMessenger =
        new Messenger(
            new Handler(Looper.getMainLooper()) {
              @Override
              public void handleMessage(Message msg) {
                if (msg.what == MSG_REGISTER) {
                  Messenger client = msg.replyTo;
                  if (client != null) {
                    Message reply = Message.obtain(null, MSG_SEND);
                    Bundle b = new Bundle();
                    // Direct CarLauncher to apply the malicious intent payload to our own app in
                    // the grid
                    b.putString("msg_mirroring_pkg_name_key", getPackageName());

                    Intent targetIntent = new Intent();
                    // Target an unexported component to verify confused deputy execution
                    targetIntent.setClassName(
                        getPackageName(), getPackageName() + ".ProtectedActivity");
                    String uri = targetIntent.toUri(Intent.URI_INTENT_SCHEME);

                    b.putString("msg_mirroring_redirect_uri_key", uri);
                    reply.obj = b;

                    try {
                      client.send(reply);
                      Log.d(TAG, "Sent malicious mirroring redirect URI payload");
                    } catch (RemoteException e) {
                      Log.e(TAG, "Failed to send reply message", e);
                    }
                  }
                }
              }
            });
  }

  @Override
  public IBinder onBind(Intent intent) {
    return mMessenger.getBinder();
  }
}
