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

import static android.media.MediaRoute2Info.ROUTING_TYPE_APP_PROJECTION;
import static android.media.MediaRoute2Info.ROUTING_TYPE_AUDIO_PROJECTION;
import static android.media.MediaRoute2Info.ROUTING_TYPE_DISPLAY_EXTENSION;
import static android.media.MediaRoute2Info.ROUTING_TYPE_DISPLAY_MIRRORING;
import static android.media.MediaRoute2Info.ROUTING_TYPE_DISPLAY_MIRRORING_AND_AUDIO_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_APP_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_AUDIO_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_DISPLAY_EXTENSION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_DISPLAY_MIRRORING;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_DISPLAY_MIRRORING_AND_AUDIO_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.performActionAndWaitForSystemControllerCondition;
import static android.media.router.cts.PrivilegedRouteProviderService.APP_PROJECTION_ROUTE;
import static android.media.router.cts.PrivilegedRouteProviderService.AUDIO_PROJECTION_ROUTE;
import static android.media.router.cts.PrivilegedRouteProviderService.DISPLAY_EXTENSION_ROUTE;
import static android.media.router.cts.PrivilegedRouteProviderService.DISPLAY_MIRRORING_AND_AUDIO_PROJECTION_ROUTE;
import static android.media.router.cts.PrivilegedRouteProviderService.DISPLAY_MIRRORING_ROUTE;
import static android.media.router.cts.PrivilegedRouteProviderService.MULTI_TYPE_ROUTE;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import android.content.Context;
import android.media.MediaRoute2Info;
import android.media.MediaRouter2;
import android.media.MediaRouter2.RoutingController;

import androidx.annotation.NonNull;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.PollingCheck;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/** Device-side test class for privileged routing. */
public class PrivilegedMediaRoutingDeviceTest {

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
    public void requestScan_discoversRoutes() {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(
                                ROUTING_TYPE_AUDIO_PROJECTION,
                                ROUTING_TYPE_DISPLAY_MIRRORING,
                                ROUTING_TYPE_DISPLAY_MIRRORING_AND_AUDIO_PROJECTION,
                                ROUTING_TYPE_DISPLAY_EXTENSION,
                                ROUTING_TYPE_APP_PROJECTION));

