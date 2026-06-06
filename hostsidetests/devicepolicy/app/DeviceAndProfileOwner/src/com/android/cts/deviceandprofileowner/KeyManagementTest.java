/*
 * Copyright (C) 2014 The Android Open Source Project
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
package com.android.cts.deviceandprofileowner;



import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static java.util.Collections.singleton;

import android.content.ComponentName;
import android.os.Process;
import android.security.KeyChain;
import android.security.KeyChainException;
import android.security.keystore.KeyProperties;

import androidx.test.uiautomator.UiDevice;

import com.android.compatibility.common.util.FakeKeys.FAKE_RSA_1;

import java.io.ByteArrayInputStream;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Map;
import java.util.Set;

public class KeyManagementTest extends BaseDeviceAdminTest {
    private static final long KEYCHAIN_TIMEOUT_MINS = 6;

    private static final String TEST_ALIAS = "KeyManagementTest-keypair";

    private static final String SHARED_UID_APP1_PKG = "com.android.cts.testapps.shareduidapp1";
    private static final String SHARED_UID_APP2_PKG = "com.android.cts.testapps.shareduidapp2";

    private PrivateKey mFakePrivKey;
    private Certificate mFakeCert;

    private static class SupportedKeyAlgorithm {
        public final String keyAlgorithm;
        public final String signatureAlgorithm;
        public final String[] signaturePaddingSchemes;

        public SupportedKeyAlgorithm(
                String keyAlgorithm, String signatureAlgorithm,
                String[] signaturePaddingSchemes) {
            this.keyAlgorithm = keyAlgorithm;
            this.signatureAlgorithm = signatureAlgorithm;
            this.signaturePaddingSchemes = signaturePaddingSchemes;
        }
    }

    private final SupportedKeyAlgorithm[] SUPPORTED_KEY_ALGORITHMS = new SupportedKeyAlgorithm[] {
        new SupportedKeyAlgorithm(KeyProperties.KEY_ALGORITHM_RSA, "SHA256withRSA",
                new String[] {KeyProperties.SIGNATURE_PADDING_RSA_PSS,
                    KeyProperties.SIGNATURE_PADDING_RSA_PKCS1}),
        new SupportedKeyAlgorithm(KeyProperties.KEY_ALGORITHM_EC, "SHA256withECDSA", null)
    };

    private KeyManagementActivity mActivity;

    @Override
    public void setUp() throws Exception {
        super.setUp();

        mFakePrivKey = getPrivateKey(FAKE_RSA_1.privateKey, "RSA");
        mFakeCert = getCertificate(FAKE_RSA_1.caCertificate);

        final UiDevice device = UiDevice.getInstance(getInstrumentation());
        mActivity = launchActivity(getInstrumentation().getTargetContext().getPackageName(),
                KeyManagementActivity.class, null);
        device.waitForIdle();
    }

    @Override
    public void tearDown() throws Exception {
        mActivity.finish();
        mDevicePolicyManager.removeKeyPair(getWho(), TEST_ALIAS);
        super.tearDown();
    }

    // TODO(b/204544463): Remove when installKeyPair_withAutomatedAccess_aliasIsGranted is enabled
    public void testCanInstallWithAutomaticAccess() throws Exception {
        final String grant = "com.android.test.autogrant-key-1";

        // Install keypair.
        assertThat(
                mDevicePolicyManager.installKeyPair(
                        getWho(), mFakePrivKey, new Certificate[] {mFakeCert}, grant, true))
                .isTrue();
        try {
            // Verify the requested key was actually granted.
            assertGranted(grant, true);

            // Verify the granted key is actually obtainable in PrivateKey form.
            assertThat(KeyChain.getPrivateKey(mActivity, grant).getAlgorithm()).isEqualTo("RSA");
        } finally {
            // Delete the keypair.
            assertThat(mDevicePolicyManager.removeKeyPair(getWho(), grant)).isTrue();
        }
        // Verify it's actually gone.
        assertGranted(grant, false);
    }




    public void testGetKeyPairGrants_SharedUid() throws Exception {
        mDevicePolicyManager.installKeyPair(getWho(), mFakePrivKey, new Certificate[]{mFakeCert},
                TEST_ALIAS, /* requestAccess= */ false);
        mDevicePolicyManager.grantKeyPairToApp(getWho(), TEST_ALIAS, SHARED_UID_APP1_PKG);
        final int sharedUid = mContext.getPackageManager()
                .getApplicationInfo(SHARED_UID_APP1_PKG, 0).uid;

        assertThat(mDevicePolicyManager.getKeyPairGrants(TEST_ALIAS))
                .isEqualTo(Map.of(sharedUid, Set.of(SHARED_UID_APP1_PKG, SHARED_UID_APP2_PKG)));
    }

    public void testGetKeyPairGrants_DifferentUids() throws Exception {
        mDevicePolicyManager.installKeyPair(getWho(), mFakePrivKey, new Certificate[]{mFakeCert},
                TEST_ALIAS, /* requestAccess= */ true);
        mDevicePolicyManager.grantKeyPairToApp(getWho(), TEST_ALIAS, SHARED_UID_APP1_PKG);
        final int sharedUid = mContext.getPackageManager()
                .getApplicationInfo(SHARED_UID_APP1_PKG, 0).uid;

        assertThat(mDevicePolicyManager.getKeyPairGrants(TEST_ALIAS)).isEqualTo(Map.of(
                Process.myUid(), singleton(getWho().getPackageName()),
                sharedUid, Set.of(SHARED_UID_APP1_PKG, SHARED_UID_APP2_PKG)));
    }

    private void assertGranted(String alias, boolean expected)
            throws InterruptedException, KeyChainException {
        boolean granted = (KeyChain.getPrivateKey(mActivity, alias) != null);
        assertWithMessage("Grant for alias: \"" + alias + "\"").that(granted).isEqualTo(expected);
    }

    private static PrivateKey getPrivateKey(final byte[] key, String type)
            throws NoSuchAlgorithmException, InvalidKeySpecException {
        return KeyFactory.getInstance(type).generatePrivate(
                new PKCS8EncodedKeySpec(key));
    }

    private static Certificate getCertificate(byte[] cert) throws CertificateException {
        return CertificateFactory.getInstance("X.509").generateCertificate(
                new ByteArrayInputStream(cert));
    }







    private ComponentName getWho() {
        return ADMIN_RECEIVER_COMPONENT;
    }


}
