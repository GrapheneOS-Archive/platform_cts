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

package android.security.cts.cve_2026_49901;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNotNull;

import android.content.Context;
import android.content.Intent;
import androidx.test.runner.AndroidJUnit4;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  // Static fields are utilized because the test and the hijacked activity
  // are running inside the same helper app process during instrumentation.
  public static volatile boolean sActivityLaunched = false;
  public static volatile CountDownLatch sLatch = new CountDownLatch(1);

  private Context mContext;

  @Before
  public void setUp() {
    mContext = getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);
  }

  @Test
  public void testPoc() throws Exception {
    // Bring the Home screen (CarLauncher) to the foreground.
    // If CarLauncher is vulnerable, it evaluates the map intent without MATCH_SYSTEM_ONLY,
    // causing our untrusted high-priority map activity to intercept and launch.
    Intent intent = new Intent(Intent.ACTION_MAIN);
    intent.addCategory(Intent.CATEGORY_HOME);
    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    mContext.startActivity(intent);

    // Wait up to 5 seconds to verify if the untrusted PocActivity was started by CarLauncher.
    // If it was already started before this line, await() immediately returns.
    sLatch.await(5, TimeUnit.SECONDS);

    assertFalse(
        "Vulnerability CVE-2026-49901 reproduced: Untrusted app was improperly launched "
            + "and embedded as the map card by CarLauncher without MATCH_SYSTEM_ONLY enforced.",
        sActivityLaunched);
  }
}
