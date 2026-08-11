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

package android.provider.cts.people.hostsidetests;

import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.RunUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Host-side TradeFed controller for PeopleProvider CTS tests.
 *
 * <p>Orchestrates test execution by driving device applet setup, executing shell JobScheduler
 * commands, and triggering verification phases.
 */
@RunWith(DeviceJUnit4ClassRunner.class)
public class PeopleContract_QueryHostTest extends BaseHostJUnit4Test {

    private static final String APP_PKG = "android.provider.cts.people.app";
    private static final String APP_CLASS =
            "android.provider.cts.people.app.PeopleProviderDeviceHelperTest";
    private static final String TARGET_PKG = "com.android.providers.contacts";

    private void runDevicePhaseAndForceJob(String actionMethod, String verifyMethod)
            throws Exception {
        // 1. Run Action / Prep Phase on Device Applet
        runDeviceTests(APP_PKG, APP_CLASS, actionMethod);

        int currentUser = getDevice().getCurrentUser();
        int[] jobIds = new int[] {201, 202, 203, 204};

        // Deterministically poll until JobScheduler has registered at least one maintenance job
        waitForAnyJobScheduled(currentUser, TARGET_PKG, jobIds, 5000);

        // 2. Force JobScheduler Execution on Host via ADB for all maintenance Job IDs (201, 202,
        // 203, 204)
        for (int jobId : jobIds) {
            getDevice()
                    .executeShellCommand(
                            String.format(
                                    "cmd jobscheduler run -u %d -f %s %d",
                                    currentUser, TARGET_PKG, jobId));
        }

        // Sleep to ensure DB transaction finishes
        RunUtil.getDefault().sleep(4000);

        // 3. Run Verification Phase on Device Applet
        runDeviceTests(APP_PKG, APP_CLASS, verifyMethod);
    }

    private void waitForAnyJobScheduled(int userId, String pkg, int[] jobIds, long timeoutMs)
            throws Exception {
        long startTime = System.currentTimeMillis();
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            for (int jobId : jobIds) {
                String output =
                        getDevice()
                                .executeShellCommand(
                                        String.format(
                                                "cmd jobscheduler get-job-state -u %d %s %d",
                                                userId, pkg, jobId));
                if (output != null && !output.contains("Could not find job")) {
                    return;
                }
            }
            RunUtil.getDefault().sleep(100);
        }
    }

    @Test
    public void testQuery_lookupKey() throws Exception {
        runDevicePhaseAndForceJob("actionPrep_lookupKey", "assertVerify_lookupKey");
    }

    @Test
    public void testQuery_phone() throws Exception {
        runDevicePhaseAndForceJob("actionPrep_phone", "assertVerify_phone");
    }

    @Test
    public void testQuery_email() throws Exception {
        runDevicePhaseAndForceJob("actionPrep_email", "assertVerify_email");
    }

    @Test
    public void testQuery_groupLookupKey() throws Exception {
        runDevicePhaseAndForceJob("actionPrep_groupLookupKey", "assertVerify_groupLookupKey");
    }

    @Test
    public void testQuery_multipleValidQueries() throws Exception {
        runDevicePhaseAndForceJob(
                "actionPrep_multipleValidQueries", "assertVerify_multipleValidQueries");
    }

    @Test
    public void testRequestRefresh_refreshesRegisteredDirectories() throws Exception {
        // Killing CP2 to ensure the requestRefresh call is not rate-limited. This may be updated
        // to use a device config override of the rate-limiting threshold later.
        getDevice().executeShellCommand("am force-stop com.android.providers.contacts");
        runDevicePhaseAndForceJob("actionPrep_requestRefresh", "assertVerify_requestRefresh");
    }
}
