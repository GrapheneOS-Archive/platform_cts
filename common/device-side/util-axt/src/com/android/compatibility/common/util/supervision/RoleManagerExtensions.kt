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

package com.android.compatibility.common.util.supervision

import android.app.role.OnRoleHoldersChangedListener
import android.app.role.RoleManager
import android.app.role.RoleManager.ROLE_SUPERVISION
import android.app.role.RoleManager.ROLE_SYSTEM_SUPERVISION
import android.app.supervision.SupervisionManager
import android.content.Context
import android.os.SystemProperties
import android.os.UserHandle
import android.os.UserManager
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

fun withSystemSupervisionRoleHeld(action: () -> Unit) =
    withRoleHeld(ROLE_SYSTEM_SUPERVISION, action)

fun withSystemSupervisionRoleHeldForUser(
    user: UserHandle,
    packageName: String? = null,
    action: () -> Unit,
) = withRoleHeld(ROLE_SYSTEM_SUPERVISION, action, packageName?.let { listOf(it) }, user)

fun withSupervisionRoleHeld(action: () -> Unit) = withRoleHeld(ROLE_SUPERVISION, action)

fun withSupervisionRoleHeld(packageNames: List<String>, action: () -> Unit) =
    withRoleHeld(ROLE_SUPERVISION, action, packageNames)

/**
 * Executes the given [action] while the specified [packages] hold the [roleName].
 *
 * This method disables supervision and utilizes the `BYPASS_ROLE_QUALIFICATION` permission to grant
 * the role. Once the [action] is completed, it automatically removes the role holders and restores
 * the supervision state.
 */
private fun withRoleHeld(
    roleName: String,
    action: () -> Unit,
    packages: List<String>? = null,
    user: UserHandle? = null,
) {
    val context = InstrumentationRegistry.getInstrumentation().getTargetContext()
    val targetUser = user ?: context.getUser()
    val roleHolderPackages = packages ?: listOf(context.packageName)
    RoleHolderSession(roleName, roleHolderPackages, targetUser).use { session ->
        session.enter()
        action()
    }
}

private val shouldBypassRoleQualificationCount = AtomicInteger(0)

private class RoleHolderSession(
    private val roleName: String,
    private val packages: List<String>,
    private val user: UserHandle,
) : AutoCloseable {
    private val context = InstrumentationRegistry.getInstrumentation().getTargetContext()
    private val roleManager = context.getSystemService(RoleManager::class.java)
    private val supervisionManager = context.getSystemService(SupervisionManager::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)

    // Stores the previous role holders to restore them upon closing the session.
    // This should help with the reliability to avoid removing existing state in the test device.
    private var previousRoleHolders: List<String> = emptyList()

    fun enter(): RoleHolderSession {
        previousRoleHolders = roleManager.getRoleHoldersAsUser(roleName, user)

        if (shouldBypassRoleQualificationCount.getAndIncrement() == 0) {
            supervisionManager.setShouldAllowBypassingSupervisionRoleQualification(true)
            roleManager.setBypassingRoleQualification(true)
        }

        val bypassAllowed = supervisionManager.shouldAllowBypassingSupervisionRoleQualification()
        if (!bypassAllowed) {
            val users =
                userManager?.users?.joinToString { "User{id=${it.id}}" } ?: "unknown"

            assertWithMessage(
                    "Failed to bypass role qualification. This is usually caused by test pollution " +
                        "(e.g., leaked users or restrictions). Current users on device: $users"
                )
                .that(bypassAllowed)
                .isTrue()
        }

        packages.forEach { roleManager.addRoleHolderForUser(context, roleName, it, user) }
        return this
    }

    override fun close() {
        val removeHolders = packages.toSet() - previousRoleHolders.toSet()
        removeHolders.forEach { roleManager.removeRoleHolderForUser(context, roleName, it, user) }
        if (shouldBypassRoleQualificationCount.decrementAndGet() == 0) {
            roleManager.setBypassingRoleQualification(false)
            supervisionManager.setShouldAllowBypassingSupervisionRoleQualification(false)
        }
    }
}

