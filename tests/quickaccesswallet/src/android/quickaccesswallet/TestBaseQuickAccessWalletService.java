/*
 * Copyright (C) 2023 The Android Open Source Project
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

package android.quickaccesswallet;

import static com.google.common.truth.Truth.assertWithMessage;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.IBinder;
import android.service.quickaccesswallet.GetWalletCardsCallback;
import android.service.quickaccesswallet.GetWalletCardsError;
import android.service.quickaccesswallet.GetWalletCardsRequest;
import android.service.quickaccesswallet.GetWalletCardsResponse;
import android.service.quickaccesswallet.QuickAccessWalletService;
import android.service.quickaccesswallet.SelectWalletCardRequest;
import android.service.quickaccesswallet.WalletCard;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Extends {@link QuickAccessWalletService} to allow for a different manifest configuration. */
public class TestBaseQuickAccessWalletService extends QuickAccessWalletService {
    private static final String TAG = "QAWalletServiceBase";

    private static GetWalletCardsError sWalletCardsError;
    // Use a dynamic provider (Supplier) to return a fresh response instance on
    // each request. This avoids issues in CTS tests where a shared static
    // response might contain hardware bitmaps that are mutated or recycled,
    // matching production behavior where the service creates fresh cards.
    private static Supplier<GetWalletCardsResponse> sWalletCardsResponseProvider;
    private static boolean sWalletDismissed;
    private static List<SelectWalletCardRequest> sSelectWalletCardRequests = new ArrayList<>();
    private static CountDownLatch sRequestCountDownLatch = new CountDownLatch(0);
    private static CountDownLatch sBindCounter = new CountDownLatch(0);
    private static CountDownLatch sUnbindCounter = new CountDownLatch(0);

    public static void resetStaticFields() {
        sWalletCardsError = null;
        sWalletCardsResponseProvider = null;
        sWalletDismissed = false;
        sSelectWalletCardRequests = new ArrayList<>();
        sRequestCountDownLatch = new CountDownLatch(0);
        sBindCounter = new CountDownLatch(0);
        sUnbindCounter = new CountDownLatch(0);
    }

    @Nullable
    @Override
    public IBinder onBind(@NonNull Intent intent) {
        sBindCounter.countDown();
        return super.onBind(intent);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        sUnbindCounter.countDown();
        return super.onUnbind(intent);
    }

    @Override
    public void onWalletCardsRequested(
            GetWalletCardsRequest request,
            GetWalletCardsCallback callback) {
        Log.i(TAG, "onWalletCardsRequested");
        GetWalletCardsError error = sWalletCardsError;
        if (error != null) {
            callback.onFailure(error);
            return;
        }
        GetWalletCardsResponse response =
                sWalletCardsResponseProvider != null ? sWalletCardsResponseProvider.get() : null;
        if (response == null) {
            Bitmap bitmap = Bitmap.createBitmap(
                    request.getCardWidthPx(), request.getCardHeightPx(), Bitmap.Config.ARGB_8888);
            Icon cardImage = Icon.createWithBitmap(bitmap.copy(Bitmap.Config.HARDWARE, false));
            Intent intent = new Intent(this, QuickAccessWalletActivity.class);
            PendingIntent pendingIntent =
                    PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);
            WalletCard walletCard = new WalletCard.Builder("card1", cardImage, "Card 1",
                    pendingIntent).build();
            List<WalletCard> walletCards = Collections.singletonList(walletCard);
            response = new GetWalletCardsResponse(walletCards, 0);
        }
        callback.onSuccess(response);
    }

    @Override
    public void onWalletCardSelected(SelectWalletCardRequest request) {
        Log.i(TAG, "onWalletCardSelected");
        sSelectWalletCardRequests.add(request);
        sRequestCountDownLatch.countDown();
    }

    @Override
    public void onWalletDismissed() {
        Log.i(TAG, "onWalletDismissed");
        sWalletDismissed = true;
        sRequestCountDownLatch.countDown();
    }

    public static boolean isWalletDismissed() {
        return sWalletDismissed;
    }

    /** Sets a response provider that returns a full GetWalletCardsResponse. */
    public static void setResponseProvider(Supplier<GetWalletCardsResponse> provider) {
        sWalletCardsResponseProvider = provider;
    }

    /** Sets a response provider that returns a single card. */
    public static void setSingleCardProvider(Supplier<WalletCard> cardProvider) {
        sWalletCardsResponseProvider =
                () -> {
                    WalletCard card = cardProvider.get();
                    List<WalletCard> cards = card == null ? null : Collections.singletonList(card);
                    return new GetWalletCardsResponse(cards, 0);
                };
    }

    /** Sets a response provider with a list of cards and a selected index. */
    public static void setCardsProvider(
            Supplier<List<WalletCard>> cardsProvider, int selectedIndex) {
        sWalletCardsResponseProvider =
                () -> new GetWalletCardsResponse(cardsProvider.get(), selectedIndex);
    }

    public static void setWalletCardsError(GetWalletCardsError error) {
        sWalletCardsError = error;
    }

    public static List<SelectWalletCardRequest> getSelectRequests() {
        return new ArrayList<>(sSelectWalletCardRequests);
    }

    public static void setExpectedRequestCount(int countdown) {
        sRequestCountDownLatch = new CountDownLatch(countdown);
    }

    /** Waits until the expected wallet requests are received, or until the timeout expires. */
    public static void awaitRequests(Duration duration) throws InterruptedException {
        assertWithMessage("Timeout waiting for wallet requests")
                .that(awaitRequestsWithoutAssert(duration))
                .isTrue();
    }

    /**
     * Waits until the expected wallet requests are received, or until the timeout expires, without
     * asserting that the count reached zero.
     *
     * @return {@code true} if the count reached zero and {@code false} if the waiting time elapsed
     *     before the count reached zero.
     */
    public static boolean awaitRequestsWithoutAssert(Duration duration)
            throws InterruptedException {
        return sRequestCountDownLatch.await(duration.toMillis(), TimeUnit.MILLISECONDS);
    }

    public static void setExpectedBindCount(int count) {
        sBindCounter = new CountDownLatch(count);
    }

    /** Waits until the service is bound, or until the timeout expires. */
    public static void awaitBinding(Duration duration) throws InterruptedException {
        assertWithMessage("Timeout waiting for service binding")
                .that(awaitBindingWithoutAssert(duration))
                .isTrue();
    }

    /**
     * Waits until the service is bound, or until the timeout expires, without asserting that the
     * count reached zero.
     *
     * @return {@code true} if the count reached zero and {@code false} if the waiting time elapsed
     *     before the count reached zero.
     */
    public static boolean awaitBindingWithoutAssert(Duration duration) throws InterruptedException {
        return sBindCounter.await(duration.toMillis(), TimeUnit.MILLISECONDS);
    }

    public static void setExpectedUnbindCount(int count) {
        sUnbindCounter = new CountDownLatch(count);
    }

    /** Waits until the service is unbound, or until the timeout expires. */
    public static void awaitUnbinding(Duration duration) throws InterruptedException {
        assertWithMessage("Timeout waiting for service unbinding")
                .that(awaitUnbindingWithoutAssert(duration))
                .isTrue();
    }

    /**
     * Waits until the service is unbound, or until the timeout expires, without asserting that the
     * count reached zero.
     *
     * @return {@code true} if the count reached zero and {@code false} if the waiting time elapsed
     *     before the count reached zero.
     */
    public static boolean awaitUnbindingWithoutAssert(Duration duration)
            throws InterruptedException {
        return sUnbindCounter.await(duration.toMillis(), TimeUnit.MILLISECONDS);
    }
}
