/*
 * Copyright (C) 2016 The Android Open Source Project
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

import static com.android.tradefed.device.UserInfo.FLAG_GUEST;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeTrue;

import com.android.ddmlib.Log;
import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.log.LogUtil.CLog;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.RunUtil;

import com.google.errorprone.annotations.FormatMethod;
import com.google.errorprone.annotations.FormatString;

import org.junit.After;
import org.junit.AssumptionViolatedException;
import org.junit.Before;
import org.junit.Rule;
import org.junit.rules.TestName;
import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

/**
 * Base class for multi user tests.
 */
// Must be public because of @Rule
public abstract class BaseMultiUserTest extends BaseHostJUnit4Test {

    /**
     * Feature flag for automotive devices
     * https://source.android.com/compatibility/android-cdd#2_5_automotive_requirements
     */
    private static final String FEATURE_AUTOMOTIVE = "feature:android.hardware.type.automotive";

    private static final String FEATURE_SECURE_LOCK_SCREEN =
            "feature:android.software.secure_lock_screen";

    protected static final String TEST_APP_PKG_NAME = "com.android.cts.multiuser";
    protected static final String TEST_APP_PKG_APK = "CtsMultiuserApp.apk";

    protected static final long LOGCAT_POLL_INTERVAL_MS = 1000; // 1 second
    protected static final long USER_REMOVAL_COMPLETE_TIMEOUT_MS = 8 * 60 * 1000; // 8 minutes
    protected static final long USER_SERVICE_TIMEOUT_MS = 5 * 60 * 1000; // 5 minutes

    protected static final String USER_TYPE_FULL_SECONDARY = "android.os.usertype.full.SECONDARY";
    protected static final String USER_TYPE_FULL_GUEST = "android.os.usertype.full.GUEST";
    protected static final String USER_TYPE_FULL_RESTRICTED = "android.os.usertype.full.RESTRICTED";

    /** Whether multi-user is supported. */
    protected int mInitialUserId;
    protected int mPrimaryUserId;

    /** Users we shouldn't delete in the tests. */
    private ArrayList<Integer> mFixedUsers;

    @Rule
    public final TestName mTestNameRule = new TestName();

    protected void waitForUserService() throws Exception {
        long startTime = System.currentTimeMillis();
        String output = null;
        while (System.currentTimeMillis() - startTime < USER_SERVICE_TIMEOUT_MS) {
            output = getDevice().executeShellCommand("cmd user list");
            if (output != null && output.toLowerCase().contains("users:")) {
                return;
            }
            long elapsed = System.currentTimeMillis() - startTime;
            CLog.i("Waiting for user service... (elapsed: %d s)", elapsed / 1000);
            RunUtil.getDefault().sleep(2000);
        }
        assertWithMessage("User service not ready after " + USER_SERVICE_TIMEOUT_MS
                + "ms. Last output: " + output).fail();
    }

    protected void reboot() throws Exception {
        getDevice().reboot();
        waitForUserService();
    }

    @Before
    public void setUp() throws Exception {
        waitForUserService();
        mInitialUserId = getDevice().getCurrentUser();
        mPrimaryUserId = getDevice().getPrimaryUserId();

        // Test should not modify / remove any of the existing users.
        mFixedUsers = getDevice().listUsers();
        CLog.d(
                "setup() for %s.%s: initialUserId=%d, primaryUserId=%d, initialUsers=%s",
                getClass().getSimpleName(),
                getTestName(),
                mInitialUserId,
                mPrimaryUserId,
                mFixedUsers);
    }

    @After
    public void tearDown() throws Exception {
        int currentUserId = getDevice().getCurrentUser();
        if (currentUserId != mInitialUserId) {
            CLog.w("User changed during test (to %d). Switching back to %d", currentUserId,
                    mInitialUserId);
            getDevice().switchUser(mInitialUserId);
        }
        // Remove the users created during this test.
        removeTestUsers();
    }

    protected final String getTestName() {
        return mTestNameRule.getMethodName();
    }

    protected final void assumeNotRoot() throws DeviceNotAvailableException {
        if (!getDevice().isAdbRoot()) return;

        String message = "Cannot test " + getTestName() + " on rooted devices";
        CLog.logAndDisplay(Log.LogLevel.WARN, message);
        throw new AssumptionViolatedException(message);
    }

    private void assumeCanCreateUserOfType(String userType) throws DeviceNotAvailableException {
        assumeTrue("Device does not support users of type " + userType,
                getDevice().getMaxNumberOfUsersSupported(userType) > 0);
    }

