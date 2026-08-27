/*
 * Copyright 2025 The Android Open Source Project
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
 * Constants for evdev input events used by UinputDevice
 * Referring to the defined header in the "linux/input.h".
 */
class EvdevInputEventCodes {

    companion object {
        /**
         * Event types
         */
        const val EV_SYN = 0x00
        const val EV_KEY = 0x01
        const val EV_REL = 0x02
        const val EV_ABS = 0x03
        const val EV_MSC = 0x04

        /**
         * Synchronization events.
         */
        const val SYN_REPORT = 0

        /**
         * Keys and buttons
         */
        const val KEY_ESC = 1
        const val KEY_1 = 2
        const val KEY_2 = 3
        const val KEY_BACKSPACE = 14
        const val KEY_TAB = 15
        const val KEY_Q = 16
        const val KEY_ENTER = 28
        const val KEY_A = 30
        const val KEY_LEFTSHIFT = 42
        const val KEY_B = 48
        const val KEY_LEFTALT = 56
        const val KEY_CAPSLOCK = 58
        const val KEY_F1 = 59
        const val KEY_F2 = 60
        const val KEY_HOME = 102
        const val KEY_UP = 103
        const val KEY_PAGEUP = 104
        const val KEY_LEFT = 105
        const val KEY_RIGHT = 106
        const val KEY_END = 107
        const val KEY_DOWN = 108
        const val KEY_PAGEDOWN = 109
        const val KEY_VOLUMEDOWN = 114
        const val KEY_VOLUMEUP = 115
        const val KEY_LEFTMETA = 125
        const val KEY_COPY = 133
        const val KEY_PASTE = 135
        const val KEY_CUT = 137
        const val KEY_BACK = 158 // AC Back
        const val KEY_HOMEPAGE = 172 // AC Home
        const val KEY_F13 = 183
        const val KEY_F14 = 184
        const val KEY_LANGUAGE = 368

        const val BTN_LEFT = 0x110
        const val BTN_RIGHT = 0x111
        const val BTN_SOUTH = 0x130
        const val BTN_EAST = 0x131
        const val BTN_NORTH = 0x133
        const val BTN_WEST = 0x134
        const val BTN_TL = 0x136
        const val BTN_TR = 0x137
        const val BTN_TL2 = 0x138
        const val BTN_TR2 = 0x139
        const val BTN_SELECT = 0x13a
        const val BTN_START = 0x13b
        const val BTN_MODE = 0x13c
        const val BTN_THUMBL = 0x13d
        const val BTN_THUMBR = 0x13e
        const val BTN_TOUCH = 0x14a
        const val BTN_TOOL_PEN = 0x140
        const val BTN_TOOL_FINGER = 0x145
        const val BTN_TOOL_MOUSE = 0x146
        const val BTN_TOOL_QUINTTAP = 0x148 // Five fingers on trackpad
        const val BTN_STYLUS3 = 0x149
        const val BTN_STYLUS = 0x14b
        const val BTN_STYLUS2 = 0x14c
        const val BTN_TOOL_DOUBLETAP = 0x14d
        const val BTN_TOOL_TRIPLETAP = 0x14e
        const val BTN_TOOL_QUADTAP = 0x14f // Four fingers on trackpad

        /**
         * Relative axes
         */
        const val REL_X = 0x00
        const val REL_Y = 0x01
        const val REL_HWHEEL = 0x06
        const val REL_WHEEL = 0x08
        const val REL_WHEEL_HI_RES = 0x0b
        const val REL_HWHEEL_HI_RES = 0x0c

        /**
         * Absolute axes
         */
        const val ABS_X = 0x00
        const val ABS_Y = 0x01
        const val ABS_Z = 0x02
        const val ABS_RX = 0x03
        const val ABS_RY = 0x04
        const val ABS_RZ = 0x05
        const val ABS_THROTTLE = 0x06
        const val ABS_MT_SLOT = 0x2f
        const val ABS_MT_TOUCH_MAJOR = 0x30
        const val ABS_MT_TOUCH_MINOR = 0x31
        const val ABS_MT_WIDTH_MAJOR = 0x32
        const val ABS_MT_WIDTH_MINOR = 0x33
        const val ABS_MT_ORIENTATION = 0x34
        const val ABS_MT_POSITION_X = 0x35
        const val ABS_MT_POSITION_Y = 0x36
        const val ABS_MT_TOOL_TYPE = 0x37
        const val ABS_MT_TRACKING_ID = 0x39
        const val ABS_MT_PRESSURE = 0x3a

        /**
         * Misc events
         */
        const val MSC_TIMESTAMP = 0x05

        /**
         * MT_TOOL types
         */
        const val MT_TOOL_FINGER = 0
        const val MT_TOOL_PEN = 1
        const val MT_TOOL_PALM = 2

        /**
         * Not directly a linux input evdev constants, but part of the contract to define
         * a particular value, e.g. press/release, invalid value.
         */
        const val EV_KEY_RELEASE = 0x00
        const val EV_KEY_PRESS = 0x01
        const val INVALID_MT_TRACKING_ID = -1
    }
}
