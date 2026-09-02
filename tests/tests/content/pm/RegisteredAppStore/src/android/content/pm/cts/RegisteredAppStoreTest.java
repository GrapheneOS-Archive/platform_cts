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

package android.content.pm.cts;

import static android.app.role.RoleManager.ROLE_REGISTERED_APP_STORE;

import static com.android.compatibility.common.util.SystemUtil.runShellCommand;
import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import android.app.AppOpsManager;
import android.app.PendingIntent;
import android.app.role.OnRoleHoldersChangedListener;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageInstaller.InstallInfo;
import android.content.pm.PackageInstaller.RegisteredAppStoreInfo;
import android.content.pm.PackageInstaller.SessionInfo;
import android.content.pm.PackageManager;
import android.content.pm.SigningInfo;
import android.net.Uri;
import android.os.FileUtils;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.UserManager;
import android.os.allowlist.AllowlistManager;
import android.permission.flags.Flags;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.nene.TestApis;
import com.android.compatibility.common.util.PollingCheck;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@RunWith(AndroidJUnit4.class)
@AppModeFull
@RequiresFlagsEnabled({Flags.FLAG_REGISTERED_APP_STORE, Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED})
public class RegisteredAppStoreTest {

    private static final String PACKAGE_NAME_NON_EXISTENT = "com.example.app";
    private static final String DEVELOPER_NAME = "Dev";
    private static final Uri DEVELOPER_URI = Uri.parse("https://example.com");

    private static final String REGISTERED_APP_STORE_PACKAGE_NAME =
            "android.packageinstaller.cts.cuj.registeredappstore";

    private static final String TEST_APK_DIR = "/data/local/tmp/cts/registeredappstore/";
    private static final String TEST_APK_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreApp.apk";
    private static final String TEST_APK_MISSING_PERMISSION_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreMissingPermissionApp.apk";
    private static final String TEST_APK_LOW_TARGET_SDK_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreLowTargetSdkApp.apk";
    private static final String TEST_APK_MISSING_RECEIVER_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreMissingReceiverApp.apk";
    private static final String TEST_APK_MISSING_LAUNCHER_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreMissingLauncherApp.apk";
    private static final String TEST_APK_MISSING_SHOW_APP_INFO_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreMissingShowAppInfoApp.apk";
    private static final String TEST_APK_MISSING_SESSION_DETAILS_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreMissingSessionDetailsApp.apk";
    private static final String TEST_APK_MISSING_POST_NOTIFICATIONS_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreMissingPostNotificationsApp.apk";
    private static final String TEST_APK_MISSING_INSTALL_PERMISSIONS_PATH =
            TEST_APK_DIR + "CtsInstallerCujTestRegisteredAppStoreMissingInstallPermissionsApp.apk";

    private static final String EMPTY_TEST_APP_PACKAGE_NAME =
            "android.packageinstaller.emptytestapp.cts";
    private static final String TEST_EMPTY_APK_PATH = TEST_APK_DIR + "CtsEmptyTestApp.apk";
    private static final String TEST_EMPTY_APK_V2_PATH = TEST_APK_DIR + "CtsEmptyTestAppV2.apk";

    private static final String ARCHIVE_TEST_APP_PACKAGE_NAME =
            "android.packageinstaller.archive.cts.archiveapp";
    private static final String TEST_ARCHIVE_APK_PATH = TEST_APK_DIR + "CtsArchiveTestApp.apk";

    private static final String ACTION_INSTALL_PACKAGE =
            "android.packageinstaller.cts.cuj.registeredappstore.action.INSTALL_PACKAGE";
    private static final String ACTION_INSTALL_RESULT =
            "android.content.pm.cts.registeredappstore.INSTALL_RESULT";
    private static final String ACTION_SESSION_COMMIT_STATUS =
            "android.content.pm.cts.SESSION_COMMIT_STATUS";
    private static final String ACTION_REQUEST_UNARCHIVE =
            "android.packageinstaller.cts.cuj.registeredappstore.action.REQUEST_UNARCHIVE";
    private static final String ACTION_UNARCHIVE_RECEIVED =
            "android.packageinstaller.cts.cuj.registeredappstore.action.UNARCHIVE_RECEIVED";
    private static final String EXTRA_PACKAGE_NAME = "extra_package_name";
    private static final String EXTRA_REQUEST_UPDATE_OWNERSHIP = "extra_request_update_ownership";
    private static final String EXTRA_CALLBACK_ACTION = "extra_callback_action";
    private static final String EXTRA_UNARCHIVE_ID = "extra_unarchive_id";
    private static final String EXTRA_UNARCHIVE_PACKAGE_NAME = "extra_unarchive_package_name";
    private static final String PERMISSION_INSTALL_PACKAGES_AS_REGISTERED_APP_STORE =
            "android.permission.INSTALL_PACKAGES_AS_REGISTERED_APP_STORE";
    private static final String EXTRA_USE_INTENT_INSTALL = "extra_use_intent_install";

    private static final String ALLOWLIST_DEVELOPER_NAME = "CTS_Developer";
    private static final String ALLOWLIST_STORE_URL = "https://example.com/store";

    private static final String DUMMY_PACKAGE_NAME = "com.example.dummy.store";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private PackageInstaller mPackageInstaller;
    private RoleManager mRoleManager;
    private AppOpsManager mAppOpsManager;

    @BeforeClass
    public static void setUpClass() throws Exception {
        runShellCommand(
                "cmd allowlist clear-shell-allowlist "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE);
        ensureDummyAllowlistEntry();
    }

