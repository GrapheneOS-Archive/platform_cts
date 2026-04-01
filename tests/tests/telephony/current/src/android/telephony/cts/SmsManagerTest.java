/*
 * Copyright (C) 2009 The Android Open Source Project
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

package android.telephony.cts;

import static android.Manifest.permission.INTERACT_ACROSS_USERS;
import static android.Manifest.permission.MANAGE_COMPANION_DEVICES;
import static android.Manifest.permission.MANAGE_PROFILE_AND_DEVICE_OWNERS;
import static android.Manifest.permission.MANAGE_ROLE_HOLDERS;
import static android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE;
import static android.Manifest.permission.RECEIVE_SENSITIVE_NOTIFICATIONS;
import static android.service.messaging.AlternativeMessageTransportService.UPGRADE_STATUS_ACCEPTED;
import static android.service.messaging.AlternativeMessageTransportService.UPGRADE_STATUS_REJECTED;

import static androidx.test.InstrumentationRegistry.getContext;
import static androidx.test.InstrumentationRegistry.getInstrumentation;

import static com.android.compatibility.common.util.BlockedNumberUtil.deleteBlockedNumber;
import static com.android.compatibility.common.util.BlockedNumberUtil.insertBlockedNumber;
import static com.android.compatibility.common.util.ShellUtils.runShellCommand;
import static com.android.compatibility.common.util.SystemUtil.callWithShellPermissionIdentity;
import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;
import static com.android.internal.telephony.flags.Flags.FLAG_MESSAGE_PROMOTION;
import static com.android.internal.telephony.flags.Flags.FLAG_SECURE_ACCESS_TO_RESTRICTED_RCS_MESSAGES;
import static com.android.internal.telephony.flags.Flags.FLAG_REDACT_OTP_SMS;
import static com.android.internal.telephony.flags.Flags.FLAG_REDACT_OTP_SMS_API;

import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.app.PendingIntent;
import android.app.UiAutomation;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.RemoteCallback;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Telephony;
import android.telephony.SmsCbMessage;
import android.telephony.SmsManager;
import android.telephony.SmsMessage;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.telephony.cdma.CdmaSmsCbProgramData;
import android.telephony.cts.util.DefaultSmsAppHelper;
import android.telephony.cts.util.TelephonyUtils;
import android.text.TextUtils;
import android.util.Log;

import androidx.test.InstrumentationRegistry;

import com.android.bedstead.enterprise.annotations.EnsureHasDeviceOwner;
import com.android.bedstead.enterprise.annotations.EnsureHasNoDeviceOwner;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.CarrierPrivilegeUtils;
import com.android.compatibility.common.util.ShellIdentityUtils;
import com.android.compatibility.common.util.SystemUtil;
import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests for {@link android.telephony.SmsManager}.
 *
 * <p>Structured so tests can be reused to test {@link android.telephony.gsm.SmsManager}
 */
@SuppressLint("MissingPermission")
@RunWith(BedsteadJUnit4.class)
public class SmsManagerTest {

    private static final String TAG = "SmsManagerTest";
    private static final String LONG_TEXT =
            "This is a very long text. This text should be broken into three separate messages.This"
                    + " is a very long text. This text should be broken into three separate"
                    + " messages.This is a very long text. This text should be broken into three"
                    + " separate messages.This is a very long text. This text should be broken into"
                    + " three separate messages.";

    private static final String TEXT_UPGRADE_ACCEPTED_SUCCESS =
            "TEST_UPGRADE:delay=1000;status="
                    + UPGRADE_STATUS_ACCEPTED
                    + ";messageState="
                    + MessageUpgradeUtils.MessageState.SENT_AND_DELIVERED;
    private static final String LONG_TEXT_UPGRADE_ACCEPTED_SUCCESS =
            TEXT_UPGRADE_ACCEPTED_SUCCESS + ";text=" + LONG_TEXT;
    private static final String TEXT_UPGRADE_REJECTED =
            "TEST_UPGRADE:delay=1000;status=" + UPGRADE_STATUS_REJECTED;
    private static final String LONG_TEXT_UPGRADE_REJECTED =
            TEXT_UPGRADE_REJECTED + ";text=" + LONG_TEXT;
    private static final String LONG_TEXT_WITH_32BIT_CHARS =
        "Long dkkshsh jdjsusj kbsksbdf jfkhcu hhdiwoqiwyrygrvn?*?*!\";:'/,."
        + "__?9#9292736&4;\"$+$+((]\\[\\℅©℅™^®°¥°¥=¢£}}£∆~¶~÷|√×."
        + " 😯😆😉😇😂😀👕🎓😀👙🐕🐀🐶🐰🐩⛪⛲ ";

    private static final String SMS_SEND_ACTION = "CTS_SMS_SEND_ACTION";
    private static final String SMS_DELIVERY_ACTION = "CTS_SMS_DELIVERY_ACTION";
    private static final String DATA_SMS_RECEIVED_ACTION =
            "android.intent.action.DATA_SMS_RECEIVED";
    public static final String SMS_DELIVER_DEFAULT_APP_ACTION =
            "CTS_SMS_DELIVERY_ACTION_DEFAULT_APP";
    public static final String LEGACY_SMS_APP = "android.telephony.cts.sms23";
    public static final String MODERN_SMS_APP = "android.telephony.cts.sms";
    public static final String MESSAGE_UPGRADE_APP = "android.telephony.cts.msgupgrade";
    private static final String SMS_RETRIEVER_APP = "android.telephony.cts.smsretriever";
    private static final String SMS_RETRIEVER_ACTION = "CTS_SMS_RETRIEVER_ACTION";
    private static final String FINANCIAL_SMS_APP = "android.telephony.cts.financialsms";
    private static final String OTP_SMS_TEXT = "Your one time code is 11111";
    private static final String ACTION_MESSAGE_UPGRADE_RECEIVED =
            "android.telephony.cts.msgupgrade.ACTION_MESSAGE_UPGRADE_RECEIVED";
    private static final String EXTRA_UPGRADE_STATUS =
            "android.telephony.cts.msgupgrade.EXTRA_UPGRADE_STATUS";

    private static final int SYSTEM_APP_FLAGS =
            PackageManager.MATCH_SYSTEM_ONLY
                    | PackageManager.MATCH_DISABLED_COMPONENTS
                    | PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS
                    | PackageManager.MATCH_KNOWN_PACKAGES
                    | PackageManager.MATCH_DIRECT_BOOT_AWARE
                    | PackageManager.MATCH_DIRECT_BOOT_UNAWARE;

    private TelephonyManager mTelephonyManager;
    private SubscriptionManager mSubscriptionManager;
    private RoleManager mRoleManager;
    private AppOpsManager mAppOpsManager;
    private ActivityManager mActivityManager;
    private String mDestAddr;
    private String mText;
    private String mSelfPackageName;
    private SmsBroadcastReceiver mSendReceiver;
    private SmsBroadcastReceiver mDeliveryReceiver;
    private SmsBroadcastReceiver mDataSmsReceiver;
    private SmsBroadcastReceiver mSmsDeliverReceiver;
    private SmsBroadcastReceiver mSmsReceivedReceiver;
    private SmsBroadcastReceiver mSmsRetrieverReceiver;
    private MessageUpgradeBroadcastReceiver mMessageUpgradeReceiver;
    private PendingIntent mSentIntent;
    private PendingIntent mDeliveredIntent;
    private Intent mSendIntent;
    private Intent mDeliveryIntent;
    private Context mContext;
    private PackageManager mPackageManager;
    private Uri mBlockedNumberUri;
    private boolean mTestAppSetAsDefaultSmsApp;
    private boolean mDeliveryReportSupported;
    private final int mSelfUid = Process.myUid();
    private static boolean mReceivedDataSms;
    private static String mReceivedText;
    @Nullable
    private String mOriginalDefaultSmsApp;
    private static boolean sHasShellPermissionIdentity = false;
    private static long sMessageId = 0L;
    private static List<String> sSmsOtpReadingRoles;

    private static final int TIME_OUT = 1000 * 60 * 10;
    private static final int SHORT_TIME_OUT = 1000 * 5; // 5 seconds
    private static final int NO_CALLS_TIMEOUT_MILLIS = 1000; // 1 second
    // TODO(b/492408141): Remove this delay once DMA broadcasts are deterministic.
    private static final int DMA_CHANGE_PROPAGATION_DELAY = 100;
    private static final List<String> TRUSTED_SMS_PERMISSIONS =
            List.of(
                    READ_PRIVILEGED_PHONE_STATE,
                    MANAGE_COMPANION_DEVICES,
                    MANAGE_ROLE_HOLDERS,
                    INTERACT_ACROSS_USERS,
                    MANAGE_PROFILE_AND_DEVICE_OWNERS);

