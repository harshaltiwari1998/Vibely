package com.vibely.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibely.app.data.remote.ApiService
import kotlinx.coroutines.launch

private val REPORT_REASONS = listOf(
    "INAPPROPRIATE_BEHAVIOR" to "Inappropriate behavior",
    "HARASSMENT" to "Harassment or bullying",
    "UNDERAGE_SAFETY" to "Underage / child safety concern",
    "SCAM" to "Scam or fraud",
    "SPAM" to "Spam",
    "IMPERSONATION" to "Impersonation",
    "ILLEGAL_CONTENT" to "Illegal content",
    "OTHER" to "Other",
)

/**
 * Reusable in-app safety dialog for reporting and blocking a user.
 * Required by Google Play's User Generated Content (UGC) policy for
 * random video chat, live streaming, and messaging apps.
 */
@Composable
fun ReportBlockDialog(
    api: ApiService,
    targetUserId: String,
    targetType: String = "USER",
    targetId: String? = null,
    onDismiss: () -> Unit,
    onBlocked: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedReason by remember { mutableStateOf(REPORT_REASONS.first().first) }
    var description by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = { Text("Safety: Report or Block") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("Select a reason to report this user:", fontSize = 13.sp, color = Color(0xFF4B5563))
                Spacer(modifier = Modifier.height(8.dp))
                REPORT_REASONS.forEach { (code, label) ->
                    val selected = selectedReason == code
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) Color(0xFFF3E8FF) else Color(0xFFF9FAFB))
                            .clickable { selectedReason = code }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) Color(0xFF7C3AED) else Color(0xFF1F2937)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Details (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !submitting,
                onClick = {
                    submitting = true
                    scope.launch {
                        try {
                            val payload = buildMap {
                                put("targetUserId", targetUserId)
                                put("targetType", targetType)
                                put("reason", selectedReason)
                                if (!targetId.isNullOrBlank()) put("targetId", targetId)
                                if (description.isNotBlank()) put("description", description.trim())
                            }
                            api.reportUser(payload)
                            Toast.makeText(context, "Report submitted. Our team will review it.", Toast.LENGTH_LONG).show()
                            onDismiss()
                        } catch (e: Exception) {
                            Toast.makeText(context, e.message ?: "Could not submit report", Toast.LENGTH_SHORT).show()
                        } finally {
                            submitting = false
                        }
                    }
                }
            ) { Text("Report", color = Color(0xFF7C3AED), fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            Row {
                TextButton(
                    enabled = !submitting,
                    onClick = {
                        submitting = true
                        scope.launch {
                            try {
                                api.blockUser(mapOf("blockedId" to targetUserId))
                                Toast.makeText(context, "User blocked", Toast.LENGTH_SHORT).show()
                                onDismiss()
                                onBlocked()
                            } catch (e: Exception) {
                                Toast.makeText(context, e.message ?: "Could not block user", Toast.LENGTH_SHORT).show()
                            } finally {
                                submitting = false
                            }
                        }
                    }
                ) { Text("Block", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold) }
                TextButton(enabled = !submitting, onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
