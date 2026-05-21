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

package android.virtualdevice.cts.computercontrol

import android.companion.virtual.VirtualDevice
import android.companion.virtual.VirtualDeviceManager
import android.companion.virtualdevice.flags.Flags
import android.content.ComponentName
import android.platform.test.annotations.RequiresFlagsDisabled
import android.platform.test.annotations.RequiresFlagsEnabled
import android.server.wm.LockScreenSession
import android.server.wm.WindowManagerStateHelper
import android.virtualdevice.cts.common.VirtualDeviceSession
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.extensions.computercontrol.ComputerControlExtensions
import com.android.extensions.computercontrol.ComputerControlSession
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_COMPUTER_CONTROL_ACCESS)
class ComputerControlExtensionsTest {
    private val TARGET_COMPUTER_CONTROL_VERSION = 1

    @get:Rule val computerControlRule = ComputerControlRule()

    private val context = getInstrumentation().context

    @Test
    fun testGetInstance_nullContext() {
        assertThrows(NullPointerException::class.java) {
            ComputerControlExtensions.getInstance(null!!)
        }

        assertThrows(NullPointerException::class.java) {
            ComputerControlExtensions.getInstance(null!!, TARGET_COMPUTER_CONTROL_VERSION)
        }
    }

    @Test
    fun testGetInstance_withoutPermission_returnsNonNull() {
        getInstrumentation().uiAutomation.dropShellPermissionIdentity()
        assertThat(ComputerControlExtensions.getInstance(context)).isNotNull()
        assertThat(ComputerControlExtensions.getInstance(context, TARGET_COMPUTER_CONTROL_VERSION))
            .isNotNull()
    }

    @Test
    fun isSessionCreationAvailable_returnsTrue() {
        assertThat(ComputerControlExtensions.isSessionCreationAvailable(context)).isTrue()
    }

    @Test
    fun isSessionCreationAvailable_withoutPermission_returnsFalse() {
        getInstrumentation().uiAutomation.dropShellPermissionIdentity()
        assertThat(ComputerControlExtensions.isSessionCreationAvailable(context)).isFalse()
    }

    @Test
    fun testRequestSession_emptySessionName() {
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setName("")
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()
        assertThrows(IllegalArgumentException::class.java) {
            computerControlRule.requestSession(params)
        }
    }

    @Test
    fun testRequestSession_multipleLiveSessionSameName() {
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()
        computerControlRule.requestSession(params) { session ->
            // Request a session with the same name again.
            assertThrows(IllegalArgumentException::class.java) {
                computerControlRule.requestSession(params)
            }
        }
    }

    @Test
    fun testRequestSession_closeAndReopenSessionWithSameName() {
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()
        computerControlRule.requestSession(params)

        // Request a session with the same name again.
        computerControlRule.requestSession(params)
    }

    @Test
    fun testRequestSession_emptyTargetPackageNames() {
        val params =
            computerControlRule.createParamsBuilder(context).setTargetPackageNames(listOf()).build()
        assertThrows(IllegalArgumentException::class.java) {
            computerControlRule.requestSession(params)
        }
    }

