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

package android.security.cts.bug_465446148_helperapp;

import android.service.autofill.CustomDescription;
import android.service.autofill.SaveInfo;
import android.widget.RemoteViews;

/**
 * Custom Description Autofill Service that packages a custom RemoteViews layout inside the SaveInfo
 * custom description.
 */
public class PocCustomDescriptionAutofillService extends BasePocAutofillService {
    private static final String TAG = "Bug_465446148";

    @Override
    protected String getTag() {
        return TAG;
    }

    @Override
    protected void configureSaveInfo(SaveInfo.Builder saveInfo) {
        RemoteViews presentation = new RemoteViews(getPackageName(), R.layout.exploit_layout);
        presentation.setTextViewText(R.id.exploit_text, getExploitSpanned(EXPLOIT_HTML));

        CustomDescription customDescription = new CustomDescription.Builder(presentation).build();
        saveInfo.setCustomDescription(customDescription);
    }
}
