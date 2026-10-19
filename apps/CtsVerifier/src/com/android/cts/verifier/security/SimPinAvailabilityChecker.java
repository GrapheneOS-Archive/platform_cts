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

package com.android.cts.verifier.security;

import android.content.Context;
import android.os.Build;
import android.os.PersistableBundle;
import android.telephony.CarrierConfigManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

import java.util.List;

public class SimPinAvailabilityChecker {
    private final Context mContext;

    public SimPinAvailabilityChecker(Context context) {
        mContext = context;
    }

    private boolean isKeySetForAllSubscriptions(String key) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false;
        }
        SubscriptionManager subscriptionManager =
                mContext.getSystemService(SubscriptionManager.class);
        CarrierConfigManager ccm = mContext.getSystemService(CarrierConfigManager.class);
        boolean isKeySetForAllSubscriptions = true;
        List<SubscriptionInfo> subscriptionInfoList =
                subscriptionManager.getActiveSubscriptionInfoList();
        for (SubscriptionInfo subscriptionInfo : subscriptionInfoList) {
            PersistableBundle bundle =
                    ccm.getConfigForSubId(subscriptionInfo.getSubscriptionId(), key);
            isKeySetForAllSubscriptions &= bundle.getBoolean(key);
        }

        isKeySetForAllSubscriptions &= !subscriptionInfoList.isEmpty();
        return isKeySetForAllSubscriptions;
    }

    /**
     * @return true if auto SIM PIN should be hidden for all subscriptions by the carrier (also
     *     checks the simPinAutoManagementAdditions flag but that is true for post-26Q4)p
     */
    boolean isAutoSimPinHiddenForAllSubscriptions() {
        if (!android.security.Flags.simPinAutoManagementAdditions()) {
            return true;
        }

        return isKeySetForAllSubscriptions("hide_automatic_sim_pin_management_bool");
    }

    /**
     * @return true if manual SIM PIN management is hidden for all subscriptions on the device.
     */
    boolean isManualSimHiddenForAllSubscriptions() {
        return isKeySetForAllSubscriptions(CarrierConfigManager.KEY_HIDE_SIM_LOCK_SETTINGS_BOOL);
    }
}
