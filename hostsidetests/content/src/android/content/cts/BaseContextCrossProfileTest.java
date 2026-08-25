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
 * limitations under the License.
 */
package android.content.cts;

import com.android.ddmlib.testrunner.RemoteAndroidTestRunner;
import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.log.LogUtil.CLog;
import com.android.tradefed.result.CollectingTestListener;
import com.android.tradefed.result.TestDescription;
import com.android.tradefed.result.TestResult;
import com.android.tradefed.result.TestRunResult;
import com.android.tradefed.testtype.IDeviceTest;
import com.android.tradefed.invoker.TestInformation;
import com.android.tradefed.testtype.junit4.AfterClassWithInfo;

import org.junit.After;
import org.junit.Before;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Base class for context cross profile tests.
 *
 * <p>This base class supplies single reusable user and profile instances across tests
 * to reduce test execution overhead and prevent out-of-memory issues.
 */
public class BaseContextCrossProfileTest implements IDeviceTest {

    private static final int USER_SYSTEM = 0; // From the UserHandle class.

    private static int sTestUserId = -1;
    private static int sTestProfileId = -1;
    private static int sTestProfileParentId = -1;

    /** Whether multi-user is supported. */
    protected boolean mSupportsSecondaryUsers;

    protected int mInitialUserId;
    protected int mPrimaryUserId;

    /** Users we shouldn't delete in the tests. */
    private ArrayList<Integer> mFixedUsers;

    private ITestDevice mDevice;

    @Before
    public void setUp() throws Exception {
        mSupportsSecondaryUsers =
                getDevice().getMaxNumberOfUsersSupported("android.os.usertype.full.SECONDARY") > 0;
        mPrimaryUserId = getDevice().getPrimaryUserId();
        setFixedUsers();
        removeTestUsers();
    }

    /**
     * Sets the list of users that should not be removed during setup.
     */
    private void setFixedUsers() throws Exception{
        mFixedUsers = new ArrayList<>();
        mFixedUsers.add(mPrimaryUserId);

        // Set the value of initial user ID calls in {@link #setUp}.
        if (mSupportsSecondaryUsers) {
            mInitialUserId = getDevice().getCurrentUser();
        }

        if (mPrimaryUserId != USER_SYSTEM) {
            mFixedUsers.add(USER_SYSTEM);
        }

        if (getDevice().getCurrentUser() != mPrimaryUserId) {
            mFixedUsers.add(getDevice().getCurrentUser());
        }
    }

    @After
    public void tearDown() throws Exception {
        if (mSupportsSecondaryUsers && getDevice().getCurrentUser() != mInitialUserId) {
            CLog.w("User changed during test. Switching back to " + mInitialUserId);
            getDevice().switchUser(mInitialUserId);
        }
        // Remove the users created during this test.
        removeTestUsers();
    }

    @Override
    public void setDevice(ITestDevice device) {
        mDevice = device;
    }

    @Override
    public ITestDevice getDevice() {
        return mDevice;
    }

    /**
     * Gets or creates a managed profile for the given user, returning a cached profile if one
     * already exists for the specified parent user. Calling this multiple times with the same
     * parent user returns the same profile.
     *
     * @param userId the userId of the parent for this profile
     * @return the userId of the created or cached profile
     */
    protected int getOrCreateProfile(int userId)
            throws DeviceNotAvailableException, IllegalStateException {
        // Reuse the profile if it was already created in a previous test for the same parent user
        // to avoid the overhead of creating and starting a new user, which can cause LMK.
        if (sTestProfileId != -1) {
            boolean exists = userExists(sTestProfileId);
            if (sTestProfileParentId == userId && exists) {
                CLog.d("Reusing existing test profile: " + sTestProfileId
                        + " for parent user: " + userId);
                return sTestProfileId;
            }
            if (exists) {
                CLog.d("Removing existing test profile " + sTestProfileId
                           + " because parent userId changed ("
                           + sTestProfileParentId + " -> " + userId + ")");
                getDevice().removeUser(sTestProfileId);
            }
            sTestProfileId = -1;
            sTestProfileParentId = -1;
        }
        sTestProfileId = createUser("--profileOf " + userId + " --managed");
        sTestProfileParentId = userId;
        return sTestProfileId;
    }

    /**
     * Gets or creates a secondary user, returning a cached user if one already exists.
     * Calling this multiple times returns the same user.
     *
     * @return the userid of the created or cached user
     */
    protected int getOrCreateUser()
            throws DeviceNotAvailableException, IllegalStateException {
        // Reuse the user if it was already created in a previous test to avoid
        // the overhead of creating and starting a new user, which can cause LMK.
        if (sTestUserId != -1 && userExists(sTestUserId)) {
            CLog.d("Reusing existing test user: " + sTestUserId);
            return sTestUserId;
        }
        sTestUserId = createUser("");
        return sTestUserId;
    }

