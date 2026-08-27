/*
 * Copyright (C) 2020 The Android Open Source Project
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

package android.server.wm.activity;

import static android.server.wm.BuildUtils.HW_TIMEOUT_MULTIPLIER;

import static com.android.compatibility.common.util.ShellUtils.runShellCommand;
import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.RemoteCallback;
import android.os.UserHandle;
import android.os.UserManager;
import android.platform.test.annotations.Presubmit;
import android.server.wm.ActivityManagerTestBase;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.FeatureUtil;
import com.android.compatibility.common.util.UserHelper;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@Presubmit
public class StartActivityAsUserTests extends ActivityManagerTestBase {
    static final String EXTRA_CALLBACK = "callback";
    static final String KEY_USER_ID = "user id";

    private static final String PACKAGE = "android.server.wm.cts";
    private static final String CLASS = "android.server.wm.activity.StartActivityAsUserActivity";
    private static final int INVALID_STACK = -1;
    private static final boolean SUPPORTS_MULTIPLE_USERS = UserManager.supportsMultipleUsers();

    private static int sSecondUserId;
    private static String sCreateUserOptions;

    private static final String TAG = StartActivityAsUserTests.class.getSimpleName();

    @BeforeClass
    public static void createSecondUser() {
        if (!SUPPORTS_MULTIPLE_USERS) {
            return;
        }

        final Context context = InstrumentationRegistry.getInstrumentation().getContext();
        final UserManager userManager = context.getSystemService(UserManager.class);

        if (FeatureUtil.isAutomotive()) {
            if (new UserHelper(context).isVisibleBackgroundUserSupported()) {
                return;
            }
        }

        // Check if CLONE profile is supported.
        // Since isUserTypeSupported requires MANAGE_USERS or CREATE_USERS, we run it with shell
        // identity.
        final boolean supportsClone =
                runWithShellPermissionIdentity(
                        () -> userManager.isUserTypeSupported(UserManager.USER_TYPE_PROFILE_CLONE));

        // Create a CLONE profile if supported and not automotive. Otherwise create a SECONDARY
        // user.
        sCreateUserOptions =
                (FeatureUtil.isAutomotive() || !supportsClone)
                        ? "--user-type android.os.usertype.full.SECONDARY"
                        : "--user-type android.os.usertype.profile.CLONE --profileOf "
                                + context.getUserId();

        final String output = runShellCommand("pm create-user " + sCreateUserOptions + " user2");

        try {
            sSecondUserId = Integer.parseInt(output.substring(output.lastIndexOf(" ")).trim());
        } catch (StringIndexOutOfBoundsException |  NumberFormatException e) {
            Log.e(
                    TAG,
                    "Failed to create user with options: "
                            + sCreateUserOptions
                            + ", output: "
                            + output,
                    e);
        }

        if (sSecondUserId == 0) {
            // A profile user was not successfully created.
            // This will fail the tests in checkMultipleUsersNotSupportedOrSecondUserCreated().
            return;
        }
        runShellCommand("pm install-existing --user " + sSecondUserId + " android.server.wm.cts");
        runShellCommand("am start-user -w " + sSecondUserId);
    }

    @AfterClass
    public static void removeSecondUser() {
        if (sSecondUserId == 0) {
            return;
        }
        runShellCommand("am stop-user -w -f " + sSecondUserId);
        runShellCommand("pm remove-user " + sSecondUserId);
        sSecondUserId = 0;
    }

    @Before
    public void checkMultipleUsersNotSupportedOrSecondUserCreated() {
        assumeTrue(SUPPORTS_MULTIPLE_USERS);
        if (FeatureUtil.isAutomotive()) {
            UserManager userManager = mContext.getSystemService(UserManager.class);
            // These tests that involve a secondary user that is neither the current user
            // nor a visible background user are not applicable in Automotive Multi User
            // on Multi Display configuration.
            assumeFalse(
                    "Test not supported on Automotive with visible background users",
                    userManager.isVisibleBackgroundFullUsersSupported());
        }
        assertWithMessage("ID of user created with options: %s", sCreateUserOptions)
                .that(sSecondUserId)
                .isNotEqualTo(0);
    }

    @Test
    public void startActivityValidUser() throws Throwable {
        verifyStartActivityAsValidUser(false /* withOptions */);
    }

    @Test
    public void startActivityInvalidUser() {
        verifyStartActivityAsInvalidUser(false /* withOptions */);
    }

    @Test
    public void startActivityAsValidUserWithOptions() throws Throwable {
        verifyStartActivityAsValidUser(true /* withOptions */);
    }

    @Test
    public void startActivityAsInvalidUserWithOptions() {
        verifyStartActivityAsInvalidUser(true /* withOptions */);
    }

    private void verifyStartActivityAsValidUser(boolean withOptions) throws Throwable {
        int[] secondUser = {-1};
        CountDownLatch latch = new CountDownLatch(1);
        RemoteCallback cb =
                new RemoteCallback(
                        (Bundle result) -> {
                            secondUser[0] = result.getInt(KEY_USER_ID);
                            Log.i(TAG, "receive second user ID:" + secondUser[0]);
                            latch.countDown();
                        });

        final Intent intent = new Intent(mContext, StartActivityAsUserActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(EXTRA_CALLBACK, cb);
        UserHandle secondUserHandle = UserHandle.of(sSecondUserId);
        runWithShellPermissionIdentity(
                () -> {
                    if (withOptions) {
                        mContext.startActivityAsUser(
                                intent, ActivityOptions.makeBasic().toBundle(), secondUserHandle);
                    } else {
                        mContext.startActivityAsUser(intent, secondUserHandle);
                    }
                });
        assertThat(latch.await(5L * HW_TIMEOUT_MULTIPLIER, TimeUnit.SECONDS)).isTrue();
        assertThat(secondUser[0]).isEqualTo(sSecondUserId);
    }

    private void verifyStartActivityAsInvalidUser(boolean withOptions) {
        UserHandle secondUserHandle = UserHandle.of(sSecondUserId * 100);
        int[] stackId = {-1};

        final Intent intent = new Intent(mContext, StartActivityAsUserActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        runWithShellPermissionIdentity(
                () -> {
                    if (withOptions) {
                        mContext.startActivityAsUser(
                                intent, ActivityOptions.makeBasic().toBundle(), secondUserHandle);
                    } else {
                        mContext.startActivityAsUser(intent, secondUserHandle);
                    }
                    mWmState.computeState();
                    ComponentName componentName = ComponentName.createRelative(PACKAGE, CLASS);
                    stackId[0] = mWmState.getRootTaskIdByActivity(componentName);
                });

        assertThat(stackId[0]).isEqualTo(INVALID_STACK);
    }
}
