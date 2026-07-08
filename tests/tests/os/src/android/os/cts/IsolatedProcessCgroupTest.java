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

package android.os.cts;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Process;
import androidx.test.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import com.google.common.util.concurrent.AbstractFuture;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class IsolatedProcessCgroupTest {
    private Context mContext;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getContext();
    }

    @Test
    public void testIsolatedProcessCgroup() throws Exception {
        final IsolatedServiceConnection peer = new IsolatedServiceConnection();
        final Intent intent = new Intent(mContext, IsolatedCgroupService.class);
        assertTrue(mContext.bindService(intent, peer, Context.BIND_AUTO_CREATE));

        try {
            final IIsolatedCgroupService service = peer.get();
            assertNotNull(service);

            String cgroupPath = service.getCgroupPath();
            assertNotNull(cgroupPath);

            int myUid = Process.myUid();
            // The cgroup path should contain the parent app's UID (myUid)
            // instead of the isolated UID.
            assertTrue("Cgroup path '" + cgroupPath + "' does not contain parent UID " + myUid,
                    cgroupPath.contains("uid_" + myUid));
        } finally {
            mContext.unbindService(peer);
        }
    }

    private static class IsolatedServiceConnection extends AbstractFuture<IIsolatedCgroupService>
            implements ServiceConnection {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            set(IIsolatedCgroupService.Stub.asInterface(service));
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
        }

        public IIsolatedCgroupService get() throws InterruptedException, ExecutionException {
            try {
                return get(10, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                throw new RuntimeException(e);
            }
        }
    }

    public static class IsolatedCgroupService extends Service {
        private final IIsolatedCgroupService.Stub mBinder = new IIsolatedCgroupService.Stub() {
            @Override
            public String getCgroupPath() {
                File cgroup = new File("/proc/self/cgroup");
                try (BufferedReader br = new BufferedReader(new FileReader(cgroup))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (line.startsWith("0::")) {
                            String[] fields = line.split(":");
                            if (fields.length >= 3) {
                                return fields[2];
                            }
                        }
                    }
                } catch (IOException e) {
                    return null;
                }
                return null;
            }
        };

        @Override
        public IBinder onBind(Intent intent) {
            return mBinder;
        }
    }
}
