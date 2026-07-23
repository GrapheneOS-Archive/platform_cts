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

package android.ondeviceintelligence.cts;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;
import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q4;
import static com.android.compatibility.common.util.ShellUtils.runShellCommand;

import android.Manifest;
import android.content.ComponentName;
import android.app.ondeviceintelligence.OnDeviceIntelligenceException;
import android.app.ondeviceintelligence.GatewaySession;
import android.app.ondeviceintelligence.GatewaySessionCallback;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.OutcomeReceiver;
import android.os.Parcel;
import android.os.RemoteException;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import android.ondeviceintelligence.provider.cts.CtsProviderGatewayService;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Tests for the OnDeviceIntelligenceGatewayService APIs. This test covers the client side APIs
 * used by the privileged apps to interact with the gateway service.
 *
 * <p>This test class is intended to be used by tests that require a testable implementation of the
 * OnDeviceIntelligenceManagerService and hosts the utils required for setting up and tearing down
 * the testable services.
 */
@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "System server APIs are only available in full mode")
public class OnDeviceIntelligenceGatewayTest extends BaseOnDeviceIntelligenceTest {
    private static final String PROVIDER_PKG_NAME = "android.ondeviceintelligence.provider.cts";
    private boolean mUseTemporaryServiceFallback = false;

    @Before
    public void setUpGateway() throws Exception {
        int providerUid = mContext.getPackageManager().getPackageUid(PROVIDER_PKG_NAME, 0);
        try {
            getInstrumentation().getUiAutomation().addOverridePermissionState(
                   providerUid,
                   Manifest.permission.PROVIDE_ON_DEVICE_INTELLIGENCE,
                   PackageManager.PERMISSION_GRANTED);
            runShellCommand("cmd on_device_intelligence refresh-backends");
        } catch (SecurityException e) {
            mUseTemporaryServiceFallback = true;
            String providerServiceName = PROVIDER_PKG_NAME + "/"
                    + CtsProviderGatewayService.class.getName();
            setTestableOnDeviceIntelligenceServiceNames(
                    new String[] {providerServiceName, providerServiceName});
            runShellCommand("cmd on_device_intelligence refresh-backends");
        }
    }

