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

package android.service.personalcontext.cts;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.Nullable;

import com.android.compatibility.common.util.SettingsStateManager;
import com.android.compatibility.common.util.StateChangerRule;
import com.android.compatibility.common.util.UserSettings.Namespace;

import java.util.Objects;

/**
 * StateChangerRule for Settings that safely trims shell output from {@code settings get} and
 * avoids hanging on {@link com.android.compatibility.common.util.OneTimeSettingsListener} when
 * deleting or setting already matching or null values.
 */
public class SafeSettingsStateChangerRule extends StateChangerRule<String> {

    public SafeSettingsStateChangerRule(Context context, String key, @Nullable String value) {
        this(context, Namespace.SECURE, key, value);
    }

    public SafeSettingsStateChangerRule(
            Context context, Namespace namespace, String key, @Nullable String value) {
        super(new SafeSettingsStateManager(context, namespace, key), value);
    }

    public static class SafeSettingsStateManager extends SettingsStateManager {

        public SafeSettingsStateManager(Context context, Namespace namespace, String key) {
            super(context, namespace, key);
        }

        @Override
        public void set(@Nullable String value) {
            String currentValue = get();
            if (Objects.equals(value, currentValue)) {
                return;
            }
            if (TextUtils.isEmpty(value) && TextUtils.isEmpty(currentValue)) {
                return;
            }
            super.set(value);
        }

        @Override
        @Nullable
        public String get() {
            String value = super.get();
            String trimmed = value == null ? null : value.trim();
            return TextUtils.isEmpty(trimmed) || "null".equals(trimmed) ? null : trimmed;
        }
    }
}
