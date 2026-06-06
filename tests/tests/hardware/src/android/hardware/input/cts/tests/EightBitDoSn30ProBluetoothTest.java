/*
 * Copyright 2026 The Android Open Source Project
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

package android.hardware.input.cts.tests;

import android.hardware.cts.R;
import android.server.wm.WindowManagerStateHelper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Device test for 8BitDo SN30 Pro Bluetooth Controller (VID: 0x2DC8, PID: 0x6101).
 */
@SmallTest
@RunWith(AndroidJUnit4.class)
public class EightBitDoSn30ProBluetoothTest extends InputHidTestCase {
    public EightBitDoSn30ProBluetoothTest() {
        super(R.raw.eightbitdo_sn30pro_bluetooth_register);
    }

    @Test
    public void testAllKeys() throws Throwable {
        testInputEvents(R.raw.eightbitdo_sn30pro_bluetooth_keyeventtests);
    }

    @Test
    public void testAllMotions() throws Throwable {
        testInputEvents(R.raw.eightbitdo_sn30pro_bluetooth_motioneventtests);
    }
}