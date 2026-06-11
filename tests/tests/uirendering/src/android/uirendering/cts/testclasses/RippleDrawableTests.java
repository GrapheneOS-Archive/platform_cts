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

package android.uirendering.cts.testclasses;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Picture;
import android.graphics.Rect;
import android.graphics.drawable.PictureDrawable;
import android.graphics.drawable.RippleDrawable;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.uirendering.cts.R;
import android.uirendering.cts.bitmapverifiers.BitmapVerifier;
import android.uirendering.cts.testinfrastructure.ActivityTestBase;
import android.uirendering.cts.testinfrastructure.ViewInitializer;
import android.widget.FrameLayout;

import androidx.test.InstrumentationRegistry;
import androidx.test.filters.MediumTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.graphics.hwui.flags.Flags;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;

@MediumTest
@RunWith(AndroidJUnit4.class)
public class RippleDrawableTests extends ActivityTestBase {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;

    @Before
    public void setup() {
        mContext = InstrumentationRegistry.getTargetContext();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_RIPPLE_DRAWABLE_HW_ACCEL_MASK)
    public void testRippleWithHardwareAcceleratedMask() {
        // Create a hardware bitmap to force HW acceleration in Picture
        Bitmap softwareBitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
        softwareBitmap.eraseColor(Color.BLUE);
        Bitmap hardwareBitmap = softwareBitmap.copy(Bitmap.Config.HARDWARE, false);

        Picture picture = new Picture();
        Canvas recordingCanvas = picture.beginRecording(10, 10);
        recordingCanvas.drawBitmap(hardwareBitmap, 0, 0, null);
        picture.endRecording();

        assertTrue(
                "Picture should require HW acceleration", picture.requiresHardwareAcceleration());

        PictureDrawable maskDrawable = new PictureDrawable(picture);

        RippleDrawable rippleDrawable =
                new RippleDrawable(ColorStateList.valueOf(Color.RED), null, maskDrawable);

        CountDownLatch readyFence = new CountDownLatch(1);

        ViewInitializer initializer =
                view -> {
                    FrameLayout layout = view.findViewById(R.id.frame_layout);
                    layout.setBackground(rippleDrawable);
                    layout.drawableHotspotChanged(5, 5); // Center of 10x10 mask
                    layout.setPressed(true);
                    rippleDrawable.jumpToCurrentState();
                };

        // We only test hardware rendering here because the HW mask is not supported in SW rendering
        // and would crash (which is expected but we want to test the success path in HW).
        createTest()
                .addLayout(R.layout.frame_layout, initializer, true, readyFence)
                .runWithVerifier(
                        new BitmapVerifier() {
                            @Override
                            public boolean verify(
                                    int[] pixels, int offset, int stride, int width, int height) {
                                Rect maskRect = new Rect(0, 0, 10, 10);
                                for (int y = 0; y < height; y++) {
                                    for (int x = 0; x < width; x++) {
                                        int color = pixels[indexFromXAndY(x, y, stride, offset)];
                                        boolean isInsideMask = maskRect.contains(x, y);
                                        if (isInsideMask && color == Color.WHITE) {
                                            return false;
                                        } else if (!isInsideMask && color != Color.WHITE) {
                                            return false;
                                        }
                                    }
                                }
                                return true;
                            }
                        });
    }
}
