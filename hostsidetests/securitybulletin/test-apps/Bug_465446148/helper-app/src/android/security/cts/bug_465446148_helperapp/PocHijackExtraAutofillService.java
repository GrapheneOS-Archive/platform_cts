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

import android.service.autofill.SaveInfo;

/**
 * Autofill Service that injects a valid HTTPS scheme HTML anchor tag inside the SaveInfo
 * description to verify PendingIntent immutability.
 */
public class PocHijackExtraAutofillService extends BasePocAutofillService {
    private static final String TAG = "Bug_465446148";
    private static final String CTS_DOMAIN = "bug465446148.security.cts.com";

    @Override
    protected String getTag() {
        return TAG;
    }

    @Override
    protected void configureSaveInfo(SaveInfo.Builder saveInfo) {
        String html = "<a href=\"https://" + CTS_DOMAIN + "\">Go to Exploit</a>";
        saveInfo.setDescription(getExploitSpanned(html));
    }
}
