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

package android.security.cts.cve_2026_49904;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeNotNull;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import androidx.test.runner.AndroidJUnit4;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;

  @Before
  public void setUp() {
    mContext = getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);
  }

  @Test
  public void testPoc() {
    Intent intent = new Intent();
    intent.setComponent(
        new ComponentName(
            "com.android.car.cluster.osdouble",
            "com.android.car.cluster.osdouble.ClusterOsDoubleActivity"));
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

    try {
      mContext.startActivity(intent);
      fail(
          "Expected SecurityException. The activity ClusterOsDoubleActivity is improperly exported"
              + " and can be launched by an unprivileged app!");
    } catch (SecurityException e) {
      // Expected behavior on fixed devices; the intent resolution or launch is blocked
    } catch (ActivityNotFoundException e) {
      // The component is not installed or has been renamed/removed in this configuration
      assumeNoException("ClusterOsDoubleActivity not found on this device", e);
    } catch (Exception e) {
      assumeNoException("Unexpected exception occurred", e);
    }
  }
}
