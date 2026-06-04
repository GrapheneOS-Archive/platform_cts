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

import android.content.IntentSender
import android.os.UserHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.extensions.computercontrol.AutomatedPackageListener
import com.android.extensions.computercontrol.ComputerControlExtensions
import com.android.extensions.computercontrol.ComputerControlSession
import com.google.common.truth.Truth.assertThat
import com.google.common.util.concurrent.MoreExecutors.directExecutor
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Captor
import org.mockito.Mock
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.timeout
import org.mockito.Mockito.verify
import org.mockito.MockitoAnnotations

/**
 * CTS tests for [AutomatedPackageListener].
 */
@RunWith(AndroidJUnit4::class)
class ComputerControlAutomatedPackageListenerTest {

    @get:Rule
    val computerControlRule = ComputerControlRule()

    private val context = getInstrumentation().context
    private val extension =
        ComputerControlExtensions.getInstance(context, ComputerControlExtensions.getVersion())!!
    private val executor = directExecutor()

    @Mock
    private lateinit var listener: AutomatedPackageListener

    @Captor
    private lateinit var automatingPackageCaptor: ArgumentCaptor<String>

    @Captor
    private lateinit var automatedPackagesCaptor: ArgumentCaptor<List<String>>

    @Captor
    private lateinit var userCaptor: ArgumentCaptor<UserHandle>

    private lateinit var openMocks: AutoCloseable

    @Before
    fun setUp() {
        openMocks = MockitoAnnotations.openMocks(this)
        extension.registerAutomatedPackageListener(context, executor, listener)
    }

    @After
    fun tearDown() {
        extension.unregisterAutomatedPackageListener(context, listener)
        openMocks.close()
    }

    @Test
    fun sessionCreation_notifiesListener() {
        val params = computerControlRule.createParamsBuilder(context)
            .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
            .build()

        computerControlRule.requestSession(params, extension) {
            verify(listener, timeout(TIMEOUT_MILLIS)).onAutomatedPackagesChanged(
                automatingPackageCaptor.capture(),
                automatedPackagesCaptor.capture(),
                userCaptor.capture()
            )
            assertThat(automatingPackageCaptor.value).isEqualTo(context.packageName)
            assertThat(automatedPackagesCaptor.value).containsExactly(TEST_APP_PACKAGE_NAME)
            assertThat(userCaptor.value).isEqualTo(UserHandle.of(context.userId))
        }
    }

    @Test
    fun targetPackageAddition_notifiesListener() {
        val params = computerControlRule.createParamsBuilder(context)
            .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
            .build()

        computerControlRule.requestSession(params, extension) { session ->
            // Wait for initial change
            verify(listener, timeout(TIMEOUT_MILLIS)).onAutomatedPackagesChanged(
                automatingPackageCaptor.capture(),
                automatedPackagesCaptor.capture(),
                userCaptor.capture()
            )
            clearInvocations(listener)

            val future = CompletableFuture<Void>()
            session.addPackagesForAutomation(
                listOf(TEST_APP_2_PACKAGE_NAME),
                executor,
                object : ComputerControlSession.TargetPackagesAdditionCallback {
                    override fun onTargetPackagesAdditionPending(intentSender: IntentSender) {
                        future.completeExceptionally(
                            AssertionError(
                                "Expected onTargetPackagesAdditionSuccess but got " +
                                        "onTargetPackagesAdditionPending"
                            )
                        )
                    }

                    override fun onTargetPackagesAdditionSuccess() {
                        future.complete(null)
                    }

                    override fun onTargetPackagesAdditionFailure(errorCode: Int) {
                        future.completeExceptionally(
                            AssertionError("Target packages addition failed: $errorCode")
                        )
                    }
                }
            )
            future.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)

            verify(listener, timeout(TIMEOUT_MILLIS)).onAutomatedPackagesChanged(
                automatingPackageCaptor.capture(),
                automatedPackagesCaptor.capture(),
                userCaptor.capture()
            )
            assertThat(automatingPackageCaptor.value).isEqualTo(context.packageName)
            assertThat(automatedPackagesCaptor.value)
                .containsExactly(TEST_APP_PACKAGE_NAME, TEST_APP_2_PACKAGE_NAME)
            assertThat(userCaptor.value).isEqualTo(UserHandle.of(context.userId))
        }
    }

    @Test
    fun sessionClose_notifiesListener() {
        val params = computerControlRule.createParamsBuilder(context)
            .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
            .build()

        computerControlRule.requestSession(params, extension) {
            // Wait for initial change
            verify(listener, timeout(TIMEOUT_MILLIS)).onAutomatedPackagesChanged(
                automatingPackageCaptor.capture(),
                automatedPackagesCaptor.capture(),
                userCaptor.capture()
            )
            clearInvocations(listener)
        }

        // After session is closed, we should get an empty list
        verify(listener, timeout(TIMEOUT_MILLIS)).onAutomatedPackagesChanged(
            automatingPackageCaptor.capture(),
            automatedPackagesCaptor.capture(),
            userCaptor.capture()
        )
        assertThat(automatingPackageCaptor.value).isEqualTo(context.packageName)
        assertThat(automatedPackagesCaptor.value).isEmpty()
    }

    companion object {
        private const val TEST_APP_PACKAGE_NAME = "android.computercontrol.testapp"
        private const val TEST_APP_2_PACKAGE_NAME = "android.computercontrol.testapp2"
        private const val TIMEOUT_MILLIS = 2000L
    }
}
