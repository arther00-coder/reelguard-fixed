package com.example.engine

import com.example.data.GuardSettings
import com.example.service.InstagramNodeAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelGuardControllerTest {

    private fun obs(
        context: InstagramScreenContext,
        igInFg: Boolean = context != InstagramScreenContext.OUTSIDE_INSTAGRAM,
        screenOn: Boolean = true,
        locked: Boolean = false,
        reelsTab: Boolean = false,
        feedTab: Boolean = false,
        scroll: Boolean = false,
        sig: String? = null,
    ) = GuardObservation(
        context = context,
        isInstagramInForeground = igInFg,
        isScreenInteractive = screenOn,
        isDeviceLocked = locked,
        isReelsTabSelected = reelsTab,
        isFeedTabSelected = feedTab,
        isUserScrollEvent = scroll,
        reelSignature = sig,
    )

    private fun openAndDebounceToPrompt(
        controller: ReelGuardController,
        advanceClock: (Long) -> Unit,
        reelsTab: Boolean = true,
    ): List<GuardAction> {
        controller.onObservation(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = reelsTab))
        advanceClock(ReelGuardController.REEL_DEBOUNCE_MS)
        return controller.onTick(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = reelsTab))
    }

    @Test
    fun inlineFeedReelPreview_isNeverBlocked() {
        assertFalse(InstagramNodeAnalyzer.isBoundsFullScreen(1080, 900, 1080, 2400))
        assertTrue(InstagramNodeAnalyzer.isBoundsFullScreen(1080, 2100, 1080, 2400))

        val feedInline = InstagramNodeAnalyzer.classifySignals(
            hasLegacyDmReelSignal = true,
            hasFullScreenClipsViewer = false,
            hasDmReelReply = false,
            wasRecentlyInDmChat = false,
            hasDmChatChrome = false,
            isReelsTabSelected = false,
            isFeedTabSelected = true,
            hasFeedChrome = true,
        )
        assertEquals(InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER, feedInline)

        val feedWithOverlay = InstagramNodeAnalyzer.classifySignals(
            hasLegacyDmReelSignal = true,
            hasFullScreenClipsViewer = true,
            hasDmReelReply = false,
            wasRecentlyInDmChat = false,
            hasDmChatChrome = false,
            isReelsTabSelected = false,
            isFeedTabSelected = true,
            hasFeedChrome = true,
        )
        assertEquals(InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER, feedWithOverlay)

        val controller = ReelGuardController()
        controller.updateSettings(GuardSettings(isGuardEnabled = true, nonDmReelTimerEnabled = true))
        val actions = controller.onObservation(obs(feedInline, feedTab = true))
        assertTrue(actions.isEmpty())
        assertEquals(GuardState.IDLE, controller.currentState)
        assertEquals(GuardOverlayState.NONE, controller.snapshot().overlayState)
    }

    @Test
    fun threeConsecutiveTimerExpiries_promptAppearsEveryTime_andResetsToIdle() {
        var now = 10_000L
        val logs = mutableListOf<String>()
        val controller = ReelGuardController(clock = { now }, logger = { logs += it })
        controller.updateSettings(
            GuardSettings(
                isGuardEnabled = true,
                nonDmReelTimerEnabled = true,
                defaultTimerMinutes = 1,
                exitToHomeScreen = false,
            ),
        )

        repeat(3) { cycle ->
            // 1. Enter full-screen Reels tab -> debounce -> PROMPTING
            val promptActions = openAndDebounceToPrompt(controller, { now += it }, reelsTab = true)
            assertEquals("Cycle ${cycle + 1} must enter PROMPTING", GuardState.PROMPTING, controller.currentState)
            assertEquals(GuardOverlayState.CONFIRMATION_PROMPT, controller.snapshot(now).overlayState)
            assertTrue(promptActions.any { it is GuardAction.RequestAudioFocus })

            // 2. Allow 1 minute -> TIMER_RUNNING with 60s
            controller.onUserAllowedTimer(1)
            assertEquals(GuardState.TIMER_RUNNING, controller.currentState)
            assertEquals(60, controller.snapshot(now).remainingSeconds)
            assertEquals(GuardOverlayState.ACTIVE_TIMER_PILL, controller.snapshot(now).overlayState)

            // 3. Advance clock in 250ms ticks until expiry (60 seconds = 240 ticks)
            var expireActions: List<GuardAction> = emptyList()
            repeat(240) {
                now += 250L
                val tick = controller.onTick(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true))
                if (tick.any { it is GuardAction.RecordIntervention }) {
                    expireActions = tick
                }
            }

            assertEquals("Cycle ${cycle + 1} must transition to EXITING", GuardState.EXITING, controller.currentState)
            assertTrue("Cycle ${cycle + 1} must click Home tab on Reels tab", expireActions.any { it is GuardAction.ClickHomeTab })
            assertFalse("Cycle ${cycle + 1} must never call Phone Home", expireActions.any { it is GuardAction.PressPhoneHome })
            assertEquals(0, controller.snapshot(now).remainingSeconds)

            // 4. Feed appears -> EXITING verifies closed -> resets cleanly to IDLE
            now += ReelGuardController.EXIT_MIN_SETTLE_MS
            controller.onTick(obs(InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER, feedTab = true))
            assertEquals("Cycle ${cycle + 1} must reset to IDLE", GuardState.IDLE, controller.currentState)
            assertEquals(0, controller.snapshot(now).remainingSeconds)

            // Re-enter quickly on next cycle (even before toast finishes)
            now += 200L
        }

        assertEquals(3, logs.count { it.contains("-> PROMPTING") })
    }

    @Test
    fun dmBlock_returnsToChatAndResets_thenReelsTabPromptsAgain() {
        var now = 5_000L
        val controller = ReelGuardController(clock = { now })
        controller.updateSettings(
            GuardSettings(
                isGuardEnabled = true,
                dmReelGuardEnabled = true,
                nonDmReelTimerEnabled = true,
                exitToHomeScreen = false,
            ),
        )

        // User is in DM chat, then opens a DM Reel -> playable without prompt
        controller.onObservation(obs(InstagramScreenContext.DIRECT_CHAT))
        now += 400L
        val enterDm = controller.onObservation(obs(InstagramScreenContext.DM_REEL, sig = "@friend_a"))
        assertTrue(enterDm.isEmpty())
        assertEquals(GuardState.DM_REEL_OPEN, controller.currentState)
        assertEquals(GuardOverlayState.NONE, controller.snapshot(now).overlayState)

        // User scrolls inside DM Reel after settle -> ONE Back action to chat
        now += ReelGuardController.DM_OPEN_SETTLE_MS + 100L
        val scrollActions = controller.onObservation(
            obs(InstagramScreenContext.DM_REEL, scroll = true, sig = "@friend_a"),
        )
        assertEquals(1, scrollActions.count { it is GuardAction.PressBack })
        assertTrue(scrollActions.any {
            it is GuardAction.RecordIntervention && it.intervention == InterventionType.DM_SCROLL_BLOCKED
        })
        assertEquals(GuardState.EXITING, controller.currentState)

        // Returned to DM chat -> EXITING verifies closed and resets fully to IDLE
        now += ReelGuardController.EXIT_MIN_SETTLE_MS
        controller.onTick(obs(InstagramScreenContext.DIRECT_CHAT))
        assertEquals(GuardState.IDLE, controller.currentState)

        // Immediately tap the Reels tab -> MUST show "Are you sure?" (no leftover DM grace!)
        now += 100L
        val promptActions = openAndDebounceToPrompt(controller, { now += it }, reelsTab = true)
        assertEquals(GuardState.PROMPTING, controller.currentState)
        assertEquals(GuardOverlayState.CONFIRMATION_PROMPT, controller.snapshot(now).overlayState)
        assertTrue(promptActions.any { it is GuardAction.RequestAudioFocus })
    }

    @Test
    fun swipingAndBriefDetectionMiss_duringTimer_neverStopsOrResetsTimer() {
        var now = 1_000L
        val controller = ReelGuardController(clock = { now })
        controller.updateSettings(
            GuardSettings(
                isGuardEnabled = true,
                nonDmReelTimerEnabled = true,
                defaultTimerMinutes = 2,
                exitToHomeScreen = false,
            ),
        )

        openAndDebounceToPrompt(controller, { now += it }, reelsTab = true)
        controller.onUserAllowedTimer(2) // 120s
        assertEquals(GuardState.TIMER_RUNNING, controller.currentState)
        assertEquals(120, controller.snapshot(now).remainingSeconds)

        // Swipe between Reels + emit 800 ms of transient missed detection (< PAUSE_GRACE_MS 1,200 ms)
        repeat(4) {
            now += 250L
            controller.onObservation(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true, scroll = true))
            assertEquals(GuardState.TIMER_RUNNING, controller.currentState)
        }
        now += 250L
        controller.onObservation(obs(InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER, reelsTab = false, scroll = true))
        now += 250L
        controller.onObservation(obs(InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER))
        now += 250L
        controller.onObservation(obs(InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER))
        // Must STILL be TIMER_RUNNING with pill visible (never stopped after 1 second!)
        assertEquals(GuardState.TIMER_RUNNING, controller.currentState)
        assertEquals(GuardOverlayState.ACTIVE_TIMER_PILL, controller.snapshot(now).overlayState)

        // Detection recovers -> clears grace and keeps counting smoothly
        now += 250L
        controller.onTick(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true))
        assertEquals(GuardState.TIMER_RUNNING, controller.currentState)
        assertEquals(118, controller.snapshot(now).remainingSeconds)

        // Verify countdown keeps running accurately for another 10 seconds
        repeat(40) {
            now += 250L
            controller.onTick(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true))
        }
        assertEquals(GuardState.TIMER_RUNNING, controller.currentState)
        assertEquals(108, controller.snapshot(now).remainingSeconds)
    }

    @Test
    fun leavingAndReturning_pausesAndHidesOutsideReels_andResumesExactRemainingTime() {
        var now = 20_000L
        val controller = ReelGuardController(clock = { now })
        controller.updateSettings(
            GuardSettings(
                isGuardEnabled = true,
                nonDmReelTimerEnabled = true,
                defaultTimerMinutes = 2,
                exitToHomeScreen = false,
            ),
        )

        openAndDebounceToPrompt(controller, { now += it }, reelsTab = true)
        controller.onUserAllowedTimer(2) // 120s

        // Watch 20 seconds -> 100s remaining
        repeat(80) {
            now += 250L
            controller.onTick(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true))
        }
        assertEquals(100, controller.snapshot(now).remainingSeconds)

        // Switch apps / minimize Instagram -> immediate TIMER_PAUSED & pill hidden
        controller.onObservation(obs(InstagramScreenContext.OUTSIDE_INSTAGRAM, igInFg = false))
        assertEquals(GuardState.TIMER_PAUSED, controller.currentState)
        assertEquals(GuardOverlayState.NONE, controller.snapshot(now).overlayState)
        assertEquals(100, controller.snapshot(now).remainingSeconds)

        // Wait 60 seconds outside Instagram -> remaining time must NOT change
        now += 60_000L
        controller.onTick(obs(InstagramScreenContext.OUTSIDE_INSTAGRAM, igInFg = false))
        assertEquals(GuardState.TIMER_PAUSED, controller.currentState)
        assertEquals(100, controller.snapshot(now).remainingSeconds)

        // Lock screen / unlock onto main Feed -> STILL paused with pill hidden
        controller.onObservation(obs(InstagramScreenContext.OUTSIDE_INSTAGRAM, igInFg = false, screenOn = false))
        controller.onObservation(obs(InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER, feedTab = true))
        assertEquals(GuardState.TIMER_PAUSED, controller.currentState)
        assertEquals(GuardOverlayState.NONE, controller.snapshot(now).overlayState)
        assertEquals(100, controller.snapshot(now).remainingSeconds)

        // Return to full-screen Reels -> resumes exact 100s (no fresh session!)
        controller.onObservation(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true))
        assertEquals(GuardState.TIMER_RUNNING, controller.currentState)
        assertEquals(GuardOverlayState.ACTIVE_TIMER_PILL, controller.snapshot(now).overlayState)
        assertEquals(100, controller.snapshot(now).remainingSeconds)

        // Advance 1 second -> 99s
        now += 1_000L
        controller.onTick(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true))
        assertEquals(99, controller.snapshot(now).remainingSeconds)
    }

    @Test
    fun instagramMainPage_neverCallsPhoneHome_andNeverPressesBackOnFeed() {
        var now = 30_000L
        val controller = ReelGuardController(clock = { now })
        controller.updateSettings(
            GuardSettings(
                isGuardEnabled = true,
                nonDmReelTimerEnabled = true,
                exitToHomeScreen = false,
            ),
        )

        // Case 1: Explore Reel (reelsTab = false) -> uses single Back, never Phone Home
        openAndDebounceToPrompt(controller, { now += it }, reelsTab = false)
        val declineExplore = controller.onUserDeclinedReels()
        assertEquals(1, declineExplore.count { it is GuardAction.PressBack })
        assertFalse(declineExplore.any { it is GuardAction.PressPhoneHome })

        // Even if Back didn't close after fallback threshold -> clicks Home tab, NEVER Phone Home
        now += ReelGuardController.EXIT_FALLBACK_AFTER_MS
        val fallbackActions = controller.onTick(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = false, feedTab = false))
        assertTrue(fallbackActions.any { it is GuardAction.ClickHomeTab })
        assertFalse(fallbackActions.any { it is GuardAction.PressPhoneHome })

        // Max wait timeout always resets to IDLE
        now += ReelGuardController.EXIT_MAX_WAIT_MS
        controller.onTick(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = false))
        assertEquals(GuardState.IDLE, controller.currentState)

        // Case 2: Timer expires while ALREADY on the main Feed -> ZERO Back/Home actions!
        openAndDebounceToPrompt(controller, { now += it }, reelsTab = true)
        controller.onUserAllowedTimer(1)
        now += 60_000L
        val alreadyOnFeedActions = controller.onTick(
            obs(InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER, feedTab = true),
        )
        assertFalse(alreadyOnFeedActions.any { it is GuardAction.PressBack })
        assertFalse(alreadyOnFeedActions.any { it is GuardAction.PressPhoneHome })
        assertFalse(alreadyOnFeedActions.any { it is GuardAction.ClickHomeTab })
        assertEquals(GuardState.IDLE, controller.currentState)
    }

    @Test
    fun prompting_ignoresTransientChurn_andDismissesOnConfirmedExit() {
        var now = 40_000L
        val controller = ReelGuardController(clock = { now })
        controller.updateSettings(GuardSettings(isGuardEnabled = true, nonDmReelTimerEnabled = true))

        openAndDebounceToPrompt(controller, { now += it }, reelsTab = true)
        assertEquals(GuardState.PROMPTING, controller.currentState)

        // Transient Instagram screens do not dismiss the prompt
        assertTrue(controller.onObservation(obs(InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER)).isEmpty())
        assertTrue(controller.onObservation(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true)).isEmpty())
        assertEquals(GuardState.PROMPTING, controller.currentState)

        // Briefly absent (< 800 ms) then back -> stays PROMPTING
        controller.onTick(obs(InstagramScreenContext.OUTSIDE_INSTAGRAM, igInFg = false))
        now += 500L
        controller.onTick(obs(InstagramScreenContext.OUTSIDE_INSTAGRAM, igInFg = false))
        assertEquals(GuardState.PROMPTING, controller.currentState)
        controller.onTick(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true))
        assertEquals(GuardState.PROMPTING, controller.currentState)

        // Continuously absent >= 800 ms -> cleanly resets to IDLE and releases audio focus
        controller.onTick(obs(InstagramScreenContext.OUTSIDE_INSTAGRAM, igInFg = false))
        now += ReelGuardController.PROMPT_EXIT_CONFIRM_MS
        val exitActions = controller.onTick(obs(InstagramScreenContext.OUTSIDE_INSTAGRAM, igInFg = false))
        assertTrue(exitActions.any { it is GuardAction.AbandonAudioFocus })
        assertEquals(GuardState.IDLE, controller.currentState)
    }

    @Test
    fun dmReelOpen_switchingToReelsTab_triggersPrompt() {
        var now = 50_000L
        val controller = ReelGuardController(clock = { now })
        controller.updateSettings(GuardSettings(isGuardEnabled = true, dmReelGuardEnabled = true, nonDmReelTimerEnabled = true))

        controller.onObservation(obs(InstagramScreenContext.DIRECT_CHAT))
        now += 200L
        controller.onObservation(obs(InstagramScreenContext.DM_REEL, sig = "@friend"))
        assertEquals(GuardState.DM_REEL_OPEN, controller.currentState)

        // Jump straight to Reels tab -> must never stay unguarded!
        controller.onObservation(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true))
        assertEquals(GuardState.REEL_DETECTED, controller.currentState)
        now += ReelGuardController.REEL_DEBOUNCE_MS
        controller.onTick(obs(InstagramScreenContext.NON_DM_REEL, reelsTab = true))
        assertEquals(GuardState.PROMPTING, controller.currentState)
    }
}