    @After
    public void tearDownGateway() throws Exception {
        if (mUseTemporaryServiceFallback) {
             clearTestableOnDeviceIntelligenceService();
        } else {
            try {
                int providerUid = mContext.getPackageManager().getPackageUid(PROVIDER_PKG_NAME, 0);
                getInstrumentation().getUiAutomation().clearOverridePermissionStates(providerUid);
                runShellCommand("cmd on_device_intelligence refresh-backends");
            } catch (SecurityException e) {
                // Ignore
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void noAccessWhenAttemptingGetAvailableAiGatewayBackendsWithoutPermission() {
        assertEquals(
                PackageManager.PERMISSION_DENIED,
                mContext.checkCallingOrSelfPermission(
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE));

        assertThrows(
                "no access to getAvailableAiGatewayBackends from non-system component",
                SecurityException.class,
                () -> mOnDeviceIntelligenceManager.getAvailableAiGatewayBackends());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void noAccessWhenAttemptingCreateSessionWithoutPermission() {
        assertEquals(
                PackageManager.PERMISSION_DENIED,
                mContext.checkCallingOrSelfPermission(
                        Manifest.permission.USE_ON_DEVICE_INTELLIGENCE));

        assertThrows(
                "no access to createSession from non-system component",
                SecurityException.class,
                () ->
                        mOnDeviceIntelligenceManager.createGatewaySession(
                                new ComponentName(
                                        PROVIDER_PKG_NAME,
                                        CtsProviderGatewayService.class.getName()),
                                EXECUTOR,
                                new GatewaySessionCallback() {
                                    @Override
                                    public void onSessionConnected(GatewaySession result) {}

                                    @Override
                                    public void onSessionError(
                                            int errorCode, String errorMessage) {}

                                    @Override
                                    public void onSessionClosed() {}
                                }));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void resultPopulatedWhenAttempting_getAvailableAiGatewayBackends() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);

        List<ComponentName> backends = mOnDeviceIntelligenceManager.getAvailableAiGatewayBackends();
        assertThat(backends).isNotNull();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void exceptionPopulatedWhenAttempting_createSessionWithInvalidPackage() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);

        CompletableFuture<OnDeviceIntelligenceException> errorFuture = new CompletableFuture<>();

        mOnDeviceIntelligenceManager.createGatewaySession(
                new ComponentName("com.invalid.package.name", "InvalidService"),
                EXECUTOR,
                new GatewaySessionCallback() {
                    @Override
                    public void onSessionConnected(GatewaySession result) {
                        errorFuture.completeExceptionally(
                                new RuntimeException(
                                        "Unexpected success for invalid package."));
                    }

                    @Override
                    public void onSessionError(int errorCode, String errorMessage) {
                        errorFuture.complete(
                                new OnDeviceIntelligenceException(errorCode, errorMessage));
                    }

                    @Override
                    public void onSessionClosed() {}
                });

        try {
            OnDeviceIntelligenceException exception = errorFuture.get(5, TimeUnit.SECONDS);
            assertThat(exception).isNotNull();
        } catch (ExecutionException e) {
            fail("Failed to get error: " + e.getCause());
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void resultPopulatedWhenAttempting_createAndCloseSuccessfully() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);

        CompletableFuture<GatewaySession> sessionFuture = new CompletableFuture<>();

        mOnDeviceIntelligenceManager.createGatewaySession(
                new ComponentName(
                        PROVIDER_PKG_NAME, CtsProviderGatewayService.class.getName()),
                EXECUTOR,
                new GatewaySessionCallback() {
                    @Override
                    public void onSessionConnected(GatewaySession result) {
                        sessionFuture.complete(result);
                    }

                    @Override
                    public void onSessionError(int errorCode, String errorMessage) {
                        sessionFuture.completeExceptionally(
                                new OnDeviceIntelligenceException(errorCode, errorMessage));
                    }

                    @Override
                    public void onSessionClosed() {}
                });

        try {
            GatewaySession session = sessionFuture.get(5, TimeUnit.SECONDS);
            assertThat(session).isNotNull();
            assertThat(session.getServiceBinder()).isNotNull();
            assertThat(session.getServiceMetadata()).isNotNull();
            assertThat(
                            session.getServiceMetadata()
                                    .getLong(
                                            android.service.ondeviceintelligence
                                                    .OnDeviceIntelligenceGatewayService
                                                    .KEY_SERVICE_VERSION))
                    .isEqualTo(100L);

            // Verify IPC works and returns custom payload
            IBinder binder = session.getServiceBinder();
            Parcel data = Parcel.obtain();
            Parcel reply = Parcel.obtain();
            try {
                boolean success = binder.transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0);
                assertThat(success).isTrue();
                String result = reply.readString();
                assertThat(result).isEqualTo("SUCCESS_FROM_PROVIDER");
            } finally {
                data.recycle();
                reply.recycle();
            }

            // Close the session
            session.close();
        } catch (ExecutionException e) {
            fail("Failed to create session: " + e.getCause());
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void testGatewaySession_gatewayServiceCrash_notifiesClient() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);

        CompletableFuture<GatewaySession> sessionFuture = new CompletableFuture<>();
        CompletableFuture<Integer> errorFuture = new CompletableFuture<>();

        mOnDeviceIntelligenceManager.createGatewaySession(
                new ComponentName(
                        PROVIDER_PKG_NAME, CtsProviderGatewayService.class.getName()),
                EXECUTOR,
                new GatewaySessionCallback() {
                    @Override
                    public void onSessionConnected(GatewaySession result) {
                        sessionFuture.complete(result);
                    }

                    @Override
                    public void onSessionError(int errorCode, String errorMessage) {
                        if (!sessionFuture.isDone()) {
                            sessionFuture.completeExceptionally(
                                    new Exception(
                                            "Session error: " + errorCode + " - " + errorMessage));
                        } else {
                            errorFuture.complete(errorCode);
                        }
                    }

                    @Override
                    public void onSessionClosed() {}
                });

        GatewaySession session = sessionFuture.get(5, TimeUnit.SECONDS);
        assertThat(session).isNotNull();
        IBinder binder = session.getServiceBinder();
        assertThat(binder).isNotNull();

        triggerGatewayServiceCrash(binder);

        try {
            int errorCode = errorFuture.get(5, TimeUnit.SECONDS);
            assertThat(errorCode).isEqualTo(GatewaySessionCallback.SESSION_ERROR_DISCONNECTED);
        } catch (ExecutionException e) {
            fail("Failed waiting for session error notification: " + e.getCause());
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void testAvailableAiGatewayBackends_containsPermissionBackedProvider() throws Exception {
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.USE_ON_DEVICE_INTELLIGENCE);

        List<ComponentName> backends = mOnDeviceIntelligenceManager.getAvailableAiGatewayBackends();
        assertThat(backends).isNotNull();

        ComponentName expectedBackend = new ComponentName(
                PROVIDER_PKG_NAME,
                CtsProviderGatewayService.class.getName());

        assertThat(backends).contains(expectedBackend);
    }

    private void triggerGatewayServiceCrash(IBinder binder) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            binder.transact(IBinder.FIRST_CALL_TRANSACTION + 1, data, reply, 0);
        } catch (RemoteException e) {
            // expected to throw after process death
        } finally {
            data.recycle();
            reply.recycle();
        }
    }
}
