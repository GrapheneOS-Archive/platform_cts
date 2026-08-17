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

package android.hdmicec.cts.targetprep;

import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.invoker.TestInformation;
import com.android.tradefed.targetprep.BaseTargetPreparer;
import com.android.tradefed.log.LogUtil.CLog;

/** Disables Low Power Standby for the duration of the HDMI CEC test module. */
public final class LowPowerStandbyPreparer extends BaseTargetPreparer {
    private static final String LOW_POWER_STANDBY_ENABLED = "low_power_standby_enabled";
    private static final String GLOBAL_NAMESPACE = "global";
    private static final String LOW_POWER_STANDBY_SUPPORTED_CONFIG =
            "android:bool/config_lowPowerStandbySupported";

    private String mPreviousValue;
    private boolean mSettingWasUnset;
    private boolean mRestoreSetting;

    @Override
    public void setUp(TestInformation testInfo) throws DeviceNotAvailableException {
        ITestDevice device = testInfo.getDevice();
        if (!isLowPowerStandbySupported(device)) {
            CLog.i("Low Power Standby is not supported; skipping preparer.");
            return;
        }
        if (!mRestoreSetting) {
            mPreviousValue = device.getSetting(GLOBAL_NAMESPACE, LOW_POWER_STANDBY_ENABLED);
            mSettingWasUnset =
                    mPreviousValue == null
                            || "null".equals(mPreviousValue)
                            || mPreviousValue.isEmpty();
            mRestoreSetting = true;
            CLog.i("Saved low_power_standby_enabled=%s.", mPreviousValue);
        }
        CLog.i("Disabling Low Power Standby.");
        device.setSetting(GLOBAL_NAMESPACE, LOW_POWER_STANDBY_ENABLED, "0");
    }

    private boolean isLowPowerStandbySupported(ITestDevice device)
            throws DeviceNotAvailableException {
        String configValue =
                device.executeShellCommand(
                        "cmd overlay lookup android " + LOW_POWER_STANDBY_SUPPORTED_CONFIG);
        return Boolean.parseBoolean(configValue.trim());
    }

    @Override
    public void tearDown(TestInformation testInfo, Throwable error)
            throws DeviceNotAvailableException {
        if (!mRestoreSetting) {
            CLog.i("Low Power Standby setting was not changed; skipping restore.");
            return;
        }

        ITestDevice device = testInfo.getDevice();
        if (mSettingWasUnset) {
            CLog.i("Deleting low_power_standby_enabled to restore its unset state.");
            device.executeShellCommand(
                    "settings delete " + GLOBAL_NAMESPACE + " " + LOW_POWER_STANDBY_ENABLED);
        } else {
            CLog.i("Restoring low_power_standby_enabled=%s.", mPreviousValue);
            device.setSetting(GLOBAL_NAMESPACE, LOW_POWER_STANDBY_ENABLED, mPreviousValue);
        }
        mRestoreSetting = false;
    }
}
