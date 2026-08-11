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

package android.security.cts.cve_2026_58899;

import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.app.UiAutomation;
import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemClock;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import java.lang.reflect.Method;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {

  private UiAutomation mUiAutomation;

  @Before
  public void setUp() {
    mUiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
    assumeNotNull(mUiAutomation);
    mUiAutomation.adoptShellPermissionIdentity();
  }

  @After
  public void tearDown() {
    if (mUiAutomation != null) {
      mUiAutomation.dropShellPermissionIdentity();
    }
  }

  @Test
  public void testPoc() {
    IBinder binder = null;
    try {
      Class<?> smClass = Class.forName("android.os.ServiceManager");
      Method waitForDeclaredService = smClass.getMethod("waitForDeclaredService", String.class);
      binder =
          (IBinder)
              waitForDeclaredService.invoke(
                  null, "android.hardware.automotive.vehicle.IVehicle/default");
    } catch (Exception e) {
      assumeNoException("Failed to invoke ServiceManager", e);
    }

    assumeNotNull("VHAL service not found", binder);
    assumeTrue("VHAL service is not alive", binder.pingBinder());

    // Transaction code 10: registerSupportedValueChangeCallback
    // Transaction code 11: unregisterSupportedValueChangeCallback
    for (int code : new int[] {10, 11}) {
      Parcel data = Parcel.obtain();
      Parcel reply = Parcel.obtain();
      try {
        data.writeInterfaceToken("android.hardware.automotive.vehicle.IVehicle");
        data.writeStrongBinder(null); // Vulnerable callback argument set to null
        data.writeInt(0); // Empty List<PropIdAreaId> propIdAreaIds

        binder.transact(code, data, reply, 0);
        reply.readException();

        fail(
            "VHAL is vulnerable! Expected NullPointerException from patched VHAL (code="
                + code
                + "), but no exception was thrown.");
      } catch (SecurityException e) {
        assumeNoException("Access blocked by SELinux", e);
      } catch (NullPointerException e) {
        // Expected patched behavior: the patched C++ function returns EX_NULL_POINTER
        // which translates to a NullPointerException in the Java Binder layer.
      } catch (Exception e) {
        // If it throws anything else (like ServiceSpecificException or DeadObjectException),
        // it means it bypassed the null check and either crashed or processed the empty list.
        fail("VHAL is vulnerable! Expected NullPointerException from patched VHAL, but got: " + e);
      } finally {
        data.recycle();
        reply.recycle();
      }

      // Wait a moment for the crash to propagate if any asynchronous segmentation fault occurred
      SystemClock.sleep(100);
      if (!binder.pingBinder()) {
        fail(
            "VHAL process crashed (pingBinder false) after transact code="
                + code
                + ". Vulnerable to CVE-2026-58899");
      }
    }
  }
}
