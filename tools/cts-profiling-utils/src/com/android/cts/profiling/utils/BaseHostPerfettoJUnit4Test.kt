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

package com.android.cts.profiling.utils

import com.android.tradefed.log.Log
import com.android.tradefed.log.LogUtil.CLog
import com.android.tradefed.result.FileInputStreamSource
import com.android.tradefed.result.LogDataType
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner.TestLogData
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test
import com.android.tradefed.util.CommandStatus
import com.android.tradefed.util.RunUtil
import com.google.protobuf.CodedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import org.junit.Assert
import org.junit.Rule
import org.junit.rules.ErrorCollector
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import perfetto.protos.PerfettoConfig.TraceConfig
import perfetto.protos.PerfettoTrace.Trace

open class BaseHostPerfettoJUnit4Test(protected val app: String, protected val activity: String) :
    BaseHostJUnit4Test() {

    protected val traceFiles = mutableListOf<File>()
    protected var dataSourceFile: File? = null

    @get:Rule val errorCollector = ErrorCollector()

    @get:Rule val testLogData = TestLogData()

    @get:Rule
    val testWatcher =
        object : TestWatcher() {
            override fun failed(e: Throwable, description: Description) {
                dataSourceFile?.let { file ->
                    CLog.logAndDisplay(Log.LogLevel.INFO, "DataSource file kept: ${file.name}")
                    testLogData.addTestLog(file.name, LogDataType.TEXT, FileInputStreamSource(file))
                    file.delete()
                }
                for (file in traceFiles) {
                    CLog.logAndDisplay(Log.LogLevel.INFO, "Trace files kept: ${file.name}")
                    testLogData.addTestLog(
                        file.name,
                        LogDataType.PERFETTO,
                        FileInputStreamSource(file),
                    )
                    file.delete()
                }
                CLog.logAndDisplay(
                    Log.LogLevel.ERROR,
                    "TEST FAILED; files saved: $traceFiles; ${dataSourceFile?.name}.",
                )
            }

            override fun succeeded(description: Description) {
                CLog.logAndDisplay(Log.LogLevel.INFO, "TEST SUCCEEDED; cleaning up trace files.")
                dataSourceFile?.delete()
                for (file in traceFiles) {
                    file.delete()
                }
            }
        }

    protected open fun captureTrace(traceConfig: TraceConfig, traceFileName: String): Trace {
        restartTestApp()

        val configFile = File.createTempFile("perfetto", ".cfg")
        val traceFilePath = "$TRACE_FILE_PREFIX$traceFileName"
        FileOutputStream(configFile).use { traceConfig.writeTo(it) }

        val queryStatus =
            device.executeShellV2Command("perfetto -c - -o $traceFilePath", configFile)
        Assert.assertEquals(CommandStatus.SUCCESS, queryStatus.status)

        val traceResult = device.pullFile(traceFilePath)
        val trace =
            FileInputStream(traceResult).use { Trace.parseFrom(CodedInputStream.newInstance(it)) }

        traceFiles.add(traceResult)
        configFile.delete()

        val deleteTraceStatus = device.executeShellV2Command("rm -f $traceFilePath")
        Assert.assertEquals(CommandStatus.SUCCESS, deleteTraceStatus.status)

        return trace
    }

    protected open fun restartTestApp() {
        val appStopStatus = device.executeShellV2Command("am force-stop $app")
        Assert.assertEquals(CommandStatus.SUCCESS, appStopStatus.status)

        val activityStatus = device.executeShellV2Command("am start -n $activity")
        Assert.assertEquals(CommandStatus.SUCCESS, activityStatus.status)

        // Wait for the native activity to start.
        val activityProcessStarted =
            (1..MAX_WAIT_FOR_ACTIVITY_SECONDS).any {
                RunUtil.getDefault().sleep(1000)
                device.executeShellV2Command("dumpsys package $app").stdout?.contains(activity) ==
                    true
            }
        Assert.assertTrue("NativeActivity failed to start", activityProcessStarted)
    }

    companion object {
        const val MAX_WAIT_FOR_ACTIVITY_SECONDS = 10
        const val TRACE_FILE_PREFIX = "/data/misc/perfetto-traces/"
    }
}
