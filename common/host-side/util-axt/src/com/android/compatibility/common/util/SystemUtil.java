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
package com.android.compatibility.common.util;

import com.android.tradefed.log.LogUtil.CLog;

import org.junit.function.ThrowingRunnable;
import org.junit.runners.model.TestTimedOutException;

/** NOTE: copied mostly "as is" from device-side (for {@code eventually()} methods). */
public final class SystemUtil {

    private static final long DEFAULT_EVENTUALLY_TIMEOUT_MS = 10_000;
    private static final long EVENTUALLY_NAP_TIME_MS = 100;

    /**
     * Make sure that a {@link Runnable} eventually finishes without throwing a {@link Exception}.
     *
     * @param r The {@link Runnable} to run.
     */
    public static void eventually(ThrowingRunnable r) {
        eventually(r, DEFAULT_EVENTUALLY_TIMEOUT_MS);
    }

    /**
     * Make sure that a {@link Runnable} eventually finishes without throwing a {@link Exception}.
     *
     * @param r The {@link Runnable} to run.
     * @param timeoutMillis The number of milliseconds to wait for r to not throw
     */
    public static void eventually(ThrowingRunnable r, long timeoutMillis) {
        long start = System.currentTimeMillis();
        int attempt = 0;

        while (true) {
            try {
                CLog.v("eventually(): attempt #%d", ++attempt);
                r.run();
                CLog.v("eventually(): success in %d attempts", attempt);
                return;
            } catch (TestTimedOutException e) {
                CLog.v("eventually(): timed out after %dms", timeoutMillis);
                throw new RuntimeException(e);
            } catch (Throwable e) {
                CLog.v("eventually() caught exception on attempt %d:\n%s", attempt, e);
                long waitedSoFar = System.currentTimeMillis() - start;
                if (waitedSoFar < timeoutMillis) {
                    try {
                        Thread.sleep(EVENTUALLY_NAP_TIME_MS);
                        if (attempt % 10 == 0) {
                            CLog.v("eventyally(): waited %dms so far", waitedSoFar);
                        }
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    }
                } else {
                    reThrow(e);
                }
            }
        }
    }

    private static void reThrow(Throwable e) {
        if (e instanceof RuntimeException) {
            throw (RuntimeException) e;
        }
        if (e instanceof Error) {
            throw (Error) e;
        }
        throw new IllegalStateException(e);
    }

    private SystemUtil() {
        throw new UnsupportedOperationException("contains only static methods");
    }
}
