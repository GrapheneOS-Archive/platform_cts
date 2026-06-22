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
package android.devicepolicy.cts;

import static com.google.common.truth.Truth.assertThat;

import android.security.AttestedKeyPair;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.android.bedstead.remotedpc.RemotePolicyManager;

import javax.security.auth.x500.X500Principal;

/**
 * An {@link AutoCloseable} wrapper for a key pair generated during tests.
 *
 * <p>This class automatically generates a key pair using {@link
 * DevicePolicyManager#generateKeyPair} on construction, and ensures that the generated key is
 * removed using {@link DevicePolicyManager#removeKeyPair} when {@link #close()} is called.
 *
 * <p>Typically used in try-with-resources blocks to guarantee that keystore state is cleaned up
 * after a test, preventing key leakage and test pollution even if the test fails.
 */
public final class AutoRemovableKey implements AutoCloseable {
    private static final String RSA = "RSA";

    private final String mAlias;
    private final int mScope;
    private final AttestedKeyPair mKeyPair;
    private final RemotePolicyManager mDpc;

    public AutoRemovableKey(
            RemotePolicyManager dpc,
            String algorithm,
            String alias,
            int scope,
            X500Principal subject)
            throws Exception {
        this.mDpc = dpc;
        this.mAlias = alias;
        this.mScope = scope;
        KeyGenParameterSpec.Builder builder =
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256);
        if (subject != null) {
            builder.setCertificateSubject(subject);
        }
        if (RSA.equals(algorithm)) {
            builder.setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .setKeySize(2048);
        }
        this.mKeyPair =
                mDpc.devicePolicyManager().generateKeyPair(algorithm, builder.build(), 0, scope);
        assertThat(this.mKeyPair).isNotNull();
    }

    public AutoRemovableKey(RemotePolicyManager dpc, String algorithm, String alias, int scope)
            throws Exception {
        this(dpc, algorithm, alias, scope, null);
    }

    public AttestedKeyPair getKeyPair() {
        return mKeyPair;
    }

    public String getAlias() {
        return mAlias;
    }

    @Override
    public void close() throws Exception {
        mDpc.devicePolicyManager().removeKeyPair(mAlias, mScope);
    }
}
