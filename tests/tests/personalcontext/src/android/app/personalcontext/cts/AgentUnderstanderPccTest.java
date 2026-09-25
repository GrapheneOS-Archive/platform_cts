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

package android.app.personalcontext.cts;

import static com.google.common.truth.Truth.assertThat;

import android.Manifest;
import android.app.Person;
import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.hint.CallHint;
import android.app.personalcontext.hint.ContextHint;
import android.app.personalcontext.hint.ContextHintWrapper;
import android.app.role.OnRoleHoldersChangedListener;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.os.Process;
import android.personalcontext.cts.testapp.UnderstanderTestServiceClient;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.service.personalcontext.Flags;
import android.service.personalcontext.cts.AllowlistAgentUnderstanderPackageRule;
import android.service.personalcontext.cts.EnableComponentRule;
import android.service.personalcontext.cts.EnableUnderstanderRule.ExcludeEnableUnderstander;
import android.service.personalcontext.cts.UnderstanderTestUtils;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.PermissionContext;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.compatibility.common.util.ApiTest;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Tests PCC allowlisting enforcement for agent understanders.
 *
 * <p>Build/Install/Run: atest CtsPersonalContextTestCases:AgentUnderstanderPccTest
 */
@RequiresFlagsEnabled({
    Flags.FLAG_ALLOW_UNDERSTANDER_REGISTRATION,
    Flags.FLAG_SURFACE_BASED_WORKFLOWS,
    Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE,
})
@RunWith(BedsteadJUnit4.class)
@EnsureHasPermission(Manifest.permission.PERSONAL_CONTEXT_PUBLISH_HINTS)
public class AgentUnderstanderPccTest extends ContextHintFlowTestBase {
    private static final ComponentName NON_PCC_UNDERSTANDER_COMPONENT =
            new ComponentName(
                    TEST_APP_PACKAGE_NAME,
                    "android.personalcontext.cts.testapp.components.NonPccTestUnderstanderService");

    @Rule
    public final EnableComponentRule mEnableNonPccUnderstanderComponentRule =
            new EnableComponentRule(NON_PCC_UNDERSTANDER_COMPONENT);

    @Rule
    public final EnableComponentRule mEnablePccUnderstanderComponentRule =
            new EnableComponentRule(UNDERSTANDER_COMPONENT);

    @Rule
    public final AllowlistAgentUnderstanderPackageRule mAllowlistAgentRule =
            new AllowlistAgentUnderstanderPackageRule(TEST_APP_PACKAGE_NAME);

