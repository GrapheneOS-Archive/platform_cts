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
package android.view.inputmethod.cts

import android.app.Instrumentation
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.server.wm.BuildUtils.HW_TIMEOUT_MULTIPLIER
import android.view.inputmethod.cts.util.TestUtils
import android.view.textservice.TextServicesManager
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.PollingCheck
import com.android.compatibility.common.util.SystemUtil.runShellCommand
import com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity
import java.util.HashSet
import java.util.concurrent.TimeUnit
import org.junit.AfterClass
import org.junit.Assert.assertFalse
import org.junit.Assume
import org.junit.BeforeClass
import org.junit.Test

@MediumTest
class SpellCheckerRegistrationTest {

    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    /** This XML file is valid and should be loaded. */
    @Test
    fun testAllow1000CharLiteralString() {
        expectLoadingOrDroppingSpellCheckerComponent(
            SPELL_CHECKER_WITH_1_SUBTYPE_WITH_1000_CHAR_LITERAL_STRING,
            true
        )
    }

    /**
     * All literal strings and resolved string resources must not exceed 1,000 characters in length
     * each.
     */
    @Test
    fun testDeny1001CharLiteralString() {
        expectLoadingOrDroppingSpellCheckerComponent(
            SPELL_CHECKER_WITH_1_SUBTYPE_WITH_1001_CHAR_LITERAL_STRING,
            false
        )
    }

    /** This XML file is valid and should be loaded. */
    @Test
    fun testAllow10SubtypesWith1000CharStrings() {
        expectLoadingOrDroppingSpellCheckerComponent(
            SPELL_CHECKER_WITH_10_SUBTYPES_WITH_1000_CHAR_STRINGS,
            true
        )
    }

    /**
     * All literal strings and resolved string resources must not exceed 1,000 characters in length
     * each.
     */
    @Test
    fun testDeny10SubtypesWith1001CharStrings() {
        expectLoadingOrDroppingSpellCheckerComponent(
            SPELL_CHECKER_WITH_10_SUBTYPES_WITH_1001_CHAR_STRINGS,
            false
        )
    }

    /**
     * All literal strings and resolved string resources must not exceed 1,000 characters in length
     * each.
     */
    @Test
    fun testDeny1000SubtypesWith32000CharStrings() {
        expectLoadingOrDroppingSpellCheckerComponent(
            SPELL_CHECKER_WITH_1000_SUBTYPES_WITH_32000_CHAR_STRINGS,
            false
        )
    }

    /** This XML file is valid and should be loaded. */
    @Test
    fun testAllow1000SubtypesWithShortStrings() {
        expectLoadingOrDroppingSpellCheckerComponent(
            SPELL_CHECKER_WITH_1000_SUBTYPES_WITH_SHORT_STRINGS,
            true
        )
    }

    /** The total size of the XML file must not exceed 204,800 bytes (200 KiB). */
    @Test
    fun testDeny205311ByteXml() {
        expectLoadingOrDroppingSpellCheckerComponent(SPELL_CHECKER_WITH_205311_BYTE_XML, false)
    }

    /**
     * The total length of all literal strings, resolved string resources, integers, and resource
     * IDs must not exceed 204,800 bytes (200 KiB).
     */
    @Test
    fun testDeny250SubtypesWith1000CharStrings() {
        expectLoadingOrDroppingSpellCheckerComponent(
            SPELL_CHECKER_WITH_250_SUBTYPES_WITH_1000_CHAR_STRINGS,
            false
        )
    }

