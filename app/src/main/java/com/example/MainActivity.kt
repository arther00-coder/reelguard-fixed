package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.service.GuardRuntimeCoordinator
import com.example.ui.ReelGuardUiState
import com.example.ui.ReelGuardViewModel
import com.example.ui.components.GlowingShieldLogo
import com.example.ui.components.ReelsConfirmationOverlay
import com.example.ui.screens.GuardDashboardScreen
import com.example.ui.screens.PrivacyAuditScreen
import com.example.ui.screens.RulesConfigScreen
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ReelGuardTheme
import com.example.ui.theme.ShieldBlue
import com.example.ui.theme.ShieldCyan
import com.example.ui.theme.ShieldTint
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

object ReelGuardRoutes {
    const val GUARD = "guard"
    const val RULES = "rules"
    const val PRIVACY = "privacy"
}

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val navDestinations = listOf(
    NavDestinationItem(
        route = ReelGuardRoutes.GUARD,
        label = "Guard",
        selectedIcon = Icons.Rounded.Shield,
        unselectedIcon = Icons.Outlined.Shield,
        testTag = "nav_guard",
    ),
    NavDestinationItem(
        route = ReelGuardRoutes.RULES,
        label = "Rules",
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_rules",
    ),
    NavDestinationItem(
        route = ReelGuardRoutes.PRIVACY,
        label = "Privacy",
        selectedIcon = Icons.Rounded.Lock,
        unselectedIcon = Icons.Outlined.Lock,
        testTag = "nav_privacy",
    ),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ReelGuardTheme {
                val viewModel: ReelGuardViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current

                // Refresh AccessibilityService state whenever returning from Android Settings
                LaunchedEffect(lifecycleOwner) {
                    viewModel.refreshSystemStatus()
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshSystemStatus()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                }

                ReelGuardAppShell(
                    uiState = uiState,
                    onToggleGuard = viewModel::setGuardEnabled,
                    onToggleDmGuard = viewModel::setDmReelGuardEnabled,
                    onToggleNonDmTimer = viewModel::setNonDmReelTimerEnabled,
                    onSelectDefaultMinutes = viewModel::setDefaultTimerMinutes,
                    onSetExitToHomeScreen = viewModel::setExitToHomeScreen,
                    onToggleFloatingPill = viewModel::setShowFloatingTimerPill,
                    onOpenAccessibilitySettings = {
                        GuardRuntimeCoordinator.openAccessibilitySettings(context)
                    },
                    onOpenInstagram = {
                        GuardRuntimeCoordinator.openInstagram(context)
                    },
                    onOpenPreviewPrompt = viewModel::openPromptPreview,
                    onClosePreviewLeave = viewModel::closePromptPreviewWithLeave,
                    onClosePreviewConfirm = viewModel::closePromptPreviewWithTimer,
                    onResetStats = viewModel::resetLocalStats,
                    onDismissFeedback = viewModel::dismissFeedbackBanner,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelGuardAppShell(
    uiState: ReelGuardUiState,
    onToggleGuard: (Boolean) -> Unit,
    onToggleDmGuard: (Boolean) -> Unit,
    onToggleNonDmTimer: (Boolean) -> Unit,
    onSelectDefaultMinutes: (Int) -> Unit,
    onSetExitToHomeScreen: (Boolean) -> Unit,
    onToggleFloatingPill: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenInstagram: () -> Unit,
    onOpenPreviewPrompt: () -> Unit,
    onClosePreviewLeave: () -> Unit,
    onClosePreviewConfirm: (Int) -> Unit,
    onResetStats: () -> Unit,
    onDismissFeedback: () -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ReelGuardRoutes.GUARD
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.feedbackBanner) {
        val message = uiState.feedbackBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        onDismissFeedback()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = ObsidianVoid,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.navigationBarsPadding(),
                    ) { data ->
                        Snackbar(
                            containerColor = MidnightSurface,
                            contentColor = TextPrimary,
                            actionColor = ShieldCyan,
                            snackbarData = data,
                        )
                    }
                },
                topBar = {
                    CenterAlignedTopAppBar(
                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = ObsidianVoid,
                            titleContentColor = TextPrimary,
                        ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GlowingShieldLogo(
                                    isActive = uiState.isFullyArmed,
                                    size = 28.dp,
                                    contentDescriptionText = "ReelGuard logo",
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "ReelGuard",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary,
                                )
                            }
                        },
                    )
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        Surface(
                            color = MidnightSurface,
                            border = BorderStroke(1.dp, MidnightBorder),
                        ) {
                            NavigationBar(
                                containerColor = Color.Transparent,
                                tonalElevation = 0.dp,
                            ) {
                                navDestinations.forEach { item ->
                                    val selected = currentRoute == item.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            navController.navigate(item.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        modifier = Modifier.testTag(item.testTag),
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = item.label,
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = ShieldCyan,
                                            selectedTextColor = ShieldCyan,
                                            indicatorColor = ShieldTint,
                                            unselectedIconColor = TextMuted,
                                            unselectedTextColor = TextSecondary,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useNavigationRail) {
                        NavigationRail(
                            containerColor = MidnightSurface,
                        ) {
                            navDestinations.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(item.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    modifier = Modifier.testTag(item.testTag),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label,
                                        )
                                    },
                                    label = { Text(item.label) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = ShieldCyan,
                                        selectedTextColor = ShieldCyan,
                                        indicatorColor = ShieldTint,
                                        unselectedIconColor = TextMuted,
                                        unselectedTextColor = TextSecondary,
                                    ),
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = ReelGuardRoutes.GUARD,
                        modifier = Modifier.weight(1f),
                    ) {
                        composable(ReelGuardRoutes.GUARD) {
                            GuardDashboardScreen(
                                uiState = uiState,
                                onToggleGuard = onToggleGuard,
                                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                                onOpenInstagram = onOpenInstagram,
                                onOpenPreviewPrompt = onOpenPreviewPrompt,
                                onNavigateToRules = {
                                    navController.navigate(ReelGuardRoutes.RULES) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                            )
                        }
                        composable(ReelGuardRoutes.RULES) {
                            RulesConfigScreen(
                                uiState = uiState,
                                onToggleDmGuard = onToggleDmGuard,
                                onToggleNonDmTimer = onToggleNonDmTimer,
                                onSelectDefaultMinutes = onSelectDefaultMinutes,
                                onSetExitToHomeScreen = onSetExitToHomeScreen,
                                onToggleFloatingPill = onToggleFloatingPill,
                            )
                        }
                        composable(ReelGuardRoutes.PRIVACY) {
                            PrivacyAuditScreen(
                                uiState = uiState,
                                onResetStats = onResetStats,
                            )
                        }
                    }
                }
            }

            // Interactive in-app preview of the exact "Are you sure?" + 1–10 min overlay
            AnimatedVisibility(
                visible = uiState.showPreviewPrompt,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                ReelsConfirmationOverlay(
                    initialMinutes = uiState.settings.defaultTimerMinutes,
                    onLeaveReels = onClosePreviewLeave,
                    onConfirmTimer = onClosePreviewConfirm,
                )
            }
        }
    }
}
