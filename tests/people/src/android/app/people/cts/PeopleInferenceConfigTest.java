/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package android.app.people.cts;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import android.app.people.PeopleInferenceConfig;
import android.app.people.RankingSpec;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class PeopleInferenceConfigTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testPeopleInferenceConfig_nullSessionId() {
        assertThrows(NullPointerException.class, () -> new PeopleInferenceConfig.Builder(null));
    }

    @Test
    public void testPeopleInferenceConfig_invalidParcel() {
        String sessionId = null;
        RankingSpec rankingSpec =
                new RankingSpec.Builder().setPredefinedSpecName("predefined_spec").build();

        Parcel parcel = Parcel.obtain();
        parcel.writeString(sessionId);
        parcel.writeTypedObject(rankingSpec, 0);
        parcel.setDataPosition(0);

        assertThrows(
                NullPointerException.class,
                () -> PeopleInferenceConfig.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testPeopleInferenceConfig_valid_withoutRankingSpec() {
        String sessionId = "session1";

        PeopleInferenceConfig config = new PeopleInferenceConfig.Builder(sessionId).build();
        Parcel parcel = Parcel.obtain();
        config.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        PeopleInferenceConfig parcelled = PeopleInferenceConfig.CREATOR.createFromParcel(parcel);

        assertThat(config.getSessionId()).isEqualTo(sessionId);
        assertThat(config.getRankingSpec()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(config);
        assertThat(parcelled).isEqualTo(config);
    }

    @Test
    public void testPeopleInferenceConfig_valid_withRankingSpec() {
        String sessionId = "session1";
        RankingSpec rankingSpec = new RankingSpec.Builder().build();

        PeopleInferenceConfig config =
                new PeopleInferenceConfig.Builder(sessionId).setRankingSpec(rankingSpec).build();
        Parcel parcel = Parcel.obtain();
        config.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        PeopleInferenceConfig parcelled = PeopleInferenceConfig.CREATOR.createFromParcel(parcel);

        assertThat(config.getSessionId()).isEqualTo(sessionId);
        assertThat(config.getRankingSpec()).isEqualTo(rankingSpec);
        assertThat(parcelled).isNotSameInstanceAs(config);
        assertThat(parcelled).isEqualTo(config);
    }
}
