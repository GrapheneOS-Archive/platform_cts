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

import static android.content.Context.AUDIO_SERVICE;
import static android.content.Intent.ACTION_CLOSE_SYSTEM_DIALOGS;
import static android.content.Intent.FLAG_RECEIVER_FOREGROUND;
import static android.media.MediaRoute2Info.FEATURE_LIVE_AUDIO;
import static android.media.MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE;
import static android.media.router.cts.StubMediaRoute2ProviderService.FEATURES_SPECIAL;
import static android.media.router.cts.StubMediaRoute2ProviderService.FEATURE_SAMPLE;
import static android.media.router.cts.StubMediaRoute2ProviderService.FEATURE_SPECIAL;
import static android.media.router.cts.StubMediaRoute2ProviderService.FEATURE_SPECIAL_ROUTE_IDS;
import static android.media.router.cts.StubMediaRoute2ProviderService.ROUTE_ID1;
import static android.media.router.cts.StubMediaRoute2ProviderService.ROUTE_ID2;
import static android.media.router.cts.StubMediaRoute2ProviderService.ROUTE_ID3_SESSION_CREATION_FAILED;
import static android.media.router.cts.StubMediaRoute2ProviderService.ROUTE_ID4_TO_SELECT_AND_DESELECT;
import static android.media.router.cts.StubMediaRoute2ProviderService.ROUTE_ID5_TO_TRANSFER_TO;
import static android.media.router.cts.StubMediaRoute2ProviderService.ROUTE_ID7_STATIC_GROUP;
import static android.media.router.cts.StubMediaRoute2ProviderService.ROUTE_ID8_SYSTEM_TYPE;
import static android.media.router.cts.StubMediaRoute2ProviderService.STATIC_GROUP_SELECTED_ROUTES_IDS;

import static androidx.test.ext.truth.os.BundleSubject.assertThat;

import static com.android.media.flags.Flags.FLAG_ENABLE_GET_TRANSFERABLE_ROUTES;
import static com.android.media.flags.Flags.FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2;
import static com.android.media.flags.Flags.FLAG_ENABLE_PRIVILEGED_ROUTING_FOR_MEDIA_ROUTING_CONTROL;
import static com.android.media.flags.Flags.FLAG_ENABLE_SUGGESTED_DEVICE_API;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;

import android.Manifest;
import android.annotation.NonNull;
import android.app.AppOpsManager;
import android.app.UiAutomation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.MediaRoute2Info;
import android.media.MediaRoute2ProviderService.SessionCreationParams;
import android.media.MediaRouter2;
import android.media.MediaRouter2.ControllerCallback;
import android.media.MediaRouter2.DeviceSuggestionsUpdatesCallback;
import android.media.MediaRouter2.OnGetControllerHintsListener;
import android.media.MediaRouter2.RouteCallback;
import android.media.MediaRouter2.RoutingController;
import android.media.MediaRouter2.TransferCallback;
import android.media.RouteDiscoveryPreference;
import android.media.RouteListingPreference;
import android.media.RoutingSessionInfo;
import android.media.SuggestedDeviceInfo;
import android.media.cts.ResourceReleaser;
import android.media.cts.SimpleMediaBrowserService;
import android.os.Bundle;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.text.TextUtils;

import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.UserType;
import com.android.bedstead.harrier.annotations.UserTest;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.FrameworkSpecificTest;
import com.android.compatibility.common.util.PollingCheck;

import com.google.common.truth.Correspondence;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@RunWith(BedsteadJUnit4.class)
@AppModeFull(reason = "The system should be able to bind to StubMediaRoute2ProviderService")
@LargeTest
@FrameworkSpecificTest
public class MediaRouter2Test {
    private static final String DEFAULT_ROUTE_ID = "DEFAULT_ROUTE";

    @Rule(order = 0)
    public final ResourceReleaser mResourceReleaser = new ResourceReleaser(/* useStack= */ true);

    @Rule(order = 1)
    public final ActivityScenarioRule<MediaRouter2TestActivity> activityScenarioRule =
            new ActivityScenarioRule<>(MediaRouter2TestActivity.class);

    @Rule(order = 2)
    public StubMediaRoute2ProviderService.Setup mStubProviderSetup =
            new StubMediaRoute2ProviderService.Setup();

    @Rule(order = 3)
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    // Required by Bedstead.
    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    Context mContext;
    private UiAutomation mUiAutomation;
    private MediaRouter2 mRouter2;
    private Executor mExecutor;
    private AudioManager mAudioManager;
    private RouteCallback mRouterDummyCallback = new RouteCallback(){};
    private StubMediaRoute2ProviderService mService;

    private static final int TIMEOUT_MS = 5000;
    private static final int WAIT_MS = 2000;

    private static final String TEST_KEY = "test_key";
    private static final String TEST_VALUE = "test_value";
    private static final RouteDiscoveryPreference EMPTY_DISCOVERY_PREFERENCE =
            new RouteDiscoveryPreference.Builder(Collections.emptyList(), false).build();
    private static final RouteDiscoveryPreference LIVE_AUDIO_DISCOVERY_PREFERENCE =
            new RouteDiscoveryPreference.Builder(
                    Collections.singletonList(FEATURE_LIVE_AUDIO), false).build();
    private static final Correspondence<MediaRoute2Info, String> ROUTE_HAS_ORIGINAL_ID =
            Correspondence.transforming(MediaRoute2Info::getOriginalId, "has original id");

    @Before
    public void setUp() throws Exception {
        PollingCheck.check(
                "Service was already running before the test started.",
                TIMEOUT_MS,
                () -> StubMediaRoute2ProviderService.getInstance() == null);
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        mUiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        mResourceReleaser.add(() -> mUiAutomation.dropShellPermissionIdentity());
        mExecutor = Executors.newSingleThreadExecutor();
        mAudioManager = (AudioManager) mContext.getSystemService(AUDIO_SERVICE);
        mRouter2 = MediaRouter2.getInstance(mContext);
        activityScenarioRule.getScenario();

        if (isAutomotive()) {
            mUiAutomation.adoptShellPermissionIdentity(
                    Manifest.permission.MODIFY_AUDIO_SETTINGS_PRIVILEGED);
        }
    }

    private void setUpStubProvider() {
        mService = mStubProviderSetup.setupAndGetService(mContext);
    }

    @After
    public void tearDown() {
        if (mRouter2 != null) {
            mRouter2.setRouteListingPreference(null);
            mRouter2.clearDeviceSuggestions();
            mRouter2.unregisterRouteCallback(mRouterDummyCallback);
        }
    }

    @Test
    public void testMediaRouter2ReturnsRoutingSessionInfoWithNonEmptyClientName() {
        RoutingController routingController = mRouter2.getSystemController();
        RoutingSessionInfo sessionInfo = routingController.getRoutingSessionInfo();
        assertThat(sessionInfo.getClientPackageName()).isEqualTo(mContext.getPackageName());
    }

