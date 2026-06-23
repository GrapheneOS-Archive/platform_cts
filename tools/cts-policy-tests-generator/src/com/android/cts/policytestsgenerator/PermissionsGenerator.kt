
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

package com.android.cts.policytestsgenerator

import android.processor.devicepolicy.protos.PolicyMetadata
import android.processor.devicepolicy.protos.PolicyMetadata.PolicyScope

// Returns the permissions that can be used to set the policy.
object PermissionsGenerator {
    fun generateForUserScope(metadata: PolicyMetadata): List<String> {
        if (!metadata.allowedScopesList.contains(PolicyScope.POLICY_SCOPE_USER)) {
            return listOf()
        }
        return listOf(metadata.requiredPermission).filter { it.isNotEmpty() }
    }

    fun generateForDeviceScope(metadata: PolicyMetadata): List<String> {
        if (!metadata.allowedScopesList.contains(PolicyScope.POLICY_SCOPE_DEVICE)) {
            return listOf()
        }
        return listOf(metadata.requiredPermission, metadata.requiredCrossUserPermission).filter {
            it.isNotEmpty()
        }
    }

    fun generateForParentUserScope(metadata: PolicyMetadata): List<String> {
        if (!metadata.allowedScopesList.contains(PolicyScope.POLICY_SCOPE_PARENT_USER)) {
            return listOf()
        }
        return listOf(metadata.requiredPermission, metadata.requiredCrossUserPermission).filter {
            it.isNotEmpty()
        }
    }

    fun generateForLoginScreenScope(metadata: PolicyMetadata): List<String> {
        if (!metadata.allowedScopesList.contains(PolicyScope.POLICY_SCOPE_LOGIN_SCREEN)) {
            return listOf()
        }
        return listOf(metadata.requiredPermission, metadata.requiredCrossUserPermission).filter {
            it.isNotEmpty()
        }
    }
}