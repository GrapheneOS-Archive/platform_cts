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

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Client wrapper for {@link ITestAppController} providing convenient Consumer-based listeners and
 * lifecycle-managed service connections.
 */
public class TestAppControllerClient implements ITestAppController, AutoCloseable {
    private static final String TAG = "TestAppControllerClient";
    private static final long DEFAULT_TIMEOUT_SECONDS = 5;
    private static final java.util.concurrent.Executor sExecutor =
            java.util.concurrent.Executors.newCachedThreadPool();

    /** Package name where the test app controller service resides. */
    public static final String SERVICE_PACKAGE = "android.personalcontext.cts.testapp";

    /** Component name of the test app controller service. */
    public static final ComponentName SERVICE_COMPONENT =
            new ComponentName(
                    SERVICE_PACKAGE, "android.personalcontext.cts.testapp.TestAppController");

    private final Context mContext;
    private final ServiceConnection mConnection;
    private volatile ITestAppController mController;
    private final Map<Consumer<Integer>, ITestAppEventListener> mListeners =
            new ConcurrentHashMap<>();

    /** Creates a new client wrapping the given {@link ITestAppController}. */
    public TestAppControllerClient(ITestAppController controller) {
        this(null, null, controller);
    }

    private TestAppControllerClient(
            Context context, ServiceConnection connection, ITestAppController controller) {
        mContext = context;
        mConnection = connection;
        mController = controller;
    }

    /** Casts a binder object into a {@link TestAppControllerClient} interface. */
    public static TestAppControllerClient asInterface(IBinder binder) {
        return new TestAppControllerClient(ITestAppController.Stub.asInterface(binder));
    }

    /** Synchronously connects to the {@link TestAppController} service with default timeout. */
    public static TestAppControllerClient connect(Context context) throws Exception {
        return connect(context, DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    /** Synchronously connects to the {@link TestAppController} service with a timeout. */
    public static TestAppControllerClient connect(Context context, long timeout, TimeUnit unit)
            throws Exception {
        final Context appContext = context.getApplicationContext();
        final CompletableFuture<TestAppControllerClient> future = new CompletableFuture<>();
        final ServiceConnection connection =
                new ServiceConnection() {
                    private TestAppControllerClient mClient;

                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        mClient =
                                new TestAppControllerClient(
                                        appContext,
                                        this,
                                        ITestAppController.Stub.asInterface(service));
                        future.complete(mClient);
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {
                        if (mClient != null) {
                            mClient.clearController();
                        }
                    }
                };

        final Intent intent = new Intent().setComponent(SERVICE_COMPONENT);
        if (!appContext.bindService(intent, Context.BIND_AUTO_CREATE, sExecutor, connection)) {
            throw new IllegalStateException("Failed to bind to TestAppController service");
        }
        try {
            return future.get(timeout, unit);
        } catch (Exception e) {
            appContext.unbindService(connection);
            throw e;
        }
    }

    /**
     * Asynchronously connects to {@link TestAppController}, executes the given action, and
     * automatically unbinds when done.
     */
    public static void runWithService(Context context, Consumer<TestAppControllerClient> action) {
        final Context appContext = context.getApplicationContext();
        final ServiceConnection connection =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        final TestAppControllerClient client =
                                new TestAppControllerClient(
                                        appContext,
                                        this,
                                        ITestAppController.Stub.asInterface(service));
                        try {
                            action.accept(client);
                        } finally {
                            client.close();
                        }
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {}
                };

        final Intent intent = new Intent().setComponent(SERVICE_COMPONENT);
        if (!appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)) {
            Log.e(TAG, "Failed to bind to TestAppController service");
        }
    }

    private void clearController() {
        mController = null;
    }