    @Test
    public void testGetRoutesAfterCreation() {
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, LIVE_AUDIO_DISCOVERY_PREFERENCE);
        try {
            List<MediaRoute2Info> initialRoutes = mRouter2.getRoutes();
            assertThat(initialRoutes.isEmpty()).isFalse();
            for (MediaRoute2Info route : initialRoutes) {
                assertThat(route.getFeatures().contains(FEATURE_LIVE_AUDIO)).isTrue();
            }
        } finally {
            mRouter2.unregisterRouteCallback(routeCallback);
        }
    }

    /**
     * Tests if we get proper routes for an application that requests a special route type.
     *
     * <p>Runs on both the primary user and a work profile, as per {@link UserTest}.
     */
    @Ignore // TODO(b/291800179): Diagnose flakiness and re-enable.
    @UserTest({UserType.PRIMARY_USER, UserType.WORK_PROFILE})
    @Test
    public void testGetRoutes() throws Exception {
        setUpStubProvider();

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(FEATURES_SPECIAL);
        List<MediaRoute2Info> nonSystemRoutes =
                routes.values().stream()
                        .filter(route -> !route.isSystemRoute())
                        .collect(Collectors.toList());

        assertThat(nonSystemRoutes)
                .comparingElementsUsing(ROUTE_HAS_ORIGINAL_ID)
                .containsExactlyElementsIn(FEATURE_SPECIAL_ROUTE_IDS);
    }

    @Test
    public void getType_forSystemRouteFromNonSystemProvider_returnsTypeUnknown() throws Exception {
        setUpStubProvider();
        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(List.of(FEATURE_SAMPLE));
        MediaRoute2Info route = routes.get(ROUTE_ID8_SYSTEM_TYPE);
        assertThat(route).isNotNull();
        assertThat(route.getType()).isEqualTo(MediaRoute2Info.TYPE_UNKNOWN);
    }

    @Test
    public void testRegisterTransferCallbackWithInvalidArguments() {
        Executor executor = mExecutor;
        TransferCallback callback = new TransferCallback() {};

        // Tests null executor
        assertThrows(NullPointerException.class,
                () -> mRouter2.registerTransferCallback(null, callback));

        // Tests null callback
        assertThrows(NullPointerException.class,
                () -> mRouter2.registerTransferCallback(executor, null));
    }

    @Test
    public void testUnregisterTransferCallbackWithNullCallback() {
        // Tests null callback
        assertThrows(NullPointerException.class,
                () -> mRouter2.unregisterTransferCallback(null));
    }

    @Test
    public void testTransferToSuccess() throws Exception {
        setUpStubProvider();

        final List<String> sampleRouteFeature = new ArrayList<>();
        sampleRouteFeature.add(FEATURE_SAMPLE);

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteFeature);
        MediaRoute2Info route = routes.get(ROUTE_ID1);
        assertThat(route).isNotNull();

        final CountDownLatch successLatch = new CountDownLatch(1);
        final CountDownLatch failureLatch = new CountDownLatch(1);
        final List<RoutingController> controllers = new ArrayList<>();

        // Create session with this route
        TransferCallback controllerCallback = new TransferCallback() {
            @Override
            public void onTransfer(RoutingController oldController,
                    RoutingController newController) {
                assertThat(oldController).isEqualTo(mRouter2.getSystemController());
                assertThat(createRouteMap(newController.getSelectedRoutes()).containsKey(
                        ROUTE_ID1)).isTrue();
                controllers.add(newController);
                successLatch.countDown();
            }

            @Override
            public void onTransferFailure(MediaRoute2Info requestedRoute) {
                failureLatch.countDown();
            }
        };

        // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        try {
            mRouter2.registerTransferCallback(mExecutor, controllerCallback);
            mRouter2.transferTo(route);
            assertThat(successLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            // onSessionCreationFailed should not be called.
            assertThat(failureLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterTransferCallback(controllerCallback);
        }
    }

    @Ignore // TODO(b/291800179): Diagnose flakiness and re-enable.
    @Test
    public void testTransferToFailure() throws Exception {
        setUpStubProvider();

        final List<String> sampleRouteType = new ArrayList<>();
        sampleRouteType.add(FEATURE_SAMPLE);

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteType);
        MediaRoute2Info route = routes.get(ROUTE_ID3_SESSION_CREATION_FAILED);
        assertThat(route).isNotNull();

        final CountDownLatch successLatch = new CountDownLatch(1);
        final CountDownLatch failureLatch = new CountDownLatch(1);
        final List<RoutingController> controllers = new ArrayList<>();

        // Create session with this route
        TransferCallback transferCallback = new TransferCallback() {
            @Override
            public void onTransfer(RoutingController oldController,
                    RoutingController newController) {
                controllers.add(newController);
                successLatch.countDown();
            }

            @Override
            public void onTransferFailure(MediaRoute2Info requestedRoute) {
                assertThat(requestedRoute).isEqualTo(route);
                failureLatch.countDown();
            }
        };

        // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        try {
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.transferTo(route);
            assertThat(failureLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            // onTransfer should not be called.
            assertThat(successLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterTransferCallback(transferCallback);
        }
    }

    @Test
    public void testTransferToTwice() throws Exception {
        setUpStubProvider();

        final List<String> sampleRouteType = new ArrayList<>();
        sampleRouteType.add(FEATURE_SAMPLE);

        final CountDownLatch successLatch1 = new CountDownLatch(1);
        final CountDownLatch successLatch2 = new CountDownLatch(1);
        final CountDownLatch failureLatch = new CountDownLatch(1);
        final CountDownLatch stopLatch = new CountDownLatch(1);
        final CountDownLatch onReleaseSessionLatch = new CountDownLatch(1);

        final List<RoutingController> createdControllers = new ArrayList<>();

        // Create session with this route
        TransferCallback transferCallback = new TransferCallback() {
            @Override
            public void onTransfer(RoutingController oldController,
                    RoutingController newController) {
                createdControllers.add(newController);
                if (successLatch1.getCount() > 0) {
                    successLatch1.countDown();
                } else {
                    successLatch2.countDown();
                }
            }

            @Override
            public void onTransferFailure(MediaRoute2Info requestedRoute) {
                failureLatch.countDown();
            }

            @Override
            public void onStop(RoutingController controller) {
                stopLatch.countDown();
            }
        };

        StubMediaRoute2ProviderService service = mService;
        if (service != null) {
            service.setProxy(
                    new StubMediaRoute2ProviderService.Proxy() {
                        @Override
                        public boolean onReleaseSession(long requestId, String sessionId) {
                            onReleaseSessionLatch.countDown();
                            return true;
                        }
                    });
        }

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteType);
        MediaRoute2Info route1 = routes.get(ROUTE_ID1);
        MediaRoute2Info route2 = routes.get(ROUTE_ID2);
        assertThat(route1).isNotNull();
        assertThat(route2).isNotNull();

        // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        try {
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.transferTo(route1);
            assertThat(successLatch1.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
            mRouter2.transferTo(route2);
            assertThat(successLatch2.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            // onTransferFailure/onStop should not be called.
            assertThat(failureLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
            assertThat(stopLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();

            // Created controllers should have proper info
            assertThat(createdControllers).hasSize(2);
            RoutingController controller1 = createdControllers.get(0);
            RoutingController controller2 = createdControllers.get(1);

            assertThat(controller1.getId()).isNotEqualTo(controller2.getId());
            assertThat(createRouteMap(controller1.getSelectedRoutes()).containsKey(
                    ROUTE_ID1)).isTrue();
            assertThat(createRouteMap(controller2.getSelectedRoutes()).containsKey(
                    ROUTE_ID2)).isTrue();

            // Transferred controllers shouldn't be obtainable.
            assertThat(mRouter2.getControllers().contains(controller1)).isFalse();
            assertThat(mRouter2.getControllers().contains(controller2)).isTrue();

            // Should be able to release transferred controllers.
            controller1.release();
            assertThat(onReleaseSessionLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            releaseControllers(createdControllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterTransferCallback(transferCallback);
        }
    }

    @Test
    public void testSetOnGetControllerHintsListener() throws Exception {
        setUpStubProvider();

        final List<String> sampleRouteFeature = new ArrayList<>();
        sampleRouteFeature.add(FEATURE_SAMPLE);

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteFeature);
        MediaRoute2Info route = routes.get(ROUTE_ID1);
        assertThat(route).isNotNull();

        final Bundle controllerHints = new Bundle();
        controllerHints.putString(TEST_KEY, TEST_VALUE);
        final OnGetControllerHintsListener listener = route1 -> controllerHints;

        final CountDownLatch successLatch = new CountDownLatch(1);
        final CountDownLatch failureLatch = new CountDownLatch(1);
        final List<RoutingController> controllers = new ArrayList<>();

        // Create session with this route
        TransferCallback transferCallback = new TransferCallback() {
            @Override
            public void onTransfer(RoutingController oldController,
                    RoutingController newController) {
                assertThat(createRouteMap(newController.getSelectedRoutes())
                        .containsKey(ROUTE_ID1)).isTrue();

                // The StubMediaRoute2ProviderService is supposed to set control hints
                // with the given controllerHints.
                Bundle controlHints = newController.getControlHints();
                assertThat(controlHints).isNotNull();
                assertThat(controlHints).containsKey(TEST_KEY);
                assertThat(controlHints).string(TEST_KEY).isEqualTo(TEST_VALUE);

                controllers.add(newController);
                successLatch.countDown();
            }

            @Override
            public void onTransferFailure(MediaRoute2Info requestedRoute) {
                failureLatch.countDown();
            }
        };

        // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        try {
            mRouter2.registerTransferCallback(mExecutor, transferCallback);

            // The StubMediaRoute2ProviderService supposed to set control hints
            // with the given creationSessionHints.
            mRouter2.setOnGetControllerHintsListener(listener);
            mRouter2.transferTo(route);
            assertThat(successLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            // onSessionCreationFailed should not be called.
            assertThat(failureLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterTransferCallback(transferCallback);
        }
    }

    @Test
    public void testSetSessionVolume() throws Exception {
        setUpStubProvider();

        List<String> sampleRouteFeature = new ArrayList<>();
        sampleRouteFeature.add(FEATURE_SAMPLE);

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteFeature);
        MediaRoute2Info route = routes.get(ROUTE_ID1);
        assertThat(route).isNotNull();

        CountDownLatch successLatch = new CountDownLatch(1);
        CountDownLatch volumeChangedLatch = new CountDownLatch(1);

        List<RoutingController> controllers = new ArrayList<>();

        // Create session with this route
        TransferCallback transferCallback = new TransferCallback() {
            @Override
            public void onTransfer(RoutingController oldController,
                    RoutingController newController) {
                controllers.add(newController);
                successLatch.countDown();
            }
        };

        // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};

        try {
            mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.transferTo(route);

            assertThat(successLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            mRouter2.unregisterTransferCallback(transferCallback);
            mRouter2.unregisterRouteCallback(routeCallback);
        }

        assertThat(controllers).hasSize(1);
        // test requestSetSessionVolume

        RoutingController targetController = controllers.get(0);
        assertThat(targetController.getVolumeHandling()).isEqualTo(PLAYBACK_VOLUME_VARIABLE);
        int currentVolume = targetController.getVolume();
        int maxVolume = targetController.getVolumeMax();
        int targetVolume = (currentVolume == maxVolume) ? currentVolume - 1 : (currentVolume + 1);

        ControllerCallback controllerCallback = new ControllerCallback() {
            @Override
            public void onControllerUpdated(MediaRouter2.RoutingController controller) {
                if (!TextUtils.equals(targetController.getId(), controller.getId())) {
                    return;
                }
                if (controller.getVolume() == targetVolume) {
                    volumeChangedLatch.countDown();
                }
            }
        };

        try {
            mRouter2.registerControllerCallback(mExecutor, controllerCallback);
            mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);
            targetController.setVolume(targetVolume);
            assertThat(volumeChangedLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterControllerCallback(controllerCallback);
        }
    }

    @Test
    public void testTransferCallbackIsNotCalledAfterUnregistered() throws Exception {
        setUpStubProvider();

        final List<String> sampleRouteType = new ArrayList<>();
        sampleRouteType.add(FEATURE_SAMPLE);

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteType);
        MediaRoute2Info route = routes.get(ROUTE_ID1);
        assertThat(route).isNotNull();

        final CountDownLatch successLatch = new CountDownLatch(1);
        final CountDownLatch failureLatch = new CountDownLatch(1);
        final List<RoutingController> controllers = new ArrayList<>();

        // Create session with this route
        TransferCallback transferCallback = new TransferCallback() {
            @Override
            public void onTransfer(RoutingController oldController,
                    RoutingController newController) {
                controllers.add(newController);
                successLatch.countDown();
            }

            @Override
            public void onTransferFailure(MediaRoute2Info requestedRoute) {
                failureLatch.countDown();
            }
        };

        // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        try {
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            // Unregisters transfer callback
            mRouter2.unregisterTransferCallback(transferCallback);

            mRouter2.transferTo(route);

            // No transfer callback methods should be called.
            assertThat(successLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
            assertThat(failureLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterTransferCallback(transferCallback);
        }
    }

    // TODO: Add tests for illegal inputs if needed (e.g. selecting already selected route)
    @Ignore // TODO(b/291800179): Diagnose flakiness and re-enable.
    @Test
    public void testRoutingControllerSelectAndDeselectRoute() throws Exception {
        setUpStubProvider();

        final List<String> sampleRouteType = new ArrayList<>();
        sampleRouteType.add(FEATURE_SAMPLE);

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteType);
        MediaRoute2Info routeToBegin = routes.get(ROUTE_ID1);
        assertThat(routeToBegin).isNotNull();

        final CountDownLatch onTransferLatch = new CountDownLatch(1);
        final CountDownLatch onControllerUpdatedLatchForSelect = new CountDownLatch(1);
        final CountDownLatch onControllerUpdatedLatchForDeselect = new CountDownLatch(1);
        final List<RoutingController> controllers = new ArrayList<>();


        // Create session with ROUTE_ID1
        TransferCallback transferCallback = new TransferCallback() {
            @Override
            public void onTransfer(RoutingController oldController,
                    RoutingController newController) {
                assertThat(oldController).isEqualTo(mRouter2.getSystemController());
                assertThat(getOriginalRouteIds(newController.getSelectedRoutes()).contains(
                        ROUTE_ID1)).isTrue();
                controllers.add(newController);
                onTransferLatch.countDown();
            }
        };

        ControllerCallback controllerCallback = new ControllerCallback() {
            @Override
            public void onControllerUpdated(RoutingController controller) {
                if (onTransferLatch.getCount() != 0
                        || !TextUtils.equals(controllers.get(0).getId(), controller.getId())) {
                    return;
                }

                if (onControllerUpdatedLatchForSelect.getCount() != 0) {
                    assertThat(controller.getSelectedRoutes()).hasSize(2);
                    assertThat(getOriginalRouteIds(controller.getSelectedRoutes()))
                            .contains(ROUTE_ID1);
                    assertThat(getOriginalRouteIds(controller.getSelectedRoutes()))
                            .contains(ROUTE_ID4_TO_SELECT_AND_DESELECT);
                    assertThat(getOriginalRouteIds(controller.getSelectableRoutes()))
                            .doesNotContain(ROUTE_ID4_TO_SELECT_AND_DESELECT);
                    assertThat(getOriginalRouteIds(controller.getDeselectableRoutes()))
                            .contains(ROUTE_ID4_TO_SELECT_AND_DESELECT);

                    onControllerUpdatedLatchForSelect.countDown();
                } else {
                    assertThat(controller.getSelectedRoutes()).hasSize(1);
                    assertThat(getOriginalRouteIds(controller.getSelectedRoutes()))
                            .contains(ROUTE_ID1);
                    assertThat(getOriginalRouteIds(controller.getSelectedRoutes()))
                            .doesNotContain(ROUTE_ID4_TO_SELECT_AND_DESELECT);
                    assertThat(getOriginalRouteIds(controller.getSelectableRoutes()))
                            .contains(ROUTE_ID4_TO_SELECT_AND_DESELECT);
                    assertThat(getOriginalRouteIds(controller.getDeselectableRoutes()))
                            .doesNotContain(ROUTE_ID4_TO_SELECT_AND_DESELECT);

                    onControllerUpdatedLatchForDeselect.countDown();
                }
            }
        };


        // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        try {
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.registerControllerCallback(mExecutor, controllerCallback);
            mRouter2.transferTo(routeToBegin);
            assertThat(onTransferLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            assertThat(controllers).hasSize(1);
            RoutingController controller = controllers.get(0);
            assertThat(getOriginalRouteIds(controller.getSelectableRoutes()))
                    .contains(ROUTE_ID4_TO_SELECT_AND_DESELECT);

            // Select ROUTE_ID4_TO_SELECT_AND_DESELECT
            MediaRoute2Info routeToSelectAndDeselect = routes.get(
                    ROUTE_ID4_TO_SELECT_AND_DESELECT);
            assertThat(routeToSelectAndDeselect).isNotNull();

            controller.selectRoute(routeToSelectAndDeselect);
            assertThat(onControllerUpdatedLatchForSelect.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                    .isTrue();

            controller.deselectRoute(routeToSelectAndDeselect);
            assertThat(onControllerUpdatedLatchForDeselect.await(
                    TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterTransferCallback(transferCallback);
            mRouter2.unregisterControllerCallback(controllerCallback);
        }
    }

    @RequiresFlagsEnabled(FLAG_ENABLE_GET_TRANSFERABLE_ROUTES)
    @ApiTest(apis = "android.media.MediaRouter2.RoutingController#getTransferableRoutes")
    @Test
    public void routingController_getTransferableRoutes_returnsNonFeatureMatchingRoutes()
            throws Exception {
        setUpStubProvider();

        // Set discovery preference to FEATURE_SPECIAL.
        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(List.of(FEATURE_SPECIAL));
        MediaRoute2Info route = routes.get(ROUTE_ID7_STATIC_GROUP);
        assertThat(route).isNotNull();

        final CountDownLatch successLatch = new CountDownLatch(1);
        TransferCallback transferCallback =
                new TransferCallback() {
                    @Override
                    public void onTransfer(
                            @NonNull RoutingController oldController,
                            @NonNull RoutingController newController) {
                        assertThat(newController.getTransferableRoutes())
                                .comparingElementsUsing(ROUTE_HAS_ORIGINAL_ID)
                                .containsExactly(ROUTE_ID5_TO_TRANSFER_TO);

                        // Make sure ROUTE_ID5_TO_TRANSFER_TO does not match FEATURE_SPECIAL.
                        assertThat(mRouter2.getRoutes())
                                .comparingElementsUsing(ROUTE_HAS_ORIGINAL_ID)
                                .doesNotContain(ROUTE_ID5_TO_TRANSFER_TO);

                        successLatch.countDown();
                    }
                };
        // We need to keep this callback to unregister the RouteCallback.
        RouteCallback placeholderRouteCallback = new RouteCallback() {};

        try {
            RouteDiscoveryPreference preference =
                    new RouteDiscoveryPreference.Builder(
                                    List.of(FEATURE_SPECIAL), /* isActiveScan */ true)
                            .build();
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.registerRouteCallback(mExecutor, placeholderRouteCallback, preference);
            mRouter2.transferTo(route);
            assertThat(successLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            mRouter2.stop();
            mRouter2.unregisterTransferCallback(transferCallback);
            mRouter2.unregisterRouteCallback(placeholderRouteCallback);
        }
    }

    @Test
    public void routingController_getSelectedRoutes_returnsNonFeatureMatchingRoutes()
            throws Exception {
        setUpStubProvider();

        // Set discovery preference to FEATURE_SPECIAL.
        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(List.of(FEATURE_SPECIAL));
        MediaRoute2Info route = routes.get(ROUTE_ID7_STATIC_GROUP);
        assertThat(route).isNotNull();

        final CountDownLatch successLatch = new CountDownLatch(1);
        final List<RoutingController> controllers = new ArrayList<>();
        TransferCallback transferCallback =
                new TransferCallback() {
                    @Override
                    public void onTransfer(
                            RoutingController oldController, RoutingController newController) {
                        if (newController != null) {
                            controllers.add(newController);
                            successLatch.countDown();
                        }
                    }
                };
        RouteCallback placeholderRouteCallback = new RouteCallback() {};

        try {
            RouteDiscoveryPreference preference =
                    new RouteDiscoveryPreference.Builder(List.of(FEATURE_SPECIAL), true).build();
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.registerRouteCallback(mExecutor, placeholderRouteCallback, preference);
            mRouter2.transferTo(route);
            assertThat(successLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            RoutingController newController = controllers.get(0);
            assertThat(newController.getSelectedRoutes())
                    .comparingElementsUsing(ROUTE_HAS_ORIGINAL_ID)
                    .containsExactlyElementsIn(STATIC_GROUP_SELECTED_ROUTES_IDS);

            // Make sure ROUTE_ID1 does not match FEATURE_SPECIAL.
            assertThat(mRouter2.getRoutes())
                    .comparingElementsUsing(ROUTE_HAS_ORIGINAL_ID)
                    .doesNotContain(ROUTE_ID1);

        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterTransferCallback(transferCallback);
            mRouter2.unregisterRouteCallback(placeholderRouteCallback);
        }
    }

    @Test
    public void routingController_getSelectableRoutes_returnsNonFeatureMatchingRoutes()
            throws Exception {
        setUpStubProvider();

        // Set discovery preference to FEATURE_SPECIAL.
        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(List.of(FEATURE_SPECIAL));
        MediaRoute2Info route = routes.get(ROUTE_ID7_STATIC_GROUP);
        assertThat(route).isNotNull();

        final CountDownLatch successLatch = new CountDownLatch(1);
        final List<RoutingController> controllers = new ArrayList<>();
        TransferCallback transferCallback =
                new TransferCallback() {
                    @Override
                    public void onTransfer(
                            RoutingController oldController, RoutingController newController) {
                        if (newController != null) {
                            controllers.add(newController);
                            successLatch.countDown();
                        }
                    }
                };
        RouteCallback placeholderRouteCallback = new RouteCallback() {};

        try {
            RouteDiscoveryPreference preference =
                    new RouteDiscoveryPreference.Builder(List.of(FEATURE_SPECIAL), true).build();
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.registerRouteCallback(mExecutor, placeholderRouteCallback, preference);
            mRouter2.transferTo(route);
            assertThat(successLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            RoutingController newController = controllers.get(0);
            assertThat(newController.getSelectableRoutes())
                    .comparingElementsUsing(ROUTE_HAS_ORIGINAL_ID)
                    .containsExactly(ROUTE_ID4_TO_SELECT_AND_DESELECT);

            // Make sure ROUTE_ID4_TO_SELECT_AND_DESELECT does not match FEATURE_SPECIAL.
            assertThat(mRouter2.getRoutes())
                    .comparingElementsUsing(ROUTE_HAS_ORIGINAL_ID)
                    .doesNotContain(ROUTE_ID4_TO_SELECT_AND_DESELECT);

        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterTransferCallback(transferCallback);
            mRouter2.unregisterRouteCallback(placeholderRouteCallback);
        }
    }

    @Test
    public void routingController_getDeselectableRoutes_returnsNonFeatureMatchingRoutes()
            throws Exception {
        setUpStubProvider();

        // Set discovery preference to FEATURE_SPECIAL.
        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(List.of(FEATURE_SPECIAL));
        MediaRoute2Info route = routes.get(ROUTE_ID7_STATIC_GROUP);
        assertThat(route).isNotNull();

        final CountDownLatch successLatch = new CountDownLatch(1);
        final List<RoutingController> controllers = new ArrayList<>();
        TransferCallback transferCallback =
                new TransferCallback() {
                    @Override
                    public void onTransfer(
                            RoutingController oldController, RoutingController newController) {
                        if (newController != null) {
                            controllers.add(newController);
                            successLatch.countDown();
                        }
                    }
                };
        RouteCallback placeholderRouteCallback = new RouteCallback() {};

        try {
            RouteDiscoveryPreference preference =
                    new RouteDiscoveryPreference.Builder(List.of(FEATURE_SPECIAL), true).build();
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.registerRouteCallback(mExecutor, placeholderRouteCallback, preference);
            mRouter2.transferTo(route);
            assertThat(successLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            RoutingController newController = controllers.get(0);
            assertThat(newController.getDeselectableRoutes())
                    .comparingElementsUsing(ROUTE_HAS_ORIGINAL_ID)
                    .containsExactly(ROUTE_ID1);

            // Make sure ROUTE_ID1 does not match FEATURE_SPECIAL.
            assertThat(mRouter2.getRoutes())
                    .comparingElementsUsing(ROUTE_HAS_ORIGINAL_ID)
                    .doesNotContain(ROUTE_ID1);

        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterTransferCallback(transferCallback);
            mRouter2.unregisterRouteCallback(placeholderRouteCallback);
        }
    }

    @Test
    public void testRoutingControllerTransferToRoute() throws Exception {
        setUpStubProvider();

        final List<String> sampleRouteType = new ArrayList<>();
        sampleRouteType.add(FEATURE_SAMPLE);

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteType);
        MediaRoute2Info routeToBegin = routes.get(ROUTE_ID1);
        assertThat(routeToBegin).isNotNull();

        final CountDownLatch onTransferLatch = new CountDownLatch(1);
        final CountDownLatch onControllerUpdatedLatch = new CountDownLatch(1);
        final List<RoutingController> controllers = new ArrayList<>();

        // Create session with ROUTE_ID1
        TransferCallback transferCallback = new TransferCallback() {
            @Override
            public void onTransfer(RoutingController oldController,
                    RoutingController newController) {
                assertThat(oldController).isEqualTo(mRouter2.getSystemController());
                assertThat(getOriginalRouteIds(newController.getSelectedRoutes()).contains(
                        ROUTE_ID1)).isTrue();
                controllers.add(newController);
                onTransferLatch.countDown();
            }
        };

        ControllerCallback controllerCallback =
                new ControllerCallback() {
                    @Override
                    public void onControllerUpdated(RoutingController controller) {
                        if (onTransferLatch.getCount() != 0
                                || !TextUtils.equals(
                                        controllers.get(0).getId(), controller.getId())) {
                            return;
                        }

                        if (getOriginalRouteIds(controller.getSelectedRoutes())
                                .contains(ROUTE_ID5_TO_TRANSFER_TO)) {
                            assertThat(controller.getSelectedRoutes()).hasSize(1);
                            assertThat(getOriginalRouteIds(controller.getSelectedRoutes()))
                                    .doesNotContain(ROUTE_ID1);
                            onControllerUpdatedLatch.countDown();
                        }
                    }
                };

        // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        try {
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.transferTo(routeToBegin);
            assertThat(onTransferLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            assertThat(controllers).hasSize(1);

            // Transfer to ROUTE_ID5_TO_TRANSFER_TO
            MediaRoute2Info routeToTransferTo = routes.get(ROUTE_ID5_TO_TRANSFER_TO);
            assertThat(routeToTransferTo).isNotNull();

            mRouter2.registerControllerCallback(mExecutor, controllerCallback);
            mRouter2.transferTo(routeToTransferTo);
            assertThat(onControllerUpdatedLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterControllerCallback(controllerCallback);
            mRouter2.unregisterTransferCallback(transferCallback);
        }
    }

    @Test
    public void testControllerCallbackUnregister() throws Exception {
        setUpStubProvider();

        final List<String> sampleRouteType = new ArrayList<>();
        sampleRouteType.add(FEATURE_SAMPLE);

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteType);
        MediaRoute2Info routeToBegin = routes.get(ROUTE_ID1);
        assertThat(routeToBegin).isNotNull();

        final CountDownLatch onTransferLatch = new CountDownLatch(1);
        final CountDownLatch onControllerUpdatedLatch = new CountDownLatch(1);
        final List<RoutingController> controllers = new ArrayList<>();

        // Create session with ROUTE_ID1
        TransferCallback transferCallback = new TransferCallback() {
            @Override
            public void onTransfer(RoutingController oldController,
                    RoutingController newController) {
                assertThat(oldController).isEqualTo(mRouter2.getSystemController());
                assertThat(getOriginalRouteIds(newController.getSelectedRoutes()).contains(
                        ROUTE_ID1)).isTrue();
                controllers.add(newController);
                onTransferLatch.countDown();
            }
        };
        ControllerCallback controllerCallback =
                new ControllerCallback() {
                    @Override
                    public void onControllerUpdated(RoutingController controller) {
                        if (onTransferLatch.getCount() != 0
                                || !TextUtils.equals(
                                        mRouter2.getSystemController().getId(),
                                        controller.getId())) {
                            return;
                        }

                        if (getOriginalRouteIds(controller.getSelectedRoutes())
                                .contains(ROUTE_ID5_TO_TRANSFER_TO)) {
                            assertThat(controller.getSelectedRoutes()).hasSize(1);
                            assertThat(getOriginalRouteIds(controller.getSelectedRoutes()))
                                    .doesNotContain(ROUTE_ID1);
                            onControllerUpdatedLatch.countDown();
                        }
                    }
                };

        // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        try {
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.transferTo(routeToBegin);
            assertThat(onTransferLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();

            assertThat(controllers).hasSize(1);

            mRouter2.registerControllerCallback(mExecutor, controllerCallback);
            // Transfer to ROUTE_ID5_TO_TRANSFER_TO
            MediaRoute2Info routeToTransferTo = routes.get(ROUTE_ID5_TO_TRANSFER_TO);
            assertThat(routeToTransferTo).isNotNull();

            mRouter2.unregisterControllerCallback(controllerCallback);
            mRouter2.transferTo(routeToTransferTo);
            assertThat(onControllerUpdatedLatch.await(WAIT_MS, TimeUnit.MILLISECONDS)).isFalse();
        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterControllerCallback(controllerCallback);
            mRouter2.unregisterTransferCallback(transferCallback);
        }
    }

    // TODO: Add tests for onStop() when provider releases the session.
    @Test
    public void testStop() throws Exception {
        setUpStubProvider();

        final List<String> sampleRouteType = new ArrayList<>();
        sampleRouteType.add(FEATURE_SAMPLE);

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteType);
        MediaRoute2Info routeTransferFrom = routes.get(ROUTE_ID1);
        assertThat(routeTransferFrom).isNotNull();

        final CountDownLatch onTransferLatch = new CountDownLatch(1);
        final CountDownLatch onStopLatch = new CountDownLatch(1);
        final AtomicReference<String> expectedControllerId = new AtomicReference<>();
        final List<RoutingController> controllers = new ArrayList<>();

        TransferCallback transferCallback =
                new TransferCallback() {
                    @Override
                    public void onTransfer(
                            RoutingController oldController, RoutingController newController) {
                        assertThat(oldController).isEqualTo(mRouter2.getSystemController());
                        assertThat(
                                        getOriginalRouteIds(newController.getSelectedRoutes())
                                                .contains(ROUTE_ID1))
                                .isTrue();
                        expectedControllerId.set(newController.getId());
                        controllers.add(newController);
                        onTransferLatch.countDown();
                    }

                    @Override
                    public void onStop(RoutingController controller) {
                        if (onTransferLatch.getCount() != 0
                                || !TextUtils.equals(
                                        expectedControllerId.get(), controller.getId())) {
                            return;
                        }
                        onStopLatch.countDown();
                    }
                };

        // We want to verify that our ControllerCallback only fires once, for the call to transferTo
        // for ROUTE_ID1. This queue stores the selected routes for any invocations of the
        // callback for our stub controller.
        BlockingQueue<List<String>> controllerUpdatedCalls = new LinkedBlockingQueue<>();

        ControllerCallback controllerCallback =
                new ControllerCallback() {
                    @Override
                    public void onControllerUpdated(RoutingController controller) {
                        if (TextUtils.equals(expectedControllerId.get(), controller.getId())) {
                            controllerUpdatedCalls.add(
                                    controller.getSelectedRoutes().stream()
                                            .map(i -> i.getOriginalId())
                                            .toList());
                        }
                    }
                };

        // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        try {
            mRouter2.registerControllerCallback(mExecutor, controllerCallback);

            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.transferTo(routeTransferFrom);
            assertThat(onTransferLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
            assertThat(controllerUpdatedCalls.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                    .containsExactlyElementsIn(List.of(ROUTE_ID1));

            assertThat(controllers).hasSize(1);
            RoutingController controller = controllers.get(0);

            mRouter2.stop();

            // Select ROUTE_ID5_TO_TRANSFER_TO
            MediaRoute2Info routeToSelect = routes.get(ROUTE_ID4_TO_SELECT_AND_DESELECT);
            assertThat(routeToSelect).isNotNull();

            // The selectRoute call should be ignored, and onControllerUpdated() shouldn't be
            // called a second time.
            controller.selectRoute(routeToSelect);
            assertThat(controllerUpdatedCalls.poll(WAIT_MS, TimeUnit.MILLISECONDS)).isNull();

            // onStop should be called.
            assertThat(onStopLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterControllerCallback(controllerCallback);
            mRouter2.unregisterTransferCallback(transferCallback);
        }
    }

    @Test
    public void testRoutingControllerRelease() throws Exception {
        setUpStubProvider();

        final List<String> sampleRouteType = new ArrayList<>();
        sampleRouteType.add(FEATURE_SAMPLE);

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteType);
        MediaRoute2Info routeTransferFrom = routes.get(ROUTE_ID1);
        assertThat(routeTransferFrom).isNotNull();

        final CountDownLatch onTransferLatch = new CountDownLatch(1);
        final CountDownLatch onStopLatch = new CountDownLatch(1);
        final AtomicReference<String> expectedControllerId = new AtomicReference<>();
        final List<RoutingController> controllers = new ArrayList<>();

        TransferCallback transferCallback =
                new TransferCallback() {
                    @Override
                    public void onTransfer(
                            RoutingController oldController, RoutingController newController) {
                        assertThat(oldController).isEqualTo(mRouter2.getSystemController());
                        assertThat(
                                        getOriginalRouteIds(newController.getSelectedRoutes())
                                                .contains(ROUTE_ID1))
                                .isTrue();
                        expectedControllerId.set(newController.getId());
                        controllers.add(newController);
                        onTransferLatch.countDown();
                    }

                    @Override
                    public void onStop(RoutingController controller) {
                        if (onTransferLatch.getCount() != 0
                                || !TextUtils.equals(
                                        expectedControllerId.get(), controller.getId())) {
                            return;
                        }
                        onStopLatch.countDown();
                    }
                };

        // We want to verify that our ControllerCallback only fires once, for the call to transferTo
        // for ROUTE_ID1. This queue stores the selected routes for any invocations of the
        // callback for our stub controller.
        BlockingQueue<List<String>> controllerUpdatedCalls = new LinkedBlockingQueue<>();

        ControllerCallback controllerCallback =
                new ControllerCallback() {
                    @Override
                    public void onControllerUpdated(RoutingController controller) {
                        if (TextUtils.equals(expectedControllerId.get(), controller.getId())) {
                            controllerUpdatedCalls.add(
                                    controller.getSelectedRoutes().stream()
                                            .map(MediaRoute2Info::getOriginalId)
                                            .toList());
                        }
                    }
                };

       // TODO: Remove this once the MediaRouter2 becomes always connected to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        try {
            mRouter2.registerTransferCallback(mExecutor, transferCallback);
            mRouter2.registerControllerCallback(mExecutor, controllerCallback);
            mRouter2.transferTo(routeTransferFrom);
            assertThat(onTransferLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
            assertThat(controllerUpdatedCalls.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                    .containsExactlyElementsIn(List.of(ROUTE_ID1));

            assertThat(controllers).hasSize(1);
            RoutingController controller = controllers.get(0);

            // Release controller. Future calls should be ignored.
            controller.release();

            // Select ROUTE_ID5_TO_TRANSFER_TO
            MediaRoute2Info routeToSelect = routes.get(ROUTE_ID4_TO_SELECT_AND_DESELECT);
            assertThat(routeToSelect).isNotNull();

            // The selectRoute call should be ignored, and onControllerUpdated() shouldn't be
            // called a second time.
            controller.selectRoute(routeToSelect);
            assertThat(controllerUpdatedCalls.poll(WAIT_MS, TimeUnit.MILLISECONDS)).isNull();

            // onStop should be called.
            assertThat(onStopLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            releaseControllers(controllers);
            mRouter2.unregisterRouteCallback(routeCallback);
            mRouter2.unregisterControllerCallback(controllerCallback);
            mRouter2.unregisterTransferCallback(transferCallback);
        }
    }

    // TODO: Consider adding tests with bluetooth connection/disconnection.
    @Test
    public void testGetSystemController() {
        final RoutingController systemController = mRouter2.getSystemController();
        assertThat(systemController).isNotNull();
        assertThat(systemController.isReleased()).isFalse();

        for (MediaRoute2Info route : systemController.getSelectedRoutes()) {
            assertThat(route.isSystemRoute()).isTrue();
        }
    }

    @Test
    public void getInstance_withoutSystemRoutingPermissions_fetchesOnlyDefaultSystemRoute() {
        // MR2 needs a LIVE_AUDIO discovery preference to not filter out system routes.
        mRouter2.registerRouteCallback(
                mExecutor, mRouterDummyCallback, LIVE_AUDIO_DISCOVERY_PREFERENCE);
        assertThat(mRouter2.getRoutes())
                .comparingElementsUsing(ROUTE_HAS_ORIGINAL_ID)
                .containsExactly(DEFAULT_ROUTE_ID);
    }

    @Test
    public void testGetControllers() {
        List<RoutingController> controllers = mRouter2.getControllers();
        assertThat(controllers).isNotNull();
        assertThat(controllers.isEmpty()).isFalse();
        assertThat(controllers.get(0)).isSameInstanceAs(mRouter2.getSystemController());
    }

    @Test
    public void testGetController() {
        String systemControllerId = mRouter2.getSystemController().getId();
        RoutingController controllerById = mRouter2.getController(systemControllerId);
        assertThat(controllerById).isNotNull();
        assertThat(controllerById.getId()).isEqualTo(systemControllerId);
    }

    @Test
    public void testVolumeHandlingWhenVolumeFixed() {
        if (!mAudioManager.isVolumeFixed()) {
            return;
        }
        MediaRoute2Info selectedSystemRoute =
                mRouter2.getSystemController().getSelectedRoutes().get(0);
        assertThat(selectedSystemRoute.getVolumeHandling())
                .isEqualTo(MediaRoute2Info.PLAYBACK_VOLUME_FIXED);
    }

    @Test
    @ApiTest(apis = {"android.media.MediaRouter2.RouteCallback#onRoutesUpdated"})
    public void testCallbacksAreCalledWhenVolumeChanged() throws Exception {
        if (mAudioManager.isVolumeFixed()) {
            return;
        }

        final int maxVolume = mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        final int minVolume = mAudioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC);
        final int originalVolume = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC);

        MediaRoute2Info selectedSystemRoute =
                mRouter2.getSystemController().getSelectedRoutes().get(0);

        assertThat(selectedSystemRoute.getVolumeMax()).isEqualTo(maxVolume);
        assertThat(selectedSystemRoute.getVolume()).isEqualTo(originalVolume);
        assertThat(selectedSystemRoute.getVolumeHandling()).isEqualTo(PLAYBACK_VOLUME_VARIABLE);

        final int targetVolume = originalVolume == minVolume
                ? originalVolume + 1 : originalVolume - 1;
        final CountDownLatch volumeUpdatedLatch = new CountDownLatch(1);
        RouteCallback routeCallback =
                new RouteCallback() {
                    @Override
                    public void onRoutesUpdated(List<MediaRoute2Info> routes) {
                        for (MediaRoute2Info route : routes) {
                            if (route.getId().equals(selectedSystemRoute.getId())
                                    && route.getVolume() == targetVolume) {
                                volumeUpdatedLatch.countDown();
                                break;
                            }
                        }
                    }
                };

        mRouter2.registerRouteCallback(mExecutor, routeCallback, LIVE_AUDIO_DISCOVERY_PREFERENCE);
        try {
            mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVolume, 0);
            assertThat(volumeUpdatedLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            mRouter2.unregisterRouteCallback(routeCallback);
            mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, originalVolume, 0);
        }
    }

    @Test
    public void adjustSelectedRouteVolume_callsOnControlledUpdated() throws InterruptedException {
        if (mAudioManager.isVolumeFixed()) {
            return;
        }

        final int maxVolume = mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        final int minVolume = mAudioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC);
        final int originalVolume = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC);

        MediaRoute2Info selectedSystemRoute =
                mRouter2.getSystemController().getSelectedRoutes().get(0);

        assertThat(selectedSystemRoute.getVolumeMax()).isEqualTo(maxVolume);
        assertThat(selectedSystemRoute.getVolume()).isEqualTo(originalVolume);
        assertThat(selectedSystemRoute.getVolumeHandling()).isEqualTo(PLAYBACK_VOLUME_VARIABLE);

        final int targetVolume =
                originalVolume == minVolume ? originalVolume + 1 : originalVolume - 1;
        final CountDownLatch volumeUpdatedLatch = new CountDownLatch(1);

        ControllerCallback callback =
                new ControllerCallback() {
                    @Override
                    public void onControllerUpdated(@NonNull RoutingController controller) {
                        if (!TextUtils.equals(
                                controller.getId(), mRouter2.getSystemController().getId())) {
                            return;
                        }
                        MediaRoute2Info controllerSelectedRoute =
                                controller.getSelectedRoutes().get(0);

                        if (controllerSelectedRoute.getVolume() == targetVolume) {
                            volumeUpdatedLatch.countDown();
                        }
                    }
                };

        // Register a route callback for the router to connect to the service.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(mExecutor, routeCallback, EMPTY_DISCOVERY_PREFERENCE);

        mRouter2.registerControllerCallback(mExecutor, callback);
        try {
            mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVolume, 0);
            assertThat(volumeUpdatedLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            mRouter2.unregisterControllerCallback(callback);
            mRouter2.unregisterRouteCallback(routeCallback);
            mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, originalVolume, 0);
        }
    }

    @Test
    public void testGettingSystemMediaRouter2WithoutPermissionThrowsSecurityException() {
        // Make sure that the permission is not given.
        assertThat(mContext.checkSelfPermission(Manifest.permission.MEDIA_CONTENT_CONTROL))
                .isNotEqualTo(PackageManager.PERMISSION_GRANTED);

        assertThat(mContext.checkSelfPermission(Manifest.permission.MEDIA_ROUTING_CONTROL))
                .isNotEqualTo(PackageManager.PERMISSION_GRANTED);

        try {
            var result = MediaRouter2.getInstance(mContext, mContext.getPackageName());
            fail("Expected security exception was not thrown. Result: " + result);
        } catch (SecurityException e) {
            // Expected.
        } catch (IllegalStateException e) {
            fail("Expected exception was not thrown but IllegalStateException was thrown.");
        }
    }

    @Test
    public void markCallbacksAsTested() {
        // Due to CTS coverage tool's bug, it doesn't count the callback methods as tested even if
        // we have tests for them. This method just directly calls those methods so that the tool
        // can recognize the callback methods as tested.

        RouteCallback routeCallback = new RouteCallback() {};
        routeCallback.onRoutesAdded(null);
        routeCallback.onRoutesChanged(null);
        routeCallback.onRoutesRemoved(null);
        routeCallback.onRoutesUpdated(null);

        TransferCallback transferCallback = new TransferCallback() {};
        transferCallback.onTransfer(null, null);
        transferCallback.onTransferFailure(null);

        ControllerCallback controllerCallback = new ControllerCallback() {};
        controllerCallback.onControllerUpdated(null);

        OnGetControllerHintsListener listener = route -> null;
        listener.onGetControllerHints(null);
    }

    @Test
    @ApiTest(apis = {"android.media.MediaRouter2.RoutingController#getRoutingSessionInfo"})
    public void getRoutingSessionInfo_returnsNonNullSession() {
        // System controller is always available regardless of MediaRouter2 state.
        RoutingController controller = mRouter2.getSystemController();
        RoutingSessionInfo sessionInfo = controller.getRoutingSessionInfo();
        assertThat(sessionInfo).isNotNull();
    }

    @Test
    public void testShowSystemOutputSwitcherReturnsTrue() throws InterruptedException {
        boolean isDialogShown = mRouter2.showSystemOutputSwitcher();

        // Wait for the dialog to show before dismissing it.
        Thread.sleep(WAIT_MS);

        // Dismiss the system output switcher dialog in order to clean up, leaving the device in
        // the same state as it was when the test started.
        InstrumentationRegistry.getInstrumentation().getContext().sendBroadcast(
                new Intent(ACTION_CLOSE_SYSTEM_DIALOGS).setFlags(FLAG_RECEIVER_FOREGROUND));

        assertThat(isDialogShown).isTrue();
    }

    @Test
    public void setRouteListingPreference_withIllegalPackageName_throws() {
        // Package name does not belong to caller.
        Assert.assertThrows(
                IllegalArgumentException.class,
                () ->
                        setRouteListingPreferenceWithComponentName(
                                new ComponentName(
                                        /* package= */ "android",
                                        /* class= */ getClass().getCanonicalName())));
    }

    @Test
    public void setRouteListingPreference_withInvalidClassName_throws() {
        Assert.assertThrows(
                IllegalArgumentException.class,
                () ->
                        setRouteListingPreferenceWithComponentName(
                                new ComponentName(mContext.getPackageName(), "invalidClassName")));
    }

    @Test
    public void setRouteListingPreference_withServiceComponentName_throws() {
        Assert.assertThrows(
                IllegalArgumentException.class,
                () ->
                        setRouteListingPreferenceWithComponentName(
                                new ComponentName(mContext, SimpleMediaBrowserService.class)));
    }

    @Test
    public void setRouteListingPreference_callsOnRouteListingPreferenceChanged()
            throws InterruptedException {
        assertThat(mRouter2.getRouteListingPreference()).isNull();

        RouteListingPreference testPreference = new RouteListingPreference.Builder().build();
        CountDownLatch preferenceChangedLatch = new CountDownLatch(1);
        Consumer<RouteListingPreference> callback =
                (preference) -> {
                    if (Objects.equals(preference, testPreference)) {
                        preferenceChangedLatch.countDown();
                    }
                };

        try {
            mRouter2.registerRouteListingPreferenceUpdatedCallback(mExecutor, callback);

            mRouter2.setRouteListingPreference(testPreference);
            assertThat(preferenceChangedLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        } finally {
            mRouter2.unregisterRouteListingPreferenceUpdatedCallback(callback);
        }
    }

    @Test
    public void
            setRouteListingPreference_withSamePreference_doesNotCallOnRouteListingPreferenceChanged()
                    throws InterruptedException {
        RouteListingPreference testPreference = new RouteListingPreference.Builder().build();
        CountDownLatch preferenceChangedLatch = new CountDownLatch(2);
        Consumer<RouteListingPreference> callback =
                (preference) -> {
                    if (Objects.equals(preference, testPreference)) {
                        preferenceChangedLatch.countDown();
                    }
                };
        mResourceReleaser.add(
                () -> mRouter2.unregisterRouteListingPreferenceUpdatedCallback(callback));
        mRouter2.registerRouteListingPreferenceUpdatedCallback(mExecutor, callback);

        mRouter2.setRouteListingPreference(testPreference);
        mRouter2.setRouteListingPreference(testPreference);

        assertThat(preferenceChangedLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isFalse();
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void proxyRouterSetSuggestedDeviceInfo_notifiesCallback() throws InterruptedException {
        testRouterSetsSuggestedDeviceInfoAndNotifiesCallback(
                getProxyRouter(), getProxyRouter(), /* registerRouteCallback= */ true);
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void localRouterSetSuggestedDeviceInfo_notifiesCallback() throws InterruptedException {
        testRouterSetsSuggestedDeviceInfoAndNotifiesCallback(
                mRouter2, mRouter2, /* registerRouteCallback= */ true);
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void proxyRouterSetSuggestedDeviceInfo_notifiesCallback_inLocalRouter()
            throws InterruptedException {
        testRouterSetsSuggestedDeviceInfoAndNotifiesCallback(
                getProxyRouter(), mRouter2, /* registerRouteCallback= */ true);
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void localRouterSetSuggestedDeviceInfo_notifiesCallback_inProxyRouter()
            throws InterruptedException {
        testRouterSetsSuggestedDeviceInfoAndNotifiesCallback(
                mRouter2, getProxyRouter(), /* registerRouteCallback= */ true);
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void localRouterSetSuggestions_withoutSettingRouteCallback_notifiesCallback()
            throws InterruptedException {
        testRouterSetsSuggestedDeviceInfoAndNotifiesCallback(
                mRouter2, mRouter2, /* registerRouteCallback= */ false);
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void proxyRouterClearsSuggestions_callbackNotified() throws InterruptedException {
        testRouterClearsSuggestionAndNotifiesCallback(getProxyRouter());
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void localRouterClearsSuggestions_callbackNotified() throws InterruptedException {
        testRouterClearsSuggestionAndNotifiesCallback(mRouter2);
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void proxyRouterRequestSuggestion_callbackNotified() throws InterruptedException {
        MediaRouter2 proxyRouter = getProxyRouter();
        TestDeviceSuggestionsUpdatesCallback callback = new TestDeviceSuggestionsUpdatesCallback();
        proxyRouter.registerDeviceSuggestionsUpdatesCallback(mExecutor, callback);

        try {
            proxyRouter.notifyDeviceSuggestionRequested();

            assertThat(callback.mSuggestionRequestedLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                    .isTrue();
        } finally {
            proxyRouter.unregisterDeviceSuggestionsUpdatesCallback(callback);
        }
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void localRouterRequestSuggestion_callbackNotNotified() throws InterruptedException {
        MediaRouter2 proxyRouter = getProxyRouter();
        TestDeviceSuggestionsUpdatesCallback localCallback =
                new TestDeviceSuggestionsUpdatesCallback();
        TestDeviceSuggestionsUpdatesCallback proxyCallback =
                new TestDeviceSuggestionsUpdatesCallback();
        mRouter2.registerDeviceSuggestionsUpdatesCallback(mExecutor, localCallback);
        proxyRouter.registerDeviceSuggestionsUpdatesCallback(mExecutor, proxyCallback);

        try {
            mRouter2.notifyDeviceSuggestionRequested();

            assertThat(
                            localCallback.mSuggestionRequestedLatch.await(
                                    TIMEOUT_MS, TimeUnit.MILLISECONDS))
                    .isFalse();
            assertThat(
                            proxyCallback.mSuggestionRequestedLatch.await(
                                    TIMEOUT_MS, TimeUnit.MILLISECONDS))
                    .isFalse();
        } finally {
            mRouter2.unregisterDeviceSuggestionsUpdatesCallback(localCallback);
            proxyRouter.unregisterDeviceSuggestionsUpdatesCallback(proxyCallback);
        }
    }

    private void testRouterSetsSuggestedDeviceInfoAndNotifiesCallback(
            MediaRouter2 suggestingRouter,
            MediaRouter2 suggestedRouter,
            boolean registerRouteCallback)
            throws InterruptedException {
        if (registerRouteCallback) {
            mRouter2.registerRouteCallback(
                    mExecutor, mRouterDummyCallback, EMPTY_DISCOVERY_PREFERENCE);
        }
        SuggestedDeviceInfo.Builder builder =
                new SuggestedDeviceInfo.Builder("DEVICE_DISPLAY_NAME", "ROUTE_ID", 0);
        Bundle extras = new Bundle();
        extras.putString(TEST_KEY, TEST_VALUE);
        List<SuggestedDeviceInfo> suggestedDeviceInfo = List.of(builder.setExtras(extras).build());
        TestDeviceSuggestionsUpdatesCallback callback = new TestDeviceSuggestionsUpdatesCallback();
        mResourceReleaser.add(
                () -> {
                    suggestedRouter.unregisterDeviceSuggestionsUpdatesCallback(callback);
                    suggestingRouter.clearDeviceSuggestions();
                    // teardown() unregisters the local router before mResourceReleaser runs.
                    // Because of this, the call above to clear device suggestions does not
                    // propagate from the suggesting router to the suggested router when the
                    // suggesting router is a proxy router and the suggested router is a local
                    // router. Local MediaRouter2 cleans up device suggestions from other providers
                    // when unregistered. However, it does not clear the suggestion set by the
                    // proxy router in this case because it has the same package name as the
                    // proxy router. We clear device suggestions from the local router too to ensure
                    // a clean slate for next tests. clearDeviceSuggestions does not clear all the
                    // suggestions but just the ones set by the package that has its instance. It
                    // works here for the same reason - both routers have the same package name.
                    suggestedRouter.clearDeviceSuggestions();
                });
        suggestedRouter.registerDeviceSuggestionsUpdatesCallback(mExecutor, callback);
        suggestingRouter.setDeviceSuggestions(suggestedDeviceInfo);

        assertThat(callback.mSuggestionChangedLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                .isTrue();
        assertThat(callback.mLastSuggestingPackage).isEqualTo(mContext.getPackageName());
        assertThat(callback.mLastSuggestedDeviceInfo).isEqualTo(suggestedDeviceInfo);
        assertThat(callback.mLastSuggestedDeviceInfo.get(0).getExtras().getString(TEST_KEY))
                .isEqualTo(TEST_VALUE);
        Map<String, List<SuggestedDeviceInfo>> suggestions = suggestedRouter.getDeviceSuggestions();
        assertThat(suggestions).hasSize(1);
        List<SuggestedDeviceInfo> selfSuggestion = suggestions.get(mContext.getPackageName());
        assertThat(selfSuggestion).isEqualTo(suggestedDeviceInfo);
        assertThat(selfSuggestion.get(0).getExtras().getString(TEST_KEY)).isEqualTo(TEST_VALUE);
    }

    private void testRouterClearsSuggestionAndNotifiesCallback(MediaRouter2 router)
            throws InterruptedException {
        mRouter2.registerRouteCallback(mExecutor, mRouterDummyCallback, EMPTY_DISCOVERY_PREFERENCE);
        SuggestedDeviceInfo.Builder builder =
                new SuggestedDeviceInfo.Builder("DEVICE_DISPLAY_NAME", "ROUTE_ID", 0);
        List<SuggestedDeviceInfo> suggestedDeviceInfo = List.of(builder.build());
        TestDeviceSuggestionsUpdatesCallback callback = new TestDeviceSuggestionsUpdatesCallback();
        router.registerDeviceSuggestionsUpdatesCallback(mExecutor, callback);
        mResourceReleaser.add(() -> router.unregisterDeviceSuggestionsUpdatesCallback(callback));

        router.setDeviceSuggestions(suggestedDeviceInfo);
        router.clearDeviceSuggestions();

        assertThat(callback.mSuggestionClearedLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
                .isTrue();
        assertThat(callback.mLastSuggestingPackage).isEqualTo(mContext.getPackageName());
        assertThat(callback.mLastSuggestedDeviceInfo).isNull();
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void proxyRouterGetSuggestedDeviceInfo() {
        testRouterGetSuggestedDeviceInfo(getProxyRouter());
    }

    @RequiresFlagsEnabled({FLAG_ENABLE_SUGGESTED_DEVICE_API})
    @Test
    public void localRouterGetSuggestedDeviceInfo() {
        testRouterGetSuggestedDeviceInfo(mRouter2);
    }

    private void testRouterGetSuggestedDeviceInfo(MediaRouter2 router) {
        mRouter2.registerRouteCallback(mExecutor, mRouterDummyCallback, EMPTY_DISCOVERY_PREFERENCE);
        SuggestedDeviceInfo.Builder builder =
                new SuggestedDeviceInfo.Builder("DEVICE_DISPLAY_NAME", "ROUTE_ID", 0);
        List<SuggestedDeviceInfo> suggestedDeviceInfo = List.of(builder.build());

        router.setDeviceSuggestions(suggestedDeviceInfo);

        Map<String, List<SuggestedDeviceInfo>> suggestions = router.getDeviceSuggestions();
        assertThat(suggestions.get(mContext.getPackageName())).isEqualTo(suggestedDeviceInfo);

        router.clearDeviceSuggestions();
    }

    private static class TestDeviceSuggestionsUpdatesCallback
            implements DeviceSuggestionsUpdatesCallback {

        String mLastSuggestingPackage = null;
        List<SuggestedDeviceInfo> mLastSuggestedDeviceInfo = null;
        CountDownLatch mSuggestionChangedLatch = new CountDownLatch(1);
        CountDownLatch mSuggestionRequestedLatch = new CountDownLatch(1);
        CountDownLatch mSuggestionClearedLatch = new CountDownLatch(1);

        @Override
        public void onSuggestionsUpdated(
                String suggestingPackageName, List<SuggestedDeviceInfo> suggestedDeviceInfo) {
            mLastSuggestingPackage = suggestingPackageName;
            mLastSuggestedDeviceInfo = suggestedDeviceInfo;
            mSuggestionChangedLatch.countDown();
        }

        @Override
        public void onSuggestionsCleared(String suggestingPackageName) {
            mLastSuggestingPackage = suggestingPackageName;
            mLastSuggestedDeviceInfo = null;
            mSuggestionClearedLatch.countDown();
        }

        @Override
        public void onSuggestionsRequested() {
            mSuggestionRequestedLatch.countDown();
        }
    }

    @Test
    public void getRouteListingPreference_returnsLastSetPreference() {
        RouteListingPreference testPreference = new RouteListingPreference.Builder().build();

        mRouter2.setRouteListingPreference(testPreference);
        assertThat(mRouter2.getRouteListingPreference()).isEqualTo(testPreference);
    }

    @Test
    public void getRouteListingPreference_withNoSetPreference_returnsNull() {
        assertThat(mRouter2.getRouteListingPreference()).isNull();
    }

    @RequiresFlagsEnabled({
        FLAG_ENABLE_PRIVILEGED_ROUTING_FOR_MEDIA_ROUTING_CONTROL
    })
    @Test
    public void transferMethods_setTheCorrectTransferInitData() throws Exception {
        setUpStubProvider();

        List<String> sampleRouteFeature = new ArrayList<>();
        sampleRouteFeature.add(FEATURE_SAMPLE);
        // We don't need callbacks from  MediaRouter2, but we need to be registered to the
        // system_server in order to make transfers.
        RouteCallback routeCallback = new RouteCallback() {};
        mRouter2.registerRouteCallback(
                mExecutor,
                routeCallback,
                new RouteDiscoveryPreference.Builder(sampleRouteFeature, /* activeScan= */ true)
                        .build());
        mResourceReleaser.add(() -> mRouter2.unregisterRouteCallback(routeCallback));

        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(sampleRouteFeature);
        MediaRoute2Info route = routes.get(ROUTE_ID1);
        assertThat(route).isNotNull();

        List<RoutingController> controllers = new ArrayList<>();
        mResourceReleaser.add(mRouter2::stop);
        CountDownLatch successLatch = new CountDownLatch(1);
        AtomicBoolean transferFailed = new AtomicBoolean(false);
        TransferCallback transferCallback =
                new TransferCallback() {
                    @Override
                    public void onTransfer(
                            @NonNull RoutingController oldController,
                            @NonNull RoutingController newController) {
                        controllers.add(newController);
                        successLatch.countDown();
                    }

                    @Override
                    public void onTransferFailure(MediaRoute2Info requestedRoute) {
                        transferFailed.set(true);
                    }
                };
        mRouter2.registerTransferCallback(mExecutor, transferCallback);
        mResourceReleaser.add(() -> mRouter2.unregisterTransferCallback(transferCallback));

        mRouter2.transferTo(route);
        assertThat(successLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        assertThat(transferFailed.get()).isFalse();

        RoutingController remoteController = controllers.get(controllers.size() - 1);
        assertThat(remoteController.getSelectedRoutes().get(0).getId()).isEqualTo(route.getId());
        assertThat(remoteController.wasTransferInitiatedBySelf()).isTrue();
        assertThat(remoteController.getRoutingSessionInfo().getTransferReason())
                .isEqualTo(RoutingSessionInfo.TRANSFER_REASON_APP);

        MediaRouter2 proxyRouter = getProxyRouter();
        CountDownLatch proxyControllerUpdateLatch = new CountDownLatch(1);
        ControllerCallback proxyControllerCallback =
                new ControllerCallback() {
                    @Override
                    public void onControllerUpdated(@NonNull RoutingController controller) {
                        if (controller.getId().equals(remoteController.getId())
                                && controller.getRoutingSessionInfo().getTransferReason()
                                        == RoutingSessionInfo.TRANSFER_REASON_SYSTEM_REQUEST) {
                            proxyControllerUpdateLatch.countDown();
                        }
                    }
                };
        proxyRouter.registerControllerCallback(mExecutor, proxyControllerCallback);
        mResourceReleaser.add(
                () -> proxyRouter.unregisterControllerCallback(proxyControllerCallback));
        while (!createRouteMap(proxyRouter.getRoutes()).containsKey(ROUTE_ID5_TO_TRANSFER_TO)) {
            // TODO b/339583417 - Remove this busy wait once we fix the underlying bug in proxy
            // routers.
            Thread.sleep(500);
        }
        proxyRouter.transferTo(
                createRouteMap(proxyRouter.getRoutes()).get(ROUTE_ID5_TO_TRANSFER_TO));
        assertThat(proxyControllerUpdateLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
        RoutingController controller = proxyRouter.getControllers().get(1);
        assertThat(controller.getRoutingSessionInfo().getTransferReason())
                .isEqualTo(RoutingSessionInfo.TRANSFER_REASON_SYSTEM_REQUEST);
        assertThat(controller.wasTransferInitiatedBySelf()).isTrue();
    }

    @RequiresFlagsEnabled(FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    @Test
    public void sessionCreationParamsBuilder() {
        long requestId = 1000L;
        String targetPackageName = "com.android.cts.packagename";
        String initialRouteId = "initial_route_id";
        Bundle sessionHints = new Bundle();
        sessionHints.putString("key", "value");

        SessionCreationParams params =
                new SessionCreationParams.Builder(requestId, targetPackageName, initialRouteId)
                        .setSessionHints(sessionHints)
                        .build();

        assertThat(params.getRequestId()).isEqualTo(requestId);
        assertThat(params.getTargetPackageName()).isEqualTo(targetPackageName);
        assertThat(params.getInitiallySelectedRouteId()).isEqualTo(initialRouteId);
        assertThat(params.getSessionHints()).hasSize(1);
        assertThat(params.getSessionHints().getString("key")).isEqualTo("value");
    }

    @RequiresFlagsEnabled(FLAG_ENABLE_MIRRORING_IN_MEDIA_ROUTER_2)
    @Test
    public void releaseSession_withNoActiveDiscoveryPrefs_unbindsService() throws Exception {
        RouteCallback routeCallback = new RouteCallback() {};
        RouteDiscoveryPreference preference =
                new RouteDiscoveryPreference.Builder(List.of(FEATURE_SAMPLE), true).build();
        mRouter2.registerRouteCallback(mExecutor, routeCallback, preference);
        PollingCheck.check(
                "Service didn't start after scan start.",
                TIMEOUT_MS,
                () -> StubMediaRoute2ProviderService.getInstance() != null);
        StubMediaRoute2ProviderService service = StubMediaRoute2ProviderService.getInstance();
        service.initializeRoutes();
        service.publishRoutes();
        Map<String, MediaRoute2Info> routes = waitAndGetRoutes(preference);
        MediaRoute2Info route = routes.get(ROUTE_ID1);
        CountDownLatch successLatch = new CountDownLatch(1);
        RoutingController[] controllerHolder = new RoutingController[1];
        TransferCallback transferCallback =
                new TransferCallback() {
                    @Override
                    public void onTransfer(
                            RoutingController oldController, RoutingController newController) {
                        // Ensure this is the first and only onTransfer call we receive.
                        assertThat(controllerHolder[0]).isNull();
                        controllerHolder[0] = newController;
                        successLatch.countDown();
                    }
                };
        mRouter2.registerTransferCallback(mExecutor, transferCallback);
        mResourceReleaser.add(() -> mRouter2.unregisterTransferCallback(transferCallback));
        mRouter2.transferTo(route);
        boolean transferResult = successLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS);

        mRouter2.unregisterRouteCallback(routeCallback);
        controllerHolder[0].release();

        assertThat(transferResult).isTrue();
        PollingCheck.check(
                "Service didn't stop after releasing the session and removing discovery"
                        + " preferences.",
                TIMEOUT_MS,
                () -> StubMediaRoute2ProviderService.getInstance() == null);
    }

    private void setRouteListingPreferenceWithComponentName(ComponentName componentName) {
        mRouter2.setRouteListingPreference(
                new RouteListingPreference.Builder()
                        .setLinkedItemComponentName(componentName)
                        .build());
    }

    // Helper for getting routes easily. Uses original ID as a key
    private static Map<String, MediaRoute2Info> createRouteMap(List<MediaRoute2Info> routes) {
        Map<String, MediaRoute2Info> routeMap = new HashMap<>();
        for (MediaRoute2Info route : routes) {
            routeMap.put(route.getOriginalId(), route);
        }
        return routeMap;
    }

    private Map<String, MediaRoute2Info> waitAndGetRoutes(List<String> routeTypes)
            throws Exception {
        return waitAndGetRoutes(new RouteDiscoveryPreference.Builder(routeTypes, true).build());
    }

    private Map<String, MediaRoute2Info> waitAndGetRoutes(RouteDiscoveryPreference preference)
            throws Exception {
        CountDownLatch latch = new CountDownLatch(1);

        RouteCallback routeCallback =
                new RouteCallback() {
                    @Override
                    public void onRoutesUpdated(List<MediaRoute2Info> routes) {
                        for (MediaRoute2Info route : routes) {
                            if (!route.isSystemRoute()) {
                                latch.countDown();
                            }
                        }
                    }
                };

        mRouter2.registerRouteCallback(mExecutor, routeCallback, preference);
        try {
            latch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS);
            return createRouteMap(mRouter2.getRoutes());
        } finally {
            mRouter2.unregisterRouteCallback(routeCallback);
        }
    }

    static void releaseControllers(@NonNull List<RoutingController> controllers) {
        for (RoutingController controller : controllers) {
            controller.release();
        }
    }

    /**
     * Returns a list of original route IDs of the given route list.
     */
    private List<String> getOriginalRouteIds(@NonNull List<MediaRoute2Info> routes) {
        List<String> result = new ArrayList<>();
        for (MediaRoute2Info route : routes) {
            result.add(route.getOriginalId());
        }
        return result;
    }

    private boolean isAutomotive() {
        return mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE);
    }

    private MediaRouter2 getProxyRouter() {
        int myUid = mContext.getApplicationInfo().uid;
        String myPackageName = mContext.getPackageName();
        mUiAutomation.adoptShellPermissionIdentity(Manifest.permission.MANAGE_APP_OPS_MODES);
        AppOpsManager appOpsManager = mContext.getSystemService(AppOpsManager.class);
        // We need MEDIA_ROUTING_CONTROL to create a proxy router, to make the transfer reason be
        // SYSTEM.
        appOpsManager.setMode(
                AppOpsManager.OP_MEDIA_ROUTING_CONTROL,
                myUid,
                myPackageName,
                AppOpsManager.MODE_ALLOWED);
        mResourceReleaser.add(
                () ->
                        appOpsManager.setMode(
                                AppOpsManager.OP_MEDIA_ROUTING_CONTROL,
                                myUid,
                                mContext.getPackageName(),
                                AppOpsManager.MODE_DEFAULT));
        return MediaRouter2.getInstance(
                mContext, myPackageName, mExecutor, /* onInstanceInvalidatedListener= */ () -> {});
    }
}
