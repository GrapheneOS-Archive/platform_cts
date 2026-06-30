/*
 * Copyright (C) 2025 The Android Open Source Project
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

package android.supervision.cts

import com.android.bedstead.nene.TestApis

/**
 * Adopts the specified [permissions] using Bedstead's permission management system. This ensures
 * compatibility with previouly set permissions, including Bedstead's [EnsureHasPermission] and
 * previous calls to this method, preventing Bedstead from wiping out adopted shell permissions
 * during active test execution.
 */
fun <T> callWithShellPermissionIdentity(vararg permissions: String, block: () -> T): T {
    TestApis.permissions().withPermission(*permissions).use {
        return block()
    }
}
