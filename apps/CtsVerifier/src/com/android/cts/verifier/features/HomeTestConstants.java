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

package com.android.cts.verifier.features;

/** Constants shared between CtsVerifier and CtsVerifierHomeApp. */
public final class HomeTestConstants {
    private HomeTestConstants() {}

    /** The message displayed by the home app and verified by the test. */
    public static final String HOME_APP_MESSAGE = "Home, Sweet Home!";

    /** Name of the helper home app. */
    public static final String HELPER_APP_NAME = "CtsVerifierHomeApp";

    /** Package name of the helper home app. */
    public static final String HELPER_APP_PKG = "com.android.cts.verifierhomeapp";

    /** Package name of the CTS Verifier app. */
    public static final String CTS_VERIFIER_PKG = "com.android.cts.verifier";

    /** Class name of the Home Screen Feature Test Activity. */
    public static final String TEST_ACTIVITY_NAME =
            "com.android.cts.verifier.features.HomeScreenFeatureTestActivity";
}