    private PersonalContextManager mPersonalContextManager;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        mPersonalContextManager = mContext.getSystemService(PersonalContextManager.class);
    }

    private void publishHint(ContextHint hint) {
        mPersonalContextManager.publishTriggeringHint(List.of(hint));
    }

    private void setAssistantRole(boolean enabled) throws Exception {
        setAssistantRole(enabled, /* awaitUnderstanderChange= */ true);
    }

    private void setAssistantRole(boolean enabled, boolean awaitUnderstanderChange)
            throws Exception {
        try (PermissionContext ignored =
                TestApis.permissions()
                        .withPermission(
                                Manifest.permission.OBSERVE_ROLE_HOLDERS,
                                Manifest.permission.MANAGE_ROLE_HOLDERS,
                                Manifest.permission.INTERACT_ACROSS_USERS_FULL,
                                Manifest.permission.BYPASS_ROLE_QUALIFICATION)) {
            final RoleManager roleManager = mContext.getSystemService(RoleManager.class);
            final CountDownLatch roleLatch = new CountDownLatch(1);
            final OnRoleHoldersChangedListener roleListener =
                    (roleName, user) -> {
                        if (RoleManager.ROLE_ASSISTANT.equals(roleName)) {
                            roleLatch.countDown();
                        }
                    };
            roleManager.addOnRoleHoldersChangedListenerAsUser(
                    mContext.getMainExecutor(), roleListener, Process.myUserHandle());

            final CountDownLatch understanderLatch = new CountDownLatch(1);
            final Runnable understanderCallback =
                    () -> {
                        final List<ComponentName> enabledUnderstanders =
                                mPersonalContextManager.getEnabledUnderstanders();
                        if (enabledUnderstanders.contains(UNDERSTANDER_COMPONENT) == enabled) {
                            understanderLatch.countDown();
                        }
                    };
            if (awaitUnderstanderChange) {
                mPersonalContextManager.registerUnderstanderCallback(
                        mContext.getMainExecutor(), understanderCallback);
            }

            try {
                if (enabled) {
                    TestApis.packages()
                            .find(TEST_APP_PACKAGE_NAME)
                            .setAsRoleHolder(RoleManager.ROLE_ASSISTANT);
                } else {
                    TestApis.packages()
                            .find(TEST_APP_PACKAGE_NAME)
                            .removeAsRoleHolder(RoleManager.ROLE_ASSISTANT);
                }
                assertThat(roleLatch.await(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
                if (awaitUnderstanderChange) {
                    assertThat(understanderLatch.await(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                            .isTrue();
                }
            } finally {
                if (awaitUnderstanderChange) {
                    mPersonalContextManager.unregisterUnderstanderCallback(understanderCallback);
                }
                roleManager.removeOnRoleHoldersChangedListenerAsUser(
                        roleListener, Process.myUserHandle());
            }
        }
    }

    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager#publishTriggeringHint",
                "android.app.personalcontext.hint.CallHint#CallHint",
                "android.app.personalcontext.hint.CallHint#getModality",
                "android.app.personalcontext.hint.CallHint#getParticipants",
            })
    @Test
    public void testPccAllowlistEnforcement_hintOnlyDeliveredWhenAllowedInPcc() throws Exception {
        final BlockingQueue<ContextHint> receivedHints = new LinkedBlockingQueue<>();

        try (AutoCloseable unused =
                mTestServiceClient.registerEventListener(
                        new UnderstanderTestServiceClient.EventListener() {
                            @Override
                            public void onUnderstand(
                                    List<ContextHintWrapper> hints, int destinations) {
                                for (ContextHintWrapper wrapper : hints) {
                                    receivedHints.offer(wrapper.getContextHint());
                                }
                            }
                        })) {
            // 1. Remove understander package from Assistant role.
            // Holding the Assistant role automatically grants PCC sandbox access in
            // PccSandboxManagerService, so the role must be revoked to ensure PCC access
            // is completely removed.
            setAssistantRole(false);

            // 2. Send first hint while not allowlisted
            final Person firstPerson = new Person.Builder().setName("Alice").build();
            final CallHint firstHint = new CallHint(CallHint.MODALITY_AUDIO, Set.of(firstPerson));
            publishHint(firstHint);

            // 3. Add understander package back to Assistant role
            setAssistantRole(true);

            // 4. Send second hint
            final Person secondPerson = new Person.Builder().setName("Bob").build();
            final CallHint secondHint = new CallHint(CallHint.MODALITY_AUDIO, Set.of(secondPerson));
            publishHint(secondHint);

            // 5. Ensure the second hint is received and the first one was never received
            final ContextHint receivedHint =
                    receivedHints.poll(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(receivedHint).isEqualTo(secondHint);
            assertThat(receivedHints).isEmpty();
        }
    }

    @ExcludeEnableUnderstander
    @ApiTest(
            apis = {
                "android.app.personalcontext.PersonalContextManager#getEnabledUnderstanders",
                "android.app.personalcontext.PersonalContextManager#registerUnderstanderCallback",
                "android.app.personalcontext.PersonalContextManager#unregisterUnderstanderCallback",
            })
    @Test
    public void testUnderstanderRegistration_requiresPccSandboxManifestFlag() throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final Runnable callback =
                () -> {
                    final List<ComponentName> enabled =
                            mPersonalContextManager.getEnabledUnderstanders();
                    if (enabled.contains(UNDERSTANDER_COMPONENT)
                            && !enabled.contains(NON_PCC_UNDERSTANDER_COMPONENT)) {
                        latch.countDown();
                    }
                };

        mPersonalContextManager.registerUnderstanderCallback(mContext.getMainExecutor(), callback);
        try {
            setAssistantRole(true, /* awaitUnderstanderChange= */ false);

            // 1. Attempt to enable the non-PCC understander (lacks
            // android:privateComputeCore="true")
            UnderstanderTestUtils.setUnderstanderEnabled(
                    mContext.getUserId(), NON_PCC_UNDERSTANDER_COMPONENT, true);

            // 2. Enable the PCC-enabled understander (has android:privateComputeCore="true")
            UnderstanderTestUtils.setUnderstanderEnabled(
                    mContext.getUserId(), UNDERSTANDER_COMPONENT, true);

            // 3. Await callback triggering when UNDERSTANDER_COMPONENT becomes enabled
            assertThat(latch.await(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        } finally {
            mPersonalContextManager.unregisterUnderstanderCallback(callback);
            UnderstanderTestUtils.setUnderstanderEnabled(
                    mContext.getUserId(), NON_PCC_UNDERSTANDER_COMPONENT, false);
            UnderstanderTestUtils.setUnderstanderEnabled(
                    mContext.getUserId(), UNDERSTANDER_COMPONENT, false);
            setAssistantRole(false, /* awaitUnderstanderChange= */ false);
        }
    }
}
