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

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.net.Uri;
import android.provider.ContactsContract;

import androidx.annotation.NonNull;

/** Utility class containing common ContactsProvider interactions to simplify CTS tests. */
public final class CtsContactsProviderUtils {

    private CtsContactsProviderUtils() {}

    /**
     * Inserts a mock raw contact with a given phone number.
     *
     * @param resolver The ContentResolver.
     * @param phoneNumber The phone number.
     * @return The rawContactId of the created contact.
     */
    public static long insertContactWithPhone(
            @NonNull ContentResolver resolver, @NonNull String phoneNumber) {
        ContentValues rawContactValues = new ContentValues();
        Uri rawContactUri =
                resolver.insert(ContactsContract.RawContacts.CONTENT_URI, rawContactValues);
        if (rawContactUri == null) {
            throw new RuntimeException("Failed to insert mock raw contact");
        }
        long rawContactId = ContentUris.parseId(rawContactUri);

        ContentValues phoneValues = new ContentValues();
        phoneValues.put(ContactsContract.Data.RAW_CONTACT_ID, rawContactId);
        phoneValues.put(
                ContactsContract.Data.MIMETYPE,
                ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE);
        phoneValues.put(ContactsContract.CommonDataKinds.Phone.NUMBER, phoneNumber);
        phoneValues.put(
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE);

        Uri phoneUri = resolver.insert(ContactsContract.Data.CONTENT_URI, phoneValues);
        if (phoneUri == null) {
            deleteContact(resolver, rawContactId);
            throw new RuntimeException("Failed to associate phone number with mock contact");
        }

        return rawContactId;
    }

    /**
     * Safely deletes the raw contact by ID.
     *
     * @param resolver The ContentResolver.
     * @param rawContactId The rawContactId.
     */
    public static void deleteContact(@NonNull ContentResolver resolver, long rawContactId) {
        resolver.delete(
                ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, rawContactId),
                null,
                null);
    }
}
