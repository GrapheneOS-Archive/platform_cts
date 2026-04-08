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

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.os.Flags;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Trace;
import android.util.Log;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.InstrumentationRegistry;
import androidx.test.filters.LargeTest;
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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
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
    private static final String TRACE_FILE = "/data/local/tmp/bitmap_trace.pb";
    private static final String CONFIG_FILE = "/data/local/tmp/bitmap_trace_config.pb";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private IBitmapService mService;
    private CountDownLatch mConnectedSignal;
    private boolean mIsBound = false;
    private boolean mTraceStarted = false;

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

        try {
            source = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
            assertNotNull(source);

            // Start Perfetto session using the perfetto binary.
            // Using --background-wait ensures that the session has actually started
            // and all data sources are enabled before the command returns.
            startTraceSession();
            mTraceStarted = true;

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

            // Stop session and get trace bytes.
            byte[] traceBytes = stopTraceSession();
            mTraceStarted = false;
            Log.i(TAG, "Read trace bytes: " + traceBytes.length);
            verifyTrace(traceBytes);

        } finally {
            if (mTraceStarted) {
                try {
                    stopTraceSession();
                } catch (Exception e) {
                    Log.e(TAG, "Failed to stop trace session in finally", e);
                }
            }
            // Recycle bitmaps to prevent OOM.
            if (source != null) source.recycle();
            if (created != null) created.recycle();
            if (copied != null) copied.recycle();
            if (unparceled != null) unparceled.recycle();
        }
    }

    private void startTraceSession() throws Exception {
        byte[] configBytes = getTraceConfig();
        String base64Config = android.util.Base64.encodeToString(configBytes, android.util.Base64.NO_WRAP);
        Log.i(TAG, "Base64 config length: " + base64Config.length());
        String writeResult = SystemUtil.runShellCommand("sh -c 'echo " + base64Config + " | base64 -d > " + CONFIG_FILE + "'");
        Log.i(TAG, "Write config result: " + writeResult);

        // --background-wait ensures that tracing has started before we proceed.
        String output = SystemUtil.runShellCommand("perfetto --background-wait -c " + CONFIG_FILE + " -o " + TRACE_FILE);
        Log.i(TAG, "Perfetto start output: " + output);
    }

    private byte[] stopTraceSession() throws Exception {
        // Stop the background perfetto process.
        SystemUtil.runShellCommand("pkill -SIGINT perfetto");

        // Poll until the perfetto process is no longer running.
        long deadline = System.currentTimeMillis() + 5_000;
        while (System.currentTimeMillis() < deadline) {
            String psOutput = SystemUtil.runShellCommand("ps aux | grep perfetto | grep -v grep");
            if (psOutput.trim().isEmpty()) {
                // Perfetto process is no longer running.
                break;
            }
            Thread.yield();
        }
        if (System.currentTimeMillis() >= deadline) {
            throw new RuntimeException("Perfetto process did not terminate within the deadline.");
        }

        ParcelFileDescriptor pfd = InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand("cat " + TRACE_FILE);
        try (InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            return is.readAllBytes();
        }
    }

    private byte[] getTraceConfig() {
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
                .setDurationMs(30000)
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
                } else if ("bitmap_copy".equals(name)) {
                    sections.add("bitmap_copy");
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
