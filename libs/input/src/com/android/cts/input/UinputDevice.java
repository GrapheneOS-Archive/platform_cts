/*
 * Copyright (C) 2020 The Android Open Source Project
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

package com.android.cts.input;

import android.app.Instrumentation;
import android.util.Log;
import android.view.Display;

import androidx.annotation.GuardedBy;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Represents a virtual UINPUT device registered through /dev/uinput.
 */
public class UinputDevice extends VirtualInputDevice {
    private static final String TAG = "UinputDevice";
    // uinput executable expects "-" argument to read from stdin instead of a file
    private static final String UINPUT_COMMAND = "uinput -";

    @GuardedBy("mLock")
    private final List<UinputResultData> mResults = new ArrayList<>();

    @Override
    protected String getShellCommand() {
        return UINPUT_COMMAND;
    }

    @Override
    protected void readResults() {
        try {
            mReader.beginObject();
            UinputResultData result = new UinputResultData();
            while (mReader.hasNext()) {
                String fieldName = mReader.nextName();
                if (fieldName.equals("reason")) {
                    result.reason = mReader.nextString();
                }
                if (fieldName.equals("id")) {
                    result.deviceId = Integer.decode(mReader.nextString());
                }
                if (fieldName.equals("status")) {
                    result.status = Integer.decode(mReader.nextString());
                }
            }
            mReader.endObject();
            addResult(result);
        } catch (IOException ex) {
            Log.w(TAG, "Exiting JSON Result reader. " + ex);
        }
    }

    public UinputDevice(Instrumentation instrumentation, int sources, UinputRegisterCommand cmd,
            @Nullable Display display) {
        super(instrumentation, cmd.getId(), cmd.getVid(), cmd.getPid(), sources, cmd, display);
    }

    /**
     * Get uinput command return results as list of UinputResultData
     *
     * @return List of UinputResultData results
     */
    public synchronized List<UinputResultData> getResults(int deviceId, String reason)
            throws IOException {
        List<UinputResultData> results = new ArrayList<UinputResultData>();
        synchronized (mLock) {
            for (UinputResultData result : mResults) {
                if (deviceId == result.deviceId && reason.equals(result.reason)) {
                    results.add(result);
                }
            }
        }
        return results;
    }

    /**
     * Add uinput command returned UinputResultData result
     *
     * @param result UinputResultData result
     */
    public synchronized void addResult(UinputResultData result) {
        synchronized (mLock) {
            if (mId == result.deviceId && mResults != null) {
                mResults.add(result);
            }
        }
    }

    /**
     * Inject an array of uinput events to the device.
     *
     * <p>The arguments should be triplets of (event type, event code, value). For example, passing
     * {@code 1, 10, 1, 0, 0, 0} represents an event array of {@code [EV_KEY, KEY_9, DOWN, EV_SYN,
     * SYN_REPORT, 0]}. The number of arguments must be a multiple of 3.
     *
     * @param evdevEvents The uinput events to be injected.
     */
    public void injectEvents(int... evdevEvents) {
        if (evdevEvents.length % 3 != 0) {
            throw new IllegalArgumentException(
                    "Number of arguments to UinputDevice#injectEvents must be a multiple of 3; "
                            + evdevEvents.length
                            + " passed");
        }
        JSONObject json = new JSONObject();
        try {
            json.put("command", "inject");
            json.put("id", mId);
            json.put("events", new JSONArray(evdevEvents));
        } catch (JSONException e) {
            throw new RuntimeException("Could not inject events: " + Arrays.toString(evdevEvents));
        }
        writeCommands(json.toString().getBytes());
    }

    /**
     * Inject a delay into the uinput process, guaranteeing that it will wait for at least the
     * specified time before executing any more commands.
     *
     * @param delayMs The amount of time to delay, in milliseconds.
     */
    public void injectDelay(int delayMs) {
        JSONObject json = new JSONObject();
        try {
            json.put("command", "delay");
            json.put("id", mId);
            json.put("duration", delayMs);
        } catch (JSONException e) {
            throw new RuntimeException("Could not inject delay of " + delayMs + "ms");
        }
        writeCommands(json.toString().getBytes());
    }

    /**
     * Updates the time base for the device.
     */
    public void updateTimeBase() {
        JSONObject json = new JSONObject();
        try {
            json.put("command", "updatetimebase");
            json.put("id", mId);
        } catch (JSONException e) {
            throw new RuntimeException("Could not update time base", e);
        }
        writeCommands(json.toString().getBytes());
    }
}
