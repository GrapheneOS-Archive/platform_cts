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

package android.settings.cts;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;

import android.app.AppOpsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.platform.test.annotations.AsbSecurityTest;
import android.provider.Settings;

import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * CTS tests verifying Enhanced Confirmation Mode (ECM) enforcement on Special app access screens.
 */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
public class SpecialAppAccessTest {

    private static final long UI_TIMEOUT_MS = 5000L;

    private final Context mContext = InstrumentationRegistry.getInstrumentation().getContext();
    private final UiDevice mUiDevice =
            UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    private final PackageManager mPackageManager = mContext.getPackageManager();
    private final AppOpsManager mAppOpsManager = mContext.getSystemService(AppOpsManager.class);

    @Before
    public void setUp() {
        assumeFalse("Skipping test: not supported on Automotive", SettingsTestUtils.isAutomotive());
        assumeFalse("Skipping test: not supported on Wear", SettingsTestUtils.isWatch());
        assumeFalse("Skipping test: not supported on TV", SettingsTestUtils.isTelevision());
    }

    @After
    public void tearDown() {
        runWithShellPermissionIdentity(() -> {
            mAppOpsManager.setMode(
                    AppOpsManager.OPSTR_ACCESS_RESTRICTED_SETTINGS,
                    Process.myUid(),
                    mContext.getPackageName(),
                    AppOpsManager.MODE_DEFAULT);
            mAppOpsManager.setMode(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    Process.myUid(),
                    mContext.getPackageName(),
                    AppOpsManager.MODE_DEFAULT);
        });
        mUiDevice.pressHome();
    }

    @Test
    @AsbSecurityTest(cveBugId = {524541248})
    public void testDrawOverlay_whenEcmRestricted_showsRestrictedDialog() throws Exception {
        // Ensure test package is in ECM restricted mode and target AppOp is explicitly disabled
        runWithShellPermissionIdentity(() -> {
            mAppOpsManager.setMode(
                    AppOpsManager.OPSTR_ACCESS_RESTRICTED_SETTINGS,
                    Process.myUid(),
                    mContext.getPackageName(),
                    AppOpsManager.MODE_ERRORED);
            mAppOpsManager.setMode(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    Process.myUid(),
                    mContext.getPackageName(),
                    AppOpsManager.MODE_ERRORED);
        });

        launchManageAppOverlaySettings();

        // Locate and tap the switch toggle
        String switchTitle = getSettingsString("permit_draw_overlay");
        assertNotNull("String resource for permit_draw_overlay not found", switchTitle);
        UiObject2 switchNode = findSwitchWidget(switchTitle);
        assertNotNull("Toggle switch with title '" + switchTitle + "' not found", switchNode);
        assertFalse("Switch should start in unchecked (OFF) state", switchNode.isChecked());
        switchNode.click();

        // Verify the restricted dialog appears and dismiss it
        verifyAndDismissEcmDialog();

        // Verify that AppOp was not granted
        int mode = mAppOpsManager.checkOpRawNoThrow(
                AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                Process.myUid(),
                mContext.getPackageName(),
                /* attributionTag= */ null);
        assertNotEquals("AppOp should not be allowed", AppOpsManager.MODE_ALLOWED, mode);
    }

    @Test
    @AsbSecurityTest(cveBugId = {524541248})
    public void testDrawOverlay_whenEcmRestricted_allowsTurnOff_blocksTurnOn()
            throws Exception {
        // Ensure test package is in ECM restricted mode and target AppOp is initially allowed
        runWithShellPermissionIdentity(() -> {
            mAppOpsManager.setMode(
                    AppOpsManager.OPSTR_ACCESS_RESTRICTED_SETTINGS,
                    Process.myUid(),
                    mContext.getPackageName(),
                    AppOpsManager.MODE_ERRORED);
            mAppOpsManager.setMode(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    Process.myUid(),
                    mContext.getPackageName(),
                    AppOpsManager.MODE_ALLOWED);
        });

        launchManageAppOverlaySettings();

        // Locate the switch toggle
        String switchTitle = getSettingsString("permit_draw_overlay");
        assertNotNull("String resource for permit_draw_overlay not found", switchTitle);
        UiObject2 switchNode = findSwitchWidget(switchTitle);
        assertNotNull("Toggle switch with title '" + switchTitle + "' not found", switchNode);
        assertTrue("Switch should start in checked (ON) state", switchNode.isChecked());

        // Turning OFF should be permitted without triggering the restricted dialog
        switchNode.click();
        mUiDevice.waitForIdle();

        // Verify the switch changed to unchecked (OFF) state
        switchNode = findSwitchWidget(switchTitle);
        assertNotNull("Toggle switch with title '" + switchTitle + "' not found", switchNode);
        assertFalse("Switch should change to unchecked (OFF) state", switchNode.isChecked());

        // Attempting to turn back ON must be blocked by the restricted dialog
        switchNode.click();

        // Verify the restricted dialog appears and dismiss it
        verifyAndDismissEcmDialog();

        // Verify that AppOp was not granted back
        int mode = mAppOpsManager.checkOpRawNoThrow(
                AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                Process.myUid(),
                mContext.getPackageName(),
                /* attributionTag= */ null);
        assertNotEquals("AppOp should not be allowed", AppOpsManager.MODE_ALLOWED, mode);
    }

