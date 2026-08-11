/*
 * Copyright (C) 2020 The Android Open Source Project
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
package android.quickaccesswallet.cts;

import static android.Manifest.permission.INTERACT_ACROSS_USERS_FULL;
import static android.Manifest.permission.MANAGE_DEFAULT_APPLICATIONS;
import static android.Manifest.permission.MANAGE_ROLE_HOLDERS;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.app.PendingIntent;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.quickaccesswallet.NoPermissionQuickAccessWalletService;
import android.quickaccesswallet.QuickAccessWalletActivity;
import android.quickaccesswallet.QuickAccessWalletDelegateTargetActivityService;
import android.quickaccesswallet.QuickAccessWalletSettingsActivity;
import android.quickaccesswallet.TestHostApduService;
import android.quickaccesswallet.TestQuickAccessWalletService;
import android.service.quickaccesswallet.Flags;
import android.service.quickaccesswallet.GetWalletCardsError;
import android.service.quickaccesswallet.GetWalletCardsRequest;
import android.service.quickaccesswallet.GetWalletCardsResponse;
import android.service.quickaccesswallet.QuickAccessWalletClient;
import android.service.quickaccesswallet.QuickAccessWalletClient.GesturePendingIntentCallback;
import android.service.quickaccesswallet.QuickAccessWalletClient.WalletPendingIntentCallback;
import android.service.quickaccesswallet.QuickAccessWalletClient.WalletServiceEventListener;
import android.service.quickaccesswallet.QuickAccessWalletService;
import android.service.quickaccesswallet.SelectWalletCardRequest;
import android.service.quickaccesswallet.WalletCard;
import android.service.quickaccesswallet.WalletServiceEvent;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.UserSettings;

import com.google.common.util.concurrent.MoreExecutors;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Tests parceling of the {@link WalletCard} */
@RunWith(AndroidJUnit4.class)
@AppModeFull
public class QuickAccessWalletClientTest {

    private static final String TAG = "QuickAccessWalletClientTest";
    private static final Duration TIMEOUT_DEFAULT = Duration.ofSeconds(5);
    private static final Duration TIMEOUT_SHORT = Duration.ofSeconds(1);
    private static final Duration TIMEOUT_ROLE_CHANGE = Duration.ofSeconds(2);
    private static final Duration TIMEOUT_NEGATIVE_CHECK = Duration.ofMillis(250);
    private static final String SETTING_KEY = "lockscreen_show_wallet";
    private static String NFC_PAYMENT_DEFAULT_COMPONENT = "nfc_payment_default_component";

    private static final GetWalletCardsRequest GET_WALLET_CARDS_REQUEST =
            new GetWalletCardsRequest(700, 440, 64, 5);

    private static final String SETTING_DISABLED = "0";
    private static final String SETTING_ENABLED = "1";

    private static final int DOUBLE_TAP_POWER_MODE_CONFIG_GESTURE_DISABLED = 0;
    private static final int DOUBLE_TAP_POWER_MODE_CONFIG_ONLY_CAMERA = 1;
    private static final int DOUBLE_TAP_POWER_MODE_CONFIG_MULTI_TARGET = 2;
    private static final String DOUBLE_TAP_POWER_SETTING_GESTURE_KEY =
            "double_tap_power_button_gesture_enabled";
    private static final String DOUBLE_TAP_POWER_SETTING_GESTURE_DISABLED = "0";
    private static final String DOUBLE_TAP_POWER_SETTING_GESTURE_ENABLED = "1";
    private static final String DOUBLE_TAP_POWER_SETTING_ACTION_KEY =
            "double_tap_power_button_gesture";
    private static final String DOUBLE_TAP_POWER_SETTING_LAUNCH_CAMERA = "0";
    private static final String DOUBLE_TAP_POWER_SETTING_LAUNCH_WALLET = "1";

    private final Context mContext =
            InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final UserSettings mUserSettings = new UserSettings(mContext);