    private fun expectLoadingOrDroppingSpellCheckerComponent(
        componentName: ComponentName,
        shouldLoad: Boolean
    ) {
        val tsm = context.getSystemService(TextServicesManager::class.java)!!
        Assume.assumeNotNull(tsm)

        try {
            setComponentEnabledSync(componentName, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            runShellCommand("am wait-for-broadcast-barrier")

            val componentNames = HashSet<ComponentName>()

            if (shouldLoad) {
                PollingCheck.waitFor(
                    REGISTRATION_TIMEOUT_MS,
                    { tsm.enabledSpellCheckerInfos?.any { it.component == componentName } == true },
                    {
                        val current =
                            tsm.enabledSpellCheckerInfos?.map { it.component } ?: emptyList()
                        "Spell checker $componentName expected to be loaded. Loaded list: $current"
                    }
                )
            } else {
                Thread.sleep(REGISTRATION_TIMEOUT_MS)
                val current = tsm.enabledSpellCheckerInfos?.map { it.component } ?: emptyList()
                assertFalse(
                    "Spell checker $componentName expected to be dropped. Loaded list: $current",
                    current.contains(componentName)
                )
            }
        } finally {
            setComponentEnabledSync(componentName, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
            runShellCommand("am wait-for-broadcast-barrier")
        }
    }

    private fun setComponentEnabledSync(componentName: ComponentName, enabledState: Int) {
        runWithShellPermissionIdentity {
            context.packageManager.setComponentEnabledSetting(componentName, enabledState, 0)
        }
    }

    companion object {
        @JvmStatic
        @BeforeClass
        fun setUpClass() {
            TestUtils.installApk(LARGE_RESOURCE_SPELL_CHECKER_APK_PATH)
            runShellCommand("am wait-for-broadcast-barrier")
        }

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            TestUtils.uninstallPackage(LARGE_RESOURCE_SPELL_CHECKER_PACKAGE)
        }

        val LARGE_RESOURCE_SPELL_CHECKER_APK_PATH =
            "/data/local/tmp/cts/inputmethod/CtsMockLargeResourceSpellChecker.apk"
        val LARGE_RESOURCE_SPELL_CHECKER_PACKAGE = "com.android.cts.mocklargeresourcespellchecker"
        val SPELL_CHECKER_WITH_1_SUBTYPE_WITH_1000_CHAR_LITERAL_STRING =
            ComponentName.createRelative(
                LARGE_RESOURCE_SPELL_CHECKER_PACKAGE,
                ".SpellCheckerWith1SubtypeWith1000CharLiteralString"
            )
        val SPELL_CHECKER_WITH_1_SUBTYPE_WITH_1001_CHAR_LITERAL_STRING =
            ComponentName.createRelative(
                LARGE_RESOURCE_SPELL_CHECKER_PACKAGE,
                ".SpellCheckerWith1SubtypeWith1001CharLiteralString"
            )
        val SPELL_CHECKER_WITH_10_SUBTYPES_WITH_1000_CHAR_STRINGS =
            ComponentName.createRelative(
                LARGE_RESOURCE_SPELL_CHECKER_PACKAGE,
                ".SpellCheckerWith10SubtypesWith1000CharStrings"
            )
        val SPELL_CHECKER_WITH_10_SUBTYPES_WITH_1001_CHAR_STRINGS =
            ComponentName.createRelative(
                LARGE_RESOURCE_SPELL_CHECKER_PACKAGE,
                ".SpellCheckerWith10SubtypesWith1001CharStrings"
            )
        val SPELL_CHECKER_WITH_250_SUBTYPES_WITH_1000_CHAR_STRINGS =
            ComponentName.createRelative(
                LARGE_RESOURCE_SPELL_CHECKER_PACKAGE,
                ".SpellCheckerWith250SubtypesWith1000CharStrings"
            )
        val SPELL_CHECKER_WITH_1000_SUBTYPES_WITH_32000_CHAR_STRINGS =
            ComponentName.createRelative(
                LARGE_RESOURCE_SPELL_CHECKER_PACKAGE,
                ".SpellCheckerWith1000SubtypesWith32000CharStrings"
            )
        val SPELL_CHECKER_WITH_1000_SUBTYPES_WITH_SHORT_STRINGS =
            ComponentName.createRelative(
                LARGE_RESOURCE_SPELL_CHECKER_PACKAGE,
                ".SpellCheckerWith1000SubtypesWithShortStrings"
            )
        val SPELL_CHECKER_WITH_205311_BYTE_XML =
            ComponentName.createRelative(
                LARGE_RESOURCE_SPELL_CHECKER_PACKAGE,
                ".SpellCheckerWith205311ByteXml"
            )
        val REGISTRATION_TIMEOUT_MS: Long = TimeUnit.SECONDS.toMillis(5L * HW_TIMEOUT_MULTIPLIER)
    }
}
