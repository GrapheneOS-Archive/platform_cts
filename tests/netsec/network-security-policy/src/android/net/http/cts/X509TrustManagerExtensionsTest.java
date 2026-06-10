/*
 * Copyright (C) 2012 The Android Open Source Project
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

package android.net.http.cts;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

import android.content.Context;
import android.net.http.X509TrustManagerExtensions;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.security.NetworkSecurityPolicy;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

@RunWith(AndroidJUnit4.class)
public class X509TrustManagerExtensionsTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private final Context mContext = InstrumentationRegistry.getInstrumentation().getContext();

    private static X509TrustManager getFirstX509TrustManager(TrustManagerFactory tmf)
            throws Exception {
        for (TrustManager trustManager : tmf.getTrustManagers()) {
            if (trustManager instanceof X509TrustManager) {
                return (X509TrustManager) trustManager;
            }
        }
        fail("Unable to find X509TrustManager");
        return null;
    }

    @Test
    public void testIsUserAddedCertificateDefaults() throws Exception {
        final TrustManagerFactory tmf =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init((KeyStore) null);
        X509TrustManager tm = getFirstX509TrustManager(tmf);
        X509TrustManagerExtensions xtm = new X509TrustManagerExtensions(tm);
        // Verify that all the default system provided CAs are not marked as user added.
        for (Certificate cert : tm.getAcceptedIssuers()) {
            assertFalse(xtm.isUserAddedCertificate((X509Certificate) cert));
        }
    }

    @Test
    @RequiresFlagsEnabled({
        android.security.Flags.FLAG_DYNAMIC_NETWORK_SECURITY_POLICY,
        com.android.org.conscrypt.net.flags.Flags.FLAG_DYNAMIC_NETWORK_SECURITY_POLICY
    })
    public void testSetNetworkSecurityPolicy() throws Exception {
        final TrustManagerFactory tmf =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init((KeyStore) null);

        for (TrustManager trustManager : tmf.getTrustManagers()) {
            if (trustManager instanceof X509TrustManager x509TrustManager) {
                new X509TrustManagerExtensions(x509TrustManager)
                        .setNetworkSecurityPolicy(
                                new NetworkSecurityPolicy.Builder(mContext).build());
            }
        }
    }
}
