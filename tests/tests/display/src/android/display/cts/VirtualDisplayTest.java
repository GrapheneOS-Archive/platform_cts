/*
 * Copyright (C) 2013 The Android Open Source Project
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

package android.display.cts;

import static android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS;
import static android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.app.ActivityOptions;
import android.app.Presentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.hardware.display.VirtualDisplayConfig;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.platform.test.annotations.AsbSecurityTest;
import android.provider.Settings;
import android.server.wm.IgnoreOrientationRequestSession;
import android.server.wm.UiDeviceUtils;
import android.server.wm.WindowManagerStateHelper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.Surface;
import android.view.ViewGroup.LayoutParams;
import android.widget.ImageView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.AdoptShellPermissionsRule;
import com.android.compatibility.common.util.DisplayStateManager;
import com.android.compatibility.common.util.FeatureUtil;
import com.android.compatibility.common.util.SettingsStateKeeperRule;
import com.android.compatibility.common.util.StateKeeperRule;
import com.android.compatibility.common.util.SystemUtil;
import com.android.compatibility.common.util.UserSettings.Namespace;

import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.ByteBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Tests that applications can create virtual displays and present content on them.
 *
 * This CTS test is unable to test public virtual displays since special permissions
 * are required.  See also framework VirtualDisplayTest unit tests.
 */
@RunWith(AndroidJUnit4.class)
public class VirtualDisplayTest {
    private static final String TAG = "VirtualDisplayTest";

    private static final String NAME = TAG;
    private static final int WIDTH = 720;
    private static final int HEIGHT = 480;
    private static final int DENSITY = DisplayMetrics.DENSITY_MEDIUM;
    private static final float REQUESTED_REFRESH_RATE = 30.0f;
    private static final int TIMEOUT = 40000;

    // Colors that we use as a signal to determine whether some desired content was
    // drawn.  The colors themselves doesn't matter but we choose them to have with distinct
    // values for each color channel so as to detect possible RGBA vs. BGRA buffer format issues.
    // We should only observe RGBA buffers but some graphics drivers might incorrectly
    // deliver BGRA buffers to virtual displays instead.
    private static final int BLUEISH = 0xff1122ee;
    private static final int GREENISH = 0xff33dd44;

    private Context mContext;
    private DisplayManager mDisplayManager;
    private WindowManagerStateHelper mWindowManagerStateHelper;
    private Handler mHandler;
    private final Lock mImageReaderLock = new ReentrantLock(true /*fair*/);
    private ImageReader mImageReader;
    private Surface mSurface;
    private ImageListener mImageListener;
    private HandlerThread mCheckThread;
    private Handler mCheckHandler;

    @Rule(order = 0)
    public AdoptShellPermissionsRule mAdoptShellPermissionsRule =
            new AdoptShellPermissionsRule(
                    InstrumentationRegistry.getInstrumentation().getUiAutomation(),
                    Manifest.permission.ADD_TRUSTED_DISPLAY,
                    Manifest.permission.WRITE_SECURE_SETTINGS);

    @ClassRule
    public static final SettingsStateKeeperRule mAreUserDisabledHdrFormatsAllowedSettingsKeeper =
            new SettingsStateKeeperRule(
                    InstrumentationRegistry.getInstrumentation().getTargetContext(),
                    Namespace.GLOBAL, Settings.Global.ARE_USER_DISABLED_HDR_FORMATS_ALLOWED);

    @ClassRule
    public static final SettingsStateKeeperRule mUserDisabledHdrFormatsSettingsKeeper =
            new SettingsStateKeeperRule(
                    InstrumentationRegistry.getInstrumentation().getTargetContext(),
                    Namespace.GLOBAL, Settings.Global.USER_DISABLED_HDR_FORMATS);

    @Rule(order = 1)
    public StateKeeperRule<DisplayStateManager.DisplayState> mDisplayManagerStateKeeper =
            new StateKeeperRule<>(new DisplayStateManager(
                    InstrumentationRegistry.getInstrumentation().getTargetContext()));

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        mDisplayManager = (DisplayManager)mContext.getSystemService(Context.DISPLAY_SERVICE);
        mWindowManagerStateHelper = new WindowManagerStateHelper();
        mHandler = new Handler(Looper.getMainLooper());
        mImageListener = new ImageListener();
        // thread for image checking
        mCheckThread = new HandlerThread("TestHandler");
        mCheckThread.start();
        mCheckHandler = new Handler(mCheckThread.getLooper());

