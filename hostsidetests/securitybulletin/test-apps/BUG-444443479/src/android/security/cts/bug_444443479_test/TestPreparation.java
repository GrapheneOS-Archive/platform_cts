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

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;
import static com.android.security.cts.bug_444443479_test.TestUtils.IGNORED_COMPONENTS_FILE_KEY;
import static com.android.security.cts.bug_444443479_test.TestUtils.TAG;
import static com.android.security.cts.bug_444443479_test.TestUtils.createCallIntent;
import static com.android.security.cts.bug_444443479_test.TestUtils.createSendIntent;
import static com.android.security.cts.bug_444443479_test.TestUtils.serializeCollection;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RunWith(AndroidJUnit4.class)
public class TestPreparation {
    private static final String TEST_APP_PKG = "com.android.security.cts.bug_444443479_test";

    @Test
    public void readIgnoredTargets() {
        Bundle bundle = InstrumentationRegistry.getArguments();
        assumeNotNull("Test preparation failed: no arguments supplied.", bundle);
        String outputFileName = bundle.getString(IGNORED_COMPONENTS_FILE_KEY);

        Context context = getApplicationContext();

        File outputFile = null;
        assumeTrue("External storage is not mounted.",
                Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState()));
        File externalFilesDir = context.getExternalFilesDir(null);
        if (externalFilesDir != null) {
            outputFile = new File(externalFilesDir, outputFileName);
        } else {
            Log.e(TAG, "External files directory is null for " + context.getPackageName());
        }
        assumeNotNull("Failed to prepare test: output file could not be created.", outputFile);

        PackageManager pm = context.getPackageManager();
        Intent[] intents = new Intent[] { createSendIntent(), createCallIntent() };
        Set<String> excludedTargets = getExcludedTargets(pm, intents);
        Exception exception = null;
        try {
            serializeCollection(excludedTargets, outputFile);
        } catch (IOException e) {
            Log.e(TAG, "Failed to prepare test: unable to write excluded targets to file.", e);
            exception = e;
        }
        assumeTrue(
                "Failed to prepare test: unable to write excluded targets to file.",
                exception == null);
    }

    private static Set<String> getExcludedTargets(
            PackageManager pm, Intent[] intents) {
        Set<String> excludedTargets = new HashSet<>();
        for (Intent intent : intents) {
            ResolveInfo testAppTarget = null;
            List<ResolveInfo> ris = pm.queryIntentActivities(intent, 0);
            if (ris == null || ris.isEmpty()) {
                continue;
            }
            for (ResolveInfo ri : ris) {
                if (TEST_APP_PKG.equals(ri.activityInfo.packageName)) {
                    if (testAppTarget != null) {
                        StringBuilder sb = new StringBuilder();
                        sb.append("Multiple test app targets found for intent: ");
                        sb.append(intent.getAction());
                        sb.append(": ");
                        sb.append(testAppTarget.activityInfo.name);
                        sb.append(", ");
                        sb.append(ri.activityInfo.name);
                        assumeTrue(sb.toString(), false);
                    }
                    testAppTarget = ri;
                    continue;
                }
                String packageName = ri.activityInfo.packageName;
                String activityName = ri.activityInfo.name;
                excludedTargets.add(
                        new ComponentName(packageName, activityName).flattenToString());
            }
        }
        return excludedTargets;
    }
}
