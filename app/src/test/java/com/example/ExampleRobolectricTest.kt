package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.ReelsConfirmationOverlay
import com.example.ui.theme.ReelGuardTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun appName_isReelGuard() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ReelGuard", appName)
    }

    @Test
    fun confirmationOverlay_allowsChoosing1To10MinutesAndConfirming() {
        var confirmedMinutes = -1
        var leftReels = false

        composeTestRule.setContent {
            ReelGuardTheme {
                ReelsConfirmationOverlay(
                    initialMinutes = 3,
                    onLeaveReels = { leftReels = true },
                    onConfirmTimer = { confirmedMinutes = it },
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prompt_title").assertIsDisplayed()
        composeTestRule.onNodeWithText("Are you sure?").assertIsDisplayed()

        // Select 7 minutes from 1-10 picker
        composeTestRule.onNodeWithTag("timer_option_7").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("7 minutes").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("start_timer_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(7, confirmedMinutes)
        assertTrue(!leftReels)
    }

    @Test
    fun confirmationOverlay_leaveReelsTriggersExitCallback() {
        var leftReels = false

        composeTestRule.setContent {
            ReelGuardTheme {
                ReelsConfirmationOverlay(
                    initialMinutes = 2,
                    onLeaveReels = { leftReels = true },
                    onConfirmTimer = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("leave_reels_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(leftReels)
    }
}
