package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.GuardPreferencesRepository
import com.example.data.GuardSettings
import com.example.data.GuardStats
import com.example.service.GuardRuntimeCoordinator
import com.example.service.GuardRuntimeSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReelGuardUiState(
    val settings: GuardSettings = GuardSettings(),
    val stats: GuardStats = GuardStats(),
    val runtime: GuardRuntimeSnapshot = GuardRuntimeSnapshot(),
    val showPreviewPrompt: Boolean = false,
    val feedbackBanner: String? = null,
) {
    val isFullyArmed: Boolean
        get() = settings.isGuardEnabled &&
            (runtime.isServiceConnected || runtime.isServiceEnabledInSystem)
}

class ReelGuardViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = GuardPreferencesRepository(application.applicationContext)
    private val previewPromptVisible = MutableStateFlow(false)
    private val feedbackBanner = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ReelGuardUiState> = combine(
        repository.settingsFlow,
        repository.statsFlow,
        GuardRuntimeCoordinator.state,
        previewPromptVisible,
        feedbackBanner,
    ) { settings, stats, runtime, showPreview, banner ->
        ReelGuardUiState(
            settings = settings,
            stats = stats,
            runtime = runtime,
            showPreviewPrompt = showPreview,
            feedbackBanner = banner,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReelGuardUiState(),
    )

    fun refreshSystemStatus() {
        GuardRuntimeCoordinator.refreshSystemStatus(getApplication())
    }

    fun setGuardEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setGuardEnabled(enabled)
        }
    }

    fun setDmReelGuardEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setDmReelGuardEnabled(enabled)
        }
    }

    fun setNonDmReelTimerEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setNonDmReelTimerEnabled(enabled)
        }
    }

    fun setDefaultTimerMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.setDefaultTimerMinutes(minutes)
        }
    }

    fun setExitToHomeScreen(exitHome: Boolean) {
        viewModelScope.launch {
            repository.setExitToHomeScreen(exitHome)
        }
    }

    fun setShowFloatingTimerPill(show: Boolean) {
        viewModelScope.launch {
            repository.setShowFloatingTimerPill(show)
        }
    }

    fun openPromptPreview() {
        previewPromptVisible.value = true
    }

    fun closePromptPreviewWithLeave() {
        previewPromptVisible.value = false
        feedbackBanner.value = "Preview: Left Reels immediately"
    }

    fun closePromptPreviewWithTimer(minutes: Int) {
        previewPromptVisible.value = false
        feedbackBanner.value = "Preview: $minutes min timer would auto-exit to Home at 00:00"
    }

    fun dismissFeedbackBanner() {
        feedbackBanner.value = null
    }

    fun resetLocalStats() {
        viewModelScope.launch {
            repository.resetStats()
            feedbackBanner.value = "Local counters cleared"
        }
    }
}
