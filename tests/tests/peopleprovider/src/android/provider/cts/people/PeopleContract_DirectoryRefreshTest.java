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

import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.PeopleContract;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class PeopleContract_DirectoryRefreshTest extends PeopleContract_BaseTest {

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testNotifyChange_invalidQueryArgs_returnsFalse() {
        Uri refreshUri =
                PeopleContract.Persons.CONTENT_URI.buildUpon().authority(TARGET_AUTHORITY).build();

        boolean result =
                PeopleContract.Directory.notifyChange(
                        ApplicationProvider.getApplicationContext(),
                        refreshUri,
                        new Bundle(),
                        null);

        assertThat(result).isFalse();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testNotifyChange_validQueryArgs_returnsTrue() {
        Uri refreshUri =
                PeopleContract.Persons.CONTENT_URI.buildUpon().authority(TARGET_AUTHORITY).build();

        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.lookupKey()))
                        .build();

        boolean result =
                PeopleContract.Directory.notifyChange(
                        ApplicationProvider.getApplicationContext(), refreshUri, queryArgs, null);

        assertThat(result).isTrue();
    }
}
