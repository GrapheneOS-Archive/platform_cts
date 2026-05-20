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

import android.app.assist.AssistStructure;
import android.os.CancellationSignal;
import android.service.autofill.AutofillService;
import android.service.autofill.FillCallback;
import android.service.autofill.FillContext;
import android.service.autofill.FillRequest;
import android.service.autofill.FillResponse;
import android.service.autofill.SaveCallback;
import android.service.autofill.SaveInfo;
import android.service.autofill.SaveRequest;
import android.text.Html;
import android.text.Spanned;
import android.util.Log;
import android.view.autofill.AutofillId;

import java.util.ArrayList;
import java.util.List;

/**
 * Base Autofill Service that encapsulates common AssistStructure traversal and SaveInfo/FillRequest
 * handling logic to minimize duplicate code.
 */
public abstract class BasePocAutofillService extends AutofillService {
    protected static final String EXPLOIT_URL = "evil_465446148://exploit";
    protected static final String EXPLOIT_HTML =
            "<a href=\"" + EXPLOIT_URL + "\">Go to Exploit</a>";

    protected Spanned getExploitSpanned(String html) {
        return Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY);
    }

    protected abstract String getTag();

    protected abstract void configureSaveInfo(SaveInfo.Builder saveInfo);

    @Override
    public void onFillRequest(
            FillRequest request, CancellationSignal cancellationSignal, FillCallback callback) {
        Log.d(getTag(), "onFillRequest starting");
        FillResponse.Builder response = new FillResponse.Builder();

        List<FillContext> contexts = request.getFillContexts();
        if (contexts.isEmpty()) {
            callback.onSuccess(null);
            return;
        }

        AssistStructure structure = contexts.get(contexts.size() - 1).getStructure();
        List<AutofillId> ids = new ArrayList<>();
        traverseStructure(structure, ids);

        Log.d(getTag(), "Found EditText nodes: " + ids.size());

        if (ids.isEmpty()) {
            Log.d(getTag(), "No EditText nodes found, returning null response");
            callback.onSuccess(null);
            return;
        }

        AutofillId[] autofillIds = ids.toArray(new AutofillId[0]);

        SaveInfo.Builder saveInfo =
                new SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_PASSWORD, autofillIds);

        configureSaveInfo(saveInfo);

        response.setSaveInfo(saveInfo.build());

        callback.onSuccess(response.build());
    }

    private void traverseStructure(AssistStructure structure, List<AutofillId> ids) {
        int nodes = structure.getWindowNodeCount();
        for (int i = 0; i < nodes; i++) {
            AssistStructure.WindowNode windowNode = structure.getWindowNodeAt(i);
            AssistStructure.ViewNode viewNode = windowNode.getRootViewNode();
            traverseNode(viewNode, ids);
        }
    }

    private void traverseNode(AssistStructure.ViewNode viewNode, List<AutofillId> ids) {
        if (viewNode.getClassName() != null) {
            if (viewNode.getClassName().contains("EditText")) {
                if (viewNode.getAutofillId() != null) {
                    ids.add(viewNode.getAutofillId());
                }
            }
        }

        int childrenSize = viewNode.getChildCount();
        for (int i = 0; i < childrenSize; i++) {
            traverseNode(viewNode.getChildAt(i), ids);
        }
    }

    @Override
    public void onSaveRequest(SaveRequest request, SaveCallback callback) {
        Log.d(getTag(), "onSaveRequest");
        callback.onSuccess();
    }
}
