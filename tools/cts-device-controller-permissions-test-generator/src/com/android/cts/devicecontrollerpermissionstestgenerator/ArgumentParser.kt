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

public data class ParsedArguments(val help: Boolean, val stdout: Boolean, val format: Boolean)

object ArgumentParser {
    fun parse(commandlineArguments: Array<String>): ParsedArguments {
        var help = false
        var stdout = false
        var format = true
        val remainingArguments = ArrayDeque(commandlineArguments.toList())

        while (!remainingArguments.isEmpty()) {
            val arg = remainingArguments.removeFirst()

            when (arg) {
                "-h",
                "--help" -> {
                    help = true
                }
                "-s",
                "--stdout" -> {
                    stdout = true
                }
                "--no-format",
                "-F" -> {
                    format = false
                }
                else -> {
                    throw IllegalArgumentException("Unknown argument $arg")
                }
            }
        }

        return ParsedArguments(help = help, stdout = stdout, format = format)
    }

    fun help(): String {
        return """
                  Usage: $SCRIPT_NAME

                  Generates the CTS Device Controller permissions test.
                  The tests will be written to $TEST_OUTPUT_DIR/$DEFAULT_OUTPUT_FILENAME .

                  Arguments:
                    -s/--stdout: Prints to stdout instead.
                    -F/--no-format: Do not format generated output file.
                    -h/--help: Print this help.
               """
            .trimIndent()
    }
}
