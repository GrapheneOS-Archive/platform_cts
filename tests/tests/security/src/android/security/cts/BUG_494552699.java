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

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeNotNull;

import android.content.Context;
import android.graphics.Rect;
import android.os.IBinder;
import android.os.ServiceManager;
import android.os.SystemClock;
import android.platform.test.annotations.AsbSecurityTest;
import android.view.IWindowManager;
import android.view.WindowInsets;
import android.view.WindowManager;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class BUG_494552699 extends StsExtraBusinessLogicTestCase {

    private static final int BINDER_DISPATCH_WAITING_TIMEOUT_MILLIS = 1000;
    private static final int POLLING_INTERVAL_MILLIS = 100;
    private static final int START_BOUND_DIFF = 10;
    private static final int END_BOUND_DIFF = 20;
    private static final Rect FALLBACK_TAMPERED_BOUNDS = new Rect(420, 24, 620, 124);

    @Test
    @AsbSecurityTest(cveBugId = 494552699)
    public void testUpdateStaticPrivacyIndicatorBoundsWithoutPermission() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        int displayId = context.getDisplayId();

        WindowManager wm = context.getSystemService(WindowManager.class);
        assumeNotNull(wm);

        WindowInsets initialInsets = wm.getCurrentWindowMetrics().getWindowInsets();
        Rect initialBounds = initialInsets.getPrivacyIndicatorBounds();

        // Construct tampered bounds guaranteed to differ from initial bounds
        Rect tamperedBounds =
                (initialBounds == null)
                        ? FALLBACK_TAMPERED_BOUNDS
                        : new Rect(
                                initialBounds.left + START_BOUND_DIFF,
                                initialBounds.top + START_BOUND_DIFF,
                                initialBounds.right + END_BOUND_DIFF,
                                initialBounds.bottom + END_BOUND_DIFF);
        Rect[] tamperedBoundsArray =
                new Rect[] {tamperedBounds, tamperedBounds, tamperedBounds, tamperedBounds};

        IBinder binder = ServiceManager.getService(Context.WINDOW_SERVICE);
        assumeNotNull(binder);
        IWindowManager iwm = IWindowManager.Stub.asInterface(binder);
        assumeNotNull(iwm);

        iwm.updateStaticPrivacyIndicatorBounds(displayId, tamperedBoundsArray);

        // Poll to ensure any async system_server dispatch would have settled
        long startTime = SystemClock.uptimeMillis();

        while (SystemClock.uptimeMillis() - startTime < BINDER_DISPATCH_WAITING_TIMEOUT_MILLIS) {
            WindowInsets currentInsets = wm.getCurrentWindowMetrics().getWindowInsets();
            Rect currentBounds = currentInsets.getPrivacyIndicatorBounds();

            assertWithMessage("Privacy indicator bounds must not be modified")
                    .that(currentBounds)
                    .isNotEqualTo(tamperedBounds);

            SystemClock.sleep(POLLING_INTERVAL_MILLIS);
        }
    }
}
