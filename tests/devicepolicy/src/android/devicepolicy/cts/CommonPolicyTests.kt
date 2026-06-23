/*
 * Copyright (C) 2025 The Android Open Source Project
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

package android.devicepolicy.cts

import android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_LOGIN_SCREEN
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_PARENT_USER
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER
import android.app.admin.PackageIdentifier
import android.app.admin.PolicyIdentifier
import android.app.admin.RemoteDevicePolicyManager
import android.app.admin.flags.Flags
import android.app.admin.metadata.EnumPolicyMetadata
import android.app.admin.metadata.GeneratedPolicyMetadata
import android.app.admin.metadata.IntegerPolicyMetadata
import android.app.admin.metadata.ListPolicyMetadata
import android.app.admin.metadata.LongPolicyMetadata
import android.app.admin.metadata.PackagePolicyMetadata
import android.app.admin.metadata.StringPolicyMetadata
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.DeviceState
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.MatcherUtils.hasMessageThat
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import kotlin.test.fail
import org.junit.Test

/**
 * Base class containing tests that are common for every policy under test.
 *
 * This requires that the derived class is annotated with the {@code UsesEnterprisePolicies}
 * annotation.
 *
 * @param T The value type of the policy under test.
 */
@RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING)
@ApiTest(
    apis =
        [
            "android.app.admin.DevicePolicyManager#setPolicy",
            "android.app.admin.DevicePolicyManager#getPolicy",
        ]
)
public abstract class CommonPolicyTests<T> {

    /** The policy identifier for the policy under test. */
    abstract val policyIdentifier: PolicyIdentifier<T>

    /**
     * A list of valid values for the policy under test. This is used to test that the policy can be
     * set to each of these values.
     *
     * This list must contain at least one value.
     */
    abstract val validValues: List<T>

    data class InvalidValueTestCase<T>(
        val value: T,
        // A substring of the expected error message.
        val expectedError: String = "Unsupported value",
    )

    /**
     * A list of invalid values for the policy under test. This is used to test that setting the
     * policy to these values fails.
     */
    abstract val invalidValueTestCases: List<InvalidValueTestCase<T>>

