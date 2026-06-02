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

import static android.os.UserManager.DISALLOW_DEBUGGING_FEATURES;
import static android.security.advancedprotection.AdvancedProtectionManager.FEATURE_ID_DISALLOW_DEBUGGING_FEATURES;

import static com.google.common.truth.Truth.assertThat;

import android.os.UserManager;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.security.Flags;

import org.junit.Before;

@RequiresFlagsEnabled(Flags.FLAG_AAPM_FEATURE_DISABLE_DEBUGGING_FEATURES)
public class DisallowDebuggingFeaturesTest extends BaseAdvancedProtectionFeatureTest {
    private UserManager mUserManager;

    @Override
    @Before
    public void setup() {
        super.setup();
        mUserManager = mInstrumentation.getContext().getSystemService(UserManager.class);
    }

    @Override
    protected int getFeatureId() {
        return FEATURE_ID_DISALLOW_DEBUGGING_FEATURES;
    }

    @Override
    protected String getFeatureName() {
        return "Disallow Debugging Features";
    }

    @Override
    protected boolean isSupportedOnDevice() {
        // This feature is supported on all devices.
        return true;
    }

    @Override
    protected void assertFeatureEnabled() {
        assertThat(mUserManager.hasUserRestriction(DISALLOW_DEBUGGING_FEATURES)).isTrue();
    }

    @Override
    protected void assertFeatureDisabled() {
        assertThat(mUserManager.hasUserRestriction(DISALLOW_DEBUGGING_FEATURES)).isFalse();
    }
}
