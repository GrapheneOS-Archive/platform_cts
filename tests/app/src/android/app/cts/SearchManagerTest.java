/*
 * Copyright (C) 2008 The Android Open Source Project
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

package android.app.cts;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Instrumentation;
import android.app.SearchManager;
import android.app.UiModeManager;
import android.app.stubs.SearchManagerStubActivity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Process;
import android.os.UserHandle;
import android.permission.flags.Flags;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.CTSResult;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "Instant apps cannot use SearchManager stubs")
public class SearchManagerTest implements CTSResult {

    private final Instrumentation mInstrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context mContext = mInstrumentation.getTargetContext();
    private final SearchManager mSearchManager = mContext.getSystemService(SearchManager.class);
    private final LinkedBlockingQueue<Integer> mResultQueue = new LinkedBlockingQueue<>();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setUp() {
        assumeTrue("SearchManager is not available", mSearchManager != null);
    }

    @Override
    public void setResult(int resultCode) {
        mResultQueue.offer(resultCode);
    }

    private void waitForResult() throws InterruptedException {
        Integer result = mResultQueue.poll(5, TimeUnit.SECONDS);
        assertNotNull("Timed out waiting for CTS result", result);
        assertEquals(CTSResult.RESULT_OK, result.intValue());
    }

    private void setupActivity(String action) {
        Intent intent = new Intent();
        intent.setAction(action);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.setClass(mContext, SearchManagerStubActivity.class);
        mContext.startActivity(intent);
    }

    @Test
    public void testStopSearch() throws InterruptedException {
        if (!hasGlobalSearchActivity()) {
            return;
        }
        SearchManagerStubActivity.setCTSResult(this);
        setupActivity(SearchManagerStubActivity.TEST_STOP_SEARCH);
        waitForResult();
    }

    @Test
    public void testSetOnDismissListener() throws InterruptedException {
        if (!hasGlobalSearchActivity()) {
            return;
        }
        SearchManagerStubActivity.setCTSResult(this);
        setupActivity(SearchManagerStubActivity.TEST_ON_DISMISSLISTENER);
        waitForResult();
    }

    @Test
    public void testSetOnCancelListener() throws InterruptedException {
        if (!hasGlobalSearchActivity()) {
            return;
        }
        SearchManagerStubActivity.setCTSResult(this);
        setupActivity(SearchManagerStubActivity.TEST_ON_CANCELLISTENER);
        waitForResult();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SEARCH_ENGINE_ROLE_ENABLED)
    public void testSearchEngineRoleAvailability_requiresPermission() {
        assertThrows(
                "missing permission",
                SecurityException.class,
                () -> mSearchManager.setSearchEngineRoleAvailable(true));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SEARCH_ENGINE_ROLE_ENABLED)
    public void testSearchEngineRoleAvailability_writeAndRead() {
        runWithShellPermissionIdentity(
                () -> {
                    boolean originalValue = mSearchManager.isSearchEngineRoleAvailable();
                    try {
                        mSearchManager.setSearchEngineRoleAvailable(true);
                        assertTrue(mSearchManager.isSearchEngineRoleAvailable());

                        mSearchManager.setSearchEngineRoleAvailable(false);
                        assertFalse(mSearchManager.isSearchEngineRoleAvailable());
                    } finally {
                        mSearchManager.setSearchEngineRoleAvailable(originalValue);
                    }
                });
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SEARCH_ENGINE_ROLE_ENABLED)
    public void testSearchEngineRoleAvailabilityListener() {
        LinkedBlockingQueue<Boolean> queue = new LinkedBlockingQueue<>();
        Consumer<UserHandle> listener =
                user -> queue.offer(mSearchManager.isSearchEngineRoleAvailable());

        runWithShellPermissionIdentity(
                () -> {
                    boolean originalValue = mSearchManager.isSearchEngineRoleAvailable();
                    try {
                        mSearchManager.setSearchEngineRoleAvailable(false);

                        mSearchManager.addOnSearchEngineRoleAvailabilityChangedListenerAsUser(
                                Process.myUserHandle(), mContext.getMainExecutor(), listener);

                        // Toggle to true -> should receive callback with true
                        mSearchManager.setSearchEngineRoleAvailable(true);
                        Boolean val = queue.poll(5, TimeUnit.SECONDS);
                        assertNotNull("Timed out waiting for listener callback", val);
                        assertTrue(val);

                        // Toggle back to false -> should receive callback with false
                        mSearchManager.setSearchEngineRoleAvailable(false);
                        val = queue.poll(5, TimeUnit.SECONDS);
                        assertNotNull("Timed out waiting for listener callback", val);
                        assertFalse(val);

                        // Unregister
                        mSearchManager.removeOnSearchEngineRoleAvailabilityChangedListenerAsUser(
                                Process.myUserHandle(), listener);

                        // Toggle to true -> should NOT receive callback
                        queue.clear();
                        mSearchManager.setSearchEngineRoleAvailable(true);
                        val = queue.poll(1, TimeUnit.SECONDS);
                        assertNull("Should not have received callback after unregistering", val);
                    } finally {
                        mSearchManager.removeOnSearchEngineRoleAvailabilityChangedListenerAsUser(
                                Process.myUserHandle(), listener);
                        mSearchManager.setSearchEngineRoleAvailable(originalValue);
                    }
                });
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SEARCH_ENGINE_ROLE_ENABLED)
    public void testUserSetupSearchEngineRoleHolder_writeAndRead() {
        runWithShellPermissionIdentity(
                () -> {
                    String testPackageName = "com.example.search";
                    String testPackageName2 = "com.example.another.search";
                    String originalValue = mSearchManager.getUserSetupSearchEngineRoleHolder();

                    try {
                        mSearchManager.setUserSetupSearchEngineRoleHolder(testPackageName);
                        assertEquals(
                                testPackageName,
                                mSearchManager.getUserSetupSearchEngineRoleHolder());

                        mSearchManager.setUserSetupSearchEngineRoleHolder(testPackageName2);
                        assertEquals(
                                testPackageName2,
                                mSearchManager.getUserSetupSearchEngineRoleHolder());
                    } finally {
                        mSearchManager.setUserSetupSearchEngineRoleHolder(originalValue);
                    }
                });
    }

    private boolean hasGlobalSearchActivity() {
        UiModeManager uiModeManager = mContext.getSystemService(UiModeManager.class);
        if (uiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION) {
            return false;
        }
        try {
            return mSearchManager.getGlobalSearchActivity() != null;
        } catch (NullPointerException e) {
            // Means there is no internal search service.
            return false;
        }
    }
}
