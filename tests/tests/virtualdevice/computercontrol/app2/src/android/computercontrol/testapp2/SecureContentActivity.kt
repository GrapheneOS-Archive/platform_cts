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

package android.computercontrol.testapp2

import android.computercontrol.testapp.common.Constants.EXTRA_FINISH_ON_CLICK
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity

class SecureContentActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val view = View(this)
        val finishOnClick = intent.getBooleanExtra(EXTRA_FINISH_ON_CLICK, true)
        if (finishOnClick) {
            view.setOnClickListener {
                Log.d(TAG, "Secure content activity clicked, finishing.")
                finish()
            }
        }
        setContentView(view)
        Log.d(TAG, "Secure content activity created.")
    }

    companion object {
        private const val TAG = "ComputerControlTestApp2.SecureContentActivity"
    }
}
