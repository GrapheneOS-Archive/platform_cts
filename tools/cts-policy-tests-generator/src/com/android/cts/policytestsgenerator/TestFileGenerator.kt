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

package com.android.cts.policytestsgenerator

import android.processor.devicepolicy.protos.FullyQualifiedFieldName
import android.processor.devicepolicy.protos.PolicyMetadata

data class InvalidValueTestCase(
    val value: String,
    val expectedError: String? = null,
    val description: String? = null,
)

class TestFileGenerator(val metadata: PolicyMetadata) {

    fun generate(): String {
        return generateTestFile(
            identifier = metadata.identifier,
            valueType = metadata.type.toKotlinType(),
            userDpcs = AppliedByGenerator.generateForUserScope(metadata),
            deviceDpcs = AppliedByGenerator.generateForDeviceScope(metadata),
            parentUserDpcs = AppliedByGenerator.generateForParentUserScope(metadata),
            loginScreenDpcs = AppliedByGenerator.generateForLoginScreenScope(metadata),
            userPermissions = PermissionsGenerator.generateForUserScope(metadata),
            parentUserPermissions = PermissionsGenerator.generateForParentUserScope(metadata),
            devicePermissions = PermissionsGenerator.generateForDeviceScope(metadata),
            loginScreenPermissions = PermissionsGenerator.generateForLoginScreenScope(metadata),
            permission = metadata.requiredPermission,
            crossUserPermission = metadata.requiredCrossUserPermission,
            validValues = ValuesGenerator.generateValidValues(metadata),
            invalidValues = ValuesGenerator.generateInvalidValues(metadata),
            apisUnderTest = ApisUnderTestGenerator.generateApiList(metadata),
            flags = FlagsGenerator.generateFlags(metadata),
        )
    }
}

