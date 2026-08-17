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

package android.jobscheduler.cts;

import static android.jobscheduler.cts.JobThrottlingTest.setScreenState;
import static android.jobscheduler.cts.JobThrottlingTest.setTestPackageStandbyBucket;
import static android.jobscheduler.cts.TestAppInterface.TEST_APP_PACKAGE;

import static com.android.compatibility.common.util.SystemUtil.runShellCommand;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.job.JobInfo;
import android.content.Context;
import android.jobscheduler.cts.jobtestapp.TestJobSchedulerReceiver;
import android.os.SystemClock;
import android.os.allowlist.AllowlistManager;
import android.permission.flags.Flags;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.DeviceConfig;

import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.UiDevice;

import com.android.compatibility.common.util.DeviceConfigStateHelper;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * CTS tests for verifying registered app store jobs and standby bucket exemption based on the
 * {@code is_restricted} allowlist metadata.
 */
@RunWith(AndroidJUnit4.class)
@LargeTest
@AppModeFull
@RequiresFlagsEnabled({Flags.FLAG_REGISTERED_APP_STORE, Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED})
public class RegisteredAppStoreJobTest {
    private static final String TAG = RegisteredAppStoreJobTest.class.getSimpleName();

    private static final String ALLOWLIST_DEVELOPER_NAME = "CTS_Developer";
    private static final String ALLOWLIST_STORE_URL = "https://example.com/store";
    private static final String PLACEHOLDER_PACKAGE_NAME = "com.example.placeholder.store";

    private static final long DEFAULT_WAIT_TIMEOUT_MS = TimeUnit.SECONDS.toMillis(5);
    private static final long WAIT_FOR_NO_RUN_TIMEOUT_MS = TimeUnit.SECONDS.toMillis(2);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private final DeviceConfigStateHelper mDeviceConfigStateHelper =
            new DeviceConfigStateHelper(DeviceConfig.NAMESPACE_JOB_SCHEDULER);

    private Context mContext;
    private UiDevice mUiDevice;
    private int mTestJobId;
    private TestAppInterface mTestAppInterface;

    @BeforeClass
    public static void setUpClass() throws Exception {
        runShellCommand(
                "cmd allowlist clear-shell-allowlist "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE);
        // Ensure allowlist state changes are propagated and fetched synchronously to avoid flakes
        // on slow devices.
        runShellCommand("pm wait-for-handler --timeout 2000");
        runShellCommand("pm list registered-app-stores --force-fetch");
        ensurePlaceholderAllowlistEntry();
    }

    @AfterClass
    public static void tearDownClass() throws Exception {
        removeAllowlistPackage(PLACEHOLDER_PACKAGE_NAME);
        runShellCommand(
                "cmd allowlist clear-shell-allowlist "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE);
        runShellCommand("pm wait-for-handler --timeout 2000");
        runShellCommand("pm list registered-app-stores --force-fetch");
    }

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mUiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        mTestJobId = (int) (SystemClock.uptimeMillis() / 1000);
        mTestAppInterface = new TestAppInterface(mContext, mTestJobId);

