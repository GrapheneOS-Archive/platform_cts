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

import org.junit.Test;
import org.junit.runner.RunWith;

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
                                        getOnDeviceIntelligencePackageName(),
                                        CtsGatewayService.class.getName()),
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
                        getOnDeviceIntelligencePackageName(), CtsGatewayService.class.getName()),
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
                    .isEqualTo(1L);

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

        mOnDeviceIntelligenceManager.createGatewaySession(
                new ComponentName(
                        getOnDeviceIntelligencePackageName(), CtsGatewayService.class.getName()),
                EXECUTOR,
                new GatewaySessionCallback() {
                    @Override
                    public void onSessionConnected(GatewaySession result) {
                        sessionFuture.complete(result);
                    }

                    @Override
                    public void onSessionError(int errorCode, String errorMessage) {
                        sessionFuture.completeExceptionally(
                                new Exception(
                                        "Session error: " + errorCode + " - " + errorMessage));
                    }

                    @Override
                    public void onSessionClosed() {}
                });

        GatewaySession session = sessionFuture.get(5, TimeUnit.SECONDS);
        assertThat(session).isNotNull();
        IBinder binder = session.getServiceBinder();
        assertThat(binder).isNotNull();

        CompletableFuture<Void> deathFuture = new CompletableFuture<>();
        binder.linkToDeath(() -> deathFuture.complete(null), 0);

        // Trigger crash in the service
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            binder.transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0);
        } catch (RemoteException e) {
            // expected
        }

        try {
            deathFuture.get(5, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            fail("Failed waiting for binder death: " + e.getCause());
        }
    }
}
