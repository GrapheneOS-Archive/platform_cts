/*
 * Copyright (C) 2022 The Android Open Source Project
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

import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_AFFILIATED_FULL_USER_PROFILE_OWNER;
import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_DEVICE_OWNER;
import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_FINANCED_DEVICE_OWNER;
import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_PROFILE_OWNER_ON_USER0;
import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_UNAFFILIATED_FULL_USER_PROFILE_OWNER;
import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIES_TO_OWN_USER;
import static com.android.bedstead.enterprise.annotations.EnterprisePolicy.CANNOT_BE_APPLIED_BY_ROLE_HOLDER;
import static com.android.bedstead.permissions.CommonPermissions.MANAGE_DEVICE_POLICY_LOCK_TASK;

import com.android.bedstead.enterprise.annotations.EnterprisePolicy;

/**
 * Policies around Lock Task mode for a financed device
 * (https://developer.android.com/work/dpc/dedicated-devices/lock-task-mode).
 *
 * <p>This is used by methods such as {@code DevicePolicyManager#setLockTaskFeatures(ComponentName,
 * int)} and {@code DevicePolicyManager#setLockTaskPackages(ComponentName, String[])}.
 */
@EnterprisePolicy(
        dpc = {
            APPLIED_BY_DEVICE_OWNER | APPLIES_TO_OWN_USER | CANNOT_BE_APPLIED_BY_ROLE_HOLDER,
            APPLIED_BY_AFFILIATED_FULL_USER_PROFILE_OWNER
                    | APPLIED_BY_PROFILE_OWNER_ON_USER0
                    | APPLIED_BY_FINANCED_DEVICE_OWNER
                    | APPLIED_BY_UNAFFILIATED_FULL_USER_PROFILE_OWNER
                    | APPLIES_TO_OWN_USER
                    | CANNOT_BE_APPLIED_BY_ROLE_HOLDER
        },
        permissions =
                @EnterprisePolicy.Permission(
                        appliedWith = MANAGE_DEVICE_POLICY_LOCK_TASK,
                        appliesTo = APPLIES_TO_OWN_USER))
public final class LockTaskFinance {}
