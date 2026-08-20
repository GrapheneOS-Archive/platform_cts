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

package android.personalcontext.cts.testapp;

import android.app.personalcontext.hint.ContextHint;
import android.app.personalcontext.hint.ContextHintWrapper;
import android.app.personalcontext.insight.ContextInsight;
import android.app.personalcontext.insight.ContextInsightWrapper;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Client helper for components to bind to {@code UnderstanderTestService} hosted in the test runner
 * process.
 */
public class UnderstanderTestServiceClient implements AutoCloseable {
    private static final String TAG = "UnderstanderTestServiceClient";
    private static final long DEFAULT_TIMEOUT_SECONDS = 5;
    private static final Executor sExecutor = Executors.newCachedThreadPool();

    public static final ComponentName SERVICE_COMPONENT =
            new ComponentName(
                    "android.personalcontext.cts",
                    "android.service.personalcontext.cts.UnderstanderTestService");

    private final Context mContext;
    private final ServiceConnection mConnection;
    private volatile IUnderstanderTestService mService;
    private final Map<Consumer<Integer>, IUnderstanderEventListener> mEventListeners =
            new ConcurrentHashMap<>();
    private final Map<Consumer<List<ContextHint>>, IUnderstanderHintListener> mHintListeners =
            new ConcurrentHashMap<>();

    private UnderstanderTestServiceClient(
            Context context, ServiceConnection connection, IUnderstanderTestService service) {
        mContext = context;
        mConnection = connection;
        mService = service;
    }

    /** Synchronously connects to the {@link UnderstanderTestService} with default timeout. */
    public static UnderstanderTestServiceClient connect(Context context) throws Exception {
        return connect(context, DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    /** Synchronously connects to the {@link UnderstanderTestService} with a timeout. */
    public static UnderstanderTestServiceClient connect(
            Context context, long timeout, TimeUnit unit) throws Exception {
        final Context appContext = context.getApplicationContext();
        final CompletableFuture<UnderstanderTestServiceClient> future = new CompletableFuture<>();
        final ServiceConnection connection =
                new ServiceConnection() {
                    private UnderstanderTestServiceClient mClient;

                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        mClient =
                                new UnderstanderTestServiceClient(
                                        appContext,
                                        this,
                                        IUnderstanderTestService.Stub.asInterface(service));
                        future.complete(mClient);
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {
                        if (mClient != null) {
                            mClient.clearService();
                        }
                    }
                };

        final Intent intent = new Intent().setComponent(SERVICE_COMPONENT);
        if (!appContext.bindService(intent, Context.BIND_AUTO_CREATE, sExecutor, connection)) {
            throw new IllegalStateException("Failed to bind to UnderstanderTestService");
        }
        try {
            return future.get(timeout, unit);
        } catch (Exception e) {
            appContext.unbindService(connection);
            throw e;
        }
    }

    /**
     * Asynchronously connects to {@code UnderstanderTestService}, executes the action, and unbinds.
     */
    public static void runWithService(
            Context context, Consumer<UnderstanderTestServiceClient> action) {
        final Context appContext = context.getApplicationContext();
        final ServiceConnection connection =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        try (UnderstanderTestServiceClient testServiceClient =
                                new UnderstanderTestServiceClient(
                                        appContext,
                                        this,
                                        IUnderstanderTestService.Stub.asInterface(service))) {
                            action.accept(testServiceClient);
                        }
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {}
                };

        final Intent intent = new Intent().setComponent(SERVICE_COMPONENT);
        if (!appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)) {
            Log.e(TAG, "Failed to bind to UnderstanderTestService");
        }
    }

    /**
     * Publishes a collection of {@link ContextHint}s by asynchronously connecting to the test
     * service.
     */
    public static void publishHints(Context context, Collection<ContextHint> hints) {
        runWithService(
                context,
                client -> {
                    try {
                        client.publishHints(hints);
                    } catch (RemoteException e) {
                        Log.w(TAG, "Failed to publish hints to UnderstanderTestService", e);
                    }
                });
    }

    /** Publishes a single {@link ContextHint} by asynchronously connecting to the test service. */
    public static void publishHint(Context context, ContextHint hint) {
        publishHints(context, hint != null ? List.of(hint) : List.of());
    }

    /** Publishes an event by asynchronously connecting to the test service. */
    public static void publishEvent(Context context, int eventType) {
        runWithService(
                context,
                client -> {
                    try {
                        client.publishEvent(eventType);
                    } catch (RemoteException e) {
                        Log.w(TAG, "Failed to publish event to UnderstanderTestService", e);
                    }
                });
    }

    private void clearService() {
        mService = null;
    }

    private IUnderstanderTestService getServiceOrThrow() throws RemoteException {
        final IUnderstanderTestService service = mService;
        if (service == null) {
            throw new RemoteException("UnderstanderTestService is not connected");
        }
        return service;
    }

