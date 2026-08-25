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
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper
import android.app.appfunctions.testutils.AppFunctionUtils
import android.content.Intent
import android.net.Uri
import android.os.allowlist.AllowlistManager
import android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED
import android.provider.Settings
import android.server.wm.WindowManagerStateHelper
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.annotations.RequireRunOnInitialUser
import com.android.bedstead.nene.TestApis
import com.android.compatibility.common.util.FeatureUtil
import com.android.compatibility.common.util.UiAutomatorUtils2.waitFindObject
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
@RequireRunOnInitialUser
class AppInteractionUiTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val uiDevice = UiDevice.getInstance(instrumentation)

    // Relying on the already verified AppFunction test utilities
    private val agentPackageName = AppFunctionMetadataTestHelper.AgentHelperApp.PACKAGE_NAME
    private val targetPackageName = AppFunctionMetadataTestHelper.HelperApp.PACKAGE_NAME

    companion object {
        @JvmField
        @ClassRule
        @Rule
        val sDeviceState: DeviceState = DeviceState()
        private const val TIMEOUT_MS = 10_000L
    }

    @Before
    fun setUp() {
        assumeFalse(FeatureUtil.isAutomotive() || FeatureUtil.isWatch() || FeatureUtil.isTV())
        AppFunctionUtils.setInteractionAllowlistWithAgentMetadata(
            AppFunctionMetadataTestHelper.AgentHelperApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED to true,
            listOf(AppFunctionMetadataTestHelper.HelperApp.TEST_ALLOWLIST_PACKAGE)
        )
    }

    @After
    fun tearDown() {
        AppFunctionUtils.clearInteractionAllowlist()
        uiDevice.pressHome()
    }

    @Test
    fun testPermissionManagerShowsAutomation() {
        // 1. Open the Permission Manager page
        val intent = Intent(Intent.ACTION_MANAGE_PERMISSIONS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        TestApis.permissions().withPermission(
            android.Manifest.permission.GRANT_RUNTIME_PERMISSIONS
        ).use {
            TestApis.activities().startActivity(intent)
        }

        // 2. Ensure the "Automation" label is visible on the screen
        val automationLabel = waitFindObject(By.text("Automation"))
        assertThat(automationLabel).isNotNull()
    }

    @Test
    fun testAppPermissionsShowsAutomation() {
        val intent = Intent(Intent.ACTION_MANAGE_APP_PERMISSIONS).apply {
            putExtra(Intent.EXTRA_PACKAGE_NAME, targetPackageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        TestApis.permissions().withPermission(
            android.Manifest.permission.GRANT_RUNTIME_PERMISSIONS
        ).use {
            TestApis.activities().startActivity(intent)
        }

        // Verify the "Automation" category is visible inside App Permissions
        val automationCategory = waitFindObject(By.text("Automation"))
        assertThat(automationCategory).isNotNull()
    }

    @Test
    fun testAgentAppInfoShowsAutomation() {
        // 1. Open application details settings for the agent app package
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$agentPackageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        TestApis.activities().startActivity(intent)

        // 2. Safely scroll the list downward until we find the preference text
        try {
            val scrollable = UiScrollable(UiSelector().scrollable(true))
            scrollable.scrollTextIntoView("Automation")
        } catch (e: Exception) {
            // Fallback gracefully if no scrollable container is exposed on this UI
        }

        // 3. Wait for the preference and click it.
        val automationPreference = waitFindObject(By.text("Automation"))
        assertThat(automationPreference).isNotNull()
        automationPreference.click()

        // Verify that the agent interaction activity is open
        waitForTargetActivity(Intent(AppInteractionManager.ACTION_MANAGE_INTERACTOR_ACCESS))
    }

    private fun waitForTargetActivity(intent: Intent) {
        val targetActivity = intent.resolveActivity(context.packageManager)
        checkNotNull(targetActivity) { "Failed to resolve activity for intent: $intent" }
        WindowManagerStateHelper().waitForValidState(targetActivity)
    }
}
