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

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.PeopleContract;

import java.util.ArrayList;

/** Mock directory provider registered in manifest to test out-of-process proxy orchestration. */
public class CtsFakePeopleDirectoryProvider extends ContentProvider {

    public static final String VALID_LOOKUP_KEY = "cts_key_valid";
    public static final String VALID_PHONE = "555-1234";
    public static final String VALID_EMAIL = "cts@android.com";
    public static final String VALID_GROUP_KEY = "cts_group_valid";
    public static final String VALID_DISPLAY_NAME = "CTS Integrated Person";
    public static final String VALID_PHOTO_URI = "content://cts_photo";
    public static final int VALID_CAPABILITY = 3;

    private static final String[] PROJECTION = {
        PeopleContract.Persons.DISPLAY_NAME,
        PeopleContract.Persons.LOOKUP_KEY,
        PeopleContract.Persons.PHOTO_URI,
        PeopleContract.Persons.CAPABILITY,
        PeopleContract.QUERY_ARG_SELECTION_TYPE,
        PeopleContract.QUERY_ARG_SELECTION_VALUE
    };

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(
            Uri uri, String[] projection, Bundle queryArgs, CancellationSignal cancellationSignal) {
        if (queryArgs == null) return null;

        ArrayList<Bundle> queries =
                queryArgs.getParcelableArrayList(PeopleContract.QUERY_ARG_QUERIES, Bundle.class);
        if (queries == null || queries.isEmpty()) return null;

        MatrixCursor cursor = new MatrixCursor(PROJECTION);

        for (Bundle request : queries) {
            String type = request.getString(PeopleContract.QUERY_ARG_SELECTION_TYPE);
            String[] values = request.getStringArray(PeopleContract.QUERY_ARG_SELECTION_VALUE);
            if (type == null || values == null) continue;

            if (PeopleContract.Persons.Query.SELECTION_TYPE_LOOKUP_KEY.equals(type)) {
                for (String val : values) {
                    if (VALID_LOOKUP_KEY.equals(val)) {
                        cursor.addRow(
                                new Object[] {
                                    VALID_DISPLAY_NAME,
                                    VALID_LOOKUP_KEY,
                                    VALID_PHOTO_URI,
                                    VALID_CAPABILITY,
                                    type,
                                    val
                                });
                    }
                }
            } else if (PeopleContract.Persons.Query.SELECTION_TYPE_PHONE.equals(type)) {
                for (String val : values) {
                    if (VALID_PHONE.equals(val)) {
                        cursor.addRow(
                                new Object[] {
                                    VALID_DISPLAY_NAME,
                                    VALID_LOOKUP_KEY,
                                    VALID_PHOTO_URI,
                                    VALID_CAPABILITY,
                                    type,
                                    val
                                });
                    }
                }
            } else if (PeopleContract.Persons.Query.SELECTION_TYPE_EMAIL.equals(type)) {
                for (String val : values) {
                    if (VALID_EMAIL.equals(val)) {
                        cursor.addRow(
                                new Object[] {
                                    VALID_DISPLAY_NAME,
                                    VALID_LOOKUP_KEY,
                                    VALID_PHOTO_URI,
                                    VALID_CAPABILITY,
                                    type,
                                    val
                                });
                    }
                }
            } else if (PeopleContract.Persons.Query.SELECTION_TYPE_GROUP_LOOKUP_KEY.equals(type)) {
                for (String val : values) {
                    if (VALID_GROUP_KEY.equals(val)) {
                        cursor.addRow(
                                new Object[] {
                                    VALID_DISPLAY_NAME,
                                    VALID_LOOKUP_KEY,
                                    VALID_PHOTO_URI,
                                    VALID_CAPABILITY,
                                    type,
                                    val
                                });
                    }
                }
            }
        }

        return cursor;
    }

    @Override
    public Cursor query(
            Uri uri,
            String[] projection,
            String selection,
            String[] selectionArgs,
            String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
