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

package android.app.cts;

import static org.junit.Assert.assertNotNull;

import android.os.Process;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.AmUtils;
import com.android.compatibility.common.util.PollingCheck;
import com.android.server.am.Flags;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.ref.WeakReference;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class ActivityManagerGarbageCollectTest {
    private static final long GC_TIMEOUT_MS = TimeUnit.SECONDS.toMillis(5);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GARBAGE_COLLECT_COMMAND_IN_ACTIVITY_MANAGER)
    public void testGarbageCollectWithPid() throws Exception {
        int myPid = Process.myPid();
        WeakReference<Object> weakRef = createWeakReference();

        // Run the GC command via helper. This verifies that the shell (via am) has the
        // necessary SELinux permissions to trigger a GC in a process.
        AmUtils.runGarbageCollect(myPid);

        // A GC should clear the weak reference.
        PollingCheck.waitFor(
                GC_TIMEOUT_MS,
                () -> weakRef.get() == null,
                "Expected weak reference to be cleared after am gc " + myPid);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_GARBAGE_COLLECT_COMMAND_IN_ACTIVITY_MANAGER)
    public void testGarbageCollectWithProcessName() throws Exception {
        // Note that TargetContext's `packageName` is also a `processName`
        String myProcessName =
                InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName();
        WeakReference<Object> weakRef = createWeakReference();

        // Run the GC command via helper. This verifies that the shell (via am) has the
        // necessary SELinux permissions to trigger a GC in a process.
        AmUtils.runGarbageCollect(myProcessName);

        // A GC should clear the weak reference.
        PollingCheck.waitFor(
                GC_TIMEOUT_MS,
                () -> weakRef.get() == null,
                "Expected weak reference to be cleared after am gc " + myProcessName);
    }

    private WeakReference<Object> createWeakReference() {
        Object strongRef = new Object();
        WeakReference<Object> weakRef = new WeakReference<>(strongRef);
        assertNotNull("WeakReference was cleared prematurely", weakRef.get());
        return weakRef;
    }
}
