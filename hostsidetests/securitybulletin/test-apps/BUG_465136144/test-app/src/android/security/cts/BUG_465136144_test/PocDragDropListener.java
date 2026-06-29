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

package android.security.cts.BUG_465136144_test;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.IDragDropListener;
import android.view.SurfaceControl;

public class PocDragDropListener extends IDragDropListener.Stub {
    private final Context mContext;

    public PocDragDropListener(Context context) {
        this.mContext = context;
    }

    @Override
    public void onPreDragStart(int taskId, SurfaceControl dragShadow) {}

    @Override
    public void onPreReportDropResult(boolean isUnhandledDrop, ClipData clipData) {
        try {
            // Check if the clip data can be intercepted.
            final String clipLabel = "bug_465136144_clip_label";
            if (clipData != null && clipData.getDescription() != null) {
                final CharSequence label = clipData.getDescription().getLabel();
                if (label != null && clipLabel.equals(label.toString())) {
                    // Successfully triggered the vulnerability. Clip data was leaked.
                    mContext.sendBroadcast(
                            new Intent("bug_465136144_broadcast_action")
                                    .putExtra("clipDataReceived", true));
                }
            }
        } catch (Exception e) {
            Log.e(
                    "bug_465136144_error",
                    "Exception occurred in 'PocDragDropListener': " + e.getMessage());
        }
    }

    @Override
    public void onPreCancelDragAndDrop() {}

    @Override
    public void onPreDropFailed() {}
}