    private String mDefaultPaymentApp;
    @Nullable private String mDefaultWalletRoleHolder;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setUp() throws Exception {
        // Backup current default payment app and wallet role holder.
        mDefaultPaymentApp = mUserSettings.get(NFC_PAYMENT_DEFAULT_COMPONENT);
        mDefaultWalletRoleHolder = getDefaultWalletRoleHolder();

        // Set up test state with default wallet role holder or fallback to default payment app.
        ComponentName component =
                ComponentName.createRelative(mContext, TestHostApduService.class.getName());
        if (!setDefaultWalletRoleHolder(component.getPackageName())) {
            mUserSettings.syncSet(NFC_PAYMENT_DEFAULT_COMPONENT, component.flattenToString());
        }

        // Reset service fields and adopt shell permissions for test execution.
        TestQuickAccessWalletService.resetStaticFields();
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(MANAGE_ROLE_HOLDERS);
    }

    @After
    public void tearDown() throws Exception {
        // Restore default wallet role holder.
        List<Exception> suppressedExceptions = new ArrayList<>();
        try {
            setDefaultWalletRoleHolder(mDefaultWalletRoleHolder);
        } catch (Exception e) {
            Log.w(TAG, "Failed to restore default wallet role holder", e);
            suppressedExceptions.add(e);
        }

        // Restore default payment app.
        try {
            mUserSettings.syncSet(NFC_PAYMENT_DEFAULT_COMPONENT, mDefaultPaymentApp);
        } catch (Exception e) {
            Log.w(TAG, "Failed to restore default payment app", e);
            suppressedExceptions.add(e);
        }

        // Restore all services to default state.
        setServiceState(
                TestQuickAccessWalletService.class, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT);
        setServiceState(
                NoPermissionQuickAccessWalletService.class,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT);
        setServiceState(
                QuickAccessWalletDelegateTargetActivityService.class,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT);
        TestQuickAccessWalletService.resetStaticFields();

        // Clean up permissions.
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();

        if (!suppressedExceptions.isEmpty()) {
            Exception teardownException = new Exception("Test teardown failed or was interrupted");
            for (Exception exception : suppressedExceptions) {
                if (exception instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                teardownException.addSuppressed(exception);
            }
            throw teardownException;
        }
    }

    @Test
    public void testIsWalletServiceAvailable_returnsFalseIfNoServiceAvailable() {
        setServiceState(TestQuickAccessWalletService.class,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED);

        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);
        assertThat(client.isWalletServiceAvailable()).isFalse();
    }

