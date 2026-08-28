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

package android.content.pm.cts.registeredappstore.ui;

import static android.server.wm.ShellCommandHelper.executeShellCommand;
import static android.server.wm.ShellCommandHelper.executeShellCommandAndGetStdout;
import static android.server.wm.UiDeviceUtils.pressBackButton;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.truth.Truth.assertThat;

import android.app.role.OnRoleHoldersChangedListener;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.os.Bundle;
import android.os.allowlist.AllowlistManager;
import android.os.allowlist.AllowlistRequest;
import android.permission.flags.Flags;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.ActivityManagerTestBase;
import android.server.wm.Condition;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Ensure that warning dialogs are shown when launching a Registered App Store app after its status
 * has gained or lost.
 *
 * <p>Run: atest CtsRegisteredAppStoreUiTestCases:RegisteredAppStoreTransitionUiTest
 */
@Presubmit
@RequiresFlagsEnabled({Flags.FLAG_REGISTERED_APP_STORE, Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED})
public class RegisteredAppStoreTransitionUiTest extends ActivityManagerTestBase {

    // TODO(b/525110645): Tag these tests with the relevant CDD number once the CDD is finalized.

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TEST_PACKAGE_NAME =
            "android.packageinstaller.cts.cuj.registeredappstore";
    private static final ComponentName TEST_ACTIVITY =
            new ComponentName(
                    TEST_PACKAGE_NAME, "android.packageinstaller.cts.cuj.app.MainActivity");

    private static final String GAINED_DIALOG_WINDOW = "RegisteredAppStoreGainedStatusDialog";
    private static final String LOST_DIALOG_WINDOW = "RegisteredAppStoreLostStatusDialog";

    private static final String ALLOWLIST_DEV_NAME = "CTS_Dev";
    private static final String ALLOWLIST_STORE_URL = "https://example.com/store";
    private static final String PLACEHOLDER_PACKAGE_NAME = "com.example.placeholder.store";

    private static final String TEST_APK_DIR = "/data/local/tmp/cts/registeredappstore/";
    private static final String TEST_APK_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreApp.apk";
    private static final String TEST_MISSING_CANDIDATE_APK_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreMissingShowAppInfoApp.apk";

    private RoleManager mRoleManager;

    @Before
    public void setUp() throws Exception {
        mRoleManager = mContext.getSystemService(RoleManager.class);
        // Clear shell allowlist completely and re-add placeholder
        executeShellCommand(
                "cmd allowlist clear-shell-allowlist "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE);
        ensurePlaceholderAllowlistEntry();
        // Uninstall package initially
        uninstallPackage();
    }

    @After
    public void tearDown() throws Exception {
        // Clear shell allowlist completely
        executeShellCommand(
                "cmd allowlist clear-shell-allowlist "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE);
        uninstallPackage();
    }

