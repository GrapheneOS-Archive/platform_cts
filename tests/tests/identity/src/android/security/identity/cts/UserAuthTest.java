/*
 * Copyright 2019 The Android Open Source Project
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

package android.security.identity.cts;

import static android.security.identity.IdentityCredentialStore.CIPHERSUITE_ECDHE_HKDF_ECDSA_WITH_AES_256_GCM_SHA256;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.SystemClock;
import android.security.identity.AccessControlProfile;
import android.security.identity.AccessControlProfileId;
import android.security.identity.IdentityCredential;
import android.security.identity.IdentityCredentialStore;
import android.security.identity.PersonalizationData;
import android.security.identity.ResultData;
import android.security.identity.WritableIdentityCredential;
import android.server.wm.ActivityManagerTestBase;
import android.server.wm.LockScreenSession;
import android.util.Log;

import androidx.test.InstrumentationRegistry;

import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.multiuser.annotations.RequireRunNotOnVisibleBackgroundNonProfileUser;
import com.android.security.identity.internal.Util;

import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;

import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

// Skip the tests for visible background users,
// since the lockscreen currently doesn't support multi-display.
// TODO(b/364940609): Allow the tests for visible background users as well,
// when the lockscreen supports multi-user on multi-display.
@RequireRunNotOnVisibleBackgroundNonProfileUser
public class UserAuthTest {
    private static final String TAG = "UserAuthTest";

    @ClassRule
    @Rule
    public static final DeviceState sDeviceState = new DeviceState();

    @Before
    public void setUp() throws Exception {
        TestUtil.assumeVendorMaySetRkpProperties();
    }

    private class DeviceLockSession extends ActivityManagerTestBase implements AutoCloseable {

        private LockScreenSession mLockCredential;

        public DeviceLockSession() throws Exception {
            mLockCredential = new LockScreenSession(mInstrumentation, mWmState);
            mLockCredential.setLockCredential();
            Context appContext = InstrumentationRegistry.getTargetContext();
            KeyguardManager keyguardManager =
                    appContext.getSystemService(KeyguardManager.class);
            for (int i = 0; i < 25 && !keyguardManager.isDeviceSecure(); i++) {
                SystemClock.sleep(200);
            }
            if (!keyguardManager.isDeviceSecure()) {
                Log.w(TAG, "Device is still not secure after waiting");
            }
        }

        public void performDeviceLock() {
            mLockCredential.sleepDevice();
            Context appContext = InstrumentationRegistry.getTargetContext();
            KeyguardManager keyguardManager = appContext.getSystemService(KeyguardManager.class);
            for (int i = 0; i < 25 && !keyguardManager.isDeviceLocked(); i++) {
                SystemClock.sleep(200);
            }
        }

        public void performDeviceUnlock() throws Exception {
            mLockCredential.unlock();
            launchHomeActivity();
            Context appContext = InstrumentationRegistry.getTargetContext();
            KeyguardManager keyguardManager = appContext.getSystemService(KeyguardManager.class);
            int waitCount = 5;
            do {
                SystemClock.sleep(1000);
                if (!keyguardManager.isDeviceLocked()) {
                    break;
                }
                Log.w(TAG, "Device was still locked, sleeping and retrying...");
                mLockCredential.unlock();
            } while (waitCount-- >= 0);
        }

        @Override
        public void close() throws Exception {
            mLockCredential.close();
        }
    }

    @Test
    public void testUserAuth() throws Exception {
        assumeTrue("Device doesn't support lock screen", TestUtil.isLockScreenSupported());

        String alias = "authbound";
        try (DeviceLockSession dl = new DeviceLockSession()) {
            Context appContext = InstrumentationRegistry.getTargetContext();
            KeyguardManager keyguardManager = appContext.getSystemService(KeyguardManager.class);

            doTestUserAuth(dl, keyguardManager);
        } catch (org.junit.AssumptionViolatedException e) {
            /* do nothing */
        }
    }

    void doTestUserAuth(DeviceLockSession dl, KeyguardManager keyguardManager) throws Exception {
        assumeTrue("IC HAL is not implemented", TestUtil.isHalImplemented());

        // This test creates two different access control profiles:
        //
        // - free for all
        // - user authentication with 10 second timeout
        //
        // and for each ACP, a single entry which is protected by only that ACP.
        //
        // Note that we cannot test authentication on every reader session (e.g. timeout set to 0)
        // due to limitations of testing harness (only BiometricPrompt takes a CryptoObject).
        //

        // Provision the credential.
        Context appContext = InstrumentationRegistry.getTargetContext();
        IdentityCredentialStore store = IdentityCredentialStore.getInstance(appContext);

        store.deleteCredentialByName("test");
        WritableIdentityCredential wc = store.createCredential("test",
                "org.iso.18013-5.2019.mdl");
        // Profile 1 (user auth with 10000 msec timeout)
        AccessControlProfile authTenSecTimeoutProfile =
                new AccessControlProfile.Builder(new AccessControlProfileId(1))
                        .setUserAuthenticationRequired(true)
                        .setUserAuthenticationTimeout(10000)
                        .build();
        // Profile 0 (free for all)
        AccessControlProfile freeForAllProfile =
                new AccessControlProfile.Builder(new AccessControlProfileId(0))
                        .setUserAuthenticationRequired(false)
                        .build();
        // (We add the profiles in this weird order - 1, 0 - to check below that the
        // provisioning receipt lists them in the same order.)
        Collection<AccessControlProfileId> idsProfile0 = new ArrayList<AccessControlProfileId>();
        idsProfile0.add(new AccessControlProfileId(0));
        Collection<AccessControlProfileId> idsProfile1 = new ArrayList<AccessControlProfileId>();
        idsProfile1.add(new AccessControlProfileId(1));

        String mdlNs = "org.iso.18013-5.2019";
        PersonalizationData personalizationData =
                new PersonalizationData.Builder()
                        .addAccessControlProfile(authTenSecTimeoutProfile)
                        .addAccessControlProfile(freeForAllProfile)
                        .putEntry(mdlNs, "Accessible to all (0)", idsProfile0,
                                Util.cborEncodeString("foo0"))
                        .putEntry(mdlNs, "Accessible to auth-with-10-sec-timeout (1)", idsProfile1,
                                Util.cborEncodeString("foo1"))
                        .build();
        byte[] proofOfProvisioningSignature = wc.personalize(personalizationData);
        byte[] proofOfProvisioning = Util.coseSign1GetData(proofOfProvisioningSignature);

        String pretty = Util.cborPrettyPrint(proofOfProvisioning);
        Log.d(TAG, "pretty: " + pretty);
        assertEquals("[\n"
                + "  'ProofOfProvisioning',\n"
                + "  'org.iso.18013-5.2019.mdl',\n"
                + "  [\n"
                + "    {\n"
                + "      'id' : 1,\n"
                + "      'userAuthenticationRequired' : true,\n"
                + "      'timeoutMillis' : 10000\n"
                + "    },\n"
                + "    {\n"
                + "      'id' : 0\n"
                + "    }\n"
                + "  ],\n"
                + "  {\n"
                + "    'org.iso.18013-5.2019' : [\n"
                + "      {\n"
                + "        'name' : 'Accessible to all (0)',\n"
                + "        'value' : 'foo0',\n"
                + "        'accessControlProfiles' : [0]\n"
                + "      },\n"
                + "      {\n"
                + "        'name' : 'Accessible to auth-with-10-sec-timeout (1)',\n"
                + "        'value' : 'foo1',\n"
                + "        'accessControlProfiles' : [1]\n"
                + "      }\n"
                + "    ]\n"
                + "  },\n"
                + "  false\n"
                + "]", pretty);

        // Get the credential we'll be reading from and provision it with a sufficient number
        // of dynamic auth keys
        IdentityCredential credential = store.getCredentialByName("test",
                CIPHERSUITE_ECDHE_HKDF_ECDSA_WITH_AES_256_GCM_SHA256);
        assertNotNull(credential);
        credential.setAvailableAuthenticationKeys(1, 10);
        Collection<X509Certificate> dynAuthKeyCerts = credential.getAuthKeysNeedingCertification();
        credential.storeStaticAuthenticationData(dynAuthKeyCerts.iterator().next(), new byte[0]);

        // Sleep at least the timeout to ensure that the deadline has been reached.
        //
        // Then we test that
        //
        //  "Accessible to auth-with-10-sec-timeout (1)"
        //
        // is not available.
        SystemClock.sleep(11 * 1000);

        Collection<String> entryNames;
        Collection<String> resultNamespaces;
        ResultData rd;

        Map<String, Collection<String>> entriesToRequest = new LinkedHashMap<>();
        entriesToRequest.put("org.iso.18013-5.2019",
                Arrays.asList("Accessible to all (0)",
                        "Accessible to auth-with-10-sec-timeout (1)"));

        rd = credential.getEntries(
            Util.createItemsRequest(entriesToRequest, null),
            entriesToRequest,
            null,  // sessionTranscript
            null); // readerSignature
        resultNamespaces = rd.getNamespaces();
        assertEquals(1, resultNamespaces.size());
        assertEquals("org.iso.18013-5.2019", resultNamespaces.iterator().next());
        entryNames = rd.getEntryNames("org.iso.18013-5.2019");
        assertEquals(2, entryNames.size());
        assertTrue(entryNames.contains("Accessible to all (0)"));
        assertTrue(entryNames.contains("Accessible to auth-with-10-sec-timeout (1)"));
        assertEquals(ResultData.STATUS_OK,
                rd.getStatus("org.iso.18013-5.2019", "Accessible to all (0)"));
        assertEquals(ResultData.STATUS_USER_AUTHENTICATION_FAILED,
                rd.getStatus("org.iso.18013-5.2019", "Accessible to auth-with-10-sec-timeout (1)"));
        assertEquals("foo0",
                Util.getStringEntry(rd, "org.iso.18013-5.2019", "Accessible to all (0)"));
        assertEquals(null,
                rd.getEntry("org.iso.18013-5.2019", "Accessible to auth-with-10-sec-timeout (1)"));

        // Now we lock and unlock the screen... this should make
        //
        //  Accessible to auth-with-10-sec-timeout (1)
        //
        // available. We check that.
        dl.performDeviceLock();
        assertTrue(keyguardManager.isDeviceLocked());
        dl.performDeviceUnlock();
        assertTrue(!keyguardManager.isDeviceLocked());

        credential = store.getCredentialByName("test",
                CIPHERSUITE_ECDHE_HKDF_ECDSA_WITH_AES_256_GCM_SHA256);
        assertNotNull(credential);
        rd = credential.getEntries(Util.createItemsRequest(entriesToRequest, null),
                entriesToRequest,
                null,  // sessionTranscript
                null); // readerSignature
        resultNamespaces = rd.getNamespaces();
        assertEquals(1, resultNamespaces.size());
        assertEquals("org.iso.18013-5.2019", resultNamespaces.iterator().next());
        entryNames = rd.getEntryNames("org.iso.18013-5.2019");
        assertEquals(2, entryNames.size());
        assertTrue(entryNames.contains("Accessible to all (0)"));
        assertTrue(entryNames.contains("Accessible to auth-with-10-sec-timeout (1)"));
        assertEquals(ResultData.STATUS_OK,
                rd.getStatus("org.iso.18013-5.2019", "Accessible to all (0)"));
        assertEquals(ResultData.STATUS_OK,
                rd.getStatus("org.iso.18013-5.2019", "Accessible to auth-with-10-sec-timeout (1)"));
        assertEquals("foo0",
                Util.getStringEntry(rd, "org.iso.18013-5.2019", "Accessible to all (0)"));
        assertEquals("foo1",
                Util.getStringEntry(rd, "org.iso.18013-5.2019",
                        "Accessible to auth-with-10-sec-timeout (1)"));

        // Now we again sleep at least the timeout to ensure that the deadline has been reached.
        //
        // Then we test that
        //
        //  "Accessible to auth-with-10-sec-timeout (1)"
        //
        // is not available.
        SystemClock.sleep(11 * 1000);

        credential = store.getCredentialByName("test",
                CIPHERSUITE_ECDHE_HKDF_ECDSA_WITH_AES_256_GCM_SHA256);
        assertNotNull(credential);
        rd = credential.getEntries(
            Util.createItemsRequest(entriesToRequest, null),
            entriesToRequest,
            null,  // sessionTranscript
            null); // readerSignature
        resultNamespaces = rd.getNamespaces();
        assertEquals(1, resultNamespaces.size());
        assertEquals("org.iso.18013-5.2019", resultNamespaces.iterator().next());
        entryNames = rd.getEntryNames("org.iso.18013-5.2019");
        assertEquals(2, entryNames.size());
        assertTrue(entryNames.contains("Accessible to all (0)"));
        assertTrue(entryNames.contains("Accessible to auth-with-10-sec-timeout (1)"));
        assertEquals(ResultData.STATUS_OK,
                rd.getStatus("org.iso.18013-5.2019", "Accessible to all (0)"));
        assertEquals(ResultData.STATUS_USER_AUTHENTICATION_FAILED,
                rd.getStatus("org.iso.18013-5.2019", "Accessible to auth-with-10-sec-timeout (1)"));
        assertEquals("foo0",
                Util.getStringEntry(rd, "org.iso.18013-5.2019", "Accessible to all (0)"));
        assertEquals(null,
                rd.getEntry("org.iso.18013-5.2019", "Accessible to auth-with-10-sec-timeout (1)"));
    }

}
