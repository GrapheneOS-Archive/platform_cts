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

package com.android.bedstead.testapp;

import static android.app.admin.policy.DataLeakPrevention.UNIVERSAL_CLIPBOARD;
import static android.app.admin.policy.DateTime.AUTO_TIME;

import android.app.admin.DevicePolicyManager;
import android.app.admin.PolicyIdentifier;
import android.app.admin.ResolvedDeviceWidePolicyCallback;
import android.app.admin.ResolvedPerUserPolicyCallback;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.UserHandle;
import android.security.KeyChain;
import android.security.KeyChainException;
import android.util.Log;

import androidx.annotation.RequiresApi;

import com.android.eventlib.events.CustomEvent;

import com.google.android.enterprise.connectedapps.annotations.CrossUser;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.SignatureException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Class used to issue overall control over a remote test app. */
public final class TestAppController {
    private static final String TAG = "TestAppController";

    private static final Map<Long, BaseTestAppBroadcastReceiver> sBroadcastReceivers =
            new HashMap<>();

    /**
     * Register a broadcast receiver.
     *
     * <p>Received broadcasts can be queried using EventLib.
     */
    @CrossUser
    public void registerReceiver(Context context, long receiverId, IntentFilter intentFilter) {
        registerReceiver(context, receiverId, intentFilter, 0);
    }

    /** See {@link #registerReceiver(Context, long, IntentFilter)}. */
    @CrossUser
    public void registerReceiver(
            Context context, long receiverId, IntentFilter intentFilter, int flags) {
        BaseTestAppBroadcastReceiver broadcastReceiver = new BaseTestAppBroadcastReceiver();
        sBroadcastReceivers.put(receiverId, broadcastReceiver);

        context.registerReceiver(broadcastReceiver, intentFilter, flags);
    }

    /** Unregister a previously registered broadcast receiver. */
    @CrossUser
    public void unregisterReceiver(Context context, long receiverId) {
        BaseTestAppBroadcastReceiver receiver = sBroadcastReceivers.remove(receiverId);
        if (receiver != null) {
            context.unregisterReceiver(receiver);
        }
    }

    /** Subscribe to policy changes. */
    @CrossUser
    @RequiresApi(Build.VERSION_CODES.CUR_DEVELOPMENT)
    public void subscribeToAutoTimePolicy(Context context) {
        if (!android.app.admin.flags.Flags.policyStreamlining()
                || !android.app.admin.flags.Flags.policyStreamliningAutoTime()) {
            throw new IllegalStateException("Policy streamlining auto time flags not enabled");
        }
        DevicePolicyManager dpm = context.getSystemService(DevicePolicyManager.class);
        PolicyIdentifier<Integer> policyIdentifier = AUTO_TIME;

        dpm.addResolvedDeviceWidePolicyCallback(
                /* policyIdentifier= */ policyIdentifier,
                /* executor= */ context.getMainExecutor(),
                /* callback= */ new ResolvedDeviceWidePolicyCallback<Integer>() {
                    @Override
                    public void onValueChanged(
                            PolicyIdentifier<Integer> id,
                            Integer /* newValue= */ newValue,
                            Integer /* oldValue= */ oldValue) {
                        boolean isInitial = java.util.Objects.equals(newValue, oldValue);
                        String tag = isInitial ? "PolicyInitial" : "PolicyUpdated";

                        CustomEvent.logger(context).setTag(tag).setData(newValue).log();

                        Intent intent = new Intent("com.android.bedstead.testapp.POLICY_CHANGED");
                        intent.putExtra("newValue", newValue);
                        intent.putExtra("isInitial", isInitial);
                        context.sendBroadcast(intent);
                    }
                });
    }

    /** Set policy. */
    @CrossUser
    @RequiresApi(Build.VERSION_CODES.CUR_DEVELOPMENT)
    public void setAutoTimePolicy(Context context, int scope, int value) {
        if (!android.app.admin.flags.Flags.policyStreamlining()
                || !android.app.admin.flags.Flags.policyStreamliningAutoTime()) {
            throw new IllegalStateException("Policy streamlining auto time flags not enabled");
        }
        DevicePolicyManager dpm = context.getSystemService(DevicePolicyManager.class);
        PolicyIdentifier<Integer> policyIdentifier = AUTO_TIME;

        dpm.setPolicy(policyIdentifier, scope, value);
    }

