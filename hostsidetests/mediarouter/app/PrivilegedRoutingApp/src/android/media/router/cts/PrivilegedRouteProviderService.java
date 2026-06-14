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
import static android.media.cts.MediaRouterTestConstants.FEATURE_SAMPLE;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_ID_APP_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_ID_AUDIO_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_ID_DISPLAY_EXTENSION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_ID_DISPLAY_MIRRORING;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_ID_DISPLAY_MIRRORING_AND_AUDIO_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_APP_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_AUDIO_PROJECTION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_DISPLAY_EXTENSION;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_DISPLAY_MIRRORING;
import static android.media.router.cts.PrivilegedMediaRoutingTestsUtils.ROUTE_NAME_DISPLAY_MIRRORING_AND_AUDIO_PROJECTION;

import android.media.MediaRoute2Info;
import android.media.MediaRoute2ProviderService;
import android.media.MediaRoute2ProviderService.SessionCreationParams;
import android.media.RouteDiscoveryPreference;
import android.media.RoutingSessionInfo;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import javax.annotation.concurrent.GuardedBy;

public class PrivilegedRouteProviderService extends MediaRoute2ProviderService {

    private static final Object sLock = new Object();
    private static PrivilegedRouteProviderService sInstance;

    public record SessionRecord(@NonNull RoutingSessionInfo sessionInfo, int routingType) {}

    @GuardedBy("sLock")
    private final Map<String, SessionRecord> mSessions = new HashMap<>();

    private boolean mDiscoveryPreferenceChangedCalled = false;

    public static final MediaRoute2Info AUDIO_PROJECTION_ROUTE =
            new MediaRoute2Info.Builder(ROUTE_ID_AUDIO_PROJECTION, ROUTE_NAME_AUDIO_PROJECTION)
                    .addFeature(FEATURE_SAMPLE)
                    .setSupportedRoutingTypes(Set.of(ROUTING_TYPE_AUDIO_PROJECTION))
                    .setSystemRoute(true)
                    .build();

    public static final MediaRoute2Info DISPLAY_MIRRORING_ROUTE =
            new MediaRoute2Info.Builder(ROUTE_ID_DISPLAY_MIRRORING, ROUTE_NAME_DISPLAY_MIRRORING)
                    .addFeature(FEATURE_SAMPLE)
                    .setSupportedRoutingTypes(Set.of(ROUTING_TYPE_DISPLAY_MIRRORING))
                    .setSystemRoute(true)
                    .build();

    public static final MediaRoute2Info DISPLAY_MIRRORING_AND_AUDIO_PROJECTION_ROUTE =
            new MediaRoute2Info.Builder(
                            ROUTE_ID_DISPLAY_MIRRORING_AND_AUDIO_PROJECTION,
                            ROUTE_NAME_DISPLAY_MIRRORING_AND_AUDIO_PROJECTION)
                    .addFeature(FEATURE_SAMPLE)
                    .setSupportedRoutingTypes(
                            Set.of(ROUTING_TYPE_DISPLAY_MIRRORING_AND_AUDIO_PROJECTION))
                    .setSystemRoute(true)
                    .build();

    public static final MediaRoute2Info DISPLAY_EXTENSION_ROUTE =
            new MediaRoute2Info.Builder(ROUTE_ID_DISPLAY_EXTENSION, ROUTE_NAME_DISPLAY_EXTENSION)
                    .addFeature(FEATURE_SAMPLE)
                    .setSupportedRoutingTypes(Set.of(ROUTING_TYPE_DISPLAY_EXTENSION))
                    .setSystemRoute(true)
                    .build();

    public static final MediaRoute2Info APP_PROJECTION_ROUTE =
            new MediaRoute2Info.Builder(ROUTE_ID_APP_PROJECTION, ROUTE_NAME_APP_PROJECTION)
                    .addFeature(FEATURE_SAMPLE)
                    .setSupportedRoutingTypes(Set.of(ROUTING_TYPE_APP_PROJECTION))
                    .setSystemRoute(true)
                    .build();

    public static final MediaRoute2Info MULTI_TYPE_ROUTE =
            new MediaRoute2Info.Builder("custom_multi_type_route", "Custom Multi Type Route")
                    .addFeature(FEATURE_SAMPLE)
                    .setSupportedRoutingTypes(
                            Set.of(ROUTING_TYPE_AUDIO_PROJECTION, ROUTING_TYPE_DISPLAY_MIRRORING))
                    .setSystemRoute(true)
                    .build();

