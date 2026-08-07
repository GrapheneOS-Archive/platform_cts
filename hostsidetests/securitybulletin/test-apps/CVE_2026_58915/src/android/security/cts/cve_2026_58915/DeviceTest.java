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

package android.security.cts.cve_2026_58915;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.car.Car;
import android.content.Context;
import android.content.Intent;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.Until;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;
  private Car mCar;

  @Before
  public void setUp() {
    mContext = getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);

    mCar = Car.createCar(mContext);
    assumeNotNull("Car service is not available on this device", mCar);
    assumeTrue("Car service is not connected", mCar.isConnected());
  }

  @After
  public void tearDown() {
    if (mCar != null && mCar.isConnected()) {
      mCar.disconnect();
    }
  }

  @Test
  public void testPoc() throws Exception {
    KeyguardManager km = mContext.getSystemService(KeyguardManager.class);
    assumeNotNull("KeyguardManager is null", km);
    assumeTrue("Device must be locked to reproduce the vulnerability", km.isDeviceLocked());

    String title = "CVE_2026_58915_HUN_TITLE";
    String channelId = "cve_2026_58915_channel";

    NotificationManager nm = mContext.getSystemService(NotificationManager.class);
    assumeNotNull("NotificationManager is null", nm);

    NotificationChannel channel =
        new NotificationChannel(channelId, "Test Channel", NotificationManager.IMPORTANCE_HIGH);
    nm.createNotificationChannel(channel);

    Intent intent = new Intent();
    PendingIntent pendingIntent =
        PendingIntent.getActivity(mContext, 0, intent, PendingIntent.FLAG_IMMUTABLE);

    Notification notification =
        new Notification.Builder(mContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText("This is a high priority notification")
            .setCategory(Notification.CATEGORY_CALL)
            .setFullScreenIntent(pendingIntent, true)
            .build();

    try {
      nm.notify(1, notification);

      UiDevice uiDevice = UiDevice.getInstance(getInstrumentation());

      // Wait 5 seconds bounded to see if the Heads-up Notification appears on the locked screen
      boolean hunShown = uiDevice.wait(Until.hasObject(By.text(title)), 5000);

      assertFalse(
          "Vulnerability CVE-2026-58915 reproduced! "
              + "Heads-up notification was displayed over the passenger's locked screen.",
          hunShown);
    } finally {
      nm.cancel(1);
      nm.deleteNotificationChannel(channelId);
    }
  }
}