    /**
     * Creates a new user or profile on the device with the given parameters.
     *
     * <p>Defensively clears {@code DISALLOW_ADD_USER} or {@code DISALLOW_ADD_MANAGED_PROFILE}
     * user restrictions to prevent creation failures caused by restriction leakage from preceding
     * tests.
     *
     * @param extraParam additional arguments passed to {@code pm create-user} (e.g.
     *         {@code "--profileOf <userId> --managed"} or an empty string for a secondary user)
     * @return the userId of the newly created user or profile
     * @throws DeviceNotAvailableException if the device is lost during execution
     * @throws IllegalStateException if {@code pm create-user} fails or returns an unexpected
     *         output
     */
    private int createUser(String extraParam)
            throws DeviceNotAvailableException, IllegalStateException {
        // Clear only the specific restriction evaluated by UserManagerService for this user type:
        // - Managed profiles: DISALLOW_ADD_MANAGED_PROFILE ("no_add_managed_profile")
        // - Secondary users:  DISALLOW_ADD_USER ("no_add_user")
        final String restriction = extraParam.contains("--managed")
                ? "no_add_managed_profile"
                : "no_add_user";
        final int currentUser = getDevice().getCurrentUser();

        // Batch into a single ADB invocation to minimize host-device round-trip latency.
        // On Headless System User Mode (HSUM) devices (e.g. Automotive), the current foreground
        // user is non-system (currentUser != USER_SYSTEM), so clear the restriction on both
        // USER_SYSTEM (default) and the active current user.
        final StringBuilder clearCmd = new StringBuilder("pm set-user-restriction ")
                .append(restriction)
                .append(" 0");
        if (currentUser != USER_SYSTEM) {
            clearCmd.append("; pm set-user-restriction --user ")
                    .append(currentUser)
                    .append(" ")
                    .append(restriction)
                    .append(" 0");
        }
        getDevice().executeShellCommand(clearCmd.toString());

        final String command =
                "pm create-user " + extraParam + " TestUser_" + System.currentTimeMillis();
        CLog.d("Starting command: " + command);
        final String output = getDevice().executeShellCommand(command);
        CLog.d("Output for command " + command + ": " + output);

        if (output.startsWith("Success")) {
            try {
                return Integer.parseInt(output.substring(output.lastIndexOf(" ")).trim());
            } catch (NumberFormatException e) {
                CLog.e("Failed to parse result: %s", output);
            }
        } else {
            CLog.e("Failed to create user: %s", output);
        }
        throw new IllegalStateException("Failed to create user. Device output: " + output);
    }

    protected static void runDeviceTests(ITestDevice device, String packageName,
            String testClassName,
            String testMethodName, int userId, Map<String, String> testArgs, long timeout,
            TimeUnit unit)
            throws DeviceNotAvailableException {
        if (testClassName != null && testClassName.startsWith(".")) {
            testClassName = packageName + testClassName;
        }
        RemoteAndroidTestRunner testRunner = new RemoteAndroidTestRunner(packageName,
                "androidx.test.runner.AndroidJUnitRunner", device.getIDevice());
        // timeout_msec is the timeout per test for instrumentation
        testRunner.addInstrumentationArg("timeout_msec", Long.toString(unit.toMillis(timeout)));
        if (testClassName != null && testMethodName != null) {
            testRunner.setMethodName(testClassName, testMethodName);
        } else if (testClassName != null) {
            testRunner.setClassName(testClassName);
        }

        if (testArgs != null && testArgs.size() > 0) {
            for (String name : testArgs.keySet()) {
                final String value = testArgs.get(name);
                testRunner.addInstrumentationArg(name, value);
            }
        }
        final CollectingTestListener listener = new CollectingTestListener();
        device.runInstrumentationTestsAsUser(testRunner, userId, listener);

        final TestRunResult result = listener.getCurrentRunResults();
        if (result.isRunFailure()) {
            throw new AssertionError("Failed to successfully run device tests for "
                    + result.getName() + ": " + result.getRunFailureMessage());
        }
        if (result.getNumTests() == 0) {
            throw new AssertionError("No tests were run on the device");
        }
        if (result.hasFailedTests()) {
            // build a meaningful error message
            StringBuilder errorBuilder = new StringBuilder("on-device tests failed:\n");
            for (Map.Entry<TestDescription, TestResult> resultEntry :
                    result.getTestResults().entrySet()) {
                if (!resultEntry.getValue().getStatus().equals(
                        com.android.ddmlib.testrunner.TestResult.TestStatus.PASSED)) {
                    errorBuilder.append(resultEntry.getKey().toString());
                    errorBuilder.append(":\n");
                    errorBuilder.append(resultEntry.getValue().getStackTrace());
                }
            }
            throw new AssertionError(errorBuilder.toString());
        }
    }

    private void removeTestUsers() throws Exception {
        for (int userId : getDevice().listUsers()) {
            // Do not remove the cached test user/profile as they will be reused.
            // They will be cleaned up in tearDownClass.
            if (!mFixedUsers.contains(userId)
                    && userId != sTestUserId
                    && userId != sTestProfileId) {
                getDevice().removeUser(userId);
            }
        }
    }

    /**
     * Checks if a user with the given ID exists on the device.
     *
     * @param userId the ID of the user to check
     * @return true if the user exists, false otherwise
     */
    private boolean userExists(int userId) throws DeviceNotAvailableException {
        return getDevice().listUsers().contains(userId);
    }

    /**
     * Cleans up the cached test user and profile created during the test run.
     *
     * @param testInfo the {@link TestInformation} containing device info
     */
    @AfterClassWithInfo
    public static void tearDownClass(TestInformation testInfo) throws Exception {
        if (sTestUserId != -1) {
            try {
                testInfo.getDevice().removeUser(sTestUserId);
            } catch (DeviceNotAvailableException e) {
                CLog.e("Failed to remove test user " + sTestUserId, e);
            }
            sTestUserId = -1;
        }
        if (sTestProfileId != -1) {
            try {
                testInfo.getDevice().removeUser(sTestProfileId);
            } catch (DeviceNotAvailableException e) {
                CLog.e("Failed to remove test profile " + sTestProfileId, e);
            }
            sTestProfileId = -1;
            sTestProfileParentId = -1;
        }
    }
}
