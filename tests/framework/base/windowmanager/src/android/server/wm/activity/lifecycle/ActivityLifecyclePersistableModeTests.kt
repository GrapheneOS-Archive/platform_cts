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

package android.server.wm.activity.lifecycle

import android.os.Bundle
import android.os.PersistableBundle
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_CREATE
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_CREATE_PERSISTABLE
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_CREATE_PERSISTABLE_WITH_DATA
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_DESTROY
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_PAUSE
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_POST_CREATE
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_POST_CREATE_PERSISTABLE_WITH_DATA
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_RESTORE_INSTANCE_STATE_PERSISTABLE_WITH_DATA
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_RESUME
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_SAVE_INSTANCE_STATE_PERSISTABLE
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_START
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_STOP
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_TOP_POSITION_GAINED
import android.server.wm.activity.lifecycle.LifecycleConstants.ON_TOP_POSITION_LOST
import android.server.wm.activity.lifecycle.TransitionVerifier.assertSequence
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.compatibility.common.util.ApiTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tests for verifying the behavior of different {@code android:persistableMode} attributes
 * (persistAcrossReboots, persistNever, persistRootOnly) on Activity lifecycle callbacks and state
 * bundles during runtime recreation.
 *
 * Build/Install/Run: atest CtsWindowManagerDeviceActivity:ActivityLifecyclePersistableModeTests.
 *
 * For host-side reboot integration tests of persistable mode, please check
 * PersistsAcrossRebootsTest.
 */
class ActivityLifecyclePersistableModeTests : ActivityLifecycleClientTestBase() {

    /**
     * Verifies that an activity configured with persistableMode="persistAcrossReboots" correctly
     * saves its state into a PersistableBundle and receives it back during a runtime recreate.
     */
    @ApiTest(apis = ["android.content.pm.ActivityInfo#persistableMode"])
    @Test
    @Throws(Exception::class)
    fun testPersistableAcrossRebootLifecycle() {
        val activity =
            Launcher(PersistableAcrossRebootCallbackTrackingActivity::class.java).launch()

        transitionLog.clear()

        val monitor =
            getInstrumentation()
                .addMonitor(
                    PersistableAcrossRebootCallbackTrackingActivity::class.java.name,
                    /* result= */
                    null,
                    /* blocking= */
                    false,
                )

        getInstrumentation().runOnMainSync { activity.recreate() }

        waitAndAssertActivityStates(
            state(
                PersistableAcrossRebootCallbackTrackingActivity::class.java,
                ON_TOP_POSITION_GAINED,
            )
        )

        val recreatedActivity =
            monitor.waitForActivityWithTimeout(5000)
                as PersistableAcrossRebootCallbackTrackingActivity
        assertNotNull(recreatedActivity)
        assertNotNull(recreatedActivity.stateFromOnCreate)
        assertEquals(TEST_VALUE, recreatedActivity.stateFromOnCreate!!.getString(TEST_KEY))

        getInstrumentation().removeMonitor(monitor)

        val expectedSequence =
            listOf(
                ON_TOP_POSITION_LOST,
                ON_PAUSE,
                ON_STOP,
                ON_SAVE_INSTANCE_STATE_PERSISTABLE,
                ON_DESTROY,
                ON_CREATE,
                ON_CREATE_PERSISTABLE_WITH_DATA,
                ON_START,
                ON_RESTORE_INSTANCE_STATE_PERSISTABLE_WITH_DATA,
                ON_POST_CREATE,
                ON_POST_CREATE_PERSISTABLE_WITH_DATA,
                ON_RESUME,
                ON_TOP_POSITION_GAINED,
            )

        assertSequence(
            PersistableAcrossRebootCallbackTrackingActivity::class.java,
            transitionLog,
            expectedSequence,
            "recreate",
        )
    }

    /**
     * Verifies that for an activity configured with persistableMode="persistNever", the runtime
     * framework does NOT route or pass a PersistableBundle during recreate.
     */
    @ApiTest(apis = ["android.content.pm.ActivityInfo#persistableMode"])
    @Test
    @Throws(Exception::class)
    fun testPersistableNeverLifecycle() {
        val activity = Launcher(PersistableNeverCallbackTrackingActivity::class.java).launch()

        transitionLog.clear()

        val monitor =
            getInstrumentation()
                .addMonitor(
                    PersistableNeverCallbackTrackingActivity::class.java.name,
                    /* result= */
                    null,
                    /* blocking= */
                    false,
                )

        getInstrumentation().runOnMainSync { activity.recreate() }

        waitAndAssertActivityStates(
            state(PersistableNeverCallbackTrackingActivity::class.java, ON_TOP_POSITION_GAINED)
        )

        val recreatedActivity =
            monitor.waitForActivityWithTimeout(5000) as PersistableNeverCallbackTrackingActivity
        assertNotNull(recreatedActivity)
        assertNull(recreatedActivity.stateFromOnCreate)

        getInstrumentation().removeMonitor(monitor)

        val expectedSequence =
            listOf(
                ON_TOP_POSITION_LOST,
                ON_PAUSE,
                ON_STOP,
                ON_DESTROY,
                ON_CREATE,
                ON_START,
                ON_POST_CREATE,
                ON_RESUME,
                ON_TOP_POSITION_GAINED,
            )

        assertSequence(
            PersistableNeverCallbackTrackingActivity::class.java,
            transitionLog,
            expectedSequence,
            "recreate",
        )
    }