    @Test
    public void testIsWalletServiceAvailable_returnsFalseIfNoRoleHolder()
            throws InterruptedException {
        assumeTrue(setDefaultWalletRoleHolder(null));

        // setDefaultWalletHolder screws this up from when it gets done in setUp()
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(MANAGE_ROLE_HOLDERS);

        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);
        assertThat(client.isWalletServiceAvailable()).isFalse();
    }

    @Test
    public void testIsWalletFeatureAvailableWhenDeviceLocked_checksSecureSettings() {
        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);
        String showCardsAndPasses =
                mUserSettings.get(Settings.Secure.POWER_MENU_LOCKED_SHOW_CONTENT);

        try {
            mUserSettings.syncSet(SETTING_KEY, SETTING_ENABLED);
            assertThat(client.isWalletFeatureAvailableWhenDeviceLocked()).isTrue();

            mUserSettings.syncSet(SETTING_KEY, SETTING_DISABLED);
            assertThat(client.isWalletFeatureAvailableWhenDeviceLocked()).isFalse();
        } finally {
            // return setting to original value
            mUserSettings.syncSet(SETTING_KEY, showCardsAndPasses);
        }
    }

    @Test
    public void testGetWalletPendingIntent_serviceWithOverride_notNull_ableToSend()
            throws Exception {
        setServiceState(QuickAccessWalletDelegateTargetActivityService.class,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        setServiceState(TestQuickAccessWalletService.class,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED);

        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);

        TestPendingIntentListener testPendingIntentListener = new TestPendingIntentListener();

        client.getWalletPendingIntent(mContext.getMainExecutor(), testPendingIntentListener);
        testPendingIntentListener.await(TIMEOUT_DEFAULT);
        assertThat(testPendingIntentListener.mPendingIntent).isNotNull();

        TestPendingIntentSentListener intentSentListener = new TestPendingIntentSentListener();

        testPendingIntentListener.mPendingIntent.send(0, intentSentListener,
                new Handler(Looper.getMainLooper()));

        intentSentListener.await(TIMEOUT_DEFAULT);

        String targetActivityPackage = "android.sample.quickaccesswallet.app";
        String targetActivityComponent =
                targetActivityPackage + ".QuickAccessWalletDelegateTargetActivity";

        assertThat(intentSentListener.mIntent).isNotNull();
        assertThat(intentSentListener.mIntent.getComponent())
                .isEqualTo(new ComponentName(targetActivityPackage, targetActivityComponent));
    }

    @Test
    public void testGetWalletPendingIntent_serviceWithNoOverride_isNull() throws Exception {
        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);

        TestPendingIntentListener testPendingIntentListener = new TestPendingIntentListener();

        client.getWalletPendingIntent(mContext.getMainExecutor(), testPendingIntentListener);
        testPendingIntentListener.await(TIMEOUT_DEFAULT);
        assertThat(testPendingIntentListener.mPendingIntent).isNull();
    }

    @Test
    @ApiTest(apis = {"android.service.quickaccesswallet.QuickAccessWalletService"
            + "#getGestureTargetActivityPendingIntent"})
    @RequiresFlagsEnabled(Flags.FLAG_LAUNCH_WALLET_OPTION_ON_POWER_DOUBLE_TAP)
    public void testGetGestureTargetActivityPendingIntent_serviceWithOverride_notNull_ableToSend()
            throws Exception {
        setServiceState(
                QuickAccessWalletDelegateTargetActivityService.class,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        setServiceState(
                TestQuickAccessWalletService.class,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED);

        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);

        TestPendingIntentListener testPendingIntentListener = new TestPendingIntentListener();

        client.getGestureTargetActivityPendingIntent(
                mContext.getMainExecutor(), testPendingIntentListener);
        testPendingIntentListener.await(TIMEOUT_DEFAULT);
        assertThat(testPendingIntentListener.mGesturePendingIntent).isNotNull();

        TestPendingIntentSentListener intentSentListener = new TestPendingIntentSentListener();

        testPendingIntentListener.mGesturePendingIntent.send(
                0, intentSentListener, new Handler(Looper.getMainLooper()));

        intentSentListener.await(TIMEOUT_DEFAULT);

        String targetActivityPackage = "android.sample.quickaccesswallet.app";
        String targetActivityComponent =
                targetActivityPackage + ".QuickAccessWalletDelegateTargetActivity";

        assertThat(intentSentListener.mIntent).isNotNull();
        assertThat(intentSentListener.mIntent.getComponent())
                .isEqualTo(new ComponentName(targetActivityPackage, targetActivityComponent));
    }

    @Test
    @ApiTest(apis = {"android.service.quickaccesswallet.QuickAccessWalletService"
            + "#getGestureTargetActivityPendingIntent"})
    @RequiresFlagsEnabled(Flags.FLAG_LAUNCH_WALLET_OPTION_ON_POWER_DOUBLE_TAP)
    public void testGetGestureTargetActivityPendingIntent_serviceWithNoOverride_isNull()
            throws Exception {
        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);

        TestPendingIntentListener testPendingIntentListener = new TestPendingIntentListener();

        client.getGestureTargetActivityPendingIntent(
                mContext.getMainExecutor(), testPendingIntentListener);
        testPendingIntentListener.await(TIMEOUT_DEFAULT);
        assertThat(testPendingIntentListener.mGesturePendingIntent).isNull();
    }

    @Test
    public void testGetWalletCards_success() throws Exception {
        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);
        assertThat(client.isWalletServiceAvailable()).isTrue();
        TestCallback callback = new TestCallback();

        client.getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mResponse).isNotNull();
        assertThat(callback.mResponse.getWalletCards()).hasSize(1);
        assertThat(callback.mError).isNull();
    }

    @Test
    public void testGetWalletCards_failsIfNoServiceAvailable() throws Exception {
        setServiceState(TestQuickAccessWalletService.class,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED);
        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);
        assertThat(client.isWalletServiceAvailable()).isFalse();
        TestCallback callback = new TestCallback();

        client.getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mResponse).isNull();
        assertThat(callback.mError).isNotNull();
    }

    @Test
    public void testGetWalletCards_failsIfServiceDoesNotRequirePermission() throws Exception {
        setServiceState(NoPermissionQuickAccessWalletService.class,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        setServiceState(TestQuickAccessWalletService.class,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED);
        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);
        assertThat(client.isWalletServiceAvailable()).isFalse();
        TestCallback callback = new TestCallback();

        client.getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mResponse).isNull();
        assertThat(callback.mError).isNotNull();
    }

    @Test
    public void testGetWalletCards_invalidCard_nullId_fails() throws Exception {
        TestQuickAccessWalletService.setSingleCardProvider(
                () ->
                        new WalletCard.Builder(
                                        null, createCardImage(), "Card", createPendingIntent())
                                .build());
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mError).isNotNull();
    }

    @Test
    public void testGetWalletCards_invalidCard_nullImage_fails() throws Exception {
        TestQuickAccessWalletService.setSingleCardProvider(
                () ->
                        new WalletCard.Builder("cardId", null, "Card", createPendingIntent())
                                .build());
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mError).isNotNull();
    }

    @Test
    public void testGetWalletCards_invalidCard_nullContentDesc_fails() throws Exception {
        TestQuickAccessWalletService.setSingleCardProvider(
                () ->
                        new WalletCard.Builder(
                                        "cardId", createCardImage(), null, createPendingIntent())
                                .build());
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);
        callback.await(TIMEOUT_DEFAULT);

        assertThat(callback.mError).isNotNull();
    }

    @Test
    public void testGetWalletCards_invalidCard_nullPendingIntent_fails() throws Exception {
        TestQuickAccessWalletService.setSingleCardProvider(
                () -> new WalletCard.Builder("cardId", createCardImage(), "card", null).build());
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mError).isNotNull();
    }

    @Test
    public void testGetWalletCards_invalidResponse_tooManyCards_fails() throws Exception {
        TestQuickAccessWalletService.setCardsProvider(
                () -> {
                    WalletCard card = createStandardWalletCardBuilder().build();
                    return Collections.nCopies(7, card);
                },
                0);
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mError).isNotNull();
    }

    @Test
    public void testGetWalletCards_zeroCards_isAllowed() throws Exception {
        TestQuickAccessWalletService.setCardsProvider(Collections::emptyList, 0);
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mResponse).isNotNull();
    }

    @Test
    public void testGetWalletCards_invalidResponse_nullCards_fails() throws Exception {
        TestQuickAccessWalletService.setCardsProvider(() -> null, 0);
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mError).isNotNull();
    }

    @Test
    public void testGetWalletCards_invalidResponse_negativeIndex_fails() throws Exception {
        TestQuickAccessWalletService.setCardsProvider(
                () -> {
                    WalletCard card = createStandardWalletCardBuilder().build();
                    return Collections.nCopies(3, card);
                },
                -1);
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mError).isNotNull();
    }

    @Test
    public void testGetWalletCards_invalidResponse_indexOutOfBounds_fails() throws Exception {
        TestQuickAccessWalletService.setCardsProvider(
                () -> {
                    WalletCard card = createStandardWalletCardBuilder().build();
                    return Collections.nCopies(3, card);
                },
                3);
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);
        callback.await(TIMEOUT_DEFAULT);

        assertThat(callback.mError).isNotNull();
    }

    @Test
    public void testGetWalletCards_locationFeatureEnabled_includesLocations() throws Exception {
        assumeTrue(
                mContext.getPackageManager()
                        .hasSystemFeature(
                                PackageManager.FEATURE_WALLET_LOCATION_BASED_SUGGESTIONS));
        TestQuickAccessWalletService.setSingleCardProvider(
                () ->
                        createStandardWalletCardBuilder()
                                .setCardLocations(List.of(new Location("test")))
                                .build());
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mResponse).isNotNull();
        assertThat(callback.mResponse.getWalletCards()).hasSize(1);
        assertThat(callback.mResponse.getWalletCards().get(0).getCardLocations()).hasSize(1);
    }

    @Test
    public void testGetWalletCards_locationFeatureDisabled_excludesLocations() throws Exception {
        assumeFalse(
                mContext.getPackageManager()
                        .hasSystemFeature(
                                PackageManager.FEATURE_WALLET_LOCATION_BASED_SUGGESTIONS));
        TestQuickAccessWalletService.setSingleCardProvider(
                () ->
                        createStandardWalletCardBuilder()
                                .setCardLocations(List.of(new Location("test")))
                                .build());
        TestCallback callback = new TestCallback();

        QuickAccessWalletClient.create(mContext).getWalletCards(GET_WALLET_CARDS_REQUEST, callback);

        callback.await(TIMEOUT_DEFAULT);
        assertThat(callback.mResponse).isNotNull();
        assertThat(callback.mResponse.getWalletCards()).hasSize(1);
        assertThat(callback.mResponse.getWalletCards().get(0).getCardLocations()).isEmpty();
    }

    @Test
    public void testSelectWalletCard_success() throws Exception {
        TestQuickAccessWalletService.setExpectedRequestCount(1);
        QuickAccessWalletClient.create(mContext)
                .selectWalletCard(new SelectWalletCardRequest("card1"));
        TestQuickAccessWalletService.awaitRequests(TIMEOUT_DEFAULT);

        List<SelectWalletCardRequest> selectRequests =
                TestQuickAccessWalletService.getSelectRequests();

        assertThat(selectRequests).hasSize(1);
        assertThat(selectRequests.get(0).getCardId()).isEqualTo("card1");
    }

    @Test
    public void testNotifyWalletDismissed_success() throws Exception {
        assertThat(TestQuickAccessWalletService.isWalletDismissed()).isFalse();
        TestQuickAccessWalletService.setExpectedRequestCount(1);

        QuickAccessWalletClient.create(mContext).notifyWalletDismissed();
        TestQuickAccessWalletService.awaitRequests(TIMEOUT_DEFAULT);

        assertThat(TestQuickAccessWalletService.isWalletDismissed()).isTrue();
    }

    @Test
    public void testAddListener_sendEvent_success() throws Exception {
        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);
        TestEventListener listener = new TestEventListener();
        TestQuickAccessWalletService.setExpectedRequestCount(1);
        client.addWalletServiceEventListener(listener);
        // TODO(b/544558013): Use the asserting await method to prevent silent timeouts.
        TestQuickAccessWalletService.awaitRequestsWithoutAssert(TIMEOUT_SHORT);

        TestQuickAccessWalletService.sendEvent(
                new WalletServiceEvent(WalletServiceEvent.TYPE_NFC_PAYMENT_STARTED));
        listener.await(TIMEOUT_DEFAULT);

        assertThat(listener.mEvents).hasSize(1);
    }

    @Test
    public void testRemoveListener_sendEvent_shouldNotBeDelivered() throws InterruptedException {
        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);
        TestEventListener listener = new TestEventListener();
        client.addWalletServiceEventListener(listener);

        // getWalletCards acts as a barrier to ensure that the
        // addWalletServiceEventListener call, which precedes it, has been processed.
        TestCallback callback1 = new TestCallback();
        client.getWalletCards(GET_WALLET_CARDS_REQUEST, callback1);
        callback1.await(TIMEOUT_DEFAULT);

        client.removeWalletServiceEventListener(listener);

        // getWalletCards acts as a barrier to ensure that the
        // removeWalletServiceEventListener call, which precedes it, has been processed.
        TestCallback callback2 = new TestCallback();
        client.getWalletCards(GET_WALLET_CARDS_REQUEST, callback2);
        callback2.await(TIMEOUT_DEFAULT);

        TestQuickAccessWalletService.sendEvent(
                new WalletServiceEvent(WalletServiceEvent.TYPE_NFC_PAYMENT_STARTED));
        assertThat(listener.awaitWithoutAssert(TIMEOUT_NEGATIVE_CHECK)).isFalse();

        assertThat(listener.mEvents).hasSize(0);
    }

    @Test
    public void testDisconnect_shouldClearListenersAndDisconnect() throws Exception {
        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);
        TestQuickAccessWalletService.setExpectedBindCount(1);
        TestQuickAccessWalletService.setExpectedUnbindCount(1);

        client.getWalletCards(GET_WALLET_CARDS_REQUEST, new TestCallback());

        // TODO(b/544558013): Use the asserting await method to prevent silent timeouts.
        TestQuickAccessWalletService.awaitBindingWithoutAssert(TIMEOUT_DEFAULT);
        client.disconnect();
        TestQuickAccessWalletService.awaitUnbindingWithoutAssert(TIMEOUT_DEFAULT);
    }

    @Test
    public void testConnect_disconnect_reconnect_shouldWork() throws Exception {
        QuickAccessWalletClient client = QuickAccessWalletClient.create(mContext);

        TestCallback callback = new TestCallback();
        client.getWalletCards(GET_WALLET_CARDS_REQUEST, callback);
        callback.await(TIMEOUT_DEFAULT);

        TestQuickAccessWalletService.setExpectedUnbindCount(1);
        client.disconnect();
        // TODO(b/544558013): Use the asserting await method to prevent silent timeouts.
        TestQuickAccessWalletService.awaitUnbindingWithoutAssert(TIMEOUT_DEFAULT);

        TestCallback callback2 = new TestCallback();
        client.getWalletCards(GET_WALLET_CARDS_REQUEST, callback2);
        callback2.await(TIMEOUT_DEFAULT);

        assertThat(callback.mResponse).isNotNull();
        assertThat(callback2.mResponse).isNotNull();
    }

    @Test
    public void testCreateWalletIntent_parsesXmlAndUsesCorrectIntentAction() {
        Intent walletIntent = QuickAccessWalletClient.create(mContext).createWalletIntent();
        assertThat(walletIntent).isNotNull();
        assertThat(walletIntent.getAction()).isEqualTo(QuickAccessWalletService.ACTION_VIEW_WALLET);
        ComponentName expectedComponent = ComponentName.createRelative(mContext,
                QuickAccessWalletActivity.class.getName());
        assertThat(walletIntent.getComponent()).isEqualTo(expectedComponent);
    }

    @Test
    public void testCreateWalletSettingsIntent_usesSettingsActionToFindAppropriateActivity() {
        Intent settingsIntent =
                QuickAccessWalletClient.create(mContext).createWalletSettingsIntent();
        assertThat(settingsIntent).isNotNull();
        assertThat(settingsIntent.getAction()).isEqualTo(
                QuickAccessWalletService.ACTION_VIEW_WALLET_SETTINGS);
        ComponentName expectedComponent = ComponentName.createRelative(mContext,
                QuickAccessWalletSettingsActivity.class.getName());
        assertThat(settingsIntent.getComponent()).isEqualTo(expectedComponent);
    }

    /**
     * Validates system and user settings for the double-tap power button gesture, preventing
     * applications' reflection-based queries from failing due to OEM modifications.
     */
    @Test
    public void testDoubleTapPowerGesture_validConfigsAndSettings() {
        assertThat(
                        Resources.getSystem()
                                .getInteger(
                                        Resources.getSystem()
                                                .getIdentifier(
                                                        "config_doubleTapPowerGestureMode",
                                                        "integer",
                                                        "android")))
                .isAnyOf(
                        DOUBLE_TAP_POWER_MODE_CONFIG_GESTURE_DISABLED,
                        DOUBLE_TAP_POWER_MODE_CONFIG_ONLY_CAMERA,
                        DOUBLE_TAP_POWER_MODE_CONFIG_MULTI_TARGET);
        // The default multi-target gesture actions are defined as follows:
        // 0 -> launch camera, 1 -> launch wallet, >= 2 -> undefined.
        assertThat(
                        Resources.getSystem()
                                .getInteger(
                                        Resources.getSystem()
                                                .getIdentifier(
                                                        "config_doubleTapPowerGesture"
                                                                + "MultiTargetDefaultAction",
                                                        "integer",
                                                        "android")))
                .isAtLeast(0);
        // The write-then-assert approach is more robust for validating setting keys and values.
        // This method prevents failures in normal cases where the setting is null because the
        // user has not yet interacted with it.
        String doubleTapPowerSettingGestureState =
                mUserSettings.get(DOUBLE_TAP_POWER_SETTING_GESTURE_KEY);
        try {
            mUserSettings.syncSet(
                    DOUBLE_TAP_POWER_SETTING_GESTURE_KEY,
                    DOUBLE_TAP_POWER_SETTING_GESTURE_DISABLED);
            assertThat(mUserSettings.get(DOUBLE_TAP_POWER_SETTING_GESTURE_KEY))
                    .isEqualTo(DOUBLE_TAP_POWER_SETTING_GESTURE_DISABLED);
            mUserSettings.syncSet(
                    DOUBLE_TAP_POWER_SETTING_GESTURE_KEY, DOUBLE_TAP_POWER_SETTING_GESTURE_ENABLED);
            assertThat(mUserSettings.get(DOUBLE_TAP_POWER_SETTING_GESTURE_KEY))
                    .isEqualTo(DOUBLE_TAP_POWER_SETTING_GESTURE_ENABLED);
        } finally {
            mUserSettings.syncSet(
                    DOUBLE_TAP_POWER_SETTING_GESTURE_KEY, doubleTapPowerSettingGestureState);
        }
        String doubleTapPowerSettingActionState =
                mUserSettings.get(DOUBLE_TAP_POWER_SETTING_ACTION_KEY);
        try {
            mUserSettings.syncSet(
                    DOUBLE_TAP_POWER_SETTING_ACTION_KEY, DOUBLE_TAP_POWER_SETTING_LAUNCH_CAMERA);
            assertThat(mUserSettings.get(DOUBLE_TAP_POWER_SETTING_ACTION_KEY))
                    .isEqualTo(DOUBLE_TAP_POWER_SETTING_LAUNCH_CAMERA);
            mUserSettings.syncSet(
                    DOUBLE_TAP_POWER_SETTING_ACTION_KEY, DOUBLE_TAP_POWER_SETTING_LAUNCH_WALLET);
            assertThat(mUserSettings.get(DOUBLE_TAP_POWER_SETTING_ACTION_KEY))
                    .isEqualTo(DOUBLE_TAP_POWER_SETTING_LAUNCH_WALLET);
        } finally {
            mUserSettings.syncSet(
                    DOUBLE_TAP_POWER_SETTING_ACTION_KEY, doubleTapPowerSettingActionState);
        }
    }

    private void setServiceState(
            Class<? extends QuickAccessWalletService> cls, int state) {
        ComponentName componentName = ComponentName.createRelative(mContext, cls.getName());
        mContext.getPackageManager().setComponentEnabledSetting(
                componentName, state, PackageManager.DONT_KILL_APP);
    }

    private Icon createCardImage() {
        Bitmap bitmap = Bitmap.createBitmap(
                GET_WALLET_CARDS_REQUEST.getCardWidthPx(),
                GET_WALLET_CARDS_REQUEST.getCardHeightPx(),
                Bitmap.Config.ARGB_8888);
        return Icon.createWithBitmap(bitmap.copy(Bitmap.Config.HARDWARE, false));
    }

    private PendingIntent createPendingIntent() {
        Intent intent = new Intent(mContext, QuickAccessWalletActivity.class);
        return PendingIntent.getActivity(mContext, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    private WalletCard.Builder createStandardWalletCardBuilder() {
        return new WalletCard.Builder("cardId", createCardImage(), "card", createPendingIntent());
    }

    private abstract static class BaseLatchCallback {
        final CountDownLatch mLatch;

        BaseLatchCallback() {
            mLatch = new CountDownLatch(1);
        }

        /** Waits until the callback latch counts down to zero, or until the timeout expires. */
        void await(Duration duration) throws InterruptedException {
            assertWithMessage("Timeout waiting for callback")
                    .that(mLatch.await(duration.toMillis(), TimeUnit.MILLISECONDS))
                    .isTrue();
        }

        /**
         * Waits until the callback latch counts down to zero, or until the timeout expires, without
         * asserting that the latch counted down.
         *
         * @return {@code true} if the count reached zero and {@code false} if the waiting time
         *     elapsed before the count reached zero.
         */
        boolean awaitWithoutAssert(Duration duration) throws InterruptedException {
            return mLatch.await(duration.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private static class TestCallback extends BaseLatchCallback
            implements QuickAccessWalletClient.OnWalletCardsRetrievedCallback {

        private GetWalletCardsResponse mResponse;
        private GetWalletCardsError mError;

        @Override
        public void onWalletCardsRetrieved(GetWalletCardsResponse response) {
            mResponse = response;
            mLatch.countDown();
        }

        @Override
        public void onWalletCardRetrievalError(GetWalletCardsError error) {
            mError = error;
            mLatch.countDown();
        }
    }

    private static class TestEventListener extends BaseLatchCallback
            implements WalletServiceEventListener {

        private final List<WalletServiceEvent> mEvents = new ArrayList<>();

        @Override
        public void onWalletServiceEvent(WalletServiceEvent event) {
            mEvents.add(event);
            mLatch.countDown();
        }
    }

    private static class TestPendingIntentListener extends BaseLatchCallback
            implements WalletPendingIntentCallback, GesturePendingIntentCallback {

        private PendingIntent mPendingIntent;
        private PendingIntent mGesturePendingIntent;

        @Override
        public void onWalletPendingIntentRetrieved(@Nullable PendingIntent walletPendingIntent) {
            mPendingIntent = walletPendingIntent;
            mLatch.countDown();
        }

        @Override
        public void onGesturePendingIntentRetrieved(@Nullable PendingIntent walletPendingIntent) {
            mGesturePendingIntent = walletPendingIntent;
            mLatch.countDown();
        }
    }

    private static class TestPendingIntentSentListener extends BaseLatchCallback
            implements PendingIntent.OnFinished {

        private Intent mIntent;

        @Override
        public void onSendFinished(
                PendingIntent pendingIntent,
                Intent intent,
                int resultCode,
                String resultData,
                Bundle resultExtras) {
            mIntent = intent;
            mLatch.countDown();
        }
    }

    @Nullable
    private String getDefaultWalletRoleHolder() {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        MANAGE_DEFAULT_APPLICATIONS,
                        INTERACT_ACROSS_USERS_FULL,
                        MANAGE_ROLE_HOLDERS);
        try {
            RoleManager roleManager = mContext.getSystemService(RoleManager.class);
            if (roleManager == null || !roleManager.isRoleAvailable(RoleManager.ROLE_WALLET)) {
                return null;
            }
            List<String> holders = roleManager.getRoleHolders(RoleManager.ROLE_WALLET);
            return holders.isEmpty() ? null : holders.get(0);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to get default wallet role holder", e);
            return null;
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    private boolean setDefaultWalletRoleHolder(@Nullable String packageName)
            throws InterruptedException {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        MANAGE_DEFAULT_APPLICATIONS,
                        INTERACT_ACROSS_USERS_FULL,
                        MANAGE_ROLE_HOLDERS);
        try {
            RoleManager roleManager = mContext.getSystemService(RoleManager.class);
            if (roleManager == null || !roleManager.isRoleAvailable(RoleManager.ROLE_WALLET)) {
                return false;
            }
            CountDownLatch countDownLatch = new CountDownLatch(1);
            AtomicReference<Boolean> result = new AtomicReference<>(false);
            roleManager.setRoleFallbackEnabled(RoleManager.ROLE_WALLET, false);
            roleManager.setDefaultApplication(
                    RoleManager.ROLE_WALLET,
                    packageName,
                    0,
                    MoreExecutors.directExecutor(),
                    aBoolean -> {
                        result.set(aBoolean);
                        countDownLatch.countDown();
                    });
            countDownLatch.await(TIMEOUT_ROLE_CHANGE.toMillis(), TimeUnit.MILLISECONDS);
            return result.get();
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to set default wallet role holder", e);
            return false;
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }
}
