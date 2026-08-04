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
package com.android.eventlib.premade

import android.annotation.SuppressLint
import android.app.contentsafety.ClassifiableContent
import android.app.contentsafety.ContentClassificationResult
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.service.contentsafety.ContentSafetyAppService
import android.system.Os
import android.system.OsConstants
import android.system.ErrnoException
import com.android.eventlib.events.contentrestrictionappservice.ContentRestrictionAppServiceOnClassifyContentEvent
import com.android.eventlib.events.services.ServiceBoundEvent
import com.android.eventlib.events.services.ServiceCreatedEvent
import com.android.eventlib.events.services.ServiceDestroyedEvent
import com.android.eventlib.events.services.ServiceLowMemoryEvent
import com.android.eventlib.events.services.ServiceMemoryTrimmedEvent
import com.android.eventlib.events.services.ServiceReboundEvent
import com.android.eventlib.events.services.ServiceStartedEvent
import com.android.eventlib.events.services.ServiceTaskRemovedEvent
import com.android.eventlib.events.services.ServiceUnboundEvent
import java.io.FileDescriptor
import java.io.PrintWriter

/** Implementation of [ContentSafetyAppService] which logs events in response to callbacks. */
open class EventLibContentRestrictionAppService : ContentSafetyAppService() {
    private var mOverrideContentRestrictionAppServiceClassName: String? = null

    fun setOverrideContentRestrictionAppServiceClassName(overrideClassName: String) {
        mOverrideContentRestrictionAppServiceClassName = overrideClassName
    }

    /**
     * Get the class name for this [ContentSafetyAppService]. This is useful for overriding the
     * class name in premade test apps.
     */
    fun getClassName(): String =
        mOverrideContentRestrictionAppServiceClassName
            ?: EventLibContentRestrictionAppService::class.java.name

    override fun onServiceBound(intent: Intent?) {
        ServiceBoundEvent.logger(this, getClassName(), intent).log()
    }

    @SuppressLint("NewApi")
    override fun onClassifyContent(content: ClassifiableContent): ContentClassificationResult {
        var rawBytes: ByteArray? = null
        content.data?.let { pfd ->
            try {
                val bytesList = mutableListOf<Byte>()
                val buffer = ByteArray(1024)
                var offset = 0L
                var usePread = true
                try {
                    while (true) {
                        val read = Os.pread(pfd.fileDescriptor, buffer, 0, buffer.size, offset)
                        if (read <= 0) break
                        for (i in 0 until read) {
                            bytesList.add(buffer[i])
                        }
                        offset += read
                    }
                } catch (e: ErrnoException) {
                    if (e.errno == OsConstants.ESPIPE) {
                        usePread = false
                    } else {
                        throw e
                    }
                }

                if (usePread) {
                    rawBytes = bytesList.toByteArray()
                } else {
                    ParcelFileDescriptor.AutoCloseInputStream(pfd).use { stream ->
                        rawBytes = stream.readBytes()
                    }
                }
            } catch (e: Exception) {
                // Ignore reading errors during event logging
            }
        }
        ContentRestrictionAppServiceOnClassifyContentEvent.logger(this, getClassName(), content)
            .setRawBytes(rawBytes)
            .log()
        val type = if (content.data != null && (rawBytes == null || rawBytes.isEmpty())) {
            ContentClassificationResult.TYPE_BLOCKED
        } else {
            ContentClassificationResult.TYPE_ALLOWED
        }
        return ContentClassificationResult(content.id, type)
    }

    override fun dump(fd: FileDescriptor?, writer: PrintWriter, args: Array<String?>) {
        super.dump(fd, writer, args)
    }

    override fun onCreate() {
        ServiceCreatedEvent.logger(this, getClassName()).log()
        super.onCreate()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceStartedEvent.logger(this, getClassName(), intent, flags, startId).log()
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        ServiceDestroyedEvent.logger(this, getClassName()).log()
        super.onDestroy()
    }

    override fun onLowMemory() {
        ServiceLowMemoryEvent.logger(this, getClassName()).log()
        super.onLowMemory()
    }

    override fun onTrimMemory(level: Int) {
        ServiceMemoryTrimmedEvent.logger(this, getClassName(), level).log()
        super.onTrimMemory(level)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        ServiceUnboundEvent.logger(this, getClassName(), intent).log()
        return super.onUnbind(intent)
    }

    override fun onRebind(intent: Intent?) {
        ServiceReboundEvent.logger(this, getClassName(), intent).log()
        super.onRebind(intent)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        ServiceTaskRemovedEvent.logger(this, getClassName(), rootIntent).log()
        super.onTaskRemoved(rootIntent)
    }
}
