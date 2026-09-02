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

package android.personalcontext.cts.testapp;

import android.annotation.IntDef;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** Event definitions for test app event listeners. */
public final class TestAppEvents {
    public static final String EXTRA_CHOSEN_ACTION_INTENT =
            "android.personalcontext.cts.testapp.extra.CHOSEN_ACTION_INTENT";

    public static final int EVENT_UNKNOWN = 0;
    public static final int EVENT_CONSENT_INTRO_LAUNCHED = 1;
    public static final int EVENT_EMPTY_ACTIVITY_RESUMED = 2;

    @IntDef(
            prefix = {"EVENT_"},
            value = {
                EVENT_UNKNOWN,
                EVENT_CONSENT_INTRO_LAUNCHED,
                EVENT_EMPTY_ACTIVITY_RESUMED,
            })
    @Retention(RetentionPolicy.SOURCE)
    public @interface EventType {}

    private TestAppEvents() {}
}
