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

package com.android.bedstead.settings

import android.content.Intent
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.android.bedstead.harrier.AnnotationExecutorUtil
import com.android.bedstead.harrier.annotations.FailureMode
import com.android.bedstead.nene.utils.Poll
import com.android.bedstead.nene.utils.ShellCommand
import com.google.common.truth.Truth

/**
 * Utility functions containing common logic for Setting APIs.
 */
object SettingsTestUtils {

    /**
     * Verifies that the given [Intent] successfully launches an activity.
     *
     * Adds [Intent.FLAG_ACTIVITY_NEW_TASK], converts the intent to a URI string,
     * and delegates to the string-based [verifyIntentLaunchesActivity].
     *
     * @param intent The [Intent] to launch.
     * @param logTag Tag used for logging.
     */
    fun verifyIntentLaunchesActivity(intent: Intent, logTag: String) {
        val myIntent = intent.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val uriString: String = myIntent.toUri(Intent.URI_INTENT_SCHEME)

        verifyIntentLaunchesActivity(uriString, logTag)
    }

    /**
     * Verifies that the given intent URI successfully launches an activity and appears on screen.
     *
     * Uses `am start` to launch the URI and waits up to 5 seconds for the UI to become visible,
     * followed by an `am force-stop` cleanup. If a [SecurityException] is caught due to
     * missing permissions, it is logged and rethrown as a valid test state.
     *
     * @param intentUri The intent URI to launch (formatted via [Intent.URI_INTENT_SCHEME]).
     * @param logTag Tag used for logging.
     * @throws IllegalArgumentException If the target package cannot be resolved.
     * @throws SecurityException If the app lacks permissions to launch the intent.
     */
    fun verifyIntentLaunchesActivity(intentUri: String, logTag: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.context
        val device = UiDevice.getInstance(instrumentation)
        var targetPackage: String? = null

        try {
            val intent = Intent.parseUri(intentUri, Intent.URI_INTENT_SCHEME).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }

            targetPackage = intent.resolveActivity(context.packageManager)?.packageName
                ?: intent.`package`
                        ?: throw IllegalArgumentException(
                    "Could not resolve target package " +
                            "for intent: $intentUri"
                )

            val amOutput = ShellCommand.builder("am start")
                .addOperand(intentUri)
                .execute()

            if (amOutput.contains("Error:", ignoreCase = true)) {
                Log.e(logTag, "Activity Manager rejected the intent! Output: $amOutput")
            }

            val didLaunch = device.wait(Until.hasObject(By.pkg(targetPackage).depth(0)), 5000)
            Truth.assertThat(didLaunch).isTrue()
        } catch (ex: SecurityException) {
            Log.d(
                logTag,
                "App tried to launch an intent, but couldn't due to missing permission(s). " +
                        "Which is enough for this test. Got: ${ex.cause}, ${ex.message}"
            )
            throw ex
        } catch (ex: Exception) {
            AnnotationExecutorUtil.failOrSkip(
                "Failed to launch intent $intentUri:\n${ex.message}",
                FailureMode.FAIL
            )
            throw ex
        } finally {
            targetPackage?.let { pkg ->
                ShellCommand.builder("am force-stop")
                    .addOperand(pkg)
                    .execute()

                Poll.forValue("Wait for $pkg to force stop") {
                    device.hasObject(By.pkg(pkg).depth(0))
                }.toBeEqualTo(false).await()
            }
        }
    }
}
