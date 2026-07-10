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
package android.contentcaptureservice.cts.processing;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assume.assumeTrue;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.contentcaptureservice.cts.Helper;
import android.contentcaptureservice.cts.R;
import android.contentcaptureservice.cts.refinerapp.ITestRefinerCallback;
import android.contentcaptureservice.cts.refinerapp.ITestRefinerHelper;
import android.os.Bundle;
import android.os.IBinder;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.personalcontext.hint.CapturedText;
import android.service.personalcontext.hint.ContextHint;
import android.service.personalcontext.PersonalContextManager;
import android.service.personalcontext.hint.RecentViewHint;
import android.service.personalcontext.hint.UserInputHint;
import android.service.personalcontext.hint.UserInputText;
import android.service.personalcontext.hint.ContextHintWrapper;
import android.util.Log;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.SystemUtil;
import android.os.Parcel;
import android.os.Parcelable;
import android.service.contentcapture.ContentCaptureAllowlistEntry;
import android.service.contentcapture.ContentCaptureProcessingRule;
import android.service.contentcapture.MemoryRecentViewRule;
import android.service.contentcapture.MemoryUserInputRule;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** CTS test verifying ephemeral memory rule providing and hint generation. */
@RequiresFlagsEnabled({
  android.service.personalcontext.Flags.FLAG_ENABLE_PERSONAL_CONTEXT_SERVICE,
    android.view.contentcapture.flags.Flags.FLAG_ENABLE_CONTENT_CAPTURE_PROCESSING_SERVICE
})
@RunWith(AndroidJUnit4.class)
public class EphemeralMemoryProcessingTest {
  @Rule
  public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

