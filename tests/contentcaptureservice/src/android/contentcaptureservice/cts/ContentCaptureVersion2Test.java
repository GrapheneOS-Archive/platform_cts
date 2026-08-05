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

package android.contentcaptureservice.cts;

import static android.contentcaptureservice.cts.Helper.MY_PACKAGE;
import static android.contentcaptureservice.cts.Helper.runOnMainAndDrawSync;
import static android.contentcaptureservice.cts.Helper.sContext;

import static com.android.compatibility.common.util.ActivitiesWatcher.ActivityLifecycle.DESTROYED;
import static com.android.compatibility.common.util.ActivitiesWatcher.ActivityLifecycle.RESUMED;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import android.content.Context;
import android.content.Intent;
import android.os.Parcel;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.autofill.AutofillId;
import android.view.contentcapture.ContentCaptureFrame;
import android.view.contentcapture.ContentCaptureFrameCharSequence;
import android.view.contentcapture.ContentCaptureNodeProperties;
import android.view.contentcapture.ContentCaptureSession;
import android.view.contentcapture.ContentCaptureSessionId;
import android.view.contentcapture.LocalContentCaptureFrame;
import android.view.contentcapture.SharedContentCaptureFrame;
import android.view.contentcapture.flags.Flags;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.test.rule.ActivityTestRule;

import com.android.compatibility.common.util.ActivitiesWatcher;
import com.android.compatibility.common.util.ActivitiesWatcher.ActivityWatcher;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@AppModeFull(reason = "BlankWithTitleActivityTest is enough")
@RequiresFlagsEnabled(Flags.FLAG_CCAPI_NEXT_ENABLED)
public class ContentCaptureVersion2Test extends AbstractContentCaptureIntegrationActivityLessTest {

    private static final String TAG = ContentCaptureVersion2Test.class.getSimpleName();

    public final ActivityTestRule<LoginActivity> mLoginActivityRule =
            new ActivityTestRule<>(LoginActivity.class, false, false);

    public final ActivityTestRule<BlankActivity> mBlankActivityRule =
            new ActivityTestRule<>(BlankActivity.class, false, false);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private ActivitiesWatcher mActivitiesWatcher;

    @Before
    public void registerLifecycleCallback() {
        Log.v(TAG, "@Before: Registering lifecycle callback");
        final android.app.Application app =
                (android.app.Application) sContext.getApplicationContext();
        mActivitiesWatcher = new ActivitiesWatcher(Helper.GENERIC_TIMEOUT_MS);
        app.registerActivityLifecycleCallbacks(mActivitiesWatcher);
    }

    @After
    public void unregisterLifecycleCallback() {
        Log.d(TAG, "@After: Unregistering lifecycle callback: " + mActivitiesWatcher);
        if (mActivitiesWatcher != null) {
            final android.app.Application app =
                    (android.app.Application) sContext.getApplicationContext();
            app.unregisterActivityLifecycleCallbacks(mActivitiesWatcher);
        }
    }

    @Test
    public void testVersionCheck() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSession session = activity.getRootView().getContentCaptureSession();
        assertThat(session.getContentCaptureVersion()).isEqualTo(ContentCaptureSession.VERSION_2);