    @Test
    fun testRequestSession_invalidTargetPackageNames() {
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf("invalid.package.name"))
                .build()
        assertThrows(IllegalArgumentException::class.java) {
            computerControlRule.requestSession(params)
        }
    }

    @Test
    fun testRequestSession_validAndInvalidTargetPackageNames() {
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME, "invalid.package.name"))
                .build()
        assertThrows(IllegalArgumentException::class.java) {
            computerControlRule.requestSession(params)
        }
    }

    @Test
    fun testRequestSession_packageWithoutLauncher() {
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP2_WITHOUT_LAUNCHER_PACKAGE_NAME))
                .build()
        assertThrows(IllegalArgumentException::class.java) {
            computerControlRule.requestSession(params)
        }
    }

    @Test
    @RequiresFlagsEnabled(
        Flags.FLAG_COMPUTER_CONTROL_SUPPORT_V5,
        Flags.FLAG_COMPUTER_CONTROL_REQUIRE_V5,
    )
    fun testRequestSession_belowMinimumVersion_failWithPermissionDenied() {
        val extensions = ComputerControlExtensions.getInstance(context, 4)!!
        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME, "invalid.package.name"))
                .build()
        val errorCode = computerControlRule.requestSessionAndAwaitError(params, extensions)
        assertThat(errorCode).isEqualTo(ComputerControlSession.ERROR_UNKNOWN)
    }

    @Test
    fun testRequestSession_failWithSessionLimitReached() {
        val params1 =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()
        computerControlRule.requestSession(params1) {
            // Request a session with the different name. It should only create one
            // session at the same time. So the second request should fail.
            val params2 =
                computerControlRule
                    .createParamsBuilder(context)
                    .setName("${computerControlRule.testName}2")
                    .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                    .build()
            val errorCode = computerControlRule.requestSessionAndAwaitError(params2)
            assertThat(errorCode).isEqualTo(ComputerControlSession.ERROR_SESSION_LIMIT_REACHED)
        }
    }

    @Test
    fun testRequestSession_failWithDeviceLocked() {
        LockScreenSession(getInstrumentation(), WindowManagerStateHelper()).use { session ->
            session.setLockCredential().gotoKeyguard()
            val params =
                computerControlRule
                    .createParamsBuilder(context)
                    .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                    .build()
            val errorCode = computerControlRule.requestSessionAndAwaitError(params)
            assertThat(errorCode).isEqualTo(ComputerControlSession.ERROR_DEVICE_LOCKED)
        }
    }

    @Test
    fun testRequestSession_pretendingToRunOnVirtualDevice_failWithDeviceLocked() {
        VirtualDeviceSession(getInstrumentation(), "testdevice").use { deviceSession ->
            // The agent is claiming to be running on the virtual device but is not.
            val deviceContext = context.createDeviceContext(deviceSession.deviceId)
            val extensions = ComputerControlExtensions.getInstance(deviceContext)!!

            LockScreenSession(getInstrumentation(), WindowManagerStateHelper()).use { lockSession ->
                lockSession.setLockCredential().gotoKeyguard()
                val params =
                    computerControlRule
                        .createParamsBuilder(deviceContext)
                        .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                        .build()
                val errorCode = computerControlRule.requestSessionAndAwaitError(params, extensions)
                assertThat(errorCode).isEqualTo(ComputerControlSession.ERROR_DEVICE_LOCKED)
            }
        }
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_COMPUTER_CONTROL_FROM_VIRTUAL_DEVICES)
    fun testRequestSession_onVirtualDeviceWithFlagOff_failsWithPermissionDenied() {
        VirtualDeviceSession(getInstrumentation(), "testdevice").use { deviceSession ->
            // The agent has an activity running on the virtual device.
            deviceSession.launchActivity(
                ComponentName(context, ComputerControlAgentActivity::class.java)
            )
            val deviceContext = context.createDeviceContext(deviceSession.deviceId)
            val deviceExtension =
                ComputerControlExtensions.getInstance(
                    deviceContext,
                    TARGET_COMPUTER_CONTROL_VERSION,
                )!!

            LockScreenSession(getInstrumentation(), WindowManagerStateHelper()).use { lockSession ->
                lockSession.setLockCredential().gotoKeyguard()
                val params =
                    computerControlRule
                        .createParamsBuilder(deviceContext)
                        .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                        .build()
                val errorCode =
                    computerControlRule.requestSessionAndAwaitError(params, deviceExtension)
                assertThat(errorCode).isEqualTo(ComputerControlSession.ERROR_PERMISSION_DENIED)
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_COMPUTER_CONTROL_FROM_VIRTUAL_DEVICES)
    fun testRequestSession_activityOnVirtualDevice_succeedWithDeviceLocked() {
        VirtualDeviceSession(getInstrumentation(), "testdevice").use { deviceSession ->
            // The agent has an activity running on the virtual device.
            deviceSession.launchActivity(
                ComponentName(context, ComputerControlAgentActivity::class.java)
            )
            val deviceContext = context.createDeviceContext(deviceSession.deviceId)
            val deviceExtension =
                ComputerControlExtensions.getInstance(
                    deviceContext,
                    TARGET_COMPUTER_CONTROL_VERSION,
                )!!

            LockScreenSession(getInstrumentation(), WindowManagerStateHelper()).use { lockSession ->
                lockSession.setLockCredential().gotoKeyguard()
                val params =
                    computerControlRule
                        .createParamsBuilder(deviceContext)
                        .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                        .build()
                computerControlRule.requestSession(params, deviceExtension)
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_COMPUTER_CONTROL_FROM_VIRTUAL_DEVICES)
    fun testRequestSession_bindingFromVirtualDeviceOwner_succeedWithDeviceLocked() {
        VirtualDeviceSession(getInstrumentation(), "testdevice").use { deviceSession ->
            // There is a service binding from the virtual device owner to the agent.
            deviceSession.bindService(
                ComponentName(context, ComputerControlAgentService::class.java)
            )
            val deviceContext = context.createDeviceContext(deviceSession.deviceId)
            val deviceExtension =
                ComputerControlExtensions.getInstance(
                    deviceContext,
                    TARGET_COMPUTER_CONTROL_VERSION,
                )!!

            LockScreenSession(getInstrumentation(), WindowManagerStateHelper()).use { lockSession ->
                lockSession.setLockCredential().gotoKeyguard()
                val params =
                    computerControlRule
                        .createParamsBuilder(deviceContext)
                        .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                        .build()
                computerControlRule.requestSession(params, deviceExtension)
            }
        }
    }

    @RequiresFlagsDisabled(Flags.FLAG_COMPUTER_CONTROL_PER_APP_CONSENT)
    @Test
    fun testRequestSession_failWithPermissionDenied() {
        try {
            SystemUtil.runShellCommand("appops set com.android.shell COMPUTER_CONTROL ignore")
            val params =
                computerControlRule
                    .createParamsBuilder(context)
                    .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                    .build()
            val errorCode = computerControlRule.requestSessionAndAwaitError(params)
            assertThat(errorCode).isEqualTo(ComputerControlSession.ERROR_PERMISSION_DENIED)
        } finally {
            SystemUtil.runShellCommand("appops set com.android.shell COMPUTER_CONTROL allow")
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_COMPUTER_CONTROL_ACCESS, Flags.FLAG_PUBLIC_DEVICE_PROFILE)
    @Test
    fun testSession_createsVirtualDeviceWithComputerControlProfile() {
        val latch = CountDownLatch(1)
        val vdm = context.getSystemService(VirtualDeviceManager::class.java)
        vdm.registerVirtualDeviceListener(
            Executors.newSingleThreadExecutor(),
            object : VirtualDeviceManager.VirtualDeviceListener {
                override fun onVirtualDeviceCreated(deviceId: Int) {
                    val device = vdm.getVirtualDevice(deviceId)!!
                    if (device.deviceProfile != VirtualDevice.DEVICE_PROFILE_COMPUTER_CONTROL) {
                        return
                    }
                    vdm.unregisterVirtualDeviceListener(this)
                    latch.countDown()
                    assertThat(device.deviceProfile)
                        .isEqualTo(VirtualDevice.DEVICE_PROFILE_COMPUTER_CONTROL)
                }
            },
        )

        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()
        computerControlRule.requestSession(params) { session ->
            assertThat(latch.await(TestAppAgent.SESSION_CREATION_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                .isTrue()
        }
    }

    @Test
    fun isPackageTargetable_returnsTrueForTargetablePackage() {
        val extensions =
            ComputerControlExtensions.getInstance(context, TARGET_COMPUTER_CONTROL_VERSION)!!
        assertThat(extensions.isPackageTargetable(context, TEST_APP_PACKAGE_NAME)).isTrue()
    }

    @Test
    fun isPackageTargetable_returnsFalseForUntargetablePackage() {
        val extensions =
            ComputerControlExtensions.getInstance(context, TARGET_COMPUTER_CONTROL_VERSION)!!
        assertThat(extensions.isPackageTargetable(context, "invalid.package.name")).isFalse()
    }

    @Test
    fun isPackageTargetable_withoutPermission_throwsSecurityException() {
        val extensions =
            ComputerControlExtensions.getInstance(context, TARGET_COMPUTER_CONTROL_VERSION)!!
        getInstrumentation().uiAutomation.dropShellPermissionIdentity()
        assertThrows(SecurityException::class.java) {
            extensions.isPackageTargetable(context, TEST_APP_PACKAGE_NAME)
        }
    }

    companion object {
        private const val TAG = "ComputerControlExtensionsTest"
        private const val TEST_APP_PACKAGE_NAME = "android.computercontrol.testapp"
        private const val TEST_APP2_WITHOUT_LAUNCHER_PACKAGE_NAME =
            "android.computercontrol.testapp2withoutlauncher"
        private const val DEADLINE_SECONDS = 5L
    }
}
