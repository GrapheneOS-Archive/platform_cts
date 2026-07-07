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

import static android.graphics.pdf.PdfRenderer.DOCUMENT_LINEARIZED_TYPE_LINEARIZED;
import static android.graphics.pdf.PdfRenderer.DOCUMENT_LINEARIZED_TYPE_NON_LINEARIZED;
import static android.graphics.pdf.component.PdfPageObjectType.IMAGE;
import static android.graphics.pdf.component.PdfPageObjectType.PATH;
import static android.graphics.pdf.component.PdfPageObjectType.TEXT;
import static android.graphics.pdf.component.PdfPageObjectType.UNKNOWN;
import static android.graphics.pdf.cts.module.Utils.A4_HEIGHT_PTS;
import static android.graphics.pdf.cts.module.Utils.A4_PORTRAIT;
import static android.graphics.pdf.cts.module.Utils.A4_WIDTH_PTS;
import static android.graphics.pdf.cts.module.Utils.A5_PORTRAIT;
import static android.graphics.pdf.cts.module.Utils.EMPTY_PDF;
import static android.graphics.pdf.cts.module.Utils.INCORRECT_LOAD_PARAMS;
import static android.graphics.pdf.cts.module.Utils.LOAD_PARAMS;
import static android.graphics.pdf.cts.module.Utils.ONE_HIGHLIGHT_ANNOTATION_ONE_FORM_WIDGET_TEXTFIELD;
import static android.graphics.pdf.cts.module.Utils.ONE_IMAGE_PAGE_OBJECT;
import static android.graphics.pdf.cts.module.Utils.ONE_PATH_ONE_IMAGE_PAGE_OBJECT;
import static android.graphics.pdf.cts.module.Utils.ONE_PATH_PAGE_OBJECT;
import static android.graphics.pdf.cts.module.Utils.ONE_STAMP_ANNOTATION;
import static android.graphics.pdf.cts.module.Utils.ONE_TEXT_PAGE_OBJECT;
import static android.graphics.pdf.cts.module.Utils.PAGE_OBJECT_OVERLAPS;
import static android.graphics.pdf.cts.module.Utils.PROTECTED_PDF;
import static android.graphics.pdf.cts.module.Utils.SAMPLE_IMAGE;
import static android.graphics.pdf.cts.module.Utils.SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR;
import static android.graphics.pdf.cts.module.Utils.SAMPLE_PDF;
import static android.graphics.pdf.cts.module.Utils.areBitmapsIdentical;
import static android.graphics.pdf.cts.module.Utils.assertSelectionBoundary;
import static android.graphics.pdf.cts.module.Utils.calculateArea;
import static android.graphics.pdf.cts.module.Utils.createRenderer;
import static android.graphics.pdf.cts.module.Utils.createRendererUsingNewConstructor;
import static android.graphics.pdf.cts.module.Utils.getFile;
import static android.graphics.pdf.cts.module.Utils.getParcelFileDescriptorFromResourceId;
import static android.graphics.pdf.cts.module.Utils.getRectBounds;
import static android.graphics.pdf.cts.module.Utils.isAcceptableError;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.PdfRenderer.Page;
import android.graphics.pdf.RenderParams;
import android.graphics.pdf.component.FreeTextAnnotation;
import android.graphics.pdf.component.HighlightAnnotation;
import android.graphics.pdf.component.PdfAnnotation;
import android.graphics.pdf.component.PdfAnnotationType;
import android.graphics.pdf.component.PdfPageImageObject;
import android.graphics.pdf.component.PdfPageObject;
import android.graphics.pdf.component.PdfPageObjectType;
import android.graphics.pdf.component.PdfPagePathObject;
import android.graphics.pdf.component.PdfPageTextObject;
import android.graphics.pdf.component.PdfPageTextObjectFont;
import android.graphics.pdf.component.StampAnnotation;
import android.graphics.pdf.content.PdfPageGotoLinkContent;
import android.graphics.pdf.flags.Flags;
import android.graphics.pdf.models.FormEditRecord;
import android.graphics.pdf.models.FormWidgetInfo;
import android.graphics.pdf.models.PageMatchBounds;
import android.graphics.pdf.models.selection.PageSelection;
import android.graphics.pdf.models.selection.SelectionBoundary;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Pair;

