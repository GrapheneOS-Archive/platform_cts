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

import static android.provider.Flags.FLAG_ENABLE_PEOPLE_CONTRACT;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.Manifest;
import android.app.AppOpsManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.PeopleContract;

import androidx.test.runner.AndroidJUnit4;

import com.android.bedstead.nene.appops.AppOpsMode;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * Synchronous API, error handling, and permission validation tests for PeopleContract.Persons.
 *
 * <p>Integration tests requiring async JobScheduler execution and directory fetching are orchestrated
 * by host-side test module {@code CtsPeopleProviderHostTestCases}.
 */
@RunWith(AndroidJUnit4.class)
public class PeopleContract_QueryTest extends PeopleContract_BaseTest {

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_nullQueryArgs_throwsIllegalArgumentException() {
        IllegalArgumentException thrown =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> mResolver.query(PeopleContract.Persons.CONTENT_URI, null, null, null, null));
        assertThat(thrown).hasMessageThat().contains("Query arguments bundle cannot be null");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_unknownUri_throwsIllegalArgumentException() {
        Uri invalidUri = Uri.parse("content://" + PeopleContract.AUTHORITY + "/invalid_cts_path");
        IllegalArgumentException thrown =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> mResolver.query(invalidUri, null, null, null, null));
        assertThat(thrown).hasMessageThat().contains("Unsupported URI");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_withoutManageContacts_throwsSecurityException() {
        String op = AppOpsManager.permissionToOp(Manifest.permission.MANAGE_CONTACTS);
        setAppOpsMode(AppOpsMode.ERRORED, op);

        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.lookupKey()))
                        .build();

        assertThrows(
                SecurityException.class,
                () -> mResolver.query(PeopleContract.Persons.CONTENT_URI, null, queryArgs, null));
    }
}
