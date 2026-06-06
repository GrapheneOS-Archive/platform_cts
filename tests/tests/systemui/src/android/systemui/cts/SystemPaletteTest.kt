/*
 * Copyright (C) 2023 The Android Open Source Project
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

import android.content.theming.ThemeStyle
import android.graphics.Color
import android.platform.test.annotations.DisabledOnRavenwood
import android.systemui.cts.BasePaletteTest.PaletteParams
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compatibility.common.util.CddTest
import com.google.ux.material.libmonet.hct.Hct
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
@DisabledOnRavenwood(reason = "Cannot instantiate Parameterized runner")
class SystemPaletteTest(params: PaletteParams) : BaseComposePaletteTest(params) {

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun testData(): Collection<PaletteParams> {
            if (!isDynamicColorSupported) {
                return listOf(PaletteParams(listOf(), ThemeStyle.TONAL_SPOT, "standard", 0.0f))
            }

            val dataList = mutableListOf<PaletteParams>()

            getSeedColors().forEach { colors ->
                STYLES.forEach { style ->
                    dataList.add(
                        PaletteParams(colors, style, "standard", 0.0f)
                    )
                }
            }
            return dataList
        }
    }

    @Test
    @CddTest(requirements = ["3.8.6/C-1-4,C-1-5,C-1-6"])
    fun testSystemPalette() {
        assertPaletteGolden("Palette") { SystemPaletteTable(params) }
    }

    // Helper methods

    @Composable
    private fun SystemPaletteTable(params: PaletteParams) {
        val seedColors = params.colors.map { ComposeColor(Color.parseColor("#$it")) }
        val titleTextColor =
            if (Hct.fromInt(seedColors.first().toArgb()).tone > 50) {
                ComposeColor.Black
            } else {
                ComposeColor.White
            }

        val headingTextStyle =
            TextStyle(
                fontSize = 24.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )

        val infoTextStyle = TextStyle(
            fontSize = 20.sp,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center
        )

        val swatchPadding = 15.dp
        val tablePadding = 20.dp

        PaletteTemplate(
            testName = "SystemPaletteTest",
            params = params,
            backgroundColor = seedColors.first(),
            textColor = titleTextColor
        ) {
            Column {
                listOf("_dark", "_light").forEach { modeSuffix ->
                    val groupBackgroundColor =
                        if (modeSuffix == "_dark") ComposeColor.DarkGray else ComposeColor.LightGray
                    Row(
                        modifier = Modifier.background(groupBackgroundColor).padding(tablePadding)
                    ) {
                        allColorRes.forEach { palette ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                palette.forEach { resId ->
                                    val resName = mContext.resources.getResourceEntryName(resId)
                                    val resourceName = "${resName}$modeSuffix"
                                    val colorValue = getColorByName(mContext, resourceName).toArgb()
                                    val colorHct = Hct.fromInt(colorValue)
                                    val parts = resName.split("_")
                                    val paletteName = parts[1]
                                    val shade = parts.last()
                                    val abbreviation =
                                        "${paletteName.first().uppercase()}${paletteName.last()}"

                                    val swatch = SwatchData(
                                        heading = "$abbreviation-$shade",
                                        info = "#${
                                            String.format(
                                                "%08x",
                                                colorValue
                                            ).uppercase()
                                        } | $colorHct",
                                        colorValue = colorValue
                                    )
                                    SwatchItem(
                                        swatch,
                                        headingTextStyle,
                                        infoTextStyle,
                                        swatchPadding,
                                        Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
