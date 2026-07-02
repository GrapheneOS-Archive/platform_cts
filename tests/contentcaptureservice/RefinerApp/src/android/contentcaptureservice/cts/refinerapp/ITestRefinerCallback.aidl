package android.contentcaptureservice.cts.refinerapp;

import android.os.Bundle;

interface ITestRefinerCallback {
    void onHintReceived(in Bundle hintBundle);
}
