/*
 * Copyright (C) 2015 The Android Open Source Project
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
package android.service.dreams.cts;

import static android.app.WindowConfiguration.ACTIVITY_TYPE_DREAM;
import static android.app.WindowConfiguration.ACTIVITY_TYPE_STANDARD;
import static android.app.WindowConfiguration.WINDOWING_MODE_PINNED;
import static android.server.wm.CliIntentExtra.extraString;
import static android.server.wm.app.Components.PIP_ACTIVITY;
import static android.server.wm.app.Components.PipActivity.EXTRA_ENTER_PIP_ON_PAUSE;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.app.KeyguardManager;
import android.app.dream.cts.app.IControlledDream;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.RemoteException;
import android.os.SystemClock;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.platform.test.flag.junit.SetFlagsRule;
import android.server.wm.ActivityManagerTestBase;
import android.server.wm.DreamCoordinator;
import android.server.wm.LockScreenSession;
import android.server.wm.app.Components;
import android.service.dreams.DreamService;
import android.view.ActionMode;
import android.view.Display;
import android.view.KeyEvent;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Build/Install/Run: atest CtsDreamsTestCases:DreamServiceTest */
@RunWith(AndroidJUnit4.class)
public class DreamServiceTest extends ActivityManagerTestBase {
    private static final int TIMEOUT_MS = 30_000;
    private static final int ATTEMPT_TIMEOUT_MS = 5_000;
    private static final int EXTENDED_ATTEMPT_TIMEOUT_MS = 15_000;
    private static final String DREAM_APP_PACKAGE_NAME = "android.app.dream.cts.app";
    private static final String DREAM_SERVICE_COMPONENT =
            DREAM_APP_PACKAGE_NAME + "/.SeparateProcessDreamService";
    private static final String CONTROLLED_DREAM_SERVICE_COMPONENT =
            DREAM_APP_PACKAGE_NAME + "/.ControlledTestDreamService";

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private final DreamCoordinator mDreamCoordinator = new DreamCoordinator(mContext);

    /**
     * A simple {@link BroadcastReceiver} implementation that counts down a {@link CountDownLatch}
     * when a matching message is received
     */
    static final class DreamBroadcastReceiver extends BroadcastReceiver {
        final CountDownLatch mLatch;

