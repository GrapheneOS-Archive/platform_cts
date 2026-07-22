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
package com.android.cts.pcc.service.common;

import android.app.role.RoleManager;
import android.os.Process;
import android.os.UserHandle;

import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;

/** Helper utility to set and restore the Assistant role holder. */
public class AssistantRoleSetter {
    private static String sPreviousHolder = null;
    private static String sCurrentTestHolder = null;

    /** Sets the Assistant role holder to the specified package. */
    public static void setAssistantRole(String packageName) throws Exception {
        int userId = UserHandle.getUserId(Process.myUid());
        sCurrentTestHolder = packageName;
        sPreviousHolder = getRoleHolder(RoleManager.ROLE_ASSISTANT, userId);

        SystemUtil.runShellCommand(
                "cmd role add-role-holder --user "
                        + userId
                        + " "
                        + RoleManager.ROLE_ASSISTANT
                        + " "
                        + packageName);

        PollingCheck.check(
                "Failed to set assistant role holder",
                5000,
                () -> packageName.equals(getRoleHolder(RoleManager.ROLE_ASSISTANT, userId)));
    }

    /** Restores the Assistant role holder to its previous state. */
    public static void restoreAssistantRole() throws Exception {
        int userId = UserHandle.getUserId(Process.myUid());
        try {
            if (sPreviousHolder != null && !sPreviousHolder.isEmpty()) {
                SystemUtil.runShellCommand(
                        "cmd role add-role-holder --user "
                                + userId
                                + " "
                                + RoleManager.ROLE_ASSISTANT
                                + " "
                                + sPreviousHolder);
                String targetHolder = sPreviousHolder;
                PollingCheck.check(
                        "Failed to restore assistant role holder",
                        5000,
                        () ->
                                targetHolder.equals(
                                        getRoleHolder(RoleManager.ROLE_ASSISTANT, userId)));
            } else if (sCurrentTestHolder != null) {
                SystemUtil.runShellCommand(
                        "cmd role remove-role-holder --user "
                                + userId
                                + " "
                                + RoleManager.ROLE_ASSISTANT
                                + " "
                                + sCurrentTestHolder);
                PollingCheck.check(
                        "Failed to clear assistant role holder",
                        5000,
                        () -> getRoleHolder(RoleManager.ROLE_ASSISTANT, userId).isEmpty());
            }
        } finally {
            sPreviousHolder = null;
            sCurrentTestHolder = null;
        }
    }

    /** Returns the package name of the current role holder. */
    public static String getRoleHolder(String roleName, int userId) {
        return SystemUtil.runShellCommand(
                        "cmd role get-role-holders --user " + userId + " " + roleName)
                .trim();
    }
}
