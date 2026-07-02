package android.contentcaptureservice.cts.refinerapp;

import android.contentcaptureservice.cts.refinerapp.ITestRefinerCallback;

interface ITestRefinerHelper {
    void registerCallback(ITestRefinerCallback callback);
    void unregisterCallback(ITestRefinerCallback callback);
}
