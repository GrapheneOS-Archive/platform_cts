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

package android.security.cts.BUG_465136144_helper;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;

public class PocActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        try {
            super.onCreate(savedInstanceState);

            // Create a draggable button.
            final Button button = new Button(this);
            button.setText("bug_465136144_draggable_button");
            button.setOnLongClickListener(
                    view -> {
                        // Initiate a drag-drop to add clip data.
                        final String clipLabel = "bug_465136144_clip_label";
                        final ClipData customClipData =
                                new ClipData(
                                        /* label= */ clipLabel,
                                        /* mimeTypes= */ new String[] {
                                            ClipDescription.MIMETYPE_TEXT_PLAIN
                                        },
                                        /* item= */ new ClipData.Item(clipLabel));
                        view.startDragAndDrop(
                                /* data= */ customClipData,
                                /* shadowBuilder= */ new View.DragShadowBuilder(view),
                                /* myLocalState= */ null,
                                /* flags= */ View.DRAG_FLAG_GLOBAL);
                        return true;
                    });
            setContentView(button);
        } catch (Exception e) {
            Log.e("bug_465136144_error", "Exception occurred in 'PocActivity': " + e.getMessage());
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        try {
            super.onWindowFocusChanged(hasFocus);
            if (hasFocus) {
                // Broadcast that the UI is completely rendered and interactable.
                sendBroadcast(
                        new Intent("bug_465136144_broadcast_action")
                                .putExtra("pocActivityLaunched", true));
            }
        } catch (Exception e) {
            Log.e("bug_465136144_error", "Exception occurred in 'PocActivity': " + e.getMessage());
        }
    }
}