    // Stores Uri of all the messages which are inserted into the DB during the tests and used to
    // clean up these messages after tests.
    private List<Uri> mInsertedMessageUris = new ArrayList<>();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setUp() throws Exception {
        mContext = getContext();
        mPackageManager = mContext.getPackageManager();
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_MESSAGING",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING));
        mSelfPackageName = mContext.getPackageName();
        mTelephonyManager = mContext.getSystemService(TelephonyManager.class);
        mSubscriptionManager = mContext.getSystemService(SubscriptionManager.class);
        mActivityManager = mContext.getSystemService(ActivityManager.class);
        mRoleManager = mContext.getSystemService(RoleManager.class);
        mAppOpsManager = mContext.getSystemService(AppOpsManager.class);
        mText = "This is a test message";

        sSmsOtpReadingRoles = (mTelephonyManager.isDeviceVoiceCapable()) ?
                List.of(RoleManager.ROLE_SMS, RoleManager.ROLE_ASSISTANT, RoleManager.ROLE_DIALER)
                : List.of(RoleManager.ROLE_SMS, RoleManager.ROLE_ASSISTANT);

        executeWithShellPermissionIdentity(() -> {
            mDestAddr = mSubscriptionManager.getPhoneNumber(mTelephonyManager.getSubscriptionId());
        });

        // exclude the networks that don't support SMS delivery report
        String mccmnc = mTelephonyManager.getSimOperator();
        mDeliveryReportSupported = !(CarrierCapability.NO_DELIVERY_REPORTS.contains(mccmnc));

        // register receivers
        mSendIntent = new Intent(SMS_SEND_ACTION).setPackage(mContext.getPackageName());
        mDeliveryIntent = new Intent(SMS_DELIVERY_ACTION).setPackage(mContext.getPackageName());

        IntentFilter sendIntentFilter = new IntentFilter(SMS_SEND_ACTION);
        IntentFilter deliveryIntentFilter = new IntentFilter(SMS_DELIVERY_ACTION);
        IntentFilter dataSmsReceivedIntentFilter = new IntentFilter(DATA_SMS_RECEIVED_ACTION);
        IntentFilter smsDeliverIntentFilter = new IntentFilter(SMS_DELIVER_DEFAULT_APP_ACTION);
        IntentFilter smsReceivedIntentFilter =
                new IntentFilter(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);
        IntentFilter smsRetrieverIntentFilter = new IntentFilter(SMS_RETRIEVER_ACTION);
        IntentFilter messageUpgradeIntentFilter = new IntentFilter(ACTION_MESSAGE_UPGRADE_RECEIVED);
        dataSmsReceivedIntentFilter.addDataScheme("sms");
        dataSmsReceivedIntentFilter.addDataAuthority("localhost", "19989");

        mSendReceiver = new SmsBroadcastReceiver(SMS_SEND_ACTION);
        mDeliveryReceiver = new SmsBroadcastReceiver(SMS_DELIVERY_ACTION);
        mDataSmsReceiver = new SmsBroadcastReceiver(DATA_SMS_RECEIVED_ACTION);
        mSmsDeliverReceiver = new SmsBroadcastReceiver(SMS_DELIVER_DEFAULT_APP_ACTION);
        mSmsReceivedReceiver = new SmsBroadcastReceiver(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);
        mSmsRetrieverReceiver = new SmsBroadcastReceiver(SMS_RETRIEVER_ACTION);
        mMessageUpgradeReceiver =
                new MessageUpgradeBroadcastReceiver(ACTION_MESSAGE_UPGRADE_RECEIVED);

        mContext.registerReceiver(mSendReceiver, sendIntentFilter,
                Context.RECEIVER_EXPORTED_UNAUDITED);
        mContext.registerReceiver(mDeliveryReceiver, deliveryIntentFilter,
                Context.RECEIVER_EXPORTED_UNAUDITED);
        mContext.registerReceiver(mDataSmsReceiver, dataSmsReceivedIntentFilter,
                Context.RECEIVER_EXPORTED_UNAUDITED);
        mContext.registerReceiver(mSmsDeliverReceiver, smsDeliverIntentFilter,
                Context.RECEIVER_EXPORTED_UNAUDITED);
        mContext.registerReceiver(mSmsReceivedReceiver, smsReceivedIntentFilter);
        mContext.registerReceiver(mSmsRetrieverReceiver, smsRetrieverIntentFilter,
                Context.RECEIVER_EXPORTED_UNAUDITED);
        mContext.registerReceiver(
                mMessageUpgradeReceiver,
                messageUpgradeIntentFilter,
                Context.RECEIVER_EXPORTED_UNAUDITED);

        mOriginalDefaultSmsApp = DefaultSmsAppHelper.getDefaultSmsApp(getContext());
        DefaultSmsAppHelper.stopBeingDefaultSmsApp();
    }

    @After
    public void tearDown() throws Exception {
        if (mBlockedNumberUri != null) {
            unblockNumber(mBlockedNumberUri);
            mBlockedNumberUri = null;
        }
        if (mTestAppSetAsDefaultSmsApp) {
            setDefaultSmsApp(false);
        }

        // unregister receivers
        if (mSendReceiver != null) {
            mContext.unregisterReceiver(mSendReceiver);
        }
        if (mDeliveryReceiver != null) {
            mContext.unregisterReceiver(mDeliveryReceiver);
        }
        if (mDataSmsReceiver != null) {
            mContext.unregisterReceiver(mDataSmsReceiver);
        }
        if (mSmsDeliverReceiver != null) {
            mContext.unregisterReceiver(mSmsDeliverReceiver);
        }
        if (mSmsReceivedReceiver != null) {
            mContext.unregisterReceiver(mSmsReceivedReceiver);
        }
        if (mSmsRetrieverReceiver != null) {
            mContext.unregisterReceiver(mSmsRetrieverReceiver);
        }
        if (mMessageUpgradeReceiver != null) {
            mContext.unregisterReceiver(mMessageUpgradeReceiver);
        }
        if (!TextUtils.isEmpty(mOriginalDefaultSmsApp)) {
            assertTrue(
                    "Failed to restore original default SMS app",
                    DefaultSmsAppHelper.setDefaultSmsApp(getContext(), mOriginalDefaultSmsApp));
        }
        if (!mInsertedMessageUris.isEmpty()) {
            cleanupMessages(mInsertedMessageUris);
        }
    }

    @Test
    public void testDivideMessage() {
        ArrayList<String> dividedMessages = divideMessage(LONG_TEXT);
        assertNotNull("dividedMessages should not be null", dividedMessages);
        if (TelephonyUtils.isSkt(mTelephonyManager)) {
            assertTrue(
                    "dividedMessages are incorrectly",
                    isComplete(dividedMessages, 5, LONG_TEXT)
                            || isComplete(dividedMessages, 3, LONG_TEXT));
        } else if (TelephonyUtils.isKt(mTelephonyManager)) {
            assertTrue(
                    "dividedMessages incorrectly",
                    isComplete(dividedMessages, 4, LONG_TEXT)
                            || isComplete(dividedMessages, 3, LONG_TEXT));
        } else {
            assertTrue(
                    "dividedMessages are incorrectly", isComplete(dividedMessages, 3, LONG_TEXT));
        }
    }

    @Test
    public void testDivideUnicodeMessage() {
        ArrayList<String> dividedMessages = divideMessage(LONG_TEXT_WITH_32BIT_CHARS);
        assertNotNull("dividedMessages should not be null", dividedMessages);
        assertTrue(
                "dividedMessages incorrectly",
                isComplete(dividedMessages, 3, LONG_TEXT_WITH_32BIT_CHARS));
        for (String messagePiece : dividedMessages) {
            assertFalse(
                    "messagePiece ends with high surrogate",
                    Character.isHighSurrogate(messagePiece.charAt(messagePiece.length() - 1)));
        }
    }

    private boolean isComplete(List<String> dividedMessages, int numParts, String longText) {
        if (dividedMessages.size() != numParts) {
            return false;
        }

        String actualMessage = "";
        for (int i = 0; i < numParts; i++) {
            actualMessage += dividedMessages.get(i);
        }
        return longText.equals(actualMessage);
    }

    // Gets the app hash belong to the test app: android.telephony.cts.smsretriever
    private String getSmsRetrieverHash() throws Exception  {
        SystemUtil.runWithShellPermissionIdentity(() ->
                mActivityManager.forceStopPackage(SMS_RETRIEVER_APP)
        );

        assumeFalse("SIM card does not provide phone number. Use a suitable SIM Card.",
                TextUtils.isEmpty(mDestAddr));

        String mccmnc = mTelephonyManager.getSimOperator();
        int carrierId = mTelephonyManager.getSimCarrierId();
        assumeFalse("Carrier [carrier-id: "
                        + carrierId
                        + "] does not support "
                        + "loop back messages. Use another carrier.",
                CarrierCapability.UNSUPPORT_LOOP_BACK_MESSAGES.contains(carrierId));

        CompletableFuture<Bundle> callbackResult = new CompletableFuture<>();

        mContext.startActivity(new Intent()
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .setComponent(new ComponentName(
                        SMS_RETRIEVER_APP, SMS_RETRIEVER_APP + ".MainActivity"))
                .putExtra("callback", new RemoteCallback(callbackResult::complete)));

        Bundle bundle = callbackResult.get(200, TimeUnit.SECONDS);
        String token = bundle.getString("token");
        assertThat(bundle.getString("class"), startsWith(SMS_RETRIEVER_APP));
        assertNotNull("Token should not be null", token);

        return token;
    }

    @Test
    public void testSmsRetriever() throws Exception {
        init();
        String token = getSmsRetrieverHash();

        String composedText = "testprefix1" + mText + token;
        sendTextMessage(mDestAddr, composedText, null, null);

        assertTrue("[RERUN] SMS retriever message not received. Check signal.",
                mSmsRetrieverReceiver.waitForCalls(1, TIME_OUT));
    }

    private void sendAndReceiveSms(boolean addMessageId, String text, Integer expectedUpgradeStatus)
            throws Exception {
        Log.d(TAG, "sendAndReceiveSms");
        init();
        if (addMessageId) {
            long fakeMessageId = 19812L;
            sendTextMessageWithMessageId(
                    mDestAddr, text, mSentIntent, mDeliveredIntent, fakeMessageId);
        } else {
            sendTextMessage(mDestAddr, text, mSentIntent, mDeliveredIntent);
        }

        verifySendAndDeliveryIntents(1, expectedUpgradeStatus);
        verifySmsReceipt(expectedUpgradeStatus);
    }

    private void sendAndReceiveMultipartSms(
            String mccmnc, boolean addMessageId, String text, Integer expectedUpgradeStatus)
            throws Exception {
        Log.d(TAG, "sendAndReceiveMultipartSms");
        sMessageId = 0L;
        int numPartsSent = sendMultipartTextMessageIfSupported(mccmnc, text, addMessageId);

        if (numPartsSent > 0) {
            verifySendAndDeliveryIntents(numPartsSent, expectedUpgradeStatus);
            verifySmsReceipt(expectedUpgradeStatus);
        }
        // else: GSM network doesn't support Multipart SMS message. Skip the test.
    }

