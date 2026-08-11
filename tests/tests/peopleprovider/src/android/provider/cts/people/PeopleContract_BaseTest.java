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

package android.provider.cts.people;

import static android.permission.flags.Flags.FLAG_MANAGE_CONTACTS_PERMISSION_ENABLED;

import android.Manifest;
import android.app.AppOpsManager;
import android.content.ContentResolver;
import android.database.Cursor;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.PeopleContract;
import android.util.Log;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.runner.AndroidJUnit4;

import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.appops.AppOpsMode;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled(FLAG_MANAGE_CONTACTS_PERMISSION_ENABLED)
public abstract class PeopleContract_BaseTest {
    private static final String TAG = "PeopleContract_BaseTest";

    private static final AtomicInteger sCounter = new AtomicInteger(0);
    private static final String sSessionId = String.valueOf(System.currentTimeMillis() % 100000);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    protected static final String TARGET_AUTHORITY = "android.provider.cts.people.peopledirectory";
    protected static final String TARGET_PACKAGE = "android.provider.cts.people";

    protected ContentResolver mResolver;
    private String mManageContactsOp;

    protected static String generateUniqueSuffix(String prefix) {
        return prefix + "_" + sSessionId + "_" + sCounter.incrementAndGet();
    }

    protected static String generateUniquePhoneSuffix() {
        return sSessionId + String.format("%03d", sCounter.incrementAndGet());
    }

    protected String getTargetAuthority() {
        return TARGET_AUTHORITY;
    }

    @Before
    public void setUp() throws Exception {
        CtsFakePeopleDirectoryProvider.reset();
        mResolver = ApplicationProvider.getApplicationContext().getContentResolver();

        // Grant MANAGE_CONTACTS AppOp by default for all tests
        mManageContactsOp = AppOpsManager.permissionToOp(Manifest.permission.MANAGE_CONTACTS);
        setAppOpsMode(AppOpsMode.ALLOWED, mManageContactsOp);

        waitForDiscovery();
    }

    @After
    public void tearDown() throws Exception {
        CtsFakePeopleDirectoryProvider.reset();
        if (mManageContactsOp != null) {
            setAppOpsMode(AppOpsMode.DEFAULT, mManageContactsOp);
        }
    }

    protected void setAppOpsMode(AppOpsMode mode, String... ops) {
        String packageName = ApplicationProvider.getApplicationContext().getPackageName();
        for (String op : ops) {
            TestApis.packages().find(packageName).appOps().set(op, mode);
        }
    }

    protected void waitForDiscovery() throws Exception {
        int retries = 90;
        String authority = getTargetAuthority();
        while (retries > 0) {
            if (isDirectoryDiscovered(authority)) {
                return;
            }
            SystemClock.sleep(500);
            retries--;
        }
        throw new RuntimeException("CTS integration failed: timeout awaiting provider discovery");
    }

    private boolean isDirectoryDiscovered(String authority) {
        try (Cursor c =
                mResolver.query(PeopleContract.Directory.CONTENT_URI, null, null, null, null)) {
            if (c == null) {
                return false;
            }
            int authIndex = c.getColumnIndex(PeopleContract.Directory.DIRECTORY_AUTHORITY);
            while (c.moveToNext()) {
                if (authority.equals(c.getString(authIndex))) {
                    return true;
                }
            }
            return false;
        }
    }
}
