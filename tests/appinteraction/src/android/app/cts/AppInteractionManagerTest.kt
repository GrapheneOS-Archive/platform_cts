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
import android.app.AppInteractionContract
import android.app.AppInteractionDeniedException
import android.app.AppInteractionException
import android.app.AppInteractionManager
import android.app.AppInteractionManager.ACCESS_FLAG_MASK_ALL
import android.app.AppInteractionManager.ACCESS_FLAG_MASK_USER
import android.app.AppInteractionManager.ACCESS_FLAG_PREGRANTED
import android.app.AppInteractionManager.ACCESS_FLAG_UNREQUESTABLE
import android.app.AppInteractionManager.ACCESS_FLAG_USER_GRANTED
import android.app.AppInteractionSession
import android.app.OnAppInteractionAccessChangedListener
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.AgentHelperApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.AgentHelperAppTargetSdk37NoUserControl
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.AgentHelperAppTargetSdk37OmittedUserControlProperty
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.AgentHelperAppTargetSdk37WithUserControl
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.AppInteractionCtsTestApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.HelperApp
import android.app.appfunctions.testutils.AppFunctionUtils
import android.app.appfunctions.testutils.AppFunctionUtils.TestAllowlistPackage
import android.app.cts.ComputerControlUtils.ComputerControlInteractorApp
import android.app.cts.ComputerControlUtils.ComputerControlTargetApp
import android.app.cts.ComputerControlUtils.DualModeInteractorApp
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.OutcomeReceiver
import android.os.allowlist.AllowlistManager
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
import com.android.bedstead.harrier.annotations.RequireNotAutomotive
import com.android.bedstead.harrier.annotations.RequireNotTv
import com.android.bedstead.harrier.annotations.RequireNotWatch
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
    fun setUp() {
        appInteractionManager = context.getSystemService(AppInteractionManager::class.java)!!
        setAppFunctionInteractionAllowlist(AgentHelperApp.TEST_ALLOWLIST_PACKAGE)
    }

    @After
    fun tearDown() {
        (ALL_TEST_INTERACTORS + context.packageName).forEach { interactor ->
            ALL_TEST_TARGETS.forEach { target ->
                setAppInteractionFlags(
                    0,
                    interactorPackageName = interactor,
                    targetPackageName = target
                )
            }
        }
        AppFunctionUtils.clearInteractionAllowlist()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessFlags"])
    @Test
    fun getAccessFlags_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected getAccessFlags to throw a security exception"
        ) {
            appInteractionManager.getAccessFlags(
                APP_FUNCTION_INTERACTOR_PKG_NAME,
                APP_FUNCTION_TARGET_PKG_NAME
            )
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
    fun getAndUpdateAccessFlags_appFunction_basicTest() {
        setAppInteractionFlags(ACCESS_FLAG_PREGRANTED)
        assertWithMessage("expected flags to be $ACCESS_FLAG_PREGRANTED")
            .that(getAppInteractionFlags())
            .isEqualTo(ACCESS_FLAG_PREGRANTED)
    }

    @ApiTest(
        apis =
            [
                "android.app.AppInteractionManager#getAccessFlags",
                "android.app.AppInteractionManager#updateAccessFlags",
            ]
    )
    @Test
    fun getAndUpdateAccessFlags_computerControl_basicTest() {
        setAppInteractionFlags(
            flags = ACCESS_FLAG_PREGRANTED,
            interactorPackageName = ComputerControlInteractorApp.PACKAGE_NAME,
            targetPackageName = ComputerControlTargetApp.PACKAGE_NAME
        )
        assertWithMessage("expected flags to be $ACCESS_FLAG_PREGRANTED")
            .that(
                getAppInteractionFlags(
                    interactorPackageName = ComputerControlInteractorApp.PACKAGE_NAME,
                    targetPackageName = ComputerControlTargetApp.PACKAGE_NAME
                )
            )
            .isEqualTo(ACCESS_FLAG_PREGRANTED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessFlags"])
    @Test
    fun getAndUpdateAccessFlags_unassociatedInteractorAndTarget() {
        setAppInteractionFlags(
            ACCESS_FLAG_PREGRANTED,
            interactorPackageName = APP_FUNCTION_INTERACTOR_PKG_NAME,
            targetPackageName = APP_FUNCTION_INTERACTOR_PKG_NAME,
        )
        assertWithMessage("expected no flags for unassociated interactor target pair")
            .that(
                getAppInteractionFlags(
                    APP_FUNCTION_INTERACTOR_PKG_NAME,
                    APP_FUNCTION_INTERACTOR_PKG_NAME
                )
            )
            .isEqualTo(0)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessFlags"])
    @Test
    fun getAndUpdateAccessFlags_invalidTargetApp() {
        setAppInteractionFlags(
            ACCESS_FLAG_PREGRANTED,
            interactorPackageName = APP_FUNCTION_INTERACTOR_PKG_NAME,
            targetPackageName = INVALID_PKG_NAME,
        )
        assertWithMessage("expected no flags for invalid target")
            .that(getAppInteractionFlags(APP_FUNCTION_INTERACTOR_PKG_NAME, INVALID_PKG_NAME))
            .isEqualTo(0)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessFlags"])
    @Test
    fun getAndUpdateAccessFlags_invalidInteractorApp() {
        setAppInteractionFlags(
            ACCESS_FLAG_PREGRANTED,
            interactorPackageName = INVALID_PKG_NAME,
            targetPackageName = APP_FUNCTION_TARGET_PKG_NAME,
        )
        assertWithMessage("expected no flags for invalid interactor")
            .that(getAppInteractionFlags(INVALID_PKG_NAME, APP_FUNCTION_TARGET_PKG_NAME))
            .isEqualTo(0)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessFlags"])
    @Test
    fun getAccessFlags_targetSdk37_omittedUserControlProperty_returnsCompatGranted() {
        setAppFunctionInteractionAllowlist(
            AgentHelperAppTargetSdk37OmittedUserControlProperty.TEST_ALLOWLIST_PACKAGE
        )
        setAppInteractionFlags(
            0,
            interactorPackageName =
                AgentHelperAppTargetSdk37OmittedUserControlProperty.PACKAGE_NAME,
            targetPackageName = APP_FUNCTION_TARGET_PKG_NAME,
        )
        assertWithMessage(
            "expected COMPAT_GRANTED for targetSdk 37 when no user control property present"
        )
            .that(
                getAppInteractionFlags(
                    AgentHelperAppTargetSdk37OmittedUserControlProperty.PACKAGE_NAME,
                    APP_FUNCTION_TARGET_PKG_NAME
                ) and AppInteractionManager.ACCESS_FLAG_COMPAT_GRANTED
            )
            .isEqualTo(AppInteractionManager.ACCESS_FLAG_COMPAT_GRANTED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessFlags"])
    @Test
    fun getAccessFlags_targetSdk37_noUserControlProperty_returnsCompatGranted() {
        setAppFunctionInteractionAllowlist(
            AgentHelperAppTargetSdk37NoUserControl.TEST_ALLOWLIST_PACKAGE
        )
        setAppInteractionFlags(
            0,
            interactorPackageName = AgentHelperAppTargetSdk37NoUserControl.PACKAGE_NAME,
            targetPackageName = APP_FUNCTION_TARGET_PKG_NAME,
        )
        assertWithMessage(
            "expected COMPAT_GRANTED for targetSdk 37 when user control property false"
        )
            .that(
                getAppInteractionFlags(
                    AgentHelperAppTargetSdk37NoUserControl.PACKAGE_NAME,
                    APP_FUNCTION_TARGET_PKG_NAME
                ) and AppInteractionManager.ACCESS_FLAG_COMPAT_GRANTED
            )
            .isEqualTo(AppInteractionManager.ACCESS_FLAG_COMPAT_GRANTED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessFlags"])
    @Test
    fun getAccessFlags_targetSdk37_noUserControlProperty_doesNotRemoveUserRevoked() {
        setAppFunctionInteractionAllowlist(
            AgentHelperAppTargetSdk37NoUserControl.TEST_ALLOWLIST_PACKAGE
        )
        setAppInteractionFlags(
            AppInteractionManager.ACCESS_FLAG_USER_REVOKED,
            interactorPackageName = AgentHelperAppTargetSdk37NoUserControl.PACKAGE_NAME,
            targetPackageName = APP_FUNCTION_TARGET_PKG_NAME,
        )
        assertWithMessage(
            "expected both USER_REVOKED and COMPAT_GRANTED for revoked state on SDK 37"
        )
            .that(
                getAppInteractionFlags(
                    AgentHelperAppTargetSdk37NoUserControl.PACKAGE_NAME,
                    APP_FUNCTION_TARGET_PKG_NAME
                ) and (AppInteractionManager.ACCESS_FLAG_USER_REVOKED or
                    AppInteractionManager.ACCESS_FLAG_COMPAT_GRANTED)
            )
            .isEqualTo(
                AppInteractionManager.ACCESS_FLAG_USER_REVOKED or
                    AppInteractionManager.ACCESS_FLAG_COMPAT_GRANTED
            )
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessFlags"])
    @Test
    fun getAccessFlags_targetSdk37_withUserControlProperty_doesNotReturnCompatGranted() {
        setAppFunctionInteractionAllowlist(
            AgentHelperAppTargetSdk37WithUserControl.TEST_ALLOWLIST_PACKAGE
        )
        setAppInteractionFlags(
            0,
            interactorPackageName = AgentHelperAppTargetSdk37WithUserControl.PACKAGE_NAME,
            targetPackageName = APP_FUNCTION_TARGET_PKG_NAME,
        )
        assertWithMessage(
            "expected COMPAT_GRANTED not to be returned because user control is explicitly " +
                "supported"
        )
            .that(
                getAppInteractionFlags(
                    AgentHelperAppTargetSdk37WithUserControl.PACKAGE_NAME,
                    APP_FUNCTION_TARGET_PKG_NAME
                ) and AppInteractionManager.ACCESS_FLAG_COMPAT_GRANTED
            )
            .isEqualTo(0)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#updateAccessFlags"])
    @Test
    fun updateAccessFlags_deviceAssistanceTarget_sharesStateWithAndroid() {
        val target = getAvailableDeviceAssistanceTarget()
        assumeNotNull(target)
        setAppFunctionInteractionAllowlist(
            AgentHelperApp.TEST_ALLOWLIST_PACKAGE,
            listOf(
                TestAllowlistPackage(target!!)
            )
        )

        updateFlags(
            ACCESS_FLAG_MASK_USER,
            ACCESS_FLAG_USER_GRANTED,
            APP_FUNCTION_INTERACTOR_PKG_NAME,
            target,
        )

        val flags = getAppInteractionFlags(
            APP_FUNCTION_INTERACTOR_PKG_NAME,
            target
        )
        assertWithMessage(
            "Expected 'android' app flags to be updated when target is device assistance pkg"
        )
            .that(flags)
            .isEqualTo(ACCESS_FLAG_USER_GRANTED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#updateAccessFlags"])
    @Test
    fun updateAccessFlags_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected updateAccessFlags to throw a security exception without permission"
        ) {
            appInteractionManager.updateAccessFlags(
                APP_FUNCTION_INTERACTOR_PKG_NAME,
                APP_FUNCTION_TARGET_PKG_NAME,
                0,
                0
            )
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
        val interactorUid =
            context.packageManager.getPackageUid(APP_FUNCTION_INTERACTOR_PKG_NAME, 0)
        val listener = OnAppInteractionAccessChangedListener { aUid ->
            if (aUid == interactorUid) {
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
            setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                APP_FUNCTION_INTERACTOR_PKG_NAME,
                APP_FUNCTION_TARGET_PKG_NAME
            )
            assertWithMessage("Expected to get callback")
                .that(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS))
                .isEqualTo(true)
            runWithShellPermissionIdentity {
                appInteractionManager.removeAccessChangedListener(listener)
            }
            setAppInteractionFlags(
                0,
                APP_FUNCTION_INTERACTOR_PKG_NAME,
                APP_FUNCTION_TARGET_PKG_NAME
            )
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

    @ApiTest(apis = ["android.app.AppInteractionManager#getInteractorPackageNames"])
    @Test
    fun getInteractorPackageNames_returnsExpectedInteractors() {
        val interactors = callWithShellPermissionIdentity {
            appInteractionManager.interactorPackageNames
        }

        assertWithMessage("Expected $APP_FUNCTION_INTERACTOR_PKG_NAME to be in interactors list")
            .that(interactors)
            .contains(APP_FUNCTION_INTERACTOR_PKG_NAME)

        assertWithMessage(
            "Expected ${ComputerControlInteractorApp.PACKAGE_NAME} to be in interactors list"
        )
            .that(interactors)
            .contains(ComputerControlInteractorApp.PACKAGE_NAME)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getInteractorPackageNames"])
    @Test
    fun getInteractorPackageNames_dualMode_returnsDeduplicatedArray() {
        setAppFunctionInteractionAllowlist(DualModeInteractorApp.TEST_ALLOWLIST_PACKAGE)

        val interactors = callWithShellPermissionIdentity {
            appInteractionManager.interactorPackageNames
        }

        assertWithMessage(
            "Expected map keys to match interactor packages natively without duplicates"
        )
            .that(interactors.count { it == DualModeInteractorApp.PACKAGE_NAME })
            .isEqualTo(1)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getInteractorPackageNames"])
    @Test
    fun getInteractorPackageNames_doesNotIncludeNotAllowedAppFunctionTestInteractors() {
        AppFunctionUtils.clearTemporaryCaller()
        AppFunctionUtils.clearInteractionAllowlist()

        val interactors = callWithShellPermissionIdentity {
            appInteractionManager.interactorPackageNames
        }
        assertWithMessage(
            "Expected $APP_FUNCTION_INTERACTOR_PKG_NAME to not be in interactors list"
        )
            .that(interactors)
            .doesNotContain(APP_FUNCTION_INTERACTOR_PKG_NAME)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getInteractorPackageNames"])
    @Test
    fun getInteractorPackageNames_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected getInteractorPackageNames to throw a security exception without permission"
        ) {
            appInteractionManager.interactorPackageNames
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getInteractorAccessFlags"])
    @Test
    fun getInteractorAccessFlags_dualModeInteractor_returnsMergedTargets() {
        setAppFunctionInteractionAllowlist(DualModeInteractorApp.TEST_ALLOWLIST_PACKAGE)

        val interactorAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getInteractorAccessFlags(DualModeInteractorApp.PACKAGE_NAME)
        }

        assertWithMessage("Expected ${APP_FUNCTION_TARGET_PKG_NAME} to be in target flags map")
            .that(interactorAccessFlags.keys)
            .contains(APP_FUNCTION_TARGET_PKG_NAME)

        // Because DualModeInteractorApp has android:testOnly="true", it natively acts
        // as a valid Computer Control agent. By extension, Computer Control allows
        // it to target any other package that also has android:testOnly="true"
        // (such as ComputerControlTargetApp) without needing explicit XML allowlist configurations.
        assertWithMessage(
            "Expected ${ComputerControlTargetApp.PACKAGE_NAME} to be in target flags map"
        )
            .that(interactorAccessFlags.keys)
            .contains(ComputerControlTargetApp.PACKAGE_NAME)
    }

    @Test
    fun getInteractorAccessFlags_returnsExpectedTargetsForAppFunctionInteractor() {
        val interactorAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getInteractorAccessFlags(APP_FUNCTION_INTERACTOR_PKG_NAME)
        }

        assertWithMessage("Expected $APP_FUNCTION_TARGET_PKG_NAME to be in target flags map")
            .that(interactorAccessFlags.keys)
            .contains(APP_FUNCTION_TARGET_PKG_NAME)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getInteractorAccessFlags"])
    @Test
    fun getInteractorAccessFlags_returnsExpectedTargetsForComputerControlInteractor() {
        val interactorAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getInteractorAccessFlags(
                ComputerControlInteractorApp.PACKAGE_NAME
            )
        }

        assertWithMessage(
            "Expected ${ComputerControlTargetApp.PACKAGE_NAME} to be in target flags map"
        )
            .that(interactorAccessFlags.keys)
            .contains(ComputerControlTargetApp.PACKAGE_NAME)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getInteractorAccessFlags"])
    @Test
    fun getInteractorAccessFlags_deviceAssistanceTarget_maintainsOriginalTargetKey() {
        val target = getAvailableDeviceAssistanceTarget()
        assumeNotNull(target)
        setAppFunctionInteractionAllowlist(
            AgentHelperApp.TEST_ALLOWLIST_PACKAGE,
            listOf(
                TestAllowlistPackage(target!!)
            )
        )

        setAppInteractionFlags(
            ACCESS_FLAG_USER_GRANTED,
            APP_FUNCTION_INTERACTOR_PKG_NAME,
            target
        )

        val interactorFlagsMap = callWithShellPermissionIdentity {
            appInteractionManager.getInteractorAccessFlags(
                APP_FUNCTION_INTERACTOR_PKG_NAME
            )
        }

        assertWithMessage(
            "Expected original target key in interactor map"
        )
            .that(interactorFlagsMap)
            .containsKey(target)

        assertWithMessage(
            "Expected 'android' key not to be present in interactor map"
        )
            .that(interactorFlagsMap)
            .doesNotContainKey(DEVICE_ASSISTANCE_PACKAGE_NAME)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getInteractorAccessFlags"])
    @Test
    fun getInteractorAccessFlags_invalidInteractorApp() {
        val interactorAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getInteractorAccessFlags(INVALID_PKG_NAME)
        }
        assertWithMessage("Expected null for invalid interactor app")
            .that(interactorAccessFlags)
            .isNull()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getInteractorAccessFlags"])
    @Test
    fun getInteractorAccessFlags_doesNotIncludeNotAllowedAppFunctionTestInteractors() {
        AppFunctionUtils.clearTemporaryCaller()
        AppFunctionUtils.clearInteractionAllowlist()
        val interactorAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getInteractorAccessFlags(APP_FUNCTION_INTERACTOR_PKG_NAME)
        }

        assertWithMessage("Expected null since the test interactor is not allowlisted")
            .that(interactorAccessFlags)
            .isNull()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getInteractorAccessFlags"])
    @Test
    fun getInteractorAccessFlags_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected getInteractorAccessFlags to throw a security exception without permission"
        ) {
            appInteractionManager.getInteractorAccessFlags(APP_FUNCTION_INTERACTOR_PKG_NAME)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getTargetAccessFlags"])
    @Test
    fun getTargetAccessFlags_sharedTarget_returnsMergedInteractors() {
        AppFunctionUtils.setInteractionAllowlistWithAgentMetadata(
            AgentHelperApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED to true,
            listOf(ComputerControlTargetApp.TEST_ALLOWLIST_PACKAGE)
        )

        val targetAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getTargetAccessFlags(ComputerControlTargetApp.PACKAGE_NAME)
        }

        assertWithMessage(
            "Expected $APP_FUNCTION_INTERACTOR_PKG_NAME to be in interactor flags map"
        )
            .that(targetAccessFlags.keys)
            .contains(APP_FUNCTION_INTERACTOR_PKG_NAME)

        assertWithMessage(
            "Expected ${ComputerControlInteractorApp.PACKAGE_NAME} to be in interactor flags map"
        )
            .that(targetAccessFlags.keys)
            .contains(ComputerControlInteractorApp.PACKAGE_NAME)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getTargetAccessFlags"])
    @Test
    fun getTargetAccessFlags_returnsExpectedInteractorsForAppFunctionTarget() {
        val targetAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getTargetAccessFlags(APP_FUNCTION_TARGET_PKG_NAME)
        }

        assertWithMessage(
            "Expected $APP_FUNCTION_INTERACTOR_PKG_NAME to be in interactor flags map"
        )
            .that(targetAccessFlags.keys)
            .contains(APP_FUNCTION_INTERACTOR_PKG_NAME)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getTargetAccessFlags"])
    @Test
    fun getTargetAccessFlags_returnsExpectedInteractorsForComputerControlTarget() {
        val targetAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getTargetAccessFlags(
                ComputerControlTargetApp.PACKAGE_NAME
            )
        }

        assertWithMessage(
            "Expected ${ComputerControlInteractorApp.PACKAGE_NAME} to be in" +
                " interactor flags map"
        )
            .that(targetAccessFlags.keys)
            .contains(ComputerControlInteractorApp.PACKAGE_NAME)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getTargetAccessFlags"])
    @Test
    fun getTargetAccessFlags_deviceAssistanceTarget_sharesStateWithAndroid() {
        val target = getAvailableDeviceAssistanceTarget()
        assumeNotNull(target)
        setAppFunctionInteractionAllowlist(
            AgentHelperApp.TEST_ALLOWLIST_PACKAGE,
            listOf(
                TestAllowlistPackage(target!!)
            )
        )

        setAppInteractionFlags(
            ACCESS_FLAG_USER_GRANTED,
            APP_FUNCTION_INTERACTOR_PKG_NAME,
            target
        )

        val targetFlagsMap = callWithShellPermissionIdentity {
            appInteractionManager.getTargetAccessFlags(target)
        }

        assertWithMessage(
            "Expected target flags to map to 'android' package state"
        )
            .that(targetFlagsMap)
            .containsKey(APP_FUNCTION_INTERACTOR_PKG_NAME)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getTargetAccessFlags"])
    @Test
    fun getTargetAccessFlags_invalidTargetApp() {
        val targetAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getTargetAccessFlags(INVALID_PKG_NAME)
        }
        assertWithMessage("Expected null for invalid target app")
            .that(targetAccessFlags)
            .isNull()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getTargetAccessFlags"])
    @Test
    fun getTargetAccessFlags_doesNotIncludeNotAllowedAppFunctionTestTargets() {
        AppFunctionUtils.clearTemporaryCaller()
        AppFunctionUtils.clearInteractionAllowlist()
        // Sometimes TARGET_PKG_NAME returns non-test interactors. Using
        // APP_FUNCTION_INTERACTOR_PKG_NAME which is known to not be a target, and therefore not in
        // allowlist
        val targetAccessFlags = callWithShellPermissionIdentity {
            appInteractionManager.getTargetAccessFlags(APP_FUNCTION_INTERACTOR_PKG_NAME)
        }
        // Sometimes, pre-installed Computer Control Super Agents (e.g., hellocomputercontrol on
        // some builds) may be returned because they can globally target any app by default.
        if (targetAccessFlags != null) {
            assertWithMessage("Expected map to not contain the non-allowlisted interactor app")
                .that(targetAccessFlags.containsKey(APP_FUNCTION_INTERACTOR_PKG_NAME))
                .isFalse()
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getTargetAccessFlags"])
    @Test
    fun getTargetAccessFlags_requiresPermission() {
        assertFailsWith<SecurityException>(
            "Expected getTargetAccessFlags to throw a security exception without permission"
        ) {
            appInteractionManager.getTargetAccessFlags(APP_FUNCTION_TARGET_PKG_NAME)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo_appFunction() {
        setAppInteractionFlags(ACCESS_FLAG_USER_GRANTED)
        val accessInfo = callWithShellPermissionIdentity {
            appInteractionManager.getAccessInfo(
                APP_FUNCTION_INTERACTOR_PKG_NAME,
                APP_FUNCTION_TARGET_PKG_NAME
            )
        }
        assertWithMessage("Expected non-null access info")
            .that(accessInfo)
            .isNotNull()
        assertWithMessage("Expected interactorPackageName to be $APP_FUNCTION_INTERACTOR_PKG_NAME")
            .that(accessInfo?.interactorPackageName)
            .isEqualTo(APP_FUNCTION_INTERACTOR_PKG_NAME)
        assertWithMessage("Expected targetPackageName to be $APP_FUNCTION_TARGET_PKG_NAME")
            .that(accessInfo?.targetPackageName)
            .isEqualTo(APP_FUNCTION_TARGET_PKG_NAME)
        assertWithMessage("Expected flags to be $ACCESS_FLAG_USER_GRANTED")
            .that(accessInfo?.accessFlags)
            .isEqualTo(ACCESS_FLAG_USER_GRANTED)
        assertWithMessage("Expected isAppFunctionSupported to be true")
            .that(accessInfo?.isAppFunctionSupported)
            .isTrue()
        assertWithMessage("Expected isComputerControlSupported to be false")
            .that(accessInfo?.isComputerControlSupported)
            .isFalse()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo_computerControl() {
        setAppInteractionFlags(
            flags = ACCESS_FLAG_USER_GRANTED,
            interactorPackageName = ComputerControlInteractorApp.PACKAGE_NAME,
            targetPackageName = ComputerControlTargetApp.PACKAGE_NAME
        )
        val accessInfo = callWithShellPermissionIdentity {
            appInteractionManager.getAccessInfo(
                ComputerControlInteractorApp.PACKAGE_NAME,
                ComputerControlTargetApp.PACKAGE_NAME
            )
        }
        assertWithMessage("Expected non-null access info")
            .that(accessInfo)
            .isNotNull()
        assertWithMessage(
            "Expected interactorPackageName to be ${ComputerControlInteractorApp.PACKAGE_NAME}"
        )
            .that(accessInfo?.interactorPackageName)
            .isEqualTo(ComputerControlInteractorApp.PACKAGE_NAME)
        assertWithMessage(
            "Expected targetPackageName to be ${ComputerControlTargetApp.PACKAGE_NAME}"
        )
            .that(accessInfo?.targetPackageName)
            .isEqualTo(ComputerControlTargetApp.PACKAGE_NAME)
        assertWithMessage("Expected flags to be $ACCESS_FLAG_USER_GRANTED")
            .that(accessInfo?.accessFlags)
            .isEqualTo(ACCESS_FLAG_USER_GRANTED)
        assertWithMessage("Expected isAppFunctionSupported to be false")
            .that(accessInfo?.isAppFunctionSupported)
            .isFalse()
        assertWithMessage("Expected isComputerControlSupported to be true")
            .that(accessInfo?.isComputerControlSupported)
            .isTrue()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo_appFunctionNotSupported_computerControlNotSupported() {
        AppFunctionUtils.setInteractionAllowlist(
            AgentHelperApp.TEST_ALLOWLIST_PACKAGE,
            listOf(
                TestAllowlistPackage(INVALID_PKG_NAME)
            )
        )
        val accessInfo = callWithShellPermissionIdentity {
            appInteractionManager.getAccessInfo(
                APP_FUNCTION_INTERACTOR_PKG_NAME,
                APP_FUNCTION_TARGET_PKG_NAME
            )
        }
        assertWithMessage(
            "expected null access info since app function and computer control are unsupported"
        )
            .that(accessInfo)
            .isNull()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo_unassociatedInteractorAndTarget() {
        val accessInfo = callWithShellPermissionIdentity {
            appInteractionManager.getAccessInfo(
                APP_FUNCTION_INTERACTOR_PKG_NAME,
                APP_FUNCTION_INTERACTOR_PKG_NAME
            )
        }
        assertWithMessage("expected null access info for unassociated interactor target pair")
            .that(accessInfo)
            .isNull()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo_deviceAssistanceTarget_maintainsOriginalTargetKeyAndSharesState() {
        val target = getAvailableDeviceAssistanceTarget()
        assumeNotNull(target)
        setAppFunctionInteractionAllowlist(
            AgentHelperApp.TEST_ALLOWLIST_PACKAGE,
            listOf(
                TestAllowlistPackage(target!!)
            )
        )

        setAppInteractionFlags(
            ACCESS_FLAG_USER_GRANTED,
            APP_FUNCTION_INTERACTOR_PKG_NAME,
            target
        )

        val accessInfo = callWithShellPermissionIdentity {
            appInteractionManager.getAccessInfo(
                APP_FUNCTION_INTERACTOR_PKG_NAME,
                target
            )
        }

        assertWithMessage("Expected valid access info to be returned from manager")
            .that(accessInfo)
            .isNotNull()

        assertWithMessage(
            "Expected targetPackageName to retain original key"
        )
            .that(accessInfo?.targetPackageName)
            .isEqualTo(target)

        assertWithMessage(
            "Expected 'android' package state to be retrieved"
        )
            .that(accessInfo?.accessFlags)
            .isEqualTo(ACCESS_FLAG_USER_GRANTED)
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo_invalidInteractor() {
        val accessInfo = callWithShellPermissionIdentity {
            appInteractionManager.getAccessInfo(INVALID_PKG_NAME, APP_FUNCTION_TARGET_PKG_NAME)
        }
        assertWithMessage("expected null access info for invalid interactor")
            .that(accessInfo)
            .isNull()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#getAccessInfo"])
    @Test
    fun getAccessInfo_invalidTarget() {
        val accessInfo = callWithShellPermissionIdentity {
            appInteractionManager.getAccessInfo(APP_FUNCTION_INTERACTOR_PKG_NAME, INVALID_PKG_NAME)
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
            appInteractionManager.getAccessInfo(
                APP_FUNCTION_INTERACTOR_PKG_NAME,
                APP_FUNCTION_TARGET_PKG_NAME
            )
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @Test
    fun createSession_onUnsupportedFormFactors_success() = doBlocking {
        assumeTrue(AppInteractionTestUtils.isUnsupportedFormFactorForConsentUi(context))
        val params =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback(Runnable::run, {})
                .setTargetPackages(listOf(APP_FUNCTION_TARGET_PKG_NAME))
                .build()

        val result = appInteractionManager.createSession(params)

        assertThat(result.isSuccess).isTrue()
        val session = result.getOrNull()
        assertThat(session).isNotNull()
        checkNotNull(session).close()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @IncludeRunOnPrimaryUser
    @IncludeRunOnSecondaryUser
    fun createSession_userAlreadyGranted_success() = doBlocking {
        setAppFunctionInteractionAllowlist(AppInteractionCtsTestApp.TEST_ALLOWLIST_PACKAGE)
        setAppInteractionFlags(
            ACCESS_FLAG_USER_GRANTED,
            context.packageName,
            APP_FUNCTION_TARGET_PKG_NAME
        )
        try {
            val params =
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback(Runnable::run, {})
                    .setTargetPackages(listOf(APP_FUNCTION_TARGET_PKG_NAME))
                    .build()

            val result = appInteractionManager.createSession(params)

            assertThat(result.isSuccess).isTrue()
            val session = result.getOrNull()
            assertThat(session).isNotNull()
            checkNotNull(session).close()
        } finally {
            setAppInteractionFlags(0, context.packageName, APP_FUNCTION_TARGET_PKG_NAME)
        }
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @IncludeRunOnPrimaryUser
    @IncludeRunOnSecondaryUser
    fun createSession_unrequestable_failWithAutoDenied() = doBlocking {
        setAppFunctionInteractionAllowlist(AppInteractionCtsTestApp.TEST_ALLOWLIST_PACKAGE)
        setAppInteractionFlags(
            ACCESS_FLAG_UNREQUESTABLE,
            context.packageName,
            APP_FUNCTION_TARGET_PKG_NAME
        )
        try {
            val params =
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback(Runnable::run, {})
                    .setTargetPackages(listOf(APP_FUNCTION_TARGET_PKG_NAME))
                    .build()

            val result = appInteractionManager.createSession(params)

            assertThat(result.isSuccess).isFalse()
            val error = result.exceptionOrNull()
            assertThat(error).isNotNull()
            assertThat(error!!).isInstanceOf(AppInteractionDeniedException::class.java)
            assertThat((error as AppInteractionDeniedException).reason)
                .isEqualTo(AppInteractionDeniedException.REASON_AUTO_DENIED)
        } finally {
            setAppInteractionFlags(0, context.packageName, APP_FUNCTION_TARGET_PKG_NAME)
        }
    }

    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @IncludeRunOnPrimaryUser
    @IncludeRunOnSecondaryUser
    fun createSession_requiresUserConsent_receiveIntentSender() {
        setAppFunctionInteractionAllowlist(AppInteractionCtsTestApp.TEST_ALLOWLIST_PACKAGE)
        setAppInteractionFlags(0, context.packageName, APP_FUNCTION_TARGET_PKG_NAME)
        val latch = CountDownLatch(1)
        var receivedIntentSender: IntentSender? = null
        val params =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback(
                    Runnable::run,
                    { intentSender ->
                        receivedIntentSender = intentSender
                        latch.countDown()
                    },
                )
                    .setTargetPackages(listOf(APP_FUNCTION_TARGET_PKG_NAME))
                    .build()

        appInteractionManager.createSession(
            params,
            Runnable::run,
            object : OutcomeReceiver<AppInteractionSession, AppInteractionException> {
                override fun onResult(result: AppInteractionSession) {}
                override fun onError(e: AppInteractionException) {}
            },
        )

        assertThat(latch.await(LONG_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
        assertThat(receivedIntentSender).isNotNull()
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun createSession_requestSelfTarget_successWithoutConsent() = doBlocking {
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
    @EnsureHasPermission(
        Manifest.permission.INTERACT_ACROSS_USERS_FULL,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    fun createSession_inDifferentUser_fail() = doBlocking {
        setAppFunctionInteractionAllowlist(AppInteractionCtsTestApp.TEST_ALLOWLIST_PACKAGE)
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
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun createSession_runInWorkProfile_fail() = doBlocking {
        setAppFunctionInteractionAllowlist(AppInteractionCtsTestApp.TEST_ALLOWLIST_PACKAGE)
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
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun createSession_runInPrivateProfile_fail() = doBlocking {
        setAppFunctionInteractionAllowlist(AppInteractionCtsTestApp.TEST_ALLOWLIST_PACKAGE)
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
    @EnsureHasPermission(
        Manifest.permission.INTERACT_ACROSS_USERS_FULL,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    fun createSession_crossUser_targetWorkProfile_fail() = doBlocking {
        setAppFunctionInteractionAllowlist(AppInteractionCtsTestApp.TEST_ALLOWLIST_PACKAGE)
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

    private fun setAppFunctionInteractionAllowlist(
        interactorTestAllowlistPackage: TestAllowlistPackage,
        targetAllowlistPackages: List<TestAllowlistPackage> =
            listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
    ) {
        AppFunctionUtils.setInteractionAllowlistWithAgentMetadata(
            interactorTestAllowlistPackage,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED to true,
            targetAllowlistPackages,
        )
    }

    private fun getAppInteractionFlags(
        interactorPackageName: String = APP_FUNCTION_INTERACTOR_PKG_NAME,
        targetPackageName: String = APP_FUNCTION_TARGET_PKG_NAME,
    ): Int {
        TestApis
            .permissions()
            .withPermission(Manifest.permission.MANAGE_APP_INTERACTION_ACCESS)
            .use {
                return appInteractionManager.getAccessFlags(
                    interactorPackageName,
                    targetPackageName
                )
            }
    }

    private fun updateFlags(
        flagMask: Int,
        flags: Int,
        interactorPackageName: String = APP_FUNCTION_INTERACTOR_PKG_NAME,
        targetPackageName: String = APP_FUNCTION_TARGET_PKG_NAME,
    ) {
        TestApis
            .permissions()
            .withPermission(Manifest.permission.MANAGE_APP_INTERACTION_ACCESS)
            .use {
                appInteractionManager.updateAccessFlags(
                    interactorPackageName,
                    targetPackageName,
                    flagMask,
                    flags,
                )
            }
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
        interactorPackageName: String = APP_FUNCTION_INTERACTOR_PKG_NAME,
        targetPackageName: String = APP_FUNCTION_TARGET_PKG_NAME,
    ) = updateFlags(ACCESS_FLAG_MASK_ALL, flags, interactorPackageName, targetPackageName)

    private fun getAvailableDeviceAssistanceTarget(): String? =
        TestApis.permissions()
            .withPermission(Manifest.permission.READ_APP_INTERACTION)
            .use {
                AppInteractionContract.getDeviceAssistancePackageNames(context).firstOrNull()
            }

    private fun doBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking(block = block)

    companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()

        const val APP_FUNCTION_INTERACTOR_PKG_NAME = AgentHelperApp.PACKAGE_NAME
        const val APP_FUNCTION_TARGET_PKG_NAME = HelperApp.PACKAGE_NAME
        const val INVALID_PKG_NAME = "invalid_pkg"
        const val INVALID_FLAGS = ACCESS_FLAG_MASK_ALL.inv()
        const val LATCH_TIMEOUT_MS = 2000L
        const val LONG_TIMEOUT_MS = 5000L
        private const val DEVICE_ASSISTANCE_PACKAGE_NAME = "android"

        val ALL_TEST_INTERACTORS =
            listOf(
                APP_FUNCTION_INTERACTOR_PKG_NAME,
                AgentHelperAppTargetSdk37NoUserControl.PACKAGE_NAME,
                AgentHelperAppTargetSdk37OmittedUserControlProperty.PACKAGE_NAME,
                AgentHelperAppTargetSdk37WithUserControl.PACKAGE_NAME,
                ComputerControlInteractorApp.PACKAGE_NAME,
                DualModeInteractorApp.PACKAGE_NAME
            )

        val ALL_TEST_TARGETS =
            listOf(
                APP_FUNCTION_TARGET_PKG_NAME,
                ComputerControlTargetApp.PACKAGE_NAME
            )
    }
}
