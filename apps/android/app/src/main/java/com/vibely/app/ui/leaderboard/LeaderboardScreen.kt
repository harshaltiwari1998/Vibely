package com.vibely.app.ui.leaderboard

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibely.app.data.remote.dto.LeaderboardEntryResponse
import com.vibely.app.ui.viewmodel.LeaderboardViewModel
import com.vibely.app.ui.viewmodel.UiState

@Composable
fun LeaderboardScreen(viewModel: LeaderboardViewModel, onBack: () -> Unit = {}, onOpenUser: (String) -> Unit = {}) {
    val entries by viewModel.entries.collectAsState()
    var type by remember { mutableStateOf("senders") }
    var period by remember { mutableStateOf("all") }

    LaunchedEffect(type, period) { viewModel.setFilters(type, period) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1F1105), Color(0xFF140D1B), Color(0xFF0E0914))))
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
            Text("‹", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp).clickable { onBack() })
            Text("My Ranking", color = Color(0xFFFCD34D), fontWeight = FontWeight.Black, fontSize = 22.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }

        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Spenders", type == "senders") { type = "senders" }
            Chip("Charmers", type == "receivers") { type = "receivers" }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Today", period == "daily") { period = "daily" }
            Chip("This week", period == "weekly") { period = "weekly" }
            Chip("All time", period == "all") { period = "all" }
        }

        when (val s = entries) {
            is UiState.Loading -> Text("Loading…", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(20.dp))
            is UiState.Error -> Text(s.message, color = Color(0xFFFF80AB), modifier = Modifier.padding(20.dp))
            is UiState.Success -> {
                if (s.data.isEmpty()) {
                    Text("No activity in this period yet.", color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(20.dp))
                } else {
                    val unit = if (type == "senders") "coins spent" else "coins earned"
                    LazyColumn(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(s.data) { entry ->
                            LeaderboardRow(entry, unit = unit, onClick = { onOpenUser(entry.userId) })
                        }
                        item { Spacer(modifier = Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color(0xFF1F1105) else Color.White.copy(alpha = 0.75f),
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) Color(0xFFFCD34D) else Color.White.copy(alpha = 0.12f))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

@Composable
private fun LeaderboardRow(entry: LeaderboardEntryResponse, unit: String, onClick: () -> Unit) {
    val bgBrush = when (entry.rank) {
        1 -> Brush.horizontalGradient(listOf(Color(0xFF78350F), Color(0xFFD97706)))
        2 -> Brush.horizontalGradient(listOf(Color(0xFF334155), Color(0xFF64748B)))
        3 -> Brush.horizontalGradient(listOf(Color(0xFF5C2D14), Color(0xFFB45309)))
        else -> Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.05f)))
    }
    val medal = when (entry.rank) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> "${entry.rank}" }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bgBrush)
            .border(1.dp, Color.White.copy(alpha = if (entry.rank <= 3) 0.3f else 0.1f), RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            medal,
            color = Color.White,
            fontWeight = FontWeight.Black,
            fontSize = if (entry.rank <= 3) 22.sp else 16.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.size(34.dp)
        )
        Box(
            modifier = Modifier
                .padding(start = 6.dp)
                .size(42.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Text(entry.username.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(entry.username, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(unit, fontSize = 11.sp, color = Color.White.copy(alpha = 0.72f))
        }
        Text("💎 ${entry.amount}", fontWeight = FontWeight.Black, color = Color(0xFFFDE68A), fontSize = 13.sp)
    }
}