    private void verifyAndDismissEcmDialog() {
        String dialogTitle = getPermissionControllerString(
                "enhanced_confirmation_dialog_title_settings_default", "App was denied access");
        BySelector dialogSelector = By.text(dialogTitle);
        UiObject2 dialog = mUiDevice.wait(Until.findObject(dialogSelector), UI_TIMEOUT_MS);
        assertNotNull("Restricted setting warning dialog was not displayed", dialog);

        UiObject2 dismissBtn = mUiDevice.wait(
                Until.findObject(By.res("android:id/button1")), UI_TIMEOUT_MS);
        assertNotNull("Restricted setting warning dialog dismiss button was not found", dismissBtn);
        dismissBtn.click();
    }

    /**
     * Locates the checkable Switch widget associated with the given preference title.
     *
     * <p>Finding a preference row by its text title typically resolves the label {@code TextView}
     * rather than the actionable {@code Switch} / {@code CompoundButton}. On various device skins
     * and form factors, clicking the text label directly may not toggle the setting.
     *
     * <p>This helper checks if the matched object is directly checkable, or traverses up its
     * parent container hierarchy to locate the associated checkable switch widget within the
     * preference row.
     */
    private UiObject2 findSwitchWidget(String title) {
        if (title == null) {
            return null;
        }
        BySelector selector = By.text(title);
        UiObject2 titleObj = mUiDevice.wait(Until.findObject(selector), UI_TIMEOUT_MS);
        if (titleObj != null) {
            UiObject2 current = titleObj;
            while (current != null) {
                if (current.isCheckable()) {
                    return current;
                }
                UiObject2 switchWidget = current.findObject(By.checkable(true));
                if (switchWidget != null) {
                    return switchWidget;
                }
                UiObject2 parent = current.getParent();
                if (parent == null) {
                    break;
                }
                // Stop before going past the individual preference rows into a list container
                String parentClass = parent.getClassName();
                if (parentClass != null && (parentClass.contains("RecyclerView")
                        || parentClass.contains("ListView")
                        || parentClass.contains("ScrollView"))) {
                    break;
                }
                current = parent;
            }
        }
        return null;
    }

    /**
     * Launches the "Display over other apps" settings screen for the test package.
     */
    private void launchManageAppOverlaySettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_APP_OVERLAY_PERMISSION);
        intent.setData(Uri.parse("package:" + mContext.getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        // ACTION_MANAGE_APP_OVERLAY_PERMISSION requires INTERNAL_SYSTEM_WINDOW permission
        runWithShellPermissionIdentity(() -> mContext.startActivity(intent));
    }

    private String getSettingsString(String resName) {
        Intent intent = new Intent(Settings.ACTION_MANAGE_APP_OVERLAY_PERMISSION)
                .setData(Uri.parse("package:" + mContext.getPackageName()));
        ComponentName resolvedComponent = intent.resolveActivity(mPackageManager);
        if (resolvedComponent == null) {
            resolvedComponent = new Intent(Settings.ACTION_SETTINGS)
                    .resolveActivity(mPackageManager);
        }
        if (resolvedComponent == null) {
            return null;
        }
        return getStringResource(resolvedComponent.getPackageName(), resName, null);
    }

    private String getPermissionControllerString(String resName, String defaultValue) {
        String pcPkg = mPackageManager.getPermissionControllerPackageName();
        return getStringResource(pcPkg, resName, defaultValue);
    }

    /**
     * Resolves a localized string resource dynamically from a target package (e.g. Settings or
     * PermissionController).
     *
     * <p>Hardcoded strings break tests when run on non-English system locales. Since CTS test
     * packages cannot directly access internal R resources from other system applications at
     * compile time, this helper retrieves the package's {@link Resources} at runtime using its
     * resource identifier name.
     *
     * @param packageName The package containing the target resource.
     * @param resName The identifier name of the string resource (e.g.
     *                "enhanced_confirmation_dialog_ok").
     * @param defaultValue The fallback string to return if the resource cannot be resolved.
     * @return The localized string, or {@code defaultValue} if not found.
     */
    private String getStringResource(String packageName, String resName, String defaultValue) {
        if (packageName == null) {
            return defaultValue;
        }
        try {
            Resources res = mPackageManager.getResourcesForApplication(packageName);
            int resId = res.getIdentifier(resName, "string", packageName);
            if (resId != 0) {
                return res.getString(resId);
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return defaultValue;
    }
}
