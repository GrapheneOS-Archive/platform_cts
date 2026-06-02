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
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.ParcelFileDescriptor.AutoCloseInputStream;
import android.os.ParcelFileDescriptor.AutoCloseOutputStream;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import perfetto.protos.DataSourceConfigOuterClass.DataSourceConfig;
import perfetto.protos.FtraceConfigOuterClass.FtraceConfig;
import perfetto.protos.FtraceEventOuterClass.FtraceEvent;
import perfetto.protos.TraceConfigOuterClass.TraceConfig;
import perfetto.protos.TraceConfigOuterClass.TraceConfig.BufferConfig;
import perfetto.protos.TraceConfigOuterClass.TraceConfig.BufferConfig.FillPolicy;
import perfetto.protos.TraceConfigOuterClass.TraceConfig.DataSource;
import perfetto.protos.TracePacketOuterClass.TracePacket;
import perfetto.protos.TrackEventConfigOuterClass.TrackEventConfig;
import perfetto.protos.TrackEventOuterClass.EventName;
import perfetto.protos.TrackEventOuterClass.TrackEvent;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Tests that Bitmap operations emit expected Perfetto trace events and flows. */
@LargeTest
@RunWith(AndroidJUnit4.class)
public class BitmapPerfettoTest {
    private static final String TAG = "BitmapPerfettoTest";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private IBitmapService mService;
    private CountDownLatch mConnectedSignal;
    private boolean mIsBound = false;

    private final ServiceConnection mConnection =
            new ServiceConnection() {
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
        assertTrue("Service binding failed", mIsBound);
        mConnectedSignal.await(5, TimeUnit.SECONDS);
    }

    @After
    public void tearDown() {
        if (mIsBound) {
            mContext.unbindService(mConnection);
            mIsBound = false;
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_PERFETTO_SDK_TRACING_V3)
    public void testBitmapAllTraceSections() throws Exception {
        Bitmap source = null;
        Bitmap created = null;
        Bitmap copied = null;
        Bitmap unparceled = null;
        int perfettoPid = -1;

        String sessionName = "cts_bitmap_trace_" + System.nanoTime();
        String tracePath = "/data/misc/perfetto-traces/" + sessionName + ".perfetto-trace";

        try {
            source = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
            assertNotNull(source);

            byte[] configBytes = getTraceConfig(sessionName);

            // Start Perfetto session using the CLI with --background-wait and stdin config.
            ParcelFileDescriptor[] fds =
                    InstrumentationRegistry.getInstrumentation()
                            .getUiAutomation()
                            .executeShellCommandRw(
                                    "perfetto -c - -o " + tracePath + " --background-wait");

            try (FileOutputStream out = new AutoCloseOutputStream(fds[1])) {
                out.write(configBytes);
            }

            // Read the PID of the background perfetto process
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(new AutoCloseInputStream(fds[0])))) {
                String pidStr = reader.readLine();
                if (pidStr != null && !pidStr.isEmpty()) {
                    perfettoPid = Integer.parseInt(pidStr.trim());
                }
            }

            // Perform tracked operations
            created = Bitmap.createBitmap(source, 0, 0, 100, 100);
            assertNotNull(created);

            copied = source.copy(Bitmap.Config.ARGB_8888, true);
            assertNotNull(copied);

            try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                source.compress(Bitmap.CompressFormat.PNG, 100, out);
            }

            Parcel parcel = Parcel.obtain();
            try {
                source.writeToParcel(parcel, 0);
                parcel.setDataPosition(0);
                unparceled = Bitmap.CREATOR.createFromParcel(parcel);
                assertNotNull(unparceled);
            } finally {
                parcel.recycle();
            }

            assertTrue(mService.sendBitmap(source));

            // Stop session and wait for it to flush.
            stopPerfetto(perfettoPid);

            byte[] traceBytes =
                    SystemUtil.runShellCommandByteOutput(
                            InstrumentationRegistry.getInstrumentation().getUiAutomation(),
                            "cat " + tracePath);

