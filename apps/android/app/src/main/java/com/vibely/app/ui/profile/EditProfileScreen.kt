package com.vibely.app.ui.profile

import android.widget.Toast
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.vibely.app.data.remote.ApiService
import com.vibely.app.data.remote.dto.UpdateAvatarRequest
import com.vibely.app.data.remote.dto.UpdateMeRequest
import com.vibely.app.data.remote.dto.UpdateProfileRequest
import kotlinx.coroutines.launch

private val EDIT_COUNTRIES = listOf("India", "United States", "United Kingdom", "Canada", "Australia", "UAE", "Philippines", "Other")
private val EDIT_LANGUAGES = listOf("en" to "English", "hi" to "Hindi")

@Composable
fun EditProfileScreen(api: ApiService, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var username by remember { mutableStateOf("") }
    var userIdShort by remember { mutableStateOf("") }
    var avatarUrl by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("India") }
    var language by remember { mutableStateOf("en") }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            api.getCurrentUser().data?.let { me ->
                username = me.username
                userIdShort = me.id.take(8).uppercase()
                avatarUrl = me.avatarUrl.orEmpty()
                country = me.country?.takeIf { it.isNotBlank() } ?: "India"
                language = me.language?.takeIf { it.isNotBlank() } ?: "en"
            }
            api.getPublicUser(
                api.getCurrentUser().data?.id.orEmpty()
            ).data?.let { pub ->
                bio = pub.bio.orEmpty()
            }
        } catch (_: Exception) {
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFF8FAFC))) {
        Box(modifier = Modifier.fillMaxWidth().background(Color.White).padding(vertical = 16.dp)) {
            Text("‹", color = Color(0xFF111827), fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp).clickable { onBack() })
            Text("Edit Profile", color = Color(0xFF111827), fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(96.dp).clip(CircleShape).background(Color(0xFFFFE3E9)),
                contentAlignment = Alignment.Center
            ) {
                if (avatarUrl.isNotBlank()) {
                    AsyncImage(model = avatarUrl, contentDescription = "Avatar", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(username.take(1).uppercase(), color = Color(0xFFFF1470), fontSize = 36.sp, fontWeight = FontWeight.Black)
                }
            }
            if (userIdShort.isNotBlank()) {
                Text("ID: $userIdShort", color = Color(0xFF6B7280), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }

            Spacer(modifier = Modifier.height(20.dp))

            OutlinedTextField(
                value = avatarUrl,
                onValueChange = { avatarUrl = it },
                label = { Text("Profile photo URL (https://...)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it },
                label = { Text("Bio / signature") },
                placeholder = { Text("Tell others a bit about yourself") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 4,
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))
            Text("Country / Region", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF374151), modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EDIT_COUNTRIES.take(4).forEach { c ->
                    val sel = country == c
                    Text(
                        c,
                        color = if (sel) Color.White else Color(0xFF4B5563),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (sel) Color(0xFF7C3AED) else Color.White)
                            .clickable { country = c }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EDIT_COUNTRIES.drop(4).forEach { c ->
                    val sel = country == c
                    Text(
                        c,
                        color = if (sel) Color.White else Color(0xFF4B5563),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (sel) Color(0xFF7C3AED) else Color.White)
                            .clickable { country = c }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text("Language", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF374151), modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EDIT_LANGUAGES.forEach { (code, label) ->
                    val sel = language == code
                    Text(
                        label,
                        color = if (sel) Color.White else Color(0xFF4B5563),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (sel) Color(0xFFFF1470) else Color.White)
                            .clickable { language = code }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            Button(
                enabled = !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        try {
                            api.updateMyProfile(UpdateProfileRequest(bio = bio.trim()))
                            api.updateMe(UpdateMeRequest(country = country, language = language))
                            if (avatarUrl.trim().startsWith("https://")) {
                                api.updateAvatar(UpdateAvatarRequest(avatarUrl.trim()))
                            }
                            Toast.makeText(context, "Profile saved!", Toast.LENGTH_SHORT).show()
                            onBack()
                        } catch (e: Exception) {
                            Toast.makeText(context, e.message ?: "Could not save profile", Toast.LENGTH_SHORT).show()
                        } finally {
                            saving = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF1470)),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Text(if (saving) "Saving…" else "Save Changes", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}
