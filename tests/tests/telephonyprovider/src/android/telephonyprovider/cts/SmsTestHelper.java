/*
 * Copyright (C) 2019 The Android Open Source Project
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

package android.telephonyprovider.cts;

import static android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
import static android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
import static android.content.pm.PackageManager.DONT_KILL_APP;
import static android.provider.Telephony.TextBasedSmsColumns.CONTAINS_OTP;
import static android.provider.Telephony.TextBasedSmsColumns.OTP_TYPE_CONTAINS_OTP;

import static androidx.test.InstrumentationRegistry.getInstrumentation;

import static com.google.common.truth.Truth.assertThat;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.Telephony;
import android.telephonyprovider.TelephonyProviderActivity;
import android.telephonyprovider.TelephonyProviderService;
import android.telephonyprovider.TelephonyProviderSmsDeliverReceiver;
import android.telephonyprovider.TelephonyProviderWapPushDeliverReceiver;
import android.util.Log;

import com.android.compatibility.common.util.SystemUtil;

import java.util.List;

class SmsTestHelper {

    private ContentResolver mContentResolver;
    private ContentValues mContentValues;
    public static final String SMS_ADDRESS_BODY_1 = "sms CTS text 1",
            SMS_ADDRESS_BODY_2 = "sms CTS text 2";
    private static final String TAG = SmsTestHelper.class.getSimpleName();

    SmsTestHelper() {
        mContentResolver = getInstrumentation().getTargetContext().getContentResolver();
        mContentValues = new ContentValues();
    }

    public Uri insertTestSms(String testAddress, String testSmsBody) {
        mContentValues.put(Telephony.Sms.ADDRESS, testAddress);
        mContentValues.put(Telephony.Sms.BODY, testSmsBody);
        return mContentResolver.insert(Telephony.Sms.CONTENT_URI, mContentValues);
    }

    public Uri insertTestSms(String testAddress, String testSmsBody, long createdTimeMillis,
            boolean isRestricted) {
        ContentValues values = new ContentValues();
        values.put(Telephony.Sms.ADDRESS, testAddress);
        values.put(Telephony.Sms.BODY, testSmsBody);
        values.put(Telephony.Sms.DATE, createdTimeMillis);
        values.put(Telephony.ReadRestriction.RESTRICTED, isRestricted);
        return mContentResolver.insert(Telephony.Sms.CONTENT_URI, values);
    }

    public Uri insertTestMms(long threadId, String testMmsSubject, long createdTimeMillis,
            boolean isRestricted) {
        ContentValues values = new ContentValues();
        values.put(Telephony.Mms.TEXT_ONLY, 1);
        values.put(Telephony.Mms.SUBJECT, testMmsSubject);
        values.put(Telephony.ReadRestriction.RESTRICTED, isRestricted);
        values.put(Telephony.Mms.DATE, createdTimeMillis);
        values.put(Telephony.Mms.THREAD_ID, threadId);
        values.put(Telephony.Mms.MESSAGE_TYPE, PduHeaders.MESSAGE_TYPE_SEND_REQ);
        values.put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX);
        return mContentResolver.insert(Telephony.Mms.CONTENT_URI, values);
    }

    public Uri insertTestOtpSmsAndWaitForOtpDetection(String testAddress, String testSmsBody,
            long createdTimeMillis) {
        return insertTestOtpSmsAndWaitForOtpDetection(
                testAddress, testSmsBody, createdTimeMillis, OTP_TYPE_CONTAINS_OTP, -1);
    }

    public Uri insertTestOtpSmsAndWaitForOtpDetection(
            String testAddress,
            String testSmsBody,
            long createdTimeMillis,
            int expectedOtpResult,
            int threadId) {
        mContentValues.put(Telephony.Sms.ADDRESS, testAddress);
        mContentValues.put(Telephony.Sms.BODY, testSmsBody);
        mContentValues.put(Telephony.Sms.DATE, createdTimeMillis);
        if (threadId != -1) {
            mContentValues.put(Telephony.Sms.THREAD_ID, threadId);
        }
        Uri uri = mContentResolver.insert(Telephony.Sms.CONTENT_URI, mContentValues);
        waitForOtpDetection(uri, expectedOtpResult);
        return uri;
    }

    private void waitForOtpDetection(Uri uri, int expectedOtpResult) {
        SystemUtil.eventually(
                () -> {
                    Cursor cursor = mContentResolver.query(uri, null, null, null);
                    assertThat(cursor.getCount()).isEqualTo(1);
                    cursor.moveToNext();
                    int actualSmsOtpColumn = cursor.getInt(cursor.getColumnIndex(CONTAINS_OTP));
                    assertThat(actualSmsOtpColumn).isEqualTo(expectedOtpResult);
                });
    }

    public ContentValues createSmsValues(String messageBody) {
        ContentValues smsRow = new ContentValues();
        smsRow.put(Telephony.Sms.BODY, messageBody);
        return smsRow;
    }

    public Uri insertTestSmsWithThread(String testAddress, String testSmsBody, int threadId,
            boolean isRestricted) {
        mContentValues.put(Telephony.Sms.ADDRESS, testAddress);
        mContentValues.put(Telephony.Sms.BODY, testSmsBody);
        mContentValues.put(Telephony.Sms.THREAD_ID, threadId);
        mContentValues.put(Telephony.ReadRestriction.RESTRICTED, isRestricted);

        return mContentResolver.insert(Telephony.Sms.CONTENT_URI, mContentValues);
    }

    public Uri insertTestSmsWithThread(String testAddress, String testSmsBody, int threadId) {
        mContentValues.put(Telephony.Sms.ADDRESS, testAddress);
        mContentValues.put(Telephony.Sms.BODY, testSmsBody);
        mContentValues.put(Telephony.Sms.THREAD_ID, threadId);

        return mContentResolver.insert(Telephony.Sms.CONTENT_URI, mContentValues);
    }

    public Uri insertTestSmsWithTransactionId(
            String testAddress, String testSmsBody, String transactionId) {
        mContentValues.put(Telephony.Sms.ADDRESS, testAddress);
        mContentValues.put(Telephony.Sms.BODY, testSmsBody);
        mContentValues.put(Telephony.Sms.TRANSACTION_ID, transactionId);

        return mContentResolver.insert(Telephony.Sms.CONTENT_URI, mContentValues);
    }

    /**
     * Asserts the verify message details
     */
    public void assertSmsColumnEquals(String columnName, Uri uri, String expectedValue) {
        Cursor cursor = mContentResolver.query(uri, null, null, null);

        assertThat(cursor.getCount()).isEqualTo(1);
        assertThat(cursor.moveToNext()).isEqualTo(true);

        assertThat(cursor.getString(cursor.getColumnIndex(columnName))).isEqualTo(expectedValue);
    }

    public void assertBulkSmsContentEqual(int count, ContentValues[] smsContentValues) {
        Cursor cursor = mContentResolver.query(Telephony.Sms.CONTENT_URI, null, null, null);

        assertThat(count).isEqualTo(smsContentValues.length);
        assertThat(cursor.getCount()).isEqualTo(smsContentValues.length);

        assertThat(cursor.moveToNext()).isEqualTo(true);
        assertThat(cursor.getString(cursor.getColumnIndex(Telephony.Sms.BODY)))
                .isEqualTo(SMS_ADDRESS_BODY_2);

        assertThat(cursor.moveToNext()).isEqualTo(true);
        assertThat(cursor.getString(cursor.getColumnIndex(Telephony.Sms.BODY)))
                .isEqualTo(SMS_ADDRESS_BODY_1);

    }
    public void assertUpdateSmsStatus(int status, Uri uri) {
        ContentValues mContentValues = new ContentValues();
        mContentValues.put(Telephony.Sms.STATUS, status);

        int cursorUpdate = mContentResolver.update(uri, mContentValues, null, null);
        assertThat(cursorUpdate).isEqualTo(1);

        Cursor cursorStatus = mContentResolver.query(uri, null, null, null);
        assertThat(cursorStatus.getCount()).isEqualTo(1);
        cursorStatus.moveToNext();

        int statusResult = cursorStatus.getInt(cursorStatus.getColumnIndex(Telephony.Sms.STATUS));
        assertThat(statusResult).isAnyOf(0, 32, 64);
        assertThat(statusResult).isEqualTo(status);
    }

    public void assertUpdateSmsType(int type, Uri uri) {
        mContentValues.put(Telephony.Sms.TYPE, type);

        int cursorUpdate = mContentResolver.update(uri, mContentValues, null, null);
        assertThat(cursorUpdate).isEqualTo(1);

        Cursor cursorStatus = mContentResolver.query(uri, null, null, null);
        assertThat(cursorStatus.getCount()).isEqualTo(1);
        cursorStatus.moveToNext();

        int typeResult = cursorStatus.getInt(cursorStatus.getColumnIndex(Telephony.Sms.TYPE));
        assertThat(typeResult).isAnyOf(1, 2);
        assertThat(typeResult).isEqualTo(type);
    }

    public static void changeSmsAppComponentsState(Context context, boolean enabled) {
        Log.d(TAG, "changeSmsAppComponentsState: enabled=" + enabled);
        PackageManager packageManager = context.getPackageManager();
        int state = enabled ? COMPONENT_ENABLED_STATE_ENABLED : COMPONENT_ENABLED_STATE_DISABLED;
        List<Class<?>> components =
                List.of(
                        TelephonyProviderSmsDeliverReceiver.class,
                        TelephonyProviderWapPushDeliverReceiver.class,
                        TelephonyProviderService.class,
                        TelephonyProviderActivity.class);
        for (Class<?> component : components) {
            Log.d(TAG, "changeSmsAppComponentsState: component=" + component.getSimpleName());
            packageManager.setComponentEnabledSetting(
                    new ComponentName(context, component), state, DONT_KILL_APP);
        }
    }
}

