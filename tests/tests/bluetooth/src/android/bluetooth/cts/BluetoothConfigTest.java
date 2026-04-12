/*
 * Copyright (C) 2022 The Android Open Source Project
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

package android.bluetooth.cts;

import static android.Manifest.permission.BLUETOOTH_CONNECT;
import static android.Manifest.permission.BLUETOOTH_PRIVILEGED;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeTrue;

import android.app.UiAutomation;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.test_utils.BlockingBluetoothAdapter;
import android.bluetooth.test_utils.TestUtil;
import android.sysprop.BluetoothProperties;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.invoke.MethodHandles;
import java.util.List;

@RunWith(AndroidJUnit4.class)
@SmallTest
public class BluetoothConfigTest {
    private static final String TAG = MethodHandles.lookup().lookupClass().getSimpleName();

    private final BluetoothAdapter mAdapter = BlockingBluetoothAdapter.getAdapter();
    private final UiAutomation mUiAutomation =
            InstrumentationRegistry.getInstrumentation().getUiAutomation();
    private boolean mHasBluetooth;

    @Before
    public void setUp() throws Exception {
        mHasBluetooth = TestUtil.hasBluetooth();
        if (!mHasBluetooth) return;
        mUiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT);
        assertThat(BlockingBluetoothAdapter.enable()).isTrue();
    }

    @After
    public void tearDown() throws Exception {
        if (!mHasBluetooth) return;
        mUiAutomation.dropShellPermissionIdentity();
    }

    private int checkIsProfileEnabledInList(int profile, List<Integer> supportedProfiles) {
        final boolean isEnabled = isProfileEnabled(profile);
        final boolean isSupported = supportedProfiles.contains(profile);

        // isEnabled => isSupported
        if (!isEnabled || isSupported) {
            return 0;
        }
        Log.e(
                TAG,
                "Profile config does not match for profile: "
                        + BluetoothProfile.getProfileName(profile)
                        + ". Config currently return: "
                        + isEnabled
                        + ". Is profile in the list: "
                        + isSupported);
        return 1;
    }

    @Test
    public void profileEnabledValueInList() {
        assumeTrue(mHasBluetooth);

        mUiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED);
        final List<Integer> pList = mAdapter.getSupportedProfiles();
        int wrong_config =
                checkIsProfileEnabledInList(BluetoothProfile.A2DP, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.A2DP_SINK, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.AVRCP_CONTROLLER, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.CSIP_SET_COORDINATOR, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.GATT, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.HAP_CLIENT, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.HEADSET, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.HEADSET_CLIENT, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.HEARING_AID, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.HID_DEVICE, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.HID_HOST, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.LE_AUDIO, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.LE_AUDIO_BROADCAST, pList)
                        + checkIsProfileEnabledInList(
                                BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.MAP, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.MAP_CLIENT, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.OPP, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.PAN, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.PBAP, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.PBAP_CLIENT, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.SAP, pList)
                        + checkIsProfileEnabledInList(BluetoothProfile.VOLUME_CONTROL, pList);

        assertWithMessage(
                        "Config does not match adapter hardware support. CHECK THE PREVIOUS LOGS.")
                .that(wrong_config)
                .isEqualTo(0);
    }

    private int checkIsProfileEnabled(int profile, int adapterSupport) {
        final boolean isEnabled = isProfileEnabled(profile);
        final boolean isSupported = BluetoothStatusCodes.FEATURE_SUPPORTED == adapterSupport;

        // isEnabled => isSupported
        if (!isEnabled || isSupported) {
            return 0;
        }
        Log.e(
                TAG,
                "Profile config does not match for profile: "
                        + BluetoothProfile.getProfileName(profile)
                        + ". Config currently return: "
                        + isProfileEnabled(profile)
                        + ". Adapter support return: "
                        + adapterSupport);
        return 1;
    }

    @Test
    public void profileEnabledValue() {
        assumeTrue(mHasBluetooth);

        int wrong_config =
                checkIsProfileEnabled(BluetoothProfile.LE_AUDIO, mAdapter.isLeAudioSupported())
                        + checkIsProfileEnabled(
                                BluetoothProfile.LE_AUDIO_BROADCAST,
                                mAdapter.isLeAudioBroadcastSourceSupported())
                        + checkIsProfileEnabled(
                                BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT,
                                mAdapter.isLeAudioBroadcastAssistantSupported());

        assertWithMessage(
                        "Config does not match adapter hardware support. CHECK THE PREVIOUS LOGS.")
                .that(wrong_config)
                .isEqualTo(0);
    }

    @Test
    public void bleCDDRequirement() {
        assumeTrue(mHasBluetooth);

        // If device implementations return true for isLeAudioSupported():
        // [C-7-5] MUST enable simultaneously:
        //      BAP unicast client,
        //      CSIP set coordinator,
        //      MCP server,
        //      VCP controller,
        //      CCP server,
        if (mAdapter.isLeAudioSupported() == BluetoothStatusCodes.FEATURE_SUPPORTED) {
            assertThat(BluetoothProperties.isProfileBapUnicastClientEnabled().orElse(false))
                    .isTrue();
            assertThat(BluetoothProperties.isProfileCsipSetCoordinatorEnabled().orElse(false))
                    .isTrue();
            assertThat(BluetoothProperties.isProfileMcpServerEnabled().orElse(false)).isTrue();
            assertThat(BluetoothProperties.isProfileVcpControllerEnabled().orElse(false)).isTrue();
            assertThat(BluetoothProperties.isProfileCcpServerEnabled().orElse(false)).isTrue();
        }

        // If device implementations return true for isLeAudioBroadcastSourceSupported():
        // [C-8-2] MUST enable simultaneously:
        //      BAP broadcast source,
        //      BAP broadcast assistant
        if (mAdapter.isLeAudioBroadcastSourceSupported()
                == BluetoothStatusCodes.FEATURE_SUPPORTED) {
            assertThat(BluetoothProperties.isProfileBapBroadcastSourceEnabled().orElse(false))
                    .isTrue();
            assertThat(BluetoothProperties.isProfileBapBroadcastAssistEnabled().orElse(false))
                    .isTrue();
        }
    }

    /**
     * Get the current enabled status of a given profile.
     *
     * <p>This method also adds default value to profile enable state based on the designed logic of
     * the Android framework. For example: <br>
     * {@link BluetoothProfile#GATT} is always enabled by default <br>
     * {@link BluetoothProfile#HEARING_AID} should be enabled by default except for Watch,
     * Automotive, and TV
     *
     * @param profile a Bluetooth profile from {@link BluetoothProfile}
     * @return true if the profile should be enabled
     */
    private static boolean isProfileEnabled(int profile) {
        switch (profile) {
            case BluetoothProfile.A2DP -> {
                return BluetoothProperties.isProfileA2dpSourceEnabled().orElse(false);
            }
            case BluetoothProfile.A2DP_SINK -> {
                return BluetoothProperties.isProfileA2dpSinkEnabled().orElse(false);
            }
            // Hidden profile
            // case BluetoothProfile.AVRCP:
            //     return BluetoothProperties.isProfileAvrcpTargetEnabled().orElse(false);
            case BluetoothProfile.AVRCP_CONTROLLER -> {
                return BluetoothProperties.isProfileAvrcpControllerEnabled().orElse(false);
            }
            case BluetoothProfile.CSIP_SET_COORDINATOR -> {
                return BluetoothProperties.isProfileCsipSetCoordinatorEnabled().orElse(false);
            }
            case BluetoothProfile.GATT -> {
                return BluetoothProperties.isProfileGattEnabled().orElse(true);
            }
            case BluetoothProfile.HAP_CLIENT -> {
                return BluetoothProperties.isProfileHapClientEnabled().orElse(false);
            }
            case BluetoothProfile.HEADSET -> {
                return BluetoothProperties.isProfileHfpAgEnabled().orElse(false);
            }
            case BluetoothProfile.HEADSET_CLIENT -> {
                return BluetoothProperties.isProfileHfpHfEnabled().orElse(false);
            }
            case BluetoothProfile.HEARING_AID -> {
                var context = InstrumentationRegistry.getInstrumentation().getContext();
                if (!TestUtil.isBleSupported(context)) {
                    return false;
                }
                boolean default_value = true;
                if (TestUtil.isAutomotive(context)
                        || TestUtil.isWatch(context)
                        || TestUtil.isTv(context)) {
                    default_value = false;
                }
                return BluetoothProperties.isProfileAshaCentralEnabled().orElse(default_value);
            }
            case BluetoothProfile.HID_DEVICE -> {
                return BluetoothProperties.isProfileHidDeviceEnabled().orElse(false);
            }
            case BluetoothProfile.HID_HOST -> {
                return BluetoothProperties.isProfileHidHostEnabled().orElse(false);
            }
            case BluetoothProfile.LE_AUDIO -> {
                return BluetoothProperties.isProfileBapUnicastClientEnabled().orElse(false);
            }
            case BluetoothProfile.LE_AUDIO_BROADCAST -> {
                return BluetoothProperties.isProfileBapBroadcastSourceEnabled().orElse(false);
            }
            case BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT -> {
                return BluetoothProperties.isProfileBapBroadcastAssistEnabled().orElse(false);
            }
            // Hidden profile
            // case BluetoothProfile.LE_CALL_CONTROL:
            //     return BluetoothProperties.isProfileCcpServerEnabled().orElse(false);
            case BluetoothProfile.MAP -> {
                return BluetoothProperties.isProfileMapServerEnabled().orElse(false);
            }
            case BluetoothProfile.MAP_CLIENT -> {
                return BluetoothProperties.isProfileMapClientEnabled().orElse(false);
            }
            // Hidden profile
            // case BluetoothProfile.MCP_SERVER:
            //     return BluetoothProperties.isProfileMcpServerEnabled().orElse(false);
            case BluetoothProfile.OPP -> {
                return BluetoothProperties.isProfileOppEnabled().orElse(false);
            }
            case BluetoothProfile.PAN -> {
                return BluetoothProperties.isProfilePanNapEnabled().orElse(false)
                        || BluetoothProperties.isProfilePanPanuEnabled().orElse(false);
            }
            case BluetoothProfile.PBAP -> {
                return BluetoothProperties.isProfilePbapServerEnabled().orElse(false);
            }
            case BluetoothProfile.PBAP_CLIENT -> {
                return BluetoothProperties.isProfilePbapClientEnabled().orElse(false);
            }
            case BluetoothProfile.SAP -> {
                return BluetoothProperties.isProfileSapServerEnabled().orElse(false);
            }
            case BluetoothProfile.VOLUME_CONTROL -> {
                return BluetoothProperties.isProfileVcpControllerEnabled().orElse(false);
            }
            default -> {
                return false;
            }
        }
    }
}
