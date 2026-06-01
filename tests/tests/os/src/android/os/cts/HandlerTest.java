/*
 * Copyright (C) 2009 The Android Open Source Project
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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.Handler.Callback;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.platform.test.annotations.AppModeSdkSandbox;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Printer;

import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.TestThread;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@AppModeSdkSandbox(reason = "Allow test in the SDK sandbox (does not prevent other modes).")
@RunWith(AndroidJUnit4.class)
public class HandlerTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    public static final int MESSAGE_WHAT = 3;

    // time when message should be handled.
    static final int RUNTIME = 300;

    // time when check whether the message is handled.
    static final long DELAYED = RUNTIME + 50;

    private static final long TIMEOUT_SEC = 5;

    // Handler
    private Handler mHandler;
    private TestHandler mHandler1;

    @Before
    public void setUp() throws Exception {
        mHandler = new Handler(Looper.getMainLooper());
        mHandler1 = new TestHandler(Looper.getMainLooper());
    }

    @After
    public void tearDown() throws Exception {
        mHandler.removeCallbacksAndMessages(null);
        mHandler1.removeCallbacksAndMessages(null);
        mHandler1.reset();
    }

    @Test
    public void testConstructor() throws Throwable {
        final Callback cb = new Callback() {
            public boolean handleMessage(Message msg) {
                return false;
            }
        };

        new TestThread(new Runnable() {
            public void run() {
                Looper.prepare();
                new Handler();
                new Handler(cb);
            }
        }).runTest(RUNTIME);

        // new the Handler instance
        new Handler(Looper.getMainLooper());
        new Handler(Looper.getMainLooper(), cb);
    }

    @Test
    public void testPostAtTime1() throws Exception {
        TestRunnable r = new TestRunnable();
        long startTime = SystemClock.uptimeMillis();
        assertTrue(mHandler.postAtTime(r, startTime + RUNTIME));
        assertFalse(r.isRun());
        r.await();
        long endTime = SystemClock.uptimeMillis();
        assertTrue("Executed too early", (endTime - startTime) >= RUNTIME);
        assertTrue(r.isRun());
        mHandler.removeCallbacks(r);
    }

    @Test
    public void testPostAtTime2() throws Exception {
        TestRunnable r = new TestRunnable();
        Object token = new Object();
        long startTime = SystemClock.uptimeMillis();
        assertTrue(mHandler.postAtTime(r, token, startTime + RUNTIME));
        assertFalse(r.isRun());
        r.await();
        long endTime = SystemClock.uptimeMillis();
        assertTrue("Executed too early", (endTime - startTime) >= RUNTIME);
        assertTrue(r.isRun());
        mHandler.removeCallbacks(r);
    }

    @Test
    public void testSendMessageAtTime() throws Exception {
        Message msg = mHandler1.obtainMessage();
        long startTime = SystemClock.uptimeMillis();
        assertTrue(mHandler1.sendMessageAtTime(msg, startTime + RUNTIME));
        assertNull(mHandler1.message);
        mHandler1.awaitMessage();
        long endTime = SystemClock.uptimeMillis();
        assertTrue("Executed too early", (endTime - startTime) >= RUNTIME);
        assertSame(msg, mHandler1.message);
        mHandler1.removeMessages(msg.what);
    }

    @Test
    public void testDump() {
        final String prefix = "AndroidTest";
        MockPrinter pw = new MockPrinter();
        mHandler.dump(pw, prefix);
    }

    @Test
    public void testHasMessagesWithInt() {
        Message msg = mHandler.obtainMessage();
        assertFalse(mHandler.hasMessages(msg.what));
        mHandler.sendMessageAtTime(msg, SystemClock.uptimeMillis() + RUNTIME);
        assertTrue(mHandler.hasMessages(msg.what));
        mHandler.removeMessages(msg.what);
        assertFalse(mHandler.hasMessages(msg.what));
    }

    @Test
    public void testHasMessagesWithObject() {
        Message msg = mHandler.obtainMessage();
        msg.obj = new Object();
        assertFalse(mHandler.hasMessages(msg.what, msg.obj));
        mHandler.sendMessageAtTime(msg, SystemClock.uptimeMillis() + RUNTIME);
        assertTrue(mHandler.hasMessages(msg.what, msg.obj));
        mHandler.removeMessages(msg.what);
        assertFalse(mHandler.hasMessages(msg.what, msg.obj));
    }

    @RequiresFlagsEnabled(android.os.Flags.FLAG_MAINLINE_VCN_PLATFORM_API)
    @Test
    public void testHasMessagesOrCallbacks() {
        assertFalse(mHandler.hasMessagesOrCallbacks());

        // Test message
        final Message msg = mHandler.obtainMessage();
        mHandler.sendMessageAtTime(msg, SystemClock.uptimeMillis() + RUNTIME);
        assertTrue(mHandler.hasMessagesOrCallbacks());

        mHandler.removeMessages(msg.what);
        assertFalse(mHandler.hasMessagesOrCallbacks());

        // Test callback
        final Object obj = new Object();
        final TestRunnable mr = new TestRunnable();
        mHandler.postAtTime(mr, obj, SystemClock.uptimeMillis() + RUNTIME);
        assertTrue(mHandler.hasMessagesOrCallbacks());

        mHandler.removeCallbacksAndMessages(obj);
        assertFalse(mHandler.hasMessagesOrCallbacks());
    }

    @Test
    public void testRemoveCallbacksAndMessages() throws Exception {
        Message msg = mHandler1.obtainMessage();
        long uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler1.sendMessageAtTime(msg, uptime);

        // Test the obj == null
        mHandler1.removeCallbacksAndMessages(null);
        TestRunnable sentinel = new TestRunnable();
        mHandler.postAtTime(sentinel, uptime);
        sentinel.await();
        assertNull(mHandler1.message);
        mHandler1.reset();

        msg = mHandler1.obtainMessage();
        msg.obj = new Object();
        uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler1.sendMessageAtTime(msg, uptime);

        // Test the obj == p.obj for message
        mHandler1.removeCallbacksAndMessages(msg.obj);
        sentinel = new TestRunnable();
        mHandler.postAtTime(sentinel, uptime);
        sentinel.await();
        assertNull(mHandler1.message);
        mHandler1.reset();

        // Test remove a callback
        final Object obj = new Object();
        TestRunnable mr1 = new TestRunnable();
        uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler1.postAtTime(mr1, obj, uptime);
        mHandler1.removeCallbacksAndMessages(obj);
        sentinel = new TestRunnable();
        mHandler.postAtTime(sentinel, uptime);
        sentinel.await();
        assertFalse(mr1.isRun());

        // test remove a wrong callback
        mr1 = new TestRunnable();
        uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler1.postAtTime(mr1, obj, uptime);
        mHandler1.removeCallbacksAndMessages(new Object());
        mr1.await();
        assertTrue(mr1.isRun());
    }

    private static class TestObject {
        public final int id;

        TestObject(int id) {
            this.id = id;
        }

        @Override
        public int hashCode() {
            return Objects.hash(id);
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof TestObject)) return false;
            final TestObject that = (TestObject) o;
            return id == that.id;
        }
    }

    @RequiresFlagsEnabled(android.os.Flags.FLAG_MAINLINE_VCN_PLATFORM_API)
    @Test
    public void testRemoveCallbacksAndEqualMessages() {
        // Test remove a message
        final int objectIdForMsg = 1;
        final Message msg = mHandler.obtainMessage();
        msg.obj = new TestObject(objectIdForMsg);

        mHandler.sendMessageAtTime(msg, SystemClock.uptimeMillis() + RUNTIME);
        assertTrue(mHandler.hasMessages(msg.what, msg.obj));
        mHandler.removeCallbacksAndEqualMessages(new TestObject(objectIdForMsg));
        assertFalse(mHandler.hasMessages(msg.what, msg.obj));

        // Test remove a Callback
        final int objectIdForCb = 2;
        final Object cbObj = new TestObject(objectIdForCb);
        final TestRunnable mr = new TestRunnable();

        mHandler.postAtTime(mr, cbObj, SystemClock.uptimeMillis() + RUNTIME);
        assertTrue(mHandler.hasCallbacks(mr));
        mHandler.removeCallbacksAndEqualMessages(new TestObject(objectIdForCb));
        assertFalse(mHandler.hasCallbacks(mr));
    }

    @Test
    public void testSendEmptyMessageAtTime() throws Exception {
        long startTime = SystemClock.uptimeMillis();
        assertTrue(mHandler1.sendEmptyMessageAtTime(MESSAGE_WHAT, startTime + RUNTIME));
        assertEquals(0, mHandler1.what);
        mHandler1.awaitMessage();
        long endTime = SystemClock.uptimeMillis();
        assertTrue("Executed too early", (endTime - startTime) >= RUNTIME);
        assertEquals(MESSAGE_WHAT, mHandler1.what);
        mHandler1.removeMessages(MESSAGE_WHAT);
    }

    @Test
    public void testGetLooper() {
        // new the Handler instance
        Looper looper = Looper.getMainLooper();
        Handler handler = new Handler(looper);
        assertSame(looper, handler.getLooper());
    }

    @Test
    public void testRemoveCallbacks() throws Exception {
        // test remove right object.
        TestRunnable r = new TestRunnable();
        TestRunnable sentinel = new TestRunnable();
        long uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler.postAtTime(r, uptime);
        mHandler.postAtTime(sentinel, uptime);
        mHandler.removeCallbacks(r);
        sentinel.await();
        assertFalse(r.isRun());

        // test remove wrong object.
        r = new TestRunnable();
        TestRunnable mr = new TestRunnable();
        uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler.postAtTime(r, uptime);
        mHandler.removeCallbacks(mr);
        r.await();
        assertTrue(r.isRun());
    }

    @Test
    public void testRemoveCallbacksWithObject() throws Exception {
        // test remove right object.
        TestRunnable r1 = new TestRunnable();
        TestRunnable sentinel = new TestRunnable();
        Object token = new Object();
        long uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler.postAtTime(r1, token, uptime);
        mHandler.postAtTime(sentinel, token, uptime);
        mHandler.removeCallbacks(r1, token);
        sentinel.await();
        assertFalse(r1.isRun());

        // test remove wrong object.
        r1 = new TestRunnable();
        TestRunnable r2 = new TestRunnable();
        uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler.postAtTime(r1, token, uptime);
        mHandler.removeCallbacks(r2, token);
        r1.await();
        assertTrue(r1.isRun());

        // test remove with right callback and wrong token
        r1 = new TestRunnable();
        uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler.postAtTime(r1, token, uptime);
        Object wrongToken = new Object();
        mHandler.removeCallbacks(r1, wrongToken);
        r1.await();
        assertTrue(r1.isRun());
    }

    @Test
    public void testRemoveMessages() throws Exception {
        // test remove right message
        Message msg = mHandler1.obtainMessage();
        msg.what = 100;
        long uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler1.sendMessageAtTime(msg, uptime);
        mHandler1.removeMessages(msg.what);
        TestRunnable sentinel = new TestRunnable();
        mHandler.postAtTime(sentinel, uptime);
        sentinel.await();
        assertNull(mHandler1.message);
        assertEquals(0, mHandler1.what);
        mHandler1.reset();

        // test remove wrong message
        msg = mHandler1.obtainMessage();
        msg.what = 100;
        uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler1.sendMessageAtTime(msg, uptime);
        mHandler1.removeMessages(101);
        mHandler1.awaitMessage();
        assertEquals(100, mHandler1.what);
    }

    @Test
    public void testRemoveMessagesWithObject() throws Exception {
        // test remove right message
        Message msg = mHandler1.obtainMessage();
        msg.obj = new Object();
        msg.what = 100;
        long uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler1.sendMessageAtTime(msg, uptime);
        mHandler1.removeMessages(msg.what, msg.obj);
        TestRunnable sentinel = new TestRunnable();
        mHandler.postAtTime(sentinel, uptime);
        sentinel.await();
        assertNull(mHandler1.message);
        assertEquals(0, mHandler1.what);
        mHandler1.reset();

        // test remove wrong message
        msg = mHandler1.obtainMessage();
        msg.obj = new Object();
        msg.what = 100;
        Message wrongMessage = mHandler1.obtainMessage();
        wrongMessage.obj = new Object();
        wrongMessage.what = 111;
        uptime = SystemClock.uptimeMillis() + RUNTIME;
        mHandler1.sendMessageAtTime(msg, uptime);
        mHandler1.removeMessages(msg.what, wrongMessage.obj);
        mHandler1.awaitMessage();
        assertEquals(100, mHandler1.what);
    }

    @RequiresFlagsEnabled(android.os.Flags.FLAG_MAINLINE_VCN_PLATFORM_API)
    @Test
    public void testRemoveEqualMessages() {
        final int objectId = 1;
        final Message msg = mHandler.obtainMessage();
        msg.obj = new TestObject(objectId);

        mHandler.sendMessageAtTime(msg, SystemClock.uptimeMillis() + RUNTIME);
        assertTrue(mHandler.hasMessages(msg.what, msg.obj));
        mHandler.removeEqualMessages(msg.what, new TestObject(objectId));
        assertFalse(mHandler.hasMessages(msg.what, msg.obj));
    }

    @Test
    public void testSendMessage() throws Exception {
        Message msg = mHandler1.obtainMessage();
        assertTrue(mHandler1.sendMessage(msg));
        mHandler1.awaitMessage();
        assertSame(msg, mHandler1.message);
        mHandler1.removeMessages(msg.what);
    }

    @Test
    public void testObtainMessage() {
         Message msg = mHandler.obtainMessage();
         assertNotNull(msg);
         assertEquals(mHandler, msg.getTarget());
    }

    @Test
    public void testObtainMessageWithInt() {
         // new the Handler instance
         Handler handler = new Handler(Looper.getMainLooper());
         Message msg = handler.obtainMessage();
         msg.what = 100;
         Message msg1 = mHandler.obtainMessage(msg.what);
         assertNotNull(msg1);
         assertEquals(mHandler, msg1.getTarget());
         assertEquals(msg.what, msg1.what);
    }

    @Test
    public void testObtainMessageWithIntObject() {
        // new the Handler instance
        Handler handler = new Handler(Looper.getMainLooper());
        Message msg = handler.obtainMessage();
        msg.what = 100;
        msg.obj = new Object();
        Message msg1 = mHandler.obtainMessage(msg.what, msg.obj);
        assertNotNull(msg1);
        assertEquals(mHandler, msg1.getTarget());
        assertEquals(msg.what, msg1.what);
        assertSame(msg.obj, msg1.obj);
    }

    @Test
    public void testObtainMessageWithMutiInt() {
        // new the Handler instance
        Handler handler = new Handler(Looper.getMainLooper());
        Message msg = handler.obtainMessage();
        msg.what = 100;
        msg.arg1 = 101;
        msg.arg2 = 102;
        Message msg1 = mHandler.obtainMessage(msg.what, msg.arg1, msg.arg2);
        assertNotNull(msg1);
        assertEquals(mHandler, msg1.getTarget());
        assertEquals(msg.what, msg1.what);
        assertEquals(msg.arg1, msg1.arg1);
        assertEquals(msg.arg2, msg1.arg2);
    }

    @Test
    public void testObtainMessageWithMutiIntObject() {
        // new the Handler instance
        Handler handler = new Handler(Looper.getMainLooper());
        Message msg = handler.obtainMessage();
        msg.what = 100;
        msg.arg1 = 1000;
        msg.arg2 = 2000;
        msg.obj = new Object();
        Message msg1 = mHandler.obtainMessage(msg.what, msg.arg1, msg.arg2, msg.obj);
        assertNotNull(msg1);
        assertEquals(mHandler, msg1.getTarget());
        assertEquals(msg.arg1, msg1.arg1);
        assertEquals(msg.arg2, msg1.arg2);
        assertSame(msg.obj, msg1.obj);
    }

    @Test
    public void testSendMessageAtFrontOfQueue() throws Exception {
        Message lateMsg = mHandler1.obtainMessage();
        mHandler1.sendEmptyMessageAtTime(lateMsg.what, SystemClock.uptimeMillis() + RUNTIME * 5);
        Message msg = mHandler1.obtainMessage();
        msg.what = 100;
        assertTrue(mHandler1.sendMessageAtFrontOfQueue(msg));
        mHandler1.awaitMessage();
        assertSame(msg, mHandler1.message);
        mHandler1.removeMessages(msg.what);
    }

    @Test
    public void testPostDelayed() throws Exception {
        TestRunnable r = new TestRunnable();
        long startTime = SystemClock.uptimeMillis();
        assertTrue(mHandler.postDelayed(r, DELAYED));
        assertFalse(r.isRun());
        r.await();
        long endTime = SystemClock.uptimeMillis();
        assertTrue("Executed too early", (endTime - startTime) >= DELAYED);
        assertTrue(r.isRun());
        mHandler.removeCallbacks(r);
    }

    @Test
    public void testPostAtFrontOfQueue() throws Exception {
        TestRunnable r = new TestRunnable();
        TestRunnable mr = new TestRunnable();
        assertFalse(r.isRun());
        assertTrue(mHandler.postDelayed(mr, DELAYED));
        assertTrue(mHandler.postAtFrontOfQueue(r));
        r.await();
        assertTrue(r.isRun());
    }

    @Test
    public void testSendMessageDelayed() throws Exception {
        Message msg = mHandler1.obtainMessage();
        long startTime = SystemClock.uptimeMillis();
        assertTrue(mHandler1.sendMessageDelayed(msg, DELAYED));
        assertNull(mHandler1.message);
        mHandler1.awaitMessage();
        long endTime = SystemClock.uptimeMillis();
        assertTrue("Executed too early", (endTime - startTime) >= DELAYED);
        assertSame(msg, mHandler1.message);
        mHandler1.removeMessages(msg.what);
    }

    @Test
    public void testPost() throws Exception {
        TestRunnable r = new TestRunnable();
        assertFalse(r.isRun());
        assertTrue(mHandler.post(r));
        r.await();
        assertTrue(r.isRun());
        mHandler.removeCallbacks(r);
    }

    @Test
    public void testSendEmptyMessageDelayed() throws Exception {
        Message msg = mHandler1.obtainMessage();
        msg.what = 100;
        long startTime = SystemClock.uptimeMillis();
        assertTrue(mHandler1.sendEmptyMessageDelayed(msg.what, DELAYED));
        mHandler1.awaitMessage();
        long endTime = SystemClock.uptimeMillis();
        assertTrue("Executed too early", (endTime - startTime) >= DELAYED);
        assertEquals(msg.what, mHandler1.what);
        mHandler1.removeMessages(msg.what);
    }

    @Test
    public void testDispatchMessage1() {
        // new the Handler instance
        TestHandler handler = new TestHandler();
        TestRunnable callback = new TestRunnable();
        Message msg = Message.obtain(handler, callback);
        handler.dispatchMessage(msg);
        assertNotNull(msg.getCallback());

        // Test the if branch
        assertTrue(callback.isRun());
    }

    @Test
    public void testDispatchMessage2() {
        // new the Handler instance
        TestHandler handler = new TestHandler();
        Message msg = handler.obtainMessage();
        handler.dispatchMessage(msg);

        // Test the else branch
        assertSame(msg, handler.message);
    }

    @Test
    public void testSendEmptyMessage() throws Exception {
        Message msg = mHandler1.obtainMessage();
        msg.what = 100;
        assertTrue(mHandler1.sendEmptyMessage(msg.what));
        mHandler1.awaitMessage();
        assertEquals(msg.what, mHandler1.what);
        mHandler1.removeMessages(msg.what);
    }

    @Test
    public void testToString() {
        assertNotNull(mHandler1.toString());
    }

    /**
     * TestRunnable
     */
    private class TestRunnable implements Runnable {
        // TestRunnable run
        private volatile boolean mIsRun;
        private final CountDownLatch mLatch = new CountDownLatch(1);

        public void run() {
            mIsRun = true;
            mLatch.countDown();
        }

        boolean isRun() {
            return mIsRun;
        }

        void await() throws InterruptedException {
            assertTrue("Timeout waiting for runnable to run",
                    mLatch.await(TIMEOUT_SEC, TimeUnit.SECONDS));
        }
    }

    /**
     * MockPrinter
     */
    private class MockPrinter implements Printer {
        String mOutput;

        public void println(String x) {
            mOutput = x;
        }

        public String getPrint() {
            return mOutput;
        }
    }

    /**
     * TestHandler
     */
    private class TestHandler extends Handler {
        volatile Message message;
        volatile int what;
        private volatile CountDownLatch mLatch = new CountDownLatch(1);

        TestHandler() {
            super(Looper.getMainLooper());
        }

        TestHandler(Looper looper) {
            super(looper);
        }

        @Override
        public void handleMessage(Message msg) {
            message = msg;
            what = message.what;
            mLatch.countDown();
        }

        void reset() {
            message = null;
            what = 0;
            mLatch = new CountDownLatch(1);
        }

        void awaitMessage() throws InterruptedException {
            assertTrue("Timeout waiting for message to be handled",
                    mLatch.await(TIMEOUT_SEC, TimeUnit.SECONDS));
        }
    }


}
