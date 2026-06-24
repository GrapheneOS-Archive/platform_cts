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

package com.android.cts.pcc.egresstests;

import static android.app.privatecompute.PccEgressException.STATUS_FAILURE_CALLER_NOT_PCC;
import static android.app.privatecompute.PccEgressException.STATUS_FAILURE_INDICATOR_UNAVAILABLE;
import static android.app.privatecompute.PccEgressException.STATUS_FAILURE_INVALID_REQUEST;
import static android.app.privatecompute.PccEgressException.STATUS_FAILURE_MISSING_CONSENT;
import static android.app.privatecompute.PccEgressException.STATUS_FAILURE_NO_RESPONSE_FROM_PROXY;
import static android.app.privatecompute.PccEgressException.STATUS_FAILURE_REQUEST_TOO_LARGE;
import static android.app.privatecompute.PccEgressException.STATUS_FAILURE_UNABLE_TO_DELIVER_REQUEST;
import static android.app.privatecompute.PccEgressException.STATUS_FAILURE_UNKNOWN;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.privatecompute.AssistantQueryRequest;
import android.app.privatecompute.AssistantQueryResponse;
import android.app.privatecompute.EgressReceiverService;
import android.app.privatecompute.PccEgressException;
import android.app.privatecompute.PccSandboxManager;
import android.app.privatecompute.flags.Flags;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.IBinder;
import android.os.OutcomeReceiver;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;
import com.android.cts.pcc.egresstests.app.IEgressTriggerCallback;
import com.android.cts.pcc.egresstests.app.IEgressTriggerService;
import com.android.cts.pcc.egresstests.shared.EgressTestConstants;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Setup-restricted integration and stubs coverage tests validating base features for AOSP PCC
 * Gateway.
 */