    /**
     * Verifies that the appropriate send and delivery intents are fired for a message.
     *
     * <p>The behavior depends on whether the message is a "Legacy SMS" or an "Upgraded Message"
     * (RCS):
     *
     * <ul>
     *   <li><b>Upgraded:</b> Verifies the upgrade broadcast, the upgrade status, and the specific
     *       upgrade send/delivery intents.
     *   <li><b>Legacy:</b> Verifies standard SMS send intents and (if supported) delivery reports.
     * </ul>
     *
     * @param numParts The number of message parts expected.
     * @param expectedUpgradeStatus The expected RCS upgrade status, or {@code null} if testing
     *     legacy SMS.
     */
    private void verifySendAndDeliveryIntents(int numParts, Integer expectedUpgradeStatus)
            throws Exception {
        boolean isUpgrade = (expectedUpgradeStatus != null);

        if (isUpgrade) {
            assertTrue(
                    "Message upgrade broadcast not received.",
                    mMessageUpgradeReceiver.waitForUpgrade(SHORT_TIME_OUT));

            assertEquals(
                    "Incorrect message upgrade status received: "
                            + mMessageUpgradeReceiver.mUpgradeStatus,
                    (int) expectedUpgradeStatus,
                    mMessageUpgradeReceiver.mUpgradeStatus.get());

            assertTrue(
                    "Message upgrade sent intent(s) did not fire.",
                    mSendReceiver.waitForCalls(numParts, TIME_OUT));

            assertTrue(
                    "Message upgrade delivery intent(s) did not fire.",
                    mDeliveryReceiver.waitForCalls(numParts, TIME_OUT));

        } else {
            assertTrue(
                    "[RERUN] Could not send SMS. Check signal.",
                    mSendReceiver.waitForCalls(numParts, TIME_OUT));

            if (mDeliveryReportSupported) {
                assertTrue(
                        "[RERUN] SMS message delivery notification not received. Check signal.",
                        mDeliveryReceiver.waitForCalls(numParts, TIME_OUT));
            }
        }
    }

    /**
     * Verifies the receipt of an SMS on the device.
     *
     * <p>Logic Breakdown:
     *
     * <ul>
     *   <li>If a message is <b>successfully upgraded</b> (Accepted), standard SMS receivers should
     *       not trigger.
     *   <li>If it's a <b>Legacy SMS</b>, both the 'Received' and 'Deliver' (Default App) intents
     *       should fire.
     *   <li>If an <b>upgrade was rejected/failed</b>, the 'Received' intent fires as a fallback,
     *       but the 'Deliver' intent is suppressed for non-default apps.
     * </ul>
     *
     * @param expectedUpgradeStatus The RCS upgrade status, or {@code null} for legacy SMS.
     */
    private void verifySmsReceipt(Integer expectedUpgradeStatus) throws Exception {
        boolean isUpgrade = (expectedUpgradeStatus != null);

        // The message is handled via RCS protocols; standard SMS receipt is skipped.
        if (isUpgrade && expectedUpgradeStatus == UPGRADE_STATUS_ACCEPTED) {
            return;
        }

        assertTrue(
                "SMS_RECEIVED_ACTION not received.",
                mSmsReceivedReceiver.waitForCalls(1, TIME_OUT));
        assertNotEquals("Received SMS should contain a generated messageId", 0L, sMessageId);

        if (isUpgrade) {
            // Rejected Upgrade: The system falls back to SMS, but since the test app
            // isn't the default SMS app, it should NOT see the DELIVER_ACTION.
            assertTrue(
                    "Non-default app received SMS_DELIVER_ACTION unexpectedly on upgrade fallback.",
                    mSmsDeliverReceiver.verifyNoCalls(NO_CALLS_TIMEOUT_MILLIS));
        } else {
            // The default SMS app must receive the DELIVER_ACTION.
            assertTrue(
                    "Default app did not receive SMS_DELIVER_ACTION.",
                    mSmsDeliverReceiver.waitForCalls(1, TIME_OUT));
        }
    }

    private void sendDataSms(String mccmnc) throws Exception {
        Log.d(TAG, "sendDataSms");
        if (sendDataMessageIfSupported(mccmnc)) {
            assertTrue("[RERUN] Could not send data SMS. Check signal.",
                    mSendReceiver.waitForCalls(1, TIME_OUT));
            if (mDeliveryReportSupported) {
                assertTrue("[RERUN] Data SMS message delivery notification not received. " +
                        "Check signal.", mDeliveryReceiver.waitForCalls(1, TIME_OUT));
            }
            mDataSmsReceiver.waitForCalls(1, TIME_OUT);
            assertTrue("[RERUN] Data SMS message not received. Check signal.", mReceivedDataSms);
            assertEquals(mReceivedText, mText);
        } else {
            // This GSM network doesn't support Data(binary) SMS message.
            // Skip the test.
        }
    }

    @Test(timeout = 10 * 60 * 1000)
    @ApiTest(apis = {
            "android.telephony.SmsManager#sendTextMessage",
            "android.telephony.SmsManager#sendDataMessage",
            "android.telephony.SmsManager#sendMultipartTextMessage"})
    public void testSendAndReceiveMessages() throws Exception {
        // Test upgrade not supported
        try {
            DefaultSmsAppHelper.ensureDefaultSmsApp();
            testSendAndReceiveMessages_UpgradeNotSupported();
        } finally {
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
        }

        // Test upgrade supported
        Assume.assumeTrue("Skipping message upgrade: Flag is OFF", Flags.messagePromotion());
        try {
            DefaultSmsAppHelper.setDefaultSmsApp(mContext, MESSAGE_UPGRADE_APP);
            SystemClock.sleep(DMA_CHANGE_PROPAGATION_DELAY);

            testSendAndReceiveMessages_UpgradeSupported();
        } finally {
            DefaultSmsAppHelper.removeDefaultSmsAppRole(MESSAGE_UPGRADE_APP);
        }
    }

    private void testSendAndReceiveMessages_UpgradeNotSupported() throws Exception {
        Log.d(TAG, "testSendAndReceiveMessages_UpgradeNotSupported");
        String mccmnc = assumeCarrierSupportsLoopback();

        // send/receive single text sms with and without messageId
        sendAndReceiveSms(/* addMessageId= */ true, mText, null);
        sendAndReceiveSms(/* addMessageId= */ false, mText, null);

        if (mTelephonyManager.getPhoneType() == TelephonyManager.PHONE_TYPE_CDMA) {
            // TODO: temp workaround, OCTET encoding for EMS not properly supported
            Log.d(TAG, "Phone type is CDMA, skipping data & multipart");
            return;
        }

        // send/receive data sms
        sendDataSms(mccmnc);

        // send/receive multipart text sms with and without messageId
        sendAndReceiveMultipartSms(mccmnc, /* addMessageId= */ true, LONG_TEXT, null);
        sendAndReceiveMultipartSms(mccmnc, /* addMessageId= */ false, LONG_TEXT, null);
    }

    private void testSendAndReceiveMessages_UpgradeSupported() throws Exception {
        Log.d(TAG, "testSendAndReceiveMessages_UpgradeSupported");
        String mccmnc = assumeCarrierSupportsLoopback();

        // send/receive single text sms with and without messageId
        sendAndReceiveSms(
                /* addMessageId= */ true, TEXT_UPGRADE_ACCEPTED_SUCCESS, UPGRADE_STATUS_ACCEPTED);
        sendAndReceiveSms(
                /* addMessageId= */ false, TEXT_UPGRADE_REJECTED, UPGRADE_STATUS_REJECTED);

        if (mTelephonyManager.getPhoneType() == TelephonyManager.PHONE_TYPE_CDMA) {
            // TODO: temp workaround, OCTET encoding for EMS not properly supported
            Log.d(TAG, "Phone type is CDMA, skipping multipart");
            return;
        }

        // send/receive multipart text sms with and without messageId
        sendAndReceiveMultipartSms(
                mccmnc,
                /* addMessageId= */ true,
                LONG_TEXT_UPGRADE_ACCEPTED_SUCCESS,
                UPGRADE_STATUS_ACCEPTED);
        sendAndReceiveMultipartSms(
                mccmnc,
                /* addMessageId= */ false,
                LONG_TEXT_UPGRADE_REJECTED,
                UPGRADE_STATUS_REJECTED);
    }

    private String assumeCarrierSupportsLoopback() {
        assumeFalse(
                "SIM card does not provide phone number. Use a suitable SIM Card.",
                TextUtils.isEmpty(mDestAddr));

        String mccmnc = mTelephonyManager.getSimOperator();
        int carrierId = mTelephonyManager.getSimCarrierId();

        assumeFalse(
                "Carrier [carrier-id: "
                        + carrierId
                        + "] does not support "
                        + "loop back messages. Use another carrier.",
                CarrierCapability.UNSUPPORT_LOOP_BACK_MESSAGES.contains(carrierId));
        return mccmnc;
    }

    @Test
    @RequiresFlagsEnabled(FLAG_MESSAGE_PROMOTION)
    public void testSendStoredTextMessage() throws Exception {
        SmsManager smsManager = mContext.getSystemService(SmsManager.class);
        assertNotNull("smsManager cannot be null", smsManager);

        // Test upgrade non supported
        testSendStoredTextMessage_UpgradeNotSupported(smsManager);

        // Test upgrade supported, message promoted
        testSendStoredTextMessage_UpgradeSupported(
                smsManager, TEXT_UPGRADE_ACCEPTED_SUCCESS, UPGRADE_STATUS_ACCEPTED);

        // Test upgrade supported, message not promoted
        testSendStoredTextMessage_UpgradeSupported(
                smsManager, TEXT_UPGRADE_REJECTED, UPGRADE_STATUS_REJECTED);
    }

    private void testSendStoredTextMessage_UpgradeNotSupported(SmsManager smsManager)
            throws Exception {
        Log.d(TAG, "Upgrade NOT supported");
        init();
        Uri messageUri = insertTextMessage(mText);

        try {
            DefaultSmsAppHelper.ensureDefaultSmsApp();
            smsManager.sendStoredTextMessage(messageUri, mSentIntent, mDeliveredIntent);

            verifySendAndDeliveryIntents(1, null);
        } finally {
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
        }
    }

