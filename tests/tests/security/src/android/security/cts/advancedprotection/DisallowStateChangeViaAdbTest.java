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

package android.security.cts.advancedprotection;

import static android.security.advancedprotection.AdvancedProtectionManager.FEATURE_ID_DISALLOW_STATE_CHANGE_VIA_ADB;

import static com.google.common.truth.Truth.assertThat;

import android.platform.test.annotations.RequiresFlagsEnabled;
import android.security.Flags;

import com.android.compatibility.common.util.SystemUtil;

/** CTS test for the FEATURE_ID_DISALLOW_STATE_CHANGE_VIA_ADB feature. */
@RequiresFlagsEnabled({Flags.FLAG_AAPM_ENTERPRISE_INTEGRATION})
public class DisallowStateChangeViaAdbTest extends BaseAdvancedProtectionFeatureTest {

    @Override
    protected int getFeatureId() {
        return FEATURE_ID_DISALLOW_STATE_CHANGE_VIA_ADB;
    }

    @Override
    protected String getFeatureName() {
        return "Disallow State Change Via ADB";
    }

    @Override
    protected boolean isSupportedOnDevice() {
        // Supported on all devices
        return true;
    }

    @Override
    protected void assertFeatureEnabled() {
        if (Flags.aapmApiV2()) {
            // Advanced Protection was enabled by default, so the state change should be blocked.
            setAdvancedProtectionViaAdb(false);
            assertThat(mManager.isAdvancedProtectionEnabled()).isTrue();
        }
    }

    @Override
    protected void assertFeatureDisabled() {
        if (Flags.aapmApiV2()) {
            // Advanced Protection was disabled by default, so the state change should be blocked.
            setAdvancedProtectionViaAdb(true);
            assertThat(mManager.isAdvancedProtectionEnabled()).isFalse();
        }
    }

    @Override
    protected void removeAdbProvisioning(int featureId) throws InterruptedException {
        if (Flags.aapmApiV2()) {
            // Directly deprovision the feature via API as the ADB remove provisioning command is
            // blocked.
            mManager.updateAdvancedProtectionFeaturesProvisioning(null, new int[] {featureId});
        }
        super.removeAdbProvisioning(featureId);
    }

    private String setAdvancedProtectionViaAdb(boolean enabled) {
        return SystemUtil.runShellCommand(
                "cmd advanced_protection set-protection-enabled " + enabled);
    }
}
