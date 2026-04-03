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
package android.companion.cts.crossdevicesync.api;

import android.companion.cts.crossdevicesync.AirplaneModeSyncDocumentImpl;
import android.companion.cts.crossdevicesync.CdmPipeImpl;
import android.companion.cts.crossdevicesync.ContextualModeSyncDocumentImpl;
import android.companion.cts.crossdevicesync.common.FakeCompanionDeviceManagerProxy;
import android.companion.cts.crossdevicesync.common.FakeFrameworkStatsLogProxy;
import android.companion.cts.crossdevicesync.common.FakeSharedPreferences;
import android.companion.cts.crossdevicesync.common.FakeUserHelper;
import android.companion.cts.crossdevicesync.common.InMemoryStorage;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.android.server.companion.datatransfer.crossdevicesync.common.Clock;
import com.android.server.companion.datatransfer.crossdevicesync.common.ClockImpl;
import com.android.server.companion.datatransfer.crossdevicesync.common.DelayedExecutor;
import com.android.server.companion.datatransfer.crossdevicesync.common.HandlerDelayedExecutorImpl;
import com.android.server.companion.datatransfer.crossdevicesync.data.DefaultTimestampProvider;
import com.android.server.companion.datatransfer.crossdevicesync.data.DeviceNodeIdProvider;
import com.android.server.companion.datatransfer.crossdevicesync.data.DeviceNodeIdProviderImpl;
import com.android.server.companion.datatransfer.crossdevicesync.data.SharedDataStoreHandle;
import com.android.server.companion.datatransfer.crossdevicesync.data.SharedDataStoreHandleFactory;
import com.android.server.companion.datatransfer.crossdevicesync.data.StringConverter;
import com.android.server.companion.datatransfer.crossdevicesync.data.storage.IStorage;
import com.android.server.companion.datatransfer.crossdevicesync.metadata.MetadataPublisher;
import com.android.server.companion.datatransfer.crossdevicesync.metadata.MetadataPublisherImpl;
import com.android.server.companion.datatransfer.crossdevicesync.network.NetworkManager;
import com.android.server.companion.datatransfer.crossdevicesync.network.NetworkManagerImpl;
import com.android.server.companion.datatransfer.crossdevicesync.network.advertiser.Advertiser;
import com.android.server.companion.datatransfer.crossdevicesync.network.advertiser.AdvertiserImpl;
import com.android.server.companion.datatransfer.crossdevicesync.network.companion.CompanionActionController;
import com.android.server.companion.datatransfer.crossdevicesync.network.companion.CompanionActionControllerImpl;
import com.android.server.companion.datatransfer.crossdevicesync.network.messenger.Messenger;
import com.android.server.companion.datatransfer.crossdevicesync.network.messenger.MessengerImpl;
import com.android.server.companion.datatransfer.crossdevicesync.network.scanner.Scanner;
import com.android.server.companion.datatransfer.crossdevicesync.network.scanner.ScannerImpl;

import com.google.android.submerge.TimestampProvider;

import java.util.concurrent.Executor;

/**
 * Entry point for the CrossDeviceSync test library.
 *
 * <p>This class provides access to simulated system components and sync documents for testing.
 */
public class CrossDeviceSyncTestLib implements AutoCloseable {
    private final CdmPipeImpl mCdmPipe;
    private final ContextualModeSyncDocumentImpl mContextualModeSyncDocument;
    private final AirplaneModeSyncDocumentImpl mAirplaneModeSyncDocument;
    private final IStorage mStorage;
    private final NetworkManager mNetworkManager;
    private final MetadataPublisher mMetadataPublisher;

