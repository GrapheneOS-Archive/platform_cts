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

package android.computercontrol.testapp.app

import android.app.Activity
import android.content.Intent
import android.computercontrol.testapp.common.Action
import android.computercontrol.testapp.common.Interaction
import android.os.Bundle

class DeviceAssociationActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Start service to capture its deviceId
        startService(Intent(this, DeviceAssociationService::class.java))

        // We will just report after a small delay to ensure service and provider have initialized.
        // Actually, the provider is initialized on app startup, and service starts very fast.
        window.decorView.postDelayed({
            InteractionSender.sendInteractionAsync(
                Interaction(
                    Action.DeviceAssociationReport(
                        activityDeviceId = deviceId,
                        applicationDeviceId = applicationContext.deviceId,
                        serviceDeviceId = DeviceAssociationService.sDeviceId ?: -1,
                        providerDeviceId = DeviceAssociationProvider.sDeviceId ?: -1,
                        displayId = display?.displayId ?: -1
                    )
                )
            )
        }, 1000)
    }
}
