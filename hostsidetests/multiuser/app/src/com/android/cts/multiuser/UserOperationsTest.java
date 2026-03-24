/*
 * Copyright (C) 2022 The Android Open Source Project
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
package com.android.cts.multiuser;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertThrows;

import android.annotation.UserIdInt;
import android.content.Context;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

public final class UserOperationsTest {
    private static final String TAG = UserOperationsTest.class.getSimpleName();

    private final Context mContext = InstrumentationRegistry.getInstrumentation().getContext();
    private final UserManager mUserManager = mContext.getSystemService(UserManager.class);

    @Test
    public void removeUserWhenPossibleDeviceSide() throws Exception {
        Log.i(TAG, "Running removeUserWhenPossibleDeviceSide");

        int userId = Integer.parseInt(InstrumentationRegistry.getArguments().getString("userId"));
        boolean overrideDevicePolicy = Boolean.parseBoolean(InstrumentationRegistry.getArguments()
                .getString("overrideDevicePolicy"));

        int expectedResult = Integer.parseInt(InstrumentationRegistry.getArguments()
                .getString("expectedResult"));

        // get create User permissions
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity(android.Manifest.permission.CREATE_USERS);
        try {
            Log.i(TAG, "Calling removeUserWhenPossible(" + userId + ", " + overrideDevicePolicy
                    + ")");
            int result = mUserManager.removeUserWhenPossible(UserHandle.of(userId),
                    overrideDevicePolicy);

            assertWithMessage("removeUserWhenPossible response").that(result)
                    .isEqualTo(expectedResult);
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    public void testGetSharedPreferences_lockedUserThrows() throws Exception {
        Log.i(TAG, "Running testGetSharedPreferences_lockedUserThrows()");
        int userId = getUserIdFromHostSide();
        UserHandle userHandle = UserHandle.of(userId);
        UserManager um = mContext.getSystemService(UserManager.class);

        runWithInteractAcrossUsersPermission(
                () -> {
                    // Make sure user is locked - it was already checked on hostside (on
                    // LockedUserTest), but it doesn't hurt to double check.
                    assertWithMessage("isUserUnlockingOrUnlocked(%s)", userHandle)
                            .that(um.isUserUnlockingOrUnlocked(userHandle))
                            .isFalse();

                    Log.d(TAG, "Creating context for user " + userHandle);
                    Context userContext = mContext.createContextAsUser(userHandle, 0);

                    Log.d(
                            TAG,
                            "Calling getSharedPreferences() - should throw because user is locked");
                    assertThrows(
                            IllegalStateException.class,
                            () ->
                                    userContext.getSharedPreferences(
                                            "test_pref", Context.MODE_PRIVATE));
                });
    }

    // TODO(b/494669374): move methods below to helper (and reuse on tother tests)

    private static void runWithInteractAcrossUsersPermission(Runnable runnable) {
        runWithShellPermission(android.Manifest.permission.INTERACT_ACROSS_USERS, runnable);
    }

    private static void runWithShellPermission(String permission, Runnable runnable) {
        Log.i(TAG, "runWithShellPermission(): " + permission);
        var uiautomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();

        uiautomation.adoptShellPermissionIdentity(permission);
        try {
            runnable.run();
        } finally {
            uiautomation.dropShellPermissionIdentity();
        }
    }

    private static String getArgumentFromHostSide(String arg) {
        return InstrumentationRegistry.getArguments().getString(arg);
    }

    private static @UserIdInt int getUserIdFromHostSide() {
        return Integer.parseInt(getArgumentFromHostSide("userId"));
    }
}