    /**
     * Returns the active instance of this service, or null if this service is not active.
     *
     * <p>We call an instance active during its lifecycle period between {@link #onCreate()} and
     * {@link #onDestroy}.
     */
    public static PrivilegedRouteProviderService getInstance() {
        synchronized (sLock) {
            return sInstance;
        }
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
        synchronized (sLock) {
            sInstance = null;
        }
        super.onDestroy();
    }

    @Override
    public void onSetRouteVolume(long requestId, @NonNull String routeId, int volume) {}

    @Override
    public void onSetSessionVolume(long requestId, @NonNull String sessionId, int volume) {}

    @Override
    public void onCreateSession(
            long requestId,
            @NonNull String packageName,
            @NonNull String routeId,
            @Nullable Bundle sessionHints) {
        throw new UnsupportedOperationException(
                "We don't expect this method to be called because we implement the onCreateSession"
                        + " overload that takes SessionCreationParams.");
    }

    @Override
    public void onCreateSession(@NonNull SessionCreationParams sessionCreationParams) {
        String routeId = sessionCreationParams.getInitiallySelectedRouteId();
        String packageName = sessionCreationParams.getTargetPackageName();
        long requestId = sessionCreationParams.getRequestId();
        Bundle sessionHints = sessionCreationParams.getSessionHints();
        int routingType = sessionCreationParams.getRoutingType();

        String sessionId = "session_for_" + routeId;
        RoutingSessionInfo sessionInfo =
                new RoutingSessionInfo.Builder(sessionId, packageName)
                        .addSelectedRoute(routeId)
                        .setControlHints(sessionHints)
                        .build();
        synchronized (sLock) {
            mSessions.put(sessionId, new SessionRecord(sessionInfo, routingType));
        }
        notifySessionCreated(requestId, sessionInfo);
    }

    @Override
    public void onReleaseSession(long requestId, @NonNull String sessionId) {
        SessionRecord record;
        synchronized (sLock) {
            record = mSessions.remove(sessionId);
        }
        if (record != null) {
            notifySessionReleased(sessionId);
        }
    }

    @Override
    public void onSelectRoute(long requestId, @NonNull String sessionId, @NonNull String routeId) {
        synchronized (sLock) {
            SessionRecord record = mSessions.get(sessionId);
            if (record != null) {
                RoutingSessionInfo updatedSessionInfo =
                        new RoutingSessionInfo.Builder(record.sessionInfo())
                                .addSelectedRoute(routeId)
                                .build();
                SessionRecord updatedRecord =
                        new SessionRecord(updatedSessionInfo, record.routingType());
                mSessions.put(sessionId, updatedRecord);
                notifySessionUpdated(updatedSessionInfo);
            }
        }
    }

    @Override
    public void onDeselectRoute(
            long requestId, @NonNull String sessionId, @NonNull String routeId) {
        synchronized (sLock) {
            SessionRecord record = mSessions.get(sessionId);
            if (record != null) {
                RoutingSessionInfo updatedSessionInfo =
                        new RoutingSessionInfo.Builder(record.sessionInfo())
                                .removeSelectedRoute(routeId)
                                .build();
                SessionRecord updatedRecord =
                        new SessionRecord(updatedSessionInfo, record.routingType());
                mSessions.put(sessionId, updatedRecord);
                notifySessionUpdated(updatedSessionInfo);
            }
        }
    }

    @Override
    public void onTransferToRoute(
            long requestId, @NonNull String sessionId, @NonNull String routeId) {
        synchronized (sLock) {
            SessionRecord record = mSessions.get(sessionId);
            if (record != null) {
                RoutingSessionInfo updatedSessionInfo =
                        new RoutingSessionInfo.Builder(record.sessionInfo())
                                .clearSelectedRoutes()
                                .addSelectedRoute(routeId)
                                .build();
                SessionRecord updatedRecord =
                        new SessionRecord(updatedSessionInfo, record.routingType());
                mSessions.put(sessionId, updatedRecord);
                notifySessionUpdated(updatedSessionInfo);
            }
        }
    }

    @Override
    public void onDiscoveryPreferenceChanged(@NonNull RouteDiscoveryPreference preference) {
        synchronized (sLock) {
            mDiscoveryPreferenceChangedCalled = true;
        }
    }

    /** Releases the session with the given id, calling {@link #notifySessionReleased}. */
    public void releaseSession(@NonNull String sessionId) {
        notifySessionReleased(sessionId);
        synchronized (sLock) {
            mSessions.remove(sessionId);
        }
    }

    /** Returns a copy of the existing sessions, mapped by id. */
    public Map<String, SessionRecord> getSessions() {
        synchronized (sLock) {
            return Map.copyOf(mSessions);
        }
    }
}
