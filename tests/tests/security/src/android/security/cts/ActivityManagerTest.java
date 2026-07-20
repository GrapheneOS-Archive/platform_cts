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
package android.security.cts;

import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;
import static android.content.Intent.FLAG_ACTIVITY_NO_USER_ACTION;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.IApplicationThread;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.Process;
import android.os.RemoteException;
import android.os.UserHandle;
import android.platform.test.annotations.AsbSecurityTest;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;
import android.view.SurfaceControl;
import android.window.IRemoteTransitionFinishedCallback;
import android.window.ITransitionPlayer;
import android.window.IWindowingLayerChangeCallback;
import android.window.RemoteTransition;
import android.window.RemoteTransitionStub;
import android.window.StartingWindowInfo;
import android.window.StartingWindowRemovalInfo;
import android.window.TransitionInfo;
import android.window.TransitionRequestInfo;
import android.window.WindowOrganizer;

import androidx.test.InstrumentationRegistry;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.RequireNotAutomotive;
import com.android.compatibility.common.util.ShellUtils;
import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.Callable;

@RunWith(BedsteadJUnit4.class)
public class ActivityManagerTest extends StsExtraBusinessLogicTestCase {
    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private boolean canSupportSecondaryUsers() {
        String output = ShellUtils.runShellCommand(
                "pm get-max-users --user-type android.os.usertype.full.SECONDARY");
        if (output.contains("Maximum supported users")) {
            return Integer.parseInt(output.split(": ", 2)[1].trim()) > 0;
        }
        return false;
    }

    @AsbSecurityTest(cveBugId = 217934898)
    @Test
    @RequireNotAutomotive(
            reason =
                    "On AAOS, switching away from the current user triggers the 'early stop user"
                            + " packages' policy, which force-stops the test process and  causes a"
                            + " crash.")
    public void testActivityManager_registerUidChangeObserver_onlyNoInteractAcrossPermission()
            throws Exception {
        if (!canSupportSecondaryUsers()) {
            return;
        }
        String out = "";
        final UidImportanceObserver observer = new UidImportanceObserver();
        final ActivityManager mActMan = (ActivityManager) getContext()
                .getSystemService(Context.ACTIVITY_SERVICE);
        final int currentUser = mActMan.getCurrentUser();
        try {

            mActMan.addOnUidImportanceListener(observer,
                    ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND);

            out = ShellUtils.runShellCommand("pm create-user testUser");
            out = out.length() > 2 ? out.substring(out.length() - 2) : out;

            ShellUtils.runShellCommand("am switch-user " + out);

            Thread.sleep(5000);
            assertFalse(observer.didObserverOtherUser());
        } finally {
            ShellUtils.runShellCommand("am switch-user " + currentUser);
            ShellUtils.runShellCommand("pm remove-user " + out);
            mActMan.removeOnUidImportanceListener(observer);
        }
    }

    @AsbSecurityTest(cveBugId = 217934898)
    @Test
    @RequireNotAutomotive(
            reason =
                    "On AAOS, switching away from the current user triggers the 'early stop user"
                            + " packages' policy, which force-stops the test process and  causes a"
                            + " crash.")
    public void testActivityManager_registerUidChangeObserver_allPermission()
            throws Exception {
        if (!canSupportSecondaryUsers()) {
            return;
        }
        String out = "";
        final UidImportanceObserver observer = new UidImportanceObserver();
        final ActivityManager mActMan = (ActivityManager) getContext()
                .getSystemService(Context.ACTIVITY_SERVICE);
        final int currentUser = mActMan.getCurrentUser();
        final UiAutomation uiAutomation =
                InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation
                .adoptShellPermissionIdentity("android.permission.INTERACT_ACROSS_USERS_FULL");
        try {
            mActMan.addOnUidImportanceListener(observer,
                    ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND);

            out = ShellUtils.runShellCommand("pm create-user testUser");
            out = out.length() > 2 ? out.substring(out.length() - 2) : out;

            ShellUtils.runShellCommand("am switch-user " + out);

            Thread.sleep(5000);
            assertTrue(observer.didObserverOtherUser());
        } finally {
            uiAutomation.dropShellPermissionIdentity();
            ShellUtils.runShellCommand("am switch-user " + currentUser);
            ShellUtils.runShellCommand("pm remove-user " + out);
            mActMan.removeOnUidImportanceListener(observer);
        }
    }

