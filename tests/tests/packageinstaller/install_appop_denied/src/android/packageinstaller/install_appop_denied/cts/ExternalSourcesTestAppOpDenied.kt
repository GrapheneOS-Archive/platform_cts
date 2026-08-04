/*
 * Copyright (C) 2020 The Android Open Source Project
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
package android.packageinstaller.install_appop_denied.cts
import android.app.AppOpsManager.MODE_ERRORED
import android.platform.test.annotations.AppModeFull
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.android.compatibility.common.util.AppOpsUtils
import com.google.common.truth.Truth.assertThat
import java.util.regex.Pattern
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
@MediumTest
@AppModeFull
class ExternalSourcesTest : PackageInstallerTestBase() {
    private val context = InstrumentationRegistry.getInstrumentation().getTargetContext()
    private val pm = context.packageManager
    private val packageName = context.packageName
    private val uiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private fun assertInstallBlocked(errorMessage: String) {
        findInstallerUIObject(
            By.text(
                Pattern.compile(
                    context.applicationInfo.loadLabel(context.packageManager).toString(),
                    Pattern.CASE_INSENSITIVE
                )
            ),
            errorMessage
        )

        val button = findInstallerUIObject(
            By.text(
                Pattern.compile(
                    "Install",
                    Pattern.CASE_INSENSITIVE
                )
            ),
            errorMessage,
            /* checkNull= */
            false
        )
        assertThat(button).isNull()
        uiDevice.pressBack()
    }

    @Before
    fun verifyAppOpDenied() {
        assertThat(AppOpsUtils.getOpMode(packageName, APP_OP_STR))
                .isEqualTo(MODE_ERRORED)
    }

    private fun blockedSourceTest(startInstallation: () -> Unit) {
        assertFalse(
            "Package $packageName allowed to install packages after setting app op to " +
                "errored",
            pm.canRequestPackageInstalls()
        )

        startInstallation()
        assertInstallBlocked("Install blocking dialog not shown when app op set to errored")
        assertTestPackageNotInstalled()

        assertTrue("Operation not logged", AppOpsUtils.rejectedOperationLogged(
            packageName,
                APP_OP_STR
        ))
    }

    @Test
    fun blockedSourceTestViaIntent() {
        blockedSourceTest { startInstallationViaIntent() }
    }

    @Test
    fun blockedSourceTestViaSession() {
        blockedSourceTest { startInstallationViaSession() }
    }

    @Test
    fun blockedSourceTest() {
        assertFalse(
            "Package $packageName allowed to install packages after setting app op to " +
                "errored",
            pm.canRequestPackageInstalls()
        )
    }
}
