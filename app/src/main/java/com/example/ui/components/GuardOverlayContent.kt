package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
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

/**
 * Full-screen minimalist dark intervention overlay shown whenever a user enters
 * any non-DM Reels section in Instagram. Lets the user leave immediately or pick
 * a strict 1–10 minute timer before ReelGuard returns them to the main/home screen.
 */
@Composable
fun ReelsConfirmationOverlay(
    initialMinutes: Int,
    onLeaveReels: () -> Unit,
    onConfirmTimer: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedMinutes by remember(initialMinutes) {
        mutableIntStateOf(initialMinutes.coerceIn(1, 10))
    }

    val backdropInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ObsidianVoid.copy(alpha = 0.97f),
                        Color(0xFF060C18).copy(alpha = 0.98f),
                    ),
                ),
            )
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClick = {},
            )
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp),
            shape = RoundedCornerShape(28.dp),
            color = MidnightSurface,
            border = BorderStroke(1.dp, ShieldBlue.copy(alpha = 0.35f)),
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GlowingShieldLogo(
                    isActive = true,
                    size = 84.dp,
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Are you sure?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("prompt_title"),
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "You're entering Instagram Reels. Set a strict 1–10 minute limit or return now.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Selected duration readout
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MidnightElevated,
                    border = BorderStroke(1.dp, MidnightBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp, horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "SESSION TIMER",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShieldCyan,
                            letterSpacing = 1.4.sp,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$selectedMinutes ${if (selectedMinutes == 1) "minute" else "minutes"}",
                            style = MaterialTheme.typography.displaySmall,
                            color = TextPrimary,
                            modifier = Modifier.testTag("selected_timer_label"),
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        // 1..10 minute discrete selector in two clean 5-pill rows
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            listOf(1..5, 6..10).forEach { range ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    range.forEach { minute ->
                                        val isSelected = minute == selectedMinutes
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (isSelected) ShieldTint else MidnightSurface,
                                                )
                                                .border(
                                                    width = if (isSelected) 1.5.dp else 1.dp,
                                                    color = if (isSelected) ShieldCyan else MidnightBorder,
                                                    shape = RoundedCornerShape(12.dp),
                                                )
                                                .clickable { selectedMinutes = minute }
                                                .testTag("timer_option_$minute"),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "$minute",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) ShieldCyan else TextSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Safe primary choice: Leave Reels immediately
                Button(
                    onClick = onLeaveReels,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("leave_reels_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ShieldBlue,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Leave Reels",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Deliberate timed allowance button
                OutlinedButton(
                    onClick = { onConfirmTimer(selectedMinutes) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("start_timer_button"),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MidnightBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = TextSecondary,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = ShieldCyan,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Allow for $selectedMinutes min",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Returns to home automatically at 00:00",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Minimalist non-intrusive floating pill displayed at top-center while a Reels timer is running
 * or immediately after a DM scroll / timer exit intervention.
 */
@Composable
fun FloatingGuardPill(
    remainingSeconds: Int?,
    statusMessage: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 10.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            shape = CircleShape,
            color = MidnightSurface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, ShieldBlue.copy(alpha = 0.55f)),
            tonalElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = ShieldCyan,
                    modifier = Modifier.size(16.dp),
                )
                if (statusMessage != null) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                    )
                } else if (remainingSeconds != null) {
                    val mins = remainingSeconds / 60
                    val secs = remainingSeconds % 60
                    Text(
                        text = String.format(Locale.US, "%02d:%02d", mins, secs),
                        style = MaterialTheme.typography.labelLarge,
                        color = ShieldCyan,
                    )
                }
            }
        }
    }
}
