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
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.BluetoothSocketException
import android.bluetooth.BluetoothSocketSettings
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Build
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiLevelUtil
import com.google.common.truth.Expect
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import java.util.UUID
import kotlin.test.assertFailsWith
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Test for Bluetooth Socket Settings {@link BluetoothSocketSettings}. */
@RunWith(AndroidJUnit4::class)
@SmallTest
class BluetoothSocketSettingsTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    @get:Rule val expect = Expect.create()

    private val adapter = BlockingBluetoothAdapter.adapter

    private lateinit var fakeDevice: BluetoothDevice

    @Before
    fun setUp() {
        TestUtil.dropPermissionAsShellUid()
        assumeTrue(ApiLevelUtil.isAtLeast(Build.VERSION_CODES.VANILLA_ICE_CREAM))
        assumeTrue(InstrumentationRegistry.getInstrumentation().context.isBleSupported())
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        fakeDevice = adapter.getRemoteDevice(FAKE_DEVICE_ADDRESS)
    }

    /* Helper utilities */
    private fun createServerSocketUsingSettings(settings: BluetoothSocketSettings) {
        assertFailsWith<SecurityException> { adapter.listenUsingSocketSettings(settings) }
        val serverSocket: BluetoothServerSocket
        Permissions.withPermissions(BLUETOOTH_CONNECT).use {
            serverSocket = adapter.listenUsingSocketSettings(settings)
        }
        assertThat(serverSocket).isNotNull()
        serverSocket.close()
    }

    private fun createServerSocketUsingSettingsAndComparePsm(
        settings: BluetoothSocketSettings,
        psm: Int,
    ) {
        assertFailsWith<SecurityException> { adapter.listenUsingSocketSettings(settings) }
        val serverSocket: BluetoothServerSocket
        Permissions.withPermissions(BLUETOOTH_CONNECT).use {
            serverSocket = adapter.listenUsingSocketSettings(settings)
        }
        assertThat(serverSocket).isNotNull()
        /* Specifying PSM as input to LECoC Server is not allowed for non-Bluetooth privileged
         * applications & it should never host the LE CoC Server on the input PSM channel.
         * As CTS is a non-Bluetooth privileged application, this ensures validation of fixed
         * PSM usage being limited only to Bluetooth privileged applications.
         * This particular test has a random chance of failing when randomly allocated
         * PSM matches the input PSM
         */
        assertThat(serverSocket.psm).isNotEqualTo(psm)
        serverSocket.close()
    }

    private fun createServerSocketUsingSettings(
        settings: BluetoothSocketSettings,
        requiredPermissions: List<String>,
    ) {
        Permissions.enforceEachPermissions(
            {
                try {
                    adapter.listenUsingSocketSettings(settings)
                    true
                } catch (e: IOException) {
                    false
                }
            },
            requiredPermissions,
        )
        val serverSocket: BluetoothServerSocket
        Permissions.withPermissions(*requiredPermissions.toTypedArray()).use {
            serverSocket = adapter.listenUsingSocketSettings(settings)
        }
        assertThat(serverSocket).isNotNull()
        serverSocket.close()
    }

    private fun createClientSocketUsingSettings(settings: BluetoothSocketSettings) {
        val socket: BluetoothSocket
        Permissions.withPermissions(BLUETOOTH_CONNECT).use {
            socket = fakeDevice.createUsingSocketSettings(settings)
        }
        assertThat(socket).isNotNull()
        // should be in disconnected state
        assertThat(socket.isConnected).isFalse()
        socket.close()
    }

    private fun getClientSocketUsingSettings(settings: BluetoothSocketSettings): BluetoothSocket {
        val socket: BluetoothSocket
        Permissions.withPermissions(BLUETOOTH_CONNECT).use {
            socket = fakeDevice.createUsingSocketSettings(settings)
        }
        assertThat(socket).isNotNull()
        return socket
    }

    private fun isLeCocSocketOffloadSupported(): Boolean =
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.isLeCocSocketOffloadSupported
        }

    private fun isRfcommSocketOffloadSupported(): Boolean =
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.isRfcommSocketOffloadSupported
        }

    /* BluetoothSocketSettings interface related tests */
    @Test
    fun createBluetoothSocketSettingsFromBuilder() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(TEST_SOCKET_TYPE)
                .setRfcommServiceName(TEST_SERVICE_NAME)
                .setRfcommUuid(TEST_UUID)
                .build()

        expect.that(settings.socketType).isEqualTo(TEST_SOCKET_TYPE)
        expect.that(settings.rfcommServiceName).isEqualTo(TEST_SERVICE_NAME)
        expect.that(settings.rfcommUuid).isEqualTo(TEST_UUID)
    }

    @Test
    fun createBluetoothLeCoCSocketSettingsFromBuilder() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setL2capPsm(FAKE_PSM)
                .build()

        expect.that(settings.socketType).isEqualTo(BluetoothSocket.TYPE_LE)
        expect.that(settings.l2capPsm).isEqualTo(FAKE_PSM)
    }

    @Test
    fun createBluetoothOffloadSocketSettingsFromBuilder() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(false)
                .setAuthenticationRequired(false)
                .setDataPath(BluetoothSocketSettings.DATA_PATH_HARDWARE_OFFLOAD)
                .setSocketName(TEST_SOCKET_NAME)
                .setHubId(TEST_HUB_ID)
                .setEndpointId(TEST_ENDPOINT_ID)
                .setRequestedMaximumPacketSize(TEST_MAX_RX_PACKET_SIZE)
                .build()

        expect.that(settings.socketType).isEqualTo(BluetoothSocket.TYPE_LE)
        expect.that(settings.isEncryptionRequired).isFalse()
        expect.that(settings.isAuthenticationRequired).isFalse()
        expect.that(settings.dataPath).isEqualTo(BluetoothSocketSettings.DATA_PATH_HARDWARE_OFFLOAD)
        expect.that(settings.socketName).isEqualTo(TEST_SOCKET_NAME)
        expect.that(settings.hubId).isEqualTo(TEST_HUB_ID)
        expect.that(settings.endpointId).isEqualTo(TEST_ENDPOINT_ID)
        expect.that(settings.requestedMaximumPacketSize).isEqualTo(TEST_MAX_RX_PACKET_SIZE)
    }

    @Test
    fun illegalArgumentsToBuilder() {
        val builder = BluetoothSocketSettings.Builder()

        // No support for sockets of TYPE_L2CAP
        assertFailsWith<IllegalArgumentException> {
            builder.setSocketType(BluetoothSocket.TYPE_L2CAP).setL2capPsm(FAKE_PSM).build()
        }

        // No support for sockets of TYPE_SCO
        assertFailsWith<IllegalArgumentException> {
            builder.setSocketType(BluetoothSocket.TYPE_SCO).setL2capPsm(FAKE_PSM).build()
        }

        // Building Socket settings of TYPE_RFCOMM with L2CAP psm is not allowed
        assertFailsWith<IllegalArgumentException> {
            builder.setSocketType(BluetoothSocket.TYPE_RFCOMM).setL2capPsm(FAKE_PSM).build()
        }

        // Building Socket settings of TYPE_LE with Rfcomm UUID is not allowed
        assertFailsWith<IllegalArgumentException> {
            builder.setSocketType(BluetoothSocket.TYPE_LE).setRfcommUuid(TEST_UUID).build()
        }

        // Building Socket settings of TYPE_LE with L2CAP PSM not in the valid range (128 to 255)
        assertFailsWith<IllegalArgumentException> {
            builder.setSocketType(BluetoothSocket.TYPE_LE).setL2capPsm(0).build()
        }
    }

    @Test
    fun illegalArgumentsForOffloadSocketToBuilder() {
        val builder = BluetoothSocketSettings.Builder()
        // Building Socket settings of DATA_PATH_HARDWARE_OFFLOAD requires to set hub ID and
        // endpoint ID
        assertFailsWith<IllegalArgumentException> {
            builder
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setDataPath(BluetoothSocketSettings.DATA_PATH_HARDWARE_OFFLOAD)
                .setHubId(TEST_HUB_ID)
                .build()
        }

        // Building Socket settings of DATA_PATH_HARDWARE_OFFLOAD with max packet size not in the
        // valid range. The valid max packet size should not be smaller than 0.
        assertFailsWith<IllegalArgumentException> {
            builder
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setDataPath(BluetoothSocketSettings.DATA_PATH_HARDWARE_OFFLOAD)
                .setHubId(TEST_HUB_ID)
                .setEndpointId(TEST_ENDPOINT_ID)
                .setRequestedMaximumPacketSize(-1)
                .build()
        }
    }

    /* Server socket creation related tests : BluetoothAdapter#listenUsingSocketSettings*/
    @Test
    fun createListeningInsecureRfcommSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_RFCOMM)
                .setEncryptionRequired(false)
                .setAuthenticationRequired(false)
                .setRfcommUuid(TEST_UUID)
                .build()
        createServerSocketUsingSettings(settings)
    }

    @Test
    fun createListeningEncryptOnlyRfcommSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_RFCOMM)
                .setEncryptionRequired(true)
                .setAuthenticationRequired(false)
                .setRfcommServiceName(TEST_SERVICE_NAME)
                .setRfcommUuid(TEST_UUID)
                .build()
        createServerSocketUsingSettings(settings)
    }

    @Test
    fun createListeningEncryptedAndAuthenticatedRfcommSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_RFCOMM)
                .setEncryptionRequired(true)
                .setAuthenticationRequired(true)
                .setRfcommServiceName(TEST_SERVICE_NAME)
                .setRfcommUuid(TEST_UUID)
                .build()
        createServerSocketUsingSettings(settings)
    }

    @Test
    fun createListeningInsecureLeCocSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(false)
                .setAuthenticationRequired(false)
                .build()

        createServerSocketUsingSettings(settings)
    }

    @Test
    fun createListeningEncryptOnlyLeCocSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(true)
                .setAuthenticationRequired(false)
                .build()

        createServerSocketUsingSettings(settings)
    }

    @Test
    fun createListeningEncryptedAndAuthenticatedLeCocSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(true)
                .setAuthenticationRequired(true)
                .build()

        createServerSocketUsingSettings(settings)
    }

    @Test
    fun createListeningInsecureLeCocSocketWithFixedPsm() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(false)
                .setAuthenticationRequired(false)
                .setL2capPsm(0xFE)
                .build()

        createServerSocketUsingSettingsAndComparePsm(settings, 0xFE)
    }

    @Test
    fun createListeningInsecureRfcommOffloadSocket() {
        assumeTrue(isRfcommSocketOffloadSupported())
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_RFCOMM)
                .setEncryptionRequired(false)
                .setAuthenticationRequired(false)
                .setRfcommUuid(TEST_UUID)
                .setDataPath(BluetoothSocketSettings.DATA_PATH_HARDWARE_OFFLOAD)
                .setSocketName(TEST_SOCKET_NAME)
                .setHubId(TEST_HUB_ID)
                .setEndpointId(TEST_ENDPOINT_ID)
                .setRequestedMaximumPacketSize(TEST_MAX_RX_PACKET_SIZE)
                .build()

        createServerSocketUsingSettings(settings, listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT))
    }

    @Test
    fun createListeningInsecureLeCocOffloadSocket() {
        assumeTrue(isLeCocSocketOffloadSupported())
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(false)
                .setAuthenticationRequired(false)
                .setDataPath(BluetoothSocketSettings.DATA_PATH_HARDWARE_OFFLOAD)
                .setSocketName(TEST_SOCKET_NAME)
                .setHubId(TEST_HUB_ID)
                .setEndpointId(TEST_ENDPOINT_ID)
                .setRequestedMaximumPacketSize(TEST_MAX_RX_PACKET_SIZE)
                .build()

        createServerSocketUsingSettings(settings, listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT))
    }

    /* Client socket creation related tests : BluetoothDevice#createUsingSocketSettings */
    @Test
    fun createClientInsecureRfcommSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_RFCOMM)
                .setEncryptionRequired(false)
                .setAuthenticationRequired(false)
                .setRfcommServiceName(TEST_SERVICE_NAME)
                .setRfcommUuid(TEST_UUID)
                .build()
        createClientSocketUsingSettings(settings)
    }

    @Test
    fun createClientEncryptOnlyRfcommSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_RFCOMM)
                .setEncryptionRequired(true)
                .setAuthenticationRequired(false)
                .setRfcommServiceName(TEST_SERVICE_NAME)
                .setRfcommUuid(TEST_UUID)
                .build()
        createClientSocketUsingSettings(settings)
    }

    @Test
    fun createClientEncryptedAndAuthenticatedRfcommSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_RFCOMM)
                .setEncryptionRequired(true)
                .setAuthenticationRequired(true)
                .setRfcommServiceName(TEST_SERVICE_NAME)
                .setRfcommUuid(TEST_UUID)
                .build()
        createClientSocketUsingSettings(settings)
    }

    @Test
    fun createClientInsecureLeCocSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(false)
                .setL2capPsm(FAKE_PSM)
                .setAuthenticationRequired(false)
                .build()

        createClientSocketUsingSettings(settings)
    }

    @Test
    fun createClientEncryptOnlyLeCocSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(true)
                .setL2capPsm(FAKE_PSM)
                .setAuthenticationRequired(false)
                .build()

        createClientSocketUsingSettings(settings)
    }

    @Test
    fun createClientEncryptedAndAuthenticatedLeCocSocket() {
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(true)
                .setL2capPsm(FAKE_PSM)
                .setAuthenticationRequired(true)
                .build()

        createClientSocketUsingSettings(settings)
    }

    @Test
    fun createClientInsecureRfcommOffloadSocket() {
        assumeTrue(isRfcommSocketOffloadSupported())
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_RFCOMM)
                .setEncryptionRequired(false)
                .setAuthenticationRequired(false)
                .setRfcommServiceName(TEST_SERVICE_NAME)
                .setRfcommUuid(TEST_UUID)
                .setDataPath(BluetoothSocketSettings.DATA_PATH_HARDWARE_OFFLOAD)
                .setSocketName(TEST_SOCKET_NAME)
                .setHubId(TEST_HUB_ID)
                .setEndpointId(TEST_ENDPOINT_ID)
                .setRequestedMaximumPacketSize(TEST_MAX_RX_PACKET_SIZE)
                .build()

        createClientSocketUsingSettings(settings)
    }

    @Test
    fun createClientInsecureLeCocOffloadSocket() {
        assumeTrue(isLeCocSocketOffloadSupported())
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(false)
                .setL2capPsm(FAKE_PSM)
                .setAuthenticationRequired(false)
                .setDataPath(BluetoothSocketSettings.DATA_PATH_HARDWARE_OFFLOAD)
                .setSocketName(TEST_SOCKET_NAME)
                .setHubId(TEST_HUB_ID)
                .setEndpointId(TEST_ENDPOINT_ID)
                .setRequestedMaximumPacketSize(TEST_MAX_RX_PACKET_SIZE)
                .build()

        createClientSocketUsingSettings(settings)
    }

    @Test
    fun testRetrievingSocketIdOnDisconnectedSocket() {
        assumeTrue(isLeCocSocketOffloadSupported())
        val settings =
            BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_LE)
                .setEncryptionRequired(false)
                .setL2capPsm(FAKE_PSM)
                .setAuthenticationRequired(false)
                .setDataPath(BluetoothSocketSettings.DATA_PATH_HARDWARE_OFFLOAD)
                .setSocketName(TEST_SOCKET_NAME)
                .setHubId(TEST_HUB_ID)
                .setEndpointId(TEST_ENDPOINT_ID)
                .setRequestedMaximumPacketSize(TEST_MAX_RX_PACKET_SIZE)
                .build()

        val sock = getClientSocketUsingSettings(settings)
        assertFailsWith<BluetoothSocketException> { sock.socketId }
        sock.close()
    }

    companion object {
        private const val TEST_SERVICE_NAME = "Test"
        private const val TEST_SOCKET_TYPE = BluetoothSocket.TYPE_RFCOMM
        private val TEST_UUID = UUID.fromString("0000110a-0000-1000-8000-00805f9b34fb")
        private const val FAKE_DEVICE_ADDRESS = "00:11:22:AA:BB:CC"
        private const val FAKE_PSM = 128
        private const val TEST_SOCKET_NAME = "TestOffloadSocket"
        private const val TEST_HUB_ID = 1L
        private const val TEST_ENDPOINT_ID = 2L
        private const val TEST_MAX_RX_PACKET_SIZE = 2048
    }
}
