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

package android.car.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.car.Car;
import android.car.cts.drivingstate.DistractionOptimizedActivity;
import android.car.drivingstate.CarUxRestrictions;
import android.car.drivingstate.CarUxRestrictionsManager;
import android.car.drivingstate.CarUxRestrictionsManager.OnUxRestrictionsChangedListener;
import android.car.feature.Flags;
import android.content.ContextWrapper;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;

import androidx.test.core.app.ActivityScenario;
import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "Test relies on other server to connect to.")
public final class CarUxRestrictionsManagerTest extends AbstractCarTestCase {

    private static final String TAG = CarUxRestrictionsManagerTest.class.getSimpleName();

    private CarUxRestrictionsManager mManager;

    @Before
    public void setUp() throws Exception {
        mManager = (CarUxRestrictionsManager)
                getCar().getCarManager(Car.CAR_UX_RESTRICTION_SERVICE);
        assertNotNull(mManager);
    }

    @Test
    public void testCarUxRestrictionsBuilder() {
        int maxContentDepth = 1;
        int maxCumulativeContentItems = 2;
        int maxStringLength = 3;
        CarUxRestrictions.Builder builder = new CarUxRestrictions.Builder(
                true, CarUxRestrictions.UX_RESTRICTIONS_FULLY_RESTRICTED, 0L);
        builder.setMaxContentDepth(maxContentDepth);
        builder.setMaxCumulativeContentItems(maxCumulativeContentItems);
        builder.setMaxStringLength(maxStringLength);

        CarUxRestrictions restrictions = builder.build();

        assertTrue(restrictions.toString(),
                restrictions.isRequiresDistractionOptimization());
        assertEquals(restrictions.toString(),
                restrictions.getActiveRestrictions(),
                CarUxRestrictions.UX_RESTRICTIONS_FULLY_RESTRICTED);
        assertEquals(restrictions.toString(),
                restrictions.getMaxContentDepth(), maxContentDepth);
        assertEquals(restrictions.toString(),
                restrictions.getMaxCumulativeContentItems(), maxCumulativeContentItems);
        assertEquals(restrictions.toString(),
                restrictions.getMaxRestrictedStringLength(), maxStringLength);
    }

    @Test
    public void testCarUxRestrictions_CopyConstructor() {
        int maxContentDepth = 1;
        int maxCumulativeContentItems = 2;
        int maxStringLength = 3;
        CarUxRestrictions.Builder builder = new CarUxRestrictions.Builder(
                true, CarUxRestrictions.UX_RESTRICTIONS_FULLY_RESTRICTED, 1L);
        builder.setMaxContentDepth(maxContentDepth);
        builder.setMaxCumulativeContentItems(maxCumulativeContentItems);
        builder.setMaxStringLength(maxStringLength);

        CarUxRestrictions restrictions = builder.build();
        CarUxRestrictions copyOfRestrictions = new CarUxRestrictions(restrictions);

        assertTrue(copyOfRestrictions.toString(),
                copyOfRestrictions.isRequiresDistractionOptimization());
        assertEquals(copyOfRestrictions.toString(),
                copyOfRestrictions.getActiveRestrictions(),
                CarUxRestrictions.UX_RESTRICTIONS_FULLY_RESTRICTED);
        assertEquals(copyOfRestrictions.toString(),
                copyOfRestrictions.getMaxContentDepth(), maxContentDepth);
        assertEquals(copyOfRestrictions.toString(),
                copyOfRestrictions.getMaxCumulativeContentItems(), maxCumulativeContentItems);
        assertEquals(copyOfRestrictions.toString(),
                copyOfRestrictions.getMaxRestrictedStringLength(), maxStringLength);
    }

    @Test
    public void testCarUxRestrictions_isSameRestrictions() {
        CarUxRestrictions.Builder oneBuilder = new CarUxRestrictions.Builder(
                true, CarUxRestrictions.UX_RESTRICTIONS_FULLY_RESTRICTED, 0L);
        CarUxRestrictions.Builder anotherBuilder = new CarUxRestrictions.Builder(
                true, CarUxRestrictions.UX_RESTRICTIONS_FULLY_RESTRICTED, 0L);

        assertTrue(oneBuilder.build().isSameRestrictions(anotherBuilder.build()));
    }

    @Test
    public void testRegisterListener_noCrash() {
        mManager.registerListener(restrictions -> {});
        mManager.unregisterListener();
    }

