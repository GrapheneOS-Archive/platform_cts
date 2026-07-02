package android.contentcaptureservice.cts.refinerapp;

import android.service.personalcontext.hint.ContextHintWrapper;

interface ITestRefinerCallback {
    void onHintReceived(in ContextHintWrapper wrapper);
}
