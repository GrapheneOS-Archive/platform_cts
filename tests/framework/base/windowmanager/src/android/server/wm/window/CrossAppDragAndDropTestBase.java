/*
 * Copyright (C) 2016 The Android Open Source Project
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

package android.server.wm.window;

import static android.server.wm.dndsourceapp.Components.DRAG_SOURCE;
import static android.server.wm.dndtargetapp.Components.DROP_TARGET;
import static android.server.wm.dndtargetappsdk23.Components.DROP_TARGET_SDK23;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ComponentName;
import android.graphics.Rect;
import android.os.SystemClock;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.ActivityManagerTestBase;
import android.server.wm.DeprecatedTargetSdkUtils;
import android.server.wm.TestLogService;
import android.server.wm.WindowManagerState.Task;
import android.util.Log;

import com.google.common.collect.ImmutableSet;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;

import platform.test.desktop.LogicalDisplayPointPx;

import java.util.Map;

/** Base class for cross-app drag and drop tests. */
public abstract class CrossAppDragAndDropTestBase extends ActivityManagerTestBase {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TAG = "CrossAppDragAndDrop";

    private static final int SWIPE_STEPS = 100;

    protected static final String FILE_GLOBAL = "file_global";
    protected static final String FILE_LOCAL = "file_local";
    protected static final String DISALLOW_GLOBAL = "disallow_global";
    protected static final String GLOBAL_SAME_APP = "global_same_app";
    protected static final String CANCEL_SOON = "cancel_soon";
    protected static final String GRANT_NONE = "grant_none";
    protected static final String GRANT_READ = "grant_read";
    protected static final String GRANT_WRITE = "grant_write";
    protected static final String GRANT_READ_PREFIX = "grant_read_prefix";
    protected static final String GRANT_READ_NOPREFIX = "grant_read_noprefix";
    protected static final String GRANT_READ_PERSISTABLE = "grant_read_persistable";

    protected static final String REQUEST_NONE = "request_none";
    protected static final String REQUEST_READ = "request_read";
    protected static final String REQUEST_READ_NESTED = "request_read_nested";
    protected static final String REQUEST_TAKE_PERSISTABLE = "request_take_persistable";
    protected static final String REQUEST_WRITE = "request_write";

    protected static final String TARGET_ON_RECEIVE_CONTENT_LISTENER_TEXT_VIEW =
            "textview_on_receive_content_listener";
    protected static final String TARGET_ON_RECEIVE_CONTENT_LISTENER_EDIT_TEXT =
            "edittext_on_receive_content_listener";
    protected static final String TARGET_ON_RECEIVE_CONTENT_LISTENER_LINEAR_LAYOUT =
            "linearlayout_on_receive_content_listener";
    private static final ImmutableSet<String> ON_RECEIVE_CONTENT_LISTENER_MODES =
            ImmutableSet.of(
                    TARGET_ON_RECEIVE_CONTENT_LISTENER_TEXT_VIEW,
                    TARGET_ON_RECEIVE_CONTENT_LISTENER_EDIT_TEXT,
                    TARGET_ON_RECEIVE_CONTENT_LISTENER_LINEAR_LAYOUT);

    private static final String SOURCE_LOG_TAG = "DragSource";
    private static final String TARGET_LOG_TAG = "DropTarget";

    private static final String RESULT_KEY_START_DRAG = "START_DRAG";
    private static final String RESULT_KEY_DRAG_STARTED = "DRAG_STARTED";
    private static final String RESULT_KEY_DRAG_ENDED = "DRAG_ENDED";
    private static final String RESULT_KEY_EXTRAS = "EXTRAS";
    private static final String RESULT_KEY_DROP_RESULT = "DROP";
    private static final String RESULT_KEY_ACCESS_BEFORE = "BEFORE";
    private static final String RESULT_KEY_ACCESS_AFTER = "AFTER";
    private static final String RESULT_KEY_CLIP_DATA_ERROR = "CLIP_DATA_ERROR";
    private static final String RESULT_KEY_CLIP_DESCR_ERROR = "CLIP_DESCR_ERROR";
    private static final String RESULT_KEY_LOCAL_STATE_ERROR = "LOCAL_STATE_ERROR";

    protected static final String RESULT_IGNORE = "Ignore";
    protected static final String RESULT_MISSING = "Missing";
    protected static final String RESULT_OK = "OK";
    protected static final String RESULT_EXCEPTION = "Exception";
    protected static final String RESULT_NULL_DROP_PERMISSIONS = "Null DragAndDropPermissions";

    protected static final String EXTRA_MODE = "mode";
    protected static final String EXTRA_LOGTAG = "logtag";

    private Map<String, String> mSourceResults;
    private Map<String, String> mTargetResults;

    private String mSessionId;
    protected String mSourceLogTag;
    protected String mTargetLogTag;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        // Use uptime in seconds as unique test invocation id.
        mSessionId = Long.toString(SystemClock.uptimeMillis() / 1000);
        mSourceLogTag = SOURCE_LOG_TAG + mSessionId;
        mTargetLogTag = TARGET_LOG_TAG + mSessionId;