    private void testSendStoredTextMessage_UpgradeSupported(
            SmsManager smsManager, String messageText, int expectedUpgradeStatus) throws Exception {
        Log.d(TAG, "Upgrade supported");
        init();
        Uri messageUri = insertTextMessage(messageText);
        try {
            DefaultSmsAppHelper.setDefaultSmsApp(mContext, MESSAGE_UPGRADE_APP);
            SystemClock.sleep(DMA_CHANGE_PROPAGATION_DELAY);

            smsManager.sendStoredTextMessage(messageUri, mSentIntent, mDeliveredIntent);

            assertTrue(
                    "Message upgrade broadcast not received.",
                    mMessageUpgradeReceiver.waitForUpgrade(SHORT_TIME_OUT));
            assertEquals(
                    "Incorrect message upgrade received: " + mMessageUpgradeReceiver.mUpgradeStatus,
                    expectedUpgradeStatus,
                    mMessageUpgradeReceiver.mUpgradeStatus.get());

            verifySendAndDeliveryIntents(1, expectedUpgradeStatus);
        } finally {
            DefaultSmsAppHelper.removeDefaultSmsAppRole(MESSAGE_UPGRADE_APP);
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_MESSAGE_PROMOTION)
    public void testSendStoredMultipartTextMessage() throws Exception {
        SmsManager smsManager = mContext.getSystemService(SmsManager.class);
        assertNotNull("smsManager cannot be null", smsManager);

        // Test upgrade not supported
        testSendStoredMultipartTextMessage_UpgradeNotSupported(smsManager);

        // Test upgrade supported, message promoted
        testSendStoredMultipartTextMessage_UpgradeSupported(
                smsManager, LONG_TEXT_UPGRADE_ACCEPTED_SUCCESS, UPGRADE_STATUS_ACCEPTED);

        // Test upgrade supported, message not promoted
        testSendStoredMultipartTextMessage_UpgradeSupported(
                smsManager, LONG_TEXT_UPGRADE_REJECTED, UPGRADE_STATUS_REJECTED);
    }

    private List<PendingIntent> createIntents(int count, Intent baseIntent, int flags) {
        List<PendingIntent> intents = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            intents.add(PendingIntent.getBroadcast(mContext, 0, baseIntent, flags));
        }
        return intents;
    }

    private void testSendStoredMultipartTextMessage_UpgradeNotSupported(SmsManager smsManager)
            throws Exception {
        Log.d(TAG, "Upgrade NOT supported");
        Uri messageUri = insertTextMessage(LONG_TEXT);
        init();
        List<String> parts = divideMessage(LONG_TEXT);
        List<PendingIntent> sentIntents =
                createIntents(parts.size(), mSendIntent, PendingIntent.FLAG_MUTABLE_UNAUDITED);
        List<PendingIntent> deliveryIntents =
                createIntents(parts.size(), mDeliveryIntent, PendingIntent.FLAG_MUTABLE_UNAUDITED);

        try {
            DefaultSmsAppHelper.ensureDefaultSmsApp();
            smsManager.sendStoredMultipartTextMessage(messageUri, sentIntents, deliveryIntents);

            verifySendAndDeliveryIntents(parts.size(), null);
        } finally {
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
        }
    }

    private void testSendStoredMultipartTextMessage_UpgradeSupported(
            SmsManager smsManager, String messageText, int expectedUpgradeStatus) throws Exception {
        Log.d(TAG, "Upgrade supported");
        Uri messageUri = insertTextMessage(messageText);
        init();
        List<String> parts = divideMessage(messageText);
        List<PendingIntent> sentIntents =
                createIntents(parts.size(), mSendIntent, PendingIntent.FLAG_MUTABLE_UNAUDITED);
        List<PendingIntent> deliveryIntents =
                createIntents(parts.size(), mDeliveryIntent, PendingIntent.FLAG_MUTABLE_UNAUDITED);

        try {
            DefaultSmsAppHelper.setDefaultSmsApp(mContext, MESSAGE_UPGRADE_APP);
            SystemClock.sleep(DMA_CHANGE_PROPAGATION_DELAY);

            smsManager.sendStoredMultipartTextMessage(messageUri, sentIntents, deliveryIntents);

            verifySendAndDeliveryIntents(parts.size(), expectedUpgradeStatus);
        } finally {
            DefaultSmsAppHelper.removeDefaultSmsAppRole(MESSAGE_UPGRADE_APP);
        }
    }

    private Uri insertTextMessage(String text) {
        try {
            // Set default SMS app so that we can write the message to the DB.
            DefaultSmsAppHelper.ensureDefaultSmsApp();
            ContentValues values = new ContentValues();
            values.put(Telephony.Sms.ADDRESS, mDestAddr);
            values.put(Telephony.Sms.BODY, text);
            Uri messageUri =
                    mContext.getContentResolver().insert(Telephony.Sms.Draft.CONTENT_URI, values);
            assertNotNull("Failed to insert SMS into provider", messageUri);
            mInsertedMessageUris.add(messageUri);
            return messageUri;
        } finally {
            // Remove SMS role after attempting to write the message to the draft folder.
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
        }
    }

    private void cleanupMessages(List<Uri> messageUris) {
        try {
            // Set default SMS app so that we can delete the messages from the DB.
            DefaultSmsAppHelper.ensureDefaultSmsApp();
            ContentResolver contentResolver = mContext.getContentResolver();
            int deletedRows = 0;
            for (Uri messageUri : messageUris) {
                deletedRows += contentResolver.delete(messageUri, null, null);
            }
            if (deletedRows != messageUris.size()) {
                Log.e(TAG, "Failed to delete " + (messageUris.size() - deletedRows) + " messages");
            }
        } finally {
            // Remove SMS role after deleting the messages from the db.
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
            messageUris.clear();
        }
    }

