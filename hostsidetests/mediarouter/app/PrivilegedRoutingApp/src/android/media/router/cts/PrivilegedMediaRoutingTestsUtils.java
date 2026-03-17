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

import static com.google.common.truth.Truth.assertWithMessage;

import android.content.Context;
import android.media.MediaRoute2Info;
import android.media.MediaRouter2;
import android.media.RouteDiscoveryPreference;

import androidx.annotation.Nullable;

import com.android.compatibility.common.util.PollingCheck;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

public class PrivilegedMediaRoutingTestsUtils {
    public static final long TIMEOUT_MS = 10000;

    public static final String ROUTE_ID_AUDIO_PROJECTION = "audio_projection_route";
    public static final String ROUTE_NAME_AUDIO_PROJECTION = "Audio Projection Route";
    public static final String ROUTE_ID_DISPLAY_MIRRORING = "display_mirroring_route";
    public static final String ROUTE_NAME_DISPLAY_MIRRORING = "Display Mirroring Route";

    public static class ScanState {
        @Nullable public final MediaRouter2 localRouter;
        public final MediaRouter2 proxyRouter;
        public final MediaRouter2.ScanToken scanToken;
        public final PrivilegedRouteProviderService service;

        public ScanState(
                @Nullable MediaRouter2 localRouter,
                MediaRouter2 proxyRouter,
                MediaRouter2.ScanToken scanToken,
                PrivilegedRouteProviderService service) {
            this.localRouter = localRouter;
            this.proxyRouter = proxyRouter;
            this.scanToken = scanToken;
            this.service = service;
        }
    }

    /**
     * Waits for {@link MediaRouter2} to return the routes with the given names and returns those
     * routes.
     *
     * @param router The MediaRouter2 instance to query.
     * @param expectedNames The names of the routes to wait for.
     * @param throwIfNotFound Whether to throw an exception if the expected routes are not found.
     * @return The found routes.
     */
    public static Set<MediaRoute2Info> waitForRoutesWithNames(
            MediaRouter2 router, Set<String> expectedNames, boolean throwIfNotFound) {
        var foundRoutes =
                PollingCheck.waitFor(
                        TIMEOUT_MS,
                        /* supplier= */ router::getRoutes,
                        /* condition= */ routes -> getNames(routes).containsAll(expectedNames));
        if (throwIfNotFound) {
            assertWithMessage("Didn't find all expected names.")
                    .that(getNames(foundRoutes))
                    .containsAtLeastElementsIn(expectedNames);
        }
        return router.getRoutes().stream()
                .filter(r -> expectedNames.contains(r.getName().toString()))
                .collect(Collectors.toSet());
    }

    private static Set<String> getNames(Collection<MediaRoute2Info> routes) {
        return routes.stream()
                .map(MediaRoute2Info::getName)
                .map(CharSequence::toString)
                .collect(Collectors.toSet());
    }

    /**
     * Requests a scan and waits for the {@link PrivilegedRouteProviderService} to be active.
     *
     * @param context The context to use.
     * @param callback The callback to register for discovery preferences.
     * @param registerDiscoveryPreference Whether to register discovery preferences on the local
     *     router.
     * @return The scan state.
     */
    public static ScanState requestScanAndWaitForService(
            Context context,
            MediaRouter2.RouteCallback callback,
            boolean registerDiscoveryPreference) {
        return requestScanAndWaitForService(
                context,
                callback,
                registerDiscoveryPreference,
                Set.of(
                        MediaRoute2Info.ROUTING_TYPE_AUDIO_PROJECTION,
                        MediaRoute2Info.ROUTING_TYPE_DISPLAY_MIRRORING));
    }

    /**
     * Requests a scan and waits for the {@link PrivilegedRouteProviderService} to be active.
     *
     * @param context The context to use.
     * @param callback The callback to register for discovery preferences.
     * @param registerDiscoveryPreference Whether to register discovery preferences on the local
     *     router.
     * @param routingTypes The routing types to request for scanning.
     * @return The scan state.
     */
    public static ScanState requestScanAndWaitForService(
            Context context,
            MediaRouter2.RouteCallback callback,
            boolean registerDiscoveryPreference,
            Set<Integer> routingTypes) {
        MediaRouter2 localRouter = null;
        if (registerDiscoveryPreference) {
            localRouter = MediaRouter2.getInstance(context);
            localRouter.registerRouteCallback(
                    Runnable::run,
                    callback,
                    new RouteDiscoveryPreference.Builder(
                                    List.of(
                                            android.media.cts.MediaRouterTestConstants
                                                    .FEATURE_SAMPLE,
                                            MediaRoute2Info.FEATURE_LIVE_AUDIO,
                                            MediaRoute2Info.FEATURE_LIVE_VIDEO),
                                    true)
                            .setRoutingTypes(routingTypes)
                            .build());
        }
        MediaRouter2 proxyRouter = MediaRouter2.getInstance(context, context.getPackageName());
        Objects.requireNonNull(proxyRouter, "Failed to get proxy MediaRouter2 instance");
        MediaRouter2.ScanToken scanToken =
                proxyRouter.requestScan(
                        new MediaRouter2.ScanRequest.Builder()
                                .setScreenOffScan(true)
                                .setRoutingTypes(routingTypes)
                                .build());
        PrivilegedRouteProviderService service =
                PollingCheck.waitFor(
                        TIMEOUT_MS, PrivilegedRouteProviderService::getInstance, Objects::nonNull);
        return new ScanState(localRouter, proxyRouter, scanToken, service);
    }

    /**
     * Cleans up the scan state.
     *
     * @param state The scan state to clean up.
     * @param callback The callback to unregister.
     */
    public static void cleanup(@Nullable ScanState state, MediaRouter2.RouteCallback callback) {
        if (state == null) {
            return;
        }
        if (state.localRouter != null) {
            state.localRouter.unregisterRouteCallback(callback);
        }
        if (state.scanToken != null) {
            state.proxyRouter.cancelScanRequest(state.scanToken);
        }
    }
}
