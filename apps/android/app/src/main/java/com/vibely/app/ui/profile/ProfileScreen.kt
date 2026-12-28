package com.vibely.app.ui.profile

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.vibely.app.data.remote.ApiService
import com.vibely.app.data.remote.dto.UserResponse
import com.vibely.app.ui.viewmodel.UiState
import com.vibely.app.ui.viewmodel.WalletViewModel
import java.time.LocalDate
import java.time.Period
import java.util.Locale

private data class ProfileMenuItem(val label: String, val route: String, val icon: ImageVector)

/** Age in whole years from an ISO date ("1998-01-15T00:00:00.000Z"), or null if it cannot be read. */
private fun ageFrom(dateOfBirth: String?): Int? = try {
    dateOfBirth?.take(10)?.let { Period.between(LocalDate.parse(it), LocalDate.now()).years }
} catch (_: Exception) {
    null
}

private fun genderSymbol(gender: String?): String? = when (gender) {
    "MALE" -> "♂"
    "FEMALE" -> "♀"
    else -> null
}

private fun languageName(code: String?): String? =
    code?.takeIf { it.isNotBlank() }?.let { Locale(it).getDisplayLanguage(Locale.ENGLISH).ifBlank { it } }

@Composable
fun ProfileScreen(
    api: ApiService,
    walletViewModel: WalletViewModel,
    onOpenTasks: () -> Unit = {},
    onOpenInvitation: () -> Unit = {},
    onOpenWallet: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenVip: () -> Unit = {},
    onOpenLevel: () -> Unit = {},
    onOpenBadges: () -> Unit = {},
    onOpenFamily: () -> Unit = {},
    onOpenMall: () -> Unit = {},
    onOpenChatPrice: () -> Unit = {},
    onOpenLeaderboard: () -> Unit = {},
    onOpenEditProfile: () -> Unit = {},
    onOpenWithdraw: () -> Unit = {}
) {
    val balanceState by walletViewModel.balance.collectAsState()
    val balanceText = (balanceState as? UiState.Success)?.data?.toString() ?: "…"

    // Each value loads on its own so one failed request does not blank the whole screen.
    var user by remember { mutableStateOf<UserResponse?>(null) }
    var level by remember { mutableStateOf<Int?>(null) }
    var xp by remember { mutableStateOf<Int?>(null) }
    var beans by remember { mutableStateOf<Int?>(null) }
    var favorites by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        try { api.getCurrentUser().data?.let { user = it } } catch (_: Exception) {}
        try { api.getLevelStatus().data?.let { level = it.level; xp = it.xp } } catch (_: Exception) {}
        try { api.getChatPriceStatus().data?.let { beans = it.beans } } catch (_: Exception) {}
        try { api.listFavorites().data?.let { favorites = it.size } } catch (_: Exception) {}
    }

    val menuItems = listOf(
        ProfileMenuItem("Task", "tasks", Icons.Filled.TaskAlt),
        ProfileMenuItem("My level", "level", Icons.Filled.TrendingUp),
        ProfileMenuItem("My Badge", "badges", Icons.Filled.MilitaryTech),
        ProfileMenuItem("Family", "family", Icons.Filled.Groups),
        ProfileMenuItem("My invitation", "invitation", Icons.Filled.CardGiftcard),
        ProfileMenuItem("Mall", "mall", Icons.Filled.Storefront),
        ProfileMenuItem("My profile", "settings", Icons.Filled.AccountCircle),
        ProfileMenuItem("My chat price", "chatprice", Icons.Filled.Paid),
        ProfileMenuItem("Leaderboard", "leaderboard", Icons.Filled.EmojiEvents)
    )
    val username = user?.username
    val genderAge = listOfNotNull(genderSymbol(user?.gender), ageFrom(user?.dateOfBirth)?.toString()).joinToString(" ")
    val language = languageName(user?.language)

    Column(modifier = Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(username ?: "…", fontWeight = FontWeight.Black, fontSize = 26.sp, color = Color(0xFF111827), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Color(0xFF6B7280), modifier = Modifier.size(22.dp).clickable { onOpenSettings() })
                }
                user?.let { Text("ID: ${it.id.take(8).uppercase()}", color = Color(0xFF6B7280), fontSize = 13.sp) }
                Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (genderAge.isNotEmpty()) {
                        Text(genderAge, color = Color.White, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF3FB6E8)).padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                    if (language != null) {
                        Text(language, color = Color.White, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFFF29B3C)).padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(84.dp).clip(CircleShape).background(Color(0xFFFFE3E9)).clickable { onOpenEditProfile() }
            ) {
                val avatarUrl = user?.avatarUrl
                if (!avatarUrl.isNullOrBlank()) {
                    AsyncImage(model = avatarUrl, contentDescription = "Profile photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(username?.take(1)?.uppercase() ?: "", color = Color(0xFFFF1470), fontWeight = FontWeight.Black, fontSize = 34.sp)
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 20.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFF5F4F6)).padding(vertical = 16.dp)) {
            ProfileStat(level?.toString() ?: "…", "Level", Modifier.weight(1f).clickable { onOpenLevel() })
            ProfileStat(xp?.toString() ?: "…", "XP", Modifier.weight(1f).clickable { onOpenLevel() })
            ProfileStat(favorites?.toString() ?: "…", "Favorites", Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileActionCard("My Wallet", balanceText, "coins", Color(0xFFFF2E7E), Modifier.weight(1f).clickable { onOpenWallet() })
            ProfileActionCard("My Income", beans?.toString() ?: "…", "beans", Color(0xFF3E6BF2), Modifier.weight(1f).clickable { onOpenWithdraw() })
        }
        Box(modifier = Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF141215)).clickable { onOpenVip() }.padding(18.dp)) {
            Column { Text("Become VIP", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp); Text("VIP center", color = Color(0xFFB7B2BC), fontSize = 13.sp) }
        }
        // Plain rows instead of a lazy grid: the list is short and the whole screen scrolls.
        Column(modifier = Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            menuItems.chunked(4).forEach { rowItems ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    rowItems.forEach { item ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f).clickable {
                                when (item.route) {
                                    "tasks" -> onOpenTasks()
                                    "invitation" -> onOpenInvitation()
                                    "settings" -> onOpenEditProfile()
                                    "level" -> onOpenLevel()
                                    "badges" -> onOpenBadges()
                                    "family" -> onOpenFamily()
                                    "mall" -> onOpenMall()
                                    "chatprice" -> onOpenChatPrice()
                                    "leaderboard" -> onOpenLeaderboard()
                                }
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFFFE3E9))) {
                                Icon(item.icon, contentDescription = null, tint = Color(0xFFFF1470), modifier = Modifier.size(24.dp))
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(item.label, fontSize = 11.sp, color = Color(0xFF3C3A3C))
                        }
                    }
                    repeat(4 - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ProfileStat(value: String, label: String, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Black, fontSize = 24.sp, color = Color(0xFF111827))
        Text(label, color = Color(0xFF6B7280), fontSize = 13.sp)
    }
}

@Composable
private fun ProfileActionCard(title: String, value: String, unit: String, color: Color, modifier: Modifier) {
    Column(modifier = modifier.clip(RoundedCornerShape(16.dp)).background(color).padding(16.dp)) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = Color.White, fontWeight = FontWeight.Black, fontSize = 22.sp)
            Text(" $unit", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 3.dp))
        }
    }
}
