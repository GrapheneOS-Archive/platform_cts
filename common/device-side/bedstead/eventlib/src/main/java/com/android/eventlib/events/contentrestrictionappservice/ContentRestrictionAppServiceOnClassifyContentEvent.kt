/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.eventlib.events.contentrestrictionappservice

import android.app.Service
import android.app.contentsafety.ClassifiableContent
import android.content.LocusId
import android.net.Uri
import androidx.annotation.CheckResult
import com.android.eventlib.Event
import com.android.eventlib.EventLogger
import com.android.eventlib.EventLogsQuery
import com.android.queryable.info.ServiceInfo
import com.android.queryable.queries.ServiceQuery
import com.android.queryable.queries.ServiceQueryHelper
import com.google.errorprone.annotations.CanIgnoreReturnValue
import java.security.MessageDigest

/** Event logged when [ContentRestrictionAppService.onClassifyContent]. */
class ContentRestrictionAppServiceOnClassifyContentEvent : Event() {

    // mService is initialized in the logger, so lateinit is appropriate here.
    protected lateinit var mService: ServiceInfo
    var locusId: String? = null
        protected set

    var mimeType: String? = null
        protected set

    var uri: String? = null
        protected set

    var originatingPackageName: String? = null
        protected set

    var rawBytes: ByteArray? = null
        protected set

    val classifiableContent: ClassifiableContent?
        get() {
            val locus = locusId ?: return null
            val mime = mimeType ?: return null
            val builder = ClassifiableContent.Builder(LocusId(locus), mime)
            uri?.let { builder.setUri(Uri.parse(it)) }
            return builder.build()
        }

    /** Information about the [Service] which received the intent. */
    fun service(): ServiceInfo {
        return mService
    }

    private fun hashBytes(bytes: ByteArray?): String {
        if (bytes == null) return "null"
        val md = MessageDigest.getInstance("SHA-1")
        val hash = md.digest(bytes).joinToString("") { "%02x".format(it) }
        return "size=${bytes.size}, sha1=$hash"
    }

    override fun toString(): String {
        return "ContentRestrictionAppServiceOnClassifyContentEvent{" +
            ", service=$mService" +
            ", locusId=$locusId" +
            ", mimeType=$mimeType" +
            ", uri=$uri" +
            ", originatingPackageName=$originatingPackageName" +
            ", rawBytes=${hashBytes(rawBytes)}" +
            ", packageName='$mPackageName'" +
            ", timestamp=$mTimestamp" +
            "}"
    }

    companion object {
        private const val serialVersionUID = 1L

        /** Begins a query for [ContentRestrictionAppServiceOnClassifyContentEvent] events. */
        @JvmStatic
        fun queryPackage(
            packageName: String
        ): ContentRestrictionAppServiceOnClassifyContentEventQuery {
            return ContentRestrictionAppServiceOnClassifyContentEventQuery(packageName)
        }

        /** Begins logging a [ContentRestrictionAppServiceOnClassifyContentEvent]. */
        @JvmStatic
        fun logger(
            service: Service,
            serviceName: String,
            classifiableContent: ClassifiableContent,
        ): ContentRestrictionAppServiceOnClassifyContentEventLogger {
            return ContentRestrictionAppServiceOnClassifyContentEventLogger(
                service,
                serviceName,
                classifiableContent,
            )
        }
    }

    /** [EventLogsQuery] for [ContentRestrictionAppServiceOnClassifyContentEvent]. */
    class ContentRestrictionAppServiceOnClassifyContentEventQuery(packageName: String) :
        EventLogsQuery<
            ContentRestrictionAppServiceOnClassifyContentEvent,
            ContentRestrictionAppServiceOnClassifyContentEventQuery,
        >(ContentRestrictionAppServiceOnClassifyContentEvent::class.java, packageName) {

        companion object {
            private const val serialVersionUID = 1L
        }

        private val mService:
            ServiceQueryHelper<ContentRestrictionAppServiceOnClassifyContentEventQuery> =
            ServiceQueryHelper(this)

        /** Query [Service]. */
        @CheckResult
        fun whereService(): ServiceQuery<ContentRestrictionAppServiceOnClassifyContentEventQuery> {
            return mService
        }

        override fun filter(event: ContentRestrictionAppServiceOnClassifyContentEvent): Boolean {
            if (!mService.matches(event.mService)) {
                return false
            }
            return true
        }

        override fun describeQuery(fieldName: String): String {
            return toStringBuilder(
                    ContentRestrictionAppServiceOnClassifyContentEvent::class.java,
                    this,
                )
                .field("service", mService)
                .toString()
        }
    }

    /** [EventLogger] for [ContentRestrictionAppServiceOnClassifyContentEvent]. */
    class ContentRestrictionAppServiceOnClassifyContentEventLogger(
        service: Service,
        serviceName: String,
        classifiableContent: ClassifiableContent,
    ) :
        EventLogger<ContentRestrictionAppServiceOnClassifyContentEvent>(
            service,
            ContentRestrictionAppServiceOnClassifyContentEvent(),
        ) {
        init {
            // Call the setService method from the constructor, mimicking the Java logic.
            setService(serviceName)
            setClassifiableContent(classifiableContent)
        }

        /** Sets the [Service] which received this event. */
        @CanIgnoreReturnValue
        fun setService(
            serviceName: String
        ): ContentRestrictionAppServiceOnClassifyContentEventLogger {
            mEvent.mService = ServiceInfo.builder().serviceClass(serviceName).build()
            return this
        }

        @CanIgnoreReturnValue
        fun setClassifiableContent(
            classifiableContent: ClassifiableContent
        ): ContentRestrictionAppServiceOnClassifyContentEventLogger {
            mEvent.locusId = classifiableContent.id?.id
            mEvent.mimeType = classifiableContent.mimeType
            mEvent.uri = classifiableContent.uri?.toString()
            mEvent.originatingPackageName = classifiableContent.originatingPackageName
            return this
        }

        @CanIgnoreReturnValue
        fun setRawBytes(
            rawBytes: ByteArray?
        ): ContentRestrictionAppServiceOnClassifyContentEventLogger {
            mEvent.rawBytes = rawBytes
            return this
        }
    }
}
