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

package android.media.router.cts;

import static android.media.MediaRoute2Info.ROUTING_TYPE_AUDIO_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_AUDIO_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_DISPLAY_MIRRORING;
import static android.media.router.cts.PrivilegedRouteProviderService.AUDIO_PROJECTION_ROUTE;
import static android.media.router.cts.PrivilegedRouteProviderService.DISPLAY_MIRRORING_ROUTE;
import static android.media.router.cts.PrivilegedRouteProviderService.MULTI_TYPE_ROUTE;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import android.content.Context;
import android.media.MediaRoute2Info;
import android.media.MediaRouter2;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.PollingCheck;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Set;

/** Device-side test class for privileged routing. */
public class PrivilegedMediaRoutingDeviceTest {

    private Context mContext;
    private final MediaRouter2.RouteCallback mCallback = new MediaRouter2.RouteCallback() {};
    private PrivilegedMediaRoutingTestsUtils.ScanState mScanState;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        assertWithMessage("Service is running before the test started.")
                .that(PrivilegedRouteProviderService.getInstance())
                .isNull();
    }

    @After
    public void tearDown() {
        PrivilegedMediaRoutingTestsUtils.cleanup(mScanState, mCallback);
        mScanState = null;
        PollingCheck.waitFor(
                PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS,
                () -> PrivilegedRouteProviderService.getInstance() == null);
    }

    @Test
    public void requestScan_discoversRoutes() {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext, mCallback, /* registerDiscoveryPreference= */ false);

        mScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE, DISPLAY_MIRRORING_ROUTE));

        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mScanState.proxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION, ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ true);
        assertThat(discoveredRoutes).hasSize(2);
    }

    @Test
    public void cancelScanRequest_stopsRouteDiscovery() {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext, mCallback, /* registerDiscoveryPreference= */ false);
        mScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE, DISPLAY_MIRRORING_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mScanState.proxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION, ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ true);
        assertThat(discoveredRoutes).hasSize(2);
        MediaRouter2 proxyRouter = mScanState.proxyRouter;

        PrivilegedMediaRoutingTestsUtils.cleanup(mScanState, mCallback);

        mScanState = null;
        PollingCheck.waitFor(
                PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS,
                () -> proxyRouter.getRoutes().stream().noneMatch(this::isPrivilegedRoute));
    }

    @Test
    public void requestScan_routeWithNonOverlappingRoutingTypes_doesNotShowUp() {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mCallback,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));

        mScanState.service.notifyRoutes(List.of(DISPLAY_MIRRORING_ROUTE));

        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mScanState.proxyRouter,
                        Set.of(ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ false);
        assertThat(discoveredRoutes).isEmpty();
    }

    @Test
    public void requestScan_routeWithRoutingTypesOverlap_showsUp() {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mCallback,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));

        mScanState.service.notifyRoutes(List.of(MULTI_TYPE_ROUTE));

        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mScanState.proxyRouter,
                        Set.of(MULTI_TYPE_ROUTE.getName().toString()),
                        /* throwIfNotFound= */ true);
        assertThat(discoveredRoutes).hasSize(1);
        var discoveredRoute = discoveredRoutes.stream().findFirst();
        assertThat(discoveredRoute.get().getName()).isEqualTo(MULTI_TYPE_ROUTE.getName());
        assertThat(discoveredRoute.get().getSupportedRoutingTypes())
                .containsExactly(ROUTING_TYPE_AUDIO_PROJECTION);
    }

    private boolean isPrivilegedRoute(MediaRoute2Info route) {
        var supportedRoutingTypes = route.getSupportedRoutingTypes();
        return !supportedRoutingTypes.contains(MediaRoute2Info.ROUTING_TYPE_REMOTE)
                || supportedRoutingTypes.size() > 1;
    }
}
