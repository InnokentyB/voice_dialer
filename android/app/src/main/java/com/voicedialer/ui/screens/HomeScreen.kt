package com.voicedialer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun HomeScreen(
    userManager: com.voicedialer.data.UserManager,
    connectionState: String,
    onCallStart: (String) -> Unit,
    onInvite: () -> Unit,
    onHistoryClick: () -> Unit,
    onContactsClick: () -> Unit,
    onReconnect: () -> Unit
) {
    val context = LocalContext.current
    var targetId by remember { mutableStateOf("") }
    val userId = userManager.getUserId()

    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = "Hello, ${userManager.getDisplayName()}", modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = connectionState,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (connectionState == "Connected") androidx.compose.ui.graphics.Color.Green else androidx.compose.ui.graphics.Color.Red
                )
                if (connectionState != "Connected") {
                    androidx.compose.material3.TextButton(
                        onClick = onReconnect,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("Connect", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "My ID: $userId", 
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("User ID", userId)
                clipboard.setPrimaryClip(clip)
                android.widget.Toast.makeText(context, "ID copied to clipboard", android.widget.Toast.LENGTH_SHORT).show()
            }) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy ID",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        
        OutlinedTextField(
            value = targetId,
            onValueChange = { targetId = it },
            label = { Text("Enter Target User ID") },
            modifier = Modifier.fillMaxWidth()
        )
        
        Button(
            onClick = { if (targetId.isNotBlank()) onCallStart(targetId) },
            enabled = targetId.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Call Target")
        }

        Button(
            onClick = onHistoryClick,
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors()
        ) {
            Text("Call History")
        }

        Button(
            onClick = onContactsClick,
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors()
        ) {
            Text("Contacts")
        }

        Spacer(modifier = Modifier.height(16.dp))
        androidx.compose.material3.Divider()
        
        // Settings Section
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Settings & Diagnostics", style = MaterialTheme.typography.titleMedium)
        }
        
        var serverUrl by remember { mutableStateOf(userManager.getSignalingUrl()) }
        OutlinedTextField(
            value = serverUrl,
            onValueChange = { serverUrl = it },
            label = { Text("Signaling Server URL") },
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodySmall
        )
        
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    userManager.setSignalingUrl(serverUrl)
                    android.widget.Toast.makeText(context, "Saved. Reconnecting...", android.widget.Toast.LENGTH_SHORT).show()
                    onReconnect()
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Save & Connect")
            }
            
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    // Reset to default
                    val defaultUrl = "ws://192.168.1.3:8080/ws"
                    serverUrl = defaultUrl
                    userManager.setSignalingUrl(defaultUrl)
                    android.widget.Toast.makeText(context, "Reset to default", android.widget.Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Reset")
            }
        }
        
        val fcmToken = userManager.getFcmToken()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("FCM Token:", style = MaterialTheme.typography.labelSmall)
                Text(
                    text = if (fcmToken != null) "✓ Loaded (${fcmToken.take(8)}...)" else "✗ Missing",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (fcmToken != null) androidx.compose.ui.graphics.Color.Green else androidx.compose.ui.graphics.Color.Red
                )
            }
            if (fcmToken != null) {
                IconButton(onClick = {
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val clip = android.content.ClipData.newPlainText("FCM Token", fcmToken)
                    clipboard.setPrimaryClip(clip)
                    android.widget.Toast.makeText(context, "Token copied", android.widget.Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy Token", modifier = Modifier.size(16.dp))
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = "v1.0.9-debug (Phase 9)",
            style = MaterialTheme.typography.labelSmall,
            color = Color.Gray,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp)
        )
    }
}
