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

package android.server.wm.backgroundactivity.appa;

import android.app.PendingIntent;
import android.app.Service;
import android.app.sdksandbox.LoadSdkException;
import android.app.sdksandbox.SandboxedSdk;
import android.app.sdksandbox.SdkSandboxManager;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.OutcomeReceiver;
import android.os.storage.StorageManager;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public class BackgroundActivityTestService extends Service {
    private final MyBinder mBinder = new MyBinder(this);

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    /** Creates a binder instance for testing. */
    public static IBinder createBinder(Context context) {
        return new MyBinder(context);
    }

    /** Binder implementation of IBackgroundActivityTestService. */
    public static class MyBinder extends IBackgroundActivityTestService.Stub {
        private final Context mContext;

        public MyBinder(Context context) {
            mContext = context;
        }

        @Override
        public PendingIntent generatePendingIntent(boolean isBroadcast) {
            Components mA = Components.get(mContext);
            if (isBroadcast) {
                // Create a pendingIntent to launch send broadcast to appA and appA will start
                // background activity.
                Intent newIntent = new Intent();
                newIntent.setComponent(mA.START_ACTIVITY_RECEIVER);
                return PendingIntent.getBroadcast(mContext, 0, newIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            } else {
                // Create a pendingIntent to launch appA's BackgroundActivity
                Intent newIntent = new Intent();
                newIntent.setComponent(mA.BACKGROUND_ACTIVITY);
                newIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                return PendingIntent.getActivity(mContext, 0, newIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            }
        }

        @Override
        public void getAndStartManageSpaceActivity() {
            final long token = Binder.clearCallingIdentity();
            try {
                StorageManager stm = mContext.getSystemService(StorageManager.class);
                PendingIntent pi = stm.getManageSpaceActivityIntent(mContext.getPackageName(), 0);
                pi.send();
            } catch (PendingIntent.CanceledException e) {
                e.printStackTrace();
                throw new IllegalStateException("Unable to send PendingIntent");
            } finally {
                Binder.restoreCallingIdentity(token);
            }
        }

        @Override
        public void startActivity(Intent intent) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(intent);
        }

        @Override
        public IBinder loadSdk(String sdkName) {
            SdkSandboxManager sdkSandboxManager =
                    mContext.getSystemService(SdkSandboxManager.class);
            if (sdkSandboxManager == null) {
                return null;
            }
            for (SandboxedSdk sdk : sdkSandboxManager.getSandboxedSdks()) {
                if (sdk.getSharedLibraryInfo().getName().equals(sdkName)) {
                    return sdk.getInterface();
                }
            }
            CompletableFuture<SandboxedSdk> future = new CompletableFuture<>();
            sdkSandboxManager.loadSdk(
                    sdkName,
                    new Bundle(),
                    Runnable::run,
                    new OutcomeReceiver<SandboxedSdk, LoadSdkException>() {
                        @Override
                        public void onResult(SandboxedSdk result) {
                            future.complete(result);
                        }

                        @Override
                        public void onError(LoadSdkException error) {
                            if (error.getLoadSdkErrorCode()
                                    == SdkSandboxManager.LOAD_SDK_ALREADY_LOADED) {
                                for (SandboxedSdk sdk : sdkSandboxManager.getSandboxedSdks()) {
                                    if (sdk.getSharedLibraryInfo().getName().equals(sdkName)) {
                                        future.complete(sdk);
                                        return;
                                    }
                                }
                            }
                            future.completeExceptionally(error);
                        }
                    });
            try {
                SandboxedSdk sandboxedSdk = future.get(15, TimeUnit.SECONDS);
                return sandboxedSdk != null ? sandboxedSdk.getInterface() : null;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }
}
