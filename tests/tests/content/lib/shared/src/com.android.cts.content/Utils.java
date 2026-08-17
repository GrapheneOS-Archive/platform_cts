/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.cts.content;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.accounts.AuthenticatorDescription;
import android.accounts.AuthenticatorException;
import android.accounts.OperationCanceledException;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SyncRequest;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiDevice;

import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;

import com.google.common.util.concurrent.SettableFuture;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

public final class Utils {
    private static final String LOG_TAG = Utils.class.getSimpleName();

    public static final long SYNC_TIMEOUT_MILLIS = 20000; // 20 sec
    private static final int NETWORK_TIMEOUT_MS = 5000; // 5 sec
    public static final String TOKEN_TYPE_REMOVE_ACCOUNTS = "TOKEN_TYPE_REMOVE_ACCOUNTS";
    public static final String SYNC_ACCOUNT_TYPE = "com.stub";
    public static final String ALWAYS_SYNCABLE_AUTHORITY = "com.android.cts.stub.provider";
    public static final String NOT_ALWAYS_SYNCABLE_AUTHORITY = "com.android.cts.stub.provider2";

    private Utils() {}

    public static boolean hasDataConnection() {
        NetworkRequest networkRequest =
                new NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                        .build();
        SettableFuture<Boolean> hasInternetFuture = SettableFuture.create();
        ConnectivityManager.NetworkCallback networkCallback =
                new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onUnavailable() {
                        super.onUnavailable();
                        hasInternetFuture.set(false);
                    }

                    @Override
                    public void onLost(@NonNull Network network) {
                        super.onLost(network);
                        hasInternetFuture.set(false);
                    }

                    @Override
                    public void onCapabilitiesChanged(
                            @NonNull Network network,
                            @NonNull NetworkCapabilities networkCapabilities) {
                        super.onCapabilitiesChanged(network, networkCapabilities);
                        boolean hasInternet =
                                networkCapabilities.hasCapability(
                                        NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                        hasInternetFuture.set(hasInternet);
                    }
                };
        ConnectivityManager connectivityManager =
                getContext().getSystemService(ConnectivityManager.class);
        connectivityManager.requestNetwork(networkRequest, networkCallback, NETWORK_TIMEOUT_MS);
        try {
            return hasInternetFuture.get();
        } catch (InterruptedException | ExecutionException e) {
            return false;
        }
    }

    public static boolean hasNotificationSupport() {
        return !getContext().getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
    }

    public static Context getContext() {
        return InstrumentationRegistry.getInstrumentation().getContext();
    }

    public static boolean isWatch() {
        return (getContext().getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_TYPE_MASK)
                == Configuration.UI_MODE_TYPE_WATCH;
    }

    public static UiDevice getUiDevice() {
        return UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    }

    public static void waitForSyncManagerAccountChangeUpdate() {
        // Wait for the sync manager to be notified for the new account.
        // Unfortunately, there is no way to detect this event, sigh...
        SystemClock.sleep(SYNC_TIMEOUT_MILLIS);
    }

    public static void allowSyncAdapterRunInBackgroundAndDataInBackground() throws IOException {
        // Allow us to run in the background
        SystemUtil.runShellCommand(
                InstrumentationRegistry.getInstrumentation(),
                "cmd deviceidle whitelist +" + getContext().getPackageName());
        // Allow us to use data in the background
        SystemUtil.runShellCommand(
                InstrumentationRegistry.getInstrumentation(),
                "cmd netpolicy add restrict-background-whitelist " + Process.myUid());
    }

    public static void disallowSyncAdapterRunInBackgroundAndDataInBackground() throws IOException {
        // Allow us to run in the background
        SystemUtil.runShellCommand(
                InstrumentationRegistry.getInstrumentation(),
                "cmd deviceidle whitelist -" + getContext().getPackageName());
        // Allow us to use data in the background
        SystemUtil.runShellCommand(
                InstrumentationRegistry.getInstrumentation(),
                "cmd netpolicy remove restrict-background-whitelist " + Process.myUid());
    }

    public static class ClosableAccount implements AutoCloseable {
        public final Account account;

        private ClosableAccount(@NonNull Account account) {
            this.account = account;
        }

        @Override
        public void close() throws Exception {
            AccountManager accountManager = getContext().getSystemService(AccountManager.class);

            accountManager.getAuthToken(
                    account, TOKEN_TYPE_REMOVE_ACCOUNTS, null, false, null, null);
        }
    }

    /**
     * Waits until the specified account type's authenticator is registered in
     * {@link AccountManager#getAuthenticatorTypes()}.
     *
     * <p>This prevents race conditions when helper APKs providing authenticators are installed
     * asynchronously before tests run.
     *
     * @param accountType the account type whose authenticator service should be registered
     */
    public static void waitForAuthenticatorRegistration(String accountType) {
        AccountManager am = getContext().getSystemService(AccountManager.class);
        Objects.requireNonNull(am, "AccountManager system service not available");
        PollingCheck.waitFor(
                SYNC_TIMEOUT_MILLIS,
                () -> {
                    for (AuthenticatorDescription desc : am.getAuthenticatorTypes()) {
                        if (accountType.equals(desc.type)) {
                            return true;
                        }
                    }
                    return false;
                },
                "Timed out waiting for authenticator registration of type: " + accountType);
    }

    public static ClosableAccount withAccount(@NonNull Activity activity)
            throws AuthenticatorException, OperationCanceledException, IOException {
        // Ensure the authenticator service for SYNC_ACCOUNT_TYPE is registered in AccountManager
        // before attempting to add the account. This prevents bind failures caused by race
        // conditions during helper package installation.
        waitForAuthenticatorRegistration(SYNC_ACCOUNT_TYPE);
        AccountManager accountManager = getContext().getSystemService(AccountManager.class);
        Bundle result =
                accountManager
                        .addAccount(SYNC_ACCOUNT_TYPE, null, null, null, activity, null, null)
                        .getResult();
        Account addedAccount =
                new Account(
                        result.getString(AccountManager.KEY_ACCOUNT_NAME),
                        result.getString(AccountManager.KEY_ACCOUNT_TYPE));
        Log.i(LOG_TAG, "Added account " + addedAccount);

        waitForSyncManagerAccountChangeUpdate();

        return new ClosableAccount(addedAccount);
    }

    public static SyncRequest requestSync(String authority) {
        Bundle extras = new Bundle();
        extras.putBoolean(ContentResolver.SYNC_EXTRAS_DO_NOT_RETRY, true);
        extras.putBoolean(ContentResolver.SYNC_EXTRAS_PRIORITY, true);
        extras.getBoolean(ContentResolver.SYNC_EXTRAS_IGNORE_SETTINGS, true);
        SyncRequest request =
                new SyncRequest.Builder()
                        .setSyncAdapter(null, authority)
                        .syncOnce()
                        .setExtras(extras)
                        .setExpedited(true)
                        .setManual(true)
                        .build();
        ContentResolver.requestSync(request);

        return request;
    }
}
