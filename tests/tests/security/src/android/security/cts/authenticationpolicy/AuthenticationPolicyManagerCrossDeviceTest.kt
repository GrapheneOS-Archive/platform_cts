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
package android.security.cts.authenticationpolicy

import android.content.pm.Signature

import android.Manifest.permission.INTERACT_ACROSS_USERS
import android.Manifest.permission.MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES
import android.Manifest.permission.TEST_BIOMETRIC
import android.app.Instrumentation
import android.companion.DeviceId
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.Flags.FLAG_AGENT_AUTH_XDEVICE_TOKEN
import android.os.OutcomeReceiver
import android.platform.test.annotations.Presubmit
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.security.authenticationpolicy.AuthenticationPolicyManager
import android.security.authenticationpolicy.CrossDeviceAuthenticatedMessage
import android.security.authenticationpolicy.CrossDeviceAuthenticationException
import android.security.authenticationpolicy.CrossDeviceAuthenticationSourceDeviceInfo
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.utils.Assert.assertThrows
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TIMEOUT_MS = 5000L

/**
 * Tests for AuthenticationPolicyManager's cross device authentication framework.
*/
@RunWith(BedsteadJUnit4::class)
@Presubmit
@SdkSuppress(minSdkVersion = 29)
public class AuthenticationPolicyManagerCrossDeviceTest {
    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val testExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private lateinit var biometricManager: BiometricManager
    private lateinit var authenticationPolicyManager: AuthenticationPolicyManager

