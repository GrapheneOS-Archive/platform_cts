/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.security.cts.cve_2026_58905;

import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNotNull;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;
  private CountDownLatch mLatch;
  private BroadcastReceiver mReceiver;
  private static final String ACTION_LAUNCHED =
      "android.security.cts.cve_2026_58905.ACTION_LAUNCHED";
  private static final String SYSTEM_UI_PKG = "com.android.systemui";
  private static final String ROUTER_ACTIVITY =
      "com.android.systemui.car.wm.activity.LaunchOnPrivateDisplayRouterActivity";
  private static final String PERMISSION = "android.car.permission.ACCESS_PRIVATE_DISPLAY_ID";

  @Before
  public void setUp() throws Exception {
    mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
    mLatch = new CountDownLatch(1);
    mReceiver =
        new BroadcastReceiver() {
          @Override
          public void onReceive(Context context, Intent intent) {
            if (ACTION_LAUNCHED.equals(intent.getAction())) {
              mLatch.countDown();
            }
          }
        };
    IntentFilter filter = new IntentFilter(ACTION_LAUNCHED);
    mContext.registerReceiver(mReceiver, filter, Context.RECEIVER_EXPORTED);
    InstrumentationRegistry.getInstrumentation()
        .getUiAutomation()
        .adoptShellPermissionIdentity(PERMISSION);
  }

  @After
  public void tearDown() {
    try {
      mContext.unregisterReceiver(mReceiver);
    } catch (Exception e) {
      // Ignore
    }
    InstrumentationRegistry.getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
  }

  @Test
  public void testPoc() throws Exception {
    Intent routerIntent = new Intent();
    routerIntent.setComponent(new ComponentName(SYSTEM_UI_PKG, ROUTER_ACTIVITY));

    // Skip test gracefully if the vulnerable activity doesn't exist on this device profile
    assumeNotNull(
        "Router activity not found, skipping test.",
        routerIntent.resolveActivityInfo(mContext.getPackageManager(), 0));

    Intent targetIntent = new Intent(mContext, TargetActivity.class);
    targetIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

    // Put the nested intent in standard extra locations used by routers
    routerIntent.putExtra(Intent.EXTRA_INTENT, targetIntent);
    routerIntent.putExtra("intent", targetIntent);
    routerIntent.putExtra("EXTRA_INTENT", targetIntent);
    routerIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

    // Supply an ActivityOptions bundle as mentioned in the bug report for laundering
    Bundle options = android.app.ActivityOptions.makeBasic().toBundle();
    routerIntent.putExtra("options", options);
    routerIntent.putExtra("activity_options", options);
    routerIntent.putExtra("ACTIVITY_OPTIONS", options);
    routerIntent.putExtra("bundle", options);

    try {
      mContext.startActivity(routerIntent);
    } catch (Exception e) {
      // Activity failed to start due to strict security enforcement
      return;
    }

    boolean launched = mLatch.await(5, TimeUnit.SECONDS);
    assertFalse(
        "Vulnerable to Intent Redirection via LaunchOnPrivateDisplayRouterActivity", launched);
  }
}
