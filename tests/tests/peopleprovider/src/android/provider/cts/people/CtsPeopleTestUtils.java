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

package android.provider.cts.people;

import android.content.ContentResolver;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.PeopleContract;
import android.util.Log;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Shared utility methods for PeopleProvider CTS tests. */
public final class CtsPeopleTestUtils {

    private CtsPeopleTestUtils() {}

    /**
     * Performs a query and waits for a notification on the returned extra notification URI if the
     * cursor is empty, then queries again.
     */
    public static Cursor queryAndWaitForNotification(
            ContentResolver resolver, Uri uri, String[] projection, Bundle args) {
        Uri[] notificationUriArr = new Uri[1];
        int initialCount = 0;
        // 1. Initial query
        Cursor initialResult = resolver.query(uri, projection, args, null);
        if (initialResult != null) {
            initialCount = initialResult.getCount();
            Bundle extras = initialResult.getExtras();
            if (extras != null) {
                notificationUriArr[0] =
                        extras.getParcelable(PeopleContract.EXTRA_NOTIFICATION_URI, Uri.class);
            }
            if (initialCount > 0) {
                // Cache hit! Return this cursor.
                return initialResult;
            }
            initialResult.close();
        }

        Uri notificationUri = notificationUriArr[0];
        if (notificationUri == null) {
            return resolver.query(uri, projection, args, null);
        }

        CountDownLatch latch = new CountDownLatch(1);
        HandlerThread handlerThread = new HandlerThread("CtsPeopleTestUtilsObserver");
        handlerThread.start();
        Handler handler = new Handler(handlerThread.getLooper());
        ContentObserver observer =
                new ContentObserver(handler) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        latch.countDown();
                    }
                };

        resolver.registerContentObserver(notificationUri, false, observer);
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                Log.w("CtsPeopleTestUtils", "Timeout waiting for backfill notification");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Interrupted waiting for backfill notification", e);
        } finally {
            resolver.unregisterContentObserver(observer);
            handlerThread.quitSafely();
        }
        return resolver.query(uri, projection, args, null);
    }
}
