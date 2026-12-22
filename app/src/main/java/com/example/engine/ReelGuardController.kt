package com.example.engine

import com.example.data.GuardSettings

/**
 * Single unified state machine controller for ReelGuard.
 *
 * States:
 * - IDLE: No active Reels viewer session.
 * - DM_REEL_OPEN: A Reel opened from a DM chat is playable until the user scrolls.
 * - REEL_DETECTED: Candidate full-screen non-DM Reel seen; waiting brief debounce (250 ms).
 * - PROMPTING: "Are you sure?" modal blocks touches and holds audio focus until user decides
 *              or Instagram is confirmed absent (800 ms).
 * - TIMER_RUNNING: Allowed non-DM Reels session actively counting down using real elapsed time.
 *                  Swiping or brief detection misses (< 1.2 s) never pause or stop the timer.
 * - TIMER_PAUSED: Allowed session paused because user left the viewer, switched apps, or locked
 *                 the screen. Exact remaining time is preserved and resumes on return.
 * - EXITING: Single exit action issued (Back, unselected Home tab, or Phone Home). Verifies the
 *            viewer closed (with at most one safe fallback if applicable), then resets to IDLE.
 */
class ReelGuardController(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val logger: (String) -> Unit = {},
) {
    private var settings = GuardSettings()
    private var state = GuardState.IDLE
    private var stateEnteredAtMs = 0L
    private var lastContext = InstagramScreenContext.OUTSIDE_INSTAGRAM
    private var previousNonReelContext = InstagramScreenContext.OUTSIDE_INSTAGRAM

    // DM session tracking (cleared completely whenever DM exit triggers or session resets).
    private var dmReelSignature: String? = null

    // Timer state (strictly owned by TIMER_RUNNING / TIMER_PAUSED).
    private var selectedMinutes = 3
    private var remainingMs = 0L
    private var lastRunningTickAtMs = -1L
    private var viewerMissingSinceMs = -1L

    // Prompt foreground-exit confirmation timestamp.
    private var promptAbsentSinceMs = -1L

    // Exit verification state (strictly owned by EXITING).
    private var exitReason: ExitReason? = null
    private var exitTarget: ExitTarget = ExitTarget.INSTAGRAM_MAIN_PAGE
    private var exitUsedReelsTab = false
    private var exitFallbackUsed = false
    private var exitKeepPromptCovered = false

    // Purely visual non-blocking toast (never delays or gates state transitions).
    private var toastMessage: String? = null
    private var toastExpiresAtMs = -1L

    val currentState: GuardState
        get() = state

    fun updateSettings(newSettings: GuardSettings) {
        settings = newSettings
        selectedMinutes = newSettings.defaultTimerMinutes.coerceIn(1, 10)
        if (!newSettings.isGuardEnabled && state != GuardState.IDLE) {
            clearToast()
            resetToIdle(reason = "guard_disabled")
        }
    }

    fun snapshot(now: Long = clock()): ControllerSnapshot {
        val overlay = computeOverlayState(now)
        val remainingSec = if (remainingMs <= 0L) 0 else ((remainingMs + 999L) / 1_000L).toInt()
        return ControllerSnapshot(
            guardState = state,
            currentContext = lastContext,
            overlayState = overlay,
            selectedMinutes = selectedMinutes,
            remainingSeconds = remainingSec,
            toastMessage = if (now < toastExpiresAtMs) toastMessage else null,
            exitReason = exitReason,
        )
    }

    fun needsActiveLoop(): Boolean =
        state != GuardState.IDLE || (toastMessage != null && toastExpiresAtMs > 0L)

    /**
     * Primary entry point for accessibility events and periodic 250 ms observations.
     */
    fun onObservation(obs: GuardObservation): List<GuardAction> {
        val now = clock()
        val actions = mutableListOf<GuardAction>()

        expireToastIfDue(now, actions)

        if (!settings.isGuardEnabled) {
            lastContext = obs.context
            return actions
        }

        // Advance active countdown using monotonic elapsed time BEFORE any state checks.
        if (state == GuardState.TIMER_RUNNING) {
            if (advanceTimerAndCheckExpiry(obs, now, actions)) {
                return actions
            }
        }

        val resolvedContext = resolveContext(obs)
        val previousContext = lastContext

        // Record latest non-Reel context for legitimate DM-to-Reel origin tracking ONLY in IDLE.
        if (state == GuardState.IDLE &&
            (resolvedContext == InstagramScreenContext.DIRECT_CHAT ||
                resolvedContext == InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER ||
                resolvedContext == InstagramScreenContext.OUTSIDE_INSTAGRAM)
        ) {
            previousNonReelContext = resolvedContext
        }

        lastContext = resolvedContext

        when (state) {
            GuardState.IDLE -> handleIdle(obs, resolvedContext, now, actions)
            GuardState.DM_REEL_OPEN -> handleDmReelOpen(obs, resolvedContext, previousContext, now, actions)
            GuardState.REEL_DETECTED -> handleReelDetected(obs, resolvedContext, now, actions)
            GuardState.PROMPTING -> handlePrompting(obs, now, actions)
            GuardState.TIMER_RUNNING -> handleTimerRunning(obs, resolvedContext, now, actions)
            GuardState.TIMER_PAUSED -> handleTimerPaused(obs, resolvedContext, now, actions)
            GuardState.EXITING -> handleExiting(obs, resolvedContext, now, actions)
        }

        return actions
    }

    /**
     * Periodic tick invoked by the service's single loop (every ~250 ms).
     */
    fun onTick(obs: GuardObservation): List<GuardAction> = onObservation(obs)

    fun onUserAllowedTimer(minutes: Int): List<GuardAction> {
        if (state != GuardState.PROMPTING) return emptyList()
        val now = clock()
        val clamped = minutes.coerceIn(1, 10)
        selectedMinutes = clamped
        remainingMs = clamped * 60_000L
        lastRunningTickAtMs = now
        viewerMissingSinceMs = -1L
        promptAbsentSinceMs = -1L
        clearToast()
        transitionTo(GuardState.TIMER_RUNNING, now, reason = "user_allowed_${clamped}m")
        return listOf(
            GuardAction.AbandonAudioFocus,
            GuardAction.SyncOverlay("timer_started_${clamped}m"),
        )
    }

    fun onUserDeclinedReels(reason: String = "user_declined"): List<GuardAction> {
        if (state != GuardState.PROMPTING) return emptyList()
        val now = clock()
        clearTimerState()
        promptAbsentSinceMs = -1L
        return beginExit(
            reason = ExitReason.USER_DECLINED,
            keepPromptCovered = true,
            isReelsTabSelected = exitUsedReelsTab,
            isFeedTabSelected = false,
            alreadyClosed = false,
            now = now,
            logReason = reason,
            intervention = InterventionType.REELS_DECLINED,
        )
    }

    /**
     * Reports whether a [GuardAction.ClickHomeTab] action succeeded so the controller knows if a
     * single fallback Back is needed in INSTAGRAM_MAIN_PAGE mode.
     */
    fun onHomeTabClickResult(clicked: Boolean): List<GuardAction> {
        if (state != GuardState.EXITING || clicked || exitFallbackUsed) return emptyList()
        if (exitTarget == ExitTarget.INSTAGRAM_MAIN_PAGE && exitReason != ExitReason.DM_SCROLL_BLOCKED) {
            exitFallbackUsed = true
            logger("exit=HOME_TAB_FAILED -> fallback GLOBAL_ACTION_BACK_ONCE reason=$exitReason")
            return listOf(GuardAction.PressBack(reason = "home_tab_click_failed_$exitReason"))
        }
        return emptyList()
    }

    /**
     * Resolves whether a screen is a DM Reel or non-DM Reel without sticky post-block flags.
     * The Reels tab (isReelsTabSelected == true) is NEVER treated as a DM Reel.
     */
    private fun resolveContext(obs: GuardObservation): InstagramScreenContext {
        if (!obs.isInstagramInForeground) {
            return InstagramScreenContext.OUTSIDE_INSTAGRAM
        }
        if (obs.context == InstagramScreenContext.DM_REEL && !obs.isReelsTabSelected) {
            return InstagramScreenContext.DM_REEL
        }
        if (obs.context == InstagramScreenContext.NON_DM_REEL && !obs.isReelsTabSelected) {
            // Only treat as DM Reel if directly continuing an open DM Reel OR immediately
            // opening from DIRECT_CHAT (never after a DM scroll block!).
            val fromOpenDm = state == GuardState.DM_REEL_OPEN
            val fromDirectChat = state == GuardState.IDLE &&
                previousNonReelContext == InstagramScreenContext.DIRECT_CHAT
            if (fromOpenDm || fromDirectChat) {
                return InstagramScreenContext.DM_REEL
            }
        }
        return obs.context
    }

    private fun handleIdle(
        obs: GuardObservation,
        resolved: InstagramScreenContext,
        now: Long,
        actions: MutableList<GuardAction>,
    ) {
        when (resolved) {
            InstagramScreenContext.DM_REEL -> {
                dmReelSignature = obs.reelSignature
                transitionTo(GuardState.DM_REEL_OPEN, now, reason = "entered_dm_reel")
            }

            InstagramScreenContext.NON_DM_REEL -> {
                if (!settings.nonDmReelTimerEnabled) return
                exitUsedReelsTab = obs.isReelsTabSelected
                transitionTo(GuardState.REEL_DETECTED, now, reason = "detected_non_dm_reel")
            }

            InstagramScreenContext.DIRECT_CHAT,
            InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER,
            InstagramScreenContext.OUTSIDE_INSTAGRAM -> Unit
        }
    }

    private fun handleDmReelOpen(
        obs: GuardObservation,
        resolved: InstagramScreenContext,
        previousContext: InstagramScreenContext,
        now: Long,
        actions: MutableList<GuardAction>,
    ) {
        // If user switched to the Reels tab directly, treat it as a non-DM Reel immediately.
        if (obs.isReelsTabSelected && resolved == InstagramScreenContext.NON_DM_REEL) {
            dmReelSignature = null
            if (settings.nonDmReelTimerEnabled) {
                exitUsedReelsTab = true
                transitionTo(GuardState.REEL_DETECTED, now, reason = "dm_to_reels_tab")
            } else {
                resetToIdle(now, reason = "dm_to_reels_tab_timer_disabled")
            }
            return
        }

        if (resolved != InstagramScreenContext.DM_REEL) {
            dmReelSignature = null
            resetToIdle(now, reason = "left_dm_reel_$resolved")
            return
        }

        val settleElapsed = now - stateEnteredAtMs
        val signatureChanged = dmReelSignature != null &&
            obs.reelSignature != null &&
            obs.reelSignature != dmReelSignature
        val scrolled = settings.dmReelGuardEnabled &&
            settleElapsed >= DM_OPEN_SETTLE_MS &&
            (obs.isUserScrollEvent || (previousContext == InstagramScreenContext.DM_REEL && signatureChanged))

        if (scrolled) {
            dmReelSignature = null
            // Clear DM origin immediately so re-entering any Reel afterward prompts normally.
            previousNonReelContext = InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER
            lastContext = InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER
            actions += beginExit(
                reason = ExitReason.DM_SCROLL_BLOCKED,
                keepPromptCovered = false,
                isReelsTabSelected = false,
                isFeedTabSelected = false,
                alreadyClosed = false,
                now = now,
                logReason = "dm_scroll_blocked",
                intervention = InterventionType.DM_SCROLL_BLOCKED,
            )
        }
    }

    private fun handleReelDetected(
        obs: GuardObservation,
        resolved: InstagramScreenContext,
        now: Long,
        actions: MutableList<GuardAction>,
    ) {
        if (!settings.nonDmReelTimerEnabled) {
            resetToIdle(now, reason = "non_dm_timer_disabled")
            return
        }
        if (resolved != InstagramScreenContext.NON_DM_REEL) {
            if (resolved == InstagramScreenContext.DM_REEL) {
                dmReelSignature = obs.reelSignature
                transitionTo(GuardState.DM_REEL_OPEN, now, reason = "debounce_resolved_dm_reel")
            } else {
                resetToIdle(now, reason = "debounce_cancelled_$resolved")
            }
            return
        }

        exitUsedReelsTab = obs.isReelsTabSelected
        if (now - stateEnteredAtMs >= REEL_DEBOUNCE_MS) {
            selectedMinutes = settings.defaultTimerMinutes.coerceIn(1, 10)
            promptAbsentSinceMs = -1L
            clearToast()
            transitionTo(GuardState.PROMPTING, now, reason = "non_dm_reel_debounced")
            actions += GuardAction.RequestAudioFocus
            actions += GuardAction.SyncOverlay("prompt_shown")
        }
    }

    private fun handlePrompting(
        obs: GuardObservation,
        now: Long,
        actions: MutableList<GuardAction>,
    ) {
        // Keep prompt locked against overlay self-events and transient Instagram churn.
        // Dismiss ONLY on button tap or confirmed app exit / screen off / lock.
        val instagramActive = obs.isInstagramInForeground && obs.isScreenInteractive && !obs.isDeviceLocked
        if (instagramActive) {
            if (promptAbsentSinceMs >= 0L) {
                logger("prompt exit check cancelled: Instagram back in foreground")
                promptAbsentSinceMs = -1L
            }
            return
        }

        if (!obs.isScreenInteractive || obs.isDeviceLocked) {
            promptAbsentSinceMs = -1L
            resetToIdle(now, reason = "prompt_screen_off_or_locked")
            actions += GuardAction.AbandonAudioFocus
            actions += GuardAction.SyncOverlay("prompt_screen_off")
            return
        }

        if (promptAbsentSinceMs < 0L) {
            promptAbsentSinceMs = now
            return
        }

        if (now - promptAbsentSinceMs >= PROMPT_EXIT_CONFIRM_MS) {
            promptAbsentSinceMs = -1L
            resetToIdle(now, reason = "prompt_instagram_left_foreground")
            actions += GuardAction.AbandonAudioFocus
            actions += GuardAction.SyncOverlay("prompt_left_foreground")
        }
    }

    private fun advanceTimerAndCheckExpiry(
        obs: GuardObservation,
        now: Long,
        actions: MutableList<GuardAction>,
    ): Boolean {
        val deviceActive = obs.isScreenInteractive && !obs.isDeviceLocked && obs.isInstagramInForeground
        if (deviceActive && lastRunningTickAtMs >= 0L && now > lastRunningTickAtMs) {
            val delta = now - lastRunningTickAtMs
            // Count only while viewer is visible (or pause grace hasn't expired due to a swipe).
            remainingMs = (remainingMs - delta).coerceAtLeast(0L)
        }
        lastRunningTickAtMs = now

        if (remainingMs <= 0L) {
            val expiredTargetTab = obs.isReelsTabSelected
            val expiredFeedTab = obs.isFeedTabSelected
            val alreadyClosed = !obs.isInstagramInForeground || obs.context != InstagramScreenContext.NON_DM_REEL
            clearTimerState()
            actions += beginExit(
                reason = ExitReason.TIMER_EXPIRED,
                keepPromptCovered = false,
                isReelsTabSelected = expiredTargetTab,
                isFeedTabSelected = expiredFeedTab,
                alreadyClosed = alreadyClosed,
                now = now,
                logReason = "timer_expired",
                intervention = InterventionType.TIMER_EXPIRED,
            )
            return true
        }
        return false
    }

    private fun handleTimerRunning(
        obs: GuardObservation,
        resolved: InstagramScreenContext,
        now: Long,
        actions: MutableList<GuardAction>,
    ) {
        // Immediate pause if user minimizes Instagram, switches apps, locks screen, or turns screen off.
        if (!obs.isScreenInteractive || obs.isDeviceLocked || !obs.isInstagramInForeground) {
            val pauseReason = when {
                !obs.isScreenInteractive -> "screen_off"
                obs.isDeviceLocked -> "device_locked"
                else -> "app_backgrounded"
            }
            pauseTimer(now, reason = pauseReason, actions = actions)
            return
        }

        // Still inside full-screen Reels viewer -> keep counting seamlessly.
        if (resolved == InstagramScreenContext.NON_DM_REEL) {
            viewerMissingSinceMs = -1L
            exitUsedReelsTab = obs.isReelsTabSelected
            actions += GuardAction.SyncOverlay("timer_tick")
            return
        }

        // Swiping inside Reels can briefly emit non-viewer accessibility frames — never pause on swipe!
        if (obs.isUserScrollEvent) {
            viewerMissingSinceMs = -1L
            actions += GuardAction.SyncOverlay("timer_swipe_keep_alive")
            return
        }

        // Brief detection miss grace (1.2 s) so swiping between Reels never stops the timer.
        if (viewerMissingSinceMs < 0L) {
            viewerMissingSinceMs = now
            logger("timer pause grace started (miss screen=$resolved wait=${PAUSE_GRACE_MS}ms)")
            return
        }

        if (now - viewerMissingSinceMs >= PAUSE_GRACE_MS) {
            pauseTimer(now, reason = "left_viewer_$resolved", actions = actions)
        }
    }

    private fun handleTimerPaused(
        obs: GuardObservation,
        resolved: InstagramScreenContext,
        now: Long,
        actions: MutableList<GuardAction>,
    ) {
        if (remainingMs <= 0L) {
            clearTimerState()
            resetToIdle(now, reason = "paused_with_zero_remaining")
            actions += GuardAction.SyncOverlay("paused_zero_reset")
            return
        }

        // Returning to a DM Reel while a non-DM timer is paused: preserve DM blocking without losing remaining time.
        if (resolved == InstagramScreenContext.DM_REEL && obs.isUserScrollEvent && settings.dmReelGuardEnabled) {
            previousNonReelContext = InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER
            lastContext = InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER
            actions += GuardAction.PressBack(reason = "dm_scroll_while_paused")
            actions += GuardAction.RecordIntervention(InterventionType.DM_SCROLL_BLOCKED)
            showToast("DM scroll blocked • Returned to chat", now)
            actions += GuardAction.SyncOverlay("dm_scroll_while_paused")
            return
        }

        // Returning to the full-screen Reels viewer resumes exact remaining time (never grants a fresh session).
        val deviceActive = obs.isScreenInteractive && !obs.isDeviceLocked && obs.isInstagramInForeground
        if (deviceActive && resolved == InstagramScreenContext.NON_DM_REEL) {
            viewerMissingSinceMs = -1L
            lastRunningTickAtMs = now
            exitUsedReelsTab = obs.isReelsTabSelected
            transitionTo(
                GuardState.TIMER_RUNNING,
                now,
                reason = "resumed_remaining_${(remainingMs + 999L) / 1_000L}s",
            )
            actions += GuardAction.SyncOverlay("timer_resumed")
        }
    }

    private fun handleExiting(
        obs: GuardObservation,
        resolved: InstagramScreenContext,
        now: Long,
        actions: MutableList<GuardAction>,
    ) {
        val elapsed = now - stateEnteredAtMs
        val currentReason = exitReason ?: ExitReason.USER_DECLINED

        val closed = when (currentReason) {
            ExitReason.DM_SCROLL_BLOCKED ->
                !obs.isInstagramInForeground || resolved != InstagramScreenContext.DM_REEL
            ExitReason.USER_DECLINED,
            ExitReason.TIMER_EXPIRED ->
                when (exitTarget) {
                    ExitTarget.PHONE_HOME -> !obs.isInstagramInForeground
                    ExitTarget.INSTAGRAM_MAIN_PAGE ->
                        !obs.isInstagramInForeground || resolved != InstagramScreenContext.NON_DM_REEL
                }
        }

        if (closed && elapsed >= EXIT_MIN_SETTLE_MS) {
            finishExitToIdle(now, reason = "exit_verified_closed_$currentReason", actions = actions)
            return
        }

        // At most ONE fallback if the initial exit action did not close the viewer after 1,000 ms.
        if (elapsed >= EXIT_FALLBACK_AFTER_MS && !exitFallbackUsed && currentReason != ExitReason.DM_SCROLL_BLOCKED) {
            exitFallbackUsed = true
            if (exitTarget == ExitTarget.INSTAGRAM_MAIN_PAGE) {
                // NEVER call GLOBAL_ACTION_HOME in "Instagram main page" mode!
                if (!obs.isFeedTabSelected) {
                    logger("exit=FALLBACK_CLICK_HOME_TAB_ONCE reason=$currentReason elapsed=${elapsed}ms")
                    actions += GuardAction.ClickHomeTab(reason = "fallback_$currentReason")
                } else {
                    logger("exit=FALLBACK_SKIPPED reason=feed_already_selected")
                }
            } else {
                logger("exit=FALLBACK_PHONE_HOME_ONCE reason=$currentReason elapsed=${elapsed}ms")
                actions += GuardAction.PressPhoneHome(reason = "fallback_$currentReason")
            }
            return
        }

        // Hard timeout guarantee: EXITING can NEVER get stuck.
        if (elapsed >= EXIT_MAX_WAIT_MS) {
            finishExitToIdle(now, reason = "exit_timeout_reset_$currentReason", actions = actions)
        }
    }

    private fun beginExit(
        reason: ExitReason,
        keepPromptCovered: Boolean,
        isReelsTabSelected: Boolean,
        isFeedTabSelected: Boolean,
        alreadyClosed: Boolean,
        now: Long,
        logReason: String,
        intervention: InterventionType,
    ): List<GuardAction> {
        val actions = mutableListOf<GuardAction>()
        actions += GuardAction.RecordIntervention(intervention)

        exitReason = reason
        exitTarget = if (settings.exitToHomeScreen && reason != ExitReason.DM_SCROLL_BLOCKED) {
            ExitTarget.PHONE_HOME
        } else {
            ExitTarget.INSTAGRAM_MAIN_PAGE
        }
        exitUsedReelsTab = isReelsTabSelected
        exitFallbackUsed = false
        exitKeepPromptCovered = keepPromptCovered

        // Never press Back or Home when already on the main page or outside the viewer.
        if (reason != ExitReason.DM_SCROLL_BLOCKED &&
            exitTarget == ExitTarget.INSTAGRAM_MAIN_PAGE &&
            (alreadyClosed || isFeedTabSelected)
        ) {
            logger("exit=SKIP reason=already_on_main_page(closed=$alreadyClosed, feedTab=$isFeedTabSelected)")
            showToast(toastForReason(reason), now)
            resetToIdle(now, reason = "exit_skipped_already_main_page")
            actions += GuardAction.AbandonAudioFocus
            actions += GuardAction.SyncOverlay("exit_skipped")
            return actions
        }

        transitionTo(GuardState.EXITING, now, reason = logReason)

        when (reason) {
            ExitReason.DM_SCROLL_BLOCKED -> {
                logger("exit=ACTION PressBack reason=dm_scroll_blocked")
                actions += GuardAction.PressBack(reason = "dm_scroll_blocked")
            }

            ExitReason.USER_DECLINED,
            ExitReason.TIMER_EXPIRED -> {
                if (exitTarget == ExitTarget.PHONE_HOME) {
                    logger("exit=ACTION PressPhoneHome reason=$logReason target=PHONE_HOME")
                    actions += GuardAction.PressPhoneHome(reason = logReason)
                } else if (isReelsTabSelected) {
                    // On the Reels tab, switch to the unselected Home tab first so Instagram
                    // never closes and feed position is preserved.
                    logger("exit=ACTION ClickHomeTab reason=$logReason target=INSTAGRAM_MAIN_PAGE(reels_tab)")
                    actions += GuardAction.ClickHomeTab(reason = logReason)
                } else {
                    // Opened on top of Explore/Profile/Feed stack: press Back once to return without refresh.
                    logger("exit=ACTION PressBack reason=$logReason target=INSTAGRAM_MAIN_PAGE(viewer_stack)")
                    actions += GuardAction.PressBack(reason = logReason)
                }
            }
        }

        actions += GuardAction.SyncOverlay("exit_started_$logReason")
        return actions
    }

    private fun finishExitToIdle(
        now: Long,
        reason: String,
        actions: MutableList<GuardAction>,
    ) {
        val completedReason = exitReason
        if (completedReason != null) {
            showToast(toastForReason(completedReason), now)
        }
        resetToIdle(now, reason = reason)
        actions += GuardAction.AbandonAudioFocus
        actions += GuardAction.SyncOverlay(reason)
    }

    private fun pauseTimer(
        now: Long,
        reason: String,
        actions: MutableList<GuardAction>,
    ) {
        lastRunningTickAtMs = -1L
        viewerMissingSinceMs = -1L
        transitionTo(
            GuardState.TIMER_PAUSED,
            now,
            reason = "pause_$reason(remaining=${(remainingMs + 999L) / 1_000L}s)",
        )
        actions += GuardAction.SyncOverlay("timer_paused_$reason")
    }

    private fun resetToIdle(now: Long = clock(), reason: String) {
        clearTimerState()
        promptAbsentSinceMs = -1L
        dmReelSignature = null
        exitReason = null
        exitUsedReelsTab = false
        exitFallbackUsed = false
        exitKeepPromptCovered = false
        if (state != GuardState.IDLE) {
            transitionTo(GuardState.IDLE, now, reason = reason)
        }
    }

    private fun clearTimerState() {
        remainingMs = 0L
        lastRunningTickAtMs = -1L
        viewerMissingSinceMs = -1L
    }

    private fun showToast(message: String, now: Long) {
        toastMessage = message
        toastExpiresAtMs = now + TOAST_DURATION_MS
    }

    private fun clearToast() {
        toastMessage = null
        toastExpiresAtMs = -1L
    }

    private fun expireToastIfDue(now: Long, actions: MutableList<GuardAction>) {
        if (toastMessage != null && now >= toastExpiresAtMs) {
            clearToast()
            actions += GuardAction.SyncOverlay("toast_expired")
        }
    }

    private fun toastForReason(reason: ExitReason): String = when (reason) {
        ExitReason.DM_SCROLL_BLOCKED -> "DM scroll blocked • Returned to chat"
        ExitReason.USER_DECLINED -> "Left Reels • Stayed focused"
        ExitReason.TIMER_EXPIRED -> "Time's up • Returned to main page"
    }

    private fun computeOverlayState(now: Long): GuardOverlayState = when {
        state == GuardState.PROMPTING -> GuardOverlayState.CONFIRMATION_PROMPT
        state == GuardState.EXITING && exitKeepPromptCovered -> GuardOverlayState.CONFIRMATION_PROMPT
        toastMessage != null && now < toastExpiresAtMs -> GuardOverlayState.STATUS_TOAST
        state == GuardState.TIMER_RUNNING && remainingMs > 0L && settings.showFloatingTimerPill ->
            GuardOverlayState.ACTIVE_TIMER_PILL
        else -> GuardOverlayState.NONE
    }

    private fun transitionTo(newState: GuardState, now: Long, reason: String) {
        val prev = state
        state = newState
        stateEnteredAtMs = now
        logger("state $prev -> $newState reason=$reason")
    }

    companion object {
        const val REEL_DEBOUNCE_MS = 250L
        const val DM_OPEN_SETTLE_MS = 700L
        const val PROMPT_EXIT_CONFIRM_MS = 800L
        const val PAUSE_GRACE_MS = 1_200L
        const val EXIT_MIN_SETTLE_MS = 250L
        const val EXIT_FALLBACK_AFTER_MS = 1_000L
        const val EXIT_MAX_WAIT_MS = 1_600L
        const val TOAST_DURATION_MS = 1_600L
        const val LOOP_TICK_MS = 250L
    }
}