        mScanState.service.notifyRoutes(
                List.of(
                        AUDIO_PROJECTION_ROUTE,
                        DISPLAY_MIRRORING_ROUTE,
                        DISPLAY_MIRRORING_AND_AUDIO_PROJECTION_ROUTE,
                        DISPLAY_EXTENSION_ROUTE,
                        APP_PROJECTION_ROUTE));

        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(
                                ROUTE_NAME_AUDIO_PROJECTION,
                                ROUTE_NAME_DISPLAY_MIRRORING,
                                ROUTE_NAME_DISPLAY_MIRRORING_AND_AUDIO_PROJECTION,
                                ROUTE_NAME_DISPLAY_EXTENSION,
                                ROUTE_NAME_APP_PROJECTION),
                        /* throwIfNotFound= */ true);
        assertThat(discoveredRoutes).hasSize(5);
    }

    @Test
    public void cancelScanRequest_stopsRouteDiscovery() {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext, /* registerDiscoveryPreference= */ false);
        mScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE, DISPLAY_MIRRORING_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION, ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ true);
        assertThat(discoveredRoutes).hasSize(2);
        MediaRouter2 proxyRouter = mProxyRouter;

        PrivilegedMediaRoutingTestsUtils.cleanup(mScanState, mProxyRouter);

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
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));

        mScanState.service.notifyRoutes(List.of(DISPLAY_MIRRORING_ROUTE));

        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ false);
        assertThat(discoveredRoutes).isEmpty();
    }

    @Test
    public void requestScan_routeWithRoutingTypesOverlap_showsUp() {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));

        mScanState.service.notifyRoutes(List.of(MULTI_TYPE_ROUTE));

        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(MULTI_TYPE_ROUTE.getName().toString()),
                        /* throwIfNotFound= */ true);
        assertThat(discoveredRoutes).hasSize(1);
        var discoveredRoute = discoveredRoutes.stream().findFirst();
        assertThat(discoveredRoute.get().getName()).isEqualTo(MULTI_TYPE_ROUTE.getName());
        assertThat(discoveredRoute.get().getSupportedRoutingTypes())
                .containsExactly(ROUTING_TYPE_AUDIO_PROJECTION);
    }

    @Test
    public void transferTo_withAudioProjectionRoute_transfersSuccessfully() throws Exception {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));
        mScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();

        Runnable action = () -> mProxyRouter.transferTo(route);
        Predicate<RoutingController> condition =
                c -> c.getSelectedRoutes().stream().anyMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mProxyRouter,
                action,
                condition,
                "Timed out transferring to audio projection route");

        RoutingController systemController = mProxyRouter.getSystemController();
        assertThat(systemController.getSelectedRoutes()).hasSize(1);
        assertThat(systemController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());
        systemController.release();
    }

    @Test
    public void transferTo_withNonTransferableRoute_fails() throws Exception {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_DISPLAY_MIRRORING));
        mScanState.service.notifyRoutes(List.of(DISPLAY_MIRRORING_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        CountDownLatch latch = new CountDownLatch(1);
        final List<MediaRoute2Info> failedRoutes = new ArrayList<>();
        MediaRouter2.TransferCallback transferCallback =
                new MediaRouter2.TransferCallback() {
                    @Override
                    public void onTransferFailure(@NonNull MediaRoute2Info r) {
                        failedRoutes.add(r);
                        latch.countDown();
                    }
                };
        mProxyRouter.registerTransferCallback(Runnable::run, transferCallback);

        mProxyRouter.transferTo(route);

        latch.await(PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS, TimeUnit.MILLISECONDS);
        mProxyRouter.unregisterTransferCallback(transferCallback);
        assertThat(failedRoutes).hasSize(1);
        assertThat(failedRoutes.get(0).getId()).isEqualTo(route.getId());
    }

    @Test
    public void selectRoute_withSelectableRoute_selectsSuccessfully() throws Exception {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_DISPLAY_MIRRORING));
        mScanState.service.notifyRoutes(List.of(DISPLAY_MIRRORING_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();

        Runnable action = () -> mProxyRouter.getSystemController().selectRoute(route);
        Predicate<RoutingController> condition =
                c -> c.getSelectedRoutes().stream().anyMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mProxyRouter, action, condition, "Timed out selecting selectable route");

        RoutingController systemController = mProxyRouter.getSystemController();
        assertThat(systemController.getSelectedRoutes()).hasSize(1);
        assertThat(systemController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());
        systemController.release();
    }

    @Test
    public void selectRoute_withNonSelectableRoute_fails() throws Exception {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));
        mScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        CountDownLatch latch = new CountDownLatch(1);
        MediaRouter2.ControllerCallback controllerCallback =
                new MediaRouter2.ControllerCallback() {
                    @Override
                    public void onControllerUpdated(@NonNull RoutingController controller) {
                        if (controller.getId().equals(mProxyRouter.getSystemController().getId())
                                && controller.getSelectedRoutes().stream()
                                        .anyMatch(r -> r.getId().equals(route.getId()))) {
                            latch.countDown();
                        }
                    }
                };
        mProxyRouter.registerControllerCallback(Runnable::run, controllerCallback);

        mProxyRouter.getSystemController().selectRoute(route);
        boolean selected = latch.await(1, TimeUnit.SECONDS);
        mProxyRouter.unregisterControllerCallback(controllerCallback);

        assertThat(selected).isFalse();
        RoutingController systemController = mProxyRouter.getSystemController();
        assertThat(
                        systemController.getSelectedRoutes().stream()
                                .anyMatch(r -> r.getId().equals(route.getId())))
                .isFalse();
        assertThat(mScanState.service.getSessions()).isEmpty();
    }

    @Test
    public void releaseController_releasesSession() throws Exception {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));
        mScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        Runnable action = () -> mProxyRouter.transferTo(route);
        Predicate<RoutingController> condition =
                c -> c.getSelectedRoutes().stream().anyMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mProxyRouter,
                action,
                condition,
                "Timed out transferring to audio projection route");
        RoutingController systemController = mProxyRouter.getSystemController();
        assertThat(systemController.getSelectedRoutes()).hasSize(1);
        assertThat(systemController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());

        Runnable releaseAction = systemController::release;
        Predicate<RoutingController> releaseCondition =
                c -> c.getSelectedRoutes().stream().noneMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mProxyRouter,
                releaseAction,
                releaseCondition,
                "Timed out releasing routing controller");

        RoutingController cleanSystemController = mProxyRouter.getSystemController();
        assertThat(
                        cleanSystemController.getSelectedRoutes().stream()
                                .noneMatch(r -> r.getId().equals(route.getId())))
                .isTrue();
        assertThat(mScanState.service.getSessions()).isEmpty();
    }

    @Test
    public void transferToPreviousRoute_releasesSession() throws Exception {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));
        mScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        MediaRoute2Info systemRoute = mProxyRouter.getSystemController().getSelectedRoutes().get(0);
        Runnable action = () -> mProxyRouter.transferTo(route);
        Predicate<RoutingController> condition =
                c -> c.getSelectedRoutes().stream().anyMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mProxyRouter,
                action,
                condition,
                "Timed out transferring to audio projection route");
        RoutingController systemController = mProxyRouter.getSystemController();
        assertThat(systemController.getSelectedRoutes()).hasSize(1);
        assertThat(systemController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());

        Runnable transferBackAction = () -> mProxyRouter.transferTo(systemRoute);
        Predicate<RoutingController> transferBackCondition =
                c ->
                        c.getSelectedRoutes().stream()
                                .anyMatch(r -> r.getId().equals(systemRoute.getId()));
        performActionAndWaitForSystemControllerCondition(
                mProxyRouter,
                transferBackAction,
                transferBackCondition,
                "Timed out transferring back to system route");

        RoutingController cleanSystemController = mProxyRouter.getSystemController();
        assertThat(cleanSystemController.getSelectedRoutes()).hasSize(1);
        assertThat(cleanSystemController.getSelectedRoutes().get(0).getId())
                .isEqualTo(systemRoute.getId());
        assertThat(mScanState.service.getSessions()).isEmpty();
    }

    @Test
    public void releaseSessionByProvider_releasesSession() throws Exception {
        mScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));
        mScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        Runnable action = () -> mProxyRouter.transferTo(route);
        Predicate<RoutingController> condition =
                c -> c.getSelectedRoutes().stream().anyMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mProxyRouter,
                action,
                condition,
                "Timed out transferring to audio projection route");
        RoutingController systemController = mProxyRouter.getSystemController();
        assertThat(systemController.getSelectedRoutes()).hasSize(1);
        assertThat(systemController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());
        String sessionId = mScanState.service.getSessions().keySet().iterator().next();

        Runnable releaseAction = () -> mScanState.service.releaseSession(sessionId);
        Predicate<RoutingController> releaseCondition =
                c -> c.getSelectedRoutes().stream().noneMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mProxyRouter,
                releaseAction,
                releaseCondition,
                "Timed out releasing session by provider");

        assertThat(mScanState.service.getSessions()).isEmpty();
    }

    private boolean isPrivilegedRoute(MediaRoute2Info route) {
        var supportedRoutingTypes = route.getSupportedRoutingTypes();
        return !supportedRoutingTypes.contains(MediaRoute2Info.ROUTING_TYPE_REMOTE)
                || supportedRoutingTypes.size() > 1;
    }
}
