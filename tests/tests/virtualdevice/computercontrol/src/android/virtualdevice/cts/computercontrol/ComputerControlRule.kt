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

package android.virtualdevice.cts.computercontrol

import android.app.Activity
import android.app.AppInteractionAttribution
import android.app.AppInteractionManager
import android.app.Notification
import android.app.Service
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.provider.Settings
import android.server.wm.ComponentNameUtils.getWindowName
import android.server.wm.WindowManagerState
import android.server.wm.WindowManagerStateHelper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import com.android.bedstead.nene.TestApis
import com.android.bedstead.permissions.PermissionContextImpl
import com.android.extensions.computercontrol.AutomatedPackageListener
import com.android.extensions.computercontrol.ComputerControlExtensions
import com.android.extensions.computercontrol.ComputerControlSession
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.google.common.util.concurrent.MoreExecutors.directExecutor
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.junit.Assume.assumeTrue
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestName
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class ComputerControlRule(
    private val setHomeRole: Boolean,
    val autoGrantConsent: Boolean = true,
    vararg extraPermissions: String
) : TestRule {
    constructor(vararg extraPermissions: String) : this(
        false,
        true,
        *extraPermissions,
    )

    constructor(
        autoGrantConsent: Boolean,
        vararg extraPermissions: String,
    ) : this(
        false,
        autoGrantConsent,
        *extraPermissions,
    )

    val context: Context = InstrumentationRegistry.getInstrumentation().context
    private val uiDevice: UiDevice =
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    val extension: ComputerControlExtensions by lazy {
        ComputerControlExtensions.getInstance(context, ComputerControlExtensions.getVersion())!!
    }
    val windowManagerStateHelper = WindowManagerStateHelper()

    private val sessions = mutableSetOf<ComputerControlSession>()

    private val testNameRule = TestName()

    private val activityRule = ActivityScenarioRule(ComputerControlAgentActivity::class.java)

    val scenario: ActivityScenario<ComputerControlAgentActivity>
        get() = activityRule.scenario

    // Public to prevent lint errors
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    private val targetPackagesToResetConsent = mutableSetOf<String>()

    private val trackingRule =
        object : ExternalResource() {
            override fun after() {
                sessions.toList().forEach { session ->
                    runCatching { session.clearLifecycleCallback() }
                    awaitSessionToBeClosed(session)
                }

                assertWithMessage(
                        "Leftover ComputerControlSession. Test has not closed all sessions?"
                    )
                    .that(sessions)
                    .isEmpty()

                if (targetPackagesToResetConsent.isNotEmpty()) {
                    resetConsent(targetPackagesToResetConsent.toList())
                    targetPackagesToResetConsent.clear()
                }
            }
        }

    private val roleRule =
        object : ExternalResource() {
            private val roleContexts = mutableListOf<com.android.bedstead.nene.roles.RoleContext>()
            private var originalVoiceInteractionService: String? = null

            override fun before() {
                TestApis.permissions().withPermission(
                    "android.permission.INTERACT_ACROSS_USERS_FULL",
                    "android.permission.WRITE_SECURE_SETTINGS"
                ).use {
                    val instrumentedUser = TestApis.users().instrumented()
                    val userToSet = instrumentedUser.parent() ?: instrumentedUser
                    val userContext = TestApis.context().instrumentedContextAsUser(userToSet)
                    val roleManager =
                        userContext.getSystemService(RoleManager::class.java)!!
                    if (roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                        roleContexts.add(
                            TestApis.packages()
                                .instrumented()
                                .setAsRoleHolder(RoleManager.ROLE_ASSISTANT, userToSet)
                        )
                        originalVoiceInteractionService =
                            Settings.Secure.getString(
                            context.contentResolver, "voice_interaction_service"
                        )
                        Settings.Secure.putString(
                            context.contentResolver,
                            "voice_interaction_service",
                            "android.virtualdevice.cts.computercontrol/.MyVoiceInteractionService"
                        )
                    }
                    if (setHomeRole && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                        roleContexts.add(
                            TestApis.packages()
                                .instrumented()
                                .setAsRoleHolder(RoleManager.ROLE_HOME, userToSet)
                        )
                    }
                }
            }

            override fun after() {
                TestApis.permissions().withPermission(
                    "android.permission.MANAGE_ROLE_HOLDERS",
                    "android.permission.WRITE_SECURE_SETTINGS"
                ).use {
                    roleContexts.forEach { it.close() }
                    roleContexts.clear()
                    Settings.Secure.putString(
                        context.contentResolver,
                        "voice_interaction_service",
                        originalVoiceInteractionService
                    )
                }
            }
        }

    private val permissionRule =
        object : ExternalResource() {
            private var permissionContext: PermissionContextImpl? = null

            override fun before() {
                permissionContext =
                    TestApis.permissions().withPermission(
                        "android.permission.ACCESS_COMPUTER_CONTROL",
                        "android.permission.POST_NOTIFICATIONS",
                        *extraPermissions,
                    )
            }

            override fun after() {
                permissionContext?.close()
            }
        }

    /** Temporarily assumes the given permissions and executes the given runnable. */
    fun runWithTemporaryPermission(runnable: Runnable, vararg permissions: String) {
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val currentPermissions = uiAutomation.adoptedShellPermissions
        uiAutomation.adoptShellPermissionIdentity(*permissions)
        try {
            runnable.run()
        } finally {
            uiAutomation.adoptShellPermissionIdentity(*currentPermissions.toTypedArray())
        }
    }

    /** Sets user consent flags for the test interactor and the given target packages. */
    fun setConsent(
        targetPackageNames: List<String>,
        flags: Int,
        mask: Int =
            AppInteractionManager.ACCESS_FLAG_MASK_USER or
                AppInteractionManager.ACCESS_FLAG_UNREQUESTABLE,
    ) {
        if (targetPackageNames.isEmpty()) {
            return
        }
        targetPackagesToResetConsent.addAll(targetPackageNames)
        val appInteractionManager =
            checkNotNull(context.getSystemService(AppInteractionManager::class.java)) {
                "AppInteractionManager system service not found"
            }

        runWithTemporaryPermission(
            {
                for (targetPackageName in targetPackageNames) {
                    appInteractionManager.updateAccessFlags(
                        context.packageName,
                        targetPackageName,
                        mask,
                        flags,
                    )
                }
            },
            android.Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
        )
    }

    /** Resets user consent flags to 0 for the test interactor and the given target packages. */
    fun resetConsent(targetPackageNames: List<String>) {
        setConsent(targetPackageNames, flags = 0)
    }

    /**
     * Sends the consent [intentSender] and clicks "Allow" on the consent dialog using UI Automator.
     */
    fun acceptConsentPrompt(
        intentSender: IntentSender,
        timeoutMs: Long = DEFAULT_UI_TIMEOUT_MS,
    ) {
        respondToConsentPrompt(intentSender, "allow_button", timeoutMs)
    }

    /**
     * Sends the consent [intentSender] and clicks "Only this time" on the consent dialog using UI Automator.
     */
    fun acceptConsentPromptOnce(
        intentSender: IntentSender,
        timeoutMs: Long = DEFAULT_UI_TIMEOUT_MS,
    ) {
        respondToConsentPrompt(intentSender, "only_this_time_button", timeoutMs)
    }

    /**
     * Sends the consent [intentSender] and clicks "Don't allow" on the consent dialog using UI Automator.
     */
    fun denyConsentPrompt(
        intentSender: IntentSender,
        timeoutMs: Long = DEFAULT_UI_TIMEOUT_MS,
    ) {
        respondToConsentPrompt(intentSender, "dont_allow_button", timeoutMs)
    }

    private fun respondToConsentPrompt(
        intentSender: IntentSender,
        buttonResId: String,
        timeoutMs: Long,
    ) {
        intentSender.sendIntent(context, 0, null, null, null)
        val button = uiDevice.wait(
            Until.findObject(By.res(PERMISSION_CONTROLLER_PACKAGE, buttonResId)),
            timeoutMs,
        ) ?: run {
            val scrollable = UiScrollable(UiSelector().scrollable(true))
            runCatching {
                scrollable.scrollIntoView(
                    UiSelector().resourceIdMatches(".*:id/$buttonResId")
                )
            }
            uiDevice.wait(
                Until.findObject(By.res(PERMISSION_CONTROLLER_PACKAGE, buttonResId)),
                timeoutMs,
            )
        }
        assertWithMessage("Expected to find consent dialog button $buttonResId")
            .that(button)
            .isNotNull()
        button.click()
        uiDevice.waitForIdle()
    }

    private val notificationRule =
        object : ExternalResource() {
            private val notificationManager =
                context.getSystemService(android.app.NotificationManager::class.java)!!

            override fun before() {
                val channel =
                    android.app.NotificationChannel(
                        NOTIFICATION_CHANNEL_ID,
                        NOTIFICATION_CHANNEL_NAME,
                        android.app.NotificationManager.IMPORTANCE_DEFAULT,
                    )
                notificationManager.createNotificationChannel(channel)
            }

            override fun after() {
                notificationManager.cancel(NOTIFICATION_ID)
                notificationManager.deleteNotificationChannel(NOTIFICATION_CHANNEL_ID)
            }
        }

    val testName: String
        get() = testNameRule.methodName

    fun createParamsBuilder(sessionContext: Context): ComputerControlSession.Params.Builder {
        val previewIntent =
            android.app.PendingIntent.getActivity(
                sessionContext,
                0,
                Intent(sessionContext, ComputerControlAgentActivity::class.java),
                android.app.PendingIntent.FLAG_IMMUTABLE,
            )
        return ComputerControlSession.Params.Builder(sessionContext)
            .setName(testName)
            .setPreviewIntent(previewIntent)
            .setAppInteractionAttribution(
                AppInteractionAttribution.Builder(
                        AppInteractionAttribution.INTERACTION_TYPE_USER_QUERY
                    )
                    .build()
            )
            .setNotificationParams(
                ComputerControlSession.NotificationParams.Builder(
                        Notification.Builder(sessionContext, NOTIFICATION_CHANNEL_ID)
                            .setContentTitle(NOTIFICATION_TITLE)
                            .setSmallIcon(android.R.drawable.ic_dialog_info)
                            .setOngoing(true)
                            .setRequestPromotedOngoing(true)
                            .build(),
                        NOTIFICATION_ID,
                    )
                    .build()
            )
    }

    override fun apply(base: Statement, description: Description): Statement {
        assumeComputerControlIsAvailable(context)
        return RuleChain.outerRule(checkFlagsRule)
            .around(notificationRule)
            .around(permissionRule)
            .around(roleRule)
            .around(trackingRule)
            .around(testNameRule)
            .around(activityRule)
            .apply(base, description)
    }

    /**
     * Request a [ComputerControlSession] for the given params.
     *
     * To use the [ComputerControlSession] use the block callback.
     *
     * Session is automatically closed when the block finishes.
     */
    fun requestSession(
        params: ComputerControlSession.Params,
        extension: ComputerControlExtensions = this.extension,
        block: (ComputerControlSession) -> Unit = {},
    ) {
        if (autoGrantConsent) {
            setConsent(
                params.targetPackageNames,
                AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
            )
        }
        val callback = ComputerControlSessionCallbackImpl()
        extension.requestSession(params, Executors.newSingleThreadExecutor(), callback)
        val session = callback.awaitSession()
        session.use { block.invoke(it) }
        awaitSessionToBeClosed(session)
    }

    private fun awaitSessionToBeClosed(session: ComputerControlSession) {
        val future = CompletableFuture<Void>()
        session.setLifecycleCallback(
            Executors.newSingleThreadExecutor(),
            object : ComputerControlSession.LifecycleCallback {
                override fun onActive() {}

                override fun onBlocked(reason: Int, blockingPackage: String?) {}

                override fun onClosed(reason: Int) {
                    sessions.remove(session)
                    future.complete(null)
                }
            },
        )
        future.getWithMessage(SESSION_CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS, "session to close")
    }

    /** Request a [ComputerControlSession] for the given params and await an error. */
    fun requestSessionAndAwaitError(
        params: ComputerControlSession.Params,
        extension: ComputerControlExtensions = this.extension,
    ): Int {
        if (autoGrantConsent) {
            setConsent(
                params.targetPackageNames,
                AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
            )
        }
        val callback = ComputerControlSessionCallbackImpl()
        extension.requestSession(params, Executors.newSingleThreadExecutor(), callback)
        return callback.awaitSessionCreationError()
    }

    /**
     * Launch a [TestAppAgent] that uses a [ComputerControlSession]
     *
     * Caller needs to close the [TestAppAgent] which internally closes the [ComputerControlSession]
     */
    fun launchTestAppAgent(
        packageNames: List<String>,
        extension: ComputerControlExtensions = this.extension,
    ): TestAppAgent {
        if (autoGrantConsent) {
            setConsent(
                packageNames,
                AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
            )
        }
        val params = createParamsBuilder(context).setTargetPackageNames(packageNames).build()
        val callback = ComputerControlSessionCallbackImpl()
        extension.requestSession(params, Executors.newSingleThreadExecutor(), callback)
        return TestAppAgent(callback.awaitSession())
    }

    /** Registers a listener for automated package changes. */
    fun registerAutomatedPackageListener(
        executor: Executor,
        listener: AutomatedPackageListener
    ) {
        extension.registerAutomatedPackageListener(context, executor, listener)
    }

    /** Unregisters a listener for automated package changes. */
    fun unregisterAutomatedPackageListener(
        listener: AutomatedPackageListener
    ) {
        extension.unregisterAutomatedPackageListener(context, listener)
    }

    /**
     * Adds packages for automation to the [session] and automatically registers them
     * for consent reset in [trackingRule].
     */
    fun addPackagesForAutomation(
        session: ComputerControlSession,
        packageNames: List<String>,
        executor: Executor = directExecutor(),
        callback: ComputerControlSession.TargetPackagesAdditionCallback,
    ) {
        targetPackagesToResetConsent.addAll(packageNames)
        session.addPackagesForAutomation(packageNames, executor, callback)
    }

    /**
     * Reusable callback helper for [addPackagesForAutomation].
     */
    class TargetPackagesAdditionCallbackHelper(
        private val timeoutSeconds: Long = SESSION_CREATION_TIMEOUT_SECONDS,
    ) : ComputerControlSession.TargetPackagesAdditionCallback {
        private val pendingIntentFuture = CompletableFuture<IntentSender>()
        private val successFuture = CompletableFuture<Void>()
        private val errorFuture = CompletableFuture<Int>()

        override fun onTargetPackagesAdditionPending(intentSender: IntentSender) {
            pendingIntentFuture.complete(intentSender)
        }

        override fun onTargetPackagesAdditionSuccess() {
            successFuture.complete(null)
        }

        override fun onTargetPackagesAdditionFailure(errorCode: Int) {
            val error = AssertionError("Target packages addition failed with errorCode=$errorCode")
            pendingIntentFuture.completeExceptionally(error)
            successFuture.completeExceptionally(error)
            errorFuture.complete(errorCode)
        }

        fun awaitPendingIntentSender(): IntentSender =
            pendingIntentFuture.getWithMessage(
                timeoutSeconds,
                TimeUnit.SECONDS,
                "pending intent sender",
            )

        fun awaitSuccess() {
            successFuture.getWithMessage(
                timeoutSeconds,
                TimeUnit.SECONDS,
                "target packages addition success",
            )
        }

        fun awaitError(): Int =
            errorFuture.getWithMessage(
                timeoutSeconds,
                TimeUnit.SECONDS,
                "target packages addition failure",
            )
    }

    private inner class ComputerControlSessionCallbackImpl : ComputerControlSession.Callback {
        private val sessionFuture = CompletableFuture<ComputerControlSession?>()
        private var currentSession: ComputerControlSession? = null
        private var errorCode: Int? = null

        fun awaitSession(): ComputerControlSession {
            val session =
                sessionFuture.getWithMessage(
                    SESSION_CREATION_TIMEOUT_SECONDS,
                    TimeUnit.SECONDS,
                    "session creation",
                )
            assertWithMessage("Session should not be null (errorCode = $errorCode)").that(session)
                .isNotNull()
            return session!!
        }

        fun awaitSessionCreationError(): Int {
            val session =
                sessionFuture.getWithMessage(
                    SESSION_CREATION_TIMEOUT_SECONDS,
                    TimeUnit.SECONDS,
                    "session creation error",
                )
            session?.close()
            assertWithMessage("Session should be null on failure").that(session).isNull()
            assertWithMessage("Error code should be set").that(errorCode).isNotNull()
            return errorCode!!
        }

        override fun onSessionPending(intentSender: IntentSender) {
            sessionFuture.complete(null)
        }

        override fun onSessionCreated(session: ComputerControlSession) {
            currentSession = session
            sessions.add(session)
            sessionFuture.complete(session)
        }

        override fun onSessionCreationFailed(errorCode: Int) {
            this.errorCode = errorCode
            sessionFuture.complete(null)
        }

        @Suppress("DEPRECATION") override fun onSessionClosed() {}
    }

    /**
     * Gets the display ID on which the window of the given component is shown.
     *
     * This method waits for the window surface to be shown before querying its display ID.
     */
    fun getDisplayId(componentName: ComponentName): Int {
        val windowName = getWindowName(componentName)
        windowManagerStateHelper.waitForWindowSurfaceShown(windowName, true)
        val windowState = windowManagerStateHelper.getWindowState(componentName)
        assertThat(windowState).isNotNull()
        return windowState.getDisplayId()
    }

    /**
     * Waits for the activity of the given component to be resumed, and asserts that its transition
     * state on the display is idle.
     */
    fun waitAndAssertActivityResumed(componentName: ComponentName) {
        windowManagerStateHelper.waitAndAssertActivityState(
            componentName,
            WindowManagerState.STATE_RESUMED,
        )
        windowManagerStateHelper.waitForAppTransitionIdleOnDisplay(getDisplayId(componentName))
    }

    /**
     * Launches a [TestAppAgent] and starts the activity defined by the given intent.
     *
     * It waits until the launched activity is resumed, and then runs the custom [waitAction] if
     * provided. On failure, the session agent is automatically closed.
     */
    fun launchApp(
        packageNames: List<String>,
        intent: Intent,
        waitAction: (() -> Unit)? = null,
    ): TestAppAgent {
        return launchTestAppAgent(packageNames).apply {
            runCatching {
                startActivity(intent)
                waitAndAssertActivityResumed(intent.component!!)
                waitAction?.invoke()
            }.onFailure {
                close()
            }.getOrThrow()
        }
    }

    companion object {
        private const val PERMISSION_CONTROLLER_PACKAGE = "com.android.permissioncontroller"
        private const val NOTIFICATION_CHANNEL_ID = "channel"
        private const val NOTIFICATION_CHANNEL_NAME = "Test Channel"
        private const val NOTIFICATION_ID = 123
        private const val NOTIFICATION_TITLE = "ComputerControl CTS Test"

        private val HW_TIMEOUT_MULTIPLIER =
            android.os.SystemProperties.getInt("ro.hw_timeout_multiplier", 1)
        private val DEFAULT_UI_TIMEOUT_MS = 10000L * HW_TIMEOUT_MULTIPLIER
        private val SESSION_CREATION_TIMEOUT_SECONDS = 5L * HW_TIMEOUT_MULTIPLIER
        private val SESSION_CLOSE_TIMEOUT_SECONDS = 5L * HW_TIMEOUT_MULTIPLIER

        /**
         * Assumes that computer control is available on the device. If not, the test will be
         * skipped.
         */
        fun assumeComputerControlIsAvailable(context: Context) {
            val packageManager = context.packageManager
            val hasFeature =
                packageManager.hasSystemFeature("com.android.extensions.computercontrol")
            assumeTrue("Device does not declare support computer control", hasFeature)
            assumeTrue(
                "Flag computer_control_access is not enabled",
                android.companion.virtualdevice.flags.Flags.computerControlAccess()
            )
        }

        /**
         * Gets the result of this future with a timeout, wrapping TimeoutException with a specific
         * message.
         */
        fun <T> CompletableFuture<T>.getWithMessage(
            timeout: Long,
            unit: TimeUnit,
            waitingFor: String,
        ): T {
            try {
                return get(timeout, unit)
            } catch (e: TimeoutException) {
                throw AssertionError("Timed out waiting for $waitingFor", e)
            }
        }
    }
}

class ComputerControlAgentActivity : Activity()

class ComputerControlAgentService : Service() {
    override fun onBind(intent: Intent?): IBinder? = Binder()
}

class MyVoiceInteractionService : VoiceInteractionService()

class MyVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return VoiceInteractionSession(this)
    }
}