private fun generateTestFile(
    identifier: FullyQualifiedFieldName,
    valueType: String,
    userDpcs: List<String>,
    deviceDpcs: List<String>,
    parentUserDpcs: List<String>,
    loginScreenDpcs: List<String>,
    userPermissions: List<String>,
    parentUserPermissions: List<String>,
    devicePermissions: List<String>,
    loginScreenPermissions: List<String>,
    permission: String,
    crossUserPermission: String,
    validValues: List<String>,
    invalidValues: List<InvalidValueTestCase>,
    apisUnderTest: List<String>,
    flags: List<String>,
): String {
    val year = java.time.LocalDate.now().year

    val upperCasePolicyName = identifier.fieldName
    val camelCasePolicyName = upperCasePolicyName.toCamelCase()
    val qualifiedIdentifier = "${identifier.simpleClassName()}.${upperCasePolicyName}"

    val invalidValueTestCases = formatInvalidValueTestCases(invalidValues)

    val scopeUserSupported = (!userDpcs.isEmpty() || !userPermissions.isEmpty())
    val scopeDeviceSupported = (!deviceDpcs.isEmpty() || !devicePermissions.isEmpty())
    val scopeParentUserSupported = (!parentUserDpcs.isEmpty() || !parentUserPermissions.isEmpty())
    val scopeLoginScreenSupported =
        (!loginScreenDpcs.isEmpty() || !loginScreenPermissions.isEmpty())

    val scopeUserEnterprisePolicy =
        formatEnterprisePolicy(
            userDpcs,
            userPermissions,
            "APPLIES_TO_OWN_USER",
            upperCasePolicyName,
            "POLICY_SCOPE_USER",
        )

    val scopeDeviceEnterprisePolicy =
        formatEnterprisePolicy(
            deviceDpcs,
            devicePermissions,
            "APPLIES_GLOBALLY",
            upperCasePolicyName,
            "POLICY_SCOPE_DEVICE",
        )

    val scopeParentUserEnterprisePolicy =
        formatEnterprisePolicy(
            parentUserDpcs,
            parentUserPermissions,
            "APPLIES_TO_PARENT",
            upperCasePolicyName,
            "POLICY_SCOPE_PARENT_USER",
        )

    val scopeLoginScreenEnterprisePolicy =
        formatEnterprisePolicy(
            loginScreenDpcs,
            loginScreenPermissions,
            "APPLIES_TO_LOGIN_SCREEN",
            upperCasePolicyName,
            "POLICY_SCOPE_LOGIN_SCREEN",
        )

    // The generated file includes 'android.app.admin.flags.Flags', so strip it from the flags.
    val strippedFlags = flags.map { it.replaceFirst("android.app.admin.flags.", "") }

    val enterprisePolicyImports =
        formatEnterprisePolicyImports(
            userDpcs,
            deviceDpcs,
            parentUserDpcs,
            loginScreenDpcs,
            scopeUserSupported,
            scopeDeviceSupported,
            scopeParentUserSupported,
            scopeLoginScreenSupported,
            // Other `...EnterprisePolicy.X` imports that we want to be correctly sorted.
            listOf("Permission"),
        )

    val policyIdentifierImport = generatePolicyIdentifierImport(identifier)

    return """
      /*
       * Copyright (C) ${year} The Android Open Source Project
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

      // DO NOT MODIFY! Generated by running `$SCRIPT_NAME $upperCasePolicyName`.
      package android.devicepolicy.cts

      ${policyIdentifierImport}
      import android.app.admin.PackageIdentifier
      import android.app.admin.PolicyIdentifier
      import android.app.admin.flags.Flags
      import com.android.bedstead.enterprise.annotations.EnterprisePolicy
      ${enterprisePolicyImports.joinToString("\n      ")}
      import com.android.bedstead.enterprise.annotations.UsesEnterprisePolicies
      import com.android.bedstead.flags.annotations.RequireFlagsEnabled
      import com.android.bedstead.harrier.BedsteadJUnit4
      import com.android.bedstead.harrier.DeviceState
      import com.android.compatibility.common.util.ApiTest
      import org.junit.ClassRule
      import org.junit.Rule
      import org.junit.runner.RunWith

      ${if (scopeUserSupported) scopeUserEnterprisePolicy else ""}
      ${if (scopeDeviceSupported) scopeDeviceEnterprisePolicy else ""}
      ${if (scopeParentUserSupported) scopeParentUserEnterprisePolicy else ""}
      ${if (scopeLoginScreenSupported) scopeLoginScreenEnterprisePolicy else ""}

      @RunWith(BedsteadJUnit4::class)
      @RequireFlagsEnabled(
          ${formatListValues(strippedFlags, indent="          ")}
      )
      @UsesEnterprisePolicies(
          ${if (scopeUserSupported) "scopeUser = ${camelCasePolicyName}PolicyScopeUser::class," else ""}
          ${if (scopeDeviceSupported) "scopeDevice = ${camelCasePolicyName}PolicyScopeDevice::class," else ""}
          ${if (scopeParentUserSupported) "scopeParentUser = ${camelCasePolicyName}PolicyScopeParentUser::class," else ""}
          ${if (scopeLoginScreenSupported) "scopeLoginScreen = ${camelCasePolicyName}PolicyScopeLoginScreen::class," else ""}
      )
      @ApiTest(
          apis = ${formatArray(apisUnderTest.quoteAll().sorted(), indent="              ")}
      )
      class ${camelCasePolicyName}GeneratedTest : CommonPolicyTests<${valueType}>() {

          override val policyIdentifier by lazy { ${qualifiedIdentifier} }

          override val validValues by lazy { ${formatList(validValues, indent="              ")} }

          override val invalidValueTestCases by lazy { ${
            formatList(invalidValueTestCases, indent="              ", addCommas=false)} }

          override fun getDeviceState() = deviceState

          companion object {
              @Rule @ClassRule @JvmField val deviceState = DeviceState()
          }
      }
    """
        .multiLineTrimEnd()
        .trimIndent()
}

private fun generatePolicyIdentifierImport(identifier: FullyQualifiedFieldName) =
    "import ${identifier.packageName}.${identifier.className}"

private fun formatPermissions(permissions: List<String>, appliesTo: String): List<String> {
    if (permissions.isEmpty()) return listOf()

    return listOf(
        """
            Permission(
                appliedWith =${formatArray(permissions.quoteAll(), indent="                    ")},
                appliesTo = ${appliesTo},
            )
          """
            .trimIndent()
    )
}

