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

package com.android.cts.verifier.audio.audiolib;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Universal, thread-safe generic listener registry utilizing dynamic reflection proxies.
 *
 * <p>Since the listener registry may be in a background thread, if we register a UI callback
 * and execute it in the background, it will encounter race conditions.
 *
 * <p>In the {@code ListenerRegistry}, it dispatches the callback back to the caller's looper.
 * If the caller does not have a looper, it will be executed in the {@code ListenerRegistry}'s thread.
 *
 * <p>It utilizes Java dynamic reflection proxies to generate a virtual dispatcher object
 * implementing all the methods in the listener interface {@code T} at runtime.
 * This intercepts any method called on the dispatcher and automatically broadcasts it across all
 * registered listeners, eliminating the need for manual dispatch loops.
 *
 * <p>Usage:
 *
 * <pre><code>
 *     public class MyManager {
 *         // Define listener interface with default methods:
 *         public interface MyListener {
 *             default void onMyEvent() {}
 *             default void onAnotherEvent(String data) {}
 *         }
 *         // Instantiate registry and expose registration methods:
 *         final ListenerRegistry<MyListener> mRegistry = new ListenerRegistry<>(MyListener.class);
 *         final MyListener mDispatcher = mRegistry.getDispatcher();
 *
 *         void addListener(MyListener listener) { mRegistry.addListener(listener); }
 *         void removeListener(MyListener listener) { mRegistry.removeListener(listener); }
 *
 *         void onEventOccurred() {
 *             // Automatically dispatches to all subscribers on their respective Loopers
 *             mDispatcher.onMyEvent();
 *         }
 *     }
 * </code></pre>
 *
 * @param <T> The listener interface type to dispatch events to.
 */
public class ListenerRegistry<T> {
    private static final String TAG = ListenerRegistry.class.getSimpleName();

    private static class ListenerWrapper<T> {
        final T listener;
        final Handler handler;

        ListenerWrapper(T listener, Handler handler) {
            this.listener = listener;
            this.handler = handler;
        }
    }

    private final List<ListenerWrapper<T>> mListeners = new CopyOnWriteArrayList<>();
    private final T mEventDispatcherProxy;

    public ListenerRegistry(Class<T> listenerClass) {
        Object proxyObj =
                Proxy.newProxyInstance(
                        listenerClass.getClassLoader(),
                        new Class<?>[] {listenerClass},
                        (proxy, method, args) -> {
                            for (ListenerWrapper<T> w : mListeners) {
                                if (w.handler != null) {
                                    w.handler.post(
                                            () -> {
                                                try {
                                                    method.invoke(w.listener, args);
                                                } catch (Exception e) {
                                                    Log.e(
                                                            TAG,
                                                            "Failed to dispatch event to Looper",
                                                            e);
                                                }
                                            });
                                } else {
                                    try {
                                        method.invoke(w.listener, args);
                                    } catch (Exception e) {
                                        Log.e(TAG, "Failed to dispatch event directly", e);
                                    }
                                }
                            }
                            return null;
                        });
        mEventDispatcherProxy = listenerClass.cast(proxyObj);
    }

    /** Registers a listener, capturing the Looper of the active calling thread. */
    public void addListener(T listener) {
        if (listener == null) {
            return;
        }
        Looper looper = Looper.myLooper();
        Handler handler = looper != null ? new Handler(looper) : null;
        mListeners.add(new ListenerWrapper<>(listener, handler));
    }

    /** Removes a previously registered listener. */
    public void removeListener(T listener) {
        if (listener == null) {
            return;
        }
        mListeners.removeIf(
                w -> {
                    if (w.listener == listener) {
                        // Clean up the handler before confirming removal
                        if (w.handler != null) {
                            w.handler.removeCallbacksAndMessages(null);
                        }
                        return true;
                    }
                    return false;
                });
    }

    /** Removes all previously registered listeners. */
    public void clearListeners() {
        mListeners.removeIf(
                w -> {
                    // Clean up the handler
                    if (w.handler != null) {
                        w.handler.removeCallbacksAndMessages(null);
                    }
                    // Always return true to remove all items from the list
                    return true;
                });
    }

    /** Gets the dynamic proxy to broadcast events to all thread-safe subscribers instantly. */
    public T getDispatcher() {
        return mEventDispatcherProxy;
    }
}
