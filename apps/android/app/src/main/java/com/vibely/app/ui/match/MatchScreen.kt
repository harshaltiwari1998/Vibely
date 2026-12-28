package com.vibely.app.ui.match

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibely.app.ui.viewmodel.MatchUiState
import com.vibely.app.ui.viewmodel.MatchViewModel
import com.vibely.app.ui.viewmodel.UiState
import com.vibely.app.ui.viewmodel.WalletViewModel

@Composable
fun MatchScreen(
    viewModel: MatchViewModel,
    walletViewModel: WalletViewModel,
    onOpenWallet: () -> Unit = {},
    onOpenLeaderboard: () -> Unit = {},
    onOpenTasks: () -> Unit = {},
    onOpenGoLive: () -> Unit = {},
    onOpenInvite: () -> Unit = {},
    onNavigateToCall: (callId: String, peerId: String, isInitiator: Boolean) -> Unit = { _, _, _ -> }
) {
    val matchState by viewModel.matchState.collectAsState()
    val balanceState by walletViewModel.balance.collectAsState()
    val diamonds = (balanceState as? UiState.Success)?.data?.toString() ?: "…"

    val infiniteTransition = rememberInfiniteTransition(label = "radar")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (matchState is MatchUiState.Searching) 950 else 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )
    val heartScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (matchState is MatchUiState.Searching) 600 else 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "heartScale"
    )

    fun toggleMatch() {
        if (matchState is MatchUiState.Idle || matchState is MatchUiState.Error) {
            viewModel.startMatch()
        } else if (matchState is MatchUiState.Searching) {
            viewModel.cancelMatch()
        }
    }

    LaunchedEffect(matchState) {
        val starting = matchState as? MatchUiState.CallStarting ?: return@LaunchedEffect
        onNavigateToCall(starting.callId, starting.peerId, starting.isInitiator)
        viewModel.resetToIdle()
    }

    LaunchedEffect(matchState is MatchUiState.Searching || matchState is MatchUiState.Error) {
        walletViewModel.refresh()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF2B0018), Color(0xFF4A0026), Color(0xFF1E0528))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Diamond balance pill + Leaderboard button
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(24.dp))
                        .clickable { onOpenWallet() }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("💎 $diamonds", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(" +", color = Color(0xFFFFB4D6), fontWeight = FontWeight.Black, fontSize = 15.sp)
                }
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFFFF5C93), Color(0xFFFF1470))))
                        .clickable { onOpenLeaderboard() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.EmojiEvents, "Leaderboard", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Headline
            Text(
                "Meet someone live",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )
            Text(
                "1-to-1 instant video chat · Safe & moderated 18+",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp)
            )

            // Pulsing radar + tappable heart
            Box(
                modifier = Modifier
                    .padding(top = 24.dp)
                    .size(260.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    Color(0xFFFF1877).copy(alpha = if (matchState is MatchUiState.Searching) 0.30f else 0.16f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .size(190.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(138.dp)
                        .scale(heartScale)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFFF4DA6), Color(0xFFB347EA), Color(0xFF6438D6))
                            )
                        )
                        .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        .clickable { toggleMatch() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (matchState is MatchUiState.Searching) "✕" else "♥",
                        color = Color.White,
                        fontSize = if (matchState is MatchUiState.Searching) 44.sp else 64.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Dynamic match status / friendly empty-room recovery card
            AnimatedContent(
                targetState = matchState,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) },
                label = "matchState"
            ) { state ->
                when (state) {
                    is MatchUiState.Searching -> {
                        Text(
                            "Searching for someone online right now…",
                            color = Color(0xFFFFD1E6),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    is MatchUiState.CallStarting -> {
                        Text(
                            "Match found! Connecting video…",
                            color = Color(0xFF86EFAC),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    is MatchUiState.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.10f))
                                .border(1.dp, Color(0xFFFF80AB).copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                state.message,
                                color = Color(0xFFFFD1DC),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "Try again shortly, go live yourself, or invite friends to earn bonus diamonds!",
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                    else -> {
                        Text(
                            "Tap the heart or button below to start",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    }
                }
            }

            // Primary CTA button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(top = 14.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(32.dp))
                    .background(
                        if (matchState is MatchUiState.Searching)
                            Brush.horizontalGradient(listOf(Color(0xFF4B5563), Color(0xFF374151)))
                        else
                            Brush.horizontalGradient(listOf(Color(0xFFFF8A13), Color(0xFFFF1877), Color(0xFFD91F6B)))
                    )
                    .clickable { toggleMatch() }
                    .padding(vertical = 15.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when (matchState) {
                            is MatchUiState.Searching -> "Cancel search"
                            is MatchUiState.CallStarting -> "Connecting…"
                            else -> "Random Match"
                        },
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                    if (matchState !is MatchUiState.Searching && matchState !is MatchUiState.CallStarting) {
                        Text(
                            "💎 ${viewModel.COST_PER_MATCH} per match · Refunded if no answer",
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Quick-action retention dock so solo Day-1 users always have something fun to do
            Text(
                "While you wait",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionCard(
                    icon = Icons.Filled.CardGiftcard,
                    title = "Daily Bonus",
                    subtitle = "Free coins",
                    accent = Color(0xFFF59E0B),
                    modifier = Modifier.weight(1f),
                    onClick = onOpenTasks
                )
                QuickActionCard(
                    icon = Icons.Filled.Videocam,
                    title = "Go Live",
                    subtitle = "Earn gifts",
                    accent = Color(0xFFFF1470),
                    modifier = Modifier.weight(1f),
                    onClick = onOpenGoLive
                )
                QuickActionCard(
                    icon = Icons.Filled.Share,
                    title = "Invite",
                    subtitle = "Earn 💎",
                    accent = Color(0xFFA855F7),
                    modifier = Modifier.weight(1f),
                    onClick = onOpenInvite
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun QuickActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(19.dp))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
        Text(subtitle, color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp, maxLines = 1)
    }
}
