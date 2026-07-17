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

package android.security.cts.bug_472701802_helper;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeNotNull;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LabeledIntent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.LauncherApps.ShortcutQuery;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Process;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class IconCappingDeviceTest {

    private static final String TARGET_ACTIVITY =
            "android.security.cts.bug_472701802_helper.TestActivity";
    private static final int MAX_ALLOWED_SIZE = 2048;
    private static final String EXPECTED_COLOR_HEX = "ffab22cd";

    // ========================================================================
    // 1. PackageManager APIs
    // ========================================================================

    @Test
    public void testIconIsCapped_getApplicationIcon() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        Drawable icon = context.getPackageManager().getApplicationIcon(context.getPackageName());
        assertIconCapped(context, icon);
    }

    @Test
    public void testBannerIsCapped_getApplicationBanner() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        Drawable banner =
                context.getPackageManager().getApplicationBanner(context.getPackageName());
        assertIconCapped(context, banner);
    }

    @Test
    public void testLogoIsCapped_getApplicationLogo() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        Drawable logo = context.getPackageManager().getApplicationLogo(context.getPackageName());
        assertIconCapped(context, logo);
    }

    @Test
    public void testIconIsCapped_getActivityIcon() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        PackageManager pm = context.getPackageManager();
        ComponentName cn = new ComponentName(context.getPackageName(), TARGET_ACTIVITY);
        Drawable icon = pm.getActivityIcon(cn);
        assertIconCapped(context, icon);
    }

    @Test
    public void testBannerIsCapped_getActivityBanner() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        PackageManager pm = context.getPackageManager();
        ComponentName cn = new ComponentName(context.getPackageName(), TARGET_ACTIVITY);
        Drawable banner = pm.getActivityBanner(cn);
        assertIconCapped(context, banner);
    }

    @Test
    public void testLogoIsCapped_getActivityLogo() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        PackageManager pm = context.getPackageManager();
        ComponentName cn = new ComponentName(context.getPackageName(), TARGET_ACTIVITY);
        Drawable logo = pm.getActivityLogo(cn);
        assertIconCapped(context, logo);
    }

    // ========================================================================
    // 2. PackageItemInfo (ApplicationInfo / ActivityInfo) APIs
    // ========================================================================

    @Test
    public void testIconIsCapped_loadIcon() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        Drawable icon = context.getApplicationInfo().loadIcon(context.getPackageManager());
        assertIconCapped(context, icon);
    }

    @Test
    public void testIconIsCapped_loadUnbadgedIcon() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        Drawable icon = context.getApplicationInfo().loadUnbadgedIcon(context.getPackageManager());
        assertIconCapped(context, icon);
    }

    @Test
    public void testBannerIsCapped_loadBanner() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        Drawable banner = context.getApplicationInfo().loadBanner(context.getPackageManager());
        assertIconCapped(context, banner);
    }

    @Test
    public void testLogoIsCapped_loadLogo() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        Drawable logo = context.getApplicationInfo().loadLogo(context.getPackageManager());
        assertIconCapped(context, logo);
    }

    // ========================================================================
    // 3. ResolveInfo APIs
    // ========================================================================

    @Test
    public void testIconIsCapped_resolveInfoLoadIcon() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        PackageManager pm = context.getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName());
        List<ResolveInfo> riList = pm.queryIntentActivities(intent, /* flags= */ 0);

        assertWithMessage("ResolveInfo list should not be empty").that(riList).isNotEmpty();
        Drawable icon = riList.get(0).loadIcon(pm);
        assertIconCapped(context, icon);
    }

    // ========================================================================
    // 4. LabeledIntent APIs
    // ========================================================================

    @Test
    public void testIconIsCapped_labeledIntentLoadIcon() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        PackageManager pm = context.getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName());

        LabeledIntent li =
                new LabeledIntent(
                        intent,
                        context.getPackageName(),
                        /* labelRes= */ 0,
                        /* icon= */ R.drawable.pixel_bomb_8000);
        Drawable icon = li.loadIcon(pm);
        assertIconCapped(context, icon);
    }

    // ========================================================================
    // 5. LauncherActivityInfo APIs
    // ========================================================================

    @Test
    public void testIconIsCapped_launcherActivityInfoGetIcon() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        LauncherApps launcherApps = context.getSystemService(LauncherApps.class);
        List<LauncherActivityInfo> list =
                launcherApps.getActivityList(context.getPackageName(), Process.myUserHandle());
        assertWithMessage("LauncherActivityInfo list should not be empty").that(list).isNotEmpty();

        // Pass a custom density (e.g. 320 DPI for xhdpi) to trigger resources.getDrawableForDensity
        Drawable icon = list.get(0).getIcon(/* density= */ 320);
        assertIconCapped(context, icon);
    }

    // ========================================================================
    // 6. LauncherApps APIs
    // ========================================================================

    @Test
    public void testIconIsCapped_launcherAppsGetShortcutIcon() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        LauncherApps launcherApps = context.getSystemService(LauncherApps.class);

        // 1. Publish a dynamic shortcut with the pixel bomb icon resource
        ShortcutManager shortcutManager = context.getSystemService(ShortcutManager.class);
        ShortcutInfo shortcut =
                new ShortcutInfo.Builder(context, "test_shortcut")
                        .setShortLabel("Test Shortcut")
                        .setIcon(Icon.createWithResource(context, R.drawable.pixel_bomb_8000))
                        .setIntent(
                                new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName()))
                        .build();
        shortcutManager.setDynamicShortcuts(Arrays.asList(shortcut));

        // 2. Adopt shell permissions to allow querying shortcuts via LauncherApps
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity();
        try {
            ShortcutQuery query = new ShortcutQuery();
            query.setPackage(context.getPackageName());
            query.setQueryFlags(ShortcutQuery.FLAG_MATCH_DYNAMIC);

            List<ShortcutInfo> shortcuts = launcherApps.getShortcuts(query, Process.myUserHandle());
            assertWithMessage("Shortcuts list should not be empty").that(shortcuts).isNotEmpty();

            // Load the shortcut icon using the density-specific API
            Drawable icon =
                    launcherApps.getShortcutIconDrawable(shortcuts.get(0), /* density= */ 320);
            assertIconCapped(context, icon);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    // ==========================================
    // Core Verification Assertion Helper
    // ==========================================

    /**
     * Asserts that the loaded drawable is our custom test asset (verified by its unique color) and
     * that it has been successfully capped to the safe limit in both dimensions.
     *
     * <p>We assert the color to ensure the test does not silently pass if the system fails to load
     * our custom asset and falls back to a default system icon (which is already small and green).
     */
    private void assertIconCapped(Context context, Drawable icon) {
        assumeNotNull(icon);

        if (icon instanceof AdaptiveIconDrawable) {
            icon = ((AdaptiveIconDrawable) icon).getForeground();
        }

        Bitmap bitmap = ((BitmapDrawable) icon).getBitmap();
        int color = bitmap.getPixel(bitmap.getWidth() / 2, bitmap.getHeight() / 2);

        // Verify that the system actually loaded our custom purple pixel bomb
        // instead of falling back to the default green system icon.
        assertWithMessage(
                        "Loaded default system icon fallback instead of custom purple icon for"
                                + " package: "
                                + context.getPackageName())
                .that(Integer.toHexString(color))
                .isEqualTo(EXPECTED_COLOR_HEX);

        // Assert that the decoded size is capped to prevent OOM
        assertWithMessage(
                        "Decoded asset width exceeds safe limit: "
                                + bitmap.getWidth()
                                + "x"
                                + bitmap.getHeight())
                .that(bitmap.getWidth())
                .isLessThan(MAX_ALLOWED_SIZE + 1);
        assertWithMessage(
                        "Decoded asset height exceeds safe limit: "
                                + bitmap.getWidth()
                                + "x"
                                + bitmap.getHeight())
                .that(bitmap.getHeight())
                .isLessThan(MAX_ALLOWED_SIZE + 1);
    }
}
