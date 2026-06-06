/*
 * Copyright (C) 2022 The Android Open Source Project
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

import static android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE;
import static android.media.MediaRoute2Info.FEATURE_LIVE_AUDIO;
import static android.media.MediaRoute2Info.PLAYBACK_VOLUME_FIXED;
import static android.media.MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE;

import static com.google.common.truth.Truth.assertThat;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.media.MediaRoute2Info;
import android.media.MediaRoute2ProviderService;
import android.media.MediaRouter2;
import android.media.RouteDiscoveryPreference;
import android.media.RoutingSessionInfo;
import android.os.Bundle;
import android.os.IBinder;
import android.text.TextUtils;

import com.android.compatibility.common.util.PollingCheck;

import org.junit.rules.ExternalResource;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executors;

import javax.annotation.concurrent.GuardedBy;

public class StubMediaRoute2ProviderService extends MediaRoute2ProviderService {
    private static final String TAG = "SampleMR2ProviderSvc";
    private static final Object sLock = new Object();

    public static final String ROUTE_ID1 = "route_id1";
    public static final String ROUTE_NAME1 = "Sample Route 1";
    public static final String ROUTE_ID2 = "route_id2";
    public static final String ROUTE_NAME2 = "Sample Route 2";
    public static final String ROUTE_ID3_SESSION_CREATION_FAILED =
            "route_id3_session_creation_failed";
    public static final String ROUTE_NAME3 = "Sample Route 3 - Session creation failed";
    public static final String ROUTE_ID4_TO_SELECT_AND_DESELECT =
            "route_id4_to_select_and_deselect";
    public static final String ROUTE_NAME4 = "Sample Route 4 - Route to select and deselect";
    public static final String ROUTE_ID5_TO_TRANSFER_TO = "route_id5_to_transfer_to";
    public static final String ROUTE_NAME5 = "Sample Route 5 - Route to transfer to";

    public static final String ROUTE_ID_SPECIAL_FEATURE = "route_special_feature";
    public static final String ROUTE_NAME_SPECIAL_FEATURE = "Special Feature Route";

    public static final String ROUTE_ID6_REJECT_SET_VOLUME = "route_id6_reject_set_volume";
    public static final String ROUTE_NAME_6 = "Sample Route 6 - Reject Set Route Volume";

    public static final String ROUTE_ID7_STATIC_GROUP = "route_id7_static_group";
    public static final String ROUTE_NAME7 = "Sample Route 7 - Static Group";

    public static final String ROUTE_ID8_SYSTEM_TYPE = "route_id8_system_type";
    public static final String ROUTE_NAME8 = "Sample Route 8 - System Type";

    public static final String ROUTE_ID9_REMOTE = "route_id9_remote";
    public static final String ROUTE_NAME9 = "Sample Route 9 - Remote playback";

    public static final String ROUTE_ID_REQ_NEARBY_PERM = "route_req_nearby_perm";
    public static final String ROUTE_NAME_REQ_NEARBY_PERM = "Route Requiring Nearby Devices Perm";
    public static final String ROUTE_ID_REQ_UNDECLARED_PERM = "route_req_undeclared_perm";
    public static final String ROUTE_NAME_REQ_UNDECLARED_PERM = "Route Requiring Undeclared Perm";
    public static final String ROUTE_ID_REQ_INTERNET_PERM = "route_req_internet_perm";
    public static final String ROUTE_NAME_REQ_INTERNET_PERM = "Route Requiring Internet Perm";

    public static final int INITIAL_VOLUME = 30;
    public static final int VOLUME_MAX = 100;
    public static final int SESSION_VOLUME_MAX = 50;
    public static final int SESSION_VOLUME_INITIAL = 20;

    public static final String ROUTE_ID_FIXED_VOLUME = "route_fixed_volume";
    public static final String ROUTE_NAME_FIXED_VOLUME = "Fixed Volume Route";
    public static final String ROUTE_ID_VARIABLE_VOLUME = "route_variable_volume";
    public static final String ROUTE_NAME_VARIABLE_VOLUME = "Variable Volume Route";

    public static final String FEATURE_SAMPLE = "android.media.router.cts.FEATURE_SAMPLE";
    public static final String FEATURE_SPECIAL = "android.media.router.cts.FEATURE_SPECIAL";

    public static final String VOLUME_ACCESSIBILITY_LABEL = "Volume";

    public static final String ROUTE_ID_SPEAKER = "route_speaker";
    public static final String ROUTE_NAME_SPEAKER = "Sample Route - Speaker";

    public static final String ROUTE_ID_TV = "route_tv";
    public static final String ROUTE_NAME_TV = "Sample Route - TV";

    public static final List<String> FEATURES_ALL = new ArrayList();
    public static final List<String> FEATURES_SPECIAL = new ArrayList();
    public static final List<String> STATIC_GROUP_SELECTED_ROUTES_IDS = new ArrayList<>();
    public static final List<String> FEATURE_SPECIAL_ROUTE_IDS = new ArrayList<>();

    static {
        FEATURES_ALL.add(FEATURE_SAMPLE);
        FEATURES_ALL.add(FEATURE_SPECIAL);
        FEATURES_ALL.add(FEATURE_LIVE_AUDIO);

        FEATURES_SPECIAL.add(FEATURE_SPECIAL);

        STATIC_GROUP_SELECTED_ROUTES_IDS.add(ROUTE_ID7_STATIC_GROUP);
        STATIC_GROUP_SELECTED_ROUTES_IDS.add(ROUTE_ID1);

        FEATURE_SPECIAL_ROUTE_IDS.add(ROUTE_ID_SPECIAL_FEATURE);
        FEATURE_SPECIAL_ROUTE_IDS.add(ROUTE_ID7_STATIC_GROUP);
    }

    Map<String, MediaRoute2Info> mRoutes = new HashMap<>();
    Map<String, String> mRouteIdToSessionId = new HashMap<>();
    private int mNextSessionId = 1000;

    @GuardedBy("sLock")
    private static StubMediaRoute2ProviderService sInstance;
    private Proxy mProxy;

    public void initializeRoutes() {
        MediaRoute2Info route1 = new MediaRoute2Info.Builder(ROUTE_ID1, ROUTE_NAME1)
                .addFeature(FEATURE_SAMPLE)
                .build();
        MediaRoute2Info route2 = new MediaRoute2Info.Builder(ROUTE_ID2, ROUTE_NAME2)
                .addFeature(FEATURE_SAMPLE)
                .build();
        MediaRoute2Info route3 = new MediaRoute2Info.Builder(
                ROUTE_ID3_SESSION_CREATION_FAILED, ROUTE_NAME3)
                .addFeature(FEATURE_SAMPLE)
                .build();
        MediaRoute2Info route4 = new MediaRoute2Info.Builder(
                ROUTE_ID4_TO_SELECT_AND_DESELECT, ROUTE_NAME4)
                .addFeature(FEATURE_SAMPLE)
                .build();
        MediaRoute2Info route5 = new MediaRoute2Info.Builder(
                ROUTE_ID5_TO_TRANSFER_TO, ROUTE_NAME5)
                .addFeature(FEATURE_SAMPLE)
                .build();
        MediaRoute2Info route6 = new MediaRoute2Info.Builder(
                ROUTE_ID6_REJECT_SET_VOLUME, ROUTE_NAME_6)
                .setVolumeHandling(PLAYBACK_VOLUME_VARIABLE)
                .setVolume(INITIAL_VOLUME)
                .setVolumeMax(VOLUME_MAX)
                .addFeature(FEATURE_SAMPLE)
                .build();
        MediaRoute2Info route7 =
                new MediaRoute2Info.Builder(ROUTE_ID7_STATIC_GROUP, ROUTE_NAME7)
                        .setVolumeHandling(PLAYBACK_VOLUME_VARIABLE)
                        .setVolume(INITIAL_VOLUME)
                        .setVolumeMax(VOLUME_MAX)
                        .addFeature(FEATURE_SPECIAL)
                        .build();
        MediaRoute2Info route8 =
                new MediaRoute2Info.Builder(ROUTE_ID8_SYSTEM_TYPE, ROUTE_NAME8)
                        .setVolumeHandling(PLAYBACK_VOLUME_FIXED)
                        .setType(MediaRoute2Info.TYPE_BLUETOOTH_A2DP)
                        .addFeature(FEATURE_SAMPLE)
                        .build();
        MediaRoute2Info route9 =
                new MediaRoute2Info.Builder(ROUTE_ID9_REMOTE, ROUTE_NAME9)
                        .addFeature(MediaRoute2Info.FEATURE_REMOTE_PLAYBACK)
                        .build();

        MediaRoute2Info routeSpecial =
                new MediaRoute2Info.Builder(ROUTE_ID_SPECIAL_FEATURE, ROUTE_NAME_SPECIAL_FEATURE)
                        .addFeature(FEATURE_SAMPLE)
                        .addFeature(FEATURE_SPECIAL)
                        .build();
        MediaRoute2Info fixedVolumeRoute =
                new MediaRoute2Info.Builder(ROUTE_ID_FIXED_VOLUME, ROUTE_NAME_FIXED_VOLUME)
                        .addFeature(FEATURE_SAMPLE)
                        .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_FIXED)
                        .build();
        MediaRoute2Info variableVolumeRoute =
                new MediaRoute2Info.Builder(ROUTE_ID_VARIABLE_VOLUME, ROUTE_NAME_VARIABLE_VOLUME)
                        .addFeature(FEATURE_SAMPLE)
                        .setVolumeHandling(PLAYBACK_VOLUME_VARIABLE)
                        .setVolume(INITIAL_VOLUME)
                        .setVolumeMax(VOLUME_MAX)
                        .build();

        MediaRoute2Info routeReqNearby =
                new MediaRoute2Info.Builder(ROUTE_ID_REQ_NEARBY_PERM, ROUTE_NAME_REQ_NEARBY_PERM)
                        .addFeature(FEATURE_SAMPLE)
                        .setRequiredPermissions(
                                Set.of(android.Manifest.permission.NEARBY_WIFI_DEVICES))
                        .build();
        MediaRoute2Info routeReqUndeclared =
                new MediaRoute2Info.Builder(
                                ROUTE_ID_REQ_UNDECLARED_PERM, ROUTE_NAME_REQ_UNDECLARED_PERM)
                        .addFeature(FEATURE_SAMPLE)
                        .setRequiredPermissions(Set.of("android.permission.UNDECLARED_PERMISSION"))
                        .build();
        MediaRoute2Info routeReqInternet =
                new MediaRoute2Info.Builder(
                                ROUTE_ID_REQ_INTERNET_PERM, ROUTE_NAME_REQ_INTERNET_PERM)
                        .addFeature(FEATURE_SAMPLE)
                        .setRequiredPermissions(Set.of(android.Manifest.permission.INTERNET))
                        .build();

        MediaRoute2Info routeSpeaker =
                new MediaRoute2Info.Builder(ROUTE_ID_SPEAKER, ROUTE_NAME_SPEAKER)
                        .addFeature(FEATURE_SAMPLE)
                        .setType(MediaRoute2Info.TYPE_REMOTE_SPEAKER)
                        .build();

        MediaRoute2Info routeTv =
                new MediaRoute2Info.Builder(ROUTE_ID_TV, ROUTE_NAME_TV)
                        .addFeature(FEATURE_SAMPLE)
                        .setType(MediaRoute2Info.TYPE_REMOTE_TV)
                        .build();

        mRoutes.put(route1.getId(), route1);
        mRoutes.put(route2.getId(), route2);
        mRoutes.put(route3.getId(), route3);
        mRoutes.put(route4.getId(), route4);
        mRoutes.put(route5.getId(), route5);
        mRoutes.put(route6.getId(), route6);
        mRoutes.put(route7.getId(), route7);
        mRoutes.put(route8.getId(), route8);
        mRoutes.put(route9.getId(), route9);
        mRoutes.put(routeSpecial.getId(), routeSpecial);
        mRoutes.put(fixedVolumeRoute.getId(), fixedVolumeRoute);
        mRoutes.put(variableVolumeRoute.getId(), variableVolumeRoute);
        mRoutes.put(routeReqNearby.getId(), routeReqNearby);
        mRoutes.put(routeReqUndeclared.getId(), routeReqUndeclared);
        mRoutes.put(routeReqInternet.getId(), routeReqInternet);
        mRoutes.put(routeSpeaker.getId(), routeSpeaker);
        mRoutes.put(routeTv.getId(), routeTv);
    }

    public static StubMediaRoute2ProviderService getInstance() {
        synchronized (sLock) {
            return sInstance;
        }
    }

    public void clear() {
        mProxy = null;
        mRoutes.clear();
        mRouteIdToSessionId.clear();
        for (RoutingSessionInfo sessionInfo : getAllSessionInfo()) {
            notifySessionReleased(sessionInfo.getId());
        }
    }

    public void setProxy(@Nullable Proxy proxy) {
        mProxy = proxy;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        synchronized (sLock) {
            sInstance = this;
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        synchronized (sLock) {
            if (sInstance == this) {
                sInstance = null;
            }
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return super.onBind(intent);
    }

    @Override
    public void onSetRouteVolume(long requestId, String routeId, int volume) {
        if (mProxy != null && mProxy.onSetRouteVolume(requestId, routeId, volume)) {
            return;
        }
        MediaRoute2Info route = mRoutes.get(routeId);
        if (route == null) {
            return;
        }

        if (TextUtils.equals(route.getOriginalId(), ROUTE_ID6_REJECT_SET_VOLUME)) {
            notifyRequestFailed(requestId, REASON_REJECTED);
            return;
        }

        volume = Math.max(0, Math.min(volume, route.getVolumeMax()));
        mRoutes.put(routeId, new MediaRoute2Info.Builder(route)
                .setVolume(volume)
                .build());
        publishRoutes();
    }

    @Override
    public void onSetSessionVolume(long requestId, String sessionId, int volume) {
        RoutingSessionInfo sessionInfo = getSessionInfo(sessionId);
        if (sessionInfo == null) {
            return;
        }
        volume = Math.max(0, Math.min(volume, sessionInfo.getVolumeMax()));
        RoutingSessionInfo newSessionInfo = new RoutingSessionInfo.Builder(sessionInfo)
                .setVolume(volume)
                .build();
        notifySessionUpdated(newSessionInfo);
    }

    @Override
    public void onCreateSession(long requestId, String packageName, String routeId,
            @Nullable Bundle sessionHints) {
        if (mProxy != null
                && mProxy.onCreateSession(requestId, packageName, routeId, sessionHints)) {
            return;
        }

        MediaRoute2Info route = mRoutes.get(routeId);
        if (route == null || TextUtils.equals(ROUTE_ID3_SESSION_CREATION_FAILED, routeId)) {
            notifyRequestFailed(requestId, REASON_UNKNOWN_ERROR);
            return;
        }
        maybeDeselectRoute(routeId, requestId);

        final String sessionId = String.valueOf(mNextSessionId);
        mNextSessionId++;

        mRoutes.put(routeId, new MediaRoute2Info.Builder(route)
                .setClientPackageName(packageName)
                .build());
        mRouteIdToSessionId.put(routeId, sessionId);

        RoutingSessionInfo.Builder sessionInfoBuilder =
                new RoutingSessionInfo.Builder(sessionId, packageName)
                        .addSelectedRoute(routeId)
                        .addSelectableRoute(ROUTE_ID4_TO_SELECT_AND_DESELECT)
                        .addTransferableRoute(ROUTE_ID5_TO_TRANSFER_TO)
                        .setVolumeHandling(PLAYBACK_VOLUME_VARIABLE)
                        .setVolumeMax(SESSION_VOLUME_MAX)
                        .setVolume(SESSION_VOLUME_INITIAL)
                        // Set control hints with given sessionHints
                        .setControlHints(sessionHints);

        if (TextUtils.equals(routeId, ROUTE_ID7_STATIC_GROUP)) {
            // Add group member routes.
            sessionInfoBuilder.addSelectedRoute(ROUTE_ID1);
            sessionInfoBuilder.addDeselectableRoute(ROUTE_ID1);

            // Set client package name for group member routes.
            mRoutes.put(
                    ROUTE_ID1,
                    new MediaRoute2Info.Builder(mRoutes.get(ROUTE_ID1))
                            .setClientPackageName(packageName)
                            .build());

            mRouteIdToSessionId.put(ROUTE_ID1, sessionId);
        }

        notifySessionCreated(requestId, sessionInfoBuilder.build());
        publishRoutes();
    }

    @Override
    public void onReleaseSession(long requestId, String sessionId) {
        if (mProxy != null && mProxy.onReleaseSession(requestId, sessionId)) {
            return;
        }

        RoutingSessionInfo sessionInfo = getSessionInfo(sessionId);
        if (sessionInfo == null) {
            return;
        }

        for (String routeId : sessionInfo.getSelectedRoutes()) {
            mRouteIdToSessionId.remove(routeId);
            MediaRoute2Info route = mRoutes.get(routeId);
            if (route != null) {
                mRoutes.put(routeId, new MediaRoute2Info.Builder(route)
                        .setClientPackageName(null)
                        .build());
            }
        }
        notifySessionReleased(sessionId);
        publishRoutes();
    }

    @Override
    public void onDiscoveryPreferenceChanged(RouteDiscoveryPreference preference) {
        if (mProxy != null && mProxy.onDiscoveryPreferenceChanged(preference)) {
            return;
        }

        // Just call the empty super method in order to mark the callback as tested.
        super.onDiscoveryPreferenceChanged(preference);
    }

    @Override
    public void onSelectRoute(long requestId, String sessionId, String routeId) {
        if (mProxy != null && mProxy.onSelectRoute(requestId, sessionId, routeId)) {
            return;
        }

        RoutingSessionInfo sessionInfo = getSessionInfo(sessionId);
        MediaRoute2Info route = mRoutes.get(routeId);
        if (route == null || sessionInfo == null) {
            return;
        }
        maybeDeselectRoute(routeId, requestId);

        mRoutes.put(routeId, new MediaRoute2Info.Builder(route)
                .setClientPackageName(sessionInfo.getClientPackageName())
                .build());
        mRouteIdToSessionId.put(routeId, sessionId);
        publishRoutes();

        RoutingSessionInfo newSessionInfo = new RoutingSessionInfo.Builder(sessionInfo)
                .addSelectedRoute(routeId)
                .removeSelectableRoute(routeId)
                .addDeselectableRoute(routeId)
                .build();
        notifySessionUpdated(newSessionInfo);
    }

    @Override
    public void onDeselectRoute(long requestId, String sessionId, String routeId) {
        if (mProxy != null && mProxy.onDeselectRoute(requestId, sessionId, routeId)) {
            return;
        }

        RoutingSessionInfo sessionInfo = getSessionInfo(sessionId);
        MediaRoute2Info route = mRoutes.get(routeId);

        if (sessionInfo == null || route == null
                || !sessionInfo.getSelectedRoutes().contains(routeId)) {
            return;
        }

        mRouteIdToSessionId.remove(routeId);
        mRoutes.put(routeId, new MediaRoute2Info.Builder(route)
                .setClientPackageName(null)
                .build());
        publishRoutes();

        if (sessionInfo.getSelectedRoutes().size() == 1) {
            notifySessionReleased(sessionId);
            return;
        }

        RoutingSessionInfo newSessionInfo = new RoutingSessionInfo.Builder(sessionInfo)
                .removeSelectedRoute(routeId)
                .addSelectableRoute(routeId)
                .removeDeselectableRoute(routeId)
                .build();
        notifySessionUpdated(newSessionInfo);
    }

    @Override
    public void onTransferToRoute(long requestId, String sessionId, String routeId) {
        if (mProxy != null && mProxy.onTransferToRoute(requestId, sessionId, routeId)) {
            return;
        }

        RoutingSessionInfo sessionInfo = getSessionInfo(sessionId);
        MediaRoute2Info route = mRoutes.get(routeId);

        if (sessionInfo == null || route == null) {
            return;
        }

        for (String selectedRouteId : sessionInfo.getSelectedRoutes()) {
            mRouteIdToSessionId.remove(selectedRouteId);
            MediaRoute2Info selectedRoute = mRoutes.get(selectedRouteId);
            if (selectedRoute != null) {
                mRoutes.put(selectedRouteId, new MediaRoute2Info.Builder(selectedRoute)
                        .setClientPackageName(null)
                        .build());
            }
        }

        mRoutes.put(routeId, new MediaRoute2Info.Builder(route)
                .setClientPackageName(sessionInfo.getClientPackageName())
                .build());
        mRouteIdToSessionId.put(routeId, sessionId);

        RoutingSessionInfo newSessionInfo = new RoutingSessionInfo.Builder(sessionInfo)
                .clearSelectedRoutes()
                .addSelectedRoute(routeId)
                .removeDeselectableRoute(routeId)
                .removeTransferableRoute(routeId)
                .build();
        notifySessionUpdated(newSessionInfo);
        publishRoutes();
    }

    /**
     * Adds a route and publishes it. It could replace a route in the provider if
     * they have the same route id.
     */
    public void addRoute(@NonNull MediaRoute2Info route) {
        Objects.requireNonNull(route, "route must not be null");
        mRoutes.put(route.getOriginalId(), route);
        publishRoutes();
    }

    /**
     * Removes a route and publishes it.
     */
    public void removeRoute(@NonNull String routeId) {
        Objects.requireNonNull(routeId, "routeId must not be null");
        MediaRoute2Info route = mRoutes.get(routeId);
        if (route != null) {
            mRoutes.remove(routeId);
            publishRoutes();
        }
    }

    /** Removes routes that don't match a set of ids, and publishes the remaining routes. */
    public void removeAllRoutesExcept(Collection<String> routeIdsToKeep) {
        List<String> routeIds = List.copyOf(mRoutes.keySet());
        for (String id : routeIds) {
            if (!routeIdsToKeep.contains(id)) {
                mRoutes.remove(id);
            }
        }
        publishRoutes();
    }

    void maybeDeselectRoute(String routeId, long requestId) {
        if (!mRouteIdToSessionId.containsKey(routeId)) {
            return;
        }

        String sessionId = mRouteIdToSessionId.get(routeId);
        onDeselectRoute(requestId, sessionId, routeId);
    }

    void publishRoutes() {
        notifyRoutes(new ArrayList<>(mRoutes.values()));
    }

    /**
     * For tests that want to customize the behavior of StubMediaRoute2ProviderService callbacks or
     * just verify that they are invoked, they could write a subclass of
     * StubMediaRoute2ProviderService. However, to use it they'd need to declare that subclass in
     * their manifest, which is inconvenient.
     *
     * <p>Instead, we have this Proxy class which can be subclassed by tests and registered with the
     * {@link #setProxy(Proxy proxy)} method to allow observation and/or customization of callback
     * behavior. Each method returns a boolean where true indicates they have completely handled the
     * event, and false indicates they want to continue executing the default behavior.
     */
    public static class Proxy {
        /** customizes StubMediaRoute2ProviderService#onCreateSession behavior */
        public boolean onCreateSession(
                long requestId,
                @NonNull String packageName,
                @NonNull String routeId,
                @Nullable Bundle sessionHints) {
            return false;
        }

        /** customizes StubMediaRoute2ProviderService#onReleaseSession behavior */
        public boolean onReleaseSession(long requestId, @NonNull String sessionId) {
            return false;
        }

        /** customizes StubMediaRoute2ProviderService#onSelectRoute behavior */
        public boolean onSelectRoute(
                long requestId, @NonNull String sessionId, @NonNull String routeId) {
            return false;
        }

        /** customizes StubMediaRoute2ProviderService#onDeselectRoute behavior */
        public boolean onDeselectRoute(
                long requestId, @NonNull String sessionId, @NonNull String routeId) {
            return false;
        }

        /** customizes StubMediaRoute2ProviderService#onTransferToRoute behavior */
        public boolean onTransferToRoute(
                long requestId, @NonNull String sessionId, @NonNull String routeId) {
            return false;
        }

        /** customizes StubMediaRoute2ProviderService#onDiscoveryPreferenceChanged behavior */
        public boolean onDiscoveryPreferenceChanged(RouteDiscoveryPreference preference) {
            return false;
        }

        /** customizes StubMediaRoute2ProviderService#onSetRouteVolume behavior */
        public boolean onSetRouteVolume(long requestId, String routeId, int volume) {
            return false;
        }
        // TODO: b/475479699 - Handle onSetSessionVolume()
    }

    // This class can be used as a JUnit @Rule to initialize and get a reference to a running
    // StubMediaRoute2ProviderService instance that will remain valid until the end of the test, and
    // be cleaned up afterwards.
    public static class Setup extends ExternalResource {
        private static final long TIMEOUT_MS = 15_000;
        private MediaRouter2 mRouter2;
        private MediaRouter2.RouteCallback mEmptyCallback;
        private StubMediaRoute2ProviderService mService;

        /**
         * This should be called once per test invocation, to setup and get a reference to a
         * StubMediaRoute2ProviderService.
         */
        public StubMediaRoute2ProviderService setupAndGetService(Context context) {
            assertThat(mService).isNull();

            // In order to make the system bind to the test service, we need to set a non-empty
            // discovery preference while the app is in the foreground.
            ActivityManager.RunningAppProcessInfo appInfo =
                    new ActivityManager.RunningAppProcessInfo();
            ActivityManager.getMyMemoryState(appInfo);
            assertThat(appInfo.importance).isAtMost(IMPORTANCE_VISIBLE);

            RouteDiscoveryPreference preference =
                    new RouteDiscoveryPreference.Builder(List.of("unimportant_value"), false)
                            .build();

            mRouter2 = MediaRouter2.getInstance(context);

            // This callback needs to stay registered until the end of the test, to prevent the
            // provider service from being torn down prematurely.
            mEmptyCallback = new MediaRouter2.RouteCallback() {};
            mRouter2.registerRouteCallback(
                    Executors.newSingleThreadExecutor(), mEmptyCallback, preference);

            new PollingCheck(TIMEOUT_MS) {
                @Override
                protected boolean check() {
                    mService = StubMediaRoute2ProviderService.getInstance();
                    if (mService != null) {
                        return true;
                    }
                    return false;
                }
            }.run();
            assertThat(mService).isNotNull();
            mService.initializeRoutes();
            mService.publishRoutes();
            return mService;
        }

        @Override
        protected void after() {
            if (mEmptyCallback != null) {
                mRouter2.unregisterRouteCallback(mEmptyCallback);
            }
            if (mService != null) {
                mService.clear();
            }
        }
    }
}
