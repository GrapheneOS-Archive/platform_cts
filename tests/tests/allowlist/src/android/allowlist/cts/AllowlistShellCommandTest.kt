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
package android.allowlist.cts

import android.allowlist.cts.AllowlistTestUtils.LATCH_TIMEOUT_MS
import android.allowlist.cts.AllowlistTestUtils.TEST_PROVIDER_PACKAGE
import android.allowlist.cts.AllowlistTestUtils.setTestProviderResponse
import android.annotation.SuppressLint
import android.content.pm.SignedPackage
import android.content.pm.SignedPackageWithMetadata
import android.os.Bundle
import android.os.Process
import android.os.allowlist.AllowlistManager
import android.os.allowlist.AllowlistRequest
import android.os.allowlist.AllowlistResponse
import android.os.allowlist.SignedPackageMultiMap
import android.os.allowlist.SignedPackageWithMetadataMultiMap
import android.permission.flags.Flags
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.SystemUtil.runShellCommand
import com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity
import com.google.common.truth.Truth.assertThat
import java.util.HexFormat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_TEST_PROVIDER_ENABLED)
@AppModeFull(reason = "AllowlistManager cannot be accessed by instant apps")
@SuppressLint("MissingPermission")
class AllowlistShellCommandTest {
    private val testPackage1 = SignedPackage("test.package1", byteArrayOf(0x1))
    private val testPackage2 = SignedPackage("test.package2", byteArrayOf(0x2))
    private val testTarget1 = "test.target1"
    private val testTarget2 = "test.target2"
    private val hexFormat = HexFormat.of()
    private val certHistory = listOf(byteArrayOf(0x1), byteArrayOf(0x2))