    @Test
    public void testNoDialogIfAllowlistedBeforeInstall() throws Exception {
        // 1. Allowlist the package first (before installation)
        allowlistPackage(ALLOWLIST_DEV_NAME, ALLOWLIST_STORE_URL);

        // 2. Install the package and wait for role status to update
        executeAndWaitForRoleHolderStatus(this::installPackage, true);

        // 3. Launch activity and assert that no gained warning dialog is displayed
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(GAINED_DIALOG_WINDOW)).isFalse();
    }

    @Test
    public void testTransitionGainedDialogDisplayed() throws Exception {
        // 1. Install package first (unallowlisted)
        installPackage();

        // 2. Allowlist the package and wait for role status to update
        executeAndWaitForRoleHolderStatus(
                () -> allowlistPackage(ALLOWLIST_DEV_NAME, ALLOWLIST_STORE_URL), true);

        // 3. Launch activity and assert the GAINED warning dialog is displayed (using retry loop)
        launchActivityAndAssertWindowDisplayed(GAINED_DIALOG_WINDOW);

        // 4. Dismiss the dialog
        pressBackButton();
        mWmState.waitForWindowSurfaceShown(GAINED_DIALOG_WINDOW, false);

        // 5. Force-stop and relaunch, dialog should NOT display again (transition state cleared)
        forceStopPackage();
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(GAINED_DIALOG_WINDOW)).isFalse();
    }

    @Test
    public void testTransitionLostDialogDisplayed() throws Exception {
        // 1. Allowlist the package first (before installation)
        allowlistPackage(ALLOWLIST_DEV_NAME, ALLOWLIST_STORE_URL);

        // 2. Install package and wait for role status to update
        executeAndWaitForRoleHolderStatus(this::installPackage, true);

        // 3. Disallowlist the package and wait for role status to update
        executeAndWaitForRoleHolderStatus(this::removeTestPackageFromAllowlist, false);

        // 4. Launch activity and assert the LOST warning dialog is displayed (using retry loop)
        launchActivityAndAssertWindowDisplayed(LOST_DIALOG_WINDOW);

        // 5. Dismiss the dialog
        pressBackButton();
        mWmState.waitForWindowSurfaceShown(LOST_DIALOG_WINDOW, false);

        // 6. Force-stop and relaunch, dialog should NOT display again
        forceStopPackage();
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(LOST_DIALOG_WINDOW)).isFalse();
    }

    @Test
    public void testUninstallClearsTransitionState() throws Exception {
        // 1. Install the package (unallowlisted) initially
        installPackage();

        // 2. Allowlist the package and wait for role status to update (role holder = true)
        // This triggers a "gained" transition state in memory
        executeAndWaitForRoleHolderStatus(
                () -> allowlistPackage(ALLOWLIST_DEV_NAME, ALLOWLIST_STORE_URL), true);

        // 3. Uninstall the package (this should clear the cached "gained" transition state)
        uninstallPackage();

        // 4. Install the package again (unallowlisted)
        installPackage();

        // 5. Launch activity and assert that NO warning dialog is displayed
        // If uninstall failed to clear the gained status, it would still show the gained dialog.
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(GAINED_DIALOG_WINDOW)).isFalse();
    }

    @Test
    public void testUpdateGainsCandidateDisplaysGainedDialog() throws Exception {
        // 1. Allowlist the package first
        allowlistPackage(ALLOWLIST_DEV_NAME, ALLOWLIST_STORE_URL);

        // 2. Install missing candidate version initially (does NOT qualify for role)
        installMissingCandidatePackage();

        // 3. Launch activity and assert NO warning dialog is displayed
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(GAINED_DIALOG_WINDOW)).isFalse();

        // 4. Update the package to the qualified version and wait for role status to update (gains
        // role)
        executeAndWaitForRoleHolderStatus(this::installPackage, true);

        // 5. Force-stop and launch activity, assert GAINED warning dialog is displayed
        forceStopPackage();
        launchActivityAndAssertWindowDisplayed(GAINED_DIALOG_WINDOW);

        // 6. Dismiss dialog and verify transition state is cleared on relaunch
        pressBackButton();
        mWmState.waitForWindowSurfaceShown(GAINED_DIALOG_WINDOW, false);
        forceStopPackage();
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(GAINED_DIALOG_WINDOW)).isFalse();
    }

    @Test
    public void testUpdateLosesCandidateDisplaysLostDialog() throws Exception {
        // 1. Allowlist the package first
        allowlistPackage(ALLOWLIST_DEV_NAME, ALLOWLIST_STORE_URL);

        // 2. Install qualified version and wait for role status to update (holds role)
        executeAndWaitForRoleHolderStatus(this::installPackage, true);

        // 3. Update the package to the missing candidate version and wait for role status to update
        // (loses role)
        executeAndWaitForRoleHolderStatus(this::installMissingCandidatePackage, false);

        // 4. Force-stop and launch activity, assert LOST warning dialog is displayed
        forceStopPackage();
        launchActivityAndAssertWindowDisplayed(LOST_DIALOG_WINDOW);

        // 5. Dismiss dialog and verify transition state is cleared on relaunch
        pressBackButton();
        mWmState.waitForWindowSurfaceShown(LOST_DIALOG_WINDOW, false);
        forceStopPackage();
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(LOST_DIALOG_WINDOW)).isFalse();
    }

    @Test
    public void testTransitionGainedDialog_suppressedWhenRegionNotSupported() throws Exception {
        // 1. Install package first (unallowlisted)
        installPackage();

        // 2. Allowlist the package and wait for role status to update
        executeAndWaitForRoleHolderStatus(
                () -> allowlistPackage(ALLOWLIST_DEV_NAME, ALLOWLIST_STORE_URL), true);

        // 3. Set region support to false
        setRegionSupported(false);

        // 4. Launch activity and assert NO warning dialog is displayed
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(GAINED_DIALOG_WINDOW)).isFalse();

        // 5. Restore region support to true
        setRegionSupported(true);

        // 6. Force stop and relaunch, assert GAINED warning dialog is now displayed
        forceStopPackage();
        launchActivityAndAssertWindowDisplayed(GAINED_DIALOG_WINDOW);

        // 7. Dismiss the dialog and verify state cleared on subsequent launch
        pressBackButton();
        mWmState.waitForWindowSurfaceShown(GAINED_DIALOG_WINDOW, false);
        forceStopPackage();
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(GAINED_DIALOG_WINDOW)).isFalse();
    }

    @Test
    public void testTransitionLostDialog_suppressedWhenRegionNotSupported() throws Exception {
        // 1. Allowlist the package first (before installation)
        allowlistPackage(ALLOWLIST_DEV_NAME, ALLOWLIST_STORE_URL);

        // 2. Install package and wait for role status to update
        executeAndWaitForRoleHolderStatus(this::installPackage, true);

        // 3. Disallowlist the package and wait for role status to update
        executeAndWaitForRoleHolderStatus(this::removeTestPackageFromAllowlist, false);

        // 4. Set region support to false
        setRegionSupported(false);

        // 5. Launch activity and assert NO warning dialog is displayed
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(LOST_DIALOG_WINDOW)).isFalse();

        // 6. Restore region support to true
        setRegionSupported(true);

        // 7. Force stop and relaunch, assert LOST warning dialog is now displayed
        forceStopPackage();
        launchActivityAndAssertWindowDisplayed(LOST_DIALOG_WINDOW);

        // 8. Dismiss the dialog and verify state cleared on subsequent launch
        pressBackButton();
        mWmState.waitForWindowSurfaceShown(LOST_DIALOG_WINDOW, false);
        forceStopPackage();
        launchActivity(TEST_ACTIVITY);
        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
        assertThat(mWmState.isWindowSurfaceShown(LOST_DIALOG_WINDOW)).isFalse();
    }

    private void allowlistPackage(String devName, String devUrl) {
        String devNameKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME;
        String devUrlKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL;
        String cmd =
                "cmd allowlist add-packages-with-metadata "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + TEST_PACKAGE_NAME
                        + " "
                        + devNameKey
                        + ":string:"
                        + devName
                        + "\\;"
                        + devUrlKey
                        + ":string:"
                        + devUrl;
        executeShellCommand(cmd);
        executeShellCommand("pm wait-for-handler --timeout 2000");
    }

    private void removeTestPackageFromAllowlist() {
        String cmd =
                "cmd allowlist remove-package "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + TEST_PACKAGE_NAME;
        executeShellCommand(cmd);
        executeShellCommand("pm wait-for-handler --timeout 2000");
    }

    private void forceStopPackage() {
        executeShellCommand("am force-stop " + TEST_PACKAGE_NAME);
        Condition.waitFor(
                "Wait for process " + TEST_PACKAGE_NAME + " to be dead",
                () -> {
                    String output =
                            executeShellCommandAndGetStdout(
                                    "pgrep -f \"^" + TEST_PACKAGE_NAME + "$\"");
                    return output == null || output.trim().isEmpty();
                });
    }

    private void installPackage() {
        executeShellCommand("pm install -r -t -g " + TEST_APK_PATH);
    }

    private void installMissingCandidatePackage() {
        executeShellCommand("pm install -r -t -g " + TEST_MISSING_CANDIDATE_APK_PATH);
    }

    private void uninstallPackage() {
        executeShellCommand("pm uninstall " + TEST_PACKAGE_NAME);
    }

    private void ensurePlaceholderAllowlistEntry() {
        String devNameKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME;
        String devUrlKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL;
        executeShellCommand(
                "cmd allowlist add-packages-with-metadata "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + PLACEHOLDER_PACKAGE_NAME
                        + " "
                        + devNameKey
                        + ":string:PlaceholderDev\\;"
                        + devUrlKey
                        + ":string:https://placeholder.example.com");
        setRegionSupported(true);
    }

    private void setRegionSupported(boolean supported) {
        final String regionKey = AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED;
        executeShellCommand(
                "cmd allowlist add-metadata "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + regionKey
                        + ":boolean:"
                        + supported);

        AllowlistManager allowlistManager = mContext.getSystemService(AllowlistManager.class);
        AllowlistRequest request =
                new AllowlistRequest(AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE, Bundle.EMPTY);

        Condition.waitFor(
                "Wait for AllowlistManager region supported metadata to be " + supported,
                () -> {
                    CompletableFuture<Boolean> future = new CompletableFuture<>();
                    runWithShellPermissionIdentity(
                            () -> {
                                allowlistManager.queryAllowlist(
                                        request,
                                        mContext.getMainExecutor(),
                                        response -> {
                                            if (response != null && response.getData() != null) {
                                                boolean isSupported =
                                                        response.getData()
                                                                .getBoolean(regionKey, false);
                                                future.complete(isSupported == supported);
                                            } else {
                                                future.complete(false);
                                            }
                                        });
                            },
                            android.Manifest.permission.QUERY_ALLOWLIST);
                    try {
                        return future.get(1, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        return false;
                    }
                });

        executeShellCommand("pm wait-for-handler --timeout 2000");
    }

    private void executeAndWaitForRoleHolderStatus(Runnable action, boolean expectedHolder)
            throws Exception {
        runWithShellPermissionIdentity(
                () -> {
                    final CountDownLatch latch = new CountDownLatch(1);
                    final OnRoleHoldersChangedListener listener =
                            (roleName, user) -> {
                                if ("android.app.role.REGISTERED_APP_STORE".equals(roleName)) {
                                    List<String> holders =
                                            mRoleManager.getRoleHoldersAsUser(
                                                    "android.app.role.REGISTERED_APP_STORE",
                                                    mContext.getUser());
                                    boolean isHolder =
                                            holders != null && holders.contains(TEST_PACKAGE_NAME);
                                    if (isHolder == expectedHolder) {
                                        latch.countDown();
                                    }
                                }
                            };

                    mRoleManager.addOnRoleHoldersChangedListenerAsUser(
                            mContext.getMainExecutor(), listener, mContext.getUser());

                    try {
                        action.run();
                        boolean success = latch.await(5, TimeUnit.SECONDS);
                        if (!success) {
                            throw new AssertionError(
                                    "Timeout waiting for ROLE_REGISTERED_APP_STORE status of "
                                            + TEST_PACKAGE_NAME
                                            + " to be "
                                            + expectedHolder);
                        }
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    } finally {
                        mRoleManager.removeOnRoleHoldersChangedListenerAsUser(
                                listener, mContext.getUser());
                    }
                },
                android.Manifest.permission.OBSERVE_ROLE_HOLDERS,
                android.Manifest.permission.MANAGE_ROLE_HOLDERS);

        executeShellCommand("pm wait-for-handler --timeout 2000");
    }

    private void launchActivityAndAssertWindowDisplayed(String windowName) {
        final int maxAttempts = 2;
        for (int i = 1; i <= maxAttempts; i++) {
            launchActivity(TEST_ACTIVITY);
            if (mWmState.waitForWindowSurfaceShown(windowName, true)) {
                return;
            }
            if (i < maxAttempts) {
                // The dialog failed to show, likely because the background handler state
                // update is delayed. Reset the launch state and retry.
                forceStopPackage();
            }
        }
        mWmState.assertWindowDisplayed(windowName);
    }
}