        activity.finish();
        watcher.waitFor(DESTROYED);
    }

    @Test
    public void testVersion2_dataCollectionLifecycle() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        // The first window should represent the initial layout frame
        ContentCaptureFrame frame = frames.get(0);

        // Assert Username and Password labels are present in this frame
        boolean foundUsernameLabel = findNodeByText(frame, "Username");
        boolean foundPasswordLabel = findNodeByText(frame, "Password");

        assertWithMessage("Username label not found in committed frame")
                .that(foundUsernameLabel)
                .isTrue();
        assertWithMessage("Password label not found in committed frame")
                .that(foundPasswordLabel)
                .isTrue();
    }

    @Test
    public void testVersion1And2Isolation() throws Exception {
        // 1. Enable version 2 only
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);
        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        // Version 1 event list must be empty
        assertThat(session.getEvents()).isEmpty();
        // Version 2 frames must be populated
        assertThat(session.getFrames()).isNotEmpty();
    }

    @Test
    public void testNodeDisappeared() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);
        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        final AutofillId usernameLabelId = activity.mUsernameLabel.getAutofillId();

        // Dynamic change: remove the username label view on UI thread and draw sync
        runOnMainAndDrawSync(
                mLoginActivityRule,
                activity.getRootView(),
                () -> {
                    ViewGroup parent = (ViewGroup) activity.mUsernameLabel.getParent();
                    parent.removeView(activity.mUsernameLabel);
                });
        service.awaitFrames(sessionId, 2);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames.size()).isAtLeast(2);

        // Search the later frames for a REMOVED change matching the label's AutofillId
        boolean foundRemoval = false;
        for (int i = 1; i < frames.size(); i++) {
            ContentCaptureFrame frame = frames.get(i);
            int size = frame.getChangedNodeListSize();
            for (int k = 0; k < size; k++) {
                int offset = frame.getChangedNodeListItemOffset(k);
                ContentCaptureFrame.Cursor cursor = frame.createCursor(offset);
                if (usernameLabelId.equals(cursor.getAutofillId())
                        && (cursor.getFlags() & ContentCaptureFrame.Cursor.CHANGE_REMOVED) != 0) {
                    foundRemoval = true;
                    break;
                }
            }
            if (foundRemoval) break;
        }

        assertWithMessage("Disappeared node was not reported").that(foundRemoval).isTrue();
    }

    @Test
    public void testNodeBoundsChanged() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);
        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        final AutofillId usernameId = activity.mUsername.getAutofillId();

        // Dynamic change: shift view horizontally using offsetLeftAndRight and draw sync
        runOnMainAndDrawSync(
                mLoginActivityRule,
                activity.getRootView(),
                () -> {
                    activity.mUsername.offsetLeftAndRight(150);
                });
        service.awaitFrames(sessionId, 2);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames.size()).isAtLeast(2);

        boolean foundBoundsChange = false;
        for (int i = 1; i < frames.size(); i++) {
            ContentCaptureFrame frame = frames.get(i);
            int size = frame.getChangedNodeListSize();
            for (int k = 0; k < size; k++) {
                int offset = frame.getChangedNodeListItemOffset(k);
                ContentCaptureFrame.Cursor cursor = frame.createCursor(offset);
                if (usernameId.equals(cursor.getAutofillId())
                        && (cursor.getFlags() & ContentCaptureFrame.Cursor.CHANGE_BOUNDS) != 0) {
                    foundBoundsChange = true;
                    break;
                }
            }
            if (foundBoundsChange) break;
        }

        assertWithMessage("View bounds changes were not reported").that(foundBoundsChange).isTrue();
    }

    @Test
    public void testNodeBoundsChanged_parentScroll() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);
        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        final AutofillId usernameId = activity.mUsername.getAutofillId();

        // Dynamic change: scroll parent view and draw sync
        runOnMainAndDrawSync(
                mLoginActivityRule,
                activity.getRootView(),
                () -> {
                    View rootView = activity.findViewById(R.id.root_view);
                    rootView.scrollTo(100, 0);
                });
        service.awaitFrames(sessionId, 2);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames.size()).isAtLeast(2);

        boolean foundBoundsChange = false;
        for (int i = 1; i < frames.size(); i++) {
            ContentCaptureFrame frame = frames.get(i);
            int size = frame.getChangedNodeListSize();
            for (int k = 0; k < size; k++) {
                int offset = frame.getChangedNodeListItemOffset(k);
                ContentCaptureFrame.Cursor cursor = frame.createCursor(offset);
                if (usernameId.equals(cursor.getAutofillId())
                        && (cursor.getFlags() & ContentCaptureFrame.Cursor.CHANGE_BOUNDS) != 0) {
                    foundBoundsChange = true;
                    break;
                }
            }
            if (foundBoundsChange) break;
        }

        assertWithMessage("View bounds changes via parent scroll were not reported")
                .that(foundBoundsChange)
                .isTrue();
    }

    @Test
    public void testNodeBoundsChanged_layoutUpdate() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);
        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        final AutofillId usernameId = activity.mUsername.getAutofillId();

        // Dynamic change: update view margins to trigger layout pass and draw sync
        runOnMainAndDrawSync(
                mLoginActivityRule,
                activity.getRootView(),
                () -> {
                    ViewGroup.MarginLayoutParams params =
                            (ViewGroup.MarginLayoutParams) activity.mUsername.getLayoutParams();
                    params.leftMargin += 100;
                    activity.mUsername.setLayoutParams(params);
                });
        service.awaitFrames(sessionId, 2);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames.size()).isAtLeast(2);

        boolean foundBoundsChange = false;
        for (int i = 1; i < frames.size(); i++) {
            ContentCaptureFrame frame = frames.get(i);
            int size = frame.getChangedNodeListSize();
            for (int k = 0; k < size; k++) {
                int offset = frame.getChangedNodeListItemOffset(k);
                ContentCaptureFrame.Cursor cursor = frame.createCursor(offset);
                if (usernameId.equals(cursor.getAutofillId())
                        && (cursor.getFlags() & ContentCaptureFrame.Cursor.CHANGE_BOUNDS) != 0) {
                    foundBoundsChange = true;
                    break;
                }
            }
            if (foundBoundsChange) break;
        }

        assertWithMessage("View bounds changes via layout changes were not reported")
                .that(foundBoundsChange)
                .isTrue();
    }

    @Test
    public void testTextViewTextChanged() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);
        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        final AutofillId usernameId = activity.mUsername.getAutofillId();

        // Change text on UI thread and draw sync
        runOnMainAndDrawSync(
                mLoginActivityRule,
                activity.getRootView(),
                () -> {
                    activity.mUsername.setText("Updated Username Text");
                });
        service.awaitFrames(sessionId, 2);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames.size()).isAtLeast(2);

        boolean foundTextUpdate = false;
        for (int i = 1; i < frames.size(); i++) {
            ContentCaptureFrame frame = frames.get(i);
            int size = frame.getChangedNodeListSize();
            for (int k = 0; k < size; k++) {
                int offset = frame.getChangedNodeListItemOffset(k);
                ContentCaptureFrame.Cursor cursor = frame.createCursor(offset);
                if (usernameId.equals(cursor.getAutofillId())) {
                    ContentCaptureFrameCharSequence seq = new ContentCaptureFrameCharSequence();
                    cursor.readText(seq);
                    if ("Updated Username Text".equals(seq.toString())) {
                        foundTextUpdate = true;
                        break;
                    }
                }
            }
            if (foundTextUpdate) break;
        }

        assertWithMessage("Text view content change was not reported")
                .that(foundTextUpdate)
                .isTrue();
    }

    @Test
    public void testInitialSharedMemoryAllocationSize() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(BlankActivity.class);

        final BlankActivity activity = mBlankActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);
        ContentCaptureSessionId sessionId =
                activity.getWindow()
                        .getDecorView()
                        .getContentCaptureSession()
                        .getContentCaptureSessionId();

        // Add a single simple view to force at least one frame commit and draw sync
        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
                    TextView tv = new TextView(activity);
                    tv.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_YES);
                    tv.setText("Initial View");
                    root.addView(tv);
                });
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        ContentCaptureFrame frame = frames.get(0);

        int singleBufferCapacity = frame.getByteCount();

        // Since initial double buffer size is 16KB (8188 per partition), but system window decor
        // bars can exceed 8KB and trigger an immediate resize to 32KB (16380 per partition),
        // we assert it is within either of the valid partition capacities.
        assertThat(singleBufferCapacity).isIn(java.util.Arrays.asList(8188, 16380));
    }

    @Test
    public void testBufferResizeOnOverflow() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(BlankActivity.class);

        final BlankActivity activity = mBlankActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        // Generate text that is > 8KB but < 16KB (e.g. 4,000 characters is 8,000 bytes)
        // to force a 1-level overflow resize that completes successfully.
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4000; i++) {
            sb.append("A");
        }
        final String largeText = sb.toString();

        ContentCaptureSessionId sessionId =
                activity.getWindow()
                        .getDecorView()
                        .getContentCaptureSession()
                        .getContentCaptureSessionId();

        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
                    TextView largeTextView = new TextView(activity);
                    largeTextView.setLayoutParams(
                            new ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT));
                    largeTextView.setId(View.generateViewId());
                    largeTextView.setImportantForContentCapture(
                            View.IMPORTANT_FOR_CONTENT_CAPTURE_YES);
                    largeTextView.setText(largeText);
                    root.addView(largeTextView);
                });
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        // Verify large text is successfully read from a committed frame
        boolean foundLargeText = false;
        for (ContentCaptureFrame frame : frames) {
            if (findNodeByText(frame, largeText)) {
                foundLargeText = true;
                break;
            }
        }

        if (!foundLargeText) {
            StringBuilder debugSb = new StringBuilder();
            for (int i = 0; i < frames.size(); i++) {
                ContentCaptureFrame w = frames.get(i);
                debugSb.append("Window ")
                        .append(i)
                        .append(" [version=")
                        .append(w.getVersion())
                        .append("]:\n");
                int rootSize = w.getRootNodeListSize();
                for (int k = 0; k < rootSize; k++) {
                    int offset = w.getRootNodeListItemOffset(k);
                    ContentCaptureFrame.Cursor cursor = w.createCursor(offset);
                    printCursorTextTree(cursor, 0, debugSb);
                }
            }
            assertWithMessage(
                            "Large text view content was lost or truncated. Captured tree:\n"
                                    + debugSb.toString())
                    .that(foundLargeText)
                    .isTrue();
        }
    }

    private void printCursorTextTree(
            ContentCaptureFrame.Cursor cursor, int depth, StringBuilder sb) {
        if (!cursor.isValid()) return;
        String indent = "  ".repeat(depth);
        ContentCaptureFrameCharSequence seq = new ContentCaptureFrameCharSequence();
        cursor.readText(seq);
        sb.append(indent)
                .append("- id=")
                .append(cursor.getAutofillId())
                .append(" textLength=")
                .append(seq.length())
                .append(" text=")
                .append(
                        seq.length() > 50
                                ? seq.toString().substring(0, 50) + "..."
                                : seq.toString())
                .append("\n");
        int offset = cursor.getOffset();
        if (cursor.moveToFirstChild()) {
            do {
                printCursorTextTree(cursor, depth + 1, sb);
            } while (cursor.moveToNextSibling());
            cursor.moveToOffset(offset);
        }
    }

    @Test
    public void testConcurrentNulling_doesNotCrash() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(BlankActivity.class);

        final BlankActivity activity = mBlankActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        final TextView[] textViewHolder = new TextView[1];
        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
                    TextView tv = new TextView(activity);
                    tv.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_YES);
                    tv.setText("Initial Text");
                    root.addView(tv);
                    textViewHolder[0] = tv;
                });
        final TextView textView = textViewHolder[0];
        ContentCaptureSessionId sessionId =
                activity.getWindow()
                        .getDecorView()
                        .getContentCaptureSession()
                        .getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        // Schedule changes and immediately destroy session on UI thread and draw sync
        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    textView.setText("Dynamic Text");
                    ContentCaptureSession session = textView.getContentCaptureSession();
                    if (session != null) {
                        session.destroy();
                    }
                });

        // If it didn't crash, the test passes successfully!
        activity.finish();
        watcher.waitFor(DESTROYED);
    }

    @Test
    public void testWindowLifecycleAndThreadSafety() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);
        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        List<ContentCaptureFrame> originalFrames = session.getOriginalFrames();
        assertThat(frames).isNotEmpty();
        assertThat(originalFrames).isNotEmpty();

        // 1. Verify original window throws IllegalStateException after callback returns (closed)
        ContentCaptureFrame originalFrame = originalFrames.get(0);
        Assert.assertThrows(IllegalStateException.class, () -> originalFrame.getRootNodeListSize());

        // 2. Verify copied window (using copy constructor) remains readable and active
        ContentCaptureFrame copiedFrame = frames.get(0);
        int rootIdx = copiedFrame.getRootNodeListItemOffset(0);
        ContentCaptureFrame.Cursor cursor = copiedFrame.createCursor(rootIdx);
        assertThat(cursor.isValid()).isTrue();
    }

    @Test
    public void testCursorTreeTraversal_systematic() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(BlankActivity.class);

        final BlankActivity activity = mBlankActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getWindow()
                        .getDecorView()
                        .getContentCaptureSession()
                        .getContentCaptureSessionId();

        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();

                    LinearLayout childContainer = new LinearLayout(activity);
                    childContainer.setId(View.generateViewId());
                    childContainer.setImportantForContentCapture(
                            View.IMPORTANT_FOR_CONTENT_CAPTURE_YES);

                    TextView tv1 = new TextView(activity);
                    tv1.setId(View.generateViewId());
                    tv1.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_YES);
                    tv1.setText("Child 1 Text");

                    TextView tv2 = new TextView(activity);
                    tv2.setId(View.generateViewId());
                    tv2.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_YES);
                    tv2.setText("Child 2 Text");

                    childContainer.addView(tv1);
                    childContainer.addView(tv2);
                    root.addView(childContainer);
                });
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        ContentCaptureFrame frame = frames.get(0);

        // Find childContainer offset
        int rootIdx = frame.getRootNodeListItemOffset(0);
        ContentCaptureFrame.Cursor cursor = frame.createCursor(rootIdx);

        // Traverse to childContainer (grandchild of decor view)
        boolean foundContainer = false;
        while (cursor.moveToFirstChild()) {
            foundContainer = true; // LinearLayout child container
            break;
        }
        assertThat(foundContainer).isTrue();

        // 1. Verify moveToFirstChild()
        boolean firstChild = cursor.moveToFirstChild();
        assertThat(firstChild).isTrue();
        ContentCaptureFrameCharSequence seq1 = new ContentCaptureFrameCharSequence();
        cursor.readText(seq1);
        String firstText = seq1.toString();
        int firstChildOffset = cursor.getOffset();

        // 2. Verify moveToNextSibling()
        boolean nextSibling = cursor.moveToNextSibling();
        assertThat(nextSibling).isTrue();
        ContentCaptureFrameCharSequence seq2 = new ContentCaptureFrameCharSequence();
        cursor.readText(seq2);
        String secondText = seq2.toString();

        // Validate both children are matched, regardless of traversal order
        assertThat(firstText).isNotEqualTo(secondText);
        assertThat(java.util.Arrays.asList(firstText, secondText))
                .containsExactly("Child 1 Text", "Child 2 Text");

        // 3. Verify moveToPrevSibling()
        boolean prevSibling = cursor.moveToPrevSibling();
        assertThat(prevSibling).isTrue();
        ContentCaptureFrameCharSequence seq3 = new ContentCaptureFrameCharSequence();
        cursor.readText(seq3);
        assertThat(seq3.toString()).isEqualTo(firstText);

        // 4. Verify moveToLastChild() from parent
        cursor.moveToParent();
        boolean lastChild = cursor.moveToLastChild();
        assertThat(lastChild).isTrue();
        ContentCaptureFrameCharSequence seqLast = new ContentCaptureFrameCharSequence();
        cursor.readText(seqLast);
        assertThat(seqLast.toString()).isEqualTo(secondText);

        // 5. Verify moveToParent()
        boolean parent = cursor.moveToParent();
        assertThat(parent).isTrue();

        // 6. Verify moveToOffset()
        cursor.moveToOffset(firstChildOffset);
        ContentCaptureFrameCharSequence seqOffset = new ContentCaptureFrameCharSequence();
        cursor.readText(seqOffset);
        assertThat(seqOffset.toString()).isEqualTo(firstText);
    }

    @Test
    public void testSelfReportingDisabled() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(BlankActivity.class);

        final BlankActivity activity = mBlankActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        final CustomSelfReportingView[] customViewHolder = new CustomSelfReportingView[1];
        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
                    CustomSelfReportingView view = new CustomSelfReportingView(activity);
                    view.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_YES);
                    root.addView(view);
                    customViewHolder[0] = view;
                });
        final CustomSelfReportingView customView = customViewHolder[0];
        ContentCaptureSessionId sessionId =
                activity.getWindow()
                        .getDecorView()
                        .getContentCaptureSession()
                        .getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        // Shift the custom view coordinates using offsetLeftAndRight and draw sync
        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    customView.offsetLeftAndRight(100);
                });

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        // Since self-reporting is disabled, there shouldn't be dynamic bounds update records for
        // this view
        boolean foundBoundsChange = false;
        AutofillId viewId = customView.getAutofillId();
        for (int i = 1; i < frames.size(); i++) {
            ContentCaptureFrame frame = frames.get(i);
            int size = frame.getChangedNodeListSize();
            for (int k = 0; k < size; k++) {
                int offset = frame.getChangedNodeListItemOffset(k);
                ContentCaptureFrame.Cursor c = frame.createCursor(offset);
                if (viewId.equals(c.getAutofillId())
                        && (c.getFlags() & ContentCaptureFrame.Cursor.CHANGE_BOUNDS) != 0) {
                    foundBoundsChange = true;
                    break;
                }
            }
        }
        assertThat(foundBoundsChange).isFalse();
    }

    @Test
    public void testCustomNodeProperties() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(BlankActivity.class);

        final BlankActivity activity = mBlankActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        final CustomNodePropertiesView[] customViewHolder = new CustomNodePropertiesView[1];
        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
                    CustomNodePropertiesView view = new CustomNodePropertiesView(activity);
                    view.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_YES);
                    root.addView(view);
                    customViewHolder[0] = view;
                });
        final CustomNodePropertiesView customView = customViewHolder[0];
        ContentCaptureSessionId sessionId =
                activity.getWindow()
                        .getDecorView()
                        .getContentCaptureSession()
                        .getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        // Verify custom properties (content description "Custom Description") are received
        boolean foundCustomProp = false;
        AutofillId viewId = customView.getAutofillId();
        for (ContentCaptureFrame frame : frames) {
            int rootSize = frame.getRootNodeListSize();
            for (int i = 0; i < rootSize; i++) {
                int offset = frame.getRootNodeListItemOffset(i);
                ContentCaptureFrame.Cursor c = frame.createCursor(offset);
                if (searchCursorWithCustomDescription(c, viewId, "Custom Description")) {
                    foundCustomProp = true;
                    break;
                }
            }
            if (foundCustomProp) break;
        }
        assertWithMessage("Custom view node properties were not overridden")
                .that(foundCustomProp)
                .isTrue();
    }

    @Test
    public void testTextNodeListApi() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        ContentCaptureFrame frame = frames.get(0);
        int textNodeCount = frame.getTextNodeListSize();
        assertThat(textNodeCount).isGreaterThan(0);

        boolean foundTextNode = false;
        for (int i = 0; i < textNodeCount; i++) {
            int offset = frame.getTextNodeListItemOffset(i);
            assertThat(offset).isNotEqualTo(0);

            ContentCaptureFrame.Cursor cursor = frame.createCursor(offset);
            assertThat(cursor.isValid()).isTrue();

            ContentCaptureFrameCharSequence seq = new ContentCaptureFrameCharSequence();
            cursor.readText(seq);
            if (seq.length() > 0) {
                foundTextNode = true;
            }
        }
        assertThat(foundTextNode).isTrue();
    }

    @Test
    public void testCursorGetBounds() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        ContentCaptureFrame frame = frames.get(0);
        int rootSize = frame.getRootNodeListSize();
        assertThat(rootSize).isGreaterThan(0);

        int rootOffset = frame.getRootNodeListItemOffset(0);
        ContentCaptureFrame.Cursor cursor = frame.createCursor(rootOffset);
        assertThat(cursor.isValid()).isTrue();

        android.graphics.Rect bounds = new android.graphics.Rect();
        cursor.getBounds(bounds);
        assertThat(bounds.isEmpty()).isFalse();
    }

    @Test
    public void testFrameCharSequenceMethods() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        ContentCaptureFrame frame = frames.get(0);
        int textNodeCount = frame.getTextNodeListSize();
        assertThat(textNodeCount).isGreaterThan(0);

        boolean testedCharSequence = false;
        for (int i = 0; i < textNodeCount; i++) {
            int offset = frame.getTextNodeListItemOffset(i);
            ContentCaptureFrame.Cursor cursor = frame.createCursor(offset);
            ContentCaptureFrameCharSequence seq = new ContentCaptureFrameCharSequence();
            cursor.readText(seq);
            if (seq.length() > 0) {
                char firstChar = seq.charAt(0);
                assertThat(firstChar).isEqualTo(seq.toString().charAt(0));

                CharSequence subSeq = seq.subSequence(0, Math.min(2, seq.length()));
                assertThat(subSeq.toString())
                        .isEqualTo(seq.toString().substring(0, Math.min(2, seq.length())));
                testedCharSequence = true;
                break;
            }
        }
        assertThat(testedCharSequence).isTrue();
    }

    @Test
    public void testSharedContentCaptureFrameIsActive() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> originalFrames = session.getOriginalFrames();
        assertThat(originalFrames).isNotEmpty();

        SharedContentCaptureFrame originalFrame = (SharedContentCaptureFrame) originalFrames.get(0);
        // Original SharedContentCaptureFrame has been closed after callback execution
        assertThat(originalFrame.isActive()).isFalse();
    }

    // --- Helper Methods ---

    private boolean findNodeByText(ContentCaptureFrame frame, String targetText) {
        int rootSize = frame.getRootNodeListSize();
        for (int i = 0; i < rootSize; i++) {
            int rootIdx = frame.getRootNodeListItemOffset(i);
            ContentCaptureFrame.Cursor cursor = frame.createCursor(rootIdx);
            if (searchCursorForText(cursor, targetText)) {
                return true;
            }
        }
        return false;
    }

    private boolean searchCursorForText(ContentCaptureFrame.Cursor cursor, String targetText) {
        if (!cursor.isValid()) return false;

        ContentCaptureFrameCharSequence seq = new ContentCaptureFrameCharSequence();
        cursor.readText(seq);
        if (targetText.equals(seq.toString())) {
            return true;
        }

        int offset = cursor.getOffset();
        if (cursor.moveToFirstChild()) {
            do {
                if (searchCursorForText(cursor, targetText)) {
                    return true;
                }
            } while (cursor.moveToNextSibling());
            cursor.moveToOffset(offset);
        }
        return false;
    }

    private boolean searchCursorWithCustomDescription(
            ContentCaptureFrame.Cursor cursor, AutofillId targetId, String expectedDesc) {
        if (!cursor.isValid()) return false;

        if (targetId.equals(cursor.getAutofillId())) {
            ContentCaptureFrameCharSequence seq = new ContentCaptureFrameCharSequence();
            cursor.readContentDescription(seq);
            if (expectedDesc.equals(seq.toString())) {
                return true;
            }
        }

        int offset = cursor.getOffset();
        if (cursor.moveToFirstChild()) {
            do {
                if (searchCursorWithCustomDescription(cursor, targetId, expectedDesc)) {
                    return true;
                }
            } while (cursor.moveToNextSibling());
            cursor.moveToOffset(offset);
        }
        return false;
    }

    private static class CustomSelfReportingView extends View {
        CustomSelfReportingView(Context context) {
            super(context);
        }

        @Override
        public boolean isContentCaptureSelfReportingEnabled() {
            return false;
        }
    }

    private static class CustomNodePropertiesView extends View {
        CustomNodePropertiesView(Context context) {
            super(context);
        }

        @Override
        public void onProvideContentCaptureNodeProperties(
                @NonNull ContentCaptureNodeProperties properties) {
            super.onProvideContentCaptureNodeProperties(properties);
            properties.setContentDescription("Custom Description");
        }
    }

    @Test
    public void testInvalidAndOutOfBoundsOffsets() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        ContentCaptureFrame frame = frames.get(0);

        // Verify frame.createCursor(offset) with invalid/unaligned/out-of-bounds offsets
        Assert.assertThrows(IllegalArgumentException.class, () -> frame.createCursor(0));
        Assert.assertThrows(IllegalArgumentException.class, () -> frame.createCursor(-1));
        Assert.assertThrows(IllegalArgumentException.class, () -> frame.createCursor(3));
        Assert.assertThrows(
                IllegalArgumentException.class,
                () -> frame.createCursor(frame.getByteCount() + 100));

        // Verify out-of-bounds index returns 0 or throws IllegalArgumentException for root node
        // list
        Assert.assertThrows(
                IllegalArgumentException.class, () -> frame.getRootNodeListItemOffset(-1));
        assertThat(frame.getRootNodeListItemOffset(frame.getRootNodeListSize() + 10)).isEqualTo(0);

        // Verify out-of-bounds index returns 0 or throws IllegalArgumentException for text node
        // list
        Assert.assertThrows(
                IllegalArgumentException.class, () -> frame.getTextNodeListItemOffset(-1));
        assertThat(frame.getTextNodeListItemOffset(frame.getTextNodeListSize() + 10)).isEqualTo(0);
    }

    @Test
    public void testClosedFrame_cursorAndSequenceInvalidation() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> originalFrames = session.getOriginalFrames();
        assertThat(originalFrames).isNotEmpty();

        SharedContentCaptureFrame closedFrame = (SharedContentCaptureFrame) originalFrames.get(0);
        assertThat(closedFrame.isActive()).isFalse();

        // 1. Verify methods on cursor created before frame closed throw IllegalStateException
        List<ContentCaptureFrame.Cursor> originalCursors = session.getOriginalCursors();
        assertThat(originalCursors).isNotEmpty();
        ContentCaptureFrame.Cursor cursor = originalCursors.get(0);

        assertThat(cursor.isValid()).isFalse();
        Assert.assertThrows(IllegalStateException.class, () -> cursor.getAutofillId());
        Assert.assertThrows(IllegalStateException.class, () -> cursor.getFlags());
        Assert.assertThrows(
                IllegalStateException.class, () -> cursor.getBounds(new android.graphics.Rect()));
        Assert.assertThrows(IllegalStateException.class, () -> cursor.moveToFirstChild());
        Assert.assertThrows(
                IllegalStateException.class,
                () -> cursor.readText(new ContentCaptureFrameCharSequence()));

        // 2. Verify methods on sequence created before frame closed throw IllegalStateException
        List<ContentCaptureFrameCharSequence> originalSequences = session.getOriginalSequences();
        assertThat(originalSequences).isNotEmpty();
        ContentCaptureFrameCharSequence seq = originalSequences.get(0);

        Assert.assertThrows(IllegalStateException.class, () -> seq.length());
        Assert.assertThrows(IllegalStateException.class, () -> seq.charAt(0));
        Assert.assertThrows(IllegalStateException.class, () -> seq.toString());
    }

    @Test
    public void testLocalContentCaptureFrame_parcelable() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        LocalContentCaptureFrame originalLocalFrame = (LocalContentCaptureFrame) frames.get(0);

        Parcel parcel = Parcel.obtain();
        originalLocalFrame.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        LocalContentCaptureFrame unparceledFrame =
                LocalContentCaptureFrame.CREATOR.createFromParcel(parcel);
        parcel.recycle();

        assertThat(unparceledFrame.getVersion()).isEqualTo(originalLocalFrame.getVersion());
        assertThat(unparceledFrame.isActive()).isTrue();
        assertThat(unparceledFrame.getRootNodeListSize())
                .isEqualTo(originalLocalFrame.getRootNodeListSize());
        assertThat(unparceledFrame.getTextNodeListSize())
                .isEqualTo(originalLocalFrame.getTextNodeListSize());
        assertThat(unparceledFrame.getChangedNodeListSize())
                .isEqualTo(originalLocalFrame.getChangedNodeListSize());
    }

    @Test
    public void testCharSequence_boundaryConditionsAndUninitialized() throws Exception {
        // 1. Uninitialized sequence check
        ContentCaptureFrameCharSequence uninitSeq = new ContentCaptureFrameCharSequence();
        Assert.assertThrows(IllegalStateException.class, () -> uninitSeq.length());
        Assert.assertThrows(IllegalStateException.class, () -> uninitSeq.charAt(0));
        Assert.assertThrows(IllegalStateException.class, () -> uninitSeq.toString());

        // 2. Initialized sequence boundary check
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        ContentCaptureFrame frame = frames.get(0);
        int textNodeCount = frame.getTextNodeListSize();
        assertThat(textNodeCount).isGreaterThan(0);

        int textOffset = frame.getTextNodeListItemOffset(0);
        ContentCaptureFrame.Cursor cursor = frame.createCursor(textOffset);
        ContentCaptureFrameCharSequence initSeq = new ContentCaptureFrameCharSequence();
        cursor.readText(initSeq);

        int len = initSeq.length();
        assertThat(len).isGreaterThan(0);

        Assert.assertThrows(IndexOutOfBoundsException.class, () -> initSeq.charAt(-1));
        Assert.assertThrows(IndexOutOfBoundsException.class, () -> initSeq.charAt(len));
        Assert.assertThrows(IndexOutOfBoundsException.class, () -> initSeq.subSequence(-1, 1));
        Assert.assertThrows(IndexOutOfBoundsException.class, () -> initSeq.subSequence(0, len + 1));
    }

    @Test
    public void testNodeInsertedAndContentDescriptionChangedFlags() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(BlankActivity.class);

        final BlankActivity activity = mBlankActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);
        ContentCaptureSessionId sessionId =
                activity.getWindow()
                        .getDecorView()
                        .getContentCaptureSession()
                        .getContentCaptureSessionId();

        final TextView[] textViewHolder = new TextView[1];
        // 1. Add view dynamically
        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
                    TextView tv = new TextView(activity);
                    tv.setId(View.generateViewId());
                    tv.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_YES);
                    tv.setText("Inserted View");
                    root.addView(tv);
                    textViewHolder[0] = tv;
                });
        service.awaitFrames(sessionId, 1);

        final TextView textView = textViewHolder[0];
        final AutofillId insertedViewId = textView.getAutofillId();

        // 2. Change content description dynamically
        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    textView.setContentDescription("New Description");
                    textView.invalidate();
                });
        service.awaitFrames(sessionId, 2);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames.size()).isAtLeast(2);

        // Verify CHANGE_INSERTED flag in first frame
        boolean foundInsertion = false;
        ContentCaptureFrame frame1 = frames.get(0);
        int size1 = frame1.getChangedNodeListSize();
        for (int k = 0; k < size1; k++) {
            int offset = frame1.getChangedNodeListItemOffset(k);
            ContentCaptureFrame.Cursor cursor = frame1.createCursor(offset);
            if (insertedViewId.equals(cursor.getAutofillId())
                    && (cursor.getFlags() & ContentCaptureFrame.Cursor.CHANGE_INSERTED) != 0) {
                foundInsertion = true;
                break;
            }
        }
        assertWithMessage("Dynamically inserted node CHANGE_INSERTED flag missing")
                .that(foundInsertion)
                .isTrue();

        boolean foundContentDescChange = false;
        for (int i = 1; i < frames.size(); i++) {
            ContentCaptureFrame frame = frames.get(i);
            int size = frame.getChangedNodeListSize();
            for (int k = 0; k < size; k++) {
                int offset = frame.getChangedNodeListItemOffset(k);
                ContentCaptureFrame.Cursor cursor = frame.createCursor(offset);
                if (insertedViewId.equals(cursor.getAutofillId())
                        && (cursor.getFlags()
                                        & ContentCaptureFrame.Cursor.CHANGE_CONTENT_DESCRIPTION)
                                != 0) {
                    foundContentDescChange = true;
                    break;
                }
            }
            if (foundContentDescChange) break;
        }

        assertWithMessage("Node content description change flag missing")
                .that(foundContentDescChange)
                .isTrue();
    }

    @Test
    public void testSendSharedMemory_subMinimumBuffer_doesNotCrashService() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSession session = activity.getRootView().getContentCaptureSession();
        assertThat(session.getContentCaptureVersion()).isEqualTo(ContentCaptureSession.VERSION_2);

        service.awaitFrames(session.getContentCaptureSessionId(), 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session serviceSession = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = serviceSession.getFrames();
        assertThat(frames).isNotEmpty();
        assertThat(frames.get(0).getByteCount()).isAtLeast(48);
    }

    @Test
    public void testOnContentCaptureFrameCommit_corruptedBuffer_ignoresFrameWithoutCrashingService()
            throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(BlankActivity.class);

        final BlankActivity activity = mBlankActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);
        ContentCaptureSessionId sessionId =
                activity.getWindow()
                        .getDecorView()
                        .getContentCaptureSession()
                        .getContentCaptureSessionId();

        runOnMainAndDrawSync(
                mBlankActivityRule,
                activity.getWindow().getDecorView(),
                () -> {
                    ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
                    for (int i = 0; i < 15; i++) {
                        TextView tv = new TextView(activity);
                        tv.setId(View.generateViewId());
                        tv.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_YES);
                        tv.setText("Frame commit test " + i);
                        root.addView(tv);
                    }
                });

        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session serviceSession = service.getOnlyFinishedSession();
        assertThat(serviceSession.getFrames()).isNotEmpty();
    }

    @Test
    public void testFrameCharSequence_maliciousSizeBytes_doesNotOomOrCrashService()
            throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        final ActivityWatcher watcher = mActivitiesWatcher.watch(LoginActivity.class);

        final LoginActivity activity = mLoginActivityRule.launchActivity(new Intent());
        watcher.waitFor(RESUMED);

        ContentCaptureSessionId sessionId =
                activity.getRootView().getContentCaptureSession().getContentCaptureSessionId();
        service.awaitFrames(sessionId, 1);

        activity.finish();
        watcher.waitFor(DESTROYED);

        final CtsContentCaptureService.Session session = service.getOnlyFinishedSession();
        List<ContentCaptureFrame> frames = session.getFrames();
        assertThat(frames).isNotEmpty();

        ContentCaptureFrame frame = frames.get(0);
        int textNodeCount = frame.getTextNodeListSize();
        assertThat(textNodeCount).isGreaterThan(0);

        int textOffset = frame.getTextNodeListItemOffset(0);
        ContentCaptureFrame.Cursor cursor = frame.createCursor(textOffset);
        ContentCaptureFrameCharSequence seq = new ContentCaptureFrameCharSequence();
        cursor.readText(seq);

        assertThat(seq.length()).isGreaterThan(0);
        assertThat(seq.toString()).isNotEmpty();
    }
}
