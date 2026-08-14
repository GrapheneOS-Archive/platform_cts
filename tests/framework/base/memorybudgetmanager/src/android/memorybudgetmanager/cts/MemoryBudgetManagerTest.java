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

package android.memorybudgetmanager.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Flags;
import android.app.MemoryBudgetManager;
import android.content.Context;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import android.os.Process;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** Tests for Java {@link MemoryBudgetManager} budget watcher APIs. */
@RequiresFlagsEnabled(Flags.FLAG_MEMORY_BUDGETS_ENABLED)
@RunWith(AndroidJUnit4.class)
public class MemoryBudgetManagerTest {
    private static final String TAG = "MemoryBudgetManagerTest";

    private final List<ByteBuffer> allocatedBuffers = new CopyOnWriteArrayList<>();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final int TIMEOUT_SECONDS = 7;

    // The package budget and the process budget from the manifest.
    // LINT.IfChange(budget_limits)
    private static final long PACKAGE_BUDGET = 1024L * 1024 * 1024;
    private static final long PROCESS_BUDGET = 1024L * 1024 * 1024;
    // LINT.ThenChange(cts/tests/framework/base/memorybudgetmanager/AndroidManifest.xml)

    // A small amount designed to exceed the budgets above.  100MB.
    private static final long OVER_BUDGET = 1024L * 1024 * 100;

    @Before
    public void setUp() {
        MemoryBudgetManager manager = getMemoryBudgetManager();
        manager.clearPackageBudget();
        manager.clearProcessBudget();

        // If the budgets to not return to the known values from the manifest, the test setup is
        // invalid, and the test should be skipped.
        assumeTrue(waitUntilPackageBudgetSet(manager, PACKAGE_BUDGET));
        assumeTrue(waitUntilProcessBudgetSet(manager, PROCESS_BUDGET));
    }

    @After
    public void tearDown() throws Exception {
        allocatedBuffers.clear();
        System.gc();
        System.runFinalization();
        // Tell MemoryLimiter to resume monitoring our test. This is always safe to run.
        runShellCommand("am memory-limiter ignore none");
    }

    private static String runShellCommand(String cmd) throws IOException {
        ParcelFileDescriptor pfd =
                InstrumentationRegistry.getInstrumentation()
                        .getUiAutomation()
                        .executeShellCommand(cmd);
        try (InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /*
     * Spin until the predicate returns true or <timeout> milliseconds have elapsed.  Return true
     * if the predicate returned true and false on timeout.  This polls every 10ms.  The function
     * throws if the sleep() throws.
     *
     * Copied from:
     * frameworks/base/services/tests/MemoryLimiterTests/src/com/android/server/am/TestUtils.java
     */
    static boolean waitUntil(BooleanSupplier f, long timeoutMs) {
        final long start = SystemClock.uptimeMillis();
        while (true) {
            if (f.getAsBoolean()) {
                return true;
            }
            final long now = SystemClock.uptimeMillis();
            if (now - start > timeoutMs) {
                return false;
            }
            SystemClock.sleep(10);
        }
    }

    private static final long BUDGET_REACHED_TIMEOUT_MS = 5_000;

    private static boolean waitUntilPackageBudgetSet(
            MemoryBudgetManager manager, long budgetBytes) {
        return waitUntil(
                () -> manager.getPackageBudgetBytes() == budgetBytes, BUDGET_REACHED_TIMEOUT_MS);
    }

    private static boolean waitUntilProcessBudgetSet(
            MemoryBudgetManager manager, long budgetBytes) {
        return waitUntil(
                () -> manager.getProcessBudgetBytes() == budgetBytes, BUDGET_REACHED_TIMEOUT_MS);
    }

    private static MemoryBudgetManager getMemoryBudgetManager() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        MemoryBudgetManager manager = context.getSystemService(MemoryBudgetManager.class);
        assertNotNull("MemoryBudget service should not be null", manager);
        return manager;
    }

    @Test
    public void testGetPackageCurrentUsageBytes() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        long bytes = manager.getPackageCurrentUsageBytes();
        assertTrue("Expected positive package usage bytes, got: " + bytes, bytes > 0);
    }

