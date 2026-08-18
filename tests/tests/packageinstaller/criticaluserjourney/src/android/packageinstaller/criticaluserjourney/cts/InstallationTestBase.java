/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.packageinstaller.criticaluserjourney.cts;

import static android.Manifest.permission.INSTALL_PACKAGES;
import static android.app.AppOpsManager.MODE_ALLOWED;
import static android.app.AppOpsManager.MODE_DEFAULT;
import static android.app.AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES;
import static android.app.PendingIntent.FLAG_MUTABLE;
import static android.app.PendingIntent.FLAG_UPDATE_CURRENT;
import static android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK;
import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;
import static android.content.pm.PackageInstaller.EXTRA_STATUS;
import static android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED;
import static android.content.pm.PackageInstaller.STATUS_FAILURE_INVALID;
import static android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION;
import static android.content.pm.PackageInstaller.STATUS_SUCCESS;
import static android.os.allowlist.AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE;
import static android.os.allowlist.AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME;
import static android.os.allowlist.AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL;

import static com.android.compatibility.common.util.SystemUtil.runShellCommand;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.fail;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.IntentSender;
import android.content.pm.PackageInstaller;
import android.graphics.Rect;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.compatibility.common.util.AppOpsUtils;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * The test base to test PackageInstaller Installation CUJs
 */
public class InstallationTestBase extends PackageInstallerCujTestBase {

    private static final String ACTION_LAUNCH_INSTALLER =
            "android.packageinstaller.cts.cuj.installer.action.LAUNCH_INSTALLER";

    private static final String ACTION_REQUEST_INSTALLER =
            "android.packageinstaller.cts.cuj.installer.action.REQUEST_INSTALLER";

    private static final String ACTION_RESPONSE_INSTALLER =
            "android.packageinstaller.cts.cuj.installer.action.RESPONSE_INSTALLER";

    private static final String EXTRA_EVENT = "extra_event";
    private static final String EXTRA_INSTALLER_APK_V2_URI = "extra_installer_apk_v2_uri";
    private static final String EXTRA_TEST_APK_URI = "extra_test_apk_uri";
    private static final String EXTRA_TEST_APK_V2_URI = "extra_test_apk_v2_uri";
    private static final String EXTRA_TEST_REGISTERED_APP_STORE_APK_URI =
            "extra_test_registered_app_store_apk_uri";
    private static final String EXTRA_TEST_REGISTERED_APP_STORE_MISSING_PERMISSION_APK_URI =
            "extra_test_registered_app_store_missing_permission_apk_uri";
    private static final String EXTRA_TEST_NO_LAUNCHER_ACTIVITY_APK_URI =
            "extra_test_no_launcher_activity_apk_uri";
    private static final String EXTRA_TEST_NO_LAUNCHER_ACTIVITY_APK_V2_URI =
            "extra_test_no_launcher_activity_apk_v2_uri";
    private static final String EXTRA_EMPTY_TEST_APK_URI = "extra_empty_test_apk_uri";
    private static final String EXTRA_EMPTY_TEST_APK_V2_URI = "extra_empty_test_apk_v2_uri";
    private static final String EXTRA_TEST_PACKAGE_NAME = "extra_test_package_name";

    private static final String EXTRA_IS_UPDATE = "extra_is_update";
    private static final String EXTRA_NO_LAUNCHER_ACTIVITY_TEST_APP =
            "extra_no_launcher_activity_test_app";
    private static final String EXTRA_USE_TEST_APP = "extra_use_test_app";
    private static final String EXTRA_USE_REGISTERED_APP_STORE_APP =
            "extra_use_registered_app_store_app";
    private static final String EXTRA_USE_REGISTERED_APP_STORE_MISSING_PERMISSION_APP =
            "extra_use_registered_app_store_missing_permission_app";
    private static final String EXTRA_NEW_TASK = "extra_new_task";

    private static final int EVENT_REQUEST_INSTALLER_CLEAN_UP = -1;
    private static final int EVENT_REQUEST_INSTALLER_SESSION = 0;
    private static final int EVENT_REQUEST_INSTALLER_INTENT = 1;
    private static final int EVENT_REQUEST_INSTALLER_INTENT_FOR_RESULT = 2;
    private static final int EVENT_REQUEST_INSTALLER_INTENT_WITH_PACKAGE_URI = 3;
    private static final int EVENT_REQUEST_INSTALLER_INTENT_WITH_PACKAGE_URI_FOR_RESULT = 4;
    private static final int EVENT_REQUEST_INSTALLER_INTENT_WITH_ACTION_VIEW = 5;
    private static final int EVENT_REQUEST_INSTALLER_SESSION_MULTI_PACKAGE = 6;

    private static final int STATUS_CUJ_INSTALLER_READY = 1000;
    private static final int STATUS_CUJ_INSTALLER_START_ACTIVITY_READY = 1001;

    private static final long INSTALLER_APK_V2_VERSION = 2;
    private static final String REGISTERED_APP_STORE_APK_NAME =
            "CtsInstallerCujTestRegisteredAppStoreApp.apk";
    private static final String REGISTERED_APP_STORE_MISSING_PERMISSION_APK_NAME =
            "CtsInstallerCujTestRegisteredAppStoreMissingPermissionApp.apk";

    private static InstallerResponseReceiver sInstallerResponseReceiver;
    private static String sToggleLabel = null;

    @BeforeClass
    public static void setUpInstallationClass() throws Exception {
        copyTestFiles();

        sInstallerResponseReceiver = new InstallerResponseReceiver();
        getContext().registerReceiver(sInstallerResponseReceiver,
                new IntentFilter(ACTION_RESPONSE_INSTALLER), Context.RECEIVER_EXPORTED);
    }

    @Before
    @Override
    public void setup() throws Exception {
        super.setup();

        sInstallerResponseReceiver.resetResult();

        if (!isInstalledAndVerifyVersionCode(INSTALLER_PACKAGE_NAME, 1)) {
            uninstallInstallerPackage();
            installPackage(INSTALLER_APK_NAME);
            assertThat(isInstalled(INSTALLER_PACKAGE_NAME)).isTrue();
        } else {
            AppOpsUtils.setOpMode(INSTALLER_PACKAGE_NAME, OPSTR_REQUEST_INSTALL_PACKAGES,
                    MODE_DEFAULT);
        }
        startInstallerActivity();

        waitForUiIdle();
        assertCUJInstallerReady();
    }

    @After
    @Override
    public void tearDown() throws Exception {
        requestInstallerCleanUp();
        super.tearDown();
    }

