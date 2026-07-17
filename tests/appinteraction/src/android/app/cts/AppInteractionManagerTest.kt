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

package android.app.cts

import android.Manifest
import android.app.AppInteractionException
import android.app.AppInteractionManager
import android.app.AppInteractionManager.ACCESS_FLAG_MASK_ALL
import android.app.AppInteractionManager.ACCESS_FLAG_MASK_USER
import android.app.AppInteractionManager.ACCESS_FLAG_OTHER_DENIED
import android.app.AppInteractionManager.ACCESS_FLAG_OTHER_GRANTED
import android.app.AppInteractionManager.ACCESS_FLAG_PREGRANTED
import android.app.AppInteractionManager.ACCESS_FLAG_UPGRADE_GRANTED
import android.app.AppInteractionManager.ACCESS_FLAG_USER_DENIED
import android.app.AppInteractionManager.ACCESS_FLAG_USER_GRANTED
import android.app.AppInteractionManager.ACCESS_REQUEST_STATE_DENIED
import android.app.AppInteractionManager.ACCESS_REQUEST_STATE_GRANTED
import android.app.AppInteractionManager.ACCESS_REQUEST_STATE_UNREQUESTABLE
import android.app.AppInteractionManager.ACTION_REQUEST_APP_INTERACTION_ACCESS
import android.app.AppInteractionSession
import android.app.OnAppInteractionAccessChangedListener
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.OutcomeReceiver
import android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED
import androidx.test.core.app.ApplicationProvider
import com.android.bedstead.enterprise.annotations.EnsureHasWorkProfile
import com.android.bedstead.enterprise.annotations.RequireRunOnWorkProfile
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnPrimaryUser
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnSecondaryUser
import com.android.bedstead.enterprise.workProfile
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.multiuser.additionalUser
import com.android.bedstead.multiuser.annotations.EnsureHasAdditionalUser
import com.android.bedstead.multiuser.annotations.RequireRunOnPrivateProfile
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.users.UserReference
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.SystemUtil
import com.android.compatibility.common.util.SystemUtil.callWithShellPermissionIdentity
import com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.After
import org.junit.Assume.assumeNotNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.ClassRule
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppInteractionManagerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    // Class instantiation occurs before test rules are evaluated; instantiating inline would
    // trigger a NPE when resolving the system service if the flag is disabled.
    private lateinit var appInteractionManager: AppInteractionManager

    @Before
    fun setup() {
        appInteractionManager = context.getSystemService(AppInteractionManager::class.java)!!
    }

    @After
    fun clearState() {
        setAppInteractionFlags(0)
        setAppInteractionFlags(0, context.packageName)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#createRequestAppInteractionAccessIntent"])
    @Test
    fun testCreateRequestAppInteractionAccessIntent() {
        val testPkgName = "com.android.test"
        val intent = appInteractionManager.createRequestAccessIntent(testPkgName)
        assertWithMessage("Expected intent action to be ${ACTION_REQUEST_APP_INTERACTION_ACCESS}")
            .that(intent.action)
            .isEqualTo(ACTION_REQUEST_APP_INTERACTION_ACCESS)
        assertWithMessage("Expected targetPackage to be included in intent")
            .that(intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME))
            .isEqualTo(testPkgName)
        assertWithMessage("Expected intent to be directed to PermissionController")
            .that(intent.getPackage())
            .isEqualTo(context.packageManager.permissionControllerPackageName)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_deniedByDefault() {
        assertWithMessage("Expected access to be false in a freshly installed app")
            .that(getAccessRequestState(AGENT_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_DENIED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_userDenied() {
        setAppInteractionFlags(ACCESS_FLAG_USER_DENIED)
        assertWithMessage("Expected access to be denied for user denied flag")
            .that(getAccessRequestState(AGENT_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_DENIED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_otherDenied() {
        setAppInteractionFlags(ACCESS_FLAG_OTHER_DENIED)
        assertWithMessage("Expected access to be denied for other denied flag")
            .that(getAccessRequestState(AGENT_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_DENIED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_otherOverrideUser() {
        setAppInteractionFlags(ACCESS_FLAG_OTHER_DENIED or ACCESS_FLAG_USER_GRANTED)
        assertWithMessage(
                "Expected access to be denied for other denied flag, even if user granted set"
            )
            .that(getAccessRequestState(AGENT_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_DENIED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_pregranted() {
        setAppInteractionFlags(ACCESS_FLAG_PREGRANTED)
        assertWithMessage("Expected access to be granted for pregranted flag")
            .that(getAccessRequestState(AGENT_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_GRANTED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_userOverridePregrant() {
        setAppInteractionFlags(ACCESS_FLAG_PREGRANTED or ACCESS_FLAG_USER_DENIED)
        assertWithMessage("Expected access to be denied for user denied flag, even if pregranted")
            .that(getAccessRequestState(AGENT_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_DENIED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_userGranted() {
        setAppInteractionFlags(ACCESS_FLAG_USER_GRANTED)
        assertWithMessage("Expected access to be granted for user granted flag")
            .that(getAccessRequestState(AGENT_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_GRANTED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_otherGranted() {
        setAppInteractionFlags(ACCESS_FLAG_OTHER_GRANTED)
        assertWithMessage("Expected access to be granted for other granted flag")
            .that(getAccessRequestState(AGENT_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_GRANTED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_upgradeGranted() {
        setAppInteractionFlags(ACCESS_FLAG_UPGRADE_GRANTED)
        assertWithMessage("Expected access to be granted for upgrade granted flag")
            .that(getAccessRequestState(AGENT_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_GRANTED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_targetNotInstalled_unrequestable() {
        assertWithMessage("Cannot request access for an invalid agent")
            .that(getAccessRequestState(AGENT_PKG_NAME, INVALID_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_UNREQUESTABLE)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_agentNotInstalled_unrequestable() {
        assertWithMessage("Cannot request access for an invalid agent")
            .that(getAccessRequestState(INVALID_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_UNREQUESTABLE)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_agentLacksPermission_unrequestable() {
        assertWithMessage(
                "Expected access to be unrequestable for an app without EXECUTE_APP_FUNCTIONS"
            )
            .that(getAccessRequestState(TARGET_PKG_NAME, context.packageName))
            .isEqualTo(ACCESS_REQUEST_STATE_UNREQUESTABLE)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_targetHasNoService_unrequestable() {
        assertWithMessage(
                "Expected access to be unrequestable for a target with no AppFunctionService"
            )
            .that(getAccessRequestState(context.packageName, AGENT_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_UNREQUESTABLE)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessRequestState_requiresPermissionIfAgentIsntSelf() {
        assertFailsWith<SecurityException>(
            "Expected getAccessFlags to throw a security exception without permission"
        ) {
            appInteractionManager.getAccessRequestState(AGENT_PKG_NAME, TARGET_PKG_NAME)
        }
    }

    // TODO(tonymak): Re-enable this test. The check is now based on
    // requestedPermissions and so its grant state can't be flipped at runtime.
    @Ignore
    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getSelfAccessRequestState_usesContextOpPackageName() {
        setAppInteractionFlags(ACCESS_FLAG_OTHER_GRANTED, context.packageName)
        val otherPkgAppInteractionManager = callWithShellPermissionIdentity {
            context
                .createPackageContext(AGENT_PKG_NAME, 0)
                .getSystemService(AppInteractionManager::class.java)!!
        }
        assertWithMessage(
                "Context should pull package name from the opPackageName for " +
                    "getAppInteractionAppRequestState"
            )
            .that(otherPkgAppInteractionManager.getAccessRequestState(TARGET_PKG_NAME))
            .isEqualTo(ACCESS_REQUEST_STATE_GRANTED)
    }

    private fun getAccessRequestState(agentPackageName: String, targetPackageName: String): Int {
        return callWithShellPermissionIdentity {
            appInteractionManager.getAccessRequestState(agentPackageName, targetPackageName)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessRequestState"])
    @Test
    fun getAccessFlags_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected getAccessFlags to throw a security exception"
        ) {
            appInteractionManager.getAccessFlags(AGENT_PKG_NAME, TARGET_PKG_NAME)
        }
    }

    @ApiTest(
        apis =
            [
                "android.app.AppInteractionManager#getAccessFlags",
                "android.app.AppInteractionManager#updateAccessFlags",
            ]
    )
    @Test
    fun getAndUpdateAccessFlags_basicTest() {
        setAppInteractionFlags(ACCESS_FLAG_PREGRANTED)
        assertWithMessage("expected flags to be $ACCESS_FLAG_PREGRANTED")
            .that(getAppInteractionFlags())
            .isEqualTo(ACCESS_FLAG_PREGRANTED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessFlags"])
    @Test
    fun getAccessFlags_invalidTargetApp() {
        setAppInteractionFlags(ACCESS_FLAG_PREGRANTED)
        assertWithMessage("expected no flags for invalid target")
            .that(getAppInteractionFlags(AGENT_PKG_NAME, INVALID_PKG_NAME))
            .isEqualTo(0)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessFlags"])
    @Test
    fun getAccessFlags_invalidAgentApp() {
        setAppInteractionFlags(ACCESS_FLAG_PREGRANTED)
        assertWithMessage("expected no flags for invalid agent")
            .that(getAppInteractionFlags(INVALID_PKG_NAME, TARGET_PKG_NAME))
            .isEqualTo(0)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#updateAccessFlags"])
    @Test
    fun updateAccessFlags_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected updateAccessFlags to throw a security exception without permission"
        ) {
            appInteractionManager.updateAccessFlags(AGENT_PKG_NAME, TARGET_PKG_NAME, 0, 0)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#updateAccessFlags"])
    @Test
    fun updateAccessFlags_invalidFlagsCauseException() {
        assertFailsWith<IllegalArgumentException>(
            "Expected updateAccessFlags to throw an exception for invalid flags"
        ) {
            updateFlags(INVALID_FLAGS, INVALID_FLAGS)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#updateAccessFlags"])
    @Test
    fun updateAccessFlags_settingOpposingFlagsTogetherCauseException() {
        assertFailsWith<IllegalArgumentException>(
            "Expected updateAccessFlags to throw an exception when setting both a " +
                "GRANTED and DENIED flag together"
        ) {
            setAppInteractionFlags(ACCESS_FLAG_MASK_USER)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#updateAccessFlags"])
    @Test
    fun updateAccessFlags_settingOpposingFlagWithoutClearingOtherThrowsException() {
        assertFailsWith<IllegalArgumentException>(
            "Expected updateAccessFlags to throw an exception when setting only a " +
                "denied or granted flag, but not clearing the other"
        ) {
            updateFlags(ACCESS_FLAG_USER_GRANTED, ACCESS_FLAG_USER_GRANTED)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#updateAccessFlags"])
    @Test
    fun updateAccessFlags_settingFlagNotInMaskThrowsException() {
        assertFailsWith<IllegalArgumentException>(
            "Expected updateAccessFlags to throw a security exception when setting a " +
                "flag not in the flag mask"
        ) {
            updateFlags(ACCESS_FLAG_MASK_USER, ACCESS_FLAG_PREGRANTED)
        }
    }

    @ApiTest(
        apis =
            [
                "android.app.AppInteractionManager#addAccessChangedListener",
                "android.app.AppInteractionManager#removeAccessChangedListener",
            ]
    )
    @Test
    @Throws(PackageManager.NameNotFoundException::class)
    fun addAndRemoveAccessListener_listenerRespondsToUpdates() {
        val latch = CountDownLatch(1)
        val latch2 = CountDownLatch(1)
        val agentUid = context.packageManager.getPackageUid(AGENT_PKG_NAME, 0)
        val listener = OnAppInteractionAccessChangedListener { aUid ->
            if (aUid == agentUid) {
                if (latch.count != 0L) {
                    latch.countDown()
                } else {
                    latch2.countDown()
                }
            }
        }
        try {
            val executor = Executor { it.run() }
            runWithShellPermissionIdentity {
                appInteractionManager.addAccessChangedListener(executor, listener)
            }
            setAppInteractionFlags(ACCESS_FLAG_USER_GRANTED, AGENT_PKG_NAME, TARGET_PKG_NAME)
            assertWithMessage("Expected to get callback")
                .that(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS))
                .isEqualTo(true)
            runWithShellPermissionIdentity {
                appInteractionManager.removeAccessChangedListener(listener)
            }
            setAppInteractionFlags(0, AGENT_PKG_NAME, TARGET_PKG_NAME)
            assertWithMessage(
                    "Expected latch to time out waiting for a callback after removing the callback"
                )
                .that(latch2.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS))
                .isEqualTo(false)
        } finally {
            runWithShellPermissionIdentity {
                appInteractionManager.removeAccessChangedListener(listener)
            }
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAgentPackageNames"])
    @Test
    fun getAgentPackageNames_agentMustRequestPermission() {
        val agents = callWithShellPermissionIdentity { appInteractionManager.agentPackageNames }
        assertWithMessage("Expected $AGENT_PKG_NAME to be in agents list")
            .that(agents)
            .contains(AGENT_PKG_NAME)
        assertWithMessage("Expected $TARGET_PKG_NAME to not be in agents list")
            .that(agents)
            .doesNotContain(TARGET_PKG_NAME)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAgentPackageNames"])
    @Test
    fun getAgentPackageNames_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected getAgentPackageNames to throw a security exception without permission"
        ) {
            appInteractionManager.agentPackageNames
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAgentAccessFlags"])
    @Test
    fun getAgentAccessFlags_targetMustHaveAppFunctionService() {
        val agentAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getAgentAccessFlags(AGENT_PKG_NAME)
        }
        assertWithMessage("Expected $AGENT_PKG_NAME to not be in target flags map")
            .that(agentAccessFlags.containsKey(AGENT_PKG_NAME))
            .isFalse()
        assertWithMessage("Expected $TARGET_PKG_NAME to be in target  flags map")
            .that(agentAccessFlags.containsKey(TARGET_PKG_NAME))
            .isTrue()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAgentAccessFlags"])
    @Test
    fun getAgentAccessFlags_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected getAgentAccessFlags to throw a security exception without permission"
        ) {
            appInteractionManager.getAgentAccessFlags(AGENT_PKG_NAME)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getTargetAccessFlags"])
    @Test
    fun getTargetAccessFlags_targetMustHaveAppFunctionService() {
        val targetAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getTargetAccessFlags(TARGET_PKG_NAME)
        }
        assertWithMessage("Expected $TARGET_PKG_NAME to not be in agent flags map")
            .that(targetAccessFlags.containsKey(TARGET_PKG_NAME))
            .isFalse()
        assertWithMessage("Expected $AGENT_PKG_NAME to be in agent flags map")
            .that(targetAccessFlags.containsKey(AGENT_PKG_NAME))
            .isTrue()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getTargetAccessFlags"])
    @Test
    fun getTargetAccessFlags_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected getTargetAccessFlags to throw a security exception without permission"
        ) {
            appInteractionManager.getTargetAccessFlags(TARGET_PKG_NAME)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo() {
        setAppInteractionFlags(ACCESS_FLAG_USER_GRANTED)
        val accessInfo = callWithShellPermissionIdentity {
            appInteractionManager.getAccessInfo(AGENT_PKG_NAME, TARGET_PKG_NAME)
        }
        assertWithMessage("Expected non-null access info")
            .that(accessInfo)
            .isNotNull()
        assertWithMessage("Expected interactorPackageName to be $AGENT_PKG_NAME")
            .that(accessInfo?.interactorPackageName)
            .isEqualTo(AGENT_PKG_NAME)
        assertWithMessage("Expected targetPackageName to be $TARGET_PKG_NAME")
            .that(accessInfo?.targetPackageName)
            .isEqualTo(TARGET_PKG_NAME)
        assertWithMessage("Expected flags to be $ACCESS_FLAG_USER_GRANTED")
            .that(accessInfo?.accessFlags)
            .isEqualTo(ACCESS_FLAG_USER_GRANTED)
        assertWithMessage("Expected isAppFunctionSupported to be true")
            .that(accessInfo?.isAppFunctionSupported)
            .isTrue()
        assertWithMessage("Expected isComputerControlSupported to be true")
            .that(accessInfo?.isComputerControlSupported)
            .isTrue()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo_invalidAgent() {
        val accessInfo = callWithShellPermissionIdentity {
            appInteractionManager.getAccessInfo(INVALID_PKG_NAME, TARGET_PKG_NAME)
        }
        assertWithMessage("expected null access info for invalid agent")
            .that(accessInfo)
            .isNull()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo_invalidTarget() {
        val accessInfo = callWithShellPermissionIdentity {
            appInteractionManager.getAccessInfo(AGENT_PKG_NAME, INVALID_PKG_NAME)
        }
        assertWithMessage("expected null access info  for invalid target")
            .that(accessInfo)
            .isNull()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected getAccessInfo to throw a security exception without permission"
        ) {
            appInteractionManager.getAccessInfo(AGENT_PKG_NAME, TARGET_PKG_NAME)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    @Test
    @IncludeRunOnPrimaryUser
    @IncludeRunOnSecondaryUser
    fun createSession_inCurrentUser_success() = doBlocking {
        val params =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback(Runnable::run, {})
                .setTargetPackages(listOf(context.packageName))
                .build()

        val result = appInteractionManager.createSession(params)

        assertThat(result.isSuccess).isTrue()
        val session = result.getOrNull()
        assertThat(session).isNotNull()
        checkNotNull(session).close()
    }

    @Test
    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    @EnsureHasAdditionalUser
    @EnsureHasPermission(Manifest.permission.INTERACT_ACROSS_USERS)
    fun createSession_inDifferentUser_fail() = doBlocking {
        val secondaryUser = sDeviceState.additionalUser()
        assumeTrue(
            "Test requires an additional user different from the primary user.",
            secondaryUser != TestApis.users().instrumented(),
        )
        try {
            installExistingPackageAsUser(context.packageName, secondaryUser)
            val secondaryContext = context.createContextAsUser(secondaryUser.userHandle(), 0)
            val secondaryManager =
                secondaryContext.getSystemService(AppInteractionManager::class.java)
            assumeNotNull(secondaryManager)

            val params =
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback(Runnable::run, {})
                    .setTargetPackages(listOf(context.packageName))
                    .build()
            val result = secondaryManager.createSession(params)

            assertThat(result.isSuccess).isFalse()
            val exception = checkNotNull(result.exceptionOrNull())
            assertThat(exception).isInstanceOf(AppInteractionException::class.java)
        } finally {
            uninstallPackageAsUser(context.packageName, secondaryUser)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    @RequireRunOnWorkProfile
    fun createSession_runInWorkProfile_fail() = doBlocking {
        val params =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback(Runnable::run, {})
                .setTargetPackages(listOf(context.packageName))
                .build()

        val result = appInteractionManager.createSession(params)

        assertThat(result.exceptionOrNull()).isInstanceOf(AppInteractionException::class.java)
    }

    @Test
    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    @RequireRunOnPrivateProfile
    fun createSession_runInPrivateProfile_fail() = doBlocking {
        val params =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback(Runnable::run, {})
                .setTargetPackages(listOf(context.packageName))
                .build()

        val result = appInteractionManager.createSession(params)

        assertThat(result.exceptionOrNull()).isInstanceOf(AppInteractionException::class.java)
    }

    @Test
    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    @EnsureHasWorkProfile
    @EnsureHasPermission(Manifest.permission.INTERACT_ACROSS_USERS_FULL)
    fun createSession_crossUser_targetWorkProfile_fail() = doBlocking {
        val workProfileUser = sDeviceState.workProfile()
        assumeTrue(
            "Work profile user must be different from the primary user.",
            workProfileUser != TestApis.users().instrumented(),
        )
        try {
            installExistingPackageAsUser(context.packageName, workProfileUser)
            val workProfileContext = context.createContextAsUser(workProfileUser.userHandle(), 0)
            val workProfileManager =
                workProfileContext.getSystemService(AppInteractionManager::class.java)
            assumeNotNull(workProfileManager)

            val params =
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback(Runnable::run, {})
                    .setTargetPackages(listOf(context.packageName))
                    .build()
            val result = workProfileManager.createSession(params)

            assertThat(result.exceptionOrNull()).isInstanceOf(AppInteractionException::class.java)
        } finally {
            uninstallPackageAsUser(context.packageName, workProfileUser)
        }
    }

    private suspend fun AppInteractionManager.createSession(
        params: AppInteractionSession.CreateParams
    ): Result<AppInteractionSession> {
        return suspendCancellableCoroutine { cont ->
            createSession(
                params,
                Runnable::run,
                object : OutcomeReceiver<AppInteractionSession, AppInteractionException> {
                    override fun onResult(result: AppInteractionSession) {
                        cont.resume(Result.success(result))
                    }

                    override fun onError(e: AppInteractionException) {
                        cont.resume(Result.failure(e))
                    }
                },
            )
        }
    }

    private fun getAppInteractionFlags(
        agentPackageName: String = AGENT_PKG_NAME,
        targetPackageName: String = TARGET_PKG_NAME,
    ): Int = callWithShellPermissionIdentity {
        appInteractionManager.getAccessFlags(agentPackageName, targetPackageName)
    }

    private fun updateFlags(
        flagMask: Int,
        flags: Int,
        agentPackageName: String = AGENT_PKG_NAME,
        targetPackageName: String = TARGET_PKG_NAME,
    ) = callWithShellPermissionIdentity {
        appInteractionManager.updateAccessFlags(
            agentPackageName,
            targetPackageName,
            flagMask,
            flags,
        )
    }

    /** Install an existing package to the user. */
    private suspend fun installExistingPackageAsUser(
        packageName: String,
        user: UserReference,
        context: Context? = null,
    ) {
        val userId = user.id()
        assertThat(SystemUtil.runShellCommand("pm install-existing --user $userId $packageName"))
            .isEqualTo("Package $packageName installed for user: $userId\n")
    }

    private fun uninstallPackageAsUser(packageName: String, user: UserReference) {
        val userId = user.id()
        SystemUtil.runShellCommand("pm uninstall --user $userId $packageName")
    }

    private fun setAppInteractionFlags(
        flags: Int,
        agentPackageName: String = AGENT_PKG_NAME,
        targetPackageName: String = TARGET_PKG_NAME,
    ) = updateFlags(ACCESS_FLAG_MASK_ALL, flags, agentPackageName, targetPackageName)

    private fun doBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking(block = block)

    companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()

        const val AGENT_PKG_NAME = "android.app.appfunctions.cts.agent.helper"
        const val TARGET_PKG_NAME = "android.app.appfunctions.cts.helper"
        const val INVALID_PKG_NAME = "invalid_pkg"
        const val INVALID_FLAGS = ACCESS_FLAG_MASK_ALL.inv()
        const val LATCH_TIMEOUT_MS = 2000L
    }
}
