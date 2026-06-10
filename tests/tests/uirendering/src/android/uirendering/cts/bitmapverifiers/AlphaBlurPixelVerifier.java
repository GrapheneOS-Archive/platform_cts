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

package android.uirendering.cts.bitmapverifiers;

import android.graphics.Color;
import android.graphics.Rect;

import androidx.annotation.ColorInt;

public class AlphaBlurPixelVerifier extends BlurPixelVerifier {
    private final float mAlpha;
    private final int mSrcColor;
    private final int mDstColor;
    private final Rect mSrcRect;

    public AlphaBlurPixelVerifier(
            @ColorInt int srcColor,
            @ColorInt int dstColor,
            Rect srcRect,
            int blurRadius,
            float alpha) {
        super(srcColor, dstColor, srcRect, blurRadius);
        mAlpha = alpha;
        mSrcColor = srcColor;
        mDstColor = dstColor;
        mSrcRect = srcRect;
    }

    @Override
    @ColorInt
    protected int getExpectedColor(int x, int y) {
        int blurredColor = super.getExpectedColor(x, y);
        int originalColor = mSrcRect.contains(x, y) ? mSrcColor : mDstColor;

        float expectedRed =
                Color.red(blurredColor) * mAlpha + Color.red(originalColor) * (1.0f - mAlpha);
        float expectedGreen =
                Color.green(blurredColor) * mAlpha + Color.green(originalColor) * (1.0f - mAlpha);
        float expectedBlue =
                Color.blue(blurredColor) * mAlpha + Color.blue(originalColor) * (1.0f - mAlpha);

        int expected = Color.rgb((int) expectedRed, (int) expectedGreen, (int) expectedBlue);
        return expected;
    }
}
