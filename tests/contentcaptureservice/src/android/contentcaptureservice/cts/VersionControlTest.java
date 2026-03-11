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

package android.contentcaptureservice.cts;

import static android.contentcaptureservice.cts.Helper.EXTRA_VERIFY_RESULT;
import static android.contentcaptureservice.cts.Helper.MY_PACKAGE;
import static android.contentcaptureservice.cts.Helper.componentNameFor;
import static android.contentcaptureservice.cts.Helper.sContext;

import static com.google.common.truth.Truth.assertThat;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.os.SystemClock;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.contentcapture.ContentCaptureService;
import android.view.contentcapture.ContentCaptureSession;
import android.view.contentcapture.flags.Flags;

import androidx.annotation.NonNull;
import androidx.test.rule.ServiceTestRule;

import com.android.compatibility.common.util.BlockingBroadcastReceiver;

import org.junit.Rule;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/** Tests for {@link ContentCaptureService#setContentCaptureVersions(Map, Map)}. */
@AppModeFull(reason = "BlankWithTitleActivityTest is enough")
@RequiresFlagsEnabled(Flags.FLAG_CCAPI_NEXT_ENABLED)
public class VersionControlTest extends AbstractContentCaptureIntegrationActivityLessTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    public final ServiceTestRule mServiceRule = new ServiceTestRule();

    @Test
    public void testVersion1Enabled_Version2Disabled() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_1);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        assertVersions(service, true, false);
    }

    @Test
    public void testVersion1Disabled_Version2Enabled() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        assertVersions(service, false, true);
    }

    @Test
    public void testComponentOverridePriority() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_1);
        Map<ComponentName, Integer> activityVersions = new HashMap<>();
        activityVersions.put(
                componentNameFor(OutOfProcessActivity.class), ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(packageVersions, activityVersions);
        // V2 should override V1 on Component
        assertVersions(service, false, true);
    }

    @Test
    public void testResolution_PackageV2_ActivityV1() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        Map<ComponentName, Integer> activityVersions = new HashMap<>();
        activityVersions.put(
                componentNameFor(OutOfProcessActivity.class), ContentCaptureSession.VERSION_1);
        final CtsContentCaptureService service = enableService(packageVersions, activityVersions);
        // V1 should override V2 on Component
        assertVersions(service, true, false);
    }

    @Test
    public void testResolution_PackageUnmapped_ActivityV2() throws Exception {
        Map<ComponentName, Integer> activityVersions = new HashMap<>();
        activityVersions.put(
                componentNameFor(OutOfProcessActivity.class), ContentCaptureSession.VERSION_2);
        final CtsContentCaptureService service = enableService(null, activityVersions);
        assertVersions(service, false, true);
    }

    @Test
    public void testResolution_Unmapped() throws Exception {
        // Neither package nor activity mapped. Should fall back to Global Default (VERSION_1)
        final CtsContentCaptureService service =
                enableService((Map<String, Integer>) null, (Map<ComponentName, Integer>) null);
        assertVersions(service, true, false);
    }

    @Test
    public void testRinseAndRepeat() throws Exception {
        Map<String, Integer> packageVersions = new HashMap<>();
        packageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_1);
        final CtsContentCaptureService service = enableService(packageVersions, null);
        assertVersions(service, true, false);

        // Update to V2
        Map<String, Integer> newPackageVersions = new HashMap<>();
        newPackageVersions.put(MY_PACKAGE, ContentCaptureSession.VERSION_2);
        service.setContentCaptureVersions(newPackageVersions, null);
        // Short sleep to allow update to propagate to system server
        android.os.SystemClock.sleep(250);
        assertVersions(service, false, true);

        // Set unmapped while process stays alive
        service.setContentCaptureVersions(null, null);
        android.os.SystemClock.sleep(250);
        assertVersions(service, true, false);
    }

    private void assertVersions(
            @NonNull CtsContentCaptureService service, boolean expectV1, boolean expectV2) {
        final String actionActivityFinish = "ACTION_ACTIVITY_FINISH_" + SystemClock.uptimeMillis();
        final BlockingBroadcastReceiver receiver =
                new BlockingBroadcastReceiver(sContext, actionActivityFinish);
        receiver.register();

        final PendingIntent pendingIntent =
                PendingIntent.getBroadcast(
                        sContext,
                        0,
                        new Intent(actionActivityFinish).setPackage(sContext.getPackageName()),
                        PendingIntent.FLAG_MUTABLE);
        OutOfProcessActivity.launchOutOfProcessActivity(
                pendingIntent,
                OutOfProcessActivity.ACTION_CHECK_VERSION_AND_FINISH,
                OutOfProcessActivity.EXTRA_FINISH_BROADCAST);

        try {
            // Wait received result
            final Intent intent = receiver.awaitForBroadcast();
            assertThat(intent).isNotNull();

            String result = intent.getStringExtra(EXTRA_VERIFY_RESULT);
            assertThat(result).startsWith("V1:" + expectV1 + ",V2:" + expectV2);
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            // Must kill process, otherwise next call might fail because of the cached
            // CaptureOptions state in the application context
            service.setIgnoreOrphanSessionEvents(true); //
            OutOfProcessActivity.killOutOfProcessActivity();
            android.os.SystemClock.sleep(250); // Give it short time to self destruct
            // unregister receiver
            receiver.unregisterQuietly();
        }
    }
}
