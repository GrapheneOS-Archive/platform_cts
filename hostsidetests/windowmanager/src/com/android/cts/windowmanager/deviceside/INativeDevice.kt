/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.cts.windowmanager.deviceside

import com.android.tradefed.device.IManagedTestDevice
import com.android.tradefed.device.INativeDevice
import com.android.tradefed.log.LogUtil.CLog
import com.android.tradefed.util.CommandStatus
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals

private const val DEVICE_NOT_AVAILABLE_TIMEOUT_MS = 20_000L
private const val BROADCAST_IDLE_TIMEOUT_MINUTES = 2L

/**
 * A minimalistic version of [INativeDevice.reboot] to invoke the reboot sequence in system services
 * without the root access. It is critical to the proper shutdown sequence in system services.
 */
fun INativeDevice.frameworkReboot() {
    val rebootResult =
        executeAdbV2Command(*"shell svc power reboot --no-wait".split(" ").toTypedArray())
    assertEquals("Failed to framework reboot device", 0, rebootResult.exitCode)
    assertEquals(
        "Failed to framework reboot device: ${rebootResult.stderr}",
        "",
        rebootResult.stderr,
    )
    if (this is IManagedTestDevice) {
        if (!monitor.waitForDeviceNotAvailable(DEVICE_NOT_AVAILABLE_TIMEOUT_MS)) {
            CLog.w(
                "Didn't detect device %s becoming unavailable after framework reboot within " +
                    "%dms",
                serialNumber,
                DEVICE_NOT_AVAILABLE_TIMEOUT_MS,
            )
        }
    } else {
        CLog.w(
            "Device %s isn't a IManagedTestDevice. Can't wait until it's unavailable.",
            serialNumber,
        )
    }
    connection.reconnect(serialNumber)
    waitForDeviceAvailable()
    waitForPostRebootReady()
}

/**
 * Waits for post-boot startup broadcasts to idle and handler loopers to drain before proceeding
 * with tests.
 *
 * After a device reboot, the framework dispatches a large volume of startup broadcasts (e.g.,
 * ACTION_BOOT_COMPLETED). This triggers numerous background process forks, JIT compilation, and
 * high memory/CPU pressure. If device-side test instrumentation is started immediately, LMKD may
 * kill the test process due to memory pressure.
 */
private fun INativeDevice.waitForPostRebootReady() {
    // Wait for all startup broadcasts and handler loopers to drain
    CLog.i(
        "Waiting up to %d minutes for broadcast queues to idle...",
        BROADCAST_IDLE_TIMEOUT_MINUTES,
    )
    val cmdResult =
        executeShellV2Command(
            "am wait-for-broadcast-idle --flush-broadcast-loopers",
            BROADCAST_IDLE_TIMEOUT_MINUTES,
            TimeUnit.MINUTES,
            0,
        )
    assertEquals(
        "am wait-for-broadcast-idle failed or timed out: ${cmdResult.stderr}",
        CommandStatus.SUCCESS,
        cmdResult.status,
    )
    assertEquals(
        "am wait-for-broadcast-idle returned non-zero exit code: ${cmdResult.stderr}",
        0,
        cmdResult.exitCode,
    )
}