    /**
     * Registers a Consumer as an event listener, handling the AIDL stub internally.
     *
     * @return an {@link AutoCloseable} that automatically unregisters the listener when closed.
     */
    public AutoCloseable registerEventListener(Consumer<Integer> consumer) throws RemoteException {
        unregisterEventListener(consumer);
        final IUnderstanderEventListener listener =
                new IUnderstanderEventListener.Stub() {
                    @Override
                    public void onEvent(int eventType) {
                        consumer.accept(eventType);
                    }
                };
        mEventListeners.put(consumer, listener);
        getServiceOrThrow().registerEventListener(listener);
        return () -> unregisterEventListener(consumer);
    }

    /** Unregisters a previously registered event consumer. */
    public void unregisterEventListener(Consumer<Integer> consumer) {
        final IUnderstanderEventListener listener = mEventListeners.remove(consumer);
        if (listener != null) {
            try {
                final IUnderstanderTestService service = mService;
                if (service != null) {
                    service.unregisterEventListener(listener);
                }
            } catch (RemoteException e) {
                Log.w(TAG, "Failed to unregister event listener", e);
            }
        }
    }

    /**
     * Registers a listener to be notified when hints are received.
     *
     * @param consumer the consumer to receive the unwrapped {@link ContextHint} list.
     * @return an {@link AutoCloseable} that unregisters the listener when closed.
     */
    public AutoCloseable registerHintListener(Consumer<List<ContextHint>> consumer)
            throws RemoteException {
        unregisterHintListener(consumer);
        final IUnderstanderHintListener listener =
                new IUnderstanderHintListener.Stub() {
                    @Override
                    public void onHintsReceived(List<ContextHintWrapper> hints) {
                        consumer.accept(ContextHintWrapper.unwrapList(hints));
                    }
                };
        mHintListeners.put(consumer, listener);
        getServiceOrThrow().registerHintListener(listener);
        return () -> unregisterHintListener(consumer);
    }

    /** Unregisters a previously registered hint consumer. */
    public void unregisterHintListener(Consumer<List<ContextHint>> consumer) {
        final IUnderstanderHintListener listener = mHintListeners.remove(consumer);
        if (listener != null) {
            try {
                final IUnderstanderTestService service = mService;
                if (service != null) {
                    service.unregisterHintListener(listener);
                }
            } catch (RemoteException e) {
                Log.w(TAG, "Failed to unregister hint listener", e);
            }
        }
    }

    /** Gets the configured registration response code. */
    public int getRegistrationResponseCode() throws RemoteException {
        return getServiceOrThrow().getRegistrationResponseCode();
    }

    /** Sets the registration response code to return during consent. */
    public void setRegistrationResponseCode(int responseCode) throws RemoteException {
        getServiceOrThrow().setRegistrationResponseCode(responseCode);
    }

    /** Publishes an event to registered event listeners. */
    public void publishEvent(int eventType) throws RemoteException {
        getServiceOrThrow().publishEvent(eventType);
    }

    /**
     * Publishes a collection of unwrapped {@link ContextHint}s to the test service, wrapping them
     * internally.
     */
    public void publishHints(Collection<ContextHint> hints) throws RemoteException {
        getServiceOrThrow().publishHints(ContextHintWrapper.wrapList(hints));
    }

    /** Publishes an unwrapped {@link ContextHint} to the test service, wrapping it internally. */
    public void publishHint(ContextHint hint) throws RemoteException {
        getServiceOrThrow().publishHint(hint != null ? new ContextHintWrapper(hint) : null);
    }

    /** Configures a response insight to return for a specific destination. */
    public void setResponseInsight(int destination, ContextInsight insight) throws RemoteException {
        getServiceOrThrow()
                .setResponseInsight(
                        destination, insight != null ? new ContextInsightWrapper(insight) : null);
    }

    /** Gets the configured response insight for a specific destination. */
    public ContextInsight getResponseInsight(int destination) throws RemoteException {
        final ContextInsightWrapper wrapper = getServiceOrThrow().getResponseInsight(destination);
        return wrapper != null ? wrapper.getContextInsight() : null;
    }

    /** Clears all configured response insights. */
    public void clearResponseInsights() throws RemoteException {
        getServiceOrThrow().clearResponseInsights();
    }

    @Override
    public void close() {
        final IUnderstanderTestService service = mService;
        if (service != null) {
            try {
                service.clearResponseInsights();
            } catch (RemoteException e) {
                Log.w(TAG, "Failed to clear response insights during close", e);
            }
            for (IUnderstanderEventListener listener : mEventListeners.values()) {
                try {
                    service.unregisterEventListener(listener);
                } catch (RemoteException e) {
                    Log.w(TAG, "Failed to unregister event listener during close", e);
                }
            }
            for (IUnderstanderHintListener listener : mHintListeners.values()) {
                try {
                    service.unregisterHintListener(listener);
                } catch (RemoteException e) {
                    Log.w(TAG, "Failed to unregister hint listener during close", e);
                }
            }
        }
        mEventListeners.clear();
        mHintListeners.clear();
        if (mContext != null && mConnection != null) {
            try {
                mContext.unbindService(mConnection);
            } catch (Exception e) {
                Log.w(TAG, "Error unbinding service", e);
            }
        }
        clearService();
    }
}