    @Test
    public void testSmsBlocking() throws Exception {
        assertFalse("[RERUN] SIM card does not provide phone number. Use a suitable SIM Card.",
                TextUtils.isEmpty(mDestAddr));

        // disable suppressing blocking.
        TelephonyUtils.endBlockSuppression(getInstrumentation());

        String mccmnc = mTelephonyManager.getSimOperator();
        // Setting default SMS App is needed to be able to block numbers.
        setDefaultSmsApp(true);
        blockNumber(mDestAddr);

        // single-part SMS blocking
        init();
        sendTextMessage(mDestAddr, String.valueOf(SystemClock.elapsedRealtimeNanos()),
                mSentIntent, mDeliveredIntent);
        assertTrue("[RERUN] Could not send SMS. Check signal.",
                mSendReceiver.waitForCalls(1, TIME_OUT));
        assertTrue("Expected no messages to be received due to number blocking.",
                mSmsReceivedReceiver.verifyNoCalls(NO_CALLS_TIMEOUT_MILLIS));
        assertTrue("Expected no messages to be delivered due to number blocking.",
                mSmsDeliverReceiver.verifyNoCalls(NO_CALLS_TIMEOUT_MILLIS));

        // send data sms
        if (!sendDataMessageIfSupported(mccmnc)) {
            assertTrue("[RERUN] Could not send data SMS. Check signal.",
                    mSendReceiver.waitForCalls(1, TIME_OUT));
            if (mDeliveryReportSupported) {
                assertTrue("[RERUN] Data SMS message delivery notification not received. " +
                        "Check signal.", mDeliveryReceiver.waitForCalls(1, TIME_OUT));
            }
            assertTrue("Expected no messages to be delivered due to number blocking.",
                    mSmsDeliverReceiver.verifyNoCalls(NO_CALLS_TIMEOUT_MILLIS));
        } else {
            // This GSM network doesn't support Data(binary) SMS message.
            // Skip the test.
        }

        // multi-part SMS blocking
        int numPartsSent =
                sendMultipartTextMessageIfSupported(mccmnc, LONG_TEXT, /* addMessageId= */ false);
        if (numPartsSent > 0) {
            assertTrue("[RERUN] Could not send multi part SMS. Check signal.",
                    mSendReceiver.waitForCalls(numPartsSent, TIME_OUT));

            assertTrue("Expected no messages to be received due to number blocking.",
                    mSmsReceivedReceiver.verifyNoCalls(NO_CALLS_TIMEOUT_MILLIS));
            assertTrue("Expected no messages to be delivered due to number blocking.",
                    mSmsDeliverReceiver.verifyNoCalls(NO_CALLS_TIMEOUT_MILLIS));
        } else {
            // This GSM network doesn't support Multipart SMS message.
            // Skip the test.
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS, FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testOtpSmsBroadcastReceivedByDefaultSmsApp() throws Exception {
        init();
        try {
            DefaultSmsAppHelper.ensureDefaultSmsApp();
            sendSmsRetrieverOtpMessage();
            assertTrue(
                    "Default SMS app should get SMS_RECEIVED for OTP calls",
                    mSmsReceivedReceiver.waitForCalls(1, TIME_OUT));
            assertTrue(
                    "Default SMS app should get SMS_DELIVERED for OTP calls",
                    mSmsDeliverReceiver.waitForCalls(1, TIME_OUT));
        } finally {
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS, FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testOtpSmsBroadcastReceivedByDefaultTrustedRoleHolders() throws Exception {
        init();
        for (String roleName : sSmsOtpReadingRoles) {
            List<String> oldRoleHolders =
                    callWithShellPermissionIdentity(
                            () ->
                                    mRoleManager.getRoleHoldersAsUser(
                                            roleName, Process.myUserHandle()));
            try {
                addRoleHolder(roleName, mContext.getPackageName());
                sendSmsRetrieverOtpMessage();
                assertTrue(
                        "Default " + roleName + " app should get SMS_RECEIVED for OTP calls",
                        mSmsReceivedReceiver.waitForCalls(1, TIME_OUT));
            } finally {
                removeRoleHolder(roleName, mContext.getPackageName());
                for (String oldHolder : oldRoleHolders) {
                    addRoleHolder(roleName, oldHolder);
                }
            }
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS, FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testOtpSmsBroadcastReceivedByReceiveSensitiveApps() throws Exception {
        init();
        String message = OTP_SMS_TEXT + " " + getSmsRetrieverHash();
        SystemUtil.runWithShellPermissionIdentity(
                () -> {
                    // Having the RECEIVE_SENSITIVE_NOTIFICATIONS permission
                    sendSmsRetrieverOtpMessage(message);
                    assertTrue(
                            "Apps with RECEIVE_SENSITIVE_NOTIFICATIONS permission should get "
                                    + "SMS_RECEIVED for OTP calls",
                            mSmsReceivedReceiver.waitForCalls(1, TIME_OUT));
                },
                Manifest.permission.RECEIVE_SENSITIVE_NOTIFICATIONS);
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS, FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testOtpSmsBroadcastReceivedByCdmApps() throws Exception {
        init();
        associateCdm();
        try {
            sendSmsRetrieverOtpMessage();
            assertTrue(
                    "Apps with CDM association should get SMS_RECEIVED for OTP calls",
                    mSmsReceivedReceiver.waitForCalls(1, TIME_OUT));

        } finally {
            disassociateCdm();
        }
    }

    /*
     * TODO b/428735861, determine why the carrier privileged block causes the text to not get sent
    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS, FLAG_REDACT_OTP_SMS_API})
    public void testOtpSmsBroadcastReceivedByCarrierApps() throws Exception {
        init();
        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                SubscriptionManager.getDefaultSubscriptionId(),
                () -> {
                    sendOtpSmsMessage();
                    assertTrue(
                            "Apps with Carrier Privileged status should get SMS_RECEIVED "
                                    + "for OTP calls",
                            mSmsReceivedReceiver.waitForCalls(1, TIME_OUT));
                });
    }
     */

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS, FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testOtpSmsBroadcastNotReceivedByStandardApps() throws Exception {
        init();
        sendSmsRetrieverOtpMessage();
        assertTrue(
                "Normal apps should not get SMS_RECEIVED for OTP calls",
                mSmsReceivedReceiver.verifyNoCalls(NO_CALLS_TIMEOUT_MILLIS));
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS, FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testOtpSmsBroadcastReceivedByRetrieverApp() throws Exception {
        init();

        assumeFalse("SIM card does not provide phone number. Use a suitable SIM Card.",
                TextUtils.isEmpty(mDestAddr));
        int carrierId = mTelephonyManager.getSimCarrierId();
        assumeFalse("Carrier [carrier-id: "
                        + carrierId
                        + "] does not support "
                        + "loop back messages. Use another carrier.",
                CarrierCapability.UNSUPPORT_LOOP_BACK_MESSAGES.contains(carrierId));

        // Get app hash belong to the test app: android.telephony.cts
        Context context = getInstrumentation().getContext();
        Intent intent = new Intent("android.provider.Telephony.SMS_RECEIVED")
                .setPackage(context.getPackageName());
        PendingIntent pIntent = PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_MUTABLE_UNAUDITED);
        String appHash = SmsManager.getDefault().createAppSpecificSmsTokenWithPackageInfo(
                "testprefix1,testprefix2", pIntent);

        sendSmsRetrieverOtpMessage(OTP_SMS_TEXT + " " + appHash);
        assertTrue(
                "App to which the SMS retriever hash was matched should get SMS_RECEIVED "
                        + "for OTP calls",
                mSmsReceivedReceiver.waitForCalls(1, TIME_OUT));
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS, FLAG_REDACT_OTP_SMS_API})
    @EnsureHasDeviceOwner
    public void testOtpSmsBroadcastReceivedByStandardApps_whenDeviceManaged() throws Exception {
        init();
        sendSmsRetrieverOtpMessage();
        assertTrue(
                "Standard apps should get SMS_RECEIVED for OTP calls",
                mSmsReceivedReceiver.waitForCalls(1, TIME_OUT));
    }

    private void sendSmsRetrieverOtpMessage() throws Exception {
        String message = OTP_SMS_TEXT + " " + getSmsRetrieverHash();
        sendSmsRetrieverOtpMessage(message);
    }

    private void sendSmsRetrieverOtpMessage(String message) throws Exception {
        sendTextMessage(mDestAddr, message, mSentIntent, mDeliveredIntent);
        assertTrue(
                "[RERUN] Could not send SMS. Check signal.",
                mSendReceiver.waitForCalls(1, TIME_OUT));
    }

    @Test
    public void testGetSmsMessagesForFinancialAppPermissionRequestedNotGranted() throws Exception {
        CompletableFuture<Bundle> callbackResult = new CompletableFuture<>();

        mContext.startActivity(
                new Intent()
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .setComponent(
                                new ComponentName(
                                        FINANCIAL_SMS_APP, FINANCIAL_SMS_APP + ".MainActivity"))
                        .putExtra("callback", new RemoteCallback(callbackResult::complete)));

        Bundle bundle = callbackResult.get(500, TimeUnit.SECONDS);

        assertThat(bundle.getString("class"), startsWith(FINANCIAL_SMS_APP));
        assertThat(bundle.getInt("rowNum"), equalTo(-1));
    }

    @Test
    public void testGetSmsMessagesForFinancialAppPermissionRequestedGranted() throws Exception {
        CompletableFuture<Bundle> callbackResult = new CompletableFuture<>();
        String ctsPackageName = getInstrumentation().getContext().getPackageName();

        executeWithShellPermissionIdentity(() -> {
            setModeForOps(FINANCIAL_SMS_APP,
                    AppOpsManager.MODE_ALLOWED,
                    AppOpsManager.OPSTR_SMS_FINANCIAL_TRANSACTIONS);
            });
        mContext.startActivity(
                new Intent()
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .setComponent(
                                new ComponentName(
                                        FINANCIAL_SMS_APP, FINANCIAL_SMS_APP + ".MainActivity"))
                        .putExtra("callback", new RemoteCallback(callbackResult::complete)));

        Bundle bundle = callbackResult.get(500, TimeUnit.SECONDS);

        assertThat(bundle.getString("class"), startsWith(FINANCIAL_SMS_APP));
        assertThat(bundle.getInt("rowNum"), equalTo(-1));
    }

    @Test
    public void testSmsNotPersisted_failsWithoutCarrierPermissions() throws Exception {
        assertFalse("[RERUN] SIM card does not provide phone number. Use a suitable SIM Card.",
                TextUtils.isEmpty(mDestAddr));

        try {
            getSmsManager().sendTextMessageWithoutPersisting(mDestAddr, null /*scAddress */,
                    mDestAddr, mSentIntent, mDeliveredIntent);
            fail("We should get a SecurityException due to not having carrier privileges");
        } catch (SecurityException e) {
            // Success
        }
    }

    @Test
    @RequiresFlagsDisabled({FLAG_SECURE_ACCESS_TO_RESTRICTED_RCS_MESSAGES})
    public void testContentProviderAccessRestriction_flagDisabled() throws Exception {
        Uri dummySmsUri = null;
        Context context = getInstrumentation().getContext();
        ContentResolver contentResolver = context.getContentResolver();
        int originalWriteSmsMode = -1;
        String ctsPackageName = context.getPackageName();
        try {
            // Insert some test sms
            originalWriteSmsMode = context.getSystemService(AppOpsManager.class)
                    .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_WRITE_SMS,
                            getPackageUid(ctsPackageName), ctsPackageName);
            setModeForOps(ctsPackageName,
                    AppOpsManager.MODE_ALLOWED, AppOpsManager.OPSTR_WRITE_SMS);
            ContentValues contentValues = new ContentValues();
            contentValues.put(Telephony.TextBasedSmsColumns.ADDRESS, "addr");
            contentValues.put(Telephony.TextBasedSmsColumns.READ, 1);
            contentValues.put(Telephony.TextBasedSmsColumns.SUBJECT, "subj");
            contentValues.put(Telephony.TextBasedSmsColumns.BODY, "created_at_"
                    + new Date().toString().replace(" ", "_"));

            dummySmsUri = contentResolver.insert(Telephony.Sms.CONTENT_URI, contentValues);
            assertNotNull("Failed to insert test sms", dummySmsUri);
            assertNotEquals("Failed to insert test sms", "0", dummySmsUri.getLastPathSegment());
            testSmsAccessAboutDefaultApp(LEGACY_SMS_APP);
            testSmsAccessAboutDefaultApp(MODERN_SMS_APP);
        } finally {
            if (dummySmsUri != null && !"/0".equals(dummySmsUri.getLastPathSegment())) {
                final Uri finalDummySmsUri = dummySmsUri;
                executeWithShellPermissionIdentity(() -> contentResolver.delete(finalDummySmsUri,
                        null, null));
            }
            if (originalWriteSmsMode >= 0) {
                int finalOriginalWriteSmsMode = originalWriteSmsMode;
                executeWithShellPermissionIdentity(() ->
                        setModeForOps(ctsPackageName,
                                finalOriginalWriteSmsMode, AppOpsManager.OPSTR_WRITE_SMS));
            }
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_SECURE_ACCESS_TO_RESTRICTED_RCS_MESSAGES})
    public void testContentProviderAccessRestriction() throws Exception {
        Uri dummySmsUri = null;
        Context context = getInstrumentation().getContext();
        ContentResolver contentResolver = context.getContentResolver();
        int originalWriteSmsMode = -1;
        String ctsPackageName = context.getPackageName();
        try {
            // Insert some test sms
            originalWriteSmsMode = context.getSystemService(AppOpsManager.class)
                    .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_WRITE_SMS,
                            getPackageUid(ctsPackageName), ctsPackageName);
            setModeForOps(ctsPackageName,
                    AppOpsManager.MODE_ALLOWED, AppOpsManager.OPSTR_WRITE_SMS,
                    AppOpsManager.OPSTR_WRITE_RESTRICTED_MESSAGES);
            ContentValues contentValues = new ContentValues();
            contentValues.put(Telephony.TextBasedSmsColumns.ADDRESS, "addr");
            contentValues.put(Telephony.TextBasedSmsColumns.READ, 1);
            contentValues.put(Telephony.TextBasedSmsColumns.SUBJECT, "subj");
            contentValues.put(Telephony.ReadRestriction.RESTRICTED, true);
            contentValues.put(Telephony.TextBasedSmsColumns.BODY, "created_at_"
                    + new Date().toString().replace(" ", "_"));

            dummySmsUri = contentResolver.insert(Telephony.Sms.CONTENT_URI, contentValues);
            assertNotNull("Failed to insert test sms", dummySmsUri);
            assertNotEquals("Failed to insert test sms", "0", dummySmsUri.getLastPathSegment());
            testSmsAccessOnlyAsDefaultApp(LEGACY_SMS_APP);
            testSmsAccessOnlyAsDefaultApp(MODERN_SMS_APP);
        } finally {
            if (dummySmsUri != null && !"/0".equals(dummySmsUri.getLastPathSegment())) {
                final Uri finalDummySmsUri = dummySmsUri;
                executeWithShellPermissionIdentity(() -> contentResolver.delete(finalDummySmsUri,
                        null, null));
            }
            if (originalWriteSmsMode >= 0) {
                int finalOriginalWriteSmsMode = originalWriteSmsMode;
                executeWithShellPermissionIdentity(() ->
                        setModeForOps(ctsPackageName,
                                finalOriginalWriteSmsMode, AppOpsManager.OPSTR_WRITE_SMS));
            }
        }
    }

    private void testSmsAccessOnlyAsDefaultApp(String pkg)
            throws Exception {
        String originalSmsApp = getSmsApp();
        assertNotEquals(pkg, originalSmsApp);
        assertCanAccessSms(pkg, false);
        try {
            setSmsApp(pkg);
            assertCanAccessSms(pkg, true);
        } finally {
            resetReadWriteSmsAppOps(pkg);
            setSmsApp(originalSmsApp);
        }
    }

    private void testSmsAccessAboutDefaultApp(String pkg)
            throws Exception {
        String originalSmsApp = getSmsApp();
        assertNotEquals(pkg, originalSmsApp);
        assertCanAccessSms(pkg, true);
        try {
            setSmsApp(pkg);
            assertCanAccessSms(pkg, true);
        } finally {
            resetReadWriteSmsAppOps(pkg);
            setSmsApp(originalSmsApp);
        }
    }

    private void resetReadWriteSmsAppOps(String pkg) throws Exception {
        setModeForOps(pkg, AppOpsManager.MODE_DEFAULT,
                AppOpsManager.OPSTR_READ_SMS, AppOpsManager.OPSTR_WRITE_SMS);
    }

    private void setModeForOps(String pkg, int mode, String... ops) throws Exception {
        // We cannot reset these app ops to DEFAULT via current API, so we reset them manually here
        // temporarily as we will rewrite how the default SMS app is setup later.
        executeWithShellPermissionIdentity(() -> {
            int uid = getPackageUid(pkg);
            AppOpsManager appOpsManager =
                    getInstrumentation().getContext().getSystemService(AppOpsManager.class);
            for (String op : ops) {
                appOpsManager.setUidMode(op, uid, mode);
            }
        });
    }

    private int getPackageUid(String pkg) throws PackageManager.NameNotFoundException {
        return mPackageManager.getPackageUid(pkg, 0);
    }

    private String getSmsApp() throws Exception {
        return executeWithShellPermissionIdentity(() -> getInstrumentation()
                .getContext()
                .getSystemService(RoleManager.class)
                .getRoleHolders(RoleManager.ROLE_SMS)
                .get(0));
    }

    private void setSmsApp(String pkg) throws Exception {
        executeWithShellPermissionIdentity(
                () -> {
                    Context context = getInstrumentation().getContext();
                    RoleManager roleManager = context.getSystemService(RoleManager.class);
                    CompletableFuture<Boolean> result = new CompletableFuture<>();
                    if (roleManager
                            .getRoleHoldersAsUser(RoleManager.ROLE_SMS, context.getUser())
                            .contains(pkg)) {
                        result.complete(true);
                    } else {
                        roleManager.addRoleHolderAsUser(
                                RoleManager.ROLE_SMS,
                                pkg,
                                RoleManager.MANAGE_HOLDERS_FLAG_DONT_KILL_APP,
                                context.getUser(),
                                AsyncTask.THREAD_POOL_EXECUTOR,
                                result::complete);
                    }
                    assertTrue("Failed to set SMS app", result.get(5, TimeUnit.SECONDS));
                });
    }

    private <T> T executeWithShellPermissionIdentity(Callable<T> callable) throws Exception {
        if (sHasShellPermissionIdentity) {
            return callable.call();
        }
        UiAutomation uiAutomation = getInstrumentation().getUiAutomation(
                UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        uiAutomation.adoptShellPermissionIdentity();
        try {
            sHasShellPermissionIdentity = true;
            return callable.call();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
            sHasShellPermissionIdentity = false;
        }
    }

    private void executeWithShellPermissionIdentity(RunnableWithException runnable)
            throws Exception {
        executeWithShellPermissionIdentity(() -> {
            runnable.run();
            return null;
        });
    }

    private interface RunnableWithException {
        void run() throws Exception;
    }

    private void assertCanAccessSms(String pkg, boolean canAccess) throws Exception {
        CompletableFuture<Bundle> callbackResult = new CompletableFuture<>();
        mContext.startActivity(new Intent()
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .setComponent(new ComponentName(pkg, pkg + ".MainActivity"))
                .putExtra("callback", new RemoteCallback(callbackResult::complete)));

        Bundle bundle = callbackResult.get(20, TimeUnit.SECONDS);

        assertThat(bundle.getString("class"), startsWith(pkg));
        assertThat(bundle.getString("exceptionMessage"), anyOf(equalTo(null), emptyString()));
        assertThat(bundle.getInt("queryCount"), canAccess ? greaterThan(0) : equalTo(0));
    }

    private void init() {
        mSendReceiver.reset();
        mDeliveryReceiver.reset();
        mDataSmsReceiver.reset();
        mSmsDeliverReceiver.reset();
        mSmsReceivedReceiver.reset();
        mSmsRetrieverReceiver.reset();
        mMessageUpgradeReceiver.reset();
        mReceivedDataSms = false;
        sMessageId = 0L;
        mSentIntent =
                PendingIntent.getBroadcast(
                        mContext,
                        0,
                        mSendIntent,
                        PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_MUTABLE_UNAUDITED);
        mDeliveredIntent =
                PendingIntent.getBroadcast(
                        mContext,
                        0,
                        mDeliveryIntent,
                        PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_MUTABLE_UNAUDITED);
    }

    /**
     * Returns the number of parts sent in the message. If Multi-part SMS is not supported, returns
     * 0.
     */
    private int sendMultipartTextMessageIfSupported(
            String mccmnc, String text, boolean addMessageId) {
        int numPartsSent = 0;
        if (!CarrierCapability.UNSUPPORT_MULTIPART_SMS_MESSAGES.contains(mccmnc)) {
            init();
            ArrayList<String> parts = divideMessage(text);
            numPartsSent = parts.size();
            ArrayList<PendingIntent> sentIntents = new ArrayList<PendingIntent>();
            ArrayList<PendingIntent> deliveryIntents = new ArrayList<PendingIntent>();
            for (int i = 0; i < numPartsSent; i++) {
                sentIntents.add(PendingIntent.getBroadcast(mContext, 0, mSendIntent, PendingIntent.FLAG_MUTABLE_UNAUDITED));
                deliveryIntents.add(PendingIntent.getBroadcast(mContext, 0, mDeliveryIntent, PendingIntent.FLAG_MUTABLE_UNAUDITED));
            }
            sendMultiPartTextMessage(mDestAddr, parts, sentIntents, deliveryIntents, addMessageId);
        }
        return numPartsSent;
    }

    private boolean sendDataMessageIfSupported(String mccmnc) {
        if (!CarrierCapability.UNSUPPORT_DATA_SMS_MESSAGES.contains(mccmnc)) {
            byte[] data = mText.getBytes();
            short port = 19989;

            init();
            sendDataMessage(mDestAddr, port, data, mSentIntent, mDeliveredIntent);
            return true;
        }
        return false;
    }

    @Test
    public void testGetDefault() {
        assertNotNull("Default SmsManager is null", getSmsManager());
    }

    @Test
    public void testGetSetSmscAddress() {
        String smsc = null;
        try {
            smsc = getSmsManager().getSmscAddress();
            fail("SmsManager.getSmscAddress() should throw a SecurityException");
        } catch (SecurityException e) {
            // expected
        }

        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity("android.permission.READ_PRIVILEGED_PHONE_STATE");
        try {
            smsc = getSmsManager().getSmscAddress();
        } catch (SecurityException se) {
            fail("Caller with READ_PRIVILEGED_PHONE_STATE should be able to call API");
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }

        try {
            getSmsManager().setSmscAddress(smsc);
            fail("SmsManager.setSmscAddress() should throw a SecurityException");
        } catch (SecurityException e) {
            // expected
        }

        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity("android.permission.MODIFY_PHONE_STATE");
        try {
            getSmsManager().setSmscAddress(smsc);
        } catch (SecurityException se) {
            fail("Caller with MODIFY_PHONE_STATE should be able to call API");
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    public void testGetPremiumSmsConsent() {
        try {
            getSmsManager().getPremiumSmsConsent("fake package name");
            fail("SmsManager.getPremiumSmsConsent() should throw a SecurityException");
        } catch (SecurityException e) {
            // expected
        }

        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity("android.permission.READ_PRIVILEGED_PHONE_STATE");
        try {
            getSmsManager().getPremiumSmsConsent("fake package name");
            fail("Caller with permission but only phone/system uid is allowed");
        } catch (SecurityException se) {
            // expected
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    public void testSetPremiumSmsConsent() {
        try {
            getSmsManager().setPremiumSmsConsent("fake package name", 0);
            fail("SmsManager.setPremiumSmsConsent() should throw a SecurityException");
        } catch (SecurityException e) {
            // expected
        }

        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity("android.permission.MODIFY_PHONE_STATE");
        try {
            getSmsManager().setPremiumSmsConsent("fake package name", 0);
            fail("Caller with permission but only phone/system uid is allowed");
        } catch (SecurityException se) {
            // expected
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    /**
     * Verify that SmsManager.getSmsCapacityOnIcc requires Permission.
     * <p>
     * Requires Permission:
     * {@link android.Manifest.permission#READ_PHONE_STATE}.
     */
    @Test
    public void testGetSmsCapacityOnIcc() {
        try {
            getSmsManager().getSmsCapacityOnIcc();
        } catch (SecurityException e) {
            fail("Caller with READ_PHONE_STATE should be able to call API");
        }
    }

    @Test
    public void testDisableCellBroadcastRange() {
        try {
            int ranType = SmsCbMessage.MESSAGE_FORMAT_3GPP;
            executeWithShellPermissionIdentity(() -> {
                getSmsManager().disableCellBroadcastRange(
                        CdmaSmsCbProgramData.CATEGORY_CMAS_PRESIDENTIAL_LEVEL_ALERT,
                        CdmaSmsCbProgramData.CATEGORY_CMAS_EXTREME_THREAT,
                        ranType);
            });
        } catch (Exception e) {
            // expected
        }
    }

    @Test
    public void testEnableCellBroadcastRange() {
        try {
            int ranType = SmsCbMessage.MESSAGE_FORMAT_3GPP;
            executeWithShellPermissionIdentity(() -> {
                getSmsManager().enableCellBroadcastRange(
                        CdmaSmsCbProgramData.CATEGORY_CMAS_PRESIDENTIAL_LEVEL_ALERT,
                        CdmaSmsCbProgramData.CATEGORY_CMAS_EXTREME_THREAT,
                        ranType);
            });
        } catch (Exception e) {
            // expected
        }
    }

    @Test
    public void testResetAllCellBroadcastRanges() {
        try {
            executeWithShellPermissionIdentity(() -> {
                getSmsManager().resetAllCellBroadcastRanges();
            });
        } catch (Exception e) {
            // expected
        }
    }

    @Test
    public void testCreateForSubscriptionId() {
        int testSubId = 123;
        SmsManager smsManager = mContext.getSystemService(SmsManager.class)
                .createForSubscriptionId(testSubId);
        assertEquals("getSubscriptionId() should be " + testSubId, testSubId,
                smsManager.getSubscriptionId());
    }

    /**
     * Verify the API will not throw any exception when READ_PRIVILEGED_PHONE_STATE is granted.
     */
    @Test
    public void testGetSmscIdentity() {
        try {
            mTelephonyManager.getHalVersion(TelephonyManager.HAL_SERVICE_RADIO);
        } catch (IllegalStateException e) {
            assumeNoException("Skipping test because Telephony service is null", e);
        }
        SmsManager smsManager = getSmsManager();
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(smsManager,
                SmsManager::getSmscIdentity, Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
    }

    /**
     * Verify the API will throw the SecurityException or not when no permissions are granted.
     */
    @Test
    public void testGetSmscIdentity_Exception() {
        try {
            mTelephonyManager.getHalVersion(TelephonyManager.HAL_SERVICE_RADIO);
        } catch (IllegalStateException e) {
            assumeNoException("Skipping test because Telephony service is null", e);
        }
        dropShellIdentity();
        try {
            getSmsManager().getSmscIdentity();
            fail();
        } catch (SecurityException se) {
            // API will throw SecurityException as no permission is granted to the caller
        }
        adoptShellIdentity();
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testGetSmsOtpTrustedAppIds_systemApps() throws Exception {
        Set<String> trustedAppIds =
                callWithShellPermissionIdentity(
                        () -> SmsManager.getSmsOtpTrustedPackages(mContext, null));
        List<PackageInfo> systemPkgs =
                callWithShellPermissionIdentity(
                        () -> mPackageManager.getInstalledPackages(SYSTEM_APP_FLAGS));
        for (PackageInfo info : systemPkgs) {
            assertTrue(
                    "Expected system package " + info.packageName + " to be in trusted list",
                    trustedAppIds.contains(info.packageName));
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testGetSmsOtpTrustedAppIds_receiveSensitiveHoldingApps() throws Exception {
        // Running the call with RECEIVE_SENSITIVE_NOTIFICATIONS, this uid should be trusted
        Set<String> newTrustedAppIds =
                callWithTrustedSmsReadPermissions(
                        () -> SmsManager.getSmsOtpTrustedPackages(mContext, null),
                        RECEIVE_SENSITIVE_NOTIFICATIONS);
        assertTrue(
                "Expected permission holding package "
                        + mSelfPackageName
                        + " to be in trusted list",
                newTrustedAppIds.contains(mSelfPackageName));
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testGetSmsOtpTrustedAppIds_cdmAssociation() throws Exception {
        try {
            associateCdm();
            Set<String> newTrustedAppIds =
                    callWithTrustedSmsReadPermissions(
                            () -> SmsManager.getSmsOtpTrustedPackages(mContext, null));
            assertTrue(
                    "Expected cdm association app to be in trusted list",
                    newTrustedAppIds.contains(mSelfPackageName));
        } finally {
            disassociateCdm();
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testGetSmsOtpTrustedAppIds_carrierPrivilegedAppTrusted() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                SubscriptionManager.getDefaultSubscriptionId(),
                () -> {
                    Set<String> newTrustedPackages =
                            callWithTrustedSmsReadPermissions(
                                    () -> SmsManager.getSmsOtpTrustedPackages(mContext, null));
                    assertTrue(
                            "Expected carrier privileged app to be in trusted list",
                            newTrustedPackages.contains(mSelfPackageName));
                });
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testGetSmsOtpTrustedAppIds_rolesTrusted() throws Exception {
        for (String roleName : sSmsOtpReadingRoles) {
            List<String> oldRoleHolders =
                    callWithShellPermissionIdentity(
                            () ->
                                    mRoleManager.getRoleHoldersAsUser(
                                            roleName, Process.myUserHandle()));
            try {
                addRoleHolder(roleName, mSelfPackageName);
                Set<String> newTrustedAppIds =
                        callWithTrustedSmsReadPermissions(
                                () -> SmsManager.getSmsOtpTrustedPackages(mContext, null));
                assertTrue(
                        "Expected " + roleName + " holder to be in trusted list",
                        newTrustedAppIds.contains(mSelfPackageName));
            } finally {
                removeRoleHolder(roleName, mSelfPackageName);
                for (String oldHolder : oldRoleHolders) {
                    addRoleHolder(roleName, oldHolder);
                }
            }
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testGetSmsOtpTrustedAppIds_appWithReadOtpSmsTrusted() throws Exception {
        try {
            setReadSmsOtpAppOp(AppOpsManager.MODE_ALLOWED);
            Set<String> newTrustedAppIds =
                    callWithTrustedSmsReadPermissions(
                            () -> SmsManager.getSmsOtpTrustedPackages(mContext, null));
            assertTrue(
                    "Expected app with "
                            + AppOpsManager.OPSTR_READ_OTP_SMS
                            + " app op to be in trusted list",
                    newTrustedAppIds.contains(mSelfPackageName));

        } finally {
            setReadSmsOtpAppOp(AppOpsManager.MODE_DEFAULT);
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testGetSmsOtpTrustedAppIds_standardAppNotIncluded() throws Exception {
        Set<String> trustedAppIds =
                callWithTrustedSmsReadPermissions(
                        () -> SmsManager.getSmsOtpTrustedPackages(mContext, null));
        assertFalse(
                "Expected standard app ID " + mSelfPackageName + " not to be in " + "trusted list",
                trustedAppIds.contains(mSelfPackageName));
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testIsAppTrustedForSmsOtp_systemApps() throws Exception {
        List<PackageInfo> systemPkgs =
                callWithShellPermissionIdentity(
                        () -> mPackageManager.getInstalledPackages(SYSTEM_APP_FLAGS));
        for (PackageInfo info : systemPkgs) {
            assertTrue(
                    "Expected system app " + info.packageName + " to be trusted",
                    callWithShellPermissionIdentity(
                            () ->
                                    SmsManager.isAppTrustedForSmsOtp(
                                            mContext, info.packageName, info.applicationInfo.uid)));
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testIsAppTrustedForSmsOtp_receiveSensitiveHoldingApps() throws Exception {
        assertTrue(
                "Expected permission holding app to be trusted",
                callWithTrustedSmsReadPermissions(
                        () ->
                                SmsManager.isAppTrustedForSmsOtp(
                                        mContext, mSelfPackageName, mSelfUid),
                        RECEIVE_SENSITIVE_NOTIFICATIONS));
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasDeviceOwner
    public void testIsAppTrustedForSmsOtp_trueIfDeviceManaged() throws Exception {
        assertTrue(
                "Expected isAppTrustedForSmsOtp to be true when device is managed",
                callWithTrustedSmsReadPermissions(
                        () ->
                                SmsManager.isAppTrustedForSmsOtp(
                                        mContext, mSelfPackageName, mSelfUid)));
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testIsAppTrustedForSmsOtp_cdmAssociation() throws Exception {
        try {
            associateCdm();
            assertTrue(
                    "Expected cdm association app to be trusted",
                    callWithTrustedSmsReadPermissions(
                            () ->
                                    SmsManager.isAppTrustedForSmsOtp(
                                            mContext, mSelfPackageName, mSelfUid)));
        } finally {
            disassociateCdm();
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testIsAppTrustedForSmsOtp_carrierPrivilegedAppTrusted() throws Exception {
        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_SUBSCRIPTION",
                mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));
        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                SubscriptionManager.getDefaultSubscriptionId(),
                () -> {
                    assertTrue(
                            "Expected carrier privileged app to be trusted",
                            callWithTrustedSmsReadPermissions(
                                    () ->
                                            SmsManager.isAppTrustedForSmsOtp(
                                                    mContext, mSelfPackageName, mSelfUid)));
                });
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testIsAppTrustedForSmsOtp_rolesTrusted() throws Exception {
        for (String roleName : sSmsOtpReadingRoles) {
            List<String> oldRoleHolders =
                    callWithShellPermissionIdentity(
                            () ->
                                    mRoleManager.getRoleHoldersAsUser(
                                            roleName, Process.myUserHandle()));
            try {
                addRoleHolder(roleName, mSelfPackageName);
                assertTrue(
                        "Expected " + roleName + " holder to be trusted",
                        callWithTrustedSmsReadPermissions(
                                () ->
                                        SmsManager.isAppTrustedForSmsOtp(
                                                mContext, mSelfPackageName, mSelfUid)));
            } finally {
                removeRoleHolder(roleName, mSelfPackageName);
                for (String oldHolder : oldRoleHolders) {
                    addRoleHolder(roleName, oldHolder);
                }
            }
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testIsAppTrustedForSmsOtp_appWithReadOtpSmsTrusted() throws Exception {
        try {
            setReadSmsOtpAppOp(AppOpsManager.MODE_ALLOWED);
            assertTrue(
                    "Expected app with "
                            + AppOpsManager.OPSTR_READ_OTP_SMS
                            + " app op to be trusted",
                    callWithTrustedSmsReadPermissions(
                            () ->
                                    SmsManager.isAppTrustedForSmsOtp(
                                            mContext, mSelfPackageName, mSelfUid)));

        } finally {
            setReadSmsOtpAppOp(AppOpsManager.MODE_DEFAULT);
        }
    }

    @Test
    @RequiresFlagsEnabled({FLAG_REDACT_OTP_SMS_API})
    @EnsureHasNoDeviceOwner
    public void testIsAppTrustedForSmsOtp_standardAppNotTrusted() throws Exception {
        assertFalse(
                "Expected a standard app to be untrusted",
                callWithTrustedSmsReadPermissions(
                        () ->
                                SmsManager.isAppTrustedForSmsOtp(
                                        mContext, mSelfPackageName, mSelfUid)));
    }

    protected ArrayList<String> divideMessage(String text) {
        return getSmsManager().divideMessage(text);
    }

    private android.telephony.SmsManager getSmsManager() {
        return android.telephony.SmsManager.getDefault();
    }

    protected void sendMultiPartTextMessage(String destAddr, ArrayList<String> parts,
            ArrayList<PendingIntent> sentIntents, ArrayList<PendingIntent> deliveryIntents,
            boolean addMessageId) {
        if (addMessageId) {
            long fakeMessageId = 1278;
            getSmsManager().sendMultipartTextMessage(destAddr, null, parts, sentIntents,
                    deliveryIntents, fakeMessageId);
        } else if (mContext.getOpPackageName() != null) {
            getSmsManager().sendMultipartTextMessage(destAddr, null, parts, sentIntents,
                    deliveryIntents, mContext.getOpPackageName(), mContext.getAttributionTag());
        } else {
            getSmsManager().sendMultipartTextMessage(destAddr, null, parts, sentIntents,
                    deliveryIntents);
        }
    }

    protected void sendDataMessage(String destAddr,short port, byte[] data, PendingIntent sentIntent, PendingIntent deliveredIntent) {
        getSmsManager().sendDataMessage(destAddr, null, port, data, sentIntent, deliveredIntent);
    }

    protected void sendTextMessage(String destAddr, String text, PendingIntent sentIntent,
            PendingIntent deliveredIntent) {
        getSmsManager().sendTextMessage(destAddr, null, text, sentIntent, deliveredIntent);
    }

    protected void sendTextMessageWithMessageId(String destAddr, String text,
            PendingIntent sentIntent, PendingIntent deliveredIntent, long messageId) {
        getSmsManager().sendTextMessage(destAddr, null, text, sentIntent, deliveredIntent,
                messageId);
    }

    private void blockNumber(String number) {
        mBlockedNumberUri = insertBlockedNumber(mContext, number);
        if (mBlockedNumberUri == null) {
            fail("Failed to insert into blocked number provider.");
        }
    }

    private void unblockNumber(Uri uri) {
        deleteBlockedNumber(mContext, uri);
    }

    private void setDefaultSmsApp(boolean setToSmsApp)
            throws Exception {
        String command = String.format(
                "appops set --user 0 %s WRITE_SMS %s",
                mContext.getPackageName(),
                setToSmsApp ? "allow" : "default");
        assertTrue("Setting default SMS app failed : " + setToSmsApp,
                executeShellCommand(command).isEmpty());
        mTestAppSetAsDefaultSmsApp = setToSmsApp;
    }

    private String executeShellCommand(String command)
            throws IOException {
        ParcelFileDescriptor pfd =
                getInstrumentation().getUiAutomation().executeShellCommand(command);
        BufferedReader br = null;
        try (InputStream in = new FileInputStream(pfd.getFileDescriptor());) {
            br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String str;
            StringBuilder out = new StringBuilder();
            while ((str = br.readLine()) != null) {
                out.append(str);
            }
            return out.toString();
        } finally {
            if (br != null) {
                br.close();
            }
        }
    }

    private static class SmsBroadcastReceiver extends BroadcastReceiver {
        private int mCalls;
        private int mExpectedCalls;
        private String mAction;
        private Object mLock;

        SmsBroadcastReceiver(String action) {
            mAction = action;
            reset();
            mLock = new Object();
        }

        void reset() {
            mExpectedCalls = Integer.MAX_VALUE;
            mCalls = 0;
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            if(mAction.equals(DATA_SMS_RECEIVED_ACTION)){
                StringBuilder sb = new StringBuilder();
                Bundle bundle = intent.getExtras();
                if (bundle != null) {
                    Object[] obj = (Object[]) bundle.get("pdus");
                    String format = bundle.getString("format");
                    SmsMessage[] message = new SmsMessage[obj.length];
                    for (int i = 0; i < obj.length; i++) {
                        message[i] = SmsMessage.createFromPdu((byte[]) obj[i], format);
                    }

                    for (SmsMessage currentMessage : message) {
                        byte[] binaryContent = currentMessage.getUserData();
                        String readableContent = new String(binaryContent);
                        sb.append(readableContent);
                    }
                }
                mReceivedDataSms = true;
                mReceivedText = sb.toString();
            }
            if (mAction.equals(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)) {
                sMessageId = intent.getLongExtra("messageId", 0L);
            }
            Log.i(
                    TAG,
                    "onReceive "
                            + intent.getAction()
                            + ", mAction "
                            + mAction
                            + ", mCalls "
                            + mCalls);
            if (intent.getAction().equals(mAction)) {
                synchronized (mLock) {
                    mCalls += 1;
                    mLock.notify();
                }
            }
        }

        public boolean verifyNoCalls(long timeout) throws InterruptedException {
            synchronized(mLock) {
                mLock.wait(timeout);
                return mCalls == 0;
            }
        }

        public boolean waitForCalls(int expectedCalls, long timeout) throws InterruptedException {
            synchronized(mLock) {
                mExpectedCalls = expectedCalls;
                long startTime = SystemClock.elapsedRealtime();

                while (mCalls < mExpectedCalls) {
                    long waitTime = timeout - (SystemClock.elapsedRealtime() - startTime);
                    if (waitTime > 0) {
                        mLock.wait(waitTime);
                    } else {
                        return false; // timed out
                    }
                }
                return true; // success
            }
        }
    }

    private static class MessageUpgradeBroadcastReceiver extends BroadcastReceiver {
        private CountDownLatch mLatch = new CountDownLatch(1);
        private final String mAction;
        private final AtomicInteger mUpgradeStatus = new AtomicInteger(-1);

        MessageUpgradeBroadcastReceiver(String action) {
            mAction = action;
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (mAction.equals(action)) {
                int status = intent.getIntExtra(EXTRA_UPGRADE_STATUS, -1);
                Log.i(TAG, "onReceive: " + action + ", status: " + status);
                mUpgradeStatus.set(status);
                mLatch.countDown();
            }
        }

        private boolean waitForUpgrade(long timeoutMs) {
            try {
                return mLatch.await(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Log.e(TAG, "Interrupted while waiting for upgrade", e);
                return false;
            }
        }

        private void reset() {
            mLatch = new CountDownLatch(1);
        }
    }

    /**
     * Adopts shell permission identity
     */
    private static void adoptShellIdentity() {
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity();
    }

    /**
     * Drop shell permission identity
     */
    private static void dropShellIdentity() {
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .dropShellPermissionIdentity();
    }

    private void associateCdm() {
        if (android.companion.Flags.cmdOptions()) {
            runShellCommand(
                    "cmd companiondevice associate %s %s --mac-address 00:00:00:00:00:AA",
                    Process.myUserHandle().getIdentifier(), mContext.getPackageName());
        } else {
            runShellCommand(
                    "cmd companiondevice associate %s %s 00:00:00:00:00:AA",
                    Process.myUserHandle().getIdentifier(), mContext.getPackageName());
        }
    }

    private void disassociateCdm() {
        if (android.companion.Flags.cmdOptions()) {
            runShellCommand(
                    "cmd companiondevice disassociate %s %s --mac-address 00:00:00:00:00:AA",
                    Process.myUserHandle().getIdentifier(), mContext.getPackageName());
        } else {
            runShellCommand(
                    "cmd companiondevice disassociate %s %s 00:00:00:00:00:AA",
                    Process.myUserHandle().getIdentifier(), mContext.getPackageName());
        }
    }

    @SuppressLint("MissingPermission")
    private void addRoleHolder(String roleName, String packageName) throws Exception {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        runWithShellPermissionIdentity(() ->
            mRoleManager.addRoleHolderAsUser(
                roleName,
                packageName,
                0,
                android.os.Process.myUserHandle(),
                getContext().getMainExecutor(),
                success -> future.complete(success)));
        boolean success = future.get();
        assertTrue("Failed to set role " + roleName + " to " + packageName, success);
    }

    private void setReadSmsOtpAppOp(int mode) {
        runWithShellPermissionIdentity(
                () -> mAppOpsManager.setUidMode(AppOpsManager.OP_READ_OTP_SMS, mSelfUid, mode));
        int newMode =
                mAppOpsManager.checkOpNoThrow(
                        AppOpsManager.OPSTR_READ_OTP_SMS, mSelfUid, mSelfPackageName);
        assertEquals("Expected mode to be " + mode + ", was " + newMode, mode, newMode);
    }

    @SuppressLint("MissingPermission")
    private void removeRoleHolder(String roleName, String packageName) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        runWithShellPermissionIdentity(
                () ->
                        mRoleManager.removeRoleHolderAsUser(
                                roleName,
                                packageName,
                                0,
                                Process.myUserHandle(),
                                getContext().getMainExecutor(),
                                success -> {
                                    assertTrue(
                                            "Failed to remove role holder "
                                                    + packageName
                                                    + " from "
                                                    + roleName,
                                            success);
                                    latch.countDown();
                                }));
        latch.await();
    }

    private <T> T callWithTrustedSmsReadPermissions(
            @NonNull Callable<T> callable, String... additionalPermissions) throws Exception {
        List<String> permissions = new ArrayList<>();
        permissions.addAll(TRUSTED_SMS_PERMISSIONS);
        permissions.addAll(Arrays.asList(additionalPermissions));
        return callWithShellPermissionIdentity(callable, permissions.toArray(new String[0]));
    }
}
