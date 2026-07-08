/*
 * Copyright (C) 2019 The Android Open Source Project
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
 * limitations under the License
 */

package android.deviceconfig.cts;

import static android.provider.DeviceConfig.DUMP_ARG_NAMESPACE;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.os.SystemClock;
import android.os.UserHandle;
import android.platform.test.annotations.DisabledOnRavenwood;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.platform.test.ravenwood.RavenwoodRule;
import android.provider.DeviceConfig;
import android.provider.DeviceConfig.OnPropertiesChangedListener;
import android.provider.DeviceConfig.Properties;
import android.provider.flags.Flags;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.modules.utils.build.SdkLevel;

import com.google.common.truth.Expect;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestName;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public final class DeviceConfigApiTests {

    private static final String TAG = DeviceConfigApiTests.class.getSimpleName();

    private static final String NAMESPACE1 = "namespace1";
    private static final String NAMESPACE2 = "namespace2";
    private static final String NAMESPACE3 = "namespace3";
    private static final String NAMESPACE4 = "namespace4";
    private static final String EMPTY_NAMESPACE = "empty_namespace";
    private static final String KEY1 = "key1";
    private static final String KEY2 = "key2";
    private static final String KEY3 = "key3";
    private static final String KEY4 = "key4";
    private static final String VALUE1 = "value1";
    private static final String VALUE2 = "value2";
    private static final String VALUE3 = "value3";
    private static final String VALUE4 = "value4";
    private static final String DEFAULT_VALUE = "default_value";

    private static final String KEY_NON_EXISTING = "key_non_existing";

    private static final boolean DEFAULT_BOOLEAN_TRUE = true;
    private static final boolean DEFAULT_BOOLEAN_FALSE = false;
    private static final boolean BOOLEAN_TRUE = true;
    private static final boolean BOOLEAN_FALSE = false;
    private static final String INVALID_BOOLEAN = "TR_UE";

    private static final int DEFAULT_INT = 999;
    private static final int VALID_INT = 123;
    private static final String INVALID_INT = "12E";

    private static final long DEFAULT_LONG = 123456;
    private static final long VALID_LONG = 278724287;
    private static final String INVALID_LONG = "23232R42";

    private static final float DEFAULT_FLOAT = 123.456f;
    private static final float VALID_FLOAT = 456.789f;
    private static final String INVALID_FLOAT = "34343et";

    private static final int RESET_MODE_PACKAGE_DEFAULTS = 1;
    private static final int SYNC_DISABLED_MODE_NONE = 0;

    private static final long OPERATION_TIMEOUT_MS = 5000;

    private static final String DUMP_PREFIX = "..";

    private static Context sContext;

    private static Executor sExecutor;


    private static final long WAIT_FOR_PROPERTY_CHANGE_TIMEOUT_MILLIS = 5000; // 5 sec
    private final Object mLock = new Object();

    private static final String WRITE_DEVICE_CONFIG_PERMISSION =
            "android.permission.WRITE_DEVICE_CONFIG";

    private static final String WRITE_ALLOWLISTED_DEVICE_CONFIG_PERMISSION =
            "android.permission.WRITE_ALLOWLISTED_DEVICE_CONFIG";

    private static final String READ_DEVICE_CONFIG_PERMISSION =
            "android.permission.READ_DEVICE_CONFIG";

    private static final String MONITOR_DEVICE_CONFIG_ACCESS =
            "android.permission.MONITOR_DEVICE_CONFIG_ACCESS";

    private static final String READ_WRITE_SYNC_DISABLED_MODE_CONFIG_PERMISSION =
            "android.permission.READ_WRITE_SYNC_DISABLED_MODE_CONFIG";


    // String used to skip tests if not support.
    // TODO: ideally it would be simpler to just use assumeTrue() in the @BeforeClass method, but
    // then the test would crash - it might be an issue on atest / AndroidJUnit4
    private static String sUnsupportedReason;

    private int mInitialSyncDisabledMode;

    @Rule public final Expect expect = Expect.create();

    @Rule public final TestName testName = new TestName();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    /**
     * Get necessary permissions to access and modify properties through DeviceConfig API.
     */
    @BeforeClass
    public static void setUp() throws Exception {
        assumeTrue(SdkLevel.isAtLeastU());

        sContext = InstrumentationRegistry.getInstrumentation().getContext();
        sExecutor = sContext.getMainExecutor();

        if (sContext.getUserId() != UserHandle.USER_SYSTEM
                && sContext.getPackageManager().isInstantApp()) {
            sUnsupportedReason = "cannot run test as instant app on secondary user "
                    + sContext.getUserId();
            return;
        }
    }

    @Before
    public void assumeSupported() {
        assumeTrue(sUnsupportedReason, isSupported());
    }

    @Before
    public void setUpSyncDisabledMode() {
        // Adoption of the shell permission identity is required before each test since the
        // CheckFlagRule will drop the shell permission identity.
        InstrumentationRegistry.getInstrumentation().getUiAutomation().adoptShellPermissionIdentity(
                WRITE_DEVICE_CONFIG_PERMISSION, WRITE_ALLOWLISTED_DEVICE_CONFIG_PERMISSION,
                READ_DEVICE_CONFIG_PERMISSION, MONITOR_DEVICE_CONFIG_ACCESS,
                READ_WRITE_SYNC_DISABLED_MODE_CONFIG_PERMISSION);
        mInitialSyncDisabledMode = DeviceConfig.getSyncDisabledMode();
        DeviceConfig.setSyncDisabledMode(SYNC_DISABLED_MODE_NONE);
    }

    /**
     * Nullify properties in DeviceConfig API after completion of every test.
     */
    @After
    public void cleanUp() throws Exception {
        if (!isSupported()) return;

        // first wait to make sure callbacks for SetProperties/SetProperty
        // invoked in the test methods got emitted. So that the callbacks
        // won't interfere with setPropertiesAndAssertSuccessfulChange invoked
        // in nullifyProperty.
        if (SdkLevel.isAtLeastV()) {
            DeviceConfig.clearLocalOverride(NAMESPACE3, KEY3);
            DeviceConfig.clearLocalOverride(NAMESPACE3, KEY4);
            DeviceConfig.clearLocalOverride(NAMESPACE4, KEY3);
            DeviceConfig.clearLocalOverride(NAMESPACE4, KEY4);
        }

        OnPropertiesChangedListenerForTests.unregisterAfter(DeviceConfigApiTests.class, testName);

        if (!RavenwoodRule.isOnRavenwood()) {
            // Do not need waiting on Ravenwood as everything happens locally in process.
            TimeUnit.MILLISECONDS.sleep(1000);
        }

        nullifyProperty(NAMESPACE1, KEY1);
        nullifyProperty(NAMESPACE2, KEY1);
        nullifyProperty(NAMESPACE1, KEY2);
        nullifyProperty(NAMESPACE2, KEY2);
        nullifyProperty(NAMESPACE3, KEY3);
        nullifyProperty(NAMESPACE4, KEY3);
        nullifyProperty(NAMESPACE3, KEY4);
        nullifyProperty(NAMESPACE4, KEY4);
        DeviceConfig.setSyncDisabledMode(mInitialSyncDisabledMode);
    }

    /**
     * Delete properties in DeviceConfig API after completion of all tests and drop shell
     * permissions.
     */
    @AfterClass
    public static void cleanUpAfterAllTests() {
        // Ravenwood cleans up DeviceConfig automatically
        if (!isSupported() || RavenwoodRule.isOnRavenwood()) return;

        deletePropertyThrowShell(NAMESPACE1, KEY1);
        deletePropertyThrowShell(NAMESPACE2, KEY1);
        deletePropertyThrowShell(NAMESPACE1, KEY2);
        deletePropertyThrowShell(NAMESPACE2, KEY2);
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .dropShellPermissionIdentity();
    }

    @Test
    public void testPropertiesIncludedInGetAllProperties() {
        // Fix for large binder transaction in #getAllProperties only included in B+.
        if (!SdkLevel.isAtLeastB()) {
            return;
        }

        DeviceConfig.setProperty(NAMESPACE3, KEY3, VALUE3, false);
        DeviceConfig.setProperty(NAMESPACE4, KEY4, VALUE4, false);

        boolean containsNamespace3 = false;
        boolean containsNamespace4 = false;
        for (Properties properties : DeviceConfig.getAllProperties()) {
            System.out.println(properties);
            boolean hasNamespace3 = properties.getNamespace().equals(NAMESPACE3);
            boolean hasValue3 = VALUE3.equals(properties.getString(KEY3, null));
            if (hasNamespace3 && hasValue3) {
                containsNamespace3 = true;
                assertEquals(VALUE3, properties.getString(KEY3, null));
            }

            boolean hasNamespace4 = properties.getNamespace().equals(NAMESPACE4);
            boolean hasValue4 = VALUE4.equals(properties.getString(KEY4, null));
            if (hasNamespace4 && hasValue4) {
                containsNamespace4 = true;
            }
        }

        assertTrue(containsNamespace3);
        assertTrue(containsNamespace4);
    }

    /**
     * Test that creating a sticky local override for a flag prevents further writes to that flag.
     */
    @Test
    public void testAddStickyLocalOverridePreventsWrites() {
        if (!SdkLevel.isAtLeastV()) {
            return;
        }

        DeviceConfig.setLocalOverride(NAMESPACE3, KEY3, VALUE3);

        String key3Value = DeviceConfig.getProperty(NAMESPACE3, KEY3);
        assertEquals(VALUE3, key3Value);

        DeviceConfig.setProperty(NAMESPACE3, KEY3, VALUE4, /* makeDefault= */ false);
        key3Value = DeviceConfig.getProperty(NAMESPACE3, KEY3);
        assertEquals(VALUE3, key3Value);
    }

    /**
     * Test that when we locally override a flag, we can still write other flags.
     */
    @Test
    public void testAddStickyLocalOverrideDoesNotAffectOtherFlags() {
        if (!SdkLevel.isAtLeastV()) {
            return;
        }

        DeviceConfig.setLocalOverride(NAMESPACE3, KEY3, VALUE3);
        DeviceConfig.setProperty(NAMESPACE3, KEY4, VALUE4, /* makeDefault= */ false);
        String key4Value = DeviceConfig.getProperty(NAMESPACE3, KEY4);
        assertEquals(VALUE4, key4Value);
    }

    /**
     * Test that when we apply some overrides, they show up in the override list.
     */
    @Test
    public void testGetStickyLocalOverrides() {
        if (!SdkLevel.isAtLeastV()) {
            return;
        }

        Map<String, Map<String, String>> baseOverrides =
                DeviceConfig.getUnderlyingValuesForOverriddenFlags();

        DeviceConfig.setProperty(NAMESPACE3, KEY3, VALUE4, false);
        DeviceConfig.setProperty(NAMESPACE3, KEY4, VALUE3, false);
        DeviceConfig.setLocalOverride(NAMESPACE3, KEY3, VALUE3);
        DeviceConfig.setLocalOverride(NAMESPACE3, KEY4, VALUE4);

        Map<String, Map<String, String>> expectedOverrides = new HashMap<>();
        Map<String, String> expectedInnerMap = new HashMap<>();
        expectedInnerMap.put(KEY3, VALUE4);
        expectedInnerMap.put(KEY4, VALUE3);
        expectedOverrides.put(NAMESPACE3, expectedInnerMap);

        Map<String, Map<String, String>> allExpectedOverrides = new HashMap<>(baseOverrides);
        allExpectedOverrides.putAll(expectedOverrides);

        assertEquals(allExpectedOverrides, DeviceConfig.getUnderlyingValuesForOverriddenFlags());
    }

    /**
     * Test that when we clear a single override, it doesn't appear in the list.
     */
    @Test
    public void testClearStickyLocalOverride() {
        if (!SdkLevel.isAtLeastV()) {
            return;
        }

        Map<String, Map<String, String>> baseOverrides =
                DeviceConfig.getUnderlyingValuesForOverriddenFlags();

        DeviceConfig.setProperty(NAMESPACE3, KEY3, VALUE4, false);
        DeviceConfig.setProperty(NAMESPACE4, KEY4, VALUE3, false);
        DeviceConfig.setLocalOverride(NAMESPACE3, KEY3, VALUE3);
        DeviceConfig.setLocalOverride(NAMESPACE4, KEY4, VALUE4);

        DeviceConfig.clearLocalOverride(NAMESPACE3, KEY3);

        Map<String, Map<String, String>> expectedOverrides = new HashMap<>();
        Map<String, String> expectedInnerMap = new HashMap<>();
        expectedInnerMap.put(KEY4, VALUE3);
        expectedOverrides.put(NAMESPACE4, expectedInnerMap);

        Map<String, Map<String, String>> allExpectedOverrides = new HashMap<>(baseOverrides);
        allExpectedOverrides.putAll(expectedOverrides);

        assertEquals(allExpectedOverrides, DeviceConfig.getUnderlyingValuesForOverriddenFlags());
    }

    /**
     * Checks that getting property which does not exist returns null.
     */
    @Test
    public void testGetProperty_empty() {
        String result = DeviceConfig.getProperty(EMPTY_NAMESPACE, KEY1);
        assertNull("Request for non existant flag name in DeviceConfig API should return null "
                + "while " + result + " was returned", result);
    }

    /**
     * Checks that setting and getting property from the same namespace return correct value.
     */
    @Test
    public void testSetAndGetProperty_sameNamespace() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE1, /*makeDefault=*/false);
        String result = DeviceConfig.getProperty(NAMESPACE1, KEY1);
        assertEquals("Value read from DeviceConfig API does not match written value.", VALUE1,
                result);
    }

    /**
     * Checks that setting and getting properties from the same namespace return correct values.
     */
    @Test
    public void testSetAndGetProperties_sameNamespace() throws Exception {
        Properties properties = new Properties.Builder(NAMESPACE1)
                .setString(KEY1, VALUE1).setInt(KEY2, VALID_INT).build();
        assertEquals(DEFAULT_VALUE, DeviceConfig.getString(NAMESPACE1, KEY1, DEFAULT_VALUE));
        assertEquals(DEFAULT_INT, DeviceConfig.getInt(NAMESPACE1, KEY2, DEFAULT_INT));
        DeviceConfig.setProperties(properties);

        assertEquals(VALUE1, DeviceConfig.getString(NAMESPACE1, KEY1, DEFAULT_VALUE));
        assertEquals(VALID_INT, DeviceConfig.getInt(NAMESPACE1, KEY2, DEFAULT_INT));
    }

    /**
     * Checks that setting a property in one namespace does not set the same property in a different
     * namespace.
     */
    @Test
    public void testSetAndGetProperty_differentNamespace() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE1, /*makeDefault=*/false);
        String result = DeviceConfig.getProperty(NAMESPACE2, KEY1);
        assertNull("Value for same keys written to different namespaces must not clash", result);
    }

    /**
     * Checks that setting properties in one namespace does not set the same properties in a
     * different namespace.
     */
    @Test
    public void testSetAndGetProperties_differentNamespace() throws Exception {
        Properties properties = new Properties.Builder(NAMESPACE1)
                .setString(KEY1, VALUE1).setInt(KEY2, VALID_INT).build();
        DeviceConfig.setProperties(properties);

        assertEquals(DEFAULT_VALUE, DeviceConfig.getString(NAMESPACE2, KEY1, DEFAULT_VALUE));
        assertEquals(DEFAULT_INT, DeviceConfig.getInt(NAMESPACE2, KEY2, DEFAULT_INT));
    }

    /**
     * Checks that different namespaces can keep different values for the same key.
     */
    @Test
    public void testSetAndGetProperty_multipleNamespaces() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE1, /*makeDefault=*/false);
        DeviceConfig.setProperty(NAMESPACE2, KEY1, VALUE2, /*makeDefault=*/false);
        String result = DeviceConfig.getProperty(NAMESPACE1, KEY1);
        assertEquals("Value read from DeviceConfig API does not match written value.", VALUE1,
                result);
        result = DeviceConfig.getProperty(NAMESPACE2, KEY1);
        assertEquals("Value read from DeviceConfig API does not match written value.", VALUE2,
                result);
    }

    /**
     * Checks that different namespaces can keep different values for the same keys.
     */
    @Test
    public void testSetAndGetProperties_multipleNamespaces() throws Exception {
        int VALID_INT2 = VALID_INT + 2;
        Properties properties1 = new Properties.Builder(NAMESPACE1)
                .setString(KEY1, VALUE1).setInt(KEY2, VALID_INT).build();
        Properties properties2 = new Properties.Builder(NAMESPACE2)
                .setString(KEY1, VALUE2).setInt(KEY2, VALID_INT2).build();
        DeviceConfig.setProperties(properties1);
        DeviceConfig.setProperties(properties2);

        assertEquals(VALUE1, DeviceConfig.getString(NAMESPACE1, KEY1, DEFAULT_VALUE));
        assertEquals(VALID_INT, DeviceConfig.getInt(NAMESPACE1, KEY2, DEFAULT_INT));
        assertEquals(VALUE2, DeviceConfig.getString(NAMESPACE2, KEY1, DEFAULT_VALUE));
        assertEquals(VALID_INT2, DeviceConfig.getInt(NAMESPACE2, KEY2, DEFAULT_INT));
    }

    /**
     * Checks that saving value twice keeps the last value.
     */
    @Test
    public void testSetAndGetProperty_overrideValue() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE1, /*makeDefault=*/false);
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE2, /*makeDefault=*/false);
        String result = DeviceConfig.getProperty(NAMESPACE1, KEY1);
        assertEquals("New value written to the same namespace/key did not override previous"
                + " value.", VALUE2, result);
    }

    /**
     * Checks that saving values twice keeps the last values.
     */
    @Test
    public void testSetAndGetProperties_overrideValue() throws Exception {
        int VALID_INT2 = VALID_INT + 2;
        Properties properties1 = new Properties.Builder(NAMESPACE1)
                .setString(KEY1, VALUE1).setInt(KEY2, VALID_INT).build();
        Properties properties2 = new Properties.Builder(NAMESPACE1)
                .setString(KEY1, VALUE2).setInt(KEY2, VALID_INT2).build();
        DeviceConfig.setProperties(properties1);
        DeviceConfig.setProperties(properties2);

        assertEquals(VALUE2, DeviceConfig.getString(NAMESPACE1, KEY1, DEFAULT_VALUE));
        assertEquals(VALID_INT2, DeviceConfig.getInt(NAMESPACE1, KEY2, DEFAULT_INT));
    }

    /**
     * Checks that getString() for null property returns default value.
     */
    @Test
    public void testGetString_empty() {
        final String result = DeviceConfig.getString(NAMESPACE1, KEY1, DEFAULT_VALUE);
        assertEquals("DeviceConfig.getString() must return default value if property is null",
                DEFAULT_VALUE, result);
    }

    /**
     * Checks that getString() for null property returns default value even if it is null.
     */
    @Test
    public void testGetString_nullDefault() {
        final String result = DeviceConfig.getString(NAMESPACE1, KEY1, null);
        assertEquals("DeviceConfig.getString() must return default value if property is null",
                null, result);
    }

    /**
     * Checks that getString() returns string saved in property.
     */
    @Test
    public void testGetString_nonEmpty() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE1, /*makeDefault=*/false);

        final String result = DeviceConfig.getString(NAMESPACE1, KEY1, DEFAULT_VALUE);
        assertEquals("DeviceConfig.getString() must return same value as getProperty() when " +
                "property is not null", VALUE1, result);
    }

    /**
     * Checks that getString() fails with NullPointerException when called with null namespace.
     */
    @Test
    public void testGetString_nullNamespace() {
        try {
            DeviceConfig.getString(null, KEY1, DEFAULT_VALUE);
            fail("DeviceConfig.getString() with null namespace must result in "
                    + "NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that getString() fails with NullPointerException when called with null key.
     */
    @Test
    public void testGetString_nullName() {
        try {
            DeviceConfig.getString(NAMESPACE1, null, DEFAULT_VALUE);
            fail("DeviceConfig.getString() with null name must result in NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that getBoolean() for null property returns default value.
     */
    @Test
    public void testGetBoolean_empty() {
        final boolean result = DeviceConfig.getBoolean(NAMESPACE1, KEY1, DEFAULT_BOOLEAN_TRUE);
        assertEquals("DeviceConfig.getBoolean() must return default value if property is null",
                DEFAULT_BOOLEAN_TRUE, result);
    }

    /**
     * Checks that getBoolean() returns boolean representation of string saved in property.
     */
    @Test
    public void testGetBoolean_valid() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, String.valueOf(BOOLEAN_TRUE),
                /*makeDefault=*/false);

        final boolean result = DeviceConfig.getBoolean(NAMESPACE1, KEY1, DEFAULT_BOOLEAN_FALSE);
        assertEquals("DeviceConfig.getString() must return boolean equivalent value of"
                + " getProperty() when property is not null", BOOLEAN_TRUE, result);
    }

    /**
     * Checks that getBoolean() returns false for any invalid property value.
     */
    @Test
    public void testGetBoolean_invalid() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, INVALID_BOOLEAN, /*makeDefault=*/false);

        final boolean result = DeviceConfig.getBoolean(NAMESPACE1, KEY1, DEFAULT_BOOLEAN_TRUE);
        // Anything non-null other than case insensitive "true" parses to false.
        assertEquals("DeviceConfig.getBoolean() must return boolean equivalent value of"
                + " getProperty() when property is not null", BOOLEAN_FALSE, result);
    }

    /**
     * Checks that getBoolean() fails with NullPointerException when called with null namespace.
     */
    @Test
    public void testGetBoolean_nullNamespace() {
        try {
            DeviceConfig.getBoolean(null, KEY1, DEFAULT_BOOLEAN_TRUE);
            fail("DeviceConfig.getBoolean() with null namespace must result in "
                    + "NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that getBoolean() fails with NullPointerException when called with null name.
     */
    @Test
    public void testGetBoolean_nullName() {
        try {
            DeviceConfig.getBoolean(NAMESPACE1, null, DEFAULT_BOOLEAN_TRUE);
            fail("DeviceConfig.getBoolean() with null name must result in NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that getInt() for null property returns default value.
     */
    @Test
    public void testGetInt_empty() {
        final int result = DeviceConfig.getInt(NAMESPACE1, KEY1, DEFAULT_INT);
        assertEquals("DeviceConfig.getInt() must return default value if property is null",
                DEFAULT_INT, result);
    }

    /**
     * Checks that getInt() returns integer representation of string saved in property.
     */
    @Test
    public void testGetInt_valid() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, String.valueOf(VALID_INT),
                /*makeDefault=*/false);

        final int result = DeviceConfig.getInt(NAMESPACE1, KEY1, DEFAULT_INT);
        assertEquals("DeviceConfig.getInt() must return integer equivalent value of"
                + " getProperty() when property is not null", VALID_INT, result);
    }

    /**
     * Checks that getInt() returns default value if property is not well-formed integer value.
     */
    @Test
    public void testGetInt_invalid() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, INVALID_INT, /*makeDefault=*/false);

        final int result = DeviceConfig.getInt(NAMESPACE1, KEY1, DEFAULT_INT);
        // Failure to parse results in using the default value
        assertEquals("DeviceConfig.getInt() must return integer equivalent value of"
                + " getProperty() when property is not null", DEFAULT_INT, result);
    }

    /**
     * Checks that getInt() fails with NullPointerException when called with null namespace.
     */
    @Test
    public void testGetInt_nullNamespace() {
        try {
            DeviceConfig.getInt(null, KEY1, VALID_INT);
            fail("DeviceConfig.getInt() with null namespace must result in NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that getInt() fails with NullPointerException when called with null name.
     */
    @Test
    public void testGetInt_nullName() {
        try {
            DeviceConfig.getInt(NAMESPACE1, null, VALID_INT);
            fail("DeviceConfig.getInt() with null name must result in NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that getLong() for null property returns default value.
     */
    @Test
    public void testGetLong_empty() {
        final long result = DeviceConfig.getLong(NAMESPACE1, KEY1, DEFAULT_LONG);
        assertEquals("DeviceConfig.getLong() must return default value if property is null",
                DEFAULT_LONG, result);
    }

    /**
     * Checks that getLong() returns long representation of string saved in property.
     */
    @Test
    public void testGetLong_valid() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, String.valueOf(VALID_LONG),
                /*makeDefault=*/false);

        final long result = DeviceConfig.getLong(NAMESPACE1, KEY1, DEFAULT_LONG);
        assertEquals("DeviceConfig.getLong() must return long equivalent value of"
                + " getProperty() when property is not null", VALID_LONG, result);
    }

    /**
     * Checks that getLong() returns default value if property is not well-formed long value.
     */
    @Test
    public void testGetLong_invalid() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, INVALID_LONG, /*makeDefault=*/false);

        final long result = DeviceConfig.getLong(NAMESPACE1, KEY1, DEFAULT_LONG);
        // Failure to parse results in using the default value
        assertEquals("DeviceConfig.getLong() must return long equivalent value of"
                + " getProperty() when property is not null", DEFAULT_LONG, result);
    }

    /**
     * Checks that getLong() fails with NullPointerException when called with null namespace.
     */
    @Test
    public void testGetLong_nullNamespace() {
        try {
            DeviceConfig.getLong(null, KEY1, DEFAULT_LONG);
            fail("DeviceConfig.getLong() with null namespace must result in "
                    + "NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that getLong() fails with NullPointerException when called with null name.
     */
    @Test
    public void testGetLong_nullName() {
        try {
            DeviceConfig.getLong(NAMESPACE1, null, 0);
            fail("DeviceConfig.getLong() with null name must result in NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that getFloat() for null property returns default value.
     */
    @Test
    public void testGetFloat_empty() {
        final float result = DeviceConfig.getFloat(NAMESPACE1, KEY1, DEFAULT_FLOAT);
        assertEquals("DeviceConfig.getFloat() must return default value if property is null",
                DEFAULT_FLOAT, result, 0.0);
    }

    /**
     * Checks that getFloat() returns float representation of string saved in property.
     */
    @Test
    public void testGetFloat_valid() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, String.valueOf(VALID_FLOAT),
                /*makeDefault=*/false);

        final float result = DeviceConfig.getFloat(NAMESPACE1, KEY1, DEFAULT_FLOAT);
        assertEquals("DeviceConfig.getFloat() must return float equivalent value of"
                + " getProperty() when property is not null", VALID_FLOAT, result, 0.0);
    }

    /**
     * Checks that getFloat() returns default value if property is not well-formed float value.
     */
    @Test
    public void testGetFloat_invalid() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, INVALID_FLOAT, /*makeDefault=*/false);

        final float result = DeviceConfig.getFloat(NAMESPACE1, KEY1, DEFAULT_FLOAT);
        // Failure to parse results in using the default value
        assertEquals("DeviceConfig.getFloat() must return float equivalent value of"
                + " getProperty() when property is not null", DEFAULT_FLOAT, result, 0.0f);
    }

    /**
     * Checks that getFloat() fails with NullPointerException when called with null namespace.
     */
    @Test
    public void testGetFloat_nullNamespace() {
        try {
            DeviceConfig.getFloat(null, KEY1, DEFAULT_FLOAT);
            fail("DeviceConfig.getFloat() with null namespace must result in "
                    + "NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that getFloat() fails with NullPointerException when called with null name.
     */
    @Test
    public void testGetFloat_nullName() {
        try {
            DeviceConfig.getFloat(NAMESPACE1, null, DEFAULT_FLOAT);
            fail("DeviceConfig.getFloat() with null name must result in NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that setProperty() fails with NullPointerException when called with null namespace.
     */
    @Test
    public void testSetProperty_nullNamespace() {
        try {
            DeviceConfig.setProperty(null, KEY1, DEFAULT_VALUE, /*makeDefault=*/false);
            fail("DeviceConfig.setProperty() with null namespace must result in "
                    + "NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that setProperty() fails with NullPointerException when called with null name.
     */
    @Test
    public void testSetProperty_nullName() {
        try {
            DeviceConfig.setProperty(NAMESPACE1, null, DEFAULT_VALUE, /*makeDefault=*/false);
            fail("DeviceConfig.setProperty() with null name must result in NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    /**
     * Checks that Properties.getString() for null property returns default value.
     */
    @Test
    public void testGetPropertiesString_empty() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, VALUE1);
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, null);
        final String result = properties.getString(KEY1, DEFAULT_VALUE);
        assertEquals("DeviceConfig.Properties.getString() must return default value if property "
                        + "is null", DEFAULT_VALUE, result);
    }

    /**
     * Checks that Properties.getString() for null property returns default value even if it is
     * null.
     */
    @Test
    public void testGetPropertiesString_nullDefault() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, DEFAULT_VALUE);
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, null);
        final String result = properties.getString(KEY1, null);
        assertEquals("DeviceConfig.Properties.getString() must return default value if property is "
                        + "null", null, result);
    }

    /**
     * Checks that Properties.getString() returns string saved in property.
     */
    @Test
    public void testGetPropertiesString_nonEmpty() {
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, VALUE1);

        final String result = properties.getString(KEY1, DEFAULT_VALUE);
        assertEquals("DeviceConfig.Properties.getString() must return same value as getProperty() "
                + "when property is not null", VALUE1, result);
    }

    /**
     * Checks that Properties.getBoolean() for null property returns default value.
     */
    @Test
    public void testGetPropertiesBoolean_empty() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, String.valueOf(BOOLEAN_TRUE));
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, null);
        final boolean result = properties.getBoolean(KEY1, DEFAULT_BOOLEAN_TRUE);
        assertEquals("DeviceConfig.Properties.getBoolean() must return default value if property "
                        + "is null", DEFAULT_BOOLEAN_TRUE, result);
    }

    /**
     * Checks that Properties.getBoolean() returns boolean representation of string saved in
     * property.
     */
    @Test
    public void testGetPropertiesBoolean_valid() {
        final Properties properties = setPropertiesAndAssertSuccessfulChange(
                NAMESPACE1, KEY1, String.valueOf(BOOLEAN_TRUE));
        final boolean result = properties.getBoolean(KEY1, DEFAULT_BOOLEAN_FALSE);
        assertEquals("DeviceConfig.Properties.getString() must return boolean equivalent value of"
                + " getProperty() when property is not null", BOOLEAN_TRUE, result);
    }

    /**
     * Checks that Properties.getBoolean() returns false for any invalid (non parselable) property
     * value.
     */
    @Test
    public void testGetPropertiesBoolean_invalid() {
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, INVALID_BOOLEAN);

        final boolean result = properties.getBoolean(KEY1, DEFAULT_BOOLEAN_TRUE);
        // Anything non-null other than case insensitive "true" parses to false.
        assertEquals("DeviceConfig.Properties.getBoolean() must return boolean equivalent value of"
                + " getProperty() when property is not null", BOOLEAN_FALSE, result);
    }

    /**
     * Checks that Properties.getInt() for null property returns default value.
     */
    @Test
    public void testGetPropertiesInt_empty() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, String.valueOf(VALID_INT));
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, null);

        final int result = properties.getInt(KEY1, DEFAULT_INT);
        assertEquals("DeviceConfig.Properties.getInt() must return default value if property is "
                        + "null", DEFAULT_INT, result);
    }

    /**
     * Checks that Properties.getInt() returns integer representation of string saved in property.
     */
    @Test
    public void testGetPropertiesInt_valid() {
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, String.valueOf(VALID_INT));

        final int result = properties.getInt(KEY1, DEFAULT_INT);
        assertEquals("DeviceConfig.Properties.getInt() must return integer equivalent value of"
                + " getProperty() when property is not null", VALID_INT, result);
    }

    /**
     * Checks that Properties.getInt() returns default value if property is not well-formed integer
     * value.
     */
    @Test
    public void testGetPropertiesInt_invalid() {
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, INVALID_INT);

        final int result = properties.getInt(KEY1, DEFAULT_INT);
        // Failure to parse results in using the default value
        assertEquals("DeviceConfig.Properties.getInt() must return integer equivalent value of"
                + " getProperty() when property is not null", DEFAULT_INT, result);
    }

    /**
     * Checks that Properties.getLong() for null property returns default value.
     */
    @Test
    public void testGetPropertiesLong_empty() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, String.valueOf(VALID_LONG));
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, null);

        final long result = properties.getLong(KEY1, DEFAULT_LONG);
        assertEquals("DeviceConfig.Properties.getLong() must return default value if property is "
                        + "null", DEFAULT_LONG, result);
    }

    /**
     * Checks that Properties.getLong() returns long representation of string saved in property.
     */
    @Test
    public void testGetPropertiesLong_valid() {
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, String.valueOf(VALID_LONG));

        final long result = properties.getLong(KEY1, DEFAULT_LONG);
        assertEquals("DeviceConfig.Properties.getLong() must return long equivalent value of"
                + " getProperty() when property is not null", VALID_LONG, result);
    }

    /**
     * Checks that Properties.getLong() returns default value if property is not well-formed long
     * value.
     */
    @Test
    public void testGetPropertiesLong_invalid() {
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, INVALID_LONG);

        final long result = properties.getLong(KEY1, DEFAULT_LONG);
        // Failure to parse results in using the default value
        assertEquals("DeviceConfig.Properties.getLong() must return long equivalent value of"
                + " getProperty() when property is not null", DEFAULT_LONG, result);
    }

    /**
     * Checks that Properties.getFloat() for null property returns default value.
     */
    @Test
    public void testGetPropertiesFloat_empty() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, String.valueOf(VALID_FLOAT));
        final Properties properties =
                setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, null);
        final float result = properties.getFloat(KEY1, DEFAULT_FLOAT);
        assertEquals("DeviceConfig.Properties.getFloat() must return default value if property is "
                        + "null", DEFAULT_FLOAT, result, 0.0f);
    }

    /**
     * Checks that Properties.getFloat() returns float representation of string saved in property.
     */
    @Test
    public void testGetPropertiesFloat_valid() {
        final Properties properties = setPropertiesAndAssertSuccessfulChange(
                NAMESPACE1, KEY1, String.valueOf(VALID_FLOAT));

        final float result = properties.getFloat(KEY1, DEFAULT_FLOAT);
        assertEquals("DeviceConfig.Properties.getFloat() must return float equivalent value of"
                + " getProperty() when property is not null", VALID_FLOAT, result, 0.0f);
    }

    /**
     * Checks that Properties.getFloat() returns default value if property is not well-formed float
     * value.
     */
    @Test
    public void testGetPropertiesFloat_invalid() {
        final Properties properties = setPropertiesAndAssertSuccessfulChange(
                NAMESPACE1, KEY1, INVALID_FLOAT);

        final float result = properties.getFloat(KEY1, DEFAULT_FLOAT);
        // Failure to parse results in using the default value
        assertEquals("DeviceConfig.Properties.getFloat() must return float equivalent value of"
                + " getProperty() when property is not null", DEFAULT_FLOAT, result, 0.0f);
    }

    @Test
    public void testDeleteProperty_nullNamespace() {
        try {
            DeviceConfig.deleteProperty(null, KEY1);
            fail("DeviceConfig.deleteProperty() with null namespace must result in "
                    + "NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    @Test
    public void testDeleteProperty_nullName() {
        try {
            DeviceConfig.deleteProperty(NAMESPACE1, null);
            fail("DeviceConfig.deleteProperty() with null name must result in "
                    + "NullPointerException");
        } catch (NullPointerException e) {
            // expected
        }
    }

    @Test
    public void testDeletePropertyString() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, VALUE1);
        deletePropertyAndAssertSuccessfulChange(NAMESPACE1, KEY1);
        assertEquals("DeviceConfig.Properties.getString() must return default value if "
                + "property is deleted", DEFAULT_VALUE,
                DeviceConfig.getProperties(NAMESPACE1, KEY1).getString(KEY1, DEFAULT_VALUE));
    }

    @Test
    public void testDeletePropertyBoolean() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, String.valueOf(BOOLEAN_TRUE));
        deletePropertyAndAssertSuccessfulChange(NAMESPACE1, KEY1);
        assertEquals("DeviceConfig.Properties.getBoolean() must return default value if "
                        + "property is deleted", BOOLEAN_FALSE,
                DeviceConfig.getProperties(NAMESPACE1, KEY1).getBoolean(KEY1,
                        DEFAULT_BOOLEAN_FALSE));
    }

    @Test
    public void testDeletePropertyInt() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, String.valueOf(VALID_INT));
        deletePropertyAndAssertSuccessfulChange(NAMESPACE1, KEY1);
        assertEquals("DeviceConfig.Properties.getInt() must return default value if "
                        + "property is deleted", DEFAULT_INT,
                DeviceConfig.getProperties(NAMESPACE1, KEY1).getInt(KEY1, DEFAULT_INT));
    }

    @Test
    public void testDeletePropertyLong() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, String.valueOf(VALID_LONG));
        deletePropertyAndAssertSuccessfulChange(NAMESPACE1, KEY1);
        assertEquals("DeviceConfig.Properties.getLong() must return default value if "
                        + "property is deleted", DEFAULT_LONG,
                DeviceConfig.getProperties(NAMESPACE1, KEY1).getLong(KEY1, DEFAULT_LONG));
    }

    @Test
    public void testDeletePropertyFloat() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, String.valueOf(VALID_FLOAT));
        deletePropertyAndAssertSuccessfulChange(NAMESPACE1, KEY1);
        assertEquals("DeviceConfig.Properties.getString() must return default value if "
                        + "property is deleted", DEFAULT_FLOAT,
                DeviceConfig.getProperties(NAMESPACE1, KEY1).getFloat(KEY1, DEFAULT_FLOAT), 0.0f);
    }

    @Test
    public void testDeleteProperty_withNonExistingProperty() {
        assertNull(DeviceConfig.getProperty(NAMESPACE1, KEY_NON_EXISTING));
        // Test that deletion returns true when the key doesn't exist
        deletePropertyAndAssertNoChange(NAMESPACE1, KEY_NON_EXISTING);
    }

    @Test
    public void testDeleteProperty_withUndeletedProperty() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, VALUE1);
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY2, VALUE2);
        assertEquals(VALUE1, DeviceConfig.getProperty(NAMESPACE1, KEY1));
        assertEquals(VALUE2, DeviceConfig.getProperty(NAMESPACE1, KEY2));
        final Properties propertiesBeforeDeletion = DeviceConfig.getProperties(
                NAMESPACE1, KEY1, KEY2);
        assertEquals(VALUE1, propertiesBeforeDeletion.getString(KEY1, DEFAULT_VALUE));
        assertEquals(VALUE2, propertiesBeforeDeletion.getString(KEY2, DEFAULT_VALUE));
        // Only delete one property, leaving another one undeleted
        final Properties propertiesAfterDeletion = deletePropertyAndAssertSuccessfulChange(
                NAMESPACE1, KEY1);
        final String result = DeviceConfig.getString(NAMESPACE1, KEY1, DEFAULT_VALUE);
        assertEquals("DeviceConfig.getString() must return default value if property is "
                + "deleted", DEFAULT_VALUE, result);
        assertNull("DeviceConfig.getProperty() must return null if property is deleted",
                DeviceConfig.getProperty(NAMESPACE1, KEY1));
        assertEquals(VALUE2, DeviceConfig.getProperty(NAMESPACE1, KEY2));
        assertEquals("DeviceConfig.Properties.getString() must return default value if "
                + "property is deleted", DEFAULT_VALUE, propertiesAfterDeletion.getString(KEY1,
                DEFAULT_VALUE));
        assertEquals(VALUE2, propertiesBeforeDeletion.getString(KEY2, DEFAULT_VALUE));
    }

    /**
     * Test that properties listener is successfully registered and provides callbacks on value
     * change when DeviceConfig.setProperty is called.
     */
    @Test
    public void testPropertiesListener_setProperty() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, VALUE1);
    }

    /**
     * Test that properties listener is successfully registered and provides callbacks on value
     * change when DeviceConfig.setProperties is called.
     */
    @Test
    public void testPropertiesListener_setProperties() throws Exception {
        Properties properties = new Properties.Builder(NAMESPACE1)
                .setString(KEY1, VALUE1).setInt(KEY2, VALID_INT).build();
        setPropertiesAndAssertSuccessfulChange(properties);
    }

    /**
     * Test that properties listener is successfully registered and provides callbacks on value
     * change when DeviceConfig.deleteProperty is called.
     */
    @Test
    public void testPropertiesListener_deleteProperty() {
        setPropertiesAndAssertSuccessfulChange(NAMESPACE1, KEY1, VALUE1);
        deletePropertyAndAssertSuccessfulChange(NAMESPACE1, KEY1);
    }

    /**
     * Test that two properties listeners subscribed to the same namespace are successfully
     * registered and unregistered while receiving correct updates in all states.
     */
    @Test
    public void testTwoPropertiesListenersSameNamespace() {
        final List<PropertyUpdate> receivedUpdates1 = new ArrayList<>();
        final List<PropertyUpdate> receivedUpdates2 = new ArrayList<>();

        OnPropertiesChangedListener listener1 = createOnPropertiesChangedListener(receivedUpdates1);
        OnPropertiesChangedListener listener2 = createOnPropertiesChangedListener(receivedUpdates2);

        DeviceConfig.addOnPropertiesChangedListener(NAMESPACE1, sExecutor, listener1);
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE1, /*makeDefault=*/false);

        waitForListenerUpdateOrTimeout(receivedUpdates1, /*expectedTotalUpdatesCount=*/1);
        waitForListenerUpdateOrTimeout(receivedUpdates2, /*expectedTotalUpdatesCount=*/0);

        assertEquals("OnPropertiesListener did not receive expected update",
                receivedUpdates1.size(), /*expectedTotalUpdatesCount=*/1);
        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates2.size(), /*expectedTotalUpdatesCount=*/0);
        receivedUpdates1.get(0).assertEqual(NAMESPACE1, KEY1, VALUE1);

        DeviceConfig.addOnPropertiesChangedListener(NAMESPACE1, sExecutor, listener2);
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE2, /*makeDefault=*/false);

        waitForListenerUpdateOrTimeout(receivedUpdates1, /*expectedTotalUpdatesCount=*/2);
        waitForListenerUpdateOrTimeout(receivedUpdates2, /*expectedTotalUpdatesCount=*/1);

        assertEquals("OnPropertiesListener did not receive expected update",
                receivedUpdates1.size(), 2);
        assertEquals("OnPropertiesListener did not receive expected update",
                receivedUpdates2.size(), 1);
        receivedUpdates1.get(1).assertEqual(NAMESPACE1, KEY1, VALUE2);
        receivedUpdates2.get(0).assertEqual(NAMESPACE1, KEY1, VALUE2);

        DeviceConfig.removeOnPropertiesChangedListener(listener1);
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE1, /*makeDefault=*/false);

        waitForListenerUpdateOrTimeout(receivedUpdates2, /*expectedTotalUpdatesCount=*/2);
        waitForListenerUpdateOrTimeout(receivedUpdates1, /*expectedTotalUpdatesCount=*/2);

        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates1.size(), 2);
        assertEquals("OnPropertiesListener did not receive expected update",
                receivedUpdates2.size(), 2);

        receivedUpdates2.get(1).assertEqual(NAMESPACE1, KEY1, VALUE1);

        DeviceConfig.removeOnPropertiesChangedListener(listener2);
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE2, /*makeDefault=*/false);

        waitForListenerUpdateOrTimeout(receivedUpdates2, /*expectedTotalUpdatesCount=*/2);
        waitForListenerUpdateOrTimeout(receivedUpdates1, /*expectedTotalUpdatesCount=*/2);

        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates1.size(), 2);
        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates2.size(), 2);
    }

    /**
     * Test that two properties listeners subscribed to different namespaces are successfully
     * registered and unregistered while receiving correct updates in all states.
     */
    @Test
    public void testTwoPropertiesListenersDifferentNamespace() {
        final List<PropertyUpdate> receivedUpdates1 = new ArrayList<>();
        final List<PropertyUpdate> receivedUpdates2 = new ArrayList<>();

        OnPropertiesChangedListener listener1 = createOnPropertiesChangedListener(receivedUpdates1);
        OnPropertiesChangedListener listener2 = createOnPropertiesChangedListener(receivedUpdates2);

        DeviceConfig.addOnPropertiesChangedListener(NAMESPACE1, sExecutor, listener1);
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE1, /*makeDefault=*/false);

        waitForListenerUpdateOrTimeout(receivedUpdates1, /*expectedTotalUpdatesCount=*/1);
        waitForListenerUpdateOrTimeout(receivedUpdates2, /*expectedTotalUpdatesCount=*/0);

        assertEquals("OnPropertiesListener did not receive expected update",
                receivedUpdates1.size(), 1);
        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates2.size(), 0);
        receivedUpdates1.get(0).assertEqual(NAMESPACE1, KEY1, VALUE1);

        DeviceConfig.addOnPropertiesChangedListener(NAMESPACE2, sExecutor, listener2);
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE2, /*makeDefault=*/false);

        waitForListenerUpdateOrTimeout(receivedUpdates1, /*expectedTotalUpdatesCount=*/2);
        waitForListenerUpdateOrTimeout(receivedUpdates2, /*expectedTotalUpdatesCount=*/0);

        assertEquals("OnPropertiesListener did not receive expected update",
                receivedUpdates1.size(), 2);
        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates2.size(), 0);
        receivedUpdates1.get(1).assertEqual(NAMESPACE1, KEY1, VALUE2);

        DeviceConfig.setProperty(NAMESPACE2, KEY1, VALUE1, /*makeDefault=*/false);
        waitForListenerUpdateOrTimeout(receivedUpdates2, /*expectedTotalUpdatesCount=*/1);
        waitForListenerUpdateOrTimeout(receivedUpdates1, /*expectedTotalUpdatesCount=*/2);

        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates1.size(), 2);
        assertEquals("OnPropertiesListener did not receive expected update",
                receivedUpdates2.size(), 1);

        receivedUpdates2.get(0).assertEqual(NAMESPACE2, KEY1, VALUE1);

        DeviceConfig.removeOnPropertiesChangedListener(listener1);
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE1, /*makeDefault=*/false);

        waitForListenerUpdateOrTimeout(receivedUpdates2, /*expectedTotalUpdatesCount=*/1);
        waitForListenerUpdateOrTimeout(receivedUpdates1, /*expectedTotalUpdatesCount=*/2);

        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates1.size(), 2);
        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates2.size(), 1);

        DeviceConfig.setProperty(NAMESPACE2, KEY1, VALUE2, /*makeDefault=*/false);
        waitForListenerUpdateOrTimeout(receivedUpdates2, /*expectedTotalUpdatesCount=*/2);
        waitForListenerUpdateOrTimeout(receivedUpdates1, /*expectedTotalUpdatesCount=*/2);

        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates1.size(), 2);
        assertEquals("OnPropertiesListener did not receive expected update",
                receivedUpdates2.size(), 2);

        receivedUpdates2.get(1).assertEqual(NAMESPACE2, KEY1, VALUE2);
        DeviceConfig.removeOnPropertiesChangedListener(listener2);

        waitForListenerUpdateOrTimeout(receivedUpdates2, /*expectedTotalUpdatesCount=*/2);
        waitForListenerUpdateOrTimeout(receivedUpdates1, /*expectedTotalUpdatesCount=*/2);

        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates1.size(), 2);
        assertEquals("OnPropertiesListener received unexpected update",
                receivedUpdates2.size(), 2);
    }

    /**
     * Test that reset to package default successfully resets values.
     */
    @Test
    @DisabledOnRavenwood(reason = "DeviceConfig#resetToDefaults is not supported")
    public void testResetToPackageDefaults() {
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE1, /*makeDefault=*/true);
        DeviceConfig.setProperty(NAMESPACE1, KEY1, VALUE2, /*makeDefault=*/false);

        assertEquals(DeviceConfig.getProperty(NAMESPACE1, KEY1), VALUE2);

        DeviceConfig.resetToDefaults(RESET_MODE_PACKAGE_DEFAULTS, NAMESPACE1);

        assertEquals(DeviceConfig.getProperty(NAMESPACE1, KEY1), VALUE1);
    }

    /**
     * Test updating syncDisabledMode.
     */
    @Test
    public void testSetSyncDisabledMode() {
        DeviceConfig.setSyncDisabledMode(SYNC_DISABLED_MODE_NONE);
        assertEquals(SYNC_DISABLED_MODE_NONE, DeviceConfig.getSyncDisabledMode());
        DeviceConfig.setSyncDisabledMode(RESET_MODE_PACKAGE_DEFAULTS);
        assertEquals(RESET_MODE_PACKAGE_DEFAULTS, DeviceConfig.getSyncDisabledMode());
    }


    /**
     * Test getting public name spaces.
     */
    @Test
    public void testGetPublicNameSpace() {
        List<String> publicNameSpaces = Arrays.asList("textclassifier", "runtime", "statsd_java",
                "statsd_java_boot", "selection_toolbar", "autofill",
                "device_policy_manager", "content_capture");

        assertTrue(DeviceConfig.getPublicNamespaces().containsAll(publicNameSpaces));
    }

    /**
     * Test set monitor callback.
     */
    @Test
    @DisabledOnRavenwood(reason = "Monitor callback is not supported")
    public void testSetMonitorCallback() {
        final CountDownLatch latch1 = new CountDownLatch(1);
        final TestMonitorCallback callback1 = new TestMonitorCallback(latch1, NAMESPACE1);

        DeviceConfig.setMonitorCallback(
                sContext.getContentResolver(), Executors.newSingleThreadExecutor(), callback1);
        try {
            DeviceConfig.setProperties(new Properties.Builder(NAMESPACE1)
                    .setString(KEY1, VALUE1).setString(KEY2, VALUE2).build());
        } catch (DeviceConfig.BadConfigException e) {
            fail("Callback set strings" + e.toString());
        }

        try {
            if (!latch1.await(OPERATION_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                fail("Namespace update callback was not called");
            }
        } catch (InterruptedException e) {
            fail("Namespace update callback was not called due to interruption" + e.toString());
        }
        assertEquals(callback1.onNamespaceUpdateCalls, 1);
        assertEquals(callback1.onDeviceConfigAccessCalls, 0);

        final CountDownLatch latch2 = new CountDownLatch(1);
        final TestMonitorCallback callback2 = new TestMonitorCallback(latch2, NAMESPACE1);
        DeviceConfig.setMonitorCallback(
                sContext.getContentResolver(), Executors.newSingleThreadExecutor(), callback2);

        DeviceConfig.getString(NAMESPACE1, KEY1, null);

        try {
            if (!latch2.await(OPERATION_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                fail("Access callback was not called");
            }
        } catch (InterruptedException e) {
            fail("Access callback was not called due to interruption" + e.toString());
        }
        assertEquals(callback2.onNamespaceUpdateCalls, 0);
        assertEquals(callback2.onDeviceConfigAccessCalls, 1);

        DeviceConfig.clearMonitorCallback(sContext.getContentResolver());
    }

    /**
     * Test clear monitor callback.
     */
    @Test
    @DisabledOnRavenwood(reason = "Monitor callback is not supported")
    public void testClearMonitorCallback() {
        final CountDownLatch latch = new CountDownLatch(2);
        final TestMonitorCallback callback = new TestMonitorCallback(latch, NAMESPACE1);

        DeviceConfig.setMonitorCallback(sContext.getContentResolver(),
                Executors.newSingleThreadExecutor(), callback);
        DeviceConfig.clearMonitorCallback(sContext.getContentResolver());
        // Reading properties triggers the monitor callback function.
        DeviceConfig.getString(NAMESPACE1, KEY1, null);
        try {
            DeviceConfig.setProperties(new Properties.Builder(NAMESPACE1)
                    .setString(KEY1, VALUE1).setString(KEY2, VALUE2).build());
        } catch (DeviceConfig.BadConfigException e) {
            fail("Callback set strings" + e.toString());
        }

        try {
            if (latch.await(OPERATION_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                fail("Callback function was called while it has been cleared");
            }
        } catch (InterruptedException e) {
            // this part is executed when an exception (in this example InterruptedException) occurs
            fail("un expected interruption occur" + e.toString());
        }
        assertEquals(callback.onNamespaceUpdateCalls, 0);
        assertEquals(callback.onDeviceConfigAccessCalls, 0);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_DUMP_IMPROVEMENTS)
    public void testDump_empty() throws Exception {
        expect.withMessage("dump()").that(dump())
            .isEqualTo(DUMP_PREFIX + "0 listeners for 0 namespaces:\n");
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_DUMP_IMPROVEMENTS)
    public void testDump_invalidArgs() throws Exception {

        // Should have 1 extra argument
        assertThrows(IllegalArgumentException.class, () -> dump(DUMP_ARG_NAMESPACE));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_DUMP_IMPROVEMENTS)
    public void testDump_withListeners() throws Exception {
        var listener1 = new TestOnPropertiesChangedListener();
        var listener2 = new TestOnPropertiesChangedListener();
        var listener3 = new TestOnPropertiesChangedListener();

        DeviceConfig.addOnPropertiesChangedListener(NAMESPACE1, Runnable::run, listener1);
        DeviceConfig.addOnPropertiesChangedListener(NAMESPACE1, Runnable::run, listener2);
        DeviceConfig.addOnPropertiesChangedListener(NAMESPACE1, Runnable::run, listener3);
        // Next call will remove listener1 from NAMESPACE1
        DeviceConfig.addOnPropertiesChangedListener(NAMESPACE2, Runnable::run, listener1);

        String dumpForAllListeners = DUMP_PREFIX
                + "3 listeners for 2 namespaces:\n"
                + DUMP_PREFIX + NAMESPACE1 + ": 2 listeners\n"
                + DUMP_PREFIX + DUMP_PREFIX + listener2 + "\n"
                + DUMP_PREFIX + DUMP_PREFIX + listener3 + "\n"
                + DUMP_PREFIX + NAMESPACE2 + ": 1 listeners\n"
                + DUMP_PREFIX + DUMP_PREFIX + listener1 + "\n";

        // Dump without args first
        expect.withMessage("dump()").that(dump()).isEqualTo(dumpForAllListeners);

        // Then argument that would not match
        String arg0 = DUMP_ARG_NAMESPACE;
        String arg1 = "ARRRRRRGH!!!!";
        expect.withMessage("dump(%s, %s)", arg0, arg1).that(dump(arg0, arg1))
                .isEqualTo(DUMP_PREFIX + "0 listeners for 0 namespaces:\n");

        // Then arg which's a substring of all listeners
        arg1 = "";
        expect.withMessage("dump(%s, %s)", arg0, arg1).that(dump(arg0, arg1))
                .isEqualTo(dumpForAllListeners);

        arg1 = "namespace";
        expect.withMessage("dump(%s, %s)", arg0, arg1).that(dump(arg0, arg1))
                .isEqualTo(dumpForAllListeners);

        arg1 = "name";
        expect.withMessage("dump(%s, %s)", arg0, arg1).that(dump(arg0, arg1))
                .isEqualTo(dumpForAllListeners);

        arg1 = "space";
        expect.withMessage("dump(%s, %s)", arg0, arg1).that(dump(arg0, arg1))
                .isEqualTo(dumpForAllListeners);

        // Finally, use a specific value
        arg1 = NAMESPACE1;
        expect.withMessage("dump(%s, %s)", arg0, arg1).that(dump(arg0, arg1)).isEqualTo(DUMP_PREFIX
                + "2 listeners for 1 namespaces:\n"
                + DUMP_PREFIX + NAMESPACE1 + ": 2 listeners\n"
                + DUMP_PREFIX + DUMP_PREFIX + listener2 + "\n"
                + DUMP_PREFIX + DUMP_PREFIX + listener3 + "\n");
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_DEVICE_CONFIG_WRITABLE_NAMESPACES_API)
    public void testGetAdbWritableNamespaces_returnsNamespaces() {
        Set<String> namespaces = DeviceConfig.getAdbWritableNamespaces();

        assertTrue(namespaces.size() > 0);
    }

    private class TestMonitorCallback implements DeviceConfig.MonitorCallback {
        public int onNamespaceUpdateCalls = 0;
        public int onDeviceConfigAccessCalls = 0;
        public CountDownLatch latch;
        private final String mTargetNamespace;

        TestMonitorCallback(CountDownLatch latch, String targetNamespace) {
            this.latch = latch;
            this.mTargetNamespace = targetNamespace;
        }

        public void onNamespaceUpdate(String updatedNamespace) {
            if (mTargetNamespace.equals(updatedNamespace)) {
                onNamespaceUpdateCalls++;
                latch.countDown();
            }
        }

        public void onDeviceConfigAccess(String callingPackage, String namespace) {
            if (mTargetNamespace.equals(namespace)) {
                onDeviceConfigAccessCalls++;
                latch.countDown();
            }
        }
    }

    private OnPropertiesChangedListener createOnPropertiesChangedListener(
            List<PropertyUpdate> receivedUpdates) {
        return new TestOnPropertiesChangedListener(receivedUpdates);
    }


    private final class TestOnPropertiesChangedListener
            extends OnPropertiesChangedListenerForTests {
        private final List<PropertyUpdate> mReceivedUpdates;

        TestOnPropertiesChangedListener() {
            this(/* receivedUpdates= */ null);
        }

        TestOnPropertiesChangedListener(List<PropertyUpdate> receivedUpdates) {
            super(testName);
            mReceivedUpdates = receivedUpdates;
        }

        @Override
        public void onPropertiesChanged(Properties properties) {
            super.onPropertiesChanged(properties);

            if (mReceivedUpdates != null) {
                synchronized (mLock) {
                    mReceivedUpdates.add(new PropertyUpdate(properties));
                    mLock.notifyAll();
                }
            }
        }

        @Override
        protected void decorateToString(StringBuilder toString) {
            if (mReceivedUpdates != null) {
                toString.append(", received ").append(mReceivedUpdates.size()).append(" updates");
            }
        }
    }

    private void waitForListenerUpdateOrTimeout(
            List<PropertyUpdate> receivedUpdates, int expectedTotalUpdatesCount) {

        final long startTimeMillis = SystemClock.uptimeMillis();
        synchronized (mLock) {
            while (true) {
                if (receivedUpdates.size() >= expectedTotalUpdatesCount) {
                    return;
                }
                final long elapsedTimeMillis = SystemClock.uptimeMillis() - startTimeMillis;
                if (elapsedTimeMillis >= WAIT_FOR_PROPERTY_CHANGE_TIMEOUT_MILLIS) {
                    return;
                }
                final long remainingTimeMillis = WAIT_FOR_PROPERTY_CHANGE_TIMEOUT_MILLIS
                        - elapsedTimeMillis;
                try {
                    mLock.wait(remainingTimeMillis);
                } catch (InterruptedException ie) {
                    /* ignore */
                }
            }
        }
    }

    private Properties setPropertiesAndAssertSuccessfulChange(String setNamespace, String setName,
            String setValue) {
        final List<PropertyUpdate> receivedUpdates = new ArrayList<>();
        OnPropertiesChangedListener changeListener = createOnPropertiesChangedListener(receivedUpdates);

        DeviceConfig.addOnPropertiesChangedListener(setNamespace, sExecutor, changeListener);

        DeviceConfig.setProperty(setNamespace, setName, setValue, /*makeDefault=*/false);
        waitForListenerUpdateOrTimeout(receivedUpdates, 1);
        DeviceConfig.removeOnPropertiesChangedListener(changeListener);

        assertEquals("Failed to receive update to OnPropertiesChangedListener",
                1, receivedUpdates.size());
        PropertyUpdate propertiesUpdate = receivedUpdates.get(0);
        propertiesUpdate.assertEqual(setNamespace, setName, setValue);

        return propertiesUpdate.properties;
    }

    private Properties setPropertiesAndAssertSuccessfulChange(Properties properties)
            throws Exception {
        final List<PropertyUpdate> receivedUpdates = new ArrayList<>();
        OnPropertiesChangedListener changeListener
                = createOnPropertiesChangedListener(receivedUpdates);
        DeviceConfig.addOnPropertiesChangedListener(
                properties.getNamespace(), sExecutor, changeListener);

        DeviceConfig.setProperties(properties);
        waitForListenerUpdateOrTimeout(receivedUpdates, 1);
        DeviceConfig.removeOnPropertiesChangedListener(changeListener);

        assertEquals("Failed to receive update to OnPropertiesChangedListener",
                1, receivedUpdates.size());
        PropertyUpdate propertiesUpdate = receivedUpdates.get(0);
        propertiesUpdate.assertEqual(properties);

        return propertiesUpdate.properties;
    }

    private Properties deletePropertyAndAssertSuccessfulChange(String namespace, String name) {
        final List<PropertyUpdate> receivedUpdates = new ArrayList<>();
        OnPropertiesChangedListener changeListener = createOnPropertiesChangedListener(receivedUpdates);

        DeviceConfig.addOnPropertiesChangedListener(namespace, sExecutor, changeListener);

        assertTrue(DeviceConfig.deleteProperty(namespace, name));
        assertNull("DeviceConfig.getProperty() must return null if property is deleted",
                DeviceConfig.getProperty(namespace, name));
        waitForListenerUpdateOrTimeout(receivedUpdates, 1);
        DeviceConfig.removeOnPropertiesChangedListener(changeListener);

        assertEquals("Failed to receive update to OnPropertiesChangedListener",
                1, receivedUpdates.size());
        PropertyUpdate propertiesUpdate = receivedUpdates.get(0);
        propertiesUpdate.assertEqual(namespace, name, null);

        return propertiesUpdate.properties;
    }

    private Properties deletePropertyAndAssertNoChange(String namespace, String name) {
        final List<PropertyUpdate> receivedUpdates = new ArrayList<>();
        OnPropertiesChangedListener changeListener = createOnPropertiesChangedListener(
                receivedUpdates);

        DeviceConfig.addOnPropertiesChangedListener(namespace, sExecutor, changeListener);

        assertTrue(DeviceConfig.deleteProperty(namespace, name));
        assertNull("DeviceConfig.getProperty() must return null if property is deleted",
                DeviceConfig.getProperty(namespace, name));
        waitForListenerUpdateOrTimeout(receivedUpdates, 1);
        DeviceConfig.removeOnPropertiesChangedListener(changeListener);

        assertEquals("Received unexpected update to OnPropertiesChangedListener",
                0, receivedUpdates.size());
        PropertyUpdate propertiesUpdate = new PropertyUpdate(DeviceConfig.getProperties(
                namespace, ""));
        propertiesUpdate.assertEqual(namespace, name, null);

        return propertiesUpdate.properties;
    }

    private void nullifyProperty(String namespace, String key) {
        if (DeviceConfig.getString(namespace, key, null) != null) {
            deletePropertyAndAssertSuccessfulChange(namespace, key);
        }
    }

    private static void deletePropertyThrowShell(String namespace, String key) {
        InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(
                "device_config delete " + namespace + " " + key);
    }

    private static boolean isSupported() {
        return sUnsupportedReason == null;
    }

    private static class PropertyUpdate {
        Properties properties;

        PropertyUpdate(Properties properties) {
            this.properties = properties;
        }

        void assertEqual(String namespace, String name, String value) {
            Properties properties =
                    new Properties.Builder(namespace).setString(name, value).build();
            assertEqual(properties);
        }

        void assertEqual(Properties expected) {
            assertEquals(expected.getNamespace(), properties.getNamespace());
            assertEquals(expected.getKeyset().size(), properties.getKeyset().size());
            for (String key : properties.getKeyset()) {
                assertEquals(expected.getString(key, DEFAULT_VALUE),
                        properties.getString(key, DEFAULT_VALUE));
                assertEquals(expected.getBoolean(key, DEFAULT_BOOLEAN_FALSE),
                        properties.getBoolean(key, DEFAULT_BOOLEAN_FALSE));
                assertEquals(expected.getInt(key, DEFAULT_INT),
                        properties.getInt(key, DEFAULT_INT));
                assertEquals(expected.getFloat(key, DEFAULT_FLOAT),
                        properties.getFloat(key, DEFAULT_FLOAT), 0);
                assertEquals(expected.getLong(key, DEFAULT_LONG),
                        properties.getLong(key, DEFAULT_LONG));
            }
        }
    }

    private String dump(String...args) throws IOException {
        try (StringWriter sw = new StringWriter()) {
            PrintWriter pw = new PrintWriter(sw);

            DeviceConfig.dump(pw, DUMP_PREFIX, args);

            pw.flush();
            String dump = sw.toString();

            Log.v(TAG, "dump() output\n" + dump);

            return dump;
        }
    }

}
