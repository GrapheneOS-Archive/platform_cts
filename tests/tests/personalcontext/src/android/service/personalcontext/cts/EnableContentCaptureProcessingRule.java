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

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assume.assumeTrue;

import android.content.ContentCaptureOptions;
import android.content.Context;
import android.provider.DeviceConfig;
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Test rule that configures and enables Content Capture and Content Capture Processing with the
 * specified configuration provider package for testing.
 */
public final class EnableContentCaptureProcessingRule implements TestRule {
    private static final String TAG = "EnableCCProcessingRule";
    private static final long FETCH_TIMEOUT_SECONDS = 15;
    @Nullable private final String mProviderPackageName;

    public EnableContentCaptureProcessingRule() {
        this(/* providerPackageName= */ null);
    }

    public EnableContentCaptureProcessingRule(@Nullable String providerPackageName) {
        mProviderPackageName = providerPackageName;
    }

    @Override
    public Statement apply(Statement base, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                final Context context =
                        InstrumentationRegistry.getInstrumentation().getTargetContext();
                final String targetPackage =
                        mProviderPackageName != null
                                ? mProviderPackageName
                                : context.getPackageName();

                final int configId =
                        context.getResources()
                                .getIdentifier(
                                        "config_enableContentCaptureProcessing", "bool", "android");
                assumeTrue("config_enableContentCaptureProcessing not found", configId != 0);

                final boolean isCcProcessingEnabled =
                        SystemUtil.runWithShellPermissionIdentity(
                                () ->
                                        DeviceConfig.getBoolean(
                                                DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                                                "enable_content_capture_processing",
                                                context.getResources().getBoolean(configId)),
                                "android.permission.READ_DEVICE_CONFIG");
                assumeTrue("Content capture processing is disabled", isCcProcessingEnabled);

                final String[] originalProcessingEnabled = new String[1];
                try {
                    // Force-enable Content Capture, overwrite DeviceConfig to enable processing,
                    // and self-allowlist
                    SystemUtil.runWithShellPermissionIdentity(
                            () -> {
                                originalProcessingEnabled[0] =
                                        DeviceConfig.getProperty(
                                                DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                                                "enable_content_capture_processing");
                                DeviceConfig.setProperty(
                                        DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                                        "enable_content_capture_processing",
                                        "true",
                                        /* makeDefault= */ false);
                                Settings.Secure.putInt(
                                        context.getContentResolver(),
                                        Settings.Secure.CONTENT_CAPTURE_ENABLED,
                                        1);
                            },
                            "android.permission.READ_DEVICE_CONFIG",
                            "android.permission.WRITE_DEVICE_CONFIG",
                            "android.permission.WRITE_ALLOWLISTED_DEVICE_CONFIG",
                            "android.permission.WRITE_SECURE_SETTINGS");

                    context.getApplicationContext()
                            .setContentCaptureOptions(
                                    ContentCaptureOptions.forWhitelistingItself());

                    // Reset static latch so we wait for this test case's fetch
                    TestConfigurationProviderService.sRulesFetchedLatch = new CountDownLatch(1);

                    // Configure test runner package as temporary configuration provider using
                    // DeviceConfig
                    SystemUtil.runWithShellPermissionIdentity(
                            () -> {
                                DeviceConfig.setProperty(
                                        DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                                        "content_capture_processing_providers_override",
                                        targetPackage,
                                        /* makeDefault= */ false);
                            },
                            "android.permission.WRITE_DEVICE_CONFIG",
                            "android.permission.WRITE_ALLOWLISTED_DEVICE_CONFIG");

                    final boolean fetched =
                            TestConfigurationProviderService.sRulesFetchedLatch.await(
                                    FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    Log.d(TAG, "Rules fetched successfully: " + fetched);
                    assertThat(fetched).isTrue();

                    base.evaluate();
                } finally {
                    context.getApplicationContext().setContentCaptureOptions(null);
                    SystemUtil.runWithShellPermissionIdentity(
                            () -> {
                                if (originalProcessingEnabled[0] == null) {
                                    DeviceConfig.deleteProperty(
                                            DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                                            "enable_content_capture_processing");
                                } else {
                                    DeviceConfig.setProperty(
                                            DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                                            "enable_content_capture_processing",
                                            originalProcessingEnabled[0],
                                            /* makeDefault= */ false);
                                }
                                DeviceConfig.deleteProperty(
                                        DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                                        "content_capture_processing_providers_override");
                            },
                            "android.permission.READ_DEVICE_CONFIG",
                            "android.permission.WRITE_DEVICE_CONFIG",
                            "android.permission.WRITE_ALLOWLISTED_DEVICE_CONFIG",
                            "android.permission.WRITE_SECURE_SETTINGS");
                }
            }
        };
    }
}
