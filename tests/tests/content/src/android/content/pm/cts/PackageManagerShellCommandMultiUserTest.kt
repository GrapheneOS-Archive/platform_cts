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

package android.content.pm.cts

import android.Manifest
import android.app.UiAutomation
import android.content.Context
import android.content.Context.RECEIVER_EXPORTED
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.Flags.FLAG_ARCHIVING
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.PackageManager.ApplicationInfoFlags
import android.content.pm.PackageManager.MATCH_ANY_USER
import android.content.pm.PackageManager.MATCH_ARCHIVED_PACKAGES
import android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS
import android.content.pm.PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS
import android.content.pm.PackageManager.MATCH_HIDDEN_UNTIL_INSTALLED_COMPONENTS
import android.content.pm.PackageManager.MATCH_KNOWN_PACKAGES
import android.content.pm.PackageManager.MATCH_SYSTEM_ONLY
import android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES
import android.content.pm.PackageManager.PackageInfoFlags
import android.content.pm.cts.PackageManagerShellCommandInstallTest.PackageBroadcastReceiver
import android.content.pm.cts.PackageManagerTest.CTS_SHIM_PACKAGE_NAME
import android.content.pm.cts.PackageManagerTest.getInstalledState
import android.content.pm.cts.PackageManagerTest.installArchivedAsUser
import android.content.pm.cts.util.AbandonAllPackageSessionsRule
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.UserManager
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.AppModeNonSdkSandbox
import android.platform.test.annotations.RequiresFlagsDisabled
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.util.Log
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.multiuser.annotations.EnsureHasSecondaryUser
import com.android.bedstead.multiuser.secondaryUser
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.users.UserReference
import com.android.bedstead.nene.users.UserType
import com.android.bedstead.nene.utils.ShellCommand
import com.android.bedstead.nene.utils.ShellCommandUtils
import com.android.compatibility.common.util.SystemUtil
import com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity
import com.google.common.truth.Expect
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

@EnsureHasSecondaryUser
@RunWith(BedsteadJUnit4::class)
@AppModeFull(reason = "Cannot query other apps if instant")
@AppModeNonSdkSandbox(reason = "SDK sandboxes cannot query other apps")
class PackageManagerShellCommandMultiUserTest {

    @JvmField
    @Rule
    val mCheckFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @JvmField
    @Rule
    val expect: Expect = Expect.create()

    companion object {

        private val TAG = PackageManagerShellCommandMultiUserTest::class.java.simpleName

        private const val TEST_APP_PACKAGE = PackageManagerShellCommandInstallTest.TEST_APP_PACKAGE
        private const val TEST_HW5 = PackageManagerShellCommandInstallTest.TEST_HW5

        private const val TEST_HW_SYSTEM_USER_ONLY =
                PackageManagerShellCommandInstallTest.TEST_HW_SYSTEM_USER_ONLY
        private const val TEST_HW_MIME_GROUP = "HelloWorldMimeGroup.apk"

        private const val TEST_PROVIDER = "TestProvider"
        private const val TEST_SERVICE = "TestService"

        private const val SYSTEM_USER_ONLY_PROVIDER = "SystemUserOnlyProvider"
        private const val SYSTEM_USER_ONLY_SERVICE = "SystemUserOnlyService"

        private const val ACTION_UPDATE_MIME_GROUP_REQUEST =
                "com.example.helloworld.UPDATE_MIME_GROUP_REQUEST"
        private const val ACTION_UPDATE_MIME_GROUP_RESPONSE =
                "com.example.helloworld.UPDATE_MIME_GROUP_RESPONSE"
        private const val EXTRA_MIME_GROUP = "EXTRA_MIME_GROUP"
        private const val EXTRA_MIME_TYPES = "EXTRA_MIME_TYPES"
        private const val MIME_GROUP = "mime_group"

        /** A list of some user types (not necessarily all). */
        private val SELECT_USER_TYPES = listOf(
            UserManager.USER_TYPE_FULL_SYSTEM,
            UserManager.USER_TYPE_FULL_SECONDARY,
            UserManager.USER_TYPE_FULL_GUEST,
            UserManager.USER_TYPE_PROFILE_MANAGED,
            UserManager.USER_TYPE_PROFILE_CLONE,
            UserManager.USER_TYPE_PROFILE_PRIVATE,
        )

        @JvmField
        @ClassRule(order = 0)
        @Rule
        val deviceState = DeviceState()

        @JvmField
        @ClassRule(order = 1)
        var mAbandonSessionsRule = AbandonAllPackageSessionsRule()

        @JvmField
        @ClassRule(order = 2)
        var mBroadcastBarrierRule = object : TestRule {
            override fun apply(base: Statement, description: Description): Statement {
                return object : Statement() {
                    override fun evaluate() {
                        if (description.isSuite()) {
                            // Run "wait-for-broadcast-idle" to clear any
                            // pending broadcasts in the System so that they do not have any
                            // impact on the tests.
                            SystemUtil.runShellCommand("am wait-for-broadcast-idle")
                        }
                        base.evaluate()
                    }
                }
            }
        }

        private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        private val uiAutomation: UiAutomation =
            InstrumentationRegistry.getInstrumentation().uiAutomation

        private var backgroundThread = HandlerThread("PackageManagerShellCommandMultiUserTest")

        fun skipTheInstallType(installTypeString: String): Boolean {
            if (installTypeString == "install-incremental" &&
                !context.packageManager.hasSystemFeature(
                    PackageManager.FEATURE_INCREMENTAL_DELIVERY)) {
                return true
            }
            return false
        }
    }

    private lateinit var primaryUser: UserReference
    private lateinit var secondaryUser: UserReference

    @Before
    fun cacheUsers() {
        primaryUser = deviceState.primaryUser()
        secondaryUser = deviceState.secondaryUser()
        Log.d(TAG, "cacheUsers: primaryUser=$primaryUser, secondaryUser=$secondaryUser")
    }

    private var mPackageVerifier: String? = null
    private var mStreamingVerificationTimeoutMs =
        PackageManagerShellCommandInstallTest.DEFAULT_STREAMING_VERIFICATION_TIMEOUT_MS

    @Before
    fun setup() {
        assumeTrue(UserManager.supportsMultipleUsers())
        assumeFalse(getUserManager().hasUserRestriction(UserManager.DISALLOW_REMOVE_USER))
        uninstallPackageSilently(TEST_APP_PACKAGE)
        assertFalse(PackageManagerShellCommandInstallTest.isAppInstalled(TEST_APP_PACKAGE))
        mPackageVerifier =
            SystemUtil.runShellCommand("settings get global verifier_verify_adb_installs")
        // Disable the package verifier for non-incremental installations to avoid the dialog
        // when installing an app.
        SystemUtil.runShellCommand("settings put global verifier_verify_adb_installs 0")
        mStreamingVerificationTimeoutMs = SystemUtil.runShellCommand(
            "settings get global streaming_verifier_timeout"
        )
            .toLongOrNull()
            ?: PackageManagerShellCommandInstallTest.DEFAULT_STREAMING_VERIFICATION_TIMEOUT_MS
    }

    @After
    fun reset() {
        uninstallPackageSilently(TEST_APP_PACKAGE)
        assertFalse(PackageManagerShellCommandInstallTest.isAppInstalled(TEST_APP_PACKAGE))
        assertEquals(null, PackageManagerShellCommandInstallTest.getSplits(TEST_APP_PACKAGE))

        // Reset the global settings to their original values.
        SystemUtil.runShellCommand(
            "settings put global verifier_verify_adb_installs $mPackageVerifier"
        )

        // Set the test override to invalid.
        setSystemProperty("debug.pm.uses_sdk_library_default_cert_digest", "invalid")
        setSystemProperty("debug.pm.prune_unused_shared_libraries_delay", "invalid")
        setSystemProperty("debug.pm.adb_verifier_override_packages", "invalid")
    }

