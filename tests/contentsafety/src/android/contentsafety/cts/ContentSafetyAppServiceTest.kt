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

import android.app.contentsafety.ClassifiableContent
import android.app.contentsafety.ContentClassificationCallback
import android.app.contentsafety.ContentClassificationResult
import android.app.contentsafety.flags.Flags
import android.app.role.RoleManager.ROLE_CONTENT_SAFETY
import android.content.LocusId
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.android.bedstead.enterprise.annotations.EnsureHasDeviceOwner
import com.android.bedstead.enterprise.annotations.EnsureHasDevicePolicyManagerRoleHolder
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.nene.TestApis
import com.android.bedstead.testapp.TestAppInstance
import com.android.compatibility.common.util.ApiTest
import com.android.eventlib.EventLogs
import com.android.eventlib.truth.EventLogsSubject.assertThat
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(
    Flags.FLAG_CONTENT_RESTRICTION_API,
    android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING,
)
class ContentSafetyAppServiceTest : BaseContentSafetyTest() {

    @Before
    fun setUp() {
        EventLogs.resetLogs()
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.service.contentsafety.ContentSafetyAppService#onBind",
                "android.service.contentsafety.ContentSafetyAppService#onClassifyContent",
            ]
    )
    @EnsureHasDeviceOwner(isPrimary = true, affiliationIds = ["affiliated"])
    @EnsureHasDevicePolicyManagerRoleHolder
    fun testContentRestrictionAppService_requestContentClassification() {
        withContentRestrictionApps(count = 1) { apps ->
            val locusId = LocusId("test_locus")
            val content =
                ClassifiableContent.Builder(locusId, "text/plain")
                    .setUri(Uri.parse("content://dummy"))
                    .build()

            requestClassificationAndWait(content)
            verifyAppEvents(apps)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.service.contentsafety.ContentSafetyAppService#onBind",
                "android.service.contentsafety.ContentSafetyAppService#onClassifyContent",
            ]
    )
    @EnsureHasDeviceOwner(isPrimary = true, affiliationIds = ["affiliated"])
    @EnsureHasDevicePolicyManagerRoleHolder
    fun testContentClassification_withFile_singleApp_succeeds() {
        withContentRestrictionApps(count = 1) { apps -> classifyContentWithFile(apps) }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.service.contentsafety.ContentSafetyAppService#onBind",
                "android.service.contentsafety.ContentSafetyAppService#onClassifyContent",
            ]
    )
    @EnsureHasDeviceOwner(isPrimary = true, affiliationIds = ["affiliated"])
    @EnsureHasDevicePolicyManagerRoleHolder
    fun testContentClassification_withFile_multipleApps_succeeds() {
        withContentRestrictionApps(count = 2) { apps -> classifyContentWithFile(apps) }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.service.contentsafety.ContentSafetyAppService#onBind",
                "android.service.contentsafety.ContentSafetyAppService#onClassifyContent",
            ]
    )
    @EnsureHasDeviceOwner(isPrimary = true, affiliationIds = ["affiliated"])
    @EnsureHasDevicePolicyManagerRoleHolder
    fun testContentClassification_withPipeWritingAfterClassification_singleApp_succeeds() {
        withContentRestrictionApps(count = 1) { apps ->
            classifyContentWithPipe(apps, writeBefore = false)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.service.contentsafety.ContentSafetyAppService#onBind",
                "android.service.contentsafety.ContentSafetyAppService#onClassifyContent",
            ]
    )
    @EnsureHasDeviceOwner(isPrimary = true, affiliationIds = ["affiliated"])
    @EnsureHasDevicePolicyManagerRoleHolder
    fun testContentClassification_withPipeWritingBeforeClassification_singleApp_succeeds() {
        withContentRestrictionApps(count = 1) { apps ->
            classifyContentWithPipe(apps, writeBefore = true)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.service.contentsafety.ContentSafetyAppService#onBind",
                "android.service.contentsafety.ContentSafetyAppService#onClassifyContent",
            ]
    )
    @EnsureHasDeviceOwner(isPrimary = true, affiliationIds = ["affiliated"])
    @EnsureHasDevicePolicyManagerRoleHolder
    fun testContentClassification_withPipeWritingAfterClassification_multipleApps_succeeds() {
        withContentRestrictionApps(count = 2) { apps ->
            classifyContentWithPipe(apps, writeBefore = false)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.service.contentsafety.ContentSafetyAppService#onBind",
                "android.service.contentsafety.ContentSafetyAppService#onClassifyContent",
            ]
    )
    @EnsureHasDeviceOwner(isPrimary = true, affiliationIds = ["affiliated"])
    @EnsureHasDevicePolicyManagerRoleHolder
    fun testContentClassification_withPipeWritingBeforeClassification_multipleApps_succeeds() {
        withContentRestrictionApps(count = 2) { apps ->
            classifyContentWithPipe(apps, writeBefore = true)
        }
    }

    @Test
    @ApiTest(apis = ["android.service.contentsafety.ContentSafetyAppService#onBind"])
    @EnsureHasDeviceOwner(isPrimary = true, affiliationIds = ["affiliated"])
    @EnsureHasDevicePolicyManagerRoleHolder
    fun testRoleQualification_withoutBypass_unallowlistedAppNotGrantedRole() {
        withUnqualifiedContentSafetyApps(count = 1) { apps ->
            val targetUser = TestApis.users().instrumented().userHandle()
            val holders = roleManager.getRoleHoldersAsUser(ROLE_CONTENT_SAFETY, targetUser)
            assertThat(holders).containsNoneIn(apps.map { it.packageName() })
        }
    }

    private fun classifyContentWithFile(apps: List<TestAppInstance>) {
        val expectedData = "test_longer_data_".repeat(150)
        val tempFile =
            File.createTempFile("cts", "pfd").apply {
                deleteOnExit()
                writeText(expectedData)
            }
        val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val content =
            ClassifiableContent.Builder(LocusId("locus"), "text/plain").setData(pfd).build()

        requestClassificationAndWait(content)
        verifyAppEvents(apps, expectedBytes = expectedData)
    }

    private fun classifyContentWithPipe(apps: List<TestAppInstance>, writeBefore: Boolean) {
        val pipe = ParcelFileDescriptor.createPipe()
        if (writeBefore) {
            ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use {
                it.write("test".toByteArray())
            }
        }
        val content =
            ClassifiableContent.Builder(LocusId("locus"), "text/plain").setData(pipe[0]).build()

        requestClassificationAndWait(content) {
            pipe[0].close()
            if (!writeBefore) {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use {
                    it.write("test".toByteArray())
                }
            }
        }
        verifyAppEvents(apps, expectedBytes = "test")
    }

    private fun requestClassificationAndWait(
        content: ClassifiableContent,
        afterRequestAction: () -> Unit = {},
    ) {
        val resultLatch = CountDownLatch(1)
        val classificationResult = AtomicReference<ContentClassificationResult>()

        contentSafetyManager.requestContentClassification(
            content,
            context.mainExecutor,
            ContentClassificationCallback { result ->
                classificationResult.set(result)
                resultLatch.countDown()
            },
        )

        afterRequestAction()

        assertThat(resultLatch.await(TIMEOUT_SEC, TimeUnit.SECONDS)).isTrue()
        val result = classificationResult.get()
        assertThat(result).isNotNull()
        assertThat(result.locusId).isEqualTo(content.id)
        assertThat(result.type).isEqualTo(ContentClassificationResult.TYPE_ALLOWED)
    }

    private fun verifyAppEvents(apps: List<TestAppInstance>, expectedBytes: String? = null) {
        if (isSandboxed()) {
            // Bedstead EventLib query service cannot cross PCC Sandbox UID and data directory
            // isolation boundaries. Under PCC Sandboxing, `requestClassificationAndWait` confirms
            // that System Server bound to the service and completed classification via
            // `ContentClassificationCallback`.
            return
        }
        runBlocking {
            apps.forEachParallel { app ->
                assertThat(app.events().serviceBound()).eventOccurred()
                val event = app.events().classifyContent().poll()
                assertThat(event).isNotNull()
                if (expectedBytes != null) {
                    assertThat(event.rawBytes).isEqualTo(expectedBytes.toByteArray())
                }
            }
        }
    }
}