        setScreenState(mUiDevice, false);
        // Ensure the test package UID is idle so JobStatus does not treat it as active (uidActive).
        mUiDevice.executeShellCommand("am make-uid-idle --user current " + TEST_APP_PACKAGE);
        // Disable QuotaController daily parole in RESTRICTED bucket
        // (qc_max_session_count_restricted=0)
        // and session coalescing so jobs in RESTRICTED bucket are strictly throttled.
        mDeviceConfigStateHelper.set("qc_max_session_count_restricted", "0");
        mDeviceConfigStateHelper.set("qc_timing_session_coalescing_duration_ms", "0");
        // Disable batching and flexibility constraints to ensure deterministic job execution.
        mDeviceConfigStateHelper.set("min_ready_non_active_jobs_count", "0");
        mDeviceConfigStateHelper.set("conn_transport_batch_threshold", "");
        mDeviceConfigStateHelper.set("fc_applied_constraints", "0");
    }

    @After
    public void tearDown() throws Exception {
        removeAllowlistPackage(TEST_APP_PACKAGE);
        mTestAppInterface.cleanup();
        setTestPackageStandbyBucket(mUiDevice, JobThrottlingTest.Bucket.ACTIVE);
        mDeviceConfigStateHelper.restoreOriginalValues();
        mUiDevice.executeShellCommand("am make-uid-idle --user current " + TEST_APP_PACKAGE);
    }

    private static void ensurePlaceholderAllowlistEntry() {
        String devNameKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME;
        String devUrlKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL;
        runShellCommand(
                "cmd allowlist add-packages-with-metadata "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + PLACEHOLDER_PACKAGE_NAME
                        + " "
                        + devNameKey
                        + ":string:PlaceholderDev\\;"
                        + devUrlKey
                        + ":string:https://placeholder.example.com");
        runShellCommand("pm wait-for-handler --timeout 2000");
        runShellCommand("pm list registered-app-stores --force-fetch");
    }

    private void allowlistPackageWithMetadata(String packageName, boolean isRestricted) {
        String devNameKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME;
        String devUrlKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL;
        String isRestrictedKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_IS_RESTRICTED;
        String cmd =
                "cmd allowlist add-packages-with-metadata "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + packageName
                        + " "
                        + devNameKey
                        + ":string:"
                        + ALLOWLIST_DEVELOPER_NAME
                        + "\\;"
                        + devUrlKey
                        + ":string:"
                        + ALLOWLIST_STORE_URL
                        + "\\;"
                        + isRestrictedKey
                        + ":boolean:"
                        + isRestricted;
        runShellCommand(cmd);
        runShellCommand("pm wait-for-handler --timeout 2000");
        runShellCommand("pm list registered-app-stores --force-fetch");
    }

    private static void removeAllowlistPackage(String packageName) {
        String cmd =
                "cmd allowlist remove-package "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + packageName;
        runShellCommand(cmd);
        runShellCommand("pm wait-for-handler --timeout 2000");
        runShellCommand("pm list registered-app-stores --force-fetch");
    }

    @Test
    public void testAppUpdatesJob_compliantStore_exemptFromStandby() throws Exception {
        allowlistPackageWithMetadata(TEST_APP_PACKAGE, /* isRestricted= */ false);
        setTestPackageStandbyBucket(mUiDevice, JobThrottlingTest.Bucket.RESTRICTED);

        mTestAppInterface.scheduleJob(
                Collections.emptyMap(),
                Map.of(TestJobSchedulerReceiver.EXTRA_CATEGORY, JobInfo.CATEGORY_APP_UPDATES));
        mTestAppInterface.runSatisfiedJob();

        assertTrue(
                "Job with CATEGORY_APP_UPDATES did not start for compliant registered app store",
                mTestAppInterface.awaitJobStart(DEFAULT_WAIT_TIMEOUT_MS));
    }

    @Test
    public void testAppUpdatesJob_restrictedStore_throttledByStandby() throws Exception {
        allowlistPackageWithMetadata(TEST_APP_PACKAGE, /* isRestricted= */ true);
        setTestPackageStandbyBucket(mUiDevice, JobThrottlingTest.Bucket.RESTRICTED);
        mUiDevice.executeShellCommand("am make-uid-idle --user current " + TEST_APP_PACKAGE);

        mTestAppInterface.scheduleJob(
                Collections.emptyMap(),
                Map.of(TestJobSchedulerReceiver.EXTRA_CATEGORY, JobInfo.CATEGORY_APP_UPDATES));
        mTestAppInterface.runSatisfiedJob();

        assertFalse(
                "Job with CATEGORY_APP_UPDATES started for restricted registered app store",
                mTestAppInterface.awaitJobStart(WAIT_FOR_NO_RUN_TIMEOUT_MS));
    }

    @Test
    public void testNormalJob_compliantStore_throttledByStandby() throws Exception {
        allowlistPackageWithMetadata(TEST_APP_PACKAGE, /* isRestricted= */ false);
        setTestPackageStandbyBucket(mUiDevice, JobThrottlingTest.Bucket.RESTRICTED);
        mUiDevice.executeShellCommand("am make-uid-idle --user current " + TEST_APP_PACKAGE);

        mTestAppInterface.scheduleJob(Collections.emptyMap(), Collections.emptyMap());
        mTestAppInterface.runSatisfiedJob();

        assertFalse(
                "Normal job started for app in RESTRICTED bucket",
                mTestAppInterface.awaitJobStart(WAIT_FOR_NO_RUN_TIMEOUT_MS));
    }

    @Test
    public void testAppUpdatesJob_unallowlistedStore_throttledByStandby() throws Exception {
        removeAllowlistPackage(TEST_APP_PACKAGE);
        setTestPackageStandbyBucket(mUiDevice, JobThrottlingTest.Bucket.RESTRICTED);
        mUiDevice.executeShellCommand("am make-uid-idle --user current " + TEST_APP_PACKAGE);

        mTestAppInterface.scheduleJob(
                Collections.emptyMap(),
                Map.of(TestJobSchedulerReceiver.EXTRA_CATEGORY, JobInfo.CATEGORY_APP_UPDATES));
        mTestAppInterface.runSatisfiedJob();

        assertFalse(
                "Job started for unallowlisted package in RESTRICTED bucket",
                mTestAppInterface.awaitJobStart(WAIT_FOR_NO_RUN_TIMEOUT_MS));
    }

    @Test
    public void testAppUpdatesJob_isRestrictedChanged_updatesExemption() throws Exception {
        // Start as restricted
        allowlistPackageWithMetadata(TEST_APP_PACKAGE, /* isRestricted= */ true);
        setTestPackageStandbyBucket(mUiDevice, JobThrottlingTest.Bucket.RESTRICTED);
        mUiDevice.executeShellCommand("am make-uid-idle --user current " + TEST_APP_PACKAGE);

        mTestAppInterface.scheduleJob(
                Collections.emptyMap(),
                Map.of(TestJobSchedulerReceiver.EXTRA_CATEGORY, JobInfo.CATEGORY_APP_UPDATES));
        mTestAppInterface.runSatisfiedJob();

        assertFalse(
                "Job started while store was restricted",
                mTestAppInterface.awaitJobStart(WAIT_FOR_NO_RUN_TIMEOUT_MS));

        // Update allowlist metadata to non-restricted (compliant)
        allowlistPackageWithMetadata(TEST_APP_PACKAGE, /* isRestricted= */ false);
        mTestAppInterface.runSatisfiedJob();

        assertTrue(
                "Job did not start after store became compliant",
                mTestAppInterface.awaitJobStart(DEFAULT_WAIT_TIMEOUT_MS));
    }
}