    @Test
    fun testGetFirstInstallTime() {
        val startTimeMillisForPrimaryUser = System.currentTimeMillis()
        installPackageAsUser(TEST_HW5, primaryUser)
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))
        val origFirstInstallTimeForPrimaryUser =
            getFirstInstallTimeAsUser(TEST_APP_PACKAGE, primaryUser)
        // Validate the timestamp
        assertTrue(origFirstInstallTimeForPrimaryUser > 0)
        assertTrue(startTimeMillisForPrimaryUser < origFirstInstallTimeForPrimaryUser)
        assertTrue(System.currentTimeMillis() > origFirstInstallTimeForPrimaryUser)

        // Install again with replace and the firstInstallTime should remain the same
        installPackage(TEST_HW5)
        var firstInstallTimeForPrimaryUser =
            getFirstInstallTimeAsUser(TEST_APP_PACKAGE, primaryUser)
        assertEquals(origFirstInstallTimeForPrimaryUser, firstInstallTimeForPrimaryUser)

        // Start another user and install this test itself for that user
        var startTimeMillisForSecondaryUser = System.currentTimeMillis()
        installExistingPackageAsUser(context.packageName, secondaryUser)
        assertTrue(isAppInstalledForUser(context.packageName, secondaryUser))
        // Install test package with replace
        installPackageAsUser(TEST_HW5, secondaryUser)
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
        firstInstallTimeForPrimaryUser = getFirstInstallTimeAsUser(TEST_APP_PACKAGE, primaryUser)
        // firstInstallTime should remain unchanged for the current user
        assertEquals(origFirstInstallTimeForPrimaryUser, firstInstallTimeForPrimaryUser)
        var firstInstallTimeForSecondaryUser =
            getFirstInstallTimeAsUser(TEST_APP_PACKAGE, secondaryUser)
        // firstInstallTime for the other user should be different
        assertNotEquals(firstInstallTimeForPrimaryUser, firstInstallTimeForSecondaryUser)
        assertTrue(startTimeMillisForSecondaryUser < firstInstallTimeForSecondaryUser)
        assertTrue(System.currentTimeMillis() > firstInstallTimeForSecondaryUser)

        // Uninstall for the other user
        uninstallPackageAsUser(TEST_APP_PACKAGE, secondaryUser)
        assertFalse(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
        // Install test package as an existing package
        startTimeMillisForSecondaryUser = System.currentTimeMillis()
        installExistingPackageAsUser(TEST_APP_PACKAGE, secondaryUser)
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
        firstInstallTimeForPrimaryUser = getFirstInstallTimeAsUser(TEST_APP_PACKAGE, primaryUser)
        // firstInstallTime still remains unchanged for the current user
        assertEquals(origFirstInstallTimeForPrimaryUser, firstInstallTimeForPrimaryUser)
        firstInstallTimeForSecondaryUser =
            getFirstInstallTimeAsUser(TEST_APP_PACKAGE, secondaryUser)
        // firstInstallTime for the other user should be different
        assertNotEquals(firstInstallTimeForPrimaryUser, firstInstallTimeForSecondaryUser)
        assertTrue(startTimeMillisForSecondaryUser < firstInstallTimeForSecondaryUser)
        assertTrue(System.currentTimeMillis() > firstInstallTimeForSecondaryUser)

        // Uninstall for all users
        uninstallPackageSilently(TEST_APP_PACKAGE)
        assertFalse(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))
        assertFalse(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
        // Reinstall for all users
        installPackage(TEST_HW5)
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
        firstInstallTimeForPrimaryUser = getFirstInstallTimeAsUser(TEST_APP_PACKAGE, primaryUser)
        // First install time is now different because the package was fully uninstalled
        assertNotEquals(origFirstInstallTimeForPrimaryUser, firstInstallTimeForPrimaryUser)
        firstInstallTimeForSecondaryUser =
            getFirstInstallTimeAsUser(TEST_APP_PACKAGE, secondaryUser)
        // Same firstInstallTime because package was installed for both users at the same time
        assertEquals(firstInstallTimeForPrimaryUser, firstInstallTimeForSecondaryUser)
    }

    @Test
    @RequiresFlagsEnabled(android.multiuser
            .Flags.FLAG_ENABLE_SYSTEM_USER_ONLY_FOR_SERVICES_AND_PROVIDERS)
    fun testInstallAppHavingSystemUserOnlyComponents() {
        runWithShellPermissionIdentity(
                uiAutomation,
                {
                    installPackageAsUser(TEST_HW_SYSTEM_USER_ONLY, primaryUser)
                    assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))

                    installExistingPackageAsUser(context.packageName, secondaryUser)
                    assertTrue(isAppInstalledForUser(context.packageName, secondaryUser))
                    installPackageAsUser(TEST_HW_SYSTEM_USER_ONLY, secondaryUser)
                    assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))

                    val contextSystemUser = context.createPackageContextAsUser(
                        TEST_APP_PACKAGE,
                            0,
                        primaryUser.userHandle()
                    )
                    val contextSecondaryUser = context.createPackageContextAsUser(
                        TEST_APP_PACKAGE,
                            0,
                        secondaryUser.userHandle()
                    )

                    // Normal Providers and Services are available on both
                    // SYSTEM and SECONDARY users.
                    assertTrue(isServiceAvailable(contextSystemUser, TEST_SERVICE))
                    assertTrue(isProviderAvailable(contextSystemUser, TEST_PROVIDER))
                    assertTrue(isServiceAvailable(contextSecondaryUser, TEST_SERVICE))
                    assertTrue(isProviderAvailable(contextSecondaryUser, TEST_PROVIDER))

                    // systemUserOnly Providers and Services are available on SYSTEM user
                    assertTrue(isServiceAvailable(contextSystemUser, SYSTEM_USER_ONLY_SERVICE))
                    assertTrue(isProviderAvailable(contextSystemUser, SYSTEM_USER_ONLY_PROVIDER))
                    // systemUserOnly Providers and Services are unavailable on SECONDARY user
                    assertFalse(isServiceAvailable(contextSecondaryUser, SYSTEM_USER_ONLY_SERVICE))
                    assertFalse(
                        isProviderAvailable(contextSecondaryUser, SYSTEM_USER_ONLY_PROVIDER)
                    )
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    private fun isProviderAvailable(context: Context, providerName: String): Boolean {
        return try {
            context.contentResolver.acquireUnstableContentProviderClient(
                    "$TEST_APP_PACKAGE.$providerName") != null
        } catch (ex: Exception) {
            false
        }
    }

    private fun isServiceAvailable(context: Context, serviceName: String): Boolean {
        val systemUserOnlyServiceIntent = Intent()
        systemUserOnlyServiceIntent.setClassName(
                TEST_APP_PACKAGE,
                "$TEST_APP_PACKAGE.$serviceName"
        )

        return try {
            context.startForegroundService(systemUserOnlyServiceIntent) != null
        } catch (ex: Exception) {
            false
        }
    }

    @Test
    fun testPackageRemovedBroadcastsMultiUser() {
        if (!backgroundThread.isAlive) {
            backgroundThread.start()
        }
        val backgroundHandler = Handler(backgroundThread.looper)
        installExistingPackageAsUser(context.packageName, secondaryUser)
        installPackage(TEST_HW5)
        assertTrue(isAppInstalledForUser(context.packageName, primaryUser))
        assertTrue(isAppInstalledForUser(context.packageName, secondaryUser))
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
        val removedBroadcastReceiverForPrimaryUser = PackageBroadcastReceiver(
            TEST_APP_PACKAGE,
            primaryUser.id(),
            Intent.ACTION_PACKAGE_REMOVED
        )
        val removedBroadcastReceiverForSecondaryUser = PackageBroadcastReceiver(
            TEST_APP_PACKAGE,
            secondaryUser.id(),
            Intent.ACTION_PACKAGE_REMOVED
        )
        val fullyRemovedBroadcastReceiverForPrimaryUser = PackageBroadcastReceiver(
            TEST_APP_PACKAGE,
            primaryUser.id(),
            Intent.ACTION_PACKAGE_FULLY_REMOVED
        )
        val fullyRemovedBroadcastReceiverForSecondaryUser = PackageBroadcastReceiver(
            TEST_APP_PACKAGE,
            secondaryUser.id(),
            Intent.ACTION_PACKAGE_FULLY_REMOVED
        )
        val uidRemovedBroadcastReceiverForPrimaryUser = PackageBroadcastReceiver(
                TEST_APP_PACKAGE,
                primaryUser.id(),
                Intent.ACTION_UID_REMOVED
        )
        val uidRemovedBroadcastReceiverForSecondaryUser = PackageBroadcastReceiver(
                TEST_APP_PACKAGE,
                secondaryUser.id(),
                Intent.ACTION_UID_REMOVED
        )
        val intentFilter = IntentFilter()
        intentFilter.addAction(Intent.ACTION_PACKAGE_REMOVED)
        intentFilter.addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)
        intentFilter.addDataScheme("package")
        val intentFilterForUidRemoved = IntentFilter(Intent.ACTION_UID_REMOVED)
        runWithShellPermissionIdentity(
            uiAutomation,
            {
                val contextPrimaryUser = context.createContextAsUser(primaryUser.userHandle(), 0)
                val contextSecondaryUser = context.createContextAsUser(
                    secondaryUser.userHandle(),
                    0
                )
                try {
                    contextPrimaryUser.registerReceiver(
                            removedBroadcastReceiverForPrimaryUser,
                            intentFilter,
                            null,
                            backgroundHandler,
                            RECEIVER_EXPORTED
                    )
                    contextPrimaryUser.registerReceiver(
                            fullyRemovedBroadcastReceiverForPrimaryUser,
                            intentFilter,
                            null,
                            backgroundHandler,
                            RECEIVER_EXPORTED
                    )
                    contextSecondaryUser.registerReceiver(
                            removedBroadcastReceiverForSecondaryUser,
                            intentFilter,
                            null,
                            backgroundHandler,
                            RECEIVER_EXPORTED
                    )
                    contextSecondaryUser.registerReceiver(
                            fullyRemovedBroadcastReceiverForSecondaryUser,
                            intentFilter,
                            null,
                            backgroundHandler,
                            RECEIVER_EXPORTED
                    )
                    contextPrimaryUser.registerReceiver(
                            uidRemovedBroadcastReceiverForPrimaryUser,
                            intentFilterForUidRemoved,
                            null,
                            backgroundHandler,
                            RECEIVER_EXPORTED
                    )
                    contextSecondaryUser.registerReceiver(
                            uidRemovedBroadcastReceiverForSecondaryUser,
                            intentFilterForUidRemoved,
                            null,
                            backgroundHandler,
                            RECEIVER_EXPORTED
                    )

                    var uidPrimaryUser =
                            contextPrimaryUser.packageManager.getPackageUid(TEST_APP_PACKAGE, 0)
                    var uidSecondaryUser =
                            contextSecondaryUser.packageManager.getPackageUid(TEST_APP_PACKAGE, 0)
                    assertNotEquals(uidPrimaryUser, uidSecondaryUser)
                    // Uninstall w/o DELETE_KEEP_DATA sends PACKAGE_REMOVED, PACKAGE_FULLY_REMOVED,
                    // and UID_REMOVED broadcasts to the targeted user
                    uninstallPackageAsUser(TEST_APP_PACKAGE, secondaryUser)
                    removedBroadcastReceiverForPrimaryUser.assertBroadcastNotReceived()
                    fullyRemovedBroadcastReceiverForPrimaryUser.assertBroadcastNotReceived()
                    uidRemovedBroadcastReceiverForPrimaryUser.assertBroadcastNotReceived()
                    removedBroadcastReceiverForSecondaryUser.assertBroadcastReceived()
                    var result = removedBroadcastReceiverForSecondaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidSecondaryUser)
                    fullyRemovedBroadcastReceiverForSecondaryUser.assertBroadcastReceived()
                    result = fullyRemovedBroadcastReceiverForSecondaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidSecondaryUser)
                    uidRemovedBroadcastReceiverForSecondaryUser.assertBroadcastReceived()
                    result = uidRemovedBroadcastReceiverForSecondaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidSecondaryUser)
                    assertNull(result.extras!!.getString(Intent.EXTRA_PACKAGE_NAME, null))
                    removedBroadcastReceiverForSecondaryUser.reset()
                    fullyRemovedBroadcastReceiverForSecondaryUser.reset()
                    uidRemovedBroadcastReceiverForSecondaryUser.reset()

                    installExistingPackageAsUser(TEST_APP_PACKAGE, secondaryUser)
                    // Uninstall on both users sends the broadcasts to both users
                    uninstallPackageSilently(TEST_APP_PACKAGE)
                    removedBroadcastReceiverForPrimaryUser.assertBroadcastReceived()
                    result = removedBroadcastReceiverForPrimaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidPrimaryUser)
                    fullyRemovedBroadcastReceiverForPrimaryUser.assertBroadcastReceived()
                    result = fullyRemovedBroadcastReceiverForPrimaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidPrimaryUser)
                    uidRemovedBroadcastReceiverForPrimaryUser.assertBroadcastReceived()
                    result = uidRemovedBroadcastReceiverForPrimaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidPrimaryUser)
                    assertNull(result.extras!!.getString(Intent.EXTRA_PACKAGE_NAME, null))
                    removedBroadcastReceiverForSecondaryUser.assertBroadcastReceived()
                    result = removedBroadcastReceiverForSecondaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidSecondaryUser)
                    fullyRemovedBroadcastReceiverForSecondaryUser.assertBroadcastReceived()
                    result = fullyRemovedBroadcastReceiverForSecondaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidSecondaryUser)
                    uidRemovedBroadcastReceiverForSecondaryUser.assertBroadcastReceived()
                    result = uidRemovedBroadcastReceiverForSecondaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidSecondaryUser)
                    assertNull(result.extras!!.getString(Intent.EXTRA_PACKAGE_NAME, null))
                    removedBroadcastReceiverForPrimaryUser.reset()
                    fullyRemovedBroadcastReceiverForPrimaryUser.reset()
                    uidRemovedBroadcastReceiverForPrimaryUser.reset()
                    removedBroadcastReceiverForSecondaryUser.reset()
                    fullyRemovedBroadcastReceiverForSecondaryUser.reset()
                    uidRemovedBroadcastReceiverForSecondaryUser.reset()

                    // Uninstall with "keep data" sends the REMOVED broadcast but not the
                    // FULLY_REMOVED and UID_REMOVED. Only the targeted user will get the broadcast
                    installPackage(TEST_HW5)
                    // The UIDs have been changed after uninstall + reinstall
                    uidPrimaryUser =
                            contextPrimaryUser.packageManager.getPackageUid(TEST_APP_PACKAGE, 0)
                    uidSecondaryUser =
                            contextSecondaryUser.packageManager.getPackageUid(TEST_APP_PACKAGE, 0)
                    assertNotEquals(uidPrimaryUser, uidSecondaryUser)
                    uninstallPackageWithKeepData(TEST_APP_PACKAGE, secondaryUser)
                    removedBroadcastReceiverForPrimaryUser.assertBroadcastNotReceived()
                    fullyRemovedBroadcastReceiverForPrimaryUser.assertBroadcastNotReceived()
                    uidRemovedBroadcastReceiverForPrimaryUser.assertBroadcastNotReceived()
                    removedBroadcastReceiverForSecondaryUser.assertBroadcastReceived()
                    result = removedBroadcastReceiverForSecondaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidSecondaryUser)
                    fullyRemovedBroadcastReceiverForSecondaryUser.assertBroadcastNotReceived()
                    uidRemovedBroadcastReceiverForSecondaryUser.assertBroadcastNotReceived()
                    removedBroadcastReceiverForSecondaryUser.reset()
                    uninstallPackageWithKeepData(TEST_APP_PACKAGE, primaryUser)
                    removedBroadcastReceiverForPrimaryUser.assertBroadcastReceived()
                    result = removedBroadcastReceiverForPrimaryUser.broadcastResult
                    assertEquals(result.extras!!.getInt(Intent.EXTRA_UID, 0), uidPrimaryUser)
                    fullyRemovedBroadcastReceiverForPrimaryUser.assertBroadcastNotReceived()
                    uidRemovedBroadcastReceiverForPrimaryUser.assertBroadcastNotReceived()
                    removedBroadcastReceiverForSecondaryUser.assertBroadcastNotReceived()
                    fullyRemovedBroadcastReceiverForSecondaryUser.assertBroadcastNotReceived()
                    uidRemovedBroadcastReceiverForSecondaryUser.assertBroadcastNotReceived()
                    removedBroadcastReceiverForPrimaryUser.reset()
                } finally {
                    // Clean up
                    contextPrimaryUser.unregisterReceiver(
                            removedBroadcastReceiverForPrimaryUser
                    )
                    contextPrimaryUser.unregisterReceiver(
                            fullyRemovedBroadcastReceiverForPrimaryUser
                    )
                    contextPrimaryUser.unregisterReceiver(
                            uidRemovedBroadcastReceiverForPrimaryUser
                    )
                    contextSecondaryUser.unregisterReceiver(
                            removedBroadcastReceiverForSecondaryUser
                    )
                    contextSecondaryUser.unregisterReceiver(
                            fullyRemovedBroadcastReceiverForSecondaryUser
                    )
                    contextSecondaryUser.unregisterReceiver(
                            uidRemovedBroadcastReceiverForSecondaryUser
                    )
                    backgroundThread.interrupt()
                }
            },
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    @Test
    fun testListPackageDefaultAllUsers() {
        installPackageAsUser(TEST_HW5, primaryUser)
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))
        assertFalse(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
        var out = SystemUtil.runShellCommand(
            "pm list packages -U --user ${primaryUser.id()} $TEST_APP_PACKAGE"
        ).replace("\n", "")
        assertTrue(out.split(":").last().split(",").size == 1)
        var primaryUid = out.split(":").last().split(",").last()
        out = SystemUtil.runShellCommand(
            "pm list packages -U --user ${secondaryUser.id()} $TEST_APP_PACKAGE"
        ).replace("\n", "")
        assertEquals("", out)
        out = SystemUtil.runShellCommand("pm list packages -U $TEST_APP_PACKAGE")
            .replace("\n", "")
        var listedUids = out.split(":").last().split(",")
        assertTrue(out, listedUids.contains(primaryUid))
        // Install app on another user and verify the new UID is included in the list
        installExistingPackageAsUser(TEST_APP_PACKAGE, secondaryUser)
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
        out = SystemUtil.runShellCommand(
                "pm list packages -U --user ${primaryUser.id()} $TEST_APP_PACKAGE"
        ).replace("\n", "")
        assertTrue(out, out.split(":").last().split(",").size == 1)
        assertEquals(primaryUid, out.split(":").last().split(",").last())
        out = SystemUtil.runShellCommand(
                "pm list packages -U --user ${secondaryUser.id()} $TEST_APP_PACKAGE"
        ).replace("\n", "")
        assertTrue(out, out.split(":").last().split(",").size == 1)
        var secondaryUid = out.split(":").last().split(",").last()
        out = SystemUtil.runShellCommand("pm list packages -U $TEST_APP_PACKAGE")
            .replace("\n", "")
        listedUids = out.split(":").last().split(",")
        assertTrue(out, listedUids.contains(primaryUid))
        assertTrue(out, listedUids.contains(secondaryUid))
    }

    @Test
    fun testGrantPermissionToSecondaryUser() {
        installPackageAsUser(TEST_HW5, secondaryUser)
        assertFalse(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))
        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
        var commandResult = PackageManagerShellCommandInstallTest.executeShellCommand(
                "pm grant --all-permissions --user ${secondaryUser.id()} $TEST_APP_PACKAGE"
        ).replace("\n", "")
        assertTrue(commandResult.isEmpty())
        commandResult = PackageManagerShellCommandInstallTest.executeShellCommand(
                "pm grant --all-permissions --user ${primaryUser.id()} $TEST_APP_PACKAGE"
        ).replace("\n", "")
        assertEquals(commandResult, "Failure [package not found]")
    }

    private fun testUninstallSetup() {
        // Install this test itself for the secondary user
        installExistingPackageAsUser(context.packageName, secondaryUser)
        assertTrue(isAppInstalledForUser(context.packageName, secondaryUser))
        // Install the test package on both users
        installPackageAsUser(TEST_HW5, primaryUser)
        installPackageAsUser(TEST_HW5, secondaryUser)
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser)).isTrue()
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser)).isTrue()
        assertThat(getInstalledState(TEST_APP_PACKAGE, primaryUser.id()))
            .isEqualTo("true")
        assertThat(getInstalledState(TEST_APP_PACKAGE, secondaryUser.id()))
            .isEqualTo("true")
    }

    private fun matchFlag(packageName: String, userContext: Context, flag: Long) {
        // Expect not to throw
        userContext.packageManager.getPackageInfo(
                packageName,
                PackageInfoFlags.of(flag)
        )
    }

    private fun matchFlag(packageName: String, userContext: Context, flag: Int) {
        // Expect not to throw
        userContext.packageManager.getPackageInfo(
            packageName,
            PackageInfoFlags.of(flag.toLong())
        )
    }

    private fun notMatchFlag(packageName: String, userContext: Context, flag: Long) {
        assertThrows(PackageManager.NameNotFoundException::class.java) {
            userContext.packageManager.getPackageInfo(
                    packageName,
                    PackageInfoFlags.of(flag)
            )
        }
    }

    private fun notMatchFlag(packageName: String, userContext: Context, flag: Int) {
        assertThrows(PackageManager.NameNotFoundException::class.java) {
            userContext.packageManager.getPackageInfo(
                packageName,
                PackageInfoFlags.of(flag.toLong())
            )
        }
    }

    @Test
    fun testNullableDataDir() {
        testUninstallSetup()
        // Delete data on second user only
        uninstallPackageAsUser(TEST_APP_PACKAGE, secondaryUser)
        assertThat(getInstalledState(TEST_APP_PACKAGE, primaryUser.id())).isEqualTo("true")
        assertThat(getInstalledState(TEST_APP_PACKAGE, secondaryUser.id())).isEqualTo("false")
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser)).isTrue()
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser)).isFalse()
        runWithShellPermissionIdentity(
                uiAutomation,
                {
                    val cxtPrimaryUser = context.createContextAsUser(primaryUser.userHandle(), 0)
                    val cxtSecondaryUser = context.createContextAsUser(
                            secondaryUser.userHandle(),
                            0
                    )
                    assertThat(hasDataDir(TEST_APP_PACKAGE, cxtPrimaryUser)).isTrue()
                    assertThat(hasDataDir(TEST_APP_PACKAGE, cxtSecondaryUser)).isFalse()
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )

        testUninstallSetup()
        // Delete data on secondary user but keep data on primary user
        uninstallPackageWithKeepData(TEST_APP_PACKAGE, primaryUser)
        uninstallPackageAsUser(TEST_APP_PACKAGE, secondaryUser)

        assertThat(getInstalledState(TEST_APP_PACKAGE, primaryUser.id())).isEqualTo("false")
        assertThat(getInstalledState(TEST_APP_PACKAGE, secondaryUser.id())).isEqualTo("false")
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser)).isFalse()
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser)).isFalse()
        runWithShellPermissionIdentity(
                uiAutomation,
                {
                    val cxtPrimaryUser = context.createContextAsUser(primaryUser.userHandle(), 0)
                    val cxtSecondaryUser = context.createContextAsUser(
                            secondaryUser.userHandle(),
                            0
                    )
                    assertThat(hasDataDir(TEST_APP_PACKAGE, cxtPrimaryUser)).isTrue()
                    assertThat(hasDataDir(TEST_APP_PACKAGE, cxtSecondaryUser)).isFalse()
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    private fun hasDataDir(packageName: String, userContext: Context): Boolean {
        return getPackageInfo(
            userContext.packageManager,
            packageName,
            PackageInfoFlags.of(MATCH_KNOWN_PACKAGES.toLong())
        )?.applicationInfo?.dataDir != null
    }

    @Test
    fun testUninstallMultiUser() {
        testUninstallSetup()
        // Delete app on both users
        uninstallPackageAsUser(TEST_APP_PACKAGE, primaryUser)
        uninstallPackageAsUser(TEST_APP_PACKAGE, secondaryUser)
        assertThat(getInstalledState(TEST_APP_PACKAGE, primaryUser.id())).isNull()
        assertThat(getInstalledState(TEST_APP_PACKAGE, secondaryUser.id())).isNull()
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser)).isFalse()
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser)).isFalse()
        // Not queryable with any flag
        runWithShellPermissionIdentity(
            uiAutomation,
            {
                val cxtPrimaryUser = context.createContextAsUser(primaryUser.userHandle(), 0)
                val cxtSecondaryUser = context.createContextAsUser(secondaryUser.userHandle(), 0)
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, 0)
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, 0)
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_ANY_USER)
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_ANY_USER)
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_UNINSTALLED_PACKAGES)
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_UNINSTALLED_PACKAGES)
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_KNOWN_PACKAGES)
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_KNOWN_PACKAGES)
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_ARCHIVED_PACKAGES)
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_ARCHIVED_PACKAGES)
            },
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    @Test
    fun testUninstallWithoutKeepDataOnOneUser() {
        val preInstallTime = System.currentTimeMillis()
        testUninstallSetup()
        // Delete app on secondary user
        uninstallPackageAsUser(TEST_APP_PACKAGE, secondaryUser)
        assertThat(getInstalledState(TEST_APP_PACKAGE, primaryUser.id())).isEqualTo("true")
        assertThat(getInstalledState(TEST_APP_PACKAGE, secondaryUser.id())).isEqualTo("false")
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser)).isTrue()
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser)).isFalse()
        assertThat(getFirstInstallTimeAsUser(TEST_APP_PACKAGE, primaryUser))
                .isGreaterThan(preInstallTime)
        assertThat(getFirstInstallTimeAsUser(TEST_APP_PACKAGE, secondaryUser)).isEqualTo(0)
        runWithShellPermissionIdentity(
            uiAutomation,
            {
                val cxtPrimaryUser = context.createContextAsUser(primaryUser.userHandle(), 0)
                val cxtSecondaryUser = context.createContextAsUser(secondaryUser.userHandle(), 0)
                // Queryable without any match flag on primary user
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, 0)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_ANY_USER)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_UNINSTALLED_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_KNOWN_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_ARCHIVED_PACKAGES)
                // Queryable with MATCH_ANY_USER/MATCH_KNOWN_PACKAGES on secondary user
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, 0)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_ANY_USER)
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_UNINSTALLED_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_KNOWN_PACKAGES)
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_ARCHIVED_PACKAGES)
            },
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    @Test
    fun testUninstallWithKeepDataOnOneUser() {
        val preInstallTime = System.currentTimeMillis()
        testUninstallSetup()
        // Delete app on secondary user with DELETE_KEEP_DATA
        uninstallPackageWithKeepData(TEST_APP_PACKAGE, secondaryUser)
        assertThat(getInstalledState(TEST_APP_PACKAGE, primaryUser.id())).isEqualTo("true")
        assertThat(getInstalledState(TEST_APP_PACKAGE, secondaryUser.id())).isEqualTo("false")
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser)).isTrue()
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser)).isFalse()
        assertThat(getFirstInstallTimeAsUser(TEST_APP_PACKAGE, primaryUser))
                .isGreaterThan(preInstallTime)
        assertThat(getFirstInstallTimeAsUser(TEST_APP_PACKAGE, secondaryUser))
                .isGreaterThan(preInstallTime)
        runWithShellPermissionIdentity(
            uiAutomation,
            {
                val cxtPrimaryUser = context.createContextAsUser(primaryUser.userHandle(), 0)
                val cxtSecondaryUser = context.createContextAsUser(secondaryUser.userHandle(), 0)
                // Queryable without any match flag on primary user
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, 0)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_ANY_USER)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_UNINSTALLED_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_KNOWN_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_ARCHIVED_PACKAGES)
                // Queryable with match flags on secondary user
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, 0)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_ANY_USER)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_UNINSTALLED_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_KNOWN_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_ARCHIVED_PACKAGES)
            },
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    @Test
    fun testUninstallWithKeepDataOnBothUsers() {
        val preInstallTime = System.currentTimeMillis()
        testUninstallSetup()
        // Delete app on both users with DELETE_KEEP_DATA
        uninstallPackageWithKeepData(TEST_APP_PACKAGE, primaryUser)
        uninstallPackageWithKeepData(TEST_APP_PACKAGE, secondaryUser)
        assertThat(getInstalledState(TEST_APP_PACKAGE, primaryUser.id())).isEqualTo("false")
        assertThat(getInstalledState(TEST_APP_PACKAGE, secondaryUser.id())).isEqualTo("false")
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser)).isFalse()
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser)).isFalse()
        assertThat(getFirstInstallTimeAsUser(TEST_APP_PACKAGE, primaryUser))
                .isGreaterThan(preInstallTime)
        assertThat(getFirstInstallTimeAsUser(TEST_APP_PACKAGE, secondaryUser))
                .isGreaterThan(preInstallTime)
        runWithShellPermissionIdentity(
            uiAutomation,
            {
                val cxtPrimaryUser = context.createContextAsUser(primaryUser.userHandle(), 0)
                val cxtSecondaryUser = context.createContextAsUser(secondaryUser.userHandle(), 0)
                // Not queryable with MATCH_ANY_USER flag as the AndroidPackage object was removed
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, 0)
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_ANY_USER)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_UNINSTALLED_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_KNOWN_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_ARCHIVED_PACKAGES)
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, 0)
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_ANY_USER)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_UNINSTALLED_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_KNOWN_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_ARCHIVED_PACKAGES)
            },
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    @Test
    fun testUninstallWithKeepDataOnOneUsersAndWithoutKeepDataOnAnotherUser() {
        val preInstallTime = System.currentTimeMillis()
        testUninstallSetup()
        // Delete app on primary users without DELETE_KEEP_DATA
        uninstallPackageAsUser(TEST_APP_PACKAGE, primaryUser)
        // Delete app on secondary users with DELETE_KEEP_DATA
        uninstallPackageWithKeepData(TEST_APP_PACKAGE, secondaryUser)
        assertThat(getInstalledState(TEST_APP_PACKAGE, primaryUser.id())).isEqualTo("false")
        assertThat(getInstalledState(TEST_APP_PACKAGE, secondaryUser.id())).isEqualTo("false")
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser)).isFalse()
        assertThat(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser)).isFalse()
        assertThat(getFirstInstallTimeAsUser(TEST_APP_PACKAGE, primaryUser)).isEqualTo(0)
        assertThat(getFirstInstallTimeAsUser(TEST_APP_PACKAGE, secondaryUser))
                .isGreaterThan(preInstallTime)
        runWithShellPermissionIdentity(
            uiAutomation,
            {
                val cxtPrimaryUser = context.createContextAsUser(primaryUser.userHandle(), 0)
                val cxtSecondaryUser = context.createContextAsUser(secondaryUser.userHandle(), 0)
                // Only queryable with MATCH_KNOWN_PACKAGES flag on primary user
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, 0)
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_ANY_USER)
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_UNINSTALLED_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_KNOWN_PACKAGES)
                notMatchFlag(TEST_APP_PACKAGE, cxtPrimaryUser, MATCH_ARCHIVED_PACKAGES)
                // Queryable on secondary user with MATCH_UNINSTALLED_PACKAGES/MATCH_KNOWN_PACKAGES
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, 0)
                notMatchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_ANY_USER)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_UNINSTALLED_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_KNOWN_PACKAGES)
                matchFlag(TEST_APP_PACKAGE, cxtSecondaryUser, MATCH_ARCHIVED_PACKAGES)
            },
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    @Test
    @RequiresFlagsDisabled(
        android.content.pm.Flags.FLAG_RETURN_ONLY_SYSTEM_APPS_INSTALLED_IN_USER
    )
    fun testDeleteSystemAppMultiuserWithRoot_systemAppReturnedEvenIfNotInstalledForUser_flagDisabled() {
        assertShellCommandRootPermission()

        val ctsShimPackageInfo = getPackageInfo(
            context.packageManager,
            CTS_SHIM_PACKAGE_NAME,
            PackageInfoFlags.of((MATCH_SYSTEM_ONLY or MATCH_KNOWN_PACKAGES).toLong())
        )
        // Skip the test if CtsShim cannot be found
        assumeTrue(ctsShimPackageInfo != null)

        installExistingPackageAsUser(context.packageName, primaryUser)
        installExistingPackageAsUser(context.packageName, secondaryUser)
        installExistingPackageAsUser(CTS_SHIM_PACKAGE_NAME, primaryUser)
        installExistingPackageAsUser(CTS_SHIM_PACKAGE_NAME, secondaryUser)

        try {
            runWithShellPermissionIdentity(
                uiAutomation,
                {
                    // Delete the system package with DELETE_SYSTEM_APP on primary user. Since
                    // device has multiple users, the package will be uninstalled for that user.
                    ShellCommand.builderForUser(primaryUser, "pm uninstall")
                        .asRoot(true)
                        .addOperand(CTS_SHIM_PACKAGE_NAME)
                        .execute()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        primaryUser.id(),
                        0
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        primaryUser.id(),
                        MATCH_DISABLED_COMPONENTS.toLong()
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        primaryUser.id(),
                        MATCH_DISABLED_UNTIL_USED_COMPONENTS.toLong()
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        primaryUser.id(),
                        MATCH_HIDDEN_UNTIL_INSTALLED_COMPONENTS.toLong()
                    )).isTrue()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        primaryUser.id(),
                        MATCH_KNOWN_PACKAGES.toLong()
                    )).isTrue()
                    // Delete the system package with DELETE_SYSTEM_APP on secondary user
                    ShellCommand.builderForUser(secondaryUser, "pm uninstall")
                        .asRoot(true)
                        .addOperand(CTS_SHIM_PACKAGE_NAME)
                        .execute()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        secondaryUser.id(),
                        0
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        secondaryUser.id(),
                        MATCH_DISABLED_COMPONENTS.toLong()
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        secondaryUser.id(),
                        MATCH_DISABLED_UNTIL_USED_COMPONENTS.toLong()
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        secondaryUser.id(),
                        MATCH_HIDDEN_UNTIL_INSTALLED_COMPONENTS.toLong()
                    )).isTrue()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        secondaryUser.id(),
                        MATCH_KNOWN_PACKAGES.toLong()
                    )).isTrue()
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
            )
        } finally {
            installExistingPackageAsUser(CTS_SHIM_PACKAGE_NAME, primaryUser)
            installExistingPackageAsUser(CTS_SHIM_PACKAGE_NAME, secondaryUser)
        }
    }

    @Test
    @RequiresFlagsEnabled(
        android.content.pm.Flags.FLAG_RETURN_ONLY_SYSTEM_APPS_INSTALLED_IN_USER
    )
    fun testDeleteSystemAppMultiuserWithRoot_systemAppOnlyReturnedIfInstalledForUser_flagEnabled() {
        // The API behavior change to return only system apps installed in user
        // is enabled for callers with targetSdk higher than CINNAMON_BUN.
        assumeTrue(
            context.applicationInfo.targetSdkVersion > Build.VERSION_CODES.CINNAMON_BUN)
        assertShellCommandRootPermission()

        val ctsShimPackageInfo = getPackageInfo(
            context.packageManager,
            CTS_SHIM_PACKAGE_NAME,
            PackageInfoFlags.of((MATCH_SYSTEM_ONLY or MATCH_KNOWN_PACKAGES).toLong())
        )
        // Skip the test if CtsShim cannot be found
        assumeTrue(ctsShimPackageInfo != null)

        installExistingPackageAsUser(context.packageName, primaryUser)
        installExistingPackageAsUser(context.packageName, secondaryUser)
        installExistingPackageAsUser(CTS_SHIM_PACKAGE_NAME, primaryUser)
        installExistingPackageAsUser(CTS_SHIM_PACKAGE_NAME, secondaryUser)

        try {
            runWithShellPermissionIdentity(
                uiAutomation,
                {
                    // Delete the system package with DELETE_SYSTEM_APP on primary user. Since
                    // device has multiple users, the package will be uninstalled for that user.
                    ShellCommand.builderForUser(primaryUser, "pm uninstall")
                        .asRoot(true)
                        .addOperand(CTS_SHIM_PACKAGE_NAME)
                        .execute()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        primaryUser.id(),
                        0
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        primaryUser.id(),
                        MATCH_DISABLED_COMPONENTS.toLong()
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        primaryUser.id(),
                        MATCH_DISABLED_UNTIL_USED_COMPONENTS.toLong()
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        primaryUser.id(),
                        MATCH_HIDDEN_UNTIL_INSTALLED_COMPONENTS.toLong()
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        primaryUser.id(),
                        MATCH_KNOWN_PACKAGES.toLong()
                    )).isTrue()
                    // Delete the system package with DELETE_SYSTEM_APP on secondary user
                    ShellCommand.builderForUser(secondaryUser, "pm uninstall")
                        .asRoot(true)
                        .addOperand(CTS_SHIM_PACKAGE_NAME)
                        .execute()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        secondaryUser.id(),
                        0
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        secondaryUser.id(),
                        MATCH_DISABLED_COMPONENTS.toLong()
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        secondaryUser.id(),
                        MATCH_DISABLED_UNTIL_USED_COMPONENTS.toLong()
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        secondaryUser.id(),
                        MATCH_HIDDEN_UNTIL_INSTALLED_COMPONENTS.toLong()
                    )).isFalse()
                    assertThat(PackageManagerTest.matchesInstalled(
                        context.packageManager,
                        CTS_SHIM_PACKAGE_NAME,
                        secondaryUser.id(),
                        MATCH_KNOWN_PACKAGES.toLong()
                    )).isTrue()
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
            )
        } finally {
            installExistingPackageAsUser(CTS_SHIM_PACKAGE_NAME, primaryUser)
            installExistingPackageAsUser(CTS_SHIM_PACKAGE_NAME, secondaryUser)
        }
    }

    @Test
    fun testDeleteSystemAppMultiuserWithoutRoot() {
        val ctsShimPackageInfo = getPackageInfo(
            context.packageManager,
            CTS_SHIM_PACKAGE_NAME,
            PackageInfoFlags.of((MATCH_SYSTEM_ONLY or MATCH_KNOWN_PACKAGES).toLong())
        )
        // Skip the test if CtsShim cannot be found
        assumeTrue(ctsShimPackageInfo != null)
        runWithShellPermissionIdentity(
                uiAutomation,
                {
                    assertThat(
                        SystemUtil.runShellCommand(
                            "pm uninstall --user ${primaryUser.id()} $CTS_SHIM_PACKAGE_NAME"
                        )
                    ).contains("Failure")
                    assertThat(PackageManagerTest.matchesInstalled(
                            context.packageManager,
                            CTS_SHIM_PACKAGE_NAME,
                            primaryUser.id(),
                            0
                    )).isTrue()
                    assertThat(
                        SystemUtil.runShellCommand(
                            "pm uninstall --user ${secondaryUser.id()} $CTS_SHIM_PACKAGE_NAME"
                        )
                    ).contains("Failure")
                    assertThat(PackageManagerTest.matchesInstalled(
                            context.packageManager,
                            CTS_SHIM_PACKAGE_NAME,
                            secondaryUser.id(),
                            0
                    )).isTrue()
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ARCHIVING)
    fun testInstallArchived() {
        installArchivedPackageAsUser(TEST_APP_PACKAGE, TEST_HW5, primaryUser)
        assertTrue(isPackagePresentForUser(TEST_APP_PACKAGE, primaryUser))
        assertTrue(isPackagePresentForUser(TEST_APP_PACKAGE, secondaryUser))
        assertFalse(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))
        assertFalse(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
        assertThat(getInstalledState(TEST_APP_PACKAGE, primaryUser.id()))
                .isEqualTo("false")
        assertThat(getInstalledState(TEST_APP_PACKAGE, secondaryUser.id()))
                .isEqualTo("false")

        val newUser = TestApis.users().createUser()
                .type(TestApis.users().supportedType(UserType.SECONDARY_USER_TYPE_NAME))
                .createAndStart()
        try {
            assertThat(getInstalledState(TEST_APP_PACKAGE, primaryUser.id()))
                    .isEqualTo("false")
            assertThat(getInstalledState(TEST_APP_PACKAGE, secondaryUser.id()))
                    .isEqualTo("false")
            assertThat(getInstalledState(TEST_APP_PACKAGE, newUser.id()))
                    .isEqualTo("false")

            // Now install normally
            installPackageAsUser(TEST_HW5, primaryUser)
            assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))
            assertFalse(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))
            assertFalse(isAppInstalledForUser(TEST_APP_PACKAGE, newUser))
        } finally {
            newUser.removeWhenPossible()
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream"
    )
    @Test
    fun testUpdateMimeGroup_changed_onlyInstalledUserReceivedBroadcast() {
        if (!backgroundThread.isAlive) {
            backgroundThread.start()
        }
        val backgroundHandler = Handler(backgroundThread.looper)
        val packageName = context.packageName
        installExistingPackageAsUser(packageName, secondaryUser)

        assertTrue(isAppInstalledForUser(packageName, primaryUser))
        assertTrue(isAppInstalledForUser(packageName, secondaryUser))

        installPackageAsUser(TEST_HW_MIME_GROUP, primaryUser)

        assertTrue(isAppInstalledForUser(TEST_APP_PACKAGE, primaryUser))
        assertFalse(isAppInstalledForUser(TEST_APP_PACKAGE, secondaryUser))

        val changedBroadcastReceiverForPrimaryUser = PackageBroadcastReceiver(
                TEST_APP_PACKAGE,
                primaryUser.id(),
                Intent.ACTION_PACKAGE_CHANGED
        )
        val changedBroadcastReceiverForSecondaryUser = PackageBroadcastReceiver(
                TEST_APP_PACKAGE,
                secondaryUser.id(),
                Intent.ACTION_PACKAGE_CHANGED
        )
        val mimeGroupResponseBroadcastReceiverForPrimaryUser = PackageBroadcastReceiver(
                TEST_APP_PACKAGE,
                primaryUser.id(),
                ACTION_UPDATE_MIME_GROUP_RESPONSE
        )
        val intentFilter = IntentFilter()
        intentFilter.addAction(Intent.ACTION_PACKAGE_CHANGED)
        intentFilter.addDataScheme("package")
        runWithShellPermissionIdentity(
                uiAutomation,
                {
                    val contextPrimaryUser = context.createContextAsUser(
                            primaryUser.userHandle(),
                            0
                    )
                    val contextSecondaryUser = context.createContextAsUser(
                            secondaryUser.userHandle(),
                            0
                    )
                    try {
                        // Clean the mime group first
                        contextPrimaryUser.packageManager.setMimeGroup(MIME_GROUP, emptySet())

                        contextPrimaryUser.registerReceiver(
                                changedBroadcastReceiverForPrimaryUser,
                                intentFilter,
                                null,
                                backgroundHandler,
                                RECEIVER_EXPORTED
                        )
                        contextSecondaryUser.registerReceiver(
                                changedBroadcastReceiverForSecondaryUser,
                                intentFilter,
                                null,
                                backgroundHandler,
                                RECEIVER_EXPORTED
                        )
                        contextPrimaryUser.registerReceiver(
                                mimeGroupResponseBroadcastReceiverForPrimaryUser,
                                IntentFilter(ACTION_UPDATE_MIME_GROUP_RESPONSE),
                                null,
                                backgroundHandler,
                                RECEIVER_EXPORTED
                        )

                        // update mimeGroup via intent
                        val mimeTypes = arrayListOf("text/*")
                        val intent = Intent(ACTION_UPDATE_MIME_GROUP_REQUEST)
                        intent.setPackage(TEST_APP_PACKAGE)
                        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                        intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        intent.putExtra(EXTRA_MIME_GROUP, MIME_GROUP)
                        intent.putStringArrayListExtra(EXTRA_MIME_TYPES, mimeTypes)
                        contextPrimaryUser.sendBroadcast(intent)

                        // make sure the setMimeGroup is called
                        mimeGroupResponseBroadcastReceiverForPrimaryUser.assertBroadcastReceived()

                        // Only the primary user receives the broadcast and the values are
                        // the same
                        changedBroadcastReceiverForPrimaryUser.assertBroadcastReceived()
                        assertReceivedComponents(
                                changedBroadcastReceiverForPrimaryUser.broadcastResult,
                                TEST_APP_PACKAGE
                        )
                        changedBroadcastReceiverForSecondaryUser.assertBroadcastNotReceived()
                    } finally {
                        contextPrimaryUser.unregisterReceiver(
                                changedBroadcastReceiverForPrimaryUser
                        )
                        contextPrimaryUser.unregisterReceiver(
                                mimeGroupResponseBroadcastReceiverForPrimaryUser
                        )
                        contextSecondaryUser.unregisterReceiver(
                                changedBroadcastReceiverForSecondaryUser
                        )
                        contextPrimaryUser.packageManager.setMimeGroup(MIME_GROUP, emptySet())
                        backgroundThread.interrupt()
                    }
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream"
    )
    @Test
    fun testUpdateMimeGroup_changed() {
        if (!backgroundThread.isAlive) {
            backgroundThread.start()
        }
        val backgroundHandler = Handler(backgroundThread.looper)
        val packageName = context.packageName
        installExistingPackageAsUser(packageName, secondaryUser)
        assertTrue(isAppInstalledForUser(packageName, primaryUser))
        assertTrue(isAppInstalledForUser(packageName, secondaryUser))
        val changedBroadcastReceiverForPrimaryUser = PackageBroadcastReceiver(
                packageName,
                primaryUser.id(),
                Intent.ACTION_PACKAGE_CHANGED
        )
        val changedBroadcastReceiverForSecondaryUser = PackageBroadcastReceiver(
                packageName,
                secondaryUser.id(),
                Intent.ACTION_PACKAGE_CHANGED
        )
        val intentFilter = IntentFilter()
        intentFilter.addAction(Intent.ACTION_PACKAGE_CHANGED)
        intentFilter.addDataScheme("package")
        runWithShellPermissionIdentity(
                uiAutomation,
                {
                    val contextPrimaryUser = context.createContextAsUser(
                            primaryUser.userHandle(),
                            0
                    )
                    val contextSecondaryUser = context.createContextAsUser(
                            secondaryUser.userHandle(),
                            0
                    )
                    try {
                        // Clean the mime group first
                        contextPrimaryUser.packageManager.setMimeGroup(MIME_GROUP, emptySet())

                        contextPrimaryUser.registerReceiver(
                                changedBroadcastReceiverForPrimaryUser,
                                intentFilter,
                                null,
                                backgroundHandler,
                                RECEIVER_EXPORTED
                        )
                        contextSecondaryUser.registerReceiver(
                                changedBroadcastReceiverForSecondaryUser,
                                intentFilter,
                                null,
                                backgroundHandler,
                                RECEIVER_EXPORTED
                        )
                        val mimeTypes1 = setOf("text/*")
                        // update mimeGroup on the primary user
                        contextPrimaryUser.packageManager.setMimeGroup(MIME_GROUP, mimeTypes1)

                        // both primary and secondary users receive the broadcast and the values are
                        // the same
                        changedBroadcastReceiverForPrimaryUser.assertBroadcastReceived()
                        assertReceivedComponents(
                                changedBroadcastReceiverForPrimaryUser.broadcastResult,
                                packageName
                        )
                        assertThat(contextPrimaryUser.packageManager.getMimeGroup(MIME_GROUP))
                                .isEqualTo(mimeTypes1)
                        changedBroadcastReceiverForSecondaryUser.assertBroadcastReceived()
                        assertReceivedComponents(
                                changedBroadcastReceiverForSecondaryUser.broadcastResult,
                                packageName
                        )
                        assertThat(contextSecondaryUser.packageManager.getMimeGroup(MIME_GROUP))
                                .isEqualTo(mimeTypes1)

                        changedBroadcastReceiverForPrimaryUser.reset()
                        changedBroadcastReceiverForSecondaryUser.reset()

                        val mimeTypes2 = setOf("text/plain")
                        // update mimeGroup on the second user
                        contextSecondaryUser.packageManager.setMimeGroup(MIME_GROUP, mimeTypes2)

                        // both primary and secondary users receive the broadcast and the values are
                        // the same
                        changedBroadcastReceiverForPrimaryUser.assertBroadcastReceived()
                        assertReceivedComponents(
                                changedBroadcastReceiverForPrimaryUser.broadcastResult,
                                packageName
                        )
                        assertThat(contextPrimaryUser.packageManager.getMimeGroup(MIME_GROUP))
                                .isEqualTo(mimeTypes2)
                        changedBroadcastReceiverForSecondaryUser.assertBroadcastReceived()
                        assertReceivedComponents(
                                changedBroadcastReceiverForSecondaryUser.broadcastResult,
                                packageName
                        )
                        assertThat(contextSecondaryUser.packageManager.getMimeGroup(MIME_GROUP))
                                .isEqualTo(mimeTypes2)
                    } finally {
                        contextPrimaryUser.unregisterReceiver(
                                changedBroadcastReceiverForPrimaryUser
                        )
                        contextSecondaryUser.unregisterReceiver(
                                changedBroadcastReceiverForSecondaryUser
                        )
                        contextPrimaryUser.packageManager.setMimeGroup(MIME_GROUP, emptySet())
                        backgroundThread.interrupt()
                    }
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream"
    )
    @Test
    fun testUpdateMimeGroup_noChanged_noBroadcastReceived() {
        if (!backgroundThread.isAlive) {
            backgroundThread.start()
        }
        val backgroundHandler = Handler(backgroundThread.looper)
        val packageName = context.packageName
        installExistingPackageAsUser(packageName, secondaryUser)
        assertTrue(isAppInstalledForUser(packageName, primaryUser))
        assertTrue(isAppInstalledForUser(packageName, secondaryUser))
        val changedBroadcastReceiverForPrimaryUser = PackageBroadcastReceiver(
                packageName,
                primaryUser.id(),
                Intent.ACTION_PACKAGE_CHANGED
        )
        val changedBroadcastReceiverForSecondaryUser = PackageBroadcastReceiver(
                packageName,
                secondaryUser.id(),
                Intent.ACTION_PACKAGE_CHANGED
        )
        val intentFilter = IntentFilter()
        intentFilter.addAction(Intent.ACTION_PACKAGE_CHANGED)
        intentFilter.addDataScheme("package")
        runWithShellPermissionIdentity(
                uiAutomation,
                {
                    val contextPrimaryUser = context.createContextAsUser(
                            primaryUser.userHandle(),
                            0
                    )
                    val contextSecondaryUser = context.createContextAsUser(
                            secondaryUser.userHandle(),
                            0
                    )
                    try {
                        contextPrimaryUser.registerReceiver(
                                changedBroadcastReceiverForPrimaryUser,
                                intentFilter,
                                null,
                                backgroundHandler,
                                RECEIVER_EXPORTED
                        )
                        contextSecondaryUser.registerReceiver(
                                changedBroadcastReceiverForSecondaryUser,
                                intentFilter,
                                null,
                                backgroundHandler,
                                RECEIVER_EXPORTED
                        )

                        val mimeTypes = contextPrimaryUser.packageManager.getMimeGroup(MIME_GROUP)
                        // mimeGroup is not changed on the primary user and no broadcasts are
                        // received
                        contextPrimaryUser.packageManager.setMimeGroup(MIME_GROUP, mimeTypes)

                        changedBroadcastReceiverForPrimaryUser.assertBroadcastNotReceived()
                        changedBroadcastReceiverForSecondaryUser.assertBroadcastNotReceived()

                        changedBroadcastReceiverForPrimaryUser.reset()
                        changedBroadcastReceiverForSecondaryUser.reset()

                        // mimeGroup is not changed on the secondary user and no broadcasts are
                        // received
                        contextSecondaryUser.packageManager.setMimeGroup(MIME_GROUP, mimeTypes)

                        changedBroadcastReceiverForPrimaryUser.assertBroadcastNotReceived()
                        changedBroadcastReceiverForSecondaryUser.assertBroadcastNotReceived()
                    } finally {
                        contextPrimaryUser.unregisterReceiver(
                                changedBroadcastReceiverForPrimaryUser
                        )
                        contextSecondaryUser.unregisterReceiver(
                                changedBroadcastReceiverForSecondaryUser
                        )
                        backgroundThread.interrupt()
                    }
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    @Test
    fun testGetMaxUsers() {
        val userManager = context.getSystemService(UserManager::class.java)!!

        runWithShellPermissionIdentity(
            uiAutomation,
            {
            for (userType in SELECT_USER_TYPES) {
                val expectedMaxUsers = userManager.getCurrentAllowedNumberOfUsers(userType)
                val shellOutput = SystemUtil.runShellCommand(
                    "pm get-max-users --user-type $userType"
                ).trim()
                assertThat(
                    shellOutput
                ).isEqualTo("Maximum supported users of type $userType: $expectedMaxUsers")
            }
        },
            Manifest.permission.CREATE_USERS
        )
    }

    @Test
    fun testGetRemainingUserCount() {
        val userManager = context.getSystemService(UserManager::class.java)!!

        runWithShellPermissionIdentity(
            uiAutomation,
            {
            for (userType in SELECT_USER_TYPES) {
                val expectedRemainingCount = userManager.getRemainingCreatableUserCount(userType)
                val shellOutput = SystemUtil.runShellCommand(
                    "pm get-remaining-user-count --user-type $userType"
                ).trim()
                assertThat(
                    shellOutput
                ).isEqualTo("Remaining creatable users of type $userType: $expectedRemainingCount")
            }
        },
            Manifest.permission.CREATE_USERS
        )
    }

    @Test
    @RequiresFlagsEnabled(
        android.content.pm.Flags.FLAG_RETURN_ONLY_SYSTEM_APPS_INSTALLED_IN_USER
    )
    fun testSystemAppNotReturnedIfNotInstalledForUser_flagEnabled() {
        // The API behavior change to return only system apps installed in user
        // is enabled for callers with targetSdk higher than CINNAMON_BUN.
        assumeTrue(
            context.applicationInfo.targetSdkVersion > Build.VERSION_CODES.CINNAMON_BUN)
        assertShellCommandRootPermission()

        // Only run test if there are two or more non-system users. This is to
        // avoid the test failing on HSUM and auto. See b/525259424
        val users = returnTwoNonSystemUserReferences()
        assumeTwoNonSystemUsersExist(users)
        val user1 = users.get(0)
        val user2 = users.get(1)

        // Ensure the test package is installed in both users
        installExistingPackageAsUser(context.packageName, user1)
        installExistingPackageAsUser(context.packageName, user2)

        val testApp = CTS_SHIM_PACKAGE_NAME

        // Ensure the system app is installed in both users
        installExistingPackageAsUser(testApp, user1)
        installExistingPackageAsUser(testApp, user2)

        // Context and PackageManager for first test user
        val user1Context = context.createContextAsUser(user1.userHandle(), 0)
        val pmUser1 = user1Context.packageManager

        // Context and PackageManager for second test user
        val user2Context = context.createContextAsUser(user2.userHandle(), 0)
        val pmUser2 = user2Context.packageManager

        // Assert that both users initially have the package in MATCH_UNINSTALLED_PACKAGES
        runWithShellPermissionIdentity(
            uiAutomation,
            {
                // getInstalledPackages and getInstalledApplications before uninstall
                val packageInfos1Before = pmUser1.getInstalledPackages(
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfos1Before = pmUser1.getInstalledApplications(
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val packageInfos2Before = pmUser2.getInstalledPackages(
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfos2Before = pmUser2.getInstalledApplications(
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                assertBothUsersHavePackageInstalled(
                    packageInfos1Before,
                    appInfos1Before,
                    packageInfos2Before,
                    appInfos2Before,
                    testApp,
                    user1,
                    user2,
                )

                // getPackageInfo and getApplicationInfo before uninstall
                val packageInfo1Before = getPackageInfo(
                    pmUser1,
                    testApp,
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfo1Before = getApplicationInfo(
                    pmUser1,
                    testApp,
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val packageInfo2Before = getPackageInfo(
                    pmUser2,
                    testApp,
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfo2Before = getApplicationInfo(
                    pmUser2,
                    testApp,
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                assertBothUsersHavePackageInstalled(
                    packageInfo1Before,
                    appInfo1Before,
                    packageInfo2Before,
                    appInfo2Before,
                    testApp,
                    user1,
                    user2,
                )
            },
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )

        try {
            // Uninstall the package for the user2 using root permission
            ShellCommand.builderForUser(user2, "pm uninstall")
                .asRoot(true)
                .addOperand(testApp)
                .execute()

            // Assert package returns for first user but not second user
            runWithShellPermissionIdentity(
                uiAutomation,
                {
                    // getInstalledPackages and getInstalledApplications after uninstall
                    val packageInfosUser1After = pmUser1.getInstalledPackages(
                        PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                    )
                    val pkgFoundUser1After = packageInfosUser1After.any {
                        testApp == it.packageName
                    }
                    expect
                        .withMessage(
                            "getInstalledPackages(userId=%s) contains %s",
                            user1.id(),
                            testApp
                        )
                        .that(pkgFoundUser1After).isTrue()

                    val appInfosUser1After = pmUser1.getInstalledApplications(
                        ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                    )
                    val appFoundUser1After = appInfosUser1After.any { testApp == it.packageName }
                    expect
                        .withMessage(
                            "getInstalledApplications(userId=%s) contains %s",
                            user1.id(),
                            testApp
                        )
                        .that(appFoundUser1After).isTrue()

                    val packageInfosUser2After = pmUser2.getInstalledPackages(
                        PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                    )
                    val pkgFoundUser2After = packageInfosUser2After.any {
                        testApp == it.packageName
                    }
                    expect
                        .withMessage(
                            "getInstalledPackages(userId=%s) contains %s",
                            user2.id(),
                            testApp
                        )
                        .that(pkgFoundUser2After).isFalse()

                    val appInfosUser2After = pmUser2.getInstalledApplications(
                        ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                    )
                    val appFoundUser2After = appInfosUser2After.any { testApp == it.packageName }
                    expect
                        .withMessage(
                            "getInstalledApplications(userId=%s) contains %s",
                            user2.id(),
                            testApp
                        )
                        .that(appFoundUser2After).isFalse()

                    // getPackageInfo and getApplicationInfo after uninstall
                    val packageInfoUser1After = getPackageInfo(
                        pmUser1,
                        testApp,
                        PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                    )
                    expect
                        .withMessage(
                            "getPackageInfo(userId=%s, packageName=%s)",
                            user1.id(),
                            testApp
                        )
                        .that(packageInfoUser1After).isNotNull()

                    val appInfoUser1After = getApplicationInfo(
                        pmUser1,
                        testApp,
                        ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                    )
                    expect
                        .withMessage(
                            "getApplicationInfo(userId=%s, packageName=%s)",
                            user1.id(),
                            testApp
                        )
                        .that(appInfoUser1After).isNotNull()

                    assertThrows(PackageManager.NameNotFoundException::class.java) {
                        pmUser2.getPackageInfo(
                            testApp,
                            PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                        )
                    }
                    assertThrows(PackageManager.NameNotFoundException::class.java) {
                        pmUser2.getApplicationInfo(
                            testApp,
                            ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                        )
                    }
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
            )
        } finally {
            // Restore the package for the 2nd user
            installExistingPackageAsUser(testApp, user2)
        }
    }

    @Test
    @RequiresFlagsDisabled(
        android.content.pm.Flags.FLAG_RETURN_ONLY_SYSTEM_APPS_INSTALLED_IN_USER
    )
    fun testSystemAppReturnedEvenIfNotInstalledForUser_flagDisabled() {
        assertShellCommandRootPermission()

        // Only run test if there are two or more non-system users. This is to
        // avoid the test failing on HSUM and auto. See b/525259424
        val users = returnTwoNonSystemUserReferences()
        assumeTwoNonSystemUsersExist(users)
        val user1 = users.get(0)
        val user2 = users.get(1)

        // Ensure the test package is installed in both users
        installExistingPackageAsUser(context.packageName, user1)
        installExistingPackageAsUser(context.packageName, user2)

        val testApp = CTS_SHIM_PACKAGE_NAME

        // Ensure the system app is installed in both users
        installExistingPackageAsUser(testApp, user1)
        installExistingPackageAsUser(testApp, user2)

        // Context and PackageManager for first test user
        val user1Context = context.createContextAsUser(user1.userHandle(), 0)
        val pmUser1 = user1Context.packageManager

        // Context and PackageManager for second test user
        val user2Context = context.createContextAsUser(user2.userHandle(), 0)
        val pmUser2 = user2Context.packageManager

        // Assert that both users initially have the package in MATCH_UNINSTALLED_PACKAGES
        runWithShellPermissionIdentity(
            uiAutomation,
            {
                // getInstalledPackages and getInstalledApplications before uninstall
                val packageInfos1Before = pmUser1.getInstalledPackages(
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfos1Before = pmUser1.getInstalledApplications(
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val packageInfos2Before = pmUser2.getInstalledPackages(
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfos2Before = pmUser2.getInstalledApplications(
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                assertBothUsersHavePackageInstalled(
                    packageInfos1Before,
                    appInfos1Before,
                    packageInfos2Before,
                    appInfos2Before,
                    testApp,
                    user1,
                    user2,
                )

                // getPackageInfo and getApplicationInfo before uninstall
                val packageInfo1Before = getPackageInfo(
                    pmUser1,
                    testApp,
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfo1Before = getApplicationInfo(
                    pmUser1,
                    testApp,
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val packageInfo2Before = getPackageInfo(
                    pmUser2,
                    testApp,
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfo2Before = getApplicationInfo(
                    pmUser2,
                    testApp,
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                assertBothUsersHavePackageInstalled(
                    packageInfo1Before,
                    appInfo1Before,
                    packageInfo2Before,
                    appInfo2Before,
                    testApp,
                    user1,
                    user2,
                )
            },
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )

        try {
            // Uninstall the package for the user2 using root permission
            ShellCommand.builderForUser(user2, "pm uninstall")
                .asRoot(true)
                .addOperand(testApp)
                .execute()

            // Assert package returns for first user and also for second user
            runWithShellPermissionIdentity(
            uiAutomation,
            {
                 // getInstalledPackages and getInstalledApplications after uninstall
                val packageInfos1After = pmUser1.getInstalledPackages(
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfos1After = pmUser1.getInstalledApplications(
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val packageInfos2After = pmUser2.getInstalledPackages(
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfos2After = pmUser2.getInstalledApplications(
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                assertBothUsersHavePackageInstalled(
                    packageInfos1After,
                    appInfos1After,
                    packageInfos2After,
                    appInfos2After,
                    testApp,
                    user1,
                    user2,
                )

                // getPackageInfo and getApplicationInfo after uninstall
                val packageInfo1After = getPackageInfo(
                    pmUser1,
                    testApp,
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfo1After = getApplicationInfo(
                    pmUser1,
                    testApp,
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val packageInfo2After = getPackageInfo(
                    pmUser2,
                    testApp,
                    PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                val appInfo2After = getApplicationInfo(
                    pmUser2,
                    testApp,
                    ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                )
                assertBothUsersHavePackageInstalled(
                    packageInfo1After,
                    appInfo1After,
                    packageInfo2After,
                    appInfo2After,
                    testApp,
                    user1,
                    user2,
                )
            },
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
        } finally {
            // Restore the package for the 2nd user
            installExistingPackageAsUser(testApp, user2)
        }
    }

    private fun assertShellCommandRootPermission() {
        assumeTrue("Root is required to uninstall system apps",
            ShellCommandUtils.isRootAvailable())
    }

    private fun assumeTwoNonSystemUsersExist(users: List<UserReference>) {
        return assumeTrue("More than two non-system users are required for this test",
            users.size == 2)
    }

    private fun returnTwoNonSystemUserReferences() : List<UserReference> {
        val userReferences = mutableListOf<UserReference>()
        for (user in TestApis.users().all()) {
            // Skip user0 (the system user)
            if (user.id() == 0) {
                continue
            }
            userReferences.add(user)
            if (userReferences.size == 2) {
                break
            }
        }
        return userReferences
    }

    private fun assertBothUsersHavePackageInstalled(
        packageInfos1: List<PackageInfo>,
        appInfos1: List<ApplicationInfo>,
        packageInfos2: List<PackageInfo>,
        appInfos2: List<ApplicationInfo>,
        testApp: String,
        user1: UserReference,
        user2: UserReference
    ) {
        val pkgFound1 = packageInfos1.any { testApp == it.packageName }
        expect
            .withMessage("getInstalledPackages(userId=%s) contains %s", user1.id(), testApp)
            .that(pkgFound1).isTrue()
        val appFound1 = appInfos1.any { testApp == it.packageName }
        expect
            .withMessage("getInstalledApplications(userId=%s) contains %s", user1.id(), testApp)
            .that(appFound1).isTrue()
        val pkgFound2 = packageInfos2.any { testApp == it.packageName }
        expect
            .withMessage("getInstalledPackages(userId=%s) contains %s", user2.id(), testApp)
            .that(pkgFound2).isTrue()
        val appFound2 = appInfos2.any { testApp == it.packageName }
        expect
            .withMessage("getInstalledApplications(userId=%s) contains %s", user2.id(), testApp)
            .that(appFound2).isTrue()
    }

    private fun assertBothUsersHavePackageInstalled(
        packageInfo1: PackageInfo?,
        appInfo1: ApplicationInfo?,
        packageInfo2: PackageInfo?,
        appInfo2: ApplicationInfo?,
        testApp: String,
        user1: UserReference,
        user2: UserReference
    ) {
        expect
            .withMessage("getPackageInfo(userId=%s, packageName=%s)", user1.id(), testApp)
            .that(packageInfo1).isNotNull()
        expect
            .withMessage("getApplicationInfo(userId=%s, packageName=%s)", user1.id(), testApp)
            .that(appInfo1).isNotNull()
        expect
            .withMessage("getPackageInfo(userId=%s, packageName=%s)", user2.id(), testApp)
            .that(packageInfo2).isNotNull()
        expect
            .withMessage("getApplicationInfo(userId=%s, packageName=%s)", user2.id(), testApp)
            .that(appInfo2).isNotNull()
    }

    private fun assertReceivedComponents(intent: Intent, componentName: String) {
        var receivedComponents = intent.getStringArrayExtra(
                Intent.EXTRA_CHANGED_COMPONENT_NAME_LIST
        )
        assertThat(receivedComponents).isNotNull()
        assertThat(receivedComponents!![0]).isEqualTo(componentName)
    }

    private fun getUserManager(): UserManager {
        return context.getSystemService(UserManager::class.java)!!
    }

    private fun getFirstInstallTimeAsUser(packageName: String, user: UserReference): Long {
        val pm = context.createContextAsUser(user.userHandle(), 0).packageManager
        return getPackageInfo(pm, packageName, PackageInfoFlags.of(MATCH_KNOWN_PACKAGES.toLong()))
            ?.firstInstallTime ?: 0
    }

    private fun installPackage(baseName: String) {
        val file = File(PackageManagerShellCommandInstallTest.createApkPath(baseName))
        assertThat(SystemUtil.runShellCommand("pm install -t -g ${file.path}"))
            .isEqualTo("Success\n")
    }

    private fun installExistingPackageAsUser(packageName: String, user: UserReference) {
        val userId = user.id()
        assertThat(SystemUtil.runShellCommand("pm install-existing --user $userId $packageName"))
            .isEqualTo("Package $packageName installed for user: $userId\n")
    }

    private fun installPackageAsUser(
        baseName: String,
        user: UserReference
    ) {
        val file = File(PackageManagerShellCommandInstallTest.createApkPath(baseName))
        assertThat(
            SystemUtil.runShellCommand(
                "pm install -t -g --user ${user.id()} ${file.path}"
            )
        )
            .isEqualTo("Success\n")
    }

    private fun installArchivedPackageAsUser(
            packageName: String,
            baseName: String,
            user: UserReference
    ) {
        installPackageAsUser(baseName, user)
        runWithShellPermissionIdentity(
                uiAutomation,
                {
                    val archivedPackage = context.createContextAsUser(user.userHandle(), 0)
                            .packageManager.getArchivedPackage(packageName)
                    assertThat(uninstallPackageSilently(packageName)).isEqualTo("Success\n")
                    installArchivedAsUser(
                            archivedPackage,
                            PackageInstaller.STATUS_SUCCESS,
                            null,
                            user.userHandle()
                    )
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL
        )
    }

    private fun uninstallPackageAsUser(packageName: String, user: UserReference) =
        assertThat(SystemUtil.runShellCommand("pm uninstall --user ${user.id()} $packageName"))
            .isEqualTo("Success\n")

    private fun uninstallPackageWithKeepData(packageName: String, user: UserReference) =
        SystemUtil.runShellCommand("pm uninstall -k --user ${user.id()} $packageName")

    private fun uninstallPackageSilently(packageName: String): String =
        SystemUtil.runShellCommand("pm uninstall $packageName")

    private fun isAppInstalledForUser(packageName: String, user: UserReference) =
        SystemUtil.runShellCommand("pm list packages --user ${user.id()} $packageName")
            .split("\\r?\\n".toRegex())
            .any { it == "package:$packageName" }

    private fun isPackagePresentForUser(packageName: String, user: UserReference) =
            SystemUtil.runShellCommand("pm list packages -a --user ${user.id()} $packageName")
                    .split("\\r?\\n".toRegex())
                    .any { it == "package:$packageName" }

    private fun setSystemProperty(name: String, value: String) =
        assertThat(SystemUtil.runShellCommand("setprop $name $value"))
            .isEmpty()

    fun getSystemProperty(prop: String): String {
        return SystemUtil.runShellCommand("getprop $prop").replace("\n", "")
    }

    private fun getPackageInfo(
        packageManager: PackageManager,
        packageName: String,
        flags: PackageInfoFlags
    ): PackageInfo? {
        return try {
            packageManager.getPackageInfo(packageName, flags)
        } catch (e: PackageManager.NameNotFoundException) {
            Log.d(TAG, "Package $packageName not found: " + e)
            null
        }
    }

    private fun getApplicationInfo(
        packageManager: PackageManager,
        packageName: String,
        flags: ApplicationInfoFlags
    ): ApplicationInfo? {
        return try {
            packageManager.getApplicationInfo(packageName, flags)
        } catch (e: PackageManager.NameNotFoundException) {
            Log.d(TAG, "Application $packageName not found: " + e)
            null
        }
    }
}
