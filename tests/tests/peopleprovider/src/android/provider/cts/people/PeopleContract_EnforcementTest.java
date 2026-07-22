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

import static org.junit.Assert.assertThrows;

import android.content.ContentValues;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.PeopleContract;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class PeopleContract_EnforcementTest extends PeopleContract_BaseTest {

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testContractEnforcement_insertIsUnsupported() {
        assertThrows(
                UnsupportedOperationException.class,
                () -> mResolver.insert(PeopleContract.Persons.CONTENT_URI, new ContentValues()));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testContractEnforcement_updateIsUnsupported() {
        assertThrows(
                UnsupportedOperationException.class,
                () ->
                        mResolver.update(
                                PeopleContract.Persons.CONTENT_URI,
                                new ContentValues(),
                                null,
                                null));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testContractEnforcement_deleteIsUnsupported() {
        assertThrows(
                UnsupportedOperationException.class,
                () -> mResolver.delete(PeopleContract.Persons.CONTENT_URI, null, null));
    }
}
