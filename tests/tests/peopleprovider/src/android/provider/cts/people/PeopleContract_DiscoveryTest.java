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
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.PeopleContract;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class PeopleContract_DiscoveryTest extends PeopleContract_BaseTest {

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testDiscovery_systemRegistersCtsDirectory() {
        boolean found = false;
        try (Cursor c =
                mResolver.query(PeopleContract.Directory.CONTENT_URI, null, null, null, null)) {
            assertThat(c).isNotNull();
            int authIndex = c.getColumnIndex(PeopleContract.Directory.DIRECTORY_AUTHORITY);
            while (c.moveToNext()) {
                if (TARGET_AUTHORITY.equals(c.getString(authIndex))) {
                    found = true;
                    break;
                }
            }
        }
        assertThat(found).isTrue();
    }
}
