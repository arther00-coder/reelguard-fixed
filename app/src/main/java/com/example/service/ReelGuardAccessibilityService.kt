package com.example.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.data.GuardPreferencesRepository
import com.example.data.GuardSettings
import com.example.engine.GuardAction
import com.example.engine.GuardOverlayState
import com.example.engine.GuardObservation
import com.example.engine.GuardState
import com.example.engine.InstagramScreenContext
import com.example.engine.InterventionType
import com.example.engine.ReelGuardController
import com.example.ui.components.FloatingGuardPill
import com.example.ui.components.ReelsConfirmationOverlay
import com.example.ui.theme.ReelGuardTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Thin Android AccessibilityService adapter around [ReelGuardController].
 *
 * Uses ONE state machine controller, ONE 250 ms polling loop (no competing jobs, timers, or
 * delayed callbacks), and ONE reused TYPE_ACCESSIBILITY_OVERLAY window instance.
 *
 * Privacy-first:
 * - Zero INTERNET permission in AndroidManifest.xml.
 * - Scoped strictly to com.instagram.android via accessibility config XML.
 * - Never stores or transmits message text, usernames, or content from any app.
 */
class ReelGuardAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: GuardPreferencesRepository

    private val controller = ReelGuardController(
        clock = { SystemClock.elapsedRealtime() },
        logger = { message -> Log.d(TAG, message) },
    )

    private var currentSettings = GuardSettings()
    private var loopJob: Job? = null

    private var windowManager: WindowManager? = null
    private var audioManager: AudioManager? = null
    private var powerManager: PowerManager? = null
    private var keyguardManager: KeyguardManager? = null

    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { }

    private var screenStateReceiverRegistered = false
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    Log.d(TAG, "systemEvent=ACTION_SCREEN_OFF")
                    feedObservation(buildObservation(isUserScroll = false, forceScreenOff = true))
                }
                Intent.ACTION_USER_PRESENT -> {
                    Log.d(TAG, "systemEvent=ACTION_USER_PRESENT")
                    feedObservation(buildObservation(isUserScroll = false))
                }
            }
        }
    }

    // Single overlay instance reused across modes via updateViewLayout.
    private var overlayView: ComposeView? = null
    private var overlayLifecycleOwner: OverlayLifecycleOwner? = null
    private var currentOverlayMode: GuardOverlayState = GuardOverlayState.NONE
    private var isOverlayAttached = false
    private val overlayUiState = MutableStateFlow(OverlayUiModel())

    private data class OverlayUiModel(
        val mode: GuardOverlayState = GuardOverlayState.NONE,
        val defaultMinutes: Int = 3,
        val remainingSeconds: Int = 0,
        val statusMessage: String? = null,
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        repository = GuardPreferencesRepository(applicationContext)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        powerManager = getSystemService(POWER_SERVICE) as PowerManager
        keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager

        registerScreenStateReceiver()
        Log.d(TAG, "service CONNECTED ownPkg=$packageName")

        serviceScope.launch {
            repository.settingsFlow.collect { settings ->
                currentSettings = settings
                controller.updateSettings(settings)
                Log.d(
                    TAG,
                    "settings updated enabled=${settings.isGuardEnabled} dm=${settings.dmReelGuardEnabled} nonDm=${settings.nonDmReelTimerEnabled} defaultMin=${settings.defaultTimerMinutes} exitHome=${settings.exitToHomeScreen}",
                )
                syncOverlayAndSnapshot(reason = "settings_updated")
                ensureLoopIfNeeded()
            }
        }

        GuardRuntimeCoordinator.refreshSystemStatus(applicationContext)
        syncOverlayAndSnapshot(reason = "service_connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!currentSettings.isGuardEnabled) return

        val eventPkg = event.packageName?.toString()
        val windowId = event.windowId
        val windowsSnapshot = safeWindows()

        // Never react to events produced by ReelGuard's own overlay or package.
        if (eventPkg == packageName ||
            InstagramNodeAnalyzer.isOwnOverlayWindow(windowId, windowsSnapshot, packageName)
        ) {
            return
        }

        // While PROMPTING, keep the modal locked against event churn; the single loop handles
        // confirmed app-exit dismissal (800 ms) cleanly.
        if (controller.currentState == GuardState.PROMPTING) {
            return
        }

        val isScroll = event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED &&
            InstagramNodeAnalyzer.isSignificantScrollEvent(event)

        val observation = buildObservation(
            isUserScroll = isScroll,
            preloadedWindows = windowsSnapshot,
            fallbackPkg = eventPkg,
        )
        feedObservation(observation)
    }

    override fun onInterrupt() {
        Log.d(TAG, "service INTERRUPT -> stopping loop & releasing overlay")
        loopJob?.cancel()
        loopJob = null
        abandonAudioFocus("on_interrupt")
        removeOverlayWindow(reason = "on_interrupt")
    }

    override fun onDestroy() {
        Log.d(TAG, "service DESTROY -> cleaning up")
        unregisterScreenStateReceiver()
        loopJob?.cancel()
        loopJob = null
        abandonAudioFocus("on_destroy")
        removeOverlayWindow(reason = "on_destroy")
        GuardRuntimeCoordinator.updateFromService(
            connected = false,
            context = controller.snapshot().currentContext,
            overlayState = GuardOverlayState.NONE,
            remainingSec = 0,
            selectedMinutes = currentSettings.defaultTimerMinutes,
            banner = null,
        )
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildObservation(
        isUserScroll: Boolean,
        forceScreenOff: Boolean = false,
        preloadedWindows: List<android.view.accessibility.AccessibilityWindowInfo>? = null,
        fallbackPkg: String? = null,
    ): GuardObservation {
        val screenInteractive = if (forceScreenOff) false else (powerManager?.isInteractive ?: true)
        val deviceLocked = keyguardManager?.isKeyguardLocked ?: false

        if (!screenInteractive || deviceLocked) {
            return GuardObservation(
                context = InstagramScreenContext.OUTSIDE_INSTAGRAM,
                isInstagramInForeground = false,
                isScreenInteractive = screenInteractive,
                isDeviceLocked = deviceLocked,
                isUserScrollEvent = false,
            )
        }

        val windowsSnapshot = preloadedWindows ?: safeWindows()
        val activeRoot = safeActiveRoot()
        val igInFg = InstagramNodeAnalyzer.isInstagramInForeground(windowsSnapshot, activeRoot)
        if (!igInFg) {
            return GuardObservation(
                context = InstagramScreenContext.OUTSIDE_INSTAGRAM,
                isInstagramInForeground = false,
                isScreenInteractive = true,
                isDeviceLocked = false,
                isUserScrollEvent = false,
            )
        }

        val igRoot = InstagramNodeAnalyzer.findInstagramRootNode(windowsSnapshot, activeRoot)
        val analysis = InstagramNodeAnalyzer.analyze(
            rootNode = igRoot,
            packageName = if (igRoot != null) InstagramNodeAnalyzer.INSTAGRAM_PACKAGE else fallbackPkg,
            wasRecentlyInDmChat = controller.currentState == GuardState.DM_REEL_OPEN,
        )

        return GuardObservation(
            context = analysis.context,
            isInstagramInForeground = true,
            isScreenInteractive = true,
            isDeviceLocked = false,
            isReelsTabSelected = analysis.isReelsTabSelected,
            isFeedTabSelected = analysis.isFeedTabSelected,
            isUserScrollEvent = isUserScroll,
            reelSignature = analysis.reelSignature,
        )
    }

    private fun feedObservation(observation: GuardObservation) {
        val actions = controller.onObservation(observation)
        executeActions(actions)
        ensureLoopIfNeeded()
    }

    /**
     * Single serialized loop driving debounce, prompt foreground confirmation, active timer
     * countdown, pause grace, exit verification, and toast expiry. Stops automatically when IDLE.
     */
    private fun ensureLoopIfNeeded() {
        if (!controller.needsActiveLoop()) {
            loopJob?.cancel()
            loopJob = null
            return
        }
        if (loopJob?.isActive == true) return

        loopJob = serviceScope.launch {
            while (isActive && controller.needsActiveLoop()) {
                delay(ReelGuardController.LOOP_TICK_MS)
                val obs = buildObservation(isUserScroll = false)
                val actions = controller.onTick(obs)
                executeActions(actions)
            }
            loopJob = null
        }
    }

    private fun executeActions(actions: List<GuardAction>) {
        if (actions.isEmpty()) return
        for (action in actions) {
            when (action) {
                is GuardAction.PressBack -> {
                    makeOverlayPassBackKey()
                    val ok = performGlobalAction(GLOBAL_ACTION_BACK)
                    Log.d(TAG, "action=GLOBAL_ACTION_BACK ok=$ok reason=${action.reason}")
                }

                is GuardAction.ClickHomeTab -> {
                    val clicked = clickUnselectedHomeTab(action.reason)
                    val followUp = controller.onHomeTabClickResult(clicked)
                    if (followUp.isNotEmpty()) {
                        executeActions(followUp)
                    }
                }

                is GuardAction.PressPhoneHome -> {
                    val ok = performGlobalAction(GLOBAL_ACTION_HOME)
                    Log.d(TAG, "action=GLOBAL_ACTION_HOME ok=$ok reason=${action.reason}")
                }

                is GuardAction.RecordIntervention -> {
                    recordIntervention(action.intervention)
                }

                GuardAction.RequestAudioFocus -> {
                    requestAudioFocus("prompt_shown")
                }

                GuardAction.AbandonAudioFocus -> {
                    abandonAudioFocus("controller_release")
                }

                is GuardAction.SyncOverlay -> {
                    syncOverlayAndSnapshot(reason = action.reason)
                }
            }
        }
    }

    private fun clickUnselectedHomeTab(reason: String): Boolean {
        val igRoot = InstagramNodeAnalyzer.findInstagramRootNode(safeWindows(), safeActiveRoot())
        val homeTab = InstagramNodeAnalyzer.findInstagramHomeFeedTab(igRoot)
        if (homeTab == null) {
            Log.d(TAG, "action=CLICK_HOME_TAB skipped=not_found reason=$reason")
            return false
        }
        if (InstagramNodeAnalyzer.isNodeOrDescendantSelected(homeTab)) {
            Log.d(TAG, "action=CLICK_HOME_TAB skipped=already_selected reason=$reason")
            // Already on the main feed — treat as succeeded so we never press Back or refresh.
            return true
        }
        val clicked = homeTab.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        Log.d(TAG, "action=CLICK_HOME_TAB ok=$clicked reason=$reason")
        return clicked
    }

    private fun makeOverlayPassBackKey() {
        val view = overlayView ?: return
        if (!isOverlayAttached || currentOverlayMode != GuardOverlayState.CONFIRMATION_PROMPT) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.72f
        }
        view.clearFocus()
        view.isFocusable = false
        view.isFocusableInTouchMode = false
        try {
            windowManager?.updateViewLayout(view, params)
            Log.d(TAG, "overlay=UPDATE_PASS_BACK reason=leaving_back_action")
        } catch (e: Exception) {
            Log.e(TAG, "overlay=UPDATE_PASS_BACK_FAILED err=${e.message}")
        }
    }

    private fun recordIntervention(intervention: InterventionType) {
        serviceScope.launch {
            when (intervention) {
                InterventionType.DM_SCROLL_BLOCKED -> repository.recordDmScrollBlocked()
                InterventionType.REELS_DECLINED -> repository.recordReelsDeclined()
                InterventionType.TIMER_EXPIRED -> repository.recordTimerExit()
            }
        }
    }

    private fun requestAudioFocus(reason: String) {
        val am = audioManager ?: return
        if (hasAudioFocus) return
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                .setOnAudioFocusChangeListener(audioFocusChangeListener)
                .build()
            audioFocusRequest = request
            am.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
            )
        }
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        Log.d(TAG, "audioFocus=REQUEST granted=$hasAudioFocus reason=$reason")
    }

    private fun abandonAudioFocus(reason: String) {
        val am = audioManager ?: return
        if (!hasAudioFocus && audioFocusRequest == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest
            audioFocusRequest = null
            if (req != null) am.abandonAudioFocusRequest(req)
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(audioFocusChangeListener)
        }
        hasAudioFocus = false
        Log.d(TAG, "audioFocus=ABANDON reason=$reason")
    }

    private fun syncOverlayAndSnapshot(reason: String) {
        val snap = controller.snapshot()
        overlayUiState.value = OverlayUiModel(
            mode = snap.overlayState,
            defaultMinutes = snap.selectedMinutes,
            remainingSeconds = snap.remainingSeconds,
            statusMessage = snap.toastMessage,
        )
        GuardRuntimeCoordinator.updateFromService(
            connected = true,
            context = snap.currentContext,
            overlayState = snap.overlayState,
            remainingSec = snap.remainingSeconds,
            selectedMinutes = snap.selectedMinutes,
            banner = snap.toastMessage,
        )
        updateOverlayWindow(snap.overlayState, reason)
    }

    private fun buildLayoutParams(mode: GuardOverlayState): WindowManager.LayoutParams {
        val isFullModal = mode == GuardOverlayState.CONFIRMATION_PROMPT
        val flags = if (isFullModal) {
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }

        return WindowManager.LayoutParams(
            if (isFullModal) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
            if (isFullModal) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = if (isFullModal) Gravity.CENTER else Gravity.TOP or Gravity.CENTER_HORIZONTAL
            dimAmount = if (isFullModal) 0.72f else 0f
        }
    }

    private fun updateOverlayWindow(desiredMode: GuardOverlayState, reason: String) {
        if (desiredMode == GuardOverlayState.NONE) {
            removeOverlayWindow(reason)
            return
        }

        val existingView = overlayView
        if (isOverlayAttached && existingView != null) {
            if (currentOverlayMode == desiredMode) return
            val prevMode = currentOverlayMode
            val newParams = buildLayoutParams(desiredMode)
            val isFullModal = desiredMode == GuardOverlayState.CONFIRMATION_PROMPT
            if (!isFullModal) existingView.clearFocus()
            existingView.isFocusable = isFullModal
            existingView.isFocusableInTouchMode = isFullModal
            existingView.isClickable = isFullModal
            try {
                windowManager?.updateViewLayout(existingView, newParams)
                currentOverlayMode = desiredMode
                if (isFullModal) existingView.requestFocus()
                Log.d(TAG, "overlay=UPDATE $prevMode -> $desiredMode reason=$reason")
            } catch (e: Exception) {
                Log.e(TAG, "overlay=UPDATE_FAILED err=${e.message}")
                removeOverlayWindow("update_failed")
                addSingleOverlay(desiredMode, reason)
            }
            return
        }

        addSingleOverlay(desiredMode, reason)
    }

    private fun addSingleOverlay(mode: GuardOverlayState, reason: String) {
        if (isOverlayAttached || overlayView != null) return

        val isFullModal = mode == GuardOverlayState.CONFIRMATION_PROMPT
        val params = buildLayoutParams(mode)
        val lifecycleOwner = OverlayLifecycleOwner().apply { onAttach() }

        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            isFocusable = isFullModal
            isFocusableInTouchMode = isFullModal
            isClickable = isFullModal
            setOnKeyListener { _, keyCode, keyEvent ->
                if (keyCode == KeyEvent.KEYCODE_BACK &&
                    keyEvent.action == KeyEvent.ACTION_UP &&
                    controller.currentState == GuardState.PROMPTING
                ) {
                    Log.d(TAG, "overlay=BACK_KEY -> Leave Reels")
                    executeActions(controller.onUserDeclinedReels("back_key"))
                    ensureLoopIfNeeded()
                    true
                } else {
                    false
                }
            }
            setContent {
                val model by overlayUiState.collectAsState()
                ReelGuardTheme {
                    when (model.mode) {
                        GuardOverlayState.CONFIRMATION_PROMPT -> {
                            ReelsConfirmationOverlay(
                                initialMinutes = model.defaultMinutes,
                                onLeaveReels = {
                                    Log.d(TAG, "button=LEAVE_REELS tapped")
                                    executeActions(controller.onUserDeclinedReels("user_declined"))
                                    ensureLoopIfNeeded()
                                },
                                onConfirmTimer = { minutes ->
                                    Log.d(TAG, "button=ALLOW_TIMER tapped minutes=$minutes")
                                    executeActions(controller.onUserAllowedTimer(minutes))
                                    ensureLoopIfNeeded()
                                },
                            )
                        }
                        GuardOverlayState.ACTIVE_TIMER_PILL -> {
                            FloatingGuardPill(
                                remainingSeconds = model.remainingSeconds,
                                statusMessage = null,
                            )
                        }
                        GuardOverlayState.STATUS_TOAST -> {
                            FloatingGuardPill(
                                remainingSeconds = null,
                                statusMessage = model.statusMessage,
                            )
                        }
                        GuardOverlayState.NONE -> Unit
                    }
                }
            }
        }

        try {
            windowManager?.addView(composeView, params)
            overlayView = composeView
            overlayLifecycleOwner = lifecycleOwner
            currentOverlayMode = mode
            isOverlayAttached = true
            if (isFullModal) composeView.requestFocus()
            Log.d(TAG, "overlay=ADD mode=$mode reason=$reason")
        } catch (e: Exception) {
            lifecycleOwner.onDetach()
            overlayView = null
            overlayLifecycleOwner = null
            currentOverlayMode = GuardOverlayState.NONE
            isOverlayAttached = false
            Log.e(TAG, "overlay=ADD_FAILED mode=$mode reason=$reason err=${e.message}")
        }
    }

    private fun removeOverlayWindow(reason: String) {
        val view = overlayView ?: return
        val prevMode = currentOverlayMode
        try {
            windowManager?.removeViewImmediate(view)
        } catch (_: Exception) {
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        overlayLifecycleOwner?.onDetach()
        overlayView = null
        overlayLifecycleOwner = null
        currentOverlayMode = GuardOverlayState.NONE
        isOverlayAttached = false
        Log.d(TAG, "overlay=REMOVE prevMode=$prevMode reason=$reason")
    }

    private fun registerScreenStateReceiver() {
        if (screenStateReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenStateReceiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenStateReceiver, filter)
            }
            screenStateReceiverRegistered = true
        } catch (e: Exception) {
            Log.e(TAG, "screenStateReceiver register failed err=${e.message}")
        }
    }

    private fun unregisterScreenStateReceiver() {
        if (!screenStateReceiverRegistered) return
        try {
            unregisterReceiver(screenStateReceiver)
        } catch (_: Exception) {
        }
        screenStateReceiverRegistered = false
    }

    private fun safeWindows() = try {
        windows
    } catch (_: Exception) {
        null
    }

    private fun safeActiveRoot() = try {
        rootInActiveWindow
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val TAG = "ReelGuard"
    }
}