    protected final void assumeSupportsSecondaryUser() throws DeviceNotAvailableException {
        assumeCanCreateUserOfType(USER_TYPE_FULL_SECONDARY);
    }

    protected final void assumeSupportsGuest() throws DeviceNotAvailableException {
        assumeCanCreateUserOfType(USER_TYPE_FULL_GUEST);
    }

    protected final void assumeSupportsRestrictedUser() throws DeviceNotAvailableException {
        assumeCanCreateUserOfType(USER_TYPE_FULL_RESTRICTED);
    }

    protected final int createRestrictedProfile(int userId)
            throws DeviceNotAvailableException, IllegalStateException {
        String output =
                runShellCommand(
                        "pm create-user --profileOf %d --restricted TestUser_%d",
                        userId, System.currentTimeMillis());

        if (output.startsWith("Success")) {
            try {
                return Integer.parseInt(output.substring(output.lastIndexOf(" ")).trim());
            } catch (NumberFormatException e) {
                CLog.e("Failed to parse result: %s", output);
            }
        } else {
            CLog.e("Failed to create restricted profile: %s", output);
        }
        throw new IllegalStateException();
    }

    protected final int createGuestUser() throws Exception {
        return getDevice().createUser(
                "TestUser_" + System.currentTimeMillis() /* name */,
                true /* guest */,
                false /* ephemeral */);
    }

    protected final int createUserWithPassword(String password) throws DeviceNotAvailableException {
        int userId = getDevice().createUser("TestUser_" + System.currentTimeMillis());
        runShellCommand("locksettings set-password --user %d %s", userId, password);
        return userId;
    }

    protected final UserStartedState getStartedUserState(int userId)
            throws DeviceNotAvailableException {
        String state = runShellCommand("am get-started-user-state %d", userId);
        return state.equals("User is not started: " + userId)
                ? UserStartedState.NOT_STARTED
                : UserStartedState.valueOf(state);
    }

    protected final int getGuestUser() throws Exception {
        for (int userId : getDevice().listUsers()) {
            if ((getDevice().getUserFlags(userId) & FLAG_GUEST) != 0) {
                return userId;
            }
        }
        return -1;
    }

    protected final void assumeGuestDoesNotExist() throws Exception {
        assumeTrue("Device already has a guest user", getGuestUser() == -1);
    }

    protected final void assumeIsAutomotive() throws Exception {
        assumeHasFeature(FEATURE_AUTOMOTIVE);
    }

    protected final void assumeHasLockScreen() throws Exception {
        assumeHasFeature(FEATURE_SECURE_LOCK_SCREEN);
    }

    protected final void assumeHasFeature(String feature) throws Exception {
        assumeTrue("Device does not have " + feature, getDevice().hasFeature(feature));
    }

    protected final void assertSwitchToUser(int toUserId) throws Exception {
        final boolean switchResult = getDevice().switchUser(toUserId);
        assertWithMessage("Switched to user %s", toUserId).that(switchResult).isTrue();
        assertCurrentUser("after switch", toUserId);
    }

    protected final void assertUserNotPresent(int userId) throws Exception {
        assertWithMessage("User ID %s should not be present", userId)
                .that(getDevice().listUsers()).doesNotContain(userId);
    }

    protected final void assertUserPresent(int userId) throws Exception {
        assertWithMessage("User ID %s should be present", userId)
                .that(getDevice().listUsers()).contains(userId);
    }

    protected final void assertCurrentUser(String when, int userId)
            throws DeviceNotAvailableException {
        assertWithMessage("current user %s", when)
                .that(getDevice().getCurrentUser())
                .isEqualTo(userId);
    }

    protected final void assertUserStartedState(
            int userId, String when, UserStartedState expectedState)
            throws DeviceNotAvailableException {
        assertWithMessage("started state of user %s %s", userId, when)
                .that(getStartedUserState(userId))
                .isEqualTo(expectedState);
    }

    protected final void assertIsUserSecure(int userId, boolean expected)
            throws DeviceNotAvailableException {
        String actual = runShellCommand("locksettings is-user-secure --user %d", userId);
        assertWithMessage("locksettings is-user-secure --user %s", userId)
                .that(actual)
                .isEqualTo(Boolean.toString(expected));
    }

