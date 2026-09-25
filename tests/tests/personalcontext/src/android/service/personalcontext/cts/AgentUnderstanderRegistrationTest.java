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

package android.service.personalcontext.cts;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import android.Manifest;
import android.app.Instrumentation;
import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.understander.RegistrationResponse;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.personalcontext.cts.testapp.TestAppEvents;
import android.personalcontext.cts.testapp.UnderstanderTestServiceClient;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.personalcontext.Flags;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.EnsureUnlocked;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.roles.RoleContext;
import com.android.bedstead.permissions.PermissionContext;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.RequiredServiceRule;

import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.RuleChain;
import org.junit.rules.TestRule;
import org.junit.runner.RunWith;
import org.junit.runners.model.Statement;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RequiresFlagsEnabled({
    Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE,
    Flags.FLAG_ALLOW_UNDERSTANDER_REGISTRATION
})
// Not necessary in automation, but helps ensure the test passes on local dev devices.
@EnsureUnlocked
@RunWith(BedsteadJUnit4.class)
public class AgentUnderstanderRegistrationTest {
    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final RequiredServiceRule mRequiredServiceRule =
            new RequiredServiceRule(Util.PERSONAL_CONTEXT_SERVICE_NAME);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TEST_APP_PACKAGE_NAME = "android.personalcontext.cts.testapp";
    private static final String SYSTEM_UI_PACKAGE_NAME = "com.android.systemui";
    private static final String ALLOW_BUTTON_RES_ID = "button_allow_all";

    private static final ComponentName AGENT_UNDERSTANDER_COMPONENT =
            new ComponentName(
                    TEST_APP_PACKAGE_NAME,
                    "android.personalcontext.cts.testapp.components.TestUnderstanderService");

    private static final ComponentName EMPTY_ACTIVITY_COMPONENT =
            new ComponentName(
                    TEST_APP_PACKAGE_NAME,
                    "android.personalcontext.cts.testapp.components.EmptyActivity");

    @Rule
    public final EnableComponentRule mEnableUnderstanderRule =
            new EnableComponentRule(AGENT_UNDERSTANDER_COMPONENT);

    @Rule
    public final AllowlistPccPackageRule mAllowlistPccRule =
            new AllowlistPccPackageRule(TEST_APP_PACKAGE_NAME);

    @Rule
    public final AllowlistAgentUnderstanderPackageRule mAllowlistAgentRule =
            new AllowlistAgentUnderstanderPackageRule(TEST_APP_PACKAGE_NAME);

    @Rule
    public final TestRule mAssistantRoleRule =
            (base, description) ->
                    new Statement() {
                        @Override
                        public void evaluate() throws Throwable {
                            try (RoleContext unusedRole =
                                    TestApis.packages()
                                            .find(TEST_APP_PACKAGE_NAME)
                                            .setAsRoleHolder(RoleManager.ROLE_ASSISTANT)) {
                                base.evaluate();
                            }
                        }
                    };

    private static final String SETTINGS_KEY_ENABLED_UNDERSTANDERS =
            "personal_context_enabled_understander_components";
    private static final String SETTINGS_KEY_PREVIOUSLY_ENABLED_UNDERSTANDERS =
            "personal_context_previously_enabled_understander_components";

    @Rule
    public final TestRule mSettingsRule =
            (base, description) -> {
                final Context context =
                        InstrumentationRegistry.getInstrumentation().getTargetContext();
                return RuleChain.outerRule(
                                new SafeSettingsStateChangerRule(
                                        context, SETTINGS_KEY_ENABLED_UNDERSTANDERS, null))
                        .around(
                                new SafeSettingsStateChangerRule(
                                        context,
                                        SETTINGS_KEY_PREVIOUSLY_ENABLED_UNDERSTANDERS,
                                        null))
                        .apply(base, description);
            };

    private final Instrumentation mInstrumentation = InstrumentationRegistry.getInstrumentation();
    private Context mContext;
    private PersonalContextManager mPersonalContextManager;
    private UiDevice mUiDevice;

    private static final long TIMEOUT_DIALOG_MS = 10000;
    private static final long TIMEOUT_CALLBACK_SECONDS = 5;
    private static final long TIMEOUT_CALLBACK_MS = 5000;

