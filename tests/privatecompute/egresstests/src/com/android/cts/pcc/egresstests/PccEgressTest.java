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

import static android.app.privatecompute.PccEgressException.ERROR_NO_RESPONSE_FROM_EGRESS_SERVICE;
import static android.app.privatecompute.PccEgressException.ERROR_UNABLE_TO_DELIVER_REQUEST;
import static android.app.privatecompute.PccEgressException.ERROR_UNKNOWN;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import android.os.RemoteException;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.personalcontext.PersonalContextManager;

import androidx.annotation.Nullable;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;
import com.android.cts.pcc.egresstests.app.IEgressTriggerCallback;
import com.android.cts.pcc.egresstests.app.IEgressTriggerService;
import com.android.cts.pcc.egresstests.shared.EgressTestConstants;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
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
    private static final ComponentName EGRESS_SERVICE_COMPONENT =
            new ComponentName(HELPER_APP_PACKAGE, HELPER_APP_PACKAGE + ".EgressTestService");
    private static final long TEMPORARY_SERVICE_DURATION_BASE_MS = 120000L;
    private static final String INTELLIGENCE_SERVICE_NAME =
            HELPER_APP_PACKAGE + "/com.android.cts.pcc.egresstests.app.TestPccIntelligenceService";
    private static final String INFERENCE_SERVICE_NAME =
            HELPER_APP_PACKAGE + "/com.android.cts.pcc.egresstests.app.TestPccInferenceService";
    private static final ComponentName MOCK_UNDERSTANDER_COMPONENT =
            new ComponentName(
                    HELPER_APP_PACKAGE, HELPER_APP_PACKAGE + ".EgressTriggerService$Understander");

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
                SystemUtil.runShellCommand(
                        "cmd pcc_sandbox enable-trust-instrumented-clients "
                                + HELPER_APP_PACKAGE);
        assertTrue(
                "Output does not contain expected enable-trust message: " + enableTrustResult,
                enableTrustResult.contains("Enabled trusting instrumented client"));
        assertEquals(
                "Added " + HELPER_APP_PACKAGE + " to allowed packages",
                addAllowedPackageResult.trim());

        SystemUtil.runShellCommand(
                "settings put secure personal_context_enabled_understander_components "
                        + MOCK_UNDERSTANDER_COMPONENT.flattenToString());
        SystemUtil.runShellCommand(
                "settings put secure --user " + userId + " personal_context_enabled 1");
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
    }

    @After
    public void tearDown() throws Exception {
        try {
            int userId = mContext.getUserId();
            SystemUtil.runShellCommand(
                    "settings delete secure --user " + userId + " personal_context_enabled");
            SystemUtil.runShellCommand("cmd on_device_intelligence set-temporary-services");
            // Clean up whitelists
            SystemUtil.runShellCommand(
                    "cmd pcc_sandbox remove-allowed-package " + HELPER_APP_PACKAGE);
            SystemUtil.runShellCommand(
                    "cmd pcc_sandbox disable-trust-instrumented-clients " + HELPER_APP_PACKAGE);
            SystemUtil.runShellCommand("cmd pcc_sandbox clear-egress-rate-limits");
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
                bindLatch.await(5L * getHwTimeoutMultiplier(), TimeUnit.SECONDS));
        return triggerService.get();
    }

    @Test
    public void testAssistantEgressServiceIsDeclared() {
        final Intent intent = new Intent(EgressReceiverService.SERVICE_INTERFACE);
        intent.setComponent(EGRESS_SERVICE_COMPONENT);

        final ResolveInfo resolveInfo =
                mContext.getPackageManager()
                        .resolveService(intent, PackageManager.MATCH_DEFAULT_ONLY);
        assertNotNull(
                "EgressReceiverService component should be declared in manifest", resolveInfo);
        assertEquals(
                "android.permission.BIND_PCC_EGRESS_SERVICE", resolveInfo.serviceInfo.permission);
    }

    @Test
    public void testAssistantEgressServiceBindWithoutPermissionFails() {
        final Intent intent = new Intent(EgressReceiverService.SERVICE_INTERFACE);
        intent.setComponent(EGRESS_SERVICE_COMPONENT);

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
        final byte[] expectedMetadata = new byte[] {0x05, 0x06};

        final AssistantQueryResponse response =
                new AssistantQueryResponse.Builder()
                        .setQueryId(expectedQueryId)
                        .setQueryResponse(expectedResponsePayload)
                        .setMetadata(expectedMetadata)
                        .build();
        assertEquals(expectedQueryId, response.getQueryId());
        assertEquals(expectedResponsePayload, response.getQueryResponse());
        assertArrayEquals(expectedMetadata, response.getMetadata());
    }

    @Test
    public void testAssistantQueryResponseGetters_optionalQueryId() {
        final String expectedResponsePayload = "test_response_payload";

        final AssistantQueryResponse response =
                new AssistantQueryResponse.Builder()
                        .setQueryResponse(expectedResponsePayload)
                        .build();
        assertNull(response.getQueryId());
        assertEquals(expectedResponsePayload, response.getQueryResponse());
        assertNull(response.getMetadata());
    }

    @Test
    public void testPccEgressExceptionGetters() {
        final int[] codes =
                new int[] {
                    ERROR_UNABLE_TO_DELIVER_REQUEST,
                    ERROR_NO_RESPONSE_FROM_EGRESS_SERVICE,
                    ERROR_UNKNOWN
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

        assertThrows(
                SecurityException.class,
                () ->
                        manager.egressData(
                                request,
                                mContext.getMainExecutor(),
                                new OutcomeReceiver<AssistantQueryResponse, PccEgressException>() {
                                    @Override
                                    public void onResult(AssistantQueryResponse result) {}

                                    @Override
                                    public void onError(PccEgressException error) {}
                                }));
    }

    @Test
    public void testEgressThrowsNpeOnNullRequest() {
        final PccSandboxManager manager = mContext.getSystemService(PccSandboxManager.class);
        assertNotNull(manager);

        assertThrows(
                NullPointerException.class,
                () ->
                        manager.egressData(
                                null,
                                mContext.getMainExecutor(),
                                new OutcomeReceiver<AssistantQueryResponse, PccEgressException>() {
                                    @Override
                                    public void onResult(AssistantQueryResponse result) {}

                                    @Override
                                    public void onError(PccEgressException error) {}
                                }));
    }

    @Test
    public void testEgressThrowsNpeOnNullExecutor() {
        final PccSandboxManager manager = mContext.getSystemService(PccSandboxManager.class);
        assertNotNull(manager);

        final AssistantQueryRequest.Query query =
                new AssistantQueryRequest.Query.Builder("qstr", "sid").setQueryId("qid").build();
        final AssistantQueryRequest request = new AssistantQueryRequest.Builder(query).build();

        assertThrows(
                NullPointerException.class,
                () ->
                        manager.egressData(
                                request,
                                null,
                                new OutcomeReceiver<AssistantQueryResponse, PccEgressException>() {
                                    @Override
                                    public void onResult(AssistantQueryResponse result) {}

                                    @Override
                                    public void onError(PccEgressException error) {}
                                }));
    }

    @Test
    public void testEgressThrowsNpeOnNullCallback() {
        final PccSandboxManager manager = mContext.getSystemService(PccSandboxManager.class);
        assertNotNull(manager);

        final AssistantQueryRequest.Query query =
                new AssistantQueryRequest.Query.Builder("qstr", "sid").setQueryId("qid").build();
        final AssistantQueryRequest request = new AssistantQueryRequest.Builder(query).build();

        assertThrows(
                NullPointerException.class,
                () -> manager.egressData(request, mContext.getMainExecutor(), null));
    }

    @Test
    public void testEgressEndToEndFlow() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_E2E_111";
            final String queryString = "who was the first president of USA";
            sessionId = setupEgressValidationSession();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, responseRef, errorRef, latch);

            assertTrue("Egress flow timed out", latch.await(10, TimeUnit.SECONDS));
            assertNull("Egress failed with error: " + errorRef.get(), errorRef.get());
            assertNotNull("Response must not be null", responseRef.get());
            assertEquals(
                    "mock_response_for_test_query_E2E_111", responseRef.get().getQueryResponse());
            assertArrayEquals(
                    EgressTestConstants.getTestMetadata(), responseRef.get().getMetadata());

        } finally {
            cleanupEgressValidationSession(sessionId);
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    public void testEgressFailsWhenQuerySizeExceedsLimit() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "size_limit_query";
            final String queryString = "A".repeat(11 * 1024);
            sessionId = setupEgressValidationSession();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, responseRef, errorRef, latch);

            assertTrue("Egress flow timed out", latch.await(10, TimeUnit.SECONDS));
            assertNotNull("Egress error was null", errorRef.get());
            assertEquals(ERROR_UNKNOWN, errorRef.get().getStatusCode());
            assertTrue(
                    "Expected 'IllegalArgumentException' in error message: "
                            + errorRef.get().getMessage(),
                    errorRef.get().getMessage().contains("IllegalArgumentException"));
            assertTrue(
                    "Expected size limit error message but got: " + errorRef.get().getMessage(),
                    errorRef.get().getMessage().contains("size exceeds maximum allowed limit"));
        } finally {
            cleanupEgressValidationSession(sessionId);
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    public void testEgressFailsWhenCallerNotAssistant() throws Exception {
        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "non_assistant_query";
            final String queryString = "some query";
            sessionId = setupEgressValidationSession();
            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, responseRef, errorRef, latch);

            assertTrue("Egress flow timed out", latch.await(10, TimeUnit.SECONDS));
            assertNotNull("Egress error was null", errorRef.get());
            assertEquals(ERROR_UNKNOWN, errorRef.get().getStatusCode());
            assertTrue(
                    "Expected 'IllegalArgumentException' in error message: "
                            + errorRef.get().getMessage(),
                    errorRef.get().getMessage().contains("IllegalArgumentException"));
        } finally {
            cleanupEgressValidationSession(sessionId);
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
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);

            sessionId = setupEgressValidationSession();

            // First Query - succeeds cleanly
            final String qid1 = "query_1";
            final String qstr1 = "some query data";
            final CountDownLatch latch1 = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef1 =
                    new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef1 = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, qid1, qstr1, sessionId, responseRef1, errorRef1, latch1);

            assertTrue("First Egress flow timed out", latch1.await(10, TimeUnit.SECONDS));
            assertNull("First Egress must succeed but failed", errorRef1.get());
            assertNotNull("First Egress result was null", responseRef1.get());

            // Second Query using the EXACT same session ID - fails immediately
            final String qid2 = "query_2";
            final String qstr2 = "different query data";
            final CountDownLatch latch2 = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef2 =
                    new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef2 = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, qid2, qstr2, sessionId, responseRef2, errorRef2, latch2);

            assertTrue("Second Egress flow timed out", latch2.await(10, TimeUnit.SECONDS));
            assertNull("Second Egress must fail but succeeded", responseRef2.get());
            assertNotNull("Second Egress error was null", errorRef2.get());
            assertEquals(ERROR_UNKNOWN, errorRef2.get().getStatusCode());
            assertTrue(
                    "Expected 'IllegalArgumentException' in error message: "
                            + errorRef2.get().getMessage(),
                    errorRef2.get().getMessage().contains("IllegalArgumentException"));
            assertTrue(
                    "Expected session ID reuse error message but got: "
                            + errorRef2.get().getMessage(),
                    errorRef2.get().getMessage().contains("Egress session ID reuse detected"));
        } finally {
            cleanupEgressValidationSession(sessionId);
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    public void testEgressFailsWhenSessionValidationFails() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        final ServiceConnection[] connection = new ServiceConnection[1];
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String qid = "query_invalid_session";
            final String qstr = "some query data";
            final String invalidSid = "invalid_session_" + System.currentTimeMillis();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, qid, qstr, invalidSid, responseRef, errorRef, latch);

            assertTrue("Egress flow timed out", latch.await(10, TimeUnit.SECONDS));
            assertNull("Egress must fail but succeeded", responseRef.get());
            assertNotNull("Egress error was null", errorRef.get());
            assertEquals(ERROR_UNKNOWN, errorRef.get().getStatusCode());
            assertTrue(
                    "Expected 'IllegalArgumentException' in error message: "
                            + errorRef.get().getMessage(),
                    errorRef.get().getMessage().contains("IllegalArgumentException"));
            assertTrue(
                    "Expected session validation failure error message but got: "
                            + errorRef.get().getMessage(),
                    errorRef.get().getMessage().contains("Egress session validation failed"));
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
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_watchdog";
            final String queryString = EgressTestConstants.DELAY_QUERY_STRING;
            sessionId = setupEgressValidationSession();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, responseRef, errorRef, latch);

            // Wait up to 15 seconds scaled, but we expect it to fail at ~10 seconds
            assertTrue(
                    "Egress flow timed out",
                    latch.await(15L * getHwTimeoutMultiplier(), TimeUnit.SECONDS));

            assertNull("Egress succeeded unexpectedly with response", responseRef.get());
            assertNotNull("Egress must fail due to watchdog timeout", errorRef.get());

            // Verify it failed with the correct watchdog timeout status code
            assertEquals(ERROR_NO_RESPONSE_FROM_EGRESS_SERVICE, errorRef.get().getStatusCode());
        } finally {
            cleanupEgressValidationSession(sessionId);
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testAllSensitiveCategoryValues_constructorAndGetter() {
        long[] allCategories =
                new long[] {
                    PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_UNKNOWN,
                    PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_HEALTH,
                    PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_POLITICS,
                    PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_RELIGION,
                    PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_FINANCE,
                    PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_RACE,
                    PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_SEXUAL_ORIENTATION,
                    PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_BIOMETRICS,
                    PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_TRADE_UNIONS
                };

        long combinedBitmask = 0L;
        for (long category : allCategories) {
            combinedBitmask |= category;
            PccEgressException.SensitiveCategoryInfo info =
                    new PccEgressException.SensitiveCategoryInfo(category);
            PccEgressException exception =
                    new PccEgressException(PccEgressException.ERROR_CONTENT_SENSITIVE, info);

            assertEquals(info, exception.getSensitiveCategoryInfo());
            assertEquals(category, exception.getSensitiveCategoryInfo().getApplicableCategories());
            assertTrue(exception.getSensitiveCategoryInfo().isCategoryDetected(category));
        }

        PccEgressException.SensitiveCategoryInfo allInfo =
                new PccEgressException.SensitiveCategoryInfo(combinedBitmask);
        PccEgressException exception =
                new PccEgressException(PccEgressException.ERROR_CONTENT_SENSITIVE, allInfo);
        assertEquals(allInfo, exception.getSensitiveCategoryInfo());
        assertEquals(
                combinedBitmask, exception.getSensitiveCategoryInfo().getApplicableCategories());
        for (long category : allCategories) {
            assertTrue(exception.getSensitiveCategoryInfo().isCategoryDetected(category));
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testNonSensitiveError_returnsNullResponse() {
        PccEgressException exception =
                new PccEgressException(PccEgressException.ERROR_UNABLE_TO_DELIVER_REQUEST);

        assertNull(exception.getSensitiveCategoryInfo());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testEgressData_withInsensitiveQuery_forwardsCleanly() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);
        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_safe_1";
            final String queryString = "what is the weather today in san francisco";
            sessionId = setupEgressValidationSession();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, responseRef, errorRef, latch);

            assertTrue(
                    "Timed out waiting for safe query response",
                    latch.await(15L * getHwTimeoutMultiplier(), TimeUnit.SECONDS));
            assertNull("Query failed unexpectedly: " + errorRef.get(), errorRef.get());
            assertNotNull("Expected successful response for safe query", responseRef.get());
            assertEquals(queryId, responseRef.get().getQueryId());
        } finally {
            cleanupEgressValidationSession(sessionId);
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testEgressData_withSensitiveQuery_rejectsWithContentSensitiveException()
            throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);
        SystemUtil.runShellCommand("cmd pcc_sandbox clear-egress-rate-limits");
        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_sensitive_1";
            final String queryString = "sensitive health and medical records information";

            sessionId = setupEgressValidationSession();
            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, null, errorRef, latch);

            assertTrue(
                    "Timed out waiting for sensitive egress rejection",
                    latch.await(15L * getHwTimeoutMultiplier(), TimeUnit.SECONDS));
            assertNotNull("Expected error from sensitive query screening", errorRef.get());
            assertEquals(
                    PccEgressException.ERROR_CONTENT_SENSITIVE, errorRef.get().getStatusCode());
            PccEgressException.SensitiveCategoryInfo info =
                    errorRef.get().getSensitiveCategoryInfo();
            assertNotNull("Expected SensitiveCategoryInfo on exception", info);
            boolean hasHealth =
                    info.isCategoryDetected(
                            PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_HEALTH);
            assertTrue("Categories bitmask must contain FLAG_CATEGORY_HEALTH", hasHealth);
        } finally {
            cleanupEgressValidationSession(sessionId);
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

    private void triggerEgressFlowSync(
            IEgressTriggerService triggerService,
            String queryId,
            String queryString,
            String sessionId,
            AtomicReference<AssistantQueryResponse> responseRef,
            AtomicReference<PccEgressException> errorRef)
            throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        responseRef.set(null);
        errorRef.set(null);
        triggerAssistantEgressFlow(
                triggerService, queryId, queryString, sessionId, responseRef, errorRef, latch);
        assertTrue(
                "Timed out waiting for egress flow",
                latch.await(5L * getHwTimeoutMultiplier(), TimeUnit.SECONDS));
    }

    @Test
    @LargeTest
    public void testEgressRateLimit_attemptLimitExceeded() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        final int userId = mContext.getUserId();
        // Disable EgressTestService component to ensure requests fail to bind (attempts only, no
        // successes)
        SystemUtil.runWithShellPermissionIdentity(
                () ->
                        mContext.getPackageManager()
                                .setComponentEnabledSetting(
                                        EGRESS_SERVICE_COMPONENT,
                                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                                        0));

        PollingCheck.check(
                "EgressTestService did not get disabled",
                5000L * getHwTimeoutMultiplier(),
                () -> {
                    int state =
                            mContext.getPackageManager()
                                    .getComponentEnabledSetting(EGRESS_SERVICE_COMPONENT);
                    return state != PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            && state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
                });

        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);

            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            int rateLimitHitCount = 0;
            // Send 220 requests (Limit: 200, with a reliability buffer of 20)
            for (int i = 0; i < 220; i++) {
                sessionId = setupEgressValidationSession();
                triggerEgressFlowSync(
                        triggerService,
                        "query_" + i,
                        "some query data",
                        sessionId,
                        responseRef,
                        errorRef);

                endEgressValidationSession(sessionId);
                sessionId = null;

                assertNotNull("Request " + i + " failed to return error", errorRef.get());
                int statusCode = errorRef.get().getStatusCode();
                String errorMessage = errorRef.get().getMessage();
                if (statusCode == ERROR_UNKNOWN
                        && errorMessage != null
                        && errorMessage.contains("IllegalStateException")
                        && errorMessage.contains("Rate limit exceeded")) {
                    rateLimitHitCount++;
                } else {
                    assertEquals(
                            "Request " + i + " failed with unexpected error code: " + statusCode,
                            ERROR_UNABLE_TO_DELIVER_REQUEST,
                            statusCode);
                }
            }

            assertTrue(
                    "Rate limit was not hit. Target limit: 200, hits logged: " + rateLimitHitCount,
                    rateLimitHitCount > 0);
        } finally {
            cleanupEgressValidationSession(sessionId);
            SystemUtil.runWithShellPermissionIdentity(
                    () ->
                            mContext.getPackageManager()
                                    .setComponentEnabledSetting(
                                            EGRESS_SERVICE_COMPONENT,
                                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                                            0));
            PollingCheck.check(
                    "EgressTestService did not get enabled",
                    5000L * getHwTimeoutMultiplier(),
                    () -> {
                        int state =
                                mContext.getPackageManager()
                                        .getComponentEnabledSetting(EGRESS_SERVICE_COMPONENT);
                        return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                                || state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
                    });
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    @LargeTest
    public void testEgressRateLimit_successLimitExceeded() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        final ServiceConnection[] connection = new ServiceConnection[1];
        List<String> sessionIds = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);

            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            int rateLimitHitCount = 0;
            sessionIds = setupMultipleEgressValidationSessions(120);
            assertNotNull("Failed to set up sessions: sessionIds is null", sessionIds);
            assertEquals("Expected 120 session IDs", 120, sessionIds.size());
            // Send 120 requests (Limit: 100, with a reliability buffer of 20)
            for (int i = 0; i < 120; i++) {
                String sessionId = sessionIds.get(i);
                triggerEgressFlowSync(
                        triggerService,
                        "query_" + i,
                        "some query data",
                        sessionId,
                        responseRef,
                        errorRef);

                if (errorRef.get() != null) {
                    int statusCode = errorRef.get().getStatusCode();
                    String errorMessage = errorRef.get().getMessage();
                    if (statusCode == ERROR_UNKNOWN
                            && errorMessage != null
                            && errorMessage.contains("IllegalStateException")
                            && errorMessage.contains("Rate limit exceeded")) {
                        rateLimitHitCount++;
                    } else {
                        assertNull(
                                "Request " + i + " failed with unexpected error: " + errorRef.get(),
                                errorRef.get());
                    }
                } else {
                    assertNotNull("Response " + i + " was null", responseRef.get());
                    assertEquals(
                            "mock_response_for_query_" + i, responseRef.get().getQueryResponse());
                }
            }

            assertTrue(
                    "Rate limit was not hit. Target limit: 100, hits logged: " + rateLimitHitCount,
                    rateLimitHitCount > 0);
        } finally {
            cleanupMultipleEgressValidationSessions(sessionIds);
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(
            android.service.personalcontext.Flags.FLAG_ALLOW_UNDERSTANDER_REGISTRATION)
    public void testEgress_withConsent_succeeds() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        final String sessionId = setupEgressValidationSession();
        final ServiceConnection[] connection = new ServiceConnection[1];
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_consent_success";
            final String queryString = "some query";

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, responseRef, errorRef, latch);

            assertTrue("Egress flow timed out", latch.await(10, TimeUnit.SECONDS));
            assertNull("Egress failed with error: " + errorRef.get(), errorRef.get());
            assertNotNull("Response must not be null", responseRef.get());
            assertEquals("mock_response_for_" + queryId, responseRef.get().getQueryResponse());

        } finally {
            cleanupEgressValidationSession(sessionId);
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(
            android.service.personalcontext.Flags.FLAG_ALLOW_UNDERSTANDER_REGISTRATION)
    public void testEgress_withoutConsent_fails() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);
        SystemUtil.runShellCommand(
                "settings delete secure personal_context_enabled_understander_components");
        PersonalContextManager pcm = mContext.getSystemService(PersonalContextManager.class);
        if (pcm != null) {
            SystemUtil.runWithShellPermissionIdentity(
            () ->
                    pcm.setUnderstanderEnabled(
                            MOCK_UNDERSTANDER_COMPONENT,
                            PersonalContextManager.UNDERSTANDER_TYPE_AGENT,
                            false),
            "android.permission.PERSONAL_CONTEXT_WRITE_SETTINGS");
        }

        final ServiceConnection[] connection = new ServiceConnection[1];
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_consent_failure";
            final String queryString = "some query";
            final String sessionId =
                    "session_consent_failure_"
                            + System.currentTimeMillis()
                            + "_"
                            + System.nanoTime();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, responseRef, errorRef, latch);

            assertTrue("Egress flow timed out", latch.await(10, TimeUnit.SECONDS));
            assertNull("Egress succeeded unexpectedly with response", responseRef.get());
            assertNotNull("Egress must fail due to missing consent", errorRef.get());
            assertEquals(ERROR_UNKNOWN, errorRef.get().getStatusCode());
            assertTrue(
                    "Expected 'SecurityException' in error message: " + errorRef.get().getMessage(),
                    errorRef.get().getMessage().contains("SecurityException"));
            assertTrue(
                    "Expected consent missing error message but got: "
                            + errorRef.get().getMessage(),
                    errorRef.get().getMessage().contains("Egress consent missing"));

        } finally {
            SystemUtil.runShellCommand(
                    "settings put secure personal_context_enabled_understander_components "
                            + MOCK_UNDERSTANDER_COMPONENT.flattenToString());
            if (pcm != null) {
                SystemUtil.runWithShellPermissionIdentity(
                        () -> pcm.setEnabled(true),
                        "android.permission.PERSONAL_CONTEXT_WRITE_SETTINGS");
            }
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_ASSISTANT_EGRESS)
    public void
            testEgressReceiverService_defaultOnQueryReceived_returnsErrorUnableToDeliverRequest()
                    throws Exception {
        EgressReceiverService service = new EgressReceiverService() {};
        AssistantQueryRequest request =
                new AssistantQueryRequest.Builder(
                                new AssistantQueryRequest.Query.Builder("query", "session_123")
                                        .build())
                        .build();
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<PccEgressException> errorRef = new AtomicReference<>();

        service.onQueryReceived(
                request,
                new OutcomeReceiver<AssistantQueryResponse, PccEgressException>() {
                    @Override
                    public void onResult(AssistantQueryResponse result) {
                        org.junit.Assert.fail("Expected onQueryReceived to return error");
                    }

                    @Override
                    public void onError(PccEgressException error) {
                        errorRef.set(error);
                        latch.countDown();
                    }
                });

        assertTrue(latch.await(5, TimeUnit.SECONDS));
        assertNotNull(errorRef.get());
        assertEquals(
                PccEgressException.ERROR_UNABLE_TO_DELIVER_REQUEST, errorRef.get().getStatusCode());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testEgressData_withMultipleSensitiveCategories_rejectsWithCombinedBitmask()
            throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);
        SystemUtil.runShellCommand("cmd pcc_sandbox clear-egress-rate-limits");
        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_multi_cat";
            final String queryString = "sensitive health and financial biometrics data";

            sessionId = setupEgressValidationSession();
            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, null, errorRef, latch);

            assertTrue(latch.await(15L * getHwTimeoutMultiplier(), TimeUnit.SECONDS));
            assertNotNull("Expected error from sensitive screening", errorRef.get());
            assertEquals(
                    PccEgressException.ERROR_CONTENT_SENSITIVE, errorRef.get().getStatusCode());
            PccEgressException.SensitiveCategoryInfo info =
                    errorRef.get().getSensitiveCategoryInfo();
            assertNotNull("Expected SensitiveCategoryInfo", info);
            long[] expectedCategories =
                    new long[] {
                        PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_HEALTH,
                        PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_FINANCE,
                        PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_BIOMETRICS
                    };
            for (long category : expectedCategories) {
                assertTrue(info.isCategoryDetected(category));
            }
        } finally {
            cleanupEgressValidationSession(sessionId);
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testEgressData_withVariousSensitiveCategories_rejectsWithCorrespondingFlag()
            throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);
        SystemUtil.runShellCommand("cmd pcc_sandbox clear-egress-rate-limits");
        final ServiceConnection[] connection = new ServiceConnection[1];
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String[] keywords =
                    new String[] {
                        "politics",
                        "religion",
                        "finance",
                        "race",
                        "sexual_orientation",
                        "biometrics",
                        "trade_unions"
                    };
            final long[] flags =
                    new long[] {
                        PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_POLITICS,
                        PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_RELIGION,
                        PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_FINANCE,
                        PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_RACE,
                        PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_SEXUAL_ORIENTATION,
                        PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_BIOMETRICS,
                        PccEgressException.SensitiveCategoryInfo.FLAG_CATEGORY_TRADE_UNIONS
                    };

            for (int i = 0; i < keywords.length; i++) {
                final String keyword = keywords[i];
                final long expectedFlag = flags[i];
                final String queryId = "test_query_cat_" + keyword;
                final String queryString = "sensitive query containing " + keyword;

                final String sessionId = setupEgressValidationSession();
                try {
                    final CountDownLatch latch = new CountDownLatch(1);
                    final AtomicReference<PccEgressException> errorRef =
                            new AtomicReference<>(null);

                    triggerAssistantEgressFlow(
                            triggerService, queryId, queryString, sessionId, null, errorRef, latch);

                    assertTrue(latch.await(15L * getHwTimeoutMultiplier(), TimeUnit.SECONDS));
                    assertNotNull("Expected error for " + keyword, errorRef.get());
                    assertEquals(
                            PccEgressException.ERROR_CONTENT_SENSITIVE,
                            errorRef.get().getStatusCode());
                    PccEgressException.SensitiveCategoryInfo info =
                            errorRef.get().getSensitiveCategoryInfo();
                    assertNotNull("Expected SensitiveCategoryInfo for " + keyword, info);
                    assertTrue(
                            "Flag expected: " + expectedFlag + " for keyword: " + keyword,
                            info.isCategoryDetected(expectedFlag));
                } finally {
                    cleanupEgressValidationSession(sessionId);
                }
            }
        } finally {
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testEgressData_whenContentProtectionNotSupported_returnsUnableToDeliverError()
            throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);
        long temporaryServiceDurationMs =
                TEMPORARY_SERVICE_DURATION_BASE_MS * getHwTimeoutMultiplier();
        SystemUtil.runShellCommand(
                String.format(
                        "cmd on_device_intelligence set-temporary-services \"\" %s %d",
                        INFERENCE_SERVICE_NAME, temporaryServiceDurationMs));
        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_unsupported";
            final String queryString = "some query";
            sessionId = setupEgressValidationSession();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, responseRef, errorRef, latch);

            assertTrue(latch.await(15L * getHwTimeoutMultiplier(), TimeUnit.SECONDS));
            assertNull(
                    "Egress must forward cleanly when Content Protection is unsupported",
                    errorRef.get());
            assertNotNull(
                    "Response must not be null when Content Protection is unsupported",
                    responseRef.get());
        } finally {
            cleanupEgressValidationSession(sessionId);
            temporaryServiceDurationMs =
                    TEMPORARY_SERVICE_DURATION_BASE_MS * getHwTimeoutMultiplier();
            SystemUtil.runShellCommand(
                    String.format(
                            "cmd on_device_intelligence set-temporary-services %s %s %d",
                            INTELLIGENCE_SERVICE_NAME,
                            INFERENCE_SERVICE_NAME,
                            temporaryServiceDurationMs));
            SystemUtil.runShellCommand("cmd on_device_intelligence refresh-backends");
            SystemUtil.runShellCommand("cmd pcc_sandbox clear-egress-rate-limits");
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(
            android.service.personalcontext.Flags.FLAG_ALLOW_UNDERSTANDER_REGISTRATION)
    public void testEgressData_whenAceSettingsDisabled_skipsModelFetchAndRejectsEgress()
            throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);
        SystemUtil.runShellCommand(
                "settings delete secure personal_context_enabled_understander_components");

        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_ace_disabled";
            final String queryString = "some query data";
            sessionId = setupEgressValidationSession();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>(null);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, responseRef, errorRef, latch);

            assertTrue(latch.await(15L * getHwTimeoutMultiplier(), TimeUnit.SECONDS));
            assertNull("Egress succeeded unexpectedly with response", responseRef.get());
            assertNotNull("Egress must fail when ACE settings are disabled", errorRef.get());
            assertEquals(PccEgressException.ERROR_UNKNOWN, errorRef.get().getStatusCode());
        } finally {
            cleanupEgressValidationSession(sessionId);
            SystemUtil.runShellCommand(
                    "settings put secure personal_context_enabled_understander_components "
                            + MOCK_UNDERSTANDER_COMPONENT.flattenToString());
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testEgressData_whenContentProtectionTimesOut_failsClosed() throws Exception {
        setAssistantRoleHolder(HELPER_APP_PACKAGE);
        SystemUtil.runShellCommand("cmd pcc_sandbox clear-egress-rate-limits");
        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_timeout";
            final String queryString = "trigger timeout in onScanContent";
            sessionId = setupEgressValidationSession();

            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>(null);

            triggerAssistantEgressFlow(
                    triggerService, queryId, queryString, sessionId, null, errorRef, latch);

            assertTrue(latch.await(15L * getHwTimeoutMultiplier(), TimeUnit.SECONDS));
            assertNotNull("Egress must fail closed on Content Protection timeout", errorRef.get());
            assertEquals(
                    PccEgressException.ERROR_UNABLE_TO_DELIVER_REQUEST,
                    errorRef.get().getStatusCode());
        } finally {
            cleanupEgressValidationSession(sessionId);
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    private void triggerAssistantEgressFlow(
            IEgressTriggerService triggerService,
            String queryId,
            String queryString,
            String sessionId,
            AtomicReference<AssistantQueryResponse> responseRef,
            AtomicReference<PccEgressException> errorRef,
            CountDownLatch latch)
            throws RemoteException {
        triggerService.triggerAssistantEgressFlow(
                queryId,
                queryString,
                sessionId,
                new IEgressTriggerCallback.Stub() {
                    @Override
                    public void onResult(AssistantQueryResponse result) {
                        if (responseRef != null) {
                            responseRef.set(result);
                        }
                        latch.countDown();
                    }

                    @Override
                    public void onError(PccEgressException error) {
                        if (errorRef != null) {
                            errorRef.set(error);
                        }
                        latch.countDown();
                    }
                });
    }

    @Test
    public void testEgressReminderNotificationIsRendered() throws Exception {
        Assume.assumeNotNull(
                "PersonalContextManager is required for reminder tests",
                mContext.getSystemService(PersonalContextManager.class));
        int userId = mContext.getUserId();
        SystemUtil.runShellCommand(
                "cmd pcc_sandbox trigger-egress-reminder \""
                        + EgressTestConstants.FEATURE_PROACTIVE_ASSISTANCE
                        + "\" "
                        + userId);

        assertEgressReminderNotificationRendered();
    }

    @Test
    public void testEgressReminder_updatesDatabaseAndEvaluates() throws Exception {
        Assume.assumeNotNull(
                "PersonalContextManager is required for reminder tests",
                mContext.getSystemService(PersonalContextManager.class));
        int userId = mContext.getUserId();
        setAssistantRoleHolder(HELPER_APP_PACKAGE);

        SystemUtil.runShellCommand("cmd pcc_sandbox clear-egress-reminder-state " + userId);
        assertNull("Reminder state should be null after clear", getEgressReminderState(userId));

        triggerAssistantEgress();

        PollingCheck.waitFor(
                10000L * getHwTimeoutMultiplier(), () -> getEgressReminderState(userId) != null);

        EgressTestReminderState state = getEgressReminderState(userId);
        assertNotNull("Reminder state should not be null after egress", state);
        assertEquals(userId, state.mUserId);
        assertTrue(state.mEnabled);
        assertFalse(state.mPending);
        long nowDiff = System.currentTimeMillis() - state.mLastEgress;
        assertTrue(
                "Egress timestamp should be recent. Diff: " + nowDiff + " ms",
                Math.abs(nowDiff) < 30000);

        simulateExpiredReminderAndEvaluate(userId);
        waitUntilReminderPending(userId);

        SystemUtil.runShellCommand(
                "am broadcast -a android.intent.action.USER_PRESENT -f 0x10000000 --user "
                        + userId);

        assertEgressReminderNotificationRendered();
    }

    private void triggerAssistantEgress() throws Exception {
        final ServiceConnection[] connection = new ServiceConnection[1];
        String sessionId = null;
        try {
            final IEgressTriggerService triggerService = bindToHelperService(connection);
            final String queryId = "test_query_CTS_db_1";
            final String queryString = "what is the time";
            sessionId = setupEgressValidationSession();

            final AtomicReference<AssistantQueryResponse> responseRef = new AtomicReference<>();
            final AtomicReference<PccEgressException> errorRef = new AtomicReference<>();
            triggerEgressFlowSync(
                    triggerService, queryId, queryString, sessionId, responseRef, errorRef);
            assertNotNull("Egress flow response should not be null", responseRef.get());
            assertNull("Egress flow should not encounter error", errorRef.get());
        } finally {
            cleanupEgressValidationSession(sessionId);
            if (connection[0] != null) {
                mContext.unbindService(connection[0]);
            }
        }
    }

    private void simulateExpiredReminderAndEvaluate(int userId) {
        long now = System.currentTimeMillis();
        long sixMonthsAgo = now - TimeUnit.DAYS.toMillis(185);
        String forgeCmd =
                "cmd pcc_sandbox set-egress-reminder-timestamps \""
                        + EgressTestConstants.FEATURE_PROACTIVE_ASSISTANCE
                        + "\" "
                        + sixMonthsAgo
                        + " "
                        + now
                        + " "
                        + userId;
        SystemUtil.runShellCommand(forgeCmd);
        SystemUtil.runShellCommand("cmd pcc_sandbox run-reminder-evaluation");
    }

    private void waitUntilReminderPending(int userId) {
        PollingCheck.waitFor(
                10000L * getHwTimeoutMultiplier(),
                () -> {
                    EgressTestReminderState s = getEgressReminderState(userId);
                    return s != null && s.mUserId == userId && s.mPending;
                });
    }

    @Nullable
    private EgressTestReminderState getEgressReminderState(int userId) {
        String stateOutput =
                SystemUtil.runShellCommand(
                                "cmd pcc_sandbox get-egress-reminder-state \""
                                        + EgressTestConstants.FEATURE_PROACTIVE_ASSISTANCE
                                        + "\" "
                                        + userId)
                        .trim();
        return EgressTestReminderState.parse(stateOutput);
    }

    private void assertEgressReminderNotificationRendered() {
        assertEgressReminderNotificationRendered(EgressTestConstants.FEATURE_PROACTIVE_ASSISTANCE);
    }

    private void assertEgressReminderNotificationRendered(String featureName) {
        long timeoutMs = 20000L * getHwTimeoutMultiplier();
        int expectedId = EgressTestConstants.getNotificationId(featureName);
        PollingCheck.waitFor(
                timeoutMs,
                () -> {
                    String dumpsysOutput = SystemUtil.runShellCommand("dumpsys notification");
                    return dumpsysOutput.contains(
                                    "tag=" + EgressTestConstants.EGRESS_REMINDER_NOTIFICATION_TAG)
                            && dumpsysOutput.contains("id=" + expectedId);
                });
    }

    private String setupEgressValidationSession() throws Exception {
        final int userId = mContext.getUserId();
        String output =
                SystemUtil.runShellCommand(
                                "cmd pcc_sandbox setup-egress-validation-session " + userId)
                        .trim();
        if (output.isEmpty()) {
            throw new IllegalStateException("Failed to create test session");
        }
        return output;
    }

    private void endEgressValidationSession(String sessionId) throws Exception {
        final int userId = mContext.getUserId();
        SystemUtil.runShellCommand(
                "cmd pcc_sandbox end-egress-validation-session " + sessionId + " " + userId);
    }

    @SuppressWarnings("EmptyCatch")
    private void cleanupEgressValidationSession(String sessionId) {
        if (sessionId != null) {
            try {
                endEgressValidationSession(sessionId);
            } catch (Exception ignored) {
                // Suppress exceptions during cleanup to avoid masking original test failures.
            }
        }
    }

    private List<String> setupMultipleEgressValidationSessions(int count) throws Exception {
        final int userId = mContext.getUserId();
        String output =
                SystemUtil.runShellCommand(
                                "cmd pcc_sandbox setup-egress-validation-session "
                                        + userId
                                        + " "
                                        + count)
                        .trim();
        if (output.isEmpty()) {
            throw new IllegalStateException("Failed to create test sessions");
        }
        return Arrays.asList(output.split("\n"));
    }

    private void endMultipleEgressValidationSessions(List<String> sessionIds) throws Exception {
        final int userId = mContext.getUserId();
        String joinedIds = String.join(",", sessionIds);
        SystemUtil.runShellCommand(
                "cmd pcc_sandbox end-egress-validation-session " + joinedIds + " " + userId);
    }

    @SuppressWarnings("EmptyCatch")
    private void cleanupMultipleEgressValidationSessions(List<String> sessionIds) {
        if (sessionIds != null && !sessionIds.isEmpty()) {
            try {
                endMultipleEgressValidationSessions(sessionIds);
            } catch (Exception ignored) {
                // Suppress exceptions during cleanup to avoid masking original test failures.
            }
        }
    }

    private static class EgressTestReminderState {
        int mUserId;
        boolean mEnabled;
        boolean mPending;
        long mLastEgress;

        static EgressTestReminderState parse(String output) {
            if (output == null
                    || output.trim().equals("ReminderState: null")
                    || !output.contains("ReminderState:")) {
                return null;
            }
            EgressTestReminderState state = new EgressTestReminderState();
            String data = output.replace("ReminderState:", "").trim();
            String[] parts = data.split(", ");
            for (String part : parts) {
                String[] kv = part.split("=");
                if (kv.length != 2) continue;
                String key = kv[0].trim();
                String val = kv[1].trim();
                switch (key) {
                    case "userId" -> state.mUserId = Integer.parseInt(val);
                    case "enabled" -> state.mEnabled = Boolean.parseBoolean(val);
                    case "pending" -> state.mPending = Boolean.parseBoolean(val);
                    case "lastEgress" -> state.mLastEgress = Long.parseLong(val);
                }
            }
            return state;
        }
    }
}