        DreamBroadcastReceiver(CountDownLatch latch) {
            mLatch = latch;
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            mLatch.countDown();
        }
    }

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        mDreamCoordinator.stopDream();
        mWmState.waitForKeyguardGone();
        mWmState.waitForDreamGone();
        mDreamCoordinator.waitForNotDreaming(TIMEOUT_MS);
        mWmState.waitForHomeActivityVisible();
        mWmState.waitForAppTransitionIdleOnDisplay(Display.DEFAULT_DISPLAY);
        mDreamCoordinator.setup();
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
    }

    @After
    public void tearDown() {
        try {
            mDreamCoordinator.stopDream();
            mDreamCoordinator.waitForNotDreaming(TIMEOUT_MS);
            mWmState.waitForDreamGone();
        } finally {
            mDreamCoordinator.restoreDefaults();
            stopTestPackage(DREAM_APP_PACKAGE_NAME);
            Components.forceStopPackage();
            mWmState.waitForAppTransitionIdleOnDisplay(Display.DEFAULT_DISPLAY);
        }
    }

    @Test
    public void testOnWindowStartingActionMode() {
        DreamService dreamService = new DreamService();

        ActionMode actionMode = dreamService.onWindowStartingActionMode(null);

        assertEquals(actionMode, null);
    }

    @Test
    public void testOnWindowStartingActionModeTyped() {
        DreamService dreamService = new DreamService();

        ActionMode actionMode =
                dreamService.onWindowStartingActionMode(null, ActionMode.TYPE_FLOATING);

        assertEquals(actionMode, null);
    }

    @Test
    public void testDreamInSeparateProcess() {
        assumeFalse(
                mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));

        final ComponentName dreamService =
                ComponentName.unflattenFromString(DREAM_SERVICE_COMPONENT);
        final ComponentName dreamActivity = mDreamCoordinator.setActiveDream(dreamService);

        startDreamAndVerifyResumed(dreamActivity);
    }

    @Test
    public void testMetadataParsing() throws PackageManager.NameNotFoundException {
        final String dreamComponent = DREAM_APP_PACKAGE_NAME + "/.TestDreamService";
        final String testSettingsActivity = DREAM_APP_PACKAGE_NAME + "/.TestDreamSettingsActivity";
        final DreamService.DreamMetadata metadata = getDreamMetadata(dreamComponent);

        assertThat(metadata.settingsActivity)
                .isEqualTo(ComponentName.unflattenFromString(testSettingsActivity));
        assertThat(metadata.showComplications).isFalse();
        assertThat(metadata.dreamCategory).isEqualTo(DreamService.DREAM_CATEGORY_HOME_PANEL);
        assertThat(metadata.userSelectable).isTrue();
    }

    @Test
    public void testMetadataParsing_userSelectableDisabled()
            throws PackageManager.NameNotFoundException {
        final String testDreamClassName =
                DREAM_APP_PACKAGE_NAME + "/.TestDreamServiceUserSelectableDisabled";
        final DreamService.DreamMetadata metadata = getDreamMetadata(testDreamClassName);

        assertThat(metadata.userSelectable).isFalse();
    }

    @Test
    public void testMetadataParsing_invalidSettingsActivity()
            throws PackageManager.NameNotFoundException {
        final String dreamComponent =
                DREAM_APP_PACKAGE_NAME + "/.TestDreamServiceWithInvalidSettings";
        final DreamService.DreamMetadata metadata = getDreamMetadata(dreamComponent);

        assertThat(metadata.settingsActivity).isNull();
        assertThat(metadata.dreamCategory).isEqualTo(DreamService.DREAM_CATEGORY_DEFAULT);
    }

    @Test
    public void testMetadataParsing_nonexistentSettingsActivity()
            throws PackageManager.NameNotFoundException {
        final String testDreamClassName =
                DREAM_APP_PACKAGE_NAME + "/.TestDreamServiceWithNonexistentSettings";
        final DreamService.DreamMetadata metadata = getDreamMetadata(testDreamClassName);

        assertThat(metadata.settingsActivity).isNull();
        assertThat(metadata.dreamCategory).isEqualTo(DreamService.DREAM_CATEGORY_DEFAULT);
    }

    @Test
    public void testMetadataParsing_noPackage_nonexistentSettingsActivity()
            throws PackageManager.NameNotFoundException {
        final String testDreamClassName =
                DREAM_APP_PACKAGE_NAME + "/.TestDreamServiceNoPackageNonexistentSettings";
        final DreamService.DreamMetadata metadata = getDreamMetadata(testDreamClassName);

        assertThat(metadata.settingsActivity).isNull();
        assertThat(metadata.dreamCategory).isEqualTo(DreamService.DREAM_CATEGORY_DEFAULT);
    }

    private DreamService.DreamMetadata getDreamMetadata(String dreamComponent)
            throws PackageManager.NameNotFoundException {
        final ServiceInfo si =
                mContext.getPackageManager()
                        .getServiceInfo(
                                ComponentName.unflattenFromString(dreamComponent),
                                PackageManager.ComponentInfoFlags.of(PackageManager.GET_META_DATA));
        return DreamService.getDreamMetadata(mContext, si);
    }

    @Test
    public void testDreamServiceOnDestroyCallback() throws InterruptedException {
        assumeFalse(
                mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));

        final ComponentName dreamService =
                ComponentName.unflattenFromString(DREAM_SERVICE_COMPONENT);
        final ComponentName dreamActivity = mDreamCoordinator.setActiveDream(dreamService);

        startDreamAndVerifyResumed(dreamActivity);

        // Listen for the dream to end
        final CountDownLatch countDownLatch = new CountDownLatch(1);
        final BroadcastReceiver receiver = new DreamBroadcastReceiver(countDownLatch);
        mContext.registerReceiver(receiver, new IntentFilter(Intent.ACTION_DREAMING_STOPPED));
        try {
            removeRootTasksWithDreamTypeActivity();
            assertThat(countDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            mContext.unregisterReceiver(receiver);
        }

        assertFalse("DreamService is still dreaming", mDreamCoordinator.isDreaming());
    }

    @Test
    public void testDreamDoesNotForcePictureInPicture() {
        assumeTrue(supportsPip());

        // Launch a PIP activity
        launchActivity(PIP_ACTIVITY, extraString(EXTRA_ENTER_PIP_ON_PAUSE, "true"));

        // Asserts that the pinned stack does not exist.
        mWmState.assertDoesNotContainStack(
                "Must not contain pinned stack.", WINDOWING_MODE_PINNED, ACTIVITY_TYPE_STANDARD);

        final ComponentName dreamService =
                ComponentName.unflattenFromString(DREAM_SERVICE_COMPONENT);
        final ComponentName dreamActivity = mDreamCoordinator.setActiveDream(dreamService);
        startDreamAndVerifyResumed(dreamActivity);

        // Asserts that the pinned stack does not exist.
        mWmState.assertDoesNotContainStack(
                "Must not contain pinned stack.", WINDOWING_MODE_PINNED, ACTIVITY_TYPE_STANDARD);
    }

    private ControlledDreamSession startControlledDream(boolean interactive)
            throws RemoteException, InterruptedException {
        final ComponentName dreamComponent =
                ComponentName.unflattenFromString(CONTROLLED_DREAM_SERVICE_COMPONENT);
        final ComponentName dreamActivity = mDreamCoordinator.getDreamActivityName(dreamComponent);

        boolean started = false;
        long startTime = System.currentTimeMillis();
        ControlledDreamSession dreamSession = null;

        while (System.currentTimeMillis() - startTime < TIMEOUT_MS) {
            try {
                mDreamCoordinator.waitForNotDreaming(ATTEMPT_TIMEOUT_MS);
                removeRootTasksWithDreamTypeActivity();
                dreamSession =
                        new ControlledDreamSession(mContext, dreamComponent, mDreamCoordinator);
                final IControlledDream dream = dreamSession.start();
                dream.setInteractive(interactive);
                waitAndAssertResumedActivity(dreamActivity, "Dream activity should be resumed");
                dreamSession.awaitLifecycle(
                        ControlledDreamSession.DREAM_LIFECYCLE_ON_FOCUS_GAINED,
                        EXTENDED_ATTEMPT_TIMEOUT_MS / 1000);
                started = true;
                break; // Success!
            } catch (AssertionError | InterruptedException e) {
                // Failed attempt
                if (dreamSession != null) {
                    dreamSession.stop();
                }
                mDreamCoordinator.stopDream();
            }
        }
        assertTrue("Failed to start controlled dream and gain focus", started);
        return dreamSession;
    }

    /**
     * Validates that pressing a confirm key when dreaming over an insecure keyguard wakes and
     * dismisses the keyguard.
     */
    @Test
    public void testKeyHandling_InsecureKeyguardDismissesOnConfirmKey()
            throws RemoteException, InterruptedException {
        try (LockScreenSession lockScreenSession = setupInsecureKeyguard()) {
            final ControlledDreamSession dreamSession =
                    startControlledDream(/* interactive= */ false);

            injectKey(KeyEvent.KEYCODE_SPACE, false, true);

            dreamSession.awaitLifecycle(ControlledDreamSession.DREAM_LIFECYCLE_ON_WAKEUP);

            // Assert keyguard is gone
            mWmState.waitAndAssertKeyguardGone();
            dreamSession.stop();
        }
    }

    /**
     * Checks that dismissing a dream from confirm key over a secure keyguard prompts the bouncer.
     */
    @Test
    public void testKeyHandling_SecureKeyguardConfirmKeyPromptsBouncer()
            throws InterruptedException, RemoteException {
        try (LockScreenSession lockScreenSession = setupSecureKeyguard()) {
            final ControlledDreamSession dreamSession =
                    startControlledDream(/* interactive= */ false);

            // Confirm and enter credentials
            injectKey(KeyEvent.KEYCODE_SPACE, true, true);
            // Ensure keyguard is still visible
            mWmState.waitAndAssertKeyguardShowingAndOccluded();
            lockScreenSession.enterLockCredentialAndConfirm();

            mWmState.waitForHomeActivityVisible();
            mWmState.waitForKeyguardGone();
            mWmState.waitForAppTransitionIdleOnDisplay(Display.DEFAULT_DISPLAY);

            dreamSession.stop();
            // Explicitly call gotoKeyguard to force a synchronous keyguard state transition before
            // close() cleanup, avoiding test flakiness
            lockScreenSession.gotoKeyguard();
        }
    }

    /**
     * Checks that interactive dreams are given priority on consuming keys and no action is taken in
     * the case a confirm key is consumed.
     */
    @Test
    public void testKeyHandling_InteractiveDreamConsumesConfirmNoWakeup()
            throws InterruptedException, RemoteException {
        try (LockScreenSession lockScreenSession = setupSecureKeyguard()) {

            // Start the dream session
            final ControlledDreamSession dreamSession =
                    startControlledDream(/* interactive= */ true);
            final IControlledDream dream = dreamSession.getControlledDream();

            // Add space bar as a consumed key
            dream.setConsumedKeys(new int[] {KeyEvent.KEYCODE_SPACE});

            // Dispatch confirm key
            injectKey(KeyEvent.KEYCODE_SPACE, true, true);

            // Assert that the device is still dreaming
            assertThat(mDreamCoordinator.isDreaming()).isTrue();

            dreamSession.stop();
            // Explicitly call gotoKeyguard to force a synchronous keyguard state transition before
            // close() cleanup, avoiding test flakiness
            lockScreenSession.gotoKeyguard();
        }
    }

    /**
     * Checks that pressing a confirm key over an interactive dream that doesn't consume the key
     * causes the bouncer to show.
     */
    @Test
    public void testKeyHandling_InteractiveDreamDoesNotConsumeConfirmPromptsBouncer()
            throws InterruptedException, RemoteException {
        try (LockScreenSession lockScreenSession = setupSecureKeyguard()) {

            // Start the dream session
            final ControlledDreamSession dreamSession =
                    startControlledDream(/* interactive= */ true);

            // Confirm and enter credentials
            injectKey(KeyEvent.KEYCODE_SPACE, true, true);

            // Ensure keyguard is still visible
            mWmState.waitAndAssertKeyguardShowingAndOccluded();
            lockScreenSession.enterLockCredentialAndConfirm();

            mWmState.waitForHomeActivityVisible();
            mWmState.waitForKeyguardGone();
            mWmState.waitForAppTransitionIdleOnDisplay(Display.DEFAULT_DISPLAY);

            dreamSession.stop();
            // Explicitly call gotoKeyguard to force a synchronous keyguard state transition before
            // close() cleanup, avoiding test flakiness
            lockScreenSession.gotoKeyguard();
        }
    }

    /**
     * Creates a new {@link LockScreenSession}.
     *
     * <p>The caller must manage the returned instance within a try-with-resources block in the test
     * method to ensure {@link AutoCloseable#close} cleans up the session at the end of the test.
     * Placing try-with-resources inside this helper would cause close() to run immediately before
     * the test executes.
     */
    private LockScreenSession setupSecureKeyguard() {
        assumeFalse(
                mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));
        assumeFalse(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK));
        final LockScreenSession lockScreenSession =
                new LockScreenSession(mInstrumentation, mWmState);

        lockScreenSession.setLockCredential();

        lockScreenSession.gotoKeyguard();
        mWmState.waitForKeyguardShowingAndNotOccluded();
        mWmState.assertKeyguardShowingAndNotOccluded();

        return lockScreenSession;
    }

    /**
     * Creates a new {@link LockScreenSession}.
     *
     * <p>The caller must manage the returned instance within a try-with-resources block in the test
     * method to ensure {@link AutoCloseable#close} cleans up the session at the end of the test.
     * Placing try-with-resources inside this helper would cause close() to run immediately before
     * the test executes.
     */
    private LockScreenSession setupInsecureKeyguard() {
        assumeTrue(supportsInsecureLock());
        waitForDeviceInsecure();
        final LockScreenSession lockScreenSession =
                new LockScreenSession(mInstrumentation, mWmState);

        lockScreenSession.gotoKeyguard();
        mWmState.waitForKeyguardShowingAndNotOccluded();
        mWmState.assertKeyguardShowingAndNotOccluded();

        return lockScreenSession;
    }

    private void waitForDeviceInsecure() {
        final KeyguardManager keyguardManager = mContext.getSystemService(KeyguardManager.class);
        if (keyguardManager == null) {
            return;
        }
        int retry = 0;
        while (keyguardManager.isKeyguardSecure() && retry++ < 50) {
            SystemClock.sleep(100);
        }
    }

    private void removeRootTasksWithDreamTypeActivity() {
        runWithShellPermission(
                () -> {
                    mAtm.removeRootTasksWithActivityTypes(new int[] {ACTIVITY_TYPE_DREAM});
                });
        waitForIdle();
        mWmState.waitForDreamGone();
    }

    private void startDreamAndVerifyResumed(ComponentName dreamActivity) {
        boolean started = false;
        long startTime = System.currentTimeMillis();

        while (System.currentTimeMillis() - startTime < TIMEOUT_MS) {
            try {
                mDreamCoordinator.waitForNotDreaming(ATTEMPT_TIMEOUT_MS);
                removeRootTasksWithDreamTypeActivity();
                mDreamCoordinator.startDream();
                waitAndAssertResumedActivity(
                        dreamActivity, "Dream activity should be the top resumed activity");
                started = true;
                break;
            } catch (AssertionError e) {
                // Wrong dream or didn't start in time
                mDreamCoordinator.stopDream();
                SystemClock.sleep(500); // Give it a moment to tear down
            }
        }
        assertTrue("Dream activity should be resumed", started);
    }
}
