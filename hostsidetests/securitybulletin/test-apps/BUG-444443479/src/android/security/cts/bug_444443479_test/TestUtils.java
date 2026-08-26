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

package com.android.security.cts.bug_444443479_test;

import android.content.Intent;
import android.net.Uri;
import android.util.Log;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class TestUtils {
    public static final String TAG = "DeviceTest-444443479";
    public static final String IGNORED_COMPONENTS_FILE_KEY = "ignoredComponentsFile";

    public static final String PERSONAL_SEND_TARGET_LABEL = "Fail Bug-444443479 Personal";
    public static final String PERSONAL_CALL_TARGET_LABEL = "OK Bug-444443479 Personal";

    public static Intent createSendIntent() {
        Intent target = new Intent(Intent.ACTION_SEND);
        target.setType("image/*");

        target.putExtra(Intent.EXTRA_STREAM, Uri.parse("content://com.sts.pic"));
        return target;
    }

    public static Intent createCallIntent() {
        return new Intent(Intent.ACTION_CALL_BUTTON);
    }

    public static void serializeCollection(
            Collection<String> collection, File file) throws IOException {
        File parentDir = file.getParentFile();
        if (parentDir != null && !parentDir.exists()) {
            parentDir.mkdirs();
        }
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
            boolean first = true;
            for (String item : collection) {
                if (first) {
                    first = false;
                } else {
                    writer.write(":");
                }
                writer.write(item);
            }
        }
    }

    public static Set<String> deserializeSet(String serializedSet) {
        Set<String> set = new HashSet<>();

        if (serializedSet == null || serializedSet.isEmpty()) {
            return set;
        }
        String[] items = serializedSet.split(":");
        for (String item : items) {
            if (!item.isEmpty()) {
                set.add(item);
            }
        }
        return set;
    }
}
