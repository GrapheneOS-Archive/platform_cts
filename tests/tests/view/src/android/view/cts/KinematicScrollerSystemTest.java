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

    // Default configurations for testing
    private static final float FAST_LAMINAR_DECELERATION = 1.6f;
    private static final float SLOW_LAMINAR_DECELERATION = 2.3f;
    private static final float FAST_FLING_VELOCITY_THRESHOLD = 7000f;
    private static final float SLOW_FLING_VELOCITY_THRESHOLD = 1000f;
    private static final float FINAL_APPROACH_DECELERATION = 50f;
    private static final float VELOCITY_DECELERATION_THRESHOLD = 600f;
    private static final float MICRO_FLING_VELOCITY_THRESHOLD = 300f;
    private static final float VELOCITY_ACCUMULATION_THRESHOLD = 400f;
    private static final float MAXIMUM_ACCUMULATED_VELOCITY = 5000f;
    private static final long VELOCITY_ACCUMULATION_TIME_MILLIS = 50;

    private KinematicScrollerSystem mUnderTest;

    private KinematicScrollerSystem createScroller() {
        return KinematicScrollerSystem.createDefaultScroller(
                FAST_LAMINAR_DECELERATION,
                SLOW_LAMINAR_DECELERATION,
                FAST_FLING_VELOCITY_THRESHOLD,
                SLOW_FLING_VELOCITY_THRESHOLD,
                FINAL_APPROACH_DECELERATION,
                VELOCITY_DECELERATION_THRESHOLD,
                MICRO_FLING_VELOCITY_THRESHOLD,
                VELOCITY_ACCUMULATION_THRESHOLD,
                MAXIMUM_ACCUMULATED_VELOCITY,
                VELOCITY_ACCUMULATION_TIME_MILLIS);
    }

    @Before
    public void setUp() {
        mUnderTest = createScroller();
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
    public void advanceTo_Millis_advancesState() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);

        long currentTime = INITIAL_TIME_MILLIS + 100L;
        mUnderTest.advanceToMillis(currentTime);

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
    public void accumulateVelocityOrRestart_velocityIsAccumulated() {
        // Reference run (no accumulation)
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        mUnderTest.advanceToMillis(INITIAL_TIME_MILLIS + 100L);
        float referenceVelocity = mUnderTest.getCurrentVelocity();

        // Reset and start a new session for accumulation test
        mUnderTest.reset();
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);

        // Use velocity above threshold to trigger accumulation
        float additionalVelocity = VELOCITY_ACCUMULATION_THRESHOLD + 100f;
        mUnderTest.accumulateVelocityOrRestart(
                additionalVelocity, INITIAL_POSITION, INITIAL_TIME_MILLIS);

        assertTrue(
                "Accumulation request above the threshold must accumulate velocity",
                mUnderTest.isAccumulatingVelocity());

        mUnderTest.advanceToMillis(INITIAL_TIME_MILLIS + 100L);
        float acceleratedVelocity = mUnderTest.getCurrentVelocity();

        assertTrue(
                "The velocity must be greater than a velocity without the accumulation",
                Math.abs(acceleratedVelocity) > Math.abs(referenceVelocity));
    }

    @Test
    public void accumulateVelocityOrRestart_oppositeDirection_startsNewSession() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);

        float newVelocity = -500f;
        mUnderTest.accumulateVelocityOrRestart(newVelocity, INITIAL_POSITION, INITIAL_TIME_MILLIS);

        assertFalse(
                "Accumulation request in opposite direction should not accumulate velocity",
                mUnderTest.isAccumulatingVelocity());
        assertEquals(
                "Accumulation request in opposite direction should restart with the new velocity",
                newVelocity,
                mUnderTest.getCurrentVelocity(),
                0.0f);

        mUnderTest.advanceToMillis(INITIAL_TIME_MILLIS + 100L);
        assertTrue(
                "The new velocity should decelerate (i.e., its magnitude decreases) relative to the"
                        + " previous velocity",
                Math.abs(mUnderTest.getCurrentVelocity()) < Math.abs(newVelocity));
        assertEquals(
                "The new velocity direction should be the same as the previous velocity",
                Math.signum(mUnderTest.getCurrentVelocity()),
                Math.signum(newVelocity),
                0.0f);
    }

    @Test
    public void accumulateVelocityOrRestart_belowThreshold_startsNewSession() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);

        // Using a velocity below the accumulation threshold
        float newVelocity = VELOCITY_ACCUMULATION_THRESHOLD - 100f;
        mUnderTest.accumulateVelocityOrRestart(newVelocity, INITIAL_POSITION, INITIAL_TIME_MILLIS);

        assertFalse(
                "Accumulation request below threshold should not accumulate velocity",
                mUnderTest.isAccumulatingVelocity());
        assertEquals(
                "Accumulation request below threshold should restart with the new velocity",
                newVelocity,
                mUnderTest.getCurrentVelocity(),
                0.0f);
    }

    @Test
    public void accumulateVelocityOrRestart_belowThreshold_whileAccumulating_accumulates() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);

        // Given a first fling above threshold to start accumulation
        mUnderTest.accumulateVelocityOrRestart(
                VELOCITY_ACCUMULATION_THRESHOLD + 100f, INITIAL_POSITION, INITIAL_TIME_MILLIS);
        assertTrue(
                "First accumulation request must trigger velocity accumulation",
                mUnderTest.isAccumulatingVelocity());

        // A second fling below threshold while already accumulating still accumulates
        mUnderTest.accumulateVelocityOrRestart(
                VELOCITY_ACCUMULATION_THRESHOLD - 100f, INITIAL_POSITION, INITIAL_TIME_MILLIS);
        assertTrue(
                "Second accumulation request below the threshold while accumulating must continue"
                        + " to accumulate",
                mUnderTest.isAccumulatingVelocity());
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
                "The stable time must be larger than the initial time",
                stableTime > INITIAL_TIME_MILLIS);
    }

    @Test
    public void estimateStablePosition_whileAccumulating_isAdvancedPosition() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        float stablePositionFromDeceleration = mUnderTest.estimateStablePosition();

        // Trigger accumulation with velocity above threshold
        mUnderTest.accumulateVelocityOrRestart(
                VELOCITY_ACCUMULATION_THRESHOLD + 100f, INITIAL_POSITION, INITIAL_TIME_MILLIS);
        assertTrue(mUnderTest.isAccumulatingVelocity());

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

        // Trigger accumulation with velocity above threshold
        mUnderTest.accumulateVelocityOrRestart(
                VELOCITY_ACCUMULATION_THRESHOLD + 100f, INITIAL_POSITION, INITIAL_TIME_MILLIS);
        assertTrue(mUnderTest.isAccumulatingVelocity());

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

        KinematicScrollerSystem copy = createScroller();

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
        KinematicScrollerSystem copy = createScroller();
        copy.copyFrom(mUnderTest);

        copy.advanceToMillis(INITIAL_TIME_MILLIS + 100L);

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

    @Test
    public void setDragMultiplier_higherMultiplier_travelsLessAndDeceleratesFaster() {
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        mUnderTest.advanceToMillis(INITIAL_TIME_MILLIS + 100L);
        float defaultPosition = mUnderTest.getCurrentPosition();
        float defaultVelocity = mUnderTest.getCurrentVelocity();

        mUnderTest.reset();
        mUnderTest.setDragMultiplier(2.0f);
        mUnderTest.setInitialState(INITIAL_POSITION, INITIAL_VELOCITY, INITIAL_TIME_MILLIS);
        mUnderTest.advanceToMillis(INITIAL_TIME_MILLIS + 100L);
        float highDragPosition = mUnderTest.getCurrentPosition();
        float highDragVelocity = mUnderTest.getCurrentVelocity();

        assertTrue(
                "A fling without drag modifications must travel further than one with higher"
                        + " drag",
                Math.abs(defaultPosition - INITIAL_POSITION)
                        > Math.abs(highDragPosition - INITIAL_POSITION));
        assertTrue(
                "A fling without drag modifications must end with higher velocity than one with"
                        + " higher drag",
                Math.abs(defaultVelocity) > Math.abs(highDragVelocity));
    }

    @Test
    public void getDragMultiplier_isCorrectValue() {
        float multiplier = 0.5f;
        mUnderTest.setDragMultiplier(multiplier);

        assertEquals(
                "The drag multiplier returned must be the same as the one set",
                multiplier,
                mUnderTest.getDragMultiplier(),
                0.0f);
    }

    @Test
    public void higherVelocityFling_travelsFurtherPerVelocityUnit() {
        float slowVelocity = SLOW_FLING_VELOCITY_THRESHOLD - 100f;
        float fastVelocity = FAST_FLING_VELOCITY_THRESHOLD + 100f;
        long targetTime = INITIAL_TIME_MILLIS + 100L;

        KinematicScrollerSystem slowFlingScroller = createScroller();
        slowFlingScroller.setInitialState(INITIAL_POSITION, slowVelocity, INITIAL_TIME_MILLIS);
        slowFlingScroller.advanceToMillis(targetTime);

        KinematicScrollerSystem fastFlingScroller = createScroller();
        fastFlingScroller.setInitialState(INITIAL_POSITION, fastVelocity, INITIAL_TIME_MILLIS);
        fastFlingScroller.advanceToMillis(targetTime);

        float slowRelativeDistance =
                (slowFlingScroller.getCurrentPosition() - INITIAL_POSITION) / slowVelocity;
        float fastRelativeDistance =
                (fastFlingScroller.getCurrentPosition() - INITIAL_POSITION) / fastVelocity;

        assertTrue(
                "A faster fling should experience less relative drag per unit of velocity than a"
                        + " slower fling",
                fastRelativeDistance > slowRelativeDistance);
    }
}
