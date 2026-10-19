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

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;

import com.android.cts.verifier.ArrayTestListAdapter;
import com.android.cts.verifier.DialogTestListActivity;
import com.android.cts.verifier.R;

public class SimLockTestActivity extends DialogTestListActivity {

    public SimLockTestActivity() {
        super(R.layout.dialog_test_list_activity, R.string.sim_lock_test, R.string.sim_lock_test_info,
                R.string.sim_lock_test_info);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void setupTests(final ArrayTestListAdapter testAdapter) {
        SimPinAvailabilityChecker checker = new SimPinAvailabilityChecker(this);

        if (checker.isManualSimHiddenForAllSubscriptions()) {
            showSkipDialog(R.string.manual_sim_pin_unavailable_info);
            return;
        }

        int setupInstructionsId =
                checker.isAutoSimPinHiddenForAllSubscriptions()
                        ? R.string.sim_lock_manual_enable_instruction_no_auto
                        : R.string.sim_lock_manual_enable_instruction;

        testAdapter.add(
                new DialogTestListItem(
                        this,
                        R.string.sim_lock_manual_enable,
                        "sim_lock_manual_enable",
                        setupInstructionsId,
                        new Intent(Settings.ACTION_SECURITY_SETTINGS)));

        testAdapter.add(new DialogTestListItem(this,
                R.string.sim_lock_manual_reinsertion,
                "sim_lock_manual_reinsertion",
                R.string.sim_lock_manual_reinsertion_instruction));

        testAdapter.add(new DialogTestListItem(this,
                R.string.sim_lock_manual_disable,
                "sim_lock_manual_disable",
                R.string.sim_lock_manual_disable_instruction,
                new Intent(Settings.ACTION_SECURITY_SETTINGS)));
    }
}
