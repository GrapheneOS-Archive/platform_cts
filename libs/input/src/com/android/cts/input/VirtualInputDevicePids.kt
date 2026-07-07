/*
 * Copyright 2026 The Android Open Source Project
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

package com.android.cts.input

/**
 * Product IDs used by the various virtual input device classes.
 *
 * These are gathered into one place to make it easier to avoid using the same PID for multiple
 * uinput device types, which can cause the devices to be merged if used simultaneously, resulting
 * in odd behaviour and test breakages that are difficult to debug. (See b/498883078 for context on
 * teardown timeouts.)
 *
 * Putting the constants in a separate class also allows them to be exposed to host-side test code
 * without having to compile the whole of this library for the host.
 *
 * When adding a new type of virtual input device, choose another unique value and add it here.
 */
object VirtualInputDevicePids {
    // These PIDs begin at 0xF000 because that block of Google's product ID space isn't allocated to
    // anything at the time of writing, so there's less chance of accidentally colliding with the
    // VID:PID of a real Google product for which we might add some special treatment of (e.g. an
    // IDC file) in future.
    const val ABSOLUTE_MOUSE = 0xF000
    const val BLUETOOTH_STYLUS = 0xF001
    const val DRAWING_TABLET = 0xF002
    const val GAMEPAD = 0xF003
    const val KEYBOARD = 0xF004
    const val MOUSE = 0xF005
    const val STYLUS = 0xF006
    const val TOUCHPAD = 0xF007
    const val TOUCHSCREEN = 0xF008
}
