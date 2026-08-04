/*
 * Copyright (C) 2016 The Android Open Source Project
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

package android.os.health.cts;

import android.content.Context;
import android.os.Process;
import android.os.health.HealthStats;
import android.os.health.SystemHealthManager;
import android.platform.test.annotations.AppModeFull;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.PermissionContext;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Provides test cases for android.os.health.SystemHealthManager. */
@RunWith(AndroidJUnit4.class)
public class SystemHealthManagerTest {
    private SystemHealthManager mSystemHealthManager;

    @Before
    public void setUp() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mSystemHealthManager = context.getSystemService(SystemHealthManager.class);
    }

    /** Tests that takeMyUidSnapshot returns a HealthStats object. */
    @Test
    @SmallTest
    public void testTakeMyUidSnapshot() throws Exception {
        // SystemHealthManager attempts to avoid making simultaneous calls to the backend, so the
        // number of backend calls below is expected to be fewer than 10.
        Thread[] threads = new Thread[10];
        HealthStats[] results = new HealthStats[threads.length];
        for (int i = 0; i < threads.length; i++) {
            int index = i;
            threads[index] =
                    new Thread(() -> results[index] = mSystemHealthManager.takeMyUidSnapshot());
            threads[index].start();
        }

        for (int i = 0; i < threads.length; i++) {
            threads[i].join();
            Assert.assertNotNull(results[i]);
        }
    }

    /** Tests that takeUidSnapshot with this uid returns a HealthStats object. */
    @Test
    @SmallTest
    public void testTakeUidSnapshotWithMe() throws Exception {
        Assert.assertNotNull(mSystemHealthManager.takeUidSnapshot(Process.myUid()));
    }

    /** Tests that takeUidSnapshot on the system process throws a SecurityException. */
    @Test
    @AppModeFull(reason = "Instant apps don't support Bedstead permissions APIs")
    @SmallTest
    public void testTakeUidSnapshotWithSystem() throws Exception {
        try (PermissionContext p =
                TestApis.permissions().withoutPermission("android.permission.BATTERY_STATS")) {
            Assert.assertThrows(
                    SecurityException.class,
                    () -> mSystemHealthManager.takeUidSnapshot(Process.SYSTEM_UID));
        }
    }

    /** Tests that takeUidSnapshots with an empty array returns an empty array. */
    @Test
    @SmallTest
    public void testTakeUidSnapshotsWithEmptyArray() throws Exception {
        final HealthStats[] result = mSystemHealthManager.takeUidSnapshots(new int[0]);
        Assert.assertEquals(0, result.length);
    }

    /** Tests that takeUidSnapshots with this uid returns a HealthStats object. */
    @Test
    @SmallTest
    public void testTakeUidSnapshotsWithMe() throws Exception {
        final HealthStats[] result =
                mSystemHealthManager.takeUidSnapshots(
                        new int[] {
                            Process.myUid(), Process.myUid(),
                        });
        Assert.assertEquals(2, result.length);
        Assert.assertNotNull(result[0]);
        Assert.assertNotNull(result[1]);
    }

    /** Tests that takeUidSnapshots on the system process throws a SecurityException. */
    @Test
    @AppModeFull(reason = "Instant apps don't support Bedstead permissions APIs")
    @SmallTest
    public void testTakeUidSnapshotsWithSystem() throws Exception {
        try (PermissionContext p =
                TestApis.permissions().withoutPermission("android.permission.BATTERY_STATS")) {
            Assert.assertThrows(
                    SecurityException.class,
                    () ->
                            mSystemHealthManager.takeUidSnapshots(
                                    new int[] {
                                        Process.myUid(), Process.SYSTEM_UID,
                                    }));
        }
    }
}
