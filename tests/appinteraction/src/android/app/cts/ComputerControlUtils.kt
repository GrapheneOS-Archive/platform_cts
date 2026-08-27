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

package android.app.cts

import android.app.appfunctions.testutils.AppFunctionUtils

object ComputerControlUtils {

    object ComputerControlInteractorApp {
        const val PACKAGE_NAME = "android.app.cts.appinteraction.computercontrolinteractor"
        const val CERTIFICATE = "a90b80bd307b71bb4029674c5c4fe18066994e352eac933b7b68266210cafb53"
        val TEST_ALLOWLIST_PACKAGE =
            AppFunctionUtils.TestAllowlistPackage(PACKAGE_NAME, CERTIFICATE)
    }

    object DualModeInteractorApp {
        // Dual-mode interactor (qualifies as both app function agent and computer control agent).
        // AppFunctions tooling will handle adding this to its own allowlist, while CC tests will
        // pass this to `updateComputerAllowList` when testing dual-mode logic.
        const val PACKAGE_NAME = "android.app.cts.appinteraction.dualmodeinteractor"
        const val CERTIFICATE = "a90b80bd307b71bb4029674c5c4fe18066994e352eac933b7b68266210cafb53"
        val TEST_ALLOWLIST_PACKAGE =
            AppFunctionUtils.TestAllowlistPackage(PACKAGE_NAME, CERTIFICATE)
    }

    object ComputerControlTargetApp {
        const val PACKAGE_NAME = "android.app.cts.appinteraction.computercontroltarget"
        const val CERTIFICATE = "a90b80bd307b71bb4029674c5c4fe18066994e352eac933b7b68266210cafb53"
        val TEST_ALLOWLIST_PACKAGE =
            AppFunctionUtils.TestAllowlistPackage(PACKAGE_NAME, CERTIFICATE)
    }
}