    private val context = InstrumentationRegistry.getInstrumentation().context
    private val allowlistManager = context.getSystemService(AllowlistManager::class.java)!!

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Before
    fun setUp() {
        runWithShellPermissionIdentity({
            allowlistManager.setTestAllowlistProvider(TEST_PROVIDER_PACKAGE)

            // Force the system to bind to the test provider service before tests run so that
            // the test provider service can start and receive broadcasts of setting allowlist
            // query response.
            val dummyRequest = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, Bundle())
            allowlistManager.queryAllowlist(dummyRequest, context.mainExecutor) {}
            Thread.sleep(2000)

            runShellCommand(
                "cmd allowlist clear-shell-allowlist ${AllowlistManager.ALLOWLIST_ID_TEST}"
            )
            setTestProviderResponse(context, null)
        })
    }

    @After
    fun tearDown() {
        runWithShellPermissionIdentity({
            runShellCommand(
                "cmd allowlist clear-shell-allowlist ${AllowlistManager.ALLOWLIST_ID_TEST}"
            )
            setTestProviderResponse(context, null)

            allowlistManager.setTestAllowlistProvider(null)
        })
    }

    @Test
    fun testAddPackage_emptyFilter_returnsAllPackages() {
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()},${testPackage2.toShellString()}"
        )

        val request = createRequest(arrayListOf())
        val allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).contains(testPackage1)
        assertThat(allowedPackages).contains(testPackage2)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackage_withCertHistory_returnsPackageWithCertHistory() {
        val testPackageCertHistory = SignedPackage.createWithCertificateDigestHistory(
            "test.package.certhistory",
            certHistory
        )
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackageCertHistory.toShellStringWithCertHistory()
        )

        val request = createRequest(arrayListOf())
        val allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).contains(testPackageCertHistory)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackage_withCertHistory_nonEmptyFilter_returnsFilteredPackages() {
        val testPackageCertHistory = SignedPackage.createWithCertificateDigestHistory(
            "test.package.certhistory",
            certHistory
        )
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                "${testPackage1.toShellString()}," +
                testPackageCertHistory.toShellStringWithCertHistory()
        )

        val request = createRequest(arrayListOf(testPackageCertHistory))
        val allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).containsExactly(testPackageCertHistory)
    }

    @Test
    fun testAddPackage_nullFilter_returnsAllPackages() {
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()},${testPackage2.toShellString()}"
        )

        val request = createRequest(null)
        val allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).contains(testPackage1)
        assertThat(allowedPackages).contains(testPackage2)
    }

    @Test
    fun testAddPackage_nonEmptyFilter_returnsFilteredPackages() {
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()},${testPackage2.toShellString()}"
        )

        val request = createRequest(arrayListOf(testPackage1))
        val allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).containsExactly(testPackage1)
    }

    @Test
    fun testAddPackage_addWildcard_returnsWildcardPackage() {
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} *"
        )

        val request = createRequest(arrayListOf(testPackage1, testPackage2))
        val allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).contains(SignedPackage("*", null))
    }

    @Test
    fun testAddPackageMultiMap_emptyFilter_returnsAll() {
        runShellCommand(
            "cmd allowlist add-package-multimap " +
                    "${AllowlistManager.ALLOWLIST_ID_TEST} ${testPackage1.toShellString()} " +
                    "$testTarget1,$testTarget2"
        )

        val request = createRequest(arrayListOf(), arrayListOf())
        val allowedMap = queryAllowlistPackageTargets(request)
        assertThat(allowedMap).containsKey(testPackage1)
        assertThat(allowedMap[testPackage1]?.map { it.packageName }).containsExactly(
            testTarget1,
            testTarget2
        )
    }

    @Test
    fun testAddPackageMultiMap_nullFilter_returnsAll() {
        runShellCommand(
            "cmd allowlist add-package-multimap " +
                    "${AllowlistManager.ALLOWLIST_ID_TEST} ${testPackage1.toShellString()} " +
                    "$testTarget1,$testTarget2"
        )

        val request = createRequest(null, null)
        val allowedMap = queryAllowlistPackageTargets(request)
        assertThat(allowedMap).containsKey(testPackage1)
        assertThat(allowedMap[testPackage1]?.map { it.packageName }).containsExactly(
            testTarget1,
            testTarget2
        )
    }

    @Test
    fun testAddPackageMultiMap_filterPackage_returnsFilteredPackagesAndTargets() {
        runShellCommand(
            "cmd allowlist add-package-multimap " +
                    "${AllowlistManager.ALLOWLIST_ID_TEST} ${testPackage1.toShellString()} " +
                    "$testTarget1,$testTarget2"
        )
        runShellCommand(
            "cmd allowlist add-package-multimap " +
                    "${AllowlistManager.ALLOWLIST_ID_TEST} ${testPackage2.toShellString()} " +
                    testTarget1
        )

        val signedTestTarget2 = SignedPackage(testTarget2, null)
        val request = createRequest(arrayListOf(testPackage1), arrayListOf(signedTestTarget2))
        val allowedMap = queryAllowlistPackageTargets(request)
        assertThat(allowedMap).containsKey(testPackage1)
        assertThat(allowedMap[testPackage1]?.map { it.packageName }).containsExactly(testTarget2)
    }

    @Test
    fun testAddPackageMultiMap_addWildcardForPackage_returnsWildcardPackage() {
        runShellCommand(
            "cmd allowlist add-package-multimap " +
                    "${AllowlistManager.ALLOWLIST_ID_TEST} * $testTarget1,$testTarget2"
        )

        val signedTestTarget2 = SignedPackage(testTarget2, null)
        val request = createRequest(arrayListOf(testPackage1), arrayListOf(signedTestTarget2))
        val allowedMap = queryAllowlistPackageTargets(request)
        val wildCardPackage = SignedPackage("*", null)
        assertThat(allowedMap).containsKey(wildCardPackage)
        assertThat(allowedMap[wildCardPackage]?.map { it.packageName }).containsExactly(testTarget2)
    }

    @Test
    fun testAddPackageMultiMap_addWildcardForTargets_returnsWildcardTargets() {
        runShellCommand(
            "cmd allowlist add-package-multimap " +
                    "${AllowlistManager.ALLOWLIST_ID_TEST} ${testPackage2.toShellString()} *"
        )

        val signedTestTarget1 = SignedPackage(testTarget1, null)
        val request = createRequest(arrayListOf(testPackage2), arrayListOf(signedTestTarget1))
        val allowedMap = queryAllowlistPackageTargets(request)
        assertThat(allowedMap).containsKey(testPackage2)
        assertThat(allowedMap[testPackage2]).contains(SignedPackage("*", null))
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackageMultiMap_withCertHistoryForPackage_returnsCorrectMultiMap() {
        val testPackageCertHistory = SignedPackage.createWithCertificateDigestHistory(
            "test.package.certhistory",
            certHistory
        )
        val signedTestTarget1 = SignedPackage(testTarget1, null)
        runShellCommand(
            "cmd allowlist add-package-multimap " +
                    "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackageCertHistory.toShellStringWithCertHistory()} " +
                    testTarget1
        )

        val request = createRequest(arrayListOf(), arrayListOf())
        val allowedMap = queryAllowlistPackageTargets(request)
        assertThat(allowedMap).containsKey(testPackageCertHistory)
        assertThat(allowedMap[testPackageCertHistory]).containsExactly(signedTestTarget1)
    }

    @Test
    fun testRemovePackage_removedFromShellPackageAllowlist() {
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()},${testPackage2.toShellString()}"
        )

        val request = createRequest(arrayListOf())
        var allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).containsExactly(testPackage1, testPackage2)

        runShellCommand(
            "cmd allowlist remove-package ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackage1.toShellString()
        )

        allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).containsExactly(testPackage2)
    }

    @Test
    fun testRemovePackage_removedFromShellPackageTargetsAllowlist() {
        runShellCommand(
            "cmd allowlist add-package-multimap " +
                    "${AllowlistManager.ALLOWLIST_ID_TEST} ${testPackage1.toShellString()} " +
                    "$testTarget1,$testTarget2"
        )
        runShellCommand(
            "cmd allowlist add-package-multimap " +
                    "${AllowlistManager.ALLOWLIST_ID_TEST} ${testPackage2.toShellString()} " +
                    testTarget1
        )

        val request = createRequest(arrayListOf(), arrayListOf())
        var allowedMap = queryAllowlistPackageTargets(request)
        assertThat(allowedMap.keys).containsExactly(testPackage1, testPackage2)

        runShellCommand(
            "cmd allowlist remove-package ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackage1.toShellString()
        )
        allowedMap = queryAllowlistPackageTargets(request)
        assertThat(allowedMap.keys).containsExactly(testPackage2)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testRemovePackage_withCertHistory_removedFromAllowlist() {
        val testPackageCertHistory = SignedPackage.createWithCertificateDigestHistory(
            "test.package.certhistory",
            certHistory
        )
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                "${testPackage1.toShellString()}," +
                testPackageCertHistory.toShellStringWithCertHistory()
        )

        val request = createRequest(arrayListOf())
        var allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).containsExactly(testPackage1, testPackageCertHistory)

        runShellCommand(
            "cmd allowlist remove-package ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackageCertHistory.toShellStringWithCertHistory()
        )

        allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).containsExactly(testPackage1)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testClearShellAllowlist_withCertHistory_allowlistCleared() {
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackage1.toShellStringWithCertHistory()
        )
        runShellCommand(
            "cmd allowlist add-package-multimap ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellStringWithCertHistory()} $testTarget1"
        )

        var output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(output)
            .contains("SignedPackage{packageName=test.package1, certificateDigestHistory=[01]}")

        runShellCommand(
            "cmd allowlist clear-shell-allowlist " +
                    AllowlistManager.ALLOWLIST_ID_TEST
        )
        output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(output).contains(
            "No Shell allowlist for ID " +
                    AllowlistManager.ALLOWLIST_ID_TEST
        )
    }

    @Test
    fun testClearShellAllowlist_allowlistCleared() {
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackage1.toShellString()
        )
        runShellCommand(
            "cmd allowlist add-package-multimap ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellString()} $testTarget1"
        )

        var output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(output)
            .contains("SignedPackage{packageName=test.package1, certificateDigestHistory=[01]}")

        runShellCommand(
            "cmd allowlist clear-shell-allowlist " +
                    AllowlistManager.ALLOWLIST_ID_TEST
        )
        output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(output).contains(
            "No Shell allowlist for ID " +
                    AllowlistManager.ALLOWLIST_ID_TEST
        )
    }

    @Test
    fun testListShellAllowlist_withPackageOnly_dumpedShellAllowlist() {
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackage1.toShellString()
        )

        val output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(output)
            .contains("SignedPackage{packageName=test.package1, certificateDigestHistory=[01]}")
    }

    @Test
    fun testListShellAllowlist_withPackageTargets_dumpedShellAllowlist() {
        runShellCommand(
            "cmd allowlist add-package-multimap ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellString()} $testTarget1,$testTarget2"
        )

        val output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(output)
            .contains("SignedPackage{packageName=test.package2, certificateDigestHistory=[02]}")
        assertThat(output).contains(
            "SignedPackage{packageName=test.target1, certificateDigestHistory=null}"
        )
        assertThat(output).contains(
            "SignedPackage{packageName=test.target2, certificateDigestHistory=null}"
        )
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testListShellAllowlist_withCertHistory_dumpedShellAllowlist() {
        val testPackageCertHistory = SignedPackage.createWithCertificateDigestHistory(
            "test.package.certhistory",
            certHistory
        )
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackageCertHistory.toShellStringWithCertHistory()
        )

        val output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(output).contains(
            "SignedPackage{packageName=test.package.certhistory, " +
                "certificateDigestHistory=[01, 02]}"
        )
    }

    @Test
    fun testQueryAllowlist_withTestProvider_mergedPackagesWithProvider() {
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackage1.toShellString()
        )

        val responseData = Bundle().apply {
            putParcelableArrayList(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES,
                arrayListOf(testPackage2)
            )
        }
        val customResponse =
            AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

        runWithShellPermissionIdentity {
            setTestProviderResponse(context, customResponse)
        }

        val testPackage3 = SignedPackage("test.package3", byteArrayOf(0x3))
        val request = createRequest(arrayListOf(testPackage1, testPackage2, testPackage3))
        val allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).containsExactly(testPackage1, testPackage2)
    }

    @Test
    fun testQueryAllowlist_withTestProvider_mergedPackageTargetsWithProvider() {
        runShellCommand(
            "cmd allowlist add-package-multimap ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} $testTarget1"
        )

        val signedTestTarget1 = SignedPackage(testTarget1, null)
        val signedTestTarget2 = SignedPackage(testTarget2, null)
        val responseData = Bundle().apply {
            putParcelable(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_MULTI_MAP,
                SignedPackageMultiMap(mapOf(
                    testPackage1 to listOf(signedTestTarget2),
                    testPackage2 to listOf(signedTestTarget1)
                ))
            )
        }
        val customResponse =
            AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

        runWithShellPermissionIdentity {
            setTestProviderResponse(context, customResponse)
        }

        val request = createRequest(arrayListOf(testPackage1), arrayListOf())
        val allowedMap = queryAllowlistPackageTargets(request)
        assertThat(allowedMap).containsKey(testPackage1)
        assertThat(allowedMap[testPackage1]?.map { it.packageName }).containsExactly(
            testTarget1,
            testTarget2
        )

        assertThat(allowedMap).containsKey(testPackage2)
        assertThat(allowedMap[testPackage2]?.map { it.packageName }).containsExactly(testTarget1)
    }

    @Test
    fun testQueryAllowlist_providerError_withoutShellAllowlist_returnsErrorProvider() {
        val errorResponse =
            AllowlistResponse(AllowlistManager.RESPONSE_STATUS_ERROR_PROVIDER, Bundle())
        runWithShellPermissionIdentity {
            setTestProviderResponse(context, errorResponse)
        }

        val latch = CountDownLatch(1)
        var response: AllowlistResponse? = null

        runWithShellPermissionIdentity {
            val request = createRequest(arrayListOf(testPackage1))
            allowlistManager.queryAllowlist(request, context.mainExecutor) { resp ->
                response = resp
                latch.countDown()
            }
        }
        assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
        assertThat(response).isNotNull()
        assertThat(response!!.status).isEqualTo(AllowlistManager.RESPONSE_STATUS_ERROR_PROVIDER)
    }

    @Test
    fun testQueryAllowlist_providerError_withShellAllowlist_returnsShellAllowlist() {
        runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                testPackage1.toShellString()
        )

        val errorResponse =
            AllowlistResponse(AllowlistManager.RESPONSE_STATUS_ERROR_PROVIDER, Bundle())
        runWithShellPermissionIdentity {
            setTestProviderResponse(context, errorResponse)
        }

        val request = createRequest(arrayListOf(testPackage1))
        val allowedPackages = queryAllowlistPackages(request)
        assertThat(allowedPackages).containsExactly(testPackage1)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackages_rootEnabledAllowlist_throwsSecurityException() {
        val output = runNonRootShellCommandWithStderr(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_COMPUTER_CONTROL} " +
                testPackage1.toShellString()
        )
        assertThat(output).contains("SecurityException")
        assertThat(output).contains(
            "Root privileges are required to use this command for allowlist"
        )
    }

    @Test
    @RequiresFlagsEnabled(
        Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED,
        android.hardware.biometrics.Flags.FLAG_AGENT_AUTH_XDEVICE_TOKEN
    )
    fun testAddPackages_rootEnabledCrossDeviceAuthenticationAllowlist_throwsSecurityException() {
        val output = runNonRootShellCommandWithStderr(
            "cmd allowlist add-packages " +
                    AllowlistManager.ALLOWLIST_ID_COMPANION_CROSS_DEVICE_AUTHENTICATION + " " +
                    testPackage1.toShellString()
        )
        assertThat(output).contains("SecurityException")
        assertThat(output).contains(
            "Root privileges are required to use this command for allowlist"
        )
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackages_defaultDenyAllowlist_throwsSecurityException() {
        val output = runShellCommandWithStderr(
            "cmd allowlist add-packages ${Integer.MAX_VALUE} ${testPackage1.toShellString()}"
        )
        assertThat(output).contains("SecurityException")
        assertThat(output).contains("Shell access is not allowed for allowlist")
    }

    private fun runShellCommandWithStderr(cmd: String): String {
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val fds = uiAutomation.executeShellCommandRwe(cmd)
        fds[1]?.close()

        val stdout = android.os.ParcelFileDescriptor.AutoCloseInputStream(fds[0]).use {
            String(it.readBytes())
        }
        val stderr = android.os.ParcelFileDescriptor.AutoCloseInputStream(fds[2]).use {
            String(it.readBytes())
        }
        return stdout + stderr
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackages_registeredStoreAllowlist_succeeds() {
        val output = runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE} " +
                testPackage1.toShellString()
        )
        assertThat(output).contains(
            "Added [SignedPackage{packageName=test.package1, certificateDigestHistory=[01]}] to " +
                "the Shell allowlist 6"
        )
    }

    @Test
    @RequiresFlagsEnabled(
        Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED,
        Flags.FLAG_SEARCH_ENGINE_ROLE_ENABLED
    )
    fun testAddPackages_searchEngineAllowlist_succeeds() {
        val output = runShellCommand(
            "cmd allowlist add-packages ${AllowlistManager.ALLOWLIST_ID_SEARCH_ENGINE} " +
                testPackage1.toShellString()
        )
        assertThat(output).contains(
            "Added [SignedPackage{packageName=test.package1, certificateDigestHistory=[01]}] to " +
                "the Shell allowlist 7"
        )
    }

    private fun executeAllowlistQuery(request: AllowlistRequest): AllowlistResponse {
        val latch = CountDownLatch(1)
        var response: AllowlistResponse? = null

        runWithShellPermissionIdentity {
            allowlistManager.queryAllowlist(request, context.mainExecutor) { resp ->
                response = resp
                latch.countDown()
            }
        }
        assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
        assertThat(response).isNotNull()
        assertThat(response!!.status).isEqualTo(AllowlistManager.RESPONSE_STATUS_SUCCESS)
        return response!!
    }

    private fun queryAllowlistPackages(
        request: AllowlistRequest,
    ): List<SignedPackage> =
        executeAllowlistQuery(request).data.getParcelableArrayList(
            AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES,
            SignedPackage::class.java
        ) ?: emptyList()

    private fun queryAllowlistPackageTargets(
        request: AllowlistRequest
    ): Map<SignedPackage, List<SignedPackage>> =
        executeAllowlistQuery(request).data.getParcelable(
            AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_MULTI_MAP,
            SignedPackageMultiMap::class.java
        )?.map ?: emptyMap()

    private fun queryAllowlistPackagesWithMetadata(
        request: AllowlistRequest,
    ): List<SignedPackageWithMetadata> =
        executeAllowlistQuery(request).data.getParcelableArrayList(
            AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES_WITH_METADATA,
            SignedPackageWithMetadata::class.java
        ) ?: emptyList()

    private fun queryAllowlistPackageTargetsWithMetadata(
        request: AllowlistRequest
    ): Map<SignedPackageWithMetadata, List<SignedPackageWithMetadata>> =
        executeAllowlistQuery(request).data.getParcelable(
            AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_WITH_METADATA_MULTI_MAP,
            SignedPackageWithMetadataMultiMap::class.java
        )?.map ?: emptyMap()

    private fun SignedPackage.toShellString(): String =
        if (hasCertificateDigest()) {
            val digests = certificateDigest.let { hexFormat.formatHex(it) }
            "$packageName:$digests"
        } else {
            packageName
        }

    private fun SignedPackage.toShellStringWithCertHistory(): String =
        if (hasCertificateDigest()) {
            val digests = certificateDigestHistory!!.joinToString(":") { hexFormat.formatHex(it) }
            "$packageName:$digests"
        } else {
            packageName
        }

    private fun createRequest(
        packages: ArrayList<SignedPackage>? = null,
        targets: ArrayList<SignedPackage>? = null
    ): AllowlistRequest =
        AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, Bundle().apply {
            packages?.let {
                putParcelableArrayList(AllowlistManager.REQUEST_KEY_FILTER_PACKAGES, it)
            }
            targets?.let {
                putParcelableArrayList(AllowlistManager.REQUEST_KEY_FILTER_TARGETS, it)
            }
        })

    private fun runNonRootShellCommandWithStderr(cmd: String): String {
        val nonRootPrefix =
            if (runShellCommand("id -u").trim() == "0") "su ${Process.SHELL_UID} " else ""
        return runShellCommandWithStderr("$nonRootPrefix$cmd")
    }

    private fun queryAllowlistMetadataBoolean(
        request: AllowlistRequest,
        key: String
    ): Boolean =
        executeAllowlistQuery(request).data.getBoolean(key, false)

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddMetadata_registeredStoreRegionSupported_writesMetadataToAllowlist() {
        runShellCommand(
            "cmd allowlist add-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED}" +
                    ":boolean:true"
        )

        val request = createRequest()
        val result = queryAllowlistMetadataBoolean(
            request,
            AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED
        )
        assertThat(result).isTrue()
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testRemoveMetadata_registeredStoreRegionSupported_removesMetadataFromAllowlist() {
        runShellCommand(
            "cmd allowlist add-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED}" +
                    ":boolean:true"
        )

        val request = createRequest()
        val result = queryAllowlistMetadataBoolean(
            request,
            AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED
        )
        assertThat(result).isTrue()

        runShellCommand(
            "cmd allowlist remove-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED
        )

        val response = executeAllowlistQuery(request)
        assertThat(
            response.data.containsKey(
                AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED
            )
        ).isFalse()
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testListShellAllowlist_withMetadata_dumpedShellAllowlist() {
        runShellCommand(
            "cmd allowlist add-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED}" +
                    ":boolean:true"
        )

        val output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(
            output
        ).contains(
            "Allowlist-level metadata from Shell allowlist ${AllowlistManager.ALLOWLIST_ID_TEST}:"
        )
        assertThat(
            output
        ).contains("${AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED}: true")
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackagesWithMetadata_returnsPackagesWithMetadata() {
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} " +
                    "${AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_PREINSTALLED}" +
                    ":boolean:true;" +
                    "key_str:string:val1"
        )

        val request = createRequest()
        val allowedPackages = queryAllowlistPackagesWithMetadata(request)
        assertThat(allowedPackages).hasSize(1)
        assertThat(allowedPackages[0].signedPackage).isEqualTo(testPackage1)
        assertThat(
            allowedPackages[0].metadata.getBoolean(
                AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_PREINSTALLED
            )
        ).isTrue()
        assertThat(allowedPackages[0].metadata.getString("key_str")).isEqualTo("val1")
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackagesWithMetadata_arrayTypes_returnsPackagesWithMetadata() {
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} " +
                    "key_int_arr:int-array:1,2,3;key_str_arr:string-array:foo,bar"
        )

        val request = createRequest()
        val allowedPackages = queryAllowlistPackagesWithMetadata(request)
        assertThat(allowedPackages).hasSize(1)
        assertThat(allowedPackages[0].signedPackage).isEqualTo(testPackage1)
        assertThat(
            allowedPackages[0].metadata.getIntArray("key_int_arr")
        ).isEqualTo(intArrayOf(1, 2, 3))
        assertThat(
            allowedPackages[0].metadata.getStringArray("key_str_arr")
        ).isEqualTo(arrayOf("foo", "bar"))
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackagesWithMetadata_samePackage_overwritesMetadata() {
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} key_str:string:old_val"
        )
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} key_str:string:new_val"
        )

        val request = createRequest()
        val allowedPackages = queryAllowlistPackagesWithMetadata(request)
        assertThat(allowedPackages).hasSize(1)
        assertThat(allowedPackages[0].signedPackage).isEqualTo(testPackage1)
        assertThat(allowedPackages[0].metadata.getString("key_str")).isEqualTo("new_val")
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackagesWithMetadata_emptyFilter_returnsAllPackages() {
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} key_bool:boolean:true"
        )
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellString()} key_int:int:42"
        )

        val request = createRequest(arrayListOf())
        val allowedPackages = queryAllowlistPackagesWithMetadata(request)
        assertThat(
            allowedPackages.map { it.signedPackage }
        ).containsExactly(testPackage1, testPackage2)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackagesWithMetadata_nonEmptyFilter_returnsFilteredPackages() {
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} key_bool:boolean:true"
        )
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellString()} key_int:int:42"
        )

        val request = createRequest(arrayListOf(testPackage1))
        val allowedPackages = queryAllowlistPackagesWithMetadata(request)
        assertThat(allowedPackages).hasSize(1)
        assertThat(allowedPackages[0].signedPackage).isEqualTo(testPackage1)
        assertThat(allowedPackages[0].metadata.getBoolean("key_bool")).isTrue()
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackagesWithMetadata_addWildcard_returnsWildcardPackage() {
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "* key_str:string:wildcard"
        )

        val request = createRequest(arrayListOf(testPackage1))
        val allowedPackages = queryAllowlistPackagesWithMetadata(request)
        assertThat(allowedPackages).hasSize(1)
        assertThat(allowedPackages[0].signedPackage).isEqualTo(SignedPackage("*", null))
        assertThat(allowedPackages[0].metadata.getString("key_str")).isEqualTo("wildcard")
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackagesWithMetadata_withCertHistory_returnsPackageWithCertHistory() {
        val testPackageCertHistory = SignedPackage.createWithCertificateDigestHistory(
            "test.package.certhistory",
            certHistory
        )
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackageCertHistory.toShellStringWithCertHistory()} key_long:long:100"
        )

        val request = createRequest(arrayListOf())
        val allowedPackages = queryAllowlistPackagesWithMetadata(request)
        assertThat(allowedPackages).hasSize(1)
        assertThat(allowedPackages[0].signedPackage).isEqualTo(testPackageCertHistory)
        assertThat(allowedPackages[0].metadata.getLong("key_long")).isEqualTo(100L)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackageWithMetadataMultiMap_returnsMultiMapWithMetadata() {
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellStringWithCertHistory()} srckey:string:srcval " +
                    "$testTarget1 pkgkey:boolean:true"
        )

        val request = createRequest()
        val allowedMap = queryAllowlistPackageTargetsWithMetadata(request)
        assertThat(allowedMap).hasSize(1)
        val srcPackage = allowedMap.keys.first()
        assertThat(srcPackage.signedPackage).isEqualTo(testPackage1)
        assertThat(srcPackage.metadata.getString("srckey")).isEqualTo("srcval")
        val targetPackages = allowedMap[srcPackage]!!
        assertThat(targetPackages).hasSize(1)
        assertThat(targetPackages[0].signedPackage.packageName).isEqualTo(testTarget1)
        assertThat(targetPackages[0].metadata.getBoolean("pkgkey")).isTrue()
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackageWithMetadataMultiMap_samePackage_overwritesMetadata() {
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} srckey:string:old_src " +
                    "$testTarget1 pkgkey:string:old_tgt"
        )
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} srckey:string:new_src " +
                    "$testTarget1 pkgkey:string:new_tgt"
        )

        val request = createRequest()
        val allowedMap = queryAllowlistPackageTargetsWithMetadata(request)
        assertThat(allowedMap.keys).hasSize(1)
        val srcPackage = allowedMap.keys.first()
        assertThat(srcPackage.signedPackage).isEqualTo(testPackage1)
        assertThat(srcPackage.metadata.getString("srckey")).isEqualTo("new_src")
        val targetPackages = allowedMap[srcPackage]!!
        assertThat(targetPackages).hasSize(1)
        assertThat(targetPackages[0].signedPackage.packageName).isEqualTo(testTarget1)
        assertThat(targetPackages[0].metadata.getString("pkgkey")).isEqualTo("new_tgt")
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackageWithMetadataMultiMap_emptyFilter_returnsAll() {
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} srckey:string:srcval " +
                    "$testTarget1,$testTarget2 pkgkey:boolean:true"
        )

        val request = createRequest(arrayListOf(), arrayListOf())
        val allowedMap = queryAllowlistPackageTargetsWithMetadata(request)
        assertThat(allowedMap.keys.map { it.signedPackage }).containsExactly(testPackage1)
        val srcPackage = allowedMap.keys.first()
        assertThat(allowedMap[srcPackage]?.map { it.signedPackage.packageName }).containsExactly(
            testTarget1,
            testTarget2
        )
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackageWithMetadataMultiMap_filterPackage_returnsFilteredPackagesAndTargets() {
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} srckey:string:srcval1 " +
                    "$testTarget1,$testTarget2 pkgkey:boolean:true"
        )
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellString()} srckey:string:srcval2 " +
                    "$testTarget1 pkgkey:boolean:true"
        )

        val signedTestTarget2 = SignedPackage(testTarget2, null)
        val request = createRequest(arrayListOf(testPackage1), arrayListOf(signedTestTarget2))
        val allowedMap = queryAllowlistPackageTargetsWithMetadata(request)
        assertThat(allowedMap.keys.map { it.signedPackage }).containsExactly(testPackage1)
        val srcPackage = allowedMap.keys.first()
        assertThat(
            allowedMap[srcPackage]?.map { it.signedPackage.packageName }
        ).containsExactly(testTarget2)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackageWithMetadataMultiMap_addWildcardForPackage_returnsWildcardPackage() {
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "* srckey:string:srcval " +
                    "$testTarget1,$testTarget2 pkgkey:boolean:true"
        )

        val signedTestTarget2 = SignedPackage(testTarget2, null)
        val request = createRequest(arrayListOf(testPackage1), arrayListOf(signedTestTarget2))
        val allowedMap = queryAllowlistPackageTargetsWithMetadata(request)
        assertThat(
            allowedMap.keys.map { it.signedPackage }
        ).containsExactly(SignedPackage("*", null))
        val wildCardPackage = allowedMap.keys.first()
        assertThat(
            allowedMap[wildCardPackage]?.map { it.signedPackage.packageName }
        ).containsExactly(testTarget2)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackageWithMetadataMultiMap_addWildcardForTargets_returnsWildcardTargets() {
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellString()} srckey:string:srcval " +
                    "* pkgkey:boolean:true"
        )

        val signedTestTarget1 = SignedPackage(testTarget1, null)
        val request = createRequest(arrayListOf(testPackage2), arrayListOf(signedTestTarget1))
        val allowedMap = queryAllowlistPackageTargetsWithMetadata(request)
        assertThat(allowedMap.keys.map { it.signedPackage }).containsExactly(testPackage2)
        val srcPackage = allowedMap.keys.first()
        assertThat(
            allowedMap[srcPackage]?.map { it.signedPackage }
        ).containsExactly(SignedPackage("*", null))
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAddPackageWithMetadataMultiMap_withCertHistoryForPackage_returnsCorrectMultiMap() {
        val testPackageCertHistory = SignedPackage.createWithCertificateDigestHistory(
            "test.package.certhistory",
            certHistory
        )
        val signedTestTarget1 = SignedPackage(testTarget1, null)
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackageCertHistory.toShellStringWithCertHistory()} " +
                    "srckey:string:srcval " +
                    "$testTarget1 pkgkey:boolean:true"
        )

        val request = createRequest(arrayListOf(), arrayListOf())
        val allowedMap = queryAllowlistPackageTargetsWithMetadata(request)
        assertThat(allowedMap.keys.map { it.signedPackage }).containsExactly(testPackageCertHistory)
        val srcPackage = allowedMap.keys.first()
        assertThat(
            allowedMap[srcPackage]?.map { it.signedPackage }
        ).containsExactly(signedTestTarget1)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testRemovePackage_removedFromShellPackagesWithMetadataAllowlist() {
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} key_bool:boolean:true"
        )
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellString()} key_bool:boolean:false"
        )

        val request = createRequest(arrayListOf())
        var allowedPackages = queryAllowlistPackagesWithMetadata(request)
        assertThat(
            allowedPackages.map { it.signedPackage }
        ).containsExactly(testPackage1, testPackage2)

        runShellCommand(
            "cmd allowlist remove-package ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackage1.toShellString()
        )

        allowedPackages = queryAllowlistPackagesWithMetadata(request)
        assertThat(allowedPackages.map { it.signedPackage }).containsExactly(testPackage2)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testRemovePackage_removedFromShellPackageWithMetadataMultiMapAllowlist() {
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} srckey:string:srcval1 " +
                    "$testTarget1,$testTarget2 pkgkey:boolean:true"
        )
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellString()} srckey:string:srcval2 " +
                    "$testTarget1 pkgkey:boolean:true"
        )

        val request = createRequest(arrayListOf(), arrayListOf())
        var allowedMap = queryAllowlistPackageTargetsWithMetadata(request)
        assertThat(
            allowedMap.keys.map { it.signedPackage }
        ).containsExactly(testPackage1, testPackage2)

        runShellCommand(
            "cmd allowlist remove-package ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    testPackage1.toShellString()
        )
        allowedMap = queryAllowlistPackageTargetsWithMetadata(request)
        assertThat(allowedMap.keys.map { it.signedPackage }).containsExactly(testPackage2)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testClearShellAllowlist_withMetadata_allowlistCleared() {
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} key_bool:boolean:true"
        )
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellString()} srckey:string:srcval " +
                    "$testTarget1 pkgkey:boolean:true"
        )

        var output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(
            output
        ).contains(
            "Allowed packages with metadata from Shell allowlist " +
                "${AllowlistManager.ALLOWLIST_ID_TEST}:"
        )
        assertThat(
            output
        ).contains(
            "SignedPackageWithMetadata{signedPackage=SignedPackage{packageName=test.package1, " +
                "certificateDigestHistory=[01]}, metadata=Bundle[{key_bool=true}]}"
        )

        runShellCommand(
            "cmd allowlist clear-shell-allowlist " +
                    AllowlistManager.ALLOWLIST_ID_TEST
        )
        output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(output).contains(
            "No Shell allowlist for ID " +
                    AllowlistManager.ALLOWLIST_ID_TEST
        )
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testListShellAllowlist_withPackagesWithMetadata_dumpedShellAllowlist() {
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} key_bool:boolean:true"
        )

        val output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(
            output
        ).contains(
            "Allowed packages with metadata from Shell allowlist " +
                "${AllowlistManager.ALLOWLIST_ID_TEST}:"
        )
        assertThat(
            output
        ).contains(
            "SignedPackageWithMetadata{signedPackage=SignedPackage{packageName=test.package1, " +
                "certificateDigestHistory=[01]}, metadata=Bundle[{key_bool=true}]}"
        )
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testListShellAllowlist_withPackageWithMetadataMultiMap_dumpedShellAllowlist() {
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage2.toShellString()} srckey:string:srcval " +
                    "$testTarget1,$testTarget2 pkgkey:boolean:true"
        )

        val output =
            runShellCommand(
                "cmd allowlist list-shell-allowlist " +
                        AllowlistManager.ALLOWLIST_ID_TEST
            )
        assertThat(
            output
        ).contains(
            "Allowed package and target apps with metadata from Shell allowlist " +
                "${AllowlistManager.ALLOWLIST_ID_TEST}:"
        )
        assertThat(
            output
        ).contains(
            "SignedPackageWithMetadata{signedPackage=SignedPackage{packageName=test.package2, " +
                "certificateDigestHistory=[02]}, metadata=Bundle[{srckey=srcval}]}"
        )
        assertThat(
            output
        ).contains(
            "SignedPackageWithMetadata{signedPackage=SignedPackage{packageName=test.target1, " +
                "certificateDigestHistory=null}, metadata=Bundle[{pkgkey=true}]}"
        )
        assertThat(
            output
        ).contains(
            "SignedPackageWithMetadata{signedPackage=SignedPackage{packageName=test.target2, " +
                "certificateDigestHistory=null}, metadata=Bundle[{pkgkey=true}]}"
        )
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testQueryAllowlist_withTestProvider_mergedPackagesWithMetadataWithProvider() {
        runShellCommand(
            "cmd allowlist add-packages-with-metadata ${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} key_bool:boolean:true"
        )

        val testPackageWithMetadata2 = SignedPackageWithMetadata(
            testPackage2,
            Bundle().apply { putString("key_str", "val2") }
        )
        val responseData = Bundle().apply {
            putParcelableArrayList(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES_WITH_METADATA,
                arrayListOf(testPackageWithMetadata2)
            )
        }
        val customResponse =
            AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

        runWithShellPermissionIdentity {
            setTestProviderResponse(context, customResponse)
        }

        val testPackage3 = SignedPackage("test.package3", byteArrayOf(0x3))
        val request = createRequest(arrayListOf(testPackage1, testPackage2, testPackage3))
        val allowedPackages = queryAllowlistPackagesWithMetadata(request)
        assertThat(allowedPackages.map { it.signedPackage }).containsExactly(
            testPackage1,
            testPackage2
        )
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testQueryAllowlist_withTestProvider_mergedPackageWithMetadataMultiMapWithProvider() {
        runShellCommand(
            "cmd allowlist add-package-with-metadata-multimap " +
                "${AllowlistManager.ALLOWLIST_ID_TEST} " +
                    "${testPackage1.toShellString()} srckey:string:srcval " +
                    "$testTarget1 pkgkey:boolean:true"
        )

        val signedTestTarget1 = SignedPackage(testTarget1, null)
        val signedTestTarget2 = SignedPackage(testTarget2, null)
        val targetMetadata = Bundle().apply { putBoolean("pkgkey", true) }
        val source2 =
            SignedPackageWithMetadata(
                testPackage2,
                Bundle().apply { putString("srckey", "srcval2") }
            )
        val target2 = SignedPackageWithMetadata(signedTestTarget2, targetMetadata)
        val target1 = SignedPackageWithMetadata(signedTestTarget1, targetMetadata)
        val responseData = Bundle().apply {
            putParcelable(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_WITH_METADATA_MULTI_MAP,
                SignedPackageWithMetadataMultiMap(mapOf(
                    SignedPackageWithMetadata(
                        testPackage1,
                        Bundle().apply { putString("srckey", "srcval") },
                    ) to listOf(target2),
                    source2 to listOf(target1)
                ))
            )
        }
        val customResponse =
            AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

        runWithShellPermissionIdentity {
            setTestProviderResponse(context, customResponse)
        }

        val request = createRequest(arrayListOf(testPackage1), arrayListOf())
        val allowedMap = queryAllowlistPackageTargetsWithMetadata(request)
        assertThat(allowedMap.keys.map { it.signedPackage }).contains(
            testPackage1
        )
        val srcPackage1Key = allowedMap.keys.first { it.signedPackage == testPackage1 }
        assertThat(
            allowedMap[srcPackage1Key]?.map { it.signedPackage.packageName }
        ).containsExactly(
            testTarget1,
            testTarget2
        )

        assertThat(allowedMap.keys.map { it.signedPackage }).contains(
            testPackage2
        )
        val srcPackage2Key = allowedMap.keys.first { it.signedPackage == testPackage2 }
        assertThat(
            allowedMap[srcPackage2Key]?.map { it.signedPackage.packageName }
        ).containsExactly(
            testTarget1
        )
    }

    companion object {
    }
}