  private static final String TAG = "EphemeralMemoryTest";
  private ITestRefinerHelper mHelper;
  private String mOriginalProcessingEnabled;
  private final CountDownLatch mLatch = new CountDownLatch(1);
  private final List<ContextHint> mReceivedHints = new CopyOnWriteArrayList<>();
  private final CountDownLatch mCallbackLatch = new CountDownLatch(2);
  private final ITestRefinerCallback mCallback =
      new ITestRefinerCallback.Stub() {
        @Override
        public void onHintReceived(ContextHintWrapper wrapper) {
          Log.d(TAG, "onHintReceived");
          if (wrapper != null && wrapper.getContextHint() != null) {
            mReceivedHints.add(wrapper.getContextHint());
          }
          mCallbackLatch.countDown();
        }
      };
  private final ServiceConnection mConnection =
      new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
          mHelper = ITestRefinerHelper.Stub.asInterface(service);
          mLatch.countDown();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
          mHelper = null;
        }
      };

  @Before
  public void setUp() throws Exception {
    Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    int configId =
        context
            .getResources()
            .getIdentifier("config_enableContentCaptureProcessing", "bool", "android");
    assumeTrue("config_enableContentCaptureProcessing not found", configId != 0);

    boolean isCcProcessingEnabled =
        SystemUtil.runWithShellPermissionIdentity(
            () ->
                android.provider.DeviceConfig.getBoolean(
                    android.provider.DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                    "enable_content_capture_processing",
                    context.getResources().getBoolean(configId)),
            "android.permission.READ_DEVICE_CONFIG");
    assumeTrue("Content capture processing is disabled", isCcProcessingEnabled);

    // Force-enable Content Capture, overwrite DeviceConfig to enable processing, and
    // self-allowlist
    SystemUtil.runWithShellPermissionIdentity(
        () -> {
          mOriginalProcessingEnabled =
              android.provider.DeviceConfig.getProperty(
                  android.provider.DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                  "enable_content_capture_processing");
          android.provider.DeviceConfig.setProperty(
              android.provider.DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
              "enable_content_capture_processing",
              "true",
              /* makeDefault= */ false);
          android.provider.Settings.Secure.putInt(
              context.getContentResolver(),
              android.provider.Settings.Secure.CONTENT_CAPTURE_ENABLED,
              1);
        },
        "android.permission.READ_DEVICE_CONFIG",
        "android.permission.WRITE_DEVICE_CONFIG",
        "android.permission.WRITE_ALLOWLISTED_DEVICE_CONFIG",
        "android.permission.WRITE_SECURE_SETTINGS");
    context
        .getApplicationContext()
        .setContentCaptureOptions(android.content.ContentCaptureOptions.forWhitelistingItself());
    android.service.personalcontext.PersonalContextManager personalContextManager =
        context.getSystemService(android.service.personalcontext.PersonalContextManager.class);
    if (personalContextManager != null) {
      SystemUtil.runWithShellPermissionIdentity(
          () -> personalContextManager.setPersonalContextModeEnabled(context.getPackageName(), true),
          "android.permission.CHANGE_PERSONAL_CONTEXT_MODE");
    }
    // Reset the static latch so we wait for this test case's fetch
    CtsConfigurationProviderService.sRulesFetchedLatch = new CountDownLatch(1);
    // Configure test app package as a temporary configuration provider using DeviceConfig
    SystemUtil.runWithShellPermissionIdentity(
        () -> {
          android.provider.DeviceConfig.setProperty(
              android.provider.DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
              "content_capture_processing_providers_override",
              context.getPackageName(),
              /* makeDefault= */ false);
        },
        "android.permission.WRITE_DEVICE_CONFIG",
        "android.permission.WRITE_ALLOWLISTED_DEVICE_CONFIG");
    // Bind to helper service first to be able to clear hints
    Intent intent = new Intent();
    intent.setComponent(
        new ComponentName(
            "android.contentcaptureservice.cts.refinerapp",
            "android.contentcaptureservice.cts.refinerapp.TestRefinerHelperService"));
    context.bindService(intent, mConnection, Context.BIND_AUTO_CREATE);
    assertThat(mLatch.await(5, TimeUnit.SECONDS)).isTrue();
    // Register callback
    mHelper.registerCallback(mCallback);
    // Non-flakily await configuration fetch completion over IPC before launching target test
    // sessions
    Log.d(
        TAG,
        "Awaiting configuration rules fetch over IPC via"
            + " CtsConfigurationProviderService.sRulesFetchedLatch...");
    boolean fetched =
        CtsConfigurationProviderService.sRulesFetchedLatch.await(15, TimeUnit.SECONDS);
    Log.d(TAG, "Configuration rules successfully fetched over IPC: " + fetched);
    assertThat(fetched).isTrue();
  }

  @After
  public void tearDown() throws Exception {
    Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    if (mHelper != null) {
      mHelper.unregisterCallback(mCallback);
      context.unbindService(mConnection);
    }
    context.getApplicationContext().setContentCaptureOptions(null);
    android.service.personalcontext.PersonalContextManager personalContextManager =
        context.getSystemService(android.service.personalcontext.PersonalContextManager.class);
    if (personalContextManager != null) {
      SystemUtil.runWithShellPermissionIdentity(
          () -> personalContextManager.setPersonalContextModeEnabled(context.getPackageName(), false),
          "android.permission.CHANGE_PERSONAL_CONTEXT_MODE");
    }
    android.app.role.RoleManager roleManager =
        context.getSystemService(android.app.role.RoleManager.class);
    CountDownLatch roleLatch = new CountDownLatch(1);
    SystemUtil.runWithShellPermissionIdentity(
        () -> {
          if (mOriginalProcessingEnabled == null) {
            android.provider.DeviceConfig.deleteProperty(
                android.provider.DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                "enable_content_capture_processing");
          } else {
            android.provider.DeviceConfig.setProperty(
                android.provider.DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
                "enable_content_capture_processing",
                mOriginalProcessingEnabled,
                /* makeDefault= */ false);
          }
          android.provider.DeviceConfig.deleteProperty(
              android.provider.DeviceConfig.NAMESPACE_CONTENT_CAPTURE,
              "content_capture_processing_providers_override");
        },
        "android.permission.READ_DEVICE_CONFIG",
        "android.permission.WRITE_DEVICE_CONFIG",
        "android.permission.WRITE_ALLOWLISTED_DEVICE_CONFIG",
        "android.permission.WRITE_SECURE_SETTINGS");
  }

  @Test
  @ApiTest(apis = {
      "android.service.contentcapture.ContentCaptureProcessingConfigurationProviderService#onGetAllowlist",
      "android.service.contentcapture.ContentCaptureProcessingConfigurationProviderService#onGetRules"
  })
  public void testEphemeralMemoryHintsGenerated() throws Exception {
    try (ActivityScenario<EphemeralMemoryActivity> scenario =
        ActivityScenario.launch(EphemeralMemoryActivity.class)) {
      scenario.onActivity(
          activity -> {
            // Trigger user input change
            EditText searchInput = activity.findViewById(R.id.search_input);
            searchInput.requestFocus();
            searchInput.setText("Updated Search Query");
            android.view.contentcapture.ContentCaptureSession session =
                searchInput.getContentCaptureSession();
            if (session != null) {
              session.notifyViewTextChanged(searchInput.getAutofillId(), "Updated Search Query");
              session.flush();
            }
          });
      // Allow the main UI thread to asynchronously breathe and dispatch text changed events
      Thread.sleep(500);
      // Move activity to PAUSED/STOPPED to trigger RecentViewHint
      scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
      boolean received = mCallbackLatch.await(15, TimeUnit.SECONDS);
      assertThat(received).isTrue();
      boolean foundUserInput = false;
      boolean foundRecentView = false;
      for (ContextHint hint : mReceivedHints) {
        if (hint instanceof UserInputHint) {
          UserInputHint userInputHint = (UserInputHint) hint;
          UserInputText text = userInputHint.getUserInputText();
          if (text != null && "Updated Search Query".equals(text.getText())) {
            foundUserInput = true;
          }
        } else if (hint instanceof RecentViewHint) {
          RecentViewHint recentViewHint = (RecentViewHint) hint;
          List<CapturedText> capturedTexts = recentViewHint.getCapturedTexts();
          if (capturedTexts != null && !capturedTexts.isEmpty()) {
            for (CapturedText ct : capturedTexts) {
              if (ct.getViewNodeText() != null
                  && ct.getViewNodeText().contains("Updated Search Query")) {
                foundRecentView = true;
                break;
              }
            }
          }
        }
      }
      assertThat(foundUserInput).isTrue();
      assertThat(foundRecentView).isTrue();
    }
  }

  @Test
  public void testContentCaptureDisabledWhenPersonalContextOff() throws Exception {
    Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    android.service.personalcontext.PersonalContextManager personalContextManager =
        context.getSystemService(android.service.personalcontext.PersonalContextManager.class);
    assertThat(personalContextManager).isNotNull();
    SystemUtil.runWithShellPermissionIdentity(
        () -> personalContextManager.setPersonalContextModeEnabled(context.getPackageName(), false),
        "android.permission.CHANGE_PERSONAL_CONTEXT_MODE");

    try (ActivityScenario<EphemeralMemoryActivity> scenario =
        ActivityScenario.launch(EphemeralMemoryActivity.class)) {
      scenario.onActivity(
          activity -> {
            EditText searchInput = activity.findViewById(R.id.search_input);
            searchInput.requestFocus();
            searchInput.setText("Search Query With PC Off");
            android.view.contentcapture.ContentCaptureManager contentCaptureManager =
                activity.getSystemService(android.view.contentcapture.ContentCaptureManager.class);
            assertThat(contentCaptureManager == null
                || !contentCaptureManager.isContentCaptureEnabled()).isTrue();
            android.view.contentcapture.ContentCaptureSession session =
                searchInput.getContentCaptureSession();
            if (session != null) {
              session.notifyViewTextChanged(searchInput.getAutofillId(), "Search Query With PC Off");
              session.flush();
            }
          });
      Thread.sleep(500);
      scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
      mCallbackLatch.await(5, TimeUnit.SECONDS);
      for (ContextHint hint : mReceivedHints) {
        if (hint instanceof UserInputHint) {
          UserInputHint userInputHint = (UserInputHint) hint;
          UserInputText text = userInputHint.getUserInputText();
          if (text != null
              && text.getText() != null
              && text.getText().contains("Search Query With PC Off")) {
            org.junit.Assert.fail(
                "Should not generate user input hints when PersonalContext is disabled");
          }
        } else if (hint instanceof RecentViewHint) {
          RecentViewHint recentViewHint = (RecentViewHint) hint;
          List<CapturedText> capturedTexts = recentViewHint.getCapturedTexts();
          if (capturedTexts != null) {
            for (CapturedText ct : capturedTexts) {
              if (ct.getViewNodeText() != null
                  && ct.getViewNodeText().contains("Search Query With PC Off")) {
                org.junit.Assert.fail(
                    "Should not generate recent view hints when PersonalContext is disabled");
              }
            }
          }
        }
      }
    }
  }

  @Test
  @ApiTest(apis = {
      "android.service.contentcapture.ContentCaptureAllowlistEntry#ContentCaptureAllowlistEntry",
      "android.service.contentcapture.ContentCaptureAllowlistEntry#getPackageName",
      "android.service.contentcapture.ContentCaptureAllowlistEntry#getComponentName",
      "android.service.contentcapture.ContentCaptureAllowlistEntry#isWholePackage",
      "android.service.contentcapture.ContentCaptureAllowlistEntry#describeContents",
      "android.service.contentcapture.ContentCaptureAllowlistEntry#writeToParcel",
      "android.service.contentcapture.ContentCaptureAllowlistEntry#CREATOR",
      "android.service.contentcapture.MemoryRecentViewRule#MemoryRecentViewRule",
      "android.service.contentcapture.MemoryRecentViewRule#getPackageName",
      "android.service.contentcapture.MemoryRecentViewRule#describeContents",
      "android.service.contentcapture.MemoryRecentViewRule#writeToParcel",
      "android.service.contentcapture.MemoryRecentViewRule#CREATOR",
      "android.service.contentcapture.MemoryUserInputRule#MemoryUserInputRule",
      "android.service.contentcapture.MemoryUserInputRule#getPackageName",
      "android.service.contentcapture.MemoryUserInputRule#getViewId",
      "android.service.contentcapture.MemoryUserInputRule#describeContents",
      "android.service.contentcapture.MemoryUserInputRule#writeToParcel",
      "android.service.contentcapture.MemoryUserInputRule#CREATOR",
      "android.service.contentcapture.ContentCaptureProcessingRule#describeContents",
      "android.service.contentcapture.ContentCaptureProcessingRule#writeToParcel",
      "android.service.contentcapture.ContentCaptureProcessingRule#CREATOR"
  })
  public void testApiCoverage() {
    // 1. Test ContentCaptureAllowlistEntry
    // Test whole package entry
    ContentCaptureAllowlistEntry pkgEntry = new ContentCaptureAllowlistEntry("com.example.app");
    assertThat(pkgEntry.getPackageName()).isEqualTo("com.example.app");
    assertThat(pkgEntry.getComponentName()).isNull();
    assertThat(pkgEntry.isWholePackage()).isTrue();
    assertThat(pkgEntry.describeContents()).isEqualTo(0);
    assertThat(pkgEntry).isEqualTo(new ContentCaptureAllowlistEntry("com.example.app"));
    assertThat(pkgEntry.hashCode()).isEqualTo(new ContentCaptureAllowlistEntry("com.example.app").hashCode());
    assertThat(pkgEntry.toString()).contains("com.example.app");

    // Test component name entry
    ComponentName cn = new ComponentName("com.example.app", "com.example.app.Activity");
    ContentCaptureAllowlistEntry compEntry = new ContentCaptureAllowlistEntry(cn);
    assertThat(compEntry.getPackageName()).isNull();
    assertThat(compEntry.getComponentName()).isEqualTo(cn);
    assertThat(compEntry.isWholePackage()).isFalse();
    assertThat(compEntry).isEqualTo(new ContentCaptureAllowlistEntry(cn));

    // Test parceling of ContentCaptureAllowlistEntry
    ContentCaptureAllowlistEntry pkgEntryParsed = parcelRoundTrip(pkgEntry, ContentCaptureAllowlistEntry.CREATOR);
    assertThat(pkgEntryParsed).isEqualTo(pkgEntry);
    ContentCaptureAllowlistEntry compEntryParsed = parcelRoundTrip(compEntry, ContentCaptureAllowlistEntry.CREATOR);
    assertThat(compEntryParsed).isEqualTo(compEntry);

    // 2. Test MemoryRecentViewRule
    MemoryRecentViewRule recentViewRule = new MemoryRecentViewRule("com.example.app");
    assertThat(recentViewRule.getPackageName()).isEqualTo("com.example.app");
    assertThat(recentViewRule.describeContents()).isEqualTo(0);
    assertThat(recentViewRule).isEqualTo(new MemoryRecentViewRule("com.example.app"));
    assertThat(recentViewRule.hashCode()).isEqualTo(new MemoryRecentViewRule("com.example.app").hashCode());
    assertThat(recentViewRule.toString()).contains("com.example.app");

    // Test parceling of MemoryRecentViewRule as specific class
    MemoryRecentViewRule recentViewParcel = parcelRoundTrip(recentViewRule, MemoryRecentViewRule.CREATOR);
    assertThat(recentViewParcel).isEqualTo(recentViewRule);

    // Test parceling of MemoryRecentViewRule via abstract ContentCaptureProcessingRule.CREATOR
    ContentCaptureProcessingRule abstractRecentViewRuleParsed =
        parcelRoundTrip(recentViewRule, ContentCaptureProcessingRule.CREATOR);
    assertThat(abstractRecentViewRuleParsed).isEqualTo(recentViewRule);

    // 3. Test MemoryUserInputRule
    MemoryUserInputRule userInputRule = new MemoryUserInputRule("com.example.app", "search_box");
    assertThat(userInputRule.getPackageName()).isEqualTo("com.example.app");
    assertThat(userInputRule.getViewId()).isEqualTo("search_box");
    assertThat(userInputRule.describeContents()).isEqualTo(0);
    assertThat(userInputRule).isEqualTo(new MemoryUserInputRule("com.example.app", "search_box"));
    assertThat(userInputRule.hashCode()).isEqualTo(new MemoryUserInputRule("com.example.app", "search_box").hashCode());
    assertThat(userInputRule.toString()).contains("search_box");

    // Test parceling of MemoryUserInputRule as specific class
    MemoryUserInputRule userInputParcel = parcelRoundTrip(userInputRule, MemoryUserInputRule.CREATOR);
    assertThat(userInputParcel).isEqualTo(userInputRule);

    // Test parceling of MemoryUserInputRule via abstract ContentCaptureProcessingRule.CREATOR
    ContentCaptureProcessingRule abstractUserInputRuleParsed =
        parcelRoundTrip(userInputRule, ContentCaptureProcessingRule.CREATOR);
    assertThat(abstractUserInputRuleParsed).isEqualTo(userInputRule);
  }

  private <T extends Parcelable> T parcelRoundTrip(T parcelable, Parcelable.Creator<T> creator) {
    Parcel parcel = Parcel.obtain();
    try {
      parcelable.writeToParcel(parcel, 0);
      parcel.setDataPosition(0);
      return creator.createFromParcel(parcel);
    } finally {
      parcel.recycle();
    }
  }
}
