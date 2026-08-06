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

package com.android.cts.pcc.egresstests.shared;

import java.util.Arrays;

/** Shared constants between CTS egress tests and helper app. */
public final class EgressTestConstants {
    private EgressTestConstants() {}

    public static final String DELAY_QUERY_STRING = "delay_12000";
    public static final int WATCHDOG_DELAY_MS = 12000;
    public static final String EGRESS_REMINDER_NOTIFICATION_TAG = "EgressReminderNotifier";
    public static final String FEATURE_PROACTIVE_ASSISTANCE = "Proactive Assistance";
    public static final int NOTIFICATION_ID_BASE = 1000000;

    /** Returns the deterministic notification ID for the given feature name. */
    public static int getNotificationId(String featureName) {
        return NOTIFICATION_ID_BASE + Math.floorMod(featureName.hashCode(), 100000);
    }

    private static final byte[] TEST_METADATA = new byte[] {0x01, 0x02, 0x03, 0x04};

    public static byte[] getTestMetadata() {
        return Arrays.copyOf(TEST_METADATA, TEST_METADATA.length);
    }
}
