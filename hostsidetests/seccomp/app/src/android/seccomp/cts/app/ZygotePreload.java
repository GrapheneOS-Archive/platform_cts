/*
 * Copyright (C) 2018 The Android Open Source Project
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

package android.seccomp.cts.app;

import android.content.pm.ApplicationInfo;
import android.os.Process;
import android.os.UserHandle;
import android.system.Os;
import android.util.Log;

public class ZygotePreload implements android.app.ZygotePreload {
    static final String TAG = "SeccompDeviceTest";

    static volatile boolean sResult = false;
    static volatile boolean sResultSafesetid = false;
    static volatile int sStartOfIsolatedRange = -1;

    static private boolean testSetResUidGidBlocked(int rid, int eid, int sid,
            boolean expectBlocked, boolean log) {
        boolean blocked = SeccompDeviceTest.testSetresuidBlocked(rid, eid, sid);
        if (blocked != expectBlocked) {
            if (log) {
                Log.e(TAG, "setresuid( " + Integer.toString(rid) + ","
                        + Integer.toString(eid) + "," + Integer.toString(sid) + ")"
                        + " is wrongly " + (expectBlocked ? "allowed." : "blocked."));
            }
            return false;
        }

        blocked = SeccompDeviceTest.testSetresgidBlocked(rid, eid, sid);
        if (blocked != expectBlocked) {
            if (log) {
                Log.e(TAG, "setresguid( " + Integer.toString(rid) + ","
                        + Integer.toString(eid) + "," + Integer.toString(sid) + ")"
                        + " is wrongly " + (expectBlocked ? "allowed." : "blocked."));
            }
            return false;
        }

        return true;
    }

    static private boolean testSetResUidGidBlocked(int rid, int eid, int sid) {
        return testSetResUidGidBlocked(rid, eid, sid, true /*expectBlocked */, true /* log */);
    }

    static private boolean testSetResUidGidAllowed(int rid, int eid, int sid) {
        return testSetResUidGidBlocked(rid, eid, sid, false /*expectBlocked */, true /* log */);
    }

    static private boolean testSetResUidGidAllowedNoLog(int rid, int eid, int sid) {
        return testSetResUidGidBlocked(rid, eid, sid, false /*expectBlocked */, false /* log */);
    }

    static synchronized public boolean getSeccomptestResult() {
        return sResult;
    }

    public static synchronized boolean getSeccomptestResultSafesetid() {
        return sResultSafesetid;
    }

    static synchronized public int getStartOfIsolatedRange() {
        return sStartOfIsolatedRange;
    }

    /*
     * This is called from the app_zygote security context, which has two seccomp
     * filters in place:
     * 1) The regular app seccomp filter (which allows setresuid/setresgid)
     * 2) A setresuid/setresgid limiting filter, which restricts the calls to
     *    setresuid/setresgid to be in a particular range.
     *
     * This test enforces 2) is in place.
     */
    @Override
    public void doPreload(ApplicationInfo appInfo) {
        doPreloadStatic(appInfo);
    }

    static synchronized void doPreloadStatic(ApplicationInfo appInfo) {
        boolean result = true;

        // root uid
        result &= testSetResUidGidBlocked(0, 0, 0);
        // system uid
        result &= testSetResUidGidBlocked(Process.SYSTEM_UID, Process.SYSTEM_UID,
                Process.SYSTEM_UID);
        // mix of uids
        result &= testSetResUidGidBlocked(0, Process.SYSTEM_UID,
                Process.SYSTEM_UID);

        // an app uid for the current user, and another user
        for (int userId = UserHandle.myUserId(); userId <= UserHandle.myUserId() + 1; userId++) {
            int appStart = UserHandle.getUid(userId, Process.FIRST_APPLICATION_UID);
            result &= testSetResUidGidBlocked(appStart, appStart, appStart);
            int appEnd = UserHandle.getUid(userId, Process.LAST_APPLICATION_UID);
            result &= testSetResUidGidBlocked(appEnd, appEnd, appEnd);
        }

        int myUid = Process.myUid();
        boolean isExecSpawnedProcess = Os.getenv("IS_EXEC_SPAWNED_APP_PROCESS") != null;

        // an isolated process uid for the current user, and another user
        for (int userId = UserHandle.myUserId(); userId <= UserHandle.myUserId() + 1; userId++) {
            int regularIsolatedStart = UserHandle.getUid(userId, Process.FIRST_ISOLATED_UID);
            if (!(isExecSpawnedProcess && regularIsolatedStart == myUid)) {
                result &= testSetResUidGidBlocked(regularIsolatedStart, regularIsolatedStart,
                    regularIsolatedStart);
            }

            int regularIsolatedEnd = UserHandle.getUid(userId, Process.LAST_ISOLATED_UID);
            if (!(isExecSpawnedProcess && regularIsolatedEnd == myUid)) {
                result &= testSetResUidGidBlocked(regularIsolatedEnd, regularIsolatedEnd,
                    regularIsolatedEnd);
            }
        }

        doSeccomptest(result);
        doSeccomptestSafesetid(result);
    }

    private static void doSeccomptest(boolean result) {
        // Test all ranges of app zygote UIDs; we don't know here which
        // isolated UID is assigned to our process, so we will test all ranges,
        // and verify only one is allowed; then have the caller verify that
        // this was indeed our allowed range.
        int isolatedUserStart = UserHandle.getUid(UserHandle.myUserId(),
                Process.FIRST_APP_ZYGOTE_ISOLATED_UID);
        int isolatedUserEnd = UserHandle.getUid(UserHandle.myUserId(),
                Process.LAST_APP_ZYGOTE_ISOLATED_UID);

        for (int i = isolatedUserStart; i < isolatedUserEnd; i += Process.NUM_UIDS_PER_APP_ZYGOTE) {
            boolean rangeAllowed = testSetResUidGidAllowedNoLog(i, i, i);
            if (rangeAllowed) {
                if (sStartOfIsolatedRange != -1) {
                    Log.e(TAG, "Found more than one allowed isolated UID range: "
                            + sStartOfIsolatedRange + ", " + i);
                    result = false;
                    break;
                }
                sStartOfIsolatedRange = i;

                // off-by-one and some variants
                result &= testSetResUidGidBlocked(i - 1, i - 1, i - 1);
                result &= testSetResUidGidBlocked(i, i - 1, i);
                result &= testSetResUidGidBlocked(i, i, i - 1);
                int overEndOfRange = i + Process.NUM_UIDS_PER_APP_ZYGOTE;
                result &= testSetResUidGidBlocked(overEndOfRange, overEndOfRange, overEndOfRange);
                result &= testSetResUidGidBlocked(overEndOfRange, i, i);
                result &= testSetResUidGidBlocked(i, overEndOfRange, overEndOfRange);

                // mixed allowed rgid with dis-allowed euid and suid (and variants)
                result &= testSetResUidGidBlocked(i, 0, 0);
                result &= testSetResUidGidBlocked(i, 0, i);
                result &= testSetResUidGidBlocked(i, i, 0);
                result &= testSetResUidGidBlocked(0, i, 0);
                result &= testSetResUidGidBlocked(0, i, i);
                result &= testSetResUidGidBlocked(0, 0, i);
            }
        }

        int onePastLastUid = isolatedUserEnd + 1;
        if (Os.getenv("IS_EXEC_SPAWNED_APP_PROCESS") == null || onePastLastUid != Process.myUid()) {
            result &= testSetResUidGidBlocked(onePastLastUid, onePastLastUid, onePastLastUid);
        }

        // Store result
        sResult = result;
    }

    private static void doSeccomptestSafesetid(boolean result) {
        // When safesetid is used for UID policy, the UID range allowed by seccomp is the
        // entire app zygote isolated range.
        // Within that range, only a single UID is allowed by safesetid, but this test is checking
        // the bounds allowed by seccomp - not the UIDs allowed by safesetid.
        final int isolatedUserStart =
                UserHandle.getUid(UserHandle.myUserId(), Process.FIRST_APP_ZYGOTE_ISOLATED_UID);
        final int isolatedUserEnd =
                UserHandle.getUid(UserHandle.myUserId(), Process.LAST_APP_ZYGOTE_ISOLATED_UID);

        // An exec-spawned process runs the preload itself instead of being forked from an app
        // zygote. It isn't allowed to switch to any other UID or GID.
        final boolean isExecSpawnedProcess = Os.getenv("IS_EXEC_SPAWNED_APP_PROCESS") != null;
        final int myUid = Process.myUid();

        if (isExecSpawnedProcess) {
            result &= testSetResUidGidBlocked(
                    isolatedUserStart, isolatedUserStart, isolatedUserStart);
            result &= testSetResUidGidBlocked(isolatedUserEnd, isolatedUserEnd, isolatedUserEnd);
        } else {
            // The entire range is allowed by seccomp. Pick one UID in the range to test.
            result &= testSetResUidGidAllowed(
                    isolatedUserStart, isolatedUserStart, isolatedUserStart);
            result &= testSetResUidGidAllowed(isolatedUserEnd, isolatedUserEnd, isolatedUserEnd);
        }

        // Test boundaries
        result &=
                testSetResUidGidBlocked(
                        isolatedUserStart - 1, isolatedUserStart - 1, isolatedUserStart - 1);
        // The UID past the end of the range is the first regular isolated UID, which can be the
        // UID of an exec-spawned process.
        if (!(isExecSpawnedProcess && isolatedUserEnd + 1 == myUid)) {
            result &=
                    testSetResUidGidBlocked(
                            isolatedUserEnd + 1, isolatedUserEnd + 1, isolatedUserEnd + 1);
        }

        // Mixed allowed with disallowed UIDs
        result &= testSetResUidGidBlocked(isolatedUserStart, 0, 0);
        result &= testSetResUidGidBlocked(isolatedUserStart, 0, isolatedUserStart);
        result &= testSetResUidGidBlocked(isolatedUserStart, isolatedUserStart, 0);
        result &= testSetResUidGidBlocked(0, isolatedUserStart, 0);
        result &= testSetResUidGidBlocked(0, isolatedUserStart, isolatedUserStart);
        result &= testSetResUidGidBlocked(0, 0, isolatedUserStart);

        if (!(isExecSpawnedProcess && Process.LAST_APP_ZYGOTE_ISOLATED_UID + 1 == myUid)) {
            result &=
                    testSetResUidGidBlocked(
                            Process.LAST_APP_ZYGOTE_ISOLATED_UID + 1,
                            Process.LAST_APP_ZYGOTE_ISOLATED_UID + 1,
                            Process.LAST_APP_ZYGOTE_ISOLATED_UID + 1);
        }

        sResultSafesetid = result;
    }
}
