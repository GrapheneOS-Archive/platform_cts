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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;

import android.app.privatecompute.AssistantQueryRequest;
import android.app.privatecompute.AssistantQueryResponse;
import android.app.privatecompute.PccEgressException;
import android.app.privatecompute.flags.Flags;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.IBinder;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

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
    }

    @After
    public void tearDown() throws Exception {
        int userId = mContext.getUserId();
        SystemUtil.runShellCommand(
                "cmd role remove-role-holder --user "
                        + userId
                        + " android.app.role.ASSISTANT "
                        + HELPER_APP_PACKAGE);
        if (mOriginalAssistant != null && !mOriginalAssistant.isEmpty()) {
            SystemUtil.runShellCommand(
                    "cmd role add-role-holder --user "
                            + userId
                            + " android.app.role.ASSISTANT "
                            + mOriginalAssistant);
        }
    }

    @Test
    public void testUnderstanderServerProxyServiceIsDeclared() {
        final Intent intent = new Intent("android.app.privatecompute.EgressReceiverService");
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
        final Intent intent = new Intent("android.app.privatecompute.EgressReceiverService");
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
                    PccEgressException.STATUS_FAILURE_MISSING_CONSENT,
                    PccEgressException.STATUS_FAILURE_CALLER_NOT_PCC,
                    PccEgressException.STATUS_FAILURE_REQUEST_TOO_LARGE,
                    PccEgressException.STATUS_FAILURE_UNABLE_TO_DELIVER_REQUEST,
                    PccEgressException.STATUS_FAILURE_INDICATOR_UNAVAILABLE,
                    PccEgressException.STATUS_FAILURE_NO_RESPONSE_FROM_PROXY,
                    PccEgressException.STATUS_FAILURE_INVALID_REQUEST,
                    PccEgressException.STATUS_FAILURE_UNKNOWN
                };

        for (int code : codes) {
            final PccEgressException exception = new PccEgressException(code, "error message");
            assertEquals(code, exception.getStatusCode());
            assertEquals("error message", exception.getMessage());
        }
    }
}
