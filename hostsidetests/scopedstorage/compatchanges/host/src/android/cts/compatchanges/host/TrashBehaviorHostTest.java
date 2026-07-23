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

package android.cts.compatchanges.host;

import android.compat.cts.CompatChangeGatingTestCase;

import com.google.common.collect.ImmutableSet;

/** Host-side tests for {@code TRASH_BEHAVIOR_CHANGE}. */
public class TrashBehaviorHostTest extends CompatChangeGatingTestCase {
    protected static final String MES_APK = "CtsTrashBehaviorMESTestApp.apk";
    protected static final String MES_PKG = "android.cts.compatchanges.device.trashbehavior.mes";

    protected static final String MES_SDK36_APK = "CtsTrashBehaviorMESTestAppSdk36.apk";
    protected static final String MES_SDK36_PKG =
            "android.cts.compatchanges.device.trashbehavior.mes_sdk36";

    protected static final String NOPERM_APK = "CtsTrashBehaviorNoPermTestApp.apk";
    protected static final String NOPERM_PKG =
            "android.cts.compatchanges.device.trashbehavior.noperm";

    protected static final String NOPERM_SDK36_APK = "CtsTrashBehaviorNoPermTestAppSdk36.apk";
    protected static final String NOPERM_SDK36_PKG =
            "android.cts.compatchanges.device.trashbehavior.noperm_sdk36";

    protected static final String TEST_CLASS_NAME = ".TrashBehaviorTest";
    protected static final long TRASH_BEHAVIOR_CHANGE = 461429441L;

    @Override
    protected void setUp() throws Exception {
        installPackage(MES_APK, true);
        installPackage(NOPERM_APK, true);
        installPackage(MES_SDK36_APK, true);
        installPackage(NOPERM_SDK36_APK, true);

        // Grant MES to the MES apps
        getDevice()
                .executeShellCommand(
                        String.format("appops set %s MANAGE_EXTERNAL_STORAGE allow", MES_PKG));
        getDevice()
                .executeShellCommand(
                        String.format(
                                "appops set %s MANAGE_EXTERNAL_STORAGE allow", MES_SDK36_PKG));
    }

    public void testIsChangeEnabled_MES() throws Exception {
        runDeviceCompatTest(
                MES_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "verifyCompatChangeIsEnabled",
                /*enabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testIsChangeDisabled_MES() throws Exception {
        runDeviceCompatTest(
                MES_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "verifyCompatChangeIsDisabled",
                /*enabledChanges*/ ImmutableSet.of(),
                /*disabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE));
    }

    public void testMarkFileAsTrashedAndRestored_Enabled() throws Exception {
        runDeviceCompatTest(
                MES_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testMarkFileAsTrashedAndRestored",
                /*enabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testRestoreFileAlreadyExists_Enabled() throws Exception {
        runDeviceCompatTest(
                MES_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testRestoreFileAlreadyExists_appendsSuffixToFileName",
                /*enabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testMarkFileAsTrashed_NoPerm() throws Exception {
        runDeviceCompatTest(
                NOPERM_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testMarkFileAsTrashed_noPermission_throwsSecurityException",
                /*enabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testMarkFileAsTrashedViaUpdate_Enabled() throws Exception {
        runDeviceCompatTest(
                MES_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testMarkFileAsTrashedViaUpdate",
                /*enabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testDirectAccessToTrashStorage_Enabled() throws Exception {
        runDeviceCompatTest(
                MES_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testDirectAccessToTrashStorage_blocked",
                /*enabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testRestoreTrashedFile_deletesEmptyParentInTrash_Enabled() throws Exception {
        runDeviceCompatTest(
                MES_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testRestoreTrashedFile_deletesEmptyParentInTrash",
                /*enabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testDeleteTrashedFile_deletesEmptyParentInTrash_Enabled() throws Exception {
        runDeviceCompatTest(
                MES_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testDeleteTrashedFile_deletesEmptyParentInTrash",
                /*enabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testTrashFile_trimsLongFileName_Enabled() throws Exception {
        runDeviceCompatTest(
                MES_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testTrashFile_trimsLongFileName",
                /*enabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testTrashAndRestorePrivatePath_Enabled() throws Exception {
        runDeviceCompatTest(
                MES_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testTrashAndRestorePrivatePath_throwsSecurityException",
                /*enabledChanges*/ ImmutableSet.of(TRASH_BEHAVIOR_CHANGE),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testLegacyTrashBehavior() throws Exception {
        runDeviceCompatTest(
                MES_SDK36_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testLegacyTrashBehaviorViaUpdate",
                /*enabledChanges*/ ImmutableSet.of(),
                /*disabledChanges*/ ImmutableSet.of());
    }

    public void testLegacyTrashBehavior_noPerm() throws Exception {
        runDeviceCompatTest(
                NOPERM_SDK36_PKG,
                TEST_CLASS_NAME,
                /*testMethodName*/ "testLegacyTrashBehaviorViaUpdate_noPerm",
                /*enabledChanges*/ ImmutableSet.of(),
                /*disabledChanges*/ ImmutableSet.of());
    }
}
