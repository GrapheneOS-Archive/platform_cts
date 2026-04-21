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

package android.media.tv.interactive.cts;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertNotNull;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.tv.flags.Flags;
import android.media.tv.interactive.TvInteractiveAppManager;
import android.media.tv.interactive.TvInteractiveAppServiceInfo;
import android.media.tv.interactive.TvInteractiveAppView;
import android.media.tv.interactive.WebServiceClientInfo;
import android.os.ConditionVariable;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.tv.cts.R;
import android.view.InputEvent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.RequiredFeatureRule;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.Executor;

/**
 * Test {@link android.media.tv.interactive.TvInteractiveAppView}.
 */
@RunWith(AndroidJUnit4.class)
public class TvInteractiveAppViewTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final long TIME_OUT_MS = 20000L;

    private Instrumentation mInstrumentation;
    private ActivityScenario<TvInteractiveAppViewStubActivity> mActivityScenario;
    private TvInteractiveAppViewStubActivity mActivity;
    private TvInteractiveAppView mTvInteractiveAppView;
    private TvInteractiveAppManager mManager;
    private TvInteractiveAppServiceInfo mStubInfo;
    private TvInteractiveAppView.OnUnhandledInputEventListener mOnUnhandledInputEventListener;

    @Rule
    public RequiredFeatureRule featureRule = new RequiredFeatureRule(
            PackageManager.FEATURE_LIVE_TV);

    private final MockCallback mCallback = new MockCallback();

    public static class MockCallback extends TvInteractiveAppView.TvInteractiveAppCallback {
        private String mInteractiveAppServiceId;
        private int mState = -1;
        private int mErr = -1;
        private List<WebServiceClientInfo> mWebClientList;

        @Override
        public void onStateChanged(String interactiveAppServiceId, int state, int err) {
            super.onStateChanged(interactiveAppServiceId, state, err);
            mInteractiveAppServiceId = interactiveAppServiceId;
            mState = state;
            mErr = err;
        }

        @Override
        public void onSendWebServiceClientList(
                String interactiveAppServiceId, List<WebServiceClientInfo> list) {
            super.onSendWebServiceClientList(interactiveAppServiceId, list);
            mInteractiveAppServiceId = interactiveAppServiceId;
            mWebClientList = list;
        }
    }

    private TvInteractiveAppView findTvInteractiveAppViewById(int id) {
        return (TvInteractiveAppView) mActivity.findViewById(id);
    }

    private void runTestOnUiThread(final Runnable r) throws Throwable {
        final Throwable[] exceptions = new Throwable[1];
        mInstrumentation.runOnMainSync(new Runnable() {
            public void run() {
                try {
                    r.run();
                } catch (Throwable throwable) {
                    exceptions[0] = throwable;
                }
            }
        });
        if (exceptions[0] != null) {
            throw exceptions[0];
        }
    }

    private Executor getExecutor() {
        return Runnable::run;
    }

    @Before
    public void setUp() throws Throwable {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.setClass(
                mInstrumentation.getTargetContext(), TvInteractiveAppViewStubActivity.class);

        // DO NOT use ActivityScenario.launch(Class), which can cause ActivityNotFoundException
        // related to BootstrapActivity.
        mActivityScenario = ActivityScenario.launch(intent);
        ConditionVariable activityReferenceObtained = new ConditionVariable();
        mActivityScenario.onActivity(activity -> {
            mActivity = activity;
            activityReferenceObtained.open();
        });
        activityReferenceObtained.block(TIME_OUT_MS);

        assertNotNull("Failed to acquire activity reference.", mActivity);
        mTvInteractiveAppView = findTvInteractiveAppViewById(R.id.tviappview);
        assertNotNull("Failed to find TvInteractiveAppView.", mTvInteractiveAppView);

        mManager = (TvInteractiveAppManager) mActivity.getSystemService(
                Context.TV_INTERACTIVE_APP_SERVICE);
        assertNotNull("Failed to get TvInteractiveAppManager.", mManager);

        for (TvInteractiveAppServiceInfo info : mManager.getTvInteractiveAppServiceList()) {
            if (info.getServiceInfo().name.equals(StubTvInteractiveAppService.class.getName())) {
                mStubInfo = info;
            }
        }
        assertNotNull(mStubInfo);
        mTvInteractiveAppView.setCallback(getExecutor(), mCallback);
    }

    @After
    public void tearDown() throws Throwable {
        runTestOnUiThread(new Runnable() {
            public void run() {
                mTvInteractiveAppView.clearCallback();
                mTvInteractiveAppView.clearOnUnhandledInputEventListener();
                mTvInteractiveAppView.reset();
            }
        });
        mInstrumentation.waitForIdleSync();
        mActivity = null;
        if (mActivityScenario != null) {
            mActivityScenario.close();
        }
    }

    @Test
    public void testConstructor() throws Throwable {
        runTestOnUiThread(new Runnable() {
            public void run() {
                new TvInteractiveAppView(mActivity);
                new TvInteractiveAppView(mActivity, null);
                new TvInteractiveAppView(mActivity, null, 0);
            }
        });
    }

    @Test
    public void testStartInteractiveApp() throws Throwable {
        mTvInteractiveAppView.prepareInteractiveApp(mStubInfo.getId(), 1);
        mInstrumentation.waitForIdleSync();
        new PollingCheck(TIME_OUT_MS) {
            @Override
            protected boolean check() {
                return mTvInteractiveAppView.getInteractiveAppSession() != null;
            }
        }.run();
        mTvInteractiveAppView.startInteractiveApp();
        new PollingCheck(TIME_OUT_MS) {
            @Override
            protected boolean check() {
                return mCallback.mInteractiveAppServiceId == mStubInfo.getId()
                        && mCallback.mState == TvInteractiveAppManager.INTERACTIVE_APP_STATE_RUNNING
                        && mCallback.mErr == TvInteractiveAppManager.ERROR_NONE;
            }
        }.run();
    }

    @Test
    public void testStartInteractiveAppWithHandle() throws Throwable {
        mTvInteractiveAppView.prepareInteractiveApp(mStubInfo.getId(), 1);
        mInstrumentation.waitForIdleSync();
        new PollingCheck(TIME_OUT_MS) {
            @Override
            protected boolean check() {
                return mTvInteractiveAppView.getInteractiveAppSession() != null;
            }
        }.run();
        mTvInteractiveAppView.startInteractiveApp(0);
        new PollingCheck(TIME_OUT_MS) {
            @Override
            protected boolean check() {
                return mCallback.mInteractiveAppServiceId == mStubInfo.getId()
                        && mCallback.mState
                        == TvInteractiveAppManager.INTERACTIVE_APP_STATE_RUNNING
                        && mCallback.mErr == TvInteractiveAppManager.ERROR_NONE;
            }
        }.run();
    }

    @Test
    public void testStopInteractiveAppWithHandle() throws Throwable {
        mTvInteractiveAppView.prepareInteractiveApp(mStubInfo.getId(), 1);
        mInstrumentation.waitForIdleSync();
        new PollingCheck(TIME_OUT_MS) {
            @Override
            protected boolean check() {
                return mTvInteractiveAppView.getInteractiveAppSession() != null;
            }
        }.run();
        mTvInteractiveAppView.startInteractiveApp(0);
        new PollingCheck(TIME_OUT_MS) {
            @Override
            protected boolean check() {
                return mCallback.mInteractiveAppServiceId == mStubInfo.getId()
                        && mCallback.mState == TvInteractiveAppManager.INTERACTIVE_APP_STATE_RUNNING
                        && mCallback.mErr == TvInteractiveAppManager.ERROR_NONE;
            }
        }.run();
        mTvInteractiveAppView.stopInteractiveApp(0);
        mInstrumentation.waitForIdleSync();
    }

    @Test
    public void testGetOnUnhandledInputEventListener() {
        mOnUnhandledInputEventListener = new TvInteractiveAppView.OnUnhandledInputEventListener() {
            @Override
            public boolean onUnhandledInputEvent(InputEvent event) {
                return true;
            }
        };
        mTvInteractiveAppView.setOnUnhandledInputEventListener(getExecutor(),
                mOnUnhandledInputEventListener);
        new PollingCheck(TIME_OUT_MS) {
            @Override
            protected boolean check() {
                return mTvInteractiveAppView.getOnUnhandledInputEventListener()
                        == mOnUnhandledInputEventListener;
            }
        }.run();
    }

    @RequiresFlagsEnabled(Flags.FLAG_TIAF_V_APIS)
    @Test
    public void testSetZOrderMediaOverlay() throws Throwable {
        // Verifying the z-order from app is not possible. Here we just check if calling APIs does
        // not lead to any break.
        mInstrumentation.runOnMainSync(
                () -> {
                    mTvInteractiveAppView.setZOrderMediaOverlay(true);
                });
        mInstrumentation.waitForIdleSync();
        mInstrumentation.runOnMainSync(
                () -> {
                    mTvInteractiveAppView.setZOrderMediaOverlay(false);
                });
        mInstrumentation.waitForIdleSync();
    }

    @RequiresFlagsEnabled(Flags.FLAG_TIAF_V_APIS)
    @Test
    public void testSetZOrderOnTop() throws Throwable {
        // Verifying the z-order from app is not possible. Here we just check if calling APIs does
        // not lead to any break.
        mInstrumentation.runOnMainSync(
                () -> {
                    mTvInteractiveAppView.setZOrderOnTop(true);
                });
        mInstrumentation.waitForIdleSync();
        mInstrumentation.runOnMainSync(
                () -> {
                    mTvInteractiveAppView.setZOrderOnTop(false);
                });
        mInstrumentation.waitForIdleSync();
    }

    @Test
    public void testRequestWebserviceClient() {
        // reset values
        mCallback.mWebClientList = null;
        mTvInteractiveAppView.prepareInteractiveApp(mStubInfo.getId(), 1);
        mInstrumentation.waitForIdleSync();
        new PollingCheck(TIME_OUT_MS) {
            @Override
            protected boolean check() {
                return mTvInteractiveAppView.getInteractiveAppSession() != null;
            }
        }.run();

        mTvInteractiveAppView.requestWebServiceClients();

        new PollingCheck(TIME_OUT_MS) {
            @Override
            protected boolean check() {
                return mCallback.mInteractiveAppServiceId == mStubInfo.getId();
            }
        }.run();

        assertThat(mCallback.mWebClientList).hasSize(1);
        WebServiceClientInfo mClient = mCallback.mWebClientList.getFirst();
        assertNotNull(mClient);
        new PollingCheck(TIME_OUT_MS) {
            @Override
            protected boolean check() {
                return mClient.getUuid().equals("default_uuid_0")
                        && mClient.getName().equals("default_client")
                        && mClient.getHandle() == 0
                        && mClient.getClientState() == 0;
            }
        }.run();
        mInstrumentation.waitForIdleSync();
    }
}
