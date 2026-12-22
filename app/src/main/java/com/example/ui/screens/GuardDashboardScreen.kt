package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SettingsAccessibility
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.ReelGuardUiState
import com.example.ui.components.GlowingShieldLogo
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ShieldBlue
import com.example.ui.theme.ShieldCyan
import com.example.ui.theme.ShieldTint
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber

@Composable
fun GuardDashboardScreen(
    uiState: ReelGuardUiState,
    onToggleGuard: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenInstagram: () -> Unit,
    onOpenPreviewPrompt: () -> Unit,
    onNavigateToRules: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val serviceActive = uiState.runtime.isServiceConnected || uiState.runtime.isServiceEnabledInSystem
    val armed = uiState.isFullyArmed

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Hero Shield Status Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = MidnightSurface,
                    border = BorderStroke(
                        1.dp,
                        if (armed) ShieldBlue.copy(alpha = 0.4f) else MidnightBorder,
                    ),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        if (armed) ShieldBlue.copy(alpha = 0.14f) else Color.Transparent,
                                        Color.Transparent,
                                    ),
                                ),
                            )
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            // Top privacy pill
                            Surface(
                                shape = CircleShape,
                                color = MidnightElevated,
                                border = BorderStroke(1.dp, MidnightBorder),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = ShieldCyan,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = "ON-DEVICE PRIVACY GUARD",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                        letterSpacing = 1.sp,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            GlowingShieldLogo(
                                isActive = armed,
                                size = 124.dp,
                                modifier = Modifier.testTag("hero_shield_logo"),
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Text(
                                text = when {
                                    !serviceActive -> "Accessibility Setup Needed"
                                    armed -> "ReelGuard Armed"
                                    else -> "Guard Paused"
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("guard_status_title"),
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = when {
                                    !serviceActive ->
                                        "Enable ReelGuard's local Accessibility Shield to intercept Instagram Reels scrolling."
                                    armed ->
                                        "DM Reels stay playable until you scroll. All other Reels require confirmation."
                                    else ->
                                        "Protection is paused. Toggle below to resume Reels interception."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                            )

                            if (uiState.runtime.activeTimerRemainingSec > 0) {
                                Spacer(modifier = Modifier.height(16.dp))
                                val mins = uiState.runtime.activeTimerRemainingSec / 60
                                val secs = uiState.runtime.activeTimerRemainingSec % 60
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ShieldTint,
                                    border = BorderStroke(1.dp, ShieldCyan.copy(alpha = 0.5f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Timer,
                                            contentDescription = null,
                                            tint = ShieldCyan,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = "Active Reels Timer: %02d:%02d".format(mins, secs),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = ShieldCyan,
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            if (!serviceActive) {
                                Button(
                                    onClick = onOpenAccessibilitySettings,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("enable_accessibility_button"),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ShieldBlue,
                                        contentColor = Color.White,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SettingsAccessibility,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Enable Accessibility Shield",
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            } else {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = MidnightElevated,
                                    border = BorderStroke(1.dp, MidnightBorder),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Active Protection",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = TextPrimary,
                                            )
                                            Text(
                                                text = if (uiState.settings.isGuardEnabled) {
                                                    "Monitoring Instagram Reels locally"
                                                } else {
                                                    "Paused by user"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = TextSecondary,
                                            )
                                        }
                                        Switch(
                                            checked = uiState.settings.isGuardEnabled,
                                            onCheckedChange = onToggleGuard,
                                            modifier = Modifier.testTag("master_guard_switch"),
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = ShieldBlue,
                                                uncheckedThumbColor = TextSecondary,
                                                uncheckedTrackColor = ObsidianVoid,
                                                uncheckedBorderColor = MidnightBorder,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Core Rules Summary
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "ACTIVE GUARD RULES",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                RuleSummaryCard(
                    icon = Icons.AutoMirrored.Rounded.Chat,
                    title = "DM Reels • Playable Until Scroll",
                    description = "Watch any Reel sent in chat. Swiping to scroll immediately returns you to the DM thread.",
                    badgeText = if (uiState.settings.dmReelGuardEnabled) "ACTIVE" else "OFF",
                    badgeActive = uiState.settings.dmReelGuardEnabled,
                    onClick = onNavigateToRules,
                    testTag = "dm_rule_card",
                )

                RuleSummaryCard(
                    icon = Icons.Rounded.Timer,
                    title = "All Other Reels • ${uiState.settings.defaultTimerMinutes}m Default Timer",
                    description = "Shows \"Are you sure?\" + 1–10 min picker. Forces return to Home Screen at 00:00.",
                    badgeText = if (uiState.settings.nonDmReelTimerEnabled) "ACTIVE" else "OFF",
                    badgeActive = uiState.settings.nonDmReelTimerEnabled,
                    onClick = onNavigateToRules,
                    testTag = "other_reels_rule_card",
                )
            }
        }

        // Local Interventions Stats
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "LOCAL SESSION IMPACT",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatTile(
                        value = uiState.stats.dmScrollsBlocked.toString(),
                        label = "DM Scrolls\nBlocked",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("stat_dm_blocked"),
                    )
                    StatTile(
                        value = uiState.stats.reelsDeclined.toString(),
                        label = "Reels\nDeclined",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("stat_reels_declined"),
                    )
                    StatTile(
                        value = "${uiState.stats.minutesSavedEstimate}m",
                        label = "Focus\nProtected",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("stat_minutes_saved"),
                    )
                }
            }
        }

        // Quick Actions (Prompt Preview & Instagram Launch / Setup Status)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenPreviewPrompt,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("preview_prompt_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ShieldBlue.copy(alpha = 0.5f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = ShieldCyan,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Test Prompt",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenInstagram,
                        enabled = uiState.runtime.isInstagramInstalled,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("open_instagram_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MidnightBorder),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = if (uiState.runtime.isInstagramInstalled) ShieldCyan else TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (uiState.runtime.isInstagramInstalled) "Instagram" else "Not Installed",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (uiState.runtime.isInstagramInstalled) TextPrimary else TextMuted,
                        )
                    }
                }

                // Subtle environment status row
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MidnightSurface,
                    border = BorderStroke(1.dp, MidnightBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (serviceActive) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (serviceActive) ShieldCyan else WarningAmber,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (serviceActive) {
                                "Accessibility Shield connected • Monitoring com.instagram.android"
                            } else {
                                "Tap 'Enable Accessibility Shield' above and toggle ReelGuard on"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleSummaryCard(
    icon: ImageVector,
    title: String,
    description: String,
    badgeText: String,
    badgeActive: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(20.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, MidnightBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ShieldTint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ShieldCyan,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = if (badgeActive) ShieldTint else MidnightElevated,
                        border = BorderStroke(
                            1.dp,
                            if (badgeActive) ShieldBlue.copy(alpha = 0.5f) else MidnightBorder,
                        ),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (badgeActive) ShieldCyan else TextMuted,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, MidnightBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = ShieldCyan,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}
