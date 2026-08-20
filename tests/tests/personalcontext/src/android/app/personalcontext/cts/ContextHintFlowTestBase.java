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

package android.app.personalcontext.cts;

import android.app.personalcontext.PersonalContextManager;
import android.app.personalcontext.hint.ContextHint;
import android.app.personalcontext.hint.ContextHintWrapper;
import android.content.ComponentName;
import android.content.Context;
import android.os.RemoteException;
import android.personalcontext.cts.testapp.UnderstanderTestServiceClient;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.personalcontext.Flags;
import android.service.personalcontext.cts.EnableUnderstanderRule;
import android.service.personalcontext.cts.Util;

import androidx.annotation.NonNull;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.RequiredServiceRule;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Base class for testing ContextHint delivery flows to TestUnderstanderService. */
@RequiresFlagsEnabled({
    Flags.FLAG_ALLOW_UNDERSTANDER_REGISTRATION,
    Flags.FLAG_SURFACE_BASED_WORKFLOWS,
    Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE,
})
@RunWith(BedsteadJUnit4.class)
public abstract class ContextHintFlowTestBase {
    protected static final long DEFAULT_TIMEOUT_SECONDS = 15;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public final RequiredServiceRule mRequiredPersonalContextServiceRule =
            new RequiredServiceRule(Util.PERSONAL_CONTEXT_SERVICE_NAME);

    protected static final String TEST_APP_PACKAGE_NAME = "android.personalcontext.cts.testapp";
    protected static final ComponentName UNDERSTANDER_COMPONENT =
            new ComponentName(
                    TEST_APP_PACKAGE_NAME,
                    "android.personalcontext.cts.testapp.components.TestUnderstanderService");

    @Rule public final EnableUnderstanderRule mEnableUnderstanderRule;

    private final int mUnderstanderType;

    protected Context mContext;
    protected UnderstanderTestServiceClient mTestServiceClient;

    protected ContextHintFlowTestBase() {
        this(PersonalContextManager.UNDERSTANDER_TYPE_AGENT);
    }

    protected ContextHintFlowTestBase(int understanderType) {
        mUnderstanderType = understanderType;
        mEnableUnderstanderRule =
                new EnableUnderstanderRule(UNDERSTANDER_COMPONENT, understanderType);
    }

    /** Returns the understander type (e.g. UNDERSTANDER_TYPE_AGENT) configured for this test. */
    protected int getUnderstanderType() {
        return mUnderstanderType;
    }

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mTestServiceClient = UnderstanderTestServiceClient.connect(mContext);
    }

    @After
    public void tearDown() throws Exception {
        if (mTestServiceClient != null) {
            mTestServiceClient.close();
        }
    }

    /** Functional interface for trigger actions that may throw exceptions. */
    @FunctionalInterface
    public interface ThrowingRunnable {
        /** Executes the action. */
        void run() throws Exception;
    }

    /**
     * Executes the given trigger action and waits for a hint of the specified type.
     *
     * @param hintClass The class of the ContextHint to listen for.
     * @param triggerAction The action that triggers the hint delivery.
     * @return The received hint.
     */
    protected <T extends ContextHint> T waitForHint(
            @NonNull Class<T> hintClass, @NonNull ThrowingRunnable triggerAction) throws Exception {
        return waitForHint(hintClass, DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS, triggerAction);
    }

    /**
     * Executes the given trigger action and waits for a hint of the specified type with timeout.
     *
     * @param hintClass The class of the ContextHint to listen for.
     * @param timeout The maximum time to wait.
     * @param unit The time unit of the timeout argument.
     * @param triggerAction The action that triggers the hint delivery.
     * @return The received hint.
     */
    protected <T extends ContextHint> T waitForHint(
            @NonNull Class<T> hintClass,
            long timeout,
            @NonNull TimeUnit unit,
            @NonNull ThrowingRunnable triggerAction)
            throws Exception {
        try (HintWaiter<T> waiter = listenForHint(hintClass)) {
            triggerAction.run();
            return waiter.await(timeout, unit);
        }
    }

    /**
     * Registers a listener to capture hints of the specified type.
     *
     * @param hintClass The class of the ContextHint to listen for.
     * @return A {@link HintWaiter} managing the listener registration and completion.
     */
    protected <T extends ContextHint> HintWaiter<T> listenForHint(@NonNull Class<T> hintClass)
            throws RemoteException {
        final CompletableFuture<T> future = new CompletableFuture<>();
        final AutoCloseable listenerRegistration =
                mTestServiceClient.registerEventListener(
                        new UnderstanderTestServiceClient.EventListener() {
                            @Override
                            public void onUnderstand(
                                    List<ContextHintWrapper> hints, int destinations) {
                                for (ContextHintWrapper wrapper : hints) {
                                    final ContextHint hint = wrapper.getContextHint();
                                    if (hintClass.isInstance(hint)) {
                                        future.complete(hintClass.cast(hint));
                                        return;
                                    }
                                }
                            }
                        });
        return new HintWaiter<>(future, listenerRegistration);
    }

    /** Helper class that manages hint listener registration and awaiting completion. */
    public static final class HintWaiter<T extends ContextHint> implements AutoCloseable {
        private final CompletableFuture<T> mFuture;
        private final AutoCloseable mListenerRegistration;

        HintWaiter(CompletableFuture<T> future, AutoCloseable listenerRegistration) {
            mFuture = future;
            mListenerRegistration = listenerRegistration;
        }

        /** Awaits the hint with the default timeout. */
        public T await() throws Exception {
            return await(DEFAULT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }

        /** Awaits the hint with the specified timeout. */
        public T await(long timeout, TimeUnit unit) throws Exception {
            return mFuture.get(timeout, unit);
        }

        @Override
        public void close() throws Exception {
            mListenerRegistration.close();
        }
    }
}
