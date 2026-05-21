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

package android.hardware.multiprocess.camera.cts;

import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class CameraFrozenStateNativeTestService extends Service {
    private static final String TAG = "CameraFrozenStateNativeTestService";

    public static final int MSG_GET_COUNTS = 1;
    public static final int MSG_COUNTS_REPORT = 2;
    public static final int MSG_RESET_COUNTS = 3;

    public static final String KEY_AVAILABLE_COUNT = "available_count";
    public static final String KEY_UNAVAILABLE_COUNT = "unavailable_count";

    private static long sAvailabilityContext;

    static {
        System.loadLibrary("ctscamera2_jni");
    }

    private static native long initializeAvailabilityCallbacksNative();

    private static native void releaseAvailabilityCallbacksNative(long context);

    private static native int getAvailableCountNative(long context);

    private static native int getUnavailableCountNative(long context);

    private static native void resetCountsNative(long context);

    private final Messenger mMessenger = new Messenger(new IncomingHandler());

    private static class IncomingHandler extends Handler {
        @Override
        public void handleMessage(Message msg) {
            switch (msg.what) {
                case MSG_GET_COUNTS -> {
                    if (msg.replyTo != null) {
                        int available = getAvailableCountNative(sAvailabilityContext);
                        int unavailable = getUnavailableCountNative(sAvailabilityContext);
                        Log.i(
                                TAG,
                                "Reporting counts: available="
                                        + available
                                        + ", unavailable="
                                        + unavailable);

                        Message reply = Message.obtain(null, MSG_COUNTS_REPORT);
                        Bundle b = new Bundle();
                        b.putInt(KEY_AVAILABLE_COUNT, available);
                        b.putInt(KEY_UNAVAILABLE_COUNT, unavailable);
                        reply.setData(b);

                        try {
                            msg.replyTo.send(reply);
                        } catch (RemoteException e) {
                            Log.e(TAG, "Failed to send counts report: " + e);
                        }
                    }
                }
                case MSG_RESET_COUNTS -> {
                    Log.i(TAG, "Resetting counts in native code.");
                    resetCountsNative(sAvailabilityContext);
                }
                default -> super.handleMessage(msg);
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "Service created in process: " + android.os.Process.myPid());
        sAvailabilityContext = initializeAvailabilityCallbacksNative();
    }

    @Override
    public void onDestroy() {
        if (sAvailabilityContext != 0) {
            releaseAvailabilityCallbacksNative(sAvailabilityContext);
            sAvailabilityContext = 0;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return mMessenger.getBinder();
    }

    public static class Counts {
        public final int availableCount;
        public final int unavailableCount;

        public Counts(int available, int unavailable) {
            availableCount = available;
            unavailableCount = unavailable;
        }
    }

    private static class SettableFuture<T> extends FutureTask<T> {
        SettableFuture() {
            super(
                    new Callable<T>() {
                        @Override
                        public T call() throws Exception {
                            throw new IllegalStateException("Empty task, use #setResult instead.");
                        }
                    });
        }

        void setResult(T result) {
            set(result);
        }
    }

    public static class CameraFrozenStateNativeServiceConnection implements AutoCloseable {
        private Messenger mService = null;
        private boolean mBind = false;
        private final Object mLock = new Object();
        private final Context mContext;
        private final HandlerThread mReplyThread;
        private ReplyHandler mReplyHandler;
        private Messenger mReplyMessenger;
        private static final long CONNECT_WAIT_MS = 5000;

        public CameraFrozenStateNativeServiceConnection(final Context context) {
            mContext = context;
            mReplyThread = new HandlerThread("NativeServiceConnection");
            mReplyThread.start();
            mReplyHandler = new ReplyHandler(mReplyThread.getLooper());
            mReplyMessenger = new Messenger(mReplyHandler);
        }

        @Override
        public void close() {
            stop();
            mReplyThread.quit();
            synchronized (mLock) {
                mService = null;
                mBind = false;
                mReplyHandler.cancelAll();
            }
        }

        private static final class ReplyHandler extends Handler {
            private final LinkedBlockingQueue<SettableFuture<Counts>> mFuturesQueue =
                    new LinkedBlockingQueue<>();

            private ReplyHandler(Looper looper) {
                super(looper);
            }

            void cancelAll() {
                List<SettableFuture<Counts>> list = new ArrayList<>();
                mFuturesQueue.drainTo(list);
                for (SettableFuture<Counts> f : list) {
                    f.cancel(true);
                }
            }

            void addFuture(SettableFuture<Counts> future) {
                mFuturesQueue.offer(future);
            }

            @Override
            public void handleMessage(Message msg) {
                switch (msg.what) {
                    case MSG_COUNTS_REPORT -> {
                        SettableFuture<Counts> task = mFuturesQueue.poll();
                        if (task != null) {
                            Bundle b = msg.getData();
                            int available = b.getInt(KEY_AVAILABLE_COUNT);
                            int unavailable = b.getInt(KEY_UNAVAILABLE_COUNT);
                            task.setResult(new Counts(available, unavailable));
                        }
                    }
                    default -> super.handleMessage(msg);
                }
            }
        }

        private ServiceConnection mConnection =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
                        Log.i(TAG, "Service connected.");
                        synchronized (mLock) {
                            mService = new Messenger(iBinder);
                            mBind = true;
                            mLock.notifyAll();
                        }
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName componentName) {
                        Log.i(TAG, "Service disconnected.");
                        synchronized (mLock) {
                            mService = null;
                            mBind = false;
                            mReplyHandler.cancelAll();
                        }
                    }
                };

        private Messenger blockingGetBoundService() throws TimeoutException {
            synchronized (mLock) {
                if (!mBind) {
                    mContext.bindService(
                            new Intent(mContext, CameraFrozenStateNativeTestService.class),
                            mConnection,
                            Context.BIND_AUTO_CREATE);
                    mBind = true;
                }
                try {
                    long start = System.currentTimeMillis();
                    while (mService == null && mBind) {
                        long now = System.currentTimeMillis();
                        long elapsed = now - start;
                        if (elapsed < CONNECT_WAIT_MS) {
                            mLock.wait(CONNECT_WAIT_MS - elapsed);
                        } else {
                            throw new TimeoutException(
                                    "Timed out connecting to CameraFrozenStateNativeTestService.");
                        }
                    }
                } catch (InterruptedException e) {
                    Log.e(TAG, "Waiting for service interrupted: " + e);
                }
                if (!mBind) {
                    Log.w(TAG, "Could not get service, service disconnected.");
                }
                return mService;
            }
        }

        /**
         * If the {@link CameraFrozenStateNativeTestService} is not yet bound, begin service
         * connection attempt.
         *
         * <p>Note: This will not block.
         */
        public void start() {
            synchronized (mLock) {
                if (!mBind) {
                    mContext.bindService(
                            new Intent(mContext, CameraFrozenStateNativeTestService.class),
                            mConnection,
                            Context.BIND_AUTO_CREATE);
                    mBind = true;
                }
            }
        }

        /**
         * Unbind from the {@link CameraFrozenStateNativeTestService} if it has been bound.
         *
         * <p>Note: This will not block.
         */
        public void stop() {
            synchronized (mLock) {
                if (mBind) {
                    mContext.unbindService(mConnection);
                    mBind = false;
                }
            }
        }

        /**
         * get counts of availableCount and unAvailableCount from the AvailabilityContext.
         *
         * @throws TimeoutException if the process take too long.
         */
        public Counts getCounts(long timeoutMs) throws TimeoutException {
            Messenger service = blockingGetBoundService();
            SettableFuture<Counts> task = new SettableFuture<>();
            Message m = Message.obtain(null, MSG_GET_COUNTS);
            m.replyTo = mReplyMessenger;

            synchronized (this) {
                mReplyHandler.addFuture(task);
                try {
                    service.send(m);
                } catch (RemoteException e) {
                    Log.e(TAG, "Exception while requesting counts: " + e);
                    return null;
                }
            }

            Counts res = null;
            try {
                res = (timeoutMs < 0) ? task.get() : task.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException | ExecutionException e) {
                Log.e(TAG, "Exception while getting counts: " + e);
            }
            return res;
        }

        /** Reset the availableCount and unAvailableCount in AvailabilityContext. */
        public void resetCounts() throws TimeoutException {
            Messenger service = blockingGetBoundService();
            Message m = Message.obtain(null, MSG_RESET_COUNTS);
            try {
                service.send(m);
            } catch (RemoteException e) {
                Log.e(TAG, "Exception while sending reset counts request: " + e);
            }
        }
    }
}
