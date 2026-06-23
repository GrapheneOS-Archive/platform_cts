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

import android.processor.devicepolicy.protos.FullyQualifiedClassName
import android.processor.devicepolicy.protos.FullyQualifiedFieldName
import android.processor.devicepolicy.protos.PolicyMetadata
import android.processor.devicepolicy.protos.PolicyMetadata.DpcType
import android.processor.devicepolicy.protos.PolicyMetadata.PolicyScope
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.BooleanPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.EnumPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.ListPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.LongPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.PackagePolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.StringPolicyMetadata

abstract class TestFileGeneratorTestBase {

    val anyCrossUserPermission =
        "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_SECURITY_CRITICAL"

    val integerType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("Integer")
            .setPackageName("java.lang")
            .build()

    val stringType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("String")
            .setPackageName("java.lang")
            .build()

    val booleanType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("Boolean")
            .setPackageName("java.lang")
            .build()

    val longType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("Long")
            .setPackageName("java.lang")
            .build()

    val stringListType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("List<java.lang.String>")
            .setPackageName("java.util")
            .build()

    val integerListType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("List<java.lang.Integer>")
            .setPackageName("java.util")
            .build()

    val packageType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("PackageIdentifier")
            .setPackageName("android.app.admin")
            .build()

    val packageListType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("List<android.app.admin.PackageIdentifier>")
            .setPackageName("java.util")
            .build()

    val allDpcTypes =
        DpcType.values().filter { it != DpcType.DPC_TYPE_UNSPECIFIED && it != DpcType.UNRECOGNIZED }

    // Find the test class in the output file.
    protected fun String.getTestClass() =
        // Strip everything before the `class XYZ : ... {` line
        this.trimBefore("\nclass ").trim()

    // Find the EnterprisePolicy in the output file.
    // Returns null if it's not found.
    protected fun String.getEnterprisePolicy(scope: PolicyScope): String? {
        val scopeString =
            when (scope) {
                PolicyScope.POLICY_SCOPE_USER -> "User"
                PolicyScope.POLICY_SCOPE_DEVICE -> "Device"
                PolicyScope.POLICY_SCOPE_PARENT_USER -> "ParentUser"
                PolicyScope.POLICY_SCOPE_LOGIN_SCREEN -> "LoginScreen"
                else -> throw IllegalArgumentException("Invalid policy scope $scope")
            }
        val regex =
            ("// Policy definition that runs with ${scope}" + // first line
                    ".*?" + // body
                    "public final class [^\n]*PolicyScope${scopeString}" // last line
                )
                .toRegex(RegexOption.DOT_MATCHES_ALL)

        return regex
            .find(this)
            ?.value
            // Remove the comments before the @EnterprisePolicy
            ?.trimBefore("@EnterprisePolicy")
            ?.trimIndent()
    }

    // Find the UsesEnterprisePolicies annotation the output file.
    // Returns null if it's not found.
    protected fun String.getUsesEnterprisePolicies(): String? {
        val regex =
            ("@UsesEnterprisePolicies\\(" + // first line
                    ".*?" + // body
                    "\\)" // last line
                )
                .toRegex(RegexOption.DOT_MATCHES_ALL)

        return regex.find(this)?.value?.trimIndent()
    }

    protected fun EnumPolicyMetadata.Builder.addValue(name: FullyQualifiedFieldName, value: Int) =
        this.addValues(
            EnumPolicyMetadata.EnumValue.newBuilder().setFieldName(name).setIntValue(value)
        )

    protected fun String.trimBefore(delimiter: String) =
        this.replaceBefore(delimiter, replacement = "")

    protected fun fullyQualifiedFieldName(
        name: String,
        className: String = "PolicyIdentifier",
        packageName: String = "android.app.admin",
    ) =
        FullyQualifiedFieldName.newBuilder()
            .setFieldName(name)
            .setClassName(className)
            .setPackageName(packageName)
            .build()

    protected fun policyMetadata(
        identifier: String,
        allowedScopes: List<PolicyScope>,
        allowedDpcTypes: List<DpcType>,
        permission: String,
        crossUserPermission: String,
    ) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(stringType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder()
                    .setStringMetadata(StringPolicyMetadata.newBuilder())
            )
            .addAllAllowedScopes(allowedScopes)
            .addAllAllowedDpcTypes(allowedDpcTypes)
            .setRequiredPermission(permission)
            .setRequiredCrossUserPermission(crossUserPermission)
            .build()

    protected fun stringPolicyMetadata(
        identifier: String,
        typeSpecificMetadata: StringPolicyMetadata.Builder,
    ) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(stringType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder().setStringMetadata(typeSpecificMetadata)
            )
            .build()

    protected fun enumPolicyMetadata(
        identifier: String,
        typeSpecificMetadata: EnumPolicyMetadata.Builder,
    ) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(integerType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder().setEnumMetadata(typeSpecificMetadata)
            )
            .build()

    protected fun booleanPolicyMetadata(identifier: String) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(booleanType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder()
                    .setBooleanMetadata(BooleanPolicyMetadata.newBuilder())
            )
            .build()

    protected fun longPolicyMetadata(identifier: String) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(longType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder()
                    .setLongMetadata(LongPolicyMetadata.newBuilder())
            )
            .build()

    protected fun integerPolicyMetadata(
        identifier: String,
        featureFlag: String? = null,
    ): PolicyMetadata {
        val builder =
            PolicyMetadata.newBuilder()
                .setIdentifier(fullyQualifiedFieldName(identifier))
                .setType(integerType)
                .setTypeSpecificMetadata(
                    TypeSpecificPolicyMetadata.newBuilder()
                        .setIntegerMetadata(
                            TypeSpecificPolicyMetadata.IntegerPolicyMetadata.newBuilder()
                        )
                )

        if (featureFlag != null) builder.setFeatureFlag(featureFlag)
        return builder.build()
    }

    protected fun packagePolicyMetadata(identifier: String) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(packageType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder()
                    .setPackageMetadata(PackagePolicyMetadata.newBuilder())
            )
            .build()

    protected fun listPolicyMetadata(
        identifier: String,
        type: FullyQualifiedClassName,
        typeSpecificMetadata: ListPolicyMetadata.Builder,
    ) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(type)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder().setListMetadata(typeSpecificMetadata)
            )
            .build()
}
