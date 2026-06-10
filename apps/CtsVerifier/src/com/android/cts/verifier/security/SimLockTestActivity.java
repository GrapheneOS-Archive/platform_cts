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
        testAdapter.add(new DialogTestListItem(this,
                R.string.sim_lock_enroll,
                "sim_lock_enroll",
                R.string.sim_lock_enroll_instruction,
                new Intent(Settings.ACTION_SECURITY_SETTINGS)));

        testAdapter.add(new DialogTestListItem(this,
                R.string.sim_lock_removal,
                "sim_lock_removal",
                R.string.sim_lock_removal_instruction));

        testAdapter.add(new DialogTestListItem(this,
                R.string.sim_lock_reinsertion,
                "sim_lock_reinsertion",
                R.string.sim_lock_reinsertion_instruction));

        testAdapter.add(new DialogTestListItem(this,
                R.string.sim_lock_unenroll,
                "sim_lock_unenroll",
                R.string.sim_lock_unenroll_instruction,
                new Intent(Settings.ACTION_SECURITY_SETTINGS)));
    }
}
