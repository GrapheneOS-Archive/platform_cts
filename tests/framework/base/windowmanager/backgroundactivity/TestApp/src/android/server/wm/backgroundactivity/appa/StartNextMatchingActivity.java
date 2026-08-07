/*
 * Copyright (C) 2023 The Android Open Source Project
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

package android.server.wm.backgroundactivity.appa;

import static android.server.wm.backgroundactivity.common.Components.EVENT_NOTIFIER_EXTRA;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.os.StrictMode;
import android.server.wm.backgroundactivity.common.Components;
import android.server.wm.backgroundactivity.common.TestService;

import androidx.annotation.Nullable;

/**
 * Activity used to test {@link Activity#startNextMatchingActivity(Intent)}.
 *
 * <p>After launching, this activity registers a callback with {@link TestService} to invoke {@code
 * startNextMatchingActivity} on demand.
 */
public class StartNextMatchingActivity extends Activity {

    private static final String KEY_EVENT_SENT = "key_event_sent";
    /**
     * Fallback timeout (5000ms) ensuring event dispatch if onTopResumedActivityChanged(true)
     * is delayed or not supported on legacy target environments. On modern platform builds,
     * onTopResumedActivityChanged(true) fires before this timer and cancels it. A 5-second duration
     * prevents premature firing under extreme cloud CI CPU scheduling load.
     */
    private static final long FALLBACK_TIMEOUT_MS = 5000;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mFallbackRunnable = this::sendEventIfFirstTime;

    // Idempotency flag ensuring the event signal is dispatched only once upon initial focus.
    private boolean mEventSent = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            mEventSent = savedInstanceState.getBoolean(KEY_EVENT_SENT, false);
        }
        StrictMode.enableDefaults();

        TestService.setStartNextMatchingRunnable(
                () ->
                        runOnUiThread(
                                () -> {
                                    startNextMatchingActivity(getIntent());
                                    TestService.setStartNextMatchingRunnable(null);
                                }));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Schedule fallback in case onTopResumedActivityChanged(true) is delayed or skipped
        mHandler.postDelayed(mFallbackRunnable, FALLBACK_TIMEOUT_MS);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mHandler.removeCallbacks(mFallbackRunnable);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_EVENT_SENT, mEventSent);
    }

    /**
     * Overridden to wait for top-resumed focus status before signaling readiness to the test.
     *
     * <p>Note: We intentionally use {@link #onTopResumedActivityChanged(boolean)} instead of {@link
     * #onResume()}. On multi-display Automotive targets and emulators under CPU load, {@code
     * onResume()} is dispatched before System Server (WMS) finalizes top-resumed focus
     * registration. Waiting for {@code onTopResumedActivityChanged(true)} guarantees that
     * ActivityTaskManagerService recognizes App A as top-resumed, ensuring valid BAL (Background
     * Activity Launch) privileges before the test runner proceeds.
     */
    @Override
    public void onTopResumedActivityChanged(boolean isTopResumedActivity) {
        super.onTopResumedActivityChanged(isTopResumedActivity);
        if (isTopResumedActivity) {
            mHandler.removeCallbacks(mFallbackRunnable);
            sendEventIfFirstTime();
        }
    }

    private void sendEventIfFirstTime() {
        if (!mEventSent) {
            mEventSent = true;
            Intent intent = getIntent();
            if (intent != null) {
                ResultReceiver receiver =
                        intent.getParcelableExtra(EVENT_NOTIFIER_EXTRA, ResultReceiver.class);
                if (receiver != null) {
                    receiver.send(Components.Event.APP_A_TOP_RESUMED_ACTIVITY, null);
                }
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mHandler.removeCallbacks(mFallbackRunnable);
        TestService.setStartNextMatchingRunnable(null);
    }
}