        cleanupState();
    }

    @After
    public void tearDown() {
        cleanupState();
    }

    private void cleanupState() {
        android.server.wm.dndsourceapp.Components.forceStopPackage();
        android.server.wm.dndtargetapp.Components.forceStopPackage();
        android.server.wm.dndtargetappsdk23.Components.forceStopPackage();
    }

    protected abstract void launchActivities(
            ComponentName sourceComponentName,
            String sourceMode,
            ComponentName targetComponentName,
            String targetMode)
            throws Exception;

    protected abstract void injectInput(
            LogicalDisplayPointPx from, LogicalDisplayPointPx to, int steps);

    private LogicalDisplayPointPx getWindowCenter(ComponentName name) throws Exception {
        final Task sideTask = mWmState.getTaskByActivity(name);
        Rect bounds = sideTask.getBounds();
        if (bounds != null) {
            return new LogicalDisplayPointPx(
                    sideTask.mDisplayId, bounds.centerX(), bounds.centerY());
        }
        return null;
    }

    protected void assertDropResult(String sourceMode, String targetMode, String expectedDropResult)
            throws Exception {
        assertDragAndDropResults(
                DRAG_SOURCE,
                sourceMode,
                DROP_TARGET,
                targetMode,
                RESULT_OK,
                expectedDropResult,
                RESULT_OK);
    }

    protected void assertNoGlobalDragEvents(
            ComponentName sourceComponentName,
            String sourceMode,
            ComponentName targetComponentName,
            String expectedStartDragResult)
            throws Exception {
        assertDragAndDropResults(
                sourceComponentName,
                sourceMode,
                targetComponentName,
                REQUEST_NONE,
                expectedStartDragResult,
                RESULT_MISSING,
                RESULT_MISSING);
    }

    protected void assertDragAndDropResults(
            ComponentName sourceComponentName,
            String sourceMode,
            ComponentName targetComponentName,
            String targetMode,
            String expectedStartDragResult,
            String expectedDropResult,
            String expectedListenerResults)
            throws Exception {
        Log.e(
                TAG,
                "session: " + mSessionId + ", source: " + sourceMode + ", target: " + targetMode);

        launchActivities(sourceComponentName, sourceMode, targetComponentName, targetMode);
        if (DROP_TARGET_SDK23.equals(targetComponentName)) {
            DeprecatedTargetSdkUtils.waitAndDismissDeprecatedTargetSdkDialog(mWmState);
        }

        LogicalDisplayPointPx p1 = getWindowCenter(sourceComponentName);
        assertNotNull(p1);
        LogicalDisplayPointPx p2 = getWindowCenter(targetComponentName);
        assertNotNull(p2);

        TestLogService.registerClient(mSourceLogTag, RESULT_KEY_START_DRAG);
        TestLogService.registerClient(mTargetLogTag, RESULT_KEY_DRAG_ENDED);

        injectInput(p1, p2, SWIPE_STEPS);

        mSourceResults = TestLogService.getResultsForClient(mSourceLogTag, 1000);
        assertSourceResult(RESULT_KEY_START_DRAG, expectedStartDragResult);

        mTargetResults = TestLogService.getResultsForClient(mTargetLogTag, 1000);
        assertTargetResult(RESULT_KEY_DROP_RESULT, expectedDropResult);

        // Skip the following assertions when testing OnReceiveContentListener, since it only
        // handles drop events.
        if (!RESULT_IGNORE.equals(expectedListenerResults)
                && !ON_RECEIVE_CONTENT_LISTENER_MODES.contains(targetMode)) {
            if (!RESULT_MISSING.equals(expectedDropResult)) {
                assertTargetResult(RESULT_KEY_ACCESS_BEFORE, RESULT_EXCEPTION);
                assertTargetResult(RESULT_KEY_ACCESS_AFTER, RESULT_EXCEPTION);
            }
            assertListenerResults(expectedListenerResults);
        }
    }

    private void assertListenerResults(String expectedResult) throws Exception {
        assertTargetResult(RESULT_KEY_DRAG_STARTED, expectedResult);
        assertTargetResult(RESULT_KEY_DRAG_ENDED, expectedResult);
        assertTargetResult(RESULT_KEY_EXTRAS, expectedResult);

        assertTargetResult(RESULT_KEY_CLIP_DATA_ERROR, RESULT_MISSING);
        assertTargetResult(RESULT_KEY_CLIP_DESCR_ERROR, RESULT_MISSING);
        assertTargetResult(RESULT_KEY_LOCAL_STATE_ERROR, RESULT_MISSING);
    }

    private void assertSourceResult(String resultKey, String expectedResult) throws Exception {
        assertResult(mSourceResults, resultKey, expectedResult);
    }

    private void assertTargetResult(String resultKey, String expectedResult) throws Exception {
        assertResult(mTargetResults, resultKey, expectedResult);
    }

    private void assertResult(Map<String, String> results, String resultKey, String expectedResult)
            throws Exception {
        if (RESULT_MISSING.equals(expectedResult)) {
            if (results.containsKey(resultKey)) {
                fail("Unexpected " + resultKey + "=" + results.get(resultKey));
            }
        } else {
            assertTrue("Missing " + resultKey, results.containsKey(resultKey));
            assertEquals(resultKey + " result mismatch,", expectedResult, results.get(resultKey));
        }
    }
}
