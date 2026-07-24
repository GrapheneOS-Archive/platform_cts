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

package android.contentsafety.cts

import android.Manifest.permission.BYPASS_ROLE_QUALIFICATION
import android.Manifest.permission.GET_ROLE_HOLDERS
import android.Manifest.permission.INTERACT_ACROSS_USERS
import android.Manifest.permission.INTERACT_ACROSS_USERS_FULL
import android.Manifest.permission.MANAGE_ROLE_HOLDERS
import android.Manifest.permission.OBSERVE_ROLE_HOLDERS
import android.app.admin.DevicePolicyManager
import android.app.admin.PackageIdentifier
import android.app.admin.policy.ApplicationManagement
import android.app.contentsafety.ContentSafetyManager
import android.app.role.OnRoleHoldersChangedListener
import android.app.role.RoleManager
import android.app.role.RoleManager.ROLE_CONTENT_SAFETY
import android.content.Context
import android.service.contentsafety.ContentSafetyAppService
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.enterprise.dpmRoleHolder
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.nene.TestApis
import com.android.bedstead.testapp.TestAppInstance
import com.android.bedstead.testapp.TestAppProvider
import com.android.queryable.queries.IntentFilterQuery.intentFilter
import com.android.queryable.queries.ServiceQuery.service
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeFalse
import org.junit.ClassRule
import org.junit.Rule

/** Base class for content safety CTS tests. */
@RequireFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING)
open class BaseContentSafetyTest {

    val devicePolicyManager by lazy { context.getSystemService(DevicePolicyManager::class.java)!! }
    val contentSafetyManager by lazy {
        context.getSystemService(ContentSafetyManager::class.java)!!
    }
    val roleManager by lazy { context.getSystemService(RoleManager::class.java)!! }

    /** Helper to manage permissions safely using Bedstead's permission stack. */
    private fun <R> withPermissions(vararg permissions: String, block: () -> R): R {
        val allPermissions =
            arrayOf(
                *permissions,
                MANAGE_ROLE_HOLDERS,
                OBSERVE_ROLE_HOLDERS,
                GET_ROLE_HOLDERS,
                BYPASS_ROLE_QUALIFICATION,
                INTERACT_ACROSS_USERS,
                INTERACT_ACROSS_USERS_FULL,
            )
        return TestApis.permissions().withPermission(*allPermissions).use { block() }
    }