    @FormatMethod
    protected final String runShellCommand(@FormatString String fmt, @Nullable Object... args)
            throws DeviceNotAvailableException {
        String cmd = String.format(fmt, args);
        CLog.d("runShellCommand(%s): ", cmd);
        String result = getDevice().executeShellCommand(cmd);
        CLog.d("result: %s", result);
        return result.trim();
    }

    /*
     * Waits for userId to removed or at removing state. Returns true if user is removed or at
     * removing state. False if user is not removed by USER_SWITCH_COMPLETE_TIMEOUT_MS.
     */
    protected boolean waitForUserRemove(int userId)
            throws DeviceNotAvailableException, InterruptedException {
        // Example output from dumpsys when user is flagged for removal:
        // UserInfo{11:Driver:154} serialNo=50 <removing> <partial>
        final String userSerialPatter = "(.*\\{)(\\d+)(.*\\})(.*=)(\\d+)(.*)";
        final Pattern pattern = Pattern.compile(userSerialPatter);
        long ti = System.currentTimeMillis();
        while (System.currentTimeMillis() - ti < USER_REMOVAL_COMPLETE_TIMEOUT_MS) {
            if (!getDevice().listUsers().contains(userId)) {
                return true;
            }
            String commandOutput = getDevice().executeShellCommand("dumpsys user");
            Matcher matcher = pattern.matcher(commandOutput);
            while (matcher.find()) {
                if (Integer.parseInt(matcher.group(2)) == userId
                        && matcher.group(6).contains("removing")) {
                    return true;
                }
            }
            RunUtil.getDefault().sleep(LOGCAT_POLL_INTERVAL_MS);
        }
        return false;
    }

    private void removeTestUsers() throws Exception {
        ArrayList<Integer> allUsers = getDevice().listUsers();
        CLog.d(
                "users before removeTestusers on %s.%s: %s",
                getClass().getSimpleName(), getTestName(), allUsers);
        for (int userId : allUsers) {
            if (!mFixedUsers.contains(userId)) {
                CLog.i("Removing test user %d", userId);
                boolean removed = getDevice().removeUser(userId);
                if (!removed) {
                    CLog.w("Failed to remove user %d", userId);
                }
            }
        }
    }

    static final class AppCrashOnBootError extends AssertionError {
        private static final Pattern PACKAGE_NAME_PATTERN = Pattern.compile("package ([^\\s]+)");
        private Set<String> errorPackages;

        AppCrashOnBootError(Set<String> errorLogs) {
            super("App error dialog(s) are present: " + errorLogs);
            this.errorPackages = errorLogsToPackageNames(errorLogs);
        }

        private static Set<String> errorLogsToPackageNames(Set<String> errorLogs) {
            Set<String> result = new HashSet<>();
            for (String line : errorLogs) {
                Matcher matcher = PACKAGE_NAME_PATTERN.matcher(line);
                if (matcher.find()) {
                    result.add(matcher.group(1));
                } else {
                    throw new IllegalStateException("Unrecognized line " + line);
                }
            }
            return result;
        }
    }

    /** Rule that retries the test if it failed due to {@link AppCrashOnBootError} */
    public static final class AppCrashRetryRule implements TestRule {

        @Override
        public Statement apply(Statement base, Description description) {
            return new Statement() {
                @Override
                public void evaluate() throws Throwable {
                    Set<String> errors = evaluateAndReturnAppCrashes(base);
                    if (errors.isEmpty()) {
                        CLog.v("Good News, Everyone! No App crashes on %s",
                                description.getMethodName());
                        return;
                    }
                    CLog.e("Retrying due to app crashes: %s", errors);
                    // Fail only if same apps are crashing in both runs
                    errors.retainAll(evaluateAndReturnAppCrashes(base));
                    assertWithMessage("App error dialog(s) are present after 2 attempts")
                            .that(errors).isEmpty();
                }
            };
        }

        private static Set<String> evaluateAndReturnAppCrashes(Statement base) throws Throwable {
            try {
                base.evaluate();
            } catch (AppCrashOnBootError e) {
                return e.errorPackages;
            }
            return new HashSet<>();
        }
    }

    // Add more on demand.
    // NOTE: it would be "safer" to use a explicitly String for the state returned by am (which in
    // turn are derived from UserState.stateToString()) instead of using the enum name), but in
    // reality the latter is unlikely to change (and if it does, we'd need to change the former as
    // well).
    enum UserStartedState {
        NOT_STARTED,
        RUNNING_LOCKED,
        RUNNING_UNLOCKED
    }
}
