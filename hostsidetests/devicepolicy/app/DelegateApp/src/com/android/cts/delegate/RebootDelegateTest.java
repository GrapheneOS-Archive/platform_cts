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

package com.android.cts.delegate;

import static android.content.pm.PackageManager.PERMISSION_GRANTED;

import static org.junit.Assert.assertEquals;

import android.Manifest;
import android.app.admin.DevicePolicyManager;
import android.content.Context;

import androidx.test.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class RebootDelegateTest {

    private Context mContext;
    private DevicePolicyManager mDpm;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getTargetContext();
        mDpm = mContext.getSystemService(DevicePolicyManager.class);
    }

    @Test
    public void testReboot_withPermission() {
        // Calling reboot() will reboot the device and terminate the test, so verify that the app
        // holds MANAGE_DEVICE_POLICY_REBOOT permission beforehand.
        assertEquals(
                "App should have MANAGE_DEVICE_POLICY_REBOOT permission",
                PERMISSION_GRANTED,
                mContext.checkSelfPermission(Manifest.permission.MANAGE_DEVICE_POLICY_REBOOT));

        mDpm.reboot(/* admin= */ null);
    }
}
