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
import android.companion.CompanionDeviceManager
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
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// TODO(b/556845339): Improve wait time in the next release by adding a deadline parameter to
// the API or using a new CDM API that isn't yet available, rather than waiting for the full retry
// timeout.
private const val TIMEOUT_MS = 15000L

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

        // A valid certificate used to simulate a different signature for rotation/mismatch tests.
        // Derived from the endpoint certificate in:
        // frameworks/base/services/tests/servicestests/src/com/android/server/locksettings/recoverablekeystore/TestData.java
        private val OTHER_VALID_SIGNATURE = Signature(
            android.util.Base64.decode(
                "MIIDOzCCASOgAwIBAgIRAOTj/iNQb6/Qit7zAW9ncL0wDQYJKoZIhvcNAQELBQAwOTE3MDUGA1UEAxMuR29vZ2xlIENsb3VkIEtleSBWYXVsdCBTZXJ2aWNlIEludGVybWVkaWF0ZSBDQTAeFw0xODA1MDcyMjE4MTFaFw0yMzA1MDgyMjE4MTFaMDIxMDAuBgNVBAMTJ0dvb2dsZSBDbG91ZCBLZXkgVmF1bHQgU2VydmljZSBFbmRwb2ludDBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABI4MEUp5IHwATNfpBuJYIUX6JMsHZt798YO0JlWYy6nVVa1lxf9c+xxONJh+T5aio370RlIEuiq5R7vCHt0VGsCjEDAOMAwGA1UdEwEB/wQCMAAwDQYJKoZIhvcNAQELBQADggIBAGf6QU58lU+gGzy8hnp0suR/ixC++CExtf39pDHkdfU/e3ui4ROR+pjQ5F7okDFWeKSCNcJZ7tyXMJ9g7/I0qVY8Bj/gRnlVokdl/wD5PiL9GIzqWfnHNe3T+xrAAAgOD0bEmjgwNYmekfUIYQczd04d7ZMGnmAkpVH/0O2mf9q5x9fMlbKuAygUqQ/gmnlgxKfl9DSRWi4oMBOqlKlCRP1XAh3anu92+M/EhsFbyc07CWZY0SByX5M/cHVMLhUXjZHvcYLyOmJWJmXznidgyNeIR6t9yDB55iCt7WSn3qMY+9vA9ELzt8jYpBNaKc0GbWQkRzYWegkf4kMis98eQ3SnAKbRz6669nmuAdxKs9/LK6BlFOFw1xvsTRQ96dBaoiX2XGhou+Im0Td/AMs0Aigz2N+Ujq/yW//35GZQfdGGIYtFbkcltStygjIJyAM1pBhyBBkJhOhRpO4fXh98aq8H5J7R9i5A9WpnDstAxPxcNCDWn0O/WxhPvVZkFTpiNXh9dnlJ/kZe+j+z5ZMaxW435drLPx2AQKjXA9GgGrFPltTUyGycmEGtuxLvSnm/zPlmk5FUk7x2wEr0+bZ3cx0JHHgAtgXpe0jkDi8Bw8O3X7mUOjxVhYU6auiYJezW9LGmweaKwYvS04UCWOReolUVexob9LI/VX1JrrwD3s7k",
                android.util.Base64.NO_WRAP
            )
        )

        private val TRUSTED_SIGNATURE_FOR_TEST = Signature(byteArrayOf(1, 2, 3, 4, 5))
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
        assumeTrue("Device must support CompanionDeviceManager",
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP))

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
                .setCurrentSignatures(getTestPackageSignatures())
                .setCallingPackageInForeground(true)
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
            assertThat(message.sourceDeviceId).isEqualTo(deviceId)
            assertThat(message.callingPackage.packageName).isEqualTo(requestingPackageName)
            assertThat(message.isCallingPackageInForeground).isTrue()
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
    fun testCreateCrossDeviceAuth_unassociatedDevice_throwsException() {
        val associationToken = UUID.randomUUID()

        val outcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()
        authenticationPolicyManager.createCrossDeviceAuthenticationRequest(
            associationToken,
            testExecutor,
            outcomeReceiver
        )

        val exception = assertThrows(CrossDeviceAuthenticationException::class.java) {
            outcomeReceiver.awaitOutcome()
        }
        assertThat(exception.getErrorCode())
            .isEqualTo(CrossDeviceAuthenticationException.ERROR_SERIALIZATION_FAILED)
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
                .setCurrentSignatures(getTestPackageSignatures())
                .setCallingPackageInForeground(true)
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
                        "#createTestCrossDeviceAuthenticationRequest"),
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#parseCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testCrossDeviceAuth_mismatchedPackageWithAlias_success() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = "another.package"
        val installedPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setCallingPackageAliases(listOf(installedPackageName))
                .setCurrentSignatures(getTestPackageSignatures())
                .setCallingPackageInForeground(true)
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
                installedPackageName,
                DIRECT_EXECUTOR,
                parseOutcomeReceiver
            )

            val message = parseOutcomeReceiver.awaitOutcome()
            assertThat(message).isNotNull()
            assertThat(message.callingPackage.packageName).isEqualTo(requestingPackageName)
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
                .setCurrentSignatures(getTestPackageSignatures())
                .setCallingPackageInForeground(true)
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
            assertThat(parsedMessage.sourceDeviceId).isEqualTo(deviceId)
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
                .setCurrentSignatures(getTestPackageSignatures())
                .setCallingPackageInForeground(true)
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
                .setCurrentSignatures(getTestPackageSignatures())
                .setCallingPackageInForeground(true)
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
                .setCurrentSignatures(getTestPackageSignatures())
                .setCallingPackageInForeground(false) // Not in foreground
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
                .setCurrentSignatures(getTestPackageSignatures())
                .setCallingPackageInForeground(true)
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
            assertThat(parsedMessage.sourceDeviceId).isEqualTo(deviceId)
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
                .setCurrentSignatures(getTestPackageSignatures())
                .setCallingPackageInForeground(true)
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
                    .setCurrentSignatures(getTestPackageSignatures())
                    .setCallingPackageInForeground(true)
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
                assertThat(parsedMessage.sourceDeviceId).isEqualTo(deviceId)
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
    fun testParseCrossDeviceAuth_simulatedAuto_phoneUnlockedAtConnection_stillValidAfterTimeout() {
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
                // Phone is unlocked at connection time
                biometricManager.setLastAuthenticationTimeForTest(
                    SystemClock.elapsedRealtime()
                )

                val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                    .setPackageName(requestingPackageName)
                    .setCurrentSignatures(getTestPackageSignatures())
                    .setCallingPackageInForeground(true)
                    .setTimestamp(now)
                    .setDevicePc(false)
                    .setDeviceWatch(false)
                    .setDeviceAutomotive(true)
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

                // Simulate phone strong auth timeout by setting last auth time to 2 hours ago
                biometricManager.setLastAuthenticationTimeForTest(
                    SystemClock.elapsedRealtime() - TimeUnit.HOURS.toMillis(2)
                )

                // Parse request should succeed because trust was established at connection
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
                assertThat(parsedMessage.sourceDeviceId).isEqualTo(deviceId)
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
                    .setCurrentSignatures(getTestPackageSignatures())
                    .setCallingPackageInForeground(true)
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
                .setCurrentSignatures(getTestPackageSignatures())
                .setCallingPackageInForeground(true)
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

    @Suppress("UNCHECKED_CAST")
    private fun <T> nullValue(): T = null as T

    @ApiTest(
        apis =
            [
                ("android.security.authenticationpolicy.AuthenticationPolicyManager" +
                        "#createCrossDeviceAuthenticationRequest"),
            ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testCreateCrossDeviceAuth_nullParameters_throwsNullPointerException() {
        val outcomeReceiver = TestCrossDeviceOutcomeReceiver<ByteArray>()

        assertThrows(NullPointerException::class.java) {
            authenticationPolicyManager.createCrossDeviceAuthenticationRequest(
                nullValue(),
                DIRECT_EXECUTOR,
                outcomeReceiver
            )
        }

        assertThrows(NullPointerException::class.java) {
            authenticationPolicyManager.createCrossDeviceAuthenticationRequest(
                UUID.randomUUID(),
                nullValue(),
                outcomeReceiver
            )
        }

        assertThrows(NullPointerException::class.java) {
            authenticationPolicyManager.createCrossDeviceAuthenticationRequest(
                UUID.randomUUID(),
                DIRECT_EXECUTOR,
                nullValue()
            )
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
    fun testCrossDeviceAuth_remoteRotatedKey_success() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())
        val localSigs = getTestPackageSignatures()
        assumeTrue("Local package must have at least one signature", localSigs.isNotEmpty())
        val localSig = localSigs[0]

        // Remote has rotated key: current is OTHER_VALID_SIGNATURE, past has localSig and OTHER_VALID_SIGNATURE
        val remoteSig = OTHER_VALID_SIGNATURE

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setCurrentSignatures(listOf(remoteSig))
                .setPastSignatures(listOf(localSig, remoteSig))
                .setSignatureSchemeVersion(3) // V3 (rotation)
                .setCallingPackageInForeground(true)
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

            val message = parseOutcomeReceiver.awaitOutcome()
            assertThat(message).isNotNull()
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
    fun testCrossDeviceAuth_remoteRotatedKeyMismatch_failure() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        // Remote has rotated key from different lineage: current is OTHER_VALID_SIGNATURE, past has dummy and OTHER_VALID_SIGNATURE
        val remoteSig1 = Signature(byteArrayOf(8, 8, 8))
        val remoteSig2 = OTHER_VALID_SIGNATURE

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setCurrentSignatures(listOf(remoteSig2))
                .setPastSignatures(listOf(remoteSig1, remoteSig2))
                .setSignatureSchemeVersion(3) // V3 (rotation)
                .setCallingPackageInForeground(true)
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
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_INVALID_PACKAGE)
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
    fun testCrossDeviceAuth_remoteMultipleSignersMismatch_failure() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())
        val localSigs = getTestPackageSignatures()
        assumeTrue("Local package must have at least one signature", localSigs.isNotEmpty())
        val localSig = localSigs[0]

        // Remote has multiple signers: [localSig, OTHER_VALID_SIGNATURE]
        val remoteSig = OTHER_VALID_SIGNATURE

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setCurrentSignatures(listOf(localSig, remoteSig))
                .setSignatureSchemeVersion(2) // V2 (multiple signers support)
                .setCallingPackageInForeground(true)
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
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_INVALID_PACKAGE)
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
    fun testCrossDeviceAuth_remoteTrustedSigner_success() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        // Remote has TRUSTED_SIGNATURE_FOR_TEST, which is trusted in the manifest
        val remoteSig = TRUSTED_SIGNATURE_FOR_TEST

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setCurrentSignatures(listOf(remoteSig))
                .setCallingPackageInForeground(true)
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

            val message = parseOutcomeReceiver.awaitOutcome()
            assertThat(message).isNotNull()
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
    fun testCrossDeviceAuth_remoteUntrustedSigner_failure() {
        val deviceId = DeviceId.Builder()
            .setCustomId(TEST_DEVICE_ID)
            .build()
        val requestingPackageName = context.packageName
        val now = Instant.ofEpochMilli(SystemClock.elapsedRealtime())

        // Remote has an untrusted signature
        val untrustedSig = Signature(byteArrayOf(9, 9, 9))

        TestApis.permissions().withPermission(
            MANAGE_CROSS_DEVICE_AUTHENTICATED_MESSAGES,
            INTERACT_ACROSS_USERS,
            TEST_BIOMETRIC
        ).use {
            val deviceProps = CrossDeviceAuthenticationSourceDeviceInfo.Builder(UUID.randomUUID())
                .setPackageName(requestingPackageName)
                .setCurrentSignatures(listOf(untrustedSig))
                .setCallingPackageInForeground(true)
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
                .isEqualTo(CrossDeviceAuthenticationException.ERROR_INVALID_PACKAGE)
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_AGENT_AUTH_XDEVICE_TOKEN)
    fun testCrossDeviceAuthenticationException_constructors() {
        val exceptionWithCodeOnly =
            CrossDeviceAuthenticationException(CrossDeviceAuthenticationException.ERROR_UNAUTHORIZED)
        assertThat(exceptionWithCodeOnly.errorCode)
            .isEqualTo(CrossDeviceAuthenticationException.ERROR_UNAUTHORIZED)
        assertThat(exceptionWithCodeOnly.message).isNotNull()

        val exceptionWithMessage =
            CrossDeviceAuthenticationException(
                CrossDeviceAuthenticationException.ERROR_INVALID_PACKAGE,
                "Invalid package"
            )
        assertThat(exceptionWithMessage.errorCode)
            .isEqualTo(CrossDeviceAuthenticationException.ERROR_INVALID_PACKAGE)
        assertThat(exceptionWithMessage.message).isEqualTo("Invalid package")

        val cause = IllegalArgumentException("cause")
        val exceptionWithCause =
            CrossDeviceAuthenticationException(
                CrossDeviceAuthenticationException.ERROR_DECRYPTION_FAILED,
                "Decryption failed",
                cause
            )
        assertThat(exceptionWithCause.errorCode)
            .isEqualTo(CrossDeviceAuthenticationException.ERROR_DECRYPTION_FAILED)
        assertThat(exceptionWithCause.message).isEqualTo("Decryption failed")
        assertThat(exceptionWithCause.cause).isEqualTo(cause)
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
