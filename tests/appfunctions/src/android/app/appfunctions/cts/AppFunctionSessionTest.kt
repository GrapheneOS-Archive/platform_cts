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

package android.app.appfunctions.cts

import android.Manifest
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.AppFunctionSession
import android.app.appfunctions.AppFunctionSessionLifecycleCallback
import android.app.appfunctions.testutils.AppFunctionUtils.installExistingPackageAsUser
import android.app.appfunctions.testutils.AppFunctionUtils.uninstallPackageAsUser
import android.app.appfunctions.testutils.SetTemporaryCallerRule
import android.content.Context
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnPrimaryUser
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnSecondaryUser
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.multiuser.additionalUser
import com.android.bedstead.multiuser.annotations.EnsureHasAdditionalUser
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppFunctionSessionTest {
    @get:Rule val setTemporaryCallerRule = SetTemporaryCallerRule()
    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var manager: AppFunctionManager

    @Before
    fun setup() {
        val appFunctionManager = context.getSystemService(AppFunctionManager::class.java)
        assumeNotNull(appFunctionManager)
        manager = appFunctionManager
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#createSession"])
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @IncludeRunOnPrimaryUser
    @IncludeRunOnSecondaryUser
    fun createSession_success() {
        var currentSession: AppFunctionSession? = null
        try {
            val latch = CountDownLatch(1)
            manager.createSession(
                context.mainExecutor,
                object : AppFunctionSessionLifecycleCallback {
                    override fun onSessionCreated(session: AppFunctionSession) {
                        currentSession = session
                        latch.countDown()
                    }

                    override fun onError(e: Exception) {
                        latch.countDown()
                    }

                    override fun onSessionClosed() {}
                },
            )
            latch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
            assertThat(currentSession).isNotNull()
        } finally {
            currentSession?.close()
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#createSession"])
    @EnsureHasAdditionalUser
    @EnsureDoesNotHavePermission(Manifest.permission.INTERACT_ACROSS_USERS_FULL)
    // Get INTERACT_ACROSS_USERS permission to create context user. This
    // does not affect AppFunctionManagerService's permission check.
    @EnsureHasPermission(Manifest.permission.INTERACT_ACROSS_USERS)
    fun createSession_inDifferentUserWithoutInteractionPermission_fail() = doBlocking {
        val secondaryUser = sDeviceState.additionalUser()
        try {
            installExistingPackageAsUser(context.packageName, secondaryUser)
            val secondaryContext = context.createContextAsUser(secondaryUser.userHandle(), 0)
            val secondaryManager = secondaryContext.getSystemService(AppFunctionManager::class.java)
            assumeNotNull(secondaryManager)

            val latch = CountDownLatch(1)
            var error: Exception? = null
            secondaryManager.createSession(
                secondaryContext.mainExecutor,
                object : AppFunctionSessionLifecycleCallback {
                    override fun onSessionCreated(session: AppFunctionSession) {
                        latch.countDown()
                    }

                    override fun onError(e: Exception) {
                        error = e
                        latch.countDown()
                    }

                    override fun onSessionClosed() {}
                },
            )

            latch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
            assertThat(error).isInstanceOf(SecurityException::class.java)
        } finally {
            uninstallPackageAsUser(context.packageName, secondaryUser)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#createSession"])
    @EnsureHasAdditionalUser
    @EnsureHasPermission(
        Manifest.permission.INTERACT_ACROSS_USERS_FULL,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    fun createSession_inDifferentUserWithInteractionPermission_succeed() = doBlocking {
        var currentSession: AppFunctionSession? = null
        val secondaryUser = sDeviceState.additionalUser()
        try {
            installExistingPackageAsUser(context.packageName, secondaryUser)
            val secondaryContext = context.createContextAsUser(secondaryUser.userHandle(), 0)
            val secondaryManager = secondaryContext.getSystemService(AppFunctionManager::class.java)
            assumeNotNull(secondaryManager)

            val latch = CountDownLatch(1)
            secondaryManager.createSession(
                secondaryContext.mainExecutor,
                object : AppFunctionSessionLifecycleCallback {
                    override fun onSessionCreated(session: AppFunctionSession) {
                        currentSession = session
                        latch.countDown()
                    }

                    override fun onError(e: Exception) {
                        latch.countDown()
                    }

                    override fun onSessionClosed() {}
                },
            )

            latch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
            assertThat(currentSession).isNotNull()
        } finally {
            currentSession?.close()
            uninstallPackageAsUser(context.packageName, secondaryUser)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#createSession"])
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun createSession_manualClose_shouldCallSessionClosed() {
        val creationLatch = CountDownLatch(1)
        val closeLatch = CountDownLatch(1)
        var createdSession: AppFunctionSession? = null
        manager.createSession(
            context.mainExecutor,
            object : AppFunctionSessionLifecycleCallback {
                override fun onSessionCreated(session: AppFunctionSession) {
                    createdSession = session
                    creationLatch.countDown()
                }

                override fun onError(e: Exception) {
                    creationLatch.countDown()
                }

                override fun onSessionClosed() {
                    closeLatch.countDown()
                }
            },
        )

        creationLatch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
        assertThat(createdSession).isNotNull()
        createdSession!!.close()

        val closed = closeLatch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
        assertThat(closed).isTrue()
    }

    private fun doBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking(block = block)

    private companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()

        const val SHORT_TIMEOUT_SECOND: Long = 5
    }
}
