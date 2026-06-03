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

package android.systemui.cts

import android.graphics.Bitmap
import android.systemui.cts.BasePaletteTest.PaletteParams
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.core.view.drawToBitmap
import com.android.compatibility.common.util.FeatureUtil
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Rule
import platform.test.screenshot.GoldenPathManager
import platform.test.screenshot.PathConfig
import platform.test.screenshot.PathElementNoContext
import platform.test.screenshot.ScreenshotAsserterConfig
import platform.test.screenshot.ScreenshotTestRule
import platform.test.screenshot.matchers.PixelPerfectMatcher

abstract class BaseComposePaletteTest(params: PaletteParams) : BasePaletteTest(params) {

    private val goldenPathManager by lazy {
        GoldenPathManager(
            appContext = mContext,
            assetsPathRelativeToBuildRoot = "cts/tests/tests/systemui/assets/",
            deviceLocalPath = outDir.path,
            pathConfig =
                PathConfig(
                    PathElementNoContext("platform", true) {
                        if (FeatureUtil.isWatch()) "wear" else "default"
                    }
                ),
        )
    }

    @get:Rule
    val screenshotTestRule by lazy { ScreenshotTestRule(goldenPathManager) }

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    protected fun assertPaletteGolden(prefix: String, table: @Composable () -> Unit) {
        val goldenName = "${prefix}_$params"
        val bitmap = generateBitmap { table() }
        assertGoldenImage(bitmap, goldenName)
    }

    protected fun generateBitmap(composable: @Composable () -> Unit): Bitmap {
        val future = CompletableFuture<Bitmap>()
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = 0.5f, fontScale = 1.0f)
            ) {
                composable()
            }
        }
        composeTestRule.runOnIdle {
            val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val composeView = content.getChildAt(0) as ComposeView
            try {
                val widthSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)

                composeView.measure(widthSpec, heightSpec)
                composeView.layout(0, 0, composeView.measuredWidth, composeView.measuredHeight)

                future.complete(composeView.drawToBitmap())
            } catch (e: Exception) {
                future.completeExceptionally(e)
            }
        }
        return future.get(5, TimeUnit.SECONDS)
    }

    protected fun assertGoldenImage(bitmap: Bitmap, goldenName: String) {
        screenshotTestRule
            .createScreenshotAsserter(
                ScreenshotAsserterConfig(
                    matcher = PixelPerfectMatcher(),
                    captureStrategy = { bitmap },
                )
            )
            .assertGoldenImage(goldenName)
    }
}
