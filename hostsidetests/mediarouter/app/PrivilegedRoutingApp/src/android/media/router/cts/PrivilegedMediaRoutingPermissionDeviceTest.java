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

import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_AUDIO_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_DISPLAY_MIRRORING;
import static android.media.router.cts.PrivilegedRouteProviderService.AUDIO_PROJECTION_ROUTE;
import static android.media.router.cts.PrivilegedRouteProviderService.DISPLAY_MIRRORING_ROUTE;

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
import java.util.Objects;
import java.util.Set;

/** Device side test for privileged routing permission enforcement verification. */
public class PrivilegedMediaRoutingPermissionDeviceTest {

    /**
     * Amount of time we wait for the permissionless provider service to not come up.
     *
     * <p>We use a shorter time here intentionally. When we know the service shouldn't come up, we
     * don't wait the full {@link PrivilegedMediaRoutingTestsUtils#TIMEOUT_MS} that we use for other
     * operations in this test. There's a higher chance (but still low) chance the test will pass
     * when it shouldn't, but that makes the test considerably faster to run.
     */
    private static final long SHORT_WAIT_MS = 3000;

    private Context mContext;
    private MediaRouter2 mProxyRouter;
    private PrivilegedMediaRoutingTestsUtils.ScanState mScanState;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        mProxyRouter = MediaRouter2.getInstance(mContext, mContext.getPackageName());
        assertWithMessage("Service is running before the test started.")
                .that(PrivilegedRouteProviderService.getInstance())
                .isNull();
    }

    @After
    public void tearDown() {
        PrivilegedMediaRoutingTestsUtils.cleanup(mScanState, mProxyRouter);
        mScanState = null;
        PollingCheck.waitFor(
                PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS,
                () -> PrivilegedRouteProviderService.getInstance() == null);
    }

    @Test
    public void nonPrivilegedProvider_notWokenUpByProxyScanOnly() {
        MediaRouter2.ScanToken scanToken =
                mProxyRouter.requestScan(
                        new MediaRouter2.ScanRequest.Builder()
                                .setScreenOffScan(true)
                                .setRoutingTypes(
                                        Set.of(
                                                MediaRoute2Info.ROUTING_TYPE_AUDIO_PROJECTION,
                                                MediaRoute2Info.ROUTING_TYPE_DISPLAY_MIRRORING))
                                .build());

        PrivilegedRouteProviderService service =
                PollingCheck.waitFor(
                        SHORT_WAIT_MS,
                        /* supplier= */ PrivilegedRouteProviderService::getInstance,
                        /* condition */ Objects::nonNull);
        mProxyRouter.cancelScanRequest(scanToken);

        assertThat(service).isNull();
    }

    @Test
    public void notifyPrivilegedRoutes_withDiscoveryPreferences() {
        // A non-privileged provider will not be started by a scan request with no discovery
        // preferences (as per the test above). And so here we add route discovery preferences to
        // ensure it's started, and then we can call notifyRoutes with privileged routes, and check
        // that they are not made visible.
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mProxyRouter,
                        /* registerDiscoveryPreference= */ true,
                        Set.of(
                                MediaRoute2Info.ROUTING_TYPE_AUDIO_PROJECTION,
                                MediaRoute2Info.ROUTING_TYPE_DISPLAY_MIRRORING));

        mScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE, DISPLAY_MIRRORING_ROUTE));

        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION, ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ false);
        assertThat(discoveredRoutes).isEmpty();
    }
}
