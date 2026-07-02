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

package android.contentcaptureservice.cts.processing;

import android.contentcaptureservice.cts.AbstractContentCaptureActivity;
import android.contentcaptureservice.cts.CtsContentCaptureService.Session;
import android.contentcaptureservice.cts.R;
import android.os.Bundle;
import androidx.annotation.NonNull;

/** Activity for testing Ephemeral Memory rules and hint generation. */
public class EphemeralMemoryActivity extends AbstractContentCaptureActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.ephemeral_memory_activity);
    }

    @Override
    public void assertDefaultEvents(@NonNull Session session) {
        // Events are verified via the refiner callback in ACE.
    }
}
