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

package com.android.bedstead.remoteframeworkclasses;

import android.annotation.SuppressLint;
import android.app.admin.PackageIdentifier;
import android.app.admin.PolicyIdentifier;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Utility methods for serializing, deserializing, and transporting basic types and callbacks across
 * IPC.
 *
 * <p><b>Warning:</b> The existence of this file does not mean all callbacks are supported in
 * Bedstead. Take a look at {@link android.app.admin.ResolvedDeviceWidePolicyCallback} to see what
 * it takes to support a new callback.
 */
public final class CallbackUtils {

    private static final String TAG = "CallbackUtils";

    /**
     * Binder transaction code for dispatching {@code onValueChanged} callbacks across IPC.
     *
     * <p>Corresponds to the AIDL-generated constant {@code
     * IDevicePolicyValueCallback.Stub.TRANSACTION_onPolicyValueUpdated}, which the AIDL compiler
     * generates as {@code (android.os.IBinder.FIRST_CALL_TRANSACTION + 0)} for the first callback
     * method in the AIDL interfaces.
     *
     * <p>This transaction code applies to both the device-wide ({@link
     * android.app.admin.ResolvedDeviceWidePolicyCallback}) and the per-user ({@link
     * android.app.admin.ResolvedPerUserPolicyCallback}) callback classes.
     *
     * <p>Because internal framework AIDL callback interfaces (such as {@code
     * IDevicePolicyValueCallback}) are {@code @hide} and not visible in the SDK stubs against which
     * {@code RemoteFrameworkClasses} is compiled, {@link IBinder#FIRST_CALL_TRANSACTION} is used
     * directly here.
     */
    public static final int TRANSACTION_ON_VALUE_CHANGED = IBinder.FIRST_CALL_TRANSACTION;

    public static final byte TYPE_NULL = 0;
    public static final byte TYPE_INTEGER = 1;
    public static final byte TYPE_LONG = 2;
    public static final byte TYPE_STRING = 3;
    public static final byte TYPE_PACKAGE = 4;
    public static final byte TYPE_LIST_STRING = 5;
    public static final byte TYPE_LIST_PACKAGE = 6;
    public static final byte TYPE_LIST_INTEGER = 7;
    public static final byte TYPE_EMPTY_LIST = 8;

    private CallbackUtils() {}

    /** Send callback event over IBinder. */
    public static void sendCallback(
            IBinder callbackBinder, PolicyIdentifier<?> id, Object newValue, Object oldValue) {
        Objects.requireNonNull(callbackBinder, "callbackBinder must not be null");
        Parcel data = Parcel.obtain();
        try {
            data.writeString(id != null ? id.toString() : null);
            writeTypedValue(data, newValue);
            writeTypedValue(data, oldValue);
            callbackBinder.transact(TRANSACTION_ON_VALUE_CHANGED, data, null, IBinder.FLAG_ONEWAY);
        } catch (RemoteException e) {
            Log.e(TAG, "Error sending callback transaction across IPC", e);
        } finally {
            data.recycle();
        }
    }

    /** Send user callback event over IBinder. */
    public static void sendUserCallback(
            IBinder callbackBinder,
            PolicyIdentifier<?> id,
            android.os.UserHandle user,
            Object newValue,
            Object oldValue) {
        Objects.requireNonNull(callbackBinder, "callbackBinder must not be null");
        Parcel data = Parcel.obtain();
        try {
            data.writeString(id != null ? id.toString() : null);
            if (user != null) {
                data.writeInt(user.getIdentifier());
            } else {
                data.writeInt(-1);
            }
            writeTypedValue(data, newValue);
            writeTypedValue(data, oldValue);
            callbackBinder.transact(TRANSACTION_ON_VALUE_CHANGED, data, null, IBinder.FLAG_ONEWAY);
        } catch (RemoteException e) {
            Log.e(TAG, "Error sending user callback transaction across IPC", e);
        } finally {
            data.recycle();
        }
    }

    /** Write typed basic types to Parcel. */
    @SuppressLint("NewApi")
    public static void writeTypedValue(Parcel data, Object value) {
        switch (value) {
            case null -> data.writeByte(TYPE_NULL);
            case Integer i -> {
                data.writeByte(TYPE_INTEGER);
                data.writeInt(i);
            }
            case Long l -> {
                data.writeByte(TYPE_LONG);
                data.writeLong(l);
            }
            case String s -> {
                data.writeByte(TYPE_STRING);
                data.writeString(s);
            }
            case PackageIdentifier pi -> {
                data.writeByte(TYPE_PACKAGE);
                data.writeString(pi.getPackageName());
            }
            case List<?> list -> {
                if (list.isEmpty()) {
                    data.writeByte(TYPE_EMPTY_LIST);
                } else {
                    var firstElement = list.get(0);
                    switch (firstElement) {
                        case PackageIdentifier p -> {
                            data.writeByte(TYPE_LIST_PACKAGE);
                            List<String> pkgs =
                                    list.stream()
                                            .map(
                                                    item ->
                                                            ((PackageIdentifier) item)
                                                                    .getPackageName())
                                            .collect(Collectors.toList());
                            data.writeStringList(pkgs);
                        }
                        case Integer i -> {
                            data.writeByte(TYPE_LIST_INTEGER);
                            data.writeInt(list.size());
                            for (Object item : list) {
                                data.writeInt((Integer) item);
                            }
                        }
                        case String s -> {
                            data.writeByte(TYPE_LIST_STRING);
                            List<String> strings =
                                    list.stream()
                                            .map(Object::toString)
                                            .collect(Collectors.toList());
                            data.writeStringList(strings);
                        }
                        default -> {
                            throw new IllegalArgumentException(
                                    "Unknown list element type: " + firstElement.getClass());
                        }
                    }
                }
            }
            default ->
                    throw new IllegalArgumentException("Unknown value type: " + value.getClass());
        }
    }

    /** Read typed basic types from Parcel. */
    @SuppressLint("NewApi")
    public static Object readTypedValue(Parcel data) {
        byte type = data.readByte();
        return switch (type) {
            case TYPE_NULL -> null;
            case TYPE_INTEGER -> data.readInt();
            case TYPE_LONG -> data.readLong();
            case TYPE_STRING -> data.readString();
            case TYPE_PACKAGE -> {
                String pkgName = data.readString();
                yield new PackageIdentifier(pkgName);
            }
            case TYPE_EMPTY_LIST -> Collections.emptyList();
            case TYPE_LIST_STRING -> data.createStringArrayList();
            case TYPE_LIST_PACKAGE -> {
                List<String> packageNames = data.createStringArrayList();
                yield packageNames.stream()
                        .map(PackageIdentifier::new)
                        .collect(Collectors.toList());
            }
            case TYPE_LIST_INTEGER -> {
                int size = data.readInt();
                List<Integer> intList = new ArrayList<>(size);
                for (int i = 0; i < size; i++) {
                    intList.add(data.readInt());
                }
                yield intList;
            }
            default -> throw new IllegalArgumentException("Unknown value type tag: " + type);
        };
    }
}
