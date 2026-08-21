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
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.service.personalcontext.embedded.InsightVisualizerClientConfig;
import android.service.personalcontext.insight.interaction.InsightEvent;
import android.util.Log;
import android.widget.RemoteViews;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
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

    /**
     * Default no-op implementation of {@link IUnderstanderEventListener.Stub} for CTS tests.
     * Subclasses can override only the specific event callbacks they need.
     */
    public static class EventListener extends IUnderstanderEventListener.Stub {
        @Override
        public void onEvent(int eventType) {}

        @Override
        public void onUnderstand(List<ContextHintWrapper> hints, int destinations) {}

        @Override
        public void onInsightEvent(String packageName, InsightEvent event) {}

        @Override
        public void onVisualizerCreateRemoteViews(
                int maxWidth, int maxHeight, int backgroundColor, Bundle extras) {}

        @Override
        public void onVisualizerClose(int reason) {}
    }

    private final Context mContext;
    private final ServiceConnection mConnection;
    private volatile IUnderstanderTestService mService;
    private final Set<EventListener> mEventListeners = new HashSet<>();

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

    /** Static helper to publish an onUnderstand event asynchronously. */
    public static void publishUnderstand(
            Context context, Set<ContextHint> hints, int destinations) {
        runWithService(
                context,
                client -> {
                    try {
                        client.publishUnderstand(hints, destinations);
                    } catch (RemoteException e) {
                        Log.e(TAG, "Failed to publish understand event", e);
                    }
                });
    }

    /** Static helper to publish createRemoteViews asynchronously using the client config. */
    public static void publishVisualizerCreateRemoteViews(
            Context context, InsightVisualizerClientConfig config) {
        runWithService(
                context,
                client -> {
                    try {
                        client.publishVisualizerCreateRemoteViews(config);
                    } catch (RemoteException e) {
                        Log.e(TAG, "Failed to publish visualizer create remote views", e);
                    }
                });
    }

    /** Static helper to publish session close asynchronously. */
    public static void publishVisualizerClose(Context context, int reason) {
        runWithService(
                context,
                client -> {
                    try {
                        client.publishVisualizerClose(reason);
                    } catch (RemoteException e) {
                        Log.e(TAG, "Failed to publish visualizer close", e);
                    }
                });
    }

    /** Static helper to publish an onHandleEvent insight interaction event asynchronously. */
    public static void publishInsightEvent(
            Context context, String packageName, InsightEvent event) {
        runWithService(
                context,
                client -> {
                    try {
                        client.publishInsightEvent(packageName, event);
                    } catch (RemoteException e) {
                        Log.e(TAG, "Failed to publish insight event", e);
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
     * Registers an {@link EventListener} as an event listener.
     *
     * @return an {@link AutoCloseable} that automatically unregisters the listener when closed.
     */
    public AutoCloseable registerEventListener(EventListener listener) throws RemoteException {
        mEventListeners.add(listener);
        getServiceOrThrow().registerEventListener(listener);
        return () -> unregisterEventListener(listener);
    }

    /** Unregisters a previously registered event listener. */
    public void unregisterEventListener(EventListener listener) {
        if (mEventListeners.remove(listener)) {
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

    /** Publishes an onUnderstand event from an understander. */
    public void publishUnderstand(Set<ContextHint> hints, int destinations) throws RemoteException {
        getServiceOrThrow().publishUnderstand(ContextHintWrapper.wrapList(hints), destinations);
    }

    /**
     * Publishes createRemoteViews parameters from a CtsVisualizerSession using the client config.
     */
    public void publishVisualizerCreateRemoteViews(InsightVisualizerClientConfig config)
            throws RemoteException {
        getServiceOrThrow()
                .publishVisualizerCreateRemoteViews(
                        config.getMaximumWidth(),
                        config.getMaximumHeight(),
                        config.getBackgroundColor().toArgb(),
                        config.getExtras());
    }

    /** Publishes session close reason from a CtsVisualizerSession. */
    public void publishVisualizerClose(int reason) throws RemoteException {
        getServiceOrThrow().publishVisualizerClose(reason);
    }

    /** Publishes an onHandleEvent insight interaction event. */
    public void publishInsightEvent(String packageName, InsightEvent event) throws RemoteException {
        getServiceOrThrow().publishInsightEvent(packageName, event);
    }

    /**
     * Configures the {@link RemoteViews} that {@code CtsVisualizerSession} should return from
     * {@code createRemoteViewsForHints}. Passing {@code null} configures a {@code null} response,
     * which can be used to exercise the framework's handling of a visualizer that returns no views.
     */
    public void setVisualizerRemoteViews(RemoteViews remoteViews) throws RemoteException {
        getServiceOrThrow().setVisualizerRemoteViews(remoteViews);
    }

    /** Gets the configured visualizer {@link RemoteViews}, or {@code null} if none is set. */
    public RemoteViews getVisualizerRemoteViews() throws RemoteException {
        return getServiceOrThrow().getVisualizerRemoteViews();
    }

    /** Clears any configured visualizer {@link RemoteViews}. */
    public void clearVisualizerRemoteViews() throws RemoteException {
        getServiceOrThrow().clearVisualizerRemoteViews();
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
            for (EventListener listener : mEventListeners) {
                try {
                    service.unregisterEventListener(listener);
                } catch (RemoteException e) {
                    Log.w(TAG, "Failed to unregister event listener during close", e);
                }
            }
        }
        mEventListeners.clear();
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
