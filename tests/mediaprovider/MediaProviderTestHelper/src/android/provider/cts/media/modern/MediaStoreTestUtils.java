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

package src.android.provider.cts.media.modern;

import static android.scopedstorage.cts.lib.TestUtils.forceStopApp;

import static androidx.test.InstrumentationRegistry.getContext;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;

import com.android.cts.install.lib.TestApp;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class MediaStoreTestUtils {
    public static final String QUERY_TYPE = "tests.mediaprovider.modern.queryType";
    public static final String MEDIASTORE_MARK_MEDIA_AS_FAV_API_CALL =
            "tests.mediaprovider.modern.mark.media.as.fav.api.call";
    public static final String IS_CALL_SUCCESSFUL = "tests.mediaprovider.modern.is.call.successful";
    public static final String FAV_API_EXCEPTION =
            "tests.mediaprovider.modern.is.call.fav.api.exception";
    public static final String MEDIASTORE_MARK_FILE_AS_TRASHED_EXCEPTION =
            "tests.mediaprovider.modern.trash.dir.exception";

    public static final String MEDIASTORE_MARK_FILE_AS_RESTORE_EXCEPTION =
            "tests.mediaprovider.modern.restore.file.exception";

    static final String FAV_API_URIS = "tests.mediaprovider.modern.is.call.fav.api.uris";
    static final String FAV_API_VALUE = "tests.mediaprovider.modern.is.call.fav.api.value";
    static final String MEDIA_PROVIDER_INTENT_EXCEPTION =
            "tests.mediaprovider.modern.media.provider.intent.exception";

    static final String MEDIASTORE_GET_DB_ROW_COUNT_CALL =
            "tests.mediaprovider.modern.get.db.row.count.call";

    static final String MEDIASTORE_GET_DB_ROW_COUNT_VALUE =
            "tests.mediaprovider.modern.get.db.row.count.value";

    static final String MEDIASTORE_GET_DB_ROW_COUNT_DIR_NAME =
            "tests.mediaprovider.modern.db.row.count.dir.name";

    static final String MEDIASTORE_GET_DB_ROW_COUNT_ARG_TRASHED =
            "tests.mediaprovider.modern.db.row.count.arg.trashed";

    static final String MEDIASTORE_MARK_FILE_AS_TRASHED_CALL =
            "tests.mediaprovider.modern.mark.file.trash.call";

    static final String MEDIASTORE_MARK_FILE_AS_TRASHED_VALUE =
            "tests.mediaprovider.modern.mark.file.trash.value";

    static final String MEDIASTORE_MARK_FILE_AS_TRASHED_DIR_PATH =
            "tests.mediaprovider.modern.trash.dir.file.path";

    static final String MEDIASTORE_MARK_FILE_AS_RESTORED_CALL =
            "tests.mediaprovider.modern.mark.file.restore.call";

    static final String MEDIASTORE_MARK_FILE_AS_RESTORED_VALUE =
            "tests.mediaprovider.modern.mark.file.restore.value";
    static final String MEDIASTORE_MARK_FILE_AS_RESTORED_DIR_PATH =
            "tests.mediaprovider.modern.file.restored.dir.path";

    public static final String MEDIASTORE_QUERY_DELETED_FILES_CALL =
            "tests.mediaprovider.modern.query.deleted.files.call";
    public static final String MEDIASTORE_QUERY_DELETED_FILES_VALUE =
            "tests.mediaprovider.modern.query.deleted.files.value";

    public static final String MEDIASTORE_QUERY_MEDIA_CALL =
            "tests.mediaprovider.modern.query.media.call";

    private static final long POLLING_TIMEOUT_MILLIS = TimeUnit.SECONDS.toMillis(20);

    /** Queries MediaStore with a specified projection using the given {@code testApp}. */
    public static Bundle queryMedia(TestApp testApp, Uri uri, String[] projection)
            throws Exception {
        final Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_INDEX, projection);
        return launchTestApp(testApp, MEDIASTORE_QUERY_MEDIA_CALL, intent);
    }

    /** Queries for deleted files using the given {@code testApp}. */
    public static long[] queryDeletedFiles(TestApp testApp) throws Exception {
        final Intent intent = new Intent(Intent.ACTION_MAIN);
        Bundle bundle = launchTestApp(testApp, MEDIASTORE_QUERY_DELETED_FILES_CALL, intent);
        return bundle.getLongArray(MEDIASTORE_QUERY_DELETED_FILES_VALUE);
    }

    /** Makes the given {@code testApp} call {@link MediaStore#markAsFavorite API}. */
    public static Bundle markIsFavoriteStatus(TestApp testApp, List<Uri> uris, boolean value)
            throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final Bundle[] bundle = new Bundle[1];
        final Exception[] exception = new Exception[1];
        exception[0] = null;

        BroadcastReceiver broadcastReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent.hasExtra(MEDIA_PROVIDER_INTENT_EXCEPTION)) {
                    exception[0] = (Exception) (intent.getSerializableExtra(
                            MEDIA_PROVIDER_INTENT_EXCEPTION));
                } else {
                    bundle[0] = intent.getExtras();
                }
                latch.countDown();
            }
        };

        final String packageName = testApp.getPackageName();
        forceStopApp(packageName);

        final Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.putParcelableArrayListExtra(FAV_API_URIS, new ArrayList<>(uris));
        intent.putExtra(FAV_API_VALUE, value);

        launchTestApp(testApp, MEDIASTORE_MARK_MEDIA_AS_FAV_API_CALL, broadcastReceiver, latch,
                intent);

        if (exception[0] != null) {
            throw exception[0];
        }

        return bundle[0];
    }

    /**
     * Retrieves the count of files in a specific directory from the MediaStore db.
     *
     * @param testApp The TestApp instance used to launch the test.
     * @param dirName The name of the directory to query.
     * @param argMatchTrashed The MediaStore.MATCH_* constant to include or exclude trashed items.
     * @return The number of files found in the specified directory.
     * @throws Exception If an error occurs during the test app launch or data retrieval.
     */
    public static int getFilesCountInDir(TestApp testApp, String dirName, int argMatchTrashed)
            throws Exception {
        final Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.putExtra(MEDIASTORE_GET_DB_ROW_COUNT_DIR_NAME, dirName);
        intent.putExtra(MEDIASTORE_GET_DB_ROW_COUNT_ARG_TRASHED, argMatchTrashed);

        Bundle bundle = launchTestApp(testApp, MEDIASTORE_GET_DB_ROW_COUNT_CALL, intent);
        return bundle.getInt(MEDIASTORE_GET_DB_ROW_COUNT_VALUE);
    }

    /**
     * Marks a specified file or directory in the MediaStore as trashed and return the trashed
     * path.
     *
     * @param testApp The TestApp instance used to launch the test.
     * @param filePath The absolute path of the file or directory to trash.
     * @return The path of the item that was marked as trashed.
     * @throws Exception If an error occurs during the test app launch or the operation.
     */
    public static String trashFileAndGetTrashedPath(TestApp testApp, String filePath)
            throws Exception {
        Bundle bundle = callTrashFile(testApp, filePath);
        return bundle.getString(MEDIASTORE_MARK_FILE_AS_TRASHED_VALUE);
    }

    /**
     * Marks a specified file or directory in the MediaStore as trashed.
     *
     * @param testApp The TestApp instance used to launch the test.
     * @param filePath The absolute path of the file or directory to trash.
     * @return The path of the item that was marked as trashed.
     * @throws Exception If an error occurs during the test app launch or the operation.
     */
    public static Bundle callTrashFile(TestApp testApp, String filePath) throws Exception {
        final Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.putExtra(MEDIASTORE_MARK_FILE_AS_TRASHED_DIR_PATH, filePath);

        return launchTestApp(testApp, MEDIASTORE_MARK_FILE_AS_TRASHED_CALL, intent);
    }

    /**
     * Restores a specified file or directory in the MediaStore from trash.
     *
     * @param testApp The TestApp instance used to launch the test.
     * @param filePath The absolute path of the file or directory to restore.
     * @return The path of the item that was marked as restored.
     * @throws Exception If an error occurs during the test app launch or the operation.
     */
    public static String callMarkFileAsRestored(TestApp testApp, String filePath) throws Exception {
        final Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.putExtra(MEDIASTORE_MARK_FILE_AS_RESTORED_DIR_PATH, filePath);

        Bundle bundle = launchTestApp(testApp, MEDIASTORE_MARK_FILE_AS_RESTORED_CALL, intent);
        return bundle.getString(MEDIASTORE_MARK_FILE_AS_RESTORED_VALUE);
    }

    private static Bundle launchTestApp(TestApp testApp, String actionName, Intent intent)
            throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final Bundle[] bundle = new Bundle[1];
        final Exception[] exception = new Exception[1];
        exception[0] = null;

        BroadcastReceiver broadcastReceiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (intent.hasExtra(MEDIA_PROVIDER_INTENT_EXCEPTION)) {
                            exception[0] =
                                    (Exception)
                                            (intent.getSerializableExtra(
                                                    MEDIA_PROVIDER_INTENT_EXCEPTION));
                        } else {
                            bundle[0] = intent.getExtras();
                        }
                        latch.countDown();
                    }
                };

        final String packageName = testApp.getPackageName();
        forceStopApp(packageName);

        launchTestApp(testApp, actionName, broadcastReceiver, latch, intent);

        if (exception[0] != null) {
            throw exception[0];
        }

        return bundle[0];
    }

    private static void launchTestApp(com.android.cts.install.lib.TestApp testApp,
                                      String actionName, BroadcastReceiver broadcastReceiver,
                                      CountDownLatch latch, Intent intent)
            throws InterruptedException, TimeoutException {

        // Register broadcast receiver
        final IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(actionName);
        intentFilter.addCategory(Intent.CATEGORY_DEFAULT);
        getContext().registerReceiver(broadcastReceiver, intentFilter,
                Context.RECEIVER_EXPORTED_UNAUDITED);

        // Launch the test app.
        intent.setPackage(testApp.getPackageName());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(QUERY_TYPE, actionName);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        getContext().startActivity(intent);
        if (!latch.await(POLLING_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
            final String errorMessage = "Timed out while waiting to receive " + actionName
                    + " intent from " + testApp.getPackageName();
            throw new TimeoutException(errorMessage);
        }
        getContext().unregisterReceiver(broadcastReceiver);
    }
}
