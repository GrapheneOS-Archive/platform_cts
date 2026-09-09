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

package android.appwidget.cts

import android.app.SearchManager
import android.app.role.RoleManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Process
import android.platform.test.annotations.AppModeFull
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.SearchCondition
import androidx.test.uiautomator.Searchable
import androidx.test.uiautomator.UiDevice
import kotlin.test.Test
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.runner.RunWith

@AppModeFull
@RunWith(AndroidJUnit4::class)
class WidgetRoleIntegrationTest : AppWidgetTestCase() {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val context: Context = instrumentation.targetContext

    @Before
    fun setup() {
        shellCmd("settings put secure search_engine_role_available 0")
    }

    @After
    fun tearDown() {
        shellCmd("settings put secure search_engine_role_available 0")
        shellCmd("pm uninstall $PROVIDER_PACKAGE")
    }

    @Test
    fun runTest() {
        val roleManager: RoleManager = context.getSystemService(RoleManager::class.java)
        await { !roleManager.isRoleAvailable(RoleManager.ROLE_SEARCH_ENGINE) }
        device.pressHome()

        val defaultApp = context.getSystemService(
            SearchManager::class.java
        ).globalSearchActivity.packageName

        val initialProviders = verifyBoundWidgetsForPackage(defaultApp)

        // Change the role assignee
        val myPackageName = instrumentation.context.packageName
        switchRoleHolder(myPackageName)
        val newProviders = verifyBoundWidgetsForPackage(myPackageName)
        // Verify that the number of bound widgets for the original provider decreased
        assertTrue((newProviders[defaultApp] ?: 0) < (initialProviders[defaultApp] ?: 0))

        // Install the new apk and wait for it to be initialized
        shellCmd("pm install -r -d $APK_V1")
        val widgetManager: AppWidgetManager = context.getSystemService(AppWidgetManager::class.java)
        await {
            runCatching { widgetManager.getInstalledProvidersForPackage(
                PROVIDER_PACKAGE,
                Process.myUserHandle()
            )
                .isNotEmpty() }.getOrElse { false }
        }
        switchRoleHolder(PROVIDER_PACKAGE)
        val finalProviders = verifyBoundWidgetsForPackage(PROVIDER_PACKAGE)
        // Verify that the number of bound widgets for myPackageName decreased
        assertTrue((finalProviders[myPackageName] ?: 0) < (newProviders[myPackageName] ?: 0))
    }

    private fun switchRoleHolder(packageName: String) {
        shellCmd("settings put secure search_engine_role_available 1")
        shellCmd("settings put secure user_setup_search_engine $packageName")
        shellCmd("cmd role  add-role-holder android.app.role.SEARCH_ENGINE $packageName")
        await { shellCmd(
            "cmd role get-role-holders android.app.role.SEARCH_ENGINE"
        ).contains(packageName) }
    }

    /**
     * Verifies that [packageName] has at least 1 bound widget and returns the final result from
     * [getBoundWidgetMap]
     */
    private fun verifyBoundWidgetsForPackage(packageName: String): Map<String, Int> {
        var providers = mapOf<String, Int>()
        await {
            providers = getBoundWidgetMap()
            providers.getOrDefault(packageName, 0) > 0
        }
        return providers
    }

    /** Returns a map of package to corresponding number of bound widgets in the current user */
    private fun getBoundWidgetMap(): Map<String, Int> {
        val dump = shellCmd("cmd appwidget dump")
        val map = mutableMapOf<String, Int>()
        var inWidgets = false
        for (line in dump.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed == "Widgets:") {
                inWidgets = true
                continue
            }
            if (inWidgets) {
                if (line.isNotEmpty() && !line.startsWith(" ") && trimmed.endsWith(":")) {
                    break
                }
                if (trimmed.startsWith("provider=")) {
                    val pkg = PKG_REGEX.find(trimmed)?.groupValues?.get(1)
                    val profileId = PROFILE_REGEX.find(trimmed)?.groupValues?.get(1)?.toIntOrNull()
                    if (pkg != null && profileId == context.userId) {
                        map[pkg] = (map[pkg] ?: 0) + 1
                    }
                }
            }
        }
        return map
    }

    private fun shellCmd(cmd: String) = device.executeShellCommand(cmd)

    private fun <T> await(check: () -> T) = device.wait(object : SearchCondition<T>() {
        override fun apply(args: Searchable?): T = check.invoke()
    }, DEFAULT_TIMEOUT)

    companion object {
        private const val DEFAULT_TIMEOUT: Long = 5000
        private val PKG_REGEX = Regex("""componentName=(?:ComponentInfo\{|\{)?([^/]+)/""")
        private val PROFILE_REGEX = Regex("""profile=(?:UserHandle\{)?(\d+)\}?""")

        private const val PROVIDER_PACKAGE = "android.appwidget.cts.widgetprovider"
        private const val APK_PATH = "data/local/tmp/cts/widgetprovider/"
        private const val APK_V1 = APK_PATH + "CtsAppWidgetProvider1.apk"
    }
}
