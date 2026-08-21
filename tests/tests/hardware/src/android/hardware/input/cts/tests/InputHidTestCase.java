/*
 * Copyright 2020 The Android Open Source Project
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

import static android.hardware.lights.LightsRequest.Builder;

import static com.android.input.flags.Flags.FLAG_DEVICE_ASSOCIATIONS;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import org.json.JSONArray;
import org.json.JSONException;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.hardware.BatteryState;
import android.hardware.input.InputManager;
import android.hardware.lights.Light;
import android.hardware.lights.LightState;
import android.hardware.lights.LightsManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.Vibrator.OnVibratorStateChangedListener;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;
import android.util.Pair;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.compatibility.common.util.PollingCheck;
import com.android.cts.input.HidBatteryTestData;
import com.android.cts.input.HidDevice;
import com.android.cts.input.HidLightTestData;
import com.android.cts.input.HidResultData;
import com.android.cts.input.HidTestData;
import com.android.cts.input.HidVibratorTestData;
import com.android.cts.input.InputJsonParser;

import com.google.common.primitives.Floats;

import org.junit.Rule;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

@RequiresFlagsEnabled(FLAG_DEVICE_ASSOCIATIONS)
public abstract class InputHidTestCase extends InputTestCase {

    private static final String TAG = "InputHidTestCase";
    /**
     * Log verbose report messages for HID devices in CTS tests.
     * The logs will contain the test case name, the raw HID report data being sent,
     * and the count of expected events being verified.
     * Enable this via "adb shell setprop log.tag.InputHidTestCase DEBUG".
     * (Note: This takes effect when the test case is re-run, no device reboot needed).
     */
    private static final boolean DEBUG_HID_COMMAND = Log.isLoggable(TAG, Log.DEBUG);
    // Sync with linux uhid_event_type::UHID_OUTPUT
    private static final byte UHID_EVENT_TYPE_UHID_OUTPUT = 6;
    private static final long CALLBACK_TIMEOUT_MILLIS = 5000;
    private static final long LIGHT_POLLING_TIMEOUT_MILLIS = 5000;

    private final int mRegisterResourceId;
    private final WindowManager mWindowManager;
    private final boolean mIsLeanback;
    private final boolean mVolumeKeysHandledInWindowManager;

    private HidDevice mHidDevice;
    private boolean mDelayAfterSetup = false;
    private InputJsonParser mParser;
    private int mVid;
    private int mPid;

    @Rule
    public final CheckFlagsRule checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public MockitoRule rule = MockitoJUnit.rule();
    @Mock
    private OnVibratorStateChangedListener mListener;

    InputHidTestCase(int registerResourceId) {
        mRegisterResourceId = registerResourceId;
        Context context = mInstrumentation.getTargetContext();
        mWindowManager = context.getSystemService(WindowManager.class);
        mIsLeanback = context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
        mVolumeKeysHandledInWindowManager = context.getResources().getBoolean(
                Resources.getSystem().getIdentifier("config_handleVolumeKeysInWindowManager",
                        "bool", "android"));
    }

    @Override
    protected void onSetUp() {
        mParser = new InputJsonParser(mInstrumentation.getTargetContext());
        mVid = mParser.readVendorId(mRegisterResourceId);
        mPid = mParser.readProductId(mRegisterResourceId);
        mHidDevice = new HidDevice(mInstrumentation,
                mParser.readDeviceId(mRegisterResourceId),
                mVid,
                mPid,
                mParser.readSources(mRegisterResourceId) | getAdditionalSources(),
                mParser.readRegisterCommand(mRegisterResourceId),
                mTestActivity.getDisplay());
        assertNotNull(mHidDevice);
        // Even though we already wait for all possible callbacks such as UHID_START and UHID_OPEN,
        // and wait for the correct device to appear by specifying expected source type in the
        // register command, some devices, perhaps due to splitting, do not produce events as soon
        // as they are created. Adding a small delay resolves this issue.
        if (mDelayAfterSetup) {
            SystemClock.sleep(1000);
        }
    }

    @Override
    protected void onTearDown() {
        if (mHidDevice != null) {
            mHidDevice.close();
        }
    }

    protected void addDelayAfterSetup() {
        mDelayAfterSetup = true;
    }

    protected int getAdditionalSources() {
        return 0;
    }

    /** Check if input device has specific capability */
    interface Capability {
        boolean check(InputDevice inputDevice);
    }

    private boolean isForwardedToApps(KeyEvent e) {
        int keyCode = e.getKeyCode();
        if (mWindowManager.isGlobalKey(keyCode)) {
            return false;
        }
        if (isVolumeKey(keyCode) && (mIsLeanback || mVolumeKeysHandledInWindowManager)) {
            return false;
        }
        return true;
    }

    private boolean isVolumeKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE;
    }

    /**
     * Waits for the input device to have the specified capability.
     */
    private @NonNull InputDevice waitForCapability(String description, Capability capability) {
        final InputManager inputManager = Objects.requireNonNull(
                mInstrumentation.getTargetContext().getSystemService(InputManager.class));
        final AtomicReference<InputDevice> result = new AtomicReference<>();
        try {
            new PollingCheck() {
                @Override
                protected boolean check() {
                    for (int id : inputManager.getInputDeviceIds()) {
                        final InputDevice inputDevice = inputManager.getInputDevice(id);
                        if (inputDevice != null
                                && inputDevice.getVendorId() == mVid
                                && inputDevice.getProductId() == mPid
                                && capability.check(inputDevice)) {
                            result.set(inputDevice);
                            return true;
                        }
                    }
                    return false;
                }
            }.run();
        } catch (AssertionError e) {
            failWithMessage("Timed out waiting for capability '" + description + "'");
        }
        return result.get();
    }

    /**
     * Gets a vibrator from input device with specified Vendor Id and Product Id
     * from device registration command.
     * @return Vibrator object in specified InputDevice
     */
    private Vibrator getVibrator() {
        InputDevice inputDevice =
                waitForCapability("vibrator", (d) -> d.getVibrator().hasVibrator());
        return inputDevice.getVibrator();
    }

    /**
     * Gets a light manager object from input device with specified Vendor Id and Product Id
     * from device registration command.
     * @return LightsManager object in specified InputDevice
     */
    private LightsManager getLightsManager() {
        InputDevice inputDevice = waitForCapability("lights",
                (d) -> !d.getLightsManager().getLights().isEmpty());
        return inputDevice.getLightsManager();
    }

    @Nullable
    private Light findLight(List<Light> lights, int type, String name) {
        for (Light light : lights) {
            if (light.getType() == type && name.equals(light.getName())) {
                return light;
            }
        }
        return null;
    }

    protected void testInputEvents(int resourceId) {
        List<HidTestData> tests = mParser.getHidTestData(resourceId);
        // Remove tests which contain keys that are not forwarded to apps
        tests.removeIf(testData -> testData.events.stream().anyMatch(
                e -> e instanceof KeyEvent && !isForwardedToApps((KeyEvent) e)));

        for (HidTestData testData: tests) {
            mCurrentTestCase = testData.name;
            // Send all of the HID reports
            for (int i = 0; i < testData.reports.size(); i++) {
                final String report = testData.reports.get(i);
                if (DEBUG_HID_COMMAND) {
                    Log.i(TAG, "[" + testData.name + "] Sending HID report: "
                            + jsonArrayToHexString(report));
                }
                mHidDevice.sendHidReport(report);
            }
            if (DEBUG_HID_COMMAND) {
                Log.i(TAG, "[" + testData.name + "] Verifying "
                        + testData.events.size() + " expected events");
            }
            verifyEvents(testData.events);
        }
        assertNoMoreEvents();
    }

    private static String jsonArrayToHexString(String jsonArrayStr) {
        try {
            JSONArray array = new JSONArray(jsonArrayStr);
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < array.length(); i++) {
                sb.append(String.format("0x%02x", array.getInt(i)));
                if (i < array.length() - 1) {
                    sb.append(", ");
                }
            }
            sb.append("]");
            return sb.toString();
        } catch (JSONException e) {
            return jsonArrayStr;
        }
    }

    private boolean verifyVibratorReportData(HidVibratorTestData test, HidResultData result) {
        for (Map.Entry<Integer, Pair<Integer, Integer>> entry : test.verifyMap.entrySet()) {
            final int index = entry.getKey();
            final Pair<Integer, Integer> value = entry.getValue();
            final int dataMaskForAssertions = value.first;
            final int expectedValue = value.second;
            final int maskedValue = (result.reportData[index] & dataMaskForAssertions);
            if (maskedValue != expectedValue) {
                Log.e(
                        TAG,
                        "index="
                                + index
                                + ", dataMaskForAssertions="
                                + dataMaskForAssertions
                                + ", expectedValue="
                                + expectedValue
                                + ", maskedValue="
                                + maskedValue
                                + ", result.reportData[index]="
                                + result.reportData[index]);
                return false;
            }
        }
        final int ffLeft = result.reportData[test.leftFfIndex] & 0xFF;
        final int ffRight = result.reportData[test.rightFfIndex] & 0xFF;

        return ffLeft > 0 && ffRight > 0;
    }

    public void testInputVibratorEvents(int resourceId) throws Exception {
        final List<HidVibratorTestData> tests = mParser.getHidVibratorTestData(resourceId);

        for (HidVibratorTestData test : tests) {
            assertEquals(test.durations.size(), test.amplitudes.size());
            assertTrue(test.durations.size() > 0);

            final long timeoutMills;
            final long totalVibrations = test.durations.size();
            final VibrationEffect effect;
            if (test.durations.size() == 1) {
                long duration = test.durations.get(0);
                int amplitude = test.amplitudes.get(0);
                effect = VibrationEffect.createOneShot(duration, amplitude);
                // Set timeout to be 2 times of the effect duration.
                timeoutMills = duration * 2;
            } else {
                long[] durations = test.durations.stream().mapToLong(Long::longValue).toArray();
                int[] amplitudes = test.amplitudes.stream().mapToInt(Integer::intValue).toArray();
                effect = VibrationEffect.createWaveform(
                    durations, amplitudes, -1);
                // Set timeout to be 2 times of the effect total duration.
                timeoutMills = Arrays.stream(durations).sum() * 2;
            }

            final Vibrator vibrator = getVibrator();
            assertNotNull(vibrator);
            vibrator.addVibratorStateListener(mListener);
            verify(mListener, timeout(CALLBACK_TIMEOUT_MILLIS)
                    .times(1)).onVibratorStateChanged(false);
            reset(mListener);
            // Start vibration
            vibrator.vibrate(effect);
            // Verify vibrator state listener
            verify(mListener, timeout(CALLBACK_TIMEOUT_MILLIS)
                    .times(1)).onVibratorStateChanged(true);
            assertTrue(vibrator.isVibrating());

            final long startTime = SystemClock.elapsedRealtime();
            List<HidResultData> results = new ArrayList<>();
            int vibrationCount = 0;
            // Check the vibration ffLeft and ffRight amplitude to be expected.
            while (vibrationCount < totalVibrations
                    && SystemClock.elapsedRealtime() - startTime < timeoutMills) {
                SystemClock.sleep(1000);

                results = mHidDevice.getResults(mHidDevice.getRegisterCommandDeviceId(),
                        UHID_EVENT_TYPE_UHID_OUTPUT);
                if (results.size() < totalVibrations) {
                    continue;
                }
                vibrationCount = 0;
                for (int i = 0; i < results.size(); i++) {
                    HidResultData result = results.get(i);
                    if (result.deviceId == mHidDevice.getRegisterCommandDeviceId()
                            && verifyVibratorReportData(test, result)) {
                        int ffLeft = result.reportData[test.leftFfIndex] & 0xFF;
                        int ffRight = result.reportData[test.rightFfIndex] & 0xFF;
                        Log.v(TAG, "eventId=" + result.eventId + " reportType="
                                + result.reportType + " left=" + ffLeft + " right=" + ffRight);
                        // Check the amplitudes of FF effect are expected.
                        if (ffLeft == test.amplitudes.get(vibrationCount)
                                && ffRight == test.amplitudes.get(vibrationCount)) {
                            vibrationCount++;
                        }
                    }
                }
            }
            assertEquals(totalVibrations, vibrationCount);
            // Verify vibrator state listener
            verify(mListener, timeout(CALLBACK_TIMEOUT_MILLIS)
                    .times(1)).onVibratorStateChanged(false);
            assertFalse(vibrator.isVibrating());
            vibrator.removeVibratorStateListener(mListener);
            reset(mListener);
        }
    }

    public void testInputVibratorManagerEvents(int resourceId) throws Exception {
        final List<HidVibratorTestData> tests = mParser.getHidVibratorTestData(resourceId);

        for (HidVibratorTestData test : tests) {
            assertEquals(test.durations.size(), test.amplitudes.size());
            assertTrue(test.durations.size() > 0);

            final long timeoutMills;
            final long totalVibrations = test.durations.size();
            final VibrationEffect effect;
            if (test.durations.size() == 1) {
                long duration = test.durations.get(0);
                int amplitude = test.amplitudes.get(0);
                effect = VibrationEffect.createOneShot(duration, amplitude);
                // Set timeout to be 2 times of the effect duration.
                timeoutMills = duration * 2;
            } else {
                long[] durations = test.durations.stream().mapToLong(Long::longValue).toArray();
                int[] amplitudes = test.amplitudes.stream().mapToInt(Integer::intValue).toArray();
                effect = VibrationEffect.createWaveform(
                    durations, amplitudes, -1);
                // Set timeout to be 2 times of the effect total duration.
                timeoutMills = Arrays.stream(durations).sum() * 2;
            }

            final Vibrator vibrator = getVibrator();
            assertNotNull(vibrator);
            // Start vibration
            vibrator.vibrate(effect);
            final long startTime = SystemClock.elapsedRealtime();
            List<HidResultData> results = new ArrayList<>();
            int vibrationCount = 0;
            // Check the vibration ffLeft and ffRight amplitude to be expected.
            while (vibrationCount < totalVibrations
                    && SystemClock.elapsedRealtime() - startTime < timeoutMills) {
                SystemClock.sleep(1000);

                results = mHidDevice.getResults(mHidDevice.getRegisterCommandDeviceId(),
                        UHID_EVENT_TYPE_UHID_OUTPUT);
                if (results.size() < totalVibrations) {
                    continue;
                }
                vibrationCount = 0;
                for (int i = 0; i < results.size(); i++) {
                    HidResultData result = results.get(i);
                    if (result.deviceId == mHidDevice.getRegisterCommandDeviceId()
                            && verifyVibratorReportData(test, result)) {
                        int ffLeft = result.reportData[test.leftFfIndex] & 0xFF;
                        int ffRight = result.reportData[test.rightFfIndex] & 0xFF;
                        Log.v(TAG, "eventId=" + result.eventId + " reportType="
                                + result.reportType + " left=" + ffLeft + " right=" + ffRight);
                        // Check the amplitudes of FF effect are expected.
                        if (ffLeft == test.amplitudes.get(vibrationCount)
                                && ffRight == test.amplitudes.get(vibrationCount)) {
                            vibrationCount++;
                        }
                    }
                }
            }
            assertEquals(vibrationCount, totalVibrations);
        }
    }

    public void testInputBatteryEvents(int resourceId) {
        final InputDevice inputDevice = waitForCapability("battery",
                (d) -> d.getBatteryState().isPresent());

        final List<HidBatteryTestData> tests = mParser.getHidBatteryTestData(resourceId);
        for (HidBatteryTestData testData : tests) {
            verifyBatteryState(inputDevice, testData);
        }
    }

    private void verifyBatteryState(InputDevice inputDevice, HidBatteryTestData testData) {
        // Send all of the HID reports
        for (int i = 0; i < testData.reports.size(); i++) {
            final String report = testData.reports.get(i);
            if (DEBUG_HID_COMMAND) {
                Log.i(TAG, "[" + testData.name + "] Sending HID report: "
                        + jsonArrayToHexString(report));
            }
            mHidDevice.sendHidReport(report);
        }
        // Wait for power_supply sysfs node to get updated using polling.
        BatteryState state = PollingCheck.waitFor(
                CALLBACK_TIMEOUT_MILLIS,
                inputDevice::getBatteryState,
                s -> s != null &&
                       s.getStatus() == testData.status &&
                       Floats.contains(testData.capacities, s.getCapacity())
        );

        assertNotNull("Battery state was null", state);
        assertEquals("Status mismatch for " + testData.name, testData.status, state.getStatus());
        assertTrue("Capacity mismatch for " + testData.name
                        + " got " + state.getCapacity()
                        + " expected " + Arrays.toString(testData.capacities),
                Floats.contains(testData.capacities, state.getCapacity()));
    }

    public void testInputLightsManager(int resourceId) throws Exception {
        final LightsManager lightsManager = getLightsManager();
        final List<HidLightTestData> tests = mParser.getHidLightTestData(resourceId);

        for (HidLightTestData test : tests) {
            final Light[] targetLight = new Light[1];
            final List<Light> lights = new ArrayList<>();
            PollingCheck.waitFor(
                    LIGHT_POLLING_TIMEOUT_MILLIS,
                    () -> {
                        lights.clear();
                        lights.addAll(lightsManager.getLights());
                        targetLight[0] = findLight(lights, test.lightType, test.lightName);
                        return targetLight[0] != null;
                    },
                    "Timed out waiting for light: type="
                            + test.lightType
                            + " name="
                            + test.lightName);

            final Light light = targetLight[0];
            if (light == null) {
                failWithMessage(
                        "Light type "
                                + test.lightType
                                + " name "
                                + test.lightName
                                + " does not exist. Lights found: "
                                + lights);
            }
            try (LightsManager.LightsSession session = lightsManager.openSession()) {
                // Can't set both player id and color in same LightState
                assertFalse(test.lightColor > 0 && test.lightPlayerId > 0);
                // Issue the session requests to turn single light on
                if (test.lightPlayerId > 0) {
                    session.requestLights(new Builder()
                            .addLight(light, (new LightState.Builder())
                            .setPlayerId(test.lightPlayerId).build()).build());
                } else {
                    session.requestLights(new Builder()
                            .addLight(light, (new LightState.Builder()).setColor(test.lightColor)
                            .build()).build());
                }
                // Some devices (e.g. Sixaxis) defer sending output packets until they've seen at
                // least one input packet.
                if (!test.report.isEmpty()) {
                    if (DEBUG_HID_COMMAND) {
                        Log.i(TAG, "[" + test.lightName + "] Sending HID report: "
                                + jsonArrayToHexString(test.report));
                    }
                    mHidDevice.sendHidReport(test.report);
                }
                // Delay before sysfs node was updated.
                SystemClock.sleep(200);
                // Verify HID report data
                List<HidResultData> results = mHidDevice.getResults(
                        mHidDevice.getRegisterCommandDeviceId(),
                        test.hidEventType);
                assertFalse(results.isEmpty());
                // We just check the last HID output to be expected.
                HidResultData result = results.get(results.size() - 1);
                for (Map.Entry<Integer, Integer> entry : test.expectedHidData.entrySet()) {
                    final int index = entry.getKey();
                    final int value = entry.getValue();
                    int actual = result.reportData[index] & 0xFF;
                    assertEquals("Led data index " + index, value, actual);

                }

                // Then the light state should be what we requested.
                if (test.lightPlayerId > 0) {
                    assertThat(lightsManager.getLightState(light).getPlayerId())
                            .isEqualTo(test.lightPlayerId);
                } else {
                    assertThat(lightsManager.getLightState(light).getColor())
                            .isEqualTo(test.lightColor);
                }
            }
        }
    }
}
