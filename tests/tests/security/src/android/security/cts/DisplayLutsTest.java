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

package android.security.cts;

import android.app.Instrumentation;
import android.content.Intent;
import android.hardware.HardwareBuffer;
import android.os.IBinder;
import android.os.ServiceManager;
import android.platform.test.annotations.AsbSecurityTest;
import android.view.SurfaceControl;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class DisplayLutsTest extends StsExtraBusinessLogicTestCase {

    private Instrumentation mInstrumentation;
    private DisplayLutsTestActivity mActivity;
    private SurfaceView mSurfaceView;

    @Before
    public void setUp() throws Exception {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        // Allow hidden API access for reflection
        mInstrumentation
                .getUiAutomation()
                .executeShellCommand("settings put global hidden_api_policy 1");

        // Launch Activity
        Intent intent =
                new Intent(mInstrumentation.getTargetContext(), DisplayLutsTestActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        mActivity = (DisplayLutsTestActivity) mInstrumentation.startActivitySync(intent);

        // Add SurfaceView and wait for it to be created
        final SurfaceView[] surfaceViewHolder = new SurfaceView[1];
        final CountDownLatch latch = new CountDownLatch(1);
        mActivity.runOnUiThread(
                () -> {
                    SurfaceView sv = new SurfaceView(mActivity);
                    sv.getHolder()
                            .addCallback(
                                    new SurfaceHolder.Callback() {
                                        @Override
                                        public void surfaceCreated(SurfaceHolder holder) {
                                            latch.countDown();
                                        }

                                        @Override
                                        public void surfaceChanged(
                                                SurfaceHolder holder,
                                                int format,
                                                int width,
                                                int height) {}

                                        @Override
                                        public void surfaceDestroyed(SurfaceHolder holder) {}
                                    });
                    mActivity.setContentView(sv);
                    surfaceViewHolder[0] = sv;
                });
        Assume.assumeTrue("SurfaceView creation timed out", latch.await(5, TimeUnit.SECONDS));
        mSurfaceView = surfaceViewHolder[0];
    }

    @After
    public void tearDown() throws Exception {
        if (mInstrumentation != null) {
            mInstrumentation
                    .getUiAutomation()
                    .executeShellCommand("settings delete global hidden_api_policy");
        }
        if (mActivity != null) {
            mActivity.finish();
        }
    }

    private boolean isSurfaceFlingerAlive() {
        IBinder binder = ServiceManager.getService("SurfaceFlinger");
        return binder != null && binder.isBinderAlive() && binder.pingBinder();
    }

    /** b/505573349: Heap OOB write / int32 overflow in LutShader */
    @Test
    @AsbSecurityTest(cveBugId = 505573349)
    public void test_cve_505573349_write() throws Exception {
        Assume.assumeTrue("SurfaceFlinger should be alive before test", isSurfaceFlingerAlive());

        Assume.assumeNotNull(
                "SurfaceView's SurfaceControl should not be null",
                mSurfaceView.getSurfaceControl());
        Assume.assumeTrue(
                "SurfaceView's SurfaceControl should be valid",
                mSurfaceView.getSurfaceControl().isValid());

        // Create child SurfaceControl
        SurfaceControl sc =
                new SurfaceControl.Builder()
                        .setName("LutsSecurityTest")
                        .setBufferSize(64, 64)
                        .setParent(mSurfaceView.getSurfaceControl())
                        .build();

        Assume.assumeNotNull("Child SurfaceControl should not be null", sc);
        Assume.assumeTrue("Child SurfaceControl should be valid", sc.isValid());

        HardwareBuffer buffer =
                HardwareBuffer.create(
                        64,
                        64,
                        HardwareBuffer.RGBA_8888,
                        1,
                        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
                                | HardwareBuffer.USAGE_COMPOSER_OVERLAY);
        Assume.assumeNotNull("HardwareBuffer should not be null", buffer);

        Field mNativeObjectField = SurfaceControl.class.getDeclaredField("mNativeObject");
        mNativeObjectField.setAccessible(true);
        long nativeSc = mNativeObjectField.getLong(sc);

        Field mNativeObjectTxnField =
                SurfaceControl.Transaction.class.getDeclaredField("mNativeObject");
        mNativeObjectTxnField.setAccessible(true);

        Method nativeSetLuts =
                SurfaceControl.class.getDeclaredMethod(
                        "nativeSetLuts",
                        long.class,
                        long.class,
                        float[].class,
                        int[].class,
                        int[].class,
                        int[].class,
                        int[].class);
        nativeSetLuts.setAccessible(true);

        // MODE_WRITE payload: int32 overflow for length*4
        float[] buffers = new float[48];
        int[] offsets = new int[] {0, 0x40000001, 32};
        int[] dimensions = new int[] {2, 2, 1};
        int[] sizes = new int[] {7, 7, 16};
        int[] samplingKeys = new int[] {0, 0, 0};

        try {
            for (int i = 0; i < 60; i++) {
                SurfaceControl.Transaction t = new SurfaceControl.Transaction();
                t.setBuffer(sc, buffer);
                t.setVisibility(sc, true);
                t.setShadowRadius(sc, 10.0f); // Force client composition
                long nativeTxn = mNativeObjectTxnField.getLong(t);
                nativeSetLuts.invoke(
                        null,
                        nativeTxn,
                        nativeSc,
                        buffers,
                        offsets,
                        dimensions,
                        sizes,
                        samplingKeys);
                t.apply();
                SurfaceControl.Transaction pingT = new SurfaceControl.Transaction();
                pingT.setVisibility(sc, true);
                CountDownLatch latch = new CountDownLatch(1);
                pingT.addTransactionCommittedListener(Runnable::run, latch::countDown);
                pingT.apply();
                if (!latch.await(5, TimeUnit.SECONDS)) {
                    if (!isSurfaceFlingerAlive()) {
                        Assert.fail("SurfaceFlinger crashed (ping transaction timed out)");
                    } else {
                        Assume.assumeTrue("Ping transaction timed out", false);
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("DisplayLutsTest: Exception in test_cve_505573349_write:");
            e.printStackTrace();
            throw e; // Re-throw to fail the test if setup failed
        }

        Thread.sleep(500);

        Assert.assertTrue(
                "SurfaceFlinger must survive malicious transaction", isSurfaceFlingerAlive());
    }

    /** b/505573349: Heap OOB read / negative offset in LutShader */
    @Test
    @AsbSecurityTest(cveBugId = 505573349)
    public void test_cve_505573349_read() throws Exception {
        Assume.assumeTrue("SurfaceFlinger should be alive before test", isSurfaceFlingerAlive());
        Assume.assumeNotNull(
                "SurfaceView's SurfaceControl should not be null",
                mSurfaceView.getSurfaceControl());
        Assume.assumeTrue(
                "SurfaceView's SurfaceControl should be valid",
                mSurfaceView.getSurfaceControl().isValid());

        // Create child SurfaceControl
        SurfaceControl sc =
                new SurfaceControl.Builder()
                        .setName("LutsSecurityTest")
                        .setBufferSize(64, 64)
                        .setParent(mSurfaceView.getSurfaceControl())
                        .build();

        Assume.assumeNotNull("Child SurfaceControl should not be null", sc);
        Assume.assumeTrue("Child SurfaceControl should be valid", sc.isValid());

        HardwareBuffer buffer =
                HardwareBuffer.create(
                        64,
                        64,
                        HardwareBuffer.RGBA_8888,
                        1,
                        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
                                | HardwareBuffer.USAGE_COMPOSER_OVERLAY);
        Assume.assumeNotNull("HardwareBuffer should not be null", buffer);

        Field mNativeObjectField = SurfaceControl.class.getDeclaredField("mNativeObject");
        mNativeObjectField.setAccessible(true);
        long nativeSc = mNativeObjectField.getLong(sc);

        Field mNativeObjectTxnField =
                SurfaceControl.Transaction.class.getDeclaredField("mNativeObject");
        mNativeObjectTxnField.setAccessible(true);

        Method nativeSetLuts =
                SurfaceControl.class.getDeclaredMethod(
                        "nativeSetLuts",
                        long.class,
                        long.class,
                        float[].class,
                        int[].class,
                        int[].class,
                        int[].class,
                        int[].class);
        nativeSetLuts.setAccessible(true);

        // MODE_READ payload: negative offset
        float[] buffers = new float[64];
        int[] offsets = new int[] {-512, 16, 48};
        int[] dimensions = new int[] {1, 2, 1};
        int[] sizes = new int[] {528, 1, 16};
        int[] samplingKeys = new int[] {0, 0, 0};

        try {
            for (int i = 0; i < 60; i++) {
                SurfaceControl.Transaction t = new SurfaceControl.Transaction();
                t.setBuffer(sc, buffer);
                t.setVisibility(sc, true);
                t.setShadowRadius(sc, 10.0f); // Force client composition
                long nativeTxn = mNativeObjectTxnField.getLong(t);
                nativeSetLuts.invoke(
                        null,
                        nativeTxn,
                        nativeSc,
                        buffers,
                        offsets,
                        dimensions,
                        sizes,
                        samplingKeys);
                t.apply();
                SurfaceControl.Transaction pingT = new SurfaceControl.Transaction();
                pingT.setVisibility(sc, true);
                CountDownLatch latch = new CountDownLatch(1);
                pingT.addTransactionCommittedListener(Runnable::run, latch::countDown);
                pingT.apply();
                if (!latch.await(5, TimeUnit.SECONDS)) {
                    if (!isSurfaceFlingerAlive()) {
                        Assert.fail("SurfaceFlinger crashed (ping transaction timed out)");
                    } else {
                        Assume.assumeTrue("Ping transaction timed out", false);
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("DisplayLutsTest: Exception in test_cve_505573349_read:");
            e.printStackTrace();
            throw e; // Re-throw to fail the test if setup failed
        }

        Thread.sleep(500); // Increased sleep to ensure composition happens

        Assert.assertTrue(
                "SurfaceFlinger must survive malicious transaction", isSurfaceFlingerAlive());
    }
}