    /**
     * Verifies that for an activity configured with persistableMode="persistRootOnly" (the
     * default), the runtime framework does NOT route or pass a PersistableBundle during recreate,
     * even when it is launched as the root activity of a task.
     */
    @ApiTest(apis = ["android.content.pm.ActivityInfo#persistableMode"])
    @Test
    @Throws(Exception::class)
    fun testPersistableRootOnlyLifecycle() {
        val activity = Launcher(PersistableRootOnlyCallbackTrackingActivity::class.java).launch()

        transitionLog.clear()

        val monitor =
            getInstrumentation()
                .addMonitor(
                    PersistableRootOnlyCallbackTrackingActivity::class.java.name,
                    /* result= */
                    null,
                    /* blocking= */
                    false,
                )

        getInstrumentation().runOnMainSync { activity.recreate() }

        waitAndAssertActivityStates(
            state(PersistableRootOnlyCallbackTrackingActivity::class.java, ON_TOP_POSITION_GAINED)
        )

        val recreatedActivity =
            monitor.waitForActivityWithTimeout(5000) as PersistableRootOnlyCallbackTrackingActivity
        assertNotNull(recreatedActivity)
        assertNull(recreatedActivity.stateFromOnCreate)

        getInstrumentation().removeMonitor(monitor)

        val expectedSequence =
            listOf(
                ON_TOP_POSITION_LOST,
                ON_PAUSE,
                ON_STOP,
                ON_DESTROY,
                ON_CREATE,
                ON_START,
                ON_POST_CREATE,
                ON_RESUME,
                ON_TOP_POSITION_GAINED,
            )

        assertSequence(
            PersistableRootOnlyCallbackTrackingActivity::class.java,
            transitionLog,
            expectedSequence,
            "recreate",
        )
    }

    open class BasePersistableCallbackTrackingActivity : CallbackTrackingActivity() {
        var stateFromOnCreate: PersistableBundle? = null
        var stateFromOnRestore: PersistableBundle? = null
        var stateFromOnPostCreate: PersistableBundle? = null

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
        }

        override fun onCreate(savedInstanceState: Bundle?, persistentState: PersistableBundle?) {
            super.onCreate(savedInstanceState, persistentState)
            stateFromOnCreate = persistentState
            if (persistentState != null && TEST_VALUE == persistentState.getString(TEST_KEY)) {
                mEventLogClient.onCallback(ON_CREATE_PERSISTABLE_WITH_DATA)
            } else {
                mEventLogClient.onCallback(ON_CREATE_PERSISTABLE)
            }
        }

        override fun onSaveInstanceState(outState: Bundle, outPersistentState: PersistableBundle) {
            super.onSaveInstanceState(outState, outPersistentState)
            mEventLogClient.onCallback(ON_SAVE_INSTANCE_STATE_PERSISTABLE)
            outPersistentState.putString(TEST_KEY, TEST_VALUE)
        }

        override fun onRestoreInstanceState(
            savedInstanceState: Bundle?,
            persistentState: PersistableBundle?,
        ) {
            super.onRestoreInstanceState(savedInstanceState, persistentState)
            stateFromOnRestore = persistentState
            if (persistentState != null && TEST_VALUE == persistentState.getString(TEST_KEY)) {
                mEventLogClient.onCallback(ON_RESTORE_INSTANCE_STATE_PERSISTABLE_WITH_DATA)
            }
        }

        override fun onPostCreate(
            savedInstanceState: Bundle?,
            persistentState: PersistableBundle?,
        ) {
            super.onPostCreate(savedInstanceState, persistentState)
            stateFromOnPostCreate = persistentState
            if (persistentState != null && TEST_VALUE == persistentState.getString(TEST_KEY)) {
                mEventLogClient.onCallback(ON_POST_CREATE_PERSISTABLE_WITH_DATA)
            }
        }
    }

    class PersistableAcrossRebootCallbackTrackingActivity :
        BasePersistableCallbackTrackingActivity()

    class PersistableNeverCallbackTrackingActivity : BasePersistableCallbackTrackingActivity()

    class PersistableRootOnlyCallbackTrackingActivity : BasePersistableCallbackTrackingActivity()

    companion object {
        const val TEST_KEY = "test_key"
        const val TEST_VALUE = "test_value"
    }
}