        mImageReaderLock.lock();
        try {
            mImageReader = ImageReader.newInstance(WIDTH, HEIGHT, PixelFormat.RGBA_8888, 2);
            mImageReader.setOnImageAvailableListener(mImageListener, mCheckHandler);
            mSurface = mImageReader.getSurface();
        } finally {
            mImageReaderLock.unlock();
        }
    }

    @After
    public void tearDown() throws Exception {
        mImageReaderLock.lock();
        try {
            mImageReader.close();
            mImageReader = null;
            mSurface = null;
        } finally {
            mImageReaderLock.unlock();
        }
        mCheckThread.quit();
    }

    /**
     * Ensures that an application can create a private virtual display and show
     * its own windows on it.
     */
    @Test
    @AsbSecurityTest(cveBugId = 141745510)
    public void testPrivateVirtualDisplay() throws Exception {
        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface, 0);
        assertNotNull("virtual display must not be null", virtualDisplay);

        Display display = virtualDisplay.getDisplay();
        try {
            assertDisplayRegistered(display, Display.FLAG_PRIVATE);
            assertEquals(mSurface, virtualDisplay.getSurface());

            // Show a private presentation on the display.
            assertDisplayCanShowPresentation("private presentation window",
                    display, BLUEISH, 0);
        } finally {
            virtualDisplay.release();
        }
        assertDisplayUnregistered(display);
    }

    /**
     * Ensures that an application can create a private presentation virtual display and show
     * its own windows on it.
     */
    @Test
    @AsbSecurityTest(cveBugId = 141745510)
    public void testPrivatePresentationVirtualDisplay() throws Exception {
        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION);
        assertNotNull("virtual display must not be null", virtualDisplay);

        Display display = virtualDisplay.getDisplay();
        try {
            assertDisplayRegistered(display, Display.FLAG_PRIVATE | Display.FLAG_PRESENTATION);
            assertEquals(mSurface, virtualDisplay.getSurface());

            // Show a private presentation on the display.
            assertDisplayCanShowPresentation("private presentation window",
                    display, BLUEISH, 0);
        } finally {
            virtualDisplay.release();
        }
        assertDisplayUnregistered(display);
    }

    /**
     * Ensures that an application can create a private virtual display and show
     * its own windows on it where the surface is attached or detached dynamically.
     */
    @Test
    @AsbSecurityTest(cveBugId = 141745510)
    public void testPrivateVirtualDisplayWithDynamicSurface() throws Exception {
        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, null, 0);
        assertNotNull("virtual display must not be null", virtualDisplay);

        Display display = virtualDisplay.getDisplay();
        try {
            assertDisplayRegistered(display, Display.FLAG_PRIVATE);
            assertNull(virtualDisplay.getSurface());

            // Attach the surface.
            virtualDisplay.setSurface(mSurface);
            assertEquals(mSurface, virtualDisplay.getSurface());

            // Show a private presentation on the display.
            assertDisplayCanShowPresentation("private presentation window",
                    display, BLUEISH, 0);

            // Detach the surface.
            virtualDisplay.setSurface(null);
            assertNull(virtualDisplay.getSurface());
        } finally {
            virtualDisplay.release();
        }
        assertDisplayUnregistered(display);
    }

    /**
     * Ensures that {@link DisplayManager#VIRTUAL_DISPLAY_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS} will
     * be clear if an application creates an virtual display without the
     * flag {@link DisplayManager#VIRTUAL_DISPLAY_FLAG_TRUSTED}.
     */
    @Test
    public void testUntrustedSysDecorVirtualDisplay() throws Exception {
        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface,
                VIRTUAL_DISPLAY_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS);
        assertNotNull("virtual display must not be null", virtualDisplay);

        Display display = virtualDisplay.getDisplay();
        try {
            // Verify that the created virtual display doesn't have flags
            // FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS.
            assertDisplayRegistered(display, Display.FLAG_PRIVATE);
            assertEquals(mSurface, virtualDisplay.getSurface());

            // Show a private presentation on the display.
            assertDisplayCanShowPresentation("private presentation window",
                    display, BLUEISH, 0);
        } finally {
            virtualDisplay.release();
        }
        assertDisplayUnregistered(display);
    }

    /**
     * Ensures that throws {@link SecurityException} when an application creates a trusted virtual
     * display without holding the permission {@code ADD_TRUSTED_DISPLAY}.
     */
    @Test
    public void testTrustedVirtualDisplay() {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();
        assertThrows(
                "SecurityException must be thrown if a trusted virtual display is created without"
                        + "holding the permission ADD_TRUSTED_DISPLAY.",
                SecurityException.class,
                () -> mDisplayManager.createVirtualDisplay(
                        NAME, WIDTH, HEIGHT, DENSITY, mSurface, VIRTUAL_DISPLAY_FLAG_TRUSTED));
    }

    /**
     * Ensures that detaching the display surface turns the display off and attaching a surface will
     * turn it on only if the power group is already on.
     */
    @Test
    public void testSetSurface_togglesDisplayState() throws Exception {
        assumeTrue(supportsActivitiesOnSecondaryDisplays());

        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
        Display display = virtualDisplay.getDisplay();

        try {
            launchTestActivityOnDisplay(display.getDisplayId());
            assertEquals(display.getState(), Display.STATE_ON);
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                virtualDisplay.setSurface(null);
                assertTrue(waiter.stateChanged());
                assertEquals(display.getState(), Display.STATE_OFF);
            }
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                virtualDisplay.setSurface(mSurface);
                assertTrue(waiter.stateChanged());
                assertEquals(display.getState(), Display.STATE_ON);
            }
        } finally {
            // Avoid flakiness when the display is released while the activity is being relaunched.
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            virtualDisplay.release();
        }
        assertDisplayUnregistered(display);
    }

    /**
     * Ensures that the power group state is propagated to the display state and that attaching the
     * display surface does not turn on the display if the power group is off.
     */
    @Test
    public void testSetSurface_powerGroupOff_doesNotTurnOnDisplay() throws Exception {
        assumeTrue(supportsActivitiesOnSecondaryDisplays());

        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
        Display display = virtualDisplay.getDisplay();

        try {
            launchTestActivityOnDisplay(display.getDisplayId());
            assertEquals(display.getState(), Display.STATE_ON);
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                UiDeviceUtils.pressSleepButton();
                assertTrue(waiter.stateChanged());
                assertEquals(display.getState(), Display.STATE_OFF);
            }
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                virtualDisplay.setSurface(null);
                assertFalse(waiter.stateChanged());
                assertEquals(display.getState(), Display.STATE_OFF);
            }
            {
                // Attaching a surface does not turn on the display because the power group is off.
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                virtualDisplay.setSurface(mSurface);
                assertFalse(waiter.stateChanged());
                assertEquals(display.getState(), Display.STATE_OFF);
            }
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                UiDeviceUtils.pressWakeupButton();
                assertTrue(waiter.stateChanged());
                assertEquals(display.getState(), Display.STATE_ON);
            }
        } finally {
            UiDeviceUtils.pressWakeupButton();
            // Avoid flakiness when the display is released while the activity is being relaunched.
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            virtualDisplay.release();
        }
        assertDisplayUnregistered(display);
    }

    /** Ensures that the power group state is reflected in the display state upon its creation. */
    @Test
    public void testCreateDisplay_nonNullSurface_powerGroupOff_displayStateIsOff()
            throws Exception {
        assumeScreenOffSupported();
        assumeTrue(supportsActivitiesOnSecondaryDisplays());

        VirtualDisplay virtualDisplay = null;
        Display display = null;
        try {
            Display defaultDisplay = mDisplayManager.getDisplay(Display.DEFAULT_DISPLAY);
            DisplayChangeWaiter defaultWaiter = new DisplayChangeWaiter(defaultDisplay);
            UiDeviceUtils.pressSleepButton();
            assertTrue(
                    "Default display did not transition to OFF initially",
                    defaultWaiter.stateChanged());
            assertEquals(Display.STATE_OFF, defaultDisplay.getState());

            virtualDisplay =
                    mDisplayManager.createVirtualDisplay(
                            NAME,
                            WIDTH,
                            HEIGHT,
                            DENSITY,
                            mSurface,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                                    | DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                                    | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
            display = virtualDisplay.getDisplay();

            assertTrue(
                    "Virtual display did not transition to OFF",
                    waitForFirstDisplayState(display, Display.STATE_OFF));
        } finally {
            UiDeviceUtils.pressWakeupButton();
            if (virtualDisplay != null) {
                // Avoid flakiness when display is released while the activity is being relaunched.
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                virtualDisplay.release();
            }
        }
        if (display != null) {
            assertDisplayUnregistered(display);
        }
    }

    /**
     * Ensures that an application can create a private virtual display with a requested
     * refresh rate and show its own windows on it.
     */
    @Test
    public void testVirtualDisplayWithRequestedRefreshRate() throws Exception {
        VirtualDisplayConfig config = new VirtualDisplayConfig.Builder(NAME, WIDTH, HEIGHT, DENSITY)
                .setSurface(mSurface)
                .setRequestedRefreshRate(REQUESTED_REFRESH_RATE)
                .build();
        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(config);
        assertNotNull("virtual display must not be null", virtualDisplay);
        Display display = virtualDisplay.getDisplay();
        try {
            assertDisplayRegistered(display, Display.FLAG_PRIVATE);
            assertEquals(mSurface, virtualDisplay.getSurface());

            assertEquals(display.getRefreshRate(), REQUESTED_REFRESH_RATE, 0.1f);
        } finally {
            virtualDisplay.release();
        }
        assertDisplayUnregistered(display);
    }

    /**
     * Ensures that an application can create a virtual display without a cutout.
     */
    @Test
    public void testVirtualDisplayWithoutCutout() {
        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(
                new VirtualDisplayConfig.Builder(NAME, WIDTH, HEIGHT, DENSITY)
                        .setSurface(mSurface)
                        .build());
        try {
            assertNull(virtualDisplay.getDisplay().getCutout());
        } finally {
            virtualDisplay.release();
        }
        assertDisplayUnregistered(virtualDisplay.getDisplay());
    }

    /**
     * Ensures that an application can create a virtual display with a cutout.
     */
    @Test
    public void testVirtualDisplayWithCutout() {
        DisplayCutout cutout = new DisplayCutout(
                /* safeInsets= */ Insets.of(0, 0, 0, 0),
                /* boundLeft= */ new Rect(5, 6, 7, 8),
                /* boundTop= */ new Rect(9, 10, 11, 12),
                /* boundRight= */ new Rect(13, 14, 15, 16),
                /* boundBottom= */ new Rect(17, 18, 19, 20),
                /* waterfallInsets= */ Insets.of(21, 22, 23, 24));
        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(
                new VirtualDisplayConfig.Builder(NAME, WIDTH, HEIGHT, DENSITY)
                        .setSurface(mSurface)
                        .setDisplayCutout(cutout)
                        .build());
        try {
            // The safe insets are always computed by WindowManager based on the waterfall insets
            // and the bounds. The values passed to the DisplayCutout constructor don't matter as
            // they will be overridden by WindowManager. So do not validate the safe insets.
            DisplayCutout actualCutout = virtualDisplay.getDisplay().getCutout();
            assertEquals(actualCutout.getBoundingRectLeft(), cutout.getBoundingRectLeft());
            assertEquals(actualCutout.getBoundingRectTop(), cutout.getBoundingRectTop());
            assertEquals(actualCutout.getBoundingRectRight(), cutout.getBoundingRectRight());
            assertEquals(actualCutout.getBoundingRectBottom(), cutout.getBoundingRectBottom());
            assertEquals(actualCutout.getWaterfallInsets(), cutout.getWaterfallInsets());
        } finally {
            virtualDisplay.release();
        }
        assertDisplayUnregistered(virtualDisplay.getDisplay());
    }

    @Test
    public void testVirtualDisplayRotatesWithContent() throws Exception {
        assumeTrue(supportsActivitiesOnSecondaryDisplays());

        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT);
        assertNotNull("virtual display must not be null", virtualDisplay);

        Display display = virtualDisplay.getDisplay();
        assertEquals(Surface.ROTATION_0, display.getRotation());
        try (IgnoreOrientationRequestSession unused =
                     new IgnoreOrientationRequestSession(/* enable= */ false)) {
            assumeTrue(supportsRotation(virtualDisplay.getDisplay().getDisplayId()));
            SimpleActivity activity = launchTestActivityOnDisplay(display.getDisplayId());
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                assertTrue(waiter.rotationChanged());
                assertEquals(getExpectedPortraitRotation(), display.getRotation());
            }
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                assertTrue(waiter.rotationChanged());
                assertEquals(Surface.ROTATION_0, display.getRotation());
            }
        } finally {
            // Avoid flakiness when display is released while the activity is being relaunched.
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            virtualDisplay.release();
        }
        assertDisplayUnregistered(display);
    }

    @Test
    public void testVirtualDisplayDoesNotRotateWithContent() throws Exception {
        assumeTrue(supportsActivitiesOnSecondaryDisplays());

        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
        assertNotNull("virtual display must not be null", virtualDisplay);

        Display display = virtualDisplay.getDisplay();
        assertEquals(Surface.ROTATION_0, display.getRotation());
        SimpleActivity activity = null;
        try {
            activity = launchTestActivityOnDisplay(display.getDisplayId());
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                assertFalse(waiter.rotationChanged());
                assertEquals(Surface.ROTATION_0, display.getRotation());
            }
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                assertFalse(waiter.rotationChanged());
                assertEquals(Surface.ROTATION_0, display.getRotation());
            }
        } finally {
            // Clean up after the test completes.
            if (activity != null) {
                activity.finish();
            }
            // Avoid flakiness when display is released while the activity is being relaunched.
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            virtualDisplay.release();
        }
        assertDisplayUnregistered(display);
    }

    @Test
    public void testRotateVirtualDisplay_invalidRotationValue_throws() {
        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface, /* flags= */ 0);
        assertNotNull("virtual display must not be null", virtualDisplay);

        try {
            assertThrows(IllegalArgumentException.class, () -> virtualDisplay.setRotation(-1));
            assertThrows(IllegalArgumentException.class, () -> virtualDisplay.setRotation(4));
        } finally {
            virtualDisplay.release();
        }
        assertDisplayUnregistered(virtualDisplay.getDisplay());
    }

    @Test
    public void testRotateVirtualDisplay() throws Exception {
        assumeTrue(supportsActivitiesOnSecondaryDisplays());

        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
        assertNotNull("virtual display must not be null", virtualDisplay);

        Display display = virtualDisplay.getDisplay();
        assertEquals(Surface.ROTATION_0, display.getRotation());
        try {
            // Without an activity we're not going to receive display rotation changes
            launchTestActivityOnDisplay(display.getDisplayId());
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                virtualDisplay.setRotation(Surface.ROTATION_270);
                assertTrue(waiter.rotationChanged());
                assertEquals(Surface.ROTATION_270, display.getRotation());

            }
            {
                // Set the current rotation as the new rotation and check that this does NOT
                // result in a rotation event.
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                virtualDisplay.setRotation(Surface.ROTATION_270);
                assertFalse(waiter.rotationChanged());
                assertEquals(Surface.ROTATION_270, display.getRotation());
            }
            {
                DisplayChangeWaiter waiter = new DisplayChangeWaiter(display);
                virtualDisplay.setRotation(Surface.ROTATION_0);
                assertTrue(waiter.rotationChanged());
                assertEquals(Surface.ROTATION_0, display.getRotation());
            }
        } finally {
            // Avoid flakiness when display is released while the activity is being relaunched.
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            virtualDisplay.release();
        }
        assertDisplayUnregistered(display);
    }

    @Test
    public void testHdrApiMethods() {
        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface, /*flags*/ 0);
        try {
            assertFalse(virtualDisplay.getDisplay().isHdr());
            assertNull(virtualDisplay.getDisplay().getHdrCapabilities());
        } finally {
            virtualDisplay.release();
        }
    }

    @Test
    public void testGetHdrCapabilitiesWithUserDisabledFormats() {
        VirtualDisplay virtualDisplay = mDisplayManager.createVirtualDisplay(NAME,
                WIDTH, HEIGHT, DENSITY, mSurface, /*flags*/ 0);
        mDisplayManager.setAreUserDisabledHdrTypesAllowed(false);
        int[] userDisabledHdrTypes = {
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION,
                Display.HdrCapabilities.HDR_TYPE_HLG};
        mDisplayManager.setUserDisabledHdrTypes(userDisabledHdrTypes);

        try {
            assertFalse(virtualDisplay.getDisplay().isHdr());
            assertNull(virtualDisplay.getDisplay().getHdrCapabilities());
        } finally {
            virtualDisplay.release();
        }
    }

    private void assertDisplayRegistered(Display display, int flags) {
        assertNotNull("display object must not be null", display);
        assertTrue("display must be valid", display.isValid());
        assertTrue("display id must be unique",
                display.getDisplayId() != Display.DEFAULT_DISPLAY);
        assertEquals("display must have correct flags", flags, display.getFlags());
        assertEquals("display name must match supplied name", NAME, display.getName());
        Point size = new Point();
        display.getSize(size);
        assertEquals("display width must match supplied width", WIDTH, size.x);
        assertEquals("display height must match supplied height", HEIGHT, size.y);
        assertEquals("display rotation must be 0",
                Surface.ROTATION_0, display.getRotation());
        assertNotNull("display must be registered",
                findDisplay(mDisplayManager.getDisplays(), NAME));

        if ((flags & Display.FLAG_PRESENTATION) != 0) {
            assertNotNull("display must be registered as a presentation display",
                    findDisplay(mDisplayManager.getDisplays(
                            DisplayManager.DISPLAY_CATEGORY_PRESENTATION), NAME));
        } else {
            assertNull("display must not be registered as a presentation display",
                    findDisplay(mDisplayManager.getDisplays(
                            DisplayManager.DISPLAY_CATEGORY_PRESENTATION), NAME));
        }
    }

    private void assertDisplayUnregistered(Display display) {
        assertNull("display must no longer be registered after being removed",
                findDisplay(mDisplayManager.getDisplays(), NAME));
        assertFalse("display must no longer be valid", display.isValid());
    }

    private void assertDisplayCanShowPresentation(String message, final Display display,
            final int color, final int windowFlags) {
        // At this point, we should not have seen any blue.
        assertTrue(message + ": display should not show content before window is shown",
                mImageListener.getColor() != color);

        final TestPresentation[] presentation = new TestPresentation[1];
        try {
            // Show the presentation.
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    presentation[0] = new TestPresentation(mContext, display,
                            color, windowFlags);
                    presentation[0].show();
                }
            });

            // Wait for the blue to be seen.
            assertTrue(message + ": display should show content after window is shown",
                    mImageListener.waitForColor(color, TIMEOUT));
        } finally {
            if (presentation[0] != null) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        presentation[0].dismiss();
                    }
                });
            }
        }
    }

    private void assumeScreenOffSupported() {
        assumeFalse(
                "Skipping test: Automotive main display is always on",
                FeatureUtil.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));
        assumeFalse(
                "Skipping test: TVs may start screen saver instead of turning screen off",
                FeatureUtil.hasSystemFeature(PackageManager.FEATURE_LEANBACK));
    }

    private SimpleActivity launchTestActivityOnDisplay(int displayId) {
        Intent intent = new Intent(getApplicationContext(), SimpleActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ActivityOptions activityOptions = ActivityOptions.makeBasic();
        activityOptions.setLaunchDisplayId(displayId);
        return (SimpleActivity)
                SystemUtil.runWithShellPermissionIdentity(
                        () ->
                                InstrumentationRegistry.getInstrumentation()
                                        .startActivitySync(intent, activityOptions.toBundle()));
    }

    private boolean supportsActivitiesOnSecondaryDisplays() {
        return mContext.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS);
    }

    private boolean supportsRotation(int displayId) {
        final boolean supportsLandscape = mContext.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_SCREEN_LANDSCAPE);
        final boolean supportsPortrait = mContext.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_SCREEN_PORTRAIT);
        mWindowManagerStateHelper.computeState();
        final boolean isFixedToUserRotation =
                mWindowManagerStateHelper.isFixedToUserRotation(displayId);
        return (supportsLandscape && supportsPortrait && !isFixedToUserRotation)
                || (!supportsLandscape && !supportsPortrait && !isFixedToUserRotation);
    }

    private void runOnUiThread(Runnable runnable) {
        Runnable waiter = new Runnable() {
            @Override
            public void run() {
                synchronized (this) {
                    notifyAll();
                }
            }
        };
        synchronized (waiter) {
            mHandler.post(runnable);
            mHandler.post(waiter);
            try {
                waiter.wait(TIMEOUT);
            } catch (InterruptedException ex) {
            }
        }
    }

    private Display findDisplay(Display[] displays, String name) {
        for (int i = 0; i < displays.length; i++) {
            if (displays[i].getName().equals(name)) {
                return displays[i];
            }
        }
        return null;
    }

    private int getExpectedPortraitRotation() {
        if (mContext.getResources().getBoolean(Resources.getSystem().getIdentifier(
                "config_reverseDefaultRotation", "bool", "android"))) {
            return Surface.ROTATION_90;
        } else {
            return Surface.ROTATION_270;
        }
    }

    private final class DisplayChangeWaiter {
        private static final int DISPLAY_CHANGE_TIMEOUT_SECS = 5;

        private final Display mDisplay;
        private int mCurrentRotation;
        private int mCurrentState;
        final CountDownLatch mRotationChangedLatch = new CountDownLatch(1);
        final CountDownLatch mStateChangedLatch = new CountDownLatch(1);

        private final DisplayManager.DisplayListener mListener =
                new DisplayManager.DisplayListener() {
                    @Override
                    public void onDisplayAdded(int displayId) {}

                    @Override
                    public void onDisplayRemoved(int displayId) {}

                    @Override
                    public void onDisplayChanged(int displayId) {
                        if (mDisplay.getDisplayId() != displayId) {
                            return;
                        }
                        if (mCurrentRotation != mDisplay.getRotation()) {
                            mCurrentRotation = mDisplay.getRotation();
                            mRotationChangedLatch.countDown();
                        }
                        if (mCurrentState != mDisplay.getState()) {
                            mCurrentState = mDisplay.getState();
                            mStateChangedLatch.countDown();
                        }
                    }
                };

        DisplayChangeWaiter(Display display) {
            mDisplay = display;
            mCurrentRotation = mDisplay.getRotation();
            mCurrentState = mDisplay.getState();
            Handler handler = new Handler(Looper.getMainLooper());
            mDisplayManager.registerDisplayListener(mListener, handler);
        }

        boolean rotationChanged() throws Exception {
            try {
                return mRotationChangedLatch.await(DISPLAY_CHANGE_TIMEOUT_SECS, TimeUnit.SECONDS);
            } finally {
                mDisplayManager.unregisterDisplayListener(mListener);
            }
        }

        boolean stateChanged() throws Exception {
            try {
                return mStateChangedLatch.await(DISPLAY_CHANGE_TIMEOUT_SECS, TimeUnit.SECONDS);
            } finally {
                mDisplayManager.unregisterDisplayListener(mListener);
            }
        }
    }

    private final class TestPresentation extends Presentation {
        private final int mColor;
        private final int mWindowFlags;

        public TestPresentation(Context context, Display display,
                int color, int windowFlags) {
            super(context, display);
            mColor = color;
            mWindowFlags = windowFlags;
        }

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);

            setTitle(TAG);
            getWindow().addFlags(mWindowFlags);

            // Create a solid color image to use as the content of the presentation.
            ImageView view = new ImageView(getContext());
            view.setImageDrawable(new ColorDrawable(mColor));
            view.setLayoutParams(new LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            setContentView(view);
        }
    }

    /**
     * Watches for an image with a large amount of some particular solid color to be shown.
     */
    private final class ImageListener
            implements ImageReader.OnImageAvailableListener {
        private int mColor = -1;

        public int getColor() {
            synchronized (this) {
                return mColor;
            }
        }

        public boolean waitForColor(int color, long timeoutMillis) {
            long timeoutTime = SystemClock.uptimeMillis() + timeoutMillis;
            synchronized (this) {
                while (mColor != color) {
                    long now = SystemClock.uptimeMillis();
                    if (now >= timeoutTime) {
                        return false;
                    }
                    try {
                        wait(timeoutTime - now);
                    } catch (InterruptedException ex) {
                    }
                }
                return true;
            }
        }

        @Override
        public void onImageAvailable(ImageReader reader) {
            mImageReaderLock.lock();
            try {
                if (reader != mImageReader) {
                    return;
                }

                Log.d(TAG, "New image available from virtual display.");
                // Get the latest buffer
                Image image = reader.acquireLatestImage();
                if (image != null) {
                    try {
                        // Scan for colors.
                        int color = scanImage(image);
                        synchronized (this) {
                            if (mColor != color) {
                                mColor = color;
                                notifyAll();
                            }
                        }
                    } finally {
                        image.close();
                    }
                }
            } finally {
                mImageReaderLock.unlock();
            }
        }

        private int scanImage(Image image) {
            final Image.Plane plane = image.getPlanes()[0];
            final ByteBuffer buffer = plane.getBuffer();
            final int width = image.getWidth();
            final int height = image.getHeight();
            final int pixelStride = plane.getPixelStride();
            final int rowStride = plane.getRowStride();
            final int rowPadding = rowStride - pixelStride * width;

            Log.d(TAG, "- Scanning image: width=" + width + ", height=" + height
                    + ", pixelStride=" + pixelStride + ", rowStride=" + rowStride);

            int offset = 0;
            int blackPixels = 0;
            int bluePixels = 0;
            int greenPixels = 0;
            int otherPixels = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int pixel = 0;
                    pixel |= (buffer.get(offset) & 0xff) << 16;     // R
                    pixel |= (buffer.get(offset + 1) & 0xff) << 8;  // G
                    pixel |= (buffer.get(offset + 2) & 0xff);       // B
                    pixel |= (buffer.get(offset + 3) & 0xff) << 24; // A
                    if (pixel == Color.BLACK || pixel == 0) {
                        blackPixels += 1;
                    } else if (pixel == BLUEISH) {
                        bluePixels += 1;
                    } else if (pixel == GREENISH) {
                        greenPixels += 1;
                    } else {
                        otherPixels += 1;
                        if (otherPixels < 10) {
                            Log.d(TAG, "- Found unexpected color: " + Integer.toHexString(pixel));
                        }
                    }
                    offset += pixelStride;
                }
                offset += rowPadding;
            }

            // Return a color if it represents more than one quarter of the pixels.
            // We use this threshold in case the display is being letterboxed when
            // mirroring so there might be large black bars on the sides, which is normal.
            Log.d(TAG, "- Pixels: " + blackPixels + " black, "
                    + bluePixels + " blue, "
                    + greenPixels + " green, "
                    + otherPixels + " other");
            final int threshold = width * height / 4;
            if (bluePixels > threshold) {
                Log.d(TAG, "- Reporting blue.");
                return BLUEISH;
            }
            if (greenPixels > threshold) {
                Log.d(TAG, "- Reporting green.");
                return GREENISH;
            }
            if (blackPixels > threshold) {
                Log.d(TAG, "- Reporting black.");
                return Color.BLACK;
            }
            Log.d(TAG, "- Reporting other.");
            return -1;
        }
    }

    private static boolean waitForFirstDisplayState(Display display, int targetState) {
        long deadline = SystemClock.uptimeMillis() + 5000;
        while (display.getState() == Display.STATE_UNKNOWN
                && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(10);
        }
        return display.getState() == targetState;
    }
}
