/*
 * Copyright (C) 2019 The Android Open Source Project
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

package android.voiceinteraction.cts;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.compatibility.common.util.ShellUtils.runShellCommand;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.provider.Settings;
import android.voiceinteraction.common.Utils;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.SettingsStateChangerRule;

import org.junit.Before;
import org.junit.Rule;
import org.junit.rules.RuleChain;
import org.junit.rules.TestRule;
import org.junit.runner.RunWith;
import org.junit.runners.model.Statement;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/** Base class for all test cases */
@RunWith(AndroidJUnit4.class)
public abstract class AbstractVoiceInteractionTestCase {

    protected final Context mContext = getInstrumentation().getTargetContext();

    public static final AtomicReference<CountDownLatch> sServiceReadyLatch =
            new AtomicReference<>(new CountDownLatch(1));

    private final TestRule mReadyReceiverRule =
            (base, description) ->
                    new Statement() {
                        @Override
                        public void evaluate() throws Throwable {
                            CountDownLatch latch = new CountDownLatch(1);
                            sServiceReadyLatch.set(latch);
                            BroadcastReceiver receiver =
                                    new BroadcastReceiver() {
                                        @Override
                                        public void onReceive(Context context, Intent intent) {
                                            if (Utils.ACTION_READY.equals(intent.getAction())) {
                                                latch.countDown();
                                            }
                                        }
                                    };
                            mContext.registerReceiver(
                                    receiver,
                                    new IntentFilter(Utils.ACTION_READY),
                                    Context.RECEIVER_EXPORTED);
                            try {
                                base.evaluate();
                            } finally {
                                mContext.unregisterReceiver(receiver);
                            }
                        }
                    };

    @Rule
    public final TestRule mServiceRuleChain =
            RuleChain.outerRule(mReadyReceiverRule)
                    .around(
                            new SettingsStateChangerRule(
                                    mContext,
                                    Settings.Secure.VOICE_INTERACTION_SERVICE,
                                    Utils.SERVICE_NAME));

    @Before
    public void prepareDevice() throws Exception {
        // Unlock screen.
        runShellCommand("input keyevent KEYCODE_WAKEUP");

        // Dismiss keyguard, in case it's set as "Swipe to unlock".
        runShellCommand("wm dismiss-keyguard");
    }
}
