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

package android.bluetooth.cts

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.BLUETOOTH_PRIVILEGED
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil.hasBluetooth
import android.bluetooth.test_utils.TestUtil.isAutomotive
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.bluetooth.test_utils.TestUtil.isTv
import android.bluetooth.test_utils.TestUtil.isWatch
import android.sysprop.BluetoothProperties
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val TAG = "BluetoothConfigTest"

@RunWith(AndroidJUnit4::class)
@SmallTest
class BluetoothConfigTest {

    private val adapter = BlockingBluetoothAdapter.adapter
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.context
    private val uiAutomation = instrumentation.uiAutomation
    private var hasBluetooth = false

    @Before
    fun setUp() {
        hasBluetooth = context.hasBluetooth()
        if (!hasBluetooth) return
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
    }

    @After
    fun tearDown() {
        if (!hasBluetooth) return
        uiAutomation.dropShellPermissionIdentity()
    }

    private fun checkIsProfileEnabledInList(profile: Int, supportedProfiles: List<Int>): Int {
        val isEnabled = isProfileEnabled(profile)
        val isSupported = profile in supportedProfiles

        // isEnabled => isSupported
        if (isEnabled && !isSupported) {
            val profileName = BluetoothProfile.getProfileName(profile)
            Log.e(
                TAG,
                "Profile config does not match for profile: $profileName. " +
                    "Config currently return: $isEnabled. Is profile in the list: $isSupported",
            )
            return 1
        }
        return 0
    }

    @Test
    fun profileEnabledValueInList() {
        assumeTrue(hasBluetooth)

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        val pList = adapter.supportedProfiles
        val profilesToCheck =
            listOf(
                BluetoothProfile.A2DP,
                BluetoothProfile.A2DP_SINK,
                BluetoothProfile.AVRCP_CONTROLLER,
                BluetoothProfile.CSIP_SET_COORDINATOR,
                BluetoothProfile.GATT,
                BluetoothProfile.HAP_CLIENT,
                BluetoothProfile.HEADSET,
                BluetoothProfile.HEADSET_CLIENT,
                BluetoothProfile.HEARING_AID,
                BluetoothProfile.HID_DEVICE,
                BluetoothProfile.HID_HOST,
                BluetoothProfile.LE_AUDIO,
                BluetoothProfile.LE_AUDIO_BROADCAST,
                BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT,
                BluetoothProfile.MAP,
                BluetoothProfile.MAP_CLIENT,
                BluetoothProfile.OPP,
                BluetoothProfile.PAN,
                BluetoothProfile.PBAP,
                BluetoothProfile.PBAP_CLIENT,
                BluetoothProfile.SAP,
                BluetoothProfile.VOLUME_CONTROL,
            )
        val wrongConfig = profilesToCheck.sumOf { checkIsProfileEnabledInList(it, pList) }

        assertWithMessage(
                "Config does not match adapter hardware support. CHECK THE PREVIOUS LOGS."
            )
            .that(wrongConfig)
            .isEqualTo(0)
    }

    private fun checkIsProfileEnabled(profile: Int, adapterSupport: Int): Int {
        val isEnabled = isProfileEnabled(profile)
        val isSupported = adapterSupport == BluetoothStatusCodes.FEATURE_SUPPORTED

        // isEnabled => isSupported
        if (isEnabled && !isSupported) {
            val profileName = BluetoothProfile.getProfileName(profile)
            Log.e(
                TAG,
                "Profile config does not match for profile: $profileName. " +
                    "Config currently return: $isEnabled. Adapter support return: $adapterSupport",
            )
            return 1
        }
        return 0
    }

    @Test
    fun profileEnabledValue() {
        assumeTrue(hasBluetooth)

        val profilesWithSupport =
            listOf(
                BluetoothProfile.LE_AUDIO to adapter.isLeAudioSupported,
                BluetoothProfile.LE_AUDIO_BROADCAST to adapter.isLeAudioBroadcastSourceSupported,
                BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT to
                    adapter.isLeAudioBroadcastAssistantSupported,
            )
        val wrongConfig = profilesWithSupport.sumOf { (profile, support) ->
            checkIsProfileEnabled(profile, support)
        }

        assertWithMessage(
                "Config does not match adapter hardware support. CHECK THE PREVIOUS LOGS."
            )
            .that(wrongConfig)
            .isEqualTo(0)
    }

    @Test
    fun bleCDDRequirement() {
        assumeTrue(hasBluetooth)

        // If device implementations return true for isLeAudioSupported():
        // [C-7-5] MUST enable simultaneously:
        //      BAP unicast client,
        //      CSIP set coordinator,
        //      MCP server,
        //      VCP controller,
        //      CCP server,
        if (adapter.isLeAudioSupported == BluetoothStatusCodes.FEATURE_SUPPORTED) {
            assertThat(BluetoothProperties.isProfileBapUnicastClientEnabled().orElse(false))
                .isTrue()
            assertThat(BluetoothProperties.isProfileCsipSetCoordinatorEnabled().orElse(false))
                .isTrue()
            assertThat(BluetoothProperties.isProfileMcpServerEnabled().orElse(false)).isTrue()
            assertThat(BluetoothProperties.isProfileVcpControllerEnabled().orElse(false)).isTrue()
            assertThat(BluetoothProperties.isProfileCcpServerEnabled().orElse(false)).isTrue()
        }

        // If device implementations return true for isLeAudioBroadcastSourceSupported():
        // [C-8-2] MUST enable simultaneously:
        //      BAP broadcast source,
        //      BAP broadcast assistant
        if (adapter.isLeAudioBroadcastSourceSupported == BluetoothStatusCodes.FEATURE_SUPPORTED) {
            assertThat(BluetoothProperties.isProfileBapBroadcastSourceEnabled().orElse(false))
                .isTrue()
            assertThat(BluetoothProperties.isProfileBapBroadcastAssistEnabled().orElse(false))
                .isTrue()
        }
    }

