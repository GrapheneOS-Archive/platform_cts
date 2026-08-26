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

package android.content.pm.cts.legacysdk37

import android.Manifest
import android.app.UiAutomation
import android.content.pm.PackageManager.ApplicationInfoFlags
import android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES
import android.content.pm.PackageManager.PackageInfoFlags
import android.os.Build
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.multiuser.annotations.EnsureHasSecondaryUser
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.users.UserReference
import com.android.bedstead.nene.utils.ShellCommand
import com.android.bedstead.nene.utils.ShellCommandUtils
import com.android.compatibility.common.util.SystemUtil
import com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity
import com.google.common.truth.Expect
import org.junit.Assume.assumeTrue
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@EnsureHasSecondaryUser
@RunWith(BedsteadJUnit4::class)
@AppModeFull(reason = "Cannot query other apps if instant")
class PackageManagerLegacySdk37MultiUserTest {

    @JvmField
    @Rule
    val mCheckFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @JvmField
    @Rule
    val expect: Expect = Expect.create()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val uiAutomation: UiAutomation =
        InstrumentationRegistry.getInstrumentation().uiAutomation

    private companion object {
        @JvmField @ClassRule @Rule val deviceState = DeviceState()

        private const val CTS_SHIM_PACKAGE_NAME = "com.android.cts.ctsshim"
    }

