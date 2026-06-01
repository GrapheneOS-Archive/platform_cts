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
import android.platform.test.annotations.RequiresFlagsEnabled
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.MockitoAnnotations

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_NORMALIZE_COMPUTER_CONTROL)
class ComputerControlVirtualDeviceVisibilityTest {

    @get:Rule val computerControlRule = ComputerControlRule()

    private val context = getInstrumentation().context
    private lateinit var virtualDeviceManager: VirtualDeviceManager

    @Mock
    private lateinit var virtualDeviceListener: VirtualDeviceManager.VirtualDeviceListener

    private lateinit var openMocks: AutoCloseable

    @Before
    fun setUp() {
        openMocks = MockitoAnnotations.openMocks(this)
        virtualDeviceManager = context.getSystemService(VirtualDeviceManager::class.java)!!
        virtualDeviceManager.registerVirtualDeviceListener(
            context.mainExecutor,
            virtualDeviceListener
        )
    }

    @After
    fun tearDown() {
        if (this::virtualDeviceManager.isInitialized) {
            virtualDeviceManager.unregisterVirtualDeviceListener(virtualDeviceListener)
        }
        openMocks.close()
    }

    @Test
    fun computerControlVirtualDevice_isHidden() {
        val params = computerControlRule.createParamsBuilder(context)
            .setTargetPackageNames(listOf("android.computercontrol.testapp"))
            .build()
        computerControlRule.requestSession(params) {
            // Assert that the computer control virtual device is not visible in getVirtualDevices()
            assertThat(virtualDeviceManager.virtualDevices).isEmpty()

            // Assert that onVirtualDeviceCreated was not called
            verifyNoInteractions(virtualDeviceListener)
        }
    }
}