    private CrossDeviceSyncTestLib(Context context) {
        mCdmPipe = new CdmPipeImpl();
        FakeCompanionDeviceManagerProxy companionDeviceManagerProxy =
                new FakeCompanionDeviceManagerProxy(context, mCdmPipe);
        FakeFrameworkStatsLogProxy frameworkStatsLogProxy = new FakeFrameworkStatsLogProxy();

        Executor mainExecutor = context.getMainExecutor();
        Clock clock = new ClockImpl();

        SharedPreferences sharedPrefs = new FakeSharedPreferences();
        DeviceNodeIdProvider nodeIdProvider = new DeviceNodeIdProviderImpl(sharedPrefs);

        mStorage = new InMemoryStorage();
        TimestampProvider timestampProvider = new DefaultTimestampProvider();

        Object networkLock = new Object();
        DelayedExecutor mainDelayedExecutor =
                new HandlerDelayedExecutorImpl(new Handler(Looper.getMainLooper()));

        SharedDataStoreHandle.Factory sharedDataStoreHandleFactory =
                new SharedDataStoreHandleFactory(
                        nodeIdProvider,
                        mStorage,
                        frameworkStatsLogProxy,
                        timestampProvider,
                        mainDelayedExecutor,
                        clock);

        CompanionActionController companionActionController =
                new CompanionActionControllerImpl(
                        networkLock,
                        context,
                        companionDeviceManagerProxy,
                        mainDelayedExecutor,
                        clock);

        Messenger messenger =
                new MessengerImpl(
                        networkLock,
                        companionDeviceManagerProxy,
                        mainDelayedExecutor,
                        clock,
                        companionActionController);
        Advertiser advertiser =
                new AdvertiserImpl(networkLock, companionActionController, mainExecutor);
        Scanner scanner = new ScannerImpl(networkLock, companionActionController, mainExecutor);

        mNetworkManager =
                new NetworkManagerImpl(
                        networkLock,
                        mainExecutor,
                        companionDeviceManagerProxy,
                        companionActionController,
                        messenger,
                        advertiser,
                        scanner,
                        clock,
                        context,
                        frameworkStatsLogProxy);
        mNetworkManager.init();

        mMetadataPublisher =
                new MetadataPublisherImpl(
                        sharedPrefs,
                        mNetworkManager,
                        companionDeviceManagerProxy,
                        clock,
                        mainExecutor,
                        new FakeUserHelper(context));
        mMetadataPublisher.init();

        mContextualModeSyncDocument =
                new ContextualModeSyncDocumentImpl(
                        context,
                        sharedDataStoreHandleFactory,
                        mNetworkManager,
                        new StringConverter(),
                        mMetadataPublisher);

        mAirplaneModeSyncDocument =
                new AirplaneModeSyncDocumentImpl(
                        context,
                        sharedDataStoreHandleFactory,
                        mNetworkManager,
                        new StringConverter(),
                        mMetadataPublisher);
    }

    /**
     * Creates a new instance of {@link CrossDeviceSyncTestLib}.
     *
     * @param context the application context.
     * @return a new instance of the test library.
     */
    public static CrossDeviceSyncTestLib newInstance(Context context) {
        return new CrossDeviceSyncTestLib(context);
    }

    /**
     * Returns the {@link ContextualModeSyncDocument} for managing DND state sync.
     *
     * @return the DND sync document.
     */
    public ContextualModeSyncDocument getModeSyncDocument() {
        return mContextualModeSyncDocument;
    }

    /**
     * Returns the {@link AirplaneModeSyncDocument} for managing Airplane Mode state sync.
     *
     * @return the Airplane Mode sync document.
     */
    public AirplaneModeSyncDocument getAirplaneModeSyncDocument() {
        return mAirplaneModeSyncDocument;
    }

    /**
     * Returns the {@link CdmPipe} for simulating CDM transport.
     *
     * @return the simulated CDM transport pipe.
     */
    public CdmPipe getCdmPipe() {
        return mCdmPipe;
    }

    @Override
    public void close() {
        mContextualModeSyncDocument.close();
        mAirplaneModeSyncDocument.close();
        mMetadataPublisher.destroy();
        mNetworkManager.destroy();
        mStorage.runInIoThread(mStorage::close);
        mStorage.shutdownIoThread();
    }
}
