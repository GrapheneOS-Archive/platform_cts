/*
 * Copyright (C) 2024 The Android Open Source Project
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

import static android.graphics.pdf.cts.module.Utils.A4_HEIGHT_PTS;
import static android.graphics.pdf.cts.module.Utils.A4_PORTRAIT;
import static android.graphics.pdf.cts.module.Utils.A4_WIDTH_PTS;
import static android.graphics.pdf.cts.module.Utils.renderAndCompare;
import static android.graphics.pdf.cts.module.Utils.renderPreVAndCompare;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.PdfRenderer.Page;
import android.graphics.pdf.PdfRendererPreV;
import android.graphics.pdf.RenderParams;

import androidx.annotation.Nullable;
import androidx.annotation.RawRes;
import androidx.test.InstrumentationRegistry;
import androidx.test.filters.SmallTest;

import com.android.modules.utils.build.SdkLevel;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.ArrayList;
import java.util.Collection;

/**
 * Test for the {@link PdfRenderer} and {@link PdfRendererPreV}
 */
@RunWith(Parameterized.class)
public class PdfRendererTransformTest {
    private final int mWidth;
    private final int mHeight;
    private final int mDocRes;
    @Nullable
    private final Rect mClipping;
    @Nullable
    private final Matrix mTransformation;
    private final int mRenderMode;
    private Context mContext;

    public PdfRendererTransformTest(int width, int height, @RawRes int docRes,
            @Nullable Rect clipping, @Nullable Matrix transformation, int renderMode) {
        mWidth = width;
        mHeight = height;
        mDocRes = docRes;
        mClipping = clipping;
        mTransformation = transformation;
        mRenderMode = renderMode;
    }

    @Parameterized.Parameters
    public static Collection<Object[]> getParameters() {
        int[] widths = new int[]{A4_WIDTH_PTS * 3 / 4, A4_WIDTH_PTS, A4_WIDTH_PTS * 4 / 3};
        int[] heights = new int[]{A4_HEIGHT_PTS * 3 / 4, A4_HEIGHT_PTS, A4_HEIGHT_PTS * 4 / 3};
        int[] rotations = new int[]{0, 15, 90, 180};
        int[] translations = new int[]{-A4_HEIGHT_PTS / 2, 0, A4_HEIGHT_PTS / 2};
        float[] scales = {-0.5f, 0, 1, 1.5f};

        Collection<Object[]> params = new ArrayList<>();

        for (int rotation : rotations) {
            for (float scaleX : scales) {
                for (float scaleY : scales) {
                    for (int translateX : translations) {
                        for (int translateY : translations) {
                            Matrix transformation = new Matrix();
                            if (rotation != 0 || translateX != 0 || translateY != 0 || scaleX != 0
                                    || scaleY != 0) {
                                if (rotation != 0) {
                                    transformation.postRotate(rotation);
                                }

                                if (scaleX != 0 || scaleY != 0) {
                                    transformation.postScale(scaleX, scaleY);
                                }

                                if (translateX != 0 || translateY != 0) {
                                    transformation.postTranslate(translateX, translateY);
                                }
                            }

                            for (int width : widths) {
                                for (int height : heights) {
                                    params.add(new Object[]{width, height, A4_PORTRAIT, null,
                                            transformation, Page.RENDER_MODE_FOR_DISPLAY});
                                }
                            }
                        }
                    }
                }
            }
        }

        return params;
    }

    private static PdfRenderer sRendererOld;
    private static Page sPageOld;
    private static PdfRenderer sRendererNew;
    private static Page sPageNew;
    private static PdfRendererPreV sRendererPreV;
    private static PdfRendererPreV.Page sPagePreV;
    private static int sLastDocResOld = -1;
    private static int sLastDocResNew = -1;
    private static int sLastDocResPreV = -1;

    private static Page getSharedPage(int docRes, Context context, boolean useNewConstructor) throws Exception {
        if (useNewConstructor) {
            if (sRendererNew == null || sLastDocResNew != docRes) {
                if (sPageNew != null) sPageNew.close();
                if (sRendererNew != null) sRendererNew.close();
                sRendererNew = Utils.createRendererUsingNewConstructor(docRes, context,
                        Utils.SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR);
                sPageNew = sRendererNew.openPage(0);
                sLastDocResNew = docRes;
            }
            return sPageNew;
        } else {
            if (sRendererOld == null || sLastDocResOld != docRes) {
                if (sPageOld != null) sPageOld.close();
                if (sRendererOld != null) sRendererOld.close();
                sRendererOld = Utils.createRenderer(docRes, context);
                sPageOld = sRendererOld.openPage(0);
                sLastDocResOld = docRes;
            }
            return sPageOld;
        }
    }

    private static PdfRendererPreV.Page getSharedPreVPage(int docRes, Context context) throws Exception {
        if (sRendererPreV == null || sLastDocResPreV != docRes) {
            if (sPagePreV != null) sPagePreV.close();
            if (sRendererPreV != null) sRendererPreV.close();
            sRendererPreV = Utils.createPreVRenderer(docRes, context, null);
            sPagePreV = sRendererPreV.openPage(0);
            sLastDocResPreV = docRes;
        }
        return sPagePreV;
    }

    @AfterClass
    public static void tearDownClass() {
        if (sPageOld != null) {
            sPageOld.close();
            sPageOld = null;
        }
        if (sRendererOld != null) {
            sRendererOld.close();
            sRendererOld = null;
        }
        if (sPageNew != null) {
            sPageNew.close();
            sPageNew = null;
        }
        if (sRendererNew != null) {
            sRendererNew.close();
            sRendererNew = null;
        }
        if (sPagePreV != null) {
            sPagePreV.close();
            sPagePreV = null;
        }
        if (sRendererPreV != null) {
            sRendererPreV.close();
            sRendererPreV = null;
        }
        sLastDocResOld = -1;
        sLastDocResNew = -1;
        sLastDocResPreV = -1;
    }

    @Before
    public void setup() {
        mContext = InstrumentationRegistry.getTargetContext();
    }

    // Note that the size annotation refers to the "size" of each individual parameterized run,
    // and not the "full" run.
    @SmallTest
    @Test
    public void test() throws Exception {
        Page page = getSharedPage(mDocRes, mContext, false);
        Utils.renderAndCompare(page, mWidth, mHeight, mDocRes, mClipping, mTransformation, mRenderMode,
                RenderParams.FLAG_RENDER_TEXT_ANNOTATIONS, false, mContext);

        // Test's PreV API.
        PdfRendererPreV.Page preVPage = getSharedPreVPage(mDocRes, mContext);
        Utils.renderPreVAndCompare(preVPage, mWidth, mHeight, mDocRes, mClipping, mTransformation, mRenderMode,
                RenderParams.FLAG_RENDER_TEXT_ANNOTATIONS, mContext);

        if (SdkLevel.isAtLeastV()) {
            page = getSharedPage(mDocRes, mContext, true);
            Utils.renderAndCompare(page, mWidth, mHeight, mDocRes, mClipping, mTransformation, mRenderMode,
                    RenderParams.FLAG_RENDER_TEXT_ANNOTATIONS, true, mContext);
        }
    }
}
