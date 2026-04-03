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

package android.graphics.cts;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.os.Flags;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.os.Trace;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import perfetto.protos.FtraceEventOuterClass.FtraceEvent;
import perfetto.protos.TracePacketOuterClass.TracePacket;
import perfetto.protos.TrackEventOuterClass.TrackEvent;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Tests that Bitmap operations emit expected Perfetto trace events and flows.
 */
@RunWith(AndroidJUnit4.class)
public class BitmapPerfettoTest {
    private static final String TRACE_FILE = "/data/misc/perfetto-traces/bitmap_trace.perfetto";
    private static final String DETACH_KEY = "cts_bitmap_" + System.currentTimeMillis();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private IBitmapService mService;
    private CountDownLatch mConnectedSignal;
    private boolean mIsBound = false;

    private final ServiceConnection mConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            mService = IBitmapService.Stub.asInterface(service);
            mConnectedSignal.countDown();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mService = null;
        }
    };

    @Before
    public void setUp() throws Exception {
        // Ensure hidden API policy allows the remote service process to register with Perfetto.
        SystemUtil.runShellCommand("settings put global hidden_api_policy 1");

        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        mConnectedSignal = new CountDownLatch(1);
        Intent intent = new Intent(mContext, BitmapService.class);
        if (mContext.bindService(intent, mConnection, Context.BIND_AUTO_CREATE)) {
            mIsBound = true;
        }
        assertTrue("Timed out waiting for service connection",
                mConnectedSignal.await(5, TimeUnit.SECONDS));

        // Register this process with the Perfetto SDK.
        try {
            Method method = Trace.class.getMethod("registerWithPerfetto");
            method.invoke(null);
        } catch (Exception e) {
            fail("Failed to register with Perfetto: " + e.getMessage());
        }
    }

    @After
    public void tearDown() {
        if (mIsBound) {
            mContext.unbindService(mConnection);
            mIsBound = false;
        }
        // Ensure the tracing session is stopped and cleaned up.
        SystemUtil.runShellCommand("perfetto --attach=" + DETACH_KEY + " --stop");
        SystemUtil.runShellCommand("rm -f " + TRACE_FILE);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_PERFETTO_SDK_TRACING_V3)
    public void testBitmapAllTraceSections() throws Exception {
        Bitmap source = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);

        // TrackEvent categories handle both modern SDK events and redirected Trace.traceBegin.
        // atrace_categories is kept as a fallback for legacy capture paths.
        String configText =
                """
                buffers: { size_kb: 8192 fill_policy: RING_BUFFER }
                data_sources: {
                    config {
                        name: "track_event"
                        track_event_config {
                            enabled_categories: "bitmap"
                            enabled_categories: "res"
                        }
                    }
                }
                data_sources: {
                    config {
                        name: "linux.ftrace"
                        ftrace_config {
                            atrace_categories: "res"
                            ftrace_events: "ftrace/print"
                        }
                    }
                }
                duration_ms: 30000
                write_into_file: true
                """;

        startPerfetto(configText);

        // Perform tracked operations
        Bitmap created = Bitmap.createBitmap(source, 0, 0, 100, 100);
        assertNotNull(created);

        Bitmap copied = source.copy(Bitmap.Config.ARGB_8888, true);
        assertNotNull(copied);

        try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            source.compress(Bitmap.CompressFormat.PNG, 100, bos);
        }

        assertTrue("IPC sendBitmap failed", mService.sendBitmap(source));

        stopPerfetto();

        verifyTrace();
    }

    private void startPerfetto(String config) throws Exception {
        ParcelFileDescriptor[] pfds = InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .executeShellCommandRw("perfetto --txt -c - -o " + TRACE_FILE + " --detach=" + DETACH_KEY);
        try (FileOutputStream os = new ParcelFileDescriptor.AutoCloseOutputStream(pfds[1])) {
            os.write(config.getBytes());
        }
        // Consume output to ensure the session has started before returning.
        try (InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(pfds[0])) {
            byte[] buffer = new byte[1024];
            while (is.read(buffer) != -1);
        }
    }

    private void stopPerfetto() {
        SystemUtil.runShellCommand("perfetto --attach=" + DETACH_KEY + " --stop");
    }

    private void verifyTrace() throws Exception {
        byte[] traceBytes = SystemUtil.runShellCommandByteOutput(
                InstrumentationRegistry.getInstrumentation().getUiAutomation(), "cat " + TRACE_FILE);
        perfetto.protos.TraceOuterClass.Trace trace =
                perfetto.protos.TraceOuterClass.Trace.parseFrom(traceBytes);

        Set<String> sections = new HashSet<>();
        boolean hasWriteFlow = false;
        boolean hasReadFlow = false;
        boolean hasCreateFlow = false;
        Map<Long, String> internedNames = new HashMap<>();

        for (TracePacket packet : trace.getPacketList()) {
            if (packet.hasInternedData()) {
                for (perfetto.protos.TrackEventOuterClass.EventName eventName :
                        packet.getInternedData().getEventNamesList()) {
                    internedNames.put(eventName.getIid(), eventName.getName());
                }
            }

            if (packet.hasTrackEvent()) {
                TrackEvent event = packet.getTrackEvent();
                String name = event.hasName() ? event.getName() : internedNames.get(event.getNameIid());
                if (name == null) continue;

                sections.add(name);
                if ("Bitmap_writeToParcel".equals(name) && event.getFlowIdsCount() > 0) {
                    hasWriteFlow = true;
                } else if ("Bitmap_createFromParcel".equals(name) && event.getTerminatingFlowIdsCount() > 0) {
                    hasReadFlow = true;
                } else if ("Bitmap_createBitmap".equals(name) && event.getFlowIdsCount() > 0) {
                    hasCreateFlow = true;
                } else if ("Bitmap.compress".equals(name)) {
                    sections.add("Bitmap.compress");
                }
            }

            if (packet.hasFtraceEvents()) {
                for (FtraceEvent ftraceEvent : packet.getFtraceEvents().getEventList()) {
                    if (ftraceEvent.hasPrint()) {
                        String buf = ftraceEvent.getPrint().getBuf();
                        if (buf.contains("Bitmap.compress")) {
                            sections.add("Bitmap.compress");
                        }
                    }
                }
            }
        }

        assertTrue("Bitmap_writeToParcel section missing", sections.contains("Bitmap_writeToParcel"));
        assertTrue("Bitmap_createFromParcel section missing", sections.contains("Bitmap_createFromParcel"));
        assertTrue("bitmap_copy section missing", sections.contains("bitmap_copy"));
        assertTrue("Bitmap.compress section missing", sections.contains("Bitmap.compress"));
        assertTrue("Bitmap IPC flow missing", hasWriteFlow && hasReadFlow);

        // Verification of Java modern SDK events
        assertTrue("Bitmap_createBitmap section missing", sections.contains("Bitmap_createBitmap"));
        assertTrue("Bitmap_createBitmap flow missing", hasCreateFlow);
    }
}