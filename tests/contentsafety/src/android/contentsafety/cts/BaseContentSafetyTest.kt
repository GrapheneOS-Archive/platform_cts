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

import android.Manifest.permission.GET_ROLE_HOLDERS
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
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.enterprise.dpmRoleHolder
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.nene.TestApis
import com.android.bedstead.testapp.TestAppInstance
import com.android.bedstead.testapp.TestAppProvider
import com.android.compatibility.common.util.SystemUtil.callWithShellPermissionIdentity
import com.android.eventlib.truth.EventLogsSubject.assertThat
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

    /**
     * Modifies the device policy content safety apps and waits for `RoleManager` to asynchronously
     * add or remove the corresponding role holders.
     *
     * @param apps the list of package names to be added or removed
     * @param isAddition true if adding role holders, false if removing them
     */
    private fun modifyPolicyAndWaitForRole(apps: List<String>, isAddition: Boolean) {
        callWithShellPermissionIdentity(
            {
                val targetUser = deviceState.dpc().user().userHandle()

                val hasExpectedRoleHolders = {
                    val holders = roleManager.getRoleHoldersAsUser(ROLE_CONTENT_SAFETY, targetUser)
                    if (isAddition) holders.containsAll(apps)
                    else holders.none { apps.contains(it) }
                }

                if (hasExpectedRoleHolders()) {
                    deviceState
                        .dpmRoleHolder()
                        .devicePolicyManager()
                        .setPolicy_listOfPackage(
                            ApplicationManagement.CONTENT_SAFETY_APPS,
                            DevicePolicyManager.POLICY_SCOPE_USER,
                            if (isAddition) apps.map { PackageIdentifier(it) } else null,
                        )
                    return@callWithShellPermissionIdentity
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
                    deviceState
                        .dpmRoleHolder()
                        .devicePolicyManager()
                        .setPolicy_listOfPackage(
                            ApplicationManagement.CONTENT_SAFETY_APPS,
                            DevicePolicyManager.POLICY_SCOPE_USER,
                            if (isAddition) apps.map { PackageIdentifier(it) } else null,
                        )

                    if (hasExpectedRoleHolders()) return@callWithShellPermissionIdentity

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
            },
            MANAGE_ROLE_HOLDERS,
            OBSERVE_ROLE_HOLDERS,
            GET_ROLE_HOLDERS,
            INTERACT_ACROSS_USERS_FULL,
        )
    }

    private fun withBypassingContentSafetyRoleQualification(action: () -> Unit) {
        callWithShellPermissionIdentity {
            contentSafetyManager.setShouldAllowBypassingContentSafetyRoleQualification(true)
            assertThat(contentSafetyManager.shouldAllowBypassingContentSafetyRoleQualification())
                .isTrue()
            roleManager.setBypassingRoleQualification(true)
        }
        try {
            action()
        } finally {
            callWithShellPermissionIdentity {
                roleManager.setBypassingRoleQualification(false)
                contentSafetyManager.setShouldAllowBypassingContentSafetyRoleQualification(false)
                assertThat(
                        contentSafetyManager.shouldAllowBypassingContentSafetyRoleQualification()
                    )
                    .isFalse()
            }
        }
    }

    /**
     * Executes the given [action] while the specified [apps] are set as device policy content
     * safety apps.
     *
     * Automatically cleans up the policy and awaits role removal once the [action] completes.
     */
    fun withDevicePolicyContentSafetyApps(apps: List<String>, action: () -> Unit) {
        withBypassingContentSafetyRoleQualification {
            try {
                modifyPolicyAndWaitForRole(apps, isAddition = true)
                action()
            } finally {
                modifyPolicyAndWaitForRole(apps, isAddition = false)
            }
        }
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

        callWithShellPermissionIdentity {
            // Ensure we are in a clean state before starting.
            modifyPolicyAndWaitForRole(packageNames, isAddition = false)
            assertThat(contentSafetyManager.isContentSafetyEnabled).isFalse()

            try {
                withDevicePolicyContentSafetyApps(packageNames) {
                    assertThat(contentSafetyManager.isContentSafetyEnabled).isTrue()
                    action(apps)
                }
            } finally {
                assertThat(contentSafetyManager.isContentSafetyEnabled).isFalse()
                runBlocking { apps.forEachParallel { it.uninstall() } }
            }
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

        runBlocking {
            testApps.forEachParallel {
                checkNotNull(it.install(deviceState.dpc().user())) {
                    "Failed to install ${it.packageName()}."
                }
            }
        }

        return testApps.map { it.instance(deviceState.dpc().user()) }
    }

    fun isSandboxed(): Boolean {
        return callWithShellPermissionIdentity {
            !contentSafetyManager.shouldAllowBypassingContentSafetySandboxingForUser(
                deviceState.dpc().user().id()
            )
        }
    }

    companion object {
        @JvmField @ClassRule @Rule val deviceState = DeviceState()

        val context: Context
            get() = TestApis.context().androidContextAsUser(deviceState.dpc().user())

        val TIMEOUT_SEC = 30L
    }
}
