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

package android.app.cts

import android.app.AppInteractionManager
import android.app.AppInteractionManager.ACTION_REQUEST_APP_INTERACTION_ACCESS
import android.content.Context
import android.content.Intent
import android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.core.app.ApplicationProvider
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@RequiresFlagsEnabled(FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppInteractionManagerTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    // Class instantiation occurs before test rules are evaluated; instantiating inline would
    // trigger a NPE when resolving the system service if the flag is disabled.
    private lateinit var appInteractionManager: AppInteractionManager

    @Before
    fun setup() {
        appInteractionManager = context.getSystemService(AppInteractionManager::class.java)!!
    }

    @ApiTest(apis = ["android.app.AppInteractionManager#createRequestAppInteractionAccessIntent"])
    @Test
    fun testCreateRequestAppInteractionAccessIntent() {
        val testPkgName = "com.android.test"
        val intent = appInteractionManager.createRequestAccessIntent(testPkgName)
        assertWithMessage("Expected intent action to be ${ACTION_REQUEST_APP_INTERACTION_ACCESS}")
            .that(intent.action)
            .isEqualTo(ACTION_REQUEST_APP_INTERACTION_ACCESS)
        assertWithMessage("Expected targetPackage to be included in intent")
            .that(intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME))
            .isEqualTo(testPkgName)
        assertWithMessage("Expected intent to be directed to PermissionController")
            .that(intent.getPackage())
            .isEqualTo(context.packageManager.permissionControllerPackageName)
    }
}
