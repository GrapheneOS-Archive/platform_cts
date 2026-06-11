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
import android.app.contentsafety.ContentClassificationResult
import android.app.contentsafety.flags.Flags
import android.content.LocusId
import android.os.OutcomeReceiver
import com.android.bedstead.enterprise.annotations.EnsureHasDeviceOwner
import com.android.bedstead.enterprise.annotations.EnsureHasDevicePolicyManagerRoleHolder
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.compatibility.common.util.ApiTest
import com.android.eventlib.EventLogs
import com.android.eventlib.truth.EventLogsSubject.assertThat
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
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
        withContentRestrictionApps(count = 1) { (app) ->
            val events = app.events()

            val locusId = LocusId("test_locus")
            val content = ClassifiableContent.Builder(locusId, "text/plain").build()

            val resultLatch = CountDownLatch(1)
            val classificationResult = AtomicReference<ContentClassificationResult>()
            val classificationError = AtomicReference<Exception>()

            contentSafetyManager.requestContentClassification(
                content,
                Executors.newSingleThreadExecutor(),
                object : OutcomeReceiver<ContentClassificationResult, Exception> {
                    override fun onResult(result: ContentClassificationResult) {
                        classificationResult.set(result)
                        resultLatch.countDown()
                    }

                    override fun onError(error: Exception) {
                        classificationError.set(error)
                        resultLatch.countDown()
                    }
                },
            )

            assertThat(resultLatch.await(TIMEOUT_SEC, TimeUnit.SECONDS)).isTrue()
            assertThat(classificationResult.get()).isNotNull()
            assertThat(classificationResult.get().type)
                .isEqualTo(ContentClassificationResult.TYPE_UNCLASSIFIED)
            assertThat(classificationError.get()).isNull()

            assertThat(events.serviceBound()).eventOccurred()
            assertThat(events.classifyContent()).eventOccurred()
        }
    }
}
