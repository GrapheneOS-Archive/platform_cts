/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.bedstead.testapp.supervisionapp

import android.content.Intent
import android.os.Bundle
import com.android.bedstead.testapp.BaseTestAppActivity

/** Supervision app confirm credentials activity used in CTS tests. */
class SupervisionConfirmCredentialsActivity : BaseTestAppActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Set the override explicitly before super.onCreate() so EventLib can query
        // PackageManager correctly
        setOverrideActivityClassName(ACTIVITY_CLASS_NAME)
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()

        val resultData = Intent()
        resultData.putExtra("test_payload_key", "test_payload_value")
        setResult(RESULT_OK, resultData)

        finish()
    }

    companion object {
        const val ACTIVITY_CLASS_NAME =
            "com.android.bedstead.testapp.supervisionapp.SupervisionConfirmCredentialsActivity"
    }
}