    /** Subscribe to policy changes. */
    @CrossUser
    @RequiresApi(Build.VERSION_CODES.CUR_DEVELOPMENT)
    public void subscribeToUniversalClipboardPolicy(Context context) {
        if (!android.app.admin.flags.Flags.policyStreamlining()
                || !android.companion.Flags.universalClipboard()) {
            throw new IllegalStateException(
                    "Policy streamlining universal clipboard flags not enabled");
        }
        DevicePolicyManager dpm = context.getSystemService(DevicePolicyManager.class);
        PolicyIdentifier<Integer> policyIdentifier = UNIVERSAL_CLIPBOARD;

        dpm.addResolvedPerUserPolicyCallback(
                /* policyIdentifier= */ policyIdentifier,
                /* executor= */ context.getMainExecutor(),
                /* callback= */ new ResolvedPerUserPolicyCallback<Integer>() {
                    @Override
                    public void onValueChanged(
                            PolicyIdentifier<Integer> id,
                            UserHandle user,
                            Integer /* newValue= */ newValue,
                            Integer /* oldValue= */ oldValue) {
                        boolean isInitial = Objects.equals(newValue, oldValue);
                        String tag = isInitial ? "PolicyInitial" : "PolicyUpdated";

                        CustomEvent.logger(context).setTag(tag).setData(newValue).log();

                        Intent intent = new Intent("com.android.bedstead.testapp.POLICY_CHANGED");
                        intent.putExtra("newValue", newValue);
                        intent.putExtra("isInitial", isInitial);
                        context.sendBroadcast(intent);
                    }
                });
    }

    /** Set policy. */
    @CrossUser
    @RequiresApi(Build.VERSION_CODES.CUR_DEVELOPMENT)
    public void setUniversalClipboardPolicy(Context context, int scope, Integer value) {
        if (!android.app.admin.flags.Flags.policyStreamlining()
                || !android.companion.Flags.universalClipboard()) {
            throw new IllegalStateException(
                    "Policy streamlining universal clipboard flags not enabled");
        }
        DevicePolicyManager dpm = context.getSystemService(DevicePolicyManager.class);
        PolicyIdentifier<Integer> policyIdentifier = UNIVERSAL_CLIPBOARD;

        dpm.setPolicy(policyIdentifier, scope, value);
    }

    /**
     * Makes an HTTP request at the given address. Ignores network and DNS errors.
     *
     * @param urlString a HTTP[S] url valid according to {@link android.webkit.URLUtil#isNetworkUrl}
     * @return {@code true} iff the request was made successfully.
     * @throws IllegalArgumentException when {@code urlString} is not valid.
     */
    @CrossUser
    public boolean makeHttpRequest(String urlString) {
        HttpURLConnection urlConnection = null;
        final URL url;
        try {
            url = new URL(urlString);
        } catch (MalformedURLException e) {
            throw new IllegalArgumentException("invalid url", e);
        }
        try {
            urlConnection = (HttpURLConnection) url.openConnection();
            urlConnection.setConnectTimeout(2000);
            urlConnection.setReadTimeout(2000);
            urlConnection.getResponseCode();
            return true;
        } catch (IOException e) {
            Log.i(TAG, "Failed to make HTTP request", e);
            return false;
        } finally {
            if (urlConnection != null) {
                urlConnection.disconnect();
            }
        }
    }

    /** Signs data using the private key associated with the given alias. */
    @CrossUser
    public byte[] signData(Context context, String alias, String signatureAlgorithm, byte[] data) {
        Log.i(TAG, "Signing data for alias: " + alias);
        try {
            PrivateKey privateKey = KeyChain.getPrivateKey(context, alias);
            if (privateKey == null) {
                Log.e(TAG, "KeyChain.getPrivateKey returned null for alias: " + alias);
                return null;
            }

            Signature signer = Signature.getInstance(signatureAlgorithm);
            signer.initSign(privateKey);
            signer.update(data);
            return signer.sign();
        } catch (KeyChainException
                | InterruptedException
                | NoSuchAlgorithmException
                | InvalidKeyException
                | SignatureException e) {
            Log.e(TAG, "Error signing data", e);
            return null;
        }
    }
}