    /**
     * Different test classes are not allowed to share the same {@code DeviceState} instance, so
     * derived classes must have their own {@code DeviceState} (inside a companion object) and
     * expose it through this abstact method.
     */
    abstract fun getDeviceState(): DeviceState

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_USER)
    fun scopeUser_setValueToDefault_accepted() {
        setInitialValue(POLICY_SCOPE_USER, getValidValue())
        testSetAndGet(POLICY_SCOPE_USER, null)
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_DEVICE)
    open fun scopeDevice_setValueToDefault_accepted() {
        setInitialValue(POLICY_SCOPE_DEVICE, getValidValue())
        testSetAndGet(POLICY_SCOPE_DEVICE, null)
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_PARENT_USER)
    fun scopeParentUser_setValueToDefault_accepted() {
        setInitialValue(POLICY_SCOPE_PARENT_USER, getValidValue())
        testSetAndGet(POLICY_SCOPE_PARENT_USER, null)
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_LOGIN_SCREEN)
    @RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING_LOGIN_SCREEN)
    fun scopeLoginScreen_setValueToDefault_accepted() {
        setInitialValue(POLICY_SCOPE_LOGIN_SCREEN, getValidValue())
        testSetAndGet(POLICY_SCOPE_LOGIN_SCREEN, null)
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_USER)
    fun scopeUser_setAndGetValue_accepted() {
        testSetAndGet(POLICY_SCOPE_USER, getValidValue())
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_DEVICE)
    fun scopeDevice_setAndGetValue_accepted() {
        testSetAndGet(POLICY_SCOPE_DEVICE, getValidValue())
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_PARENT_USER)
    fun scopeParentUser_setAndGetValue_accepted() {
        testSetAndGet(POLICY_SCOPE_PARENT_USER, getValidValue())
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_LOGIN_SCREEN)
    @RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING_LOGIN_SCREEN)
    fun scopeLoginScreen_setAndGetValue_accepted() {
        testSetAndGet(POLICY_SCOPE_LOGIN_SCREEN, getValidValue())
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_USER, singleTestOnly = true)
    fun scopeUser_validValues_accepted() {
        for (value in validValues) {
            testSetAndGet(POLICY_SCOPE_USER, value)
        }
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_DEVICE, singleTestOnly = true)
    fun scopeDevice_validValues_accepted() {
        for (value in validValues) {
            testSetAndGet(POLICY_SCOPE_DEVICE, value)
        }
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_PARENT_USER, singleTestOnly = true)
    fun scopeParentUser_validValues_accepted() {
        for (value in validValues) {
            testSetAndGet(POLICY_SCOPE_PARENT_USER, value)
        }
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_LOGIN_SCREEN, singleTestOnly = true)
    @RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING_LOGIN_SCREEN)
    fun scopeLoginScreen_validValues_accepted() {
        for (value in validValues) {
            testSetAndGet(POLICY_SCOPE_LOGIN_SCREEN, value)
        }
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_USER, singleTestOnly = true)
    fun scopeUser_invalidValues_rejected() {
        for (testCase in invalidValueTestCases) {
            testInvalidValue(POLICY_SCOPE_USER, testCase.value, testCase.expectedError)
        }
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_DEVICE, singleTestOnly = true)
    fun scopeDevice_invalidValues_rejected() {
        for (testCase in invalidValueTestCases) {
            testInvalidValue(POLICY_SCOPE_DEVICE, testCase.value, testCase.expectedError)
        }
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_PARENT_USER, singleTestOnly = true)
    fun scopeParentUser_invalidValues_rejected() {
        for (testCase in invalidValueTestCases) {
            testInvalidValue(POLICY_SCOPE_PARENT_USER, testCase.value, testCase.expectedError)
        }
    }

    @Test
    @CanSetPolicyTest(scope = POLICY_SCOPE_LOGIN_SCREEN, singleTestOnly = true)
    @RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING_LOGIN_SCREEN)
    fun scopeLoginScreen_invalidValues_rejected() {
        for (testCase in invalidValueTestCases) {
            testInvalidValue(POLICY_SCOPE_LOGIN_SCREEN, testCase.value, testCase.expectedError)
        }
    }

    @Test
    @CannotSetPolicyTest(scope = POLICY_SCOPE_USER, includeNonDeviceAdminStates = false)
    fun scopeUser_cannotSetPolicy_setPolicy_rejected() {
        testSetNotAllowed(POLICY_SCOPE_USER)
    }

    @Test
    @CannotSetPolicyTest(scope = POLICY_SCOPE_DEVICE, includeNonDeviceAdminStates = false)
    fun scopeDevice_cannotSetPolicy_setPolicy_rejected() {
        testSetNotAllowed(POLICY_SCOPE_DEVICE)
    }

    @Test
    @CannotSetPolicyTest(scope = POLICY_SCOPE_PARENT_USER, includeNonDeviceAdminStates = false)
    fun scopeParentUser_cannotSetPolicy_setPolicy_rejected() {
        testSetNotAllowed(POLICY_SCOPE_PARENT_USER)
    }

    @Test
    @CannotSetPolicyTest(scope = POLICY_SCOPE_LOGIN_SCREEN, includeNonDeviceAdminStates = false)
    @RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING_LOGIN_SCREEN)
    fun scopeLoginScreen_cannotSetPolicy_setPolicy_rejected() {
        testSetNotAllowed(POLICY_SCOPE_LOGIN_SCREEN)
    }

    @Test
    @CannotSetPolicyTest(scope = POLICY_SCOPE_USER, includeNonDeviceAdminStates = false)
    fun scopeUser_cannotSetPolicy_getPolicy_rejected() {
        testGetNotAllowed(POLICY_SCOPE_USER)
    }

    @Test
    @CannotSetPolicyTest(scope = POLICY_SCOPE_DEVICE, includeNonDeviceAdminStates = false)
    fun scopeDevice_cannotSetPolicy_getPolicy_rejected() {
        testGetNotAllowed(POLICY_SCOPE_DEVICE)
    }

    @Test
    @CannotSetPolicyTest(scope = POLICY_SCOPE_PARENT_USER, includeNonDeviceAdminStates = false)
    fun scopeParentUser_cannotSetPolicy_getPolicy_rejected() {
        testGetNotAllowed(POLICY_SCOPE_PARENT_USER)
    }

    @Test
    @CannotSetPolicyTest(scope = POLICY_SCOPE_LOGIN_SCREEN, includeNonDeviceAdminStates = false)
    @RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING_LOGIN_SCREEN)
    fun scopeLoginScreen_cannotSetPolicy_getPolicy_rejected() {
        testGetNotAllowed(POLICY_SCOPE_LOGIN_SCREEN)
    }

    private fun testSetAndGet(scope: Int, value: T?) {
        setPolicy(scope, value)
        assertThat(getPolicy(scope)).isEqualTo(value)
    }

    private fun testInvalidValue(scope: Int, value: T, expectedError: String) {
        val exception =
            assertFailsWith<IllegalArgumentException>("Error while testing value \"$value\"") {
                setPolicy(scope, value)
            }
        assertThat(exception).hasMessageThat().contains(expectedError)
    }

    private fun testSetNotAllowed(scope: Int) {
        if (isParentInstance) {
            // TODO: 456426561 - remove this check once we can access the non-parent DPM.
            return
        }
        try {
            setPolicy(scope, getValidValue())
            fail("setPolicy should have been rejected")
        } catch (exception: SecurityException) {
            // This is hit when the scope is supported for the policy, but not
            // for the current DPC.
            assertThat(exception)
                .hasMessageThat()
                .contains("Caller does not have the required permissions")
        } catch (exception: IllegalArgumentException) {
            // This is hit when the scope is not supported for the policy.
            assertThat(exception).hasMessageThat().contains("only supports scopes")
        }
    }

    private fun testGetNotAllowed(scope: Int) {
        if (isParentInstance) {
            // TODO: 456426561 - remove this check once we can access the non-parent DPM.
            return
        }
        try {
            getPolicy(scope)
            fail("getPolicy should have been rejected")
        } catch (exception: SecurityException) {
            // This is hit when the scope is supported for the policy, but not
            // for the current DPC.
            assertThat(exception)
                .hasMessageThat()
                .contains("Caller does not have the required permissions")
        } catch (exception: IllegalArgumentException) {
            // This is hit when the scope is not supported for the policy.
            assertThat(exception).hasMessageThat().contains("only supports scopes")
        }
    }

    // Returns a valid value for the policy under test.
    private fun getValidValue() = validValues.first()

    // Sets the given value as an initial value for the policy under test.
    // Used when setting the value to default, to ensure there is a change.
    private fun setInitialValue(scope: Int, value: T) {
        setPolicy(scope, value)
        assertThat(getPolicy(scope)).isEqualTo(value)
    }

    // Invokes `DPM.setPolicy`.
    // Implementation note: This uses the derived classes of the `PolicyMetadata` to get the value
    // type.
    // We need this since the type of `T` is not available due to type erasure.
    @Suppress("UNCHECKED_CAST")
    protected fun setPolicy(scope: Int, value: T?) {
        val policyMetadata = GeneratedPolicyMetadata.getPolicyMetadata(policyIdentifier)
        when (policyMetadata) {
            is IntegerPolicyMetadata,
            is EnumPolicyMetadata ->
                dpcDpm.setPolicy_integer(
                    policyIdentifier as PolicyIdentifier<Int>,
                    scope,
                    value as Int?,
                )
            is LongPolicyMetadata ->
                dpcDpm.setPolicy_long(
                    policyIdentifier as PolicyIdentifier<Long>,
                    scope,
                    value as Long?,
                )
            is StringPolicyMetadata ->
                dpcDpm.setPolicy_string(
                    policyIdentifier as PolicyIdentifier<String>,
                    scope,
                    value as String?,
                )
            is PackagePolicyMetadata ->
                dpcDpm.setPolicy_package(
                    policyIdentifier as PolicyIdentifier<PackageIdentifier>,
                    scope,
                    value as PackageIdentifier?,
                )
            is ListPolicyMetadata<*> -> setListPolicy(policyMetadata, scope, value)
            else -> throw IllegalArgumentException("Unsupported type")
        }
    }

    private fun setListPolicy(listPolicyMetadata: ListPolicyMetadata<*>, scope: Int, value: T?) {
        val elementMetadata = listPolicyMetadata.getElementMetadata()
        when (elementMetadata) {
            is IntegerPolicyMetadata,
            is EnumPolicyMetadata ->
                dpcDpm.setPolicy_listOfInteger(
                    policyIdentifier as PolicyIdentifier<List<Int>>,
                    scope,
                    value as List<Int>?,
                )
            is StringPolicyMetadata ->
                dpcDpm.setPolicy_listOfString(
                    policyIdentifier as PolicyIdentifier<List<String>>,
                    scope,
                    value as List<String>?,
                )
            is PackagePolicyMetadata ->
                dpcDpm.setPolicy_listOfPackage(
                    policyIdentifier as PolicyIdentifier<List<PackageIdentifier>>,
                    scope,
                    value as List<PackageIdentifier>?,
                )
            else -> throw IllegalArgumentException("Unsupported list type")
        }
    }

    // Invokes `DPM.getPolicy` and returns the result.
    // Implementation note: This uses the derived classes of the `PolicyMetadata` to get the value
    // type.
    // We need this since the type of `T` is not available due to type erasure.
    @Suppress("UNCHECKED_CAST")
    protected fun getPolicy(scope: Int): T? {
        val policyMetadata = GeneratedPolicyMetadata.getPolicyMetadata(policyIdentifier)
        return when (policyMetadata) {
            is IntegerPolicyMetadata,
            is EnumPolicyMetadata ->
                dpcDpm.getPolicy_integer(policyIdentifier as PolicyIdentifier<Int>, scope) as T?
            is LongPolicyMetadata ->
                dpcDpm.getPolicy_long(policyIdentifier as PolicyIdentifier<Long>, scope) as T?
            is StringPolicyMetadata ->
                dpcDpm.getPolicy_string(policyIdentifier as PolicyIdentifier<String>, scope) as T?
            is PackagePolicyMetadata ->
                dpcDpm.getPolicy_package(
                    policyIdentifier as PolicyIdentifier<PackageIdentifier>,
                    scope,
                ) as T?
            is ListPolicyMetadata<*> -> getListPolicy(policyMetadata, scope) as T?
            else -> throw IllegalArgumentException("Unsupported type")
        }
    }

    private fun getListPolicy(listPolicyMetadata: ListPolicyMetadata<*>, scope: Int): T? {
        val elementMetadata = listPolicyMetadata.getElementMetadata()
        return when (elementMetadata) {
            is IntegerPolicyMetadata,
            is EnumPolicyMetadata ->
                dpcDpm.getPolicy_listOfInteger(
                    policyIdentifier as PolicyIdentifier<List<Int>>,
                    scope,
                ) as T?
            is StringPolicyMetadata ->
                dpcDpm.getPolicy_listOfString(
                    policyIdentifier as PolicyIdentifier<List<String>>,
                    scope,
                ) as T?
            is PackagePolicyMetadata ->
                dpcDpm.getPolicy_listOfPackage(
                    policyIdentifier as PolicyIdentifier<List<PackageIdentifier>>,
                    scope,
                ) as T?
            else -> throw IllegalArgumentException("Unsupported list type")
        }
    }

    // The DevicePolicyManager of the DPC.
    private val dpcDpm: RemoteDevicePolicyManager
        get() = getDeviceState().dpc().devicePolicyManager()

    private val isParentInstance: Boolean
        get() = getDeviceState().dpc().isParentInstance
}