import androidx.test.InstrumentationRegistry;
import androidx.test.filters.SdkSuppress;
import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.modules.utils.build.SdkLevel;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * All tests for {@link PdfRenderer} beside the valid transformation parameter tests of {@link
 * PdfRenderer.Page#render}.
 */
@SmallTest
@RunWith(AndroidJUnit4.class)
public class PdfRendererTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final int A5_PORTRAIT_PRINTSCALING_DEFAULT =
            R.raw.a5_portrait_rgbb_1_6_printscaling_default;
    private static final int A5_PORTRAIT_PRINTSCALING_NONE =
            R.raw.a5_portrait_rgbb_1_6_printscaling_none;
    private static final int TWO_PAGES = R.raw.two_pages;

    private Context mContext;

    @Before
    public void setup() {
        mContext = InstrumentationRegistry.getTargetContext();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void getDocumentType_withNonLinearizedPdf() throws Exception {
        PdfRenderer renderer = createRenderer(SAMPLE_PDF, mContext);
        assertThat(renderer.getDocumentLinearizationType()).isEqualTo(
                DOCUMENT_LINEARIZED_TYPE_NON_LINEARIZED);
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void getDocumentType_withLinearizedPdf() throws Exception {
        PdfRenderer renderer = createRendererUsingNewConstructor(PROTECTED_PDF, mContext,
                LOAD_PARAMS);
        assertThat(renderer.getDocumentLinearizationType()).isEqualTo(
                DOCUMENT_LINEARIZED_TYPE_LINEARIZED);
        renderer.close();
    }

    @Test
    public void constructRendererNull() throws Exception {
        assertThrows(NullPointerException.class, () -> new PdfRenderer(null));

        if (SdkLevel.isAtLeastV()) {
            assertThrows(NullPointerException.class, () -> new PdfRenderer(null, null));
        }

    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void constructRendererWithNullLoadParams() throws Exception {
        assertThrows(NullPointerException.class,
                () -> new PdfRenderer(getParcelFileDescriptorFromResourceId(SAMPLE_PDF, mContext),
                        null));
    }

    @Test
    public void constructRendererFromNonPDF() throws Exception {
        // Open jpg as if it was a PDF
        assertThrows(IOException.class, () -> createRenderer(R.raw.testimage, mContext));

        if (SdkLevel.isAtLeastV()) {
            // assert using new constructor
            assertThrows(IOException.class,
                    () -> createRendererUsingNewConstructor(R.raw.testimage, mContext,
                            SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
        }
    }

    @Test
    public void constructRendererFromProtectedPDF() throws Exception {
        assertThrows(SecurityException.class, () -> createRenderer(PROTECTED_PDF, mContext));

        if (SdkLevel.isAtLeastV()) {
            // assert using new constructor
            assertThrows(SecurityException.class,
                    () -> createRendererUsingNewConstructor(PROTECTED_PDF, mContext,
                            INCORRECT_LOAD_PARAMS));
        }
    }

    @Test
    public void rendererRecoversAfterFailure() throws Exception {
        // Create rendered to prevent lib from being unloaded
        PdfRenderer firstRenderer = createRenderer(A4_PORTRAIT, mContext);

        assertThrows(SecurityException.class, () -> createRenderer(PROTECTED_PDF, mContext));

        // We can create new renderers after we failed to create one
        PdfRenderer renderer = createRenderer(TWO_PAGES, mContext);
        renderer.close();

        if (SdkLevel.isAtLeastV()) {
            // assert using new constructor
            PdfRenderer newRenderer = createRendererUsingNewConstructor(TWO_PAGES, mContext,
                    SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR);
            newRenderer.close();
        }

        firstRenderer.close();
    }

    @Test
    public void useRendererAfterClose() throws Exception {
        PdfRenderer renderer = createRenderer(A4_PORTRAIT, mContext);
        renderer.close();

        assertRendererAfterClose(renderer);

        if (SdkLevel.isAtLeastV()) {
            PdfRenderer newRenderer = createRendererUsingNewConstructor(A4_PORTRAIT, mContext,
                    SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR);
            newRenderer.close();

            assertRendererAfterClose(newRenderer);
        }
    }

    @Test
    public void usePageAfterClose() throws Exception {
        assertPageAfterClose(createRenderer(A4_PORTRAIT, mContext), false);

        if (SdkLevel.isAtLeastV()) {
            assertPageAfterClose(createRendererUsingNewConstructor(SAMPLE_PDF, mContext,
                    SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR), true);
        }

    }

    private void assertPageAfterClose(PdfRenderer renderer, boolean usesNewConstructor)
            throws Exception {
        PdfRenderer.Page page = renderer.openPage(0);

        Point leftPoint = new Point(275, 163);
        Point rightPoint = new Point(65, 125);
        page.close();

        // Legacy behavior: The properties are cached, hence they are still available after the page
        //                  is closed
        page.getHeight();
        page.getWidth();
        page.getIndex();

        assertThrows(IllegalStateException.class, page::close);

        if (SdkLevel.isAtLeastV()) {
            assertThrows(IllegalStateException.class, page::getLinkContents);
            assertThrows(IllegalStateException.class, page::getGotoLinks);
            assertThrows(IllegalStateException.class, page::getTextContents);
            assertThrows(IllegalStateException.class, page::getImageContents);
            assertThrows(IllegalStateException.class, () -> page.searchText("more"));
            assertThrows(IllegalStateException.class,
                    () -> page.selectContent(new SelectionBoundary(leftPoint),
                            new SelectionBoundary(rightPoint)));
        }

        if (usesNewConstructor && SdkLevel.isAtLeastV()) {
            assertThrows(IllegalStateException.class, () -> page.render(
                    Bitmap.createBitmap(A4_WIDTH_PTS, A4_HEIGHT_PTS, Bitmap.Config.ARGB_8888), null,
                    null, new RenderParams.Builder(1).build()));
        } else {
            // Legacy support. An IllegalStateException would be nice by unfortunately the legacy
            // implementation returned NullPointerException
            assertThrows(NullPointerException.class,
                    () -> page.render(null, null, null, Page.RENDER_MODE_FOR_DISPLAY));
        }
        renderer.close();
    }

    //TODO(mayankkk): Add @SdkSuppress annotation once the sdk version is finalized.
    @Test
    public void closeWithOpenPage_throwsException() throws Exception {
        if (SdkLevel.isAtLeastV()) {
            return;
        }

        PdfRenderer renderer = createRenderer(A4_PORTRAIT, mContext);
        Page page = renderer.openPage(0);

        assertThrows(IllegalStateException.class, renderer::close);

        page.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void closeNewRendererWithOpenPage_pageOpenSuccessful() throws Exception {
        PdfRenderer renderer = createRendererUsingNewConstructor(A4_PORTRAIT, mContext,
                SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR);
        Page page = renderer.openPage(0);

        // Renderer will close successfully
        renderer.close();
        // Closing page will throw exception as renderer is already closed.
        assertThrows(IllegalStateException.class, page::close);
    }

    //TODO(mayankkk): Add @SdkSuppress annotation once the sdk version is finalized.
    @Test
    public void openTwoPages_throwsError() throws Exception {
        if (SdkLevel.isAtLeastV()) {
            return;
        }

        try (PdfRenderer renderer = createRenderer(TWO_PAGES, mContext)) {
            // Cannot open two pages at once
            Page page = renderer.openPage(0);
            assertThrows(IllegalStateException.class, () -> renderer.openPage(1));

            page.close();
        }
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void openTwoPages_pagesOpensSuccessfully() throws Exception {
        try (PdfRenderer renderer = createRenderer(TWO_PAGES, mContext)) {
            // Cannot open two pages at once
            Page firstPage = renderer.openPage(0);
            // Successfully opening multiple pages.
            Page secondPage = renderer.openPage(1);

            secondPage.close();
            firstPage.close();
        }
    }

    @Test
    public void testPageCount_returnsNumberOfPages() throws Exception {
        try (PdfRenderer renderer = createRenderer(TWO_PAGES, mContext)) {
            assertEquals(2, renderer.getPageCount());
        }

        if (SdkLevel.isAtLeastV()) {
            // assert using new constructor
            try (PdfRenderer renderer = createRendererUsingNewConstructor(TWO_PAGES, mContext,
                    SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR)) {
                assertEquals(2, renderer.getPageCount());
            }
        }
    }

    @Test
    public void testOpenPage_pageOpensSuccessfully() throws Exception {
        assertOpenPage(createRenderer(TWO_PAGES, mContext));

        if (SdkLevel.isAtLeastV()) {
            assertOpenPage(createRendererUsingNewConstructor(TWO_PAGES, mContext,
                    SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
        }
    }

    @Test
    public void testPageSize() throws Exception {
        assertPageSize(createRenderer(A4_PORTRAIT, mContext));

        if (SdkLevel.isAtLeastV()) {
            assertPageSize(createRendererUsingNewConstructor(A4_PORTRAIT, mContext,
                    SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
        }
    }

    @Test
    public void testPrintScaleDefault() throws Exception {
        try (PdfRenderer renderer = createRenderer(A5_PORTRAIT, mContext)) {
            assertTrue(renderer.shouldScaleForPrinting());
        }

        if (SdkLevel.isAtLeastV()) {
            try (PdfRenderer renderer = createRendererUsingNewConstructor(A5_PORTRAIT, mContext,
                    SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR)) {
                assertTrue(renderer.shouldScaleForPrinting());
            }
        }
    }

    @Test
    public void testPrintScalePDF16Default() throws Exception {
        try (PdfRenderer renderer = createRenderer(A5_PORTRAIT_PRINTSCALING_DEFAULT, mContext)) {
            assertTrue(renderer.shouldScaleForPrinting());
        }

        if (SdkLevel.isAtLeastV()) {
            try (PdfRenderer renderer = createRendererUsingNewConstructor(
                    A5_PORTRAIT_PRINTSCALING_DEFAULT, mContext,
                    SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR)) {
                assertTrue(renderer.shouldScaleForPrinting());
            }
        }
    }

    @Test
    public void testPrintScalePDF16None() throws Exception {
        try (PdfRenderer renderer = createRenderer(A5_PORTRAIT_PRINTSCALING_NONE, mContext)) {
            assertFalse(renderer.shouldScaleForPrinting());
        }

        if (SdkLevel.isAtLeastV()) {
            try (PdfRenderer renderer = createRendererUsingNewConstructor(
                    A5_PORTRAIT_PRINTSCALING_NONE, mContext,
                    SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR)) {
                assertFalse(renderer.shouldScaleForPrinting());
            }
        }
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void getTextPdfContents_pdfWithText() throws Exception {
        assertTextPdfContents_pdfWithText(createRenderer(R.raw.sample_test, mContext));

        assertTextPdfContents_pdfWithText(
                createRendererUsingNewConstructor(R.raw.sample_test, mContext,
                        SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertTextPdfContents_pdfWithText(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(0);

        assertThat(firstPage.getTextContents().size()).isEqualTo(1);
        assertThat(firstPage.getTextContents().get(0).getText()).isEqualTo(
                "A Simple PDF File, which will be used for testing.");

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void getTextPdfContents_pdfWithTextAndImages() throws Exception {
        assertTextPdfContents_pdfWithTextAndImages(createRenderer(R.raw.alt_text, mContext));

        assertTextPdfContents_pdfWithTextAndImages(
                createRendererUsingNewConstructor(R.raw.alt_text, mContext,
                        SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertTextPdfContents_pdfWithTextAndImages(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(0);

        assertThat(firstPage.getTextContents().size()).isEqualTo(1);
        assertThat(firstPage.getTextContents().get(0).getText().lines().toList().size()).isEqualTo(
                2);
        assertThat(firstPage.getTextContents().get(0).getText().lines().toList().get(0)).isEqualTo(
                "Social Security Administration Guide:");
        assertThat(firstPage.getTextContents().get(0).getText().lines().toList().get(1)).isEqualTo(
                "Alternate text for images");

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void getImagePdfContents_pdfWithText() throws Exception {
        assertImagePdfContents_pdfWithText(createRenderer(SAMPLE_PDF, mContext));

        assertImagePdfContents_pdfWithText(createRendererUsingNewConstructor(SAMPLE_PDF, mContext,
                SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertImagePdfContents_pdfWithText(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(0);

        assertThat(firstPage.getImageContents().size()).isEqualTo(0);

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void getImagePdfContents_pdfWithAltText() throws Exception {
        assertImagePdfContents_pdfWithAltText(createRenderer(R.raw.alt_text, mContext));

        assertImagePdfContents_pdfWithAltText(
                createRendererUsingNewConstructor(R.raw.alt_text, mContext,
                        SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertImagePdfContents_pdfWithAltText(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(0);

        assertThat(firstPage.getImageContents().size()).isEqualTo(1);
        assertThat(firstPage.getImageContents().get(0).getAltText()).isEqualTo(
                "Social Security Administration Logo");

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void getPageLinks_pdfWithoutLink() throws Exception {
        assertPageLinks_pdfWithoutLink(createRenderer(R.raw.sample_links, mContext));

        assertPageLinks_pdfWithoutLink(
                createRendererUsingNewConstructor(R.raw.sample_links, mContext,
                        SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertPageLinks_pdfWithoutLink(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(1);

        assertThat(firstPage.getLinkContents().size()).isEqualTo(0);

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void getPageLinks_pdfWithLink() throws Exception {
        assertPageLinks_pdfWithLink(createRenderer(R.raw.sample_links, mContext));

        assertPageLinks_pdfWithLink(createRendererUsingNewConstructor(R.raw.sample_links, mContext,
                SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertPageLinks_pdfWithLink(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(0);

        assertThat(firstPage.getLinkContents().size()).isEqualTo(1);
        assertThat(firstPage.getLinkContents().get(0).getBounds().size()).isEqualTo(1);
        assertThat(firstPage.getLinkContents().get(0).getUri().getScheme()).isEqualTo("http");
        assertThat(firstPage.getLinkContents().get(0).getUri().getSchemeSpecificPart()).isEqualTo(
                "//www.antennahouse.com/purchase.htm");

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void searchPageText() throws Exception {
        assertSearchPageText(createRenderer(SAMPLE_PDF, mContext));

        assertSearchPageText(createRendererUsingNewConstructor(SAMPLE_PDF, mContext,
                SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertSearchPageText(PdfRenderer renderer) {

        PdfRenderer.Page firstPage = renderer.openPage(0);
        int firstPageWidth = firstPage.getWidth();
        int firstPageHeight = firstPage.getHeight();

        // Second page
        PdfRenderer.Page secondPage = renderer.openPage(1);
        int secondPageWidth = secondPage.getWidth();
        int secondPageHeight = secondPage.getHeight();

        // Third page,
        PdfRenderer.Page thirdPage = renderer.openPage(2);

        // First query, First page only contains single "simple"
        List<PageMatchBounds> firstPageRects = firstPage.searchText("simple");

        assertThat(firstPageRects.size()).isEqualTo(1);
        assertThat(firstPageRects.get(0).getBounds().size()).isEqualTo(1);
        assertThat(firstPageRects.get(0).getTextStartIndex()).isEqualTo(2);
        // the rects area should be less than the page area
        assertThat(calculateArea(firstPageRects)).isLessThan(firstPageHeight * firstPageWidth);

        // second query
        List<PageMatchBounds> secondPageRects = secondPage.searchText("more");

        assertThat(secondPageRects.size()).isEqualTo(28);
        // assert that size of all rects are 1 as more does not extend to other lines
        for (PageMatchBounds rect : secondPageRects) {
            assertThat(rect.getBounds().size()).isEqualTo(1);
        }
        // the rects area should be less than the page area
        assertThat(calculateArea(secondPageRects)).isLessThan(secondPageHeight * secondPageWidth);

        //third query assert Heading, the area should be less than the page area
        List<PageMatchBounds> thirdPageRects = thirdPage.searchText("Simple PDF File 2");

        assertThat(thirdPageRects.size()).isEqualTo(1);
        assertThat(thirdPageRects.get(0).getBounds().size()).isEqualTo(1);
        int thirdPageWidth = thirdPage.getWidth();
        int thirdPageHeight = thirdPage.getHeight();
        assertThat(calculateArea(thirdPageRects)).isLessThan(thirdPageHeight * thirdPageWidth);

        // Close all the pages.
        firstPage.close();
        secondPage.close();
        thirdPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void searchPageText_queryTextInMultipleLines() throws Exception {
        assertSearchPageText_queryTextInMultipleLines(createRenderer(SAMPLE_PDF, mContext));

        assertSearchPageText_queryTextInMultipleLines(
                createRendererUsingNewConstructor(SAMPLE_PDF, mContext,
                        SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertSearchPageText_queryTextInMultipleLines(PdfRenderer renderer) {

        PdfRenderer.Page openPage = renderer.openPage(1);
        int secondPageWidth = openPage.getWidth();
        int secondPageHeight = openPage.getHeight();

        List<PageMatchBounds> secondPageRects = openPage.searchText("more text");

        assertThat(secondPageRects.size()).isEqualTo(27);
        // assert that size of all rects are less than 3
        int count = 0;
        for (PageMatchBounds rect : secondPageRects) {
            count += rect.getBounds().size();
            assertThat(rect.getBounds().size()).isLessThan(3);
        }
        // 3 of the "More Text" are split via lines so overall count for rects should be 30
        assertThat(count).isEqualTo(30);
        // the rects area should be less than the page area
        assertThat(calculateArea(secondPageRects)).isLessThan(secondPageHeight * secondPageWidth);

        openPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void searchPageText_returnsEmptySearchResult() throws Exception {
        assertSearchPageText_returnsEmptySearchResult(createRenderer(SAMPLE_PDF, mContext));

        assertSearchPageText_returnsEmptySearchResult(
                createRendererUsingNewConstructor(SAMPLE_PDF, mContext,
                        SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertSearchPageText_returnsEmptySearchResult(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(0);

        assertThat(firstPage.searchText("z").isEmpty()).isTrue();

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void searchPageText_withNullQuery_throwsException() throws Exception {
        assertSearchPageText_withNullQuery_throwsException(createRenderer(SAMPLE_PDF, mContext));

        assertSearchPageText_withNullQuery_throwsException(
                createRendererUsingNewConstructor(SAMPLE_PDF, mContext,
                        SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertSearchPageText_withNullQuery_throwsException(PdfRenderer renderer) {
        PdfRenderer.Page openPage = renderer.openPage(1);

        assertThrows(NullPointerException.class, () -> openPage.searchText(null));
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void write_withNullDest_throwsException() throws Exception {
        assertWrite_withNullDest(createRenderer(SAMPLE_PDF, mContext));

        assertWrite_withNullDest(
                createRendererUsingNewConstructor(PROTECTED_PDF, mContext, LOAD_PARAMS));
    }

    private void assertWrite_withNullDest(PdfRenderer renderer) throws Exception {
        assertThrows(NullPointerException.class, () -> renderer.write(null, true));
    }

    //TODO: Update the test to assert pdfs.
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void write_protectedPdf_withSecurity() throws Exception {
        PdfRenderer expectedRenderer = createRendererUsingNewConstructor(PROTECTED_PDF, mContext,
                LOAD_PARAMS);
        File filePath = getFile(mContext, "Protected.pdf");
        String absolutePath = filePath.getAbsolutePath();
        ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(filePath,
                ParcelFileDescriptor.MODE_READ_WRITE);

        assert descriptor != null;
        expectedRenderer.write(descriptor, false);

        // get the file descriptor for the saved as file
        File saveAsFile = new File(absolutePath);
        ParcelFileDescriptor saveAsDescp = ParcelFileDescriptor.open(saveAsFile,
                ParcelFileDescriptor.MODE_READ_ONLY);

        // create a renderer with password for this file descriptor
        assertThat(saveAsDescp).isNotNull();
        PdfRenderer renderer = new PdfRenderer(saveAsDescp, LOAD_PARAMS);
        assertThat(renderer).isNotNull();

        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void write_withUnprotected() throws Exception {
        assertWriteWithUnprotectedPdf(createRenderer(SAMPLE_PDF, mContext), "Unprotected.pdf");

        assertWriteWithUnprotectedPdf(createRendererUsingNewConstructor(SAMPLE_PDF, mContext,
                SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR), "NewUnprotected.pdf");
    }

    private void assertWriteWithUnprotectedPdf(PdfRenderer expectedRenderer, String fileName)
            throws Exception {

        File filePath = getFile(mContext, fileName);
        String absolutePath = filePath.getAbsolutePath();
        ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(filePath,
                ParcelFileDescriptor.MODE_READ_WRITE);

        assert descriptor != null;
        expectedRenderer.write(descriptor, true);

        // get the file descriptor for the saved as file
        File saveAsFile = new File(absolutePath);
        ParcelFileDescriptor saveAsDescp = ParcelFileDescriptor.open(saveAsFile,
                ParcelFileDescriptor.MODE_READ_ONLY);

        // create a renderer without password for this file descriptor
        assertThat(saveAsDescp).isNotNull();
        PdfRenderer renderer = new PdfRenderer(saveAsDescp);
        assertSamplePdf(renderer, expectedRenderer);
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void selectPageText() throws Exception {
        assertSelectPageText(createRenderer(SAMPLE_PDF, mContext));

        assertSelectPageText(
                createRendererUsingNewConstructor(PROTECTED_PDF, mContext, LOAD_PARAMS));
    }

    private void assertSelectPageText(PdfRenderer renderer) {

        PdfRenderer.Page firstPage = renderer.openPage(1);

        Point point = new Point(77, 104);
        SelectionBoundary start = new SelectionBoundary(point);
        SelectionBoundary stop = new SelectionBoundary(point);
        // first query
        PageSelection firstTextSelection = firstPage.selectContent(start, stop);
        // second query
        Point leftPoint = new Point(93, 139);
        Point rightPoint = new Point(147, 139);
        PageSelection secondTextSelection = firstPage.selectContent(
                new SelectionBoundary(leftPoint), new SelectionBoundary(rightPoint));

        // first selected text is: "this"
        assertThat(firstTextSelection.getPage()).isEqualTo(1);
        assertSelectionBoundary(firstTextSelection.getStart(), -1, new Point(72, 103));
        assertSelectionBoundary(firstTextSelection.getStop(), -1, new Point(91, 103));
        assertPageSelection(firstTextSelection, 1, 1);
        assertThat(firstTextSelection.getSelectedTextContents().get(0).getText()).isEqualTo("This");
        // assert second selected content
        assertPageSelection(secondTextSelection, 1, 1);
        assertThat(secondTextSelection.getSelectedTextContents().get(0).getText()).isEqualTo(
                "And more te");

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void selectPageText_textSpreadAcrossMultipleLines() throws Exception {
        assertSelectPageText_textSpreadAcrossMultipleLines(createRenderer(SAMPLE_PDF, mContext));

        assertSelectPageText_textSpreadAcrossMultipleLines(
                createRendererUsingNewConstructor(PROTECTED_PDF, mContext, LOAD_PARAMS));

    }

    private void assertSelectPageText_textSpreadAcrossMultipleLines(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(1);

        Point leftPoint = new Point(93, 139);
        Point rightPoint = new Point(135, 168);
        PageSelection textSelection = firstPage.selectContent(new SelectionBoundary(leftPoint),
                new SelectionBoundary(rightPoint));

        assertPageSelection(textSelection, 2, 1);
        assertThat(textSelection.getPage()).isEqualTo(1);
        assertSelectionBoundary(textSelection.getStart(), -1, new Point(93, 139));
        assertSelectionBoundary(textSelection.getStop(), -1, new Point(135, 163));
        assertThat(textSelection.getSelectedTextContents().get(
                0).getText().lines().toList().size()).isEqualTo(2);
        assertThat(textSelection.getSelectedTextContents().get(0).getText().lines().toList().get(
                0)).isEqualTo("And more text. And more text. And more text. ");
        assertThat(textSelection.getSelectedTextContents().get(0).getText().lines().toList().get(
                1)).isEqualTo(" And more text");

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void selectPageText_rightToLeft() throws Exception {
        assertSelectPageText_rightToLeft(createRenderer(SAMPLE_PDF, mContext));

        assertSelectPageText_rightToLeft(
                createRendererUsingNewConstructor(PROTECTED_PDF, mContext, LOAD_PARAMS));
    }

    private void assertSelectPageText_rightToLeft(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(1);

        Point leftPoint = new Point(275, 163);
        Point rightPoint = new Point(65, 125);
        PageSelection fourthTextSelection = firstPage.selectContent(
                new SelectionBoundary(leftPoint), new SelectionBoundary(rightPoint));

        assertPageSelection(fourthTextSelection, 3, 1);
        assertThat(fourthTextSelection.getPage()).isEqualTo(1);
        assertSelectionBoundary(fourthTextSelection.getStart(), -1, new Point(71, 127));
        assertSelectionBoundary(fourthTextSelection.getStop(), -1, new Point(275, 163));
        assertThat(fourthTextSelection.getSelectedTextContents().get(
                0).getText().lines().toList().get(0)).isEqualTo(
                "just for use in the Virtual Mechanics tutorials. More text. And more ");
        assertThat(fourthTextSelection.getSelectedTextContents().get(
                0).getText().lines().toList().get(1)).isEqualTo(
                " text. And more text. And more text. And more text. ");
        assertThat(fourthTextSelection.getSelectedTextContents().get(
                0).getText().lines().toList().get(2)).isEqualTo(
                " And more text. And more text. And more text. ");

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void selectPageText_withCharIndex() throws Exception {
        assertSelectPageText_withCharIndex(createRenderer(SAMPLE_PDF, mContext));

        assertSelectPageText_withCharIndex(
                createRendererUsingNewConstructor(PROTECTED_PDF, mContext, LOAD_PARAMS));

    }

    private void assertSelectPageText_withCharIndex(PdfRenderer renderer) {
        PdfRenderer.Page page = renderer.openPage(0);

        Point rightPoint = new Point(225, 168);
        PageSelection pageSelection = page.selectContent(new SelectionBoundary(2),
                new SelectionBoundary(rightPoint));

        assertThat(pageSelection.getPage()).isEqualTo(0);
        assertSelectionBoundary(pageSelection.getStart(), -1, new Point(71, 52));
        assertSelectionBoundary(pageSelection.getStop(), -1, new Point(225, 52));

        assertThat(pageSelection.getSelectedTextContents().get(0).getText()).isEqualTo(
                "Simple PDF File, which will be ");
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void renderPage_withNullParams_throwsException() throws Exception {
        try (PdfRenderer renderer = createRendererUsingNewConstructor(A4_PORTRAIT, mContext,
                SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR);
             PdfRenderer.Page page = renderer.openPage(0)) {
            assertThrows(NullPointerException.class, () -> page.render(
                    Bitmap.createBitmap(A4_WIDTH_PTS, A4_HEIGHT_PTS, Bitmap.Config.ARGB_8888), null,
                    null, null));
        }
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void selectPageText_emptySpace() throws Exception {
        assertSelectPageText_emptySpace(createRenderer(SAMPLE_PDF, mContext));

        assertSelectPageText_emptySpace(
                createRendererUsingNewConstructor(PROTECTED_PDF, mContext, LOAD_PARAMS));
    }

    private void assertSelectPageText_emptySpace(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(1);

        Point leftPoint = new Point(157, 330);
        Point rightPoint = new Point(157, 330);
        PageSelection pageSelection = firstPage.selectContent(new SelectionBoundary(leftPoint),
                new SelectionBoundary(rightPoint));

        assertThat(pageSelection).isNull();

        firstPage.close();
        renderer.close();
    }


    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void selectPageText_withOutRightBoundary_throwsException() throws Exception {
        assertSelectPageText_withoutRightBoundary(createRenderer(SAMPLE_PDF, mContext));

        assertSelectPageText_withoutRightBoundary(
                createRendererUsingNewConstructor(PROTECTED_PDF, mContext, LOAD_PARAMS));
    }

    private void assertSelectPageText_withoutRightBoundary(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(1);

        Point point = new Point(157, 330);
        assertThrows(NullPointerException.class,
                () -> firstPage.selectContent(new SelectionBoundary(point), null));
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void selectPageText_withOutStopBoundary_throwsException() throws Exception {
        assertSelectPageText_withoutLeftBoundary(createRenderer(SAMPLE_PDF, mContext));

        assertSelectPageText_withoutLeftBoundary(
                createRendererUsingNewConstructor(PROTECTED_PDF, mContext, LOAD_PARAMS));
    }

    private void assertSelectPageText_withoutLeftBoundary(PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(1);


        Point rightPoint = new Point(157, 330);
        assertThrows(NullPointerException.class,
                () -> firstPage.selectContent(null, new SelectionBoundary(rightPoint)));
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void selectPageText_rightPointMovingTowardsLeft_returnsMultipleSelectedObjects()
            throws Exception {
        assertSelectPageText_rightPointMovingTowardsLeft_returnsMultipleSelectedObjects(
                createRendererUsingNewConstructor(PROTECTED_PDF, mContext, LOAD_PARAMS));

        assertSelectPageText_rightPointMovingTowardsLeft_returnsMultipleSelectedObjects(
                createRenderer(SAMPLE_PDF, mContext));
    }

    private void assertSelectPageText_rightPointMovingTowardsLeft_returnsMultipleSelectedObjects(
            PdfRenderer renderer) {
        PdfRenderer.Page firstPage = renderer.openPage(1);

        Point leftPoint = new Point(244, 70);
        int rightPointXCoordinate = 284;
        int rightAndLeftPointXCoordinateDifference = 40;
        int emptyAreaXCoordinateDifferenceFromRightCoordinate = 35;

        // We are moving the right point towards the left point by a margin of 5.
        // Note: Tha margin can be any whole number except 0.
        for (int i = 0; i <= rightAndLeftPointXCoordinateDifference; i += 5) {
            Point nextRightPoint = new Point(rightPointXCoordinate - i, 70);

            PageSelection pageSelection = firstPage.selectContent(new SelectionBoundary(leftPoint),
                    new SelectionBoundary(nextRightPoint));

            if (i == emptyAreaXCoordinateDifferenceFromRightCoordinate) {
                // This is the point where the selected area between the boundaries is empty.
                assertThat(pageSelection).isNull();
            } else {
                assertThat(pageSelection).isNotNull();
            }
        }

        firstPage.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void getPageGotoLinks_pageWithoutGotoLink() throws Exception {
        assertPageGotoLinks_pageWithoutGotoLink(createRenderer(SAMPLE_PDF, mContext));

        assertPageGotoLinks_pageWithoutGotoLink(
                createRendererUsingNewConstructor(SAMPLE_PDF, mContext,
                        SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    private void assertPageGotoLinks_pageWithoutGotoLink(PdfRenderer renderer) {
        PdfRenderer.Page page = renderer.openPage(0);

        assertThat(page.getGotoLinks()).isEmpty();

        page.close();
        renderer.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void getPageGotoLinks_pageWithGotoLink() throws Exception {
        assertPageGotoLinks_pageWithGotoLink(createRenderer(R.raw.sample_links, mContext));

        assertPageGotoLinks_pageWithGotoLink(
                createRendererUsingNewConstructor(
                        R.raw.sample_links,
                        mContext,
                        SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR));
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testGetPdfPageAnnotations_pdfWithNoAnnotation() throws Exception {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            assertThat(firstPage.getPageAnnotations().size()).isEqualTo(0);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testGetPdfPageAnnotations_pdfWithStampAnnotation() throws Exception {
        try (PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
            assertThat(annotations.size()).isEqualTo(1);
            assertThat(annotations.get(0).second).isNotNull();
            assertThat(annotations.get(0).second.getPdfAnnotationType())
                    .isEqualTo(PdfAnnotationType.STAMP);
            StampAnnotation stampAnnotation = (StampAnnotation) annotations.get(0).second;
            List<PdfPageObject> pageObjects = stampAnnotation.getObjects();
            assertThat(pageObjects.size()).isEqualTo(2);
            assertThat(pageObjects.get(0).getPdfObjectType()).isEqualTo(IMAGE);
            assertThat(pageObjects.get(1).getPdfObjectType()).isEqualTo(PdfPageObjectType.PATH);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testGetPdfPageAnnotations_pdfWithHighlightAnnotation() throws Exception {
        try (PdfRenderer renderer = createRenderer(R.raw.one_highlight_annotation, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
            assertThat(annotations.size()).isEqualTo(1);
            assertThat(annotations.get(0).second).isNotNull();
            assertThat(annotations.get(0).second.getPdfAnnotationType())
                    .isEqualTo(PdfAnnotationType.HIGHLIGHT);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void getFreeTextAnnotation() throws IOException {
        try (PdfRenderer renderer = createRenderer(R.raw.free_text_annotation, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            List<Pair<Integer, PdfAnnotation>> pdfAnnotations = firstPage.getPageAnnotations();
            assertThat(pdfAnnotations).hasSize(1);
            assertThat(pdfAnnotations.get(0).first).isEqualTo(0);
            FreeTextAnnotation freeTextAnnotation =
                    (FreeTextAnnotation) pdfAnnotations.get(0).second;
            assertThat(freeTextAnnotation.getTextContent()).isEqualTo("Freetext annotation");
            assertThat(freeTextAnnotation.getTextColor()).isEqualTo(Color.BLACK);
            assertThat(freeTextAnnotation.getBackgroundColor()).isEqualTo(Color.RED);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testAddPdfHighlightAnnotation() throws Exception {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<RectF> bounds = new ArrayList<>();
            bounds.add(new RectF(10, 20, 30, 40));
            HighlightAnnotation highlightAnnotation = new HighlightAnnotation(bounds);
            highlightAnnotation.setColor(Color.GREEN);

            int id = firstPage.addPageAnnotation(highlightAnnotation);
            assertThat(id).isEqualTo(0);

            List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
            assertThat(annotations.size()).isEqualTo(1);
            assertThat(annotations.get(0).second).isNotNull();
            assertThat(annotations.get(0).second.getPdfAnnotationType())
                    .isEqualTo(PdfAnnotationType.HIGHLIGHT);
            HighlightAnnotation addedHighlightAnnotation =
                    (HighlightAnnotation) annotations.get(0).second;
            assertThat(addedHighlightAnnotation.getBoundsList()).isEqualTo(bounds);
            assertThat(highlightAnnotation.getColor()).isEqualTo(Color.GREEN);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testAddFreeTextAnnotation() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            // Create a FreeTextAnnotation Instance and set the properties.
            RectF bounds = new RectF(10, 20, 30, 40);
            String textContent = "FreeText Annotation Test こんにちは";
            FreeTextAnnotation freeTextAnnotation = new FreeTextAnnotation(bounds, textContent);
            freeTextAnnotation.setTextColor(Color.GRAY);
            freeTextAnnotation.setBackgroundColor(Color.BLUE);
            // Add FreeTextAnnotation
            firstPage.addPageAnnotation(freeTextAnnotation);
            assertThat(firstPage.getPageAnnotations()).hasSize(1);
            // Assert properties of added annotation.
            FreeTextAnnotation addedFreeTextAnnotation =
                    (FreeTextAnnotation) firstPage.getPageAnnotations().get(0).second;
            assertThat(addedFreeTextAnnotation.getTextContent()).isEqualTo(textContent);
            assertThat(addedFreeTextAnnotation.getTextColor()).isEqualTo(Color.GRAY);
            assertThat(addedFreeTextAnnotation.getBackgroundColor()).isEqualTo(Color.BLUE);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testUpdateFreeTextAnnotation() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            RectF bounds = new RectF(10, 20, 30, 40);
            String textContent = "FreeText Annotation Test こんにちは";
            FreeTextAnnotation freeTextAnnotation = new FreeTextAnnotation(bounds, textContent);
            freeTextAnnotation.setTextColor(Color.GRAY);
            freeTextAnnotation.setBackgroundColor(Color.DKGRAY);

            firstPage.addPageAnnotation(freeTextAnnotation);
            assertThat(firstPage.getPageAnnotations()).hasSize(1);
            FreeTextAnnotation addedFreeTextAnnotation =
                    (FreeTextAnnotation) firstPage.getPageAnnotations().get(0).second;

            int oldId = firstPage.getPageAnnotations().get(0).first;
            String newTextContent = "Bye World.";
            addedFreeTextAnnotation.setTextContent(newTextContent);
            addedFreeTextAnnotation.setTextColor(Color.RED);
            addedFreeTextAnnotation.setBackgroundColor(Color.BLUE);
            boolean result = firstPage.updatePageAnnotation(oldId, addedFreeTextAnnotation);
            assertThat(result).isTrue();

            FreeTextAnnotation updatedFreeTextAnnotation =
                    (FreeTextAnnotation) firstPage.getPageAnnotations().get(0).second;
            assertThat(updatedFreeTextAnnotation.getTextContent()).isEqualTo(newTextContent);
            assertThat(updatedFreeTextAnnotation.getTextColor()).isEqualTo(Color.RED);
            assertThat(updatedFreeTextAnnotation.getBackgroundColor()).isEqualTo(Color.BLUE);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testGetAddUpdateRemovePageAnnotation_afterPageClosure() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext)) {
            int id1;
            int id2;
            try (PdfRenderer.Page firstPage = renderer.openPage(0)) {
                List<RectF> bounds1 = new ArrayList<>();
                bounds1.add(new RectF(10, 20, 30, 40));
                HighlightAnnotation annotation1 = new HighlightAnnotation(bounds1);
                annotation1.setColor(Color.GREEN);
                id1 = firstPage.addPageAnnotation(annotation1);
                assertThat(id1).isEqualTo(0);

                List<RectF> bounds2 = new ArrayList<>();
                bounds2.add(new RectF(50, 60, 70, 80));
                HighlightAnnotation annotation2 = new HighlightAnnotation(bounds2);
                annotation2.setColor(Color.YELLOW);
                id2 = firstPage.addPageAnnotation(annotation2);
                assertThat(id2).isEqualTo(1);

                List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
                assertThat(annotations).hasSize(2);
                assertThat(annotations.get(0).first).isEqualTo(0);
                assertThat(annotations.get(1).first).isEqualTo(1);

                annotation1.setColor(Color.RED);
                boolean updateResult = firstPage.updatePageAnnotation(id1, annotation1);
                assertThat(updateResult).isTrue();

                annotations = firstPage.getPageAnnotations();
                assertThat(annotations).hasSize(2);
                assertThat(annotations.get(0).first).isEqualTo(0);
                assertThat(annotations.get(1).first).isEqualTo(1);

                firstPage.removePageAnnotation(id1);
                annotations = firstPage.getPageAnnotations();
                assertThat(annotations).hasSize(1);
                assertThat(annotations.get(0).first).isEqualTo(1);
            }

            try (PdfRenderer.Page reOpenedPage = renderer.openPage(0)) {
                List<Pair<Integer, PdfAnnotation>> annotations = reOpenedPage.getPageAnnotations();
                assertThat(annotations).hasSize(1);
                assertThat(annotations.get(0).first).isEqualTo(1);

                List<RectF> bounds3 = new ArrayList<>();
                bounds3.add(new RectF(90, 100, 110, 120));
                HighlightAnnotation annotation3 = new HighlightAnnotation(bounds3);
                annotation3.setColor(Color.BLUE);
                int id3 = reOpenedPage.addPageAnnotation(annotation3);
                assertThat(id3).isEqualTo(2);

                annotations = reOpenedPage.getPageAnnotations();
                assertThat(annotations).hasSize(2);
                assertThat(annotations.get(0).first).isEqualTo(1);
                assertThat(annotations.get(1).first).isEqualTo(2);
            }
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testAnnotationIdsShift_afterDocumentClosure() throws Exception {
        File filePath = getFile(mContext, "TestAnnotationShift.pdf");
        String absolutePath = filePath.getAbsolutePath();

        try (ParcelFileDescriptor descriptor =
                        ParcelFileDescriptor.open(filePath, ParcelFileDescriptor.MODE_READ_WRITE);
                PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext)) {
            assertNotNull(descriptor);
            try (PdfRenderer.Page firstPage = renderer.openPage(0)) {
                List<RectF> bounds1 = new ArrayList<>();
                bounds1.add(new RectF(10, 20, 30, 40));
                HighlightAnnotation annotation1 = new HighlightAnnotation(bounds1);
                int id1 = firstPage.addPageAnnotation(annotation1);
                assertThat(id1).isEqualTo(0);

                List<RectF> bounds2 = new ArrayList<>();
                bounds2.add(new RectF(50, 60, 70, 80));
                HighlightAnnotation annotation2 = new HighlightAnnotation(bounds2);
                int id2 = firstPage.addPageAnnotation(annotation2);
                assertThat(id2).isEqualTo(1);

                firstPage.removePageAnnotation(id1);

                List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
                assertThat(annotations).hasSize(1);
                assertThat(annotations.get(0).first).isEqualTo(1);
            }
            renderer.write(descriptor, false);
        }

        File savedFile = new File(absolutePath);
        try (ParcelFileDescriptor savedDesc =
                        ParcelFileDescriptor.open(savedFile, ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer reOpenedRenderer = new PdfRenderer(savedDesc)) {
            try (PdfRenderer.Page page = reOpenedRenderer.openPage(0)) {
                List<Pair<Integer, PdfAnnotation>> annotations = page.getPageAnnotations();
                assertThat(annotations).hasSize(1);
                assertThat(annotations.get(0).first).isEqualTo(0);
            }
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testRemoveHighlightAnnotation_oneHighlightAnnotation() throws IOException {
        try (PdfRenderer renderer = createRenderer(R.raw.one_highlight_annotation, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
            assertThat(annotations.size()).isEqualTo(1);
            firstPage.removePageAnnotation(annotations.get(0).first);
            assertThat(firstPage.getPageAnnotations().size()).isEqualTo(0);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testRemoveHighlightAnnotationAfterAdding() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<RectF> bounds = new ArrayList<>();
            bounds.add(new RectF(10, 20, 30, 40));
            HighlightAnnotation highlightAnnotation = new HighlightAnnotation(bounds);
            highlightAnnotation.setColor(Color.GREEN);

            int id = firstPage.addPageAnnotation(highlightAnnotation);
            assertThat(id).isEqualTo(0);

            List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
            assertThat(annotations.size()).isEqualTo(1);
            assertThat(annotations.get(0).first).isEqualTo(0);

            firstPage.removePageAnnotation(annotations.get(0).first);
            assertThat(firstPage.getPageAnnotations().size()).isEqualTo(0);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testAddStampAnnotation() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            RectF bounds = new RectF(0, 0, 200, 200);
            StampAnnotation stampAnnotation = new StampAnnotation(bounds);
            // Create a ImagePageObject
            Bitmap bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888);
            PdfPageImageObject imagePageObject = new PdfPageImageObject(bitmap);
            stampAnnotation.addObject(imagePageObject);
            stampAnnotation.addObject(createSamplePdfPagePathObject());

            int id = firstPage.addPageAnnotation(stampAnnotation);
            assertThat(id).isEqualTo(0);

            List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
            assertThat(annotations.size()).isEqualTo(1);
            assertThat(annotations.get(0).second.getPdfAnnotationType())
                    .isEqualTo(PdfAnnotationType.STAMP);

            StampAnnotation addedStampAnnotation = (StampAnnotation) annotations.get(0).second;
            assertThat(addedStampAnnotation.getBounds()).isEqualTo(bounds);

            List<PdfPageObject> stampAnnotationObjects = addedStampAnnotation.getObjects();
            assertThat(stampAnnotationObjects.size()).isEqualTo(2);
            assertThat(stampAnnotationObjects.get(0).getPdfObjectType()).isEqualTo(IMAGE);
            assertThat(stampAnnotationObjects.get(1).getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.PATH);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testRemoveStampAnnotation() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
            assertThat(annotations.size()).isEqualTo(1);
            int stampAnnotationId = annotations.get(0).first;
            firstPage.removePageAnnotation(stampAnnotationId);
            assertThat(firstPage.getPageAnnotations().size()).isEqualTo(0);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    public void testUpdateStampAnnotation() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
            int stampAnnotationId = annotations.get(0).first;
            StampAnnotation stampAnnotation = (StampAnnotation) annotations.get(0).second;
            List<PdfPageObject> pageObjects = stampAnnotation.getObjects();
            assertThat(pageObjects).hasSize(2);

            assertThat(pageObjects.get(0).getPdfObjectType()).isEqualTo(IMAGE);
            assertThat(pageObjects.get(1).getPdfObjectType()).isEqualTo(PdfPageObjectType.PATH);

            // Remove 1st object i.e. image object
            stampAnnotation.removeObject(0);

            // Update the path object
            PdfPagePathObject pathObject = (PdfPagePathObject) stampAnnotation.getObjects().get(0);
            pathObject.setStrokeColor(Color.RED);

            // Remove the older path object and the updated one
            stampAnnotation.removeObject(0);
            stampAnnotation.addObject(pathObject);

            firstPage.updatePageAnnotation(stampAnnotationId, stampAnnotation);

            annotations = firstPage.getPageAnnotations();
            StampAnnotation updatedStampAnnotation = (StampAnnotation) annotations.get(0).second;

            // check that the updated stamp annotation has one object which is a path object with
            // stroke color blue
            assertThat(updatedStampAnnotation.getObjects()).hasSize(1);
            assertThat(updatedStampAnnotation.getObjects().get(0).getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.PATH);
            PdfPagePathObject updatedPathObject =
                    (PdfPagePathObject) stampAnnotation.getObjects().get(0);
            assertThat(updatedPathObject.getStrokeColor()).isEqualTo(Color.RED);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testGetPdfPageObject_pdfWithNoPageObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            assertThat(firstPage.getPageObjects().size()).isEqualTo(0);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testGetPdfPageObject_pdfWithOnePathAndOneImagePageObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_PATH_ONE_IMAGE_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfPageObject>> pdfPageObjects = firstPage.getPageObjects();
            assertThat(pdfPageObjects.size()).isEqualTo(2);

            for (int i = 0; i < pdfPageObjects.size(); i++) {
                // When you do a get() call initially, the allocated Id's are equal to the
                // index in the pdfPageObject list.
                assertThat(pdfPageObjects.get(i).first).isEqualTo(i);
            }

            int imagePageObjectCount = getPageObjectTypeCount(pdfPageObjects, IMAGE);
            int pathPageObjectCount =
                    getPageObjectTypeCount(pdfPageObjects, PdfPageObjectType.PATH);

            assertThat(pathPageObjectCount).isEqualTo(1);
            assertThat(imagePageObjectCount).isEqualTo(1);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testPdfPathObjectSegments() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            assertThat(firstPage.getPageObjects().size()).isEqualTo(0);
            Path path = new Path();
            path.moveTo(0f, 800f);
            path.lineTo(100f, 650f);
            path.lineTo(150f, 650f);
            path.lineTo(0f, 800f);
            PdfPagePathObject pathObject = new PdfPagePathObject(path);
            assertThat(pathObject.getFillColor()).isNotEqualTo(Color.BLUE);
            pathObject.setFillColor(Color.BLUE);

            int id = firstPage.addPageObject(pathObject);
            assertThat(id).isEqualTo(0);

            List<Pair<Integer, PdfPageObject>> pageObjects = firstPage.getPageObjects();
            assertThat(pageObjects.size()).isEqualTo(1);
            PdfPagePathObject addedPathObject =
                    (PdfPagePathObject) firstPage.getPageObjects().get(0).second;
            assertThat(addedPathObject.getFillColor()).isEqualTo(Color.BLUE);
            Path addedPath = addedPathObject.toPath();

            // Path coordinates in the format [x0, y0, x1, y1,...]
            float[] expectedCoordinates = {0.0f, 800f, 100f, 650f, 150f, 650f, 0f, 800f};
            // Path segments in the format [fraction, x0, y0, fraction, x1, y1...]
            float[] obtainedSegments = addedPath.approximate(0.5f);

            for (int i = 0; i < obtainedSegments.length / 3; i++) {
                // Compare x-coordinates
                assertThat(obtainedSegments[3 * i + 1]).isEqualTo(expectedCoordinates[2 * i]);
                // Compare y-coordinates
                assertThat(obtainedSegments[3 * i + 2]).isEqualTo(expectedCoordinates[2 * i + 1]);
            }
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testUpdatePdfPathPageObject_UpdatePath() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            PdfPagePathObject pathObjectToAdd = createSamplePdfPagePathObject();
            firstPage.addPageObject(pathObjectToAdd);
            assertThat(firstPage.getPageObjects()).hasSize(1);

            Path path = new Path();
            path.moveTo(10f, 10f);
            path.lineTo(15f, 18f);
            path.lineTo(20f, 22f);
            path.moveTo(10f, 10f);

            PdfPagePathObject pathObjectClone = new PdfPagePathObject(path);
            pathObjectClone.setFillColor(Color.GRAY);
            pathObjectClone.setStrokeColor(Color.CYAN);

            firstPage.updatePageObject(firstPage.getPageObjects().get(0).first, pathObjectClone);

            PdfPagePathObject updatedPathObject =
                    (PdfPagePathObject) firstPage.getPageObjects().get(0).second;
            assertThat(updatedPathObject.getStrokeColor()).isEqualTo(Color.CYAN);
            assertThat(updatedPathObject.getFillColor()).isEqualTo(Color.GRAY);
            // Since path is non-mutable it should not get updated.
            // The expected co-ordinates should be equal to what was initially added.
            float[] expectedSegments = {0f, 800f, 100f, 650f, 150f, 650f, 0f, 800f};
            float[] obtainedSegments = updatedPathObject.toPath().approximate(0.5f);
            for (int i = 0; i < obtainedSegments.length / 3; i++) {
                // Compare x-coordinates
                assertThat(obtainedSegments[3 * i + 1]).isEqualTo(expectedSegments[2 * i]);
                // Compare y-coordinates
                assertThat(obtainedSegments[3 * i + 2]).isEqualTo(expectedSegments[2 * i + 1]);
            }
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testGetAddRemovePageObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_PATH_ONE_IMAGE_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            List<Pair<Integer, PdfPageObject>> pdfPageObjects = firstPage.getPageObjects();
            for (int i = 0; i < pdfPageObjects.size(); i++) {
                // When we do the first get() call, the allocated Id's are equal to the index.
                assertThat(pdfPageObjects.get(i).first).isEqualTo(i);
            }
            int id = firstPage.addPageObject(createSamplePdfPageImageObject());
            assertThat(id).isEqualTo(2);
            // Remove pageObject with id 1
            firstPage.removePageObject(1);
            // Since allocated Id are unique, the new allocated Id is 3
            int newId = firstPage.addPageObject(createSamplePdfPageImageObject());
            assertThat(newId).isEqualTo(3);

            int[] newExpectedIds = {0, 2, 3}; // pageObject with Id 1 was deleted
            pdfPageObjects = firstPage.getPageObjects();
            for (int i = 0; i < pdfPageObjects.size(); i++) {
                assertThat(pdfPageObjects.get(i).first).isEqualTo(newExpectedIds[i]);
            }
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_TEXT_OBJECTS)
    public void testAddTextPageObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            assertThat(firstPage.getPageObjects().size()).isEqualTo(0);

            int id1 = firstPage.addPageObject(createSamplePdfPageTextObject());
            assertThat(id1).isEqualTo(0);

            int id2 = firstPage.addPageObject(createSamplePdfPageTextObject());
            assertThat(id2).isEqualTo(1);

            assertThat(firstPage.getPageObjects().size()).isEqualTo(2);

            PdfPageTextObject pdfPageTextObject =
                    (PdfPageTextObject) firstPage.getPageObjects().get(0).second;
            assertThat(pdfPageTextObject.getText()).isEqualTo("Text Page Object");
            assertThat(pdfPageTextObject.getFont().getFontFamily())
                    .isEqualTo(PdfPageTextObjectFont.FONT_FAMILY_COURIER);
            assertTrue(pdfPageTextObject.getFont().isBold());
            assertTrue(pdfPageTextObject.getFont().isItalic());
            assertThat(pdfPageTextObject.getFontSize()).isEqualTo(10.0f);
            assertThat(pdfPageTextObject.getFillColor()).isEqualTo(Color.YELLOW);
            assertThat(pdfPageTextObject.getStrokeColor()).isEqualTo(Color.GREEN);
            assertThat(pdfPageTextObject.getRenderMode())
                    .isEqualTo(PdfPageTextObject.RENDER_MODE_FILL_STROKE);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_TEXT_OBJECTS)
    public void testAddTextPageObjectWithNegativeStrokeWidth() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            assertThat(firstPage.getPageObjects().size()).isEqualTo(0);

            PdfPageTextObject textObject = createSamplePdfPageTextObject();
            textObject.setStrokeWidth(-1.0f);
            assertThrows(IllegalArgumentException.class, () -> firstPage.addPageObject(textObject));
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_TEXT_OBJECTS)
    public void testAddTextPageObjectFontWithSymbolBoldItalicFont() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            assertThat(firstPage.getPageObjects().size()).isEqualTo(0);

            String text = "!#@";
            PdfPageTextObjectFont font =
                    new PdfPageTextObjectFont(
                            PdfPageTextObjectFont.FONT_FAMILY_SYMBOL, true, false);
            float fontSize = 10.0f;
            PdfPageTextObject textObjectBold = new PdfPageTextObject(text, font, fontSize);
            /*
             * The Symbol font in Pdfium does not support bold, italic or boldItalic mode.
             */
            assertThrows(
                    IllegalArgumentException.class, () -> firstPage.addPageObject(textObjectBold));

            font.setBold(false);
            font.setItalic(true);
            PdfPageTextObject textObjectItalic = new PdfPageTextObject(text, font, fontSize);

            assertThrows(
                    IllegalArgumentException.class,
                    () -> firstPage.addPageObject(textObjectItalic));

            font.setBold(true);
            font.setItalic(true);
            PdfPageTextObject textObjectBoldItalic = new PdfPageTextObject(text, font, fontSize);

            assertThrows(
                    IllegalArgumentException.class,
                    () -> firstPage.addPageObject(textObjectBoldItalic));
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testAddPathPageObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_PATH_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            assertThat(firstPage.getPageObjects().size()).isEqualTo(1);

            // Create PdfPathPageObject
            Path path = new Path();
            path.lineTo(10f, 10f);
            PdfPagePathObject pdfPagePathObject = new PdfPagePathObject(path);
            pdfPagePathObject.setStrokeColor(Color.BLACK);

            // Add PdfPathPageObject
            int id = firstPage.addPageObject(pdfPagePathObject);
            assertThat(id).isEqualTo(1);

            List<Pair<Integer, PdfPageObject>> pageObjects = firstPage.getPageObjects();
            assertThat(pageObjects.size()).isEqualTo(2);
            assertThat(PdfPageObjectType.isValidType(pageObjects.get(0).second.getPdfObjectType()))
                    .isTrue();
            assertThat(pageObjects.get(0).second.getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.PATH);
            PdfPagePathObject pathObject = (PdfPagePathObject) pageObjects.get(0).second;
            assertThat(pathObject.getStrokeColor()).isEqualTo(Color.BLACK);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testAddPathPageObjectWithNegativeStrokeWidth() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            assertThat(firstPage.getPageObjects().size()).isEqualTo(0);

            Path path = new Path();
            PdfPagePathObject pathObject = new PdfPagePathObject(path);
            pathObject.setStrokeWidth(-1.0f);
            assertThrows(IllegalArgumentException.class, () -> firstPage.addPageObject(pathObject));
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testAddImagePageObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            assertThat(firstPage.getPageObjects().size()).isEqualTo(0);

            PdfPageImageObject imageObject = createSamplePdfPageImageObject();
            int id1 = firstPage.addPageObject(imageObject);
            assertThat(id1).isEqualTo(0);

            int id2 = firstPage.addPageObject(imageObject);
            assertThat(id2).isEqualTo(1);

            PdfRenderer.Page firstPage1 = renderer.openPage(0);
            List<Pair<Integer, PdfPageObject>> pageObjects = firstPage1.getPageObjects();
            assertThat(pageObjects.size()).isEqualTo(2);
            assertThat(pageObjects.get(0).second.getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.IMAGE);
            assertThat(pageObjects.get(0).second.getMatrix())
                    .isEqualTo(new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1});
            PdfPageImageObject addedImageObject = (PdfPageImageObject) pageObjects.get(0).second;
            assertTrue(areBitmapsIdentical(imageObject.getBitmap(), addedImageObject.getBitmap()));
            firstPage1.close();
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_TEXT_OBJECTS)
    public void testRemovePdfPageTextObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_TEXT_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfPageObject>> pageObjects = firstPage.getPageObjects();
            assertThat(pageObjects.size()).isEqualTo(1);

            firstPage.removePageObject(pageObjects.get(0).first);

            assertThat(firstPage.getPageObjects().size()).isEqualTo(0);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testRemovePdfPagePathObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_PATH_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfPageObject>> pageObjects = firstPage.getPageObjects();
            assertThat(pageObjects.size()).isEqualTo(1);

            firstPage.removePageObject(pageObjects.get(0).first);

            assertThat(firstPage.getPageObjects().size()).isEqualTo(0);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testRemovePdfPageImageObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_PATH_ONE_IMAGE_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfPageObject>> pdfPageObjects = firstPage.getPageObjects();
            assertThat(firstPage.getPageObjects().size()).isEqualTo(2);

            int imagePageObjectId = -1;
            for (int i = 0; i < pdfPageObjects.size(); i++) {
                if (pdfPageObjects.get(i).second.getPdfObjectType() == PdfPageObjectType.IMAGE) {
                    imagePageObjectId = pdfPageObjects.get(i).first;
                }
            }
            assertThat(imagePageObjectId).isGreaterThan(-1);

            firstPage.removePageObject(imagePageObjectId);

            pdfPageObjects = firstPage.getPageObjects();
            assertThat(firstPage.getPageObjects().size()).isEqualTo(1);
            assertThat(pdfPageObjects.get(0).second.getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.PATH);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_TEXT_OBJECTS)
    public void testGetAndRemovePageObjectInPdfWithUnsupportedPageObjects() throws IOException {
        try (PdfRenderer renderer = createRenderer(R.raw.text_path_image_page_objects, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfPageObject>> pdfPageObjects = firstPage.getPageObjects();
            assertThat(pdfPageObjects).hasSize(3);
            assertThat(pdfPageObjects.get(0).second.getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.TEXT);
            // Remove TextPageObject
            firstPage.removePageObject(pdfPageObjects.get(0).first);
            // The updated size should be 2 and the remaining PageObjects should be Image and Path.
            pdfPageObjects = firstPage.getPageObjects();
            assertThat(pdfPageObjects).hasSize(2);
            assertThat(pdfPageObjects.get(0).second.getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.IMAGE);
            assertThat(pdfPageObjects.get(1).second.getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.PATH);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_TEXT_OBJECTS)
    public void testUpdateTextPageObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_TEXT_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfPageObject>> pdfPageObjects = firstPage.getPageObjects();
            assertThat(firstPage.getPageObjects().size()).isEqualTo(1);
            assertThat(pdfPageObjects.get(0).first).isEqualTo(0); // check id

            assertThat(pdfPageObjects.get(0).second.getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.TEXT);
            PdfPageTextObject pdfPageTextObject = (PdfPageTextObject) pdfPageObjects.get(0).second;
            /*
             * The original matrix values were obtained from the script used to generate the PDF
             * used in this test.
             */
            float[] originalMatrixValues = {1.0f, 0f, 0f, 0f, 1.0f, 800.0f, 0f, 0f, 1.0f};
            assertTrue(
                    isAcceptableError(pdfPageTextObject.getMatrix(), originalMatrixValues, 0.01f));
            assertThat(pdfPageTextObject.getFillColor()).isEqualTo(Color.GREEN);
            float[] newMatrixValues = {2, 1, 4, 7, 3, 5, 0, 0, 1};
            Matrix newMatrix = new Matrix();
            newMatrix.setValues(newMatrixValues);
            assertThat(newMatrix.isAffine()).isTrue();
            pdfPageTextObject.setMatrix(newMatrix);

            pdfPageTextObject.setFillColor(Color.RED);

            boolean result = firstPage.updatePageObject(0, pdfPageTextObject);
            assertThat(result).isTrue();
            PdfPageTextObject pdfUpdatedPageTextObject =
                    (PdfPageTextObject) firstPage.getPageObjects().get(0).second;
            float[] posUpdateMatrixValues = pdfUpdatedPageTextObject.getMatrix();
            /*
             *  Conversion from PdfPage Matrix to Android Matrix show a little fluctuation
             *  We should tolerate the difference which does not make any visible difference.
             */
            assertTrue(isAcceptableError(posUpdateMatrixValues, newMatrixValues, 0.01f));
            assertThat(pdfUpdatedPageTextObject.getFillColor()).isEqualTo(Color.RED);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testUpdatePdfPathPageObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_PATH_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            PdfPagePathObject pathObject =
                    (PdfPagePathObject) firstPage.getPageObjects().get(0).second;
            pathObject.setStrokeColor(Color.BLUE);

            firstPage.updatePageObject(firstPage.getPageObjects().get(0).first, pathObject);

            PdfPagePathObject updatedPathObject =
                    (PdfPagePathObject) firstPage.getPageObjects().get(0).second;
            assertThat(updatedPathObject.getStrokeColor()).isEqualTo(Color.BLUE);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testUpdateImagePageObject() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_IMAGE_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfPageObject>> pdfPageObjects = firstPage.getPageObjects();
            assertThat(firstPage.getPageObjects().size()).isEqualTo(1);
            assertThat(pdfPageObjects.get(0).first).isEqualTo(0); // check id

            assertThat(pdfPageObjects.get(0).second.getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.IMAGE);
            PdfPageImageObject pdfPageImageObject =
                    (PdfPageImageObject) pdfPageObjects.get(0).second;
            /*
             * The original matrix values were obtained from the script used to generate the PDF
             * used in this test.
             */
            float[] originalMatrixValues = {150.0f, 0f, 225.0f, 0f, 100.0f, 350.0f, 0f, 0f, 1.0f};
            assertThat(pdfPageImageObject.getMatrix()).isEqualTo(originalMatrixValues);
            float[] newMatrixValues = {2, 1, 4, 7, 3, 5, 0, 0, 1};
            Matrix newMatrix = new Matrix();
            newMatrix.setValues(newMatrixValues);
            assertThat(newMatrix.isAffine()).isTrue();
            pdfPageImageObject.setMatrix(newMatrix);

            assertTrue(firstPage.updatePageObject(0, pdfPageImageObject));
            float[] posUpdateMatrixValues = firstPage.getPageObjects().get(0).second.getMatrix();
            assertThat(posUpdateMatrixValues).isEqualTo(newMatrixValues);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testUpdateImagePageObject_updateBitmap() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            Bitmap bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888);
            PdfPageImageObject pageImageObject = new PdfPageImageObject(bitmap);

            int id = firstPage.addPageObject(pageImageObject);
            assertThat(id).isEqualTo(0);

            PdfPageImageObject addedImagePageObject =
                    (PdfPageImageObject) firstPage.getPageObjects().get(0).second;
            // getMatrix for the addedImagePageObject should return a Identity Matrix
            assertThat(addedImagePageObject.getMatrix())
                    .isEqualTo(new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1});
            Bitmap addedBitmap = addedImagePageObject.getBitmap();
            assertThat(addedBitmap.getHeight()).isEqualTo(100);
            assertThat(addedBitmap.getWidth()).isEqualTo(200);

            addedBitmap.setHeight(50);
            addedBitmap.setWidth(50);
            addedImagePageObject.setBitmap(addedBitmap);

            firstPage.updatePageObject(0, addedImagePageObject);
            PdfPageImageObject updatedImagePageObject =
                    (PdfPageImageObject) firstPage.getPageObjects().get(0).second;
            assertThat(updatedImagePageObject.getBitmap().getHeight()).isEqualTo(50);
            assertThat(updatedImagePageObject.getBitmap().getWidth()).isEqualTo(50);
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testRemovePageObject_WithInvalidId() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_IMAGE_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            assertThat(firstPage.getPageObjects().size()).isEqualTo(1);
            assertThrows(IllegalArgumentException.class, () -> firstPage.removePageObject(1));
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testUpdatePageObject_WithInvalidId() throws IOException {
        try (PdfRenderer renderer = createRenderer(ONE_IMAGE_PAGE_OBJECT, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            List<Pair<Integer, PdfPageObject>> pageObjects = firstPage.getPageObjects();
            assertThat(pageObjects.size()).isEqualTo(1);
            assertThrows(
                    IllegalArgumentException.class,
                    () ->
                            firstPage.updatePageObject(
                                    pageObjects.get(0).first + 1, pageObjects.get(0).second));
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testSetNonNullImageObjectParams_WithNullObject() {
        assertThrows(NullPointerException.class, () -> new PdfPageImageObject(null));
        PdfPageImageObject imageObject = createSamplePdfPageImageObject();
        assertThrows(NullPointerException.class, () -> imageObject.setBitmap(null));
        assertThrows(NullPointerException.class, () -> imageObject.setMatrix(null));
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testSetImageObjectBitmap_WithInvalidBitmapConfig() {
        PdfPageImageObject imageObject = createSamplePdfPageImageObject();
        Bitmap bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.RGB_565);
        assertThrows(IllegalArgumentException.class, () -> imageObject.setBitmap(bitmap));
        Bitmap bitmap1 = Bitmap.createBitmap(200, 200, Bitmap.Config.RGBA_F16);
        assertThrows(IllegalArgumentException.class, () -> imageObject.setBitmap(bitmap1));
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testPageObjectApiWhenPageClosed() throws IOException {
        PdfRenderer renderer = createRenderer(ONE_IMAGE_PAGE_OBJECT, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);
        firstPage.close();
        assertThrows(IllegalStateException.class, firstPage::getPageObjects);
        renderer.close();
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testGetAddUpdateRemovePageObject_afterPageClosure() throws IOException {
        try (PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext)) {
            int id1;
            int id2;
            try (PdfRenderer.Page firstPage = renderer.openPage(0)) {
                PdfPagePathObject pathObject1 = createSamplePdfPagePathObject();
                id1 = firstPage.addPageObject(pathObject1);
                assertThat(id1).isEqualTo(0);

                PdfPagePathObject pathObjectClone = createSamplePdfPagePathObject();
                pathObjectClone.setFillColor(Color.GRAY);
                boolean updateResult = firstPage.updatePageObject(id1, pathObjectClone);
                assertThat(updateResult).isTrue();

                id2 = firstPage.addPageObject(createSamplePdfPageImageObject());
                assertThat(id2).isEqualTo(1);

                List<Pair<Integer, PdfPageObject>> pdfPageObjects = firstPage.getPageObjects();
                assertThat(pdfPageObjects).hasSize(2);
                assertThat(pdfPageObjects.get(0).first).isEqualTo(0);
                assertThat(pdfPageObjects.get(1).first).isEqualTo(1);

                firstPage.removePageObject(id1);

                pdfPageObjects = firstPage.getPageObjects();
                assertThat(pdfPageObjects).hasSize(1);
                assertThat(pdfPageObjects.get(0).first).isEqualTo(1);
            }

            try (PdfRenderer.Page reOpenedPage = renderer.openPage(0)) {
                List<Pair<Integer, PdfPageObject>> pdfPageObjects = reOpenedPage.getPageObjects();
                assertThat(pdfPageObjects).hasSize(1);
                assertThat(pdfPageObjects.get(0).first).isEqualTo(1);

                int newId = reOpenedPage.addPageObject(createSamplePdfPageImageObject());
                assertThat(newId).isEqualTo(2);

                pdfPageObjects = reOpenedPage.getPageObjects();
                assertThat(pdfPageObjects).hasSize(2);
                assertThat(pdfPageObjects.get(0).first).isEqualTo(1);
                assertThat(pdfPageObjects.get(1).first).isEqualTo(2);
            }
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_PAGE_OBJECTS)
    public void testPageObjectIdsShift_afterDocumentClosure() throws Exception {
        File filePath = getFile(mContext, "TestPageObjectShift.pdf");
        String absolutePath = filePath.getAbsolutePath();

        try (ParcelFileDescriptor descriptor =
                        ParcelFileDescriptor.open(filePath, ParcelFileDescriptor.MODE_READ_WRITE);
                PdfRenderer renderer = createRenderer(EMPTY_PDF, mContext)) {
            assertNotNull(descriptor);
            try (PdfRenderer.Page firstPage = renderer.openPage(0)) {
                int id1 = firstPage.addPageObject(createSamplePdfPagePathObject());
                assertThat(id1).isEqualTo(0);

                int id2 = firstPage.addPageObject(createSamplePdfPageImageObject());
                assertThat(id2).isEqualTo(1);

                firstPage.removePageObject(id1);

                List<Pair<Integer, PdfPageObject>> pageObjects = firstPage.getPageObjects();
                assertThat(pageObjects).hasSize(1);
                assertThat(pageObjects.get(0).first).isEqualTo(1);
            }
            renderer.write(descriptor, false);
        }

        File savedFile = new File(absolutePath);
        try (ParcelFileDescriptor savedDesc =
                        ParcelFileDescriptor.open(savedFile, ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer reOpenedRenderer = new PdfRenderer(savedDesc)) {
            try (PdfRenderer.Page page = reOpenedRenderer.openPage(0)) {
                List<Pair<Integer, PdfPageObject>> pageObjects = page.getPageObjects();
                assertThat(pageObjects).hasSize(1);
                assertThat(pageObjects.get(0).first).isEqualTo(0);
            }
        }
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_ANNOTATIONS)
    public void testGetPageAnnotationsThrowsIllegalStateException_WhenPageClosed()
            throws IOException {
        PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);
        firstPage.close();
        assertThrows(IllegalStateException.class, firstPage::getPageAnnotations);
        renderer.close();
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_ANNOTATIONS)
    public void testAddPageAnnotationThrowsIllegalStateException_WhenPageClosed()
            throws IOException {
        PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);
        firstPage.close();
        // Create a new highlight annotation
        List<RectF> bounds = new ArrayList<>();
        bounds.add(new RectF(10, 20, 30, 40));
        HighlightAnnotation highlightAnnotation = new HighlightAnnotation(bounds);
        highlightAnnotation.setColor(Color.GREEN);

        assertThrows(
                IllegalStateException.class,
                () -> firstPage.addPageAnnotation(highlightAnnotation));
        renderer.close();
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_ANNOTATIONS)
    public void testAddPageAnnotationThrowsNullPointerException_OnAddingNullAnnotation()
            throws IOException {
        PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);

        assertThrows(NullPointerException.class, () -> firstPage.addPageAnnotation(null));
        renderer.close();
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_ANNOTATIONS)
    public void testRemovePageAnnotationThrowsIllegalStateException_WhenPageClosed()
            throws IOException {
        PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);
        firstPage.close();

        assertThrows(IllegalStateException.class, () -> firstPage.removePageAnnotation(0));
        renderer.close();
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_ANNOTATIONS)
    public void testRemovePageAnnotationThrowsIllegalArgumentException_OnPassingInvalidId()
            throws IOException {
        PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);

        List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
        int annotationId = annotations.get(0).first;

        // Negative id is also invalid
        assertThrows(IllegalArgumentException.class, () -> firstPage.removePageAnnotation(-1));

        // Passing an invalid id to remove
        assertThrows(
                IllegalArgumentException.class,
                () -> firstPage.removePageAnnotation(annotationId + 1));
        renderer.close();
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_ANNOTATIONS)
    public void testUpdatePageAnnotationThrowsIllegalStateException_WhenPageClosed()
            throws IOException {
        PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);

        // Get the annotation
        List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
        int stampAnnotationId = annotations.get(0).first;
        StampAnnotation stampAnnotation = (StampAnnotation) annotations.get(0).second;
        List<PdfPageObject> pageObjects = stampAnnotation.getObjects();
        assertThat(pageObjects).hasSize(2);

        firstPage.close();

        // Update stampAnnotation
        stampAnnotation.removeObject(0);
        assertThrows(
                IllegalStateException.class,
                () -> firstPage.updatePageAnnotation(stampAnnotationId, stampAnnotation));
        renderer.close();
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_ANNOTATIONS)
    public void testUpdatePageAnnotationThrowsIllegalArgumentException_OnPassingInvalidId()
            throws IOException {
        PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);

        List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
        int annotationId = annotations.get(0).first;
        StampAnnotation stampAnnotation = (StampAnnotation) annotations.get(0).second;

        // Passing negative id
        assertThrows(
                IllegalArgumentException.class,
                () -> firstPage.updatePageAnnotation(-1, stampAnnotation));

        // Passing an invalid id to update
        assertThrows(
                IllegalArgumentException.class,
                () -> firstPage.updatePageAnnotation(annotationId + 1, stampAnnotation));
        renderer.close();
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_ANNOTATIONS)
    public void testUpdatePageAnnotationThrowsNullPointerException_OnPassingNullAnnotation()
            throws IOException {
        PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);

        // Get the annotation
        List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
        int stampAnnotationId = annotations.get(0).first;

        // Update stampAnnotation with a null value
        assertThrows(
                NullPointerException.class,
                () -> firstPage.updatePageAnnotation(stampAnnotationId, null));
        renderer.close();
    }

    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_EDIT_PDF_ANNOTATIONS)
    public void testUpdatePageAnnotationThrowsIllegalArgumentException_OnPassingDifferentTypeAnnot()
            throws IOException {
        PdfRenderer renderer = createRenderer(ONE_STAMP_ANNOTATION, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);

        // Get the annotation
        List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
        int stampAnnotationId = annotations.get(0).first;
        assertThat(annotations.get(0).second.getPdfAnnotationType())
                .isEqualTo(PdfAnnotationType.STAMP);

        // Create a new highlight annotation
        List<RectF> bounds = new ArrayList<>();
        bounds.add(new RectF(10, 20, 30, 40));
        HighlightAnnotation highlightAnnotation = new HighlightAnnotation(bounds);

        assertThrows(
                IllegalArgumentException.class,
                () -> firstPage.updatePageAnnotation(stampAnnotationId, highlightAnnotation));
        renderer.close();
    }

    private int getPageObjectTypeCount(
            List<Pair<Integer, PdfPageObject>> pdfPageObjects, int type) {
        int count = 0;
        for (Pair<Integer, PdfPageObject> pageObject : pdfPageObjects) {
            if (pageObject.second.getPdfObjectType() == type) { // Correct comparison
                count++;
            }
        }
        return count;
    }

    private PdfPageImageObject createSamplePdfPageImageObject() {
        Bitmap bitmap = BitmapFactory.decodeResource(mContext.getResources(), SAMPLE_IMAGE);
        return new PdfPageImageObject(bitmap);
    }

    private PdfPagePathObject createSamplePdfPagePathObject() {
        Path path = new Path();
        path.moveTo(0f, 800f);
        path.lineTo(100f, 650f);
        path.lineTo(150f, 650f);
        path.lineTo(0f, 800f);
        PdfPagePathObject pathObject = new PdfPagePathObject(path);
        pathObject.setFillColor(Color.RED);
        pathObject.setStrokeColor(Color.BLUE);
        return pathObject;
    }

    private PdfPageTextObject createSamplePdfPageTextObject() {
        String text = "Text Page Object";
        PdfPageTextObjectFont font =
                new PdfPageTextObjectFont(PdfPageTextObjectFont.FONT_FAMILY_COURIER, true, true);
        float fontSize = 10.0f;

        PdfPageTextObject textObject = new PdfPageTextObject(text, font, fontSize);
        textObject.setFillColor(Color.YELLOW);
        textObject.setStrokeColor(Color.GREEN);
        textObject.setRenderMode(PdfPageTextObject.RENDER_MODE_FILL_STROKE);

        return textObject;
    }

    private void assertPageGotoLinks_pageWithGotoLink(PdfRenderer renderer) {
        PdfRenderer.Page page = renderer.openPage(0);

        assertThat(page.getGotoLinks().size()).isEqualTo(1);
        //assert destination
        PdfPageGotoLinkContent.Destination destination = page.getGotoLinks().get(
                0).getDestination();
        assertThat(destination.getPageNumber()).isEqualTo(1);
        assertThat(destination.getXCoordinate()).isEqualTo((float) 0.0);
        assertThat(destination.getYCoordinate()).isEqualTo((float) 85.0);
        assertThat(destination.getZoom()).isEqualTo((float) 0.0);

        //assert coordinates
        assertThat(page.getGotoLinks().get(0).getBounds()).hasSize(1);
        RectF rect = page.getGotoLinks().get(0).getBounds().get(0);
        assertThat(rect.left).isEqualTo(91);
        assertThat(rect.top).isEqualTo(246);
        assertThat(rect.right).isEqualTo(235);
        assertThat(rect.bottom).isEqualTo(262);

        page.close();
        renderer.close();
    }

    private void assertSamplePdf(PdfRenderer renderer, PdfRenderer expectedRenderer) {
        assertThat(renderer.getPageCount()).isEqualTo(expectedRenderer.getPageCount());

        PdfRenderer.Page firstPage = renderer.openPage(0);
        PdfRenderer.Page expectedFirstPage = expectedRenderer.openPage(0);
        assertSamplePdfPage(firstPage, expectedFirstPage);
        assertThat(firstPage.searchText("A Simple PDF file").size()).isEqualTo(
                firstPage.searchText("A Simple PDF file").size());
        assertThat(firstPage.searchText("A Simple PDF file").size()).isEqualTo(1);

        firstPage.close();
        expectedFirstPage.close();

        PdfRenderer.Page secondPage = renderer.openPage(1);
        PdfRenderer.Page expectedSecondPage = expectedRenderer.openPage(1);
        assertSamplePdfPage(secondPage, expectedSecondPage);
        assertThat(secondPage.searchText("Simple PDF file 2").size()).isEqualTo(
                secondPage.searchText("Simple PDF file 2").size());
        assertThat(secondPage.searchText("more").size()).isEqualTo(28);

        secondPage.close();
        expectedSecondPage.close();

        PdfRenderer.Page thirdPage = renderer.openPage(2);
        PdfRenderer.Page expectedThirdPage = expectedRenderer.openPage(2);
        assertSamplePdfPage(thirdPage, expectedThirdPage);
        assertThat(thirdPage.searchText("Simple PDF file 2").size()).isEqualTo(
                thirdPage.searchText("Simple PDF file 2").size());

        thirdPage.close();
        expectedThirdPage.close();
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM, codeName =
            "VanillaIceCream")
    @Test
    public void renderOnNullBitmapWithNewConstructor_throwsException() throws Exception {
        try (PdfRenderer renderer = createRendererUsingNewConstructor(A4_PORTRAIT, mContext,
                SAMPLE_LOAD_PARAMS_FOR_TESTING_NEW_CONSTRUCTOR);
             PdfRenderer.Page page = renderer.openPage(0)) {
            assertThrows(NullPointerException.class,
                    () -> page.render(null, null, null, new RenderParams.Builder(
                            RenderParams.RENDER_MODE_FOR_DISPLAY).setRenderFlags(
                            RenderParams.FLAG_RENDER_HIGHLIGHT_ANNOTATIONS).build()));
        }
    }

    @Test
    public void renderOnNullBitmap_throwsException() throws Exception {
        try (PdfRenderer renderer = createRenderer(A4_PORTRAIT, mContext);
             PdfRenderer.Page page = renderer.openPage(0)) {
            assertThrows(NullPointerException.class,
                    () -> page.render(null, null, null, RenderParams.RENDER_MODE_FOR_DISPLAY));
        }
    }

    @Test
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_whenObjectsNotPresentAtPoint() throws IOException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            List<PointF> testPoints = new ArrayList();
            testPoints.add(new PointF(0f, 0f));
            testPoints.add(new PointF(500f, 500f));
            // Empty types array will consider all known supported PdfPageObjectType
            int[] types = {};
            for (PointF p : testPoints) {
                Pair<Integer, PdfPageObject> pageObject =
                        firstPage.getTopPageObjectAtPosition(p, types);
                assertNull(pageObject);
            }
        }
    }

    @Test
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_whenImageIsPresentAtPoint_withAllTypes()
            throws IOException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            PointF testPoint = new PointF(310f, 370f);
            // Empty types array will consider all known supported PdfPageObjectType
            int[] types = {};
            Pair<Integer, PdfPageObject> pageObject =
                    firstPage.getTopPageObjectAtPosition(testPoint, types);
            assertNotNull(pageObject);
            PdfPageImageObject imageObject = (PdfPageImageObject) pageObject.second;
            assertEquals(IMAGE, imageObject.getPdfObjectType());
            assertNotNull(imageObject.getBitmap());
            RectF imageId1Bounds = new RectF(301f, 225f, 500f, 424f);
            RectF actualBounds = getRectBounds(imageObject.getMatrix());
            assertEquals(imageId1Bounds, actualBounds);
        }
    }

    @Test
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_whenImageIsPresentAtPoint_withImageType()
            throws IOException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            PointF testPoint = new PointF(275f, 375f);
            int[] types = {IMAGE};
            Pair<Integer, PdfPageObject> pageObject =
                    firstPage.getTopPageObjectAtPosition(testPoint, types);
            assertNotNull(pageObject);
            assertThat(pageObject.first).isEqualTo(0); // check id
            PdfPageImageObject imageObject = (PdfPageImageObject) pageObject.second;
            assertNotNull(imageObject.getBitmap());
            RectF imageId0Bounds = new RectF(251f, 350f, 400f, 449f);
            RectF actualBounds = getRectBounds(imageObject.getMatrix());
            assertEquals(imageId0Bounds, actualBounds);
        }
    }

    @Test
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_textImageOverlap_withTextAndImageType()
            throws IOException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            PointF testPoint = new PointF(150f, 715f);
            int[] types = {TEXT, IMAGE};
            Pair<Integer, PdfPageObject> pageObject =
                    firstPage.getTopPageObjectAtPosition(testPoint, types);
            assertNotNull(pageObject);
            assertThat(pageObject.first).isEqualTo(0); // check id
            // assert text object returned
            assertThat(pageObject.second.getPdfObjectType()).isEqualTo(TEXT);
        }
    }

    @Test
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_textImageOverlap_withAllTypes() throws IOException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            PointF testPoint = new PointF(90f, 715f);
            int[] types = {TEXT, IMAGE, PATH};
            Pair<Integer, PdfPageObject> pageObject =
                    firstPage.getTopPageObjectAtPosition(testPoint, types);
            assertNotNull(pageObject);
            // assert image object returned
            assertThat(pageObject.second.getPdfObjectType()).isEqualTo(IMAGE);
            PdfPageImageObject imageObject = (PdfPageImageObject) pageObject.second;
            RectF imageId3Bounds = new RectF(71f, 670f, 170f, 769f);
            RectF actualBounds = getRectBounds(imageObject.getMatrix());
            assertEquals(imageId3Bounds, actualBounds);
        }
    }

    @Test
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_forPath_withAllTypes() throws IOException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            PointF testPoint = new PointF(80f, 100f);
            // Empty types array will consider all known supported PdfPageObjectType
            int[] types = {};
            Pair<Integer, PdfPageObject> pageObject =
                    firstPage.getTopPageObjectAtPosition(testPoint, types);
            assertNotNull(pageObject);
            assertThat(pageObject.first).isEqualTo(0); // check id
            // assert path object returned
            assertThat(pageObject.second.getPdfObjectType()).isEqualTo(PATH);
        }
    }

    @Test
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_forImage_withImageType() throws IOException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            PointF testPoint = new PointF(70f, 180f);
            int[] types = {IMAGE};
            Pair<Integer, PdfPageObject> pageObject =
                    firstPage.getTopPageObjectAtPosition(testPoint, types);
            assertNotNull(pageObject);
            // assert image object returned
            assertThat(pageObject.second.getPdfObjectType()).isEqualTo(IMAGE);
            PdfPageImageObject imageObject = (PdfPageImageObject) pageObject.second;
            RectF imageId5Bounds = new RectF(11f, 160f, 110f, 259f);
            RectF actualBounds = getRectBounds(imageObject.getMatrix());
            assertEquals(imageId5Bounds, actualBounds);
        }
    }

    @Test(expected = IllegalArgumentException.class)
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_withInvalidType()
            throws IOException, IllegalArgumentException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            PointF testPoint = new PointF(0f, 0f);
            // request an invalid type
            int[] types = {-1};
            // Requesting an unsupported type should throw an exception
            firstPage.getTopPageObjectAtPosition(testPoint, types);
        }
    }

    @Test(expected = IllegalArgumentException.class)
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_withUnknownType()
            throws IOException, IllegalArgumentException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            PointF testPoint = new PointF(0f, 0f);
            // request an unknown type
            int[] types = {UNKNOWN};
            // Requesting an unsupported type should throw an exception
            firstPage.getTopPageObjectAtPosition(testPoint, types);
        }
    }

    @Test(expected = IllegalStateException.class)
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_whenPageClosed() throws IOException {
        PdfRenderer renderer = createRenderer(ONE_IMAGE_PAGE_OBJECT, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);
        firstPage.close();
        PointF testPoint = new PointF(0f, 0f);
        int[] types = {IMAGE};
        firstPage.getTopPageObjectAtPosition(testPoint, types);
        renderer.close();
    }

    @Test(expected = IllegalStateException.class)
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_whenRendererClosed() throws IOException {
        PdfRenderer renderer = createRenderer(ONE_IMAGE_PAGE_OBJECT, mContext);
        PdfRenderer.Page firstPage = renderer.openPage(0);
        renderer.close();
        PointF testPoint = new PointF(0f, 0f);
        int[] types = {IMAGE};
        firstPage.getTopPageObjectAtPosition(testPoint, types);
    }

    @Test(expected = NullPointerException.class)
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_whenPointIsNull() throws IOException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            int[] types = {IMAGE};
            firstPage.getTopPageObjectAtPosition(null, types);
        }
    }

    @Test(expected = NullPointerException.class)
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GET_TOP_PDF_PAGE_OBJECT_AT_POSITION)
    public void testGetTopPageObjectAtPosition_whenTypesIsNull() throws IOException {
        try (PdfRenderer renderer = createRenderer(PAGE_OBJECT_OVERLAPS, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            PointF testPoint = new PointF(0f, 0f);
            firstPage.getTopPageObjectAtPosition(testPoint, null);
        }
    }

    @Test
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_RENDER_PAGE_OBJECT_FLAGS)
    public void testCrudOperationOnPageObjectsAfterHidingThem() throws IOException {
        try (PdfRenderer renderer = createRenderer(R.raw.text_path_image_page_objects, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {
            RenderParams renderParams =
                    new RenderParams.Builder(RenderParams.RENDER_MODE_FOR_DISPLAY)
                            .setRenderPageObjectFlags(
                                    RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_TEXT
                                            | RenderParams.RENDER_PAGE_OBJECT_EXCLUDE_PATH)
                            .build();
            firstPage.render(
                    Bitmap.createBitmap(A4_WIDTH_PTS, A4_HEIGHT_PTS, Bitmap.Config.ARGB_8888),
                    null,
                    null,
                    renderParams);
            List<Pair<Integer, PdfPageObject>> pageObjects = firstPage.getPageObjects();
            // Ensure get operation works even after hiding page objects.
            assertThat(pageObjects).hasSize(3);
            assertThat(pageObjects.get(0).second.getPdfObjectType())
                    .isEqualTo(PdfPageObjectType.TEXT);
            // Updated a Hidden PageObject.
            PdfPageTextObject textObject = (PdfPageTextObject) pageObjects.get(0).second;
            textObject.setText("ByeBye");
            textObject.setStrokeWidth(10f);
            boolean result = firstPage.updatePageObject(pageObjects.get(0).first, textObject);
            assertThat(result).isTrue();
            // Remove a hidden page object.
            firstPage.removePageObject(2);
            List<Pair<Integer, PdfPageObject>> updatedPageObjects = firstPage.getPageObjects();
            // Assert that the remove operation is successful.
            assertThat(updatedPageObjects).hasSize(2);
            PdfPageTextObject updatedTextObject =
                    (PdfPageTextObject) updatedPageObjects.get(0).second;
            // Assert the updated page object properties.
            assertThat(updatedTextObject.getText()).isEqualTo("ByeBye");
            assertThat(updatedTextObject.getStrokeWidth()).isEqualTo(10f);
            assertThat(updatedPageObjects.get(1).second.getPdfObjectType()).isEqualTo(IMAGE);
        }
    }

    @Test
    @SdkSuppress(
            minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM,
            codeName = "VanillaIceCream")
    public void testRemovingAnnotationBeforeFormWidgetInAnnotsArray_DoesntImpactWidgetIndex()
            throws IOException {
        try (PdfRenderer renderer =
                        createRenderer(
                                ONE_HIGHLIGHT_ANNOTATION_ONE_FORM_WIDGET_TEXTFIELD, mContext);
                PdfRenderer.Page firstPage = renderer.openPage(0)) {

            List<Pair<Integer, PdfAnnotation>> annotations = firstPage.getPageAnnotations();
            assertThat(annotations.size()).isEqualTo(1);
            assertThat(annotations.get(0).second).isNotNull();
            assertThat(annotations.get(0).second.getPdfAnnotationType())
                    .isEqualTo(PdfAnnotationType.HIGHLIGHT);

            // Get FormWidgetInfos
            List<FormWidgetInfo> widgetInfos = firstPage.getFormWidgetInfos();
            assertThat(widgetInfos.size()).isEqualTo(1);
            assertThat(widgetInfos.get(0).getWidgetType())
                    .isEqualTo(FormWidgetInfo.WIDGET_TYPE_TEXTFIELD);
            assertThat(widgetInfos.get(0).getWidgetIndex()).isEqualTo(0);

            // Create FormEditRecord
            FormEditRecord editRecordSetText =
                    new FormEditRecord.Builder(
                                    FormEditRecord.EDIT_TYPE_SET_TEXT,
                                    /* pageNumber= */ 0,
                                    /* widgetIndex= */ widgetInfos.get(0).getWidgetIndex())
                            .setText("Edit Text")
                            .build();

            // Remove highlight annotation
            firstPage.removePageAnnotation(annotations.get(0).first);

            // Get FormWidgetInfos again
            List<FormWidgetInfo> widgetInfosAfterRemovingAnnotation =
                    firstPage.getFormWidgetInfos();
            assertThat(widgetInfosAfterRemovingAnnotation.size()).isEqualTo(1);
            FormWidgetInfo widgetInfoBeforeEdit = widgetInfosAfterRemovingAnnotation.get(0);
            assertThat(widgetInfoBeforeEdit.getWidgetType())
                    .isEqualTo(FormWidgetInfo.WIDGET_TYPE_TEXTFIELD);
            assertThat(widgetInfoBeforeEdit.getWidgetIndex()).isEqualTo(0);

            // Apply edit after removal of annotation
            List<Rect> invalidatedRects = firstPage.applyEdit(editRecordSetText);
            assertThat(invalidatedRects).isNotNull();
            assertThat(invalidatedRects.size()).isGreaterThan(0);

            // GetFormWidget and Index as before and validate the set text after applying edit
            assertThat(
                            firstPage
                                    .getFormWidgetInfoAtIndex(widgetInfoBeforeEdit.getWidgetIndex())
                                    .getTextValue())
                    .isEqualTo("Edit Text");
        }
    }

    private void assertSamplePdfPage(PdfRenderer.Page page, PdfRenderer.Page expectedPage) {
        assertThat(page.getHeight()).isEqualTo(expectedPage.getHeight());
        assertThat(page.getWidth()).isEqualTo(expectedPage.getWidth());
    }

    private void assertPageSelection(PageSelection pageSelection, int expectedRectsSize,
            int expectedPageNumber) {
        assertThat(pageSelection.getPage()).isEqualTo(expectedPageNumber);
        assertThat(pageSelection.getSelectedTextContents()).isNotEmpty();
        assertThat(pageSelection.getSelectedTextContents().get(0).getBounds().size()).isEqualTo(
                expectedRectsSize);
    }

    private void assertRendererAfterClose(PdfRenderer renderer) {
        assertThrows(IllegalStateException.class, renderer::close);
        assertThrows(IllegalStateException.class, renderer::getPageCount);
        assertThrows(IllegalStateException.class, renderer::shouldScaleForPrinting);
        assertThrows(IllegalStateException.class, () -> renderer.openPage(0));

        if (SdkLevel.isAtLeastV()) {
            assertThrows(IllegalStateException.class, () -> renderer.write(null, true));
            assertThrows(IllegalStateException.class,
                    () -> renderer.getDocumentLinearizationType());
        }
    }

    private void assertOpenPage(PdfRenderer renderer) {
        assertThrows(IllegalArgumentException.class, () -> renderer.openPage(-1));
        Page page0 = renderer.openPage(0);
        page0.close();
        Page page1 = renderer.openPage(1);
        page1.close();
        assertThrows(IllegalArgumentException.class, () -> renderer.openPage(2));
    }

    private void assertPageSize(PdfRenderer renderer) {
        Page page = renderer.openPage(0);
        assertEquals(A4_HEIGHT_PTS, page.getHeight());
        assertEquals(A4_WIDTH_PTS, page.getWidth());
    }
}