@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_ASSISTANT_EGRESS)
public class PccEgressTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String HELPER_APP_PACKAGE = "com.android.cts.pcc.egresstests.app";
    private static final ComponentName PROXY_SERVICE_COMPONENT =
            new ComponentName(HELPER_APP_PACKAGE, HELPER_APP_PACKAGE + ".EgressTestService");

    private Context mContext;
    private String mOriginalAssistant = "";

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        int userId = mContext.getUserId();
        mOriginalAssistant =
                SystemUtil.runShellCommand(
                                "cmd role get-role-holders --user "
                                        + userId
                                        + " android.app.role.ASSISTANT")
                        .trim();

        // Dynamically whitelist helper app package and trust instrumented clients for testing
        String addAllowedPackageResult =
                SystemUtil.runShellCommand(
                        "cmd pcc_sandbox add-allowed-package " + HELPER_APP_PACKAGE);
        String enableTrustResult =
                SystemUtil.runShellCommand("cmd pcc_sandbox enable-trust-instrumented-clients");
        assertEquals(
                "Added " + HELPER_APP_PACKAGE + " to allowed packages",
                addAllowedPackageResult.trim());
        assertEquals("Enabled trusting instrumented clients", enableTrustResult.trim());
    }

    @After
    public void tearDown() throws Exception {
        try {
            // Clean up whitelists
            SystemUtil.runShellCommand(
                    "cmd pcc_sandbox remove-allowed-package " + HELPER_APP_PACKAGE);
            SystemUtil.runShellCommand("cmd pcc_sandbox disable-trust-instrumented-clients");
        } finally {
            // Restore assistant role holder
            removeAssistantRoleHolder(HELPER_APP_PACKAGE);
            if (mOriginalAssistant != null && !mOriginalAssistant.isEmpty()) {
                setAssistantRoleHolder(mOriginalAssistant);
            }
        }
    }

    private IEgressTriggerService bindToHelperService(ServiceConnection[] connectionOut)
            throws Exception {
        final Intent intent = new Intent();
        intent.setComponent(
                new ComponentName(
                        HELPER_APP_PACKAGE, HELPER_APP_PACKAGE + ".EgressTriggerService"));
        final CountDownLatch bindLatch = new CountDownLatch(1);
        final AtomicReference<IEgressTriggerService> triggerService = new AtomicReference<>(null);
        final ServiceConnection connection =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {
                        triggerService.set(IEgressTriggerService.Stub.asInterface(service));
                        bindLatch.countDown();
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {}
                };
        connectionOut[0] = connection;
        final boolean bound = mContext.bindService(intent, connection, Context.BIND_AUTO_CREATE);
        assertTrue("Should bind to helper EgressTriggerService successfully", bound);
        assertTrue(
                "Bind latch should complete within 5 seconds",
                bindLatch.await(5 * getHwTimeoutMultiplier(), TimeUnit.SECONDS));
        return triggerService.get();
    }

    @Test
    public void testUnderstanderServerProxyServiceIsDeclared() {
        final Intent intent = new Intent(EgressReceiverService.SERVICE_INTERFACE);
        intent.setComponent(PROXY_SERVICE_COMPONENT);

        final ResolveInfo resolveInfo =
                mContext.getPackageManager()
                        .resolveService(intent, PackageManager.MATCH_DEFAULT_ONLY);
        assertNotNull(
                "PccEgressProxy service component should be declared in manifest", resolveInfo);
        assertEquals(
                "android.permission.BIND_PCC_EGRESS_PROXY", resolveInfo.serviceInfo.permission);
    }

    @Test
    public void testUnderstanderServerProxyServiceBindWithoutPermissionFails() {
        final Intent intent = new Intent(EgressReceiverService.SERVICE_INTERFACE);
        intent.setComponent(PROXY_SERVICE_COMPONENT);

        final ServiceConnection connection =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {}

                    @Override
                    public void onServiceDisconnected(ComponentName name) {}
                };

        assertThrows(
                SecurityException.class,
                () -> mContext.bindService(intent, connection, Context.BIND_AUTO_CREATE));
    }

    @Test
    public void testEgressRequestQueryGetters() {
        final String expectedQueryId = "query_test_456";
        final String expectedQueryString = "select * from context";
        final String expectedSessionId = "session_test_123";

        final AssistantQueryRequest.Query query =
                new AssistantQueryRequest.Query.Builder(expectedQueryString, expectedSessionId)
                        .setQueryId(expectedQueryId)
                        .build();
        assertEquals(expectedQueryId, query.getQueryId());
        assertEquals(expectedQueryString, query.getQueryString());
        assertEquals(expectedSessionId, query.getSessionId());
    }

    @Test
    public void testQueryAssistantRequestGetters() {
        final AssistantQueryRequest.Query query =
                new AssistantQueryRequest.Query.Builder("qstr", "sid").setQueryId("qid").build();

        final AssistantQueryRequest request = new AssistantQueryRequest.Builder(query).build();
        assertEquals(query, request.getQuery());
    }

    @Test
    public void testAssistantQueryResponseGetters() {
        final String expectedQueryId = "qid_123";
        final String expectedResponsePayload = "test_response_payload";

        final AssistantQueryResponse response =
                new AssistantQueryResponse.Builder()
                        .setQueryId(expectedQueryId)
                        .setQueryResponse(expectedResponsePayload)
                        .build();
        assertEquals(expectedQueryId, response.getQueryId());
        assertEquals(expectedResponsePayload, response.getQueryResponse());
    }

    @Test
    public void testAssistantQueryResponseGetters_optionalQueryId() {
        final String expectedResponsePayload = "test_response_payload";

        final AssistantQueryResponse response =
                new AssistantQueryResponse.Builder()
                        .setQueryResponse(expectedResponsePayload)
                        .build();
        assertEquals(null, response.getQueryId());
        assertEquals(expectedResponsePayload, response.getQueryResponse());
    }

    @Test
    public void testPccEgressExceptionGetters() {
        final int[] codes =
                new int[] {
                    STATUS_FAILURE_MISSING_CONSENT,
                    STATUS_FAILURE_CALLER_NOT_PCC,
                    STATUS_FAILURE_REQUEST_TOO_LARGE,
                    STATUS_FAILURE_UNABLE_TO_DELIVER_REQUEST,
                    STATUS_FAILURE_INDICATOR_UNAVAILABLE,
                    STATUS_FAILURE_NO_RESPONSE_FROM_PROXY,
                    STATUS_FAILURE_INVALID_REQUEST,
                    STATUS_FAILURE_UNKNOWN
                };

        for (int code : codes) {
            final PccEgressException exception = new PccEgressException(code, "error message");
            assertEquals(code, exception.getStatusCode());
            assertEquals("error message", exception.getMessage());
        }
    }

    @Test
    public void testEgressFailsWhenCallerNotPcc() throws Exception {
        final PccSandboxManager manager = mContext.getSystemService(PccSandboxManager.class);
        assertNotNull(manager);

        final AssistantQueryRequest.Query query =
                new AssistantQueryRequest.Query.Builder("qstr", "sid").setQueryId("qid").build();
        final AssistantQueryRequest request = new AssistantQueryRequest.Builder(query).build();

        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<Throwable> errorPayload = new AtomicReference<>(null);

        manager.egressData(
                request,
                mContext.getMainExecutor(),
                new OutcomeReceiver<AssistantQueryResponse, PccEgressException>() {
                    @Override
                    public void onResult(AssistantQueryResponse result) {
                        latch.countDown();
                    }

                    @Override
                    public void onError(PccEgressException error) {
                        errorPayload.set(error);
                        latch.countDown();
                    }
                });

        latch.await(5, TimeUnit.SECONDS);
        assertNotNull(
                "Direct egressData call from unprivileged package should throw a SecurityException"
                        + " wrapped inside OutcomeReceiver error",
                errorPayload.get());
        assertTrue(errorPayload.get() instanceof PccEgressException);
        assertEquals(
                STATUS_FAILURE_CALLER_NOT_PCC,
                ((PccEgressException) errorPayload.get()).getStatusCode());
    }

    @Test
    public void testEgressEndToEndFlow() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        final ServiceConnection[] connection = new ServiceConnection[1];
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_E2E_111";
            final String queryString = "who was the first president of USA";
            final String sessionId = "session_E2E_" + System.currentTimeMillis();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerService.triggerAssistantEgressFlow(
                    queryId,
                    queryString,
                    sessionId,
                    new IEgressTriggerCallback.Stub() {
                        @Override
                        public void onResult(AssistantQueryResponse result) {
                            responseRef.set(result);
                            latch.countDown();
                        }

                        @Override
                        public void onError(PccEgressException error) {
                            errorRef.set(error);
                            latch.countDown();
                        }
                    });

            assertTrue("Egress flow timed out", latch.await(10, TimeUnit.SECONDS));
            assertNull("Egress failed with error: " + errorRef.get(), errorRef.get());
            assertNotNull("Response must not be null", responseRef.get());
            assertEquals(
                    "mock_response_for_test_query_E2E_111", responseRef.get().getQueryResponse());
        } finally {
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    public void testEgressFailsWhenQuerySizeExceedsLimit() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        final ServiceConnection[] connection = new ServiceConnection[1];
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryString = "A".repeat(11 * 1024);

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerService.triggerAssistantEgressFlow(
                    "size_limit_query",
                    queryString,
                    "size_session",
                    new IEgressTriggerCallback.Stub() {
                        @Override
                        public void onResult(AssistantQueryResponse result) {
                            responseRef.set(result);
                            latch.countDown();
                        }

                        @Override
                        public void onError(PccEgressException error) {
                            errorRef.set(error);
                            latch.countDown();
                        }
                    });

            assertTrue("Egress flow timed out", latch.await(10, TimeUnit.SECONDS));
            assertEquals(STATUS_FAILURE_REQUEST_TOO_LARGE, errorRef.get().getStatusCode());
        } finally {
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    public void testEgressFailsWhenCallerNotAssistant() throws Exception {
        // Do NOT set helper app as assistant role holder
        final ServiceConnection[] connection = new ServiceConnection[1];
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerService.triggerAssistantEgressFlow(
                    "non_assistant_query",
                    "some query",
                    "non_assist_session",
                    new IEgressTriggerCallback.Stub() {
                        @Override
                        public void onResult(AssistantQueryResponse result) {
                            responseRef.set(result);
                            latch.countDown();
                        }

                        @Override
                        public void onError(PccEgressException error) {
                            errorRef.set(error);
                            latch.countDown();
                        }
                    });

            assertTrue("Egress flow timed out", latch.await(10, TimeUnit.SECONDS));
            int expectedError =
                    mOriginalAssistant.isEmpty()
                            ? STATUS_FAILURE_UNABLE_TO_DELIVER_REQUEST
                            : STATUS_FAILURE_INVALID_REQUEST;
            assertEquals(expectedError, errorRef.get().getStatusCode());
        } finally {
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    public void testEgressFailsWhenSessionIdIsReused() throws Exception {
        // Set helper app as assistant role holder
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        final ServiceConnection[] connection = new ServiceConnection[1];
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);

            final String sessionId = "shared_session_" + System.currentTimeMillis();

            // First Query - succeeds cleanly
            final CountDownLatch latch1 = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef1 =
                    new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef1 = new AtomicReference<>(null);

            triggerService.triggerAssistantEgressFlow(
                    "query_1",
                    "some query data",
                    sessionId,
                    new IEgressTriggerCallback.Stub() {
                        @Override
                        public void onResult(AssistantQueryResponse result) {
                            responseRef1.set(result);
                            latch1.countDown();
                        }

                        @Override
                        public void onError(PccEgressException error) {
                            errorRef1.set(error);
                            latch1.countDown();
                        }
                    });

            assertTrue("First Egress flow timed out", latch1.await(10, TimeUnit.SECONDS));
            assertNull("First Egress must succeed but failed", errorRef1.get());
            assertNotNull("First Egress result was null", responseRef1.get());

            // Second Query using the EXACT same session ID - fails immediately
            final CountDownLatch latch2 = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef2 =
                    new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef2 = new AtomicReference<>(null);

            triggerService.triggerAssistantEgressFlow(
                    "query_2",
                    "different query data",
                    sessionId,
                    new IEgressTriggerCallback.Stub() {
                        @Override
                        public void onResult(AssistantQueryResponse result) {
                            responseRef2.set(result);
                            latch2.countDown();
                        }

                        @Override
                        public void onError(PccEgressException error) {
                            errorRef2.set(error);
                            latch2.countDown();
                        }
                    });

            assertTrue("Second Egress flow timed out", latch2.await(10, TimeUnit.SECONDS));
            assertNull("Second Egress must fail but succeeded", responseRef2.get());
            assertNotNull("Second Egress error was null", errorRef2.get());
            assertEquals(STATUS_FAILURE_INVALID_REQUEST, errorRef2.get().getStatusCode());
        } finally {
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    public void testEgressWatchdogTimeout() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        final ServiceConnection[] connection = new ServiceConnection[1];
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_watchdog";
            final String queryString = EgressTestConstants.DELAY_QUERY_STRING;
            final String sessionId = "session_watchdog_" + System.currentTimeMillis();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerService.triggerAssistantEgressFlow(
                    queryId,
                    queryString,
                    sessionId,
                    new IEgressTriggerCallback.Stub() {
                        @Override
                        public void onResult(AssistantQueryResponse result) {
                            responseRef.set(result);
                            latch.countDown();
                        }

                        @Override
                        public void onError(PccEgressException error) {
                            errorRef.set(error);
                            latch.countDown();
                        }
                    });

            // Wait up to 15 seconds scaled, but we expect it to fail at ~10 seconds
            assertTrue(
                    "Egress flow timed out",
                    latch.await(15 * getHwTimeoutMultiplier(), TimeUnit.SECONDS));

            assertNull("Egress succeeded unexpectedly with response", responseRef.get());
            assertNotNull("Egress must fail due to watchdog timeout", errorRef.get());

            // Verify it failed with the correct watchdog timeout status code
            assertEquals(STATUS_FAILURE_NO_RESPONSE_FROM_PROXY, errorRef.get().getStatusCode());
        } finally {
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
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
