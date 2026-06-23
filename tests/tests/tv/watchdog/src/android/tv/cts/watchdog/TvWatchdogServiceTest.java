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

package android.tv.cts.watchdog;

import static com.google.common.truth.Truth.assertThat;

import android.content.Context;
import android.os.IBinder;
import android.os.Process;
import android.os.UserHandle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.PermissionContext;
import com.android.tv.tvservices.client.watchdog.IResourceOveruseListener;
import com.android.tv.tvservices.client.watchdog.ITvWatchdogService;
import com.android.tv.tvservices.client.watchdog.IoOveruseConfiguration;
import com.android.tv.tvservices.client.watchdog.PackageKillableState;
import com.android.tv.tvservices.client.watchdog.PerStateBytes;
import com.android.tv.tvservices.client.watchdog.ResourceOveruseConfiguration;
import com.android.tv.tvservices.client.watchdog.ResourceOveruseStats;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public final class TvWatchdogServiceTest {
    private static final int FLAG_RESOURCE_OVERUSE_IO = 1;

    private Context mContext;
    private String mPackageName;
    private UserHandle mUserHandle;
    private ITvWatchdogService mTvWatchdogService;
    private PermissionContext mPermissionContext;

    @Before
    public void setUp() throws Exception {
        mPermissionContext =
                TestApis.permissions()
                        .withPermission(
                                "android.permission.FORCE_STOP_PACKAGES",
                                "com.android.tv.permission.CONTROL_TV_WATCHDOG_CONFIG",
                                "com.android.tv.permission.COLLECT_TV_WATCHDOG_METRICS",
                                "android.permission.INTERACT_ACROSS_USERS_FULL");
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mPackageName = mContext.getPackageName();
        mUserHandle = UserHandle.getUserHandleForUid(Process.myUid());

        IBinder binder =
                (IBinder)
                        Class.forName("android.os.ServiceManager")
                                .getMethod("getService", String.class)
                                .invoke(null, "tv_watchdog");
        mTvWatchdogService = ITvWatchdogService.Stub.asInterface(binder);
        org.junit.Assume.assumeNotNull(mTvWatchdogService);
    }

    @After
    public void tearDown() {
        if (mPermissionContext != null) {
            mPermissionContext.close();
        }
    }

    @Test
    public void testSetKillablePackageAsUser() throws Exception {
        List<PackageKillableState> killableStates =
                mTvWatchdogService.getPackageKillableStatesAsUser(mUserHandle);

        PackageKillableState thisKillableState = null;
        if (killableStates != null) {
            for (PackageKillableState state : killableStates) {
                if (state.getPackageName() != null && state.getPackageName().equals(mPackageName)) {
                    thisKillableState = state;
                    break;
                }
            }
        }

        if (thisKillableState == null) {
            mTvWatchdogService.setKillablePackageAsUser(mPackageName, mUserHandle, true);
        } else {
            int prevKillableState = thisKillableState.getKillableState();
            boolean isKillable = prevKillableState == 1; // 1 = KILLABLE_STATE_YES

            mTvWatchdogService.setKillablePackageAsUser(mPackageName, mUserHandle, !isKillable);

            // Verify the state actually toggled
            List<PackageKillableState> updatedStates =
                    mTvWatchdogService.getPackageKillableStatesAsUser(mUserHandle);
            PackageKillableState updatedKillableState = null;
            if (updatedStates != null) {
                for (PackageKillableState state : updatedStates) {
                    if (state.getPackageName() != null
                            && state.getPackageName().equals(mPackageName)) {
                        updatedKillableState = state;
                        break;
                    }
                }
            }
            assertThat(updatedKillableState).isNotNull();
            int expectedState = !isKillable ? 1 : 2; // 1 = YES, 2 = NO
            assertThat(updatedKillableState.getKillableState()).isEqualTo(expectedState);

            // Restore the state
            mTvWatchdogService.setKillablePackageAsUser(mPackageName, mUserHandle, isKillable);
        }
    }

    @Test
    public void testGetResourceOveruseConfigurations() throws Exception {
        List<ResourceOveruseConfiguration> configs =
                mTvWatchdogService.getResourceOveruseConfigurations(FLAG_RESOURCE_OVERUSE_IO);
        assertThat(configs).isNotNull();
    }

    @Test
    public void testGetPackageKillableStatesAsUser() throws Exception {
        List<PackageKillableState> killableStates =
                mTvWatchdogService.getPackageKillableStatesAsUser(mUserHandle);
        assertThat(killableStates).isNotNull();
    }

    @Test
    public void testSetResourceOveruseConfigurations() throws Exception {
        // Backup original configuration
        List<ResourceOveruseConfiguration> originalConfigs =
                mTvWatchdogService.getResourceOveruseConfigurations(FLAG_RESOURCE_OVERUSE_IO);

        try {
            PerStateBytes perStateBytes = new PerStateBytes(100, 100, 100);
            IoOveruseConfiguration ioConfig =
                    new IoOveruseConfiguration.Builder(
                                    perStateBytes,
                                    new java.util.HashMap<>(),
                                    new java.util.HashMap<>(),
                                    new java.util.ArrayList<>())
                            .build();
            ResourceOveruseConfiguration config =
                    new ResourceOveruseConfiguration.Builder(
                                    ResourceOveruseConfiguration.COMPONENT_TYPE_THIRD_PARTY,
                                    new java.util.ArrayList<>(),
                                    new java.util.ArrayList<>(),
                                    new java.util.HashMap<>())
                            .setIoOveruseConfiguration(ioConfig)
                            .build();
            int result =
                    mTvWatchdogService.setResourceOveruseConfigurations(
                            java.util.Collections.singletonList(config), FLAG_RESOURCE_OVERUSE_IO);
            assertThat(result).isEqualTo(0); // 0 is usually SUCCESS

            // Verify the config actually saved
            List<ResourceOveruseConfiguration> fetchedConfigs =
                    mTvWatchdogService.getResourceOveruseConfigurations(FLAG_RESOURCE_OVERUSE_IO);
            assertThat(fetchedConfigs).isNotNull();
            boolean found = false;
            for (ResourceOveruseConfiguration fetchedConfig : fetchedConfigs) {
                if (fetchedConfig.getComponentType()
                        == ResourceOveruseConfiguration.COMPONENT_TYPE_THIRD_PARTY) {
                    found = true;
                    IoOveruseConfiguration fetchedIoConfig =
                            fetchedConfig.getIoOveruseConfiguration();
                    assertThat(fetchedIoConfig).isNotNull();
                    PerStateBytes fetchedThresholds = fetchedIoConfig.getComponentLevelThresholds();
                    assertThat(fetchedThresholds.getForegroundModeBytes()).isEqualTo(100);
                    assertThat(fetchedThresholds.getBackgroundModeBytes()).isEqualTo(100);
                    assertThat(fetchedThresholds.getGarageModeBytes()).isEqualTo(100);
                    break;
                }
            }
            assertThat(found).isTrue();
        } finally {
            // Restore original configuration
            if (originalConfigs != null && !originalConfigs.isEmpty()) {
                mTvWatchdogService.setResourceOveruseConfigurations(
                        originalConfigs, FLAG_RESOURCE_OVERUSE_IO);
            }
        }
    }

    @Test
    public void testGetResourceOveruseStats() throws Exception {
        mTvWatchdogService.getResourceOveruseStats(FLAG_RESOURCE_OVERUSE_IO, 2);
        // Stats can be null if not populated, but we assert it doesn't crash
    }

    @Test
    public void testGetAllResourceOveruseStats() throws Exception {
        List<ResourceOveruseStats> statsList =
                mTvWatchdogService.getAllResourceOveruseStats(FLAG_RESOURCE_OVERUSE_IO, 0, 2);
        assertThat(statsList).isNotNull();
    }

    @Test
    public void testGetResourceOveruseStatsForUserPackage() throws Exception {
        mTvWatchdogService.getResourceOveruseStatsForUserPackage(
                mPackageName, mUserHandle, FLAG_RESOURCE_OVERUSE_IO, 2);
        // Stats can be null if not populated, but we assert it doesn't crash
    }

    @Test
    public void testAddAndRemoveResourceOveruseListener() throws Exception {
        IResourceOveruseListener listener =
                new IResourceOveruseListener.Stub() {
                    @Override
                    public void onOveruse(ResourceOveruseStats resourceOveruseStats) {}
                };
        mTvWatchdogService.addResourceOveruseListener(FLAG_RESOURCE_OVERUSE_IO, listener);
        mTvWatchdogService.removeResourceOveruseListener(listener);
    }

    @Test
    public void testAddAndRemoveResourceOveruseListenerForSystem() throws Exception {
        IResourceOveruseListener listener =
                new IResourceOveruseListener.Stub() {
                    @Override
                    public void onOveruse(ResourceOveruseStats resourceOveruseStats) {}
                };
        mTvWatchdogService.addResourceOveruseListenerForSystem(FLAG_RESOURCE_OVERUSE_IO, listener);
        mTvWatchdogService.removeResourceOveruseListenerForSystem(listener);
    }
}
