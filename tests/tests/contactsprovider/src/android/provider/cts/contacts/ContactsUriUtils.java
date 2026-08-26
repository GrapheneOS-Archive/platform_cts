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

import android.content.ContentValues;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.SyncState;

import java.util.HashMap;
import java.util.Map;

/** Utility constants and helper methods for ContactsProvider URIs. */
public class ContactsUriUtils {

    // Contains entries for Uris that require specific values when inserting
    public static final Map<String, ContentValues> URI_INSERT_VALUES;

    static {
        URI_INSERT_VALUES = new HashMap<>();
        ContentValues values = new ContentValues();
        values.put(SyncState.ACCOUNT_NAME, "abc");
        values.put(SyncState.ACCOUNT_TYPE, "def");
        URI_INSERT_VALUES.put("content://com.android.contacts/syncstate", values);
        URI_INSERT_VALUES.put("content://com.android.contacts/syncstate/1", values);
        URI_INSERT_VALUES.put("content://com.android.contacts/profile/syncstate", values);

        values = new ContentValues();
        values.put(ContactsContract.Settings.ACCOUNT_NAME, "abc");
        values.put(ContactsContract.Settings.ACCOUNT_TYPE, "def");
        URI_INSERT_VALUES.put("content://com.android.contacts/settings", values);
    }

    // "-" : Query not supported.
    // "!" : Can't query because it requires additional permissions (e.g. cross-user or MANAGE_CONTACTS_PICKER_SESSION).
    // "d" : supports delete.
    // "u" : supports update.
    // "i" : supports insert.
    // "r" : supports read.
    // "w" : supports write.
    // "s" : has x_times_contacted and x_last_time_contacted.
    // "t" : has x_times_used and x_last_time_used.
    public static final String[][] URIs = {
        {"content://com.android.contacts/contacts", "sud"},
        {"content://com.android.contacts/contacts/enterprise", "s"},
        {"content://com.android.contacts/contacts/1", "sud"},
        {"content://com.android.contacts/contacts/1/data", "t"},
        {"content://com.android.contacts/contacts/1/entities", "t"},
        {"content://com.android.contacts/contacts/1/suggestions"},
        {"content://com.android.contacts/contacts/1/suggestions/XXX"},
        {"content://com.android.contacts/contacts/1/photo", "r"},
        {"content://com.android.contacts/contacts/1/display_photo", "-r"},
        {"content://com.android.contacts/contacts_corp/1/photo", "-r"},
        {"content://com.android.contacts/contacts_corp/1/display_photo", "-r"},
        {"content://com.android.contacts/contacts/filter", "s"},
        {"content://com.android.contacts/contacts/filter/XXX", "s"},
        {"content://com.android.contacts/contacts/mimes", "!"},
        {"content://com.android.contacts/contacts/mimes/filter/XXX", "!"},
        {"content://com.android.contacts/contacts/lookup/nlookup", "sud"},
        {"content://com.android.contacts/contacts/lookup/nlookup/data", "t"},
        {"content://com.android.contacts/contacts/lookup/nlookup/photo", "tr"},
        {"content://com.android.contacts/contacts/lookup/nlookup/1", "sud"},
        {"content://com.android.contacts/contacts/lookup/nlookup/1/data"},
        {"content://com.android.contacts/contacts/lookup/nlookup/1/photo", "r"},
        {"content://com.android.contacts/contacts/lookup/nlookup/display_photo", "-r"},
        {"content://com.android.contacts/contacts/lookup/nlookup/1/display_photo", "-r"},
        {"content://com.android.contacts/contacts/lookup/nlookup/entities"},
        {"content://com.android.contacts/contacts/lookup/nlookup/1/entities"},
        {"content://com.android.contacts/contacts/as_vcard/nlookup", "r"},
        {"content://com.android.contacts/contacts/as_multi_vcard/XXX"},
        {"content://com.android.contacts/contacts/strequent/", "s"},
        {"content://com.android.contacts/contacts/strequent/filter/XXX", "s"},
        {"content://com.android.contacts/contacts/group/XXX"},
        {"content://com.android.contacts/contacts/frequent", "s"},
        {"content://com.android.contacts/contacts/delete_usage", "-d"},
        {"content://com.android.contacts/contacts/filter_enterprise?directory=0", "s"},
        {"content://com.android.contacts/contacts/filter_enterprise/XXX?directory=0", "s"},
        {"content://com.android.contacts/raw_contacts", "siud"},
        {"content://com.android.contacts/raw_contacts/1", "sud"},
        {"content://com.android.contacts/raw_contacts/1/data", "tu"},
        {"content://com.android.contacts/raw_contacts/1/display_photo", "-rw"},
        {"content://com.android.contacts/raw_contacts/1/entity"},
        {"content://com.android.contacts/raw_contact_entities"},
        {"content://com.android.contacts/raw_contact_entities_corp", "!"},
        {"content://com.android.contacts/data", "tud"},
        {"content://com.android.contacts/data/1", "tudr"},
        {"content://com.android.contacts/data/phones", "t"},
        {"content://com.android.contacts/data_enterprise/phones", "t"},
        {"content://com.android.contacts/data/phones/1", "tud"},
        {"content://com.android.contacts/data/phones/filter", "t"},
        {"content://com.android.contacts/data/phones/filter/XXX", "t"},
        {"content://com.android.contacts/data/phones/filter_enterprise?directory=0", "t"},
        {"content://com.android.contacts/data/phones/filter_enterprise/XXX?directory=0", "t"},
        {"content://com.android.contacts/data/emails", "t"},
        {"content://com.android.contacts/data/emails/1", "tud"},
        {"content://com.android.contacts/data/emails/lookup", "t"},
        {"content://com.android.contacts/data/emails/lookup/XXX", "t"},
        {"content://com.android.contacts/data/emails/filter", "t"},
        {"content://com.android.contacts/data/emails/filter/XXX", "t"},
        {"content://com.android.contacts/data/emails/filter_enterprise?directory=0", "t"},
        {"content://com.android.contacts/data/emails/filter_enterprise/XXX?directory=0", "t"},
        {"content://com.android.contacts/data/emails/lookup_enterprise", "t"},
        {"content://com.android.contacts/data/emails/lookup_enterprise/XXX", "t"},
        {"content://com.android.contacts/data/postals", "t"},
        {"content://com.android.contacts/data/postals/1", "tud"},
        {"content://com.android.contacts/data/usagefeedback/1,2,3", "-u"},
        {"content://com.android.contacts/data/callables/", "t"},
        {"content://com.android.contacts/data/callables/1", "tud"},
        {"content://com.android.contacts/data/callables/filter", "t"},
        {"content://com.android.contacts/data/callables/filter/XXX", "t"},
        {"content://com.android.contacts/data/callables/filter_enterprise?directory=0", "t"},
        {"content://com.android.contacts/data/callables/filter_enterprise/XXX?directory=0", "t"},
        {"content://com.android.contacts/data/contactables/", "t"},
        {"content://com.android.contacts/data/contactables/filter", "t"},
        {"content://com.android.contacts/data/contactables/filter/XXX", "t"},
        {"content://com.android.contacts/groups", "iud"},
        {"content://com.android.contacts/groups/1", "ud"},
        {"content://com.android.contacts/groups_summary"},
        {"content://com.android.contacts/syncstate", "iud"},
        {"content://com.android.contacts/syncstate/1", "-ud"},
        {"content://com.android.contacts/profile/syncstate", "iud"},
        {"content://com.android.contacts/phone_lookup/XXX"},
        {"content://com.android.contacts/phone_lookup_enterprise/XXX"},
        {"content://com.android.contacts/aggregation_exceptions", "u"},
        {"content://com.android.contacts/settings", "iud"},
        {"content://com.android.contacts/status_updates", "ud"},
        {"content://com.android.contacts/status_updates/1"},
        {"content://com.android.contacts/search_suggest_query"},
        {"content://com.android.contacts/search_suggest_query/XXX"},
        {"content://com.android.contacts/search_suggest_shortcut/XXX"},
        {"content://com.android.contacts/provider_status"},
        {"content://com.android.contacts/directories", "u"},
        {"content://com.android.contacts/directories/1"},
        {"content://com.android.contacts/directories_enterprise"},
        {"content://com.android.contacts/directories_enterprise/1"},
        {"content://com.android.contacts/complete_name"},
        {"content://com.android.contacts/profile", "su"},
        {"content://com.android.contacts/profile/entities", "s"},
        {"content://com.android.contacts/profile/data", "tud"},
        {"content://com.android.contacts/profile/data/1", "td"},
        {"content://com.android.contacts/profile/photo", "t"},
        {"content://com.android.contacts/profile/display_photo", "-r"},
        {"content://com.android.contacts/profile/as_vcard", "r"},
        {"content://com.android.contacts/profile/raw_contacts", "siud"},

        // Note this should have supported update... Too late to add.
        {"content://com.android.contacts/profile/raw_contacts/1", "sd"},
        {"content://com.android.contacts/profile/raw_contacts/1/data", "tu"},
        {"content://com.android.contacts/profile/raw_contacts/1/entity"},
        {"content://com.android.contacts/profile/status_updates", "ud"},
        {"content://com.android.contacts/profile/raw_contact_entities"},
        {"content://com.android.contacts/display_photo/1", "-r"},
        {"content://com.android.contacts/photo_dimensions"},
        {"content://com.android.contacts/deleted_contacts"},
        {"content://com.android.contacts/deleted_contacts/1"},
        {"content://com.android.contacts/directory_file_enterprise/XXX?directory=0", "-"},
    };

