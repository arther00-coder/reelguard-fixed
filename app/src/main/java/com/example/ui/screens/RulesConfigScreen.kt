package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.ReelGuardUiState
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

@Composable
fun RulesConfigScreen(
    uiState: ReelGuardUiState,
    onToggleDmGuard: (Boolean) -> Unit,
    onToggleNonDmTimer: (Boolean) -> Unit,
    onSelectDefaultMinutes: (Int) -> Unit,
    onSetExitToHomeScreen: (Boolean) -> Unit,
    onToggleFloatingPill: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = uiState.settings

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
            ) {
                Text(
                    text = "Guard Rules",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Fine-tune how ReelGuard handles DM Reels and all other Instagram Reels.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }

        // DM Reels Toggle Card
        item {
            RuleToggleCard(
                title = "DM Reels Scroll Guard",
                subtitle = "Every Reel opened inside a Direct Message chat plays normally. The moment you try to scroll to another Reel, ReelGuard forces you back to the chat.",
                checked = settings.dmReelGuardEnabled,
                onCheckedChange = onToggleDmGuard,
                testTag = "switch_dm_guard",
            )
        }

        // Non-DM Reels Gate Toggle Card
        item {
            RuleToggleCard(
                title = "Feed, Explore & Reels Tab Gate",
                subtitle = "Every non-DM Reel requires an \"Are you sure?\" confirmation and a strict 1–10 minute timer before returning you to Home.",
                checked = settings.nonDmReelTimerEnabled,
                onCheckedChange = onToggleNonDmTimer,
                testTag = "switch_nondm_timer",
            )
        }

        // Default Timer Picker (1–10 min)
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(22.dp),
                color = MidnightSurface,
                border = BorderStroke(1.dp, MidnightBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Default Timer Suggestion",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = "Pre-selected duration (1–10 min) on \"Are you sure?\" prompt",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                        Text(
                            text = "${settings.defaultTimerMinutes}m",
                            style = MaterialTheme.typography.headlineMedium,
                            color = ShieldCyan,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1..5, 6..10).forEach { range ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                range.forEach { minute ->
                                    val selected = settings.defaultTimerMinutes == minute
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (selected) ShieldTint else MidnightElevated)
                                            .border(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) ShieldCyan else MidnightBorder,
                                                shape = RoundedCornerShape(12.dp),
                                            )
                                            .clickable { onSelectDefaultMinutes(minute) }
                                            .testTag("default_minute_$minute"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "$minute",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) ShieldCyan else TextSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Exit Destination Selector
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(22.dp),
                color = MidnightSurface,
                border = BorderStroke(1.dp, MidnightBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                ) {
                    Text(
                        text = "TIME-UP EXIT ACTION",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        letterSpacing = 1.2.sp,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Where should ReelGuard force you when the timer ends?",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DestinationOption(
                            label = "Phone Home Screen",
                            selected = settings.exitToHomeScreen,
                            onClick = { onSetExitToHomeScreen(true) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("exit_home_screen_option"),
                        )
                        DestinationOption(
                            label = "Instagram Main Feed",
                            selected = !settings.exitToHomeScreen,
                            onClick = { onSetExitToHomeScreen(false) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("exit_insta_feed_option"),
                        )
                    }
                }
            }
        }

        // Floating Countdown Pill Toggle
        item {
            RuleToggleCard(
                title = "Floating Timer Pill",
                subtitle = "Display a subtle translucent MM:SS countdown pill at the top of the screen during an allowed Reels session.",
                checked = settings.showFloatingTimerPill,
                onCheckedChange = onToggleFloatingPill,
                testTag = "switch_floating_pill",
            )
        }
    }
}

@Composable
private fun RuleToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp),
        shape = RoundedCornerShape(22.dp),
        color = MidnightSurface,
        border = BorderStroke(1.dp, MidnightBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(testTag),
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

@Composable
private fun DestinationOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) ShieldTint else MidnightElevated)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) ShieldCyan else MidnightBorder,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) ShieldCyan else TextSecondary,
        )
    }
}
