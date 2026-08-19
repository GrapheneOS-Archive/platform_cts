/*
 * Copyright (C) 2008 The Android Open Source Project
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

package android.os.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.platform.test.annotations.AppModeSdkSandbox;

import androidx.test.runner.AndroidJUnit4;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;

@AppModeSdkSandbox(reason = "Allow test in the SDK sandbox (does not prevent other modes).")
@RunWith(AndroidJUnit4.class)
public class HandlerThreadTest {
    private static final int SLEEPTIME = 100;

    @Test
    public void testConstructor() {
        // new the HandlerThread instance
        new HandlerThread("test");
        // new the HandlerThread instance
        new HandlerThread("test", Process.THREAD_PRIORITY_FOREGROUND);
    }

    @Test
    public void testGetThreadId() {
        MockHandlerThread ht = new MockHandlerThread("test");
        assertEquals(-1, ht.getThreadId());
        ht.start();
        sleep(SLEEPTIME);

        assertEquals(ht.getMyTid(), ht.getThreadId());

        assertTrue(ht.isRunCalled());

        assertTrue(ht.isOnLooperPreparedCalled());

        assertNotNull(ht.getLooper());
        Looper looper = ht.getLooper();
        assertNotNull(looper);
        assertSame(ht.getMyLooper(), looper);
    }

    private void sleep(long sleepTime) {
        try {
            Thread.sleep(sleepTime);
        } catch (InterruptedException e) {
        }
    }

    @Test
    public void testQuitIsIdempotent() throws InterruptedException {
        HandlerThread ht = new HandlerThread("test");
        ht.start();
        Handler handler = new Handler(ht.getLooper());

        final Semaphore semaphore = new Semaphore(0);
        final AtomicInteger runCount = new AtomicInteger(0);
        Runnable runnable = new Runnable() {
            @Override
            public void run() {
                semaphore.acquireUninterruptibly();
                runCount.incrementAndGet();
            }
        };

        // Post two blocked tasks.
        handler.post(runnable);
        handler.post(runnable);

        // Quit the HandlerThread safely.
        ht.quitSafely();
        // The first latchedRunnable may have already started.
        // The second latchedRunnable definitely hasn't started yet, but won't
        // be cancelled because we asked to quit safely.

        // Ask to quit again, but unsafely.
        ht.quit();
        // If we hadn't already called quitSafely, this would have removed the
        // second latchedRunnable from the queue.
        // But since any calls to `quit` or `quitSafely` following the first
        // such call is ignored, this will have no effect.

        // Unblock both tasks.
        semaphore.release(2);
        // Wait for the thread to quit.
        ht.join();
        assertFalse(ht.isAlive());
        // Both tasks should have run (the second quit had no effect).
        assertEquals(2, runCount.get());
    }

    static class MockHandlerThread extends HandlerThread {

        private boolean mIsOnLooperPreparedCalled;
        private int mMyTid;
        private Looper mLooper;
        private boolean mIsRunCalled;

        public MockHandlerThread(String name) {
            super(name);
        }

        public boolean isRunCalled() {
            return mIsRunCalled;
        }

        @Override
        public void onLooperPrepared() {
            mIsOnLooperPreparedCalled = true;
            mMyTid = Process.myTid();
            mLooper = getLooper();
            super.onLooperPrepared();
        }

        @Override
        public void run() {
            mIsRunCalled = true;
            super.run();
        }

        public boolean isOnLooperPreparedCalled() {
            return mIsOnLooperPreparedCalled;
        }

        public int getMyTid() {
            return mMyTid;
        }

        public Looper getMyLooper() {
            return mLooper;
        }
    }

}