    @Test
    @RequiresFlagsEnabled(android.content.pm.Flags.FLAG_RETURN_ONLY_SYSTEM_APPS_INSTALLED_IN_USER)
    fun testSystemAppReturnedForLegacyCallerSdk37_flagEnabled() {
        // The API behavior change to return only system apps installed in user
        // is enabled for callers with targetSdk higher than CINNAMON_BUN.
        assumeTrue(
            context.applicationInfo.targetSdkVersion <= Build.VERSION_CODES.CINNAMON_BUN)
        assumeTrue("Root is required to uninstall system apps",
            ShellCommandUtils.isRootAvailable())

        // Only run test if there are two or more non-system users. This is to
        // avoid the test failing on HSUM and auto. See b/525259424
        val users = returnTwoNonSystemUserReferences()
        assumeTwoNonSystemUsersExist(users)
        val user1 = users.get(0)
        val user2 = users.get(1)

        // Ensure the test package is installed on both users
        installExistingPackageAsUser(context.packageName, user1)
        installExistingPackageAsUser(context.packageName, user2)

        val testApp = CTS_SHIM_PACKAGE_NAME

        // Ensure the system app is installed on both users
        installExistingPackageAsUser(testApp, user1)
        installExistingPackageAsUser(testApp, user2)

        // Assert that both users initially have the package in MATCH_UNINSTALLED_PACKAGES
        runWithShellPermissionIdentity(
            uiAutomation,
            {
                // Context and PackageManager for first test user
                val user1Context = context.createContextAsUser(user1.userHandle(), 0)
                val pmUser1 = user1Context.packageManager

                // Context and PackageManager for second test user
                val user2Context = context.createContextAsUser(user2.userHandle(), 0)
                val pmUser2 = user2Context.packageManager

                // getInstalledPackages and getInstalledApplications before uninstall
                val packageInfos1Before =
                    pmUser1.getInstalledPackages(
                        PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                    )
                val appInfos1Before =
                    pmUser1.getInstalledApplications(
                        ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                    )
                val packageInfos2Before =
                    pmUser2.getInstalledPackages(
                        PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                    )
                val appInfos2Before =
                    pmUser2.getInstalledApplications(
                        ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                    )

                expect
                    .withMessage("getInstalledPackages(userId=%s) contains %s", user1.id(), testApp)
                    .that(packageInfos1Before.any { testApp == it.packageName })
                    .isTrue()
                expect
                    .withMessage(
                        "getInstalledApplications(userId=%s) contains %s",
                        user1.id(),
                        testApp,
                    )
                    .that(appInfos1Before.any { testApp == it.packageName })
                    .isTrue()
                expect
                    .withMessage("getInstalledPackages(userId=%s) contains %s", user2.id(), testApp)
                    .that(packageInfos2Before.any { testApp == it.packageName })
                    .isTrue()
                expect
                    .withMessage(
                        "getInstalledApplications(userId=%s) contains %s",
                        user2.id(),
                        testApp,
                    )
                    .that(appInfos2Before.any { testApp == it.packageName })
                    .isTrue()

                // getPackageInfo and getApplicationInfo before uninstall
                val packageInfo1Before =
                    pmUser1.getPackageInfo(
                        testApp,
                        PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong()),
                    )
                val appInfo1Before =
                    pmUser1.getApplicationInfo(
                        testApp,
                        ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong()),
                    )
                val packageInfo2Before =
                    pmUser2.getPackageInfo(
                        testApp,
                        PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong()),
                    )
                val appInfo2Before =
                    pmUser2.getApplicationInfo(
                        testApp,
                        ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong()),
                    )

                expect
                    .withMessage("getPackageInfo(userId=%s, packageName=%s)",
                        user1.id(), testApp)
                    .that(packageInfo1Before)
                    .isNotNull()
                expect
                    .withMessage(
                        "getApplicationInfo(userId=%s, packageName=%s)",
                        user1.id(),
                        testApp,
                    )
                    .that(appInfo1Before)
                    .isNotNull()
                expect
                    .withMessage("getPackageInfo(userId=%s, packageName=%s)",
                        user2.id(), testApp)
                    .that(packageInfo2Before)
                    .isNotNull()
                expect
                    .withMessage(
                        "getApplicationInfo(userId=%s, packageName=%s)",
                        user2.id(),
                        testApp,
                    )
                    .that(appInfo2Before)
                    .isNotNull()
            },
            Manifest.permission.INTERACT_ACROSS_USERS,
            Manifest.permission.INTERACT_ACROSS_USERS_FULL,
        )

        try {
            // Uninstall the package for user2 using root permission
            ShellCommand.builderForUser(user2, "pm uninstall")
                .asRoot(true)
                .addOperand(testApp)
                .execute()

            // Assert package returns for first user and also for second user (legacy SDK 37 caller)
            runWithShellPermissionIdentity(
                uiAutomation,
                {
                    // Context and PackageManager for first test user
                    val user1Context = context.createContextAsUser(user1.userHandle(), 0)
                    val pmUser1 = user1Context.packageManager

                    // Context and PackageManager for second test user
                    val user2Context = context.createContextAsUser(user2.userHandle(), 0)
                    val pmUser2 = user2Context.packageManager

                    // getInstalledPackages and getInstalledApplications after uninstall
                    val packageInfos1After =
                        pmUser1.getInstalledPackages(
                            PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                        )
                    val appInfos1After =
                        pmUser1.getInstalledApplications(
                            ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                        )
                    val packageInfos2After =
                        pmUser2.getInstalledPackages(
                            PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                        )
                    val appInfos2After =
                        pmUser2.getInstalledApplications(
                            ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong())
                        )

                    expect
                        .withMessage(
                            "getInstalledPackages(userId=%s) contains %s",
                            user1.id(),
                            testApp,
                        )
                        .that(packageInfos1After.any { testApp == it.packageName })
                        .isTrue()
                    expect
                        .withMessage(
                            "getInstalledApplications(userId=%s) contains %s",
                            user1.id(),
                            testApp,
                        )
                        .that(appInfos1After.any { testApp == it.packageName })
                        .isTrue()
                    expect
                        .withMessage(
                            "getInstalledPackages(userId=%s) contains %s",
                            user2.id(),
                            testApp,
                        )
                        .that(packageInfos2After.any { testApp == it.packageName })
                        .isTrue()
                    expect
                        .withMessage(
                            "getInstalledApplications(userId=%s) contains %s",
                            user2.id(),
                            testApp,
                        )
                        .that(appInfos2After.any { testApp == it.packageName })
                        .isTrue()

                    // getPackageInfo and getApplicationInfo after uninstall
                    val packageInfo1After =
                        pmUser1.getPackageInfo(
                            testApp,
                            PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong()),
                        )
                    val appInfo1After =
                        pmUser1.getApplicationInfo(
                            testApp,
                            ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong()),
                        )
                    val packageInfo2After =
                        pmUser2.getPackageInfo(
                            testApp,
                            PackageInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong()),
                        )
                    val appInfo2After =
                        pmUser2.getApplicationInfo(
                            testApp,
                            ApplicationInfoFlags.of(MATCH_UNINSTALLED_PACKAGES.toLong()),
                        )

                    expect
                        .withMessage(
                            "getPackageInfo(userId=%s, packageName=%s)",
                            user1.id(),
                            testApp,
                        )
                        .that(packageInfo1After)
                        .isNotNull()
                    expect
                        .withMessage(
                            "getApplicationInfo(userId=%s, packageName=%s)",
                            user1.id(),
                            testApp,
                        )
                        .that(appInfo1After)
                        .isNotNull()
                    expect
                        .withMessage(
                            "getPackageInfo(userId=%s, packageName=%s)",
                            user2.id(),
                            testApp,
                        )
                        .that(packageInfo2After)
                        .isNotNull()
                    expect
                        .withMessage(
                            "getApplicationInfo(userId=%s, packageName=%s)",
                            user2.id(),
                            testApp,
                        )
                        .that(appInfo2After)
                        .isNotNull()
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.INTERACT_ACROSS_USERS_FULL,
            )
        } finally {
            // Restore the package for the 2nd user
            installExistingPackageAsUser(testApp, user2)
        }
    }

    private fun assumeTwoNonSystemUsersExist(users: List<UserReference>) {
        return assumeTrue(
            "Two or more non-system users are required for this test",
            users.size == 2,
        )
    }

    private fun returnTwoNonSystemUserReferences(): List<UserReference> {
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

    private fun installExistingPackageAsUser(packageName: String, user: UserReference) {
        val userId = user.id()
        SystemUtil.runShellCommand("pm install-existing --user $userId $packageName")
    }
}
