/*
 * Copyright 2026 The Android Open Source Project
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

package android.contentcaptureservice.cts.processing;

import static com.google.common.truth.Truth.assertThat;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.contentcaptureservice.cts.refinerapp.ITestRefinerCallback;
import android.contentcaptureservice.cts.refinerapp.ITestRefinerHelper;
import android.os.Bundle;
import android.os.IBinder;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.personalcontext.hint.ContentCaptureConversationEvent;
import android.service.personalcontext.hint.ContentCaptureConversationHint;
import android.service.personalcontext.hint.ContextHint;
import android.service.personalcontext.hint.ConversationData;
import android.util.Log;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** CTS test for Content Capture processing and ACE integration. */
@RequiresFlagsEnabled({
    android.service.personalcontext.Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE,
    android.view.contentcapture.flags.Flags.FLAG_ENABLE_CONTENT_CAPTURE_PROCESSING
})
@RunWith(AndroidJUnit4.class)
public class AceContentCaptureTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TAG = "AceContentCaptureTest";

    private ITestRefinerHelper mHelper;
    private final CountDownLatch mLatch = new CountDownLatch(1);

    private final List<Bundle> mReceivedBundles = Collections.synchronizedList(new ArrayList<>());
    private final CountDownLatch mCallbackLatch = new CountDownLatch(2);

    private final ITestRefinerCallback mCallback =
            new ITestRefinerCallback.Stub() {
                @Override
                public void onHintReceived(Bundle hintBundle) {
                    Log.d(TAG, "onHintReceived");
                    mReceivedBundles.add(hintBundle);
                    mCallbackLatch.countDown();
                }
            };

    private final ServiceConnection mConnection =
            new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder service) {
                    mHelper = ITestRefinerHelper.Stub.asInterface(service);
                    mLatch.countDown();
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    mHelper = null;
                }
            };

    @Before
    public void setUp() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

        // Force-enable Content Capture and self-allowlist to ensure sessions are created
        SystemUtil.runWithShellPermissionIdentity(() -> {
            android.provider.Settings.Secure.putInt(
                    context.getContentResolver(),
                    android.provider.Settings.Secure.CONTENT_CAPTURE_ENABLED,
                    1);
        });
        context.getApplicationContext().setContentCaptureOptions(
                android.content.ContentCaptureOptions.forWhitelistingItself());

        // Bind to helper service first to be able to clear hints
        Intent intent = new Intent();
        intent.setComponent(
                new ComponentName(
                        "android.contentcaptureservice.cts.refinerapp",
                        "android.contentcaptureservice.cts.refinerapp.TestRefinerHelperService"));
        context.bindService(intent, mConnection, Context.BIND_AUTO_CREATE);
        assertThat(mLatch.await(5, TimeUnit.SECONDS)).isTrue();

        // Register callback
        mHelper.registerCallback(mCallback);

        // Non-flakily await configuration fetch completion over IPC before launching target test sessions
        boolean fetched = CtsConfigurationProviderService.sRulesFetchedLatch.await(15, TimeUnit.SECONDS);
        Log.d(TAG, "Configuration rules successfully fetched over IPC: " + fetched);
        assertThat(fetched).isTrue();
    }

    @After
    public void tearDown() throws Exception {
        if (mHelper != null) {
            mHelper.unregisterCallback(mCallback);
        }
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getApplicationContext().setContentCaptureOptions(null);
        context.unbindService(mConnection);
    }

    @Test
    public void testContentCaptureEventProcessedByRealService() throws Exception {
        // Start the activity using ActivityScenario
        try (ActivityScenario<ConversationActivity> scenario =
                ActivityScenario.launch(ConversationActivity.class)) {
            // Force Content Capture to flush events immediately
            scenario.onActivity(
                    activity -> {
                        activity.getDecorView().getContentCaptureSession().flush();
                    });

            // Wait for both callbacks to be triggered (up to 15 seconds)
            boolean received = mCallbackLatch.await(15, TimeUnit.SECONDS);
            assertThat(received).isTrue();

            assertThat(mReceivedBundles).hasSize(2);

            boolean verified = false;
            for (Bundle bundle : mReceivedBundles) {
                ContextHint hint = ContextHint.createHintFromBundle(bundle);
                if (hint instanceof ContentCaptureConversationHint) {
                    ContentCaptureConversationHint conversationHint =
                            (ContentCaptureConversationHint) hint;
                    ContentCaptureConversationEvent event = conversationHint.getConversationEvent();
                    Log.d(
                            TAG,
                            "testContentCaptureEventProcessedByRealService: found"
                                    + " ContentCaptureConversationHint with event type="
                                    + event.getClass().getName());

                    if (event instanceof ContentCaptureConversationEvent.ConversationUpdateEvent) {
                        ContentCaptureConversationEvent.ConversationUpdateEvent updateEvent =
                                (ContentCaptureConversationEvent.ConversationUpdateEvent) event;
                        ConversationData data = updateEvent.getConversationData();

                        String expectedPackageName =
                                InstrumentationRegistry.getInstrumentation()
                                        .getTargetContext()
                                        .getPackageName();
                        String actualPkg = data.getComponentName().getPackageName();
                        int actualMsgSize = data.getChatMessages().size();
                        String actualMsgContent =
                                actualMsgSize > 0
                                        ? data.getChatMessages().get(0).getText().toString()
                                        : "N/A";

                        boolean pkgMatches = expectedPackageName.equals(actualPkg);
                        boolean msgSizeMatches = actualMsgSize == 1;
                        boolean msgTextMatches = "Test Message".equals(actualMsgContent);

                        Log.d(
                                TAG,
                                "testContentCaptureEventProcessedByRealService: checking hint: "
                                        + "pkg="
                                        + actualPkg
                                        + " (matches="
                                        + pkgMatches
                                        + "), "
                                        + "msgSize="
                                        + actualMsgSize
                                        + " (matches="
                                        + msgSizeMatches
                                        + "), "
                                        + "msgContent='"
                                        + actualMsgContent
                                        + "' (matches="
                                        + msgTextMatches
                                        + ")");

                        if (pkgMatches && msgSizeMatches && msgTextMatches) {
                            Log.d(
                                    TAG,
                                    "testContentCaptureEventProcessedByRealService: found matching"
                                            + " hint!");
                            verified = true;
                            break;
                        }
                    }
                }
            }
            assertThat(verified).isTrue();
        }
    }
}
