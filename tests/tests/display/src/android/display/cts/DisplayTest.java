/*
 * Copyright (C) 2012 The Android Open Source Project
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

import static android.content.pm.PackageManager.FEATURE_LEANBACK;
import static android.hardware.devicestate.DeviceState.PROPERTY_FEATURE_DUAL_DISPLAY_INTERNAL_DEFAULT;
import static android.hardware.devicestate.DeviceState.PROPERTY_FEATURE_REAR_DISPLAY_OUTER_DEFAULT;
import static android.hardware.flags.Flags.FLAG_OVERLAYPROPERTIES_CLASS_API;
import static android.view.Display.DEFAULT_DISPLAY;
import static android.view.Display.FRAME_RATE_CATEGORY_HIGH;
import static android.view.Display.FRAME_RATE_CATEGORY_NORMAL;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.graphics.surfaceflinger.flags.Flags.FLAG_PARSE_EDID_VERSION_AND_INPUT_TYPE_V2;
import static com.android.server.display.feature.flags.Flags.FLAG_ENABLE_GET_SUGGESTED_FRAME_RATE;
import static com.android.server.display.feature.flags.Flags.FLAG_ENABLE_GET_SUPPORTED_REFRESH_RATES;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Flags;
import android.app.Presentation;
import android.app.UiAutomation;
import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.ColorSpace;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.hardware.DataSpace;
import android.hardware.HardwareBuffer;
import android.hardware.LutProperties;
import android.hardware.OverlayProperties;
import android.hardware.devicestate.DeviceStateManager;
import android.hardware.display.DeviceProductInfo;
import android.hardware.display.DisplayManager;
import android.hardware.display.DisplayManager.DisplayListener;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.SystemProperties;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.server.wm.WakeUpAndUnlockRule;
import android.text.TextUtils;
import android.util.ArraySet;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Display.HdrCapabilities;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.multiuser.annotations.RequireRunNotOnVisibleBackgroundNonProfileUser;
import com.android.compatibility.common.util.AdoptShellPermissionsRule;
import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.DisplayStateManager;
import com.android.compatibility.common.util.DisplayUtil;
import com.android.compatibility.common.util.MediaUtils;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.PropertyUtil;
import com.android.compatibility.common.util.StateKeeperRule;

import com.google.common.truth.Truth;

import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@RunWith(AndroidJUnit4.class)
public class DisplayTest extends TestBase {
    private static final String TAG = "DisplayTest";

    @ClassRule @Rule
    public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    // The CTS package brings up an overlay display on the target device (see AndroidTest.xml).
    // The overlay display parameters must match the ones defined there which are
    // 181x161/214 (wxh/dpi).  It only matters that these values are different from any real
    // display.

    private static final int SECONDARY_DISPLAY_WIDTH = 181;
    private static final int SECONDARY_DISPLAY_HEIGHT = 161;
    private static final int SECONDARY_DISPLAY_DPI = 214;
    private static final float SCALE_DENSITY_LOWER_BOUND =
            (float)(SECONDARY_DISPLAY_DPI - 1) / DisplayMetrics.DENSITY_DEFAULT;
    private static final float SCALE_DENSITY_UPPER_BOUND =
            (float)(SECONDARY_DISPLAY_DPI + 1) / DisplayMetrics.DENSITY_DEFAULT;
    // Matches com.android.internal.R.string.display_manager_overlay_display_name.
    private static final String OVERLAY_DISPLAY_NAME_PREFIX = "Overlay #";

    private static final int BRIGHTNESS_MAX = 255;
    private static final float REFRESH_RATE_TOLERANCE = 0.001f;

    private DisplayManager mDisplayManager;
    private UiModeManager mUiModeManager;
    private Context mContext;
    private int mTestRunningUserId;
    private ColorSpace[] mSupportedWideGamuts;
    private Display mDefaultDisplay;
    private int mInitialRefreshRateSwitchingType;

    // To test display mode switches.
    private TestPresentation mPresentation;

    private UiAutomation mUiAutomation;

    private android.hardware.devicestate.DeviceState mCurrentDeviceState;

    private static class DisplayModeState {
        public final int mHeight;
        public final int mWidth;
        public final float mRefreshRate;
        public final int[] mSupportedHdrTypes;

        DisplayModeState(Display display) {
            Display.Mode currentMode = display.getMode();
            mHeight = currentMode.getPhysicalHeight();
            mWidth = currentMode.getPhysicalWidth();
            mSupportedHdrTypes = currentMode.getSupportedHdrTypes();

            // Starting Android S the, the platform might throttle down
            // applications frame rate to a divisor of the refresh rate instead if changing the
            // physical display refresh rate. Applications should use
            // {@link android.view.Display#getRefreshRate} to know their frame rate as opposed to
            // {@link android.view.Display.Mode#getRefreshRate} that returns the physical display
            // refresh rate. See
            // {@link com.android.server.display.DisplayManagerService.DISPLAY_MODE_RETURNS_PHYSICAL_REFRESH_RATE}
            // for more details.
            mRefreshRate = display.getRefreshRate();
        }

        DisplayModeState(Display.Mode mode) {
            mHeight = mode.getPhysicalHeight();
            mWidth = mode.getPhysicalWidth();
            mSupportedHdrTypes = mode.getSupportedHdrTypes();
            mRefreshRate = mode.getRefreshRate();
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof DisplayModeState)) {
                return false;
            }

            DisplayModeState other = (DisplayModeState) obj;
            return mHeight == other.mHeight
                && mWidth == other.mWidth
                && mRefreshRate == other.mRefreshRate
                && Arrays.equals(mSupportedHdrTypes, other.mSupportedHdrTypes);
        }

        @Override
        public int hashCode() {
            return Objects.hash(mHeight, mWidth, mRefreshRate, Arrays.hashCode(mSupportedHdrTypes));
        }

        @Override
        public String toString() {
            return new StringBuilder("{")
                    .append("width=").append(mWidth)
                    .append(", height=").append(mHeight)
                    .append(", fps=").append(mRefreshRate)
                    .append(", supportedHdrTypes=").append(Arrays.toString(mSupportedHdrTypes))
                    .append("}")
                    .toString();
        }
    }

    @Rule(order = 0)
    public WakeUpAndUnlockRule mWakeUpAndUnlockRule = new WakeUpAndUnlockRule();

    /**
     * This rule adopts the Shell process permissions, needed because OVERRIDE_DISPLAY_MODE_REQUESTS
     * and ACCESS_SURFACE_FLINGER are privileged permission.
     */
    @Rule(order = 1)
    public AdoptShellPermissionsRule mAdoptShellPermissionsRule =
            new AdoptShellPermissionsRule(
                    InstrumentationRegistry.getInstrumentation().getUiAutomation(),
                    Manifest.permission.OVERRIDE_DISPLAY_MODE_REQUESTS,
                    Manifest.permission.ACCESS_SURFACE_FLINGER,
                    Manifest.permission.WRITE_SECURE_SETTINGS,
                    Manifest.permission.HDMI_CEC,
                    Manifest.permission.MODIFY_REFRESH_RATE_SWITCHING_TYPE);

    @Rule(order = 2)
    public StateKeeperRule<DisplayStateManager.DisplayState>
            mDisplayManagerStateKeeper =
            new StateKeeperRule<>(new DisplayStateManager(
                    InstrumentationRegistry.getInstrumentation().getTargetContext()));

    @Before
    public void setUp() throws Exception {
        mUiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();

        mContext = getInstrumentation().getTargetContext();
        mTestRunningUserId = mContext.getUserId();
        assertTrue("Physical display is expected.", DisplayUtil.isDisplayConnected(mContext)
                || MediaUtils.onCuttlefish());

        mDisplayManager = mContext.getSystemService(DisplayManager.class);
        if (mDisplayManager != null) mDisplayManager.setAppRequestEnabledForTesting(true);
        mUiModeManager = mContext.getSystemService(UiModeManager.class);
        mDefaultDisplay = mDisplayManager.getDisplay(DEFAULT_DISPLAY);
        mSupportedWideGamuts = mDefaultDisplay.getSupportedWideColorGamut();
        mContext.getSystemService(DeviceStateManager.class)
                .registerCallback(Runnable::run, state -> mCurrentDeviceState = state);
        PollingCheck.waitFor(1000, () -> mCurrentDeviceState != null);

        assumeTrue(deviceStateCanSupportSecondaryDisplays(mCurrentDeviceState));
        addSecondaryDisplay();
    }

    @After
    public void tearDown() throws InterruptedException {
        if (mDisplayManager != null) {
            mDisplayManager.overrideHdrTypes(DEFAULT_DISPLAY, new int[]{});
            removeSecondaryDisplays();
            mDisplayManager.setAppRequestEnabledForTesting(false);
        }
    }

    private void enableAppOps() {
        StringBuilder cmd = new StringBuilder();
        cmd.append("appops set --user " + mTestRunningUserId + " ");
        cmd.append(InstrumentationRegistry.getInstrumentation().getContext().getPackageName());
        cmd.append(" android:system_alert_window allow");
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand(cmd.toString());

        StringBuilder query = new StringBuilder();
        query.append("appops get --user " + mTestRunningUserId + " ");
        query.append(InstrumentationRegistry.getInstrumentation().getContext().getPackageName());
        query.append(" android:system_alert_window");
        String queryStr = query.toString();

        String result = "No operations.";
        while (result.contains("No operations")) {
            ParcelFileDescriptor pfd = InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation().executeShellCommand(queryStr);
            InputStream inputStream = new FileInputStream(pfd.getFileDescriptor());
            result = convertStreamToString(inputStream);
        }
    }

    private String convertStreamToString(InputStream is) {
        try (java.util.Scanner s = new Scanner(is).useDelimiter("\\A")) {
            return s.hasNext() ? s.next() : "";
        }
    }

    /** Check if the display is an overlay display, created by this test. */
    private boolean isSecondaryDisplay(Display display) {
        return display.getType() == Display.TYPE_OVERLAY;
    }

    /** Get the overlay display, created by this test. */
    private Display getSecondaryDisplay(Display[] displays) {
        for (Display display : displays) {
            if (isSecondaryDisplay(display)) {
                return display;
            }
        }
        return null;
    }

    private void addSecondaryDisplay() throws InterruptedException {
        final CountDownLatch signal = new CountDownLatch(1);
        Handler handler = new Handler(Looper.getMainLooper());
        mDisplayManager.registerDisplayListener(new DisplayListener() {
            @Override
            public void onDisplayAdded(int displayId) {
                if (getSecondaryDisplay(mDisplayManager.getDisplays()) != null) {
                    signal.countDown();
                }
            }

            @Override
            public void onDisplayRemoved(int displayId) {}

            @Override
            public void onDisplayChanged(int displayId) {}
        }, handler);

        // Add a secondary display
        mUiAutomation.executeShellCommand(
                "settings put global overlay_display_devices 181x161/214|182x162/214"
                        +",fixed_content_mode");

        // Wait for the secondary display to become available
        assertTrue(signal.await(20, TimeUnit.SECONDS));
    }

    private void removeSecondaryDisplays() throws InterruptedException {
        final CountDownLatch signal = new CountDownLatch(1);
        Handler handler = new Handler(Looper.getMainLooper());
        mDisplayManager.registerDisplayListener(new DisplayListener() {
            @Override
            public void onDisplayAdded(int displayId) {}

            @Override
            public void onDisplayRemoved(int displayId) {
                if (getSecondaryDisplay(mDisplayManager.getDisplays()) == null) {
                    signal.countDown();
                }
            }

            @Override
            public void onDisplayChanged(int displayId) {}
        }, handler);

        // Remove secondary displays
        mUiAutomation.executeShellCommand("settings delete global overlay_display_devices");

        // Wait for the change to go through
        signal.await(20, TimeUnit.SECONDS);
    }

    /**
     * Verify that the getDisplays method returns both a default and an overlay display.
     */
    @Test
    public void testGetDisplays() {
        Display[] displays = mDisplayManager.getDisplays();
        assertNotNull(displays);
        assertTrue(2 <= displays.length);
        boolean hasDefaultDisplay = false;
        boolean hasSecondaryDisplay = false;
        for (Display display : displays) {
            if (display.getDisplayId() == DEFAULT_DISPLAY) {
                hasDefaultDisplay = true;
            }
            if (isSecondaryDisplay(display)) {
                hasSecondaryDisplay = true;
            }
        }
        assertTrue(hasDefaultDisplay);
        assertTrue(hasSecondaryDisplay);
    }

    @Test
    public void getDisplaysWithInvalidCategory_returnsEmptyArray() {
        Display[] displays = mDisplayManager.getDisplays("InvalidDisplayCategory");

        assertThat(displays).isEmpty();
    }

    /**
     * Verify that the Context returns the correct display.
     */
    @Presubmit
    @Test
    public void testContextDisplay() {
        int expectedDisplay = DEFAULT_DISPLAY;
        if (Flags.enableDynamicDisplayRetrieval()) {
            if (USER_HELPER.isVisibleBackgroundUser()) {
                expectedDisplay = USER_HELPER.getMainDisplayId();
            }
        }
        assertEquals(expectedDisplay, mContext.getDisplayId());
    }

    /**
     * Verify default display's HDR capability.
     */
    @Test
    public void testDefaultDisplayHdrCapability() {
        HdrCapabilities cap = mDefaultDisplay.getHdrCapabilities();
        int[] hdrTypes = cap.getSupportedHdrTypes();
        for (int type : hdrTypes) {
            assertTrue(type >= 1 && type <= 4);
        }
        assertFalse(cap.getDesiredMaxLuminance() < -1.0f);
        assertFalse(cap.getDesiredMinLuminance() < -1.0f);
        assertFalse(cap.getDesiredMaxAverageLuminance() < -1.0f);
        assertTrue(cap.getDesiredMinLuminance() <= cap.getDesiredMaxAverageLuminance());
        assertTrue(cap.getDesiredMaxAverageLuminance() <= cap.getDesiredMaxLuminance());
        if (hdrTypes.length > 0) {
            assertTrue(mDefaultDisplay.isHdr());
        } else {
            assertFalse(mDefaultDisplay.isHdr());
        }
    }

    /**
     * Verifies that getHdrCapabilities filters out specified HDR types after
     * setUserDisabledHdrTypes is called and setAreUserDisabledHdrTypes is false.
     */
    @Test
    public void
            testGetHdrCapabilitiesWhenUserDisabledFormatsAreNotAllowedReturnsFilteredHdrTypes()
                    throws Exception {
        overrideHdrTypes();
        waitUntil(
                mDefaultDisplay,
                mDefaultDisplay ->
                        mDefaultDisplay.getHdrCapabilities().getSupportedHdrTypes().length == 4,
                Duration.ofSeconds(5));

        mDisplayManager.setAreUserDisabledHdrTypesAllowed(false);
        int[] emptyUserDisabledFormats = new int[] {};
        mDisplayManager.setUserDisabledHdrTypes(emptyUserDisabledFormats);
        int[] expectedHdrTypes = new int[]{
                HdrCapabilities.HDR_TYPE_DOLBY_VISION, HdrCapabilities.HDR_TYPE_HDR10,
                HdrCapabilities.HDR_TYPE_HLG, HdrCapabilities.HDR_TYPE_HDR10_PLUS};
        assertArrayEquals(expectedHdrTypes,
                mDefaultDisplay.getHdrCapabilities().getSupportedHdrTypes());

        int[] userDisabledHdrTypes =
                {HdrCapabilities.HDR_TYPE_DOLBY_VISION,  HdrCapabilities.HDR_TYPE_HLG};
        mDisplayManager.setUserDisabledHdrTypes(userDisabledHdrTypes);
        expectedHdrTypes = new int[]{
                HdrCapabilities.HDR_TYPE_HDR10,
                HdrCapabilities.HDR_TYPE_HDR10_PLUS};
        assertArrayEquals(expectedHdrTypes,
                mDefaultDisplay.getHdrCapabilities().getSupportedHdrTypes());

        mDisplayManager.setUserDisabledHdrTypes(emptyUserDisabledFormats);
        expectedHdrTypes = new int[]{
                HdrCapabilities.HDR_TYPE_DOLBY_VISION, HdrCapabilities.HDR_TYPE_HDR10,
                HdrCapabilities.HDR_TYPE_HLG, HdrCapabilities.HDR_TYPE_HDR10_PLUS};
        assertArrayEquals(expectedHdrTypes,
                mDefaultDisplay.getHdrCapabilities().getSupportedHdrTypes());
    }

    /**
     * Verifies that getHdrCapabilities doesn't filter out HDR types after
     * setUserDisabledHdrTypes is called and setAreUserDisabledHdrTypes is true.
     */
    @Test
    public void
            testGetHdrCapabilitiesWhenUserDisabledFormatsAreAllowedReturnsNonFilteredHdrTypes()
                    throws Exception {
        overrideHdrTypes();
        waitUntil(
                mDefaultDisplay,
                mDefaultDisplay ->
                        mDefaultDisplay.getHdrCapabilities().getSupportedHdrTypes().length == 4,
                Duration.ofSeconds(5));

        mDisplayManager.setAreUserDisabledHdrTypesAllowed(true);
        int[] userDisabledHdrTypes =
                {HdrCapabilities.HDR_TYPE_DOLBY_VISION,  HdrCapabilities.HDR_TYPE_HLG};
        mDisplayManager.setUserDisabledHdrTypes(userDisabledHdrTypes);
        int[] expectedHdrTypes = new int[]{
                HdrCapabilities.HDR_TYPE_DOLBY_VISION, HdrCapabilities.HDR_TYPE_HDR10,
                HdrCapabilities.HDR_TYPE_HLG, HdrCapabilities.HDR_TYPE_HDR10_PLUS};
        assertArrayEquals(expectedHdrTypes,
                mDefaultDisplay.getHdrCapabilities().getSupportedHdrTypes());

        int[] emptyUserDisabledFormats = {};
        mDisplayManager.setUserDisabledHdrTypes(emptyUserDisabledFormats);
        assertArrayEquals(expectedHdrTypes,
                mDefaultDisplay.getHdrCapabilities().getSupportedHdrTypes());
    }

    /**
     * Verifies that if userDisabledFormats are not allowed, and are modified by
     * setUserDisabledHdrTypes, the setting is persisted in Settings.Global.
     */
    @Test
    public void testSetUserDisabledHdrTypesStoresDisabledFormatsInSettings() throws Exception {
        overrideHdrTypes();
        waitUntil(
                mDefaultDisplay,
                mDefaultDisplay ->
                        mDefaultDisplay.getHdrCapabilities().getSupportedHdrTypes().length == 4,
                Duration.ofSeconds(5));

        mDisplayManager.setAreUserDisabledHdrTypesAllowed(false);
        int[] emptyUserDisabledFormats = {};
        mDisplayManager.setUserDisabledHdrTypes(emptyUserDisabledFormats);

        int[] userDisabledHdrTypes =
                {HdrCapabilities.HDR_TYPE_DOLBY_VISION,  HdrCapabilities.HDR_TYPE_HLG};
        mDisplayManager.setUserDisabledHdrTypes(userDisabledHdrTypes);
        String userDisabledFormatsString =
                Settings.Global.getString(mContext.getContentResolver(),
                        Settings.Global.USER_DISABLED_HDR_FORMATS);
        int[] userDisabledFormats = Arrays.stream(
                TextUtils.split(userDisabledFormatsString, ","))
                .mapToInt(Integer::parseInt).toArray();

        assertEquals(HdrCapabilities.HDR_TYPE_DOLBY_VISION, userDisabledFormats[0]);
        assertEquals(HdrCapabilities.HDR_TYPE_HLG, userDisabledFormats[1]);
    }

    private void overrideHdrTypes() {
        // TODO(b/347657922): HDR override not working for device without default HDR support.
        // So run tests that require HDR override only for devices that support HDR by default.
        assumeTrue(mDefaultDisplay.isHdr());
        mDisplayManager.overrideHdrTypes(DEFAULT_DISPLAY, new int[]{
                HdrCapabilities.HDR_TYPE_DOLBY_VISION, HdrCapabilities.HDR_TYPE_HDR10,
                HdrCapabilities.HDR_TYPE_HLG, HdrCapabilities.HDR_TYPE_HDR10_PLUS});
        mDisplayManager.setAreUserDisabledHdrTypesAllowed(true);
    }

    private void waitUntil(Display display, Predicate<Display> pred, Duration maxWait)
            throws Exception {
        final int id = display.getDisplayId();
        final Lock lock = new ReentrantLock();
        final Condition displayChanged = lock.newCondition();
        DisplayListener listener = new DisplayListener() {
            @Override
            public void onDisplayChanged(int displayId) {
                if (displayId != id) {
                    return;
                }
                lock.lock();
                try {
                    displayChanged.signal();
                } finally {
                    lock.unlock();
                }
            }
            @Override
            public void onDisplayAdded(int displayId) {}
            @Override
            public void onDisplayRemoved(int displayId) {}
        };
        Handler handler = new Handler(Looper.getMainLooper());
        mDisplayManager.registerDisplayListener(listener, handler);
        long remainingNanos = maxWait.toNanos();
        lock.lock();
        try {
            while (!pred.test(display)) {
                if (remainingNanos <= 0L) {
                    throw new TimeoutException();
                }
                remainingNanos = displayChanged.awaitNanos(remainingNanos);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Verify that there is a secondary display.
     */
    @Test
    public void testSecondaryDisplay() {
        Display display = getSecondaryDisplay(mDisplayManager.getDisplays());
        assertNotNull(display);
        assertTrue(DEFAULT_DISPLAY != display.getDisplayId());
    }

    /**
     * Test the properties of the secondary Display.
     */
    @Test
    public void testGetDisplayAttrs() {
        Display display = getSecondaryDisplay(mDisplayManager.getDisplays());

        assertEquals(SECONDARY_DISPLAY_WIDTH, display.getWidth());
        assertEquals(SECONDARY_DISPLAY_HEIGHT, display.getHeight());

        Point outSize = new Point();
        display.getSize(outSize);
        assertEquals(SECONDARY_DISPLAY_WIDTH, outSize.x);
        assertEquals(SECONDARY_DISPLAY_HEIGHT, outSize.y);

        assertEquals(0, display.getOrientation());

        assertEquals(PixelFormat.RGBA_8888, display.getPixelFormat());

        assertTrue(0 < display.getRefreshRate());

        assertTrue(display.getName().contains(OVERLAY_DISPLAY_NAME_PREFIX));

        assertFalse(display.isWideColorGamut());
    }

    /**
     * Test that the getMetrics method fills in correct values.
     */
    @Test
    public void testGetMetrics() {
        testGetMetrics(mDisplayManager);
    }

    /**
     * Tests getting metrics from the Activity context.
     */
    @Test
    public void testActivityContextGetMetrics() {
        testScenario(
                DisplayTestActivity.class,
                scenario -> {
                    scenario.onActivity(
                            activity -> {
                                final DisplayManager dm =
                                        (DisplayManager)
                                                activity.getSystemService(Context.DISPLAY_SERVICE);
                                testGetMetrics(dm);
                            });
                });
    }

    public void testGetMetrics(DisplayManager manager) {
        Display display = getSecondaryDisplay(manager.getDisplays());

        Point outSize = new Point();
        display.getRealSize(outSize);

        DisplayMetrics outMetrics = new DisplayMetrics();
        outMetrics.setToDefaults();
        display.getMetrics(outMetrics);

        assertEquals("Secondary display real size width is unexpected; height: " + outSize.y
                + " name " + display.getName() + " id " + display.getDisplayId()
                + " type " + display.getType(), SECONDARY_DISPLAY_WIDTH, outSize.x);
        assertEquals(SECONDARY_DISPLAY_HEIGHT, outSize.y);

        assertEquals("Secondary display width is unexpected; height: " + outMetrics.heightPixels
                + " name " + display.getName() + " id " + display.getDisplayId()
                + " type " + display.getType(), SECONDARY_DISPLAY_WIDTH, outMetrics.widthPixels);
        assertEquals(SECONDARY_DISPLAY_HEIGHT, outMetrics.heightPixels);

        // The scale is in [0.1, 3], and density is the scale factor.
        assertTrue("Density is out of bounds: " + outMetrics.density +
                        " (Expected: [" + SCALE_DENSITY_LOWER_BOUND + ", "
                              + SCALE_DENSITY_UPPER_BOUND + "])",
                SCALE_DENSITY_LOWER_BOUND <= outMetrics.density
                        && outMetrics.density <= SCALE_DENSITY_UPPER_BOUND);
        assertTrue("ScaledDensity is out of bounds: " + outMetrics.scaledDensity +
                        " (Expected: [" + SCALE_DENSITY_LOWER_BOUND + ", "
                              + SCALE_DENSITY_UPPER_BOUND + "])",
                SCALE_DENSITY_LOWER_BOUND <= outMetrics.scaledDensity
                        && outMetrics.scaledDensity <= SCALE_DENSITY_UPPER_BOUND);

        assertEquals(SECONDARY_DISPLAY_DPI, outMetrics.densityDpi);
        assertEquals((float)SECONDARY_DISPLAY_DPI, outMetrics.xdpi, 0.0001f);
        assertEquals((float)SECONDARY_DISPLAY_DPI, outMetrics.ydpi, 0.0001f);
    }

    /** Test that the getFlags method returns expected flag bits set for the overlay display. */
    @Test
    public void testFlags() {
        Display display = getSecondaryDisplay(mDisplayManager.getDisplays());

        assertEquals(Display.FLAG_PRESENTATION | Display.FLAG_TRUSTED, display.getFlags());
    }

    /**
     * Test that a mode switch to every reported display mode is successful.
     */
    @Test
    public void testModeSwitchOnPrimaryDisplay() throws Exception {
        // For VRR displays we might have multiple modes differ only by VSYNC - switching between
        // them will be transparent for applications (VSYNC is hidden API)
        // Also for VRR displays we itroduced synthetic modes - that only limit render rate
        Map<DisplayModeState, Display.Mode> modes = Arrays
                .stream(mDefaultDisplay.getSupportedModes())
                .filter(mode -> !mode.isSynthetic()) // filter out synthetic modes
                // filter modes that differ only by VSYNC
                .collect(Collectors.<Display.Mode, DisplayModeState, Display.Mode>toMap(
                                DisplayModeState::new,
                                mode -> mode,
                                (first, second) -> first));
        assumeTrue("Need two or more display modes to exercise switching.", modes.size() > 1);

        try {
            mDisplayManager.setShouldAlwaysRespectAppRequestedMode(true);
            assertTrue(mDisplayManager.shouldAlwaysRespectAppRequestedMode());
            mInitialRefreshRateSwitchingType =
                    DisplayUtil.getRefreshRateSwitchingType(mDisplayManager);
            mDisplayManager.setRefreshRateSwitchingType(DisplayManager.SWITCHING_TYPE_NONE);

            testScenario(
                    RetainedDisplayTestActivity.class,
                    scenario -> {
                        try {
                            // Create a deterministically shuffled list of display modes, which ends
                            // with
                            // the current active mode. We'll switch to the modes in this order. The
                            // active
                            // mode is last so we don't need an extra mode switch in case the test
                            // completes successfully.
                            Display.Mode activeMode = mDefaultDisplay.getMode();

                            DisplayModeState activeModeState = new DisplayModeState(activeMode);
                            List<Display.Mode> modesList = new ArrayList<>(modes.size());
                            for (Map.Entry<DisplayModeState, Display.Mode> mode :
                                    modes.entrySet()) {
                                if (!activeModeState.equals(mode.getKey())) {
                                    modesList.add(mode.getValue());
                                }
                            }
                            Random random = new Random(42);
                            Collections.shuffle(modesList, random);
                            modesList.add(activeMode);

                            for (Display.Mode mode : modesList) {
                                testSwitchToModeId(scenario, mode);
                            }
                        } catch (Exception e) {
                            fail(e.getMessage());
                        }
                    });
        } finally {
            mDisplayManager.setShouldAlwaysRespectAppRequestedMode(false);
            mDisplayManager.setRefreshRateSwitchingType(mInitialRefreshRateSwitchingType);
        }
    }

    /**
     * Test that a mode switch to another display mode works when the requesting Activity is
     * destroyed and re-created as part of the configuration change from the display mode.
     */
    @Test
    public void testModeSwitchOnPrimaryDisplayWithRestart() {
        final Display.Mode oldMode = mDefaultDisplay.getMode();
        final Optional<Display.Mode> newMode = Arrays.stream(mDefaultDisplay.getSupportedModes())
                .filter(x -> !getPhysicalSize(x).equals(getPhysicalSize(oldMode)))
                .findFirst();
        assumeTrue("Modes with different sizes are not available", newMode.isPresent());

        try {
            mDisplayManager.setShouldAlwaysRespectAppRequestedMode(true);
            assertTrue(mDisplayManager.shouldAlwaysRespectAppRequestedMode());
            mInitialRefreshRateSwitchingType =
                    DisplayUtil.getRefreshRateSwitchingType(mDisplayManager);
            mDisplayManager.setRefreshRateSwitchingType(DisplayManager.SWITCHING_TYPE_NONE);
            testScenario(
                    DisplayTestActivity.class,
                    scenario -> {
                        try {
                            testSwitchToModeId(scenario, newMode.get());
                        } catch (Exception e) {
                            fail(e.getMessage());
                        }
                    });
        } finally {
            mDisplayManager.setShouldAlwaysRespectAppRequestedMode(false);
            mDisplayManager.setRefreshRateSwitchingType(mInitialRefreshRateSwitchingType);
        }
    }

    private static Point getPhysicalSize(Display.Mode mode) {
        return new Point(mode.getPhysicalWidth(), mode.getPhysicalHeight());
    }

    private <A extends DisplayTestActivity> void testSwitchToModeId(
            ActivityScenario<A> scenario, Display.Mode targetMode) throws Exception {
        final DisplayModeState initialMode = new DisplayModeState(mDefaultDisplay);
        Log.i(TAG, "Testing switching to mode " + targetMode + ". Current mode = " + initialMode);

        final CountDownLatch changeSignal = new CountDownLatch(1);
        final AtomicInteger changeCounter = new AtomicInteger(0);
        final AtomicInteger changesToReachTargetMode = new AtomicInteger(0);

        DisplayListener listener = new DisplayListener() {
            private DisplayModeState mLastMode = initialMode;
            private boolean mIsDesiredModeReached = false;
            @Override
            public void onDisplayAdded(int displayId) {}

            @Override
            public void onDisplayChanged(int displayId) {
                if (displayId != mDefaultDisplay.getDisplayId()) {
                    return;
                }
                DisplayModeState newMode = new DisplayModeState(mDefaultDisplay);
                if (mLastMode.equals(newMode)) {
                    // We assume this display change is caused by an external factor so it's
                    // unrelated.
                    return;
                }

                Log.i(TAG, "Switched mode from=" + mLastMode + " to=" + newMode);
                changeCounter.incrementAndGet();

                if (targetMode.getPhysicalHeight() == newMode.mHeight
                        && targetMode.getPhysicalWidth() == newMode.mWidth
                        && Math.abs(targetMode.getRefreshRate() - newMode.mRefreshRate)
                            < REFRESH_RATE_TOLERANCE
                        && !mIsDesiredModeReached) {
                    mIsDesiredModeReached = true;
                    changeSignal.countDown();
                    changesToReachTargetMode.set(changeCounter.get());
                }

                mLastMode = newMode;
            }

            @Override
            public void onDisplayRemoved(int displayId) {}
        };

        Handler handler = new Handler(Looper.getMainLooper());
        mDisplayManager.registerDisplayListener(listener, handler);

        scenario.onActivity(
                activity -> {
                    activity.setPreferredDisplayMode(targetMode);
                });

        // Wait until the display change is effective.
        assertTrue(changeSignal.await(5, TimeUnit.SECONDS));
        DisplayModeState currentMode = new DisplayModeState(mDefaultDisplay);
        assertEquals(targetMode.getPhysicalHeight(), currentMode.mHeight);
        assertEquals(targetMode.getPhysicalWidth(), currentMode.mWidth);
        assertEquals(targetMode.getRefreshRate(), currentMode.mRefreshRate, REFRESH_RATE_TOLERANCE);
        assertArrayEquals(targetMode.getSupportedHdrTypes(), currentMode.mSupportedHdrTypes);
        assertArrayEquals(mDefaultDisplay.getHdrCapabilities().getSupportedHdrTypes(),
                currentMode.mSupportedHdrTypes);


        boolean isResolutionSwitch = initialMode.mHeight != targetMode.getPhysicalHeight()
                || initialMode.mWidth != targetMode.getPhysicalHeight();
        boolean isRefreshRateSwitch =
                Math.abs(initialMode.mRefreshRate - targetMode.getRefreshRate())
                        > REFRESH_RATE_TOLERANCE;
        // When both resolution and refresh rate are changed the transition can happen with two
        // mode switches:
        // 1) When the frame rate vote is applied in
        //        java.com.android.server.wm.WindowState#updateFrameRateSelectionPriorityIfNeeded
        // 2) When the DisplayManager policy is applied to RefreshRateConfigs in SurfaceFlinger.
        // TODO(b/199895248) Expect only 1 mode change.
        Truth.assertThat(changesToReachTargetMode.get())
                .isAtMost((isResolutionSwitch && isRefreshRateSwitch) ? 2 : 1);

        // Make sure no more display mode changes are registered.
        Thread.sleep(Duration.ofSeconds(3).toMillis());

        // When a resolution switch occurs the DisplayManager policy in RefreshRateConfigs
        // is cleared  and later reapplied. This may lead to two additional mode switches.
        // TODO(b/200265160) Expect no changes.
        Truth.assertThat(changeCounter.get() - changesToReachTargetMode.get())
                .isAtMost(isResolutionSwitch ? 2 : 0);

        // Many TV apps use the vendor.display-size sysprop to detect the display size (although
        // it's not an official API). In Android S the bugs which required this workaround were
        // fixed and the sysprop should be either unset or should have the same value as the
        // official API. The assertions are done after the delay above because on some
        // devices the sysprop is not updated immediately after onDisplayChanged is called.
        if (PropertyUtil.getVendorApiLevel() >= Build.VERSION_CODES.S) {
            Point vendorDisplaySize = getVendorDisplaySize();
            if (vendorDisplaySize != null) {
                assertEquals(targetMode.getPhysicalWidth(), vendorDisplaySize.x);
                assertEquals(targetMode.getPhysicalHeight(), vendorDisplaySize.y);
            }
        }

        mDisplayManager.unregisterDisplayListener(listener);
    }

    /**
     * Tests that the mode-related attributes and methods work as expected.
     */
    @Test
    public void testMode() {
        Display display = getSecondaryDisplay(mDisplayManager.getDisplays());
        List<Display.Mode> modes = Arrays
                .stream(display.getSupportedModes())
                .filter(mode -> !mode.isSynthetic()) // filter out synthetic modes
                .toList();
        assertEquals(2, modes.size());
        Display.Mode mode = display.getMode();
        assertEquals(display.getSupportedModes()[0], mode);
        assertEquals(SECONDARY_DISPLAY_WIDTH, mode.getPhysicalWidth());
        assertEquals(SECONDARY_DISPLAY_HEIGHT, mode.getPhysicalHeight());
        assertEquals(display.getRefreshRate(), mode.getRefreshRate(), 0.0001f);
    }

    /**
     * Tests that getSupportedModes works as expected.
     */
    @Test
    public void testGetSupportedModesOnDefaultDisplay() {
        Display.Mode[] supportedModes = mDefaultDisplay.getSupportedModes();
        // We need to check that the graph defined by getAlternativeRefreshRates() is symmetric and
        // transitive.
        // For that reason we run a primitive Union-Find algorithm. In the end of the algorithm
        // groups[i] == groups[j] iff supportedModes[i] and supportedModes[j] are in the same
        // connected component. The complexity is O(N^2*M) where N is the number of modes and M is
        // the max number of alternative refresh rates). This is okay as we expect a relatively
        // small number of supported modes.
        int[] groups = new int[supportedModes.length];
        for (int i = 0; i < groups.length; i++) {
            groups[i] = i;
        }

        for (int i = 0; i < supportedModes.length; i++) {
            Display.Mode supportedMode = supportedModes[i];
            for (float alternativeRate : supportedMode.getAlternativeRefreshRates()) {
                assertTrue(alternativeRate != supportedMode.getRefreshRate());

                // The alternative exists.
                int matchingModeIdx = -1;
                for (int j = 0; j < supportedModes.length; j++) {
                    boolean matches = displayModeMatches(supportedModes[j],
                            supportedMode.getPhysicalWidth(),
                            supportedMode.getPhysicalHeight(),
                            alternativeRate);
                    if (matches) {
                        matchingModeIdx = j;
                        break;
                    }
                }
                String message = "Could not find alternative display mode with refresh rate "
                        + alternativeRate + " for " + supportedMode +  ". All supported"
                        + " modes are " + Arrays.toString(supportedModes);
                assertNotEquals(message, -1, matchingModeIdx);

                // Merge the groups of i and matchingModeIdx
                for (int k = 0; k < groups.length; k++) {
                    if (groups[k] == groups[matchingModeIdx]) {
                        groups[k] = groups[i];
                    }
                }
            }
        }

        for (int i = 0; i < supportedModes.length; i++) {
            for (int j = 0; j < supportedModes.length; j++) {
                if (i != j && groups[i] == groups[j]) {
                    float fpsI = supportedModes[i].getRefreshRate();
                    boolean iIsAlternativeToJ = false;
                    for (float alternatives : supportedModes[j].getAlternativeRefreshRates()) {
                        if (alternatives == fpsI) {
                            iIsAlternativeToJ = true;
                            break;
                        }
                    }
                    String message = "Expected " + supportedModes[i] + " to be listed as "
                            + "alternative refresh rate of " + supportedModes[j] + ". All supported"
                            + " modes are " + Arrays.toString(supportedModes);
                    assertTrue(message, iIsAlternativeToJ);
                }
            }
        }
    }

    private boolean displayModeMatches(Display.Mode mode, int width, int height,
            float refreshRate) {
        return mode.getPhysicalWidth() == width &&
                mode.getPhysicalHeight() == height &&
                Float.floatToIntBits(mode.getRefreshRate()) == Float.floatToIntBits(refreshRate);
    }

    /**
     * Tests that getMode() returns a mode which is in getSupportedModes().
     */
    @Test
    public void testActiveModeIsSupportedModesOnDefaultDisplay() {
        Display.Mode[] supportedModes = mDefaultDisplay.getSupportedModes();
        Display.Mode activeMode = mDefaultDisplay.getMode();
        boolean activeModeIsSupported = false;
        for (Display.Mode mode : supportedModes) {
            if (mode.equals(activeMode)) {
                activeModeIsSupported = true;
                break;
            }
        }
        assertTrue(activeModeIsSupported);
    }

    /**
     * Test that refresh rate switch app requests are correctly executed on a secondary display.
     * TODO(b/352630509): OverlayDisplay (i.e. SecondaryDisplay) does not support visible background
     * users at the moment, so skipping this test for secondary_user_on_secondary_display
     */
    @Test
    @RequireRunNotOnVisibleBackgroundNonProfileUser
    public void testRefreshRateSwitchOnSecondaryDisplay() throws Exception {
        // Standalone VR devices globally ignore SYSTEM_ALERT_WINDOW via AppOps.
        // Skip this test, which depends on a Presentation SYSTEM_ALERT_WINDOW to pass.
        if (mUiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_VR_HEADSET) {
            return;
        }

        enableAppOps();
        final Display display = getSecondaryDisplay(mDisplayManager.getDisplays());
        List<Display.Mode> modes = Arrays
                .stream(display.getSupportedModes())
                .filter(mode -> !mode.isSynthetic()) // filter out synthetic modes
                .toList();
        assertEquals(2, modes.size());
        Display.Mode mode = display.getMode();
        assertEquals(modes.get(0), mode);
        final Display.Mode newMode = modes.get(1);

        Handler handler = new Handler(Looper.getMainLooper());

        // Register for display events.
        final CountDownLatch changeSignal = new CountDownLatch(1);
        mDisplayManager.registerDisplayListener(new DisplayListener() {
            @Override
            public void onDisplayAdded(int displayId) {}

            @Override
            public void onDisplayChanged(int displayId) {
                if (displayId == display.getDisplayId()
                        && display.getMode() != null
                        && display.getMode().getModeId() == newMode.getModeId()) {
                    changeSignal.countDown();
                }
            }

            @Override
            public void onDisplayRemoved(int displayId) {}
        }, handler);

        // Show the presentation.
        final CountDownLatch presentationSignal = new CountDownLatch(1);
        handler.post(() -> {
            mPresentation = new TestPresentation(
                    InstrumentationRegistry.getInstrumentation().getContext(),
                    display, newMode.getModeId());
            mPresentation.show();
            presentationSignal.countDown();
        });
        assertTrue(presentationSignal.await(5, TimeUnit.SECONDS));

        // Wait until the display change is effective.
        assertTrue(changeSignal.await(5, TimeUnit.SECONDS));

        assertEquals(newMode, display.getMode());
        handler.post(() -> mPresentation.dismiss());
    }

    /**
     * Verify that getColorSpace method returns the expected color space of the display.
     */
    @Test
    public void testGetPreferredWideGamutColorSpace() {
        final ColorSpace colorSpace = mDefaultDisplay.getPreferredWideGamutColorSpace();

        if (mDefaultDisplay.isWideColorGamut()) {
            assertFalse(colorSpace.isSrgb());
            assertTrue(colorSpace.isWideGamut());
        } else {
            assertNull(colorSpace);
        }
    }

    private void testGetOverlaySupportInternal(OverlayProperties overlayProperties) {
        assertNotNull(overlayProperties);
        Parcel parcel = Parcel.obtain();
        assertEquals(0, overlayProperties.describeContents());
        overlayProperties.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        OverlayProperties dest = OverlayProperties.CREATOR.createFromParcel(parcel);
        assertEquals(overlayProperties.isMixedColorSpacesSupported(),
                     dest.isMixedColorSpacesSupported());
        assertEquals(overlayProperties.isCombinationSupported(
                            DataSpace.DATASPACE_SRGB, HardwareBuffer.RGBA_8888),
                     dest.isCombinationSupported(
                            DataSpace.DATASPACE_SRGB, HardwareBuffer.RGBA_8888));
        if (android.hardware.flags.Flags.lutsApi()) {
            LutProperties[] lutProperties = overlayProperties.getLutProperties();
            assertArrayEquals(lutProperties, dest.getLutProperties());
            if (lutProperties != null) {
                for (LutProperties properties : lutProperties) {
                    assertTrue(
                            properties.getDimension() == LutProperties.ONE_DIMENSION
                                    || properties.getDimension() == LutProperties.THREE_DIMENSION);
                    assertTrue(properties.getSize() > 0);
                    assertTrue(properties.getSamplingKeys().length > 0);
                }
            }
        }
        parcel.recycle();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_OVERLAYPROPERTIES_CLASS_API)
    public void testGetOverlaySupportForPrimary() {
        testGetOverlaySupportInternal(mDefaultDisplay.getOverlaySupport());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_OVERLAYPROPERTIES_CLASS_API)
    public void testGetOverlaySupportForSecondary() {
        Display secondaryDisplay = getSecondaryDisplay(mDisplayManager.getDisplays());
        testGetOverlaySupportInternal(secondaryDisplay.getOverlaySupport());
        assertTrue(secondaryDisplay.getOverlaySupport().isMixedColorSpacesSupported());
        assertTrue(secondaryDisplay.getOverlaySupport()
                .isCombinationSupported(DataSpace.DATASPACE_SRGB, HardwareBuffer.RGBA_8888));
    }

    @Test
    public void testGetDeviceProductInfo() {
        DeviceProductInfo deviceProductInfo = mDefaultDisplay.getDeviceProductInfo();
        assumeNotNull(deviceProductInfo);

        assertNotNull(deviceProductInfo.getManufacturerPnpId());

        assertNotNull(deviceProductInfo.getProductId());

        final boolean isYearPresent = (deviceProductInfo.getModelYear() != -1) ||
                (deviceProductInfo.getManufactureYear() != -1);
        assertTrue(isYearPresent);
        int year = deviceProductInfo.getModelYear() != -1 ?
                deviceProductInfo.getModelYear() : deviceProductInfo.getManufactureYear();
        // Verify if the model year or manufacture year is greater than or equal to 1990.
        // This assumption is based on Section of 3.4.4 - Week and Year of Manufacture or Model Year
        // of VESA EDID STANDARD Version 1, Revision 4
        assertTrue(year >= 1990);

        int week = deviceProductInfo.getManufactureWeek();
        assertTrue(week == -1 || (week >= 1 && week <= 53));

        List<Integer> allowedConnectionToSinkValues = List.of(
                DeviceProductInfo.CONNECTION_TO_SINK_UNKNOWN,
                DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN,
                DeviceProductInfo.CONNECTION_TO_SINK_DIRECT,
                DeviceProductInfo.CONNECTION_TO_SINK_TRANSITIVE
        );
        assertThat(deviceProductInfo.getConnectionToSinkType()).isIn(allowedConnectionToSinkValues);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_PARSE_EDID_VERSION_AND_INPUT_TYPE_V2)
    public void testGetDeviceProductInfoWithEdidVersionAndInputType() {
        DeviceProductInfo deviceProductInfo = mDefaultDisplay.getDeviceProductInfo();
        assumeNotNull(deviceProductInfo);

        assertNotNull(deviceProductInfo.getManufacturerPnpId());

        assertNotNull(deviceProductInfo.getProductId());

        final boolean isYearPresent =
                (deviceProductInfo.getModelYear() != -1)
                        || (deviceProductInfo.getManufactureYear() != -1);
        assertTrue(isYearPresent);
        int year =
                deviceProductInfo.getModelYear() != -1
                        ? deviceProductInfo.getModelYear()
                        : deviceProductInfo.getManufactureYear();
        // Verify if the model year or manufacture year is greater than or equal to 1990.
        // This assumption is based on Section of 3.4.4 - Week and Year of Manufacture or Model Year
        // of VESA EDID STANDARD Version 1, Revision 4
        assertTrue(year >= 1990);

        int week = deviceProductInfo.getManufactureWeek();
        assertTrue(week == -1 || (week >= 1 && week <= 53));

        List<Integer> allowedConnectionToSinkValues =
                List.of(
                        DeviceProductInfo.CONNECTION_TO_SINK_UNKNOWN,
                        DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN,
                        DeviceProductInfo.CONNECTION_TO_SINK_DIRECT,
                        DeviceProductInfo.CONNECTION_TO_SINK_TRANSITIVE);
        assertThat(deviceProductInfo.getConnectionToSinkType()).isIn(allowedConnectionToSinkValues);

        DeviceProductInfo.EdidStructureMetadata edidStructureMetadata =
                deviceProductInfo.getEdidStructureMetadata();
        assertNotNull(edidStructureMetadata);
        assertThat(edidStructureMetadata.getVersion()).isAtLeast(0);
        assertThat(edidStructureMetadata.getRevision()).isAtLeast(0);

        List<Integer> allowedInputTypeValues =
                List.of(
                        DeviceProductInfo.VIDEO_INPUT_TYPE_UNKNOWN,
                        DeviceProductInfo.VIDEO_INPUT_TYPE_ANALOG,
                        DeviceProductInfo.VIDEO_INPUT_TYPE_DIGITAL);
        assertThat(deviceProductInfo.getVideoInputType()).isIn(allowedInputTypeValues);
    }

    @Test
    public void testDeviceProductInfo() {
        DeviceProductInfo deviceProductInfo = new DeviceProductInfo(
                "DeviceName" /* name */,
                "TTL" /* manufacturePnpId */,
                "ProductId1" /* productId */,
                2000 /* modelYear */,
                DeviceProductInfo.CONNECTION_TO_SINK_DIRECT);

        assertEquals("DeviceName", deviceProductInfo.getName());
        assertEquals("TTL", deviceProductInfo.getManufacturerPnpId());
        assertEquals("ProductId1", deviceProductInfo.getProductId());
        assertEquals(2000, deviceProductInfo.getModelYear());
        assertEquals(DeviceProductInfo.CONNECTION_TO_SINK_DIRECT,
                deviceProductInfo.getConnectionToSinkType());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_PARSE_EDID_VERSION_AND_INPUT_TYPE_V2)
    public void testDeviceProductInfoWithBuilderAndEdidVersionAndInputType() {
        DeviceProductInfo deviceProductInfo =
                new DeviceProductInfo.Builder(
                                "TTL" /* manufacturerPnpId */, "ProductId1" /* productId */)
                        .setName("DeviceName")
                        .setModelYear(2000)
                        .setManufactureDate(42, 2000)
                        .setConnectionToSinkType(DeviceProductInfo.CONNECTION_TO_SINK_DIRECT)
                        .setEdidStructureMetadata(1, 4)
                        .setVideoInputType(DeviceProductInfo.VIDEO_INPUT_TYPE_DIGITAL)
                        .build();

        assertEquals("DeviceName", deviceProductInfo.getName());
        assertEquals("TTL", deviceProductInfo.getManufacturerPnpId());
        assertEquals("ProductId1", deviceProductInfo.getProductId());
        assertEquals(2000, deviceProductInfo.getModelYear());
        assertEquals(42, deviceProductInfo.getManufactureWeek());
        assertEquals(2000, deviceProductInfo.getManufactureYear());
        assertEquals(
                DeviceProductInfo.CONNECTION_TO_SINK_DIRECT,
                deviceProductInfo.getConnectionToSinkType());

        DeviceProductInfo.EdidStructureMetadata edidStructureMetadata =
                deviceProductInfo.getEdidStructureMetadata();
        assertNotNull(edidStructureMetadata);
        assertEquals(1, edidStructureMetadata.getVersion());
        assertEquals(4, edidStructureMetadata.getRevision());
        assertEquals(
                DeviceProductInfo.VIDEO_INPUT_TYPE_DIGITAL, deviceProductInfo.getVideoInputType());
    }

    @Test
    public void testFailBrightnessChangeWithoutPermission() {
        testScenario(
                DisplayTestActivity.class,
                scenario -> {
                    final int originalValue =
                            Settings.System.getInt(
                                    mContext.getContentResolver(),
                                    Settings.System.SCREEN_BRIGHTNESS,
                                    BRIGHTNESS_MAX);
                    try {
                        int valueToSet =
                                originalValue > 128 ? 40 : 200; // sufficiently different value
                        boolean wasSet = setBrightness(((float) valueToSet) / BRIGHTNESS_MAX);

                        assertFalse(wasSet);
                        int newValue =
                                Settings.System.getInt(
                                        mContext.getContentResolver(),
                                        Settings.System.SCREEN_BRIGHTNESS,
                                        BRIGHTNESS_MAX);
                        assertEquals(
                                originalValue,
                                newValue); // verify that setting the new value failed.
                    } catch (Exception e) {
                        fail(e.getMessage());
                    } finally {
                        try {
                            // Clean up just in case the test fails and we did actually manage to
                            // change the
                            // brightness.
                            Settings.System.putInt(
                                    mContext.getContentResolver(),
                                    Settings.System.SCREEN_BRIGHTNESS,
                                    originalValue);
                        } catch (Exception e) {
                        }
                    }
                });
    }

    @Test
    public void testGetSupportedWideColorGamut_shouldNotBeNull() {
        assertNotNull(mSupportedWideGamuts);
    }

    @Test
    public void testGetSupportWideColorGamut_displayIsWideColorGamut() {
        final ColorSpace displayP3 = ColorSpace.get(ColorSpace.Named.DISPLAY_P3);
        final ColorSpace dciP3 = ColorSpace.get(ColorSpace.Named.DCI_P3);
        final List<ColorSpace> list = Arrays.asList(mSupportedWideGamuts);
        final boolean supportsWideGamut = mDefaultDisplay.isWideColorGamut()
                && mSupportedWideGamuts.length > 0;
        final boolean supportsP3 = list.contains(displayP3) || list.contains(dciP3);
        assertEquals(supportsWideGamut, supportsP3);
    }

    @CddTest(requirement="7.1.1.1/H-0-2")
    @Test
    public void testRestrictedFramebufferSize() {
        PackageManager packageManager = mContext.getPackageManager();
        if (packageManager.hasSystemFeature(FEATURE_LEANBACK)) {
            // TV devices are allowed to restrict their framebuffer size.
            return;
        }

        // Non-TV devices are not allowed by Android CDD to restrict their framebuffer size.
        String width = SystemProperties.get("ro.surface_flinger.max_graphics_width");
        assertEquals("", width);
        String height = SystemProperties.get("ro.surface_flinger.max_graphics_height");
        assertEquals("", height);
    }

    @Test
    public void testHasArrSupport() {
        // TODO(b/365163281) Update the test case with more concrete behavior test
        mDefaultDisplay.hasArrSupport();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_GET_SUGGESTED_FRAME_RATE)
    public void testSuggestedFrameRate() {
        final float normal = mDefaultDisplay.getSuggestedFrameRate(FRAME_RATE_CATEGORY_NORMAL);
        final float high = mDefaultDisplay.getSuggestedFrameRate(FRAME_RATE_CATEGORY_HIGH);
        assertTrue(normal > 0);
        assertTrue(high > 0);
        assertTrue("FrameRateCategoryRate High should be greater than or equal to Normal",
                high >= normal);
    }

    @Test (expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_ENABLE_GET_SUGGESTED_FRAME_RATE)
    public void testSuggestedFrameRate_throwsIllegalArgumentException() {
        mDefaultDisplay.getSuggestedFrameRate(2);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_GET_SUPPORTED_REFRESH_RATES)
    public void testGetSupportedRefreshRates() {
        final float[] refreshRates = mDefaultDisplay.getSupportedRefreshRates();
        final float epsilon = 0.001F;
        float maxAllowedRate = getMaxAllowedRefreshRateFromDumpsys();
        for (float refreshRateLegacy : mDefaultDisplay.getSupportedRefreshRatesLegacy()) {
            if (refreshRateLegacy > maxAllowedRate + epsilon) {
                Log.d(
                        TAG,
                        "Skipping legacy rate "
                                + refreshRateLegacy
                                + " because it exceeds max allowed rate "
                                + maxAllowedRate);
                continue;
            }
            boolean isMatchFound = false;
            for (float refreshRate : refreshRates) {
                isMatchFound = Math.abs(refreshRateLegacy - refreshRate) <= epsilon;
                if (isMatchFound) {
                    break;
                }
            }
            assertTrue("Failed to find the refresh rate "
                    + refreshRateLegacy + " in " + Arrays.toString(refreshRates), isMatchFound);
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_GET_SUPPORTED_REFRESH_RATES)
    public void testGetSupportedRefreshRatesIsDivisorRate() {
        final float[] refreshRates = mDefaultDisplay.getSupportedRefreshRates();
        ArraySet<Float> rates = new ArraySet<>();
        Display.Mode defaultMode = mDefaultDisplay.getDefaultMode();
        for (Display.Mode mode : mDefaultDisplay.getSupportedModes()) {
            if (mode.getPhysicalWidth() == defaultMode.getPhysicalWidth()
                    && mode.getPhysicalHeight() == defaultMode.getPhysicalHeight()) {
                rates.add(mode.getVsyncRate());
            }
        }
        final float epsilon = 0.001F;
        for (float refreshRate : refreshRates) {
            boolean isDivisorRateFound = false;
            for (float vsyncRate : rates) {
                final double result = vsyncRate / refreshRate;
                final double resultRounded = Math.round(vsyncRate / refreshRate);
                isDivisorRateFound = Math.abs(result - resultRounded) <= epsilon;
                if (isDivisorRateFound) {
                    break;
                }
            }
            assertTrue("refreshRate " + refreshRate + " can not be achieved with "
                    + rates, isDivisorRateFound);
        }
    }

    @Test
    @RequiresFlagsDisabled(FLAG_ENABLE_GET_SUPPORTED_REFRESH_RATES)
    public void testGetSupportedRefreshRatesLegacy() {
        final float[] refreshRates = mDefaultDisplay.getSupportedRefreshRates();
        final float[] refreshRateLegacy = mDefaultDisplay.getSupportedRefreshRatesLegacy();
        assertArrayEquals(refreshRates, refreshRateLegacy, 0.0f);
    }

    /** Verify that {@link Display#isInternal()} returns the correct value. */
    @Test
    public void testIsInternal() {
        Display[] displays = mDisplayManager.getDisplays();
        assertNotNull(displays);
        for (Display display : displays) {
            assertEquals(display.getType() == Display.TYPE_INTERNAL, display.isInternal());
        }
    }

    /** Tests that getFrameRateVelocityThreshold() returns a List of FrameRateVelocityPoint. */
    @Test
    public void testGetFrameRateVelocityMappingWithDisplay() throws Throwable {
        Display[] displays = mDisplayManager.getDisplays();
        assertNotNull(displays);
        for (Display display : displays) {
            if (isSecondaryDisplay(display)) {
                continue;
            }

            var mapping = display.getFrameRateVelocityMapping();
            for (var point : mapping) {
                assertTrue(point.getFramePerSecond() > 0);
                assertTrue(point.getDpPerSecond() >= 0);
            }
        }
    }

    /**
     * Used to force mode changes on a display.
     *
     * <p>Note that due to limitations of the Presentation class, the modes must have the same size
     * otherwise the presentation will be automatically dismissed.
     */
    private static final class TestPresentation extends Presentation {

        private final int mModeId;

        public TestPresentation(Context context, Display display, int modeId) {
            super(context, display);
            mModeId = modeId;
        }

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);

            View content = new View(getContext());
            content.setLayoutParams(
                    new ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
            content.setBackgroundColor(Color.RED);
            setContentView(content);

            WindowManager.LayoutParams params = getWindow().getAttributes();
            params.preferredDisplayModeId = mModeId;
            params.setTitle("CtsTestPresentation");
            getWindow().setAttributes(params);
        }

        @Override
        public void cancel() {
            // Ignore attempts to force cancel the presentation. This is going to happen when we
            // change the mode of the display since doing so will change the display metrics, which
            // Presentations don't yet support. Ignoring it means the Presentation will stay up and
            // the mode will stay changed until dismiss is called, preventing a race condition
            // between the test checking the mode of the display and the mode changing back to the
            // default because the requesting Presentation is no longer showing.
        }
    }

    /**
     * Sets the brightness via the shell cmd.
     */
    public boolean setBrightness(float value) throws Exception {
        Process process = Runtime.getRuntime().exec("cmd display set-brightness " + value);
        return 0 == process.waitFor();
    }

    private Point getVendorDisplaySize() {
        String value = PropertyUtil.getProperty("vendor.display-size");
        if (TextUtils.isEmpty(value)) {
            return null;
        }

        String[] parts = value.split("x");
        assertEquals(2, parts.length);
        return new Point(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
    }

    private static <A extends Activity> void testScenario(
            Class<A> activityClass, Consumer<ActivityScenario<A>> testAction) {
        try (ActivityScenario<A> scenario =
                ActivityScenario.launch(activityClass, createLaunchBundle())) {
            testAction.accept(scenario);
        }
    }

    private static Bundle createLaunchBundle() {
        final ActivityOptions options = ActivityOptions.makeBasic();
        options.setLaunchDisplayId(
                USER_HELPER.isVisibleBackgroundUser()
                        ? USER_HELPER.getMainDisplayId() : DEFAULT_DISPLAY);
        return options.toBundle();
    }

    /**
     * Certain device states that use both internal displays on a foldable may not support the usage
     * of secondary displays. Creating a secondary display will cause the device to cancel the state
     * request that was made, changing the device state.
     * TODO(b/449222961): Update with specific property that describes this limitation.
     */
    private boolean deviceStateCanSupportSecondaryDisplays(
            android.hardware.devicestate.DeviceState state) {
        return !(state.hasProperty(PROPERTY_FEATURE_DUAL_DISPLAY_INTERNAL_DEFAULT)
                || state.hasProperty(PROPERTY_FEATURE_REAR_DISPLAY_OUTER_DEFAULT));
    }

    // TODO(b/510589398): This is a hack to get the allowed refresh rate range from dumpsys.
    // We cannot introduce new Test APIs in Android 17, so we parse the internal display manager
    // state to filter out refresh rates that are disallowed by policy (e.g. Smooth Display OFF).
    private float getMaxAllowedRefreshRateFromDumpsys() {
        String dumpsys = runShellCommand("dumpsys display");
        String[] lines = dumpsys.split("\n");
        boolean inLogicalDisplays = false;
        boolean inTargetDisplay = false;
        int displayId = mDefaultDisplay.getDisplayId();
        String targetDisplayHeader = "Display " + displayId + ":";
        String specsLine = null;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("Logical Displays:")) {
                inLogicalDisplays = true;
                continue;
            }
            if (inLogicalDisplays) {
                if (trimmed.equals(targetDisplayHeader)) {
                    inTargetDisplay = true;
                    continue;
                } else if (trimmed.startsWith("Display ") && trimmed.endsWith(":")) {
                    inTargetDisplay = false;
                }

                if (inTargetDisplay && trimmed.startsWith("mDesiredDisplayModeSpecs=")) {
                    specsLine = trimmed;
                    break;
                }

                if (line.length() > 0 && !line.startsWith(" ")) {
                    inLogicalDisplays = false;
                    inTargetDisplay = false;
                }
            }
        }

        if (specsLine == null) {
            Log.w(TAG, "Could not find mDesiredDisplayModeSpecs in dumpsys");
            return Float.MAX_VALUE;
        }

        Pattern pattern =
                Pattern.compile(
                        "appRequest=physical:\\s*\\((.*?)\\s+(.*?)\\)"
                                + "\\s+render:\\s+\\((.*?)\\s+(.*?)\\)");
        Matcher matcher = pattern.matcher(specsLine);
        if (matcher.find()) {
            String maxPhysStr = matcher.group(2);
            String maxRenderStr = matcher.group(4);

            float maxPhys =
                    maxPhysStr.equals("Infinity") ? Float.MAX_VALUE : Float.parseFloat(maxPhysStr);
            float maxRender =
                    maxRenderStr.equals("Infinity")
                            ? Float.MAX_VALUE
                            : Float.parseFloat(maxRenderStr);

            return Math.min(maxPhys, maxRender);
        }
        Log.w(TAG, "Could not parse appRequest from specsLine: " + specsLine);
        return Float.MAX_VALUE;
    }
}
