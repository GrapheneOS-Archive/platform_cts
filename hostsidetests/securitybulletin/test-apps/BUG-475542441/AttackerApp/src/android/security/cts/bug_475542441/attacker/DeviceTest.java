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

package android.security.cts.bug_475542441.attacker;

import static org.junit.Assert.fail;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {

    private static final String REDIRECTOR_PKG = "android.security.cts.bug_475542441.redirector";
    private static final String SECRET_ACTION = "android.security.cts.bug_475542441.SECRET_ACCESSED";

    @Test
    public void testBypass() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        CountDownLatch latch = new CountDownLatch(1);

        // Register receiver for the secret activity access
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                latch.countDown();
            }
        };
        context.registerReceiver(receiver, new IntentFilter(SECRET_ACTION), Context.RECEIVER_EXPORTED);

        try {
            // Create the intent targeting the redirector's IndexActivity
            Intent intent = new Intent();
            intent.setComponent(new ComponentName(REDIRECTOR_PKG, REDIRECTOR_PKG + ".IndexActivity"));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            // Create the nested intent targeting the protected SecretActivity
            Intent nested = new Intent();
            nested.setComponent(new ComponentName(REDIRECTOR_PKG, REDIRECTOR_PKG + ".SecretActivity"));

            // Tweaked intent: selector set to nested, and mPackage set manually
            Intent tweaked = new Intent();
            tweaked.setSelector(nested);

            // Use reflection to set mPackage
            Field f = Intent.class.getDeclaredField("mPackage");
            f.setAccessible(true);
            f.set(tweaked, REDIRECTOR_PKG);

            // Put the tweaked intent as extra
            intent.putExtra("intent", tweaked);

            // Launch the redirector
            context.startActivity(intent);

            // Wait for the broadcast. If we receive it, the bypass worked.
            if (latch.await(5, TimeUnit.SECONDS)) {
                fail("Intent Redirect Hardening was bypassed! SecretActivity was accessed.");
            }
        } finally {
            context.unregisterReceiver(receiver);
        }
    }
}