    /**
     * Tests that registering a UX restrictions change listener using a valid Activity context and
     * an explicit {@link java.util.concurrent.Executor} succeeds.
     */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#registerListenerForUiContext"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void registerListenerForUiContext_withActivityContext_succeeds() {
        try (ActivityScenario<DistractionOptimizedActivity> scenario =
                ActivityScenario.launch(DistractionOptimizedActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        OnUxRestrictionsChangedListener listener = restrictions -> {};

                        mManager.registerListenerForUiContext(
                                activity, activity.getMainExecutor(), listener);
                    });
        }
    }

    /**
     * Tests that registering a UX restrictions change listener using a wrapped Activity context
     * (e.g. {@link ContextWrapper}) successfully unwraps to the underlying Activity and registers.
     */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#registerListenerForUiContext"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void registerListenerForUiContext_withWrappedActivityContext_succeeds() {
        try (ActivityScenario<DistractionOptimizedActivity> scenario =
                ActivityScenario.launch(DistractionOptimizedActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        ContextWrapper wrappedContext = new ContextWrapper(activity);
                        OnUxRestrictionsChangedListener listener = restrictions -> {};

                        mManager.registerListenerForUiContext(
                                wrappedContext, activity.getMainExecutor(), listener);
                        mManager.unregisterListenerForUiContext(listener);
                    });
        }
    }

    /**
     * Tests that an active UX restrictions change listener can be unregistered via {@link
     * CarUxRestrictionsManager#unregisterListenerForUiContext( OnUxRestrictionsChangedListener)}.
     */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#unregisterListenerForUiContext"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void unregisterListenerForUiContext_registeredListener_succeeds() {
        try (ActivityScenario<DistractionOptimizedActivity> scenario =
                ActivityScenario.launch(DistractionOptimizedActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        OnUxRestrictionsChangedListener listener = restrictions -> {};
                        mManager.registerListenerForUiContext(
                                activity, activity.getMainExecutor(), listener);

                        mManager.unregisterListenerForUiContext(listener);
                    });
        }
    }

    /**
     * Tests that registering the same listener instance multiple times for an Activity context is
     * idempotent, succeeds without error, and can be cleanly unregistered.
     */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#registerListenerForUiContext"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void registerListenerForUiContext_sameListenerTwice_isIdempotent() {
        try (ActivityScenario<DistractionOptimizedActivity> scenario =
                ActivityScenario.launch(DistractionOptimizedActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        OnUxRestrictionsChangedListener listener = restrictions -> {};

                        mManager.registerListenerForUiContext(
                                activity, activity.getMainExecutor(), listener);
                        mManager.registerListenerForUiContext(
                                activity, activity.getMainExecutor(), listener);
                        mManager.unregisterListenerForUiContext(listener);
                    });
        }
    }

    /**
     * Tests that multiple distinct listeners can be registered and tracked independently for the
     * same application/Activity context.
     */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#registerListenerForUiContext"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void registerListenerForUiContext_multipleListeners_trackedIndependently() {
        try (ActivityScenario<DistractionOptimizedActivity> scenario =
                ActivityScenario.launch(DistractionOptimizedActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        OnUxRestrictionsChangedListener listener1 = restrictions -> {};
                        OnUxRestrictionsChangedListener listener2 = restrictions -> {};

                        mManager.registerListenerForUiContext(
                                activity, activity.getMainExecutor(), listener1);
                        mManager.registerListenerForUiContext(
                                activity, activity.getMainExecutor(), listener2);
                        mManager.unregisterListenerForUiContext(listener1);
                        mManager.unregisterListenerForUiContext(listener2);
                    });
        }
    }

    /**
     * Tests that registering a UX restrictions change listener with a non-UI context (such as an
     * Application context) throws an {@link IllegalArgumentException}.
     */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#registerListenerForUiContext"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void registerListenerForUiContext_withNonUiContext_throwsIllegalArgumentException() {
        OnUxRestrictionsChangedListener listener = restrictions -> {};

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        mManager.registerListenerForUiContext(
                                mContext, mContext.getMainExecutor(), listener));
    }

    /**
     * Tests that querying current UX restrictions with a valid Activity context returns a non-null
     * {@link CarUxRestrictions} instance.
     */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#getCurrentCarUxRestrictions"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void getCurrentCarUxRestrictions_withActivityContext_returnsRestrictions() {
        try (ActivityScenario<DistractionOptimizedActivity> scenario =
                ActivityScenario.launch(DistractionOptimizedActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        CarUxRestrictions restrictions =
                                mManager.getCurrentCarUxRestrictions(activity);

                        assertNotNull(restrictions);
                    });
        }
    }

    /**
     * Tests that querying current UX restrictions with a non-UI context (such as an Application
     * context) throws an {@link IllegalArgumentException}.
     */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#getCurrentCarUxRestrictions"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void getCurrentCarUxRestrictions_withNonUiContext_throwsIllegalArgumentException() {
        assertThrows(
                IllegalArgumentException.class,
                () -> mManager.getCurrentCarUxRestrictions(mContext));
    }

    /**
     * Tests that {@link
     * CarUxRestrictionsManager#registerListenerForUiContext(android.content.Context,
     * java.util.concurrent.Executor, OnUxRestrictionsChangedListener)} throws an {@link
     * IllegalArgumentException} when provided with null arguments.
     */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#registerListenerForUiContext"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void registerListenerForUiContext_nullArguments_throwsIllegalArgumentException() {
        try (ActivityScenario<DistractionOptimizedActivity> scenario =
                ActivityScenario.launch(DistractionOptimizedActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        OnUxRestrictionsChangedListener listener = restrictions -> {};

                        assertThrows(
                                IllegalArgumentException.class,
                                () ->
                                        mManager.registerListenerForUiContext(
                                                null, activity.getMainExecutor(), listener));
                        assertThrows(
                                IllegalArgumentException.class,
                                () ->
                                        mManager.registerListenerForUiContext(
                                                activity, null, listener));
                        assertThrows(
                                IllegalArgumentException.class,
                                () ->
                                        mManager.registerListenerForUiContext(
                                                activity, activity.getMainExecutor(), null));
                    });
        }
    }

    /**
     * Tests that {@link CarUxRestrictionsManager#unregisterListenerForUiContext(
     * OnUxRestrictionsChangedListener)} throws {@link IllegalArgumentException} when provided with
     * a null listener.
     */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#unregisterListenerForUiContext"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void unregisterListenerForUiContext_nullListener_throwsIllegalArgumentException() {
        assertThrows(
                IllegalArgumentException.class,
                () -> mManager.unregisterListenerForUiContext(null));
    }

    /** Tests that unregistering a listener that was not previously registered is a safe no-op. */
    @Test
    @ApiTest(
            apis = {
                "android.car.drivingstate.CarUxRestrictionsManager#unregisterListenerForUiContext"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void unregisterListenerForUiContext_unregisteredListener_doesNotThrow() {
        OnUxRestrictionsChangedListener listener = restrictions -> {};

        mManager.unregisterListenerForUiContext(listener);
    }
}
