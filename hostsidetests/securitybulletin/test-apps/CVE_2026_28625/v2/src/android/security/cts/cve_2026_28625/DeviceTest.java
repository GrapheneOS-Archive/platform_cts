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

package android.security.cts.cve_2026_28625;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.app.admin.DeviceAdminInfo;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import androidx.test.runner.AndroidJUnit4;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;
  private DevicePolicyManager mDpm;
  private ComponentName mAdminComponent;

  @Before
  public void setUp() {
    mContext = getInstrumentation().getTargetContext();
    assumeNotNull(mContext);
    mDpm = mContext.getSystemService(DevicePolicyManager.class);
    assumeNotNull(mDpm);
    mAdminComponent = new ComponentName(mContext, PocDeviceAdminReceiver.class);
  }

  @Test
  public void testPoc() throws Exception {
    // Ensure the admin is already active (granted by host test)
    assumeTrue("Admin should be active before testing", mDpm.isAdminActive(mAdminComponent));

    // Launch the Add Device Admin activity to request the new policies added in V2
    Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
    intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, mAdminComponent);
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    mContext.startActivity(intent);

    // Wait for the UI to appear and process (the vulnerability automatically accepts it)
    SystemClock.sleep(5000);

    // Check if the wipe-data policy was automatically granted
    boolean hasWipeData =
        mDpm.hasGrantedPolicy(mAdminComponent, DeviceAdminInfo.USES_POLICY_WIPE_DATA);

    // Return to home screen to close the Add Device Admin activity
    Intent homeIntent = new Intent(Intent.ACTION_MAIN);
    homeIntent.addCategory(Intent.CATEGORY_HOME);
    homeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    mContext.startActivity(homeIntent);

    // In a fixed build, the user hasn't clicked "Activate" so the policy shouldn't be granted.
    assertFalse(
        "Vulnerability triggered: wipe-data policy was silently granted without user interaction!",
        hasWipeData);
  }
}
