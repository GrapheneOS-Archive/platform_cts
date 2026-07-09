/*
 * Copyright (C) 2025 The Android Open Source Project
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
package android.telephony.cts;

import static android.telephony.SubscriptionManager.DEFAULT_SUBSCRIPTION_ID;
import static android.telephony.TelephonyManager.SET_OPPORTUNISTIC_SUB_INACTIVE_SUBSCRIPTION;
import static android.telephony.TelephonyManager.SET_OPPORTUNISTIC_SUB_SUCCESS;
import static android.telephony.TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.platform.test.annotations.RequiresFlagsEnabled;
import android.telephony.AvailableNetworkInfo;
import android.telephony.SubscriptionManager;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.ShellIdentityUtils;
import com.android.telephony.flags.Flags;

import org.junit.Ignore;
import org.junit.Test;

import java.util.List;

public class OpportunisticNetworkServiceTestOnMockModem extends OpportunisticMockModemTestBase {
    private static final String TAG = "ONSTestOnMockModem";

    @Test
    @ApiTest(apis = "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription")
    public void testGetPreferredOpptSub_asSystemApp_isPrimarySubByDefault() throws Throwable {
        assertThat(getPreferredOpptDataSubWithShellPermissions())
                .isEqualTo(DEFAULT_SUBSCRIPTION_ID);
    }

    @Test
    @ApiTest(apis = "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription")
    public void testGetPreferredOpptSub_asCarrierApp_isPrimarySubByDefault() throws Throwable {
        withCarrierPrivileges(
                () -> {
                    assertThat(getPreferredOpptDataSub()).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
                });
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription",
                "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription"
            })
    public void testSetPreferredOpptSub_asSystemApp_toInServiceOpptSub_withoutValidation()
            throws Throwable {
        assertThat(getPreferredOpptDataSubWithShellPermissions())
                .isEqualTo(DEFAULT_SUBSCRIPTION_ID);
        waitForActiveDataSub(sPrimarySubId);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, /* needsValidation= */ false, SET_OPPORTUNISTIC_SUB_SUCCESS);
        assertThat(getPreferredOpptDataSubWithShellPermissions()).isEqualTo(sOpptSubId);
        waitForActiveDataSub(sOpptSubId);
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription",
                "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription"
            })
    public void testSetPreferredOpptSub_asCarrierApp_toInServiceOpptSub_withoutValidation()
            throws Throwable {
        withCarrierPrivileges(
                () -> {
                    assertThat(getPreferredOpptDataSub()).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
                    waitForActiveDataSub(sPrimarySubId);
                    setPreferredOpptDataSub(
                            sOpptSubId,
                            /* needsValidation= */ false,
                            SET_OPPORTUNISTIC_SUB_SUCCESS);
                    assertThat(getPreferredOpptDataSub()).isEqualTo(sOpptSubId);
                    waitForActiveDataSub(sOpptSubId);
                });
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription",
                "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription"
            })
    public void testSetPreferredOpptSub_asSystemApp_toInServiceOpptSub_withValidation()
            throws Throwable {
        assertThat(getPreferredOpptDataSubWithShellPermissions())
                .isEqualTo(DEFAULT_SUBSCRIPTION_ID);
        waitForActiveDataSub(sPrimarySubId);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, /* needsValidation= */ true, SET_OPPORTUNISTIC_SUB_SUCCESS);
        assertThat(getPreferredOpptDataSubWithShellPermissions()).isEqualTo(sOpptSubId);
        waitForActiveDataSub(sOpptSubId);
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription",
                "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription"
            })
    public void testSetPreferredOpptSub_asCarrierApp_toInServiceOpptSub_withValidation()
            throws Throwable {
        withCarrierPrivileges(
                () -> {
                    assertThat(getPreferredOpptDataSub()).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
                    waitForActiveDataSub(sPrimarySubId);
                    setPreferredOpptDataSub(
                            sOpptSubId, /* needsValidation= */ true, SET_OPPORTUNISTIC_SUB_SUCCESS);
                    assertThat(getPreferredOpptDataSub()).isEqualTo(sOpptSubId);
                    waitForActiveDataSub(sOpptSubId);
                });
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription",
                "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription"
            })
    public void testSetPreferredOpptSub_asSystemApp_toOutOfServiceOpptSub_withoutValidation()
            throws Throwable {
        assertThat(getPreferredOpptDataSubWithShellPermissions())
                .isEqualTo(DEFAULT_SUBSCRIPTION_ID);
        waitForActiveDataSub(sPrimarySubId);
        enableOpptSubNetworkService(/* inService= */ false);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, /* needsValidation= */ false, SET_OPPORTUNISTIC_SUB_SUCCESS);
        assertThat(getPreferredOpptDataSubWithShellPermissions()).isEqualTo(sOpptSubId);
        waitForActiveDataSub(sOpptSubId);
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription",
                "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription"
            })
    public void testSetPreferredOpptSub_asCarrierApp_toOutOfServiceOpptSub_withoutValidation()
            throws Throwable {
        withCarrierPrivileges(
                () -> {
                    assertThat(getPreferredOpptDataSub()).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
                    waitForActiveDataSub(sPrimarySubId);
                    enableOpptSubNetworkService(/* inService= */ false);
                    setPreferredOpptDataSub(
                            sOpptSubId,
                            /* needsValidation= */ false,
                            SET_OPPORTUNISTIC_SUB_SUCCESS);
                    assertThat(getPreferredOpptDataSub()).isEqualTo(sOpptSubId);
                    waitForActiveDataSub(sOpptSubId);
                });
    }

    @Ignore("Ignored due to lack of support for network invalidation (b/457792035).")
    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription",
                "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription"
            })
    public void testSetPreferredOpptSub_asSystemApp_toOutOfServiceOpptSub_withValidation()
            throws Throwable {
        assertThat(getPreferredOpptDataSubWithShellPermissions())
                .isEqualTo(DEFAULT_SUBSCRIPTION_ID);
        waitForActiveDataSub(sPrimarySubId);
        enableOpptSubNetworkService(/* inService= */ false);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId,
                /* needsValidation= */ true,
                SET_OPPORTUNISTIC_SUB_INACTIVE_SUBSCRIPTION);
        assertThat(getPreferredOpptDataSubWithShellPermissions()).isEqualTo(sPrimarySubId);
        waitForActiveDataSub(sPrimarySubId);
    }

    @Ignore("Ignored due to lack of support for network invalidation (b/457792035).")
    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription",
                "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription"
            })
    public void testSetPreferredOpptSub_asCarrierApp_toOutOfServiceOpptSub_withValidation()
            throws Throwable {
        withCarrierPrivileges(
                () -> {
                    assertThat(getPreferredOpptDataSub()).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
                    waitForActiveDataSub(sPrimarySubId);
                    enableOpptSubNetworkService(/* inService= */ false);
                    setPreferredOpptDataSub(
                            sOpptSubId,
                            /* needsValidation= */ true,
                            SET_OPPORTUNISTIC_SUB_INACTIVE_SUBSCRIPTION);
                    assertThat(getPreferredOpptDataSub()).isEqualTo(sPrimarySubId);
                    waitForActiveDataSub(sPrimarySubId);
                });
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription",
                "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription"
            })
    public void testSetPreferredOpptSub_asSystemApp_resetToDefault() throws Throwable {
        assertThat(getPreferredOpptDataSubWithShellPermissions())
                .isEqualTo(DEFAULT_SUBSCRIPTION_ID);
        waitForActiveDataSub(sPrimarySubId);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, /* needsValidation= */ false, SET_OPPORTUNISTIC_SUB_SUCCESS);
        assertThat(getPreferredOpptDataSubWithShellPermissions()).isEqualTo(sOpptSubId);
        waitForActiveDataSub(sOpptSubId);
        setPreferredOpptDataSubWithShellPermissions(
                DEFAULT_SUBSCRIPTION_ID,
                /* needsValidation= */ false,
                SET_OPPORTUNISTIC_SUB_SUCCESS);
        assertThat(getPreferredOpptDataSubWithShellPermissions())
                .isEqualTo(DEFAULT_SUBSCRIPTION_ID);
        waitForActiveDataSub(sPrimarySubId);
    }

    @Test
    @ApiTest(
            apis = {
                "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription",
                "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription"
            })
    public void testSetPreferredOpptSub_asCarrierApp_resetToDefault() throws Throwable {
        withCarrierPrivileges(
                () -> {
                    assertThat(getPreferredOpptDataSub()).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
                    waitForActiveDataSub(sPrimarySubId);
                    setPreferredOpptDataSub(
                            sOpptSubId,
                            /* needsValidation= */ false,
                            SET_OPPORTUNISTIC_SUB_SUCCESS);
                    assertThat(getPreferredOpptDataSub()).isEqualTo(sOpptSubId);
                    waitForActiveDataSub(sOpptSubId);
                    setPreferredOpptDataSub(
                            DEFAULT_SUBSCRIPTION_ID,
                            /* needsValidation= */ false,
                            SET_OPPORTUNISTIC_SUB_SUCCESS);
                    assertThat(getPreferredOpptDataSub()).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
                    waitForActiveDataSub(sPrimarySubId);
                });
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#updateAvailableNetworks"})
    public void testUpdateAvailableNetworks_asSystemApp_disable() throws Throwable {
        assertThat(getPreferredOpptDataSubWithShellPermissions())
                .isEqualTo(DEFAULT_SUBSCRIPTION_ID);
        waitForActiveDataSub(sPrimarySubId);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, /* needsValidation= */ false, SET_OPPORTUNISTIC_SUB_SUCCESS);
        assertThat(getPreferredOpptDataSubWithShellPermissions()).isEqualTo(sOpptSubId);
        waitForActiveDataSub(sOpptSubId);
        updateAvailableNetworksWithShellPermissions(List.of(), UPDATE_AVAILABLE_NETWORKS_SUCCESS);
        waitForActiveDataSub(sPrimarySubId);
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#updateAvailableNetworks"})
    public void testUpdateAvailableNetworks_asCarrierApp_disable() throws Throwable {
        withCarrierPrivileges(
                () -> {
                    assertThat(getPreferredOpptDataSub()).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
                    waitForActiveDataSub(sPrimarySubId);
                    setPreferredOpptDataSub(
                            sOpptSubId,
                            /* needsValidation= */ false,
                            SET_OPPORTUNISTIC_SUB_SUCCESS);
                    assertThat(getPreferredOpptDataSub()).isEqualTo(sOpptSubId);
                    waitForActiveDataSub(sOpptSubId);
                    updateAvailableNetworks(List.of(), UPDATE_AVAILABLE_NETWORKS_SUCCESS);
                    waitForActiveDataSub(sPrimarySubId);
                });
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#updateAvailableNetworks"})
    public void testUpdateAvailableNetworks_asSystemApp_connectsToSingleNetwork() throws Throwable {
        assertThat(getPreferredOpptDataSubWithShellPermissions())
                .isEqualTo(DEFAULT_SUBSCRIPTION_ID);
        waitForActiveDataSub(sPrimarySubId);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, /* needsValidation */ false, SET_OPPORTUNISTIC_SUB_SUCCESS);
        assertThat(getPreferredOpptDataSubWithShellPermissions()).isEqualTo(sOpptSubId);
        waitForActiveDataSub(sOpptSubId);
        updateAvailableNetworksWithShellPermissions(List.of(), UPDATE_AVAILABLE_NETWORKS_SUCCESS);
        waitForActiveDataSub(sPrimarySubId);
        updateAvailableNetworksWithShellPermissions(
                List.of(new AvailableNetworkInfo(sOpptSubId, 1, List.of(), List.of())),
                UPDATE_AVAILABLE_NETWORKS_SUCCESS);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, /* needsValidation */ false, SET_OPPORTUNISTIC_SUB_SUCCESS);
        waitForActiveDataSub(sOpptSubId);
    }

    @Test
    @ApiTest(apis = {"android.telephony.TelephonyManager#updateAvailableNetworks"})
    public void testUpdateAvailableNetworks_asCarrierApp_connectsToSingleNetwork()
            throws Throwable {
        withCarrierPrivileges(
                () -> {
                    assertThat(getPreferredOpptDataSub()).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
                    waitForActiveDataSub(sPrimarySubId);
                    setPreferredOpptDataSub(sOpptSubId, false, SET_OPPORTUNISTIC_SUB_SUCCESS);
                    assertThat(getPreferredOpptDataSub()).isEqualTo(sOpptSubId);
                    waitForActiveDataSub(sOpptSubId);
                    updateAvailableNetworks(List.of(), UPDATE_AVAILABLE_NETWORKS_SUCCESS);
                    waitForActiveDataSub(sPrimarySubId);
                    updateAvailableNetworks(
                            List.of(new AvailableNetworkInfo(sOpptSubId, 1, List.of(), List.of())),
                            UPDATE_AVAILABLE_NETWORKS_SUCCESS);
                    setPreferredOpptDataSub(
                            sOpptSubId, /* needsValidation */ false, SET_OPPORTUNISTIC_SUB_SUCCESS);
                    waitForActiveDataSub(sOpptSubId);
                });
    }

    @Ignore("Ignored due to b/454690834 causing SecurityException to not be thrown.")
    @Test
    @ApiTest(apis = "android.telephony.TelephonyManager#getPreferredOpportunisticDataSubscription")
    public void testGetPreferredOpptDataSubscription_withoutPermission_shouldThrow() {
        assertThrows(
                SecurityException.class,
                () -> sTelephonyManager.getPreferredOpportunisticDataSubscription());
    }

    @Test
    @ApiTest(apis = "android.telephony.TelephonyManager#setPreferredOpportunisticDataSubscription")
    public void testSetPreferredOpptDataSubscription_withoutPermission_shouldThrow() {
        assertThrows(
                SecurityException.class,
                () ->
                        sTelephonyManager.setPreferredOpportunisticDataSubscription(
                                DEFAULT_SUBSCRIPTION_ID,
                                /* needsValidation= */ false,
                                Runnable::run,
                                result -> {}));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_ONS_MAINLINE_API)
    @ApiTest(apis = "android.telephony.SubscriptionManager#getPreferredDataSubscriptionId")
    public void testGetPreferredDataSubscriptionId_returnsOpptSubWhenSet() throws Throwable {
        // By default, preferred data sub should be default sub ID
        int initialPreferredSubId = ShellIdentityUtils.invokeMethodWithShellPermissions(
                sSubscriptionManager, SubscriptionManager::getPreferredDataSubscriptionId);
        assertThat(initialPreferredSubId).isEqualTo(DEFAULT_SUBSCRIPTION_ID);

        // Set preferred opportunistic data subscription to the oppt sub
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, /* needsValidation= */ false, SET_OPPORTUNISTIC_SUB_SUCCESS);

        // Verify getPreferredDataSubscriptionId returns the oppt sub ID
        int preferredSubId = ShellIdentityUtils.invokeMethodWithShellPermissions(
                sSubscriptionManager, SubscriptionManager::getPreferredDataSubscriptionId);
        assertThat(preferredSubId).isEqualTo(sOpptSubId);

        // Reset to default
        setPreferredOpptDataSubWithShellPermissions(
                DEFAULT_SUBSCRIPTION_ID,
                /* needsValidation= */ false,
                SET_OPPORTUNISTIC_SUB_SUCCESS);

        // Verify it returns default sub ID again
        int finalPreferredSubId = ShellIdentityUtils.invokeMethodWithShellPermissions(
                sSubscriptionManager, SubscriptionManager::getPreferredDataSubscriptionId);
        assertThat(finalPreferredSubId).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
    }
}
