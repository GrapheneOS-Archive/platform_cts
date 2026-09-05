/*
 * Copyright (C) 2021 The Android Open Source Project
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

package com.android.bedstead.nene.users;

import static android.Manifest.permission.CREATE_USERS;
import static android.Manifest.permission.INTERACT_ACROSS_USERS;
import static android.Manifest.permission.INTERACT_ACROSS_USERS_FULL;
import static android.Manifest.permission.QUERY_USERS;
import static android.cts.testapisreflection.TestApisReflectionKt.getVisibleBackgroundFullUsersOnDefaultDisplaySupported;
import static android.cts.testapisreflection.TestApisReflectionKt.setStopUserOnSwitch;
import static android.os.Build.VERSION.SDK_INT;
import static android.os.Build.VERSION_CODES.BAKLAVA;
import static android.os.Build.VERSION_CODES.CINNAMON_BUN;
import static android.os.Build.VERSION_CODES.S;
import static android.os.Build.VERSION_CODES.S_V2;
import static android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE;
import static android.os.Build.VERSION_CODES.VANILLA_ICE_CREAM;
import static android.os.Process.myUserHandle;
import static android.os.UserManager.REMOVE_RESULT_ALREADY_BEING_REMOVED;
import static android.os.UserManager.REMOVE_RESULT_DEFERRED;
import static android.os.UserManager.REMOVE_RESULT_ERROR_DEVICE_OWNER;
import static android.os.UserManager.REMOVE_RESULT_ERROR_LAST_ADMIN_USER;
import static android.os.UserManager.REMOVE_RESULT_ERROR_MAIN_USER_PERMANENT_ADMIN;
import static android.os.UserManager.REMOVE_RESULT_ERROR_SYSTEM_USER;
import static android.os.UserManager.REMOVE_RESULT_ERROR_UNKNOWN;
import static android.os.UserManager.REMOVE_RESULT_ERROR_USER_NOT_FOUND;
import static android.os.UserManager.REMOVE_RESULT_ERROR_USER_RESTRICTION;
import static android.os.UserManager.REMOVE_RESULT_REMOVED;
import static android.os.UserManager.REMOVE_RESULT_USER_IS_REMOVABLE;

import static com.android.bedstead.nene.users.UserType.MANAGED_PROFILE_TYPE_NAME;
import static com.android.bedstead.nene.users.UserType.SECONDARY_USER_TYPE_NAME;
import static com.android.bedstead.nene.users.UserType.SYSTEM_USER_TYPE_NAME;
import static com.android.bedstead.testapisreflection.TestApisConstants.STOP_USER_ON_SWITCH_DEFAULT;
import static com.android.bedstead.testapisreflection.TestApisConstants.STOP_USER_ON_SWITCH_FALSE;
import static com.android.bedstead.testapisreflection.TestApisConstants.STOP_USER_ON_SWITCH_TRUE;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.content.Context;
import android.content.res.Resources;
import android.cts.testapisreflection.TestApisReflectionKt;
import android.os.Build;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.Log;

import androidx.annotation.CheckResult;
import androidx.annotation.Nullable;

import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.annotations.Experimental;
import com.android.bedstead.nene.exceptions.AdbException;
import com.android.bedstead.nene.exceptions.AdbParseException;
import com.android.bedstead.nene.exceptions.NeneException;
import com.android.bedstead.nene.types.OptionalBoolean;
import com.android.bedstead.nene.utils.Poll;
import com.android.bedstead.nene.utils.ShellCommand;
import com.android.bedstead.nene.utils.Versions;
import com.android.bedstead.permissions.PermissionContext;
import com.android.bedstead.permissions.Permissions;

import com.google.errorprone.annotations.CanIgnoreReturnValue;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class Users {

    private static final String LOG_TAG = "Users";

    static final int SYSTEM_USER_ID = 0;
    private static final Duration WAIT_FOR_USER_TIMEOUT = Duration.ofMinutes(4);

    private Map<Integer, AdbUser> mCachedUsers = null;
    private Map<String, UserType> mCachedUserTypes = null;
    private Set<UserType> mCachedUserTypeValues = null;
    private final AdbUserParser mParser;
    private static final UserManager sUserManager =
            TestApis.context().instrumentedContext().getSystemService(UserManager.class);
    private Map<Integer, UserReference> mUsers = new ConcurrentHashMap<>();

    public static final Users sInstance = new Users();

    private Users() {
        mParser = AdbUserParser.get(SDK_INT);
    }

    /** Get all {@link UserReference}s on the device. */
    @CanIgnoreReturnValue
    public Collection<UserReference> all() {
        if (!Versions.meetsMinimumSdkVersionRequirement(S)) {
            fillCache();
            return mCachedUsers.keySet().stream().map(UserReference::new)
                    .collect(Collectors.toSet());
        }

        return users().map(
                ui -> find(ui.getId())
        ).collect(Collectors.toSet());
    }

    /** Get all {@link UserReference}s in the instrumented user's profile group. */
    @Experimental
    public Collection<UserReference> profileGroup() {
        return profileGroup(TestApis.users().instrumented());
    }

    /** Get all {@link UserReference}s in the given profile group. */
    @Experimental
    public Collection<UserReference> profileGroup(UserReference user) {
        return users().filter(ui -> ui.getProfileGroupId() == user.id())
                .map(ui -> find(ui.getId())).collect(Collectors.toSet());
    }

    /**
     * Gets a {@link UserReference} of the first human user on the device.
     *
     * @deprecated Use {@link #initial()} to ensure compatibility with Headless System User
     * Mode devices.
     */
    @Deprecated
    public UserReference primary() {
        return all()
                .stream()
                .filter(UserReference::isPrimary)
                .findFirst()
                .orElseThrow(IllegalStateException::new);
    }

    /**
     * Gets a {@link UserReference} of the first admin user on the device.
     *
     * @throws IllegalStateException when there's no admin
     */
    public UserReference admin() {
        return all()
                .stream()
                .sorted(Comparator.comparing(UserReference::id))
                .filter(UserReference::isAdmin)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No admin user on device"));
    }

    /**
     * Gets a {@link UserReference} for the initial user for the device.
     *
     * <p>This will be the {@link #system()} user on most systems.</p>
     */
    public UserReference initial() {
        if (!isHeadlessSystemUserMode()) {
            return system();
        }

        return Poll.forValue("initial user", () -> {
            if (TestApis.packages().features().contains("android.hardware.type.automotive")) {
                try {
                    UserReference user = ShellCommand.builder("cmd car_service get-initial-user")
                            .executeAndParseOutput(i -> find(Integer.parseInt(i.trim())));

                    if (user.exists()) {
                        return user;
                    } else {
                        Log.d(LOG_TAG, "Initial user " + user + " does not exist. "
                                + "Finding first non-system full user");
                    }
                } catch (AdbException e) {
                    // Fallback to generic logic if car service is unavailable.
                }
            }

            return all().stream()
                    .filter(u -> u.parent() == null && u.id() != 0)
                    .min(Comparator.comparingInt(UserReference::id))
                    .orElse(null);
        }).toNotBeNull()
            .timeout(WAIT_FOR_USER_TIMEOUT)
            .errorOnFail("No initial user available")
            .await();
    }

    /** Get a {@link UserReference} for the user currently switched to. */
    public UserReference current() {
        if (Versions.meetsMinimumSdkVersionRequirement(S)) {
            try (PermissionContext p =
                         TestApis.permissions().withPermission(INTERACT_ACROSS_USERS_FULL)) {
                int currentUserId = ActivityManager.getCurrentUser();
                Log.d(LOG_TAG, "current(): finding " + currentUserId);
                return find(currentUserId);
            }
        }

        try {
            return find((int) ShellCommand.builder("am get-current-user")
                    .executeAndParseOutput(i -> Integer.parseInt(i.trim())));
        } catch (AdbException e) {
            throw new NeneException("Error getting current user", e);
        }
    }

    /** Get a {@link UserReference} for the user running the current test process. */
    public UserReference instrumented() {
        return find(myUserHandle());
    }

    /** Get a {@link UserReference} for the system user. */
    public UserReference system() {
        return find(0);
    }

    /** Get a {@link UserReference} for the main user, if one exists. Null otherwise. */
    @Nullable
    @SuppressLint("NewApi")
    public UserReference main() {
        UserHandle mainUser;
        try (PermissionContext p =
                     TestApis.permissions().withPermission(QUERY_USERS)) {
            mainUser = sUserManager.getMainUser();
        }
        if (mainUser == null) {
            return null;
        }
        return find(mainUser);
    }

    /** Get a {@link UserReference} by {@code id}. */
    public UserReference find(int id) {
        if (!mUsers.containsKey(id)) {
            mUsers.put(id, new UserReference(id));
        }
        return mUsers.get(id);
    }

    /** Get a {@link UserReference} by {@code userHandle}. */
    public UserReference find(UserHandle userHandle) {
        return find(userHandle.getIdentifier());
    }

    /** Get all supported {@link UserType}s. */
    public Set<UserType> supportedTypes() {
        // TODO(b/203557600): Stop using adb
        ensureSupportedTypesCacheFilled();
        return mCachedUserTypeValues;
    }

    /**
     * Get a {@link UserType} with the given {@code typeName}, or {@code null}.
     *
     * <p>Note: Currently, a non-null return value only checks whether the user type is defined and
     * listed in dumpsys user. It ignores actual device support criteria (such as whether the type
     * is enabled, user limits, or device system features).
     */
    @Nullable
    public UserType supportedType(String typeName) {
        ensureSupportedTypesCacheFilled();
        return mCachedUserTypes.get(typeName);
    }

    /**
     * Find all users which have the given {@link UserType}.
     */
    public Set<UserReference> findUsersOfType(UserType userType) {
        if (userType == null) {
            throw new NullPointerException();
        }

        if (userType.baseType().contains(UserType.BaseType.PROFILE)) {
            throw new NeneException("Cannot use findUsersOfType with profile type " + userType);
        }

        return all().stream()
                .filter(u -> {
                    try {
                        return u.type().equals(userType);
                    } catch (NeneException e) {
                        return false;
                    }
                })
                .collect(Collectors.toSet());
    }

    /**
     * Find a single user which has the given {@link UserType}.
     *
     * <p>If there are no users of the given type, {@code Null} will be returned.
     *
     * <p>If there is more than one user of the given type, {@link NeneException} will be thrown.
     */
    @Nullable
    public UserReference findUserOfType(UserType userType) {
        Set<UserReference> users = findUsersOfType(userType);

        if (users.isEmpty()) {
            return null;
        } else if (users.size() > 1) {
            throw new NeneException("findUserOfType called but there is more than 1 user of type "
                    + userType + ". Found: " + users);
        }

        return users.iterator().next();
    }

    /**
     * Find all users which have the given {@link UserType} and the given parent.
     */
    public Set<UserReference> findProfilesOfType(UserType userType, UserReference parent) {
        if (userType == null || parent == null) {
            throw new NullPointerException();
        }

        if (!userType.baseType().contains(UserType.BaseType.PROFILE)) {
            throw new NeneException("Cannot use findProfilesOfType with non-profile type "
                    + userType);
        }

        return all().stream()
                .filter(u -> parent.equals(u.parent())
                        && u.type().equals(userType))
                .collect(Collectors.toSet());
    }

    /**
     * Find all users which have the given {@link UserType} and the given parent.
     *
     * <p>If there are no users of the given type and parent, {@code Null} will be returned.
     *
     * <p>If there is more than one user of the given type and parent, {@link NeneException} will
     * be thrown.
     */
    @Nullable
    public UserReference findProfileOfType(UserType userType, UserReference parent) {
        Set<UserReference> profiles = findProfilesOfType(userType, parent);

        if (profiles.isEmpty()) {
            return null;
        } else if (profiles.size() > 1) {
            throw new NeneException("findProfileOfType called but there is more than 1 user of "
                    + "type " + userType + " with parent " + parent + ". Found: " + profiles);
        }

        return profiles.iterator().next();
    }


    /**
     * Find all users which have the given {@link UserType} and the instrumented user as parent.
     *
     * <p>If there are no users of the given type and parent, {@code Null} will be returned.
     *
     * <p>If there is more than one user of the given type and parent, {@link NeneException} will
     * be thrown.
     */
    @Nullable
    public UserReference findProfileOfType(UserType userType) {
        return findProfileOfType(userType, TestApis.users().instrumented());
    }

    private void ensureSupportedTypesCacheFilled() {
        if (mCachedUserTypes != null) {
            // SupportedTypes don't change so don't need to be refreshed
            return;
        }
        if (SDK_INT < Build.VERSION_CODES.R) {
            mCachedUserTypes = new HashMap<>();
            mCachedUserTypes.put(MANAGED_PROFILE_TYPE_NAME, managedProfileUserType());
            mCachedUserTypes.put(SYSTEM_USER_TYPE_NAME, systemUserType());
            mCachedUserTypes.put(SECONDARY_USER_TYPE_NAME, secondaryUserType());
            mCachedUserTypeValues = new HashSet<>();
            mCachedUserTypeValues.addAll(mCachedUserTypes.values());
            return;
        }

        fillCache();
    }

    private UserType managedProfileUserType() {
        UserType.MutableUserType managedProfileMutableUserType = new UserType.MutableUserType();
        managedProfileMutableUserType.mName = MANAGED_PROFILE_TYPE_NAME;
        managedProfileMutableUserType.mBaseType = new HashSet<>(Arrays.asList(UserType.BaseType.PROFILE));
        managedProfileMutableUserType.mEnabled = true;
        managedProfileMutableUserType.mMaxAllowed = -1;
        managedProfileMutableUserType.mMaxAllowedPerParent = 1;
        return new UserType(managedProfileMutableUserType);
    }

    private UserType systemUserType() {
        UserType.MutableUserType managedProfileMutableUserType = new UserType.MutableUserType();
        managedProfileMutableUserType.mName = SYSTEM_USER_TYPE_NAME;
        managedProfileMutableUserType.mBaseType =
                new HashSet<>(Arrays.asList(UserType.BaseType.FULL, UserType.BaseType.SYSTEM));
        managedProfileMutableUserType.mEnabled = true;
        managedProfileMutableUserType.mMaxAllowed = -1;
        managedProfileMutableUserType.mMaxAllowedPerParent = -1;
        return new UserType(managedProfileMutableUserType);
    }

    private UserType secondaryUserType() {
        UserType.MutableUserType managedProfileMutableUserType = new UserType.MutableUserType();
        managedProfileMutableUserType.mName = SECONDARY_USER_TYPE_NAME;
        managedProfileMutableUserType.mBaseType = new HashSet<>(Arrays.asList(UserType.BaseType.FULL));
        managedProfileMutableUserType.mEnabled = true;
        managedProfileMutableUserType.mMaxAllowed = -1;
        managedProfileMutableUserType.mMaxAllowedPerParent = -1;
        return new UserType(managedProfileMutableUserType);
    }

    /**
     * Create a new user.
     */
    @CheckResult
    public UserBuilder createUser() {
        return new UserBuilder();
    }

    /**
     * Get a {@link UserReference} to a user who does not exist.
     */
    public UserReference nonExisting() {
        Set<Integer> userIds;
        if (Versions.meetsMinimumSdkVersionRequirement(S)) {
            userIds = users().map(ui -> ui.getId()).collect(Collectors.toSet());
        } else {
            fillCache();
            userIds = mCachedUsers.keySet();
        }

        int id = 0;

        while (userIds.contains(id)) {
            id++;
        }

        return find(id);
    }

    private void fillCache() {
        try {
            // TODO: Replace use of adb on supported versions of Android
            String userDumpsysOutput = ShellCommand.builder("dumpsys user").execute();
            AdbUserParser.ParseResult result = mParser.parse(userDumpsysOutput);

            mCachedUsers = result.mUsers;
            if (result.mUserTypes != null) {
                mCachedUserTypes = result.mUserTypes;
            } else {
                ensureSupportedTypesCacheFilled();
            }

            Iterator<Map.Entry<Integer, AdbUser>> iterator = mCachedUsers.entrySet().iterator();

            while (iterator.hasNext()) {
                Map.Entry<Integer, AdbUser> entry = iterator.next();

                if (entry.getValue().isRemoving()) {
                    // We don't expose users who are currently being removed
                    iterator.remove();
                    continue;
                }

                AdbUser.MutableUser mutableUser = entry.getValue().mMutableUser;

                if (SDK_INT < Build.VERSION_CODES.R) {
                    if (entry.getValue().id() == SYSTEM_USER_ID) {
                        mutableUser.mType = supportedType(SYSTEM_USER_TYPE_NAME);
                        mutableUser.mIsPrimary = true;
                    } else if (entry.getValue().hasFlag(AdbUser.FLAG_MANAGED_PROFILE)) {
                        mutableUser.mType =
                                supportedType(MANAGED_PROFILE_TYPE_NAME);
                        mutableUser.mIsPrimary = false;
                    } else {
                        mutableUser.mType =
                                supportedType(SECONDARY_USER_TYPE_NAME);
                        mutableUser.mIsPrimary = false;
                    }
                }

                if (SDK_INT < S) {
                    if (mutableUser.mType.baseType()
                            .contains(UserType.BaseType.PROFILE)) {
                        // We assume that all profiles before S were on the System User
                        mutableUser.mParent = find(SYSTEM_USER_ID);
                    }
                }
            }

            mCachedUserTypeValues = new HashSet<>();
            mCachedUserTypeValues.addAll(mCachedUserTypes.values());

        } catch (AdbException | AdbParseException e) {
            throw new RuntimeException("Error filling cache", e);
        }
    }

    /**
     * Block until the user with the given {@code userReference} to not exist or to be in the
     * correct state.
     *
     * <p>If this cannot be met before a timeout, a {@link NeneException} will be thrown.
     */
    @Nullable
    UserReference waitForUserToNotExistOrMatch(
            UserReference userReference, Function<UserReference, Boolean> userChecker) {
        return waitForUserToMatch(userReference, userChecker, /* waitForExist= */ false);
    }

    @Nullable
    private UserReference waitForUserToMatch(
            UserReference userReference, Function<UserReference, Boolean> userChecker,
            boolean waitForExist) {
        // TODO(scottjonathan): This is pretty heavy because we resolve everything when we know we
        //  are throwing away everything except one user. Optimise
        try {
            return Poll.forValue("user", () -> userReference)
                    .toMeet((user) -> {
                        if (user == null) {
                            return !waitForExist;
                        }
                        return userChecker.apply(user);
                    }).timeout(WAIT_FOR_USER_TIMEOUT)
                    .errorOnFail("Expected user to meet requirement")
                    .await();
        } catch (AssertionError e) {
            if (!userReference.exists()) {
                throw new NeneException(
                        "Timed out waiting for user state for user "
                                + userReference + ". User does not exist.", e);
            }
            throw new NeneException(
                    "Timed out waiting for user state, current state " + userReference, e
            );
        }
    }

    /** Checks if private profile user type is supported on the device */
    @SuppressWarnings("NewApi")
    public boolean canAddPrivateProfile() {
        if (Versions.meetsMinimumSdkVersionRequirement(CINNAMON_BUN)) {
            try (PermissionContext p = TestApis.permissions().withPermission(CREATE_USERS)) {
                return TestApisReflectionKt.isUserTypeSupported(
                        sUserManager, UserType.PRIVATE_PROFILE_TYPE_NAME);
            }
        }

        if (Versions.meetsMinimumSdkVersionRequirement(VANILLA_ICE_CREAM)) {
            try (PermissionContext p = TestApis.permissions().withPermission(CREATE_USERS)) {
                java.lang.reflect.Method method =
                        UserManager.class.getMethod("canAddPrivateProfile");
                return (boolean) method.invoke(sUserManager);
            } catch (Exception e) {
                throw new NeneException("Error invoking canAddPrivateProfile", e);
            }
        }

        return false;
    }

    /** See {@link UserManager#isHeadlessSystemUserMode()}. */
    @SuppressWarnings("NewApi")
    public boolean isHeadlessSystemUserMode() {
        if (Versions.meetsMinimumSdkVersionRequirement(S)) {
            boolean value = UserManager.isHeadlessSystemUserMode();
            Log.v(LOG_TAG, "isHeadlessSystemUserMode: " + value);
            return value;
        }

        Log.v(LOG_TAG, "isHeadlessSystemUserMode pre-S: false");
        return false;
    }

    /** See {@link UserManager#isVisibleBackgroundFullUsersSupported()}. */
    @SuppressWarnings("NewApi")
    public boolean isVisibleBackgroundFullUsersSupported() {
        if (Versions.meetsMinimumSdkVersionRequirement(UPSIDE_DOWN_CAKE)) {
            try {
                return sUserManager.isVisibleBackgroundFullUsersSupported();
            } catch (NoSuchMethodError | Exception e) {
                Log.d(LOG_TAG,
                        "Failed to call isVisibleBackgroundFullUsersSupported", e);
                // For backwards compatibility, try older naming.
                try {
                    java.lang.reflect.Method method =
                            UserManager.class.getMethod("isVisibleBackgroundUsersSupported");
                    return (Boolean) method.invoke(sUserManager);
                } catch (Exception ex) {
                    Log.d(LOG_TAG,
                            "Failed to call isVisibleBackgroundUsersSupported", ex);
                    return false;
                }
            }
        }

        return false;
    }

    /** See {@link UserManager#isVisibleBackgroundFullUsersOnDefaultDisplaySupported()}. */
    @SuppressWarnings("NewApi")
    public boolean isVisibleBackgroundFullUsersOnDefaultDisplaySupported() {
        if (Versions.meetsMinimumSdkVersionRequirement(UPSIDE_DOWN_CAKE)) {
            try {
                return getVisibleBackgroundFullUsersOnDefaultDisplaySupported(sUserManager);
            } catch (NoSuchMethodError | Exception e) {
                Log.d(LOG_TAG, "Failed to call "
                        + "isVisibleBackgroundFullUsersOnDefaultDisplaySupported", e);
                // For backwards compatibility, try older naming.
                try {
                    java.lang.reflect.Method method = UserManager.class.getMethod(
                            "isVisibleBackgroundUsersOnDefaultDisplaySupported");
                    return (Boolean) method.invoke(sUserManager);
                } catch (Exception ex) {
                    Log.d(LOG_TAG, "Failed to call "
                            + "isVisibleBackgroundUsersOnDefaultDisplaySupported", ex);
                    return false;
                }
            }
        }

        return false;
    }

    /**
     * Set the stopBgUsersOnSwitch property.
     *
     * <p>This affects if background users will be swapped when switched away from on some devices.
     */
    public void setStopBgUsersOnSwitch(OptionalBoolean value) {
        int intValue =
                (value == OptionalBoolean.TRUE)
                        ? STOP_USER_ON_SWITCH_TRUE
                        : (value == OptionalBoolean.FALSE)
                                ? STOP_USER_ON_SWITCH_FALSE
                                : STOP_USER_ON_SWITCH_DEFAULT;
        if (!Versions.meetsMinimumSdkVersionRequirement(S_V2)) {
            return;
        }
        Context context = TestApis.context().instrumentedContext();
        try (PermissionContext p = TestApis.permissions()
                .withPermission(INTERACT_ACROSS_USERS)) {
            setStopUserOnSwitch(context.getSystemService(ActivityManager.class), intValue);
        }
    }

    @Nullable
    AdbUser fetchUser(int id) {
        fillCache();
        return mCachedUsers.get(id);
    }

    @Experimental
    public boolean supportsMultipleUsers() {
        return UserManager.supportsMultipleUsers();
    }

    /**
     * Removes all other users, only keeping the users that can't be deleted.
     *
     * Users that can't be deleted are:
     *    * The current user
     *    * The system user
     *    * The main user if it is non-removable, for example because the device is in HSUM mode.
     *
     * @throws NeneException if there is an error while trying to remove a user.
     */
    public void ensureNoOtherUsers() throws NeneException {
        ensureNoOtherUsersExcept(u -> false);
    }

    /**
     * Version of {@link ensureNoOtherUsers()} that takes a predicate selecting which users
     * should not be deleted.
     *
     * <p>The current user, system user and main user (if non-removable) will always be kept,
     * regardless of the predicate.</p>
     *
     * @param shouldKeepUser predicate to select which users should not be deleted.
     * @throws NeneException if there is an error while trying to remove a user.
     */
    public void ensureNoOtherUsersExcept(Predicate<UserReference> shouldKeepUser)
            throws NeneException {
        try {
            TestApis.users().all().stream()
                    .filter(u -> (isRemovable(u) && !shouldKeepUser.test(u)))
                    .forEach(UserReference::remove);
        } catch (NeneException e) {
            // Happens when we can't remove a user
            throw new NeneException(
                    "Error when removing user. Instrumented user is " +
                            TestApis.users().instrumented() + ", current user is " +
                            TestApis.users().current() + ", system user is " +
                            TestApis.users().system(),
                    e
            );
        }
    }

    /** Checks if the given {@link UserReference} can be removed. */
    public boolean isRemovable(UserReference user) {
        if (user.equals(TestApis.users().instrumented())) {
            return false;
        }
        // The initial user is removable in some configurations (e.g., headless system user mode),
        // but deleting it breaks expectations for subsequent CTS tests.
        if (user.equals(initial())) {
            return false;
        }
        if (!android.multiuser.Flags.userRemovalMinorApis2026()) {
            return !user.equals(TestApis.users().system())
                    && !user.equals(TestApis.users().current())
                    && !isNonRemovableMainUser(user);
        }
        int removability;
        try (PermissionContext p = TestApis.permissions().withPermission(QUERY_USERS)) {
            removability = sUserManager.getUserRemovability(user.id());
        }
        if (removability == UserManager.REMOVE_RESULT_USER_IS_REMOVABLE) {
            return true;
        }
        Log.d(
                LOG_TAG,
                "isRemovable("
                        + user
                        + "): nope, because "
                        + userRemovabilityToString(removability));
        return false;
    }

    private static boolean isNonRemovableMainUser(UserReference u) {
        return u.isMain() &&
                TestApis.context().instrumentedContext().getResources().getBoolean(
                        Resources.getSystem().getIdentifier("config_isMainUserPermanentAdmin",
                                "bool", "android"));
    }

    private static String userRemovabilityToString(int removability) {
        return switch (removability) {
            case REMOVE_RESULT_ALREADY_BEING_REMOVED -> "ALREADY_BEING_REMOVED";
            case REMOVE_RESULT_DEFERRED -> "DEFERRED";
            case REMOVE_RESULT_ERROR_DEVICE_OWNER -> "DEVICE_OWNER";
            case REMOVE_RESULT_ERROR_LAST_ADMIN_USER -> "LAST_ADMIN_USER";
            case REMOVE_RESULT_ERROR_MAIN_USER_PERMANENT_ADMIN -> "MAIN_USER_PERMANENT_ADMIN";
            case REMOVE_RESULT_ERROR_SYSTEM_USER -> "SYSTEM_USER";
            case REMOVE_RESULT_ERROR_UNKNOWN -> "UNKNOWN";
            case REMOVE_RESULT_ERROR_USER_NOT_FOUND -> "USER_NOT_FOUND";
            case REMOVE_RESULT_ERROR_USER_RESTRICTION -> "USER_RESTRICTION";
            case REMOVE_RESULT_REMOVED -> "REMOVED";
            case REMOVE_RESULT_USER_IS_REMOVABLE -> "USER_IS_REMOVABLE";
            default -> "INVALID-" + removability;
        };
    }

    /**
     * Note: This method should not be run on < S.
     */
    static Stream<UserInfo> users() {
        Versions.requireMinimumVersion(S);

        if (Permissions.sIgnorePermissions.get()) {
            return getUsers();
        }

        try (PermissionContext p =
                     TestApis.permissions().withPermission(CREATE_USERS)
                             .withPermissionOnVersionAtLeast(Versions.U, QUERY_USERS)) {
            return getUsers();
        }
    }

    private static Stream<UserInfo> getUsers() {
        if (Versions.meetsMinimumSdkVersionRequirement(Versions.V)) {
            // Technically, this method was added sometime on SC history (SC? SC V2?), but given
            // that the deprecated method below was removed post-V, checking for V is enough...
            return TestApisReflectionKt.getAliveUsers(sUserManager).stream()
                    .map(ui -> new UserInfo(ui));
        }
        return TestApisReflectionKt.getUsers(sUserManager).stream().map(ui -> new UserInfo(ui));
    }

    /**
     * Gets the number of additional users of the given type that can be added to the device
     */
    public int getRemainingCreatableUserCount(UserType userType) {
         if (Versions.meetsMinimumSdkVersionRequirement(BAKLAVA)) {
            try (PermissionContext p = TestApis.permissions().withPermission(CREATE_USERS)) {
                return sUserManager.getRemainingCreatableUserCount(userType.name());
            }
        }

        // Legacy approach, when there was an overall max user limit (which was only an estimate).
        try {
            int maxUsers = ShellCommand.builder("pm get-max-users")
                    .validate((output) -> output.startsWith("Maximum supported"))
                    .executeAndParseOutput((output) ->
                            Integer.parseInt(output.split(": ", 2)[1].trim())
                    );
            return maxUsers - TestApis.users().all().size();
        } catch (AdbException e) {
            throw new IllegalStateException("Invalid command output", e);
        }
    }
}