private fun formatInvalidValueTestCases(invalidValues: List<InvalidValueTestCase>) =
    invalidValues.map {
        if (it.description != null && it.expectedError != null) {
            "InvalidValueTestCase(${it.value}, expectedError=\"${it.expectedError}\")," +
                " // ${it.description}"
        } else if (it.expectedError != null) {
            "InvalidValueTestCase(${it.value}, expectedError=\"${it.expectedError}\"),"
        } else if (it.description != null) {
            "InvalidValueTestCase(${it.value}), // ${it.description}"
        } else {
            "InvalidValueTestCase(${it.value}),"
        }
    }

private fun formatEnterprisePolicyImports(
    userDpcs: List<String>,
    deviceDpcs: List<String>,
    parentUserDpcs: List<String>,
    loginScreenDpcs: List<String>,
    scopeUserSupported: Boolean,
    scopeDeviceSupported: Boolean,
    scopeParentUserSupported: Boolean,
    scopeLoginScreenSupported: Boolean,
    otherImports: List<String>,
): List<String> {
    val appliedByStatements = userDpcs + deviceDpcs + parentUserDpcs + loginScreenDpcs

    val appliesToStatements = mutableListOf<String>()
    if (scopeUserSupported) {
        appliesToStatements.add("APPLIES_TO_OWN_USER")
    }
    if (scopeDeviceSupported) {
        appliesToStatements.add("APPLIES_GLOBALLY")
    }
    if (scopeParentUserSupported) {
        appliesToStatements.add("APPLIES_TO_PARENT")
    }
    if (scopeLoginScreenSupported) {
        appliesToStatements.add("APPLIES_TO_LOGIN_SCREEN")
    }

    return (appliedByStatements + appliesToStatements + otherImports)
        .filterDuplicates()
        .sorted()
        .map { "import com.android.bedstead.enterprise.annotations.EnterprisePolicy.$it" }
}

// Formats an array with the given elements. The opening and closing '[]' will use the
// given indent, every element inside the array is indented one level more.
private fun formatArray(elements: List<String>, indent: String): String {
    if (elements.isEmpty()) return "[]"

    return elements
        .map { it.prependIndent(indent + "    ") }
        .joinToString(",\n", prefix = "\n${indent}[\n", postfix = ",\n${indent}]")
}

// Formats a 'listOf()' with the given elements. If the list is not empty the 'listOf(' and ')'
// statements will each be on their own lines, as well as each element.
private fun formatList(elements: List<String>, indent: String, addCommas: Boolean = true): String {
    if (elements.isEmpty()) return "listOf()"

    val comma = if (addCommas) "," else ""

    return elements
        .map { it.prependIndent(indent + "    ") }
        .joinToString(
            "${comma}\n",
            prefix = "\n${indent}listOf(\n",
            postfix = "${comma}\n${indent})",
        )
}

// Formats the list values, one on each line, with indent and commas added.
private fun formatListValues(elements: List<String>, indent: String) =
    elements.joinToString(",\n${indent}", postfix = ",")

// Formats the enterprise policy for the given scope:
//    @EnterprisePolicy(...)
//    public final class MyPolicyPolicyScopeXYZ
private fun formatEnterprisePolicy(
    dpcTypes: List<String>,
    permissions: List<String>,
    appliesTo: String,
    upperCasePolicyName: String,
    upperCasePolicyScope: String,
): String {
    val dpcStatements = dpcTypes.map { "${it} or ${appliesTo}" }
    val permissionsStatements = formatPermissions(permissions, appliesTo)

    val camelCasePolicyName = upperCasePolicyName.toCamelCase()
    val camelCasePolicyScope = upperCasePolicyScope.toCamelCase()

    return """
      // Policy definition that runs with ${upperCasePolicyScope}.
      @EnterprisePolicy(
          dpc = ${formatArray(dpcStatements, indent="              ")},
          permissions = ${formatArray(permissionsStatements, indent="              ")},
      )
      public final class ${camelCasePolicyName}${camelCasePolicyScope}
    """
}