    @AsbSecurityTest(cveBugId = 19394591)
    @Test
    public void testActivityManager_injectInputEvents() throws ClassNotFoundException {
        try {
            /*
             * Should throw NoSuchMethodException. getEnclosingActivityContainer() has been
             * removed/renamed.
             * Patch:  https://android.googlesource.com/platform/frameworks/base/+/aa7e3ed%5E!/
             */
            Class.forName("android.app.ActivityManagerNative").getMethod(
                    "getEnclosingActivityContainer", IBinder.class);
            fail("ActivityManagerNative.getEnclosingActivityContainer() API should not be" +
                    "available in patched devices: Device is vulnerable to CVE-2015-1533");
        } catch (NoSuchMethodException e) {
            // Patched devices should throw this exception
        }
    }

    // b/144285917
    @AsbSecurityTest(cveBugId = 144285917)
    @Test
    public void testActivityManager_attachNullApplication() {
        SecurityException securityException = null;
        Exception unexpectedException = null;
        try {
            final Object iam = ActivityManager.class.getDeclaredMethod("getService").invoke(null);
            Class.forName("android.app.IActivityManager").getDeclaredMethod("attachApplication",
                    Class.forName("android.app.IApplicationThread"), long.class)
                    .invoke(iam, null /* thread */, 0 /* startSeq */);
        } catch (SecurityException e) {
            securityException = e;
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof SecurityException) {
                securityException = (SecurityException) e.getCause();
            } else {
                unexpectedException = e;
            }
        } catch (Exception e) {
            unexpectedException = e;
        }
        if (unexpectedException != null) {
            Log.w("ActivityManagerTest", "Unexpected exception", unexpectedException);
        }

