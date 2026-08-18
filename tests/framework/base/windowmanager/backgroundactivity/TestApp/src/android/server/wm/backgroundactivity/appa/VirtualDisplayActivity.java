/*
 * Copyright (C) 2021 The Android Open Source Project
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

package android.server.wm.backgroundactivity.appa;

import static android.server.wm.backgroundactivity.appa.Components.VirtualDisplayActivityExtra.USE_PUBLIC_PRESENTATION;

import android.app.Presentation;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Bundle;
import android.os.StrictMode;

import androidx.annotation.Nullable;

import java.util.Objects;

public class VirtualDisplayActivity extends RelaunchingActivity {

    private VirtualDisplay mVirtualDisplay;
    private Presentation mPresentation;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StrictMode.enableDefaults();
        Intent intent = Objects.requireNonNull(getIntent());
        boolean usePublicPresentation = intent.getBooleanExtra(USE_PUBLIC_PRESENTATION, false);
        if (usePublicPresentation) {
            createPublicVirtualDisplayAndShowPresentation();
        } else {
            createVirtualDisplayAndShowPresentation();
        }
    }

    @Override
    protected void onDestroy() {
        if (mPresentation != null) {
            try {
                mPresentation.dismiss();
            } catch (Exception ignored) {
                // Ignore failure if presentation is already dismissed or detached.
            }
            mPresentation = null;
        }
        if (mVirtualDisplay != null) {
            try {
                mVirtualDisplay.release();
            } catch (Exception ignored) {
                // Ignore failure if virtual display is already released.
            }
            mVirtualDisplay = null;
        }
        super.onDestroy();
    }

    private void createPublicVirtualDisplayAndShowPresentation() {
        mVirtualDisplay = getSystemService(DisplayManager.class).createVirtualDisplay(
                "VirtualDisplay1", 10, 10, 10, null,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        + DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                        + DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
        mPresentation = new Presentation(getBaseContext(), mVirtualDisplay.getDisplay());
        mPresentation.show();
    }

    private void createVirtualDisplayAndShowPresentation() {
        mVirtualDisplay = getSystemService(DisplayManager.class).createVirtualDisplay(
                "VirtualDisplay1", 10, 10, 10, null, 0);
        mPresentation = new Presentation(getBaseContext(), mVirtualDisplay.getDisplay());
        mPresentation.show();
    }
}
