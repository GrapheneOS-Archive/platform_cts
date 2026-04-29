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

package android.view.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.KinematicScrollerSystem;
import android.view.flags.Flags;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_PHYSICAL_SCROLLING)
@RunWith(AndroidJUnit4.class)
public class KinematicScrollerSystemTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final float INITIAL_POSITION = 10f;
    private static final float INITIAL_VELOCITY = 100f;
    private static final long INITIAL_TIME_MILLIS = 0;

    private KinematicScrollerSystem mUnderTest;

    @Before
    public void setUp() {
        mUnderTest =
                KinematicScrollerSystem.createDefaultScroller(1.8f, 50f, 600f, 7500f, 5000f, 50);
    }

    @Test
    public void setInitialState_currentStateIsInitialState() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);

        assertEquals(
                "The current position must be equal to the initial position",
                INITIAL_POSITION,
                mUnderTest.getCurrentPosition(),
                0.0f);
        assertEquals(
                "The current velocity must be equal to the initial velocity",
                INITIAL_VELOCITY,
                mUnderTest.getCurrentVelocity(),
                0.0f);
        assertEquals(
                "The current time must be equal to the initial time",
                INITIAL_TIME_MILLIS,
                mUnderTest.getCurrentTimeMillis());
    }

    @Test
    public void advanceTo_advancesState() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);

        long currentTime = INITIAL_TIME_MILLIS + 100L;
        mUnderTest.advanceTo(currentTime);

        assertTrue(
                "The position must advance",
                Math.abs(mUnderTest.getCurrentPosition()) > Math.abs(INITIAL_POSITION));
        assertTrue(
                "The velocity must decrease or become constant",
                Math.abs(mUnderTest.getCurrentVelocity()) <= Math.abs(INITIAL_VELOCITY));
        assertEquals(
                "The current time must be the same as the time used to advanceTo()",
                currentTime,
                mUnderTest.getCurrentTimeMillis());
    }

    @Test
    public void addVelocity_inSameDirection_velocityIsAdded() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        mUnderTest.advanceTo(INITIAL_TIME_MILLIS + 100L);
        float referenceVelocity = mUnderTest.getCurrentVelocity(); // after a regular advanceTo()

        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);

        float additionalVelocity = 500f;
        mUnderTest.addVelocity(additionalVelocity);
        mUnderTest.advanceTo(INITIAL_TIME_MILLIS + 100L);
        float acceleratedVelocity = mUnderTest.getCurrentVelocity();

        assertTrue(
                "The velocity must be greater than a velocity without the addition",
                Math.abs(acceleratedVelocity) >= Math.abs(referenceVelocity));
    }

    @Test
    public void addVelocity_inOppositeDirection_velocityIsNotModified() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        mUnderTest.advanceTo(INITIAL_TIME_MILLIS + 100L);
        float referenceVelocity = mUnderTest.getCurrentVelocity();

        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);

        float additionalVelocity = -500f;
        mUnderTest.addVelocity(additionalVelocity);
        mUnderTest.advanceTo(INITIAL_TIME_MILLIS + 100L);
        float acceleratedVelocity = mUnderTest.getCurrentVelocity();

        assertEquals(
                "The velocity must be equal to a velocity without the addition",
                Math.abs(acceleratedVelocity),
                Math.abs(referenceVelocity),
                0.01f);
    }

    @Test
    public void estimateStablePosition_isAdvancedPosition() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        float stablePosition = mUnderTest.estimateStablePosition();
        assertTrue(
                "The stable position must be larger than the initial position",
                Math.abs(stablePosition) > Math.abs(INITIAL_POSITION));
    }

    @Test
    public void estimateStableTimeMillis_isAdvancedTime() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        long stableTime = mUnderTest.estimateStableTimeMillis();
        assertTrue(
                "The stable time must be larget then the initial time",
                stableTime > INITIAL_TIME_MILLIS);
    }

    @Test
    public void estimateStablePosition_whileAccumulating_isAdvancedPosition() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        float stablePositionFromDeceleration = mUnderTest.estimateStablePosition();

        mUnderTest.addVelocity(500f);
        float stablePositionWithAccumulation = mUnderTest.estimateStablePosition();

        assertTrue(
                "The stable position must be larger than the position without accumulation",
                Math.abs(stablePositionWithAccumulation)
                        > Math.abs(stablePositionFromDeceleration));
    }

    @Test
    public void estimateStableTimeMillis_whileAccumulating_isAdvancedTime() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        long stableTimeFromDeceleration = mUnderTest.estimateStableTimeMillis();

        mUnderTest.addVelocity(500f);
        long stableTimeWithAccumulation = mUnderTest.estimateStableTimeMillis();

        assertTrue(
                "The stable time must be larger than the time without accumulation",
                stableTimeWithAccumulation > stableTimeFromDeceleration);
    }

    @Test
    public void reset_doesNotCrash() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        mUnderTest.reset();
    }

    @Test
    public void isStable_initiallyFalse() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        assertFalse("An initial state must not be stable", mUnderTest.isStable());
    }

    @Test
    public void copyFrom_copiesOriginalState() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);

        KinematicScrollerSystem copy =
                KinematicScrollerSystem.createDefaultScroller(1.8f, 50f, 600f, 7500f, 5000f, 50);

        copy.copyFrom(mUnderTest);
        assertEquals(
                "The copied position must be the same as the original position",
                INITIAL_POSITION,
                copy.getCurrentPosition(),
                0.01f);
        assertEquals(
                "The copied velocity must be the same as the original velocity",
                INITIAL_VELOCITY,
                copy.getCurrentVelocity(),
                0.01f);
        assertEquals(
                "The copied time must be the same as the original time",
                INITIAL_TIME_MILLIS,
                copy.getCurrentTimeMillis());
    }

    @Test
    public void copyFrom_onStateChangeInCopy_originalDoesNotChange() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        KinematicScrollerSystem copy =
                KinematicScrollerSystem.createDefaultScroller(1.8f, 50f, 600f, 7500f, 5000f, 50);
        copy.copyFrom(mUnderTest);

        copy.advanceTo(INITIAL_TIME_MILLIS + 100L);

        assertEquals(
                "The original position must not change",
                INITIAL_POSITION,
                mUnderTest.getCurrentPosition(),
                0.0f);
        assertEquals(
                "The original velocity must not change",
                INITIAL_VELOCITY,
                mUnderTest.getCurrentVelocity(),
                0.0f);
        assertEquals(
                "The original time must not change",
                INITIAL_TIME_MILLIS,
                mUnderTest.getCurrentTimeMillis());
    }
}
