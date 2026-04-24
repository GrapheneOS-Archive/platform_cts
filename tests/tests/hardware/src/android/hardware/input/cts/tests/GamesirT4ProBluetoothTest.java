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
import androidx.test.filters.MediumTest;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Device test for Gamesir T4Pro (identifying as VID 0x1949, PID 0x0402 over Bluetooth).
 */
@MediumTest
@RunWith(AndroidJUnit4.class)
public class GamesirT4ProBluetoothTest extends InputHidTestCase {
    public GamesirT4ProBluetoothTest() {
        super(R.raw.gamesir_t4pro_bluetooth_register);
    }

    /**
     * Test all keys except the home key.
     */
    @Test
    public void testAllKeys() throws Throwable {
        testInputEvents(R.raw.gamesir_t4pro_bluetooth_keyeventtests);
    }

    @Test
    public void testAllMotions() throws Throwable {
        testInputEvents(R.raw.gamesir_t4pro_bluetooth_motioneventtests);
    }

    /**
     * We cannot test the home key using "testAllKeys" because the home key does not go to the
     * apps, and therefore cannot be received in InputCtsActivity.
     * Instead, we rely on the home button behavior check using the wm utils.
     */
    @Test
    public void testHomeKey() {
        testInputEvents(R.raw.gamesir_t4pro_bluetooth_homekey);
        WindowManagerStateHelper wmStateHelper = new WindowManagerStateHelper();

        wmStateHelper.waitAndVerifyHomeInvoked(mTestActivity.getComponentName());
    }
}
