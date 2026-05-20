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

package android.net.wifi.cts;

import static junit.framework.Assert.fail;

import android.net.wifi.flags.Flags;
import android.net.wifi.nl80211.NativeScanResult;
import android.net.wifi.nl80211.WifiScanResultInterceptor;
import android.os.Bundle;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "Cannot access Wifi classes in instant app mode")
@SdkSuppress(minSdkVersion = 38)
@RequiresFlagsEnabled(Flags.FLAG_WIFI_SCAN_RESULT_INTERCEPTOR)
public class WifiScanResultInterceptorTest extends WifiJUnit4TestBase {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    /**
     * Test that interceptScanResults follows the system contract: It must either throw
     * UnsupportedOperationException (default unimplemented) or return a valid non-null list of
     * results (OEM implemented).
     */
    @Test
    public void testInterceptScanResults() {
        List<NativeScanResult> originalResults = new ArrayList<>();
        Bundle params = new Bundle();

        try {
            List<NativeScanResult> intercepted =
                    WifiScanResultInterceptor.interceptScanResults(originalResults, params);
            if (intercepted == null) fail("Return value should not be null");
        } catch (UnsupportedOperationException tolerated) {
            // Acceptable default unimplemented behavior
        }
    }

    /**
     * Test that interceptPnoScanResults follows the system contract: It must either throw
     * UnsupportedOperationException (default unimplemented) or return a valid non-null list of
     * results (OEM implemented).
     */
    @Test
    public void testInterceptPnoScanResults() {
        List<NativeScanResult> originalResults = new ArrayList<>();
        Bundle params = new Bundle();

        try {
            List<NativeScanResult> intercepted =
                    WifiScanResultInterceptor.interceptPnoScanResults(originalResults, params);
            if (intercepted == null) fail("Return value should not be null");
        } catch (UnsupportedOperationException tolerated) {
            // Acceptable default unimplemented behavior
        }
    }
}
