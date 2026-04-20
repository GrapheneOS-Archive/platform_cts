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

package com.android.cts.devicecontrollerpermissionstestgenerator

import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries

val SCRIPT_NAME = "cts-device-controller-permissions-test-generator"

val ANDROID_BUILD_TOP = System.getenv("ANDROID_BUILD_TOP")
val ANDROID_HOST_OUT = System.getenv("ANDROID_HOST_OUT")

val BUILD_OUTPUT_DIR = ANDROID_HOST_OUT?.let { "$it/../../" }
val TEST_OUTPUT_DIR = ANDROID_BUILD_TOP?.let {
    "$it/cts/tests/devicepolicy/src/android/devicepolicy/cts/generated"
}
val DEFAULT_OUTPUT_FILENAME = "DeviceControllerPermissionsGeneratedTest.kt"

val KTFMT_JAR = ANDROID_BUILD_TOP?.let { "$it/prebuilts/build-tools/common/framework/ktfmt.jar" }
val KTFMT_COMMAND = KTFMT_JAR?.let { arrayOf("java", "-jar", it, "--kotlinlang-style") }

// We don't know exactly where the text proto is thanks to sharding.
fun findPoliciesTextProtoFile(outDir: String): Path? {
    val common_directory =
        Path(
            "$outDir/soong/.intermediates/frameworks/base/framework-minus-apex/android_common/javac/"
        )
    if (!common_directory.exists()) {
        return null
    }
    val shard_directories = common_directory.listDirectoryEntries("shard*")
    val possible_files = shard_directories.map {
        it.resolve("anno/android/processor/devicepolicy/policies.textproto")
    }
    val actual_files = possible_files.filter { it.exists() }

    if (actual_files.isEmpty()) {
        return null
    }

    return actual_files.get(0).normalize()
}
