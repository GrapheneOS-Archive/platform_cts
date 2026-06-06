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

package android.security.cts;

import static android.app.AppOpsManager.MODE_ALLOWED;

import static org.junit.Assert.assertNotEquals;

import android.app.AppOpsManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.SuspendDialogInfo;
import android.platform.test.annotations.AsbSecurityTest;

import androidx.test.InstrumentationRegistry;
import androidx.test.filters.LargeTest;

import com.android.compatibility.common.util.SystemUtil;
import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import com.google.testing.junit.testparameterinjector.TestParameter;
import com.google.testing.junit.testparameterinjector.TestParameterInjector;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(TestParameterInjector.class)
@LargeTest
public class SuspendPackagesAppOpsTest extends StsExtraBusinessLogicTestCase {
    private static final String TEST_APP_PACKAGE_NAME = "com.android.suspendapps.suspendtestapp";
    private Context mContext;
    private PackageManager mPackageManager;
    private AppOpsManager mAppOpsManager;

    public enum AppOp {
        // None of the appops tested are associated with runtime permissions here. This is different
        // UDC version of this test where the appop mode may be granted while the permission isn't.
        PLAY_AUDIO(AppOpsManager.OPSTR_PLAY_AUDIO),
        VIBRATE(AppOpsManager.OPSTR_VIBRATE),
        RESERVED_FOR_TESTING(AppOpsManager.OPSTR_RESERVED_FOR_TESTING);

        public final String opStr;

        AppOp(String opStr) {
            this.opStr = opStr;
        }
    }

    public enum CheckMethod {
        CHECK_OP,
        NOTE_OP,
        START_OP
    }

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getTargetContext();
        mPackageManager = mContext.getPackageManager();
        mAppOpsManager = mContext.getSystemService(AppOpsManager.class);
    }

    @After
    public void tearDown() throws Exception {
        if (mPackageManager == null) {
            return;
        }
        SystemUtil.callWithShellPermissionIdentity(
                () ->
                        mPackageManager.setPackagesSuspended(
                                new String[] {TEST_APP_PACKAGE_NAME},
                                false,
                                null,
                                null,
                                (SuspendDialogInfo) null));
    }

    private void suspendTestPackage() throws Exception {
        SystemUtil.runWithShellPermissionIdentity(
                () ->
                        mPackageManager.setPackagesSuspended(
                                new String[] {TEST_APP_PACKAGE_NAME},
                                true,
                                null,
                                null,
                                (SuspendDialogInfo) null));
    }

    @Test
    @AsbSecurityTest(cveBugId = 477935679)
    public void testOpDisallowedOnSuspend(
            @TestParameter AppOp appOp, @TestParameter CheckMethod checkMethod) throws Exception {
        int op = AppOpsManager.strOpToOp(appOp.opStr);
        final int testUid = mPackageManager.getPackageUid(TEST_APP_PACKAGE_NAME, 0);

        suspendTestPackage();

        SystemUtil.runWithShellPermissionIdentity(
                () -> {
                    int mode = MODE_ALLOWED;
                    String checkMethodName = "";
                    switch (checkMethod) {
                        case CHECK_OP:
                            mode =
                                    mAppOpsManager.checkOpNoThrow(
                                            appOp.opStr, testUid, TEST_APP_PACKAGE_NAME);
                            checkMethodName = "Check Op";
                            break;
                        case NOTE_OP:
                            mode =
                                    mAppOpsManager.noteOpNoThrow(
                                            appOp.opStr,
                                            testUid,
                                            TEST_APP_PACKAGE_NAME,
                                            null,
                                            null);
                            checkMethodName = "Note Op";
                            break;
                        case START_OP:
                            mode =
                                    mAppOpsManager.startOpNoThrow(
                                            appOp.opStr,
                                            testUid,
                                            TEST_APP_PACKAGE_NAME,
                                            null,
                                            null);
                            if (mode == MODE_ALLOWED) {
                                mAppOpsManager.finishOp(
                                        appOp.opStr, testUid, TEST_APP_PACKAGE_NAME, null);
                            }
                            checkMethodName = "Start Op";
                            break;
                    }
                    assertNotEquals(
                            checkMethodName
                                    + " "
                                    + AppOpsManager.opToName(op)
                                    + " allowed while package is suspended",
                            MODE_ALLOWED,
                            mode);
                });
    }
}
