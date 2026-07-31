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
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Device-side test class for privileged routing. */
public class PrivilegedMediaRoutingDeviceTest {

    private Context mContext;
    private MediaRouter2 mAppProxyRouter;
    private MediaRouter2 mSystemProxyRouter;
    private PrivilegedMediaRoutingTestsUtils.ScanState mAppProxyScanState;
    private PrivilegedMediaRoutingTestsUtils.ScanState mSystemProxyScanState;
    private MediaRouter2.TransferCallback mSystemProxyRouterTransferCallback;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        mAppProxyRouter = MediaRouter2.getInstance(mContext, mContext.getPackageName());
        assertWithMessage("Service is running before the test started.")
                .that(PrivilegedRouteProviderService.getInstance())
                .isNull();
    }

    @After
    public void tearDown() {
        if (mSystemProxyRouter != null) {
            for (RoutingController controller : mSystemProxyRouter.getControllers()) {
                controller.release();
            }
            if (mSystemProxyRouterTransferCallback != null) {
                mSystemProxyRouter.unregisterTransferCallback(mSystemProxyRouterTransferCallback);
            }
        }
        PrivilegedMediaRoutingTestsUtils.cleanup(mAppProxyScanState, mAppProxyRouter);
        PrivilegedMediaRoutingTestsUtils.cleanup(mSystemProxyScanState, mSystemProxyRouter);
        mSystemProxyRouter = null;
        mAppProxyScanState = null;
        mSystemProxyScanState = null;
        mSystemProxyRouterTransferCallback = null;
        PollingCheck.waitFor(
                PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS,
                () -> PrivilegedRouteProviderService.getInstance() == null);
    }

    @Test
    public void requestScan_discoversRoutes() {
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(
                                ROUTING_TYPE_AUDIO_PROJECTION,
                                ROUTING_TYPE_DISPLAY_MIRRORING,
                                ROUTING_TYPE_DISPLAY_MIRRORING_AND_AUDIO_PROJECTION,
                                ROUTING_TYPE_DISPLAY_EXTENSION,
                                ROUTING_TYPE_APP_PROJECTION));

        mAppProxyScanState.service.notifyRoutes(
                List.of(
                        AUDIO_PROJECTION_ROUTE,
                        DISPLAY_MIRRORING_ROUTE,
                        DISPLAY_MIRRORING_AND_AUDIO_PROJECTION_ROUTE,
                        DISPLAY_EXTENSION_ROUTE,
                        APP_PROJECTION_ROUTE));

        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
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
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(
                                MediaRoute2Info.ROUTING_TYPE_AUDIO_PROJECTION,
                                MediaRoute2Info.ROUTING_TYPE_DISPLAY_MIRRORING));
        mAppProxyScanState.service.notifyRoutes(
                List.of(AUDIO_PROJECTION_ROUTE, DISPLAY_MIRRORING_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION, ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ true);
        assertThat(discoveredRoutes).hasSize(2);
        MediaRouter2 proxyRouter = mAppProxyRouter;

        PrivilegedMediaRoutingTestsUtils.cleanup(mAppProxyScanState, mAppProxyRouter);

        mAppProxyScanState = null;
        PollingCheck.waitFor(
                PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS,
                () -> proxyRouter.getRoutes().stream().noneMatch(this::isPrivilegedRoute));
    }

    @Test
    public void requestScan_routeWithNonOverlappingRoutingTypes_doesNotShowUp() {
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));

        mAppProxyScanState.service.notifyRoutes(List.of(DISPLAY_MIRRORING_ROUTE));

        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
                        Set.of(ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ false);
        assertThat(discoveredRoutes).isEmpty();
    }

    @Test
    public void requestScan_routeWithRoutingTypesOverlap_showsUp() {
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));

        mAppProxyScanState.service.notifyRoutes(List.of(MULTI_TYPE_ROUTE));

        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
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
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));
        mAppProxyScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();

        Runnable action = () -> mAppProxyRouter.transferTo(route);
        Predicate<RoutingController> condition =
                c -> c.getSelectedRoutes().stream().anyMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mAppProxyRouter,
                action,
                condition,
                "Timed out transferring to audio projection route");

        RoutingController systemController = mAppProxyRouter.getSystemController();
        assertThat(systemController.getSelectedRoutes()).hasSize(1);
        assertThat(systemController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());
        systemController.release();
    }

    @Test
    public void transferTo_withNonTransferableRoute_fails() throws Exception {
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_DISPLAY_MIRRORING));
        mAppProxyScanState.service.notifyRoutes(List.of(DISPLAY_MIRRORING_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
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
        mAppProxyRouter.registerTransferCallback(Runnable::run, transferCallback);

        mAppProxyRouter.transferTo(route);

        latch.await(PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS, TimeUnit.MILLISECONDS);
        mAppProxyRouter.unregisterTransferCallback(transferCallback);
        assertThat(failedRoutes).hasSize(1);
        assertThat(failedRoutes.get(0).getId()).isEqualTo(route.getId());
    }

    @Test
    public void selectRoute_withSelectableRoute_selectsSuccessfully() throws Exception {
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_DISPLAY_MIRRORING));
        mAppProxyScanState.service.notifyRoutes(List.of(DISPLAY_MIRRORING_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
                        Set.of(ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();

        Runnable action = () -> mAppProxyRouter.getSystemController().selectRoute(route);
        Predicate<RoutingController> condition =
                c -> c.getSelectedRoutes().stream().anyMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mAppProxyRouter, action, condition, "Timed out selecting selectable route");

        RoutingController systemController = mAppProxyRouter.getSystemController();
        assertThat(systemController.getSelectedRoutes()).hasSize(1);
        assertThat(systemController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());
        systemController.release();
    }

    @Test
    public void selectRoute_withNonSelectableRoute_fails() throws Exception {
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));
        mAppProxyScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        CountDownLatch latch = new CountDownLatch(1);
        MediaRouter2.ControllerCallback controllerCallback =
                new MediaRouter2.ControllerCallback() {
                    @Override
                    public void onControllerUpdated(@NonNull RoutingController controller) {
                        if (controller.getId().equals(mAppProxyRouter.getSystemController().getId())
                                && controller.getSelectedRoutes().stream()
                                        .anyMatch(r -> r.getId().equals(route.getId()))) {
                            latch.countDown();
                        }
                    }
                };
        mAppProxyRouter.registerControllerCallback(Runnable::run, controllerCallback);

        mAppProxyRouter.getSystemController().selectRoute(route);
        boolean selected = latch.await(1, TimeUnit.SECONDS);
        mAppProxyRouter.unregisterControllerCallback(controllerCallback);

        assertThat(selected).isFalse();
        RoutingController systemController = mAppProxyRouter.getSystemController();
        assertThat(
                        systemController.getSelectedRoutes().stream()
                                .anyMatch(r -> r.getId().equals(route.getId())))
                .isFalse();
        assertThat(mAppProxyScanState.service.getSessions()).isEmpty();
    }

    @Test
    public void releaseController_releasesSession() throws Exception {
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));
        mAppProxyScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        Runnable action = () -> mAppProxyRouter.transferTo(route);
        Predicate<RoutingController> condition =
                c -> c.getSelectedRoutes().stream().anyMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mAppProxyRouter,
                action,
                condition,
                "Timed out transferring to audio projection route");
        RoutingController systemController = mAppProxyRouter.getSystemController();
        assertThat(systemController.getSelectedRoutes()).hasSize(1);
        assertThat(systemController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());

        Runnable releaseAction = systemController::release;
        Predicate<RoutingController> releaseCondition =
                c -> c.getSelectedRoutes().stream().noneMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mAppProxyRouter,
                releaseAction,
                releaseCondition,
                "Timed out releasing routing controller");

        RoutingController cleanSystemController = mAppProxyRouter.getSystemController();
        assertThat(
                        cleanSystemController.getSelectedRoutes().stream()
                                .noneMatch(r -> r.getId().equals(route.getId())))
                .isTrue();
        assertThat(mAppProxyScanState.service.getSessions()).isEmpty();
    }

    @Test
    public void transferToPreviousRoute_releasesSession() throws Exception {
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));
        mAppProxyScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        MediaRoute2Info systemRoute =
                mAppProxyRouter.getSystemController().getSelectedRoutes().get(0);
        Runnable action = () -> mAppProxyRouter.transferTo(route);
        Predicate<RoutingController> condition =
                c -> c.getSelectedRoutes().stream().anyMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mAppProxyRouter,
                action,
                condition,
                "Timed out transferring to audio projection route");
        RoutingController systemController = mAppProxyRouter.getSystemController();
        assertThat(systemController.getSelectedRoutes()).hasSize(1);
        assertThat(systemController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());

        Runnable transferBackAction = () -> mAppProxyRouter.transferTo(systemRoute);
        Predicate<RoutingController> transferBackCondition =
                c ->
                        c.getSelectedRoutes().stream()
                                .anyMatch(r -> r.getId().equals(systemRoute.getId()));
        performActionAndWaitForSystemControllerCondition(
                mAppProxyRouter,
                transferBackAction,
                transferBackCondition,
                "Timed out transferring back to system route");

        RoutingController cleanSystemController = mAppProxyRouter.getSystemController();
        assertThat(cleanSystemController.getSelectedRoutes()).hasSize(1);
        assertThat(cleanSystemController.getSelectedRoutes().get(0).getId())
                .isEqualTo(systemRoute.getId());
        assertThat(mAppProxyScanState.service.getSessions()).isEmpty();
    }

    @Test
    public void releaseSessionByProvider_releasesSession() throws Exception {
        mAppProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mAppProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_AUDIO_PROJECTION));
        mAppProxyScanState.service.notifyRoutes(List.of(AUDIO_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mAppProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        Runnable action = () -> mAppProxyRouter.transferTo(route);
        Predicate<RoutingController> condition =
                c -> c.getSelectedRoutes().stream().anyMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mAppProxyRouter,
                action,
                condition,
                "Timed out transferring to audio projection route");
        RoutingController systemController = mAppProxyRouter.getSystemController();
        assertThat(systemController.getSelectedRoutes()).hasSize(1);
        assertThat(systemController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());
        String sessionId = mAppProxyScanState.service.getSessions().keySet().iterator().next();

        Runnable releaseAction = () -> mAppProxyScanState.service.releaseSession(sessionId);
        Predicate<RoutingController> releaseCondition =
                c -> c.getSelectedRoutes().stream().noneMatch(r -> r.getId().equals(route.getId()));
        performActionAndWaitForSystemControllerCondition(
                mAppProxyRouter,
                releaseAction,
                releaseCondition,
                "Timed out releasing session by provider");

        assertThat(mAppProxyScanState.service.getSessions()).isEmpty();
    }

    @Test
    public void systemProxyRouter_cannotSeeAppProjectionRoute() throws Exception {
        mSystemProxyRouter = MediaRouter2.getInstance(mContext, MediaRouter2.PACKAGE_NAME_SYSTEM);

        mSystemProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mSystemProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(
                                ROUTING_TYPE_AUDIO_PROJECTION,
                                ROUTING_TYPE_DISPLAY_MIRRORING,
                                ROUTING_TYPE_APP_PROJECTION));
        mSystemProxyScanState.service.notifyRoutes(
                List.of(AUDIO_PROJECTION_ROUTE, DISPLAY_MIRRORING_ROUTE, APP_PROJECTION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mSystemProxyRouter,
                        Set.of(ROUTE_NAME_AUDIO_PROJECTION, ROUTE_NAME_DISPLAY_MIRRORING),
                        /* throwIfNotFound= */ true);
        var appProjectionRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mSystemProxyRouter,
                        Set.of(ROUTE_NAME_APP_PROJECTION),
                        /* throwIfNotFound= */ false);

        assertThat(discoveredRoutes).hasSize(2);
        assertThat(appProjectionRoutes).isEmpty();
    }

    @Test
    public void createRoutingSession_withDisplayExtensionRoute_createsSeparateSession()
            throws Exception {
        mSystemProxyRouter = MediaRouter2.getInstance(mContext, MediaRouter2.PACKAGE_NAME_SYSTEM);
        mSystemProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mSystemProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_DISPLAY_EXTENSION));
        mSystemProxyScanState.service.notifyRoutes(List.of(DISPLAY_EXTENSION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mSystemProxyRouter,
                        Set.of(ROUTE_NAME_DISPLAY_EXTENSION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        CountDownLatch latch = new CountDownLatch(1);
        CountDownLatch releaseLatch = new CountDownLatch(1);
        mSystemProxyRouterTransferCallback =
                new MediaRouter2.TransferCallback() {
                    @Override
                    public void onTransfer(
                            @NonNull RoutingController oldController,
                            @NonNull RoutingController newController) {
                        if (newController.getSelectedRoutes().stream()
                                .anyMatch(r -> r.getId().equals(route.getId()))) {
                            latch.countDown();
                        }
                    }

                    @Override
                    public void onStop(@NonNull RoutingController controller) {
                        releaseLatch.countDown();
                    }
                };
        mSystemProxyRouter.registerTransferCallback(
                Runnable::run, mSystemProxyRouterTransferCallback);

        mSystemProxyRouter.transferTo(route);

        boolean success =
                latch.await(PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS, TimeUnit.MILLISECONDS);
        assertThat(success).isTrue();
        RoutingController systemController = mSystemProxyRouter.getSystemController();
        List<RoutingController> controllers = mSystemProxyRouter.getControllers();
        assertThat(
                        systemController.getSelectedRoutes().stream()
                                .anyMatch(r -> r.getId().equals(route.getId())))
                .isFalse();
        RoutingController displayExtensionController = getControllerWithRoute(controllers, route);
        assertThat(displayExtensionController).isNotNull();
        assertThat(displayExtensionController.isReleased()).isFalse();
        assertThat(displayExtensionController.getSelectableRoutes()).isEmpty();
        assertThat(displayExtensionController.getTransferableRoutes()).isEmpty();
        assertThat(controllers.size()).isAtLeast(2);
        displayExtensionController.release();
        boolean releaseSuccess =
                releaseLatch.await(
                        PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS, TimeUnit.MILLISECONDS);
        assertThat(releaseSuccess).isTrue();
    }

    private RoutingController getControllerWithRoute(
            List<RoutingController> controllers, MediaRoute2Info route) {
        return controllers.stream()
                .filter(
                        c ->
                                c.getSelectedRoutes().stream()
                                        .anyMatch(r -> r.getId().equals(route.getId())))
                .findFirst()
                .orElse(null);
    }

    @Test
    public void stopScan_doesNotReleaseDisplayExtensionSession() throws Exception {
        mSystemProxyRouter = MediaRouter2.getInstance(mContext, MediaRouter2.PACKAGE_NAME_SYSTEM);
        mSystemProxyScanState =
                PrivilegedMediaRoutingTestsUtils.requestScanAndWaitForService(
                        mContext,
                        mSystemProxyRouter,
                        /* registerDiscoveryPreference= */ false,
                        Set.of(ROUTING_TYPE_DISPLAY_EXTENSION));
        mSystemProxyScanState.service.notifyRoutes(List.of(DISPLAY_EXTENSION_ROUTE));
        var discoveredRoutes =
                PrivilegedMediaRoutingTestsUtils.waitForRoutesWithNames(
                        mSystemProxyRouter,
                        Set.of(ROUTE_NAME_DISPLAY_EXTENSION),
                        /* throwIfNotFound= */ true);
        MediaRoute2Info route = discoveredRoutes.iterator().next();
        CountDownLatch transferLatch = new CountDownLatch(1);
        CountDownLatch stopLatch = new CountDownLatch(1);
        mSystemProxyRouterTransferCallback =
                new MediaRouter2.TransferCallback() {
                    @Override
                    public void onTransfer(
                            @NonNull RoutingController oldController,
                            @NonNull RoutingController newController) {
                        if (newController.getSelectedRoutes().stream()
                                .anyMatch(r -> r.getId().equals(route.getId()))) {
                            transferLatch.countDown();
                        }
                    }

                    @Override
                    public void onStop(@NonNull RoutingController controller) {
                        stopLatch.countDown();
                    }
                };
        mSystemProxyRouter.registerTransferCallback(
                Runnable::run, mSystemProxyRouterTransferCallback);
        mSystemProxyRouter.transferTo(route);
        boolean success =
                transferLatch.await(
                        PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS, TimeUnit.MILLISECONDS);
        assertThat(success).isTrue();
        List<RoutingController> controllers = mSystemProxyRouter.getControllers();
        RoutingController displayExtensionController = getControllerWithRoute(controllers, route);
        assertThat(displayExtensionController).isNotNull();
        assertThat(displayExtensionController.isReleased()).isFalse();

        // We stop scanning for ROUTING_TYPE_DISPLAY_EXTENSION, to see if the selected route
        // disappears.
        PrivilegedMediaRoutingTestsUtils.cleanup(mSystemProxyScanState, mSystemProxyRouter);
        mSystemProxyScanState = null;

        // We check that the controller for the ROUTING_TYPE_DISPLAY_EXTENSION route is not
        // released, nor its selected routes are empty. But we need to give it some time because
        // even if the controller was released, it'd take some time for the state change to
        // propagate to us.
        Supplier<Boolean> supplier =
                () ->
                        displayExtensionController.isReleased()
                                || displayExtensionController.getSelectedRoutes().isEmpty();
        Boolean result =
                PollingCheck.waitFor(
                        PrivilegedMediaRoutingTestsUtils.TIMEOUT_MS, supplier, Function.identity());
        assertThat(result).isFalse();
    }

    private boolean isPrivilegedRoute(MediaRoute2Info route) {
        var supportedRoutingTypes = route.getSupportedRoutingTypes();
        return !supportedRoutingTypes.contains(MediaRoute2Info.ROUTING_TYPE_REMOTE)
                || supportedRoutingTypes.size() > 1;
    }
}
