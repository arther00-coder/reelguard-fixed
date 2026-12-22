package com.example.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import com.example.engine.GuardOverlayState
import com.example.engine.InstagramScreenContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class GuardRuntimeSnapshot(
    val isServiceConnected: Boolean = false,
    val isServiceEnabledInSystem: Boolean = false,
    val isInstagramInstalled: Boolean = false,
    val currentContext: InstagramScreenContext = InstagramScreenContext.OUTSIDE_INSTAGRAM,
    val overlayState: GuardOverlayState = GuardOverlayState.NONE,
    val activeTimerRemainingSec: Int = 0,
    val selectedTimerMinutes: Int = 3,
    val lastStatusBanner: String? = null,
)

object GuardRuntimeCoordinator {
    private val _state = MutableStateFlow(GuardRuntimeSnapshot())
    val state: StateFlow<GuardRuntimeSnapshot> = _state.asStateFlow()

    fun updateFromService(
        connected: Boolean,
        context: InstagramScreenContext,
        overlayState: GuardOverlayState,
        remainingSec: Int,
        selectedMinutes: Int,
        banner: String?,
    ) {
        _state.update {
            it.copy(
                isServiceConnected = connected,
                isServiceEnabledInSystem = if (connected) true else it.isServiceEnabledInSystem,
                currentContext = context,
                overlayState = overlayState,
                activeTimerRemainingSec = remainingSec,
                selectedTimerMinutes = selectedMinutes,
                lastStatusBanner = banner ?: it.lastStatusBanner,
            )
        }
    }

    fun refreshSystemStatus(context: Context) {
        val enabled = isAccessibilityServiceEnabled(context)
        val instaInstalled = isPackageInstalled(context, "com.instagram.android")
        _state.update {
            it.copy(
                isServiceEnabledInSystem = enabled,
                isInstagramInstalled = instaInstalled,
            )
        }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expectedComponent = "${context.packageName}/${ReelGuardAccessibilityService::class.java.name}"
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val service = splitter.next()
            if (service.equals(expectedComponent, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openInstagram(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage("com.instagram.android")
        return if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            true
        } else {
            false
        }
    }
}
