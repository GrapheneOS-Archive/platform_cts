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
import android.allowlist.cts.AllowlistTestUtils.notifyAllowlistChanged
import android.allowlist.cts.AllowlistTestUtils.setTestProviderResponse
import android.allowlist.cts.AllowlistTestUtils.waitForListenerRequest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.SignedPackage
import android.content.pm.SignedPackageWithMetadata
import android.os.Bundle
import android.os.allowlist.AllowlistManager
import android.os.allowlist.AllowlistRequest
import android.os.allowlist.AllowlistResponse
import android.os.allowlist.SignedPackageMultiMap
import android.os.allowlist.SignedPackageWithMetadataMultiMap
import android.permission.flags.Flags.FLAG_ALLOWLIST_TEST_PROVIDER_ENABLED
import android.permission.flags.Flags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED
import android.platform.test.annotations.AppModeFull
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.function.Consumer
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * These tests ensure the platform side of the allowlist service is functioning properly. Notably,
 * they do not involve the real AllowlistProviderService, only a test one built into the system.
 */
@RequiresFlagsEnabled(FLAG_ALLOWLIST_TEST_PROVIDER_ENABLED)
@AppModeFull(reason = "AllowlistManager cannot be accessed by instant apps")
@SuppressLint("MissingPermission")
class AllowlistManagerTest {

