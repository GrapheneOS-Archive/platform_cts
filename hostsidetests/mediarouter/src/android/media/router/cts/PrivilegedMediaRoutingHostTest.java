/*
 * Copyright 2026 The Android Open Source Project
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

package android.media.router.cts;

import static android.media.cts.MediaRouterTestConstants.PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS;
import static android.media.cts.MediaRouterTestConstants.PRIVILEGED_ROUTING_PROVIDER_APK;
import static android.media.cts.MediaRouterTestConstants.PRIVILEGED_ROUTING_PROVIDER_PACKAGE;

import static com.google.common.truth.Truth.assertThat;

import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresDevice;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.host.HostFlagsValueProvider;

import com.android.media.flags.Flags;
import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.invoker.TestInformation;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.AfterClassWithInfo;
import com.android.tradefed.testtype.junit4.BeforeClassWithInfo;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileNotFoundException;

/**
 * Host-side test for privileged routing.
 *
 * <p>This test class verifies correct privileged media routing behavior, assuming all required
 * permissions are held. For permission enforcement tests, see {@link
 * PrivilegedMediaRoutingPermissionHostTest}.
 */
@RunWith(DeviceJUnit4ClassRunner.class)
public class PrivilegedMediaRoutingHostTest extends BaseMediaRouter2HostSideTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            HostFlagsValueProvider.createCheckFlagsRule(this::getDevice, this.getClass());

    /** Class level test initialization. */
    @BeforeClassWithInfo
    public static void installApps(TestInformation testInfo)
            throws DeviceNotAvailableException, FileNotFoundException {
        installTestApp(testInfo, PRIVILEGED_ROUTING_PROVIDER_APK);
    }

    /** Class level test cleanup. */
    @AfterClassWithInfo
    public static void uninstallApps(TestInformation testInfo) throws DeviceNotAvailableException {
        ITestDevice device = testInfo.getDevice();
        device.uninstallPackage(PRIVILEGED_ROUTING_PROVIDER_PACKAGE);
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void requestScan_discoversRoutes() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "requestScan_discoversRoutes");
        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void cancelScanRequest_stopsRouteDiscovery() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "cancelScanRequest_stopsRouteDiscovery");
        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void requestScan_routeWithNonOverlappingRoutingTypes_doesNotShowUp() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "requestScan_routeWithNonOverlappingRoutingTypes_doesNotShowUp");
        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void requestScan_twoRoutesWithMatchingType_routesShowUp() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "requestScan_twoRoutesWithMatchingType_routesShowUp");
        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void transferTo_withAudioProjectionRoute_transfersSuccessfully() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "transferTo_withAudioProjectionRoute_transfersSuccessfully");
        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void transferTo_withNonTransferableRoute_fails() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "transferTo_withNonTransferableRoute_fails");

        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void selectRoute_withSelectableRoute_selectsSuccessfully() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "selectRoute_withSelectableRoute_selectsSuccessfully");

        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void selectRoute_withNonSelectableRoute_fails() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "selectRoute_withNonSelectableRoute_fails");

        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void releaseController_releasesSession() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "releaseController_releasesSession");

        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void transferToPreviousRoute_releasesSession() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "transferToPreviousRoute_releasesSession");

        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void releaseSessionByProvider_releasesSession() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "releaseSessionByProvider_releasesSession");

        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void systemProxyRouter_cannotSeeAppProjectionRoute() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "systemProxyRouter_cannotSeeAppProjectionRoute");

        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void createRoutingSession_withDisplayExtensionRoute_createsSeparateSession()
            throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "createRoutingSession_withDisplayExtensionRoute_createsSeparateSession");

        assertThat(result).isTrue();
    }

    @Test
    @AppModeFull
    @RequiresDevice
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    public void stopScan_doesNotReleaseDisplayExtensionSession() throws Exception {
        var result =
                runDeviceTests(
                        PRIVILEGED_ROUTING_PROVIDER_PACKAGE,
                        PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS,
                        "stopScan_doesNotReleaseDisplayExtensionSession");

        assertThat(result).isTrue();
    }
}
