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

package android.supervision.cts

import android.Manifest.permission.CREATE_USERS
import android.Manifest.permission.MANAGE_USERS
import android.Manifest.permission.QUERY_USERS
import android.os.UserManager
import android.os.UserManager.USER_TYPE_FULL_SECONDARY
import android.util.Log
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.nene.users.UserReference
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.xts.root.annotations.RequireRootInstrumentation
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
class SupervisingProfileTest : BaseSupervisionTest() {

    @Test
    @EnsureHasPermission(MANAGE_USERS, CREATE_USERS, QUERY_USERS)
    @RequireRootInstrumentation(reason = "Use of MANAGE_USERS")
    fun canCreateSupervisingProfile_atMaxSecondaryUsers() {
        withMaxSwitchableUsers { withSupervisingUser(supervisionEnabled = false, hasPin = false) }
    }

    private fun withMaxSwitchableUsers(action: () -> Unit) {
        val users = userManager.createMaxSwitchableUsers()

        val userCleanup = AutoCloseable {
            var closeException: Throwable? = null
            for (user in users) {
                try {
                    user.close()
                } catch (e: Throwable) {
                    if (closeException == null) {
                        closeException = e
                    } else {
                        closeException.addSuppressed(e)
                    }
                }
            }
            if (closeException != null) throw closeException
        }

        try {
            userCleanup.use { action() }
        } finally {
            assertThat(userManager.users.map { it.userHandle })
                .containsNoneIn(users.map { it.userHandle() })
        }
    }

    private fun UserManager.createMaxSwitchableUsers(): List<UserReference> {
        val testUsers = mutableListOf<UserReference>()
        var maxUsersReached = false
        while (!maxUsersReached) {
            val user = createUserForTesting("TestUser-${testUsers.size}", USER_TYPE_FULL_SECONDARY)
            if (user != null) {
                Log.d(TAG, "Created test user ${user.id()}")
                testUsers.add(user)
            } else {
                maxUsersReached = true
            }
        }
        return testUsers
    }

    companion object {
        private val TAG = SupervisingProfileTest::class.java.simpleName
    }
}
