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
 *
 */

package com.android.cts.windowmanager.deviceside

import android.server.wm.component.ComponentsProvider

/** Component definitions for device-side reboot test activities. */
object Components : ComponentsProvider() {
    @JvmField val PERSIST_ACROSS_REBOOTS_ACTIVITY = component("PersistAcrossRebootsActivity")

    object PersistAcrossRebootsActivity {
        const val DEFAULT_VALUE = "default_value"
        const val PERSISTED_VALUE = "persisted_value"
    }

    @JvmField
    val DOCUMENT_PERSIST_ACROSS_REBOOTS_ACTIVITY = component("DocumentPersistAcrossRebootsActivity")

    object DocumentPersistAcrossRebootsActivity {
        const val DEFAULT_VALUE = "default_value"
        const val PERSISTED_DOC_VALUE = "persisted_doc_value"
    }
}
