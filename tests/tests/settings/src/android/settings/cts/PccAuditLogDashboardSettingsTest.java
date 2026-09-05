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

package android.settings.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeNotNull;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.packages.ComponentReference;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * CTS tests for Private Compute Core (PCC) Audit Log Dashboard Settings intents and activity resolution.
 */
@RunWith(AndroidJUnit4.class)
public class PccAuditLogDashboardSettingsTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String ACTION_PCC_AUDIT_LOG_DASHBOARD =
            Settings.ACTION_PRIVATE_COMPUTE_CORE_AUDIT_LOG_DASHBOARD;
    private static final String SETTINGS_PACKAGE = "com.android.settings";
    private static final ComponentName EXPECTED_PCC_DASHBOARD_ACTIVITY = new ComponentName(
            SETTINGS_PACKAGE, "com.android.settings.Settings$PccDashboardActivity");

    private boolean mIsAuto = SettingsTestUtils.isAutomotive();
    private boolean mIsWatch = SettingsTestUtils.isWatch();
    private boolean mIsTv = SettingsTestUtils.isTelevision();

    private Context mContext;
    private PackageManager mPackageManager;

    @Before
    public void setUp() {
        assumeFalse("Skipping test: not supported on Automotive", mIsAuto);
        assumeFalse("Skipping test: not supported on Wear", mIsWatch);
        assumeFalse("Skipping test: not supported on TV", mIsTv);

        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        mPackageManager = mContext.getPackageManager();
        TestApis.packages().find(SETTINGS_PACKAGE).forceStop();
    }

    @After
    public void tearDown() {
        if (mIsAuto || mIsWatch || mIsTv) {
            return;
        }
        TestApis.packages().find(SETTINGS_PACKAGE).forceStop();
    }

    @Test
    @RequiresFlagsEnabled(com.android.settings.flags.Flags.FLAG_PRIVACY_DASHBOARD_PCC_AUDIT_LOGS_ENABLED)
    public void testPccAuditLogDashboardIntentResolvesToSettings() {
        final Intent intent = new Intent(ACTION_PCC_AUDIT_LOG_DASHBOARD);
        final ResolveInfo resolveInfo = mPackageManager.resolveActivity(
                intent, PackageManager.MATCH_DEFAULT_ONLY);

        assertNotNull("Intent " + ACTION_PCC_AUDIT_LOG_DASHBOARD
                + " should resolve to an activity", resolveInfo);
        assertNotNull(resolveInfo.activityInfo);
        assertEquals("Resolved activity should belong to Settings package",
                SETTINGS_PACKAGE, resolveInfo.activityInfo.packageName);
        assertTrue("Resolved activity should be exported",
                resolveInfo.activityInfo.exported);
    }

    @Test
    @RequiresFlagsEnabled(com.android.settings.flags.Flags.FLAG_PRIVACY_DASHBOARD_PCC_AUDIT_LOGS_ENABLED)
    public void testLaunchPccAuditLogDashboardIntent() {
        final Intent intent = new Intent(ACTION_PCC_AUDIT_LOG_DASHBOARD)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        final ResolveInfo resolveInfo = mPackageManager.resolveActivity(
                intent, PackageManager.MATCH_DEFAULT_ONLY);
        assumeNotNull("Skipping launch test: activity not resolved", resolveInfo);

        TestApis.activities().startActivity(intent);

        assertEquals("The foreground activity should be PccDashboardActivity",
                new ComponentReference(EXPECTED_PCC_DASHBOARD_ACTIVITY),
                TestApis.activities().foregroundActivity());
    }
}