fun RoleManager.waitForSupervisionRoleHolderRemoved(packageName: String) {
    val context = InstrumentationRegistry.getInstrumentation().getTargetContext()
    val user = context.getUser()

    if (!getRoleHoldersAsUser(ROLE_SUPERVISION, user).contains(packageName)) {
        return
    }

    val listenerLatch = CountDownLatch(1)
    val listener = OnRoleHoldersChangedListener { changedRoleName, _ ->
        if (ROLE_SUPERVISION == changedRoleName) {
            if (!getRoleHoldersAsUser(ROLE_SUPERVISION, user).contains(packageName)) {
                listenerLatch.countDown()
            }
        }
    }
    addOnRoleHoldersChangedListenerAsUser(context.getMainExecutor(), listener, user)

    try {
        if (!getRoleHoldersAsUser(ROLE_SUPERVISION, user).contains(packageName)) {
            return
        }
        val listenerCalled = listenerLatch.await(TIMEOUT.inWholeSeconds, TimeUnit.SECONDS)
        if (!listenerCalled) {
            throw AssertionError("Timed out waiting to remove ROLE_SUPERVISION from $packageName")
        }
        assertThat(getRoleHoldersAsUser(ROLE_SUPERVISION, user)).doesNotContain(packageName)
    } finally {
        removeOnRoleHoldersChangedListenerAsUser(listener, user)
    }
}

private val HW_TIMEOUT_MULTIPLIER = SystemProperties.getInt("ro.hw_timeout_multiplier", 1)
private val TIMEOUT = 10.seconds * HW_TIMEOUT_MULTIPLIER

/**
 * Adds this package as the role holder for the [roleName] role.
 *
 * This function then blocks until it can confirm the role is held. It waits for the callback from
 * `addRoleHolderAsUser` and for the `OnRoleHoldersChangedListener` to be called, before finally
 * verifying that `getRoleHolders` includes this package.
 */
private fun RoleManager.addRoleHolderForUser(
    context: Context,
    roleName: String,
    packageName: String,
    user: UserHandle,
) {
    val listenerLatch = CountDownLatch(1)
    val listener = OnRoleHoldersChangedListener { changedRoleName, _ ->
        if (roleName == changedRoleName) {
            listenerLatch.countDown()
        }
    }
    addOnRoleHoldersChangedListenerAsUser(context.getMainExecutor(), listener, user)

    try {
        val callbackResult = runBlocking {
            withTimeoutOrNull(TIMEOUT) {
                addRoleHolderInternal(context, roleName, packageName, user)
            }
        }
        assertThat(callbackResult).isTrue()

        val listenerCalled = listenerLatch.await(TIMEOUT.inWholeSeconds, TimeUnit.SECONDS)
        assertThat(listenerCalled).isTrue()

        assertThat(getRoleHoldersAsUser(roleName, user)).contains(packageName)
    } finally {
        removeOnRoleHoldersChangedListenerAsUser(listener, user)
    }
}

private fun RoleManager.removeRoleHolderForUser(
    context: Context,
    roleName: String,
    packageName: String,
    user: UserHandle,
) {
    val result = runBlocking {
        withTimeoutOrNull(TIMEOUT) {
            removeRoleHolderInternal(context, roleName, packageName, user)
        }
    }
    assertThat(result).isTrue()
}

private suspend fun RoleManager.addRoleHolderInternal(
    context: Context,
    roleName: String,
    packageName: String,
    user: UserHandle,
): Boolean = suspendCancellableCoroutine { continuation ->
    addRoleHolderAsUser(
        roleName,
        packageName,
        RoleManager.MANAGE_HOLDERS_FLAG_DONT_KILL_APP,
        user,
        context.getMainExecutor(),
        { successful -> continuation.resume(successful) { _, _, _ -> } },
    )
}

private suspend fun RoleManager.removeRoleHolderInternal(
    context: Context,
    roleName: String,
    packageName: String,
    user: UserHandle,
): Boolean = suspendCancellableCoroutine { continuation ->
    removeRoleHolderAsUser(
        roleName,
        packageName,
        RoleManager.MANAGE_HOLDERS_FLAG_DONT_KILL_APP,
        user,
        context.getMainExecutor(),
        { successful -> continuation.resume(successful) { _, _, _ -> } },
    )
}
