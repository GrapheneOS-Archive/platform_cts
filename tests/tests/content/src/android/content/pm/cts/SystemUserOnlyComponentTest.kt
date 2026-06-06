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

package android.content.pm.cts

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.os.UserHandle
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.AppModeNonSdkSandbox
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.multiuser.annotations.EnsureHasSecondaryUser
import com.android.bedstead.multiuser.secondaryUser
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.users.UserReference
import com.android.compatibility.common.util.PollingCheck
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Test class to verify the multi-user behavior of components marked with
 * `android:systemUserOnly="true"`.
 */
@EnsureHasSecondaryUser
@RunWith(BedsteadJUnit4::class)
@AppModeFull(reason = "Cannot query other apps if instant")
@AppModeNonSdkSandbox(reason = "SDK sandboxes cannot query other apps")
class SystemUserOnlyComponentTest {

    @JvmField
    @Rule
    val mCheckFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    companion object {
        private const val TEST_APP_PACKAGE = "com.example.helloworld"
        private const val TEST_HW_SYSTEM_USER_ONLY = "HelloWorldSystemUserOnly.apk"
        private const val SYSTEM_USER_ONLY_PROVIDER = "SystemUserOnlyProvider"

        @JvmField
        @ClassRule
        @Rule
        val deviceState = DeviceState()
    }

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var systemUser: UserReference
    private lateinit var secondaryUser: UserReference

    @Before
    fun setup() {
        systemUser = TestApis.users().system()
        secondaryUser = deviceState.secondaryUser()
        uninstallPackageSilently(TEST_APP_PACKAGE)
    }

    @After
    fun tearDown() {
        uninstallPackageSilently(TEST_APP_PACKAGE)
    }

    @Test
    @RequiresFlagsEnabled(
        android.multiuser.Flags.FLAG_ENABLE_SYSTEM_USER_ONLY_FOR_SERVICES_AND_PROVIDERS
    )
    fun testSystemUserOnlyProviderDoesNotSpawnProcessOnSecondaryUser() {
        TestApis.permissions().withPermission(
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL,
            Manifest.permission.FORCE_STOP_PACKAGES,
            Manifest.permission.REAL_GET_TASKS
        ).use {
            // 1. Install app for both users
            installPackageAsUser(TEST_HW_SYSTEM_USER_ONLY, systemUser)
            installExistingPackageAsUser(TEST_APP_PACKAGE, secondaryUser)

            // 2. Ensure clean state
            TestApis.packages().find(TEST_APP_PACKAGE).forceStop(secondaryUser)
            assertFalse(
                "Process running initially on secondary user",
                isProcessRunning(TEST_APP_PACKAGE, secondaryUser.id())
            )

            // 3. Control Check: Ensure the provider is accessible on the System User
            val contextSystemUser = context.createPackageContextAsUser(
                TEST_APP_PACKAGE,
                0,
                systemUser.userHandle()
            )
            assertTrue(
                "Control check failed: Provider should be accessible on system user",
                isProviderAvailable(contextSystemUser, SYSTEM_USER_ONLY_PROVIDER)
            )

            // 4. Attempt access on secondary user - should fail as per b/501425974
            val contextSecondaryUser = context.createPackageContextAsUser(
                TEST_APP_PACKAGE,
                0,
                secondaryUser.userHandle()
            )
            assertFalse(
                "Provider should be blocked on secondary user",
                isProviderAvailable(contextSecondaryUser, SYSTEM_USER_ONLY_PROVIDER)
            )

            // 5. Verification: No process spawned for the secondary user (asserting it remains false over 1.5s)
            var processSpawned = false
            try {
                PollingCheck.waitFor(
                    1500
                ) { isProcessRunning(TEST_APP_PACKAGE, secondaryUser.id()) }
                processSpawned = true
            } catch (e: AssertionError) {
                // Expected: PollingCheck timed out because the process never started.
            }
            assertFalse(
                "Process spawned for secondary user despite being systemUserOnly",
                processSpawned
            )
        }
    }

    private fun isProcessRunning(packageName: String, userId: Int): Boolean {
        val am = context.getSystemService(ActivityManager::class.java)!!
        return am.runningAppProcesses?.any {
            it.processName == packageName && UserHandle.getUserId(it.uid) == userId
        } ?: false
    }

    private fun isProviderAvailable(context: Context, providerName: String): Boolean {
        return try {
            context.contentResolver.acquireUnstableContentProviderClient(
                "$TEST_APP_PACKAGE.$providerName"
            )?.use {
                true
            } ?: false
        } catch (ex: SecurityException) {
            // Expected when the provider is legitimately blocked for the secondary user
            false
        }
    }

    private fun installPackageAsUser(baseName: String, user: UserReference) {
        val file = File(PackageManagerShellCommandInstallTest.createApkPath(baseName))
        TestApis.packages().install(user, file)
    }

    private fun installExistingPackageAsUser(packageName: String, user: UserReference) {
        TestApis.packages().find(packageName).installExisting(user)
    }

    private fun uninstallPackageSilently(packageName: String) {
        TestApis.packages().find(packageName).uninstallFromAllUsers()
    }
}