    /**
     * Modifies the device policy content safety apps and waits for `RoleManager` to asynchronously
     * add or remove the corresponding role holders.
     *
     * @param apps the list of package names to be added or removed
     * @param isAddition true if adding role holders, false if removing them
     */
    private fun modifyPolicyAndWaitForRole(apps: List<String>, isAddition: Boolean) {
        val targetUser = TestApis.users().instrumented().userHandle()

        val hasExpectedRoleHolders = {
            val holders = roleManager.getRoleHoldersAsUser(ROLE_CONTENT_SAFETY, targetUser)
            if (isAddition) holders.containsAll(apps) else holders.none { apps.contains(it) }
        }

        if (hasExpectedRoleHolders()) {
            setDevicePolicyContentSafetyApps(if (isAddition) apps else null)
            return
        }

        val listenerLatch = CountDownLatch(1)
        val listener = OnRoleHoldersChangedListener { changedRoleName, _ ->
            if (
                listenerLatch.count > 0 &&
                    ROLE_CONTENT_SAFETY == changedRoleName &&
                    hasExpectedRoleHolders()
            ) {
                listenerLatch.countDown()
            }
        }
        roleManager.addOnRoleHoldersChangedListenerAsUser(
            context.mainExecutor,
            listener,
            targetUser,
        )

        try {
            setDevicePolicyContentSafetyApps(if (isAddition) apps else null)

            if (hasExpectedRoleHolders()) return

            check(listenerLatch.await(TIMEOUT_SEC, TimeUnit.SECONDS)) {
                val action = if (isAddition) "add" else "remove"
                "Timed out waiting to $action CONTENT_SAFETY role for $apps"
            }
            assertThat(hasExpectedRoleHolders()).isTrue()
        } finally {
            roleManager.removeOnRoleHoldersChangedListenerAsUser(listener, targetUser)
            listenerLatch.countDown()
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
    }

    /**
     * Executes the given [action] while the specified [apps] are set as device policy content
     * safety apps.
     *
     * Automatically cleans up the policy and awaits role removal once the [action] completes.
     */
    private fun withDevicePolicyContentSafetyApps(apps: List<String>, action: () -> Unit) {
        withContentSafetyRoleQualificationBypass(enabled = true) {
            try {
                modifyPolicyAndWaitForRole(apps, isAddition = true)
                action()
            } finally {
                modifyPolicyAndWaitForRole(apps, isAddition = false)
            }
        }
    }

    private fun withContentSafetyRoleQualificationBypass(enabled: Boolean, action: () -> Unit) {
        val previousState =
            contentSafetyManager.shouldAllowBypassingContentSafetyRoleQualification()
        contentSafetyManager.setShouldAllowBypassingContentSafetyRoleQualification(enabled)
        try {
            action()
        } finally {
            contentSafetyManager.setShouldAllowBypassingContentSafetyRoleQualification(
                previousState
            )
        }
    }

    private fun setDevicePolicyContentSafetyApps(apps: List<String>?) {
        deviceState
            .dpmRoleHolder()
            .devicePolicyManager()
            .setPolicy_listOfPackage(
                ApplicationManagement.CONTENT_SAFETY_APPS,
                DevicePolicyManager.POLICY_SCOPE_USER,
                apps?.map { PackageIdentifier(it) },
            )
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    /**
     * Installs and sets up the specified [count] of content restriction apps to execute the given
     * [action].
     *
     * Once the [action] completes (or fails), all installed apps are automatically uninstalled to
     * ensure a clean test environment.
     *
     * Note: Because the system server updates role holders asynchronously on the main thread after
     * policy changes, we register OnRoleHoldersChangedListener to await synchronous completion.
     *
     * @param count The number of content restriction apps to install.
     * @param action The block of code to execute, receiving the list of [TestAppInstance]s.
     */
    fun withContentRestrictionApps(count: Int = 1, action: (List<TestAppInstance>) -> Unit) {
        // TODO(b/521944292): Enable sandbox testing once sandboxed test apps are supported.
        assumeFalse(
            "Bypassing content safety sandboxing is not allowed on this device configuration",
            isSandboxed(),
        )
        val testAppProvider = TestAppProvider()
        val apps = installContentRestrictionApps(testAppProvider, count)
        val packageNames = apps.map { it.packageName() }

        try {
            withPermissions {
                // Ensure we are in a clean state before starting.
                modifyPolicyAndWaitForRole(packageNames, isAddition = false)
                assertThat(contentSafetyManager.isContentSafetyEnabled).isFalse()

                withDevicePolicyContentSafetyApps(packageNames) {
                    assertThat(contentSafetyManager.isContentSafetyEnabled).isTrue()
                    action(apps)
                }
                assertThat(contentSafetyManager.isContentSafetyEnabled).isFalse()
            }
        } finally {
            runBlocking { apps.forEachParallel { it.uninstall() } }
        }
    }

    /**
     * Installs content safety apps and sets them in policy WITHOUT qualification bypass to test
     * role qualification enforcement.
     */
    fun withUnqualifiedContentSafetyApps(count: Int = 1, action: (List<TestAppInstance>) -> Unit) {
        assumeFalse(
            "Bypassing content safety sandboxing is not allowed on this device configuration",
            isSandboxed(),
        )
        val testAppProvider = TestAppProvider()
        val apps = installContentRestrictionApps(testAppProvider, count)
        val packageNames = apps.map { it.packageName() }

        try {
            withPermissions {
                withContentSafetyRoleQualificationBypass(enabled = false) {
                    try {
                        setDevicePolicyContentSafetyApps(packageNames)
                        action(apps)
                    } finally {
                        setDevicePolicyContentSafetyApps(null)
                    }
                }
            }
        } finally {
            runBlocking { apps.forEachParallel { it.uninstall() } }
        }
    }

    suspend fun <T> Iterable<T>.forEachParallel(action: suspend (T) -> Unit) = coroutineScope {
        map { item -> launch(Dispatchers.IO) { action(item) } }.joinAll()
    }

    fun installContentRestrictionApps(
        testAppProvider: TestAppProvider,
        count: Int,
    ): List<TestAppInstance> {
        val testApps =
            testAppProvider
                .query()
                .whereServices()
                .contains(
                    service()
                        .where()
                        .intentFilters()
                        .contains(
                            intentFilter()
                                .where()
                                .actions()
                                .contains(ContentSafetyAppService.ACTION_CONTENT_SAFETY_APP_SERVICE)
                        )
                )
                .all
                .take(count)
        check(testApps.size == count) {
            "Could not find ${count} app(s) with service action " +
                ContentSafetyAppService.ACTION_CONTENT_SAFETY_APP_SERVICE
        }

        val targetUser = TestApis.users().instrumented()
        runBlocking {
            testApps.forEachParallel {
                checkNotNull(it.install(targetUser)) {
                    "Failed to install ${it.packageName()} on user ${targetUser.id()}."
                }
            }
        }

        return testApps.map { it.instance(targetUser) }
    }

    fun isSandboxed(): Boolean {
        return withPermissions {
            !contentSafetyManager.shouldAllowBypassingContentSafetySandboxingForUser(
                TestApis.users().instrumented().id()
            )
        }
    }

    companion object {
        @JvmField @ClassRule @Rule val deviceState = DeviceState()

        val context: Context
            get() = TestApis.context().androidContextAsUser(TestApis.users().instrumented())

        val TIMEOUT_SEC = 30L
    }
}
