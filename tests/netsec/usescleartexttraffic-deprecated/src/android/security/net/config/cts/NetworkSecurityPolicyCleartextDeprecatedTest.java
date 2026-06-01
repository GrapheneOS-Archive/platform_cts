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

package android.security.net.config.cts;

import static android.security.net.config.cts.TestUtils.assertCleartextConnectionFails;
import static android.security.net.config.cts.TestUtils.assertCleartextDownloadManagerFails;
import static android.security.net.config.cts.TestUtils.assertTlsConnectionSucceeds;
import static android.security.net.config.cts.TestUtils.assertTlsDownloadManagerSucceeds;

import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeTrue;

import android.app.compat.CompatChanges;
import android.security.NetworkSecurityPolicy;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class NetworkSecurityPolicyCleartextDeprecatedTest extends BaseTestCase {
    private static final long DEPRECATE_USES_CLEARTEXT_TRAFFIC = 415007211L;

    @Before
    public void setUp() {
        assumeTrue(
                "Compat change DEPRECATE_USES_CLEARTEXT_TRAFFIC not enabled",
                CompatChanges.isChangeEnabled(DEPRECATE_USES_CLEARTEXT_TRAFFIC));
    }

    @Test
    public void testNetworkSecurityPolicy() {
        // Despite usesCleartextTraffic="true", it should be permitted=false for targetSdk 38+.
        assertEquals(false, NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted());
    }

    @Test
    public void testCleartextDenied() throws Exception {
        assertCleartextConnectionFails("android.com");
    }

    @Test
    public void testTlsAllowed() throws Exception {
        assertTlsConnectionSucceeds("android.com");
    }

    @Test
    public void testCleartextDownloadManagerDenied() throws Exception {
        assertCleartextDownloadManagerFails(mContext, "android.com");
    }

    @Test
    public void testTlsDownloadManagerAllowed() throws Exception {
        assertTlsDownloadManagerSucceeds(mContext, "android.com");
    }
}
