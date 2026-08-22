/*
 * Copyright 2026 The Android Open Source Project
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

package android.service.personalcontext.cts;

import android.app.personalcontext.PersonalContextManager;
import android.content.ComponentName;

import androidx.annotation.NonNull;

import com.android.compatibility.common.util.SystemUtil;

import java.util.Objects;

/** Utility methods for understander CTS tests. */
public final class UnderstanderTestUtils {
    private UnderstanderTestUtils() {}

    /** Converts an understander type integer to the corresponding shell command argument string. */
    @NonNull
    public static String typeToString(int type) {
        return switch (type) {
            case PersonalContextManager.UNDERSTANDER_TYPE_AGENT -> "agent";
            case PersonalContextManager.UNDERSTANDER_TYPE_OEM -> "oem";
            default -> throw new IllegalArgumentException("Unknown understander type: " + type);
        };
    }

    /** Enables or disables an understander component via shell command for the specified type. */
    public static void setUnderstanderEnabled(
            @NonNull ComponentName componentName, int type, boolean enabled) {
        Objects.requireNonNull(componentName);
        final String typeStr = typeToString(type);
        SystemUtil.runShellCommand(
                "cmd personal_context set-enable-understander "
                        + componentName.flattenToString()
                        + " "
                        + typeStr
                        + " "
                        + enabled);
    }

    /** Enables or disables an agent understander component via shell command. */
    public static void setUnderstanderEnabled(
            @NonNull ComponentName componentName, boolean enabled) {
        setUnderstanderEnabled(
                componentName, PersonalContextManager.UNDERSTANDER_TYPE_AGENT, enabled);
    }

    /** Enables or disables an understander component via shell command for the specified user. */
    public static void setUnderstanderEnabled(
            int userId, @NonNull ComponentName componentName, int type, boolean enabled) {
        Objects.requireNonNull(componentName);
        final String typeStr = typeToString(type);
        SystemUtil.runShellCommand(
                "cmd personal_context set-enable-understander --user "
                        + userId
                        + " "
                        + componentName.flattenToString()
                        + " "
                        + typeStr
                        + " "
                        + enabled);
    }

    /**
     * Enables or disables an agent understander component via shell command for the specified user.
     */
    public static void setUnderstanderEnabled(
            int userId, @NonNull ComponentName componentName, boolean enabled) {
        setUnderstanderEnabled(
                userId, componentName, PersonalContextManager.UNDERSTANDER_TYPE_AGENT, enabled);
    }
}
