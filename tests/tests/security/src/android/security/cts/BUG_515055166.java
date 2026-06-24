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

package android.security.cts;

import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.platform.test.annotations.AsbSecurityTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import com.android.sts.common.util.StsExtraBusinessLogicTestCase;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class BUG_515055166 extends StsExtraBusinessLogicTestCase {

  // Constants from CarTelemetryManager to avoid class loading dependency on non-automotive
  private static final int STATUS_ADD_METRICS_CONFIG_SUCCEEDED = 0;
  private static final int STATUS_ADD_METRICS_CONFIG_PARSE_FAILED = 3;

  private Context mContext;

  @Before
  public void setUp() throws Exception {
    mContext = InstrumentationRegistry.getInstrumentation().getContext();
    // Skip test if not running on an Android Automotive device
    assumeTrue(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));
  }

  private void runTestViaReflection(String[] permissions, int expectedStatus) throws Exception {
    Class<?> helperClass = Class.forName("android.security.cts.CarTelemetryTestHelper");
    helperClass
        .getMethod("runTest", Context.class, String[].class, int.class)
        .invoke(null, mContext, permissions, expectedStatus);
  }

  @Test
  @AsbSecurityTest(cveBugId = 515055166)
  public void testMemoryPublisherPackageNamesRequiresInteractAcrossUsers() throws Exception {
    // Delegate to helper to avoid ClassNotFoundException on non-automotive devices
    runTestViaReflection(
        new String[] {"android.car.permission.USE_CAR_TELEMETRY_SERVICE"},
        STATUS_ADD_METRICS_CONFIG_PARSE_FAILED);
  }

  @Test
  @AsbSecurityTest(cveBugId = 515055166)
  public void testMemoryPublisherPackageNamesWithInteractAcrossUsersSucceeds() throws Exception {
    // Delegate to helper to avoid ClassNotFoundException on non-automotive devices
    runTestViaReflection(
        new String[] {
          "android.car.permission.USE_CAR_TELEMETRY_SERVICE",
          "android.permission.INTERACT_ACROSS_USERS_FULL"
        },
        STATUS_ADD_METRICS_CONFIG_SUCCEEDED);
  }
}
