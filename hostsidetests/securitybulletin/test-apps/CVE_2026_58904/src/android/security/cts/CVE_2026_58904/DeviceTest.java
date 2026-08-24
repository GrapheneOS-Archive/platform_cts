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

package android.security.cts.CVE_2026_58904;

import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNotNull;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;
  private UiDevice mDevice;

  @Before
  public void setUp() {
    mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);
    mDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    assumeNotNull("UiDevice is null", mDevice);
  }

  @Test
  public void testPoc() throws Exception {
    NotificationManager nm = mContext.getSystemService(NotificationManager.class);
    assumeNotNull("NotificationManager is null", nm);

    String channelId = "cve_2026_58904_channel";
    nm.createNotificationChannel(
        new NotificationChannel(channelId, "CVE", NotificationManager.IMPORTANCE_HIGH));

    Person person = new Person.Builder().setName("Passenger").build();
    Notification.MessagingStyle style =
        new Notification.MessagingStyle(person)
            .addMessage("Secret Message", System.currentTimeMillis(), person);

    PendingIntent pendingIntent =
        PendingIntent.getBroadcast(
            mContext, 0, new Intent("ACTION_REPLY"), PendingIntent.FLAG_IMMUTABLE);

    Notification.Action replyAction =
        new Notification.Action.Builder(android.R.drawable.ic_menu_revert, "Reply", pendingIntent)
            .addRemoteInput(new RemoteInput.Builder("key").build())
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
            .build();

    Notification.Action playAction =
        new Notification.Action.Builder(android.R.drawable.ic_media_play, "Play", pendingIntent)
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .build();

    Notification notification =
        new Notification.Builder(mContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setStyle(style)
            .addAction(replyAction)
            .addAction(playAction)
            .build();

    // 1. Post a messaging notification as the passenger user
    nm.notify(1, notification);

    try {
      // 2. Expand the Car Notification shade
      mDevice.executeShellCommand("cmd statusbar expand-notifications");
      mDevice.waitForIdle(3000);

      // 3. Look for the "Play" voice action button inside CarNotificationActionsView
      UiObject2 playButton =
          mDevice.wait(Until.findObject(By.text("Play").clazz("android.widget.Button")), 5000);

      // 4. In a fixed system, CarNotification ActionsView will disable/hide the 'Play'
      // button for visible background users to prevent dispatching the intent to the
      // driver's VoiceInteractionManagerService.
      if (playButton != null) {
        fail(
            "Vulnerability present: Play button is visible for a passenger's messaging "
                + "notification. This enables a confused deputy attack where the "
                + "passenger's messages are routed to the driver's VoiceInteractionService.");
      }
    } finally {
      // Cleanup
      nm.cancel(1);
      mDevice.executeShellCommand("cmd statusbar collapse");
    }
  }
}
