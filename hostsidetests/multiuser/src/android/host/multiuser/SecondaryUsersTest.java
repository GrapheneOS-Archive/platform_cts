/*
 * Copyright (C) 2019 The Android Open Source Project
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
 * limitations under the License
 */
package android.host.multiuser;

import static android.app.Flags.FLAG_FIX_USER_ID_USAGE_ON_CONTEXT_IMPL;
import static android.host.multiuser.BaseMultiUserTest.UserStartedState.RUNNING_LOCKED;
import static android.host.multiuser.BaseMultiUserTest.UserStartedState.RUNNING_UNLOCKED;
import static android.security.Flags.FLAG_LOCK_CE_STORAGE_WHEN_USER_NOT_RUNNING;

import static com.android.compatibility.common.util.SystemUtil.eventually;

import static com.google.common.truth.Truth.assertWithMessage;

import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.host.HostFlagsValueProvider;

import com.android.compatibility.common.util.CddTest;
import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.log.LogUtil.CLog;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;
import com.android.tradefed.util.RunUtil;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.TimeUnit;

/** Run: atest SecondaryUsersTest */
@RunWith(DeviceJUnit4ClassRunner.class)
public final class SecondaryUsersTest extends BaseMultiUserTest {

    // Extra time to give the system to switch into secondary user after boot complete.
    private static final long SECONDARY_USER_BOOT_COMPLETE_TIMEOUT_MS = 100_000;

    private static final long POLL_INTERVAL_MS = 1_000;
    private static final long WAIT_FOR_DEVICE_READY_INTERVAL_MS = 10_000;
    private static final long WAIT_FOR_BOOT_COMPLETE_INTERVAL_MINUTES = 2;

    @Rule
    public final CheckFlagsRule flags =
            HostFlagsValueProvider.createCheckFlagsRule(this::getDevice, this.getClass());

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        assumeSupportsSecondaryUser();
    }

    @CddTest(requirement="9.5/A-1-2")
    @Test
    public void testSwitchToSecondaryUserBeforeBootComplete() throws Exception {
        assumeIsAutomotive();

        CLog.d("Rebooting");
        getDevice().nonBlockingReboot();
        CLog.d("Waiting " + WAIT_FOR_BOOT_COMPLETE_INTERVAL_MINUTES + " minutes for boot complete");
        getDevice().waitForBootComplete(TimeUnit.MINUTES.toMillis(2));
        CLog.d("Boot completed; waiting until current user is a secondary user");

        int currentUser = -10000; // UserHandle.USER_NULL;
        boolean isUserSecondary = false;
        long ti = System.currentTimeMillis();

        // TODO(b/208518721): Verify if current user is secondary when the UI is ready for user
        // interaction. A possibility is to check if the CarLauncher is started in the
        // Activity Stack, but this becomes tricky in OEM implementation, where CarLauncher is
        // replaced with another launcher. Launcher can usually identify by
        // android.intent.category.HOME (type=home) and priority = -1000. But there is no clear way
        // to determine this via adb.
        // TODO(b/208518721): refactor logic below to use eventually()
        while (!isUserSecondary
                && System.currentTimeMillis() - ti < SECONDARY_USER_BOOT_COMPLETE_TIMEOUT_MS) {
            try {
                currentUser = getDevice().getCurrentUser();
                isUserSecondary = getDevice().isUserSecondary(currentUser);
                CLog.d("Current user: %d isSecondary: %b", currentUser, isUserSecondary);
                if (isUserSecondary) {
                    CLog.d("Saul Goodman!");
                    break;
                }
                CLog.v(
                        "Sleeping for %d ms as user %d is not a secondary user yet",
                        POLL_INTERVAL_MS, currentUser);
                RunUtil.getDefault().sleep(POLL_INTERVAL_MS);
            } catch (Exception e) {
                CLog.d(
                        "Device not available yet (%s); sleeping for %d ms",
                        e, WAIT_FOR_DEVICE_READY_INTERVAL_MS);
                RunUtil.getDefault().sleep(WAIT_FOR_DEVICE_READY_INTERVAL_MS);
            }
        }
        assertWithMessage("Current user (%s) is a secondary user after boot", currentUser)
                .that(isUserSecondary)
                .isTrue();
    }

    @Test
    @RequiresFlagsEnabled({
        FLAG_FIX_USER_ID_USAGE_ON_CONTEXT_IMPL,
        FLAG_LOCK_CE_STORAGE_WHEN_USER_NOT_RUNNING
    })
    public void testGetSharedPreferences_lockedUserThrows() throws Exception {
        testGetSharedPreferences_lockedUserThrows(/* reboot= */ false);
    }

    // TODO(b/495520051): inline into testGetSharedPreferences_lockedUserThrows() once bug is fixed
    private void testGetSharedPreferences_lockedUserThrows(boolean reboot) throws Exception {
        assumeSupportsSecondaryUser();
        assumeHasLockScreen();
        var device = getDevice();
        int userId = createUserWithPassword("4815162342");
        if (reboot) {
            device.reboot("To lock CE storage of user " + userId);
        }

        startUserRightAway(userId);

        // Make sure user is locked
        eventually(() -> assertUserStartedState(userId, "after start", RUNNING_LOCKED));

        DeviceTestRunOptions options =
                new DeviceTestRunOptions(TEST_APP_PKG_NAME)
                        .setDevice(getDevice())
                        .setApkFileName(TEST_APP_PKG_APK)
                        .setTestClassName(TEST_APP_PKG_NAME + ".UserOperationsTest")
                        .setTestMethodName("testGetSharedPreferences_lockedUserThrows")
                        .addInstrumentationArg("userId", String.valueOf(userId));

        installPackage(options);

        runDeviceTests(options);
    }

    @Test // TODO(b/495520051): remove this test once bug is fixed
    @RequiresFlagsEnabled(FLAG_FIX_USER_ID_USAGE_ON_CONTEXT_IMPL)
    @RequiresFlagsDisabled(FLAG_LOCK_CE_STORAGE_WHEN_USER_NOT_RUNNING)
    public void testGetSharedPreferences_lockedUserThrows_rebootToLock() throws Exception {
        testGetSharedPreferences_lockedUserThrows(/* reboot= */ true);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_LOCK_CE_STORAGE_WHEN_USER_NOT_RUNNING)
    public void testStartUser_withCredentials() throws Exception {
        assumeHasLockScreen();
        int userId = createUserWithPassword("4815162342");
        assertIsUserSecure(userId, true);

        startUserRightAway(userId);
        eventually(() -> assertUserStartedState(userId, "after start", RUNNING_LOCKED));

        // Unlock it...
        runShellCommand("locksettings verify --old 4815162342 --user %d", userId);
        eventually(() -> assertUserStartedState(userId, "after unlocking it", RUNNING_UNLOCKED));
    }

    // NOTE: startUser(userId, waitFlag=true) often hangs, so it's better to start without
    // waiting and use eventually() later
    private void startUserRightAway(int userId) throws DeviceNotAvailableException {
        getDevice().startUser(userId);
    }
}
