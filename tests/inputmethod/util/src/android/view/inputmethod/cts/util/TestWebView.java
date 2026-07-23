/*
 * Copyright (C) 2020 The Android Open Source Project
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

package android.view.inputmethod.cts.util;

import static org.junit.Assert.assertNotNull;

import android.content.Context;
import android.util.JsonReader;
import android.util.JsonToken;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.PollingCheck;

import java.io.IOException;
import java.io.StringReader;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A custom {@link WebView} class which provides a simple web page for verifying IME behavior.
 */
public class TestWebView {

    private static final class Impl extends WebView {
        private static final String MY_HTML =
                """
                <!DOCTYPE html>
                <html>
                    <head>
                        <style>
                            body { margin: 0; }
                            textarea {
                                width: 100vw;
                                height: 100vh;
                            }
                        </style>
                    </head>
                    <body>
                        <textarea autofocus></textarea>
                    </body>
                </html>
                """;
        private final String mMarker;

        Impl(Context context, String marker) {
            super(context);
            mMarker = marker;
            getSettings().setJavaScriptEnabled(true);
        }

        @Override
        public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
            final InputConnection original = super.onCreateInputConnection(outAttrs);
            final int inputType = outAttrs.inputType;
            if ((inputType & EditorInfo.TYPE_MASK_CLASS) == EditorInfo.TYPE_CLASS_TEXT
                    && (inputType & EditorInfo.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT) != 0) {
                outAttrs.privateImeOptions = mMarker;
            }
            return original;
        }

        private void loadEditorPage() {
            super.loadData(MY_HTML, "text/html", "UTF-8");
        }
    }

    /**
     * Not intended to be instantiated.
     */
    private TestWebView() {
    }

    /**
     * Launches an Activity containing a {@link android.webkit.WebView} containing a fullscreen text
     * editor (HTML's {@code textarea}).
     *
     * @param timeout timeout of loading the {@link android.webkit.WebView} page
     * @param marker string passed to privateImeOptions of EditorInfo
     * @return the sole WebView of the new Activity
     */
    public static WebView launchTestWebViewActivity(Duration timeout, String marker)
            throws Exception {
        final AtomicReference<TestWebView.Impl> webViewRef = new AtomicReference<>();
        final CountDownLatch latch = new CountDownLatch(1);

        TestActivity.startSync(
                activity -> {
                    final LinearLayout layout = new LinearLayout(activity);
                    final TestWebView.Impl webView = new Impl(activity, marker);
                    webView.setWebViewClient(
                            new WebViewClient() {
                                @Override
                                public void onPageFinished(WebView view, String url) {
                                    latch.countDown();
                                }
                            });
                    webViewRef.set(webView);
                    layout.setOrientation(LinearLayout.VERTICAL);
                    LinearLayout.LayoutParams params =
                            new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    LinearLayout.LayoutParams.MATCH_PARENT);
                    layout.addView(webView, params);
                    webView.loadEditorPage();
                    return layout;
                });

        latch.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
        return webViewRef.get();
    }

    /**
     * Verifies text in the TestWebView's sole textarea.
     *
     * @param expectedText expected text in the TextView or WebView
     * @param timeout timeout for the PollingCheck
     * @param webView the WebView to check
     * @throws AssertionError if timeout or assert fails
     */
    public static void verifyText(String expectedText, Duration timeout, WebView webView) {
        final String script =
                """
                (() => {
                    var el = document.querySelector('textarea');
                    return el ? el.value : 'ELEMENT_NOT_FOUND';
                })();
                """;
        final AtomicReference<String> lastSeenValue =
                new AtomicReference<>("[lastSeenValue has never been updated]");
        assertNotNull(webView);

        PollingCheck.waitFor(
                timeout.toMillis(),
                () -> {
                    final CompletableFuture<String> jsResultFuture = new CompletableFuture<>();
                    final Duration jsEvaluationTimeout = Duration.ofMillis(1000);

                    InstrumentationRegistry.getInstrumentation()
                            .runOnMainSync(
                                    () -> {
                                        webView.evaluateJavascript(
                                                script,
                                                value -> {
                                                    jsResultFuture.complete(value);
                                                });
                                    });

                    String jsResult = "";
                    try {
                        jsResult =
                                jsResultFuture.get(
                                        jsEvaluationTimeout.toMillis(), TimeUnit.MILLISECONDS);
                    } catch (Exception e) {
                        lastSeenValue.set("[timed out evaluating Javascript]");
                        return false;
                    }

                    String jsResultSanitized = "";
                    try (JsonReader reader = new JsonReader(new StringReader(jsResult))) {
                        reader.setLenient(true);
                        if (reader.peek() == JsonToken.STRING) {
                            jsResultSanitized = reader.nextString();
                        }
                    } catch (IOException e) {
                        lastSeenValue.set(
                                "[JSON parsing error, raw input was: <" + jsResult + ">]");
                        return false;
                    }

                    lastSeenValue.set(jsResultSanitized);
                    return expectedText.equals(jsResultSanitized);
                },
                () ->
                        "Timed out waiting for text. Expected: <"
                                + expectedText
                                + ">, actual: <"
                                + lastSeenValue.get()
                                + ">");
    }
}
