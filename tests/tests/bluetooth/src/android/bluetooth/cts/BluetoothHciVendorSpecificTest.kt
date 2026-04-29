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

import android.Manifest.permission.BLUETOOTH_PRIVILEGED
import android.bluetooth.BluetoothAdapter.BluetoothHciVendorSpecificCallback
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.exceptions.verification.WantedButNotInvoked
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class BluetoothHciVendorSpecificTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context = InstrumentationRegistry.getInstrumentation().context
    private val adapter = BlockingBluetoothAdapter.adapter

    @Before
    fun setUp() {
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
    }

    @Test
    fun register() {
        val callback = mock<BluetoothHciVendorSpecificCallback>()

        // Check permission
        assertFailsWith<SecurityException> {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(),
                context.mainExecutor,
                callback,
            )
        }

        // Check event codes
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(-1, 0x51, 0x60, 0xff),
                    context.mainExecutor,
                    callback,
                )
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(0, 0x52, 0x60, 0xff),
                    context.mainExecutor,
                    callback,
                )
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(0, 0x51, 0x5f, 0xff),
                    context.mainExecutor,
                    callback,
                )
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(0, 0x51, 0x60, 0x100),
                    context.mainExecutor,
                    callback,
                )
            }
        }

        // Check multiple registration
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(0, 0x51, 0x60, 0xff),
                context.mainExecutor,
                callback,
            )

            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(0, 0x51, 0x60, 0xff),
                    context.mainExecutor,
                    mock<BluetoothHciVendorSpecificCallback>(),
                )
            }

            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }
    }

    @Test
    fun unregister() {
        val callback = mock<BluetoothHciVendorSpecificCallback>()

        // Check permission
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(),
                context.mainExecutor,
                callback,
            )
        }

        assertFailsWith<SecurityException> {
            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }

        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }

        // Check unknown unregistration
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            assertFailsWith<IllegalArgumentException> {
                adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
            }

            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(),
                context.mainExecutor,
                callback,
            )

            assertFailsWith<IllegalArgumentException> {
                adapter.unregisterBluetoothHciVendorSpecificCallback(
                    mock<BluetoothHciVendorSpecificCallback>()
                )
            }

            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }

        // Check multiple unregistration
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(),
                context.mainExecutor,
                callback,
            )

            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)

            assertFailsWith<IllegalArgumentException> {
                adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
            }
        }
    }

    @Test
    fun sendCommand() {
        val callback = mock<BluetoothHciVendorSpecificCallback>()

        // Check permission
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(),
                context.mainExecutor,
                callback,
            )
        }

        assertFailsWith<SecurityException> {
            adapter.sendBluetoothHciVendorSpecificCommand(0, byteArrayOf())
        }

        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }

        // Check unregistered callbacks
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            assertFailsWith<IllegalStateException> {
                adapter.sendBluetoothHciVendorSpecificCommand(0, ByteArray(0))
            }
        }

        // Check ocf values
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(),
                context.mainExecutor,
                callback,
            )

            assertFailsWith<IllegalArgumentException> {
                adapter.sendBluetoothHciVendorSpecificCommand(-1, ByteArray(0))
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.sendBluetoothHciVendorSpecificCommand(0x150, ByteArray(0))
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.sendBluetoothHciVendorSpecificCommand(0x15f, ByteArray(0))
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.sendBluetoothHciVendorSpecificCommand(0x400, ByteArray(0))
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.sendBluetoothHciVendorSpecificCommand(0, ByteArray(256))
            }

            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }
    }

    @Test
    fun getVendorCapabilities() {
        val callback = mock<BluetoothHciVendorSpecificCallback>()

        val returnParameters = argumentCaptor<ByteArray>()

        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(),
                context.mainExecutor,
                callback,
            )

            // Send the command Get Vendor Capabilities.
            adapter.sendBluetoothHciVendorSpecificCommand(0x153, byteArrayOf())

            try {
                verify(callback, timeout(1_000))
                    .onCommandComplete(eq(0x153), returnParameters.capture())
            } catch (e: WantedButNotInvoked) {
                // If the command complete event is not received, the controller should have sent a
                // command status event with status UNKNOWN_HCI_COMMAND instead.
                verify(callback).onCommandStatus(eq(0x153), eq(0x1))
                return
            }

            // The command complete event should include at least 1 byte for the status code.
            assertThat(returnParameters.firstValue.size).isAtLeast(1)

            // If the status code is SUCCESS, the response should include at least 9 bytes
            // as specified in the first version of the Get Vendor Capabilities command.
            val status = returnParameters.firstValue[0].toInt()
            val lengthUntilVersionNumber = 9
            if (status == 0) {
                assertThat(returnParameters.firstValue.size).isAtLeast(lengthUntilVersionNumber)
            }

            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_REPORT_VENDOR_EVENTS_FROM_ACL)
    @Test
    fun register_withAclHandleSet() {
        val callback = mock<BluetoothHciVendorSpecificCallback>()

        // Check permission
        assertFailsWith<SecurityException> {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(),
                setOf(),
                context.mainExecutor,
                callback,
            )
        }

        // Check event codes
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(-1, 0x51, 0x60, 0xff),
                    setOf(),
                    context.mainExecutor,
                    callback,
                )
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(0, 0x52, 0x60, 0xff),
                    setOf(),
                    context.mainExecutor,
                    callback,
                )
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(0, 0x51, 0x5f, 0xff),
                    setOf(),
                    context.mainExecutor,
                    callback,
                )
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(0, 0x51, 0x60, 0x100),
                    setOf(),
                    context.mainExecutor,
                    callback,
                )
            }
        }

        // Check acl handles
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(),
                    setOf(0, 0x123, 0x456, 0x789, 0xfff),
                    context.mainExecutor,
                    callback,
                )
            }
            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(),
                    setOf(-1, 0x123, 0x456, 0x789, 0xfff),
                    context.mainExecutor,
                    callback,
                )
            }
            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(),
                    setOf(0x001, 0x123, 0x456, 0x789, 0x1000),
                    context.mainExecutor,
                    callback,
                )
            }
        }

        // Check multiple registration
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(0, 0x51, 0x60, 0xff),
                setOf(1, 0xfff),
                context.mainExecutor,
                callback,
            )

            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(),
                    context.mainExecutor,
                    mock<BluetoothHciVendorSpecificCallback>(),
                )
            }

            assertFailsWith<IllegalArgumentException> {
                adapter.registerBluetoothHciVendorSpecificCallback(
                    setOf(),
                    setOf(),
                    context.mainExecutor,
                    mock<BluetoothHciVendorSpecificCallback>(),
                )
            }

            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_REPORT_VENDOR_EVENTS_FROM_ACL)
    @Test
    fun unregister_withAclHandleSetRegistered() {
        val callback = mock<BluetoothHciVendorSpecificCallback>()
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(0x01),
                setOf(0x001),
                context.mainExecutor,
                callback,
            )
        }
        // check permission
        assertFailsWith<SecurityException> {
            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }

        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }

        // check unknown unregistration
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            assertFailsWith<IllegalArgumentException> {
                adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
            }

            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(),
                setOf(),
                context.mainExecutor,
                callback,
            )

            assertFailsWith<IllegalArgumentException> {
                adapter.unregisterBluetoothHciVendorSpecificCallback(
                    mock<BluetoothHciVendorSpecificCallback>()
                )
            }

            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
        }

        // Check multiple unregistration
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            adapter.registerBluetoothHciVendorSpecificCallback(
                setOf(),
                setOf(),
                context.mainExecutor,
                callback,
            )

            adapter.unregisterBluetoothHciVendorSpecificCallback(callback)

            assertFailsWith<IllegalArgumentException> {
                adapter.unregisterBluetoothHciVendorSpecificCallback(callback)
            }
        }
    }

    // Android doesn't provide method without side-effect and therefore this is not testable in CTS
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    @Test
    fun fakeCallbackCoverage() {
        val callback = mock<BluetoothHciVendorSpecificCallback>()

        callback.onCommandStatus(0, 0)
        callback.onEvent(0, ByteArray(0))
    }

    // Android doesn't provide method without side-effect and therefore this is not testable in CTS
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    // TODO: Remove this test once the flag is fully rolled out.
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_REPORT_VENDOR_EVENTS_FROM_ACL)
    fun fakeCallbackCoverage_onAclEvent() {
        val callback = mock<BluetoothHciVendorSpecificCallback>()
        callback.onAclEvent(0, ByteArray(0))
    }
}
