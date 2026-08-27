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

import android.app.personalcontext.PersonalContextManager;
import android.app.role.OnRoleHoldersChangedListener;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.UserHandle;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.roles.RoleContext;
import com.android.bedstead.permissions.PermissionContext;
import com.android.compatibility.common.util.SettingsStateChangerRule;
import com.android.compatibility.common.util.SystemUtil;

import org.junit.rules.RuleChain;
import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Aggregate test rule that sets up an Understander component for testing:
 *
 * <ol>
 *   <li>Clears the settings state for enabled and previously enabled understander packages.
 *   <li>Enables the component in {@link android.content.pm.PackageManager}.
 *   <li>Allowlists the package in the PCC sandbox.
 *   <li>Sets the component's package as the default assistant role holder (for agent
 *       understanders).
 *   <li>Enables the component for the specified understander type and validates registration using
 *       the enabled understanders callback.
 * </ol>
 *
 * All states are restored in reverse order upon test completion.
 */
public final class EnableUnderstanderRule implements TestRule {
    private static final long CALLBACK_TIMEOUT_MS = 5000;
    private static final String SECURE_SETTINGS_KEY_ENABLED_UNDERSTANDERS =
            "personal_context_enabled_understander_components";
    private static final String SECURE_SETTINGS_KEY_PREVIOUSLY_ENABLED_UNDERSTANDERS =
            "personal_context_previously_enabled_understander_components";

    private final ComponentName mComponentName;
    private final String mPackageName;
    private final int mType;

    public EnableUnderstanderRule(ComponentName componentName) {
        this(componentName, PersonalContextManager.UNDERSTANDER_TYPE_AGENT);
    }

    public EnableUnderstanderRule(ComponentName componentName, int type) {
        mComponentName = Objects.requireNonNull(componentName);
        mPackageName = componentName.getPackageName();
        mType = type;
    }

    private static String typeToString(int type) {
        return switch (type) {
            case PersonalContextManager.UNDERSTANDER_TYPE_AGENT -> "agent";
            case PersonalContextManager.UNDERSTANDER_TYPE_OEM -> "oem";
            default -> throw new IllegalArgumentException("Unknown understander type: " + type);
        };
    }

    @Override
    public Statement apply(Statement base, Description description) {
        final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        final String testRunnerPackageName = context.getPackageName();
        RuleChain chain =
                RuleChain.outerRule(
                                // Reset settings state as this is commonly modified during
                                // development.
                                new SettingsStateChangerRule(
                                        context, SECURE_SETTINGS_KEY_ENABLED_UNDERSTANDERS, null))
                        .around(
                                new SettingsStateChangerRule(
                                        context,
                                        SECURE_SETTINGS_KEY_PREVIOUSLY_ENABLED_UNDERSTANDERS,
                                        null))
                        .around(new EnableComponentRule(mComponentName))
                        .around(new AllowlistPccPackageRule(mPackageName));
        if (!mPackageName.equals(testRunnerPackageName)) {
            chain = chain.around(new AllowlistPccPackageRule(testRunnerPackageName));
        }
        final TestRule outerRules =
                chain.around(new EnablePersonalContextTestRule())
                        .around(
                                new SetPersonalContextModeEnabledDefaultRule(
                                        SetPersonalContextModeEnabledDefaultRule.Mode.ENABLED))
                        .around(new DisablePersonalContextTestModeRule());

        final String typeStr = typeToString(mType);
        final TestRule understanderSetupRule =
                (innerBase, desc) ->
                        new Statement() {
                            @Override
                            public void evaluate() throws Throwable {
                                final Context context =
                                        InstrumentationRegistry.getInstrumentation()
                                                .getTargetContext();
                                final PersonalContextManager pcm =
                                        context.getSystemService(PersonalContextManager.class);

                                final Statement innerExecution =
                                        new Statement() {
                                            @Override
                                            public void evaluate() throws Throwable {
                                                final CountDownLatch enabledLatch =
                                                        new CountDownLatch(1);
                                                final Runnable enabledListener =
                                                        () -> {
                                                            if (pcm.getEnabledUnderstanders()
                                                                    .contains(mComponentName)) {
                                                                enabledLatch.countDown();
                                                            }
                                                        };
                                                pcm.registerUnderstanderCallback(
                                                        context.getMainExecutor(), enabledListener);

                                                try {
                                                    SystemUtil.runShellCommand(
                                                            "cmd personal_context"
                                                                    + " set-enable-understander "
                                                                    + "--user "
                                                                    + context.getUserId()
                                                                    + " "
                                                                    + mComponentName
                                                                            .flattenToString()
                                                                    + " "
                                                                    + typeStr
                                                                    + " true");

                                                    if (!pcm.getEnabledUnderstanders()
                                                            .contains(mComponentName)) {
                                                        assertThat(
                                                                        enabledLatch.await(
                                                                                CALLBACK_TIMEOUT_MS,
                                                                                TimeUnit
                                                                                        .MILLISECONDS))
                                                                .isTrue();
                                                    }

                                                    try {
                                                        innerBase.evaluate();
                                                    } finally {
                                                        SystemUtil.runShellCommand(
                                                                "cmd personal_context"
                                                                        + " set-enable-understander"
                                                                        + " --user "
                                                                        + context.getUserId()
                                                                        + " "
                                                                        + mComponentName
                                                                                .flattenToString()
                                                                        + " "
                                                                        + typeStr
                                                                        + " false");
                                                    }
                                                } finally {
                                                    pcm.unregisterUnderstanderCallback(
                                                            enabledListener);
                                                }
                                            }
                                        };

                                if (mType == PersonalContextManager.UNDERSTANDER_TYPE_AGENT) {
                                    setupAgentRoleAndEvaluate(context, innerExecution);
                                } else {
                                    innerExecution.evaluate();
                                }
                            }
                        };

        return outerRules.apply(understanderSetupRule.apply(base, description), description);
    }

    private void setupAgentRoleAndEvaluate(Context context, Statement innerExecution)
            throws Throwable {
        final RoleManager roleManager = context.getSystemService(RoleManager.class);
        final UserHandle user = context.getUser();
        final CountDownLatch roleChangedLatch = new CountDownLatch(1);
        final OnRoleHoldersChangedListener roleListener =
                (roleName, userHandle) -> {
                    if (RoleManager.ROLE_ASSISTANT.equals(roleName) && userHandle.equals(user)) {
                        roleChangedLatch.countDown();
                    }
                };

        try (PermissionContext ignored =
                TestApis.permissions()
                        .withPermission(
                                android.Manifest.permission.OBSERVE_ROLE_HOLDERS,
                                android.Manifest.permission.MANAGE_ROLE_HOLDERS,
                                android.Manifest.permission.INTERACT_ACROSS_USERS_FULL,
                                android.Manifest.permission.BYPASS_ROLE_QUALIFICATION)) {
            roleManager.addOnRoleHoldersChangedListenerAsUser(
                    context.getMainExecutor(), roleListener, user);
            try (RoleContext unusedRole =
                    TestApis.packages()
                            .find(mPackageName)
                            .setAsRoleHolder(RoleManager.ROLE_ASSISTANT)) {
                if (!roleManager
                        .getRoleHoldersAsUser(RoleManager.ROLE_ASSISTANT, user)
                        .contains(mPackageName)) {
                    assertThat(roleChangedLatch.await(CALLBACK_TIMEOUT_MS, TimeUnit.MILLISECONDS))
                            .isTrue();
                }
                innerExecution.evaluate();
            } finally {
                roleManager.removeOnRoleHoldersChangedListenerAsUser(roleListener, user);
            }
        }
    }
}