        assertNotNull("Expect SecurityException by attaching null application", securityException);
    }

    // b/166667403
    @AsbSecurityTest(cveBugId = 166667403)
    @Test
    public void testActivityManager_appExitReasonPackageNames() {
        final String mockPackage = "com.foo.bar";
        final String realPackage = "com.android.compatibility.common.deviceinfo";
        final Context context = InstrumentationRegistry.getTargetContext();
        final ActivityManager am = context.getSystemService(ActivityManager.class);
        try {
            am.getHistoricalProcessExitReasons(mockPackage, 0, 0);
            fail("Expecting SecurityException");
        } catch (SecurityException e) {
            // expected
        }

        final int totalLoops = 10000;
        int mockPackagescores = 0;
        final double tolerance = 0.2d;
        for (int i = 0; i < totalLoops; i++) {
            final long realPackageTiming = measureGetHistoricalProcessExitReasons(am, realPackage);
            final long mockPackageTiming = measureGetHistoricalProcessExitReasons(am, mockPackage);
            mockPackagescores += mockPackageTiming < realPackageTiming ? 1 : 0;
        }

        assertTrue(Math.abs((double) mockPackagescores / totalLoops - 0.5d) < tolerance);
    }

    @AsbSecurityTest(cveBugId = 286882367)
    @Test
    public void testActivityManager_rejectRemoteTransition() throws Exception {
        Context targetContext = getInstrumentation().getTargetContext();
        final Intent baseIntent = new Intent(targetContext, WaitEnterAnimActivity.class);
        baseIntent.setFlags(FLAG_ACTIVITY_NO_USER_ACTION | FLAG_ACTIVITY_NEW_TASK);

        final boolean[] remoteCalled = new boolean[]{false};
        RemoteTransition someRemote = new RemoteTransition(new RemoteTransitionStub() {
            @Override
            public void startAnimation(IBinder token, TransitionInfo info,
                    SurfaceControl.Transaction t,
                    IRemoteTransitionFinishedCallback finishCallback) throws RemoteException {
                remoteCalled[0] = true;
                t.apply();
                finishCallback.onTransitionFinished(null /* wct */, null /* sct */);
            }

            @Override
            public void mergeAnimation(IBinder token, TransitionInfo info,
                    SurfaceControl.Transaction t, IBinder mergeTarget,
                    IRemoteTransitionFinishedCallback finishCallback) throws RemoteException {
                remoteCalled[0] = true;
            }
        });
        ActivityOptions opts = ActivityOptions.makeRemoteTransition(someRemote);

        boolean securityException = false;
        final WaitEnterAnimActivity baseActivity;
        try {
            baseActivity = (WaitEnterAnimActivity)
                    getInstrumentation().startActivitySync(baseIntent, opts.toBundle());
            assertTrue(waitUntil(() -> baseActivity.mAnimComplete));
        } catch (SecurityException se) {
            securityException = true;
        }

        assertFalse(remoteCalled[0]);
        assertTrue(securityException);
    }

    @AsbSecurityTest(cveBugId = 438742644)
    @Test
    public void testActivityManager_stripsAppThreadFromRemoteTransition() throws Exception {
        Context targetContext = getInstrumentation().getTargetContext();
        final Intent baseIntent = new Intent(targetContext, WaitEnterAnimActivity.class);
        baseIntent.setFlags(FLAG_ACTIVITY_NO_USER_ACTION | FLAG_ACTIVITY_NEW_TASK);
        RemoteTransition someRemote = new RemoteTransition(new RemoteTransitionStub() {
            @Override
            public void startAnimation(IBinder token, TransitionInfo info,
                    SurfaceControl.Transaction t,
                    IRemoteTransitionFinishedCallback finishCallback) throws RemoteException {
                t.apply();
                finishCallback.onTransitionFinished(null /* wct */, null /* sct */);
            }
        }, targetContext.getIApplicationThread(), "testRemote");
        ActivityOptions opts = ActivityOptions.makeRemoteTransition(someRemote);
        final WaitEnterAnimActivity baseActivity;

        final UiAutomation uiAutomation = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity("android.permission.MANAGE_ACTIVITY_TASKS",
                "android.permission.CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS");
        final WindowOrganizer windowOrganizer = new WindowOrganizer();
        final IApplicationThread[] foundThread = new IApplicationThread[]{null};
        final boolean[] requested = new boolean[]{false};
        try {
            ITransitionPlayer transitionPlayer =
                    new ITransitionPlayer.Stub() {
                        @Override
                        public void onTransitionReady(
                                IBinder transitionToken,
                                TransitionInfo info,
                                SurfaceControl.Transaction t,
                                SurfaceControl.Transaction finishT) {
                            t.apply();
                            finishT.apply();
                            windowOrganizer.finishTransition(transitionToken, null /* wct */);
                        }

                        @Override
                        public void requestStartTransition(
                                IBinder transitionToken, TransitionRequestInfo request) {
                            RemoteTransition remoteTransition = request.getRemoteTransition();
                            if (remoteTransition != null) {
                                foundThread[0] = remoteTransition.getAppThread();
                                requested[0] = true;
                            }
                            windowOrganizer.startTransition(transitionToken, null /* wct */);
                        }

                        @Override
                        public void addStartingWindow(StartingWindowInfo info) {}

                        @Override
                        public void removeStartingWindow(StartingWindowRemovalInfo removalInfo) {}

                        @Override
                        public void copySplashScreenView(int taskId) {}

                        @Override
                        public void onAppSplashScreenViewRemoved(int taskId) {}

                        @Override
                        public void onImeDrawnOnTask(int taskId) {}

                        @Override
                        public void requestWindowingLayerChange(
                                IBinder transitionToken,
                                ActivityManager.RunningTaskInfo taskInfo,
                                TransitionRequestInfo.WindowingLayerChange change,
                                IWindowingLayerChangeCallback callback) {}
                    };
            windowOrganizer.registerTransitionPlayer(transitionPlayer);
            try {
                baseActivity = (WaitEnterAnimActivity)
                        getInstrumentation().startActivitySync(baseIntent, opts.toBundle());
                assertTrue(waitUntil(() -> (baseActivity.mAnimComplete && requested[0])));
            } finally {
                windowOrganizer.unregisterTransitionPlayer(transitionPlayer);
            }
            assertNull(foundThread[0]);
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    @AsbSecurityTest(cveBugId = 289549315)
    @Test
    public void testActivityManager_backupAgentCreated_rejectIfCallerUidNotEqualsPackageUid()
            throws Exception {
        SecurityException securityException = null;
        Exception unexpectedException = null;
        try {
            final Object iam = ActivityManager.class.getDeclaredMethod("getService").invoke(null);
            Class.forName("android.app.IActivityManager").getDeclaredMethod("backupAgentCreated",
                            String.class, IBinder.class, int.class)
                    .invoke(iam, /* agentPackageName*/ "android", /* agent */ null, /* userId */ 0);
        } catch (SecurityException e) {
            securityException = e;
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof SecurityException) {
                securityException = (SecurityException) e.getCause();
            } else {
                unexpectedException = e;
            }
        } catch (Exception e) {
            unexpectedException = e;
        }
        if (unexpectedException != null) {
            Log.w("ActivityManagerTest", "Unexpected exception", unexpectedException);
            fail(
                    "ActivityManagerService.backupAgentCreated() API should have thrown"
                            + " SecurityException when invoked from process with uid not matching"
                            + " target package uid.");
        }

        assertNotNull(
                "Expected SecurityException when caller's uid doesn't match package uid",
                securityException);
        assertEquals(
                "android does not belong to uid " + Process.myUid(),
                securityException.getMessage());
    }

    @AsbSecurityTest(cveBugId = 308138385)
    @RequiresFlagsEnabled(com.android.server.am.Flags.FLAG_SERVICE_CHECK_CALLING_PKG)
    @Test
    public void testActivityManager_startService_rejectIfCallerUidNotEqualsPackageUid()
            throws Exception {
        SecurityException securityException = null;
        Exception unexpectedException = null;
        try {
            final Object iam = ActivityManager.class.getDeclaredMethod("getService").invoke(null);
            Class.forName("android.app.IActivityManager")
                    .getDeclaredMethod(
                            "startService",
                            Class.forName("android.app.IApplicationThread"),
                            Intent.class,
                            String.class,
                            boolean.class,
                            String.class,
                            String.class,
                            int.class)
                    .invoke(
                            iam,
                            /* caller= */ null,
                            /* service= */ null,
                            /* resolvedType= */ null,
                            /* requireForeground= */ false,
                            /* callingPackage= */ "android",
                            /* callingFeatureId= */ null,
                            /* userId= */ 0);
        } catch (SecurityException e) {
            securityException = e;
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof SecurityException) {
                securityException = (SecurityException) e.getCause();
            } else {
                unexpectedException = e;
            }
        } catch (Exception e) {
            unexpectedException = e;
        }
        if (unexpectedException != null) {
            Log.w("ActivityManagerTest", "Unexpected exception", unexpectedException);
            fail(
                    "ActivityManagerService.startService() API should have thrown SecurityException"
                        + " when invoked from process with uid not matching target package uid.");
        }

        assertNotNull(
                "Expected SecurityException when caller's uid doesn't match package uid",
                securityException);
        assertEquals(
                "android does not belong to uid " + Process.myUid(),
                securityException.getMessage());
    }

    @AsbSecurityTest(cveBugId = 308138385)
    @RequiresFlagsEnabled(com.android.server.am.Flags.FLAG_SERVICE_CHECK_CALLING_PKG)
    @Test
    public void testActivityManager_bindService_rejectIfCallerUidNotEqualsPackageUid()
            throws Exception {
        SecurityException securityException = null;
        Exception unexpectedException = null;
        try {
            final Object iam = ActivityManager.class.getDeclaredMethod("getService").invoke(null);
            Class.forName("android.app.IActivityManager")
                    .getDeclaredMethod(
                            "bindService",
                            Class.forName("android.app.IApplicationThread"),
                            IBinder.class,
                            Intent.class,
                            String.class,
                            Class.forName("android.app.IServiceConnection"),
                            long.class,
                            String.class,
                            int.class)
                    .invoke(
                            iam,
                            /* caller= */ null,
                            /* token= */ null,
                            /* service= */ null,
                            /* resolvedType= */ null,
                            /* connection= */ null,
                            /* flags= */ 0,
                            /* callingPackage= */ "android",
                            /* userId= */ 0);
        } catch (SecurityException e) {
            securityException = e;
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof SecurityException) {
                securityException = (SecurityException) e.getCause();
            } else {
                unexpectedException = e;
            }
        } catch (Exception e) {
            unexpectedException = e;
        }
        if (unexpectedException != null) {
            Log.w("ActivityManagerTest", "Unexpected exception", unexpectedException);
            fail(
                    "ActivityManagerService.bindService() API should have thrown SecurityException"
                        + " when invoked from process with uid not matching target package uid.");
        }

        assertNotNull(
                "Expected SecurityException when caller's uid doesn't match package uid",
                securityException);
        assertEquals(
                "android does not belong to uid " + Process.myUid(),
                securityException.getMessage());
    }

    @AsbSecurityTest(cveBugId = 308138385)
    @RequiresFlagsEnabled(com.android.server.am.Flags.FLAG_SERVICE_CHECK_CALLING_PKG)
    @Test
    public void testActivityManager_peekService_rejectIfCallerUidNotEqualsPackageUid()
            throws Exception {
        SecurityException securityException = null;
        Exception unexpectedException = null;
        try {
            final Object iam = ActivityManager.class.getDeclaredMethod("getService").invoke(null);
            Class.forName("android.app.IActivityManager")
                    .getDeclaredMethod("peekService", Intent.class, String.class, String.class)
                    .invoke(
                            iam,
                            /* service= */ null,
                            /* resolvedType= */ null,
                            /* callingPackage= */ "android");
        } catch (SecurityException e) {
            securityException = e;
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof SecurityException) {
                securityException = (SecurityException) e.getCause();
            } else {
                unexpectedException = e;
            }
        } catch (Exception e) {
            unexpectedException = e;
        }
        if (unexpectedException != null) {
            Log.w("ActivityManagerTest", "Unexpected exception", unexpectedException);
            fail(
                    "ActivityManagerService.peekService() API should have thrown SecurityException"
                        + " when invoked from process with uid not matching target package uid.");
        }

        assertNotNull("Expected SecurityException when caller's uid doesn't match package uid",
                securityException);
        assertEquals("android does not belong to uid " + Process.myUid(),
                securityException.getMessage());
    }

    /**
     * Run ActivityManager.getHistoricalProcessExitReasons once, return the time spent on it.
     */
    private long measureGetHistoricalProcessExitReasons(ActivityManager am, String pkg) {
        final long start = System.nanoTime();
        try {
            am.getHistoricalProcessExitReasons(pkg, 0, 0);
        } catch (Exception e) {
        }
        return System.nanoTime() - start;
    }

    static final class UidImportanceObserver implements ActivityManager.OnUidImportanceListener {

        private boolean mObservedNonOwned = false;
        private int mMyUid;

        UidImportanceObserver() {
            mMyUid = UserHandle.getUserId(Process.myUid());
        }

        public void onUidImportance(int uid, int importance) {
            Log.i("ActivityManagerTestObserver", "Observing change for "
                    + uid + " by user " + UserHandle.getUserId(uid));
            if (UserHandle.getUserId(uid) != mMyUid) {
                mObservedNonOwned = true;
            }
        }

        public boolean didObserverOtherUser() {
            return this.mObservedNonOwned;
        }
    }

    private boolean waitUntil(Callable<Boolean> test) throws Exception {
        long timeoutMs = 2000;
        final long timeout = System.currentTimeMillis() + timeoutMs;
        while (!test.call()) {
            final long waitMs = timeout - System.currentTimeMillis();
            if (waitMs <= 0) break;
            try {
                wait(timeoutMs);
            } catch (InterruptedException e) {
                // retry
            }
        }
        return test.call();
    }

    public static class WaitEnterAnimActivity extends Activity {
        public boolean mAnimComplete = false;

        @Override
        public void onEnterAnimationComplete() {
            mAnimComplete = true;
        }
    }
}
