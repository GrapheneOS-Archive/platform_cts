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

import android.processor.devicepolicy.protos.PolicyMetadataList
import com.google.protobuf.TextFormat
import java.io.File
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val arguments: ParsedArguments =
        try {
            ArgumentParser.parse(args)
        } catch (e: IllegalArgumentException) {
            System.err.println("Error: ${e.message}")
            System.err.println("")
            println(ArgumentParser.help())
            exitProcess(1)
        }

    if (arguments.help) {
        println(ArgumentParser.help())
        exitProcess(0)
    }

    if (ANDROID_BUILD_TOP == null || BUILD_OUTPUT_DIR == null || TEST_OUTPUT_DIR == null) {
        System.err.println("Error: 'lunch' is required before running this tool.")
        exitProcess(2)
    }

    val path = findPoliciesTextProtoFile(BUILD_OUTPUT_DIR)
    if (path == null) {
        System.err.println(
            "Error: policies.textproto not found. " +
                "Try compiling the framework-minus-apex target."
        )
        exitProcess(3)
    }

    println("Found policies text proto file: $path")
    val textProto = path.toFile().readText()
    val allPolicies = parsePolicies(textProto)

    val generator = Generator(allPolicies)
    val output = generator.generate()

    if (arguments.stdout) {
        println(output)
    } else {
        val outputFile = File(TEST_OUTPUT_DIR, DEFAULT_OUTPUT_FILENAME)

        outputFile.parentFile?.mkdirs()
        outputFile.writeText(output)
        println("Wrote CTS tests to ${outputFile.absolutePath}")

        if (arguments.format && KTFMT_COMMAND != null) {
            val process =
                ProcessBuilder(*KTFMT_COMMAND, outputFile.absolutePath)
                    .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                    .redirectError(ProcessBuilder.Redirect.INHERIT)
                    .start()
            process.waitFor()
        }
    }
}

private fun parsePolicies(textproto: String): PolicyMetadataList {
    return TextFormat.parse(textproto, PolicyMetadataList::class.java)
}