    /**
     * Get the current enabled status of a given profile.
     *
     * This method also adds default value to profile enable state based on the designed logic of
     * the Android framework. For example: <br> [BluetoothProfile.GATT] is always enabled by default
     * <br> [BluetoothProfile.HEARING_AID] should be enabled by default except for Watch,
     * Automotive, and TV
     *
     * @param profile a Bluetooth profile from [BluetoothProfile]
     * @return true if the profile should be enabled
     */
    private fun isProfileEnabled(profile: Int): Boolean {
        return when (profile) {
            BluetoothProfile.A2DP -> {
                BluetoothProperties.isProfileA2dpSourceEnabled().orElse(false)
            }
            BluetoothProfile.A2DP_SINK -> {
                BluetoothProperties.isProfileA2dpSinkEnabled().orElse(false)
            }
            // Hidden profile
            // BluetoothProfile.AVRCP -> {
            //     BluetoothProperties.isProfileAvrcpTargetEnabled().orElse(false)
            // }
            BluetoothProfile.AVRCP_CONTROLLER -> {
                BluetoothProperties.isProfileAvrcpControllerEnabled().orElse(false)
            }
            BluetoothProfile.CSIP_SET_COORDINATOR -> {
                BluetoothProperties.isProfileCsipSetCoordinatorEnabled().orElse(false)
            }
            BluetoothProfile.GATT -> {
                BluetoothProperties.isProfileGattEnabled().orElse(true)
            }
            BluetoothProfile.HAP_CLIENT -> {
                BluetoothProperties.isProfileHapClientEnabled().orElse(false)
            }
            BluetoothProfile.HEADSET -> {
                BluetoothProperties.isProfileHfpAgEnabled().orElse(false)
            }
            BluetoothProfile.HEADSET_CLIENT -> {
                BluetoothProperties.isProfileHfpHfEnabled().orElse(false)
            }
            BluetoothProfile.HEARING_AID -> {
                if (!context.isBleSupported()) {
                    return false
                }
                var defaultValue = true
                if (context.isAutomotive() || context.isWatch() || context.isTv()) {
                    defaultValue = false
                }
                BluetoothProperties.isProfileAshaCentralEnabled().orElse(defaultValue)
            }
            BluetoothProfile.HID_DEVICE -> {
                BluetoothProperties.isProfileHidDeviceEnabled().orElse(false)
            }
            BluetoothProfile.HID_HOST -> {
                BluetoothProperties.isProfileHidHostEnabled().orElse(false)
            }
            BluetoothProfile.LE_AUDIO -> {
                BluetoothProperties.isProfileBapUnicastClientEnabled().orElse(false)
            }
            BluetoothProfile.LE_AUDIO_BROADCAST -> {
                BluetoothProperties.isProfileBapBroadcastSourceEnabled().orElse(false)
            }
            BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT -> {
                BluetoothProperties.isProfileBapBroadcastAssistEnabled().orElse(false)
            }
            // Hidden profile
            // BluetoothProfile.LE_CALL_CONTROL -> {
            //     BluetoothProperties.isProfileCcpServerEnabled().orElse(false)
            // }
            BluetoothProfile.MAP -> {
                BluetoothProperties.isProfileMapServerEnabled().orElse(false)
            }
            BluetoothProfile.MAP_CLIENT -> {
                BluetoothProperties.isProfileMapClientEnabled().orElse(false)
            }
            // Hidden profile
            // BluetoothProfile.MCP_SERVER -> {
            //     BluetoothProperties.isProfileMcpServerEnabled().orElse(false)
            // }
            BluetoothProfile.OPP -> {
                BluetoothProperties.isProfileOppEnabled().orElse(false)
            }
            BluetoothProfile.PAN -> {
                BluetoothProperties.isProfilePanNapEnabled().orElse(false) ||
                    BluetoothProperties.isProfilePanPanuEnabled().orElse(false)
            }
            BluetoothProfile.PBAP -> {
                BluetoothProperties.isProfilePbapServerEnabled().orElse(false)
            }
            BluetoothProfile.PBAP_CLIENT -> {
                BluetoothProperties.isProfilePbapClientEnabled().orElse(false)
            }
            BluetoothProfile.SAP -> {
                BluetoothProperties.isProfileSapServerEnabled().orElse(false)
            }
            BluetoothProfile.VOLUME_CONTROL -> {
                BluetoothProperties.isProfileVcpControllerEnabled().orElse(false)
            }
            else -> false
        }
    }
}
