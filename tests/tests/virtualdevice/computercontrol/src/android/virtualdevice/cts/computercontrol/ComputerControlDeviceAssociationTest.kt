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

package android.virtualdevice.cts.computercontrol

import android.companion.virtual.VirtualDeviceManager
import android.companion.virtualdevice.flags.Flags
import android.computercontrol.testapp.common.Action
import android.computercontrol.testapp.common.TestAppInteractionReceiver
import android.content.Context
import android.platform.test.annotations.RequiresFlagsEnabled
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_COMPUTER_CONTROL_DEFAULT_DEVICE_ID)
class ComputerControlDeviceAssociationTest {

    @get:Rule val computerControlRule = ComputerControlRule()

    private val context = getInstrumentation().context

    @Test
    fun computerControlVirtualDevice_contextsHaveDefaultDeviceId() {
        computerControlRule.launchTestAppAgent(listOf("android.computercontrol.testapp")).use { testAppAgent ->
            TestAppInteractionReceiver(context).use { receiver ->
                testAppAgent.launchApplication(
                    "android.computercontrol.testapp",
                    "android.computercontrol.testapp.app.DeviceAssociationActivity"
                )

                val report = receiver.nextAction<Action.DeviceAssociationReport>()

                // 1. Activity Context
                assertThat(report.activityDeviceId).isEqualTo(Context.DEVICE_ID_DEFAULT)

                // 2. Application Context
                assertThat(report.applicationDeviceId).isEqualTo(Context.DEVICE_ID_DEFAULT)

                // 3. Service Context
                assertThat(report.serviceDeviceId).isEqualTo(Context.DEVICE_ID_DEFAULT)

                // 4. ContentProvider Context
                assertThat(report.providerDeviceId).isEqualTo(Context.DEVICE_ID_DEFAULT)

                // 5. getDeviceIdForDisplayId
                val vdm = context.getSystemService(VirtualDeviceManager::class.java)!!
                val virtualDeviceId = vdm.getDeviceIdForDisplayId(report.displayId)
                assertThat(virtualDeviceId).isEqualTo(Context.DEVICE_ID_DEFAULT)

                // 6. Cannot explicitly create context for the VD
                // We cannot test that Context.createDeviceContext throws for the virtual device id
                // because we cannot get the virtual device id for the this device in the test. The
                // main intention is to make sure that no client process can access it.

                // TODO(b/526974377): Consider making ACCESS_ALL_VIRTUAL_DEVICES permission a role
                // permission and give it to Shell, so we can get the actual ID and test this.
            }
        }
    }
}
