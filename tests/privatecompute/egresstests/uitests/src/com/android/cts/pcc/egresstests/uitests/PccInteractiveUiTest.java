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

package com.android.cts.pcc.egresstests.uitests;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.platform.test.flag.junit.SetFlagsRule;
import android.service.personalcontext.Flags;
import android.service.personalcontext.PersonalContextManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.UiScrollable;
import androidx.test.uiautomator.UiSelector;
import androidx.test.uiautomator.Until;

import com.android.bedstead.nene.TestApis;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Method;

/** CTS UiAutomator test suite for PCC Egress dual-process helper app. */
@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "PCC Sandbox services require full app mode")
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE)
public class PccInteractiveUiTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();
    private static final String UI_APP_PACKAGE = "com.android.cts.pcc.egresstests.uiapp";
    private static final String UI_APP_ACTIVITY =
            "com.android.cts.pcc.egresstests.uiapp.InteractiveTestActivity";

    private static final ComponentName MOCK_UNDERSTANDER_COMPONENT =
            new ComponentName(
                    UI_APP_PACKAGE,
                    "com.android.cts.pcc.egresstests.uiapp.InteractiveUnderstanderService");

    private static final String INTELLIGENCE_SERVICE_NAME =
            "com.android.cts.pcc.egresstests.app/.TestPccIntelligenceService";
    private static final String INFERENCE_SERVICE_NAME =
            "com.android.cts.pcc.egresstests.app/.TestPccInferenceService";
    private static final long TEMPORARY_SERVICE_DURATION_BASE_MS = 60000L;

    private Context mContext;
    private UiDevice mDevice;
    private String mOriginalAssistant = "";
    private String mOriginalPersonalContextEnabled = "";
    private String mOriginalPersonalContextModeDefault = "";
    private String mOriginalUnderstanderComponents = "";

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());

        int userId = mContext.getUserId();
        mOriginalAssistant =
                SystemUtil.runShellCommand(
                                "cmd role get-role-holders --user "
                                        + userId
                                        + " android.app.role.ASSISTANT")
                        .trim();

        mOriginalPersonalContextEnabled =
                SystemUtil.runShellCommand("settings get secure personal_context_enabled").trim();
        mOriginalPersonalContextModeDefault =
                SystemUtil.runShellCommand(
                                "settings get secure personal_context_mode_enabled_default")
                        .trim();
        mOriginalUnderstanderComponents =
                SystemUtil.runShellCommand(
                                "settings get secure"
                                        + " personal_context_enabled_understander_components")
                        .trim();

        SystemUtil.runShellCommand("am force-stop " + UI_APP_PACKAGE);

        String addAllowedPackageResult =
                SystemUtil.runShellCommand("cmd pcc_sandbox add-allowed-package " + UI_APP_PACKAGE);
        assertEquals(
                "Added " + UI_APP_PACKAGE + " to allowed packages", addAllowedPackageResult.trim());

        String enableTrustResult =
                SystemUtil.runShellCommand(
                        "cmd pcc_sandbox enable-trust-instrumented-clients " + UI_APP_PACKAGE);
        assertTrue(
                "Output does not contain expected enable-trust message: " + enableTrustResult,
                enableTrustResult.contains("Enabled trusting instrumented client"));

        setAssistantRoleHolder(UI_APP_PACKAGE);

        SystemUtil.runShellCommand("settings put secure personal_context_enabled 1");
        SystemUtil.runShellCommand("settings put secure personal_context_mode_enabled_default 1");
        SystemUtil.runShellCommand("cmd personal_context set-test-mode disabled");
        SystemUtil.runShellCommand("cmd personal_context set-test-mode enabled");

        SystemUtil.runShellCommand(
                "settings put secure personal_context_enabled_understander_components "
                        + MOCK_UNDERSTANDER_COMPONENT.flattenToString()
                        + "#2");
        SystemUtil.runShellCommand(
                "cmd personal_context set-enable-understander "
                        + MOCK_UNDERSTANDER_COMPONENT.flattenToString()
                        + " agent true");

        PersonalContextManager pcm = mContext.getSystemService(PersonalContextManager.class);
        if (pcm != null) {
            SystemUtil.runWithShellPermissionIdentity(
                    () ->
                            pcm.setUnderstanderEnabled(
                                    MOCK_UNDERSTANDER_COMPONENT,
                                    PersonalContextManager.UNDERSTANDER_TYPE_AGENT,
                                    true),
                    "android.permission.PERSONAL_CONTEXT_WRITE_SETTINGS");
        }

        long temporaryServiceDurationMs =
                TEMPORARY_SERVICE_DURATION_BASE_MS * getHwTimeoutMultiplier();
        SystemUtil.runShellCommand(
                String.format(
                        "cmd on_device_intelligence set-temporary-services %s %s %d",
                        INTELLIGENCE_SERVICE_NAME,
                        INFERENCE_SERVICE_NAME,
                        temporaryServiceDurationMs));
        SystemUtil.runShellCommand("cmd on_device_intelligence refresh-backends");
        SystemUtil.runShellCommand("cmd pcc_sandbox clear-egress-rate-limits");

        IntentFilter filter = new IntentFilter();
        filter.addAction("com.android.cts.pcc.egresstests.ACTION_SET_AUDIT");
        filter.addAction("com.android.cts.pcc.egresstests.ACTION_FETCH_AUDIT");
        mContext.registerReceiver(mAuditCommandReceiver, filter, Context.RECEIVER_EXPORTED);
    }

    @After
    public void tearDown() throws Exception {
        try {
            mContext.unregisterReceiver(mAuditCommandReceiver);
        } catch (Exception ignored) {
        }
        try {
            removeAssistantRoleHolder(UI_APP_PACKAGE);
            if (mOriginalAssistant != null && !mOriginalAssistant.isEmpty()) {
                setAssistantRoleHolder(mOriginalAssistant);
            }
        } catch (Exception ignored) {
        }
        try {
            SystemUtil.runShellCommand("cmd on_device_intelligence set-temporary-services");
            SystemUtil.runShellCommand("cmd on_device_intelligence refresh-backends");
            SystemUtil.runShellCommand("cmd pcc_sandbox remove-allowed-package " + UI_APP_PACKAGE);
            SystemUtil.runShellCommand(
                    "cmd pcc_sandbox disable-trust-instrumented-clients " + UI_APP_PACKAGE);
            SystemUtil.runShellCommand("cmd pcc_sandbox clear-egress-rate-limits");
            SystemUtil.runShellCommand("cmd personal_context set-test-mode disabled");

            if ("null".equals(mOriginalPersonalContextEnabled)
                    || mOriginalPersonalContextEnabled.isEmpty()) {
                SystemUtil.runShellCommand("settings delete secure personal_context_enabled");
            } else {
                SystemUtil.runShellCommand(
                        "settings put secure personal_context_enabled "
                                + mOriginalPersonalContextEnabled);
            }

            if ("null".equals(mOriginalPersonalContextModeDefault)
                    || mOriginalPersonalContextModeDefault.isEmpty()) {
                SystemUtil.runShellCommand(
                        "settings delete secure personal_context_mode_enabled_default");
            } else {
                SystemUtil.runShellCommand(
                        "settings put secure personal_context_mode_enabled_default "
                                + mOriginalPersonalContextModeDefault);
            }

            if ("null".equals(mOriginalUnderstanderComponents)
                    || mOriginalUnderstanderComponents.isEmpty()) {
                SystemUtil.runShellCommand(
                        "settings delete secure"
                                + " personal_context_enabled_understander_components");
            } else {
                SystemUtil.runShellCommand(
                        "settings put secure personal_context_enabled_understander_components "
                                + mOriginalUnderstanderComponents);
            }
        } catch (Exception ignored) {
        }
        SystemUtil.runShellCommand("am force-stop " + UI_APP_PACKAGE);
    }

    private final BroadcastReceiver mAuditCommandReceiver =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if ("com.android.cts.pcc.egresstests.ACTION_SET_AUDIT"
                            .equals(intent.getAction())) {
                        boolean enabled = intent.getBooleanExtra("enabled", false);
                        SystemUtil.runShellCommand(
                                enabled
                                        ? "cmd pcc_sandbox audit-start"
                                        : "cmd pcc_sandbox audit-stop");
                        Intent response =
                                new Intent(
                                        "com.android.cts.pcc.egresstests"
                                                + ".ACTION_AUDIT_STATUS_CHANGED");
                        response.putExtra(
                                "status", enabled ? "Status: ENABLED" : "Status: DISABLED");
                        context.sendBroadcast(response);
                    } else if ("com.android.cts.pcc.egresstests.ACTION_FETCH_AUDIT"
                            .equals(intent.getAction())) {
                        String logs = SystemUtil.runShellCommand("cmd pcc_sandbox dump-audit-logs");
                        Intent response =
                                new Intent(
                                        "com.android.cts.pcc.egresstests"
                                                + ".ACTION_AUDIT_LOGS_RESULT");
                        response.putExtra(
                                "logs",
                                logs != null && !logs.trim().isEmpty()
                                        ? logs
                                        : "[No Audit Logs Found]");
                        context.sendBroadcast(response);
                    }
                }
            };

    @Test
    public void testInteractiveEgressAndAuditLogsUiFlow() throws Exception {
        mDevice.wakeUp();
        mDevice.executeShellCommand("wm dismiss-keyguard");

        // 1. Launch InteractiveTestActivity
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.setComponent(new ComponentName(UI_APP_PACKAGE, UI_APP_ACTIVITY));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        TestApis.activities().startActivity(intent);

        // 2. Wait for Activity to appear
        assertTrue(
                "InteractiveTestActivity did not appear in foreground",
                mDevice.wait(
                        Until.hasObject(By.res(UI_APP_PACKAGE, "txt_setup_validation_status")),
                        10000));

        // 3. Verify Setup Validation displays READY
        UiObject2 txtSetupStatus = findObjectOrScroll("txt_setup_validation_status");
        assertNotNull("Setup status view not found", txtSetupStatus);
        assertTrue(
                "Setup status should indicate READY: " + txtSetupStatus.getText(),
                txtSetupStatus.getText().contains("READY"));

        // 4. Click 'Trigger Hint via PCS' button
        UiObject2 btnTrigger = findObjectOrScroll("btn_trigger_hint");
        assertNotNull("Trigger button not found", btnTrigger);
        btnTrigger.click();

        // 5. Wait for PccQueryInputActivity dialog to appear
        assertTrue(
                "Query input dialog did not appear",
                mDevice.wait(Until.hasObject(By.res(UI_APP_PACKAGE, "edt_pcc_user_query")), 10000));
        UiObject2 editQuery = mDevice.findObject(By.res(UI_APP_PACKAGE, "edt_pcc_user_query"));
        assertNotNull("PCC query input field not found", editQuery);
        editQuery.setText("Automated CTS Test Query");

        UiObject2 btnSubmit = mDevice.findObject(By.res(UI_APP_PACKAGE, "btn_pcc_submit_query"));
        assertNotNull("Submit Query button not found", btnSubmit);
        btnSubmit.click();

        // 6. Verify response or received query
        UiObject2 edtResponse = findObjectOrScroll("edt_response_input");
        if (edtResponse != null) {
            edtResponse.setText("Test Response from UI");
            UiObject2 btnSendResponse = findObjectOrScroll("btn_send_response");
            if (btnSendResponse != null) {
                btnSendResponse.click();
            }
        }

        // 7. Test Audit Mode Toggle controls in UI
        UiObject2 btnEnableAudit = findObjectOrScroll("btn_enable_audit");
        assertNotNull("Enable Audit button not found", btnEnableAudit);
        btnEnableAudit.click();

        mDevice.wait(
                Until.hasObject(By.res(UI_APP_PACKAGE, "txt_audit_status").text("Status: ENABLED")),
                5000);
        UiObject2 txtAuditStatus = findObjectOrScroll("txt_audit_status");
        assertNotNull("Audit status view not found", txtAuditStatus);
        assertEquals("Status: ENABLED", txtAuditStatus.getText());

        UiObject2 btnDisableAudit = findObjectOrScroll("btn_disable_audit");
        assertNotNull("Disable Audit button not found", btnDisableAudit);
        btnDisableAudit.click();

        mDevice.wait(
                Until.hasObject(
                        By.res(UI_APP_PACKAGE, "txt_audit_status").text("Status: DISABLED")),
                5000);
        txtAuditStatus = findObjectOrScroll("txt_audit_status");
        assertNotNull("Audit status view not found after disable", txtAuditStatus);
        assertEquals("Status: DISABLED", txtAuditStatus.getText());

        // 8. Fetch and Display Audit Logs
        UiObject2 btnFetchAudit = findObjectOrScroll("btn_fetch_audit");
        assertNotNull("Fetch Audit button not found", btnFetchAudit);
        btnFetchAudit.click();

        UiObject2 txtAuditLogs = findObjectOrScroll("txt_audit_logs");
        assertNotNull("Audit logs display view not found", txtAuditLogs);
        assertTrue(
                "Audit logs display should not be empty",
                txtAuditLogs.getText() != null && txtAuditLogs.getText().length() > 0);
    }

    private UiObject2 findObjectOrScroll(String resId) {
        UiObject2 obj = mDevice.wait(Until.findObject(By.res(UI_APP_PACKAGE, resId)), 1500);
        if (obj == null) {
            obj = mDevice.findObject(By.res(UI_APP_PACKAGE + ":id/" + resId));
        }
        if (obj != null) {
            return obj;
        }
        try {
            UiScrollable scrollable = new UiScrollable(new UiSelector().scrollable(true));
            scrollable.scrollIntoView(new UiSelector().resourceId(UI_APP_PACKAGE + ":id/" + resId));
        } catch (Exception ignored) {
        }
        obj = mDevice.wait(Until.findObject(By.res(UI_APP_PACKAGE, resId)), 3000);
        if (obj == null) {
            obj = mDevice.findObject(By.res(UI_APP_PACKAGE + ":id/" + resId));
        }
        return obj;
    }

    private void setAssistantRoleHolder(String packageName) throws Exception {
        int userId = mContext.getUserId();
        SystemUtil.runShellCommand(
                "cmd role add-role-holder --user "
                        + userId
                        + " android.app.role.ASSISTANT "
                        + packageName);
        SystemUtil.runWithShellPermissionIdentity(
                () -> {
                    final RoleManager roleManager = mContext.getSystemService(RoleManager.class);
                    PollingCheck.check(
                            "Failed to set assistant role holder to " + packageName,
                            5000,
                            () ->
                                    roleManager
                                            .getRoleHolders(RoleManager.ROLE_ASSISTANT)
                                            .contains(packageName));
                });
    }

    private void removeAssistantRoleHolder(String packageName) throws Exception {
        int userId = mContext.getUserId();
        SystemUtil.runShellCommand(
                "cmd role remove-role-holder --user "
                        + userId
                        + " android.app.role.ASSISTANT "
                        + packageName);
        SystemUtil.runWithShellPermissionIdentity(
                () -> {
                    final RoleManager roleManager = mContext.getSystemService(RoleManager.class);
                    PollingCheck.check(
                            "Failed to remove assistant role holder " + packageName,
                            5000,
                            () ->
                                    !roleManager
                                            .getRoleHolders(RoleManager.ROLE_ASSISTANT)
                                            .contains(packageName));
                });
    }

    private int getHwTimeoutMultiplier() {
        try {
            final Method getInt =
                    Class.forName("android.os.SystemProperties")
                            .getMethod("getInt", String.class, int.class);
            return (Integer) getInt.invoke(null, "ro.hw_timeout_multiplier", 1);
        } catch (Exception e) {
            return 1;
        }
    }
}
