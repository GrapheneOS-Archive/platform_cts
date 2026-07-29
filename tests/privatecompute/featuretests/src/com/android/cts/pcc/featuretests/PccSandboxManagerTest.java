/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.cts.pcc.featuretests;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.privatecompute.AuditLogDataEntry;
import android.app.privatecompute.AuditLogDataQuery;
import android.app.privatecompute.AuditLogMetadata;
import android.app.privatecompute.MigrationException;
import android.app.privatecompute.MigrationRequestResult;
import android.app.privatecompute.PccAuditException;
import android.app.privatecompute.PccSandboxManager;
import android.app.privatecompute.flags.Flags;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.os.OutcomeReceiver;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Parcelable;
import android.os.PersistableBundle;
import android.os.Process;
import android.os.UserHandle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;

import androidx.test.InstrumentationRegistry;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.cts.pcc.featuretests.services.MigrationTestService;

import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

@RunWith(BedsteadJUnit4.class)
public class PccSandboxManagerTest {
    private PccSandboxManager mPccSandboxManager;
    private Context mContext;

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setup() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mPccSandboxManager = mContext.getSystemService(PccSandboxManager.class);
        assertNotNull("PccSandboxManager service not available", mPccSandboxManager);
    }

    @Test
    public void testIsPccTrustedSystemComponent_onlyTrustsValidComponents() {
        Set<String> expectedTrustedPackages = getPccTrustedPackages();

        // Iterate through ALL installed packages to ensure only expected packages return true.
        List<PackageInfo> allPackages = mContext.getPackageManager().getInstalledPackages(0);
        for (PackageInfo pkgInfo : allPackages) {
            String packageName = pkgInfo.packageName;
            int uid = pkgInfo.applicationInfo.uid;

            boolean isTrusted = mPccSandboxManager.isPccTrustedSystemComponent(uid, packageName);

            if (isTrusted) {
                boolean isValidReason = false;

                int appId = UserHandle.getAppId(uid);
                if (appId == Process.SYSTEM_UID
                        || appId == Process.BLUETOOTH_UID
                        || appId == Process.PHONE_UID) {
                    isValidReason = true;
                } else if (mPccSandboxManager.isPrivateComputeServicesUid(uid)) {
                    isValidReason = true;
                } else if (expectedTrustedPackages.contains(packageName)) {
                    // If it's trusted via config/role, it MUST be a system app
                    boolean isSystemApp =
                            (pkgInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                                    || (pkgInfo.applicationInfo.flags
                                                    & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)
                                            != 0;
                    assertTrue(
                            "Trusted package " + packageName + " must be a system app",
                            isSystemApp);

                    isValidReason = true;
                }

                assertTrue(
                        "Package "
                                + packageName
                                + " returned true for isPccTrustedSystemComponent but does not "
                                + "hold a valid role, config, or system UID.",
                        isValidReason);
            }
        }
    }

    /** Replicate PccSandboxManagerInternal#populatePccTrustedPackages. */
    private Set<String> getPccTrustedPackages() {
        Set<String> packages = new HashSet<>();

        String settingsIntelligencePackage =
                mContext.getString(
                        Resources.getSystem()
                                .getIdentifier(
                                        "config_systemSettingsIntelligence", "string", "android"));
        if (!settingsIntelligencePackage.isEmpty()) {
            packages.add(settingsIntelligencePackage);
        }

        String systemUiPackage =
                mContext.getString(
                        Resources.getSystem()
                                .getIdentifier("config_systemUi", "string", "android"));
        if (!systemUiPackage.isEmpty()) {
            packages.add(systemUiPackage);
        }

        String recentsUiComponent =
                mContext.getString(
                        Resources.getSystem()
                                .getIdentifier("config_recentsComponentName", "string", "android"));
        String recentsUiPackage = null;
        if (!recentsUiComponent.isEmpty()) {
            ComponentName cn = ComponentName.unflattenFromString(recentsUiComponent);
            if (cn != null) {
                recentsUiPackage = cn.getPackageName();
            }
        }
        if (recentsUiPackage != null && !recentsUiPackage.isEmpty()) {
            packages.add(recentsUiPackage);
        }

        String[] authorities = {
            android.provider.MediaStore.AUTHORITY,
            "telephony",
            android.provider.ContactsContract.AUTHORITY,
            android.provider.CalendarContract.AUTHORITY,
            "downloads",
            "com.android.externalstorage.documents",
            android.provider.Settings.AUTHORITY,
            android.provider.BlockedNumberContract.AUTHORITY
        };

        for (String auth : authorities) {
            String pkg = resolveProviderPackageName(auth);
            if (pkg != null) {
                packages.add(pkg);
            }
        }

        Intent setupWizardIntent = new Intent(Intent.ACTION_MAIN);
        setupWizardIntent.addCategory("android.intent.category.SETUP_WIZARD");
        List<ResolveInfo> setupMatches =
                mContext.getPackageManager()
                        .queryIntentActivities(
                                setupWizardIntent,
                                PackageManager.MATCH_SYSTEM_ONLY
                                        | PackageManager.MATCH_DIRECT_BOOT_AWARE
                                        | PackageManager.MATCH_DIRECT_BOOT_UNAWARE
                                        | PackageManager.MATCH_DISABLED_COMPONENTS);

        for (ResolveInfo info : setupMatches) {
            if (info.activityInfo != null && info.activityInfo.packageName != null) {
                packages.add(info.activityInfo.packageName);
            }
        }

        return packages;
    }

    private String resolveProviderPackageName(String authority) {
        final PackageManager pm = mContext.getPackageManager();
        int flags =
                PackageManager.MATCH_SYSTEM_ONLY
                        | PackageManager.MATCH_DIRECT_BOOT_AWARE
                        | PackageManager.MATCH_DIRECT_BOOT_UNAWARE;
        ProviderInfo providerInfo = pm.resolveContentProvider(authority, flags);
        return providerInfo != null ? providerInfo.packageName : null;
    }

    @Test
    public void testIsPrivateComputeServicesUid_forNonAppUid_returnsFalse() {
        assertFalse(
                "PCS UID must be in the Application UID range",
                mPccSandboxManager.isPrivateComputeServicesUid(Process.LAST_APPLICATION_UID + 1));
        assertFalse(
                "PCS UID must be in the Application UID range",
                mPccSandboxManager.isPrivateComputeServicesUid(Process.FIRST_APPLICATION_UID - 1));
    }

    @Test
    public void testIsPrivateComputeServicesUid_forSystemUid_returnsFalse() {
        int currentUserId = UserHandle.myUserId();
        int systemUidForUser = UserHandle.getUid(currentUserId, Process.SYSTEM_UID);
        assertFalse(
                "PCC UID should not be a PCS process",
                mPccSandboxManager.isPrivateComputeServicesUid(systemUidForUser));
    }

    @Test
    @EnsureDoesNotHavePermission(android.Manifest.permission.PROVIDE_PRIVATE_COMPUTE_SERVICES)
    public void testIsPrivateComputeServicesUid_withoutPermission_returnsFalse() {
        int testAppUid = Process.myUid();
        assertFalse(
                "isPrivateComputeServicesUid should return false for UID without the permission",
                mPccSandboxManager.isPrivateComputeServicesUid(testAppUid));
    }

    @Test
    @EnsureHasPermission(android.Manifest.permission.PROVIDE_PRIVATE_COMPUTE_SERVICES)
    public void testIsPrivateComputeServicesUid_withPermission_returnsTrue() {
        int testAppUid = Process.myUid();
        assertTrue(
                "isPrivateComputeServicesUid should return true for UID with the permission",
                mPccSandboxManager.isPrivateComputeServicesUid(testAppUid));
    }

    @Test
    public void testWriteToAuditLog_exampleBundle_doesNotThrowsException() {
        PersistableBundle data = new PersistableBundle();
        data.putString("test_key", "test_value");

        mPccSandboxManager.writeToAuditLog(data);

        // By design, this API does not provide any feedback to the caller.
        // We are just checking that it does not throw an exception.
    }

    @Test
    public void testWriteToAuditLog_emptyBundle_doesNotThrowsException() {
        mPccSandboxManager.writeToAuditLog(new PersistableBundle());

        // By design, this API does not provide any feedback to the caller.
        // We are just checking that it does not throw an exception.
    }

    @Test
    public void testStartNonPccProcessForDataMigration_triggersService() throws Exception {
        MigrationTestService.reset();
        CountDownLatch resultLatch = new CountDownLatch(1);

        mPccSandboxManager.startNonPccProcessForDataMigration(
                mContext.getMainExecutor(),
                new OutcomeReceiver<MigrationRequestResult, MigrationException>() {
                    @Override
                    public void onResult(MigrationRequestResult result) {
                        PersistableBundle extras = result.getExtras();
                        assertNotNull("Extras should not be null", extras);
                        assertEquals("test_value", extras.getString("test_key"));
                        if (result.getStatus()
                                == MigrationRequestResult.MIGRATION_REQUEST_ACCEPTED) {
                            resultLatch.countDown();
                        }
                    }

                    @Override
                    public void onError(MigrationException error) {}
                });

        assertTrue(
                "Migration service should have been triggered",
                MigrationTestService.waitForMigration(5, TimeUnit.SECONDS));
        assertTrue(
                "Migration result should have been received",
                resultLatch.await(5, TimeUnit.SECONDS));
    }

    @Test
    public void testStartNonPccProcessForDataMigration_serviceConnectionFailed() throws Exception {
        ComponentName componentName = new ComponentName(mContext, MigrationTestService.class);
        int originalState = mContext.getPackageManager().getComponentEnabledSetting(componentName);
        mContext.getPackageManager()
                .setComponentEnabledSetting(
                        componentName,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP);

        try {
            CountDownLatch errorLatch = new CountDownLatch(1);
            final int[] errorCode = new int[1];
            mPccSandboxManager.startNonPccProcessForDataMigration(
                    mContext.getMainExecutor(),
                    new OutcomeReceiver<MigrationRequestResult, MigrationException>() {
                        @Override
                        public void onResult(MigrationRequestResult result) {}

                        @Override
                        public void onError(MigrationException error) {
                            errorCode[0] = error.getErrorCode();
                            errorLatch.countDown();
                        }
                    });

            assertTrue("Should receive an error", errorLatch.await(5, TimeUnit.SECONDS));
            assertEquals(
                    "Received unexpected error code",
                    MigrationException.ERROR_INVOCATION_FAILED,
                    errorCode[0]);
        } finally {
            mContext.getPackageManager()
                    .setComponentEnabledSetting(
                            componentName, originalState, PackageManager.DONT_KILL_APP);
        }
    }

    @Test
    public void testStartNonPccProcessForDataMigration_serviceRejects() throws Exception {
        MigrationTestService.reset();
        MigrationTestService.sResponseStatus = MigrationRequestResult.MIGRATION_REQUEST_REJECTED;
        CountDownLatch resultLatch = new CountDownLatch(1);

        mPccSandboxManager.startNonPccProcessForDataMigration(
                mContext.getMainExecutor(),
                new OutcomeReceiver<MigrationRequestResult, MigrationException>() {
                    @Override
                    public void onResult(MigrationRequestResult result) {
                        if (result.getStatus()
                                == MigrationRequestResult.MIGRATION_REQUEST_REJECTED) {
                            resultLatch.countDown();
                        }
                    }

                    @Override
                    public void onError(MigrationException error) {}
                });

        assertTrue(
                "Migration service should have been triggered",
                MigrationTestService.waitForMigration(5, TimeUnit.SECONDS));
        assertTrue(
                "Migration rejection should have been received",
                resultLatch.await(5, TimeUnit.SECONDS));
    }

    @Test
    public void testIsPccTrustedSystemComponent_returnsFalse() {
        int testAppUid = Process.myUid();
        String testPackageName = mContext.getPackageName();
        assertFalse(
                "isPccTrustedSystemComponent should return false for untrusted app",
                mPccSandboxManager.isPccTrustedSystemComponent(testAppUid, testPackageName));
    }

    @Test
    public void testIsPccTrustedSystemComponent_forSystemUid_returnsTrue() {
        // System UID is always trusted
        int currentUserId = UserHandle.myUserId();
        int systemUidForUser = UserHandle.getUid(currentUserId, Process.SYSTEM_UID);
        boolean isTrusted =
                mPccSandboxManager.isPccTrustedSystemComponent(systemUidForUser, "android");
        assertTrue("System UID should be trusted", isTrusted);
    }

    @Test
    public void testIsPccTrustedSystemComponent_forBluetoothUid_returnsTrue() {
        // Bluetooth UID is always trusted
        int currentUserId = UserHandle.myUserId();
        int bluetoothUidForUser = UserHandle.getUid(currentUserId, Process.BLUETOOTH_UID);
        String[] packages = mContext.getPackageManager().getPackagesForUid(bluetoothUidForUser);
        if (packages != null && packages.length > 0) {
            boolean isTrusted =
                    mPccSandboxManager.isPccTrustedSystemComponent(
                            bluetoothUidForUser, packages[0]);
            assertTrue("Bluetooth UID should be trusted", isTrusted);
        }
    }

    @Test
    public void testIsPccTrustedSystemComponent_forPhoneUid_returnsTrue() {
        // Phone UID is always trusted
        int currentUserId = UserHandle.myUserId();
        int phoneUidForUser = UserHandle.getUid(currentUserId, Process.PHONE_UID);
        String[] packages = mContext.getPackageManager().getPackagesForUid(phoneUidForUser);
        if (packages != null && packages.length > 0) {
            boolean isTrusted =
                    mPccSandboxManager.isPccTrustedSystemComponent(phoneUidForUser, packages[0]);
            assertTrue("Phone UID should be trusted", isTrusted);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testGetAuditModeStatus_untrustedApp_throwsSecurityException() {
        assertThrows(SecurityException.class, () -> mPccSandboxManager.getAuditModeStatus());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testSetAuditModeStatus_untrustedApp_throwsSecurityException() {
        OutcomeReceiver<Void, PccAuditException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Void result) {}

                    @Override
                    public void onError(PccAuditException error) {}
                };
        assertThrows(
                SecurityException.class,
                () ->
                        mPccSandboxManager.setAuditModeStatus(
                                PccSandboxManager.STATUS_ALL,
                                mContext.getMainExecutor(),
                                callback));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testSetAuditModeStatus_nullArguments_throwsException() {
        OutcomeReceiver<Void, PccAuditException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Void result) {}

                    @Override
                    public void onError(PccAuditException error) {}
                };
        assertThrows(
                NullPointerException.class,
                () ->
                        mPccSandboxManager.setAuditModeStatus(
                                PccSandboxManager.STATUS_ALL, null, callback));
        assertThrows(
                NullPointerException.class,
                () ->
                        mPccSandboxManager.setAuditModeStatus(
                                PccSandboxManager.STATUS_ALL, mContext.getMainExecutor(), null));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testRegisterAuditModeStatusListener_untrustedApp_throwsSecurityException() {
        Consumer<Integer> listener = status -> {};
        assertThrows(
                SecurityException.class,
                () ->
                        mPccSandboxManager.registerAuditModeStatusListener(
                                mContext.getMainExecutor(), listener));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testRegisterAuditModeStatusListener_nullArguments_throwsException() {
        Consumer<Integer> listener = status -> {};
        assertThrows(
                NullPointerException.class,
                () -> mPccSandboxManager.registerAuditModeStatusListener(null, listener));
        assertThrows(
                NullPointerException.class,
                () ->
                        mPccSandboxManager.registerAuditModeStatusListener(
                                mContext.getMainExecutor(), null));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testUnregisterAuditModeStatusListener_nullArguments_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> mPccSandboxManager.unregisterAuditModeStatusListener(null));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testExportAuditLogData_untrustedApp_throwsSecurityException() throws Exception {
        File tempFile = File.createTempFile("audit_export", ".log", mContext.getCacheDir());
        try (ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_WRITE_ONLY)) {
            OutcomeReceiver<Void, PccAuditException> callback =
                    new OutcomeReceiver<>() {
                        @Override
                        public void onResult(Void result) {}

                        @Override
                        public void onError(PccAuditException error) {}
                    };

            assertThrows(
                    SecurityException.class,
                    () ->
                            mPccSandboxManager.exportAuditLogData(
                                    pfd, mContext.getMainExecutor(), callback));
        } finally {
            tempFile.delete();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testExportAuditLogData_nullArguments_throwsException() throws Exception {
        OutcomeReceiver<Void, PccAuditException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Void result) {}

                    @Override
                    public void onError(PccAuditException error) {}
                };
        File tempFile = File.createTempFile("audit_export", ".log", mContext.getCacheDir());
        try (ParcelFileDescriptor pfd =
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_WRITE_ONLY)) {
            assertThrows(
                    NullPointerException.class,
                    () ->
                            mPccSandboxManager.exportAuditLogData(
                                    null, mContext.getMainExecutor(), callback));
            assertThrows(
                    NullPointerException.class,
                    () -> mPccSandboxManager.exportAuditLogData(pfd, null, callback));
            assertThrows(
                    NullPointerException.class,
                    () ->
                            mPccSandboxManager.exportAuditLogData(
                                    pfd, mContext.getMainExecutor(), null));
        } finally {
            tempFile.delete();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testGetAuditLogData_untrustedApp_throwsSecurityException() {
        OutcomeReceiver<List<AuditLogDataEntry>, PccAuditException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<AuditLogDataEntry> result) {}

                    @Override
                    public void onError(PccAuditException error) {}
                };
        assertThrows(
                SecurityException.class,
                () ->
                        mPccSandboxManager.getAuditLogData(
                                new AuditLogDataQuery.Builder().build(),
                                mContext.getMainExecutor(),
                                callback));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testGetAuditLogData_nullArguments_throwsException() {
        AuditLogDataQuery query = new AuditLogDataQuery.Builder().build();
        OutcomeReceiver<List<AuditLogDataEntry>, PccAuditException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<AuditLogDataEntry> result) {}

                    @Override
                    public void onError(PccAuditException error) {}
                };
        assertThrows(
                NullPointerException.class,
                () ->
                        mPccSandboxManager.getAuditLogData(
                                null, mContext.getMainExecutor(), callback));
        assertThrows(
                NullPointerException.class,
                () -> mPccSandboxManager.getAuditLogData(query, null, callback));
        assertThrows(
                NullPointerException.class,
                () -> mPccSandboxManager.getAuditLogData(query, mContext.getMainExecutor(), null));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testClearAuditLogs_untrustedApp_throwsSecurityException() {
        OutcomeReceiver<Void, PccAuditException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Void result) {}

                    @Override
                    public void onError(PccAuditException error) {}
                };
        assertThrows(
                SecurityException.class,
                () -> mPccSandboxManager.clearAuditLogs(mContext.getMainExecutor(), callback));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testClearAuditLogs_nullArguments_throwsException() {
        OutcomeReceiver<Void, PccAuditException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Void result) {}

                    @Override
                    public void onError(PccAuditException error) {}
                };
        assertThrows(
                NullPointerException.class,
                () -> mPccSandboxManager.clearAuditLogs(null, callback));
        assertThrows(
                NullPointerException.class,
                () -> mPccSandboxManager.clearAuditLogs(mContext.getMainExecutor(), null));
    }

    private static final String ACCESS_PRIVATE_COMPUTE_AUDIT_DATA =
            "android.permission.ACCESS_PRIVATE_COMPUTE_AUDIT_DATA";
    private static final String MODIFY_PRIVATE_COMPUTE_AUDIT_STATE =
            "android.permission.MODIFY_PRIVATE_COMPUTE_AUDIT_STATE";

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testOnlySettingsPackageHoldsPermissions() throws Exception {
        PackageManager pm = mContext.getPackageManager();
        int flags =
                PackageManager.MATCH_DEFAULT_ONLY
                        | PackageManager.MATCH_DIRECT_BOOT_AWARE
                        | PackageManager.MATCH_DIRECT_BOOT_UNAWARE
                        | PackageManager.MATCH_SYSTEM_ONLY;
        List<ResolveInfo> settingsApps =
                pm.queryIntentActivities(new Intent(Settings.ACTION_SETTINGS), flags);
        Set<Integer> allowedAppIds = new HashSet<>();
        for (ResolveInfo info : settingsApps) {
            if (info.activityInfo != null && info.activityInfo.applicationInfo != null) {
                allowedAppIds.add(UserHandle.getAppId(info.activityInfo.applicationInfo.uid));
            }
        }
        List<PackageInfo> packages =
                pm.getPackagesHoldingPermissions(
                        new String[] {
                            ACCESS_PRIVATE_COMPUTE_AUDIT_DATA, MODIFY_PRIVATE_COMPUTE_AUDIT_STATE
                        },
                        PackageManager.GET_PERMISSIONS);

        for (PackageInfo pkg : packages) {
            boolean isAllowedAppId =
                    allowedAppIds.contains(UserHandle.getAppId(pkg.applicationInfo.uid));
            assertWithMessage(
                            "Package "
                                    + pkg.packageName
                                    + " MUST NOT hold ACCESS_PRIVATE_COMPUTE_AUDIT_DATA or"
                                    + " MODIFY_PRIVATE_COMPUTE_AUDIT_STATE permission. Only"
                                    + " packages sharing Settings UID are allowed.")
                    .that(isAllowedAppId)
                    .isTrue();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testGetAuditLogMetadata_untrustedApp_throwsSecurityException() {
        OutcomeReceiver<AuditLogMetadata, PccAuditException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(AuditLogMetadata result) {}

                    @Override
                    public void onError(PccAuditException error) {}
                };
        assertThrows(
                SecurityException.class,
                () -> mPccSandboxManager.getAuditLogMetadata(mContext.getMainExecutor(), callback));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testGetAuditLogMetadata_nullArguments_throwsException() {
        OutcomeReceiver<AuditLogMetadata, PccAuditException> callback =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(AuditLogMetadata result) {}

                    @Override
                    public void onError(PccAuditException error) {}
                };
        assertThrows(
                NullPointerException.class,
                () -> mPccSandboxManager.getAuditLogMetadata(null, callback));
        assertThrows(
                NullPointerException.class,
                () -> mPccSandboxManager.getAuditLogMetadata(mContext.getMainExecutor(), null));
    }

    private <T extends Parcelable> T parcelAndUnparcel(T input, Parcelable.Creator<T> creator) {
        Parcel parcel = Parcel.obtain();
        try {
            input.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            return creator.createFromParcel(parcel);
        } finally {
            parcel.recycle();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testAuditLogDataEntry_builderGettersAndDefaults() {
        // Defaults
        AuditLogDataEntry defaultEntry = new AuditLogDataEntry.Builder().build();
        assertEquals(AuditLogDataEntry.ENTRY_TYPE_UNKNOWN, defaultEntry.getEntryType());
        assertEquals(0L, defaultEntry.getAuditTimestampMillis());
        assertEquals(AuditLogDataEntry.FEATURE_UNSET, defaultEntry.getFeature());
        assertNull(defaultEntry.getAuditedPackageName());
        assertNull(defaultEntry.getProactiveAssistanceQueryTriggerPackageName());
        assertNull(defaultEntry.getEgressPackageName());
        assertNull(defaultEntry.getEgressedQuery());
        assertNull(defaultEntry.getResponse());
        assertNull(defaultEntry.getPaginationToken());

        // Explicit values
        AuditLogDataEntry entry =
                new AuditLogDataEntry.Builder()
                        .setAuditTimestampMillis(12345L)
                        .setAuditedPackageName("com.example.audited")
                        .setEgressedQuery("query_text")
                        .setEgressPackageName("com.example.egress")
                        .setEntryType(AuditLogDataEntry.ENTRY_TYPE_BINDER_TRANSACTION)
                        .setFeature(AuditLogDataEntry.FEATURE_PROACTIVE_ASSISTANCE)
                        .setPaginationToken("token123")
                        .setProactiveAssistanceQueryTriggerPackageName("com.example.trigger")
                        .setResponse("response_text")
                        .build();

        assertEquals(12345L, entry.getAuditTimestampMillis());
        assertEquals("com.example.audited", entry.getAuditedPackageName());
        assertEquals("query_text", entry.getEgressedQuery());
        assertEquals("com.example.egress", entry.getEgressPackageName());
        assertEquals(AuditLogDataEntry.ENTRY_TYPE_BINDER_TRANSACTION, entry.getEntryType());
        assertEquals(AuditLogDataEntry.FEATURE_PROACTIVE_ASSISTANCE, entry.getFeature());
        assertEquals("token123", entry.getPaginationToken());
        assertEquals("com.example.trigger", entry.getProactiveAssistanceQueryTriggerPackageName());
        assertEquals("response_text", entry.getResponse());

        // Parcelable check
        AuditLogDataEntry unparceled = parcelAndUnparcel(entry, AuditLogDataEntry.CREATOR);
        assertEquals(entry.getAuditTimestampMillis(), unparceled.getAuditTimestampMillis());
        assertEquals(entry.getAuditedPackageName(), unparceled.getAuditedPackageName());
        assertEquals(entry.getEgressedQuery(), unparceled.getEgressedQuery());
        assertEquals(entry.getEgressPackageName(), unparceled.getEgressPackageName());
        assertEquals(entry.getEntryType(), unparceled.getEntryType());
        assertEquals(entry.getFeature(), unparceled.getFeature());
        assertEquals(entry.getPaginationToken(), unparceled.getPaginationToken());
        assertEquals(
                entry.getProactiveAssistanceQueryTriggerPackageName(),
                unparceled.getProactiveAssistanceQueryTriggerPackageName());
        assertEquals(entry.getResponse(), unparceled.getResponse());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testAuditLogDataQuery_builderGettersDefaultsAndValidation() {
        // Defaults
        AuditLogDataQuery defaultQuery = new AuditLogDataQuery.Builder().build();
        assertNull(defaultQuery.getAuditedPackageName());
        assertFalse(defaultQuery.hasFeature());
        assertEquals(
                AuditLogDataQuery.DEFAULT_MAX_NUMBER_OF_ENTRIES,
                defaultQuery.getMaxNumberOfEntries());
        assertNull(defaultQuery.getPaginationToken());
        assertThrows(IllegalStateException.class, () -> defaultQuery.getFeature());

        // Explicit values
        AuditLogDataQuery query =
                new AuditLogDataQuery.Builder()
                        .setAuditedPackageName("com.example.audited")
                        .setFeature(AuditLogDataEntry.FEATURE_PROACTIVE_ASSISTANCE)
                        .setMaxNumberOfEntries(50)
                        .setPaginationToken("page_token")
                        .build();

        assertEquals("com.example.audited", query.getAuditedPackageName());
        assertTrue(query.hasFeature());
        assertEquals(AuditLogDataEntry.FEATURE_PROACTIVE_ASSISTANCE, query.getFeature());
        assertEquals(50, query.getMaxNumberOfEntries());
        assertEquals("page_token", query.getPaginationToken());

        AuditLogDataQuery queryNoFeature =
                new AuditLogDataQuery.Builder()
                        .setFeature(AuditLogDataEntry.FEATURE_PROACTIVE_ASSISTANCE)
                        .clearFeature()
                        .build();
        assertFalse(queryNoFeature.hasFeature());

        assertThrows(
                IllegalArgumentException.class,
                () -> new AuditLogDataQuery.Builder().setMaxNumberOfEntries(0));

        // Parcelable check
        AuditLogDataQuery unparceled = parcelAndUnparcel(query, AuditLogDataQuery.CREATOR);
        assertEquals(query.getAuditedPackageName(), unparceled.getAuditedPackageName());
        assertEquals(query.hasFeature(), unparceled.hasFeature());
        assertEquals(query.getFeature(), unparceled.getFeature());
        assertEquals(query.getMaxNumberOfEntries(), unparceled.getMaxNumberOfEntries());
        assertEquals(query.getPaginationToken(), unparceled.getPaginationToken());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testAuditLogMetadata_builderGettersAndDefaults() {
        // Defaults
        AuditLogMetadata defaultMetadata = new AuditLogMetadata.Builder().build();
        assertEquals(0L, defaultMetadata.getLastAuditTimestampMillis());
        assertEquals(0L, defaultMetadata.getDatabaseSizeBytes());

        // Explicit values
        AuditLogMetadata metadata =
                new AuditLogMetadata.Builder()
                        .setLastAuditTimestampMillis(99999L)
                        .setDatabaseSizeBytes(1024L)
                        .build();

        assertEquals(99999L, metadata.getLastAuditTimestampMillis());
        assertEquals(1024L, metadata.getDatabaseSizeBytes());

        // Parcelable check
        AuditLogMetadata unparceled = parcelAndUnparcel(metadata, AuditLogMetadata.CREATOR);
        assertEquals(
                metadata.getLastAuditTimestampMillis(), unparceled.getLastAuditTimestampMillis());
        assertEquals(metadata.getDatabaseSizeBytes(), unparceled.getDatabaseSizeBytes());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_AUDITABILITY_UPDATES)
    public void testPccAuditException_constructorsAndGetters() {
        PccAuditException ex1 = new PccAuditException("message1");
        assertEquals(PccAuditException.ERROR_UNKNOWN, ex1.getErrorCode());
        assertEquals("message1", ex1.getMessage());

        PccAuditException ex2 =
                new PccAuditException(PccAuditException.ERROR_UNAVAILABLE, "message2");
        assertEquals(PccAuditException.ERROR_UNAVAILABLE, ex2.getErrorCode());
        assertEquals("message2", ex2.getMessage());

        Throwable cause = new Throwable("cause");
        PccAuditException ex3 =
                new PccAuditException(PccAuditException.ERROR_UNAVAILABLE, "message3", cause);
        assertEquals(PccAuditException.ERROR_UNAVAILABLE, ex3.getErrorCode());
        assertEquals("message3", ex3.getMessage());
        assertEquals(cause, ex3.getCause());
    }
}


