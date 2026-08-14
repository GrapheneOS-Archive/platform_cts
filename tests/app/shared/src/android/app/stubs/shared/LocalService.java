/*
 * Copyright (C) 2008 The Android Open Source Project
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

package android.app.stubs.shared;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;

import androidx.annotation.NonNull;

import com.android.compatibility.common.util.IBinderParcelable;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class LocalService extends Service {
    public static final String SERVICE_LOCAL = "android.app.cts.activity.SERVICE_LOCAL";
    public static final String SERVICE_LOCAL_GRANTED =
            "android.app.cts.activity.SERVICE_LOCAL_GRANTED";
    public static final String SERVICE_LOCAL_DENIED =
            "android.app.cts.activity.SERVICE_LOCAL_DENIED";
    public static final String ACTION_DELAY_BIND = "android.app.stubs.shared.ACTION_DELAY_BIND";
    public static final String EXTRA_DELAY_MS = "delay_ms";

    public static final String REPORT_OBJ_NAME = "report";

    public static final int STARTED_CODE = 1;
    public static final int DESTROYED_CODE = 2;
    public static final int SET_REPORTER_CODE = 3;
    public static final int UNBIND_CODE = 4;
    public static final int REBIND_CODE = 5;
    public static final int GET_VALUE_CODE = 6;
    public static final int SET_VALUE_CODE = 7;
    public static final int GET_PID_CODE = 8;
    public static final int GET_UID_CODE = 9;
    public static final int GET_PPID_CODE = 10;
    public static final int GET_ZYGOTE_PRELOAD_CALLED = 11;
    public static final int STOP_SELF_CODE = 12;
    public static final int STOP_SELF_RESULT_CODE = 13;
    public static final int STOP_SELF_SUCCESS_UNBIND_CODE = 14;
    public static final int GET_ON_CREATE_CALLED_COUNT = 15;

    public Context mServiceContext = null;

    private static final AtomicReference<String> sLastAttributionTag = new AtomicReference<>();
    private static final AtomicInteger sOnCreateCount = new AtomicInteger(0);

    private IBinder mReportObject;
    private int mStartCount = 1;
    private int mValue = 0;
    private int mStartId = -1;
    private boolean mIsStoppedSelfSuccess;

    private final IBinder mBinder =
            new Binder() {
                @Override
                protected boolean onTransact(
                        int code, @NonNull Parcel data, Parcel reply, int flags)
                        throws RemoteException {
                    switch (code) {
                        case SET_REPORTER_CODE:
                            data.enforceInterface(SERVICE_LOCAL);
                            mReportObject = data.readStrongBinder();
                            return true;
                        case GET_VALUE_CODE:
                            data.enforceInterface(SERVICE_LOCAL);
                            reply.writeInt(mValue);
                            return true;
                        case SET_VALUE_CODE:
                            data.enforceInterface(SERVICE_LOCAL);
                            mValue = data.readInt();
                            return true;
                        case GET_PID_CODE:
                            data.enforceInterface(SERVICE_LOCAL);
                            reply.writeInt(Process.myPid());
                            return true;
                        case GET_UID_CODE:
                            data.enforceInterface(SERVICE_LOCAL);
                            reply.writeInt(Process.myUid());
                            return true;
                        case GET_PPID_CODE:
                            data.enforceInterface(SERVICE_LOCAL);
                            reply.writeInt(Process.myPpid());
                            return true;
                        case GET_ZYGOTE_PRELOAD_CALLED:
                            data.enforceInterface(SERVICE_LOCAL);
                            reply.writeBoolean(ZygotePreload.preloadCalled());
                            return true;
                        case STOP_SELF_RESULT_CODE:
                            synchronized (LocalService.this) {
                                mIsStoppedSelfSuccess = stopSelfResult(mStartId);
                            }
                            return true;
                        case STOP_SELF_CODE:
                            stopSelf(mStartId);
                            return true;
                        case GET_ON_CREATE_CALLED_COUNT:
                            data.enforceInterface(SERVICE_LOCAL);
                            reply.writeInt(sOnCreateCount.get());
                            return true;
                        default:
                            return super.onTransact(code, data, reply, flags);
                    }
                }
            };

    public LocalService() {
        sOnCreateCount.set(0);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sLastAttributionTag.set(getAttributionTag());
        sOnCreateCount.incrementAndGet();
    }

    public static String getAndClearLastAttributionTag() {
        return sLastAttributionTag.getAndSet(null);
    }

    @Override
    public void onStart(Intent intent, int startId) {
        mStartId = startId;
        if (intent.getExtras() != null) {
            IBinderParcelable parcelable = intent.getExtras().getParcelable(REPORT_OBJ_NAME);
            mReportObject = parcelable.binder;
            if (mReportObject != null) {
                bindAction(STARTED_CODE);
            }
        }
        if (mServiceContext == null) {
            mServiceContext = this;
        }
    }

    @Override
    public void onDestroy() {
        if (mReportObject != null) {
            bindAction(DESTROYED_CODE);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        if (mServiceContext == null) {
            mServiceContext = this;
        }
        final String action = intent != null ? intent.getAction() : null;
        if (ACTION_DELAY_BIND.equals(action)) {
            long delayMs = intent.getLongExtra(EXTRA_DELAY_MS, 3000L);
            android.os.SystemClock.sleep(delayMs);
        }
        return mBinder;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (mReportObject != null) {
            synchronized (this) {
                if (mIsStoppedSelfSuccess) {
                    bindAction(STOP_SELF_SUCCESS_UNBIND_CODE);
                } else {
                    bindAction(UNBIND_CODE);
                }
            }
        }
        return true;
    }

    @Override
    public void onRebind(Intent intent) {
        if (mReportObject != null) {
            bindAction(REBIND_CODE);
        }
    }

    private void bindAction(final int bindCode) {
        try {
            Parcel data = Parcel.obtain();
            data.writeInterfaceToken(SERVICE_LOCAL);
            if (bindCode == STARTED_CODE) {
                data.writeInt(mStartCount);
                mStartCount++;
            }
            mReportObject.transact(bindCode, data, null, 0);
            data.recycle();
        } catch (RemoteException e) {
            // fail
        }
    }
}
