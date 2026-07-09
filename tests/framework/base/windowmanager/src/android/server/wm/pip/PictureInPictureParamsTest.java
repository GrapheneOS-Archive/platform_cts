/*
 * Copyright (C) 2022 The Android Open Source Project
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

package android.server.wm.pip;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Flags;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.drawable.Icon;
import android.os.Parcel;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.WindowManagerTestBase;
import android.server.wm.cts.R;
import android.util.Rational;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the {@link PictureInPictureParams} class.
 *
 * <p>Build/Install/Run: atest CtsWindowManagerDevicePip:PictureInPictureParamsTest
 */
@Presubmit
@SmallTest
@RunWith(AndroidJUnit4.class)
public class PictureInPictureParamsTest extends WindowManagerTestBase {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    /**
     * Tests that we get the same values back from the public PictureInPicture params getters that
     * were set via the PictureInPictureParams.Builder.
     */
    @Test
    public void testPictureInPictureParamsGetters() {
        ArrayList<RemoteAction> actions = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            actions.add(createRemoteAction(i));
        }
        RemoteAction primaryAction = actions.get(0);

        assertPictureInPictureParamsGettersMatchValues(
                actions,
                createRemoteAction(10),
                primaryAction,
                new Rational(1, 2),
                new Rational(100, 1),
                "Title",
                "Subtitle",
                new Rect(0, 0, 100, 100),
                true,
                true);
    }

    @Test
    public void testPictureInPictureParamsGettersNullValues() {
        assertPictureInPictureParamsGettersMatchValues(
                null, null, null, null, null, null, null, null, false, false);
    }

    @Test
    public void testPictureInPictureParams_autoEnterEnabledDefaultFalse() {
        PictureInPictureParams params = new PictureInPictureParams.Builder().build();

        assertFalse(params.isAutoEnterEnabled());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_OVERLAY_ACTIONS)
    public void testPictureInPictureParams_overlayActionsList_notFound() {
        RemoteAction action1 = createRemoteAction(0);
        RemoteAction primary = createRemoteAction(2);
        List<RemoteAction> actions = new ArrayList<>();
        actions.add(action1);

        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();

        assertThrows(
                IllegalArgumentException.class, () -> builder.setOverlayActions(actions, primary));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_OVERLAY_ACTIONS)
    public void testPictureInPictureParams_overlayActionsNull() {
        PictureInPictureParams params =
                new PictureInPictureParams.Builder().setOverlayActions(null, null).build();

        assertNull(params.getPrimaryOverlayAction());
        assertTrue(params.getOverlayActions().isEmpty());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_OVERLAY_ACTIONS)
    public void testPictureInPictureParams_overlayActionsList() {
        RemoteAction primaryOverlayAction = createRemoteAction(0);
        RemoteAction secondaryOverlayAction = createRemoteAction(1);
        List<RemoteAction> overlayActions = new ArrayList<>();
        overlayActions.add(primaryOverlayAction);
        overlayActions.add(secondaryOverlayAction);

        PictureInPictureParams original =
                new PictureInPictureParams.Builder()
                        .setOverlayActions(overlayActions, primaryOverlayAction)
                        .setAspectRatio(new Rational(1, 1))
                        .build();

        PictureInPictureParams copy = new PictureInPictureParams.Builder(original).build();

        assertEquals(original, copy);
        assertEquals(overlayActions, copy.getOverlayActions());
        assertEquals(primaryOverlayAction, copy.getPrimaryOverlayAction());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_OVERLAY_ACTIONS)
    public void testPictureInPictureParams_parcel() {
        RemoteAction primaryOverlayAction = createRemoteAction(0);
        RemoteAction secondaryOverlayAction = createRemoteAction(1);
        List<RemoteAction> overlayActions = new ArrayList<>();
        overlayActions.add(primaryOverlayAction);
        overlayActions.add(secondaryOverlayAction);

        PictureInPictureParams original =
                new PictureInPictureParams.Builder()
                        .setOverlayActions(overlayActions, primaryOverlayAction)
                        .setAspectRatio(new Rational(1, 1))
                        .build();

        Parcel parcel = Parcel.obtain();
        try {
            original.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            PictureInPictureParams unparceled =
                    PictureInPictureParams.CREATOR.createFromParcel(parcel);

            assertEquals(original, unparceled);
            assertEquals(overlayActions, unparceled.getOverlayActions());
            assertEquals(primaryOverlayAction, unparceled.getPrimaryOverlayAction());
        } finally {
            parcel.recycle();
        }
    }

    @Test
    public void testPictureInPictureParams_seamlessResizeEnabledDefaultFalse() {
        PictureInPictureParams params = new PictureInPictureParams.Builder().build();

        assertFalse(params.isSeamlessResizeEnabled());
    }

    @Test
    public void testIsSameAspectRatio_exactMatch_returnTrue() {
        final Rect bounds = new Rect(0, 0, 100, 200);
        final Rational aspectRatio = new Rational(1, 2);

        assertTrue(PictureInPictureParams.isSameAspectRatio(bounds, aspectRatio));
    }

    @Test
    public void testIsSameAspectRatio_width1PixelShorter_returnTrue() {
        final Rect bounds = new Rect(0, 0, 99, 200);
        final Rational aspectRatio = new Rational(1, 2);

        assertTrue(PictureInPictureParams.isSameAspectRatio(bounds, aspectRatio));
    }

    @Test
    public void testIsSameAspectRatio_width1PixelLonger_returnTrue() {
        final Rect bounds = new Rect(0, 0, 101, 200);
        final Rational aspectRatio = new Rational(1, 2);

        assertTrue(PictureInPictureParams.isSameAspectRatio(bounds, aspectRatio));
    }

    @Test
    public void testIsSameAspectRatio_height1PixelShorter_returnTrue() {
        final Rect bounds = new Rect(0, 0, 100, 199);
        final Rational aspectRatio = new Rational(1, 2);

        assertTrue(PictureInPictureParams.isSameAspectRatio(bounds, aspectRatio));
    }

    @Test
    public void testIsSameAspectRatio_height1PixelLonger_returnTrue() {
        final Rect bounds = new Rect(0, 0, 100, 201);
        final Rational aspectRatio = new Rational(1, 2);

        assertTrue(PictureInPictureParams.isSameAspectRatio(bounds, aspectRatio));
    }

    @Test
    public void testIsSameAspectRatio_width5PixelShorter_returnFalse() {
        final Rect bounds = new Rect(0, 0, 95, 200);
        final Rational aspectRatio = new Rational(1, 2);

        assertFalse(PictureInPictureParams.isSameAspectRatio(bounds, aspectRatio));
    }

    @Test
    public void testIsSameAspectRatio_width5PixelLonger_returnFalse() {
        final Rect bounds = new Rect(0, 0, 105, 200);
        final Rational aspectRatio = new Rational(1, 2);

        assertFalse(PictureInPictureParams.isSameAspectRatio(bounds, aspectRatio));
    }

    @Test
    public void testIsSameAspectRatio_height5PixelShorter_returnFalse() {
        final Rect bounds = new Rect(0, 0, 100, 195);
        final Rational aspectRatio = new Rational(1, 2);

        assertFalse(PictureInPictureParams.isSameAspectRatio(bounds, aspectRatio));
    }

    @Test
    public void testIsSameAspectRatio_height5PixelLonger_returnFalse() {
        final Rect bounds = new Rect(0, 0, 100, 205);
        final Rational aspectRatio = new Rational(1, 2);

        assertFalse(PictureInPictureParams.isSameAspectRatio(bounds, aspectRatio));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_UMO_EXPERIENCE)
    public void testSetActions_withPrimaryAction() {
        RemoteAction action1 = createRemoteAction(1);
        RemoteAction action2 = createRemoteAction(2);
        List<RemoteAction> actions = new ArrayList<>();
        actions.add(action1);
        actions.add(action2);

        PictureInPictureParams params =
                new PictureInPictureParams.Builder().setActions(actions, action2).build();
        assertEquals(action2, params.getPrimaryAction());
        assertEquals(actions, params.getActions());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_UMO_EXPERIENCE)
    public void testSetActions_withPrimaryAction_notFound() {
        RemoteAction action1 = createRemoteAction(1);
        RemoteAction primary = createRemoteAction(3);
        List<RemoteAction> actions = new ArrayList<>();
        actions.add(action1);

        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();

        assertThrows(IllegalArgumentException.class, () -> builder.setActions(actions, primary));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_UMO_EXPERIENCE)
    public void testSetActions_withNullPrimaryAction() {
        RemoteAction action1 = createRemoteAction(1);
        List<RemoteAction> actions = new ArrayList<>();
        actions.add(action1);

        PictureInPictureParams params =
                new PictureInPictureParams.Builder().setActions(actions, null).build();
        assertNull(params.getPrimaryAction());
        assertEquals(actions, params.getActions());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_UMO_EXPERIENCE)
    public void testParcelingWithPrimaryAction() {
        RemoteAction action1 = createRemoteAction(1);
        List<RemoteAction> actions = new ArrayList<>();
        actions.add(action1);

        PictureInPictureParams params =
                new PictureInPictureParams.Builder().setActions(actions, action1).build();
        PictureInPictureParams unparceled = parcelAndUnparcel(params);
        assertNotNull(unparceled.getPrimaryAction());
        assertEquals(
                params.getPrimaryAction().getTitle().toString(),
                unparceled.getPrimaryAction().getTitle().toString());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_UMO_EXPERIENCE)
    public void testBuilderCopyConstructor_withPrimaryAction() {
        RemoteAction action = createRemoteAction(1);
        List<RemoteAction> actions = new ArrayList<>();
        actions.add(action);
        PictureInPictureParams params =
                new PictureInPictureParams.Builder().setActions(actions, action).build();

        PictureInPictureParams copy = new PictureInPictureParams.Builder(params).build();
        assertEquals(action, copy.getPrimaryAction());
        assertEquals(actions, copy.getActions());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_UMO_EXPERIENCE)
    public void testSetActions_clearsPrimaryAction() {
        RemoteAction action = createRemoteAction(1);
        List<RemoteAction> actions = new ArrayList<>();
        actions.add(action);
        PictureInPictureParams.Builder builder =
                new PictureInPictureParams.Builder().setActions(actions, action);

        // This should clear the primary action because setActions(List) calls setActions(List,
        // null)
        builder.setActions(actions);

        PictureInPictureParams params = builder.build();
        assertNull(params.getPrimaryAction());
        assertEquals(actions, params.getActions());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_UMO_EXPERIENCE)
    public void testSetActions_null_clearsPrimaryAction() {
        RemoteAction action = createRemoteAction(1);
        List<RemoteAction> actions = new ArrayList<>();
        actions.add(action);
        PictureInPictureParams.Builder builder =
                new PictureInPictureParams.Builder().setActions(actions, action);

        // This should clear both actions and primary action
        builder.setActions(null);

        PictureInPictureParams params = builder.build();
        assertNull(params.getPrimaryAction());
        assertTrue(params.getActions().isEmpty());
    }

    private PictureInPictureParams parcelAndUnparcel(PictureInPictureParams params) {
        Parcel parcel = Parcel.obtain();
        params.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        PictureInPictureParams unparceled = PictureInPictureParams.CREATOR.createFromParcel(parcel);
        parcel.recycle();
        return unparceled;
    }

    private void assertPictureInPictureParamsGettersMatchValues(
            List<RemoteAction> actions,
            RemoteAction closeAction,
            RemoteAction primaryAction,
            Rational aspectRatio,
            Rational expandedAspectRatio,
            String title,
            String subtitle,
            Rect sourceRectHint,
            boolean isAutoEnterEnabled,
            boolean isSeamlessResizeEnabled) {

        PictureInPictureParams.Builder builder =
                new PictureInPictureParams.Builder()
                        .setCloseAction(closeAction)
                        .setAspectRatio(aspectRatio)
                        .setExpandedAspectRatio(expandedAspectRatio)
                        .setTitle(title)
                        .setSubtitle(subtitle)
                        .setSourceRectHint(sourceRectHint)
                        .setAutoEnterEnabled(isAutoEnterEnabled)
                        .setSeamlessResizeEnabled(isSeamlessResizeEnabled);

        if (primaryAction != null) {
            builder.setActions(actions, primaryAction);
        } else {
            builder.setActions(actions);
        }

        PictureInPictureParams params = builder.build();

        if (actions == null) {
            assertEquals(new ArrayList<>(), params.getActions());
        } else {
            assertEquals(actions, params.getActions());
        }
        assertEquals(closeAction, params.getCloseAction());
        assertEquals(primaryAction, params.getPrimaryAction());
        assertEquals(aspectRatio, params.getAspectRatio());
        assertEquals(expandedAspectRatio, params.getExpandedAspectRatio());
        assertEquals(title, params.getTitle() == null ? null : params.getTitle().toString());
        assertEquals(
                subtitle, params.getSubtitle() == null ? null : params.getSubtitle().toString());
        assertEquals(sourceRectHint, params.getSourceRectHint());
        assertEquals(isAutoEnterEnabled, params.isAutoEnterEnabled());
        assertEquals(isSeamlessResizeEnabled, params.isSeamlessResizeEnabled());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_UMO_EXPERIENCE)
    public void testParcel_mPrimaryActionRemovedBySanitize_throwsBadParcelableException() {
        RemoteAction action1 = createRemoteAction(1);
        RemoteAction action2 = createRemoteAction(2);
        List<RemoteAction> actions = new ArrayList<>();
        actions.add(action1);

        // We want to create a Parcel where mPrimaryAction is NOT in mUserActions.
        // The builder prevents this, so we write to parcel manually.
        Parcel parcel = Parcel.obtain();
        try {
            // mAspectRatio
            parcel.writeInt(0);
            // mExpandedAspectRatio
            parcel.writeInt(0);
            // mUserActions
            parcel.writeInt(1);
            parcel.writeTypedList(actions, 0);
            // mPrimaryAction
            parcel.writeTypedObject(action2, 0); // action2 is NOT in actions list
            // mOverlayActions
            parcel.writeInt(0);
            // mPrimaryOverlayAction
            parcel.writeTypedObject(null, 0);
            // mCloseAction
            parcel.writeTypedObject(null, 0);
            // mSourceRectHint
            parcel.writeInt(0);
            // mAutoEnterEnabled
            parcel.writeInt(0);
            // mSeamlessResizeEnabled
            parcel.writeInt(0);
            // mTitle
            parcel.writeInt(0);
            // mSubtitle
            parcel.writeInt(0);
            // mIsLaunchIntoPip
            parcel.writeInt(0);

            parcel.setDataPosition(0);
            assertThrows(
                    android.os.BadParcelableException.class,
                    () -> PictureInPictureParams.CREATOR.createFromParcel(parcel));
        } finally {
            parcel.recycle();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PIP_OVERLAY_ACTIONS)
    public void testParcel_mPrimaryOverlayActionRemovedBySanitize_throwsBadParcelableException() {
        RemoteAction action1 = createRemoteAction(1);
        RemoteAction action2 = createRemoteAction(2);
        List<RemoteAction> actions = new ArrayList<>();
        actions.add(action1);

        // We want to create a Parcel where mPrimaryOverlayAction is NOT in mOverlayActions.
        // The builder prevents this, so we write to parcel manually.
        Parcel parcel = Parcel.obtain();
        try {
            // mAspectRatio
            parcel.writeInt(0);
            // mExpandedAspectRatio
            parcel.writeInt(0);
            // mUserActions
            parcel.writeInt(0);
            // mPrimaryAction
            parcel.writeTypedObject(null, 0);
            // mOverlayActions
            parcel.writeInt(1);
            parcel.writeTypedList(actions, 0);
            // mPrimaryOverlayAction
            parcel.writeTypedObject(action2, 0); // action2 is NOT in actions list
            // mCloseAction
            parcel.writeTypedObject(null, 0);
            // mSourceRectHint
            parcel.writeInt(0);
            // mAutoEnterEnabled
            parcel.writeInt(0);
            // mSeamlessResizeEnabled
            parcel.writeInt(0);
            // mTitle
            parcel.writeInt(0);
            // mSubtitle
            parcel.writeInt(0);
            // mIsLaunchIntoPip
            parcel.writeInt(0);

            parcel.setDataPosition(0);
            assertThrows(
                    android.os.BadParcelableException.class,
                    () -> PictureInPictureParams.CREATOR.createFromParcel(parcel));
        } finally {
            parcel.recycle();
        }
    }

    /**
     * @return {@link RemoteAction} instance titled after a given index
     */
    private RemoteAction createRemoteAction(int index) {
        return new RemoteAction(
                Icon.createWithResource(mContext, R.drawable.faces),
                "action " + index,
                "contentDescription " + index,
                PendingIntent.getBroadcast(
                        mContext, 0, new Intent(), PendingIntent.FLAG_IMMUTABLE));
    }
}
