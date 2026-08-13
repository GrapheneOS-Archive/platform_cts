/*
 * Copyright (C) 2016 The Android Open Source Project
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

package android.security.net.config.cts;

import static android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET;
import static android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED;

import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;

import androidx.test.InstrumentationRegistry;

import org.junit.AssumptionViolatedException;
import org.junit.Before;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

/** Base test case for all tests under {@link android.security.net.config.cts}. */
public abstract class BaseTestCase {

    private static final long MAX_ALLOWED_CLOCK_DRIFT_MILLIS = TimeUnit.DAYS.toMillis(1);
    Context mContext = InstrumentationRegistry.getContext();

    private boolean isInternetConnected(Context context) {
        ConnectivityManager connectivityManager = (ConnectivityManager) context
                .getSystemService(Context.CONNECTIVITY_SERVICE);

        Network activeNetwork = connectivityManager.getActiveNetwork();
        if (activeNetwork == null) {
            return false;
        }

        NetworkCapabilities caps = connectivityManager.getNetworkCapabilities(activeNetwork);
        return caps != null
                && caps.hasCapability(NET_CAPABILITY_INTERNET)
                && caps.hasCapability(NET_CAPABILITY_VALIDATED);
    }

    @Before
    public void validateConnectivity() throws Exception {
        assumeTrue("CTS requires a working internet connection", isInternetConnected(mContext));
    }

    @Before
    public void validateSystemTime() throws Exception {
        long networkTimeMillis;
        try {
            networkTimeMillis = SystemClock.currentNetworkTimeClock().millis();
        } catch (Exception e) {
            throw new AssumptionViolatedException(
                    "CTS requires a roughly accurate system time to validate TLS certificates, "
                            + "but network time is not available",
                    e);
        }

        long systemTimeMillis = System.currentTimeMillis();
        long driftMillis = Math.abs(networkTimeMillis - systemTimeMillis);
        if (driftMillis > MAX_ALLOWED_CLOCK_DRIFT_MILLIS) {
            throw new AssumptionViolatedException(
                    String.format(
                            "CTS requires a roughly accurate system time to validate TLS"
                                + " certificates. System time (%s / %d ms) drifts from network time"
                                + " (%s / %d ms) by %d ms (max allowed: %d ms).",
                            Instant.ofEpochMilli(systemTimeMillis),
                            systemTimeMillis,
                            Instant.ofEpochMilli(networkTimeMillis),
                            networkTimeMillis,
                            driftMillis,
                            MAX_ALLOWED_CLOCK_DRIFT_MILLIS));
        }
    }
}