    @Test
    public void testGetProcessCurrentUsageBytes() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        long bytes = manager.getProcessCurrentUsageBytes();
        assertTrue("Expected positive process usage bytes, got: " + bytes, bytes > 0);
    }

    private static final long MB = 1024 * 1024;

    private static void syncLooper(HandlerThread thread) throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        new Handler(thread.getLooper()).post(latch::countDown);
        assertTrue(
                "Timed out syncing custom looper thread",
                latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
    }

    private void runWatcherTest(boolean isPackage, HandlerThread customThread) throws Exception {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());

        MemoryBudgetManager manager = getMemoryBudgetManager();
        int targetId = isPackage ? Process.myUid() : Process.myPid();
        String flag = isPackage ? "-u " : "-p ";

        long usage =
                isPackage
                        ? manager.getPackageCurrentUsageBytes()
                        : manager.getProcessCurrentUsageBytes();
        long baselineBytes = usage > 0 ? usage : 30 * MB;
        long limitBytes = Math.max(40 * MB, baselineBytes + 10 * MB);

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Looper> callbackLooper = new AtomicReference<>();
        MemoryBudgetManager.OnOverBudgetListener watcher =
                budget -> {
                    callbackLooper.set(Looper.myLooper());
                    latch.countDown();
                };

        Looper looper = customThread != null ? customThread.getLooper() : null;

        try {
            // Set budget ceiling
            if (isPackage) {
                manager.setPackageBudgetBytes(limitBytes);
                waitUntilPackageBudgetSet(manager, limitBytes);
            } else {
                manager.setProcessBudgetBytes(limitBytes);
                waitUntilProcessBudgetSet(manager, limitBytes);
            }

            // Register watcher
            if (looper == null) {
                InstrumentationRegistry.getInstrumentation()
                        .runOnMainSync(
                                () -> {
                                    if (isPackage) {
                                        manager.registerPackageOverBudgetListener(null, watcher);
                                    } else {
                                        manager.registerProcessOverBudgetListener(null, watcher);
                                    }
                                });
            } else {
                if (isPackage) {
                    manager.registerPackageOverBudgetListener(looper, watcher);
                } else {
                    manager.registerProcessOverBudgetListener(looper, watcher);
                }
                syncLooper(customThread);
            }

            // Allocate off-heap native memory to breach budget without exceeding Java heap
            // limit
            long allocBytes = limitBytes + 30 * MB;
            ByteBuffer alloc = ByteBuffer.allocateDirect((int) allocBytes);
            byte[] chunk = new byte[64 * 1024];
            Arrays.fill(chunk, (byte) 1);
            while (alloc.hasRemaining()) {
                int toWrite = Math.min(alloc.remaining(), chunk.length);
                alloc.put(chunk, 0, toWrite);
            }
            allocatedBuffers.add(alloc);

            boolean triggered = latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertTrue(
                    "OnOverBudgetListener callback was not triggered on "
                            + (isPackage ? "package" : "process")
                            + " budget breach",
                    triggered);

            if (looper != null) {
                assertEquals(
                        "OnOverBudgetListener callback was not invoked on the custom looper thread",
                        looper,
                        callbackLooper.get());
            }

        } finally {
            if (looper == null) {
                InstrumentationRegistry.getInstrumentation()
                        .runOnMainSync(
                                () -> {
                                    try {
                                        if (isPackage) {
                                            manager.unregisterPackageOverBudgetListener(watcher);
                                        } else {
                                            manager.unregisterProcessOverBudgetListener(watcher);
                                        }
                                    } catch (Exception ignored) {
                                    }
                                });
            } else {
                try {
                    if (isPackage) {
                        manager.unregisterPackageOverBudgetListener(watcher);
                    } else {
                        manager.unregisterProcessOverBudgetListener(watcher);
                    }
                    syncLooper(customThread);
                } catch (Exception ignored) {
                }
            }
            // Reset the budget
            if (isPackage) {
                manager.clearPackageBudget();
                waitUntilPackageBudgetSet(manager, PACKAGE_BUDGET);
            } else {
                manager.clearProcessBudget();
                waitUntilProcessBudgetSet(manager, PROCESS_BUDGET);
            }
        }
        // To prevent an OOM on repeated calls of this method, we hint to the system that
        // gc might free some memory.
        System.gc();
    }

    /**
     * Test that the registered process OnOverBudgetListener watcher callback is invoked when the
     * process memory usage breaches the process budget.
     */
    @Test
    public void testWatcherCallbackOnProcessBudgetBreach() throws Exception {
        runWatcherTest(/* isPackage= */ false, /* customThread= */ null);
    }

    /**
     * Test that the registered package OnOverBudgetListener watcher callback is invoked when the
     * package memory usage breaches the package budget.
     */
    @Test
    public void testWatcherCallbackOnPackageBudgetBreach() throws Exception {
        runWatcherTest(/* isPackage= */ true, /* customThread= */ null);
    }

    /**
     * Test that the registered process OnOverBudgetListener watcher callback is invoked on a custom
     * looper thread when the process memory usage breaches the process budget.
     */
    @Test
    public void testWatcherCallbackOnProcessBudgetBreachWithCustomLooper() throws Exception {
        HandlerThread thread = new HandlerThread("ProcessBudgetWatcherThread");
        thread.start();
        try {
            runWatcherTest(/* isPackage= */ false, thread);
        } finally {
            thread.quitSafely();
        }
    }

    /**
     * Test that the registered package OnOverBudgetListener watcher callback is invoked on a custom
     * looper thread when the package memory usage breaches the package budget.
     */
    @Test
    public void testWatcherCallbackOnPackageBudgetBreachWithCustomLooper() throws Exception {
        HandlerThread thread = new HandlerThread("PackageBudgetWatcherThread");
        thread.start();
        try {
            runWatcherTest(/* isPackage= */ true, thread);
        } finally {
            thread.quitSafely();
        }
    }

    /**
     * Test that {@link MemoryBudgetManager#getPackageBudgetBytes()} returns a valid positive budget
     * or {@link MemoryBudgetManager#LIMIT_IS_DISABLED} when no package budget is set.
     */
    @Test
    public void testGetPackageBudgetBytes() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        long bytes = manager.getPackageBudgetBytes();
        assertTrue(
                "Expected positive or disabled package budget bytes, got: " + bytes,
                bytes > 0 || bytes == MemoryBudgetManager.LIMIT_IS_DISABLED);
    }

    /**
     * Test that {@link MemoryBudgetManager#getProcessBudgetBytes()} returns a valid positive budget
     * or {@link MemoryBudgetManager#LIMIT_IS_DISABLED} when no process budget is set.
     */
    @Test
    public void testGetProcessBudgetBytes() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        long bytes = manager.getProcessBudgetBytes();
        assertTrue(
                "Expected positive or disabled process budget bytes, got: " + bytes,
                bytes > 0 || bytes == MemoryBudgetManager.LIMIT_IS_DISABLED);
    }

    /**
     * Test setting a package budget via {@link MemoryBudgetManager#setPackageBudgetBytes(long)} and
     * clearing it via {@link MemoryBudgetManager#clearPackageBudget()}.
     */
    @Test
    public void testSetAndClearPackageBudgetBytes() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        long initialBudget = manager.getPackageBudgetBytes();
        long usage = manager.getPackageCurrentUsageBytes();
        long baselineBytes = usage > 0 ? usage : 30 * MB;
        long targetBudget = Math.max(40 * MB, baselineBytes + 10 * MB);

        try {
            manager.setPackageBudgetBytes(targetBudget);
            waitUntilPackageBudgetSet(manager, targetBudget);
            assertEquals(
                    "Package budget should match the value set",
                    targetBudget,
                    manager.getPackageBudgetBytes());

            long secondTargetBudget = targetBudget + 10 * MB;
            manager.setPackageBudgetBytes(secondTargetBudget);
            waitUntilPackageBudgetSet(manager, secondTargetBudget);
            assertEquals(
                    "Package budget should match the updated value set",
                    secondTargetBudget,
                    manager.getPackageBudgetBytes());
        } finally {
            manager.clearPackageBudget();
        }
        waitUntilPackageBudgetSet(manager, initialBudget);
        assertEquals(
                "Package budget should be restored after clear",
                initialBudget,
                manager.getPackageBudgetBytes());
    }

    /**
     * Test setting a process budget via {@link MemoryBudgetManager#setProcessBudgetBytes(long)} and
     * clearing it via {@link MemoryBudgetManager#clearProcessBudget()}.
     */
    @Test
    public void testSetAndClearProcessBudgetBytes() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        long initialBudget = manager.getProcessBudgetBytes();
        long usage = manager.getProcessCurrentUsageBytes();
        long baselineBytes = usage > 0 ? usage : 30 * MB;
        long targetBudget = Math.max(40 * MB, baselineBytes + 10 * MB);

        try {
            manager.setProcessBudgetBytes(targetBudget);
            waitUntilProcessBudgetSet(manager, targetBudget);
            assertEquals(
                    "Process budget should match the value set",
                    targetBudget,
                    manager.getProcessBudgetBytes());

            long secondTargetBudget = targetBudget + 10 * MB;
            manager.setProcessBudgetBytes(secondTargetBudget);
            waitUntilProcessBudgetSet(manager, secondTargetBudget);
            assertEquals(
                    "Process budget should match the updated value set",
                    secondTargetBudget,
                    manager.getProcessBudgetBytes());
        } finally {
            manager.clearProcessBudget();
        }
        waitUntilProcessBudgetSet(manager, initialBudget);
        assertEquals(
                "Process budget should be restored after clear",
                initialBudget,
                manager.getProcessBudgetBytes());
    }

    /**
     * Test that calling {@link MemoryBudgetManager#setPackageBudgetBytes(long)} with an invalid
     * negative budget throws {@link IllegalArgumentException}.
     */
    @Test
    public void testSetPackageBudgetBytesInvalid() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        try {
            assertThrows(IllegalArgumentException.class, () -> manager.setPackageBudgetBytes(-1));
        } finally {
            manager.clearPackageBudget();
        }
    }

    /**
     * Test that calling {@link MemoryBudgetManager#setProcessBudgetBytes(long)} with an invalid
     * negative budget throws {@link IllegalArgumentException}.
     */
    @Test
    public void testSetProcessBudgetBytesInvalid() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        try {
            assertThrows(IllegalArgumentException.class, () -> manager.setProcessBudgetBytes(-1));
        } finally {
            manager.clearProcessBudget();
        }
    }

    /**
     * Test that calling {@link MemoryBudgetManager#setPackageBudgetBytes(long)} with a budget
     * that exceeds system limits throws {@link IllegalArgumentException}.
     */
    @Test
    @RequiresFlagsEnabled(com.android.server.am.Flags.FLAG_MEMORY_LIMITER_SETS_MEMORY_BUDGET)
    public void testSetPackageBudgetBytesExceedsLimitThrows() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        long hugeBudget = PACKAGE_BUDGET + OVER_BUDGET;
        try {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> manager.setPackageBudgetBytes(hugeBudget));
        } finally {
            manager.clearPackageBudget();
        }
    }

    /**
     * Test that calling {@link MemoryBudgetManager#setProcessBudgetBytes(long)} with a budget
     * that exceeds system limits throws {@link IllegalArgumentException}.
     */
    @Test
    @RequiresFlagsEnabled(com.android.server.am.Flags.FLAG_MEMORY_LIMITER_SETS_MEMORY_BUDGET)
    public void testSetProcessBudgetBytesExceedsLimitThrows() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        long hugeBudget = PROCESS_BUDGET + OVER_BUDGET;
        try {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> manager.setProcessBudgetBytes(hugeBudget));
        } finally {
            manager.clearProcessBudget();
        }
    }

    private static void allocateDirectBytes(List<ByteBuffer> buffers, long amount) {
        if (amount <= 0) return;
        ByteBuffer alloc = ByteBuffer.allocateDirect(Math.toIntExact(amount));
        byte[] chunk = new byte[64 * 1024];
        Arrays.fill(chunk, (byte) 1);
        while (alloc.hasRemaining()) {
            int toWrite = Math.min(alloc.remaining(), chunk.length);
            alloc.put(chunk, 0, toWrite);
        }
        buffers.add(alloc);
    }

    @Test
    public void testWatcherCallbackDebouncingProcess() throws Exception {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());

        MemoryBudgetManager manager = getMemoryBudgetManager();

        long usage = manager.getProcessCurrentUsageBytes();
        long baselineBytes = usage > 0 ? usage : 30 * MB;
        long limitBytes = Math.max(40 * MB, baselineBytes + 10 * MB);

        List<Long> timestamps = new CopyOnWriteArrayList<>();
        final CountDownLatch latch1 = new CountDownLatch(1);
        final CountDownLatch latch2 = new CountDownLatch(2);
        final AtomicInteger callbackCount = new AtomicInteger(0);

        MemoryBudgetManager.OnOverBudgetListener watcher = new MemoryBudgetManager.OnOverBudgetListener() {
            @Override
            public void onOverBudget(long budget) {
                long now = SystemClock.elapsedRealtime();
                timestamps.add(now);
                callbackCount.incrementAndGet();
                latch1.countDown();
                latch2.countDown();
            }
        };

        HandlerThread watcherThread = null;

        try {
            watcherThread = new HandlerThread("WatcherThread");
            watcherThread.start();
            Looper watcherLooper = watcherThread.getLooper();

            // Set budget ceiling
            manager.setProcessBudgetBytes(limitBytes);
            waitUntilProcessBudgetSet(manager, limitBytes);

            // Register watcher and wait for it to complete
            CountDownLatch regLatch = new CountDownLatch(1);
            manager.registerProcessOverBudgetListener(watcherLooper, watcher);
            new Handler(watcherLooper).post(() -> regLatch.countDown());
            assertTrue("Timed out waiting for watcher registration", regLatch.await(5, TimeUnit.SECONDS));

            // 1. First allocation: breach the limit by 30MB
            allocateDirectBytes(allocatedBuffers, limitBytes + 30 * MB);
            assertTrue("First watcher callback was not triggered", latch1.await(10, TimeUnit.SECONDS));
            assertEquals("Callback count should be 1 after first breach", 1, callbackCount.get());

            // 2. Second breach within debounce window (200ms sleep): lower budget to trigger kernel event
            manager.setProcessBudgetBytes(limitBytes - 5 * MB);
            waitUntilProcessBudgetSet(manager, limitBytes - 5 * MB);
            SystemClock.sleep(200);
            assertEquals("Callback count should STILL be 1 (suppressed by debouncing)", 1, callbackCount.get());

            // 3. Clear buffers and sleep past the 1000ms debounce window
            allocatedBuffers.clear();
            System.gc();
            SystemClock.sleep(1000);

            // 4. Restore budget and allocate again to breach after debounce window
            manager.setProcessBudgetBytes(limitBytes);
            waitUntilProcessBudgetSet(manager, limitBytes);
            allocateDirectBytes(allocatedBuffers, limitBytes + 30 * MB);
            assertTrue("Second callback was not triggered after debounce window", latch2.await(10, TimeUnit.SECONDS));
            assertEquals("Final callback count should be 2", 2, callbackCount.get());

            long diff = timestamps.get(1) - timestamps.get(0);
            assertTrue("Callbacks too close: " + diff + "ms (debouncing failed)", diff >= 1000);

        } finally {
            try {
                manager.unregisterProcessOverBudgetListener(watcher);
            } catch (Exception ignored) {}
            try {
                manager.clearProcessBudget();
            } catch (Exception ignored) {}
            if (watcherThread != null) {
                watcherThread.quitSafely();
            }
            allocatedBuffers.clear();
            System.gc();
        }
    }
}
