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

package android.view;

import android.content.ClipData;
import android.view.SurfaceControl;

// This file is copied from 'frameworks/base/core/java/android/view/IDragDropListener.aidl'.
interface IDragDropListener {
    /**
     * Method 1 (Transaction Code 1): Notified when a drag is initiated.
     */
    void onPreDragStart(int taskId, in SurfaceControl dragShadow);

    /**
     * Method 2 (Transaction Code 2): Triggered before the drop result is reported.
     * This callback contains the 'ClipData' being monitored for potential leaks.
     */
    void onPreReportDropResult(boolean isUnhandledDrop, in ClipData clipData);

    /**
     * Method 3 (Transaction Code 3): Triggered when a drag operation is cancelled.
     */
    void onPreCancelDragAndDrop();

    /**
     * Method 4 (Transaction Code 4): Triggered when a drop operation fails.
     */
    void onPreDropFailed();
}
