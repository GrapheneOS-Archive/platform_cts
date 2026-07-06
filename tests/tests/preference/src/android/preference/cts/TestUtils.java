/*
 * Copyright (C) 2017 The Android Open Source Project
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

package android.preference.cts;

import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.app.UiModeManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.WindowInsets;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import java.util.List;

/**
 * Collection of helper utils for testing preferences.
 */
public class TestUtils {

    private static final long WAIT_TIMEOUT_MS = 3000;

    public final UiDevice mDevice;

    private final Context mContext;
    private final Instrumentation mInstrumentation;
    private final String mPackageName;
    private final UiAutomation mAutomation;
    private ActivityTestRule<?> mRule;

    TestUtils(ActivityTestRule<?> rule) {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        mContext = mInstrumentation.getTargetContext();
        mPackageName = mContext.getPackageName();
        mDevice = UiDevice.getInstance(mInstrumentation);
        mAutomation = mInstrumentation.getUiAutomation();
        mRule = rule;
    }

    void waitForIdle() {
        mDevice.waitForIdle(WAIT_TIMEOUT_MS);
    }

    Bitmap takeScreenshot() {
        // Only take a screenshot once the screen is stable enough.
        waitForIdle();

        Bitmap bt = mAutomation.takeScreenshot(mRule.getActivity().getWindow());
        assertNotNull("Screenshot must not return null", bt);

        // Crop-out the status bar to avoid flakiness with changing notifications / time.
        int statusBarHeight = getStatusBarHeight();

        // Crop-out the navigation bar to avoid flakiness with button animations.
        int navigationBarHeight = getNavigationBarHeight();

        // Crop-out the right side for the scrollbar which may or may not be visible.
        // On wearable devices the scroll bar is a curve and occupies 20% of the right side.
        int xToCut = isOnWatchUiMode() ? bt.getWidth() / 5 : bt.getWidth() / 20;
        int yToCut = statusBarHeight;

        if (hasVerticalNavBar()) {
            xToCut += navigationBarHeight;
        } else {
            yToCut += navigationBarHeight;
        }

        bt =
                Bitmap.createBitmap(
                        bt, 0, statusBarHeight, bt.getWidth() - xToCut, bt.getHeight() - yToCut);

        return bt;
    }

    void tapOnViewWithText(String text) {
        UiObject2 object = getTextObject(text);
        if (object == null) {
            object = scrollToAndGetTextObject(text);
        }

        if (object != null) {
            object.click();
            waitForIdle();
        } else {
            throw new AssertionError("View with text '" + text + "' was not found!");
        }
    }

    boolean isTextShown(String text) {
        if (getTextObject(text) != null) {
            return true;
        }
        return scrollToAndGetTextObject(text) != null;
    }

    boolean isTextHidden(String text) {
        return mDevice.wait(Until.gone(By.text(text).pkg(mPackageName)), WAIT_TIMEOUT_MS);
    }

    boolean isTextFocused(String text) {
        UiObject2 object = getTextObject(text);
        return object != null && object.isFocused();
    }

    boolean isOnWatchUiMode() {
        UiModeManager uiModeManager = mContext.getSystemService(UiModeManager.class);
        return uiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_WATCH;
    }

    private int getStatusBarHeight() {
        WindowInsets insets = mRule.getActivity().getWindow().getDecorView().getRootWindowInsets();
        return insets != null ? insets.getSystemWindowInsetTop() : 0;
    }

    private int getNavigationBarHeight() {
        WindowInsets insets = mRule.getActivity().getWindow().getDecorView().getRootWindowInsets();
        return insets != null ? insets.getSystemWindowInsetBottom() : 0;
    }

    private boolean hasVerticalNavBar() {
        Rect displayFrame = new Rect();
        final Activity activity = mRule.getActivity();
        activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(displayFrame);
        DisplayMetrics dm = new DisplayMetrics();
        activity.getDisplay().getRealMetrics(dm);
        return dm.heightPixels == displayFrame.bottom;
    }

    private UiObject2 getTextObject(String text) {
        return mDevice.wait(Until.findObject(By.text(text).pkg(mPackageName)), WAIT_TIMEOUT_MS);
    }

    private UiObject2 scrollToAndGetTextObject(String text) {
        UiObject2 appArea =
                mDevice.wait(
                        Until.findObject(By.pkg(mPackageName).res("android:id/content")),
                        WAIT_TIMEOUT_MS);

        if (appArea == null) {
            return null; // Layout hasn't rendered properly
        }

        List<UiObject2> scrollableViewList = appArea.findObjects(By.scrollable(true));
        for (UiObject2 scrollableView : scrollableViewList) {
            // Swipe far away from the edges to avoid triggering navigation gestures
            scrollableView.setGestureMarginPercentage(0.25f);

            while (scrollableView.scroll(Direction.UP, 1.0f)) {
                mDevice.waitForIdle();
            }

            UiObject2 target = scrollableView.findObject(By.text(text));
            if (target != null) {
                return target;
            }

            // Now scroll down incrementally to find the text object.
            boolean moreToScrollDown = true;
            while (moreToScrollDown) {
                // Scroll down incrementally to avoid skipping the view on slower systems
                moreToScrollDown =
                        scrollableView.scroll(
                                Direction.DOWN, 0.2f, /* pixels per second to scroll */ 1000);
                mDevice.waitForIdle();

                target = scrollableView.findObject(By.text(text));
                if (target != null) {
                    return target;
                }
            }
        }
        return null;
    }
}