    private val testPackage1 = SignedPackage("test.package1", byteArrayOf(0x1))
    private val testPackage2 = SignedPackage("test.package2", byteArrayOf(0x2))
    private val testTarget1 = SignedPackage("test.target1", byteArrayOf(0x3))
    private val testTarget2 = SignedPackage("test.target2", byteArrayOf(0x4))
    private val emptyListener = Consumer<AllowlistRequest> { }
    private val context: Context = InstrumentationRegistry.getInstrumentation().context
    private val allowlistManager = context.getSystemService(AllowlistManager::class.java)!!
    private val testMetadataKey = "test_metadata_key"

    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Before
    fun setUp() {
        runWithShellPermissionIdentity {
            allowlistManager.setTestAllowlistProvider(TEST_PROVIDER_PACKAGE)

            // Force the system to bind to the test provider service before tests run so that
            // the test provider service can start and receive broadcasts of setting allowlist
            // query response.
            val dummyRequest = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, Bundle())
            allowlistManager.queryAllowlist(dummyRequest, context.mainExecutor) {}
            Thread.sleep(2000)

            setTestProviderResponse(context, null)
        }
    }

    @After
    fun tearDown() {
        runWithShellPermissionIdentity {
            setTestProviderResponse(context, null)
            allowlistManager.setTestAllowlistProvider(null)
        }
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistManager#queryAllowlist"]
    )
    @Test
    fun testQueryAllowlist_withoutPermission_throwsException() {
        val data = Bundle().apply {
            putParcelableArrayList(
                AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                arrayListOf(testPackage1)
            )
        }
        val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data)

        assertThrows(SecurityException::class.java) {
            allowlistManager.queryAllowlist(request, context.mainExecutor) {}
        }
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistManager#queryAllowlist"]
    )
    @Test
    fun testQueryAllowlist_filterPackages_success() {
        runWithShellPermissionIdentity {
            val data = Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                    arrayListOf(testPackage1)
                )
            }
            val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data)
            val responseData = Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES,
                    arrayListOf(testPackage1)
                )
            }
            val customResponse =
                AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

            setTestProviderResponse(context, customResponse)

            val latch = CountDownLatch(1)
            var response: AllowlistResponse? = null

            allowlistManager.queryAllowlist(request, context.mainExecutor) { resp ->
                response = resp
                latch.countDown()
            }
            assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
            assertThat(response).isNotNull()
            assertThat(response!!.status).isEqualTo(AllowlistManager.RESPONSE_STATUS_SUCCESS)
            val returnedPackages = response.data.getParcelableArrayList<SignedPackage>(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES,
                SignedPackage::class.java
            )
            assertThat(returnedPackages).containsExactly(testPackage1)
        }
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistManager#queryAllowlist"]
    )
    @Test
    fun testQueryAllowlist_filterAgentsAndTargets_success() {
        runWithShellPermissionIdentity {
            val data = Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                    arrayListOf(testPackage1, testPackage2)
                )

                putParcelableArrayList(
                    AllowlistManager.REQUEST_KEY_FILTER_TARGETS,
                    arrayListOf(testTarget1)
                )
            }
            val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data)
            val responseData = Bundle().apply {
                putParcelable(
                    AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_MULTI_MAP,
                    SignedPackageMultiMap(mapOf(
                        testPackage1 to listOf(testTarget1),
                        testPackage2 to listOf(testTarget1)
                    ))
                )
            }
            val customResponse =
                AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

            setTestProviderResponse(context, customResponse)

            val latch = CountDownLatch(1)
            var response: AllowlistResponse? = null

            allowlistManager.queryAllowlist(request, context.mainExecutor) { resp ->
                response = resp
                latch.countDown()
            }
            assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
            assertThat(response).isNotNull()
            assertThat(response!!.status).isEqualTo(AllowlistManager.RESPONSE_STATUS_SUCCESS)

            val allowedAgentsAndTargets =
                response.data.getParcelable(
                    AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_MULTI_MAP,
                    SignedPackageMultiMap::class.java
                )?.map

            assertThat(allowedAgentsAndTargets!!.keys).containsExactly(testPackage1, testPackage2)

            for ((_, targets) in allowedAgentsAndTargets) {
                assertThat(targets.map { it.packageName }).containsExactly(testTarget1.packageName)
            }
        }
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistManager#queryAllowlist"]
    )
    @Test
    fun testQueryAllowlist_filterInstalledPackages_success() {
        runWithShellPermissionIdentity {
            val data = Bundle().apply {
                putBoolean(AllowlistManager.REQUEST_KEY_INSTALLED_PACKAGES_ONLY, true)
            }
            val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data)
            val responseData = Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES,
                    arrayListOf(testPackage1)
                )
            }
            val customResponse =
                AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

            setTestProviderResponse(context, customResponse)

            val latch = CountDownLatch(1)
            var response: AllowlistResponse? = null

            allowlistManager.queryAllowlist(request, context.mainExecutor) { resp ->
                response = resp
                latch.countDown()
            }
            assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
            assertThat(response).isNotNull()
            assertThat(response!!.status).isEqualTo(AllowlistManager.RESPONSE_STATUS_SUCCESS)
            val returnedPackages = response.data.getParcelableArrayList<SignedPackage>(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES,
                SignedPackage::class.java
            )
            assertThat(returnedPackages).containsExactly(testPackage1)
        }
    }

    @ApiTest(
        apis = [
            "android.os.allowlist.AllowlistManager#queryAllowlist",
            "android.os.allowlist.AllowlistManager#RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED"
        ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testQueryAllowlist_regionSupported_success() {
        runWithShellPermissionIdentity {
            val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, Bundle())
            val responseData = Bundle().apply {
                putBoolean(AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED, true)
            }
            val customResponse =
                AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

            setTestProviderResponse(context, customResponse)

            val latch = CountDownLatch(1)
            var response: AllowlistResponse? = null

            allowlistManager.queryAllowlist(request, context.mainExecutor) { resp ->
                response = resp
                latch.countDown()
            }
            assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
            assertThat(response).isNotNull()
            assertThat(response!!.status).isEqualTo(AllowlistManager.RESPONSE_STATUS_SUCCESS)
            assertThat(
                response.data.getBoolean(
                    AllowlistManager.RESPONSE_KEY_REGISTERED_STORE_REGION_SUPPORTED,
                    false
                )
            )
                .isTrue()
        }
    }

    @ApiTest(apis = ["android.os.allowlist.AllowlistManager#addOnAllowlistChangedListener"])
    @Test
    fun testAddOnAllowlistChangedListener_withoutPermission_throwsException() {
        val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, Bundle())
        assertThrows(SecurityException::class.java) {
            allowlistManager.addOnAllowlistChangedListener(
                request,
                context.mainExecutor,
                emptyListener
            )
        }
    }

    @ApiTest(apis = ["android.os.allowlist.AllowlistManager#removeOnAllowlistChangedListener"])
    @Test
    fun testRemoveOnAllowlistChangedListener_unregisteredListener_noOp() {
        runWithShellPermissionIdentity {
            allowlistManager.removeOnAllowlistChangedListener(emptyListener)
        }
    }

    @ApiTest(apis = ["android.os.allowlist.AllowlistManager#removeOnAllowlistChangedListener"])
    @Test
    fun testRemoveOnAllowlistChangedListener_withoutPermission_throwsException() {
        val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, Bundle().apply {
            putParcelableArrayList(
                AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                arrayListOf(testPackage1)
            )
        })
        val listener = Consumer<AllowlistRequest> {}

        runWithShellPermissionIdentity {
            allowlistManager.addOnAllowlistChangedListener(
                request,
                context.mainExecutor,
                listener
            )
        }
        assertThrows(SecurityException::class.java) {
            allowlistManager.removeOnAllowlistChangedListener(listener)
        }
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistManager#addOnAllowlistChangedListener"]
    )
    @Test
    fun testAddListener_notifyListener_listenerInvoked() {
        runWithShellPermissionIdentity {
            val latch = CountDownLatch(1)
            val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                    arrayListOf(testPackage1)
                )
            })
            val listener = Consumer<AllowlistRequest> { req ->
                latch.countDown()
                assertThat(req).isEqualTo(request)
            }

            try {
                allowlistManager.addOnAllowlistChangedListener(
                    request,
                    context.mainExecutor,
                    listener
                )
                waitForListenerRequest(context, request, true)

                notifyAllowlistChanged(context, arrayListOf(request))
                assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
            } finally {
                allowlistManager.removeOnAllowlistChangedListener(listener)
            }
        }
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistManager#removeOnAllowlistChangedListener"]
    )
    @Test
    fun testRemoveListener_notifyListener_listenerNotInvoked() {
        runWithShellPermissionIdentity {
            val latch = CountDownLatch(1)
            val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                    arrayListOf(testPackage1)
                )
            })

            val listener = Consumer<AllowlistRequest> { latch.countDown() }
            allowlistManager.addOnAllowlistChangedListener(
                request,
                context.mainExecutor,
                listener
            )
            waitForListenerRequest(context, request, true)

            allowlistManager.removeOnAllowlistChangedListener(listener)
            waitForListenerRequest(context, request, false)

            notifyAllowlistChanged(context, arrayListOf(request))
            assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isFalse()
        }
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistRequest#equals",
            "android.os.allowlist.AllowlistRequest#hashCode"]
    )
    @Test
    fun testAllowlistRequest_filterPackagesAndTargets_success() {
        val data1 = Bundle().apply {
            putParcelableArrayList(
                AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                arrayListOf(testPackage1, testPackage2)
            )
            putParcelableArrayList(
                AllowlistManager.REQUEST_KEY_FILTER_TARGETS,
                arrayListOf(testTarget1, testTarget2)
            )
        }
        val request1 = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data1)

        val data2 = Bundle().apply {
            putParcelableArrayList(
                AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                arrayListOf(testPackage1, testPackage2)
            )
            putParcelableArrayList(
                AllowlistManager.REQUEST_KEY_FILTER_TARGETS,
                arrayListOf(testTarget1, testTarget2)
            )
        }
        val request2 = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data2)

        assertThat(request1).isEqualTo(request2)
        assertThat(request1.hashCode()).isEqualTo(request2.hashCode())
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistRequest#equals",
            "android.os.allowlist.AllowlistRequest#hashCode"]
    )
    @Test
    fun testAllowlistRequest_filterPackages_failure() {
        val data1 = Bundle().apply {
            putParcelableArrayList(
                AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                arrayListOf(testPackage1, testPackage2)
            )
        }
        val request1 = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data1)

        val data2 = Bundle().apply {
            putParcelableArrayList(
                AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                arrayListOf(testPackage1)
            )
        }
        val request2 = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data2)

        assertThat(request1).isNotEqualTo(request2)
        assertThat(request1.hashCode()).isNotEqualTo(request2.hashCode())
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistResponse#equals",
            "android.os.allowlist.AllowlistResponse#hashCode"]
    )
    @Test
    fun testAllowlistResponse_allowedPackageMultiMap_success() {
        val data1 = Bundle().apply {
            putParcelable(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_MULTI_MAP,
                SignedPackageMultiMap(mapOf(
                    testPackage1 to listOf(testTarget1, testTarget2),
                    testPackage2 to listOf(testTarget1)
                ))
            )
        }
        val response1 = AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, data1)

        val data2 = Bundle().apply {
            putParcelable(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_MULTI_MAP,
                SignedPackageMultiMap(mapOf(
                    testPackage1 to listOf(testTarget1, testTarget2),
                    testPackage2 to listOf(testTarget1)
                ))
            )
        }
        val response2 = AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, data2)

        assertThat(response1).isEqualTo(response2)
        assertThat(response1.hashCode()).isEqualTo(response2.hashCode())
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistResponse#equals",
            "android.os.allowlist.AllowlistResponse#hashCode"]
    )
    @Test
    fun testAllowlistResponse_allowedPackages_success() {
        val data1 = Bundle().apply {
            putParcelableArrayList(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES,
                arrayListOf(testPackage1, testPackage2)
            )
        }
        val response1 = AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, data1)

        val data2 = Bundle().apply {
            putParcelableArrayList(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES,
                arrayListOf(testPackage1, testPackage2)
            )
        }
        val response2 = AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, data2)

        assertThat(response1).isEqualTo(response2)
        assertThat(response1.hashCode()).isEqualTo(response2.hashCode())
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistResponse#equals",
            "android.os.allowlist.AllowlistResponse#hashCode"]
    )
    @Test
    fun testAllowlistResponse_allowedPackageMultiMap_failure() {
        val data1 = Bundle().apply {
            putParcelable(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_MULTI_MAP,
                SignedPackageMultiMap(mapOf(
                    testPackage1 to listOf(testTarget1, testPackage2),
                ))
            )
        }
        val response1 = AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, data1)

        val data2 = Bundle().apply {
            putParcelable(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_MULTI_MAP,
                SignedPackageMultiMap(mapOf(
                    testPackage1 to listOf(testTarget1)
                ))
            )
        }
        val response2 = AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, data2)

        assertThat(response1).isNotEqualTo(response2)
        assertThat(response1.hashCode()).isNotEqualTo(response2.hashCode())
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistManager#queryAllowlist"]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testQueryAllowlist_filterPackages_metadata_success() {
        runWithShellPermissionIdentity {
            val data = Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                    arrayListOf(testPackage1)
                )
            }
            val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data)

            val metadata = Bundle().apply {
                putString(
                    testMetadataKey,
                    "https://example.com/test.package1"
                )
            }
            val pkgWithMetadata = SignedPackageWithMetadata(testPackage1, metadata)

            val responseData = Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES_WITH_METADATA,
                    arrayListOf(pkgWithMetadata)
                )
            }
            val customResponse =
                AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

            setTestProviderResponse(context, customResponse)

            val latch = CountDownLatch(1)
            var response: AllowlistResponse? = null

            allowlistManager.queryAllowlist(request, context.mainExecutor) { resp ->
                response = resp
                latch.countDown()
            }
            assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
            assertThat(response).isNotNull()
            assertThat(response!!.status).isEqualTo(AllowlistManager.RESPONSE_STATUS_SUCCESS)

            val returnedPackages = response!!.data.getParcelableArrayList(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES_WITH_METADATA,
                SignedPackageWithMetadata::class.java
            )
            assertThat(returnedPackages).isNotNull()
            assertThat(returnedPackages!!.size).isEqualTo(1)

            val returnedPkgWithMetadata = returnedPackages[0]
            assertThat(returnedPkgWithMetadata.getSignedPackage()).isEqualTo(testPackage1)
            assertThat(
                returnedPkgWithMetadata.metadata.getString(
                    testMetadataKey
                )
            ).isEqualTo("https://example.com/test.package1")
        }
    }

    @ApiTest(
        apis = ["android.os.allowlist.AllowlistManager#queryAllowlist"]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testQueryAllowlist_filterAgentsAndTargets_metadata_success() {
        runWithShellPermissionIdentity {
            val data = Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                    arrayListOf(testPackage1)
                )
                putParcelableArrayList(
                    AllowlistManager.REQUEST_KEY_FILTER_TARGETS,
                    arrayListOf(testTarget1)
                )
            }
            val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data)

            val agentMetadata = Bundle().apply {
                putString(testMetadataKey, "https://example.com/agent")
            }
            val agentWithMetadata = SignedPackageWithMetadata(testPackage1, agentMetadata)

            val targetMetadata = Bundle().apply {
                putString(testMetadataKey, "https://example.com/target")
            }
            val targetWithMetadata = SignedPackageWithMetadata(testTarget1, targetMetadata)

            val responseData = Bundle().apply {
                putParcelable(
                    AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_WITH_METADATA_MULTI_MAP,
                    SignedPackageWithMetadataMultiMap(mapOf(
                        agentWithMetadata to listOf(targetWithMetadata)
                    ))
                )
            }
            val customResponse =
                AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

            setTestProviderResponse(context, customResponse)

            val latch = CountDownLatch(1)
            var response: AllowlistResponse? = null

            allowlistManager.queryAllowlist(request, context.mainExecutor) { resp ->
                response = resp
                latch.countDown()
            }
            assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
            assertThat(response).isNotNull()
            assertThat(response!!.status).isEqualTo(AllowlistManager.RESPONSE_STATUS_SUCCESS)

            val allowedAgentsAndTargets =
                response!!.data.getParcelable(
                    AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_WITH_METADATA_MULTI_MAP,
                    SignedPackageWithMetadataMultiMap::class.java
                )?.map

            assertThat(allowedAgentsAndTargets).isNotNull()
            assertThat(allowedAgentsAndTargets!!.keys).containsExactly(agentWithMetadata)

            val targets = allowedAgentsAndTargets[agentWithMetadata]
            assertThat(targets).isNotNull()
            assertThat(targets!!.size).isEqualTo(1)
            assertThat(targets[0]).isEqualTo(targetWithMetadata)
        }
    }

    @ApiTest(
        apis = [
            "android.os.allowlist.AllowlistManager#queryAllowlist",
            "android.os.allowlist.AllowlistManager#METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME",
            "android.os.allowlist.AllowlistManager#METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL",
            "android.os.allowlist.AllowlistManager#METADATA_KEY_REGISTERED_STORE_IS_RESTRICTED"
        ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testQueryAllowlist_registeredStoreMetadata_success() {
        runWithShellPermissionIdentity {
            val data = Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.REQUEST_KEY_FILTER_PACKAGES,
                    arrayListOf(testPackage1)
                )
            }
            val request = AllowlistRequest(AllowlistManager.ALLOWLIST_ID_TEST, data)

            val metadata = Bundle().apply {
                putString(
                    AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME,
                    "Test Developer"
                )
                putString(
                    AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL,
                    "https://example.com/developer"
                )
                putBoolean(
                    AllowlistManager.METADATA_KEY_REGISTERED_STORE_IS_RESTRICTED,
                    true
                )
            }
            val pkgWithMetadata = SignedPackageWithMetadata(testPackage1, metadata)

            val responseData = Bundle().apply {
                putParcelableArrayList(
                    AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES_WITH_METADATA,
                    arrayListOf(pkgWithMetadata)
                )
            }
            val customResponse =
                AllowlistResponse(AllowlistManager.RESPONSE_STATUS_SUCCESS, responseData)

            setTestProviderResponse(context, customResponse)

            val latch = CountDownLatch(1)
            var response: AllowlistResponse? = null

            allowlistManager.queryAllowlist(request, context.mainExecutor) { resp ->
                response = resp
                latch.countDown()
            }
            assertThat(latch.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue()
            assertThat(response).isNotNull()
            assertThat(response!!.status).isEqualTo(AllowlistManager.RESPONSE_STATUS_SUCCESS)

            val returnedPackages = response!!.data.getParcelableArrayList(
                AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES_WITH_METADATA,
                SignedPackageWithMetadata::class.java
            )
            assertThat(returnedPackages).isNotNull()
            assertThat(returnedPackages!!.size).isEqualTo(1)

            val returnedPkgWithMetadata = returnedPackages[0]
            assertThat(returnedPkgWithMetadata.getSignedPackage()).isEqualTo(testPackage1)
            assertThat(
                returnedPkgWithMetadata.metadata.getString(
                    AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME
                )
            ).isEqualTo("Test Developer")
            assertThat(
                returnedPkgWithMetadata.metadata.getString(
                    AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL
                )
            ).isEqualTo("https://example.com/developer")
            assertThat(
                returnedPkgWithMetadata.metadata.getBoolean(
                    AllowlistManager.METADATA_KEY_REGISTERED_STORE_IS_RESTRICTED,
                    false
                )
            ).isTrue()
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testSignedPackageWithMetadata_equalsAndHashCode() {
        val metadata1 = Bundle().apply { putString("key", "value") }
        val metadata2 = Bundle().apply { putString("key", "value") }
        val metadata3 = Bundle().apply { putString("key", "different") }

        val pkg1 = SignedPackageWithMetadata(testPackage1, metadata1)
        val pkg2 = SignedPackageWithMetadata(testPackage1, metadata2)
        val pkg3 = SignedPackageWithMetadata(testPackage1, metadata3)
        val pkg4 = SignedPackageWithMetadata(testPackage2, metadata1)

        assertThat(pkg1).isEqualTo(pkg2)
        assertThat(pkg1.hashCode()).isEqualTo(pkg2.hashCode())

        assertThat(pkg1).isNotEqualTo(pkg3)
        assertThat(pkg1).isNotEqualTo(pkg4)
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testSignedPackageWithMetadataMultiMap_equalsAndHashCode() {
        val metadata = Bundle().apply { putString("key", "value") }
        val pkg1 = SignedPackageWithMetadata(testPackage1, metadata)
        val pkg2 = SignedPackageWithMetadata(testPackage2, metadata)

        val map1 = SignedPackageWithMetadataMultiMap(mapOf(pkg1 to listOf(pkg2)))
        val map2 = SignedPackageWithMetadataMultiMap(mapOf(pkg1 to listOf(pkg2)))
        val map3 = SignedPackageWithMetadataMultiMap(mapOf(pkg1 to listOf()))

        assertThat(map1).isEqualTo(map2)
        assertThat(map1.hashCode()).isEqualTo(map2.hashCode())
        assertThat(map1).isNotEqualTo(map3)
    }

    @ApiTest(
        apis = [
            "android.os.allowlist.AllowlistManager#ALLOWLIST_ID_COMPUTER_CONTROL_INTERACTOR",
            "android.os.allowlist.AllowlistManager#ALLOWLIST_ID_COMPUTER_CONTROL_DENIED_TARGETS",
            "android.os.allowlist.AllowlistManager#ALLOWLIST_ID_REGISTERED_STORE"
        ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testAllowlistId_V2Changes_constants() {
        assertThat(AllowlistManager.ALLOWLIST_ID_COMPUTER_CONTROL_INTERACTOR)
            .isEqualTo(4)
        assertThat(AllowlistManager.ALLOWLIST_ID_COMPUTER_CONTROL_DENIED_TARGETS)
            .isEqualTo(5)
        assertThat(AllowlistManager.ALLOWLIST_ID_REGISTERED_STORE)
            .isEqualTo(6)
    }

    @ApiTest(
        apis = [
            "android.os.allowlist.AllowlistManager#METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED",
            "android.os.allowlist.AllowlistManager#METADATA_KEY_APP_FUNCTION_TYPE_PREINSTALLED",
            "android.os.allowlist."
            + "AllowlistManager#METADATA_KEY_COMPUTER_CONTROL_EXPIRATION_TIME_MILLIS",
            "android.os.allowlist.AllowlistManager#METADATA_KEY_COMPUTER_CONTROL_TYPE_DEVELOPMENT",
            "android.os.allowlist.AllowlistManager#METADATA_KEY_COMPUTER_CONTROL_TYPE_DOWNLOADED",
            "android.os.allowlist.AllowlistManager#METADATA_KEY_COMPUTER_CONTROL_TYPE_PREINSTALLED",
            "android.os.allowlist.AllowlistManager#METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME",
            "android.os.allowlist.AllowlistManager#METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL",
            "android.os.allowlist.AllowlistManager#METADATA_KEY_REGISTERED_STORE_IS_RESTRICTED",
            "android.os.allowlist.AllowlistManager#RESPONSE_KEY_ALLOWED_PACKAGES_WITH_METADATA",
            "android.os.allowlist."
            + "AllowlistManager#RESPONSE_KEY_ALLOWED_PACKAGE_WITH_METADATA_MULTI_MAP"
        ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testEntryLevelMetadataKeys_constants() {
        // These metadata keys should always remain for backward compatibility.
        assertThat(AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED)
            .isEqualTo("android.allowlist.metadata.key.APP_FUNCTION_TYPE_DOWNLOADED")
        assertThat(AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_PREINSTALLED)
            .isEqualTo("android.allowlist.metadata.key.APP_FUNCTION_TYPE_PREINSTALLED")

        assertThat(AllowlistManager.METADATA_KEY_COMPUTER_CONTROL_EXPIRATION_TIME_MILLIS)
            .isEqualTo("android.allowlist.metadata.key.COMPUTER_CONTROL_EXPIRATION_TIME_MILLIS")
        assertThat(AllowlistManager.METADATA_KEY_COMPUTER_CONTROL_TYPE_DEVELOPMENT)
            .isEqualTo("android.allowlist.metadata.key.COMPUTER_CONTROL_TYPE_DEVELOPMENT")
        assertThat(AllowlistManager.METADATA_KEY_COMPUTER_CONTROL_TYPE_DOWNLOADED)
            .isEqualTo("android.allowlist.metadata.key.COMPUTER_CONTROL_TYPE_DOWNLOADED")
        assertThat(AllowlistManager.METADATA_KEY_COMPUTER_CONTROL_TYPE_PREINSTALLED)
            .isEqualTo("android.allowlist.metadata.key.COMPUTER_CONTROL_TYPE_PREINSTALLED")

        assertThat(AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_NAME)
            .isEqualTo("android.allowlist.metadata.key.REGISTERED_STORE_DEVELOPER_NAME")
        assertThat(AllowlistManager.METADATA_KEY_REGISTERED_STORE_DEVELOPER_URL)
            .isEqualTo("android.allowlist.metadata.key.REGISTERED_STORE_DEVELOPER_URL")
        assertThat(AllowlistManager.METADATA_KEY_REGISTERED_STORE_IS_RESTRICTED)
            .isEqualTo("android.allowlist.metadata.key.REGISTERED_STORE_IS_RESTRICTED")

        assertThat(AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGES_WITH_METADATA)
            .isEqualTo("android.allowlist.response.key.ALLOWED_PACKAGES_WITH_METADATA")
        assertThat(AllowlistManager.RESPONSE_KEY_ALLOWED_PACKAGE_WITH_METADATA_MULTI_MAP)
            .isEqualTo("android.allowlist.response.key.ALLOWED_PACKAGE_WITH_METADATA_MULTI_MAP")
    }

    @ApiTest(
        apis = [
            "android.os.allowlist.AllowlistManager#REQUEST_KEY_USER",
        ]
    )
    @Test
    @RequiresFlagsEnabled(FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun testRequestKeys_constants() {
        assertThat(AllowlistManager.REQUEST_KEY_USER)
            .isEqualTo("android.allowlist.request.key.USER")
    }
}
