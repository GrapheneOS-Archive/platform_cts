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

import android.app.ActivityManager;
import android.app.Flags;
import android.app.MemoryBudgetManager;
import android.content.Context;
import android.graphics.Bitmap;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** Tests for Java {@link MemoryBudgetManager} budget watcher APIs. */
@RequiresFlagsEnabled(Flags.FLAG_MEMORY_BUDGETS_ENABLED)
@RunWith(AndroidJUnit4.class)
public class MemoryBudgetManagerTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final int TIMEOUT_SECONDS = 7;

    @After
    public void tearDown() throws Exception {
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

    private static void waitUntilPackageBudgetReached(
            MemoryBudgetManager manager, long budgetBytes) {
        waitUntil(
                () -> manager.getPackageCurrentUsageBytes() >= budgetBytes,
                BUDGET_REACHED_TIMEOUT_MS);
    }

    private static void waitUntilProcessBudgetReached(
            MemoryBudgetManager manager, long budgetBytes) {
        waitUntil(
                () -> manager.getProcessCurrentUsageBytes() >= budgetBytes,
                BUDGET_REACHED_TIMEOUT_MS);
    }

    private static void waitUntilPackageBudgetSet(MemoryBudgetManager manager, long budgetBytes) {
        waitUntil(() -> manager.getPackageBudgetBytes() == budgetBytes, BUDGET_REACHED_TIMEOUT_MS);
    }

    private static void waitUntilProcessBudgetSet(MemoryBudgetManager manager, long budgetBytes) {
        waitUntil(() -> manager.getProcessBudgetBytes() == budgetBytes, BUDGET_REACHED_TIMEOUT_MS);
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
            runShellCommand("am memory-limiter manual " + flag + targetId + " " + limitBytes);
            if (isPackage) {
                waitUntilPackageBudgetReached(manager, limitBytes);
            } else {
                waitUntilProcessBudgetReached(manager, limitBytes);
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
            alloc = null;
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
            runShellCommand("am memory-limiter manual " + flag + targetId + " none");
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
    public void testSetPackageBudgetBytesExceedsLimitThrows() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        long hugeBudget = getExceedLimitBudget();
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
    public void testSetProcessBudgetBytesExceedsLimitThrows() {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());
        MemoryBudgetManager manager = getMemoryBudgetManager();
        long hugeBudget = getExceedLimitBudget();
        try {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> manager.setProcessBudgetBytes(hugeBudget));
        } finally {
            manager.clearProcessBudget();
        }
    }

    private static long getExceedLimitBudget() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ActivityManager activityManager = context.getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo memoryInfo = new ActivityManager.MemoryInfo();
        activityManager.getMemoryInfo(memoryInfo);
        return memoryInfo.totalMem + 1024 * 1024 * 1024L; // totalMem + 1GB
    }

    @Test
    public void testWatcherCallbackDebouncingProcess() throws Exception {
        Assume.assumeFalse("Isolated process cannot access cgroups", Process.isIsolated());

        MemoryBudgetManager manager = getMemoryBudgetManager();
        int targetId = Process.myPid();
        String flag = "-p ";

        long usage = manager.getProcessCurrentUsageBytes();
        long limitBytes = usage + 10 * MB;

        List<Long> timestamps = new CopyOnWriteArrayList<>();
        final CountDownLatch latch = new CountDownLatch(2);
        final CompletableFuture<Void> allocatorFuture = new CompletableFuture<>();

        class TestListener implements MemoryBudgetManager.OnOverBudgetListener {
            @Override
            public void onOverBudget(long budget) {
                long now = SystemClock.elapsedRealtime();
                timestamps.add(now);
                latch.countDown();
            }
        }
        TestListener watcher = new TestListener();

        class Allocator implements Runnable {
            volatile boolean running = true;
            final long limitBytes;

            Allocator(long limitBytes) {
                this.limitBytes = limitBytes;
            }

            @Override
            public void run() {
                while (running) {
                    try {
                        // Inline allocateBitmap logic. ARGB_8888 uses 4 bytes per pixel.
                        long bytes = limitBytes + 10 * MB;
                        int pixels = (int) (bytes / 4);
                        int width = (int) Math.sqrt(pixels);
                        int height = pixels / width;
                        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                        bmp.recycle();
                    } catch (Exception e) {
                        allocatorFuture.completeExceptionally(e);
                        latch.countDown();
                        break;
                    }
                    Thread.yield();
                }
                if (!allocatorFuture.isCompletedExceptionally()) {
                    allocatorFuture.complete(null);
                }
            }
        }

        try {
            // Set budget ceiling
            runShellCommand("am memory-limiter manual " + flag + targetId + " " + limitBytes);
            waitUntilProcessBudgetReached(manager, limitBytes);

            // Register watcher
            manager.registerProcessOverBudgetListener(null, watcher);

            // Start allocator
            Allocator allocator = new Allocator(limitBytes);
            Thread allocatorThread = new Thread(allocator);
            allocatorThread.start();

            // Wait for 2 callbacks. If debouncing works, this should take >= 1000ms.
            // If debouncing is broken, it will take much less time.
            // Increased timeout to 15s to avoid flakes on slow emulators.
            assertTrue("Timed out waiting for 2 callbacks", latch.await(15, TimeUnit.SECONDS));

            // Stop allocator immediately
            allocator.running = false;
            allocatorThread.join(10_000);

            // Propagate allocator exception if any
            try {
                allocatorFuture.getNow(null);
            } catch (Exception e) {
                throw new AssertionError("Error in allocator thread", e);
            }

            assertTrue("Expected at least 2 callbacks, got " + timestamps.size(), timestamps.size() >= 2);
            long diff = timestamps.get(1) - timestamps.get(0);
            assertTrue("Callbacks too close: " + diff + "ms", diff >= 1000);

        } finally {
            try {
                manager.unregisterProcessOverBudgetListener(watcher);
            } catch (Exception ignored) {}
            runShellCommand("am memory-limiter manual " + flag + targetId + " none");
        }
    }
}
