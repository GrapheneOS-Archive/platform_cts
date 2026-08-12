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

package android.keystore.cts.util;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;
import androidx.test.platform.app.InstrumentationRegistry;
import com.android.compatibility.common.util.SystemUtil;
import org.junit.rules.ExternalResource;

/**
 * JUnit Rule to skip network consent check for attestation.
 */
public class SkipNetworkConsentRule extends ExternalResource {
    private static final String PROPERTY = "remote_provisioning.skip_network_consent_check";
    private String mOriginalValue;

    @Override
    protected void before() throws Throwable {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        PackageManager pm = context.getPackageManager();
        if (pm.hasSystemFeature("cn.google.services") && TestUtils.isGsiImage()) {
            mOriginalValue = SystemUtil.runShellCommand("getprop " + PROPERTY).trim();
            if (!"true".equals(mOriginalValue)) {
                SystemUtil.runShellCommand("setprop " + PROPERTY + " true");
            }
        }
    }

    @Override
    protected void after() {
        if (mOriginalValue != null && !"true".equals(mOriginalValue)) {
            SystemUtil.runShellCommand(
                    "setprop "
                            + PROPERTY
                            + " "
                            + (mOriginalValue.isEmpty() ? "false" : mOriginalValue));
        }
    }
}
