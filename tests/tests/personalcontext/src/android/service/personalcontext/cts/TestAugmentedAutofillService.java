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

package android.service.personalcontext.cts;

import android.os.CancellationSignal;
import android.service.autofill.augmented.AugmentedAutofillService;
import android.service.autofill.augmented.FillCallback;
import android.service.autofill.augmented.FillController;
import android.service.autofill.augmented.FillRequest;
import android.util.ArraySet;
import android.util.Log;
import android.view.autofill.AutofillManager;

import androidx.annotation.NonNull;

/** Test AugmentedAutofillService for verifying AutofillInlineRequestHint generation. */
public class TestAugmentedAutofillService extends AugmentedAutofillService {
    private static final String TAG = "TestAugmentedAutofillService";

    @Override
    public void onConnected() {
        super.onConnected();
        Log.d(TAG, "onConnected");
        final AutofillManager afm = getSystemService(AutofillManager.class);
        if (afm != null) {
            final ArraySet<String> packages = new ArraySet<>();
            packages.add(getPackageName());
            afm.setAugmentedAutofillWhitelist(packages, /* activities= */ null);
        }
    }

    @Override
    public void onFillRequest(
            @NonNull FillRequest request,
            @NonNull CancellationSignal cancellationSignal,
            @NonNull FillController controller,
            @NonNull FillCallback callback) {
        Log.d(TAG, "onFillRequest: " + request);
        callback.onSuccess(null);
    }
}
