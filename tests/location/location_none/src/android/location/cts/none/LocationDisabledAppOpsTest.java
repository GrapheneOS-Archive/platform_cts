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

package android.location.cts.none;

import static android.app.AppOpsManager.MODE_ALLOWED;
import static android.app.AppOpsManager.OPSTR_FINE_LOCATION;

import static com.android.compatibility.common.util.SystemUtil.eventually;
import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import android.app.AppOpsManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.location.flags.Flags;
import android.os.PackageTagsList;
import android.os.Process;
import android.os.UserHandle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class LocationDisabledAppOpsTest {

    private final Context mContext = InstrumentationRegistry.getContext();
    private LocationManager mLm;
    private AppOpsManager mAom;
    private boolean mIsAutomotive;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setUp() {
        mLm = mContext.getSystemService(LocationManager.class);
        mAom = mContext.getSystemService(AppOpsManager.class);
        mIsAutomotive =
                mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE);
    }

    @Test
    @ApiTest(apis = {
            "android.location.LocationManager#setLocationEnabledForUser",
            "android.app.AppOpsManager#noteOpNoThrow",
            "android.app.AppOpsManager#checkOpNoThrow",
    })
    @RequiresFlagsEnabled(Flags.FLAG_CHANGE_GET_ADAS_ALLOWLIST_FROM_HIDDEN_TO_SYSTEM)
    public void testLocationAppOpIsIgnoredForAppsWhenLocationIsDisabled() {
        PackageTagsList ignoreList = mLm.getIgnoreSettingsAllowlist();
        PackageTagsList[] adasAllowlist = new PackageTagsList[1];
        runWithShellPermissionIdentity(() -> {
            adasAllowlist[0] = mLm.getAdasAllowlist();
        });

        UserHandle user = Process.myUserHandle();
        boolean wasEnabled = mLm.isLocationEnabledForUser(user);

        try {
            runWithShellPermissionIdentity(() -> {
                mLm.setLocationEnabledForUser(false, user);
            });
            List<PackageInfo> pkgs =
                    mContext.getPackageManager().getInstalledPackagesAsUser(
                            0, user.getIdentifier());

            eventually(() -> {
                List<String> bypassedNoteOps = new ArrayList<>();
                List<String> bypassedCheckOps = new ArrayList<>();
                for (PackageInfo pi : pkgs) {
                    ApplicationInfo ai = pi.applicationInfo;
                    int appId = UserHandle.getAppId(ai.uid);
                    if (appId != Process.SYSTEM_UID) {
                        final int[] mode = {MODE_ALLOWED};
                        final boolean[] isProvider = {false};
                        runWithShellPermissionIdentity(() -> {
                            mode[0] = mAom.noteOpNoThrow(
                                    OPSTR_FINE_LOCATION, ai.uid, ai.packageName);
                            isProvider[0] = mLm.isProviderPackage(null, pi.packageName, null);
                        });
                        if (mode[0] == MODE_ALLOWED && !ignoreList.containsPackageWithAllTags(pi.packageName)
                                && !isProvider[0]) {
                            if (mIsAutomotive) {
                                if (!adasAllowlist[0].containsPackageWithAllTags(pi.packageName)) {
                                    bypassedNoteOps.add(pi.packageName);
                                }
                            } else {
                                bypassedNoteOps.add(pi.packageName);
                            }
                        }


                        mode[0] = MODE_ALLOWED;
                        runWithShellPermissionIdentity(() -> {
                            mode[0] = mAom
                                    .checkOpNoThrow(OPSTR_FINE_LOCATION, ai.uid, ai.packageName);
                        });
                        if (mode[0] == MODE_ALLOWED && !ignoreList.containsPackage(pi.packageName)
                                && !isProvider[0]) {
                            if (mIsAutomotive) {
                                if (!adasAllowlist[0].containsPackage(pi.packageName)) {
                                    bypassedCheckOps.add(pi.packageName);
                                }
                            } else {
                                bypassedCheckOps.add(pi.packageName);
                            }
                        }
                    }
                }

                String msg = "";
                if (!bypassedNoteOps.isEmpty()) {
                    msg += "Apps which still have access from noteOp " + bypassedNoteOps;
                }
                if (!bypassedCheckOps.isEmpty()) {
                    msg += (msg.isEmpty() ? "" : "\n\n")
                            +  "Apps which still have access from checkOp " + bypassedCheckOps;
                }
                if (!msg.isEmpty()) {
                    Assert.fail(msg);
                }
            });
        } finally {
            runWithShellPermissionIdentity(() -> {
                mLm.setLocationEnabledForUser(wasEnabled, user);
            });
        }
    }

}