            verifyTrace(traceBytes);

        } finally {
            SystemUtil.runShellCommand("rm -f " + tracePath);

            // Recycle bitmaps to prevent OOM.
            if (source != null) source.recycle();
            if (created != null) created.recycle();
            if (copied != null) copied.recycle();
            if (unparceled != null) unparceled.recycle();
        }
    }

    private void stopPerfetto(int perfettoPid) throws Exception {
        if (perfettoPid > 0) {
            SystemUtil.runShellCommandOrThrow("kill -INT " + perfettoPid);
            long startTimeMillis = System.currentTimeMillis();
            long timeoutMillis = 20_000; // 20s
            while (System.currentTimeMillis() - startTimeMillis < timeoutMillis) {
                try {
                    SystemUtil.runShellCommandOrThrow("ls -d /proc/" + perfettoPid);
                } catch (AssertionError e) {
                    String msg = e.getMessage();
                    if (msg != null && msg.contains("No such file or directory")) {
                        // Process is dead (ls failed because directory doesn't exist)
                        return;
                    }
                    System.out.println("ls -d failed, continuing wait: " + (msg != null ? msg.trim() : "null"));
                }
                Thread.sleep(100);
            }
            fail("stopPerfetto timed out waiting for Perfetto (PID " + perfettoPid + ") to exit");
        }
    }

    private byte[] getTraceConfig(String sessionName) {
        BufferConfig bufferConfig =
                BufferConfig.newBuilder()
                        .setSizeKb(16384)
                        .setFillPolicy(FillPolicy.DISCARD)
                        .build();

        TrackEventConfig trackEventConfig =
                TrackEventConfig.newBuilder().addEnabledCategories("*").build();

        DataSourceConfig dsTrackEventConfig =
                DataSourceConfig.newBuilder()
                        .setName("track_event")
                        .setTrackEventConfig(trackEventConfig)
                        .build();

        FtraceConfig ftraceConfig =
                FtraceConfig.newBuilder()
                        .addAtraceCategories("res")
                        .addAtraceApps("*")
                        .addFtraceEvents("ftrace/print")
                        .build();

        DataSourceConfig dsFtraceConfig =
                DataSourceConfig.newBuilder()
                        .setName("linux.ftrace")
                        .setFtraceConfig(ftraceConfig)
                        .build();

        return TraceConfig.newBuilder()
                .addBuffers(bufferConfig)
                .addDataSources(DataSource.newBuilder().setConfig(dsTrackEventConfig))
                .addDataSources(DataSource.newBuilder().setConfig(dsFtraceConfig))
                .setUniqueSessionName(sessionName)
                .setDurationMs(60_000)
                .build()
                .toByteArray();
    }

    private void verifyTrace(byte[] traceBytes) throws Exception {
        perfetto.protos.TraceOuterClass.Trace trace =
                perfetto.protos.TraceOuterClass.Trace.parseFrom(traceBytes);

        Set<String> sections = new HashSet<>();
        boolean hasWriteFlow = false;
        boolean hasReadFlow = false;
        boolean hasCreateFlow = false;
        Map<Long, String> internedNames = new HashMap<>();

        for (TracePacket packet : trace.getPacketList()) {
            if (packet.hasInternedData()) {
                for (EventName eventName : packet.getInternedData().getEventNamesList()) {
                    internedNames.put(eventName.getIid(), eventName.getName());
                }
            }

            if (packet.hasTrackEvent()) {
                TrackEvent event = packet.getTrackEvent();
                String name =
                        event.hasName() ? event.getName() : internedNames.get(event.getNameIid());
                if (name == null) continue;

                sections.add(name);
                if ("Bitmap_writeToParcel".equals(name) && event.getFlowIdsCount() > 0) {
                    hasWriteFlow = true;
                } else if ("Bitmap_createFromParcel".equals(name)
                        && event.getTerminatingFlowIdsCount() > 0) {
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

        assertTrue(
                "Bitmap_writeToParcel section missing", sections.contains("Bitmap_writeToParcel"));
        assertTrue(
                "Bitmap_createFromParcel section missing",
                sections.contains("Bitmap_createFromParcel"));
        assertTrue("bitmap_copy section missing", sections.contains("bitmap_copy"));
        assertTrue("Bitmap.compress section missing", sections.contains("Bitmap.compress"));
        assertTrue("Bitmap IPC flow missing", hasWriteFlow && hasReadFlow);

        // Verification of Java modern SDK events
        assertTrue("Bitmap_createBitmap section missing", sections.contains("Bitmap_createBitmap"));
        assertTrue("Bitmap_createBitmap flow missing", hasCreateFlow);
    }
}
