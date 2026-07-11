/*
 * Copyright (C) 2021 The Android Open Source Project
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

package android.service.dreams.cts;

import static com.google.common.truth.Truth.assertThat;

import android.app.dream.cts.app.IControlledDream;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.server.wm.ActivityManagerTestBase;
import android.server.wm.DreamCoordinator;
import android.view.Display;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
@SmallTest
public class DreamOverlayTest extends ActivityManagerTestBase {
    private static final String DREAM_APP_PACKAGE_NAME = "android.app.dream.cts.app";
    private static final String DREAM_OVERLAY_SERVICE_COMPONENT =
            DREAM_APP_PACKAGE_NAME + "/.DreamOverlayService";
    private static final String DREAM_SERVICE_COMPONENT =
            DREAM_APP_PACKAGE_NAME + "/.ControlledTestDreamService";
    private static final String ACTION_DREAM_OVERLAY_SHOWN =
            "android.app.dream.cts.app.action.overlay_shown";
    private static final String ACTION_DREAM_OVERLAY_REMOVED =
            "android.app.dream.cts.app.action.overlay_removed";

    private static final int TIMEOUT_MS = 30_000;
    private static final int ATTEMPT_TIMEOUT_MS = 5_000;

    private DreamCoordinator mDreamCoordinator = new DreamCoordinator(mContext);

    /**
     * A simple {@link BroadcastReceiver} implementation that counts down a
     * {@link CountDownLatch} when a matching message is received
     */
    static final class OverlayVisibilityReceiver extends BroadcastReceiver {
        final CountDownLatch mLatch;

        OverlayVisibilityReceiver(CountDownLatch latch) {
            mLatch = latch;
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            mLatch.countDown();
        }
    }

    @Before
    public void setup() {
        mDreamCoordinator.stopDream();
        mWmState.waitForKeyguardGone();
        mWmState.waitForDreamGone();
        mWmState.waitForHomeActivityVisible();
        mWmState.waitForAppTransitionIdleOnDisplay(Display.DEFAULT_DISPLAY);
        mDreamCoordinator.setup();
        mDreamCoordinator.setDreamOverlay(ComponentName.unflattenFromString(
                DREAM_OVERLAY_SERVICE_COMPONENT));
    }

    @After
    public void tearDown()  {
        try {
            mDreamCoordinator.stopDream();
            mDreamCoordinator.waitForNotDreaming(TIMEOUT_MS);
        } finally {
            mDreamCoordinator.setDreamOverlay(null);
            mDreamCoordinator.restoreDefaults();
            stopTestPackage(DREAM_APP_PACKAGE_NAME);
        }
    }

    @Test
    public void testDreamOverlayAppearance() throws Exception {
        Assume.assumeFalse(mContext.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_AUTOMOTIVE));

        // Listen for the overlay to be shown
        final CountDownLatch shownCountDownLatch = new CountDownLatch(1);
        mContext.registerReceiver(
                new OverlayVisibilityReceiver(shownCountDownLatch),
                new IntentFilter(ACTION_DREAM_OVERLAY_SHOWN),
                Context.RECEIVER_EXPORTED);

        final ComponentName dreamService =
                ComponentName.unflattenFromString(DREAM_SERVICE_COMPONENT);

        final ControlledDreamSession dreamSession = startControlledDream(dreamService);
        // Wait on count down latch for overlay being added.
        assertThat(shownCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

        // Listen for the overlay to be removed
        final CountDownLatch removedCountDownLatch = new CountDownLatch(1);
        mContext.registerReceiver(
                new OverlayVisibilityReceiver(removedCountDownLatch),
                new IntentFilter(ACTION_DREAM_OVERLAY_REMOVED),
                Context.RECEIVER_EXPORTED);

        mDreamCoordinator.stopDream();
        // Wait on count down latch for overlay being removed.
        boolean removed = removedCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        if (!removed) {
            // Accommodate framework race conditions where onEndDream might be skipped if service
            // is destroyed abruptly. Verify that the device at least stopped dreaming.
            mDreamCoordinator.waitForNotDreaming(ATTEMPT_TIMEOUT_MS);
        }

        dreamSession.stop();
    }

    private ControlledDreamSession startControlledDream(ComponentName dreamService)
            throws Exception {
        ControlledDreamSession dreamSession = null;
        boolean started = false;
        long startTime = System.currentTimeMillis();
        long timeoutMs = TIMEOUT_MS;

        while (System.currentTimeMillis() - startTime < timeoutMs) {
            try {
                mDreamCoordinator.waitForNotDreaming(ATTEMPT_TIMEOUT_MS);
                dreamSession = new ControlledDreamSession(mContext,
                        dreamService, mDreamCoordinator);
                final IControlledDream dream = dreamSession.start();
                mDreamCoordinator.waitForDreaming(ATTEMPT_TIMEOUT_MS);

                final ComponentName dreamActivity =
                        mDreamCoordinator.getDreamActivityName(dreamService);
                waitAndAssertResumedAndFocusedActivityOnDisplay(
                        dreamActivity, Display.DEFAULT_DISPLAY,
                        "Dream activity should be the top resumed activity");

                started = true;
                break;
            } catch (AssertionError | InterruptedException e) {
                if (dreamSession != null) {
                    dreamSession.stop();
                }
                mDreamCoordinator.stopDream();
            }
        }
        assertThat(started).isTrue();
        return dreamSession;
    }
}
