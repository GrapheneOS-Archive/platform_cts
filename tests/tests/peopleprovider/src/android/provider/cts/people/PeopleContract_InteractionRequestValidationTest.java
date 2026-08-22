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

import android.os.Bundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.PeopleContract;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class PeopleContract_InteractionRequestValidationTest extends PeopleContract_BaseTest {

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_invalidTargetPackage_throwsException() {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery("com.not.a.real.package.name", List.of("some_key"))
                        .build();

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        PeopleContract.createPeopleInteractionRequest(
                                mResolver,
                                PeopleContract.Intents.PEOPLE_INTERACTION_TYPE_VOICE,
                                queryArgs));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_multipleTargetPackages_throwsException() {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(TARGET_PACKAGE, List.of("some_key"))
                        .addPhoneQuery("different.package.name", List.of("555-1234"))
                        .build();

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        PeopleContract.createPeopleInteractionRequest(
                                mResolver,
                                PeopleContract.Intents.PEOPLE_INTERACTION_TYPE_VOICE,
                                queryArgs));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_emptyQueryArgs_throwsException() {
        Bundle queryArgs = new Bundle();

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        PeopleContract.createPeopleInteractionRequest(
                                mResolver,
                                PeopleContract.Intents.PEOPLE_INTERACTION_TYPE_VOICE,
                                queryArgs));
    }
}