    @AfterClass
    public static void tearDownClass() throws Exception {
        runShellCommand(
                "cmd allowlist clear-shell-allowlist "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE);
    }

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mPackageInstaller = mContext.getPackageManager().getPackageInstaller();
        mRoleManager = mContext.getSystemService(RoleManager.class);
        mAppOpsManager = mContext.getSystemService(AppOpsManager.class);
    }

    @After
    public void tearDown() throws Exception {
        removeAllowlistPackage(REGISTERED_APP_STORE_PACKAGE_NAME);
        uninstallPackage(EMPTY_TEST_APP_PACKAGE_NAME);
        uninstallPackage(ARCHIVE_TEST_APP_PACKAGE_NAME);
        uninstallPackage(REGISTERED_APP_STORE_PACKAGE_NAME);
        runShellCommand("cmd appops reset " + REGISTERED_APP_STORE_PACKAGE_NAME);
        runShellCommand("am force-stop com.android.packageinstaller");
        TestApis.ui().device().pressBack();
    }

    /**
     * Ensures a dummy entry exists in the shell allowlist for the registered store ID. When the
     * shell allowlist for an ID is completely empty, queryAllowlist returns an error status
     * (RESPONSE_STATUS_ERROR_PROVIDER) which prevents system server listeners from processing
     * updates. Keeping a dummy entry ensures the allowlist remains non-empty.
     */
    private static void ensureDummyAllowlistEntry() {
        String devNameKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME;
        String devUrlKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL;
        runShellCommand(
                "cmd allowlist add-packages-with-metadata "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + DUMMY_PACKAGE_NAME
                        + " "
                        + devNameKey
                        + ":string:DummyDev\\;"
                        + devUrlKey
                        + ":string:https://dummy.example.com");
        runShellCommand("pm wait-for-handler --timeout 2000");
    }

    @Test
    public void testGetRegisteredAppStoreInfo_withoutPermission() {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = PACKAGE_NAME_NON_EXISTENT;
        packageInfo.signingInfo = new SigningInfo();
        assertThrows(
                SecurityException.class,
                () -> {
                    mPackageInstaller.getRegisteredAppStoreInfo(packageInfo);
                });
    }

    @Test
    public void testIsInstallingRegisteredAppStore_sessionId_withoutPermission() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mPackageInstaller.isInstallingRegisteredAppStore(SessionInfo.INVALID_ID);
                });
    }

    @Test
    public void testIsInstallingRegisteredAppStore_installInfo_withoutPermission() {
        assertThrows(
                NullPointerException.class,
                () -> {
                    mPackageInstaller.isInstallingRegisteredAppStore(
                            (PackageInstaller.InstallInfo) null);
                });
    }

    @Test
    public void testIsInstallingRegisteredAppStore_nonExistentSession_returnsFalse() {
        boolean isInstalling =
                runWithShellPermissionIdentity(
                        () ->
                                mPackageInstaller.isInstallingRegisteredAppStore(
                                        SessionInfo.INVALID_ID),
                        android.Manifest.permission.GET_REGISTERED_APP_STORE_INFO);
        assertThat(isInstalling).isFalse();
    }

    @Test
    public void testIsInstallingRegisteredAppStore_sessionId_returnsTrue() throws Exception {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(REGISTERED_APP_STORE_PACKAGE_NAME);

        int sessionId = mPackageInstaller.createSession(params);
        try (PackageInstaller.Session session = mPackageInstaller.openSession(sessionId)) {
            try (InputStream in = Files.newInputStream(new File(TEST_APK_PATH).toPath());
                    OutputStream out = session.openWrite("base.apk", 0, -1)) {
                FileUtils.copy(in, out);
                session.fsync(out);
            }

            final CompletableFuture<Integer> statusFuture = new CompletableFuture<>();
            BroadcastReceiver statusReceiver =
                    new BroadcastReceiver() {
                        @Override
                        public void onReceive(Context context, Intent intent) {
                            statusFuture.complete(
                                    intent.getIntExtra(
                                            PackageInstaller.EXTRA_STATUS,
                                            PackageInstaller.STATUS_FAILURE_INVALID));
                        }
                    };
            IntentFilter filter = new IntentFilter(ACTION_SESSION_COMMIT_STATUS);
            mContext.registerReceiver(statusReceiver, filter, Context.RECEIVER_EXPORTED);
            try {
                Intent statusIntent = new Intent(ACTION_SESSION_COMMIT_STATUS);
                statusIntent.setPackage(mContext.getPackageName());
                PendingIntent pendingIntent =
                        PendingIntent.getBroadcast(
                                mContext,
                                sessionId,
                                statusIntent,
                                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                session.commit(pendingIntent.getIntentSender());

                int commitStatus = statusFuture.get(10, TimeUnit.SECONDS);
                assertThat(commitStatus).isEqualTo(PackageInstaller.STATUS_PENDING_USER_ACTION);

                boolean isInstalling =
                        runWithShellPermissionIdentity(
                                () -> mPackageInstaller.isInstallingRegisteredAppStore(sessionId),
                                android.Manifest.permission.GET_REGISTERED_APP_STORE_INFO);
                assertThat(isInstalling).isTrue();
            } finally {
                mContext.unregisterReceiver(statusReceiver);
            }
        } finally {
            mPackageInstaller.abandonSession(sessionId);
        }
    }

    @Test
    public void testIsInstallingRegisteredAppStore_crossUserSession_filtered() throws Exception {
        assumeTrue("Device does not support multiple users", UserManager.supportsMultipleUsers());

        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        try (var user = TestApis.users().createUser().createAndStart()) {
            String output =
                    runShellCommand(
                                    "pm install-create --user "
                                            + user.id()
                                            + " -p "
                                            + REGISTERED_APP_STORE_PACKAGE_NAME
                                            + " -t")
                            .trim();
            int start = output.indexOf('[');
            int end = output.indexOf(']');
            int userSessionId = Integer.parseInt(output.substring(start + 1, end));
            String writeResult =
                    runShellCommand(
                            "pm install-write " + userSessionId + " base.apk " + TEST_APK_PATH);
            assertThat(writeResult).contains("Success");
            try {
                boolean isInstalling =
                        runWithShellPermissionIdentity(
                                () ->
                                        mPackageInstaller.isInstallingRegisteredAppStore(
                                                userSessionId),
                                android.Manifest.permission.GET_REGISTERED_APP_STORE_INFO);
                assertThat(isInstalling).isFalse();
            } finally {
                runShellCommand("pm install-abandon " + userSessionId);
            }
        }
    }

    @Test
    public void testRegisteredAppStoreInfo_parceling() {
        Parcel initParcel = Parcel.obtain();
        initParcel.writeString(DEVELOPER_NAME);
        initParcel.writeTypedObject(DEVELOPER_URI, 0);
        initParcel.setDataPosition(0);
        RegisteredAppStoreInfo original =
                RegisteredAppStoreInfo.CREATOR.createFromParcel(initParcel);
        initParcel.recycle();

        Parcel parcel = Parcel.obtain();
        original.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        RegisteredAppStoreInfo parceled = RegisteredAppStoreInfo.CREATOR.createFromParcel(parcel);
        parcel.recycle();

        assertThat(parceled.getDeveloperName()).isEqualTo(DEVELOPER_NAME);
        assertThat(parceled.getDeveloperUri()).isEqualTo(DEVELOPER_URI);
    }

    @Test
    public void testIsQualifiedRegisteredAppStore_withoutPermission() {
        assertThrows(
                SecurityException.class,
                () -> {
                    mContext.getPackageManager()
                            .isQualifiedRegisteredAppStore(PACKAGE_NAME_NON_EXISTENT);
                });
    }

    @Test
    public void testInstallRegisteredAppStore_withoutAllowlist_roleNotGranted() {
        installPackage(TEST_APK_PATH);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();
    }

    @Test
    public void testInstallRegisteredAppStore_withAllowlist_roleGranted() {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        installPackage(TEST_APK_PATH);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();
    }

    @Test
    public void testIsInstallingRegisteredAppStore_installInfo_returnsTrue() throws Exception {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        installPackage(TEST_APK_PATH);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        File apkFile = new File(TEST_APK_PATH);
        try (ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(apkFile, ParcelFileDescriptor.MODE_READ_ONLY)) {
            InstallInfo installInfo =
                    runWithShellPermissionIdentity(
                            () ->
                                    mPackageInstaller.readInstallInfo(
                                            pfd,
                                            "CtsInstallerCujTestRegisteredAppStoreApp",
                                            PackageManager.GET_SIGNING_CERTIFICATES),
                            android.Manifest.permission.READ_INSTALL_SESSIONS);

            boolean isInstalling =
                    runWithShellPermissionIdentity(
                            () -> mPackageInstaller.isInstallingRegisteredAppStore(installInfo),
                            android.Manifest.permission.GET_REGISTERED_APP_STORE_INFO);

            assertThat(isInstalling).isTrue();
        }
    }

    @Test
    public void testInstallRegisteredAppStore_withAllowlist_butMissingPermission_roleNotGranted() {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        installPackage(TEST_APK_MISSING_PERMISSION_PATH);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();
    }

    @Test
    public void testInstallRegisteredAppStore_withAllowlist_butLowTargetSdk_roleNotGranted() {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        installPackage(TEST_APK_LOW_TARGET_SDK_PATH);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();
    }

    @Test
    public void testInstallRegisteredAppStore_withAllowlist_butMissingReceiver_roleNotGranted() {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        installPackage(TEST_APK_MISSING_RECEIVER_PATH);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();
    }

    @Test
    public void testInstallRegisteredAppStore_withAllowlist_butMissingLauncher_roleNotGranted() {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        installPackage(TEST_APK_MISSING_LAUNCHER_PATH);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();
    }

    @Test
    public void testInstallRegisteredAppStore_withAllowlist_butMissingShowAppInfo_roleNotGranted() {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        installPackage(TEST_APK_MISSING_SHOW_APP_INFO_PATH);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();
    }

    @Test
    public void
            testInstallRegisteredAppStore_withAllowlist_butMissingSessionDetails_roleNotGranted() {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        installPackage(TEST_APK_MISSING_SESSION_DETAILS_PATH);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();
    }

    @Test
    public void
            testInstallRegisteredAppStore_withAllowlist_missingPostNotifications_roleNotGranted() {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        installPackage(TEST_APK_MISSING_POST_NOTIFICATIONS_PATH);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();
    }

    @Test
    public void
            testInstallRegisteredAppStore_withAllowlist_missingInstallPermissions_roleNotGranted() {
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        installPackage(TEST_APK_MISSING_INSTALL_PERMISSIONS_PATH);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();
    }

    @Test
    public void testRemoveAllowlistRegisteredAppStore_removesFromAllowlist_roleIsRevoked()
            throws Exception {
        // 1. Allowlist the package
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);

        // 2. Install the package
        installPackage(TEST_APK_PATH);

        // 3. Verify it holds the role
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 4. Setup a listener for role changes while holding OBSERVE_ROLE_HOLDERS
        runWithShellPermissionIdentity(
                () -> {
                    final CountDownLatch latch = new CountDownLatch(1);
                    final OnRoleHoldersChangedListener listener =
                            (roleName, user) -> {
                                if (ROLE_REGISTERED_APP_STORE.equals(roleName)) {
                                    latch.countDown();
                                }
                            };

                    mRoleManager.addOnRoleHoldersChangedListenerAsUser(
                            mContext.getMainExecutor(), listener, Process.myUserHandle());

                    try {
                        // 5. Disallowlist the package
                        removeAllowlistPackage(REGISTERED_APP_STORE_PACKAGE_NAME);

                        // 6. Wait for the role to be revoked
                        latch.await(10, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    } finally {
                        mRoleManager.removeOnRoleHoldersChangedListenerAsUser(
                                listener, Process.myUserHandle());
                    }
                },
                android.Manifest.permission.OBSERVE_ROLE_HOLDERS);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();
    }

    @Test
    public void testInstallRegisteredAppStore_withoutAllowlist_roleGrantedAfterManualAllowlisting()
            throws Exception {
        // 1. Install the package without allowlisting
        installPackage(TEST_APK_PATH);

        // 2. Verify it does not hold the role
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();

        // 3. Setup a listener for role changes while holding OBSERVE_ROLE_HOLDERS
        runWithShellPermissionIdentity(
                () -> {
                    final CountDownLatch latch = new CountDownLatch(1);
                    final OnRoleHoldersChangedListener listener =
                            (roleName, user) -> {
                                if (ROLE_REGISTERED_APP_STORE.equals(roleName)) {
                                    latch.countDown();
                                }
                            };

                    mRoleManager.addOnRoleHoldersChangedListenerAsUser(
                            mContext.getMainExecutor(), listener, Process.myUserHandle());

                    try {
                        // 4. Allowlist the package
                        allowlistPackageWithMetadata(
                                REGISTERED_APP_STORE_PACKAGE_NAME,
                                ALLOWLIST_DEVELOPER_NAME,
                                ALLOWLIST_STORE_URL);

                        // 5. Wait for the role to be granted
                        latch.await(10, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    } finally {
                        mRoleManager.removeOnRoleHoldersChangedListenerAsUser(
                                listener, Process.myUserHandle());
                    }
                },
                android.Manifest.permission.OBSERVE_ROLE_HOLDERS);

        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();
    }

    @Test
    public void testStatusLoss_withActiveInstalls_grantsRequestInstallPackagesAppOp()
            throws Exception {
        // 1. Allowlist and install the registered app store package, waiting for role grant
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        executeAndWaitForRoleHolderStatus(() -> installPackage(TEST_APK_PATH), true);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        int uid = mContext.getPackageManager().getPackageUid(REGISTERED_APP_STORE_PACKAGE_NAME, 0);
        int initialMode =
                mAppOpsManager.unsafeCheckOpRawNoThrow(
                        AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES,
                        uid,
                        REGISTERED_APP_STORE_PACKAGE_NAME);
        assertWithMessage(
                        "Initial OP_REQUEST_INSTALL_PACKAGES mode for registered app store before"
                                + " status loss should not be MODE_ALLOWED")
                .that(initialMode)
                .isNotEqualTo(AppOpsManager.MODE_ALLOWED);

        // 2. Install a target app via the registered app store
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ false);

        // 3. Disallowlist and wait for role revocation
        executeAndWaitForRoleHolderStatus(
                () -> removeAllowlistPackage(REGISTERED_APP_STORE_PACKAGE_NAME), false);
        assertWithMessage("Registered app store role should be revoked after disallowlisting")
                .that(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();

        // 4. Verify that OP_REQUEST_INSTALL_PACKAGES was granted
        PollingCheck.waitFor(
                5000,
                () ->
                        mAppOpsManager.unsafeCheckOpRawNoThrow(
                                        AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES,
                                        uid,
                                        REGISTERED_APP_STORE_PACKAGE_NAME)
                                == AppOpsManager.MODE_ALLOWED);
        int finalMode =
                mAppOpsManager.unsafeCheckOpRawNoThrow(
                        AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES,
                        uid,
                        REGISTERED_APP_STORE_PACKAGE_NAME);
        assertWithMessage(
                        "Expected OP_REQUEST_INSTALL_PACKAGES mode to be MODE_ALLOWED ("
                                + AppOpsManager.MODE_ALLOWED
                                + ") after status loss with active installs, but was mode "
                                + finalMode)
                .that(finalMode)
                .isEqualTo(AppOpsManager.MODE_ALLOWED);
    }

    @Test
    public void testStatusLoss_withoutActiveInstalls_doesNotGrantAppOp() throws Exception {
        // 1. Allowlist and install the registered app store package, waiting for role grant
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        executeAndWaitForRoleHolderStatus(() -> installPackage(TEST_APK_PATH), true);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        int uid = mContext.getPackageManager().getPackageUid(REGISTERED_APP_STORE_PACKAGE_NAME, 0);

        // 2. Disallowlist without installing any target apps, waiting for role revocation
        executeAndWaitForRoleHolderStatus(
                () -> removeAllowlistPackage(REGISTERED_APP_STORE_PACKAGE_NAME), false);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();

        // 3. Verify that OP_REQUEST_INSTALL_PACKAGES was NOT granted
        int finalMode =
                mAppOpsManager.unsafeCheckOpRawNoThrow(
                        AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES,
                        uid,
                        REGISTERED_APP_STORE_PACKAGE_NAME);
        assertWithMessage(
                        "Expected OP_REQUEST_INSTALL_PACKAGES mode NOT to be MODE_ALLOWED ("
                                + AppOpsManager.MODE_ALLOWED
                                + ") after status loss without active installs, but was mode "
                                + finalMode)
                .that(finalMode)
                .isNotEqualTo(AppOpsManager.MODE_ALLOWED);
    }

    @Test
    public void testStatusLoss_withoutActiveInstalls_preservesPreviouslyGrantedAppOp()
            throws Exception {
        // 1. Install the registered app store package
        installPackage(TEST_APK_PATH);
        int uid = mContext.getPackageManager().getPackageUid(REGISTERED_APP_STORE_PACKAGE_NAME, 0);

        // 2. Pre-grant OP_REQUEST_INSTALL_PACKAGES
        runShellCommand(
                "cmd appops set --user "
                        + Process.myUserHandle().getIdentifier()
                        + " "
                        + REGISTERED_APP_STORE_PACKAGE_NAME
                        + " REQUEST_INSTALL_PACKAGES allow");

        int initialMode =
                mAppOpsManager.unsafeCheckOpRawNoThrow(
                        AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES,
                        uid,
                        REGISTERED_APP_STORE_PACKAGE_NAME);
        assertWithMessage("Initial OP_REQUEST_INSTALL_PACKAGES mode should be MODE_ALLOWED")
                .that(initialMode)
                .isEqualTo(AppOpsManager.MODE_ALLOWED);

        // 3. Allowlist and wait for role grant
        executeAndWaitForRoleHolderStatus(
                () ->
                        allowlistPackageWithMetadata(
                                REGISTERED_APP_STORE_PACKAGE_NAME,
                                ALLOWLIST_DEVELOPER_NAME,
                                ALLOWLIST_STORE_URL),
                true);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 4. Disallowlist without active installs, waiting for role revocation
        executeAndWaitForRoleHolderStatus(
                () -> removeAllowlistPackage(REGISTERED_APP_STORE_PACKAGE_NAME), false);
        assertWithMessage("Registered app store role should be revoked after disallowlisting")
                .that(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isFalse();

        // 5. Verify that OP_REQUEST_INSTALL_PACKAGES remains MODE_ALLOWED
        int finalMode =
                mAppOpsManager.unsafeCheckOpRawNoThrow(
                        AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES,
                        uid,
                        REGISTERED_APP_STORE_PACKAGE_NAME);
        assertWithMessage(
                        "Expected OP_REQUEST_INSTALL_PACKAGES mode to remain MODE_ALLOWED ("
                                + AppOpsManager.MODE_ALLOWED
                                + ") after status loss, but was mode "
                                + finalMode)
                .that(finalMode)
                .isEqualTo(AppOpsManager.MODE_ALLOWED);
    }

    private void executeAndWaitForRoleHolderStatus(Runnable action, boolean expectedHolder)
            throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final OnRoleHoldersChangedListener listener =
                (roleName, user) -> {
                    if (ROLE_REGISTERED_APP_STORE.equals(roleName)) {
                        boolean isHolder =
                                hasRegisteredAppStoreRoleAndPermission(
                                        REGISTERED_APP_STORE_PACKAGE_NAME);
                        if (isHolder == expectedHolder) {
                            latch.countDown();
                        }
                    }
                };

        runWithShellPermissionIdentity(
                () ->
                        mRoleManager.addOnRoleHoldersChangedListenerAsUser(
                                mContext.getMainExecutor(), listener, Process.myUserHandle()),
                android.Manifest.permission.OBSERVE_ROLE_HOLDERS);

        try {
            action.run();
            boolean success = latch.await(10, TimeUnit.SECONDS);
            if (!success) {
                throw new AssertionError(
                        "Timeout waiting for ROLE_REGISTERED_APP_STORE status of "
                                + REGISTERED_APP_STORE_PACKAGE_NAME
                                + " to be "
                                + expectedHolder);
            }
        } finally {
            runWithShellPermissionIdentity(
                    () ->
                            mRoleManager.removeOnRoleHoldersChangedListenerAsUser(
                                    listener, Process.myUserHandle()),
                    android.Manifest.permission.OBSERVE_ROLE_HOLDERS);
        }

        runShellCommand("pm wait-for-handler --timeout 2000");
    }

    private void allowlistPackageWithMetadata(String packageName, String devName, String devUrl) {
        String devNameKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME;
        String devUrlKey = AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL;
        String cmd =
                "cmd allowlist add-packages-with-metadata "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + packageName
                        + " "
                        + devNameKey
                        + ":string:"
                        + devName
                        + "\\;"
                        + devUrlKey
                        + ":string:"
                        + devUrl;
        runShellCommand(cmd);
        runShellCommand("pm wait-for-handler --timeout 2000");
        PollingCheck.waitFor(
                10000,
                () ->
                        runShellCommand("pm list registered-app-stores --force-fetch")
                                .contains("package:" + packageName));
    }

    private void removeAllowlistPackage(String packageName) {
        String cmd =
                "cmd allowlist remove-package "
                        + AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE
                        + " "
                        + packageName;
        runShellCommand(cmd);
        runShellCommand("pm wait-for-handler --timeout 2000");
    }

    private boolean hasRegisteredAppStoreRoleAndPermission(String packageName) {
        return runWithShellPermissionIdentity(
                () -> {
                    List<String> holders =
                            mRoleManager.getRoleHoldersAsUser(
                                    ROLE_REGISTERED_APP_STORE, Process.myUserHandle());
                    boolean hasRole = holders != null && holders.contains(packageName);
                    if (!hasRole) {
                        return false;
                    }
                    return mContext.getPackageManager()
                                    .checkPermission(
                                            PERMISSION_INSTALL_PACKAGES_AS_REGISTERED_APP_STORE,
                                            packageName)
                            == PackageManager.PERMISSION_GRANTED;
                },
                android.Manifest.permission.MANAGE_ROLE_HOLDERS);
    }

    private void installPackage(String apkPath) {
        String installResult =
                runShellCommand(
                        "pm install --user "
                                + Process.myUserHandle().getIdentifier()
                                + " -t "
                                + apkPath);
        assertThat(installResult).contains("Success");
        runShellCommand("pm wait-for-handler --timeout 2000");
    }

    private void uninstallPackage(String packageName) {
        // Do not specify --user here: we must fully uninstall the package across all users in the
        // system so that any leftover archived stubs or package settings are completely purged,
        // preventing subsequent tests from treating new installations as updates.
        runShellCommand("pm uninstall " + packageName);
        runShellCommand("pm wait-for-handler --timeout 2000");
    }

    @Test
    public void testReinstalledRegisteredAppStore_reclaimsUpdateOwnership() throws Exception {
        // 1. Allowlist and install the registered app store
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        installPackage(TEST_APK_PATH);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 2. Initial installation of EmptyTestApp by Registered App Store with update ownership
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ true);

        // Verify that EmptyTestApp is installed and Registered App Store is the update owner
        InstallSourceInfo installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);

        // 3. Uninstall the Registered App Store
        uninstallPackage(REGISTERED_APP_STORE_PACKAGE_NAME);

        // Verify that update owner and installing package are cleared
        installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();
        assertThat(installSourceInfo.getInstallingPackageName()).isNull();

        // 4. Reinstall the Registered App Store
        installPackage(TEST_APK_PATH);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 5. Update EmptyTestApp to V2 requesting update ownership
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_V2_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ true);
        PackageInfo packageInfo =
                mContext.getPackageManager().getPackageInfo(EMPTY_TEST_APP_PACKAGE_NAME, 0);
        assertThat(packageInfo.getLongVersionCode()).isEqualTo(2);

        // 6. Verify that update ownership is reclaimed by the reinstalled Registered App Store
        installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
    }

    @Test
    public void testReinstalledRegisteredAppStore_withoutUpdateOwnership_updatesSuccessfully()
            throws Exception {
        // 1. Allowlist and install the registered app store
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        installPackage(TEST_APK_PATH);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 2. Initial installation of EmptyTestApp by Registered App Store without update ownership
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ false);

        // Verify that EmptyTestApp is installed without update owner
        InstallSourceInfo installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();

        // 3. Uninstall the Registered App Store
        uninstallPackage(REGISTERED_APP_STORE_PACKAGE_NAME);

        // Verify that installing package is cleared
        installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();
        assertThat(installSourceInfo.getInstallingPackageName()).isNull();

        // 4. Reinstall the Registered App Store
        installPackage(TEST_APK_PATH);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 5. Update EmptyTestApp to V2 without requesting update ownership
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_V2_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ false);
        PackageInfo packageInfo =
                mContext.getPackageManager().getPackageInfo(EMPTY_TEST_APP_PACKAGE_NAME, 0);
        assertThat(packageInfo.getLongVersionCode()).isEqualTo(2);

        // 6. Verify that Registered App Store is the installing package and update owner is still
        // null
        installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();
    }

    @Test
    public void testRegisteredAppStore_withoutUpdateOwnership_updatesSuccessfully()
            throws Exception {
        // 1. Allowlist and install the registered app store
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        installPackage(TEST_APK_PATH);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 2. Initial installation of EmptyTestApp by Registered App Store without update ownership
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ false);

        // Verify that EmptyTestApp is installed with Registered App Store as installer of record
        // and no update owner
        InstallSourceInfo installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();

        // 3. Update EmptyTestApp to V2 without requesting update ownership (same installer of
        // record)
        runShellCommand("am force-stop " + REGISTERED_APP_STORE_PACKAGE_NAME);
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_V2_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ false);
        PackageInfo packageInfo =
                mContext.getPackageManager().getPackageInfo(EMPTY_TEST_APP_PACKAGE_NAME, 0);
        assertThat(packageInfo.getLongVersionCode()).isEqualTo(2);

        // 4. Verify that Registered App Store is still the installing package and update owner is
        // still null
        installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();
    }

    @Test
    public void testReinstalledRegisteredAppStore_initialWithoutOwnership_updatesWithOwnership()
            throws Exception {
        // 1. Allowlist and install the registered app store
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        installPackage(TEST_APK_PATH);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 2. Initial installation of EmptyTestApp by Registered App Store without update ownership
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ false);

        // Verify that EmptyTestApp is installed without update owner
        InstallSourceInfo installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();

        // 3. Uninstall the Registered App Store
        uninstallPackage(REGISTERED_APP_STORE_PACKAGE_NAME);

        // Verify that installing package is cleared
        installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();
        assertThat(installSourceInfo.getInstallingPackageName()).isNull();

        // 4. Reinstall the Registered App Store
        installPackage(TEST_APK_PATH);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 5. Update EmptyTestApp to V2 requesting update ownership
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_V2_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ true);
        PackageInfo packageInfo =
                mContext.getPackageManager().getPackageInfo(EMPTY_TEST_APP_PACKAGE_NAME, 0);
        assertThat(packageInfo.getLongVersionCode()).isEqualTo(2);

        // 6. Verify that silent update succeeded and update owner is still null (cannot gain
        // ownership on update if not originally claimed)
        installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();
    }

    @Test
    public void testReinstalledRegisteredAppStore_initialWithOwnership_updatesWithoutOwnership()
            throws Exception {
        // 1. Allowlist and install the registered app store
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        installPackage(TEST_APK_PATH);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 2. Initial installation of EmptyTestApp by Registered App Store with update ownership
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ true);

        // Verify that EmptyTestApp is installed and Registered App Store is the update owner
        InstallSourceInfo installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);

        // 3. Uninstall the Registered App Store
        uninstallPackage(REGISTERED_APP_STORE_PACKAGE_NAME);

        // Verify that update owner and installing package are cleared
        installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();
        assertThat(installSourceInfo.getInstallingPackageName()).isNull();

        // 4. Reinstall the Registered App Store
        installPackage(TEST_APK_PATH);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        // 5. Update EmptyTestApp to V2 without requesting update ownership
        installAppViaRegisteredAppStore(
                TEST_EMPTY_APK_V2_PATH,
                EMPTY_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ false);
        PackageInfo packageInfo =
                mContext.getPackageManager().getPackageInfo(EMPTY_TEST_APP_PACKAGE_NAME, 0);
        assertThat(packageInfo.getLongVersionCode()).isEqualTo(2);

        // 6. Verify that silent update succeeded and update owner is null (relinquished ownership)
        installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(EMPTY_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();
    }

    private void installAppViaRegisteredAppStore(
            String apkPath, String packageName, boolean requestUpdateOwnership) throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final int[] resultStatus = new int[] {PackageInstaller.STATUS_FAILURE_INVALID};
        final String[] resultMessage = new String[1];

        BroadcastReceiver receiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        int status =
                                intent.getIntExtra(
                                        PackageInstaller.EXTRA_STATUS,
                                        PackageInstaller.STATUS_FAILURE_INVALID);
                        resultStatus[0] = status;
                        resultMessage[0] =
                                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                        latch.countDown();
                    }
                };

        mContext.registerReceiver(
                receiver, new IntentFilter(ACTION_INSTALL_RESULT), Context.RECEIVER_EXPORTED);

        try {
            Intent launchIntent = new Intent();
            launchIntent.setComponent(
                    new ComponentName(
                            REGISTERED_APP_STORE_PACKAGE_NAME,
                            "android.packageinstaller.cts.cuj.app.MainActivity"));
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            TestApis.activities().startActivity(launchIntent);

            Uri apkUri = Uri.parse("content://" + TestFileProvider.AUTHORITY + apkPath);
            mContext.grantUriPermission(
                    REGISTERED_APP_STORE_PACKAGE_NAME,
                    apkUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                Intent intent = new Intent(ACTION_INSTALL_PACKAGE);
                intent.setComponent(
                        new ComponentName(
                                REGISTERED_APP_STORE_PACKAGE_NAME,
                                "android.packageinstaller.cts.cuj.app.InstallReceiver"));
                intent.setData(apkUri);
                intent.putExtra(EXTRA_PACKAGE_NAME, packageName);
                intent.putExtra(EXTRA_REQUEST_UPDATE_OWNERSHIP, requestUpdateOwnership);
                intent.putExtra(EXTRA_CALLBACK_ACTION, ACTION_INSTALL_RESULT);
                intent.addFlags(
                        Intent.FLAG_RECEIVER_FOREGROUND
                                | Intent.FLAG_INCLUDE_STOPPED_PACKAGES
                                | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                mContext.sendBroadcast(intent);

                boolean finished = latch.await(30, TimeUnit.SECONDS);
                assertWithMessage("Install finished within timeout").that(finished).isTrue();
                assertWithMessage("Install status: " + resultMessage[0])
                        .that(resultStatus[0])
                        .isEqualTo(PackageInstaller.STATUS_SUCCESS);
            } finally {
                mContext.revokeUriPermission(apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    @Test
    public void testRegisteredAppStore_requestUnarchive_bypassesConfirmation() throws Exception {
        // 1. Allowlist and install the registered app store
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        installPackage(TEST_APK_PATH);

        // 2. Install test app via Registered App Store with update ownership
        installAppViaRegisteredAppStore(
                TEST_ARCHIVE_APK_PATH,
                ARCHIVE_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ true);

        InstallSourceInfo installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(ARCHIVE_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);

        // 3. Archive test app
        archiveApp(ARCHIVE_TEST_APP_PACKAGE_NAME);
        PackageInfo packageInfo =
                mContext.getPackageManager()
                        .getPackageInfo(
                                ARCHIVE_TEST_APP_PACKAGE_NAME,
                                PackageManager.PackageInfoFlags.of(
                                        PackageManager.MATCH_ARCHIVED_PACKAGES));
        assertThat(packageInfo.applicationInfo.isArchived).isTrue();

        // 4. Request unarchive via Registered App Store and verify unarchive broadcast is received
        // directly without confirmation
        requestUnarchiveViaRegisteredAppStore(ARCHIVE_TEST_APP_PACKAGE_NAME);
    }

    @Test
    public void
            testRegisteredAppStore_requestUnarchive_withoutUpdateOwnership_bypassesConfirmation()
                    throws Exception {
        // 1. Allowlist and install the registered app store
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        installPackage(TEST_APK_PATH);

        // 2. Install test app via Registered App Store without update ownership
        installAppViaRegisteredAppStore(
                TEST_ARCHIVE_APK_PATH,
                ARCHIVE_TEST_APP_PACKAGE_NAME,
                /* requestUpdateOwnership= */ false);

        InstallSourceInfo installSourceInfo =
                mContext.getPackageManager().getInstallSourceInfo(ARCHIVE_TEST_APP_PACKAGE_NAME);
        assertThat(installSourceInfo.getInstallingPackageName())
                .isEqualTo(REGISTERED_APP_STORE_PACKAGE_NAME);
        assertThat(installSourceInfo.getUpdateOwnerPackageName()).isNull();

        // 3. Archive test app
        archiveApp(ARCHIVE_TEST_APP_PACKAGE_NAME);
        PackageInfo packageInfo =
                mContext.getPackageManager()
                        .getPackageInfo(
                                ARCHIVE_TEST_APP_PACKAGE_NAME,
                                PackageManager.PackageInfoFlags.of(
                                        PackageManager.MATCH_ARCHIVED_PACKAGES));
        assertThat(packageInfo.applicationInfo.isArchived).isTrue();

        // 4. Request unarchive via Registered App Store and verify unarchive broadcast is received
        // directly without confirmation
        requestUnarchiveViaRegisteredAppStore(ARCHIVE_TEST_APP_PACKAGE_NAME);
    }

    private void archiveApp(String packageName) throws Exception {
        runShellCommand(
                "pm archive --user " + Process.myUserHandle().getIdentifier() + " " + packageName);
        runShellCommand("pm wait-for-handler --timeout 2000");
        PackageInfo packageInfo =
                mContext.getPackageManager()
                        .getPackageInfo(
                                packageName,
                                PackageManager.PackageInfoFlags.of(
                                        PackageManager.MATCH_ARCHIVED_PACKAGES));
        assertThat(packageInfo.applicationInfo.isArchived).isTrue();
    }

    private void requestUnarchiveViaRegisteredAppStore(String packageName) throws Exception {
        final CountDownLatch unarchiveLatch = new CountDownLatch(1);
        final int[] receivedUnarchiveId = new int[] {-1};
        final String[] receivedPackageName = new String[1];

        BroadcastReceiver unarchiveReceiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        receivedUnarchiveId[0] = intent.getIntExtra(EXTRA_UNARCHIVE_ID, -1);
                        receivedPackageName[0] =
                                intent.getStringExtra(EXTRA_UNARCHIVE_PACKAGE_NAME);
                        unarchiveLatch.countDown();
                    }
                };

        mContext.registerReceiver(
                unarchiveReceiver,
                new IntentFilter(ACTION_UNARCHIVE_RECEIVED),
                Context.RECEIVER_EXPORTED);

        try {
            Intent intent = new Intent(ACTION_REQUEST_UNARCHIVE);
            intent.setComponent(
                    new ComponentName(
                            REGISTERED_APP_STORE_PACKAGE_NAME,
                            "android.packageinstaller.cts.cuj.app.InstallReceiver"));
            intent.putExtra(EXTRA_PACKAGE_NAME, packageName);
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND | Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            mContext.sendBroadcast(intent);

            boolean finished = unarchiveLatch.await(30, TimeUnit.SECONDS);
            assertWithMessage("Unarchive broadcast received within timeout")
                    .that(finished)
                    .isTrue();
            assertThat(receivedUnarchiveId[0]).isGreaterThan(0);
            assertThat(receivedPackageName[0]).isEqualTo(packageName);
        } finally {
            mContext.unregisterReceiver(unarchiveReceiver);
        }
    }

    @Test
    public void testIntentInstall_fromRegisteredAppStore_bypassesUnknownSourcesDialog()
            throws Exception {
        // 1. Allowlist and install the registered app store package, waiting for role grant
        allowlistPackageWithMetadata(
                REGISTERED_APP_STORE_PACKAGE_NAME, ALLOWLIST_DEVELOPER_NAME, ALLOWLIST_STORE_URL);
        executeAndWaitForRoleHolderStatus(() -> installPackage(TEST_APK_PATH), true);
        assertThat(hasRegisteredAppStoreRoleAndPermission(REGISTERED_APP_STORE_PACKAGE_NAME))
                .isTrue();

        int uid = mContext.getPackageManager().getPackageUid(REGISTERED_APP_STORE_PACKAGE_NAME, 0);
        int initialMode =
                mAppOpsManager.unsafeCheckOpRawNoThrow(
                        AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES,
                        uid,
                        REGISTERED_APP_STORE_PACKAGE_NAME);
        assertWithMessage(
                        "Initial OP_REQUEST_INSTALL_PACKAGES mode for registered app store before"
                                + " intent install should not be MODE_ALLOWED")
                .that(initialMode)
                .isNotEqualTo(AppOpsManager.MODE_ALLOWED);

        // 2. Launch the Registered App Store's MainActivity to bring it to foreground
        Intent launchIntent = new Intent();
        launchIntent.setComponent(
                new ComponentName(
                        REGISTERED_APP_STORE_PACKAGE_NAME,
                        "android.packageinstaller.cts.cuj.app.MainActivity"));
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        TestApis.activities().startActivity(launchIntent);

        // 3. Register OnOpChangedListener to detect if OPSTR_REQUEST_INSTALL_PACKAGES ever gets
        // switched to MODE_ERRORED (which handleUnknownSources does when prompting unknown sources)
        final AtomicBoolean opChangedToErrored = new AtomicBoolean(false);
        AppOpsManager.OnOpChangedListener listener =
                (op, pkgName) -> {
                    if (AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES.equals(op)
                            && REGISTERED_APP_STORE_PACKAGE_NAME.equals(pkgName)) {
                        int mode =
                                mAppOpsManager.unsafeCheckOpRawNoThrow(
                                        AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES, uid, pkgName);
                        if (mode == AppOpsManager.MODE_ERRORED) {
                            opChangedToErrored.set(true);
                        }
                    }
                };
        mAppOpsManager.startWatchingMode(
                AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES,
                REGISTERED_APP_STORE_PACKAGE_NAME,
                listener);

        // 4. Initiate intent-based install via the Registered App Store
        Uri apkUri = Uri.parse("content://" + TestFileProvider.AUTHORITY + TEST_EMPTY_APK_PATH);
        mContext.grantUriPermission(
                REGISTERED_APP_STORE_PACKAGE_NAME, apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            Intent intent = new Intent(ACTION_INSTALL_PACKAGE);
            intent.setComponent(
                    new ComponentName(
                            REGISTERED_APP_STORE_PACKAGE_NAME,
                            "android.packageinstaller.cts.cuj.app.InstallReceiver"));
            intent.setData(apkUri);
            intent.putExtra(EXTRA_PACKAGE_NAME, EMPTY_TEST_APP_PACKAGE_NAME);
            intent.putExtra(EXTRA_USE_INTENT_INSTALL, true);
            intent.addFlags(
                    Intent.FLAG_RECEIVER_FOREGROUND
                            | Intent.FLAG_INCLUDE_STOPPED_PACKAGES
                            | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            mContext.sendBroadcast(intent);

            // Wait for PackageInstaller to receive intent and idle
            runShellCommand("pm wait-for-handler --timeout 2000");

            assertWithMessage(
                            "OP_REQUEST_INSTALL_PACKAGES should not be set to MODE_ERRORED for"
                                    + " registered app store during intent install")
                    .that(opChangedToErrored.get())
                    .isFalse();
            int finalMode =
                    mAppOpsManager.unsafeCheckOpRawNoThrow(
                            AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES,
                            uid,
                            REGISTERED_APP_STORE_PACKAGE_NAME);
            assertWithMessage(
                            "OP_REQUEST_INSTALL_PACKAGES should not be MODE_ERRORED for"
                                    + " registered app store during intent install")
                    .that(finalMode)
                    .isNotEqualTo(AppOpsManager.MODE_ERRORED);
        } finally {
            mAppOpsManager.stopWatchingMode(listener);
            mContext.revokeUriPermission(apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            TestApis.ui().device().pressBack();
        }
    }
}
