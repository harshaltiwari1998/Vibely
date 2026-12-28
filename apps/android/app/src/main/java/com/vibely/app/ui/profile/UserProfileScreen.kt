package com.vibely.app.ui.profile

import android.widget.Toast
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.vibely.app.data.remote.ApiService
import com.vibely.app.data.remote.dto.CallInitiateRequest
import com.vibely.app.data.remote.dto.PublicProfileResponse
import com.vibely.app.ui.components.ReportBlockDialog
import kotlinx.coroutines.launch

@Composable
fun UserProfileScreen(
    api: ApiService,
    targetUserId: String,
    myUserId: String?,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onStartCall: (callId: String, peerId: String, isInitiator: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<PublicProfileResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var isFollowing by remember { mutableStateOf(false) }
    var followerCount by remember { mutableStateOf(0) }
    var followBusy by remember { mutableStateOf(false) }
    var callBusy by remember { mutableStateOf(false) }
    var showSafetyDialog by remember { mutableStateOf(false) }

    LaunchedEffect(targetUserId) {
        loading = true
        error = null
        try {
            val resp = api.getPublicUser(targetUserId)
            val data = resp.data
            if (resp.success && data != null) {
                profile = data
                isFollowing = data.isFollowing
                followerCount = data.followerCount
            } else {
                error = resp.message ?: "Could not load profile"
            }
        } catch (e: Exception) {
            error = e.message ?: "Network error"
        } finally {
            loading = false
        }
    }

    val isMe = myUserId != null && myUserId == targetUserId

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFF8FAFC))) {
        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Loading profile…", color = Color(0xFF6B7280))
            }
            return@Column
        }
        val p = profile
        if (p == null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(error ?: "Profile not found", color = Color(0xFFEF4444), textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = onBack) { Text("Go back") }
            }
            return@Column
        }

        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // Olamet-style tall hero header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xFF6D28D9), Color(0xFF4A0026))))
            ) {
                if (!p.avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = p.avatarUrl,
                        contentDescription = p.username,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            p.username.take(1).uppercase(),
                            color = Color.White.copy(alpha = 0.35f),
                            fontSize = 110.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                )

                // Top bar buttons
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                    }
                    if (!isMe) {
                        IconButton(
                            onClick = { showSafetyDialog = true },
                            modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))
                        ) {
                            Icon(Icons.Filled.Flag, "Report or block", tint = Color.White)
                        }
                    }
                }

                // Bottom hero badges + Follow CTA
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val statusColor = when (p.onlineStatus) {
                            "ONLINE" -> Color(0xFF22C55E)
                            "BUSY", "IN_CALL" -> Color(0xFFF59E0B)
                            else -> Color(0xFF9CA3AF)
                        }
                        val statusText = when (p.onlineStatus) {
                            "ONLINE" -> "Online"
                            "BUSY", "IN_CALL" -> "Busy"
                            else -> "Offline"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(statusColor.copy(alpha = 0.9f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(statusText, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(p.username, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, maxLines = 1)
                    }
                    if (!isMe) {
                        Text(
                            if (isFollowing) "Following" else "+ Follow",
                            color = if (isFollowing) Color(0xFF4B5563) else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(if (isFollowing) Color.White else Color(0xFFFF1470))
                                .clickable(enabled = !followBusy) {
                                    followBusy = true
                                    scope.launch {
                                        try {
                                            if (isFollowing) {
                                                api.unfollowUser(p.id)
                                                isFollowing = false
                                                followerCount = (followerCount - 1).coerceAtLeast(0)
                                            } else {
                                                api.followUser(p.id)
                                                isFollowing = true
                                                followerCount += 1
                                            }
                                        } catch (e: Exception) {
                                            Toast.makeText(context, e.message ?: "Action failed", Toast.LENGTH_SHORT).show()
                                        } finally {
                                            followBusy = false
                                        }
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            // Badges / Metadata Pills
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val genderIcon = when (p.gender) { "MALE" -> "♂"; "FEMALE" -> "♀"; else -> "" }
                    val ageText = listOfNotNull(genderIcon.ifBlank { null }, p.age?.toString()).joinToString(" ")
                    if (ageText.isNotBlank()) {
                        ProfilePill(ageText, if (p.gender == "MALE") Color(0xFF3FB6E8) else Color(0xFFEC4899))
                    }
                    ProfilePill("Lv.${p.level}", Color(0xFFA855F7))
                    if (!p.country.isNullOrBlank()) {
                        ProfilePill(p.country, Color(0xFF374151))
                    }
                    if (p.vipLevel != "NONE") {
                        ProfilePill("VIP ${p.vipLevel}", Color(0xFFD97706))
                    }
                }

                // Followers & Call rate summary card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$followerCount", fontWeight = FontWeight.Black, fontSize = 20.sp, color = Color(0xFF111827))
                        Text("Followers", fontSize = 12.sp, color = Color(0xFF6B7280))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Lv ${p.level}", fontWeight = FontWeight.Black, fontSize = 20.sp, color = Color(0xFF7C3AED))
                        Text("Level", fontSize = 12.sp, color = Color(0xFF6B7280))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (p.chatPricePerMinute > 0) "${p.chatPricePerMinute} 💎" else "Free",
                            fontWeight = FontWeight.Black,
                            fontSize = 20.sp,
                            color = Color(0xFFFF1470)
                        )
                        Text("Per min", fontSize = 12.sp, color = Color(0xFF6B7280))
                    }
                }

                // Bio card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(16.dp))
                        .padding(16.dp)
                ) {
                    Text("About", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF111827))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        p.bio?.takeIf { it.isNotBlank() } ?: "Say hi and start a conversation!",
                        color = Color(0xFF4B5563),
                        fontSize = 13.sp
                    )
                    if (!p.language.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Language: ${p.language}", fontSize = 12.sp, color = Color(0xFF6B7280))
                    }
                }

                if (p.interests.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(16.dp))
                            .padding(16.dp)
                    ) {
                        Text("Interests", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF111827))
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            p.interests.take(5).forEach { tag ->
                                Text(
                                    tag,
                                    color = Color(0xFF7C3AED),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color(0xFFF3E8FF))
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Fixed Olamet-style Message + Video Call bottom bar
        if (!isMe) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .border(1.dp, Color(0xFFE5E7EB))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { onOpenChat(p.id) },
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.weight(0.9f).height(50.dp)
                ) {
                    Icon(Icons.Filled.ChatBubbleOutline, null, tint = Color(0xFF7C3AED), modifier = Modifier.size(18.dp))
                    Text("  Message", color = Color(0xFF7C3AED), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Button(
                    enabled = !callBusy,
                    onClick = {
                        callBusy = true
                        scope.launch {
                            try {
                                val resp = api.initiateCall(CallInitiateRequest(p.id))
                                val call = resp.data
                                if (resp.success && call != null) {
                                    onStartCall(call.id, p.id, true)
                                } else {
                                    Toast.makeText(context, resp.message ?: "User is unavailable", Toast.LENGTH_SHORT).show()
                                }
                            } catch (e: Exception) {
                                Toast.makeText(context, e.message ?: "Could not start call", Toast.LENGTH_SHORT).show()
                            } finally {
                                callBusy = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF1470)),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.weight(1.3f).height(50.dp)
                ) {
                    Icon(Icons.Filled.Videocam, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(
                        if (callBusy) "  Calling…"
                        else if (p.chatPricePerMinute > 0) "  Call (${p.chatPricePerMinute}/m)"
                        else "  Video Call",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }

    if (showSafetyDialog) {
        ReportBlockDialog(
            api = api,
            targetUserId = targetUserId,
            targetType = "USER",
            onDismiss = { showSafetyDialog = false },
            onBlocked = { onBack() }
        )
    }
}

@Composable
private fun ProfilePill(label: String, color: Color) {
    Text(
        label,
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(color)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}
