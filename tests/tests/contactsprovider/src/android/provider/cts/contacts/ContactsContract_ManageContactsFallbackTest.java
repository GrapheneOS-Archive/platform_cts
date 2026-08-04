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

package android.provider.cts.contacts;

import android.platform.test.annotations.RequiresFlagsEnabled;

import androidx.test.filters.LargeTest;

import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

/**
 * Runs all ContactsContract URI tests under MANAGE_CONTACTS fallback permission
 * (with READ_CONTACTS and WRITE_CONTACTS soft-denied).
 */
@LargeTest
@RunWith(JUnit4.class)
@RequiresFlagsEnabled({
        android.security.Flags.FLAG_FIX_WM_DEADLOCK_IN_CONTENT_URI_PERMISSION_APIS,
        android.permission.flags.Flags.FLAG_MANAGE_CONTACTS_PERMISSION_ENABLED
})
public class ContactsContract_ManageContactsFallbackTest extends AbstractContactsContract_AllUriTest {

    @Override
    protected PermissionMode getPermissionMode() {
        return PermissionMode.MANAGE_CONTACTS_FALLBACK;
    }
}
