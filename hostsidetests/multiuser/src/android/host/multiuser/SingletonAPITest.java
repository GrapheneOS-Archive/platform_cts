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

package android.host.multiuser;

import static com.google.common.truth.Truth.assertThat;

import android.platform.test.annotations.LargeTest;
import android.platform.test.annotations.Presubmit;

import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;

import org.junit.Test;
import org.junit.runner.RunWith;

@LargeTest
@RunWith(DeviceJUnit4ClassRunner.class)
public final class SingletonAPITest extends BaseMultiUserTest {

    private static final String SINGLETON_PKG = "com.android.cts.multiuser.singletonapp";
    private static final String SINGLETON_APK = "CtsSingletonApp.apk";

    private DeviceTestRunOptions defaultRunOptions(String className, int userId) throws Exception {
        return new DeviceTestRunOptions(SINGLETON_PKG)
                .setDevice(getDevice())
                .setApkFileName(SINGLETON_APK)
                .setUserId(userId)
                .setTestClassName(SINGLETON_PKG + "." + className);
    }

    private void runDeviceTestClass(String className, int userIdToTest) throws Exception {

        final DeviceTestRunOptions options = defaultRunOptions(className, 0);

        if (userIdToTest > 0) {
            options.addInstrumentationArg("test_user_id", Integer.toString(userIdToTest));
        }

        installPackage(options);

        if (!runDeviceTests(options)) {
            throw new IllegalStateException(
                    "Device-side test "
                            + className
                            + " failed for target user "
                            + userIdToTest
                            + "!");
        }
    }

    private int addFullUser() throws Exception {
        int userId = getDevice().createUser("SUT_User_" + System.currentTimeMillis());
        if (userId < 0) { // createUser returns -1 or a positive ID
            throw new IllegalStateException("Failed to create secondary user");
        }
        getDevice().startUser(userId, /* waitFlag= */ true);
        installPackageAsUser(SINGLETON_APK, false, userId, "-g");
        assertThat(isPackageInstalled(getDevice(), SINGLETON_PKG)).isTrue();
        return userId;
    }

    @Presubmit
    @Test
    public void testContextAPI() throws Exception {
        assumeSupportsSecondaryUser();
        int userId = -1;
        try {
            // Create a new user for this test
            userId = addFullUser();

            runDeviceTestClass("ContextAPISingletonProcessTests", userId);

        } finally {
            // Clean up the created user
            if (userId > 0) {
                getDevice().removeUser(userId);
            }
        }
    }
}