    @Override
    public void close() {
        final ITestAppController controller = mController;
        if (controller != null) {
            for (ITestAppEventListener listener : mListeners.values()) {
                try {
                    controller.unregisterEventListener(listener);
                } catch (RemoteException e) {
                    Log.w(TAG, "Error unregistering listener during close", e);
                }
            }
        }
        mListeners.clear();
        if (mContext != null && mConnection != null) {
            try {
                mContext.unbindService(mConnection);
            } catch (Exception e) {
                Log.w(TAG, "Error unbinding service", e);
            }
        }
        clearController();
    }

    private ITestAppController getControllerOrThrow() throws RemoteException {
        final ITestAppController controller = mController;
        if (controller == null) {
            throw new RemoteException("TestAppController service is not connected");
        }
        return controller;
    }

    /**
     * Registers a Consumer as an event listener, handling the AIDL stub internally.
     *
     * @return an {@link AutoCloseable} that automatically unregisters the listener when closed.
     */
    public AutoCloseable registerEventListener(Consumer<Integer> consumer) throws RemoteException {
        unregisterEventListener(consumer);
        final ITestAppEventListener listener =
                new ITestAppEventListener.Stub() {
                    @Override
                    public void onEvent(int eventType) {
                        consumer.accept(eventType);
                    }
                };
        mListeners.put(consumer, listener);
        getControllerOrThrow().registerEventListener(listener);
        return () -> unregisterEventListener(consumer);
    }

    /** Unregisters a previously registered event consumer. */
    public void unregisterEventListener(Consumer<Integer> consumer) {
        final ITestAppEventListener listener = mListeners.remove(consumer);
        if (listener != null) {
            try {
                final ITestAppController controller = mController;
                if (controller != null) {
                    controller.unregisterEventListener(listener);
                }
            } catch (RemoteException e) {
                Log.w(TAG, "Failed to unregister event listener", e);
            }
        }
    }

    @Override
    public void disableAllComponents() throws RemoteException {
        getControllerOrThrow().disableAllComponents();
    }

    @Override
    public void registerComponent(ComponentName componentName, ITestAppComponentListener listener)
            throws RemoteException {
        getControllerOrThrow().registerComponent(componentName, listener);
    }

    @Override
    public void enableRegisteredComponents() throws RemoteException {
        getControllerOrThrow().enableRegisteredComponents();
    }

    @Override
    public List<ComponentName> getRefiners() throws RemoteException {
        return getControllerOrThrow().getRefiners();
    }

    @Override
    public List<ComponentName> getUnderstanders() throws RemoteException {
        return getControllerOrThrow().getUnderstanders();
    }

    @Override
    public List<ComponentName> getRenderers() throws RemoteException {
        return getControllerOrThrow().getRenderers();
    }

    @Override
    public void flush() throws RemoteException {
        getControllerOrThrow().flush();
    }

    @Override
    public void killProcess() throws RemoteException {
        getControllerOrThrow().killProcess();
    }

    /**
     * Sets the registration response code (e.g. {@link
     * android.app.personalcontext.understander.RegistrationResponse#RESPONSE_PROCEED} or {@link
     * android.app.personalcontext.understander.RegistrationResponse#RESPONSE_CANCEL}) to be
     * returned by the consent intro activity.
     */
    @Override
    public void setRegistrationResponseCode(int responseCode) throws RemoteException {
        getControllerOrThrow().setRegistrationResponseCode(responseCode);
    }

    /** Gets the registration response code configured for the consent intro activity. */
    @Override
    public int getRegistrationResponseCode() throws RemoteException {
        return getControllerOrThrow().getRegistrationResponseCode();
    }

    @Override
    public void registerEventListener(ITestAppEventListener listener) throws RemoteException {
        getControllerOrThrow().registerEventListener(listener);
    }

    @Override
    public void unregisterEventListener(ITestAppEventListener listener) throws RemoteException {
        getControllerOrThrow().unregisterEventListener(listener);
    }

    @Override
    public void publishEvent(int eventType) throws RemoteException {
        getControllerOrThrow().publishEvent(eventType);
    }

    @Override
    public IBinder asBinder() {
        final ITestAppController controller = mController;
        return controller != null ? controller.asBinder() : null;
    }
}
