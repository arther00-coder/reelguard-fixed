package com.example.engine

enum class InstagramScreenContext {
    OUTSIDE_INSTAGRAM,
    INSTAGRAM_FEED_OR_OTHER,
    DIRECT_CHAT,
    DM_REEL,
    NON_DM_REEL,
}

enum class GuardState {
    IDLE,
    DM_REEL_OPEN,
    REEL_DETECTED,
    PROMPTING,
    TIMER_RUNNING,
    TIMER_PAUSED,
    EXITING,
}

enum class GuardOverlayState {
    NONE,
    CONFIRMATION_PROMPT,
    ACTIVE_TIMER_PILL,
    STATUS_TOAST,
}

enum class ExitReason {
    DM_SCROLL_BLOCKED,
    USER_DECLINED,
    TIMER_EXPIRED,
}

enum class ExitTarget {
    INSTAGRAM_MAIN_PAGE,
    PHONE_HOME,
}

enum class InterventionType {
    DM_SCROLL_BLOCKED,
    REELS_DECLINED,
    TIMER_EXPIRED,
}

/**
 * Single immutable snapshot of live on-device observations passed into [ReelGuardController].
 * Contains no message text, usernames, or content from any app.
 */
data class GuardObservation(
    val context: InstagramScreenContext,
    val isInstagramInForeground: Boolean = context != InstagramScreenContext.OUTSIDE_INSTAGRAM,
    val isScreenInteractive: Boolean = true,
    val isDeviceLocked: Boolean = false,
    val isReelsTabSelected: Boolean = false,
    val isFeedTabSelected: Boolean = false,
    val isUserScrollEvent: Boolean = false,
    val reelSignature: String? = null,
)

/**
 * Side-effect actions emitted by [ReelGuardController] for the AccessibilityService to execute.
 */
sealed interface GuardAction {
    data class PressBack(val reason: String) : GuardAction
    data class ClickHomeTab(val reason: String) : GuardAction
    data class PressPhoneHome(val reason: String) : GuardAction
    data class RecordIntervention(val intervention: InterventionType) : GuardAction
    data object RequestAudioFocus : GuardAction
    data object AbandonAudioFocus : GuardAction
    data class SyncOverlay(val reason: String) : GuardAction
}

/**
 * Read-only projection of [ReelGuardController] for overlay rendering and dashboard status.
 */
data class ControllerSnapshot(
    val guardState: GuardState = GuardState.IDLE,
    val currentContext: InstagramScreenContext = InstagramScreenContext.OUTSIDE_INSTAGRAM,
    val overlayState: GuardOverlayState = GuardOverlayState.NONE,
    val selectedMinutes: Int = 3,
    val remainingSeconds: Int = 0,
    val toastMessage: String? = null,
    val exitReason: ExitReason? = null,
)
