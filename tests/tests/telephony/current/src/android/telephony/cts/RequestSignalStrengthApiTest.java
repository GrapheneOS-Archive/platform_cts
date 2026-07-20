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

package android.telephony.cts;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.os.OutcomeReceiver;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.CarrierPrivilegeUtils;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled(com.android.internal.telephony.flags.Flags.FLAG_REQUEST_SIGNAL_STRENGTH)
public class RequestSignalStrengthApiTest extends OpportunisticMockModemTestBase {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TAG = "RequestSignalStrengthApiTest";
    private TelephonyManager mTelephonyManager;

    @Before
    public void setUp() throws Exception {
        mTelephonyManager = getContext().getSystemService(TelephonyManager.class);

        // Assert and document the expected starting preconditions for the subscription group
        runWithShellPermissionIdentity(
                () -> {
                    android.telephony.SubscriptionInfo primaryInfo =
                            sSubscriptionManager.getActiveSubscriptionInfo(sPrimarySubId);
                    android.telephony.SubscriptionInfo opptInfo =
                            sSubscriptionManager.getActiveSubscriptionInfo(sOpptSubId);

                    assertNotNull("Primary subscription info should not be null", primaryInfo);
                    assertNotNull("Opportunistic subscription info should not be null", opptInfo);

                    assertEquals(
                            "Primary sub should belong to the expected group",
                            sSubGroupUuid,
                            primaryInfo.getGroupUuid());
                    assertEquals(
                            "Opportunistic sub should belong to the expected group",
                            sSubGroupUuid,
                            opptInfo.getGroupUuid());

                    assertTrue(
                            "Opportunistic sub should be marked as opportunistic",
                            opptInfo.isOpportunistic());
                    assertFalse(
                            "Primary sub should not be marked as opportunistic",
                            primaryInfo.isOpportunistic());
                },
                android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
    }

    @Test
    public void testRequestSignalStrengthUpdate_withCarrierPrivilegesAndGroupedOpportunistic()
            throws Throwable {
        assumeTrue(shouldTestOpportunisticSubscription());

        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                sPrimarySubId,
                () -> {
                    LinkedBlockingQueue<Object> resultQueue = new LinkedBlockingQueue<>(1);
                    mTelephonyManager
                            .createForSubscriptionId(sPrimarySubId)
                            .requestSignalStrengthUpdate(
                                    getContext().getMainExecutor(),
                                    new OutcomeReceiver<SignalStrength, Exception>() {
                                        @Override
                                        public void onResult(SignalStrength result) {
                                            resultQueue.offer(result);
                                        }

                                        @Override
                                        public void onError(Exception error) {
                                            resultQueue.offer(error);
                                        }
                                    });
                    Object result = resultQueue.poll(5, TimeUnit.SECONDS);
                    assertNotNull("Timed out waiting for signal strength update", result);
                    if (result instanceof Exception) {
                        throw (Exception) result;
                    }
                });
    }

    @Test
    public void testRequestSignalStrengthUpdate_withCarrierPrivilegesButNoOpportunistic()
            throws Throwable {
        assumeTrue(shouldTestOpportunisticSubscription());

        // Remove the opportunistic sub from the group to test failure case.
        runWithShellPermissionIdentity(
                () ->
                        sSubscriptionManager.removeSubscriptionsFromGroup(
                                List.of(sOpptSubId), sSubGroupUuid),
                android.Manifest.permission.MODIFY_PHONE_STATE,
                android.Manifest.permission.READ_PHONE_STATE);

        try {
            CarrierPrivilegeUtils.withCarrierPrivileges(
                    getContext(),
                    sPrimarySubId,
                    () -> {
                        OutcomeReceiver<SignalStrength, Exception> receiver =
                                new OutcomeReceiver<SignalStrength, Exception>() {
                                    @Override
                                    public void onResult(SignalStrength result) {}

                                    @Override
                                    public void onError(Exception error) {}
                                };

                        assertThrows(
                                SecurityException.class,
                                () -> {
                                    mTelephonyManager
                                            .createForSubscriptionId(sPrimarySubId)
                                            .requestSignalStrengthUpdate(
                                                    getContext().getMainExecutor(), receiver);
                                });
                    });
        } finally {
            // Restore the group
            runWithShellPermissionIdentity(
                    () ->
                            sSubscriptionManager.addSubscriptionsIntoGroup(
                                    List.of(sOpptSubId), sSubGroupUuid),
                    android.Manifest.permission.MODIFY_PHONE_STATE,
                    android.Manifest.permission.READ_PHONE_STATE);
        }
    }
}
