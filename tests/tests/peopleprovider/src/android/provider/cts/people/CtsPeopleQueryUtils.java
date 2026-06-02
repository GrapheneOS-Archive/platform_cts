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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.os.Bundle;
import android.provider.PeopleContract;

import static com.google.common.truth.Truth.assertThat;

import java.util.ArrayList;
import java.util.List;

/**
 * Test utility verifying and mapping query target records in {@link PeopleContract} E2E CTS tests.
 */
public final class CtsPeopleQueryUtils {

    private CtsPeopleQueryUtils() {}

    /** Unique record representing a mapped query request for assertions in CTS tests. */
    public record TestablePeopleQuery(
            @NonNull String packageName,
            @NonNull String selectionType,
            @NonNull List<String> selectionValues) {}

    /**
     * Extracts the top-level queryArgs Bundle (from Intents.EXTRA_PEOPLE_QUERY_ARGS) and maps all
     * nested subqueries to a simple list of {@link TestablePeopleQuery}s. Subqueries with
     * missing/null fields are safely filtered out.
     */
    @NonNull
    public static List<TestablePeopleQuery> queriesIn(@Nullable Bundle queryArgs) {
        if (queryArgs == null) {
            return List.of();
        }
        ArrayList<Bundle> list =
                queryArgs.getParcelableArrayList(PeopleContract.QUERY_ARG_QUERIES, Bundle.class);
        if (list == null) {
            return List.of();
        }

        return list.stream()
                .filter(
                        b ->
                                b.getString(PeopleContract.QUERY_ARG_PACKAGE) != null
                                        && b.getString(PeopleContract.QUERY_ARG_SELECTION_TYPE)
                                                != null
                                        && b.getStringArray(
                                                        PeopleContract.QUERY_ARG_SELECTION_VALUE)
                                                != null)
                .map(
                        b ->
                                new TestablePeopleQuery(
                                        b.getString(PeopleContract.QUERY_ARG_PACKAGE),
                                        b.getString(PeopleContract.QUERY_ARG_SELECTION_TYPE),
                                        List.of(
                                                b.getStringArray(
                                                        PeopleContract.QUERY_ARG_SELECTION_VALUE))))
                .toList();
    }

    /**
     * Asserts that two query argument Bundles represent functionally identical queries by
     * extracting, normalized-sorting, and checking their subquery lists.
     */
    public static void assertQueriesEqual(@Nullable Bundle actual, @Nullable Bundle expected) {
        assertThat(queriesIn(actual)).containsExactlyElementsIn(queriesIn(expected));
    }
}
