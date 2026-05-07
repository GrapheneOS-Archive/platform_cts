/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.bedstead.enterprise.policies;

import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_DEVICE_OWNER;
import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_PARENT_INSTANCE_OF_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE;
import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_PROFILE_OWNER_ON_USER0;
import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIES_GLOBALLY;
import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.CANNOT_BE_APPLIED_BY_ROLE_HOLDER;

import com.android.bedstead.enterprise.annotations.EnterprisePolicy;

/**
 * Policy related to setting {@code DISALLOW_AIRPLANE_MODE}
 */
@EnterprisePolicy(dpc = {
        APPLIED_BY_DEVICE_OWNER
                | APPLIED_BY_PARENT_INSTANCE_OF_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE
                | APPLIED_BY_PROFILE_OWNER_ON_USER0
                | APPLIES_GLOBALLY
                | CANNOT_BE_APPLIED_BY_ROLE_HOLDER
        })
        // TODO(331606832): This doesn't work because MANAGE_DEVICE_POLICY_AIRPLANE_MODE also
//  requires MANAGE_DEVICE_POLICY_ACROSS_USERS
//        permissions = @EnterprisePolicy.Permission(appliedWith = MANAGE_DEVICE_POLICY_AIRPLANE_MODE, appliesTo = APPLIES_GLOBALLY))
public final class DisallowAirplaneMode {
}
