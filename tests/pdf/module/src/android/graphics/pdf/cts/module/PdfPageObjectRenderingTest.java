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

package android.graphics.pdf.cts.module;

import static android.graphics.pdf.cts.module.Utils.assertScreenshotsAreEqual;
import static android.graphics.pdf.cts.module.Utils.createRenderer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.RenderParams;
import android.graphics.pdf.flags.Flags;
import android.os.Build;
import android.os.Environment;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.annotation.DrawableRes;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@RunWith(Parameterized.class)
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_RENDER_PAGE_OBJECT_FLAGS)
public class PdfPageObjectRenderingTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String LOCAL_DIRECTORY =
            Environment.getExternalStorageDirectory() + "/PdfPageObjectRenderingTest";

    private final Context mContext =
            InstrumentationRegistry.getInstrumentation().getTargetContext();

    private final int mGolden;
    private final int mRenderPageObjectFlags;
    private final String mTestName;

    private static final int PAGE_OBJECT_PDF = R.raw.text_path_image_page_objects;
    private static final int EXCLUDE_PATH_PAGE_OBJECT_GOLDEN = R.drawable.excludePathPageObject;
    private static final int EXCLUDE_IMAGE_PAGE_OBJECT_GOLDEN = R.drawable.imagePageObjectHidden;
    private static final int EXCLUDE_TEXT_PAGE_OBJECT_GOLDEN = R.drawable.excludeTextPageObject;
    private static final int EXCLUDE_IMAGE_AND_TEXT_GOLDEN = R.drawable.excludeImageAndText;
    private static final int EXCLUDE_PATH_AND_IMAGE_GOLDEN = R.drawable.excludePathAndImage;
    private static final int EXCLUDE_PATH_AND_TEXT_GOLDEN = R.drawable.excludePathAndText;
    private static final int NO_PAGE_OBJECT_HIDDEN_GOLDEN = R.drawable.no_page_object_hidden;
    private static final int ALL_PAGE_OBJECT_HIDDEN_GOLDEN = R.drawable.excludeAllPageObjects;

    public PdfPageObjectRenderingTest(
            String testName, @DrawableRes int goldenRes, int renderPageObjectFlags) {
        mTestName = testName;
        mGolden = goldenRes;
        mRenderPageObjectFlags = renderPageObjectFlags;
    }

    @Parameterized.Parameters
    public static Collection<Object[]> getParameters() {
        List<Object[]> parameters = new ArrayList<>();
        parameters.add(
                new Object[] {
                    "excludePathTest",
                    EXCLUDE_PATH_PAGE_OBJECT_GOLDEN,
                    RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_PATH
                });
        parameters.add(
                new Object[] {
                    "excludeImageTest",
                    EXCLUDE_IMAGE_PAGE_OBJECT_GOLDEN,
                    RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_IMAGE
                });
        parameters.add(
                new Object[] {
                    "excludeTextTest",
                    EXCLUDE_TEXT_PAGE_OBJECT_GOLDEN,
                    RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_TEXT
                });
        parameters.add(
                new Object[] {
                    "excludePathAndImageTest",
                    EXCLUDE_PATH_AND_IMAGE_GOLDEN,
                    RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_PATH
                            | RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_IMAGE
                });
        parameters.add(
                new Object[] {
                    "excludePathAndTextTest",
                    EXCLUDE_PATH_AND_TEXT_GOLDEN,
                    RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_PATH
                            | RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_TEXT
                });
        parameters.add(
                new Object[] {
                    "excludeImageAndTextTest",
                    EXCLUDE_IMAGE_AND_TEXT_GOLDEN,
                    RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_IMAGE
                            | RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_TEXT
                });
        parameters.add(
                new Object[] {
                    "excludeAllPageObjects",
                    ALL_PAGE_OBJECT_HIDDEN_GOLDEN,
                    RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_IMAGE
                            | RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_TEXT
                            | RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_PATH
                });
        parameters.add(
                new Object[] {
                    "excludeNoPageObject",
                    NO_PAGE_OBJECT_HIDDEN_GOLDEN,
                    RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_NONE
                });
        return parameters;
    }

    @Test
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    public void doNotRenderPathObjectWhenDisabled() throws Exception {
        RenderParams renderParams = createRenderParams(mRenderPageObjectFlags);
        renderAndCompare(mTestName, mGolden, renderParams);
    }

    private void renderAndCompare(String testName, int goldenRes, RenderParams renderParams)
            throws IOException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_PDF, mContext)) {
            try (PdfRenderer.Page page = renderer.openPage(0)) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                Bitmap golden =
                        BitmapFactory.decodeResource(mContext.getResources(), goldenRes, options);
                Bitmap output =
                        Bitmap.createBitmap(
                                page.getWidth(), page.getHeight(), Bitmap.Config.ARGB_8888);
                page.render(output, null, null, renderParams);
                assertScreenshotsAreEqual(golden, output, testName, LOCAL_DIRECTORY);
            }
        }
    }

    private static RenderParams createRenderParams(int renderPageObjectFlags) {
        return new RenderParams.Builder(PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                .setRenderPageObjectFlags(renderPageObjectFlags)
                .build();
    }
}
