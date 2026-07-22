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
import static android.provider.cts.people.CtsPeopleQueryUtils.assertQueriesEqual;

import static com.google.common.truth.Truth.assertThat;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Bundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.PeopleContract;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RunWith(Parameterized.class)
public class PeopleContract_InteractionRequestTest extends PeopleContract_BaseTest {

    private final String mTestName;
    private final Bundle mQueryArgs;

    @Parameterized.Parameters(name = "{0}")
    public static Collection<Object[]> data() {
        return List.of(
                new Object[] {
                        "lookupKey",
                        new PeopleContract.Persons.Query.Builder()
                                .addLookupQuery(
                                        TARGET_PACKAGE,
                                        List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.lookupKey()))
                                .build()
                },
                new Object[] {
                        "phone",
                        new PeopleContract.Persons.Query.Builder()
                                .addPhoneQuery(
                                        TARGET_PACKAGE,
                                        List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.phoneNumber()))
                                .build()
                },
                new Object[] {
                        "email",
                        new PeopleContract.Persons.Query.Builder()
                                .addEmailQuery(
                                        TARGET_PACKAGE,
                                        List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.email()))
                                .build()
                },
                new Object[] {
                        "groupLookupKey",
                        new PeopleContract.Persons.Query.Builder()
                                .addGroupQuery(
                                        TARGET_PACKAGE,
                                        List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.groupLookupKey()))
                                .build()
                }
        );
    }

    public PeopleContract_InteractionRequestTest(String testName, Bundle queryArgs) {
        mTestName = testName;
        mQueryArgs = queryArgs;
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_routesToDirectoryActivity() throws Exception {
        CtsFakePeopleInteractionActivity.reset();

        PendingIntent pendingIntent =
                PeopleContract.createPeopleInteractionRequest(
                        mResolver, PeopleContract.Intents.PEOPLE_INTERACTION_TYPE_VOICE, mQueryArgs);

        assertThat(pendingIntent).isNotNull();

        // Launch the PendingIntent and verify it starts our Activity with correct extras.
        ActivityOptions options = ActivityOptions.makeBasic();
        options.setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        pendingIntent.send(null, 0, null, null, null, null, options.toBundle());

        boolean launched = CtsFakePeopleInteractionActivity.sLatch.await(5, TimeUnit.SECONDS);
        assertThat(launched).isTrue();

        Intent launchedIntent = CtsFakePeopleInteractionActivity.sLastIntent;
        assertThat(launchedIntent).isNotNull();
        assertThat(launchedIntent.getAction())
                .isEqualTo(PeopleContract.Intents.ACTION_START_PEOPLE_INTERACTION);
        assertThat(launchedIntent.getPackage()).isEqualTo(TARGET_PACKAGE);

        // Verify extras
        assertThat(
                        launchedIntent.getStringExtra(
                                PeopleContract.Intents.EXTRA_PEOPLE_INTERACTION_TYPE))
                .isEqualTo(PeopleContract.Intents.PEOPLE_INTERACTION_TYPE_VOICE);

        // Verify E2E query arguments matches the original queryArgs builder input
        Bundle receivedQueryArgs =
                launchedIntent.getParcelableExtra(
                        PeopleContract.Intents.EXTRA_PEOPLE_QUERY_ARGS, Bundle.class);
        assertQueriesEqual(receivedQueryArgs, mQueryArgs);
    }
}