    @AfterClass
    public static void tearDownInstallationClass() throws Exception {
        uninstallInstallerPackage();
        sInstallerResponseReceiver.unregisterReceiver(getContext());
        sInstallerResponseReceiver = null;
    }

    /**
     * Grant the REQUEST_INSTALL_PACKAGES AppOps permission to the CUJ Installer.
     */
    public static void grantRequestInstallPackagesPermission() throws Exception {
        AppOpsUtils.setOpMode(INSTALLER_PACKAGE_NAME, OPSTR_REQUEST_INSTALL_PACKAGES,
                MODE_ALLOWED);
    }

    public static final String ALLOWLIST_DEVELOPER_NAME = "CTS_Developer";
    public static final String ALLOWLIST_STORE_URL = "https://example.com/store";
    public static final String PLACEHOLDER_ALLOWLIST_PACKAGE_NAME =
            "android.packageinstaller.cts.cuj.placeholder";

    /** Allowlists a package as a registered app store using the default developer name and URL. */
    public static void allowlistRegisteredAppStorePackage(String packageName) {
        allowlistRegisteredAppStorePackage(
                packageName, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
    }

    /** Allowlists a package as a registered app store with specified developer metadata. */
    public static void allowlistRegisteredAppStorePackage(
            String packageName, String devName, String devUrl) {
        String cmd =
                "cmd allowlist add-packages-with-metadata "
                        + ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + packageName
                        + " "
                        + METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME
                        + ":string:"
                        + devName
                        + "\\;"
                        + METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL
                        + ":string:"
                        + devUrl;
        runShellCommand(cmd);
        runShellCommand("pm wait-for-handler --timeout 2000");
    }

    /** Removes a package from the shell allowlist for registered app stores. */
    public static void removeAllowlistRegisteredAppStorePackage(String packageName) {
        String cmd =
                "cmd allowlist remove-package " + ALLOWLIST_ID_REGISTERED_STORE + " " + packageName;
        runShellCommand(cmd);
        runShellCommand("pm wait-for-handler --timeout 2000");
    }

    /**
     * Ensures that at least one placeholder entry exists in the shell allowlist. When the shell allowlist
     * is completely empty, AllowlistService falls back to using the default system allowlist.
     * Adding a placeholder entry keeps the shell override active so that non-allowlisted packages under
     * test can be verified as not allowlisted.
     */
    public static void ensurePlaceholderAllowlistEntry() {
        allowlistRegisteredAppStorePackage(
                PLACEHOLDER_ALLOWLIST_PACKAGE_NAME,
                "PlaceholderDev",
                "https://placeholder.example.com");
    }

    /** Clears all shell allowlist entries for registered app stores. */
    public static void clearShellAllowlist() {
        runShellCommand("cmd allowlist clear-shell-allowlist " + ALLOWLIST_ID_REGISTERED_STORE);
    }

    /** Deny the REQUEST_INSTALL_PACKAGES AppOps permission to the CUJ Installer. */
    public static void denyRequestInstallPackagesPermission() throws Exception {
        AppOpsUtils.setOpMode(INSTALLER_PACKAGE_NAME, OPSTR_REQUEST_INSTALL_PACKAGES, MODE_DEFAULT);
    }

    private static void copyTestFiles() throws Exception {
        copyTestFile(INSTALLER_APK_V2_NAME);
        copyTestFile(REGISTERED_APP_STORE_APK_NAME);
        copyTestFile(REGISTERED_APP_STORE_MISSING_PERMISSION_APK_NAME);
        copyTestFile(TEST_APK_NAME);
        copyTestFile(TEST_APK_V2_NAME);
        copyTestFile(TEST_NO_LAUNCHER_ACTIVITY_APK_NAME);
        copyTestFile(TEST_NO_LAUNCHER_ACTIVITY_APK_V2_NAME);
        copyTestFile(EMPTY_TEST_APK_NAME);
        copyTestFile(EMPTY_TEST_APK_V2_NAME);
    }

    private static void copyTestFile(@NonNull String testApkName) throws Exception {
        final File dstFile = new File(getContext().getFilesDir(), testApkName);
        if (!dstFile.exists()) {
            final File apkFile = new File(TEST_APK_LOCATION, testApkName);
            copyFile(apkFile, dstFile);
        }
    }

    private static void copyFile(File src, File dst) throws Exception {
        try (InputStream source = new FileInputStream(src);
                OutputStream target = new FileOutputStream(dst)) {
            byte[] buffer = new byte[1024];
            for (int len = source.read(buffer); len > 0; len = source.read(buffer)) {
                target.write(buffer, 0, len);
            }
        }
    }

    private static void getFileUriAndUpdateIntent(@NonNull String testApkName,
            @NonNull String extraKey, @NonNull Intent intent) {
        final Context context = getContext();
        final File apkFile = new File(context.getFilesDir(), testApkName);
        final String contentAuthority = context.getPackageName() + AUTHORITY_NAME;
        final Uri testApkUri = FileProvider.getUriForFile(context, contentAuthority, apkFile);
        intent.putExtra(extraKey, testApkUri.toString());

        // grant read uri permission to the installer
        context.grantUriPermission(INSTALLER_PACKAGE_NAME, testApkUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    private static void startInstallerActivity() {
        final Intent intent = new Intent();
        intent.setPackage(INSTALLER_PACKAGE_NAME);
        intent.setFlags(FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK);
        intent.setAction(ACTION_LAUNCH_INSTALLER);
        intent.putExtra(EXTRA_TEST_PACKAGE_NAME, getContext().getPackageName());

        getFileUriAndUpdateIntent(TEST_APK_NAME, EXTRA_TEST_APK_URI, intent);
        getFileUriAndUpdateIntent(TEST_APK_V2_NAME, EXTRA_TEST_APK_V2_URI, intent);
        getFileUriAndUpdateIntent(INSTALLER_APK_V2_NAME, EXTRA_INSTALLER_APK_V2_URI, intent);
        getFileUriAndUpdateIntent(
                REGISTERED_APP_STORE_APK_NAME, EXTRA_TEST_REGISTERED_APP_STORE_APK_URI, intent);
        getFileUriAndUpdateIntent(
                REGISTERED_APP_STORE_MISSING_PERMISSION_APK_NAME,
                EXTRA_TEST_REGISTERED_APP_STORE_MISSING_PERMISSION_APK_URI,
                intent);
        getFileUriAndUpdateIntent(TEST_NO_LAUNCHER_ACTIVITY_APK_NAME,
                EXTRA_TEST_NO_LAUNCHER_ACTIVITY_APK_URI, intent);
        getFileUriAndUpdateIntent(
                TEST_NO_LAUNCHER_ACTIVITY_APK_V2_NAME,
                EXTRA_TEST_NO_LAUNCHER_ACTIVITY_APK_V2_URI,
                intent);
        getFileUriAndUpdateIntent(EMPTY_TEST_APK_NAME, EXTRA_EMPTY_TEST_APK_URI, intent);
        getFileUriAndUpdateIntent(EMPTY_TEST_APK_V2_NAME, EXTRA_EMPTY_TEST_APK_V2_URI, intent);

        getContext().startActivity(intent);
    }

    private static void requestInstallerCleanUp() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_CLEAN_UP)
                        .build();
        sendRequestInstallerBroadcast(params);
    }

    private static void startInstallationViaPackageInstallerSessionWithPermission(
            String apkName) throws Exception {
        final PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(TEST_APP_PACKAGE_NAME);
        final PackageInstaller packageInstaller = getPackageManager().getPackageInstaller();

        try {
            getInstrumentation().getUiAutomation().adoptShellPermissionIdentity(INSTALL_PACKAGES);
            final int sessionId = packageInstaller.createSession(params);
            final PackageInstaller.Session session = packageInstaller.openSession(sessionId);
            final File apkFile = new File(TEST_APK_LOCATION, apkName);
            try (OutputStream os = session.openWrite("base.apk", 0, apkFile.length());
                    InputStream is = new FileInputStream(apkFile)) {
                writeFullStream(is, os);
            }

            final InstallResultReceiver installResultReceiver = new InstallResultReceiver();
            try {
                session.commit(installResultReceiver.getIntentSender(getContext()));
                assertThat(installResultReceiver.getInstallResult()).isEqualTo(STATUS_SUCCESS);
            } finally {
                installResultReceiver.unregisterReceiver(getContext());
            }
        } finally {
            getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
        }
    }

    private static void writeFullStream(InputStream inputStream, OutputStream outputStream)
            throws IOException {
        byte[] buffer = new byte[1024];
        int length;
        while ((length = inputStream.read(buffer)) != -1) {
            outputStream.write(buffer, 0, length);
        }
    }

    /**
     * Start the installation via PackageInstaller.Session APIs with granting INSTALL_PACKAGES
     * permission
     */
    public static void startInstallationViaPackageInstallerSessionWithPermission()
            throws Exception {
        startInstallationViaPackageInstallerSessionWithPermission(TEST_APK_NAME);
    }

    /**
     * Start the installation to update the test apk from version 1 to version 2 via
     * PackageInstaller.Session APIs with granting INSTALL_PACKAGES permission
     */
    public static void startInstallationUpdateViaPackageInstallerSessionWithPermission()
            throws Exception {
        startInstallationViaPackageInstallerSessionWithPermission(TEST_APK_V2_NAME);
    }

    /**
     * Start the installation via PackageInstaller.Session APIs.
     */
    public static void startInstallationViaPackageInstallerSession() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_SESSION)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertInstallPendingUserAction();
    }

    /** Start the app distributor installation via PackageInstaller.Session APIs. */
    public static void startInstallationViaPackageInstallerSessionWithRegisteredAppStore()
            throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_SESSION)
                        .setUseRegisteredAppStoreApp(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertInstallPendingUserAction();
    }

    /** Start the app distributor installation with missing permission. */
    public static void
            startInstallationViaPackageInstallerSessionWithRegisteredAppStoreMissingPermission()
                    throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_SESSION)
                        .setUseRegisteredAppStoreMissingPermissionApp(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertInstallPendingUserAction();
    }

    /**
     * Start the installation to update the test apk from version 1 to version 2 via
     * PackageInstaller.Session APIs.
     */
    public static void startInstallationUpdateViaPackageInstallerSession() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_SESSION)
                        .setUpdate(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertInstallPendingUserAction();
    }

    /**
     * Start the installation via startActivity with ACTION_VIEW.
     */
    public static void startInstallationViaIntentActionView() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT_WITH_ACTION_VIEW)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /**
     * Start the installation to update the test apk from version 1 to version 2
     * via startActivity with ACTION_VIEW.
     */
    public static void startInstallationUpdateViaIntentActionView() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT_WITH_ACTION_VIEW)
                        .setUpdate(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /**
     * Start the installation via startActivity with ACTION_INSTALL_PACKAGE
     */
    public static void startInstallationViaIntent() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /** Start the app distributor installation via Intent APIs. */
    public static void startInstallationViaIntentWithRegisteredAppStore() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT)
                        .setUseRegisteredAppStoreApp(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /** Start the app distributor installation with missing permission via Intent APIs. */
    public static void startInstallationViaIntentWithRegisteredAppStoreMissingPermission()
            throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT)
                        .setUseRegisteredAppStoreMissingPermissionApp(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /**
     * Start the installation to update the test apk from version 1 to version 2
     * via startActivity with ACTION_INSTALL_PACKAGE
     */
    public static void startInstallationUpdateViaIntent() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT)
                        .setUpdate(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /**
     * Start the installation via startActivity with Package uri.
     */
    public static void startInstallationViaIntentWithPackageUri() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT_WITH_PACKAGE_URI)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /**
     * Start the installation with the test apk that has no launcher activity via startActivity
     * with ACTION_INSTALL_PACKAGE
     */
    public static void startNoLauncherActivityInstallationViaIntent() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT)
                        .setUseTestApp(false)
                        .setNoLauncherActivityTestApp(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /**
     * Start the installation to update the test apk that has no launcher activity from version 1
     * to version 2 via startActivity with ACTION_INSTALL_PACKAGE
     */
    public static void startNoLauncherActivityInstallationUpdateViaIntent() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT)
                        .setUseTestApp(false)
                        .setUpdate(true)
                        .setNoLauncherActivityTestApp(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /**
     * Start the installation via startActivityForResult.
     */
    public static void startInstallationViaIntentForResult() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT_FOR_RESULT)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /**
     * Start the installation to update the test apk from version 1 to version 2
     * via startActivityForResult.
     */
    public static void startInstallationUpdateViaIntentForResult() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT_FOR_RESULT)
                        .setUpdate(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /**
     * Start the installation via startActivityForResult with Package uri.
     */
    public static void startInstallationViaIntentWithPackageUriForResult() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT_WITH_PACKAGE_URI_FOR_RESULT)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    private static class RequestInstallerBroadcastParams {
        final int mEvent;
        final boolean mUseTestApp;
        final boolean mUpdate;
        final boolean mIsNoLauncherActivityTestApp;
        final boolean mNewTask;
        final boolean mUseRegisteredAppStoreApp;
        final boolean mUseRegisteredAppStoreMissingPermissionApp;

        private RequestInstallerBroadcastParams(Builder builder) {
            this.mEvent = builder.mEvent;
            this.mUseTestApp = builder.mUseTestApp;
            this.mUpdate = builder.mUpdate;
            this.mIsNoLauncherActivityTestApp = builder.mIsNoLauncherActivityTestApp;
            this.mNewTask = builder.mNewTask;
            this.mUseRegisteredAppStoreApp = builder.mUseRegisteredAppStoreApp;
            this.mUseRegisteredAppStoreMissingPermissionApp =
                    builder.mUseRegisteredAppStoreMissingPermissionApp;
        }

        // Builder Class
        static class Builder {
            private int mEvent;
            private boolean mUseTestApp = true;
            private boolean mUpdate = false;
            private boolean mIsNoLauncherActivityTestApp = false;
            private boolean mNewTask = false;
            private boolean mUseRegisteredAppStoreApp = false;
            private boolean mUseRegisteredAppStoreMissingPermissionApp = false;

            Builder setEvent(int event) {
                this.mEvent = event;
                return this;
            }

            Builder setUseTestApp(boolean useTestApp) {
                this.mUseTestApp = useTestApp;
                return this;
            }

            Builder setUpdate(boolean update) {
                this.mUpdate = update;
                return this;
            }

            Builder setNoLauncherActivityTestApp(boolean isNoLauncherActivityTestApp) {
                this.mIsNoLauncherActivityTestApp = isNoLauncherActivityTestApp;
                return this;
            }

            Builder setNewTask(boolean newTask) {
                this.mNewTask = newTask;
                return this;
            }

            Builder setUseRegisteredAppStoreApp(boolean useRegisteredAppStoreApp) {
                this.mUseRegisteredAppStoreApp = useRegisteredAppStoreApp;
                return this;
            }

            Builder setUseRegisteredAppStoreMissingPermissionApp(
                    boolean useRegisteredAppStoreMissingPermissionApp) {
                this.mUseRegisteredAppStoreMissingPermissionApp =
                        useRegisteredAppStoreMissingPermissionApp;
                return this;
            }

            RequestInstallerBroadcastParams build() {
                return new RequestInstallerBroadcastParams(this);
            }
        }
    }

    /**
     * Start the installation to update the installer app from version 1 to version 2
     * via startActivity with ACTION_INSTALL_PACKAGE
     */
    public static void startInstallerUpdateItselfViaIntent() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_INTENT)
                        .setUseTestApp(false)
                        .setUpdate(true)
                        .setNewTask(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertCUJInstallerStartActivityReady();
    }

    /**
     * Start the installation to update the installer itself from version 1 to version 2 via
     * PackageInstaller.Session APIs.
     */
    public static void startInstallerUpdateItselfViaPackageInstallerSession() throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_SESSION)
                        .setUseTestApp(false)
                        .setUpdate(true)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertInstallPendingUserAction();
    }

    /** Start a multi-package installation using the PackageInstaller.Session APIs. */
    public static void startMultiPackageInstallViaPackageInstallerSession(boolean isUpdate)
            throws Exception {
        RequestInstallerBroadcastParams params =
                new RequestInstallerBroadcastParams.Builder()
                        .setEvent(EVENT_REQUEST_INSTALLER_SESSION_MULTI_PACKAGE)
                        .setUseTestApp(true)
                        .setUpdate(isUpdate)
                        .build();
        sendRequestInstallerBroadcast(params);
        assertInstallPendingUserAction();
    }

    private static void sendRequestInstallerBroadcast(RequestInstallerBroadcastParams params)
            throws Exception {
        final Intent intent = new Intent(ACTION_REQUEST_INSTALLER);
        intent.setPackage(INSTALLER_PACKAGE_NAME);
        intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        intent.putExtra(EXTRA_EVENT, params.mEvent);
        intent.putExtra(EXTRA_USE_TEST_APP, params.mUseTestApp);
        intent.putExtra(EXTRA_USE_REGISTERED_APP_STORE_APP, params.mUseRegisteredAppStoreApp);
        intent.putExtra(
                EXTRA_USE_REGISTERED_APP_STORE_MISSING_PERMISSION_APP,
                params.mUseRegisteredAppStoreMissingPermissionApp);
        intent.putExtra(EXTRA_IS_UPDATE, params.mUpdate);
        intent.putExtra(EXTRA_NO_LAUNCHER_ACTIVITY_TEST_APP, params.mIsNoLauncherActivityTestApp);
        intent.putExtra(EXTRA_NEW_TASK, params.mNewTask);

        // Reset the installer response here to avoid unexpected result being received after
        // the previous resetting the result E.g. the test installer activity was relaunched
        sInstallerResponseReceiver.resetResult();
        getContext().sendBroadcast(intent);
    }

    private static int getInstallerResponseResult() throws Exception {
        return sInstallerResponseReceiver.getInstallerResponseResult();
    }

    /**
     * Assert the install status is Activity#RESULT_OK).
     */
    public static void assertInstallerResponseActivityResultOK() throws Exception {
        assertThat(getInstallerResponseResult()).isEqualTo(Activity.RESULT_OK);
        sInstallerResponseReceiver.resetResult();
    }

    /**
     * Assert the install status is Activity#RESULT_CANCELED.
     */
    public static void assertInstallerResponseActivityResultCanceled() throws Exception {
        assertThat(getInstallerResponseResult()).isEqualTo(Activity.RESULT_CANCELED);
        sInstallerResponseReceiver.resetResult();
    }

    /**
     * Assert the install status is PackageInstaller#STATUS_SUCCESS.
     */
    public static void assertInstallSuccess() throws Exception {
        assertThat(getInstallerResponseResult()).isEqualTo(STATUS_SUCCESS);
        sInstallerResponseReceiver.resetResult();
    }

    /**
     * Assert the install status is PackageInstaller#STATUS_FAILURE_ABORTED.
     */
    public static void assertInstallFailureAborted() throws Exception {
        assertThat(getInstallerResponseResult()).isEqualTo(STATUS_FAILURE_ABORTED);
        sInstallerResponseReceiver.resetResult();
    }

    private static void assertInstallPendingUserAction() throws Exception {
        assertThat(getInstallerResponseResult()).isEqualTo(STATUS_PENDING_USER_ACTION);
        sInstallerResponseReceiver.resetResult();
    }

    private static void assertCUJInstallerReady() throws Exception {
        assertThat(getInstallerResponseResult()).isEqualTo(STATUS_CUJ_INSTALLER_READY);
        sInstallerResponseReceiver.resetResult();
    }

    private static void assertCUJInstallerStartActivityReady() throws Exception {
        assertThat(getInstallerResponseResult()).isEqualTo(
                STATUS_CUJ_INSTALLER_START_ACTIVITY_READY);
        sInstallerResponseReceiver.resetResult();
    }

    private static void assertInstallerNotInstalled() {
        assertThat(isInstallerInstalled()).isFalse();
    }

    /**
     * Assert the installer that is the version 1 is installed.
     */
    public static void assertInstallerInstalled() {
        assertThat(isInstallerInstalled()).isTrue();
    }

    private static void allowInstallIfVerificationDialogExists() throws Exception {
        final Pattern morePattern = Pattern.compile(BUTTON_MORE_DETAILS_LABEL,
                Pattern.CASE_INSENSITIVE);
        UiObject2 more =
                findObject(By.text(morePattern), /* checkNull= */ false, /* timeoutMs= */ 2 * 1000);
        if (more != null) {
            // Click the parent layout (more_details_clickable_layout) instead of the text view
            // to ensure a larger touch target that directly receives the click event.
            more.getParent().click();
            waitForUiIdle();

            BySelector installWithoutScanningSelector = By.textContains(
                    BUTTON_INSTALL_WITHOUT_SCANNING_LABEL);
            UiObject2 installAnyway = findObject(installWithoutScanningSelector,
                    /* checkNull= */ false);
            if (installAnyway != null) {
                Rect rect = installAnyway.getVisibleBounds();
                getUiDevice().click(rect.left, rect.bottom - 10);
                // wait for the dialog disappear
                waitUntilObjectGone(installWithoutScanningSelector);
            }
        }
        waitForUiIdle();
    }

    /**
     * Assert the Install button of the install dialog exists.
     */
    private static void assertInstallButton() throws Exception {
        findPackageInstallerObject(BUTTON_INSTALL_LABEL);
    }

    /**
     * Assert the Update button of the install dialog exists.
     */
    private static void assertUpdateButton() throws Exception {
        findPackageInstallerObject(BUTTON_UPDATE_LABEL);
    }

    /**
     * Assert the Update anyway button of the install dialog exists.
     */
    private static void assertUpdateAnywayButton() throws Exception {
        findPackageInstallerObject(BUTTON_UPDATE_ANYWAY_LABEL);
    }

    private static void assertOkButton() throws Exception {
        findPackageInstallerObject(BUTTON_OK_LABEL);
    }

    private static void assertCloseButton() throws Exception {
        findPackageInstallerObject(BUTTON_CLOSE_LABEL);
    }

    private static void assertInstallWithoutVerifyingButton() throws Exception {
        findPackageInstallerObject(BUTTON_INSTALL_WITHOUT_VERIFYING_LABEL);
    }

    private static void assertUpdateWithoutVerifyingButton() throws Exception {
        findPackageInstallerObject(BUTTON_UPDATE_WITHOUT_VERIFYING_LABEL);
    }

    /**
     * Assert the install dialog for installing the test app.
     */
    public static void assertTestAppInstallDialog() throws Exception {
        if (sUsePiaV2) {
            assertTitleIncludes(APP_INSTALL_CONFIRM_LABEL);
        } else {
            assertTitleIsTestAppLabel();
        }
        assertInstallButton();
    }

    /** Assert the install dialog for installing the test app store. */
    public static void assertTestRegisteredAppStoreInstallDialog() throws Exception {
        if (sUsePiaV2) {
            assertTitleIncludes(APP_STORE_INSTALL_CONFIRM_LABEL);
        } else {
            assertTitleIsTestAppLabel();
        }
        assertInstallButton();
    }

    /** Assert the update dialog for updating the test app store. */
    public static void assertTestRegisteredAppStoreUpdateDialog() throws Exception {
        if (sUsePiaV2) {
            assertTitleIncludes(APP_STORE_UPDATE_CONFIRM_LABEL);
        } else {
            assertTitleIsTestAppLabel();
        }
        assertUpdateButton();
    }

    /**
     * Assert the update dialog for installing the test app.
     */
    public static void assertTestAppUpdateDialog() throws Exception {
        if (sUsePiaV2) {
            assertTitleIncludes(APP_UPDATE_CONFIRM_LABEL);
        } else {
            assertTitleIsTestAppLabel();
        }
        assertUpdateButton();
    }

    /**
     * Assert the update anyway dialog for installing the test app.
     */
    public static void assertTestAppUpdateAnywayDialog() throws Exception {
        assertTitleIsTestAppLabel();
        assertContentIncludesInstallerLabel();
        assertUpdateAnywayButton();
    }

    /**
     * Assert the update dialog for updating the installer app.
     */
    public static void assertInstallerUpdateSelfDialog() throws Exception {
        assertTitleIsInstallerLabel();
        assertUpdateButton();
    }

    /**
     * Assert the install success dialog and launch the test app. Assert the label of the test app
     * is {@link #TEST_APP_LABEL}.
     */
    public static void assertInstallSuccessDialogAndLaunchTestApp(boolean isAppUpdating)
            throws Exception {
        assertInstallSuccessDialogAndLaunchApp(TEST_APP_PACKAGE_NAME, TEST_APP_LABEL, isAppUpdating);
    }

    /**
     * Assert the install success dialog and launch the app. Assert the label of the app is {@link
     * #INSTALLER_LABEL}.
     */
    public static void assertInstallSuccessDialogAndLaunchInstallerApp(boolean isAppUpdating)
            throws Exception {
        assertInstallSuccessDialogAndLaunchApp(
                INSTALLER_PACKAGE_NAME, INSTALLER_LABEL, isAppUpdating);
    }

    private static void assertInstallSuccessDialogAndLaunchApp(
            @NonNull String packageName, @NonNull String label, boolean isAppUpdating) throws Exception {
        // Assert the label and Done button exists
        if (sUsePiaV2) {
            if (isAppUpdating) {
                assertTitleIncludes(APP_UPDATED_LABEL);
            } else {
                assertTitleIncludes(APP_INSTALLED_LABEL);
            }
        } else {
            findPackageInstallerObject(By.textContains(APP_INSTALLED_LABEL), /* checkNull= */ true);
        }
        findPackageInstallerObject(BUTTON_DONE_LABEL);

        // Click the Open button to launch the app
        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_OPEN_LABEL));

        // Assert the activity is launched successfully
        findObject(By.text(label).pkg(packageName), /* checkNull= */ true);

        // Press back to leave the app
        pressBack();
    }

    /**
     * Assert the install success dialog for no launcher activity app. There is no OPEN button.
     */
    public static void assertInstallSuccessDialogForNoLauncherActivity(boolean isAppUpdating)
            throws Exception {
        // Assert the label and Done button exists
        if (sUsePiaV2) {
            if (isAppUpdating) {
                assertTitleIncludes(APP_UPDATED_LABEL);
            } else {
                assertTitleIncludes(APP_INSTALLED_LABEL);
            }
        } else {
            findPackageInstallerObject(By.textContains(APP_INSTALLED_LABEL), /* checkNull= */ true);
        }
        findPackageInstallerObject(BUTTON_DONE_LABEL);

        final Pattern namePattern = Pattern.compile(BUTTON_OPEN_LABEL, Pattern.CASE_INSENSITIVE);
        UiObject2 openButton = getUiDevice().findObject(
                getPackageInstallerBySelector(By.text(namePattern)));

        assertThat(openButton).isNull();
    }

    /** Assert the App Not Installed dialog when the installation fails. */
    public static void assertAppNotInstalledDialog() throws Exception {
        assertTitleIsAppNotInstalled();
        assertCloseButton();
    }

    /**
     * Click the Install button and wait for the dialog to disappear. Also allow install if the
     * GPP dialog exists.
     */
    public static void clickInstallButton() throws Exception {
        clickInstallButton(
                /* checkInstallingDialog= */ false,
                /* expectingDeveloperVerificationDialog= */ false);
    }

    /**
     * Same as {@link #clickInstallButton(boolean, boolean)} except that the developer verification
     * dialog is not expected to show.
     */
    public static void clickInstallButton(boolean checkInstallingDialog) throws Exception {
        clickInstallButton(
                checkInstallingDialog, /* expectingDeveloperVerificationDialog= */ false);
    }

    /**
     * Click the Install button and wait for the dialog to disappear. Also allow install if the GPP
     * dialog exists. If {@code checkInstallingDialog} is true, check the Installing dialog.
     * Otherwise, don't check the Installing dialog. E.g. The installation via intent triggers the
     * Installing dialog.
     *
     * <p>If {@code expectingDeveloperVerificationDialog} is true, expect the developer verification
     * dialog, which will be checked in the followup test code. Otherwise, expect the GPP dialog.
     */
    public static void clickInstallButton(
            boolean checkInstallingDialog, boolean expectingDeveloperVerificationDialog)
            throws Exception {
        assertTitleIsTestAppLabel();

        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_INSTALL_LABEL));

        if (checkInstallingDialog) {
            waitForInstallingDialogGone();
        }

        if (!isTestPackageInstalled() && !expectingDeveloperVerificationDialog) {
            // Not expecting developer verification dialog, but expecting package verification
            // dialog.
            allowInstallIfVerificationDialogExists();
        }
    }

    /**
     * Click the Update button and wait for the dialog to disappear. Also allow install if the
     * GPP dialog exists.
     */
    public static void clickUpdateButton() throws Exception {
        clickUpdateButton(/* checkInstallingDialog= */ false);
    }

    /**
     * Click the Update button and wait for the dialog to disappear. Also allow install if the
     * GPP dialog exists. If {@code checkInstallingDialog} is true, check the Installing dialog.
     * Otherwise, don't check the Installing dialog. E.g. The installation via intent triggers
     * the Installing dialog.
     */
    public static void clickUpdateButton(boolean checkInstallingDialog) throws Exception {
        clickUpdateButton(checkInstallingDialog, /* isUpdatedViaPackageUri= */ false);
    }

    /**
     * Same as above except that {@code isUpdatedViaPackageUri} is explicitly set in the parameters.
     */
    public static void clickUpdateButton(
            boolean checkInstallingDialog, boolean isUpdatedViaPackageUri) throws Exception {
        clickUpdateButton(
                checkInstallingDialog,
                isUpdatedViaPackageUri,
                /* expectingDeveloperVerificationDialog= */ false);
    }

    /**
     * Click the Update button, assert the title is {@link #TEST_APP_LABEL} and wait for the dialog
     * to disappear. If {@code checkInstallingDialog} is true, check the Installing dialog.
     * Otherwise, don't check the Installing dialog. E.g. The installation via intent triggers
     * Installing dialog. If {@code isUpdatedViaPackageUri} or {@code
     * expectingDeveloperVerificationDialog}is true, do NOT check the GPP dialog. Otherwise, check
     * the GPP dialog. The installation via intent with package uri doesn't trigger the GPP dialog.
     * For the case with developer verification dialog, GPP dialog will show up later and will be
     * checked after the developer verification dialog.
     */
    public static void clickUpdateButton(
            boolean checkInstallingDialog,
            boolean isUpdatedViaPackageUri,
            boolean expectingDeveloperVerificationDialog)
            throws Exception {
        assertTitleIsTestAppLabel();

        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_UPDATE_LABEL));

        if (checkInstallingDialog) {
            waitForInstallingDialogGone();
        }

        if (!isUpdatedViaPackageUri
                && !isTestPackageVersion2Installed()
                && !expectingDeveloperVerificationDialog) {
            allowInstallIfVerificationDialogExists();
        }
    }

    /**
     * Click the Update anyway button and wait for the dialog to disappear. Also allow install if
     * the GPP dialog exists.
     */
    public static void clickUpdateAnywayButton() throws Exception {
        clickUpdateAnywayButton(/* checkInstallingDialog= */ false);
    }

    /**
     * Click the Update anyway button, assert the title is {@link #TEST_APP_LABEL} and wait for the
     * dialog to disappear. If {@code checkInstallingDialog} is true, check the Installing
     * dialog. Otherwise, don't check the Installing dialog. E.g. The installation via intent
     * triggers Installing dialog.
     */
    private static void clickUpdateAnywayButton(boolean checkInstallingDialog) throws Exception {
        assertTitleIsTestAppLabel();

        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_UPDATE_ANYWAY_LABEL));

        if (checkInstallingDialog) {
            waitForInstallingDialogGone();
        }

        if (!isTestPackageVersion2Installed()) {
            allowInstallIfVerificationDialogExists();
        }
    }

    /**
     * Click the Update button and wait for the dialog to disappear. Also allow install if
     * the GPP dialog exists.
     */
    public static void clickUpdateButtonForInstallerUpdateSelf() throws Exception {
        clickUpdateButtonForInstallerUpdateSelf(/* checkInstallingDialog= */ false);
    }

    /**
     * Click the Update button, assert the title is {@link #INSTALLER_LABEL} and wait for the
     * dialog to disappear. If {@code checkInstallingDialog} is true, check the Installing
     * dialog. Otherwise, don't check the Installing dialog. E.g. The installation via intent
     * triggers Installing dialog.
     */
    private static void clickUpdateButtonForInstallerUpdateSelf(boolean checkInstallingDialog)
            throws Exception {
        assertTitleIsInstallerLabel();

        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_UPDATE_LABEL));

        if (checkInstallingDialog) {
            waitForInstallingDialogGone();
        }

        if (!isInstallerVersion2Installed()) {
            allowInstallIfVerificationDialogExists();
        }
    }

    /**
     * Click the Settings button and wait for the dialog to disappear. Also assert the title of
     * the dialog is {@link #INSTALLER_LABEL}.
     */
    public static void clickSettingsButton() throws Exception {
        if (sUsePiaV2) {
            assertContentIncludesInstallerLabel();
        } else {
            assertTitleIsInstallerLabel();
        }
        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_SETTINGS_LABEL));
    }

    /** Click the Allow once button for unknown source installation. */
    public static void clickAllowOnceButton() throws Exception {
        clickAndWaitForNewWindow(
                findPackageInstallerObject(
                        By.res(Pattern.compile(".*:id/button_allow_once")), true));
    }

    /** Click the Always allow button for unknown source installation. */
    public static void clickAlwaysAllowButton() throws Exception {
        clickAndWaitForNewWindow(
                findPackageInstallerObject(
                        By.res(Pattern.compile(".*:id/button_always_allow")), true));
    }

    /** Click the Don't allow button for unknown source installation. */
    public static void clickDontAllowButton() throws Exception {
        clickAndWaitForNewWindow(
                findPackageInstallerObject(
                        By.res(Pattern.compile(".*:id/button_dont_allow")), true));
    }

    /** Click the OK button and wait for the dialog to disappear. */
    public static void clickOkButton() throws Exception {
        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_OK_LABEL));
    }

    /** Click the Close button and wait for the dialog to disappear. */
    public static void clickCloseButton() throws Exception {
        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_CLOSE_LABEL));
    }

    /** Click the More details button and wait for the dialog to update. */
    public static void clickMoreDetailsButton() throws Exception {
        // Click the parent layout (more_details_clickable_layout) instead of the text view
        // to ensure a larger touch target that directly receives the click event.
        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_MORE_DETAILS).getParent());
    }

    /** Click the Install without verifying button and wait for the dialog to disappear. */
    public static void clickInstallWithoutVerifyingButton(
            boolean isAppUpdating, boolean expectingMoreDialogs) throws Exception {
        if (isAppUpdating) {
            clickAndWaitForNewWindow(
                    findPackageInstallerObject(BUTTON_UPDATE_WITHOUT_VERIFYING_LABEL));
        } else {
            clickAndWaitForNewWindow(
                    findPackageInstallerObject(BUTTON_INSTALL_WITHOUT_VERIFYING_LABEL));
        }
        boolean isInstallFinished =
                isAppUpdating ? isTestPackageVersion2Installed() : isTestPackageInstalled();

        if (!expectingMoreDialogs && !isInstallFinished) {
            // It's possible that GPP dialog will show up after the developer verification dialog
            allowInstallIfVerificationDialogExists();
        }
    }

    /**
     * This method expects that we only need to click the Retry button for {@code retryCount} times
     * and the next developer verification should go through.
     */
    public static void clickRetryButton(int retryCount) throws Exception {
        for (int i = 0; i < retryCount; i++) {
            clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_RETRY_LABEL));
        }
        if (!isTestPackageInstalled()) {
            // It's possible that GPP dialog will show up after the developer verification dialog
            allowInstallIfVerificationDialogExists();
        }
    }

    /**
     * Toggle to grant the AppOps permission REQUEST_INSTALL_PACKAGES to the CUJ Installer.
     */
    public static void toggleToGrantRequestInstallPackagesPermission() throws Exception {
        // Already know which toggle label on the device, find it and click it directly
        if (sToggleLabel != null) {
            clickAndWaitForNewWindow(findObject(sToggleLabel));
            return;
        }

        // Start to find the objects, find the checkable items first
        List<UiObject2> uiObjects = null;
        long endTime = System.currentTimeMillis() + FIND_OBJECT_TIMEOUT_MS;
        while (endTime > System.currentTimeMillis()) {
            try {
                waitForUiIdle();
                uiObjects = getUiDevice().wait(
                        Until.findObjects(By.checkable(true).checked(false)),
                        /* timeout= */ 2 * 1000);
                if (uiObjects == null || uiObjects.isEmpty()) {
                    Log.d(TAG, "Can not find the checkable items, scroll the screen");
                    // Maybe the screen is small. Scroll forward.
                    scrollForward();
                } else {
                    break;
                }
            } catch (Exception ignored) {
                // do nothing
            }
        }

        if (uiObjects == null || uiObjects.isEmpty()) {
            // dump window hierarchy for debug
            dumpWindowHierarchy();
            fail("No toggle to grant permission");
        }

        Log.d(TAG, "The count of checkable objects is " + uiObjects.size());

        // Only one item, find the text object
        if (uiObjects.size() == 1) {
            UiObject2 toggle = uiObjects.get(0);
            logUiObject(toggle);
            UiObject2 text = findAllowFromSourceSiblingTextObject(toggle);
            if (text != null) {
                sToggleLabel = text.getText();
                clickAndWaitForNewWindow(text);
                return;
            }
            clickAndWaitForNewWindow(toggle);
            return;
        }

        UiObject2 text = null;
        for (int i = 0; i < uiObjects.size(); i++) {
            UiObject2 toggle = uiObjects.get(i);
            text = findAllowFromSourceSiblingTextObject(toggle);
            if (text != null) {
                break;
            }
        }
        if (text != null) {
            sToggleLabel = text.getText();
            clickAndWaitForNewWindow(text);
        } else {
            fail("Do NOT find the suitable toggle to grant permission!");
        }
    }

    /**
     * Exit the grant permission settings and wait for it to disappear.
     */
    public static void exitGrantPermissionSettings() throws Exception {
        pressBack();
        waitForUiIdle();
        if (sToggleLabel != null) {
            // wait for exiting the grant permission settings
            waitUntilObjectGone(By.text(sToggleLabel));
        }
    }

    private static void waitForInstallingDialogGone() throws Exception {
        BySelector installingSelector =
                getPackageInstallerBySelector(By.textContains(INSTALLING_LABEL));
        UiObject2 installing = getUiDevice().findObject(installingSelector);
        if (installing != null) {
            waitUntilObjectGone(installingSelector);
        }
    }

    @Nullable
    private static UiObject2 findAllowFromSourceSiblingTextObject(@NonNull UiObject2 uiObject)
            throws Exception {
        UiObject2 parent = uiObject.getParent();
        if (parent == null) {
            // dump window hierarchy for debug
            dumpWindowHierarchy();
            return null;
        }

        // If the child count is 1, it means the parent object only has the uiObject.
        // Try to find the parent's parent that has more than two children.
        while (parent.getChildCount() <= 1) {
            parent = parent.getParent();
            if (parent == null) {
                // dump window hierarchy for debug
                dumpWindowHierarchy();
                return null;
            }
        }

        // Find all TextViews to match the label
        final List<UiObject2> uiObjects = parent.findObjects(By.clazz(TEXTVIEW_WIDGET_CLASSNAME));
        Log.d(TAG, "The count of findSiblingTextObject objects is " + uiObjects.size());
        for (int i = 0; i < uiObjects.size(); i++) {
            UiObject2 uiObject2 = uiObjects.get(i);
            if (uiObject2 != null) {
                logUiObject(uiObject2);
                if (uiObject2.getText() != null) {
                    String label = uiObject2.getText().toLowerCase(Locale.ROOT);
                    if (label.contains(TOGGLE_ALLOW_FROM_LABEL)
                            || label.contains(TOGGLE_ALLOW_PERMISSION_LABEL)
                            || label.contains(TOGGLE_INSTALL_UNKNOWN_APPS_LABEL)
                            || label.contains(TOGGLE_ALLOW_LABEL)) {
                        return uiObject2;
                    }
                }
            }
        }
        // dump window hierarchy for debug
        dumpWindowHierarchy();
        return null;
    }

    private static void uninstallInstallerPackage() {
        uninstallPackage(INSTALLER_PACKAGE_NAME);
    }

    private static boolean isInstallerInstalled() {
        return isInstalled(INSTALLER_PACKAGE_NAME);
    }

    private static boolean isInstallerVersion2Installed() {
        return isInstalledAndVerifyVersionCode(INSTALLER_PACKAGE_NAME,
                INSTALLER_APK_V2_VERSION);
    }

    /**
     * Assert the installer that is the version 2 is installed.
     */
    public static void assertInstallerVersion2Installed() {
        assertThat(isInstallerVersion2Installed()).isTrue();
    }

    /**
     * Wait for the package {@code packageName} to be replaced after executing {@code trigger}.
     */
    public static void waitForPackageReplaced(String packageName, Runnable trigger)
            throws Exception {
        final CompletableFuture<Boolean> future = new CompletableFuture<>();
        final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                Uri data = intent.getData();
                if (data != null && packageName.equals(data.getSchemeSpecificPart())) {
                    Log.i(TAG, "Received ACTION_PACKAGE_REPLACED for " + packageName);
                    future.complete(true);
                }
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_PACKAGE_REPLACED);
        filter.addDataScheme("package");
        getContext().registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);

        try {
            trigger.run();
            assertThat(future.get(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            getContext().unregisterReceiver(receiver);
        }
    }

    /** Assert the developer verification user confirmation dialog has been displayed. */
    public static void assertDeveloperVerificationUserConfirmationDialog(
            boolean isBypassAllowed, boolean isAppUpdating) throws Exception {
        assertOkButton();
        if (isBypassAllowed) {
            clickMoreDetailsButton();
            if (isAppUpdating) {
                assertUpdateWithoutVerifyingButton();
            } else {
                assertInstallWithoutVerifyingButton();
            }
        }
    }

    private static class InstallerResponseReceiver extends BroadcastReceiver {
        private CompletableFuture<Integer> mInstallerResponseResult = new CompletableFuture<>();

        @Override
        public void onReceive(Context context, Intent intent) {
            final int status = intent.getIntExtra(EXTRA_STATUS, -1);
            Log.i(TAG, "InstallerResponseReceiver received status: " + status);
            mInstallerResponseResult.complete(status);
        }

        public void unregisterReceiver(Context context) {
            context.unregisterReceiver(this);
        }
        public int getInstallerResponseResult() throws Exception {
            return mInstallerResponseResult.get(10, TimeUnit.SECONDS);
        }

        public void resetResult() {
            mInstallerResponseResult = new CompletableFuture();
        }
    }

    private static class InstallResultReceiver extends BroadcastReceiver {
        private CompletableFuture<Integer> mInstallResult = new CompletableFuture<>();

        @Override
        public void onReceive(Context context, Intent intent) {
            Log.i(TAG, "InstallResultReceiver Received intent " + prettyPrint(intent));
            mInstallResult.complete(intent.getIntExtra(EXTRA_STATUS, STATUS_FAILURE_INVALID));
        }

        public void unregisterReceiver(Context context) {
            context.unregisterReceiver(this);
        }
        public int getInstallResult() throws Exception {
            return mInstallResult.get(10, TimeUnit.SECONDS);
        }

        public IntentSender getIntentSender(Context context) {
            String action = InstallResultReceiver.class.getName();
            context.registerReceiver(this, new IntentFilter(action),
                    Context.RECEIVER_EXPORTED);
            Intent intent = new Intent(action).setPackage(context.getPackageName())
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            PendingIntent pending = PendingIntent.getBroadcast(context, 0, intent,
                    FLAG_UPDATE_CURRENT | FLAG_MUTABLE);
            return pending.getIntentSender();
        }

        private static String prettyPrint(Intent intent) {
            int sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
            int status = intent.getIntExtra(EXTRA_STATUS,
                    PackageInstaller.STATUS_FAILURE);
            String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            return String.format("%s: {\n"
                    + "sessionId = %d\n"
                    + "status = %d\n"
                    + "message = %s\n"
                    + "}", intent, sessionId, status, message);
        }
    }
}
