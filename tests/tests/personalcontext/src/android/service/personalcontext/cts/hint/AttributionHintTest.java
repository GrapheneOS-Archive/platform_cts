/*
 * Copyright 2026 The Android Open Source Project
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

package android.service.personalcontext.cts.hint;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.os.Bundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.personalcontext.Flags;
import android.service.personalcontext.cts.Util;
import android.service.personalcontext.hint.AttributionHint;
import android.service.personalcontext.insight.BundleInsight;
import android.service.personalcontext.insight.ContextInsight;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.RequiredServiceRule;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Build/Install/Run: atest CtsPersonalContextTestCases:AttributionHintTest */
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE)
@RunWith(AndroidJUnit4.class)
public class AttributionHintTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public final RequiredServiceRule mRequiredServiceRule =
            new RequiredServiceRule(Util.PERSONAL_CONTEXT_SERVICE_NAME);

    @ApiTest(apis = {"android.service.personalcontext.hint.AttributionHint#AttributionHint"})
    @Test
    public void testConstructorThrowsError_ifInsightIsNull() {
        assertThrows(NullPointerException.class, () -> new AttributionHint((ContextInsight) null));
    }

    @ApiTest(apis = {"android.service.personalcontext.hint.AttributionHint#getInsight"})
    @Test
    public void testAttributionHintParcelUnparcel() throws Exception {
        final ContextInsight insight =
                new BundleInsight.Builder().setDataBundle(new Bundle()).build();
        final AttributionHint hint = new AttributionHint(insight);

        final AttributionHint outputHint = ContextHintTestUtils.assertParcelUnparcel(hint);

        final ContextInsight outputInsight = outputHint.getInsight();
        assertThat(outputInsight).isInstanceOf(BundleInsight.class);
    }
}