    /** Returns the Uri object for the given path spec. */
    public static Uri getUri(String[] path) {
        return Uri.parse(path[0]);
    }

    /** Returns whether the URI path spec supports query operations. */
    public static boolean supportsQuery(String[] path) {
        if (path.length == 1) {
            return true; // supports query by default.
        }
        return !(path[1].contains("-") || path[1].contains("!"));
    }

    /** Returns whether the URI path spec supports insert operations. */
    public static boolean supportsInsert(String[] path) {
        return (path.length) >= 2 && path[1].contains("i");
    }

    /** Returns whether the URI path spec supports update operations. */
    public static boolean supportsUpdate(String[] path) {
        return (path.length) >= 2 && path[1].contains("u");
    }

    /** Returns whether the URI path spec supports delete operations. */
    public static boolean supportsDelete(String[] path) {
        return (path.length) >= 2 && path[1].contains("d");
    }

    /** Returns whether the URI path spec supports openInputStream operations. */
    public static boolean supportsRead(String[] path) {
        return (path.length) >= 2 && path[1].contains("r");
    }

    /** Returns whether the URI path spec supports openOutputStream operations. */
    public static boolean supportsWrite(String[] path) {
        return (path.length) >= 2 && path[1].contains("w");
    }

    /** Returns whether the URI path spec supports times contacted fields. */
    public static boolean supportsTimesContacted(String[] path) {
        return path.length > 1 && path[1].contains("s");
    }

    /** Returns whether the URI path spec supports times used fields. */
    public static boolean supportsTimesUsed(String[] path) {
        return path.length > 1 && path[1].contains("t");
    }
}
