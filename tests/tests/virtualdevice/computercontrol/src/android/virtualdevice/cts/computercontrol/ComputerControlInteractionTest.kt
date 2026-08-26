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

package android.virtualdevice.cts.computercontrol

import android.computercontrol.testapp.common.Action
import android.computercontrol.testapp.common.Constants
import android.computercontrol.testapp.common.TestAppFocusRequester
import android.computercontrol.testapp.common.TestAppInteractionReceiver
import android.content.ComponentName
import android.content.Intent
import android.server.wm.LockScreenSession
import android.util.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.extensions.computercontrol.ComputerControlSession
import com.android.extensions.computercontrol.ComputerControlSession.InteractionException
import com.android.extensions.computercontrol.ComputerControlSession.ScreenshotException
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComputerControlInteractionTest {

    @get:Rule val computerControlRule = ComputerControlRule()

    private val context = getInstrumentation().context
    private val testAppInteractions = TestAppInteractionReceiver(context)
    private val focusRequester = TestAppFocusRequester(context)

    private fun getSessionSize(testAppAgent: TestAppAgent): Size = testAppAgent.getDisplaySize()

    private fun getEdgeCoordinates(size: Size) =
        listOf(
            Pair(0, 0), // Top-left
            Pair(size.width - 1, 0), // Top-right
            Pair(0, size.height - 1), // Bottom-left
            Pair(size.width - 1, size.height - 1), // Bottom-right
            Pair(size.width / 2, 0), // Top-middle
            Pair(size.width / 2, size.height - 1), // Bottom-middle
            Pair(0, size.height / 2), // Left-middle
            Pair(size.width - 1, size.height / 2), // Right-middle
        )

    private fun getOutOfBoundsCoordinates(size: Size) =
        listOf(
            // Positive out of bounds
            Pair(size.width, 0),
            Pair(0, size.height),
            Pair(size.width, size.height),
            Pair(size.width + 100, size.height + 100),
            // Negative coordinates
            Pair(-1, -1),
            Pair(-1, 0),
            Pair(0, -1),
            Pair(-100, -100),
        )

    @After
    fun tearDown() {
        testAppInteractions.close()
    }

    fun launchTestApp(className: String? = null): TestAppAgent {
        // TODO(b/463464798): Added failure test case to verify the behavior
        // when consent dialog is pending on the screen or consent is
        // denied from Settings.
        val intent = if (className != null) {
            Intent().setClassName(TEST_APP_PACKAGE_NAME, className)
        } else {
            context.packageManager.getLaunchIntentForPackage(TEST_APP_PACKAGE_NAME)
                ?: throw IllegalArgumentException(
                    "No launch intent found for package: $TEST_APP_PACKAGE_NAME"
                )
        }
        return computerControlRule.launchApp(
            packageNames = listOf(TEST_APP_PACKAGE_NAME),
            intent = intent,
            waitAction = { testAppInteractions.nextAction<Action.ActivityReady>() }
        )
    }

    private fun launchSessionWithBlockTrigger(
        setupAgent: () -> TestAppAgent,
        expectedBlockReason: Int? = null,
        blockTrigger: (TestAppAgent) -> Unit,
    ): TestAppAgent {
        val agent = setupAgent()
        try {
            agent.assertInvokeOnBlocked {
                blockTrigger(agent)
            }
            if (expectedBlockReason != null) {
                assertThat(agent.blockReason).isEqualTo(expectedBlockReason)
            }
            return agent
        } catch (e: Throwable) {
            agent.close()
            throw e
        }
    }

    private fun launchBlockedSession(): TestAppAgent =
        launchSessionWithBlockTrigger(
            setupAgent = { launchTestApp() },
            expectedBlockReason = ComputerControlSession.BLOCK_REASON_CALLER_INITIATED
        ) { agent ->
            agent.notifyBlocked()
        }

    private fun launchSuspendedSession(): TestAppAgent =
        launchSessionWithBlockTrigger(
            setupAgent = { launchTestApp() },
            expectedBlockReason = ComputerControlSession.BLOCK_REASON_SUSPENDED
        ) { agent ->
            agent.notifySuspend()
        }

    private fun launchSecureContentSession(): TestAppAgent =
        launchSessionWithBlockTrigger(
            setupAgent = { computerControlRule.launchApp(
                listOf(TEST_APP_PACKAGE_NAME, TEST_APP2_PACKAGE_NAME),
                Intent().setComponent(TEST_APP_COMPONENT_NAME)
            ) },
            expectedBlockReason = ComputerControlSession.BLOCK_REASON_SECURE_CONTENT
        ) { agent ->
            agent.launchApplication(
                TEST_APP2_PACKAGE_NAME,
                TEST_APP2_SECURE_ACTIVITY_CLASS_NAME
            )
        }

    private fun launchDisallowedActivityInNewTaskSession(): TestAppAgent =
        launchSessionWithBlockTrigger(
            setupAgent = { computerControlRule.launchApp(
                listOf(TEST_APP2_PACKAGE_NAME),
                Intent().setComponent(TEST_APP2_COMPONENT_NAME)
            ) },
            expectedBlockReason = ComputerControlSession.BLOCK_REASON_DISALLOWED_ACTIVITY_LAUNCH
        ) { agent ->
            runCatching {
                agent.longPress(0, 0)
            }
        }

    private fun launchDisallowedActivityInSameTaskSession(): TestAppAgent {
        val packageNames = listOf(TEST_APP2_PACKAGE_NAME)
        val intent = Intent().setClassName(
            TEST_APP2_COMPONENT_NAME.packageName,
            TEST_APP2_COMPONENT_NAME.className
        ).putExtra(Constants.EXTRA_LAUNCH_IN_NEW_TASK, false)

        return launchSessionWithBlockTrigger(
            setupAgent = { computerControlRule.launchApp(packageNames, intent) },
            expectedBlockReason = ComputerControlSession.BLOCK_REASON_DISALLOWED_ACTIVITY_LAUNCH
        ) { agent ->
            runCatching {
                agent.longPress(0, 0)
            }
        }
    }

    private fun verifyInteractionsProhibited(testAppAgent: TestAppAgent) {
        val size = getSessionSize(testAppAgent)
        val x = size.width / 2
        val y = size.height / 2

        assertThrows(InteractionException::class.java) {
            testAppAgent.tap(x, y)
        }.also {
            assertThat(it.errorCode)
                .isEqualTo(InteractionException.ERROR_NOT_PERMITTED)
        }

        assertThrows(InteractionException::class.java) {
            testAppAgent.longPress(x, y)
        }.also {
            assertThat(it.errorCode)
                .isEqualTo(InteractionException.ERROR_NOT_PERMITTED)
        }

        assertThrows(InteractionException::class.java) {
            testAppAgent.swipe(x, y, x + size.width / 5, y + size.height / 5)
        }.also {
            assertThat(it.errorCode)
                .isEqualTo(InteractionException.ERROR_NOT_PERMITTED)
        }

        assertThrows(InteractionException::class.java) {
            testAppAgent.performAction(ComputerControlSession.ACTION_GO_BACK)
        }.also {
            assertThat(it.errorCode)
                .isEqualTo(InteractionException.ERROR_NOT_PERMITTED)
        }

        assertThrows(InteractionException::class.java) {
            testAppAgent.insertText("test")
        }.also {
            assertThat(it.errorCode)
                .isEqualTo(InteractionException.ERROR_NOT_PERMITTED)
        }
    }

    private fun verifyScreenshotAllowed(setupAgent: () -> TestAppAgent) {
        var agent: TestAppAgent? = null
        try {
            agent = setupAgent()
            val screenshot = agent.getScreenshot()
            assertThat(screenshot).isNotNull()
            screenshot!!.close()
        } finally {
            agent?.close()
        }
    }

    private fun verifyUiSnapshotProhibited(setupAgent: () -> TestAppAgent) {
        var agent: TestAppAgent? = null
        try {
            agent = setupAgent()
            val exception = assertThrows(ScreenshotException::class.java) {
                agent.getUiSnapshot()
            }
            assertThat(exception.errorCode)
                .isEqualTo(ScreenshotException.ERROR_PROHIBITED)
        } finally {
            agent?.close()
        }
    }

    @Test
    fun tap_succeeds() =
        launchTestApp().use { testAppAgent ->
            val size = getSessionSize(testAppAgent)
            val x = size.width / 2
            val y = size.height / 2
            testAppAgent.tap(x, y)

            val tap = testAppInteractions.nextAction<Action.Tap>()
            assertThat(tap.x).isEqualTo(x)
            assertThat(tap.y).isEqualTo(y)
        }

    @Test
    fun longPress_succeeds() =
        launchTestApp().use { testAppAgent ->
            val size = getSessionSize(testAppAgent)
            val x = size.width / 2
            val y = size.height / 2
            testAppAgent.longPress(x, y)

            val longPress = testAppInteractions.nextAction<Action.LongPress>()
            assertThat(longPress.x).isEqualTo(x)
            assertThat(longPress.y).isEqualTo(y)
        }

    @Test
    fun longPress_edge_succeeds() =
        launchTestApp().use { testAppAgent ->
            // Test long pressing at the corners and edges of the screen.
            val size = getSessionSize(testAppAgent)
            for ((x, y) in getEdgeCoordinates(size)) {
                testAppAgent.longPress(x, y)

                val longPress = testAppInteractions.nextAction<Action.LongPress>()
                assertThat(longPress.x).isEqualTo(x)
                assertThat(longPress.y).isEqualTo(y)
            }
        }

    @Test
    fun longPress_outOfBounds_throws() =
        launchTestApp().use { testAppAgent ->
            // Test long pressing outside the screen bounds.
            val size = getSessionSize(testAppAgent)
            for ((x, y) in getOutOfBoundsCoordinates(size)) {
                assertThrows(IllegalArgumentException::class.java) { testAppAgent.longPress(x, y) }
            }
        }

    @Test
    fun swipe_succeeds() =
        launchTestApp().use { testAppAgent ->
            val size = getSessionSize(testAppAgent)
            val x1 = size.width / 2
            val y1 = size.height / 2
            val x2 = size.width / 4
            val y2 = size.height / 4
            testAppAgent.swipe(x1, y1, x2, y2)

            val swipe = testAppInteractions.nextAction<Action.Swipe>()
            assertThat(swipe.x1).isEqualTo(x1)
            assertThat(swipe.y1).isEqualTo(y1)
            assertThat(swipe.x2).isEqualTo(x2)
            assertThat(swipe.y2).isEqualTo(y2)
        }

    @Test
    fun swipe_edge_succeeds() =
        launchTestApp().use { testAppAgent ->
            val size = getSessionSize(testAppAgent)
            val centerX = size.width / 2
            val centerY = size.height / 2

            // Test swiping from/to the corners and edges of the screen.
            val testCases =
                getEdgeCoordinates(size).flatMap { (x, y) ->
                    listOf(
                        // From center to edge and back
                        arrayOf(centerX, centerY, x, y),
                        arrayOf(x, y, centerX, centerY),
                    )
                } +
                    listOf(
                        // Edge to edge
                        arrayOf(0, centerY, size.width - 1, centerY), // Left to Right
                        arrayOf(size.width - 1, centerY, 0, centerY), // Right to Left
                        arrayOf(centerX, 0, centerX, size.height - 1), // Top to Bottom
                        arrayOf(centerX, size.height - 1, centerX, 0), // Bottom to Top
                    )

            for (coords in testCases) {
                val (x1, y1, x2, y2) = coords
                testAppAgent.swipe(x1, y1, x2, y2)

                val swipe = testAppInteractions.nextAction<Action.Swipe>()
                assertThat(swipe.x1).isEqualTo(x1)
                assertThat(swipe.y1).isEqualTo(y1)
                assertThat(swipe.x2).isEqualTo(x2)
                assertThat(swipe.y2).isEqualTo(y2)
            }
        }

    @Test
    fun swipe_outOfBounds_throws() =
        launchTestApp().use { testAppAgent ->
            val size = getSessionSize(testAppAgent)
            val centerX = size.width / 2
            val centerY = size.height / 2

            // Swipes that are not entirely within the display bounds should be rejected.
            val outOfBoundsTestCases =
                getOutOfBoundsCoordinates(size).flatMap { (x, y) ->
                    listOf(
                        // From center to out-of-bounds and back
                        arrayOf(centerX, centerY, x, y),
                        arrayOf(x, y, centerX, centerY),
                    )
                } +
                    listOf(
                        // From one out-of-bounds point to another, intersecting the screen
                        arrayOf(
                            getOutOfBoundsCoordinates(size)[5].first,
                            centerY,
                            getOutOfBoundsCoordinates(size)[0].first,
                            centerY,
                        ), // Horizontal
                        arrayOf(
                            centerX,
                            getOutOfBoundsCoordinates(size)[6].second,
                            centerX,
                            getOutOfBoundsCoordinates(size)[1].second,
                        ), // Vertical
                    )

            for (coords in outOfBoundsTestCases) {
                val (x1, y1, x2, y2) = coords
                assertThrows(IllegalArgumentException::class.java) {
                    testAppAgent.swipe(x1, y1, x2, y2)
                }
            }
        }

    @Test
    fun performAction_goBack_succeeds() =
        launchTestApp().use { testAppAgent ->
            testAppAgent.performAction(ComputerControlSession.ACTION_GO_BACK)

            val goBack = testAppInteractions.nextAction<Action.GoBack>()
        }

    @Test
    fun tap_edge_succeeds() =
        launchTestApp().use { testAppAgent ->
            // Test tapping at the corners and edges of the screen.
            val size = getSessionSize(testAppAgent)
            for ((x, y) in getEdgeCoordinates(size)) {
                testAppAgent.tap(x, y)

                val tap = testAppInteractions.nextAction<Action.Tap>()
                assertThat(tap.x).isEqualTo(x)
                assertThat(tap.y).isEqualTo(y)
            }
        }

    @Test
    fun tap_outOfBounds_throws() =
        launchTestApp().use { testAppAgent ->
            // Test tapping outside the screen bounds.
            val size = getSessionSize(testAppAgent)
            for ((x, y) in getOutOfBoundsCoordinates(size)) {
                assertThrows(IllegalArgumentException::class.java) { testAppAgent.tap(x, y) }
            }
        }

    @Test
    fun getScreenshot_returnsScreenshot() =
        launchTestApp().use { testAppAgent ->
            val size = getSessionSize(testAppAgent)
            val screenshot = testAppAgent.getScreenshot()
            assertThat(screenshot).isNotNull()
            screenshot!!.use {
                assertThat(it.width).isEqualTo(size.width)
                assertThat(it.height).isEqualTo(size.height)
            }
        }

    @Test
    fun insertText_succeeds() =
        launchTestApp(TEST_APP_CLASS_NAME).use { testAppAgent ->
            // Insert text1 to text field 1.
            val text1 = "Hello World"
            val text2 = "Goodbye World"
            focusRequester.requestFocus(Constants.TEXT_FIELD_1)
            testAppAgent.insertText(text1)
            var insertText1 = testAppInteractions.nextAction<Action.TextFieldValueChange>()
            assertThat(insertText1.textFieldId).isEqualTo(Constants.TEXT_FIELD_1)
            assertThat(insertText1.text).isEqualTo(text1)
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(Constants.TEXT_FIELD_1)

            // Insert text2 to text field 1 again.
            testAppAgent.insertText(text2)
            insertText1 = testAppInteractions.nextAction<Action.TextFieldValueChange>()
            assertThat(insertText1.textFieldId).isEqualTo(Constants.TEXT_FIELD_1)
            assertThat(insertText1.text).isEqualTo(text2)
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(Constants.TEXT_FIELD_1)

            // Insert text2 to text field 2.
            focusRequester.requestFocus(Constants.TEXT_FIELD_2)
            testAppAgent.insertText(text2)
            val insertText2 = testAppInteractions.nextAction<Action.TextFieldValueChange>()
            assertThat(insertText2.textFieldId).isEqualTo(Constants.TEXT_FIELD_2)
            assertThat(insertText2.text).isEqualTo(text2)
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(Constants.TEXT_FIELD_2)
        }

    @Test
    fun insertText_combinations_succeeds() =
        launchTestApp(TEST_APP_CLASS_NAME).use { testAppAgent ->
            val textFieldId = Constants.TEXT_FIELD_1
            focusRequester.requestFocus(textFieldId)

            fun assertText(expectedText: String, expectedUncommittedText: String) {
                val nonNullChange = testAppInteractions.nextAction<Action.TextFieldValueChange>()
                assertThat(nonNullChange.textFieldId).isEqualTo(textFieldId)
                assertThat(nonNullChange.text).isEqualTo(expectedText)
                if (expectedUncommittedText.isEmpty()) {
                    assertThat(nonNullChange.uncommittedText).isAnyOf(null, "")
                } else {
                    assertThat(nonNullChange.uncommittedText).isEqualTo(expectedUncommittedText)
                }
            }
            // Initial state is empty.

            // Insert "text1", don't replace, commit.
            testAppAgent.insertText("text1", replaceExisting = false, commitText = true)
            assertText("text1", "")
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(textFieldId)

            // Insert "text2" to append, don't replace, commit.
            testAppAgent.insertText(" text2", replaceExisting = false, commitText = true)
            assertText("text1 text2", "")
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(textFieldId)

            // Insert " text3" as composing text, don't replace, don't commit.
            testAppAgent.insertText(
                " text3",
                replaceExisting = false,
                commitText = false,
                waitForStable = false,
            )
            assertText("text1 text2 text3", "")

            // Insert " text4" to append to composing text, don't replace, don't commit.
            testAppAgent.insertText(
                " text4",
                replaceExisting = false,
                commitText = false,
                waitForStable = false,
            )
            assertText("text1 text2 text3 text4", "")

            // Commit the composing text by inserting an empty string, then append.
            testAppAgent.insertText("", replaceExisting = false, commitText = true)
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(textFieldId)
            testAppAgent.insertText(" text5", replaceExisting = false, commitText = true)
            assertText("text1 text2 text3 text4 text5", "")
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(textFieldId)

            // Replace all text and commit.
            testAppAgent.insertText("replaced", replaceExisting = true, commitText = true)
            assertText("replaced", "")
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(textFieldId)

            // Replace text with composing text, don't commit.
            testAppAgent.insertText(
                "new composing",
                replaceExisting = true,
                commitText = false,
                waitForStable = false,
            )
            assertText("new composing", "")

            // Append to the new composing text, don't commit.
            testAppAgent.insertText(
                " more",
                replaceExisting = false,
                commitText = false,
                waitForStable = false,
            )
            assertText("new composing more", "")

            // Commit the current composing text, then append.
            testAppAgent.insertText("", replaceExisting = false, commitText = true)
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(textFieldId)
            testAppAgent.insertText(" final", replaceExisting = false, commitText = true)
            assertText("new composing more final", "")
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(textFieldId)

            // Replace with empty string and commit to clear the text field.
            testAppAgent.insertText("", replaceExisting = true, commitText = true)
            assertText("", "")
            assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                .isEqualTo(textFieldId)
        }

    @Test
    fun insertText_deviceLocked_succeeds() =
        launchTestApp(TEST_APP_CLASS_NAME).use { testAppAgent ->
            LockScreenSession(getInstrumentation(), computerControlRule.windowManagerStateHelper)
                .use { lockSession ->
                    lockSession.setLockCredential().gotoKeyguard()

                    // Insert text1 to text field 1.
                    val text1 = "Hello World"
                    val text2 = "Goodbye World"
                    focusRequester.requestFocus(Constants.TEXT_FIELD_1)
                    testAppAgent.insertText(text1)
                    var insertText1 = testAppInteractions.nextAction<Action.TextFieldValueChange>()
                    assertThat(insertText1.textFieldId).isEqualTo(Constants.TEXT_FIELD_1)
                    assertThat(insertText1.text).isEqualTo(text1)
                    assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                        .isEqualTo(Constants.TEXT_FIELD_1)

                    // Insert text2 to text field 1 again.
                    testAppAgent.insertText(text2)
                    insertText1 = testAppInteractions.nextAction<Action.TextFieldValueChange>()
                    assertThat(insertText1.textFieldId).isEqualTo(Constants.TEXT_FIELD_1)
                    assertThat(insertText1.text).isEqualTo(text2)
                    assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                        .isEqualTo(Constants.TEXT_FIELD_1)

                    // Insert text2 to text field 2.
                    focusRequester.requestFocus(Constants.TEXT_FIELD_2)
                    testAppAgent.insertText(text2)
                    val insertText2 = testAppInteractions.nextAction<Action.TextFieldValueChange>()
                    assertThat(insertText2.textFieldId).isEqualTo(Constants.TEXT_FIELD_2)
                    assertThat(insertText2.text).isEqualTo(text2)
                    assertThat(testAppInteractions.nextAction<Action.TextFieldCommit>().textFieldId)
                        .isEqualTo(Constants.TEXT_FIELD_2)
                }
        }

    @Test
    fun insertText_noFocus_throws() =
        launchTestApp(TEST_APP_CLASS_NAME).use { testAppAgent ->
            // Insert text without focusing on any text field should throw InteractionException
            // with ERROR_FAILED.
            var exception = assertThrows(InteractionException::class.java) {
                testAppAgent.insertText(
                    "should not appear",
                    replaceExisting = false,
                    commitText = true
                )
            }
            assertThat(exception.errorCode)
                .isEqualTo(InteractionException.ERROR_FAILED)

            exception = assertThrows(InteractionException::class.java) {
                testAppAgent.insertText(
                    "should not appear",
                    replaceExisting = true,
                    commitText = true
                )
            }
            assertThat(exception.errorCode)
                .isEqualTo(InteractionException.ERROR_FAILED)

            exception = assertThrows(InteractionException::class.java) {
                testAppAgent.insertText(
                    "should not appear",
                    replaceExisting = false,
                    commitText = false,
                )
            }
            assertThat(exception.errorCode)
                .isEqualTo(InteractionException.ERROR_FAILED)

            // Expect no text field value change action to be received.
            testAppInteractions.assertNoAction<Action.TextFieldValueChange>()
            testAppInteractions.assertNoAction<Action.TextFieldCommit>()
        }

    @Test
    fun launchMultipleTimes_succeeds() {
        for (i in 1..5) {
            launchTestApp().use { testAppAgent ->
                // Perform a simple action to ensure session is usable.
                val displaySize = testAppAgent.getDisplaySize()
                assertThat(displaySize.width).isGreaterThan(0)
                assertThat(displaySize.height).isGreaterThan(0)
            }
        }
    }

    @Test
    fun launchIntent_includesReferrer() {
        val intent = context.packageManager.getLaunchIntentForPackage(TEST_APP_PACKAGE_NAME)!!
        computerControlRule.launchApp(
            packageNames = listOf(TEST_APP_PACKAGE_NAME),
            intent = intent,
            waitAction = {
                val ready = testAppInteractions.nextAction<Action.ActivityReady>()
                assertThat(ready.referrer?.scheme).isEqualTo("android-app")
                assertThat(ready.referrer?.authority).isEqualTo(context.packageName)
            }
        ).use { agent ->
            // Launch successful and referrer verified via ActivityReady
        }
    }

    // ===========================================================================
    // Mirror Handover - Interactions Prohibited When Not Active

    @Test
    fun interaction_prohibited_whenCallerInitiatedBlock() {
        launchBlockedSession().use { testAppAgent ->
            verifyInteractionsProhibited(testAppAgent)
        }
    }

    @Test
    fun interaction_prohibited_whenSuspended() {
        launchSuspendedSession().use { testAppAgent ->
            verifyInteractionsProhibited(testAppAgent)
        }
    }

    @Test
    fun interaction_prohibited_whenSecureContentVisible() {
        launchSecureContentSession().use { testAppAgent ->
            verifyInteractionsProhibited(testAppAgent)
        }
    }

    @Test
    fun interaction_prohibited_whenDisallowedActivityLaunched() {
        launchDisallowedActivityInNewTaskSession().use { testAppAgent ->
            verifyInteractionsProhibited(testAppAgent)
        }
    }

    // ===========================================================================
    // Mirror Handover - Screenshot Allowed BEFORE User Interaction

    @Test
    fun screenshot_allowedBeforeInteraction_whenCallerInitiatedBlock() {
        verifyScreenshotAllowed { launchBlockedSession() }
    }

    @Test
    fun screenshot_allowedBeforeInteraction_whenSuspended() {
        verifyScreenshotAllowed { launchSuspendedSession() }
    }

    @Test
    fun screenshot_allowedBeforeInteraction_whenDisallowedActivityLaunchedInSameTask() {
        verifyScreenshotAllowed { launchDisallowedActivityInSameTaskSession() }
    }

    // ===========================================================================
    // Mirror Handover - UI Snapshots Prohibited When Not Active

    @Test
    fun uiSnapshot_prohibited_whenCallerInitiatedBlock() {
        verifyUiSnapshotProhibited { launchBlockedSession() }
    }

    @Test
    fun uiSnapshot_prohibited_whenSuspended() {
        verifyUiSnapshotProhibited { launchSuspendedSession() }
    }

    @Test
    fun uiSnapshot_prohibited_whenSecureContentVisible() {
        verifyUiSnapshotProhibited { launchSecureContentSession() }
    }

    @Test
    fun uiSnapshot_prohibited_whenDisallowedActivityLaunched() {
        verifyUiSnapshotProhibited { launchDisallowedActivityInNewTaskSession() }
    }

    // ===========================================================================
    // Mirror Handover - Screenshot Blocked

    @Test
    fun screenshot_blocked_whenSecureContentVisible() {
        launchSecureContentSession().use { testAppAgent ->
            testAppAgent.assertScreenshotBlocked()
        }
    }

    @Test
    fun screenshot_blocked_whenDisallowedActivityLaunchedInNewTask() {
        launchDisallowedActivityInNewTaskSession().use { testAppAgent ->
            testAppAgent.assertScreenshotBlocked()
        }
    }

    companion object {
        private const val TAG = "ComputerControlInteractionTest"
        private const val TEST_APP_PACKAGE_NAME = "android.computercontrol.testapp"
        private const val TEST_APP_CLASS_NAME = "android.computercontrol.testapp.app.AppActivity"
        private const val TEST_APP_MAIN_CLASS_NAME =
            "android.computercontrol.testapp.app.MainActivity"
        private val TEST_APP_COMPONENT_NAME =
            ComponentName(TEST_APP_PACKAGE_NAME, TEST_APP_MAIN_CLASS_NAME)

        private const val TEST_APP2_PACKAGE_NAME = "android.computercontrol.testapp2"
        private const val TEST_APP2_CLASS_NAME = "android.computercontrol.testapp2.MainActivity"
        private const val TEST_APP2_SECURE_ACTIVITY_CLASS_NAME =
            "android.computercontrol.testapp2.SecureContentActivity"
        private val TEST_APP2_COMPONENT_NAME =
            ComponentName(TEST_APP2_PACKAGE_NAME, TEST_APP2_CLASS_NAME)
        private val TEST_APP2_SECURE_COMPONENT_NAME =
            ComponentName(TEST_APP2_PACKAGE_NAME, TEST_APP2_SECURE_ACTIVITY_CLASS_NAME)
    }
}
