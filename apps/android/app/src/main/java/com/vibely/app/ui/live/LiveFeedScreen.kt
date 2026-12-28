package com.vibely.app.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibely.app.data.remote.dto.LiveRoomResponse
import com.vibely.app.ui.party.PartyRoomsContent
import com.vibely.app.ui.viewmodel.LiveFeedViewModel
import com.vibely.app.ui.viewmodel.PartyListViewModel
import com.vibely.app.ui.viewmodel.UiState

private enum class LiveSection { LIVE, PARTY, FAMILY }

@Composable
fun LiveFeedScreen(
    viewModel: LiveFeedViewModel,
    partyListViewModel: PartyListViewModel,
    onOpenRoom: (String) -> Unit,
    onGoLive: () -> Unit,
    onOpenPartyRoom: (String) -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenFamily: () -> Unit = {},
    onOpenInvite: () -> Unit = {},
    onOpenTasks: () -> Unit = {},
) {
    var section by remember { mutableStateOf(LiveSection.LIVE) }
    val state by viewModel.rooms.collectAsState()
    val selectedCountry by viewModel.country.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .padding(16.dp)
    ) {
        // Header + pill tabs
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFFEEE8F6))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    LiveSection.LIVE to "Live",
                    LiveSection.PARTY to "Party",
                    LiveSection.FAMILY to "Family",
                ).forEach { (tab, label) ->
                    val selected = section == tab
                    Text(
                        label,
                        color = if (selected) Color.White else Color(0xFF4B4453),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                if (selected) Brush.horizontalGradient(listOf(Color(0xFFFF1470), Color(0xFFA855F7)))
                                else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                            )
                            .clickable { section = tab }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(1.dp, Color(0xFFE5E7EB), CircleShape)
                    .clickable { onOpenSearch() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Search, contentDescription = "Search users", tint = Color(0xFF3E3540), modifier = Modifier.size(20.dp))
            }
        }

        if (section == LiveSection.PARTY) {
            PartyRoomsContent(
                viewModel = partyListViewModel,
                onOpenRoom = onOpenPartyRoom,
                onOpenInvite = onOpenInvite,
                modifier = Modifier.padding(top = 18.dp)
            )
        } else if (section == LiveSection.FAMILY) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF4A0E5C), Color(0xFF7C3AED))))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("👑", fontSize = 40.sp)
                Spacer(modifier = Modifier.height(10.dp))
                Text("Join a Vibely Family", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text(
                    "Team up with friends, climb the leaderboard, and host rooms together.",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Button(
                    onClick = onOpenFamily,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.padding(top = 16.dp)
                ) {
                    Text("Explore Families", color = Color(0xFF7C3AED), fontWeight = FontWeight.Bold)
                }
            }
        } else {
            // Go Live banner card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFFFF1877), Color(0xFF9333EA))))
                    .clickable { onGoLive() }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Go Live Now", color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    Text("Stream to viewers & receive gifts", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                }
                Text("Start ›", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }

            // Country filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(null to "All", "India" to "India", "United States" to "USA", "United Kingdom" to "UK", "UAE" to "UAE", "Philippines" to "Philippines").forEach { (value, label) ->
                    val active = selectedCountry == value
                    Text(
                        label,
                        color = if (active) Color.White else Color(0xFF4B4453),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (active) Color(0xFF7C3AED) else Color.White)
                            .border(1.dp, if (active) Color(0xFF7C3AED) else Color(0xFFE5E7EB), RoundedCornerShape(18.dp))
                            .clickable { viewModel.setCountry(value) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            when (state) {
                is UiState.Loading -> {
                    Text("Loading live rooms…", color = Color(0xFF6B7280), modifier = Modifier.padding(top = 24.dp))
                }
                is UiState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFFFEF2F2))
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text((state as UiState.Error).message, color = Color(0xFFB91C1C), fontSize = 13.sp, textAlign = TextAlign.Center)
                        Text(
                            "Tap to retry",
                            color = Color(0xFF7C3AED),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp).clickable { viewModel.retry() }
                        )
                    }
                }
                is UiState.Success -> {
                    val rooms = (state as UiState.Success<List<LiveRoomResponse>>).data
                    if (rooms.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 20.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.White)
                                .border(1.dp, Color(0xFFECE7F4), RoundedCornerShape(24.dp))
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("🎬", fontSize = 44.sp)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                "Be the first live creator!",
                                color = Color(0xFF111827),
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "No live streams right now. Start your own room, invite friends for bonus diamonds, or claim today's free reward.",
                                color = Color(0xFF6B7280),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                            Button(
                                onClick = onGoLive,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF1470)),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth().padding(top = 18.dp)
                            ) {
                                Text("Start a Live Stream", fontWeight = FontWeight.Bold, color = Color.White)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenInvite,
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Invite Friends", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF7C3AED))
                                }
                                OutlinedButton(
                                    onClick = onOpenTasks,
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Daily Bonus", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD97706))
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.padding(top = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(rooms) { room ->
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(0.75f)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Brush.verticalGradient(listOf(Color(0xFF6D28D9), Color(0xFF1E0528))))
                                        .clickable { onOpenRoom(room.id) }
                                ) {
                                    Text(
                                        "● LIVE",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(8.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFFFF1470))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                    Text(
                                        "👁 ${room.peakViewers}",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.Black.copy(alpha = 0.45f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth()
                                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                                            .padding(10.dp)
                                    ) {
                                        Text(room.title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp, maxLines = 1)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                            Text("@${room.host.username}", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                                            Text(
                                                "Lv.${room.host.level}",
                                                color = Color.White,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(0xFFA855F7))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
