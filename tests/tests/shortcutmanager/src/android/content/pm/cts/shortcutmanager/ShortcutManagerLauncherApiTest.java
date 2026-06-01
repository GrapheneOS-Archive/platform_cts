/*
 * Copyright (C) 2016 The Android Open Source Project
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
package android.content.pm.cts.shortcutmanager;

import static android.content.pm.LauncherApps.ShortcutQuery.FLAG_GET_KEY_FIELDS_ONLY;
import static android.content.pm.LauncherApps.ShortcutQuery.FLAG_GET_PERSISTED_DATA;
import static android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC;
import static android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST;
import static android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED;
import static android.content.pm.cts.util.PackageTestUtils.setPackageAppLockEnabledScoped;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.server.pm.shortcutmanagertest.ShortcutManagerTestUtils.assertWith;
import static com.android.server.pm.shortcutmanagertest.ShortcutManagerTestUtils.list;
import static com.android.server.pm.shortcutmanagertest.ShortcutManagerTestUtils.retryUntil;
import static com.android.server.pm.shortcutmanagertest.ShortcutManagerTestUtils.setDefaultLauncher;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.content.LocusId;
import android.content.pm.Capability;
import android.content.pm.CapabilityParams;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.pm.cts.util.AppLockSupportRule;
import android.content.pm.cts.util.RequiresAppLockSupported;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.platform.test.annotations.DisabledOnRavenwood;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.SystemUtil;
import com.android.sts.common.LockSettingsUtil;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import android.content.pm.LauncherApps.ShortcutQuery;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class ShortcutManagerLauncherApiTest extends ShortcutManagerCtsTestsBase {
    @Rule
    public final AppLockSupportRule mAppLockSupportRule = new AppLockSupportRule();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Override
    protected String getOverrideConfig() {
        return "max_icon_dimension_dp=96,"
                + "max_icon_dimension_dp_lowram=96,"
                + "icon_format=PNG,"
                + "icon_quality=100";
    }

    @Test
    public void testPinShortcuts() {
        runWithCallerWithStrictMode(mPackageContext1, () -> {
            enableManifestActivity("Launcher_manifest_1", true);
            enableManifestActivity("Launcher_manifest_2", true);

            retryUntil(() -> getManager().getManifestShortcuts().size() == 3,
                    "Manifest shortcuts didn't show up");

            assertTrue(getManager().setDynamicShortcuts(list(
                    makeShortcut("s1"),
                    makeShortcut("s2"),
                    makeShortcut("s3"),
                    makeShortcut("s4"),
                    makeShortcut("s5")
            )));
            assertWith(getManager().getDynamicShortcuts())
                    .haveIds("s1", "s2", "s3", "s4", "s5")
                    .areAllDynamic()
                    .areAllEnabled();
        });
        runWithCallerWithStrictMode(mPackageContext2, () -> {
            enableManifestActivity("Launcher_manifest_1", true);
            enableManifestActivity("Launcher_manifest_3", true);

            retryUntil(() -> getManager().getManifestShortcuts().size() == 3,
                    "Manifest shortcuts didn't show up");

            assertTrue(getManager().setDynamicShortcuts(list(
                    makeShortcut("s1"),
                    makeShortcut("s2"),
                    makeShortcut("s3"),
                    makeShortcut("s4"),
                    makeShortcut("s5")
            )));
            assertWith(getManager().getDynamicShortcuts())
                    .haveIds("s1", "s2", "s3", "s4", "s5")
                    .areAllDynamic()
                    .areAllEnabled();
        });

        setDefaultLauncher(getInstrumentation(), mLauncherContext1);

        runWithCallerWithStrictMode(mLauncherContext1, () -> {
            getLauncherApps().pinShortcuts(
                    mPackageContext1.getPackageName(),
                    list("s1", "s2", "s3", "ms1", "ms21"), getUserHandle());
            getLauncherApps().pinShortcuts(
                    mPackageContext2.getPackageName(),
                    list("s2", "s3", "ms1", "ms31"), getUserHandle());
        });

        runWithCallerWithStrictMode(mPackageContext1, () -> {
            getManager().removeDynamicShortcuts(list("s1", "s2"));
        });

        runWithCallerWithStrictMode(mPackageContext2, () -> {
            enableManifestActivity("Launcher_manifest_3", false);

            retryUntil(() -> getManager().getManifestShortcuts().size() == 1,
                    "Manifest shortcuts didn't updated");

            getManager().removeDynamicShortcuts(list("s1", "s2"));
        });

        // Check the result.
        runWithCallerWithStrictMode(mPackageContext1, () -> {
            assertWith(getManager().getDynamicShortcuts())
                    .haveIds("s3", "s4", "s5")
                    .areAllEnabled();
            assertWith(getManager().getManifestShortcuts())
                    .haveIds("ms1", "ms21", "ms22")
                    .areAllEnabled();
            assertWith(getManager().getPinnedShortcuts())
                    .haveIds("s1", "s2", "s3", "ms1", "ms21")
                    .areAllEnabled();
        });

        runWithCallerWithStrictMode(mPackageContext2, () -> {
            assertWith(getManager().getDynamicShortcuts())
                    .haveIds("s3", "s4", "s5")
                    .areAllEnabled();
            assertWith(getManager().getManifestShortcuts())
                    .haveIds("ms1")
                    .areAllEnabled();
            assertWith(getManager().getPinnedShortcuts())
                    .haveIds("s2", "s3", "ms1", "ms31")

                    .selectByIds("s2", "s3", "ms1")
                    .areAllEnabled()

                    .revertToOriginalList()
                    .selectByIds("ms31")
                    .areAllDisabled();
        });
    }

    @Test
    public void testGetShortcuts() throws Exception {

        testPinShortcuts();

        Thread.sleep(2);
        final long time1 = System.currentTimeMillis();

        runWithCallerWithStrictMode(mPackageContext1, () -> {
            assertTrue(getManager().updateShortcuts(list(
                    makeShortcutWithLocusId("s1", "ls1"),
                    makeShortcutWithLocusId("s2", "ls2"),
                    makeShortcut("s3"))));

            setTargetActivityOverride("Launcher_manifest_2");

            assertTrue(getManager().updateShortcuts(list(
                    makeShortcut("s1"),
                    makeShortcut("s5"))));
        });

        Thread.sleep(2);
        final long time2 = System.currentTimeMillis();

        runWithCallerWithStrictMode(mPackageContext1, () -> {
            assertTrue(getManager().updateShortcuts(list(
                    makeShortcutWithRank("s4", 999))));
        });

        runWithCallerWithStrictMode(mPackageContext2, () -> {
            setTargetActivityOverride("Launcher_manifest_1");

            assertTrue(getManager().updateShortcuts(list(
                    makeShortcut("s1"))));
        });

        Thread.sleep(2);
        final long time3 = System.currentTimeMillis();

        runWithCallerWithStrictMode(mLauncherContext1, () -> {
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC,
                    mPackageContext1.getPackageName(),
                    null,
                    0,
                    list(),
                    list()))
                    .haveIds("s3", "s4", "s5")
                    .areAllNotWithKeyFieldsOnly();
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_PINNED,
                    mPackageContext1.getPackageName(),
                    null,
                    0,
                    list(),
                    list()))
                    .haveIds("s1", "s2", "s3", "ms1", "ms21")
                    .areAllNotWithKeyFieldsOnly();
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_MANIFEST,
                    mPackageContext1.getPackageName(),
                    null,
                    0,
                    list(),
                    list()))
                    .haveIds("ms1", "ms21", "ms22")
                    .areAllNotWithKeyFieldsOnly();

            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_GET_KEY_FIELDS_ONLY,
                    mPackageContext1.getPackageName(),
                    null,
                    0,
                    list(),
                    list()))
                    .haveIds("s3", "s4", "s5")
                    .areAllWithKeyFieldsOnly();

            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED,
                    mPackageContext1.getPackageName(),
                    null,
                    0,
                    list(),
                    list()))
                    .haveIds("s3", "s4", "s5", "s1", "s2", "s3", "ms1", "ms21")
                    .areAllNotWithKeyFieldsOnly();

            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST,
                    mPackageContext1.getPackageName(),
                    null,
                    0,
                    list(),
                    list()))
                    .haveIds("s1", "s2", "s3", "ms1", "ms21", "ms1", "ms21", "ms22")
                    .areAllNotWithKeyFieldsOnly();
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST,
                    mPackageContext1.getPackageName(),
                    null,
                    0,
                    list(),
                    list()))
                    .haveIds("s3", "s4", "s5", "s1", "s2", "ms1", "ms21", "ms1", "ms21", "ms22")
                    .areAllNotWithKeyFieldsOnly();
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST
                            | FLAG_GET_KEY_FIELDS_ONLY,
                    mPackageContext1.getPackageName(),
                    null,
                    0,
                    list(),
                    list()))
                    .haveIds("s3", "s4", "s5", "s1", "s2", "ms1", "ms21", "ms1", "ms21", "ms22")
                    .areAllWithKeyFieldsOnly();


            // Package 2

            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST,
                    mPackageContext2.getPackageName(),
                    null,
                    0,
                    list(),
                    list()))
                    .haveIds("s2", "s3", "s4", "s5", "ms1", "ms31")
                    ;

            // With activity
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST,
                    mPackageContext1.getPackageName(),
                    "Launcher_manifest_2",
                    0,
                    list(),
                    list()))
                    .haveIds("ms21", "ms22", "s1", "s5")
                    .areAllNotWithKeyFieldsOnly();

            // With ids
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST,
                    mPackageContext1.getPackageName(),
                    null,
                    0,
                    list("s1", "s2", "ms1"),
                    list()))
                    .haveIds("s1", "s2", "ms1")
                    .areAllNotWithKeyFieldsOnly();

            // With locus ids
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST,
                    mPackageContext1.getPackageName(),
                    null,
                    0,
                    list(),
                    list(new LocusId("ls1"), new LocusId("ls2"))))
                    .haveIds("s1", "s2")
                    .areAllNotWithKeyFieldsOnly();

            // With time.
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST,
                    mPackageContext1.getPackageName(),
                    null,
                    time2,
                    list(),
                    list()))
                    .haveIds("s4")
                    .areAllNotWithKeyFieldsOnly();

            // No shortcuts have changed since time3.
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST,
                    mPackageContext1.getPackageName(),
                    null,
                    time3,
                    list(),
                    list()))
                    .isEmpty();
            assertWith(getShortcutsAsLauncher(
                    FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST,
                    mPackageContext2.getPackageName(),
                    null,
                    time3,
                    list(),
                    list()))
                    .isEmpty();
        });
    }

    @Test
    @DisabledOnRavenwood(blockedBy = PackageManager.class)
    @RequiresAppLockSupported
    @RequiresFlagsEnabled({
        android.security.Flags.FLAG_APP_LOCK_APIS,
        android.security.Flags.FLAG_APP_LOCK_CORE,
        android.content.pm.Flags.FLAG_APP_LOCK_SHORTCUT_REMOVAL
    })
    @ApiTest(apis = {"android.content.pm.LauncherApps#getShortcuts"})
    public void testGetShortcutsAsLauncher_withAppLockStateChanges() throws Exception {
        runWithCallerWithStrictMode(mPackageContext1, () -> {
            enableManifestActivity("Launcher_manifest_1", true);

            retryUntil(() -> getManager().getManifestShortcuts().size() == 1,
                    "Manifest shortcut didn't show up");

            assertThat(getManager().setDynamicShortcuts(list(makeShortcut("s1"),
                    makeShortcut("s2")))).isTrue();
        });
        setDefaultLauncher(getInstrumentation(), mLauncherContext1);

        runWithCallerWithStrictMode(mLauncherContext1, () -> {
            getLauncherApps().pinShortcuts(
                    mPackageContext1.getPackageName(),
                    list("s1", "ms1"), getUserHandle());
        });

        // Initially, without App Lock enabled, LauncherApps#getShortcuts returns full list of
        // shortcuts.
        final int allFlags = FLAG_MATCH_DYNAMIC | FLAG_MATCH_PINNED | FLAG_MATCH_MANIFEST;
        runWithCallerWithStrictMode(mLauncherContext1, () -> {
            assertWith(getShortcutsAsLauncher(allFlags, mPackageContext1.getPackageName(),
                    null, 0, list(), list()))
                    .haveIds("s1", "s2", "ms1")
                    .areAllEnabled();
        });

        // Test LauncherApps#getShortcuts with App Lock enabled.
        try (AutoCloseable withLockScreen = new LockSettingsUtil(getTestContext()).withLockScreen();
                AutoCloseable withAppLockEnabled = setPackageAppLockEnabledScoped(
                        mPackageContext1.getPackageName(), getTestContext().getPackageManager())) {
            // Assert that LauncherApps#getShortcuts returns an empty list with App Lock enabled.
            runWithCallerWithStrictMode(mLauncherContext1, () -> {
                assertWith(getShortcutsAsLauncher(allFlags, mPackageContext1.getPackageName(),
                        null, 0, list(), list()))
                        .isEmpty();
            });
        }

        // Assert that LauncherApps#getShortcuts reflects the full list of shortcuts after App Lock
        // state changes to disabled.
        runWithCallerWithStrictMode(mLauncherContext1, () -> {
            assertWith(getShortcutsAsLauncher(allFlags, mPackageContext1.getPackageName(),
                    null, 0, list(), list()))
                    .haveIds("s1", "s2", "ms1")
                    .areAllEnabled();
        });
    }

    @Test
    public void testGetShortcutIcon() throws Exception {
        final Icon icon1 = Icon.createWithBitmap(BitmapFactory.decodeResource(
                getTestContext().getResources(), R.drawable.black_16x64));
        final Icon icon2 = Icon.createWithBitmap(BitmapFactory.decodeResource(
                getTestContext().getResources(), R.drawable.black_32x32));
        final Icon icon3 = loadPackageDrawableIcon(mPackageContext1, "black_64x16");
        final Icon icon4 = loadPackageDrawableIcon(mPackageContext1, "black_64x64");

        final Icon icon5 = loadPackageDrawableIcon(mPackageContext1, "black_16x16");

        runWithCallerWithStrictMode(mPackageContext1, () -> {
            enableManifestActivity("Launcher_manifest_2", true);

            retryUntil(() -> getManager().getManifestShortcuts().size() == 2,
                    "Manifest shortcuts didn't show up");

            assertTrue(getManager().setDynamicShortcuts(list(
                    makeShortcutWithIcon("s1", icon1),
                    makeShortcutWithIcon("s2", icon2),
                    makeShortcutWithIcon("s3", icon3),
                    makeShortcutWithIcon("s4", icon4))));
        });

        setDefaultLauncher(getInstrumentation(), mLauncherContext1);

        assertIconDimensions(icon1, getIconAsLauncher(
                mLauncherContext1, mPackageContext1.getPackageName(), "s1", true));
        assertIconDimensions(icon2, getIconAsLauncher(
                mLauncherContext1, mPackageContext1.getPackageName(), "s2", true));
        assertIconDimensions(icon3, getIconAsLauncher(
                mLauncherContext1, mPackageContext1.getPackageName(), "s3", true));
        assertIconDimensions(icon4, getIconAsLauncher(
                mLauncherContext1, mPackageContext1.getPackageName(), "s4", true));

        assertIconDimensions(icon5, getIconAsLauncher(
                mLauncherContext1, mPackageContext1.getPackageName(), "ms21", true));

        assertIconDimensions(icon1, getIconAsLauncher(
                mLauncherContext1, mPackageContext1.getPackageName(), "s1", false));
        assertIconDimensions(icon2, getIconAsLauncher(
                mLauncherContext1, mPackageContext1.getPackageName(), "s2", false));
        assertIconDimensions(icon3, getIconAsLauncher(
                mLauncherContext1, mPackageContext1.getPackageName(), "s3", false));
        assertIconDimensions(icon4, getIconAsLauncher(
                mLauncherContext1, mPackageContext1.getPackageName(), "s4", false));

        assertIconDimensions(icon5, getIconAsLauncher(
                mLauncherContext1, mPackageContext1.getPackageName(), "ms21", false));
    }

    @CddTest(requirement="3.8.1/C-1-2")
    @Test
    public void testGetShortcutIconAdaptive() throws Exception {
        final Icon icon1 = Icon.createWithAdaptiveBitmap(BitmapFactory.decodeResource(
            getTestContext().getResources(), R.drawable.black_16x64));
        final Icon icon2 = Icon.createWithAdaptiveBitmap(BitmapFactory.decodeResource(
            getTestContext().getResources(), R.drawable.black_32x32));

        runWithCallerWithStrictMode(mPackageContext1, () -> {
            enableManifestActivity("Launcher_manifest_2", true);

            retryUntil(() -> getManager().getManifestShortcuts().size() == 2,
                "Manifest shortcuts didn't show up");

            assertTrue(getManager().setDynamicShortcuts(list(
                makeShortcutWithIcon("s1", icon1),
                makeShortcutWithIcon("s2", icon2))));
        });

        setDefaultLauncher(getInstrumentation(), mLauncherContext1);

        assertIconDimensions(icon1, getIconAsLauncher(
            mLauncherContext1, mPackageContext1.getPackageName(), "s1", true));
        assertIconDimensions(icon2, getIconAsLauncher(
            mLauncherContext1, mPackageContext1.getPackageName(), "s2", true));


        assertIconDimensions(icon1, getIconAsLauncher(
            mLauncherContext1, mPackageContext1.getPackageName(), "s1", false));
        assertIconDimensions(icon2, getIconAsLauncher(
            mLauncherContext1, mPackageContext1.getPackageName(), "s2", false));
    }

    @Test
    @RequiresFlagsEnabled(android.content.pm.Flags.FLAG_SHORTCUT_PREFIX_MATCHING)
    @ApiTest(apis = {"android.content.pm.LauncherApps.ShortcutQuery#setPrefix"})
    public void testSetPrefixShortcut() throws Exception {
        runWithCallerWithStrictMode(mPackageContext1, () -> {
            assertTrue(getManager().setDynamicShortcuts(list(
                    makeShortcut("s1", "Apple"),
                    makeShortcut("s2", "Banana"),
                    makeShortcut("s3", "Appricot")
            )));
        });

        setDefaultLauncher(getInstrumentation(), mLauncherContext1);

        runWithCallerWithStrictMode(mLauncherContext1, () -> {
            ShortcutQuery q = new ShortcutQuery();
            q.setQueryFlags(FLAG_MATCH_DYNAMIC);
            q.setPackage(mPackageContext1.getPackageName());
            q.setPrefix("App");

            List<ShortcutInfo> shortcuts = getLauncherApps().getShortcuts(q, getUserHandle());
            assertWith(shortcuts).haveIds("s1", "s3");

            q.setPrefix("Ban");
            shortcuts = getLauncherApps().getShortcuts(q, getUserHandle());
            assertWith(shortcuts).haveIds("s2");

            q.setPrefix("NonExistent");
            shortcuts = getLauncherApps().getShortcuts(q, getUserHandle());
            assertWith(shortcuts).isEmpty();
        });
    }

    @Test
    @RequiresFlagsEnabled(android.content.pm.Flags.FLAG_SHORTCUT_PREFIX_MATCHING)
    @ApiTest(apis = {"android.content.pm.LauncherApps#getShortcuts"})
    public void testAccessBasicShortcutInfoPermission() throws Exception {
         runWithCallerWithStrictMode(mPackageContext1, () -> {
            assertTrue(getManager().setDynamicShortcuts(list(
                    makeShortcut("s1", "Apple")
            )));
        });

        // Case 1: An app with only this permission gets only key fields when using the flag.
        com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity(() -> {
             ShortcutQuery q = new ShortcutQuery();
             q.setQueryFlags(FLAG_MATCH_DYNAMIC | FLAG_GET_KEY_FIELDS_ONLY);
             q.setPackage(mPackageContext1.getPackageName());

             List<ShortcutInfo> shortcuts = getLauncherApps().getShortcuts(q, getUserHandle());
             assertWith(shortcuts)
                     .haveIds("s1")
                     .areAllWithKeyFieldsOnly();

             // Case 2: An app with only this permission CANNOT get full fields, even if it omits the flag.
             ShortcutQuery q2 = new ShortcutQuery();
             q2.setQueryFlags(FLAG_MATCH_DYNAMIC);
             q2.setPackage(mPackageContext1.getPackageName());

             try {
                 getLauncherApps().getShortcuts(q2, getUserHandle());
                 org.junit.Assert.fail("Should have thrown SecurityException");
             } catch (SecurityException e) {
                 // Expected
             }
        }, "android.permission.ACCESS_BASIC_SHORTCUT_INFO");

        // Case 3: An app with full ACCESS_SHORTCUTS still gets all fields, regardless of the new flag.
        com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity(() -> {
             ShortcutQuery q = new ShortcutQuery();
             q.setQueryFlags(FLAG_MATCH_DYNAMIC);
             q.setPackage(mPackageContext1.getPackageName());

             List<ShortcutInfo> shortcuts = getLauncherApps().getShortcuts(q, getUserHandle());
             assertWith(shortcuts)
                     .haveIds("s1")
                     .areAllNotWithKeyFieldsOnly();

             // Also with the new flag
             ShortcutQuery q2 = new ShortcutQuery();
             q2.setQueryFlags(FLAG_MATCH_DYNAMIC | FLAG_GET_KEY_FIELDS_ONLY);
             q2.setPackage(mPackageContext1.getPackageName());

             shortcuts = getLauncherApps().getShortcuts(q2, getUserHandle());
             assertWith(shortcuts)
                     .haveIds("s1")
                     .areAllWithKeyFieldsOnly();
        }, "android.permission.ACCESS_SHORTCUTS");
    }
}