    @Before
    public void setUp() throws Exception {
        mContext = mInstrumentation.getTargetContext();
        mPersonalContextManager = mContext.getSystemService(PersonalContextManager.class);
        mUiDevice = UiDevice.getInstance(mInstrumentation);
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager#requestUnderstanderEnabled",
                "android.app.personalcontext.PersonalContextManager#getEnabledUnderstanders",
            })
    @EnsureHasPermission({
        Manifest.permission.PERSONAL_CONTEXT_WRITE_SETTINGS,
        Manifest.permission.PERSONAL_CONTEXT_READ_SETTINGS,
    })
    @Test
    public void testRequestUnderstanderEnabled_showsConsentDialog() throws Exception {
        final UnderstanderTestServiceClient.EventListener listener =
                spy(new UnderstanderTestServiceClient.EventListener());
        try (UnderstanderTestServiceClient testServiceClient =
                        UnderstanderTestServiceClient.connect(mContext);
                AutoCloseable unused = testServiceClient.registerEventListener(listener)) {
            // Set the registration response code to PROCEED
            testServiceClient.setRegistrationResponseCode(RegistrationResponse.RESPONSE_PROCEED);

            // 1. Request enabling the agent understander and assert that the consent intro activity
            // is launched
            try (PermissionContext unusedPerm =
                    TestApis.permissions()
                            .withPermission(android.Manifest.permission.INTERACT_ACROSS_USERS)) {
                mPersonalContextManager.requestUnderstanderEnabled(
                        AGENT_UNDERSTANDER_COMPONENT,
                        PersonalContextManager.UNDERSTANDER_TYPE_AGENT);
            }
            verify(listener, timeout(TIMEOUT_CALLBACK_MS))
                    .onEvent(TestAppEvents.EVENT_CONSENT_INTRO_LAUNCHED);
        }

        // 2. Confirm that the understander becomes enabled when consenting via System UI dialog
        final CountDownLatch latch = new CountDownLatch(1);
        final Runnable callback =
                () -> {
                    if (mPersonalContextManager
                            .getEnabledUnderstanders()
                            .contains(AGENT_UNDERSTANDER_COMPONENT)) {
                        latch.countDown();
                    }
                };

        mPersonalContextManager.registerUnderstanderCallback(mContext.getMainExecutor(), callback);
        try {
            acceptConsentDialog();
            boolean success = latch.await(TIMEOUT_CALLBACK_SECONDS, TimeUnit.SECONDS);
            assertThat(success).isTrue();
        } finally {
            mPersonalContextManager.unregisterUnderstanderCallback(callback);
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager#requestUnderstanderEnabled",
                "android.app.personalcontext.PersonalContextManager#getEnabledUnderstanders",
            })
    @EnsureHasPermission({
        Manifest.permission.PERSONAL_CONTEXT_WRITE_SETTINGS,
        Manifest.permission.PERSONAL_CONTEXT_READ_SETTINGS,
    })
    @Test
    public void testRequestUnderstanderEnabled_consentIntroCancel_doesNotShowConsentDialog()
            throws Exception {
        final UnderstanderTestServiceClient.EventListener listener =
                spy(new UnderstanderTestServiceClient.EventListener());
        try (UnderstanderTestServiceClient testServiceClient =
                        UnderstanderTestServiceClient.connect(mContext);
                AutoCloseable unused = testServiceClient.registerEventListener(listener)) {
            // Set the registration response code to CANCEL
            testServiceClient.setRegistrationResponseCode(RegistrationResponse.RESPONSE_CANCEL);

            // 1. Launch the dummy activity and wait for it to resume
            final Intent activityIntent =
                    new Intent()
                            .setComponent(EMPTY_ACTIVITY_COMPONENT)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            TestApis.activities().startActivity(activityIntent);
            verify(listener, timeout(TIMEOUT_CALLBACK_MS))
                    .onEvent(TestAppEvents.EVENT_EMPTY_ACTIVITY_RESUMED);

            // 2. Request enabling the agent understander and assert that the consent intro activity
            // is launched on top, and then verify the dummy activity resumes after cancel
            try (PermissionContext unusedPerm =
                    TestApis.permissions()
                            .withPermission(android.Manifest.permission.INTERACT_ACROSS_USERS)) {
                mPersonalContextManager.requestUnderstanderEnabled(
                        AGENT_UNDERSTANDER_COMPONENT,
                        PersonalContextManager.UNDERSTANDER_TYPE_AGENT);
            }
            verify(listener, timeout(TIMEOUT_CALLBACK_MS))
                    .onEvent(TestAppEvents.EVENT_CONSENT_INTRO_LAUNCHED);
            verify(listener, timeout(TIMEOUT_CALLBACK_MS).times(2))
                    .onEvent(TestAppEvents.EVENT_EMPTY_ACTIVITY_RESUMED);
        }

        // 3. Verify that the understander remains disabled
        assertThat(mPersonalContextManager.getEnabledUnderstanders())
                .doesNotContain(AGENT_UNDERSTANDER_COMPONENT);
    }

    private void acceptConsentDialog() throws Exception {
        final int resId =
                Resources.getSystem().getIdentifier("config_systemUi", "string", "android");
        final String systemUiPackage =
                (resId != 0) ? mContext.getString(resId) : SYSTEM_UI_PACKAGE_NAME;

        // Ensure that the consent dialog is displayed by checking for the allow button
        UiObject2 allowButton =
                mUiDevice.wait(
                        Until.findObject(By.res(systemUiPackage, ALLOW_BUTTON_RES_ID)),
                        TIMEOUT_DIALOG_MS);
        assertThat(allowButton).isNotNull();

        allowButton.click();
    }
}