    companion object {
        const val TAG = "AuthenticationPolicyManagerCrossDeviceTest"

        private const val TEST_DEVICE_ID = "123"
        private val DIRECT_EXECUTOR = Executor { it.run() }

        @JvmField @ClassRule @Rule val deviceState: DeviceState = DeviceState()
    }

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private fun getTestPackageSignatures(): List<Signature> {
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES
        )
        val signingInfo = packageInfo.signingInfo ?: return listOf()
        return if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners?.toList() ?: listOf()
        } else {
            signingInfo.signingCertificateHistory?.toList() ?: listOf()
        }
    }

    @Before
    fun setUp() {
        biometricManager = context.getSystemService(BiometricManager::class.java)
        assertThat(biometricManager).isNotNull()

        authenticationPolicyManager =
            context.getSystemService(AuthenticationPolicyManager::class.java)
        assertThat(authenticationPolicyManager).isNotNull()
    }

    @After
    fun tearDown() {
        try {
            if (!testExecutor.isShutdown) {
                testExecutor.shutdown()
                if (!testExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                    testExecutor.shutdownNow()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "tearDown() | Exception during executor shutdown: ", e)
        }

        try {
            biometricManager?.setLastAuthenticationTimeForTest(-1)
        } catch (e: Exception) {
            Log.w(TAG, "tearDown() | setLastAuthenticationTimeForTest(): ", e)
        }

        instrumentation.waitForIdleSync()
    }

    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testCreateCrossDeviceAuth_verifiesDeviceState() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())
            val simulatedProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setSignatures(getTestPackageSignatures())
                .setWasCallingPackageInForeground(true)
                .setTimestamp(now)
                .setDevicePc(context.packageManager.hasSystemFeature(PackageManager.FEATURE_PC))
                .setDeviceWatch(true) // Ensure a supported type is tested
                .setDeviceAutomotive(false)
                .setDeviceXrPeripheral(false)
                .setDeviceSecure(true)
                .setDeviceLocked(false)
                .build()

            val createOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<ByteArray>()
            authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                simulatedProps,
                deviceId,
                DIRECT_EXECUTOR,
                createOutcomeReceiver
            )

            val request = createOutcomeReceiver.awaitOutcome()
            assertThat(request).isNotNull()

            val parseOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                request,
                requestingPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val message = parseOutcomeReceiver.awaitOutcome()
            assertThat(message).isNotNull()
            assertThat(message.deviceId).isEqualTo(deviceId)
            assertThat(message.callingPackage.packageName).isEqualTo(requestingPackageName)
            assertThat(message.callingPackage.signatures)
                .containsExactlyElementsIn(getTestPackageSignatures())
            assertThat(message.wasCallingPackageInForeground).isTrue()
            assertThat(message.timestamp.toEpochMilli()).isEqualTo(now.toEpochMilli())
            assertThat(message.isDeviceSecure).isTrue()
            assertThat(message.isDeviceLocked).isFalse()
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testCreateCrossDeviceAuth_withoutPermission_throwsSecurityException() {
        assertThrows(SecurityException::class.java) {
            authenticationPolicyManager.createCrossDeviceAuthenticationRequest(
                DeviceId.Builder()
                    .setCustomId(TEST_DEVICE_ID)
                    .build(),
                "requestingPackageName",
                testExecutor,
                EmptyCrossDeviceOutcomeReceiver<ByteArray>()
            )
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testCreateCrossDeviceAuth_unassociatedDevice_throwsException() {
        val deviceId = DeviceId.Builder()
            .setCustomId("non_existent_device")
            .build()
        val requestingPackageName = "a.package.name"

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES
        ).use {
            val outcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
            authenticationPolicyManager.createCrossDeviceAuthenticationRequest(
                deviceId,
                requestingPackageName,
                testExecutor,
                outcomeReceiver
            )

            val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
                outcomeReceiver.awaitOutcome()
            }
            assertThat(exception.getErrorCode())
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_SERIALIZATION_FAILED)
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_withoutPermission_throwsSecurityException() {
        assertThrows(SecurityException::class.java) {
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                byteArrayOf(1, 2, 3, 4),
                "a.package.name",
                testExecutor,
                EmptyCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            )
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_nonExistentRequest_throwsException() {
        val requestingPackageName = "a.package.name"
        val nonExistentToken = CrossDeviceAuthenticationSourceDeviceInfo.getBytesFromUuid(UUID.randomUUID())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS
        ).use {
            val parseOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                nonExistentToken,
                requestingPackageName,
                testExecutor,
                parseOutcomeReceiver
            )

            val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
                parseOutcomeReceiver.awaitOutcome()
            }
            assertThat(exception.getErrorCode())
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_SERIALIZATION_FAILED)
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testCrossDeviceAuth_mismatchedPackage_throwsException() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val mismatchedPackageName = "another.package"
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setSignatures(getTestPackageSignatures())
                .setWasCallingPackageInForeground(true)
                .setTimestamp(now)
                .setDevicePc(false)
                .setDeviceWatch(true)
                .setDeviceAutomotive(false)
                .setDeviceXrPeripheral(false)
                .setDeviceSecure(true)
                .setDeviceLocked(false)
                .build()

            val createOutcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
            authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                deviceProps,
                deviceId,
                DIRECT_EXECUTOR,
                createOutcomeReceiver
            )

            val request = createOutcomeReceiver.awaitOutcome()
            assertThat(request).isNotNull()

            val parseOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                request,
                mismatchedPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
                parseOutcomeReceiver.awaitOutcome()
            }
            assertThat(exception.getErrorCode())
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_INVALID_PACKAGE)
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_corruptedPayload_throwsException() {
        val requestingPackageName = context.packageName
        val corruptedRequest = byteArrayOf(1, 2, 3, 4) // Corrupted payload

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS
        ).use {
            val parseOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                corruptedRequest,
                requestingPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
                parseOutcomeReceiver.awaitOutcome()
            }
            assertThat(exception.getErrorCode())
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_SERIALIZATION_FAILED)
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createTestCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testCrossDeviceAuth_simulatedWatch_success() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setSignatures(getTestPackageSignatures())
                .setWasCallingPackageInForeground(true)
                .setTimestamp(now)
                .setDevicePc(false)
                .setDeviceWatch(true)
                .setDeviceAutomotive(false)
                .setDeviceXrPeripheral(false)
                .setDeviceSecure(true)
                .setDeviceLocked(false)
                .build()

            val createOutcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
            authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                deviceProps,
                deviceId,
                DIRECT_EXECUTOR,
                createOutcomeReceiver
            )

            val request = createOutcomeReceiver.awaitOutcome()
            assertThat(request).isNotNull()

            val parseOutcomeReceiver = TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                request,
                requestingPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val parsedMessage = parseOutcomeReceiver.awaitOutcome()
            assertThat(parsedMessage).isNotNull()
            assertThat(parsedMessage.deviceId).isEqualTo(deviceId)
            assertThat(parsedMessage.timestamp.toEpochMilli())
                .isEqualTo(now.toEpochMilli())
            assertThat(parsedMessage.callingPackage.packageName)
                .isEqualTo(requestingPackageName)
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createTestCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_simulatedWatch_failure_locked() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setSignatures(getTestPackageSignatures())
                .setWasCallingPackageInForeground(true)
                .setTimestamp(now)
                .setDevicePc(false)
                .setDeviceWatch(true)
                .setDeviceAutomotive(false)
                .setDeviceXrPeripheral(false)
                .setDeviceSecure(true)
                .setDeviceLocked(true)
                .build()

            val createOutcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
            authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                deviceProps,
                deviceId,
                DIRECT_EXECUTOR,
                createOutcomeReceiver
            )

            val request = createOutcomeReceiver.awaitOutcome()
            assertThat(request).isNotNull()

            val parseOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                request,
                requestingPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
                parseOutcomeReceiver.awaitOutcome()
            }
            assertThat(exception.getErrorCode())
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_UNAUTHORIZED)
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createTestCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_expiredTimestamp_throwsException() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        // 6 minutes ago (Message validity is 5 minutes)
        val expiredTime = Instant.ofEpochMilli(
            SystemClock.elapsedRealtime() - TimeUnit.MINUTES.toMillis(6)
        )

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setSignatures(getTestPackageSignatures())
                .setWasCallingPackageInForeground(true)
                .setTimestamp(expiredTime)
                .setDevicePc(false)
                .setDeviceWatch(true)
                .setDeviceAutomotive(false)
                .setDeviceXrPeripheral(false)
                .setDeviceSecure(true)
                .setDeviceLocked(false)
                .build()

            val createOutcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
            authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                deviceProps,
                deviceId,
                DIRECT_EXECUTOR,
                createOutcomeReceiver
            )

            val request = createOutcomeReceiver.awaitOutcome()
            assertThat(request).isNotNull()

            val parseOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                request,
                requestingPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
                parseOutcomeReceiver.awaitOutcome()
            }
            assertThat(exception.getErrorCode())
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_SERIALIZATION_FAILED)
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createTestCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_notInForeground_throwsException() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setSignatures(getTestPackageSignatures())
                .setWasCallingPackageInForeground(false) // Not in foreground
                .setTimestamp(now)
                .setDevicePc(false)
                .setDeviceWatch(true)
                .setDeviceAutomotive(false)
                .setDeviceXrPeripheral(false)
                .setDeviceSecure(true)
                .setDeviceLocked(false)
                .build()

            val createOutcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
            authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                deviceProps,
                deviceId,
                DIRECT_EXECUTOR,
                createOutcomeReceiver
            )

            val request = createOutcomeReceiver.awaitOutcome()
            assertThat(request).isNotNull()

            val parseOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                request,
                requestingPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
                parseOutcomeReceiver.awaitOutcome()
            }
            assertThat(exception.getErrorCode())
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_NOT_IN_FOREGROUND)
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createTestCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_simulatedPc_success() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setSignatures(getTestPackageSignatures())
                .setWasCallingPackageInForeground(true)
                .setTimestamp(now)
                .setDevicePc(true)
                .setDeviceWatch(false)
                .setDeviceAutomotive(false)
                .setDeviceXrPeripheral(false)
                .setDeviceSecure(true)
                .setDeviceLocked(false)
                .build()

            val createOutcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
            authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                deviceProps,
                deviceId,
                DIRECT_EXECUTOR,
                createOutcomeReceiver
            )

            val request = createOutcomeReceiver.awaitOutcome()
            assertThat(request).isNotNull()

            val parseOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                request,
                requestingPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val parsedMessage = parseOutcomeReceiver.awaitOutcome()
            assertThat(parsedMessage).isNotNull()
            assertThat(parsedMessage.deviceId).isEqualTo(deviceId)
            assertThat(parsedMessage.timestamp.toEpochMilli())
                .isEqualTo(now.toEpochMilli())
            assertThat(parsedMessage.callingPackage.packageName)
                .isEqualTo(requestingPackageName)
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createTestCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_simulatedPc_failure_locked() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setSignatures(getTestPackageSignatures())
                .setWasCallingPackageInForeground(true)
                .setTimestamp(now)
                .setDevicePc(true)
                .setDeviceWatch(false)
                .setDeviceAutomotive(false)
                .setDeviceXrPeripheral(false)
                .setDeviceSecure(true)
                .setDeviceLocked(true)
                .build()

            val createOutcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
            authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                deviceProps,
                deviceId,
                DIRECT_EXECUTOR,
                createOutcomeReceiver
            )

            val request = createOutcomeReceiver.awaitOutcome()
            assertThat(request).isNotNull()

            val parseOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                request,
                requestingPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
                parseOutcomeReceiver.awaitOutcome()
            }
            assertThat(exception.getErrorCode())
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_UNAUTHORIZED)
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createTestCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_simulatedAuto_success_phoneUnlockedRecently() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            try {
                biometricManager.setLastAuthenticationTimeForTest(
                    SystemClock.elapsedRealtime()
                )

                val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                    .setPackageName(requestingPackageName)
                    .setSignatures(getTestPackageSignatures())
                    .setWasCallingPackageInForeground(true)
                    .setTimestamp(now)
                    .setDevicePc(false)
                    .setDeviceWatch(false)
                    .setDeviceAutomotive(true)
                    .setDeviceXrPeripheral(false)
                    .setDeviceSecure(true)
                    .setDeviceLocked(false)
                    .build()

                val createOutcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
                authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                    deviceProps,
                    deviceId,
                    DIRECT_EXECUTOR,
                    createOutcomeReceiver
                )

                val request = createOutcomeReceiver.awaitOutcome()
                assertThat(request).isNotNull()

                val parseOutcomeReceiver =
                    TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
                authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                    request,
                    requestingPackageName,
                    DIRECT_EXECUTOR,
                    parseOutcomeReceiver
                )

                val parsedMessage = parseOutcomeReceiver.awaitOutcome()
                assertThat(parsedMessage).isNotNull()
                assertThat(parsedMessage.deviceId).isEqualTo(deviceId)
                assertThat(parsedMessage.timestamp.toEpochMilli())
                    .isEqualTo(now.toEpochMilli())
                assertThat(parsedMessage.callingPackage.packageName)
                    .isEqualTo(requestingPackageName)
            } finally {
                biometricManager.setLastAuthenticationTimeForTest(-1)
            }
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createTestCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_simulatedAuto_failure_phoneLocked() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            try {
                biometricManager.setLastAuthenticationTimeForTest(0)

                val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                    .setPackageName(requestingPackageName)
                    .setSignatures(getTestPackageSignatures())
                    .setWasCallingPackageInForeground(true)
                    .setTimestamp(now)
                    .setDevicePc(false)
                    .setDeviceWatch(false)
                    .setDeviceAutomotive(true)
                    .setDeviceXrPeripheral(false)
                    .setDeviceSecure(true)
                    .setDeviceLocked(true)
                    .build()

                val createOutcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
                authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                    deviceProps,
                    deviceId,
                    DIRECT_EXECUTOR,
                    createOutcomeReceiver
                )

                val request = createOutcomeReceiver.awaitOutcome()
                assertThat(request).isNotNull()

                val parseOutcomeReceiver =
                    TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
                authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                    request,
                    requestingPackageName,
                    DIRECT_EXECUTOR,
                    parseOutcomeReceiver
                )

                val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
                    parseOutcomeReceiver.awaitOutcome()
                }
                assertThat(exception.getErrorCode())
                    .isEqualTo(CrossDeviceAuthenticationException.ERROR_UNAUTHORIZED)
            } finally {
                biometricManager.setLastAuthenticationTimeForTest(-1)
            }
        }
    }

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createTestCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testParseCrossDeviceAuth_simulatedUnsupportedDevice_failure() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setSignatures(getTestPackageSignatures())
                .setWasCallingPackageInForeground(true)
                .setTimestamp(now)
                .setDevicePc(false)
                .setDeviceWatch(false)
                .setDeviceAutomotive(false)
                .setDeviceXrPeripheral(false)
                .setDeviceSecure(true)
                .setDeviceLocked(false)
                .build()

            val createOutcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
            authenticationPolicyManager.createTestCrossDeviceAuthenticationRequest(
                deviceProps,
                deviceId,
                DIRECT_EXECUTOR,
                createOutcomeReceiver
            )

            val request = createOutcomeReceiver.awaitOutcome()
            assertThat(request).isNotNull()

            val parseOutcomeReceiver =
                TestCrossDeviceOutcomeReceiver<CrossDeviceAuthenticatedMessage>()
            authenticationPolicyManager.parseCrossDeviceAuthenticationRequest(
                request,
                requestingPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
                parseOutcomeReceiver.awaitOutcome()
            }
            assertThat(exception.getErrorCode())
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_UNAUTHORIZED)
        }
    }

}

private class TestCrossDeviceOutcomeReceiver<T>
    : OutcomeReceiver<T, CrossDeviceAuthenticationException> {
    private val latch = CountDownLatch(1)
    private val resultRef = AtomicReference<T>()
    private val errorRef = AtomicReference<CrossDeviceAuthenticationException>()

    override fun onResult(result: T) {
        resultRef.set(result)
        latch.countDown()
    }

    override fun onError(error: CrossDeviceAuthenticationException) {
        errorRef.set(error)
        latch.countDown()
    }

    fun awaitOutcome(timeoutMillis: Long = TIMEOUT_MS): T {
        val result = latch.await(timeoutMillis, TimeUnit.MILLISECONDS)
        if (result) {
            return resultRef.get() ?: throw errorRef.get() ?: throw IllegalStateException("No result or error received")
        }
        throw IllegalStateException("OutcomeReceiver timed out waiting for result")
    }
}

private class EmptyCrossDeviceOutcomeReceiver<T> : OutcomeReceiver<T, CrossDeviceAuthenticationException> {
    override fun onResult(result: T) {}
    override fun onError(error: CrossDeviceAuthenticationException) {}
}
